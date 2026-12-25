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
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Plain coaster track: joins up and slopes by itself like a rail, but needs nothing under it. */
public class CoasterTrackBlock extends RailBlock {
    public CoasterTrackBlock(Properties p) { super(p); }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { return true; }

    /** a rail drops when its support goes; this one stays up */
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (!level.isClientSide && level.getBlockState(pos).is(this)) updateState(state, level, pos, block);
    }

    @Override public float getRailMaxSpeed(BlockState state, Level level, BlockPos pos, AbstractMinecart cart) {
        return maxFor(state.getValue(SHAPE), cart);
    }

    /** coaster cars run fast on straights and slower through turns and slopes so they stay on; other carts as on rails */
    static float maxFor(net.minecraft.world.level.block.state.properties.RailShape shape, AbstractMinecart cart) {
        if (!(cart instanceof CoasterCar)) return 0.4f;
        boolean straight = shape == net.minecraft.world.level.block.state.properties.RailShape.NORTH_SOUTH
                || shape == net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST;
        // turns are banked, so they are taken faster than slopes
        return straight ? 0.8f : shape.isAscending() ? 0.5f : 0.65f;
    }
}
