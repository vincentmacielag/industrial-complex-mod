/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.computer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/** Who the Shop computer belongs to. Orders and settings live with the order system, not in the block. */
public class ShopComputerBE extends BlockEntity {
    public UUID owner;

    public ShopComputerBE(BlockPos pos, BlockState state) { super(Computers.BE.get(), pos, state); }

    /** Also a computer set down by a command or a structure gets on the list once its chunk loads. */
    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) sl.getServer().execute(() -> { if (!isRemoved()) Computers.add(sl, worldPosition); });
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (owner != null) tag.putUUID("owner", owner);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }
}
