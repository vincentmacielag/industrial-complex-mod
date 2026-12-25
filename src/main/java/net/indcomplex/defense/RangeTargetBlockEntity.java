/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class RangeTargetBlockEntity extends BlockEntity {
    public boolean hit;
    public int clientTicks, sinceHit;

    public RangeTargetBlockEntity(BlockPos pos, BlockState state) { super(Defense.TARGET_BE.get(), pos, state); }
    public RangeTargetBlock.Kind kind() { return ((RangeTargetBlock) getBlockState().getBlock()).kind; }

    @Override public void onLoad() { super.onLoad(); if (level != null && !level.isClientSide) Range.addTarget(level, worldPosition); }
    @Override public void setRemoved() { if (level != null && !level.isClientSide) Range.removeTarget(level, worldPosition); super.setRemoved(); }

    public void setHit(boolean h) {
        if (hit == h) return;
        hit = h; setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public static void clientTick(Level l, BlockPos pos, BlockState st, RangeTargetBlockEntity be) {
        be.clientTicks++;
        if (!be.hit) { be.sinceHit = 0; return; }
        be.sinceHit++;
        var r = l.random;
        if (be.sinceHit < 1200 && be.sinceHit % 3 == 0) {
            double h = be.kind() == RangeTargetBlock.Kind.HULK ? 1.5 : 1.0;
            l.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, pos.getX() + 0.5 + r.nextGaussian() * 0.3, pos.getY() + h, pos.getZ() + 0.5 + r.nextGaussian() * 0.3, 0, 0.07, 0);
            if (be.kind() == RangeTargetBlock.Kind.HULK && be.sinceHit % 6 == 0) l.addParticle(ParticleTypes.FLAME, pos.getX() + 0.5 + r.nextGaussian() * 0.4, pos.getY() + 1.3, pos.getZ() + 0.5 + r.nextGaussian() * 0.4, 0, 0.02, 0);
        }
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putBoolean("hit", hit); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); hit = t.getBoolean("hit"); }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
