/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** data/indcomplex_moonlab.dat: which ground has been drilled and surveyed. */
public final class LabData extends SavedData {
    private CompoundTag root = new CompoundTag();
    public static LabData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(LabData::new, (t, reg) -> {
            LabData d = new LabData();
            d.root = t.getCompound("root").copy();
            return d;
        }, null), "indcomplex_moonlab");
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) { t.put("root", root.copy()); return t; }
    CompoundTag bag(String key) {
        if (!root.contains(key)) root.put(key, new CompoundTag());
        return root.getCompound(key);
    }
    /** the square of so many blocks a place is in */
    static String cell(int x, int z, int size) { return Math.floorDiv(x, size) + "," + Math.floorDiv(z, size); }
}
