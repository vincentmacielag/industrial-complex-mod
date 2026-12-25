/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.Set;

public final class MapState extends SavedData {
    public final Set<String> built = new HashSet<>();
    public static MapState get(ServerLevel ow) {
        return ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(MapState::new, MapState::load, null), "indcomplex_nations_map");
    }
    static MapState load(CompoundTag t, HolderLookup.Provider r) {
        MapState m = new MapState();
        ListTag l = t.getList("built", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) m.built.add(l.getString(i));
        return m;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag();
        for (String s : built) l.add(StringTag.valueOf(s));
        t.put("built", l);
        return t;
    }
}
