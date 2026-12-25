/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

/**
 * A full vertical loop, one block long on the ground and five high. It is a straight piece of track: a car that
 * arrives fast enough is carried round the ring and leaves on the far side; a slow one rolls back.
 */
public class CoasterLoopBlock extends CoasterPartBlock implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final double RADIUS = 2.5, SIDE = 0.6, MIN_SPEED = 0.35;
    /** length of the path in blocks */
    public static final double LENGTH = 2 * Math.PI * RADIUS + 1;

    public CoasterLoopBlock(Properties p) { super(Role.LOOP, p); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(FACING);
    }

    /** where the path is at t (0 to 1), from the block's low north west corner; the same curve both ways */
    public static Vec3 point(Direction d, double t) {
        double a = 2 * Math.PI * t;
        double f = -0.5 + t + RADIUS * Math.sin(a), up = RADIUS * (1 - Math.cos(a)), side = -SIDE * Math.sin(a);
        Direction r = d.getClockWise();
        return new Vec3(0.5 + d.getStepX() * f + r.getStepX() * side, 0.0625 + up, 0.5 + d.getStepZ() * f + r.getStepZ() * side);
    }

    /** the slope of the path at t in degrees: 0 level, 90 straight up, 180 upside down */
    public static float pitch(double t) {
        double a = 2 * Math.PI * t;
        float p = (float) Math.toDegrees(Math.atan2(2 * Math.PI * RADIUS * Math.sin(a), 1 + 2 * Math.PI * RADIUS * Math.cos(a)));
        return p < -0.001f ? p + 360 : p;
    }

    /** nothing solid where the ring and its cars go */
    public static boolean clear(Level level, BlockPos pos, Direction d) {
        for (int i = 0; i <= 64; i++) {
            Vec3 v = point(d, i / 64.0).add(pos.getX(), pos.getY(), pos.getZ());
            for (double up : new double[]{0.1, 0.8}) {
                BlockPos q = BlockPos.containing(v.x, v.y + up, v.z);
                if (q.equals(pos) || q.getY() <= pos.getY()) continue;
                if (level.isOutsideBuildHeight(q) || !level.getBlockState(q).getCollisionShape(level, q).isEmpty()) return false;
            }
        }
        return true;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction d = c.getHorizontalDirection();
        if (!clear(c.getLevel(), c.getClickedPos(), d)) {
            if (!c.getLevel().isClientSide && c.getPlayer() != null)
                c.getPlayer().displayClientMessage(Component.literal("No room for the loop: it needs 6 blocks of height and 3 blocks each way."), true);
            return null;
        }
        return defaultBlockState().setValue(SHAPE, d.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH).setValue(FACING, d);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CoasterLoopBlockEntity(pos, state); }
}
