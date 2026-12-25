/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Saved state of the underworld: faction sites, per-player standing / heat / discovered sites / jobs. */
public final class UwData extends SavedData {
    public static final class Crate { public long pos; public boolean cash; public boolean looted; }
    public static final class Site {
        public int id; public String faction = ""; public int tier = 1; public String kind = "stash_house"; public long centre; public int radius = 9;
        public long goodsPot, cashPot; public long nextRestock; public String name = ""; public int guards = 3; public boolean city = true;
        public final List<Crate> crates = new ArrayList<>();
        /** guard posts of a hand-drawn template (world positions) */
        public final List<Long> posts = new ArrayList<>();
        public BlockPos pos() { return BlockPos.of(centre); }
        public int goodsCrates() { int n = 0; for (Crate c : crates) if (!c.cash) n++; return Math.max(1, n); }
        public int cashCrates() { int n = 0; for (Crate c : crates) if (c.cash) n++; return Math.max(1, n); }
    }
    public final List<Site> sites = new ArrayList<>();
    public final Set<String> retro = new HashSet<>();
    private int nextId = 1;
    final Map<UUID, Map<String, Integer>> standing = new HashMap<>();
    final Map<UUID, Map<String, Integer>> heat = new HashMap<>();
    final Map<UUID, Set<Integer>> known = new HashMap<>();
    /** job: faction, target faction, deadline game time, reward */
    final Map<UUID, CompoundTag> jobs = new HashMap<>();

    public static UwData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(UwData::new, UwData::load, null), "indc_underworld");
    }
    public int newId() { return nextId++; }
    public Site site(int id) { for (Site s : sites) if (s.id == id) return s; return null; }
    public Site siteNear(BlockPos p, int r) {
        Site b = null; double bd = (double) r * r;
        for (Site s : sites) { BlockPos c = s.pos(); double dx = c.getX() - p.getX(), dz = c.getZ() - p.getZ(); double d = dx * dx + dz * dz; if (d <= bd && Math.abs(c.getY() - p.getY()) < 24) { bd = d; b = s; } }
        return b;
    }
    public Site siteOfCrate(BlockPos p) { long k = p.asLong(); for (Site s : sites) for (Crate c : s.crates) if (c.pos == k) return s; return null; }
    public Crate crateAt(Site s, BlockPos p) { long k = p.asLong(); for (Crate c : s.crates) if (c.pos == k) return c; return null; }

    // ---- per player
    public int stored(UUID u, String f) { return standing.getOrDefault(u, Map.of()).getOrDefault(f, 0); }
    public void setStored(UUID u, String f, int v) { standing.computeIfAbsent(u, k -> new HashMap<>()).put(f, Fac.clamp(v)); setDirty(); }
    public int heat(UUID u, String f) { return heat.getOrDefault(u, Map.of()).getOrDefault(f, 0); }
    public void setHeat(UUID u, String f, int v) { heat.computeIfAbsent(u, k -> new HashMap<>()).put(f, Math.max(0, Math.min(100, v))); setDirty(); }
    public Set<Integer> known(UUID u) { return known.computeIfAbsent(u, k -> new TreeSet<>()); }
    public CompoundTag job(UUID u) { return jobs.get(u); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag sl = new ListTag();
        for (Site s : sites) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", s.id); c.putString("f", s.faction); c.putInt("t", s.tier); c.putString("k", s.kind); c.putLong("c", s.centre); c.putInt("r", s.radius);
            c.putLong("gp", s.goodsPot); c.putLong("cp", s.cashPot); c.putLong("nr", s.nextRestock); c.putString("n", s.name); c.putInt("g", s.guards); c.putBoolean("city", s.city);
            ListTag cl = new ListTag();
            for (Crate x : s.crates) { CompoundTag q = new CompoundTag(); q.putLong("p", x.pos); q.putBoolean("cash", x.cash); q.putBoolean("l", x.looted); cl.add(q); }
            c.put("cr", cl); c.putLongArray("gposts", s.posts.stream().mapToLong(i -> i).toArray()); sl.add(c);
        }
        t.put("sites", sl);
        ListTag rl = new ListTag(); for (String r : retro) { CompoundTag c = new CompoundTag(); c.putString("k", r); rl.add(c); } t.put("retro", rl);
        t.putInt("next", nextId);
        ListTag pl = new ListTag();
        Set<UUID> all = new HashSet<>(standing.keySet()); all.addAll(heat.keySet()); all.addAll(known.keySet()); all.addAll(jobs.keySet());
        for (UUID u : all) {
            CompoundTag c = new CompoundTag(); c.putUUID("u", u);
            CompoundTag st = new CompoundTag(); for (var e : standing.getOrDefault(u, Map.of()).entrySet()) st.putInt(e.getKey(), e.getValue()); c.put("st", st);
            CompoundTag ht = new CompoundTag(); for (var e : heat.getOrDefault(u, Map.of()).entrySet()) ht.putInt(e.getKey(), e.getValue()); c.put("ht", ht);
            c.putIntArray("kn", known.getOrDefault(u, Set.of()).stream().mapToInt(i -> i).toArray());
            if (jobs.containsKey(u)) c.put("job", jobs.get(u));
            pl.add(c);
        }
        t.put("players", pl);
        return t;
    }
    public static UwData load(CompoundTag t, HolderLookup.Provider reg) {
        UwData d = new UwData();
        for (Tag x : t.getList("sites", 10)) {
            CompoundTag c = (CompoundTag) x; Site s = new Site();
            s.id = c.getInt("id"); s.faction = c.getString("f"); s.tier = c.getInt("t"); s.kind = c.getString("k"); s.centre = c.getLong("c"); s.radius = c.getInt("r");
            s.goodsPot = c.getLong("gp"); s.cashPot = c.getLong("cp"); s.nextRestock = c.getLong("nr"); s.name = c.getString("n"); s.guards = c.getInt("g"); s.city = c.getBoolean("city");
            for (Tag y : c.getList("cr", 10)) { CompoundTag q = (CompoundTag) y; Crate k = new Crate(); k.pos = q.getLong("p"); k.cash = q.getBoolean("cash"); k.looted = q.getBoolean("l"); s.crates.add(k); }
            for (long q : c.getLongArray("gposts")) s.posts.add(q);
            d.sites.add(s);
        }
        for (Tag x : t.getList("retro", 10)) d.retro.add(((CompoundTag) x).getString("k"));
        d.nextId = Math.max(1, t.getInt("next"));
        for (Tag x : t.getList("players", 10)) {
            CompoundTag c = (CompoundTag) x; UUID u = c.getUUID("u");
            Map<String, Integer> st = new HashMap<>(); CompoundTag a = c.getCompound("st"); for (String k : a.getAllKeys()) st.put(k, a.getInt(k)); d.standing.put(u, st);
            Map<String, Integer> ht = new HashMap<>(); CompoundTag b = c.getCompound("ht"); for (String k : b.getAllKeys()) ht.put(k, b.getInt(k)); d.heat.put(u, ht);
            Set<Integer> kn = new TreeSet<>(); for (int i : c.getIntArray("kn")) kn.add(i); d.known.put(u, kn);
            if (c.contains("job")) d.jobs.put(u, c.getCompound("job"));
        }
        return d;
    }
}
