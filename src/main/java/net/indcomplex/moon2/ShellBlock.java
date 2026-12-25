/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/** Unseen solid block inside a drawn ship. */
public class ShellBlock extends Block {
    public ShellBlock(Properties p) { super(p); }
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(BlockState s, net.minecraft.world.level.BlockGetter l,
            net.minecraft.core.BlockPos p, net.minecraft.world.phys.shapes.CollisionContext c) {
        return Moon2.on() ? net.minecraft.world.phys.shapes.Shapes.block() : net.minecraft.world.phys.shapes.Shapes.empty();
    }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected boolean propagatesSkylightDown(BlockState s, net.minecraft.world.level.BlockGetter l, net.minecraft.core.BlockPos p) { return true; }
    @Override protected float getShadeBrightness(BlockState s, net.minecraft.world.level.BlockGetter l, net.minecraft.core.BlockPos p) { return 1f; }
}
