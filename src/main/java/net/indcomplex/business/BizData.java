/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.business;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** All businesses (shared money account, members, history). Saved with the world. */
public final class BizData extends SavedData {
    public static final int EMPLOYEE = 0, PARTNER = 1, OWNER = 2;
    public static final String[] ROLE = {"Employee", "Partner", "Owner"};
    public static final int LOG_MAX = 200;
    public static final int BOOK_WEEKS = 8;
    public static final List<String> BOOK_LINES = List.of("sales", "contracts", "orders", "spending", "paid in", "taken out", "transfers", "payouts");

    public static final class Biz {
        public String id = "", name = "";
        public int color = 0x2563EB;
        public long balance;
        public boolean incomeToBiz = true;           // contract money / shop sales go to the business account while "paying as company"
        public long empLimit = 500;                   // most an employee may spend in one purchase
        public final LinkedHashMap<UUID, Integer> members = new LinkedHashMap<>();
        public final Map<UUID, String> names = new HashMap<>();
        public final List<String> log = new ArrayList<>();
        public final Map<UUID, Integer> share = new HashMap<>();   // signed profit shares (percent); 0/absent = hired hand
        public final Map<UUID, Long> limit = new HashMap<>();      // partner spending limit per purchase (0 = none)
        public boolean weekly;                                     // pay profit out by share every 7 days
        public long startTotal, lastPayDay;
        public boolean holding;
        public long todayDay = -1, today;
        public final Map<String, Long> books = new LinkedHashMap<>();
        public void book(long day, String line, long amt) {
            if (amt == 0) return;
            if (day != todayDay) { todayDay = day; today = 0; }
            if (line.equals("sales") || line.equals("contracts") || line.equals("orders")) today += amt; else if (line.equals("spending")) today -= amt;
            long week = day / 7;
            books.merge(week + "|" + line, amt, Long::sum);
            books.merge("all|" + line, amt, Long::sum);
            books.keySet().removeIf(k -> !k.startsWith("all|") && Long.parseLong(k.substring(0, k.indexOf('|'))) <= week - BOOK_WEEKS);
        }
        public void note(String line) { if (net.indcomplex.manage.Away.quiet) return; log.add(0, line); while (log.size() > LOG_MAX) log.remove(log.size() - 1); }
        public int role(UUID u) { return members.getOrDefault(u, -1); }
        public String nameOf(UUID u) { return names.getOrDefault(u, "?"); }
    }

    /** A Partnership Agreement waiting for signatures. Start money of those who signed is held here (escrow). */
    public static final class Draft {
        public String id = "", name = "";
        public int color = 0x2563EB;
        public UUID proposer;
        public boolean weekly;
        public long day;
        public final List<Part> parts = new ArrayList<>();
        public long fee;                                           // founding fee held until it opens
        public String amend = "";                                  // business id when this paper changes an existing business
        public static final class Part { public UUID u; public String name = ""; public int share; public long start, limit; public boolean signed, nw; public long escrow; }
        public Part part(UUID u) { for (Part p : parts) if (p.u.equals(u)) return p; return null; }
        public boolean all() { for (Part p : parts) if (!p.signed) return false; return true; }
    }
    public final Map<String, Draft> drafts = new LinkedHashMap<>();
    public final Map<String, Biz> biz = new LinkedHashMap<>();
    public final Map<UUID, String> memberOf = new HashMap<>();     // player -> the SELECTED business (every screen acts on it); a player can be in several
    public final Map<UUID, String> payAs = new HashMap<>();        // player -> business id (when paying as the business)
    public final Map<UUID, List<String>> invites = new HashMap<>();
    public final Map<UUID, List<CompoundTag>> owed = new HashMap<>();   // signed copies / certificates waiting for an offline partner
    public int nextId = 1;
    public long sunk;                                              // founding fees destroyed (for the money check)

    // ------------------------------------------------------------------ several companies per player
    public static final int MAX_PER_PLAYER = 5;

    /** Every business that lists this player as a member, oldest first. */
    public List<Biz> of(UUID u) { List<Biz> l = new ArrayList<>(); for (Biz b : biz.values()) if (b.members.containsKey(u)) l.add(b); return l; }
    public boolean inBiz(UUID u, String id) { Biz b = id == null ? null : biz.get(id); return b != null && b.members.containsKey(u); }
    public boolean full(UUID u) { return of(u).stream().filter(b -> !b.holding).count() >= MAX_PER_PLAYER; }
    /** True when some company holds both players. */
    public boolean together(UUID a, UUID b) { for (Biz x : biz.values()) if (x.members.containsKey(a) && x.members.containsKey(b)) return true; return false; }
    /** Keep the selection valid after a player left or a company closed. */
    public void reselect(UUID u) {
        if (inBiz(u, memberOf.get(u))) return;
        List<Biz> l = of(u);
        if (l.isEmpty()) memberOf.remove(u); else memberOf.put(u, l.get(0).id);
    }

    public static BizData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(BizData::new, BizData::load, null), "indc_business");
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        tag.putInt("next", nextId); tag.putLong("sunk", sunk);
        ListTag bl = new ListTag();
        for (Biz b : biz.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", b.id); c.putString("name", b.name); c.putInt("col", b.color); c.putLong("bal", b.balance);
            c.putBoolean("inc", b.incomeToBiz); c.putLong("lim", b.empLimit);
            c.putBoolean("weekly", b.weekly); c.putLong("startTotal", b.startTotal); c.putLong("lastPay", b.lastPayDay);
            if (b.holding) c.putBoolean("holding", true);
            if (b.todayDay >= 0) { c.putLong("tday", b.todayDay); c.putLong("tres", b.today); }
            ListTag sh = new ListTag();
            for (var e : b.share.entrySet()) { CompoundTag s = new CompoundTag(); s.putUUID("u", e.getKey()); s.putInt("s", e.getValue()); s.putLong("l", b.limit.getOrDefault(e.getKey(), 0L)); sh.add(s); }
            c.put("shares", sh);
            ListTag ml = new ListTag();
            for (var e : b.members.entrySet()) {
                CompoundTag m = new CompoundTag(); m.putUUID("u", e.getKey()); m.putInt("r", e.getValue()); m.putString("n", b.nameOf(e.getKey())); ml.add(m);
            }
            c.put("members", ml);
            ListTag ll = new ListTag(); for (String s : b.log) ll.add(StringTag.valueOf(s)); c.put("log", ll);
            if (!b.books.isEmpty()) { CompoundTag bk = new CompoundTag(); for (var e : b.books.entrySet()) bk.putLong(e.getKey(), e.getValue()); c.put("books", bk); }
            bl.add(c);
        }
        tag.put("biz", bl);
        ListTag dl = new ListTag();
        for (Draft dr : drafts.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", dr.id); c.putString("name", dr.name); c.putInt("col", dr.color); c.putUUID("pro", dr.proposer);
            c.putBoolean("weekly", dr.weekly); c.putLong("day", dr.day); c.putLong("fee", dr.fee); c.putString("am", dr.amend);
            ListTag pl = new ListTag();
            for (Draft.Part p : dr.parts) {
                CompoundTag q = new CompoundTag(); q.putUUID("u", p.u); q.putString("n", p.name); q.putInt("s", p.share); q.putLong("st", p.start);
                q.putLong("l", p.limit); q.putBoolean("sg", p.signed); q.putBoolean("nw", p.nw); q.putLong("e", p.escrow); pl.add(q);
            }
            c.put("parts", pl); dl.add(c);
        }
        tag.put("drafts", dl);
        ListTag pa = new ListTag();
        for (var e : payAs.entrySet()) { CompoundTag c = new CompoundTag(); c.putUUID("u", e.getKey()); c.putString("b", e.getValue()); pa.add(c); }
        tag.put("payAs", pa);
        ListTag ac = new ListTag();
        for (var e : memberOf.entrySet()) { CompoundTag c = new CompoundTag(); c.putUUID("u", e.getKey()); c.putString("b", e.getValue()); ac.add(c); }
        tag.put("active", ac);
        ListTag iv = new ListTag();
        for (var e : invites.entrySet()) for (String b : e.getValue()) { CompoundTag c = new CompoundTag(); c.putUUID("u", e.getKey()); c.putString("b", b); iv.add(c); }
        tag.put("invites", iv);
        ListTag ow = new ListTag();
        for (var e : owed.entrySet()) for (CompoundTag c : e.getValue()) { CompoundTag x = c.copy(); x.putUUID("u", e.getKey()); ow.add(x); }
        tag.put("owed", ow);
        return tag;
    }

    public static BizData load(CompoundTag tag, HolderLookup.Provider reg) {
        BizData d = new BizData();
        d.nextId = Math.max(1, tag.getInt("next")); d.sunk = tag.getLong("sunk");
        for (Tag t : tag.getList("biz", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Biz b = new Biz();
            b.id = c.getString("id"); b.name = c.getString("name"); b.color = c.getInt("col"); b.balance = c.getLong("bal");
            b.incomeToBiz = !c.contains("inc") || c.getBoolean("inc"); b.empLimit = c.contains("lim") ? c.getLong("lim") : 500;
            b.weekly = c.getBoolean("weekly"); b.startTotal = c.getLong("startTotal"); b.lastPayDay = c.getLong("lastPay");
            b.holding = c.getBoolean("holding");
            if (c.contains("tday")) { b.todayDay = c.getLong("tday"); b.today = c.getLong("tres"); }
            for (Tag st : c.getList("shares", Tag.TAG_COMPOUND)) { CompoundTag s = (CompoundTag) st; b.share.put(s.getUUID("u"), s.getInt("s")); b.limit.put(s.getUUID("u"), s.getLong("l")); }
            for (Tag mt : c.getList("members", Tag.TAG_COMPOUND)) {
                CompoundTag m = (CompoundTag) mt;
                UUID u = m.getUUID("u");
                b.members.put(u, m.getInt("r")); b.names.put(u, m.getString("n")); d.memberOf.putIfAbsent(u, b.id);
            }
            for (Tag lt : c.getList("log", Tag.TAG_STRING)) b.log.add(lt.getAsString());
            CompoundTag bk = c.getCompound("books");
            for (String k : bk.getAllKeys()) b.books.put(k, bk.getLong(k));
            d.biz.put(b.id, b);
        }
        for (Tag t : tag.getList("drafts", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t; Draft dr = new Draft();
            dr.id = c.getString("id"); dr.name = c.getString("name"); dr.color = c.getInt("col"); dr.proposer = c.getUUID("pro");
            dr.weekly = c.getBoolean("weekly"); dr.day = c.getLong("day"); dr.fee = c.getLong("fee"); dr.amend = c.getString("am");
            for (Tag pt : c.getList("parts", Tag.TAG_COMPOUND)) {
                CompoundTag q = (CompoundTag) pt; Draft.Part p = new Draft.Part();
                p.u = q.getUUID("u"); p.name = q.getString("n"); p.share = q.getInt("s"); p.start = q.getLong("st"); p.limit = q.getLong("l"); p.signed = q.getBoolean("sg"); p.nw = q.getBoolean("nw"); p.escrow = q.getLong("e");
                dr.parts.add(p);
            }
            d.drafts.put(dr.id, dr);
        }
        for (Tag t : tag.getList("payAs", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) t; d.payAs.put(c.getUUID("u"), c.getString("b")); }
        for (Tag t : tag.getList("active", Tag.TAG_COMPOUND)) {   // an older save has no list: its players are in one company, which is selected
            CompoundTag c = (CompoundTag) t; if (d.inBiz(c.getUUID("u"), c.getString("b"))) d.memberOf.put(c.getUUID("u"), c.getString("b"));
        }
        for (Tag t : tag.getList("invites", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) t; d.invites.computeIfAbsent(c.getUUID("u"), k -> new ArrayList<>()).add(c.getString("b")); }
        for (Tag t : tag.getList("owed", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) t; d.owed.computeIfAbsent(c.getUUID("u"), k -> new ArrayList<>()).add(c); }
        return d;
    }
}
