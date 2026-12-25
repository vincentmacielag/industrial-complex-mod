/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.composites;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/** Remembers where Aerolite plants stand (so a GPS / recon rumor can find them). */
public final class CompData extends SavedData {
    public final List<BlockPos> plants = new ArrayList<>();
    public static CompData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new SavedData.Factory<>(CompData::new, CompData::load, null), "indcomplex_aerolite_plants");
    }
    static CompData load(CompoundTag t, HolderLookup.Provider r) {
        CompData d = new CompData();
        ListTag l = t.getList("plants", Tag.TAG_LONG);
        for (Tag x : l) d.plants.add(BlockPos.of(((net.minecraft.nbt.LongTag) x).getAsLong()));
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag();
        for (BlockPos p : plants) l.add(net.minecraft.nbt.LongTag.valueOf(p.asLong()));
        t.put("plants", l);
        return t;
    }
    public void add(BlockPos p) {
        for (BlockPos o : plants) if (Math.abs(o.getX() - p.getX()) < 12 && Math.abs(o.getZ() - p.getZ()) < 12) return;
        plants.add(p.immutable()); setDirty();
    }
}
