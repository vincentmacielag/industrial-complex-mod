/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** An invisible cell of a showpiece: knows where its controller is. */
public class ShowpieceFillerBE extends BlockEntity {
    private BlockPos offset = BlockPos.ZERO;
    public ShowpieceFillerBE(BlockPos pos, BlockState state) { super(EnergyParts.FILL_BE.get(), pos, state); }
    public void setController(BlockPos c) { offset = c.subtract(worldPosition); setChanged(); }
    public BlockPos controller() { return offset.equals(BlockPos.ZERO) ? null : worldPosition.offset(offset); }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putInt("cx", offset.getX()); t.putInt("cy", offset.getY()); t.putInt("cz", offset.getZ()); }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); offset = new BlockPos(t.getInt("cx"), t.getInt("cy"), t.getInt("cz")); }
}
