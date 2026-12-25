/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A flat sensor strip laid across the track. A row of them is one timing gate. */
public class TimingStripBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    public TimingStripBlock(Properties p) { super(p); }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) {
        // not on slabs or carpet: the kart would ride below the strip and never trigger it
        var under = l.getBlockState(p.below()).getCollisionShape(l, p.below());
        return !under.isEmpty() && under.max(Direction.Axis.Y) >= 0.875;
    }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor l, BlockPos p, BlockPos np) {
        if (d == Direction.DOWN && !canSurvive(s, l, p)) return Blocks.AIR.defaultBlockState();
        return s;
    }
}
