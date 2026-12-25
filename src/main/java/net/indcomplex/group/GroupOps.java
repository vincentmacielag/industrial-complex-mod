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
import net.indcomplex.business.BizOps;
import net.indcomplex.company.CompanyData;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class GroupOps {
    private GroupOps() {}

    public static final long FOUND_FEE = 250_000;
    public static final int NEEDS_COMPANIES = 2;
    public static final String OFF = "Parent company features are switched off on this server. Your companies, money and goods are safe.";
    static volatile boolean testOff;   // only /indc check group sets it
    public static boolean on() { return !testOff && Lanes.on("group"); }

    /** The parent company this player owns, or null. */
    public static Biz holdingOf(BizData bd, UUID u) {
        for (Biz b : bd.biz.values()) if (b.holding && b.role(u) >= BizData.OWNER) return b;
        return null;
    }

    public static String ownerBlock(BizData bd, Biz b, UUID target) {
        if (!b.holding) return null;
        for (Biz x : bd.biz.values())
            if (x != b && x.holding && x.role(target) >= BizData.OWNER) return b.nameOf(target) + " already owns the parent company " + x.name + ". One per player.";
        return null;
    }

    /** The parent a company is listed under, or null. */
    public static Biz parentOf(BizData bd, CompanyData cd, String id) {
        String p = cd.look(id).parent;
        Biz b = p == null ? null : bd.biz.get(p);
        return b != null && b.holding ? b : null;
    }

    /** The group a company belongs to: the parent's id, or null when it is in none. */
    static String groupOf(BizData bd, CompanyData cd, String id) {
        Biz b = bd.biz.get(id);
        if (b == null) return null;
        if (b.holding) return b.id;
        Biz p = parentOf(bd, cd, id);
        return p == null ? null : p.id;
    }

    /** The companies under a parent, oldest first. */
    public static List<Biz> daughters(BizData bd, CompanyData cd, String parentId) {
        List<Biz> l = new ArrayList<>();
        for (Biz b : bd.biz.values()) if (!b.holding && parentId.equals(cd.look(b.id).parent)) l.add(b);
        return l;
    }

    /** Members besides u who own part of the company: another owner, a partner, or anyone with a share. */
    public static List<UUID> others(Biz b, UUID u) {
        List<UUID> l = new ArrayList<>();
        for (var e : b.members.entrySet())
            if (!e.getKey().equals(u) && (e.getValue() >= BizData.PARTNER || b.share.getOrDefault(e.getKey(), 0) > 0)) l.add(e.getKey());
        return l;
    }

    static String names(Biz b, List<UUID> who) {
        List<String> l = new ArrayList<>();
        for (UUID u : who) l.add(b.nameOf(u));
        return String.join(" and ", l);
    }

    public static String found(EconData ed, BizData bd, CompanyData cd, UUID u, String playerName, String name, int color, long day) {
        if (!on()) return OFF;
        Biz have = holdingOf(bd, u);
        if (have != null) return "You already own a parent company: " + have.name + ".";
        long owned = bd.of(u).stream().filter(b -> !b.holding && b.role(u) >= BizData.OWNER).count();
        if (owned < NEEDS_COMPANIES) return "A parent company needs " + NEEDS_COMPANIES + " companies that you own. You own " + owned + ".";
        name = name == null ? "" : name.trim();
        if (!BizOps.validName(name)) return "Pick a name of 3 to 24 letters or numbers.";
        for (Biz b : bd.biz.values()) if (b.name.equalsIgnoreCase(name)) return "That name is taken.";
        for (BizData.Draft d : bd.drafts.values()) if (d.name.equalsIgnoreCase(name)) return "An agreement with that name is already waiting.";
        if (ed.balance(u) < FOUND_FEE) return "Founding a parent company costs " + Money.fmt(FOUND_FEE) + " from your own money. You have " + Money.fmt(ed.balance(u)) + ".";
        ed.add(u, -FOUND_FEE, "Founded parent company " + name, day);
        bd.sunk += FOUND_FEE;
        Biz b = new Biz();
        b.id = "b" + (bd.nextId++); b.name = name; b.color = color & 0xFFFFFF; b.holding = true;
        b.members.put(u, BizData.OWNER); b.names.put(u, playerName);
        b.note("D" + day + "  " + playerName + " founded the parent company");
        bd.biz.put(b.id, b);
        bd.memberOf.putIfAbsent(u, b.id);
        CompanyData.Info i = cd.edit(b.id);
        i.type = "holding"; i.typeSet = true;
        bd.setDirty(); ed.setDirty();
        return null;
    }

    private static String consentKey(String company, UUID u, String parent) { return company + "|" + u + "|" + parent; }

    static List<UUID> waitingFor(BizData bd, GroupData g, String companyId, String parentId, UUID asker) {
        List<UUID> l = others(bd.biz.get(companyId), asker);
        l.removeIf(x -> g.consents.contains(consentKey(companyId, x, parentId)));
        return l;
    }

    public static String join(BizData bd, CompanyData cd, GroupData g, UUID u, String companyId, long day) {
        if (!on()) return OFF;
        Biz b = bd.biz.get(companyId), p = holdingOf(bd, u);
        if (p == null) return "Found a parent company first.";
        if (b == null || b.role(u) < BizData.OWNER) return "Only an owner of a company can put it under a parent company.";
        if (b.holding) return "A parent company cannot be put under another one.";
        Biz now = parentOf(bd, cd, companyId);
        if (now != null) return b.name + " is already under " + now.name + ".";
        List<UUID> wait = waitingFor(bd, g, companyId, p.id, u);
        if (!wait.isEmpty()) {
            g.requests.put(companyId, p.id); g.askers.put(companyId, u.toString()); g.setDirty();
            return names(b, wait) + (wait.size() == 1 ? " owns part of " : " own part of ") + b.name
                    + " and must say yes first, in their own parent company screen. Then press this again.";
        }
        cd.edit(companyId).parent = p.id;
        forgetAsk(g, companyId);
        b.note("D" + day + "  " + b.nameOf(u) + " put the company under " + p.name);
        p.note("D" + day + "  " + b.name + " joined the group");
        bd.setDirty();
        return null;
    }

    public static String answer(BizData bd, GroupData g, UUID u, String companyId, String shownParent, boolean yes, long day) {
        String parent = g.requests.get(companyId);
        if (parent != null && !parent.equals(shownParent)) return "The question has changed. Read it again.";
        Biz b = bd.biz.get(companyId), p = parent == null ? null : bd.biz.get(parent);
        if (b == null || p == null) return "That question is no longer open.";
        if (!others(b, null).contains(u)) return "Only an owner or partner of " + b.name + " can answer that.";
        if (yes) g.consents.add(consentKey(companyId, u, parent));
        else forgetAsk(g, companyId);
        g.setDirty();
        b.note("D" + day + "  " + b.nameOf(u) + " said " + (yes ? "yes" : "no") + " to putting the company under " + p.name);
        bd.setDirty();
        return null;
    }

    static void forgetAsk(GroupData g, String companyId) {
        g.requests.remove(companyId);
        g.askers.remove(companyId);
        g.consents.removeIf(k -> k.startsWith(companyId + "|"));
        g.setDirty();
    }

    /** Take a company out: its owner or the parent's owner. Money, property and goods stay where they are. */
    public static String leave(BizData bd, CompanyData cd, GroupData g, UUID u, String companyId, long day) {
        Biz b = bd.biz.get(companyId), p = parentOf(bd, cd, companyId);
        if (b == null || p == null) return "That company is not under a parent company.";
        if (b.role(u) < BizData.OWNER && p.role(u) < BizData.OWNER) return "Only an owner of " + b.name + " or of " + p.name + " can take it out.";
        cd.edit(companyId).parent = null;
        forgetAsk(g, companyId);
        dropUnpaid(g, companyId);
        b.note("D" + day + "  " + b.nameOf(u) + " took the company out of " + p.name);
        p.note("D" + day + "  " + b.name + " left the group");
        bd.setDirty();
        return null;
    }

    /** Orders not yet paid are only paper: they go. Paid ones keep their goods for whoever ordered. */
    static void dropUnpaid(GroupData g, String companyId) {
        if (g.deals.values().removeIf(d -> !d.paid && (d.buyer.equals(companyId) || d.maker.equals(companyId)))) g.setDirty();
    }

    /** A company closed (parent or daughter). Daughters of a closed parent go on alone with all they have. */
    public static void closed(CompanyData cd, GroupData g, String id) {
        boolean changed = false;
        for (var i : cd.info.values()) if (id.equals(i.parent)) { i.parent = null; changed = true; }
        if (changed) cd.setDirty();
        g.requests.values().removeIf(id::equals);
        g.consents.removeIf(k -> k.startsWith(id + "|") || k.endsWith("|" + id));
        g.requests.remove(id);
        g.askers.keySet().retainAll(g.requests.keySet());
        dropUnpaid(g, id);
        g.setDirty();
    }

    /** Why this company cannot be sold to this buyer because of the group, or null. */
    public static String saleBlock(BizData bd, CompanyData cd, Biz b, UUID buyer) {
        if (b == null || !b.holding) return null;
        int n = daughters(bd, cd, b.id).size();
        if (n > 0) return "Take the companies out of " + b.name + " first (" + n + " under it).";
        if (holdingOf(bd, buyer) != null) return "The buyer already owns a parent company.";
        return null;
    }
}
