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
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** A board flat against the wall behind it; neighbours of the same colour and facing join into one long board. */
public class SignBoardBlock extends FixtureBlock implements FixtureBlock.Cycles {
    public enum Tint implements StringRepresentable {
        GREEN, RED, BLUE, BLACK, CREAM, YELLOW;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    /** left = the left end as seen from the front. */
    public enum Part implements StringRepresentable {
        SINGLE, LEFT, MIDDLE, RIGHT;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final EnumProperty<Tint> COLOR = EnumProperty.create("color", Tint.class);
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    public SignBoardBlock(Properties p, Shapes4 shapes) {
        super(p, shapes);
        registerDefaultState(defaultBlockState().setValue(COLOR, Tint.GREEN).setValue(PART, Part.SINGLE));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, COLOR, PART); }

    private boolean joins(BlockState me, BlockState o) { return o.is(this) && o.getValue(FACING) == me.getValue(FACING) && o.getValue(COLOR) == me.getValue(COLOR); }
    private BlockState join(BlockState st, BlockGetter lv, BlockPos p) {
        Direction f = st.getValue(FACING);
        boolean left = joins(st, lv.getBlockState(p.relative(f.getClockWise()))), right = joins(st, lv.getBlockState(p.relative(f.getCounterClockWise())));
        return st.setValue(PART, left ? right ? Part.MIDDLE : Part.RIGHT : right ? Part.LEFT : Part.SINGLE);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction face = c.getClickedFace();
        BlockState st = defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() ? face : c.getHorizontalDirection().getOpposite());
        return join(st, c.getLevel(), c.getClickedPos());
    }
    @Override protected BlockState updateShape(BlockState st, Direction d, BlockState n, LevelAccessor lv, BlockPos p, BlockPos np) {
        return d.getAxis().isHorizontal() ? join(st, lv, p) : st;
    }
    @Override public void cycle(Level lv, BlockPos pos, BlockState st, Player p) {
        // the whole run changes colour together
        Direction f = st.getValue(FACING);
        Tint next = next(COLOR, st.getValue(COLOR));
        BlockPos start = pos;
        for (int i = 0; i < 32 && joins(st, lv.getBlockState(start.relative(f.getClockWise()))); i++) start = start.relative(f.getClockWise());
        java.util.List<BlockPos> run = new java.util.ArrayList<>();
        for (BlockPos q = start; run.size() < 64 && joins(st, lv.getBlockState(q)); q = q.relative(f.getCounterClockWise())) run.add(q);
        for (BlockPos q : run) lv.setBlock(q, lv.getBlockState(q).setValue(COLOR, next), 2 | 16);
        for (BlockPos q : run) lv.setBlock(q, join(lv.getBlockState(q), lv, q), 2 | 16);
        say(p, "fixtures.indcomplex.color", "color_" + next.getSerializedName());
    }
}
