/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arms;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Saved state of the arms trade: per-player heat and records, active gun runs, and what has been delivered against today's orders. */
public final class ArmsData extends SavedData {
    public static final class Run {
        public String key = "", side = "", mode = "crate", source = "";
        public int x, z, reward;
        public long deadline, value, started;
        public boolean night;
        public final List<String> goods = new ArrayList<>();   // "id|count"
        public double expo; public int samples, patrol;
        public final Map<String, Double> terr = new HashMap<>();
        public long lastNag;
        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("key", key); t.putString("side", side); t.putString("mode", mode); t.putString("src", source);
            t.putInt("x", x); t.putInt("z", z); t.putInt("rw", reward); t.putLong("dl", deadline); t.putLong("val", value); t.putLong("st", started);
            t.putBoolean("night", night); t.putDouble("expo", expo); t.putInt("smp", samples); t.putInt("pat", patrol);
            ListTag g = new ListTag(); for (String s : goods) g.add(StringTag.valueOf(s)); t.put("goods", g);
            CompoundTag tt = new CompoundTag(); for (var e : terr.entrySet()) tt.putDouble(e.getKey(), e.getValue()); t.put("terr", tt);
            return t;
        }
        static Run load(CompoundTag t) {
            Run r = new Run();
            r.key = t.getString("key"); r.side = t.getString("side"); r.mode = t.getString("mode"); r.source = t.getString("src");
            r.x = t.getInt("x"); r.z = t.getInt("z"); r.reward = t.getInt("rw"); r.deadline = t.getLong("dl"); r.value = t.getLong("val"); r.started = t.getLong("st");
            r.night = t.getBoolean("night"); r.expo = t.getDouble("expo"); r.samples = t.getInt("smp"); r.patrol = t.getInt("pat");
            ListTag g = t.getList("goods", Tag.TAG_STRING); for (int i = 0; i < g.size(); i++) r.goods.add(g.getString(i));
            CompoundTag tt = t.getCompound("terr"); for (String k : tt.getAllKeys()) r.terr.put(k, tt.getDouble(k));
            return r;
        }
    }
    public record Hist(String side, long time) {}
    public static final class P {
        public double heat; public long heatStamp;
        public long openSold; public int runsOk, runsCaught; public long runEarned;
        public final List<Hist> hist = new ArrayList<>();
        public final List<Run> active = new ArrayList<>();
        public final Set<String> done = new HashSet<>();   // gun-run offers already delivered or lost today
        public final Map<String, Long> soldTo = new HashMap<>();   // company id -> value
        /** Heat now: cools one point a minute. */
        public double heat(long now) { return Math.max(0, heat - Math.max(0, now - heatStamp) / 1200.0); }
        public void addHeat(long now, double d) { heat = Math.min(100, heat(now) + d); heatStamp = now; }
    }

    public final Map<UUID, P> players = new HashMap<>();
    public final Map<String, Integer> delivered = new HashMap<>();
    public P of(UUID id) { return players.computeIfAbsent(id, k -> new P()); }

    public static ArmsData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ArmsData::new, ArmsData::load, null), "indcomplex_arms");
    }

    static ArmsData load(CompoundTag t, HolderLookup.Provider r) {
        ArmsData d = new ArmsData();
        CompoundTag dl = t.getCompound("delivered"); for (String k : dl.getAllKeys()) d.delivered.put(k, dl.getInt(k));
        CompoundTag pl = t.getCompound("players");
        for (String k : pl.getAllKeys()) {
            CompoundTag c = pl.getCompound(k); P p = new P();
            p.heat = c.getDouble("heat"); p.heatStamp = c.getLong("hs"); p.openSold = c.getLong("open"); p.runsOk = c.getInt("ok"); p.runsCaught = c.getInt("caught"); p.runEarned = c.getLong("earned");
            ListTag h = c.getList("hist", Tag.TAG_COMPOUND); for (int i = 0; i < h.size(); i++) p.hist.add(new Hist(h.getCompound(i).getString("s"), h.getCompound(i).getLong("t")));
            ListTag a = c.getList("active", Tag.TAG_COMPOUND); for (int i = 0; i < a.size(); i++) p.active.add(Run.load(a.getCompound(i)));
            ListTag dn = c.getList("done", Tag.TAG_STRING); for (int i = 0; i < dn.size(); i++) p.done.add(dn.getString(i));
            CompoundTag s = c.getCompound("soldTo"); for (String n : s.getAllKeys()) p.soldTo.put(n, s.getLong(n));
            try { d.players.put(UUID.fromString(k), p); } catch (IllegalArgumentException ignored) {}
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        CompoundTag dl = new CompoundTag(); for (var e : delivered.entrySet()) dl.putInt(e.getKey(), e.getValue()); t.put("delivered", dl);
        CompoundTag pl = new CompoundTag();
        for (var e : players.entrySet()) {
            P p = e.getValue(); CompoundTag c = new CompoundTag();
            c.putDouble("heat", p.heat); c.putLong("hs", p.heatStamp); c.putLong("open", p.openSold); c.putInt("ok", p.runsOk); c.putInt("caught", p.runsCaught); c.putLong("earned", p.runEarned);
            ListTag h = new ListTag(); for (Hist x : p.hist) { CompoundTag q = new CompoundTag(); q.putString("s", x.side()); q.putLong("t", x.time()); h.add(q); } c.put("hist", h);
            ListTag a = new ListTag(); for (Run x : p.active) a.add(x.save()); c.put("active", a);
            ListTag dn = new ListTag(); for (String x : p.done) dn.add(StringTag.valueOf(x)); c.put("done", dn);
            CompoundTag s = new CompoundTag(); for (var x : p.soldTo.entrySet()) s.putLong(x.getKey(), x.getValue()); c.put("soldTo", s);
            pl.put(e.getKey().toString(), c);
        }
        t.put("players", pl);
        return t;
    }
}
