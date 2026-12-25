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
import net.indcomplex.property.BuildQueue;
import net.indcomplex.property.Claim;
import net.indcomplex.property.ParkLayout;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Money and land moving between two of a player's companies. Nothing is created or lost: one side loses what the other gains. */
public final class CompanyMove {
    private CompanyMove() {}

    /** Owner of the source, member of the destination. null = moved. */
    public static String money(BizData bd, UUID u, String fromId, String toId, long amt, long day) {
        Biz from = bd.biz.get(fromId), to = bd.biz.get(toId);
        if (from == null || from.role(u) < BizData.OWNER) return "Only an owner can move money out of a company.";
        if (to == null || to.role(u) < 0) return "You are not in the company you picked.";
        if (from == to) return "Pick two different companies.";
        if (amt <= 0) return "Enter an amount.";
        if (from.balance < amt) return from.name + " only has " + net.indcomplex.economy.Money.fmt(from.balance) + ".";
        // Profit leaves first; only what goes beyond it is taken off the partners' own money, so the weekly payout stays right.
        long profit = Math.max(0, from.balance - from.startTotal);
        from.startTotal = Math.max(0, from.startTotal - Math.max(0, amt - profit));
        from.balance -= amt; to.balance += amt; to.startTotal += amt;
        String sum = net.indcomplex.economy.Money.fmt(amt);
        from.note("D" + day + "  " + from.nameOf(u) + " moved " + sum + " to " + to.name);
        to.note("D" + day + "  " + to.nameOf(u) + " moved " + sum + " in from " + from.name);
        from.book(day, "transfers", -amt); to.book(day, "transfers", amt);
        bd.setDirty();
        return null;
    }

    /** Every piece of land any of these companies holds. */
    static List<Claim> land(PropertyData d, List<Biz> mine) {
        List<Claim> all = new ArrayList<>(d.lots.values()), out = new ArrayList<>();
        all.addAll(d.deeds); all.addAll(d.exts);
        for (Claim c : all) if (c.owner != null && !c.biz.isEmpty()) for (Biz b : mine) if (b.id.equals(c.biz)) { out.add(c); break; }
        return out;
    }

    static String title(Claim c) {
        if (c.kind == Claim.Kind.DEED) return "Land claim at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2;
        if (c.kind == Claim.Kind.EXT) return PropertyExt.title(c) + " at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2;
        var spec = ParkLayout.lot(c.id);
        return (spec == null ? "Lot" : spec.tier.label) + " (lot " + c.id + ")";
    }

    /** Change who holds one claim. The person on the deed becomes an owner of the company that gets it. null = moved. */
    static String claim(BizData bd, Claim c, UUID u, String toId) {
        Biz from = c == null ? null : bd.biz.get(c.biz), to = bd.biz.get(toId);
        if (from == null || c.owner == null) return "That property does not belong to a company.";
        if (from.role(u) < BizData.OWNER) return "Only an owner of " + from.name + " can move its property.";
        if (to == null || to.role(u) < 0) return "You are not in the company you picked.";
        if (from == to) return to.name + " already has it.";
        if (!c.heirs.isEmpty()) return "That property came from a closed company and stays as it is until it is sold.";
        UUID holder = u;
        if (to.role(u) < BizData.OWNER) for (var m : to.members.entrySet()) if (m.getValue() == BizData.OWNER) { holder = m.getKey(); break; }
        c.biz = to.id; c.owner = holder; c.ownerName = to.nameOf(holder); c.partners.remove(holder);
        return null;
    }

    static String property(ServerLevel ow, BizData bd, UUID u, Claim.Kind kind, int id, String toId, long day) {
        PropertyData d = PropertyData.get(ow);
        Claim c = null;
        for (Claim x : land(d, bd.of(u))) if (x.kind == kind && x.id == id) c = x;
        if (c == null) return "That property is not there any more.";
        String held = net.indcomplex.landsale.Busy.why(c);
        if (held != null) return held;
        String racks = net.indcomplex.datacenter.DataCenter.handover(ow.getServer(), c);
        if (racks != null) return racks;
        Biz from = bd.biz.get(c.biz);
        String r = claim(bd, c, u, toId);
        if (r != null) return r;
        net.indcomplex.power.TownPower.ownerMoved(ow, c);
        d.setDirty();
        if (c.kind == Claim.Kind.EXT) PropertyExt.refresh(ow, c);
        else if (c.kind == Claim.Kind.LOT) BuildQueue.refreshSigns(ow, c);
        Biz to = bd.biz.get(toId);
        from.note("D" + day + "  " + from.nameOf(u) + " moved " + title(c) + " to " + to.name);
        to.note("D" + day + "  " + to.nameOf(u) + " moved " + title(c) + " in from " + from.name);
        bd.setDirty();
        return null;
    }
}
