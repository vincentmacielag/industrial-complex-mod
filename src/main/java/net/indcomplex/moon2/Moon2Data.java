/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/** data/indcomplex_moon2.dat: one plain tag, so anything a newer build writes is carried along unchanged. */
public final class Moon2Data extends SavedData {
    private CompoundTag root = new CompoundTag();

    public static Moon2Data get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Moon2Data::new, Moon2Data::load, null), "indcomplex_moon2");
    }
    private static Moon2Data load(CompoundTag t, HolderLookup.Provider reg) {
        Moon2Data d = new Moon2Data();
        d.root = t.getCompound("root").copy();
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) { t.put("root", root.copy()); return t; }

    /** A named sub tag, made on first use. */
    public CompoundTag bag(String key) {
        if (!root.contains(key)) root.put(key, new CompoundTag());
        return root.getCompound(key);
    }
    static String at(Level lv, BlockPos p) { return lv.dimension().location().getPath() + "|" + p.asLong(); }
}
