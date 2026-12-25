/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/** The wreck sites (at most four) and the time each emptied one is replaced. No blocks are ever placed. */
public final class WreckData extends SavedData {
    public record Spot(int id, int x, int z, int depth, int kind) {}
    final List<Spot> spots = new ArrayList<>();
    final List<Long> cooling = new ArrayList<>();
    int nextId = 1;

    public static WreckData get(ServerLevel lv) {
        return lv.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(WreckData::new, WreckData::load, null), "indc_bigrides_wrecks");
    }

    static WreckData load(CompoundTag t, HolderLookup.Provider r) {
        WreckData d = new WreckData();
        d.nextId = Math.max(1, t.getInt("next"));
        for (Tag x : t.getList("spots", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            d.spots.add(new Spot(c.getInt("id"), c.getInt("x"), c.getInt("z"), c.getInt("depth"), c.getInt("kind")));
        }
        for (long l : t.getLongArray("cooling")) d.cooling.add(l);
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag();
        for (Spot s : spots) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", s.id()); c.putInt("x", s.x()); c.putInt("z", s.z()); c.putInt("depth", s.depth()); c.putInt("kind", s.kind());
            l.add(c);
        }
        t.put("spots", l);
        t.putLongArray("cooling", cooling.stream().mapToLong(Long::longValue).toArray());
        t.putInt("next", nextId);
        return t;
    }
}
