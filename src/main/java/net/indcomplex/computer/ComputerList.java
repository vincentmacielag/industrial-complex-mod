/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.computer;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashSet;
import java.util.Set;

/** Where the Shop computers stand ("dimension|position"), so nobody has to search the world for one. */
final class ComputerList extends SavedData {
    final Set<String> at = new LinkedHashSet<>();

    static ComputerList get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ComputerList::new, ComputerList::load, null), "indc_computers");
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (String s : at) l.add(StringTag.valueOf(s));
        tag.put("at", l);
        return tag;
    }
    static ComputerList load(CompoundTag tag, HolderLookup.Provider reg) {
        ComputerList d = new ComputerList();
        for (Tag t : tag.getList("at", Tag.TAG_STRING)) d.at.add(t.getAsString());
        return d;
    }
}
