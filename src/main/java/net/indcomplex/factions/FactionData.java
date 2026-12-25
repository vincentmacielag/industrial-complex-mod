/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Persistent faction state: standing per player, where the capitals/outposts are, the current war, done contracts. */
public final class FactionData extends SavedData {
    public record Site(String nation, boolean capital, int x, int y, int z, String name) {}
    public final Map<UUID, Map<String, Integer>> standing = new HashMap<>();
    public final List<Site> sites = new ArrayList<>();
    public final Map<UUID, Set<String>> done = new HashMap<>();
    public String warA = "", warB = "";
    public long warEnd, nextWarCheck;
    public boolean built;
    public final Map<String, int[]> gates = new HashMap<>();
    public ListTag fleet = new ListTag();
    public ListTag pending = new ListTag();

    public static FactionData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new SavedData.Factory<>(FactionData::new, FactionData::load, null), "indcomplex_factions");
    }
    public boolean atWar() { return !warA.isEmpty(); }
    public boolean warBetween(String a, String b) { return atWar() && ((warA.equals(a) && warB.equals(b)) || (warA.equals(b) && warB.equals(a))); }
    /** Who is this nation's current enemy: the war opponent, else its rival. */
    public String enemyOf(String n) {
        if (atWar()) { if (warA.equals(n)) return warB; if (warB.equals(n)) return warA; }
        Nation x = Nation.get(n);
        return x == null ? "" : x.rival();
    }
    public int getStanding(UUID p, String nation) {
        Map<String, Integer> m = standing.get(p);
        if (m != null && m.containsKey(nation)) return m.get(nation);
        Nation n = Nation.get(nation);
        return n == null ? 0 : n.startStanding();
    }
    public int addStanding(UUID p, String nation, int delta) {
        int v = Math.max(-100, Math.min(100, getStanding(p, nation) + delta));
        standing.computeIfAbsent(p, k -> new HashMap<>()).put(nation, v);
        setDirty();
        return v;
    }
    public void setStanding(UUID p, String nation, int v) { standing.computeIfAbsent(p, k -> new HashMap<>()).put(nation, Math.max(-100, Math.min(100, v))); setDirty(); }
    public Site capital(String nation) { for (Site s : sites) if (s.capital && s.nation.equals(nation)) return s; return null; }
    public void add(Site s) { for (Site o : sites) if (o.nation.equals(s.nation) && o.capital == s.capital && Math.abs(o.x - s.x) < 20 && Math.abs(o.z - s.z) < 20) return; sites.add(s); setDirty(); }

    /** Nation whose territory covers this block column, or null (also null near the spawn town). */
    public String territoryAt(int x, int z, BlockPos town) {
        if (town != null) { long dx = x - town.getX(), dz = z - town.getZ(); long r = FactionConfig.SAFE_RADIUS.get(); if (dx * dx + dz * dz < r * r) return null; }
        if (net.indcomplex.map.NationMap.mapMode) return net.indcomplex.map.NationMap.get().nationAt(x, z);
        String best = null; double bd = Double.MAX_VALUE;
        for (Site s : sites) {
            double d = Math.sqrt((double) (x - s.x) * (x - s.x) + (double) (z - s.z) * (z - s.z));
            int r = s.capital ? FactionConfig.TERRITORY_CAPITAL.get() : FactionConfig.TERRITORY_OUTPOST.get();
            if (d <= r && d < bd) { bd = d; best = s.nation; }
        }
        return best;
    }

    static FactionData load(CompoundTag t, HolderLookup.Provider r) {
        FactionData d = new FactionData();
        d.warA = t.getString("warA"); d.warB = t.getString("warB"); d.warEnd = t.getLong("warEnd"); d.nextWarCheck = t.getLong("nextWar"); d.built = t.getBoolean("built"); d.pending = t.getList("pending", Tag.TAG_COMPOUND); d.fleet = t.getList("fleet", Tag.TAG_COMPOUND);
        CompoundTag st = t.getCompound("standing");
        for (String k : st.getAllKeys()) { CompoundTag m = st.getCompound(k); Map<String, Integer> mm = new HashMap<>(); for (String n : m.getAllKeys()) mm.put(n, m.getInt(n)); d.standing.put(UUID.fromString(k), mm); }
        ListTag l = t.getList("sites", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) { CompoundTag c = l.getCompound(i); d.sites.add(new Site(c.getString("n"), c.getBoolean("cap"), c.getInt("x"), c.getInt("y"), c.getInt("z"), c.getString("name"))); }
        CompoundTag gt = t.getCompound("gates");
        for (String k : gt.getAllKeys()) d.gates.put(k, gt.getIntArray(k));
        CompoundTag dn = t.getCompound("done");
        for (String k : dn.getAllKeys()) { Set<String> s = new HashSet<>(); ListTag ll = dn.getList(k, Tag.TAG_STRING); for (int i = 0; i < ll.size(); i++) s.add(ll.getString(i)); d.done.put(UUID.fromString(k), s); }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        t.putString("warA", warA); t.putString("warB", warB); t.putLong("warEnd", warEnd); t.putLong("nextWar", nextWarCheck); t.putBoolean("built", built); t.put("pending", pending); t.put("fleet", fleet);
        CompoundTag st = new CompoundTag();
        for (var e : standing.entrySet()) { CompoundTag m = new CompoundTag(); for (var x : e.getValue().entrySet()) m.putInt(x.getKey(), x.getValue()); st.put(e.getKey().toString(), m); }
        t.put("standing", st);
        ListTag l = new ListTag();
        for (Site s : sites) { CompoundTag c = new CompoundTag(); c.putString("n", s.nation); c.putBoolean("cap", s.capital); c.putInt("x", s.x); c.putInt("y", s.y); c.putInt("z", s.z); c.putString("name", s.name); l.add(c); }
        t.put("sites", l);
        CompoundTag gt = new CompoundTag();
        for (var e : gates.entrySet()) gt.putIntArray(e.getKey(), e.getValue());
        t.put("gates", gt);
        CompoundTag dn = new CompoundTag();
        for (var e : done.entrySet()) { ListTag ll = new ListTag(); for (String s : e.getValue()) ll.add(net.minecraft.nbt.StringTag.valueOf(s)); dn.put(e.getKey().toString(), ll); }
        t.put("done", dn);
        return t;
    }
}
