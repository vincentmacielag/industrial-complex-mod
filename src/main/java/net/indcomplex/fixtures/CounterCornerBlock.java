/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fixtures;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The turn of a checkout counter. Its fronts are on {@code facing} and the next side clockwise; a player placing one gets the turn that
 * puts no front against the counters it joins.
 */
public class CounterCornerBlock extends FixtureBlock {
    public CounterCornerBlock(Properties p, Shapes4 shapes) { super(p, shapes); }

    private boolean counter(BlockPlaceContext c, Direction d) {
        var b = c.getLevel().getBlockState(c.getClickedPos().relative(d)).getBlock();
        return b == Fixtures.get("checkout_counter") || b == this;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction look = c.getHorizontalDirection().getOpposite();
        for (Direction d : new Direction[]{look, look.getCounterClockWise(), look.getClockWise(), look.getOpposite()})
            if (counter(c, d.getOpposite()) && counter(c, d.getCounterClockWise()) && !counter(c, d) && !counter(c, d.getClockWise()))
                return defaultBlockState().setValue(FACING, d);
        return super.getStateForPlacement(c);
    }
}
