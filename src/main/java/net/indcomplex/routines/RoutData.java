/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Saved: town zones (where the window pass may convert glass) and chunks whose pass is finished. */
public final class RoutData extends SavedData {
    public record Zone(int x, int z, int r) {}
    public final List<Zone> zones = new ArrayList<>();
    public final Set<Long> done = new HashSet<>();
    public static RoutData get(ServerLevel lv) {
        return lv.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(RoutData::new, RoutData::load, null), "indc_routines");
    }
    /** Adds a zone unless an equal or bigger one is already there. */
    public boolean addZone(int x, int z, int r) {
        for (Zone q : zones) { long dx = q.x - x, dz = q.z - z; if (dx * dx + dz * dz < 24 * 24 && q.r >= r) return false; }
        zones.add(new Zone(x, z, r)); setDirty(); return true;
    }
    public boolean inZone(int x, int z) {
        for (Zone q : zones) { long dx = q.x - x, dz = q.z - z; if (dx * dx + dz * dz <= (long) q.r * q.r) return true; }
        return false;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        int[] zs = new int[zones.size() * 3]; int i = 0;
        for (Zone q : zones) { zs[i++] = q.x; zs[i++] = q.z; zs[i++] = q.r; }
        t.putIntArray("zones", zs);
        t.putLongArray("done", done.stream().mapToLong(l -> l).toArray());
        return t;
    }
    public static RoutData load(CompoundTag t, HolderLookup.Provider r) {
        RoutData d = new RoutData();
        int[] zs = t.getIntArray("zones");
        for (int i = 0; i + 2 < zs.length; i += 3) d.zones.add(new Zone(zs[i], zs[i + 1], zs[i + 2]));
        for (long l : t.getLongArray("done")) d.done.add(l);
        return d;
    }
}
