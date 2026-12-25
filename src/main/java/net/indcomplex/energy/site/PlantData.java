/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.site;

import java.util.ArrayList;
import java.util.List;
import net.indcomplex.energy.PlantType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Saved state of every built plant: where it is, what stands in its laydown bay, whether it runs. */
public final class PlantData extends SavedData {
    /** A laydown slot in the hall: where a delivered part is shown. kind: rotor, stator, transformer, blades, casing, crate. axisX: part lies along world X. */
    public static final class Slot {
        public long pos; public String kind = "crate"; public int dir;   // dir 0 = +x, 1 = +z, 2 = -x, 3 = -z (world)
        public String part = ""; public int size;
    }
    public static final class Rec {
        public String key = "", nation = "", name = "";
        public PlantType type = PlantType.COAL;
        public long center, desk;
        public int half = 50;
        public boolean running = true;
        public long repairAt;                       // game time when a shut-down plant is repaired by itself
        public long damagedPos;                     // where it was hit (smoke and fire there while down)
        public List<String> broken = new ArrayList<>();
        public List<long[]> steam = new ArrayList<>();   // x,y,z packed in 3 longs? we use {pos, kind}
        public List<long[]> rotors = new ArrayList<>();  // {hubPos, axis(0 x,1 z), bladeLen}
        public List<Slot> slots = new ArrayList<>();
        public List<String> rotorUuids = new ArrayList<>();
    }
    public final List<Rec> plants = new ArrayList<>();

    public static PlantData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(PlantData::new, PlantData::load, null), "indc_plants");
    }
    public Rec byKey(String key) { for (Rec r : plants) if (r.key.equals(key)) return r; return null; }
    public Rec nearest(BlockPos p, int range) {
        Rec best = null; double bd = (double) range * range;
        for (Rec r : plants) { BlockPos c = BlockPos.of(r.center); double dx = c.getX() - p.getX(), dz = c.getZ() - p.getZ(), d = dx * dx + dz * dz; if (d <= bd) { bd = d; best = r; } }
        return best;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Rec r : plants) {
            CompoundTag t = new CompoundTag();
            t.putString("key", r.key); t.putString("nation", r.nation); t.putString("name", r.name); t.putString("type", r.type.id);
            t.putLong("center", r.center); t.putLong("desk", r.desk); t.putInt("half", r.half);
            t.putBoolean("running", r.running); t.putLong("repairAt", r.repairAt); t.putLong("damagedPos", r.damagedPos);
            ListTag b = new ListTag(); for (String s : r.broken) b.add(net.minecraft.nbt.StringTag.valueOf(s)); t.put("broken", b);
            t.put("steam", longs(r.steam)); t.put("rotors", longs(r.rotors));
            ListTag u = new ListTag(); for (String s : r.rotorUuids) u.add(net.minecraft.nbt.StringTag.valueOf(s)); t.put("uuids", u);
            ListTag sl = new ListTag();
            for (Slot s : r.slots) { CompoundTag c = new CompoundTag(); c.putLong("pos", s.pos); c.putString("kind", s.kind); c.putInt("dir", s.dir); c.putString("part", s.part); c.putInt("size", s.size); sl.add(c); }
            t.put("slots", sl);
            l.add(t);
        }
        tag.put("plants", l);
        return tag;
    }
    private static ListTag longs(List<long[]> v) { ListTag l = new ListTag(); for (long[] a : v) l.add(new net.minecraft.nbt.LongArrayTag(a)); return l; }
    private static List<long[]> readLongs(CompoundTag t, String k) {
        List<long[]> o = new ArrayList<>(); ListTag l = t.getList(k, Tag.TAG_LONG_ARRAY);
        for (int i = 0; i < l.size(); i++) o.add(((net.minecraft.nbt.LongArrayTag) l.get(i)).getAsLongArray());
        return o;
    }
    public static PlantData load(CompoundTag tag, HolderLookup.Provider reg) {
        PlantData d = new PlantData();
        ListTag l = tag.getList("plants", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag t = l.getCompound(i); Rec r = new Rec();
            r.key = t.getString("key"); r.nation = t.getString("nation"); r.name = t.getString("name");
            PlantType pt = PlantType.of(t.getString("type")); r.type = pt == null ? PlantType.COAL : pt;
            r.center = t.getLong("center"); r.desk = t.getLong("desk"); r.half = t.getInt("half");
            r.running = t.getBoolean("running"); r.repairAt = t.getLong("repairAt"); r.damagedPos = t.getLong("damagedPos");
            ListTag b = t.getList("broken", Tag.TAG_STRING); for (int j = 0; j < b.size(); j++) r.broken.add(b.getString(j));
            r.steam = readLongs(t, "steam"); r.rotors = readLongs(t, "rotors");
            ListTag u = t.getList("uuids", Tag.TAG_STRING); for (int j = 0; j < u.size(); j++) r.rotorUuids.add(u.getString(j));
            ListTag sl = t.getList("slots", Tag.TAG_COMPOUND);
            for (int j = 0; j < sl.size(); j++) { CompoundTag c = sl.getCompound(j); Slot s = new Slot(); s.pos = c.getLong("pos"); s.kind = c.getString("kind"); s.dir = c.getInt("dir"); s.part = c.getString("part"); s.size = c.getInt("size"); r.slots.add(s); }
            d.plants.add(r);
        }
        return d;
    }
}
