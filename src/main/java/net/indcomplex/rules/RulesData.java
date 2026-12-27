/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.rules;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Overworld save data: blocks waiting to be rebuilt, blocks players placed inside public zones, casino table dealer timers. */
public final class RulesData extends SavedData {
    static final int MAX_ENTRIES = 40000, MAX_PLACED = 30000;

    public static final class Entry {
        public final long pos; public final BlockState state; public final CompoundTag be; public long due;
        Entry(long pos, BlockState state, CompoundTag be, long due) { this.pos = pos; this.state = state; this.be = be; this.due = due; }
    }
    public static final class Table { public boolean everSeen; public long missingSince = -1; }

    public final List<Entry> entries = new ArrayList<>();
    public final Map<Long, Entry> byPos = new HashMap<>();
    public final LongOpenHashSet placed = new LongOpenHashSet();
    public final Map<Long, Table> tables = new HashMap<>();
    /** Extra rebuild zones other modules register through Rules.registerZone (centre pos -> half side), and respawn-ready times per place. */
    public final it.unimi.dsi.fastutil.longs.LongArrayList extraZones = new it.unimi.dsi.fastutil.longs.LongArrayList();
    public final Map<Long, Integer> extraHalf = new HashMap<>();
    public final Map<String, Long> readyAt = new HashMap<>();

    public static RulesData get(ServerLevel ow) {
        return ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(RulesData::new, RulesData::load, null), "indc_rules");
    }

    boolean add(long pos, BlockState st, CompoundTag be, long due) {
        if (byPos.containsKey(pos) || entries.size() >= MAX_ENTRIES) return false;
        Entry e = new Entry(pos, st, be, due);
        entries.add(e); byPos.put(pos, e); setDirty();
        return true;
    }
    /** 043: nothing is put back here */
    public void forget(net.minecraft.core.BlockPos p) { Entry e = byPos.get(p.asLong()); if (e != null) remove(e); }
    void remove(Entry e) { entries.remove(e); byPos.remove(e.pos); setDirty(); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Entry e : entries) {
            CompoundTag c = new CompoundTag();
            c.putLong("p", e.pos); c.put("s", NbtUtils.writeBlockState(e.state)); c.putLong("d", e.due);
            if (e.be != null) c.put("b", e.be);
            l.add(c);
        }
        t.put("entries", l);
        t.putLongArray("placed", placed.toLongArray());
        ListTag tl = new ListTag();
        for (var e : tables.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("p", e.getKey()); c.putBoolean("seen", e.getValue().everSeen); c.putLong("m", e.getValue().missingSince);
            tl.add(c);
        }
        t.put("tables", tl);
        ListTag zl = new ListTag();
        for (long z : extraZones) { CompoundTag c = new CompoundTag(); c.putLong("p", z); c.putInt("h", extraHalf.getOrDefault(z, 60)); zl.add(c); }
        t.put("zones", zl);
        CompoundTag rt = new CompoundTag();
        for (var e : readyAt.entrySet()) rt.putLong(e.getKey(), e.getValue());
        t.put("ready", rt);
        return t;
    }

    static RulesData load(CompoundTag t, HolderLookup.Provider reg) {
        RulesData d = new RulesData();
        var blocks = reg.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK);
        for (Tag x : t.getList("entries", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            try {
                BlockState st = NbtUtils.readBlockState(blocks, c.getCompound("s"));
                Entry e = new Entry(c.getLong("p"), st, c.contains("b") ? c.getCompound("b") : null, c.getLong("d"));
                d.entries.add(e); d.byPos.put(e.pos, e);
            } catch (Exception ignored) { }
        }
        for (long p : t.getLongArray("placed")) d.placed.add(p);
        for (Tag x : t.getList("tables", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Table tb = new Table(); tb.everSeen = c.getBoolean("seen"); tb.missingSince = c.getLong("m");
            d.tables.put(c.getLong("p"), tb);
        }
        for (Tag x : t.getList("zones", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; d.extraZones.add(c.getLong("p")); d.extraHalf.put(c.getLong("p"), c.getInt("h")); }
        CompoundTag rt = t.getCompound("ready");
        for (String k : rt.getAllKeys()) d.readyAt.put(k, rt.getLong(k));
        return d;
    }
}
