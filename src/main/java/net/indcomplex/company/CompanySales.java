/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.company;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.property.PropertyData;

import java.util.List;
import java.util.UUID;

/** Selling a whole company to another player. There is no computer buyer, so no money is ever created. */
public final class CompanySales {
    private CompanySales() {}

    public static final int DAYS_OPEN = 2;
    public static final long MAX_PRICE = 100_000_000L;

    public static final class Sale {
        public UUID seller, buyer;
        public long price, minBalance, expiresDay;
    }

    /** Why this company cannot be sold by this player right now, or null when it can. */
    static String blocked(BizData bd, PropertyData land, Biz b, UUID seller, UUID buyer) {
        if (b == null || b.role(seller) < BizData.OWNER) return "Only an owner can sell a company.";
        for (var e : b.share.entrySet()) if (!e.getKey().equals(seller) && e.getValue() > 0) return b.nameOf(e.getKey()) + " owns a share of it. A company with partners who own shares cannot be sold.";
        // Only employees stay: an owner or partner left behind could take the money out of the buyer's company.
        for (var e : b.members.entrySet()) if (!e.getKey().equals(seller) && !e.getKey().equals(buyer) && e.getValue() >= BizData.PARTNER)
            return b.nameOf(e.getKey()) + " is still " + (e.getValue() >= BizData.OWNER ? "an owner" : "a partner") + " of it. Remove them or make them an employee first.";
        for (BizData.Draft d : bd.drafts.values()) if (d.amend.equals(b.id)) return "An agreement for this company is still waiting. Cancel it first.";
        if (net.indcomplex.campus.Campus.busyCompany(b.id)) return "Builders are working on an order this company paid for. Cancel it or let it finish first.";
        var held = CompanyMove.land(land, List.of(b));
        if (!held.isEmpty()) return "It still holds property (" + CompanyMove.title(held.get(0)) + (held.size() > 1 ? " and " + (held.size() - 1) + " more" : "") + "). Move that out first.";
        return null;
    }

    static String offer(BizData bd, CompanyData cd, PropertyData land, UUID seller, String bizId, UUID buyer, long price, long day) {
        Biz b = bd.biz.get(bizId);
        String r = blocked(bd, land, b, seller, buyer);
        if (r == null) r = net.indcomplex.group.GroupOps.saleBlock(bd, cd, b, buyer);
        if (r != null) return r;
        if (buyer == null || buyer.equals(seller)) return "Pick another player who is online.";
        if (price < 1 || price > MAX_PRICE) return "Enter a price.";
        Sale s = new Sale();
        s.seller = seller; s.buyer = buyer; s.price = price; s.minBalance = b.balance; s.expiresDay = day + DAYS_OPEN;
        cd.sales.put(bizId, s); cd.setDirty();
        return null;
    }

    static boolean open(Sale s, long day) { return s != null && day < s.expiresDay; }

    static String cancel(BizData bd, CompanyData cd, UUID u, String bizId) {
        Sale s = cd.sales.get(bizId);
        Biz b = bd.biz.get(bizId);
        if (s == null) return "There is no offer to cancel.";
        if (!u.equals(s.buyer) && (b == null || b.role(u) < BizData.OWNER)) return "That offer is not yours.";
        cd.sales.remove(bizId); cd.setDirty();
        return null;
    }

    /** The buyer pays from their own money and takes over. priceSeen and balanceSeen are what their screen showed. null = done. */
    static String buy(EconData ed, BizData bd, CompanyData cd, PropertyData land, UUID buyer, String buyerName, String bizId, long priceSeen, long balanceSeen, long day) {
        Sale s = cd.sales.get(bizId);
        if (!open(s, day) || !buyer.equals(s.buyer)) return "That offer is no longer open.";
        if (priceSeen != s.price) return "The price changed. Look again before you buy.";
        Biz b = bd.biz.get(bizId);
        String r = blocked(bd, land, b, s.seller, buyer);
        if (r == null) r = net.indcomplex.group.GroupOps.saleBlock(bd, cd, b, buyer);
        if (r != null) return "The company cannot be sold right now: " + r;
        if (b.role(buyer) < 0 && bd.full(buyer)) return "You already have " + BizData.MAX_PER_PLAYER + " companies.";
        if (b.balance < s.minBalance) return b.name + " has less money than when it was offered. Ask for a new offer.";
        // A new offer replaces the old one, so the offer's own floor is not enough: hold it to what the buyer was shown too.
        if (b.balance < balanceSeen) return b.name + " has less money than your screen showed. Look again before you buy.";
        if (ed.balance(buyer) < s.price) return "You need " + Money.fmt(s.price) + " in your own account.";
        ed.add(buyer, -s.price, "Bought the company " + b.name, day);
        ed.add(s.seller, s.price, "Sold the company " + b.name, day);
        String sellerName = b.nameOf(s.seller);
        var live = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (live != null && BizData.get(live) == bd) net.indcomplex.estate.Estate.companyGone(live, bizId);
        b.members.remove(s.seller); b.share.clear(); b.limit.clear();
        b.empLimit = 0;
        b.members.put(buyer, BizData.OWNER); b.names.put(buyer, buyerName); b.share.put(buyer, 100);
        b.startTotal = b.balance;
        b.note("D" + day + "  " + sellerName + " sold the company to " + buyerName + " for " + Money.fmt(s.price));
        if (bizId.equals(bd.payAs.get(s.seller))) bd.payAs.remove(s.seller);
        bd.reselect(s.seller);
        bd.memberOf.put(buyer, bizId);
        List<String> inv = bd.invites.get(buyer);
        if (inv != null) { inv.remove(bizId); if (inv.isEmpty()) bd.invites.remove(buyer); }
        cd.sales.remove(bizId);
        if (cd.look(bizId).parent != null) cd.edit(bizId).parent = null;
        bd.setDirty(); ed.setDirty(); cd.setDirty();
        return null;
    }
}
