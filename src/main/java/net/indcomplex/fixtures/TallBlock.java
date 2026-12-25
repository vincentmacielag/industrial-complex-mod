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
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Two cells high (half = lower|upper); places and breaks as one piece. */
public class TallBlock extends FixtureBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    private final Shapes4 upper;

    public TallBlock(Properties p, Shapes4 lower, Shapes4 upper) {
        super(p, lower); this.upper = upper;
        registerDefaultState(defaultBlockState().setValue(HALF, DoubleBlockHalf.LOWER));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, HALF); }
    @Override protected VoxelShape getShape(BlockState st, BlockGetter l, BlockPos p, CollisionContext c) {
        return (st.getValue(HALF) == DoubleBlockHalf.LOWER ? shapes : upper).get(st.getValue(FACING));
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        BlockPos p = c.getClickedPos();
        if (p.getY() >= c.getLevel().getMaxBuildHeight() - 1 || !c.getLevel().getBlockState(p.above()).canBeReplaced(c)) return null;
        return super.getStateForPlacement(c);
    }
    @Override public void setPlacedBy(Level lv, BlockPos p, BlockState st, LivingEntity who, ItemStack stack) {
        lv.setBlock(p.above(), st.setValue(HALF, DoubleBlockHalf.UPPER), 3);
    }
    @Override protected BlockState updateShape(BlockState st, Direction d, BlockState n, LevelAccessor lv, BlockPos p, BlockPos np) {
        DoubleBlockHalf h = st.getValue(HALF);
        if (d.getAxis() == Direction.Axis.Y && (h == DoubleBlockHalf.LOWER) == (d == Direction.UP))
            return n.is(this) && n.getValue(HALF) != h ? n.setValue(HALF, h) : Blocks.AIR.defaultBlockState();
        return st;
    }
    @Override public BlockState playerWillDestroy(Level lv, BlockPos p, BlockState st, Player who) {
        // creative: take the lower half away first so it drops nothing
        if (!lv.isClientSide && who.isCreative() && st.getValue(HALF) == DoubleBlockHalf.UPPER && lv.getBlockState(p.below()).is(this)) lv.setBlock(p.below(), Blocks.AIR.defaultBlockState(), 35);
        return super.playerWillDestroy(lv, p, st, who);
    }
    /** Both halves of the one at pos get the same value. */
    <T extends Comparable<T>> void setBoth(Level lv, BlockPos pos, BlockState st, net.minecraft.world.level.block.state.properties.Property<T> prop, T value) {
        BlockPos low = st.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
        for (BlockPos q : new BlockPos[]{low, low.above()}) {
            BlockState s = lv.getBlockState(q);
            if (s.is(this)) lv.setBlock(q, s.setValue(prop, value), 2 | 16);
        }
    }
}
