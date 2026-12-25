/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashSet;
import java.util.Set;

/** Positions of every powered-light block in a level (so they can be re-checked after a restart without scanning chunks). */
public final class LightData extends SavedData {
    private final Set<Long> set = new LinkedHashSet<>();
    private final Set<Long> civic = new java.util.HashSet<>();   // lamps put up by town builders (lit when placed): town power, not a generator
    private long[] snap = new long[0];
    private boolean dirtySnap = true;

    public static LightData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(new Factory<>(LightData::new, LightData::load), "indcomplex_lights");
    }
    /** null when nothing was ever registered in this level (avoids creating empty files). */
    public static LightData peek(ServerLevel l) { return get(l); }

    public synchronized void add(BlockPos p) { if (set.add(p.asLong())) { dirtySnap = true; setDirty(); } }
    public synchronized void remove(BlockPos p) { civic.remove(p.asLong()); if (set.remove(p.asLong())) { dirtySnap = true; setDirty(); } }
    public synchronized void addCivic(BlockPos p) { if (civic.add(p.asLong())) setDirty(); }
    public synchronized boolean isCivic(BlockPos p) { return civic.contains(p.asLong()); }
    public synchronized int size() { return set.size(); }
    public synchronized long[] snapshot() {
        if (dirtySnap) { snap = set.stream().mapToLong(Long::longValue).toArray(); dirtySnap = false; }
        return snap;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putLongArray("l", set.stream().mapToLong(Long::longValue).toArray());
        t.putLongArray("c", civic.stream().mapToLong(Long::longValue).toArray());
        return t;
    }
    public static LightData load(CompoundTag t, HolderLookup.Provider reg) {
        LightData d = new LightData();
        for (long l : t.getLongArray("l")) d.set.add(l);
        for (long l : t.getLongArray("c")) d.civic.add(l);
        return d;
    }
}
