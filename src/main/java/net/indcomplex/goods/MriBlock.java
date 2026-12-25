/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.goods;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The MRI scanner is drawn two blocks wide, two high and with its bed out in front. All of that is solid: the shape
 * reaches into the cells round it (never more than one block, which the game still collides with).
 */
public class MriBlock extends GoodsBlock {
    /** the model's solid parts facing north, in pixels: housing round the bore, then the bed */
    private static final double[][] PARTS = {
            {-8, 0, 2, 24, 8, 16}, {-8, 8, 2, 2, 22, 16}, {14, 8, 2, 24, 22, 16}, {-8, 22, 2, 24, 28, 16},
            {-5, 28, 4, 21, 31, 14}, {2, 8, 15, 14, 22, 16}, {4, 0, -15, 12, 11.6, 12}};
    private static final VoxelShape[] SHAPES = new VoxelShape[4];
    static {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            VoxelShape all = Shapes.empty();
            for (double[] b : PARTS) {
                double x0 = b[0], x1 = b[3], z0 = b[2], z1 = b[5];
                VoxelShape s = switch (d) {
                    case EAST -> Block.box(16 - z1, b[1], x0, 16 - z0, b[4], x1);
                    case SOUTH -> Block.box(16 - x1, b[1], 16 - z1, 16 - x0, b[4], 16 - z0);
                    case WEST -> Block.box(z0, b[1], 16 - x1, z1, b[4], 16 - x0);
                    default -> Block.box(x0, b[1], z0, x1, b[4], z1);
                };
                all = Shapes.or(all, s);
            }
            SHAPES[d.get2DDataValue()] = all;
        }
    }

    public MriBlock(Properties p, Use use) { super(p, Shapes.block(), Shapes.block(), use); }

    public static VoxelShape shape(Direction d) { return SHAPES[d.get2DDataValue()]; }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return shape(s.getValue(FACING)); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        BlockState state = super.getStateForPlacement(c);
        for (AABB b : shape(state.getValue(FACING)).toAabbs()) {
            AABB in = b.move(c.getClickedPos()).deflate(0.01);
            for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(in.minX, in.minY, in.minZ), BlockPos.containing(in.maxX, in.maxY, in.maxZ))) {
                if (q.equals(c.getClickedPos()) || c.getLevel().getBlockState(q).canBeReplaced()) continue;
                if (!c.getLevel().isClientSide && c.getPlayer() != null)
                    c.getPlayer().displayClientMessage(Component.literal("No room: the scanner is 2 wide, 2 high, with its bed out toward you."), true);
                return null;
            }
        }
        return state;
    }
}
