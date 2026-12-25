/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Persistent law state: police stations + their cells, who is in jail, roadblock barrier blocks to clean up, recent crimes (posters). */
public final class LawData extends SavedData {
    public static final class Cell {
        public BlockPos spawn;                      // where a prisoner stands
        public final List<BlockPos> doors = new ArrayList<>();   // lower halves of the cell door blocks
        public BlockPos intercom;
    }
    public static final class Station {
        public int id; public String name = "Police Station", nation = "";
        public BlockPos front;                      // where released prisoners walk out
        public BlockPos desk;                       // front-desk officer spot
        public BlockPos pad;                        // heli pad centre (feet level) or null
        public final List<BlockPos> bays = new ArrayList<>();    // parking bays: cruiser centre
        public final List<Float> bayYaw = new ArrayList<>();
        public final List<Cell> cells = new ArrayList<>();
        public boolean temp;
        public BlockPos tempMin, tempMax;
        public float padYaw = 0f;
        public float padYaw() { return padYaw; }
    }
    public static final class Jail {
        public int station, cell, prevMode, stars; public long release, start;
    }
    public static final class Crime {
        public String name = ""; public int peak; public long last;
    }

    public final List<Station> stations = new ArrayList<>();
    public final Map<UUID, Jail> jailed = new HashMap<>();
    public final Map<UUID, Crime> crimes = new HashMap<>();
    public final Set<Long> barriers = new HashSet<>();
    public final Set<String> flags = new HashSet<>();

    public static LawData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(LawData::new, LawData::load, null), "indc_law");
    }
    public boolean flag(String f) { return flags.contains(f); }
    public void setFlag(String f) { if (flags.add(f)) setDirty(); }

    private static void putPos(CompoundTag t, String k, BlockPos p) { if (p != null) t.putLong(k, p.asLong()); }
    private static BlockPos getPos(CompoundTag t, String k) { return t.contains(k) ? BlockPos.of(t.getLong(k)) : null; }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag sl = new ListTag();
        for (Station s : stations) {
            CompoundTag t = new CompoundTag();
            t.putInt("id", s.id); t.putString("name", s.name); t.putString("nation", s.nation); t.putBoolean("temp", s.temp);
            putPos(t, "front", s.front); putPos(t, "desk", s.desk); putPos(t, "pad", s.pad); t.putFloat("padYaw", s.padYaw); putPos(t, "tmin", s.tempMin); putPos(t, "tmax", s.tempMax);
            long[] bl = new long[s.bays.size()]; for (int i = 0; i < bl.length; i++) bl[i] = s.bays.get(i).asLong();
            t.putLongArray("bays", bl);
            ListTag yl = new ListTag(); for (float y : s.bayYaw) yl.add(net.minecraft.nbt.FloatTag.valueOf(y)); t.put("bayYaw", yl);
            ListTag cl = new ListTag();
            for (Cell c : s.cells) {
                CompoundTag ct = new CompoundTag(); putPos(ct, "spawn", c.spawn); putPos(ct, "intercom", c.intercom);
                long[] dl = new long[c.doors.size()]; for (int i = 0; i < dl.length; i++) dl[i] = c.doors.get(i).asLong();
                ct.putLongArray("doors", dl); cl.add(ct);
            }
            t.put("cells", cl); sl.add(t);
        }
        tag.put("stations", sl);
        ListTag jl = new ListTag();
        for (var e : jailed.entrySet()) {
            CompoundTag t = new CompoundTag(); Jail j = e.getValue();
            t.putUUID("u", e.getKey()); t.putInt("st", j.station); t.putInt("cell", j.cell); t.putInt("pm", j.prevMode); t.putInt("stars", j.stars);
            t.putLong("rel", j.release); t.putLong("start", j.start); jl.add(t);
        }
        tag.put("jailed", jl);
        ListTag cr = new ListTag();
        for (var e : crimes.entrySet()) { CompoundTag t = new CompoundTag(); t.putUUID("u", e.getKey()); t.putString("n", e.getValue().name); t.putInt("p", e.getValue().peak); t.putLong("l", e.getValue().last); cr.add(t); }
        tag.put("crimes", cr);
        long[] bs = new long[barriers.size()]; int i = 0; for (long b : barriers) bs[i++] = b;
        tag.putLongArray("barriers", bs);
        ListTag f = new ListTag(); for (String s : flags) f.add(StringTag.valueOf(s)); tag.put("flags", f);
        return tag;
    }

    public static LawData load(CompoundTag tag, HolderLookup.Provider reg) {
        LawData d = new LawData();
        for (Tag x : tag.getList("stations", 10)) {
            CompoundTag t = (CompoundTag) x; Station s = new Station();
            s.id = t.getInt("id"); s.name = t.getString("name"); s.nation = t.getString("nation"); s.temp = t.getBoolean("temp");
            s.front = getPos(t, "front"); s.desk = getPos(t, "desk"); s.pad = getPos(t, "pad"); s.padYaw = t.getFloat("padYaw"); s.tempMin = getPos(t, "tmin"); s.tempMax = getPos(t, "tmax");
            for (long b : t.getLongArray("bays")) s.bays.add(BlockPos.of(b));
            for (Tag y : t.getList("bayYaw", 5)) s.bayYaw.add(((net.minecraft.nbt.FloatTag) y).getAsFloat());
            while (s.bayYaw.size() < s.bays.size()) s.bayYaw.add(0f);
            for (Tag cx : t.getList("cells", 10)) {
                CompoundTag ct = (CompoundTag) cx; Cell c = new Cell();
                c.spawn = getPos(ct, "spawn"); c.intercom = getPos(ct, "intercom");
                for (long b : ct.getLongArray("doors")) c.doors.add(BlockPos.of(b));
                s.cells.add(c);
            }
            d.stations.add(s);
        }
        for (Tag x : tag.getList("jailed", 10)) {
            CompoundTag t = (CompoundTag) x; Jail j = new Jail();
            j.station = t.getInt("st"); j.cell = t.getInt("cell"); j.prevMode = t.getInt("pm"); j.stars = t.getInt("stars"); j.release = t.getLong("rel"); j.start = t.getLong("start");
            d.jailed.put(t.getUUID("u"), j);
        }
        for (Tag x : tag.getList("crimes", 10)) {
            CompoundTag t = (CompoundTag) x; Crime c = new Crime(); c.name = t.getString("n"); c.peak = t.getInt("p"); c.last = t.getLong("l"); d.crimes.put(t.getUUID("u"), c);
        }
        for (long b : tag.getLongArray("barriers")) d.barriers.add(b);
        for (Tag t : tag.getList("flags", 8)) d.flags.add(t.getAsString());
        return d;
    }
}
