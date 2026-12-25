/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.group;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.company.CompanyData;
import net.indcomplex.company.CompanyMove;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class GroupMoney {
    private GroupMoney() {}

    /** Why this player may not move money from one to the other, or null. */
    static String refusal(BizData bd, CompanyData cd, UUID u, String fromId, String toId) {
        Biz from = bd.biz.get(fromId), to = bd.biz.get(toId);
        if (from == null || to == null || from == to) return "Pick two different companies of your group.";
        String g = GroupOps.groupOf(bd, cd, fromId);
        if (g == null || !g.equals(GroupOps.groupOf(bd, cd, toId))) return "Those two companies are not in the same group.";
        if (from.role(u) < BizData.OWNER || to.role(u) < BizData.OWNER || bd.biz.get(g).role(u) < BizData.OWNER)
            return "Only someone who owns the parent company and both companies can move money between them.";
        return null;
    }

    /** Share weights of the people who own the company, the same as a payout: by signed shares, else equally to the owners. */
    private static void holders(Biz b, List<UUID> who, List<Integer> weight) {
        for (var e : b.share.entrySet()) if (e.getValue() > 0 && b.members.containsKey(e.getKey())) { who.add(e.getKey()); weight.add(e.getValue()); }
        if (who.isEmpty()) for (var e : b.members.entrySet()) if (e.getValue() == BizData.OWNER) { who.add(e.getKey()); weight.add(1); }
    }

    /** What of amt would reach the other company (all of it when nobody else owns part of the source). */
    public static long reaches(Biz from, UUID u, long amt) {
        if (GroupOps.others(from, u).isEmpty()) return amt;
        List<UUID> who = new ArrayList<>(); List<Integer> w = new ArrayList<>();
        holders(from, who, w);
        long total = 0, paid = 0, mine = 0;
        for (int x : w) total += x;
        for (int i = 0; i < who.size(); i++) {
            long part = i == who.size() - 1 ? amt - paid : amt * w.get(i) / total;
            paid += part;
            if (who.get(i).equals(u)) mine = part;
        }
        return mine;
    }

    /** For the money form: who else gets paid when money leaves this company, and the mover's part (myW of allW). */
    static void split(Biz b, UUID u, net.minecraft.nbt.CompoundTag c) {
        if (GroupOps.others(b, u).isEmpty()) return;
        List<UUID> who = new ArrayList<>(); List<Integer> w = new ArrayList<>();
        holders(b, who, w);
        long all = 0, my = 0;
        List<UUID> paid = new ArrayList<>();
        for (int i = 0; i < who.size(); i++) {
            all += w.get(i);
            if (who.get(i).equals(u)) my = w.get(i); else paid.add(who.get(i));
        }
        if (paid.isEmpty()) return;
        c.putString("payees", GroupOps.names(b, paid)); c.putLong("myW", my); c.putLong("allW", all);
    }

    /** null = moved. ed may be null when the source has no other shareholders. */
    public static String move(EconData ed, BizData bd, CompanyData cd, UUID u, String fromId, String toId, long amt, long day) {
        if (!GroupOps.on()) return GroupOps.OFF;
        String r = refusal(bd, cd, u, fromId, toId);
        if (r != null) return r;
        Biz from = bd.biz.get(fromId), to = bd.biz.get(toId);
        if (amt <= 0) return "Enter an amount.";
        if (from.balance < amt) return from.name + " only has " + Money.fmt(from.balance) + ".";
        if (GroupOps.others(from, u).isEmpty()) return CompanyMove.money(bd, u, fromId, toId, amt, day);
        if (ed == null) return from.name + " has other shareholders: money leaves it only as a payout by shares.";
        List<UUID> who = new ArrayList<>(); List<Integer> w = new ArrayList<>();
        holders(from, who, w);
        long total = 0, paid = 0, mine = 0;
        for (int x : w) total += x;
        if (reaches(from, u, amt) <= 0) return "You hold no share of " + from.name + ", so nothing would reach " + to.name + ".";
        long profit = Math.max(0, from.balance - from.startTotal);
        for (int i = 0; i < who.size(); i++) {
            long part = i == who.size() - 1 ? amt - paid : amt * w.get(i) / total;
            paid += part;
            if (who.get(i).equals(u)) mine = part;
            else if (part > 0) ed.add(who.get(i), part, "Payout by shares from " + from.name, day);
        }
        from.startTotal = Math.max(0, from.startTotal - Math.max(0, amt - profit));
        from.balance -= amt; to.balance += mine; to.startTotal += mine;
        from.book(day, "payouts", amt - mine); from.book(day, "transfers", -mine); to.book(day, "transfers", mine);
        from.note("D" + day + "  " + from.nameOf(u) + " paid out " + Money.fmt(amt) + " by shares; " + Money.fmt(mine) + " of it went to " + to.name);
        to.note("D" + day + "  " + Money.fmt(mine) + " came in from " + from.name + " (" + to.nameOf(u) + "'s share of a payout)");
        bd.setDirty(); ed.setDirty();
        return null;
    }

    /** For the Companies app's own "Move money": a shared company of a group may not give one-sided there either. */
    public static String blockOneSided(BizData bd, CompanyData cd, UUID u, String fromId, String toId) {
        Biz from = bd.biz.get(fromId);
        String g = from == null ? null : GroupOps.groupOf(bd, cd, fromId);
        if (g == null || !g.equals(GroupOps.groupOf(bd, cd, toId)) || GroupOps.others(from, u).isEmpty()) return null;
        return from.name + " has other shareholders: money leaves it only as a payout by shares. Use the parent company screen.";
    }
}
