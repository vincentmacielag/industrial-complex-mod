/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class AlarmSirenBlockEntity extends BlockEntity {
    private static final Map<ResourceKey<Level>, Set<BlockPos>> ALL = new ConcurrentHashMap<>();
    long until;

    public AlarmSirenBlockEntity(BlockPos p, BlockState s) { super(SecBlocks.SIREN_BE.get(), p, s); }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) ALL.computeIfAbsent(sl.dimension(), k -> ConcurrentHashMap.newKeySet()).add(worldPosition);
    }
    @Override public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel sl) { var s = ALL.get(sl.dimension()); if (s != null) s.remove(worldPosition); }
    }

    public static void trigger(ServerLevel l, BlockPos at, int radius, int ticks) {
        var set = ALL.get(l.dimension());
        if (set == null) return;
        long r2 = (long) radius * radius;
        for (BlockPos p : set) {
            if (p.distSqr(at) > r2) continue;
            if (net.indcomplex.core.ChunkGate.has(l, p) && l.getBlockEntity(p) instanceof AlarmSirenBlockEntity be) be.activate(ticks);
        }
    }

    void activate(int ticks) {
        long end = level.getGameTime() + ticks;
        if (end > until) until = end;
        BlockState s = getBlockState();
        if (!s.getValue(AlarmSirenBlock.ACTIVE)) level.setBlock(worldPosition, s.setValue(AlarmSirenBlock.ACTIVE, true), 3);
    }

    public static void tick(Level l, BlockPos pos, BlockState st, AlarmSirenBlockEntity be) {
        if (l.isClientSide || !st.getValue(AlarmSirenBlock.ACTIVE)) return;
        long gt = l.getGameTime();
        if (gt >= be.until) { l.setBlock(pos, st.setValue(AlarmSirenBlock.ACTIVE, false), 3); return; }
        if (gt % 8 == 0) {
            boolean hi = (gt / 8) % 2 == 0;
            l.playSound(null, pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 3.0f, hi ? 1.5f : 1.1f);
            l.playSound(null, pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 3.0f, hi ? 0.75f : 0.55f);
        }
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putLong("Until", until); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); until = t.getLong("Until"); }
}
