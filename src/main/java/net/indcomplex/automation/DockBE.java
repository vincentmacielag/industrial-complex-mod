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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Charging dock: robots pulse it while they charge; the CHARGING state (glow ring) turns off shortly after the last pulse. */
public class DockBE extends BlockEntity {
    private long lastPulse = -100;
    public DockBE(BlockPos pos, BlockState state) { super(Automation.DOCK_BE.get(), pos, state); }

    public void pulse() {
        if (level == null || level.isClientSide) return;
        lastPulse = level.getGameTime();
        BlockState s = getBlockState();
        if (!s.getValue(ChargingDockBlock.CHARGING)) level.setBlock(worldPosition, s.setValue(ChargingDockBlock.CHARGING, true), 3);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DockBE be) {
        if (state.getValue(ChargingDockBlock.CHARGING) && level.getGameTime() - be.lastPulse > 14)
            level.setBlock(pos, state.setValue(ChargingDockBlock.CHARGING, false), 3);
    }
}
