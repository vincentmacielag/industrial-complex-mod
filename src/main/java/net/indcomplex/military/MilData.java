/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.military;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Persistent state: every base/outpost built, its guard/vehicle slots (for restocking), alert devices, and which outpost grid cells are done. */
public final class MilData extends SavedData {
    public static final class Slot {
        public BlockPos pos; public String kind, arg; public boolean patrol; public float yaw; public UUID uuid;
        Slot() {}
        CompoundTag save() { CompoundTag t = new CompoundTag(); t.putLong("p", pos.asLong()); t.putString("k", kind); t.putString("a", arg); t.putBoolean("pt", patrol); t.putFloat("y", yaw); if (uuid != null) t.putUUID("u", uuid); return t; }
        static Slot load(CompoundTag t) { Slot s = new Slot(); s.pos = BlockPos.of(t.getLong("p")); s.kind = t.getString("k"); s.arg = t.getString("a"); s.patrol = t.getBoolean("pt"); s.yaw = t.getFloat("y"); if (t.hasUUID("u")) s.uuid = t.getUUID("u"); return s; }
    }
    public static final class Site {
        public int id, tier, w, d; public String nation, kind; public BlockPos center = BlockPos.ZERO, groundSpawn, airSpawn;
        public final List<Slot> slots = new ArrayList<>();
        public final List<BlockPos> alarmLamps = new ArrayList<>(), floodLamps = new ArrayList<>(), gateClosed = new ArrayList<>(), gateOpen = new ArrayList<>();
        /** 042 airdef: where this base's radar dishes stand or stood; none standing = its SAMs see less far */
        public final java.util.Set<BlockPos> dishes = new java.util.LinkedHashSet<>();
        public long alertUntil; public UUID alertVehicle; public BlockPos alertPos;
        public String name() { String n = nation == null ? "" : Character.toUpperCase(nation.charAt(0)) + nation.substring(1).replace('_', ' '); return kind.equals("base") ? n + " air base" : n + " " + new String[]{"", "checkpoint", "watch post", "fortified outpost", "forward base"}[Math.max(1, Math.min(4, tier))]; }
        static long[] arr(List<BlockPos> l) { long[] a = new long[l.size()]; for (int i = 0; i < a.length; i++) a[i] = l.get(i).asLong(); return a; }
        static void read(List<BlockPos> l, long[] a) { for (long v : a) l.add(BlockPos.of(v)); }
        CompoundTag save() {
            CompoundTag t = new CompoundTag(); t.putInt("id", id); t.putInt("tier", tier); t.putInt("w", w); t.putInt("d", d); t.putString("n", nation); t.putString("k", kind); t.putLong("c", center.asLong());
            if (groundSpawn != null) t.putLong("gs", groundSpawn.asLong()); if (airSpawn != null) t.putLong("as", airSpawn.asLong());
            t.put("al", new LongArrayTag(arr(alarmLamps))); t.put("fl", new LongArrayTag(arr(floodLamps))); t.put("gc", new LongArrayTag(arr(gateClosed))); t.put("go", new LongArrayTag(arr(gateOpen)));
            ListTag l = new ListTag(); for (Slot s : slots) l.add(s.save()); t.put("slots", l);
            if (!dishes.isEmpty()) t.put("dish", new LongArrayTag(arr(new ArrayList<>(dishes))));   // 042 airdef
            return t;
        }
        static Site load(CompoundTag t) {
            Site s = new Site(); s.id = t.getInt("id"); s.tier = t.getInt("tier"); s.w = t.getInt("w"); s.d = t.getInt("d"); s.nation = t.getString("n"); s.kind = t.getString("k"); s.center = BlockPos.of(t.getLong("c"));
            if (t.contains("gs")) s.groundSpawn = BlockPos.of(t.getLong("gs")); if (t.contains("as")) s.airSpawn = BlockPos.of(t.getLong("as"));
            read(s.alarmLamps, t.getLongArray("al")); read(s.floodLamps, t.getLongArray("fl")); read(s.gateClosed, t.getLongArray("gc")); read(s.gateOpen, t.getLongArray("go"));
            ListTag l = t.getList("slots", Tag.TAG_COMPOUND); for (int i = 0; i < l.size(); i++) s.slots.add(Slot.load(l.getCompound(i)));
            for (long v : t.getLongArray("dish")) s.dishes.add(BlockPos.of(v));   // 042 airdef
            return s;
        }
    }
    public final List<Site> sites = new ArrayList<>();
    public final Set<Long> cells = new HashSet<>();
    public int nextId = 1;

    public static MilData get(ServerLevel ow) { return ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(MilData::new, MilData::load, null), "indcomplex_military"); }
    static MilData load(CompoundTag t, HolderLookup.Provider r) {
        MilData d = new MilData(); d.nextId = Math.max(1, t.getInt("next"));
        ListTag l = t.getList("sites", Tag.TAG_COMPOUND); for (int i = 0; i < l.size(); i++) d.sites.add(Site.load(l.getCompound(i)));
        for (long v : t.getLongArray("cells")) d.cells.add(v);
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        t.putInt("next", nextId); ListTag l = new ListTag(); for (Site s : sites) l.add(s.save()); t.put("sites", l);
        long[] c = new long[cells.size()]; int i = 0; for (long v : cells) c[i++] = v; t.put("cells", new LongArrayTag(c));
        return t;
    }
    public Site add(Site s) { s.id = nextId++; sites.add(s); setDirty(); return s; }
    public Site nearest(BlockPos p, int maxDist) {
        Site best = null; double bd = (double) maxDist * maxDist;
        for (Site s : sites) { double dx = s.center.getX() - p.getX(), dz = s.center.getZ() - p.getZ(), dd = dx * dx + dz * dz; if (dd <= bd) { bd = dd; best = s; } }
        return best;
    }
}
