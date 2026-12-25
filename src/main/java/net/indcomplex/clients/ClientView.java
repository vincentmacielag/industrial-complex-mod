/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.clients;

import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.ContractSections;
import net.indcomplex.economy.FabMade;
import net.indcomplex.economy.Prices;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;

public final class ClientView {
    private ClientView() {}

    public static CompoundTag state(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        if (!Clients.on()) return t;
        var s = p.server;
        ClientData d = ClientData.get(s);
        String seller = ClientOrders.seller(p);
        long now = Bank.now(s);
        t.putInt("running", ClientOrders.running(d, seller));
        t.putInt("limit", ClientOrders.limit(d, seller));
        var biz = net.indcomplex.business.BizData.get(s).biz.get(seller.startsWith("biz:") ? seller.substring(4) : "");
        t.putString("as", biz == null ? "yourself" : biz.name);
        ContractBoard board = ContractBoard.get(s);
        ListTag list = new ListTag();
        for (var c : Customers.ALL.values()) {
            if (Customers.goods(c.id()).isEmpty()) continue;
            CompoundTag e = new CompoundTag();
            int trust = ClientOrders.trust(d, seller, c.id()), level = ClientOrders.level(trust);
            e.putString("id", c.id()); e.putString("name", c.name()); e.putString("buys", c.sells());
            e.putInt("trust", trust); e.putInt("level", level); e.putString("levelName", ClientOrders.LEVELS[level]);
            e.putInt("next", level + 1 < ClientOrders.NEED.length ? ClientOrders.NEED[level + 1] : 0);
            e.putInt("bonus", ClientOrders.BONUS[level]);
            e.putInt("from", ClientOrders.NEED[level]);
            e.putString("gain", gain(level));
            e.putInt("open", (int) board.contracts.stream().filter(k -> k.state == ContractBoard.S_BIDDING && c.id().equals(k.issuer)).count());
            e.putInt("delivered", d.delivered.getOrDefault(ClientOrders.k(seller, c.id()), 0));
            var o = ClientOrders.offer(s, p, seller, c.id());
            if (o != null) {
                CompoundTag x = new CompoundTag();
                x.putString("item", o.item); x.putInt("qty", o.qty); x.putInt("rounds", o.rounds);
                x.putLong("price", o.price);
                x.putLong("ownPrice", o.price + ClientMath.ownTopUp(o.item, o.qty, o.price, o.price, o.qty) + Math.round(o.price * ClientOrders.BONUS[level] / 100.0));
                x.putString("need", ClientOrders.need(s, p, o.item));
                x.putBoolean("fab", FabMade.item(o.item));
                x.putLong("expiresIn", o.expires - now);
                x.putLong("time", ClientOrders.deadline(s, seller, o.item, o.qty));
                e.put("offer", x);
            } else if (level > 0) e.putLong("offerIn", Math.max(0, d.cool.getOrDefault(ClientOrders.k(seller, c.id()), 0L) - now));
            list.add(e);
        }
        t.put("list", list);
        ListTag runs = new ListTag();
        d.runs.forEach((id, r) -> {
            if (!r.seller.equals(seller) && !p.getUUID().equals(r.who)) return;
            CompoundTag e = new CompoundTag();
            e.putInt("cid", id); e.putString("customer", r.customer); e.putBoolean("direct", r.direct);
            e.putInt("round", r.round); e.putInt("rounds", r.rounds); e.putBoolean("mine", p.getUUID().equals(r.who));
            var k = board.find(id);
            if (k == null) return;
            e.putString("item", k.item); e.putInt("qty", k.qty); e.putInt("state", k.state); e.putLong("pay", k.winBid);
            e.putLong("left", k.deliverBy - now); e.putInt("have", net.indcomplex.economy.Contracts.count(p, k.item, k.minGrade));
            runs.add(e);
        });
        t.put("orders", runs);
        return t;
    }

    /** What the next level with a company brings, in one sentence. */
    static String gain(int level) {
        int n = level + 1;
        if (n >= ClientOrders.NEED.length) return "Partner: their biggest orders and longest standing deals.";
        String s = "At " + ClientOrders.LEVELS[n] + ": +" + ClientOrders.BONUS[n] + "% pay, up to " + ClientOrders.LIMIT[n] + " direct orders at once";
        return s + (n == 1 ? ", offered to you with no bidding." : n == 2 ? ", bigger orders." : n == 3 ? ", standing deals of 4 deliveries." : ", standing deals of 8, the biggest orders.");
    }

    /** Added to each contract row: "cust" for a customer's order, "ownPay" = the total if all of it is made with own chips. */
    public static void row(ContractBoard.Contract k, CompoundTag e) {
        if (!Clients.on() || !ContractSections.of(k.item).equals("electronics")) return;
        if (Customers.is(k.issuer)) { e.putBoolean("cust", true); e.putString("custName", Customers.ALL.get(k.issuer).name()); }
        if (k.kind == ContractBoard.QUICK || !Prices.priced(k.item)) return;
        long price = k.winner != null ? k.winBid : k.budget;
        e.putLong("ownPay", price + ClientMath.ownTopUp(k.item, k.qty, k.budget, price, k.qty));
    }
}
