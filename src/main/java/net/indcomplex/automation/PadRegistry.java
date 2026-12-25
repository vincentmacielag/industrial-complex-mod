/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Per-dimension record of drone pads by owner, so deliveries can find a pad without loading chunks. */
public class PadRegistry extends SavedData {
    private final Map<UUID, Set<BlockPos>> pads = new HashMap<>();

    public static PadRegistry get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(PadRegistry::new, PadRegistry::load, null), "indcomplex_drone_pads");
    }

    public void add(UUID owner, BlockPos pos) { pads.computeIfAbsent(owner, k -> new HashSet<>()).add(pos.immutable()); setDirty(); }
    public void remove(BlockPos pos) { pads.values().forEach(s -> s.remove(pos)); setDirty(); }
    public Collection<BlockPos> padsOf(UUID owner) { return pads.getOrDefault(owner, Set.of()); }

    public static PadRegistry load(CompoundTag tag, HolderLookup.Provider reg) {
        PadRegistry r = new PadRegistry();
        ListTag l = tag.getList("pads", 10);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            r.pads.computeIfAbsent(c.getUUID("o"), k -> new HashSet<>()).add(new BlockPos(c.getInt("x"), c.getInt("y"), c.getInt("z")));
        }
        return r;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        pads.forEach((o, set) -> set.forEach(p -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("o", o); c.putInt("x", p.getX()); c.putInt("y", p.getY()); c.putInt("z", p.getZ());
            l.add(c);
        }));
        tag.put("pads", l);
        return tag;
    }
}
