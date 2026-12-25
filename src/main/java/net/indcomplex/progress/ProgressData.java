/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.business.BizData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** World data "indc_progress". The loaded tag is edited in place, so keys and ids of later versions survive. */
public final class ProgressData extends SavedData {
    public CompoundTag root = new CompoundTag();

    public static ProgressData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(ProgressData::new, ProgressData::load, null), "indc_progress");
    }

    static ProgressData load(CompoundTag tag, HolderLookup.Provider reg) {
        ProgressData d = new ProgressData();
        d.root = tag.copy();
        return d;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        tag.merge(root);
        tag.putInt("ver", 1);
        return tag;
    }

    /** The child compound, made if missing. */
    static CompoundTag sub(CompoundTag t, String key) {
        if (!t.contains(key, 10)) t.put(key, new CompoundTag());
        return t.getCompound(key);
    }

    public CompoundTag player(UUID u) { return sub(sub(root, "players"), u.toString()); }

    public static Set<UUID> members(MinecraftServer s, UUID u) {
        Set<UUID> out = new LinkedHashSet<>();
        out.add(u);
        BizData b = BizData.get(s);
        String id = b.memberOf.get(u);
        var biz = id == null ? null : b.biz.get(id);
        if (biz != null && biz.members.containsKey(u)) out.addAll(biz.members.keySet());
        return out;
    }

    /** The highest value any of them has, never a sum. */
    public long best(Set<UUID> who, String key) {
        long v = 0;
        for (UUID u : who) v = Math.max(v, player(u).getLong(key));
        return v;
    }

    public void add(Set<UUID> who, String key, long by) {
        for (UUID u : who) player(u).putLong(key, player(u).getLong(key) + by);
        setDirty();
    }
}
