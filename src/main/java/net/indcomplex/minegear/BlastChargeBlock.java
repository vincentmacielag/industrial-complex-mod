/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A placed blasting charge for quarry benches. A Remote Detonator fires it (chain several): bigger ball than a stick, ore still safe. */
public class BlastChargeBlock extends Block {
    public static final double RADIUS = 5.4;
    public BlastChargeBlock(Properties p) { super(p); }

    /** The detonator schedules this tick; if blasting is not allowed here the charge stays where it is. */
    @Override
    protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) {
        if (!MineBlast.allowed(l, p)) return;
        l.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        MineBlast.blast(l, Vec3.atCenterOf(p), RADIUS, null);
    }
}
