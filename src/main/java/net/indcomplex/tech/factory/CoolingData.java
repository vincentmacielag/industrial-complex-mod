/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech.factory;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashSet;
import java.util.Set;

/** Where coolant units stand (overworld only), so hosting can count them without loading a chunk. */
final class CoolingData extends SavedData {
    final Set<Long> units = new LinkedHashSet<>();

    static CoolingData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(CoolingData::new, CoolingData::load), "indcomplex_tech_cooling");
    }

    void put(BlockPos pos) { if (units.add(pos.asLong())) setDirty(); }

    void remove(BlockPos pos) { if (units.remove(pos.asLong())) setDirty(); }

    private static CoolingData load(CompoundTag t, HolderLookup.Provider reg) {
        CoolingData d = new CoolingData();
        for (long p : t.getLongArray("units")) d.units.add(p);
        return d;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putLongArray("units", units.stream().mapToLong(Long::longValue).toArray());
        return t;
    }
}
