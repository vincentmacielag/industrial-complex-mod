/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Tall street light (7 m): placing the foot grows the whole pole with a double-arm head. Lights at night where the town (or a generator) supplies it. */
public class StreetLightBlock extends Block {
    public enum Part implements StringRepresentable {
        BASE("base"), POLE("pole"), HEAD("head");
        private final String n; Part(String n) { this.n = n; }
        @Override public String getSerializedName() { return n; }
    }
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty LIT = LightBlock.LIT, OFF = LightBlock.OFF;
    public static final int HEIGHT = 7;
    private static final VoxelShape POLE_S = Block.box(6.5, 0, 6.5, 9.5, 16, 9.5), BASE_S = Block.box(4.5, 0, 4.5, 11.5, 16, 11.5);

    public StreetLightBlock(Properties p) {
        super(p.lightLevel(s -> s.getValue(LIT) ? 15 : 0));
        registerDefaultState(stateDefinition.any().setValue(PART, Part.BASE).setValue(FACING, Direction.NORTH).setValue(LIT, false).setValue(OFF, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(PART, FACING, LIT, OFF); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
        return switch (s.getValue(PART)) { case BASE -> BASE_S; case POLE -> POLE_S; default -> {
            Direction d = s.getValue(FACING);
            VoxelShape arm = switch (d) {
                case NORTH -> Block.box(6, 8, 0, 10, 14, 9); case SOUTH -> Block.box(6, 8, 7, 10, 14, 16);
                case WEST -> Block.box(0, 8, 6, 9, 14, 10); default -> Block.box(7, 8, 6, 16, 14, 10); };
            yield Shapes.or(Block.box(6.5, 0, 6.5, 9.5, 14, 9.5), arm); } };
    }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
        return s.getValue(PART) == Part.HEAD ? Block.box(6.5, 0, 6.5, 9.5, 16, 9.5) : getShape(s, g, p, c);
    }
    @Override public ItemStack getCloneItemStack(LevelReader l, BlockPos p, BlockState s) { return new ItemStack(Power.STREET_LIGHT.get()); }
    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder b) {
        return s.getValue(PART) == Part.BASE ? List.of(new ItemStack(Power.STREET_LIGHT.get())) : List.of();
    }

    @Override protected void onPlace(BlockState s, Level l, BlockPos p, BlockState old, boolean moved) {
        if (!(l instanceof ServerLevel sl) || old.is(this)) return;
        if (s.getValue(PART) == Part.BASE) grow(l, p, s.getValue(FACING), s.getValue(LIT));   // a builder's base is lit: its head must be a town light too
        if (s.getValue(PART) == Part.HEAD) { LightData d = LightData.get(sl); d.add(p); if (s.getValue(LIT)) d.addCivic(p); sl.scheduleTick(p, this, 2); }
    }
    /** Idempotent: builders may place the poles themselves. */
    public static void grow(Level l, BlockPos base, Direction f) { grow(l, base, f, false); }
    public static void grow(Level l, BlockPos base, Direction f, boolean lit) {
        Block b = Power.STREET_LIGHT.get();
        for (int i = 1; i < HEIGHT; i++) {
            BlockPos q = base.above(i);
            BlockState cur = l.getBlockState(q);
            if (cur.is(b)) continue;
            if (!cur.canBeReplaced()) return;
            l.setBlock(q, b.defaultBlockState().setValue(PART, i == HEIGHT - 1 ? Part.HEAD : Part.POLE).setValue(FACING, f).setValue(LIT, lit), 3);
        }
    }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean moved) {
        if (l instanceof ServerLevel sl && !n.is(this)) LightData.get(sl).remove(p);
        super.onRemove(s, l, p, n, moved);
    }
    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { PowerGrid.evalLight(l, p); }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor l, BlockPos p, BlockPos np) {
        Part part = s.getValue(PART);
        if (d == Direction.DOWN && part != Part.BASE && !n.is(this)) return Blocks.AIR.defaultBlockState();
        if (d == Direction.UP && part != Part.HEAD && !n.is(this)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(s, d, n, l, p, np);
    }
}
