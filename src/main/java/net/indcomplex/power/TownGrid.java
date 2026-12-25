/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/**
 * Town power. A nation town with a substation lot only has its civic lamps lit while the substation is up. A town with no substation stays powered.
 * Blowing up or sabotaging the substation's control panel is a blackout of about 10 minutes; a repair crew then brings it back. Nothing but the lamps stops.
 */
public final class TownGrid extends SavedData {
    public static final long BLACKOUT = 12000L;      // 10 minutes
    public static final class Sub {
        public BlockPos panel; public String nation = ""; public long until;   // until > 0 = blackout until that game time
    }
    private final List<Sub> subs = new ArrayList<>();
    /** Bumped on every blackout start/end: lets PowerGrid sweep the lamps once. */
    public static volatile int version = 0;

    public static TownGrid get(ServerLevel l) { return l.getDataStorage().computeIfAbsent(new Factory<>(TownGrid::new, TownGrid::load), "indcomplex_towngrid"); }

    public synchronized List<Sub> subs() { return new ArrayList<>(subs); }
    public synchronized Sub add(BlockPos panel, String nation) {
        for (Sub s : subs) if (s.panel.equals(panel)) { s.nation = nation == null ? "" : nation; setDirty(); return s; }
        Sub s = new Sub(); s.panel = panel.immutable(); s.nation = nation == null ? "" : nation; subs.add(s); setDirty(); return s;
    }
    public synchronized Sub at(BlockPos panel) { for (Sub s : subs) if (s.panel.equals(panel)) return s; return null; }
    public synchronized void remove(BlockPos panel) { if (subs.removeIf(s -> s.panel.equals(panel))) setDirty(); }

    // ------------------------------------------------------------------ is the town lit?
    private static final Map<Long, String> NATION_CACHE = new HashMap<>();
    private static long cacheDay = -1;
    private int nationHash = 0;
    static void clearCache() { NATION_CACHE.clear(); }
    static String nationOf(ServerLevel l, BlockPos pos) {
        long now = l.getGameTime();
        if (now / 200 != cacheDay) { NATION_CACHE.clear(); cacheDay = now / 200; }
        long k = new net.minecraft.world.level.ChunkPos(pos).toLong();
        String n = NATION_CACHE.get(k);
        if (n == null) { String r = Hooks.nationAt.at(l, pos); n = r == null ? "" : r; NATION_CACHE.put(k, n); }
        return n;
    }
    /** Is the town grid up at pos? True unless pos belongs to a town whose every substation is in blackout. */
    // ------------------------------------------------------------------ emergency zones (hospital, bank, station): every second lamp keeps burning in a blackout
    private final List<int[]> zones = new ArrayList<>();
    /** Builders of hospital/bank/station lots call this with the building's footprint. Persisted. */
    public static synchronized void addEmergencyZone(ServerLevel l, BlockPos a, BlockPos b) {
        TownGrid g = get(l); int[] z = {Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())};
        for (int[] o : g.zones) if (Arrays.equals(o, z)) return;
        g.zones.add(z); g.setDirty(); version++;
    }
    static boolean emergency(ServerLevel l, BlockPos p) {
        TownGrid g = get(l);
        long h = p.asLong() * 0x9E3779B97F4A7C15L; if (Math.floorMod(h >>> 33, 6) == 0) return true;   // battery lights: every sixth lamp in town survives a blackout
        if (((h >>> 40) & 1) != 0) return false;   // about every second lamp
        synchronized (g) { for (int[] z : g.zones) if (p.getX() >= z[0] && p.getX() <= z[3] && p.getY() >= z[1] && p.getY() <= z[4] && p.getZ() >= z[2] && p.getZ() <= z[5]) return true; }
        return false;
    }
    public static boolean on(ServerLevel l, BlockPos pos) { return onRaw(l, pos) || emergency(l, pos); }
    static boolean onRaw(ServerLevel l, BlockPos pos) {
        TownGrid g = get(l);
        String nation = nationOf(l, pos);
        if (!nation.isEmpty() && !Power.nationHasPower.test(l, nation)) return false;   // the country's power plant is down
        List<Sub> list;
        synchronized (g) { if (g.subs.isEmpty()) return true; list = g.subs; }
        long now = l.getGameTime();
        boolean any = false;
        synchronized (g) {
            for (Sub s : list) {
                boolean mine = !nation.isEmpty() ? nation.equals(s.nation) : s.panel.distSqr(pos) < 150.0 * 150.0;
                if (!mine) continue;
                any = true;
                if (s.until <= 0 || now >= s.until) return true;
            }
        }
        return !any;
    }

    // ------------------------------------------------------------------ blackout and repair
    public static void blackout(ServerLevel l, BlockPos panel, String why) {
        TownGrid g = get(l);
        Sub s = g.at(panel);
        if (s == null || (s.until > 0 && l.getGameTime() < s.until)) return;
        s.until = l.getGameTime() + BLACKOUT; g.setDirty(); version++;
        String town = s.nation.isEmpty() ? "the town" : nice(s.nation);
        tell(l, panel, "POWER CUT in " + town + ": " + why + ". Lamps are dark; doors and shops still work. A repair crew is on the way, about 10 minutes.");
        net.indcomplex.IndComplex.LOG.info("power: blackout at {} ({})", panel.toShortString(), why);
    }
    /** Called every couple of seconds: the repair crew finishes. */
    public static void tick(MinecraftServer server) {
        for (ServerLevel l : server.getAllLevels()) {
            TownGrid g = get(l);
            List<Sub> list = g.subs();
            // national grid: when a country's plant goes down or comes back, re-switch its lights
            int h = 0;
            for (Sub s : list) if (s.nation != null && !s.nation.isEmpty() && Power.nationHasPower.test(l, s.nation)) h += s.nation.hashCode();
            if (h != g.nationHash) { g.nationHash = h; version++; }
            for (Sub s : list) {
                if (s.until <= 0 || l.getGameTime() < s.until) continue;
                if (!net.indcomplex.core.ChunkGate.has(l, s.panel)) continue;
                if (!(l.getBlockState(s.panel).getBlock() instanceof SubstationPanelBlock))
                    l.setBlock(s.panel, Power.SUBSTATION_PANEL.get().defaultBlockState(), 3);
                s.until = 0; g.setDirty(); version++;
                tell(l, s.panel, "The repair crew finished: town power is back on" + (s.nation.isEmpty() ? "." : " in " + nice(s.nation) + "."));
                net.indcomplex.IndComplex.LOG.info("power: town power restored at {}", s.panel.toShortString());
            }
        }
    }
    public static long minutesLeft(ServerLevel l, BlockPos panel) {
        Sub s = get(l).at(panel);
        return s == null || s.until <= 0 ? 0 : Math.max(1, (s.until - l.getGameTime() + 1199) / 1200);
    }
    static String nice(String id) { return id.isEmpty() ? id : Character.toUpperCase(id.charAt(0)) + id.substring(1).replace('_', ' '); }
    static void tell(ServerLevel l, BlockPos near, String msg) {
        for (ServerPlayer p : l.players()) if (p.blockPosition().distSqr(near) < 250.0 * 250.0) p.sendSystemMessage(Component.literal(msg));
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag lt = new ListTag();
        for (Sub s : subs) { CompoundTag c = new CompoundTag(); c.putLong("p", s.panel.asLong()); c.putString("n", s.nation); c.putLong("u", s.until); lt.add(c); }
        t.put("subs", lt);
        ListTag zt = new ListTag(); for (int[] z : zones) zt.add(new net.minecraft.nbt.IntArrayTag(z)); t.put("zones", zt); return t;
    }
    public static TownGrid load(CompoundTag t, HolderLookup.Provider reg) {
        TownGrid g = new TownGrid();
        for (Tag x : t.getList("subs", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; Sub s = new Sub(); s.panel = BlockPos.of(c.getLong("p")); s.nation = c.getString("n"); s.until = c.getLong("u"); g.subs.add(s); }
        for (Tag x : t.getList("zones", Tag.TAG_INT_ARRAY)) g.zones.add(((net.minecraft.nbt.IntArrayTag) x).getAsIntArray());
        return g;
    }
}
