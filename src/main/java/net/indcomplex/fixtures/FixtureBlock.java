/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fixtures;

import net.indcomplex.property.Protection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A one-cell fixture with a front: facing = the side the player stands on. */
public class FixtureBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    final Shapes4 shapes;

    public FixtureBlock(Properties p, Shapes4 shapes) {
        super(p); this.shapes = shapes;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override protected VoxelShape getShape(BlockState st, BlockGetter l, BlockPos p, CollisionContext c) { return shapes.get(st.getValue(FACING)); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }

    /** May this player change what a fixture shows? */
    static boolean mayChange(Player p, BlockPos pos) { return p.mayBuild() && Protection.canBuild(p, pos); }

    /** Sneak + empty hand on something with goods or a colour: change it. */
    static InteractionResult cycle(BlockState st, Level lv, BlockPos pos, Player p) {
        if (!(st.getBlock() instanceof Cycles c) || !p.isSecondaryUseActive()) return InteractionResult.PASS;
        if (!mayChange(p, pos)) return InteractionResult.PASS;
        if (!lv.isClientSide) c.cycle(lv, pos, st, p);
        return InteractionResult.sidedSuccess(lv.isClientSide);
    }

    public interface Cycles { void cycle(Level lv, BlockPos pos, BlockState st, Player p); }

    static <T extends Enum<T> & net.minecraft.util.StringRepresentable> T next(net.minecraft.world.level.block.state.properties.EnumProperty<T> prop, T now) {
        java.util.List<T> v = java.util.List.copyOf(prop.getPossibleValues());
        java.util.List<T> sorted = new java.util.ArrayList<>(v); java.util.Collections.sort(sorted);
        return sorted.get((sorted.indexOf(now) + 1) % sorted.size());
    }
    static void say(Player p, String key, String what) {
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable(key, net.minecraft.network.chat.Component.translatable("goods.indcomplex." + what)), true);
    }

    @Override protected InteractionResult useWithoutItem(BlockState st, Level lv, BlockPos pos, Player p, BlockHitResult hit) { return cycle(st, lv, pos, p); }
}
