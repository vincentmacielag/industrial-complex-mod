/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.business;

import net.indcomplex.business.BizData.Biz;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;

import java.util.*;

/**
 * Pure business operations. Every money move is one call that changes two ledgers together (a personal account in EconData and a
 * business account in BizData), so total money never changes except the founding fee (counted in BizData.sunk).
 * Methods return null on success or a short plain message on refusal.
 */
public final class BizOps {
    private BizOps() {}
    public static final long FEE = 500;

    public static boolean validName(String n) { return n != null && n.length() >= 3 && n.length() <= 24 && n.matches("[A-Za-z0-9 '&.\\-]+"); }

    public static String create(EconData ed, BizData bd, UUID u, String pname, String name, int color, long day) {
        name = name == null ? "" : name.trim();
        if (bd.full(u)) return TOO_MANY;
        if (!validName(name)) return "Pick a name of 3 to 24 letters or numbers.";
        for (Biz b : bd.biz.values()) if (b.name.equalsIgnoreCase(name)) return "That name is taken.";
        if (ed.balance(u) < FEE) return "Starting a company costs " + Money.fmt(FEE) + ".";
        ed.add(u, -FEE, "Founded company " + name, day);
        bd.sunk += FEE;
        Biz b = new Biz();
        b.id = "b" + (bd.nextId++); b.name = name; b.color = color & 0xFFFFFF;
        b.members.put(u, BizData.OWNER); b.names.put(u, pname);
        b.note("D" + day + "  " + pname + " founded the company");
        bd.biz.put(b.id, b); bd.memberOf.put(u, b.id); lastOpenedId = b.id;
        bd.setDirty(); ed.setDirty();
        return null;
    }

    public static final String TOO_MANY = "You already have " + BizData.MAX_PER_PLAYER + " companies. Leave or close one first.";
    /** Set by create() and by the sign() that puts a paper in force: the company it was about. Server thread only. */
    public static String lastOpenedId = "";
    /** Told when a company has closed (other modules drop what they keep about it). */
    public static final List<java.util.function.BiConsumer<BizData, String>> ON_CLOSED = new ArrayList<>();

    /** Choose which of your companies the screens act on. Never changes who pays. */
    public static String select(BizData bd, UUID u, String bizId) {
        if (!bd.inBiz(u, bizId)) return "You are not in that company.";
        bd.memberOf.put(u, bizId); bd.setDirty();
        return null;
    }

    // ------------------------------------------------------------------ partnership agreements

    /** Set by sign(): true when that signature put the paper in force. Server thread only. */
    public static boolean lastOpened;

    public record PartIn(UUID u, String name, int share, long start, long limit) {}

    /** Draft a Partnership Agreement. Nobody pays or joins until they sign. A sole business is a draft with one partner. */
    public static String draft(BizData bd, UUID by, String name, int color, boolean weekly, List<PartIn> parts, long day) {
        name = name == null ? "" : name.trim();
        if (!validName(name)) return "Pick a name of 3 to 24 letters or numbers.";
        for (Biz b : bd.biz.values()) if (b.name.equalsIgnoreCase(name)) return "That name is taken.";
        for (BizData.Draft d : bd.drafts.values()) if (d.name.equalsIgnoreCase(name)) return "An agreement with that name is already waiting.";
        if (parts.isEmpty() || parts.size() > 6) return "An agreement needs 1 to 6 partners.";
        int sum = 0; Set<UUID> seen = new HashSet<>();
        boolean pro = false;
        for (PartIn p : parts) {
            if (p.u == null || !seen.add(p.u)) return "Each partner can only appear once.";
            if (bd.full(p.u)) return p.name + " already has " + BizData.MAX_PER_PLAYER + " companies.";
            if (p.share < 1 || p.share > 100) return "Every partner needs a share of 1 to 100 percent.";
            if (p.start < 0 || p.start > 10_000_000 || p.limit < 0) return "Check the start money and limits.";
            sum += p.share; if (p.u.equals(by)) pro = true;
        }
        if (!pro) return "You must be one of the partners.";
        if (sum != 100) return "Shares add up to " + sum + "%. They must add up to 100%.";
        int open = 0; for (BizData.Draft d : bd.drafts.values()) if (d.proposer.equals(by)) open++;
        if (open >= 3) return "You already have 3 agreements waiting.";
        BizData.Draft d = new BizData.Draft();
        d.id = "a" + (bd.nextId++); d.name = name; d.color = color & 0xFFFFFF; d.proposer = by; d.weekly = weekly; d.day = day;
        for (PartIn p : parts) { BizData.Draft.Part q = new BizData.Draft.Part(); q.u = p.u; q.name = p.name; q.share = p.share; q.start = p.start; q.limit = p.limit; d.parts.add(q); }
        bd.drafts.put(d.id, d); bd.setDirty();
        return null;
    }

    /** One partner signs: their start money (and the founding fee, for the one who drafted it) is held until everybody has signed. */
    public static String sign(EconData ed, BizData bd, UUID u, String draftId, long day) {
        BizData.Draft d = bd.drafts.get(draftId);
        if (d == null) return "That agreement is gone.";
        BizData.Draft.Part p = d.part(u);
        if (p == null) return "You are not a partner in that agreement.";
        if (p.signed) return "You already signed.";
        boolean am = !d.amend.isEmpty();
        if (am && p.nw && bd.inBiz(u, d.amend)) return "You are already in that company.";
        if (am && !p.nw && !bd.inBiz(u, d.amend)) return "You are no longer in that company. Decline the paper.";
        if ((!am || p.nw) && bd.full(u)) return TOO_MANY;
        long fee = !am && u.equals(d.proposer) ? FEE : 0;
        long need = p.start + fee;
        if (ed.balance(u) < need) return "You need " + Money.fmt(need) + " in your own account (start money" + (fee > 0 ? " plus the " + Money.fmt(FEE) + " fee" : "") + ").";
        if (need > 0) ed.add(u, -need, "Signed agreement: " + d.name, day);
        p.signed = true; p.escrow = p.start;
        if (fee > 0) d.fee = FEE;
        bd.setDirty(); ed.setDirty();
        if (d.all()) open(ed, bd, d, u, day);
        return null;
    }

    private static void open(EconData ed, BizData bd, BizData.Draft d, UUID signer, long day) {
        if (!d.amend.isEmpty()) { applyAmend(ed, bd, d, signer, day); return; }
        for (BizData.Draft.Part p : d.parts) if (bd.full(p.u)) {      // a partner reached the company limit while this waited: undo everything
            for (BizData.Draft.Part q : d.parts) { long back = q.escrow + (q.u.equals(d.proposer) ? d.fee : 0); if (back > 0) ed.add(q.u, back, "Agreement cancelled: " + d.name, day); }
            bd.drafts.remove(d.id); bd.setDirty(); ed.setDirty();
            return;
        }
        Biz b = new Biz();
        b.id = "b" + (bd.nextId++); b.name = d.name; b.color = d.color; b.weekly = d.weekly; b.lastPayDay = day / 7;
        for (BizData.Draft.Part p : d.parts) {
            b.members.put(p.u, p.u.equals(d.proposer) ? BizData.OWNER : BizData.PARTNER); b.names.put(p.u, p.name);
            joined(bd, p.u, b.id, signer);
            b.share.put(p.u, p.share); b.limit.put(p.u, p.limit);
            b.balance += p.escrow; b.startTotal += p.escrow; b.book(day, "paid in", p.escrow);
        }
        bd.sunk += d.fee;
        b.note("D" + day + "  Agreement signed by all " + d.parts.size() + " partner(s). Company opened with " + Money.fmt(b.balance));
        bd.biz.put(b.id, b); bd.drafts.remove(d.id); lastOpened = true; lastOpenedId = b.id;
        for (BizData.Draft.Part p : d.parts) dropInvite(bd, p.u, b.id);
        bd.setDirty();
    }

    /** The one who just acted gets the new company selected; for everyone else it only counts when they had none. */
    private static void joined(BizData bd, UUID u, String bizId, UUID actor) {
        if (u.equals(actor)) bd.memberOf.put(u, bizId); else bd.memberOf.putIfAbsent(u, bizId);
    }
    private static void dropInvite(BizData bd, UUID u, String bizId) {
        List<String> l = bd.invites.get(u);
        if (l == null) return;
        l.remove(bizId); if (l.isEmpty() || bd.full(u)) bd.invites.remove(u);
    }

    /** An amendment: add a partner, change shares or spending limits. A new paper that every partner signs; nothing changes until the last signature. */
    public static String amend(BizData bd, UUID by, String bizId, boolean weekly, List<PartIn> parts, long day) {
        Biz b = bd.biz.get(bizId);
        if (b == null || b.role(by) != BizData.OWNER) return "Only an owner can draw up an amendment.";
        for (BizData.Draft d : bd.drafts.values()) if (d.amend.equals(b.id)) return "An amendment is already waiting for signatures. Withdraw it first.";
        if (parts.isEmpty() || parts.size() > 6) return "An agreement has 1 to 6 partners.";
        int sum = 0; Set<UUID> seen = new HashSet<>(); boolean pro = false;
        for (PartIn p : parts) {
            if (p.u == null || !seen.add(p.u)) return "Each partner can only appear once.";
            boolean mem = b.role(p.u) >= 0;
            if (!mem && bd.full(p.u)) return p.name + " already has " + BizData.MAX_PER_PLAYER + " companies.";
            if (p.share < 1 || p.share > 100) return "Every partner needs a share of 1 to 100 percent.";
            if (p.start < 0 || p.start > 10_000_000 || p.limit < 0) return "Check the start money and limits.";
            sum += p.share; if (p.u.equals(by)) pro = true;
        }
        if (!pro) return "You must be one of the partners.";
        for (UUID m : b.members.keySet()) if (b.share.getOrDefault(m, 0) > 0 && !seen.contains(m)) return "Every current partner must stay on the paper. Remove people from the People tab.";
        if (sum != 100) return "Shares add up to " + sum + "%. They must add up to 100%.";
        BizData.Draft d = new BizData.Draft();
        d.id = "a" + (bd.nextId++); d.name = b.name; d.color = b.color; d.proposer = by; d.weekly = weekly; d.day = day; d.amend = b.id;
        for (PartIn p : parts) {
            BizData.Draft.Part q = new BizData.Draft.Part(); q.u = p.u; q.name = p.name; q.share = p.share; q.limit = p.limit;
            q.nw = b.role(p.u) < 0; q.start = q.nw ? p.start : 0; d.parts.add(q);
        }
        bd.drafts.put(d.id, d); bd.setDirty();
        return null;
    }

    private static void applyAmend(EconData ed, BizData bd, BizData.Draft d, UUID signer, long day) {
        Biz b = bd.biz.get(d.amend);
        boolean ok = b != null;
        if (ok) for (BizData.Draft.Part p : d.parts) {
            if (p.nw ? b.role(p.u) >= 0 || bd.full(p.u) : b.role(p.u) < 0) ok = false;
        }
        if (ok) for (UUID m : b.members.keySet()) if (b.share.getOrDefault(m, 0) > 0 && d.part(m) == null) ok = false;
        if (!ok) {        // somebody left or joined elsewhere while it waited: undo everything
            for (BizData.Draft.Part p : d.parts) if (p.escrow > 0) ed.add(p.u, p.escrow, "Amendment cancelled: " + d.name, day);
            bd.drafts.remove(d.id); bd.setDirty(); ed.setDirty();
            if (b != null) b.note("D" + day + "  Amendment cancelled (the partners changed while it waited). Money paid back");
            return;
        }
        for (BizData.Draft.Part p : d.parts) {
            if (p.nw) { b.members.put(p.u, BizData.PARTNER); b.names.put(p.u, p.name); joined(bd, p.u, b.id, signer); b.balance += p.escrow; b.startTotal += p.escrow; b.book(day, "paid in", p.escrow); }
            b.share.put(p.u, p.share); b.limit.put(p.u, p.limit);
        }
        b.weekly = d.weekly; lastOpened = true; lastOpenedId = b.id;
        b.note("D" + day + "  Amendment signed by all " + d.parts.size() + " partner(s). Shares and limits changed");
        bd.drafts.remove(d.id);
        for (BizData.Draft.Part p : d.parts) dropInvite(bd, p.u, b.id);
        bd.setDirty();
    }

    /** Papers waiting for this player's signature (agreements and amendments), plus job offers. */
    public static int pending(BizData bd, UUID u) {
        int n = 0;
        for (BizData.Draft d : bd.drafts.values()) { BizData.Draft.Part p = d.part(u); if (p != null && !p.signed) n++; }
        var inv = bd.invites.get(u); if (inv != null) n += inv.size();
        return n;
    }

    /** A partner declines, or the one who drafted it withdraws: everything held is paid back. */
    public static String cancel(EconData ed, BizData bd, UUID by, String draftId, long day) {
        BizData.Draft d = bd.drafts.get(draftId);
        if (d == null) return "That agreement is gone.";
        if (d.part(by) == null) return "You are not a partner in that agreement.";
        for (BizData.Draft.Part p : d.parts) {
            long back = p.escrow + (p.u.equals(d.proposer) ? d.fee : 0);
            if (back > 0) ed.add(p.u, back, "Agreement cancelled: " + d.name, day);
        }
        bd.drafts.remove(d.id); bd.setDirty(); ed.setDirty();
        return null;
    }

    /** Weekly profit payout: everything above the money the partners put in is paid out by share. */
    public static void weekly(EconData ed, BizData bd, long day) {
        for (Biz b : bd.biz.values()) {
            if (!b.weekly || day / 7 <= b.lastPayDay) continue;
            b.lastPayDay = day / 7;
            long profit = b.balance - b.startTotal;
            if (profit < 100 || !hasPayees(b)) continue;
            b.balance -= profit; b.book(day, "payouts", profit);
            splitByShares(ed, b, profit, "Weekly profit of " + b.name, day);
            b.note("D" + day + "  Weekly profit " + Money.fmt(profit) + " paid out by share");
            bd.setDirty();
        }
    }

    public static String deposit(EconData ed, BizData bd, UUID u, long amt, long day) { return deposit(ed, bd, u, bd.memberOf.get(u), amt, day); }
    /** 042: into the company that is named, not the one that happens to be selected. */
    public static String deposit(EconData ed, BizData bd, UUID u, String id, long amt, long day) {
        Biz b = id == null ? null : bd.biz.get(id);
        if (b == null || b.role(u) < 0) return "You are not in a company.";
        if (amt <= 0) return "Enter an amount.";
        if (ed.balance(u) < amt) return "You don't have " + Money.fmt(amt) + " in your own account.";
        ed.add(u, -amt, "Paid into " + b.name, day);
        b.balance += amt; b.book(day, "paid in", amt);
        b.note("D" + day + "  " + b.nameOf(u) + " deposited " + Money.fmt(amt));
        bd.setDirty();
        return null;
    }

    public static String withdraw(EconData ed, BizData bd, UUID u, long amt, long day) { return withdraw(ed, bd, u, bd.memberOf.get(u), amt, day); }
    public static String withdraw(EconData ed, BizData bd, UUID u, String id, long amt, long day) {
        Biz b = id == null ? null : bd.biz.get(id);
        if (b == null || b.role(u) < 0) return "You are not in a company.";
        if (b.role(u) < BizData.PARTNER) return "Only partners and owners can withdraw.";
        if (amt <= 0) return "Enter an amount.";
        if (b.balance < amt) return "The company only has " + Money.fmt(b.balance) + ".";
        b.balance -= amt; b.book(day, "taken out", amt);
        ed.add(u, amt, "Taken from " + b.name, day);
        b.note("D" + day + "  " + b.nameOf(u) + " withdrew " + Money.fmt(amt));
        bd.setDirty();
        return null;
    }

    /** The business pays for something a member does. false = refused (reason in out[0]). */
    public static boolean spend(BizData bd, Biz b, UUID u, long amt, String why, long day, String[] out) {
        if (amt < 0) return false;
        if (b.role(u) < 0) { out[0] = "You are not in that company."; return false; }
        if (b.role(u) == BizData.PARTNER && b.limit.getOrDefault(u, 0L) > 0 && amt > b.limit.get(u)) { out[0] = "Your agreement lets you spend up to " + Money.fmt(b.limit.get(u)) + " at a time."; return false; }
        if (b.role(u) == BizData.EMPLOYEE && amt > b.empLimit) { out[0] = "Employees can spend up to " + Money.fmt(b.empLimit) + " at a time."; return false; }
        if (b.balance < amt) { out[0] = b.name + " only has " + Money.fmt(b.balance) + "."; return false; }
        if (amt > 0) { b.balance -= amt; b.book(day, "spending", amt); b.note("D" + day + "  -" + Money.fmt(amt) + "  " + b.nameOf(u) + ": " + why); bd.setDirty(); }
        return true;
    }

    public static void income(BizData bd, Biz b, UUID u, long amt, String why, long day) {
        if (amt <= 0) return;
        b.balance += amt;
        b.book(day, why.startsWith("Contract #") || why.startsWith("Export #") ? "contracts" : why.startsWith("Company order") ? "orders" : "sales", amt);
        b.note("D" + day + "  +" + Money.fmt(amt) + "  " + (u == null ? "" : b.nameOf(u) + ": ") + why);
        bd.setDirty();
    }

    public static String invite(BizData bd, UUID by, UUID target, String targetName) {
        Biz b = bd.biz.get(bd.memberOf.get(by));
        if (b == null) return "You are not in a company.";
        if (b.role(by) < BizData.PARTNER) return "Only partners and owners can invite.";
        if (b.role(target) >= 0) return targetName + " is already in " + b.name + ".";
        if (bd.full(target)) return targetName + " already has " + BizData.MAX_PER_PLAYER + " companies.";
        List<String> l = bd.invites.computeIfAbsent(target, k -> new ArrayList<>());
        if (!l.contains(b.id)) l.add(b.id);
        bd.setDirty();
        return null;
    }

    public static String accept(BizData bd, UUID u, String bizId, String pname, long day) {
        if (bd.full(u)) return TOO_MANY;
        if (bd.inBiz(u, bizId)) return "You are already in that company.";
        List<String> l = bd.invites.get(u);
        Biz b = bd.biz.get(bizId);
        if (l == null || !l.contains(bizId) || b == null) return "That invite is no longer valid.";
        l.remove(bizId); if (l.isEmpty()) bd.invites.remove(u);
        b.members.put(u, BizData.EMPLOYEE); b.names.put(u, pname); bd.memberOf.put(u, b.id);   // hired hand: no share
        b.note("D" + day + "  " + pname + " joined");
        bd.setDirty();
        return null;
    }

    public static String decline(BizData bd, UUID u, String bizId) {
        List<String> l = bd.invites.get(u);
        if (l != null) { l.remove(bizId); if (l.isEmpty()) bd.invites.remove(u); bd.setDirty(); }
        return null;
    }

    private static void drop(BizData bd, Biz b, UUID u) {
        b.members.remove(u); bd.reselect(u);
        if (b.id.equals(bd.payAs.get(u))) bd.payAs.remove(u);
    }

    public static String leave(EconData ed, BizData bd, UUID u, long day) {
        Biz b = bd.biz.get(bd.memberOf.get(u));
        if (b == null) return "You are not in a company.";
        if (b.role(u) == BizData.OWNER && owners(b) == 1 && b.members.size() > 1) return "Make someone else an owner first, or close the company.";
        if (b.members.size() == 1) return "You are the only member. Close the company instead.";
        buyOut(ed, bd, b, u, day);
        b.note("D" + day + "  " + b.nameOf(u) + " left");
        drop(bd, b, u); bd.setDirty();
        return null;
    }

    public static String remove(EconData ed, BizData bd, UUID by, UUID target, long day) {
        Biz b = bd.biz.get(bd.memberOf.get(by));
        if (b == null) return "You are not in a company.";
        if (b.role(target) < 0) return "They are not in your company.";
        if (by.equals(target)) return "Use Leave for yourself.";
        if (b.role(by) < BizData.PARTNER) return "Only partners and owners can remove people.";
        if (b.role(target) >= b.role(by)) return "You can only remove people below your role.";
        buyOut(ed, bd, b, target, day);
        b.note("D" + day + "  " + b.nameOf(target) + " was removed by " + b.nameOf(by));
        drop(bd, b, target); bd.setDirty();
        return null;
    }

    /** Owner sets a member to Employee / Partner / Owner. Making someone Owner shares ownership; use Transfer to hand it over. */
    public static String setRole(BizData bd, UUID by, UUID target, int role, long day) {
        Biz b = bd.biz.get(bd.memberOf.get(by));
        if (b == null) return "You are not in a company.";
        if (b.role(by) < BizData.OWNER) return "Only owners can change roles.";
        if (b.role(target) < 0) return "They are not in your company.";
        if (role < 0 || role > 2) return "Unknown role.";
        if (b.role(target) == BizData.OWNER && role < BizData.OWNER && owners(b) <= 1) return "A company needs an owner.";
        String two = role == BizData.OWNER ? net.indcomplex.group.GroupOps.ownerBlock(bd, b, target) : null;
        if (two != null) return two;
        b.members.put(target, role);
        b.note("D" + day + "  " + b.nameOf(target) + " is now " + BizData.ROLE[role]);
        bd.setDirty();
        return null;
    }

    public static String transfer(BizData bd, UUID by, UUID target, long day) {
        Biz b = bd.biz.get(bd.memberOf.get(by));
        if (b == null) return "You are not in a company.";
        if (b.role(by) < BizData.OWNER) return "Only owners can hand over ownership.";
        if (b.role(target) < 0 || by.equals(target)) return "Pick another member.";
        String two = net.indcomplex.group.GroupOps.ownerBlock(bd, b, target);
        if (two != null) return two;
        b.members.put(target, BizData.OWNER); b.members.put(by, BizData.PARTNER);
        b.note("D" + day + "  " + b.nameOf(by) + " handed ownership to " + b.nameOf(target));
        bd.setDirty();
        return null;
    }

    /** A leaving partner is paid their signed share of the account; the others' shares are scaled back up to 100. */
    static void buyOut(EconData ed, BizData bd, Biz b, UUID u, long day) {
        int s = b.share.getOrDefault(u, 0);
        if (s <= 0) return;
        long pay = b.balance * s / 100;
        if (pay > 0) { b.balance -= pay; b.book(day, "payouts", pay); ed.add(u, pay, "Buy-out from " + b.name, day); b.note("D" + day + "  " + b.nameOf(u) + " bought out for " + Money.fmt(pay)); }
        b.share.remove(u); b.limit.remove(u);
        int left = 0; for (int v : b.share.values()) left += v;
        if (left > 0 && left != 100) {
            int sum = 0; UUID first = null;
            for (var e : b.share.entrySet()) { int n = e.getValue() * 100 / left; e.setValue(n); sum += n; if (first == null) first = e.getKey(); }
            if (first != null) b.share.merge(first, 100 - sum, Integer::sum);
        }
    }

    static boolean hasPayees(Biz b) {
        for (var e : b.share.entrySet()) if (e.getValue() > 0 && b.members.containsKey(e.getKey())) return true;
        return owners(b) > 0;
    }

    /** Split money by signed shares (hired hands have none); with no shares at all it goes equally to the owners. */
    static void splitByShares(EconData ed, Biz b, long amount, String why, long day) {
        if (amount <= 0) return;
        List<UUID> who = new ArrayList<>(); List<Integer> w = new ArrayList<>();
        int tot = 0;
        for (var e : b.share.entrySet()) if (e.getValue() > 0 && b.members.containsKey(e.getKey())) { who.add(e.getKey()); w.add(e.getValue()); tot += e.getValue(); }
        if (who.isEmpty()) { for (var e : b.members.entrySet()) if (e.getValue() == BizData.OWNER) { who.add(e.getKey()); w.add(1); tot++; } }
        long paid = 0;
        for (int i = 0; i < who.size(); i++) {
            long p = i == who.size() - 1 ? amount - paid : amount * w.get(i) / tot;
            paid += p;
            if (p > 0) ed.add(who.get(i), p, why, day);
        }
    }

    public static int owners(Biz b) { int n = 0; for (int r : b.members.values()) if (r == BizData.OWNER) n++; return n; }

    /** Close the business: the balance is split among the owners (the rest goes to the first owner). Returns payouts or null on refusal. */
    public static String close(EconData ed, BizData bd, UUID by, long day) {
        Biz b = bd.biz.get(bd.memberOf.get(by));
        if (b == null) return "You are not in a company.";
        if (b.role(by) < BizData.OWNER) return "Only owners can close the company.";
        if (net.indcomplex.campus.Campus.busyCompany(b.id)) return "Builders are working on a company order. Cancel it first.";
        var live = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (live != null && BizData.get(live) == bd) {
            var land = net.indcomplex.property.PropertyData.get(live.overworld());
            for (var list : List.of(land.lots.values(), land.deeds, land.exts)) for (var c : list)
                if (c.owner != null && b.id.equals(c.biz) && net.indcomplex.campus.Campus.busy(c.kind, c.id)) return "Builders are working on this company's land. Cancel the build order first.";
            String oil = net.indcomplex.oil.site.OilLand.closeBlock(live, b.id);
            if (oil != null) return oil;
            String rocket = net.indcomplex.space.site.AssemblyCost.closeBlock(live, b.id);
            if (rocket != null) return rocket;
        }
        splitByShares(ed, b, b.balance, "Share of closed " + b.name, day);
        b.balance = 0;
        var srv = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (srv != null && BizData.get(srv) == bd) net.indcomplex.estate.Estate.companyGone(srv, b.id);
        if (srv != null && BizData.get(srv) == bd) net.indcomplex.property.PropertyNet.companyClosed(srv, b);   // before the member list is gone
        bd.invites.values().forEach(l -> l.remove(b.id));
        bd.invites.values().removeIf(List::isEmpty);
        bd.biz.remove(b.id);
        for (UUID m : b.members.keySet()) { bd.reselect(m); if (b.id.equals(bd.payAs.get(m))) bd.payAs.remove(m); }
        for (var f : ON_CLOSED) f.accept(bd, b.id);
        bd.setDirty(); ed.setDirty();
        return null;
    }

    public static String settings(BizData bd, UUID by, String name, int color, boolean income, long limit) {
        Biz b = bd.biz.get(bd.memberOf.get(by));
        if (b == null) return "You are not in a company.";
        if (b.role(by) < BizData.OWNER) return "Only owners can change settings.";
        if (name != null && !name.equals(b.name)) {
            if (!validName(name)) return "Pick a name of 3 to 24 letters or numbers.";
            for (Biz o : bd.biz.values()) if (o != b && o.name.equalsIgnoreCase(name)) return "That name is taken.";
            b.name = name;
        }
        b.color = color & 0xFFFFFF; b.incomeToBiz = income; b.empLimit = Math.max(0, Math.min(100000, limit));
        bd.setDirty();
        return null;
    }

    /** Total money held by every personal account and every business (for the conservation check). */
    public static long total(EconData ed, BizData bd) {
        long t = 0;
        for (long v : ed.bal.values()) t += v;
        for (Biz b : bd.biz.values()) t += b.balance;
        for (BizData.Draft dr : bd.drafts.values()) { t += dr.fee; for (BizData.Draft.Part p : dr.parts) t += p.escrow; }
        return t;
    }
}
