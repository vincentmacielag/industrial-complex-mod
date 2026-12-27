/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** One plain tag per owner key, so anything a newer build writes is carried along unchanged. */
public final class BaseData extends SavedData {
    private static final String NAME = "indcomplex_moonbase";
    private CompoundTag root = new CompoundTag();

    public static BaseData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(BaseData::new, BaseData::load, null), NAME);
    }
    private static BaseData load(CompoundTag t, HolderLookup.Provider reg) {
        BaseData d = new BaseData();
        d.root = t.getCompound("root").copy();
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) { t.put("root", root.copy()); return t; }

    public CompoundTag bases() { return child("bases"); }
    /** station modules set down anywhere */
    CompoundTag rooms() { return child("rooms"); }
    private CompoundTag child(String k) {
        if (!root.contains(k)) root.put(k, new CompoundTag());
        return root.getCompound(k);
    }
    /** the owner's record, made on first use */
    public CompoundTag base(String owner) {
        CompoundTag all = bases();
        if (!all.contains(owner)) all.put(owner, new CompoundTag());
        return all.getCompound(owner);
    }
}
