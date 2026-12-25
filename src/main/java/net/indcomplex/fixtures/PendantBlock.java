/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A shaded lamp hanging under a block. */
public class PendantBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(3, 3, 3, 13, 16, 13);
    public PendantBlock(Properties p) { super(p); }
    @Override protected VoxelShape getShape(BlockState st, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
}
