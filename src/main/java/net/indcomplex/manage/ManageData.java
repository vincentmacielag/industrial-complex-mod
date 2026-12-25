/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ManageData extends SavedData {
    public static final long DEFAULT_LIMIT = 25_000;

    public static final class Hire {
        public int id, owed, warned;
        public String role = "", name = "";
        public long lastDay = -1;
    }

    /** A timed job of one hired person (driver load, courier run). left = work ticks still to do. */
    public static final class Run {
        public String kind = "", title = "", key = "", note = "";
        public int hire, vehicle;
        public long left, pay, deposit;
    }

    public static final class Account {
        public final List<Hire> staff = new ArrayList<>();
        public final List<Run> runs = new ArrayList<>();
        public boolean auto = true;
        /** Away.java: day wages run up in dollar-ticks, ticks since the last payment, and what the next login is told. */
        public long accrued, awayTicks, awayTotal, awayIn, awayWages;
        /** what quiet (away) work changed the balance by; the day that began while away and its day wages */
        public long awayNet, newDay = -1, newDayWage;
        public boolean waiting;
        public final List<String> why = new ArrayList<>();
        public long limit = DEFAULT_LIMIT, spentDay = -1, spent;
        public final List<String> log = new ArrayList<>();
        public String owner = "";
    }

    public int nextId = 1;
    public final Map<String, Account> accounts = new LinkedHashMap<>();
    /** contract id -> the account whose manager took it */
    public final Map<Integer, String> contracts = new LinkedHashMap<>();
    /** orders of {@link #contracts} the player accepted himself: paid to that account, no manager's part */
    public final java.util.Set<Integer> own = new java.util.LinkedHashSet<>();
    /** cargo job id -> "account|commission", paid when the trip is over */
    public final Map<Integer, String> trips = new LinkedHashMap<>();
    /** "bizId|day|n" of a company order -> the robot order making it */
    public final Map<String, Integer> made = new LinkedHashMap<>();
    /** account -> where its robots last put finished company orders (the shipping crate) */
    public final Map<String, Long> crates = new LinkedHashMap<>();

    public static ManageData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ManageData::new, ManageData::load, null), "indc_manage");
    }

    public Account of(String account) { return accounts.computeIfAbsent(account, k -> new Account()); }
    public Account peek(String account) { Account a = accounts.get(account); return a == null ? new Account() : a; }

    public void log(String account, String line) {
        List<String> l = of(account).log;
        l.add(0, line);
        while (l.size() > 10) l.remove(l.size() - 1);
        setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        tag.putInt("next", nextId);
        ListTag all = new ListTag();
        accounts.forEach((key, a) -> {
            CompoundTag c = new CompoundTag();
            c.putString("account", key);
            c.putBoolean("auto", a.auto);
            c.putLong("limit", a.limit);
            c.putLong("spentDay", a.spentDay);
            c.putLong("spent", a.spent);
            ListTag st = new ListTag();
            for (Hire h : a.staff) {
                CompoundTag x = new CompoundTag();
                x.putInt("id", h.id); x.putString("role", h.role); x.putString("name", h.name);
                x.putLong("lastDay", h.lastDay); x.putInt("owed", h.owed); x.putInt("warned", h.warned);
                st.add(x);
            }
            c.put("staff", st);
            ListTag runs = new ListTag();
            for (Run r : a.runs) {
                CompoundTag x = new CompoundTag();
                x.putString("kind", r.kind); x.putString("title", r.title); x.putString("key", r.key); x.putString("note", r.note);
                x.putInt("hire", r.hire); x.putInt("vehicle", r.vehicle);
                x.putLong("left", r.left); x.putLong("pay", r.pay); x.putLong("deposit", r.deposit);
                runs.add(x);
            }
            c.put("runs", runs);
            ListTag log = new ListTag();
            for (String s : a.log) log.add(net.minecraft.nbt.StringTag.valueOf(s));
            c.put("log", log);
            c.putString("owner", a.owner);
            c.putLong("accrued", a.accrued); c.putLong("awayTicks", a.awayTicks); c.putLong("awayTotal", a.awayTotal);
            c.putLong("awayIn", a.awayIn); c.putLong("awayWages", a.awayWages); c.putBoolean("waiting", a.waiting);
            c.putLong("awayNet", a.awayNet); c.putLong("newDay", a.newDay); c.putLong("newDayWage", a.newDayWage);
            ListTag why = new ListTag();
            for (String s : a.why) why.add(net.minecraft.nbt.StringTag.valueOf(s));
            c.put("why", why);
            all.add(c);
        });
        tag.put("accounts", all);
        CompoundTag con = new CompoundTag(), tr = new CompoundTag();
        contracts.forEach((k, v) -> con.putString(String.valueOf(k), v));
        trips.forEach((k, v) -> tr.putString(String.valueOf(k), v));
        tag.put("contracts", con);
        tag.put("trips", tr);
        CompoundTag md = new CompoundTag(), cr = new CompoundTag();
        made.forEach(md::putInt);
        crates.forEach(cr::putLong);
        tag.put("made", md);
        tag.put("crates", cr);
        tag.putIntArray("own", own.stream().mapToInt(Integer::intValue).toArray());
        return tag;
    }

    static ManageData load(CompoundTag tag, HolderLookup.Provider reg) {
        ManageData d = new ManageData();
        d.nextId = Math.max(1, tag.getInt("next"));
        for (Tag t : tag.getList("accounts", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Account a = d.of(c.getString("account"));
            a.auto = c.getBoolean("auto"); a.limit = c.getLong("limit"); a.spentDay = c.getLong("spentDay"); a.spent = c.getLong("spent");
            for (Tag s : c.getList("staff", Tag.TAG_COMPOUND)) {
                CompoundTag x = (CompoundTag) s;
                Hire h = new Hire();
                h.id = x.getInt("id"); h.role = x.getString("role"); h.name = x.getString("name");
                h.lastDay = x.getLong("lastDay"); h.owed = x.getInt("owed"); h.warned = x.getInt("warned");
                a.staff.add(h);
            }
            for (Tag s : c.getList("runs", Tag.TAG_COMPOUND)) {
                CompoundTag x = (CompoundTag) s;
                Run r = new Run();
                r.kind = x.getString("kind"); r.title = x.getString("title"); r.key = x.getString("key"); r.note = x.getString("note");
                r.hire = x.getInt("hire"); r.vehicle = x.getInt("vehicle");
                r.left = x.getLong("left"); r.pay = x.getLong("pay"); r.deposit = x.getLong("deposit");
                a.runs.add(r);
            }
            for (Tag s : c.getList("log", Tag.TAG_STRING)) a.log.add(s.getAsString());
            a.owner = c.getString("owner");
            a.accrued = c.getLong("accrued"); a.awayTicks = c.getLong("awayTicks"); a.awayTotal = c.getLong("awayTotal");
            a.awayIn = c.getLong("awayIn"); a.awayWages = c.getLong("awayWages"); a.waiting = c.getBoolean("waiting");
            a.awayNet = c.getLong("awayNet"); a.newDay = c.getLong("newDay"); a.newDayWage = c.getLong("newDayWage");
            for (Tag s : c.getList("why", Tag.TAG_STRING)) a.why.add(s.getAsString());
        }
        CompoundTag con = tag.getCompound("contracts"), tr = tag.getCompound("trips");
        for (String k : con.getAllKeys()) d.contracts.put(Integer.parseInt(k), con.getString(k));
        for (String k : tr.getAllKeys()) d.trips.put(Integer.parseInt(k), tr.getString(k));
        for (int id : tag.getIntArray("own")) d.own.add(id);
        CompoundTag md = tag.getCompound("made"), cr = tag.getCompound("crates");
        for (String k : md.getAllKeys()) d.made.put(k, md.getInt(k));
        for (String k : cr.getAllKeys()) d.crates.put(k, cr.getLong(k));
        return d;
    }
}
