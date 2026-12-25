/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** A street lamp post. Placing the block (by hand, by id from a builder, or Lamps.place) grows the whole post: foot, poles and the arm with its lantern on top.
 *  The head lights at dusk and goes dark after sunrise (Glow.lampOn); other modules may place `indcomplex:street_lamp` by id. */
public class LampBlock extends Block {
    public enum Part implements StringRepresentable {
        BASE("base"), POLE("pole"), HEAD("head");
        private final String n; Part(String n) { this.n = n; }
        @Override public String getSerializedName() { return n; }
    }
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public static final int HEIGHT = 5;     // foot + 3 poles + head, in blocks (a bit over 5 m with the arm)

    private static final VoxelShape POLE_S = Block.box(6, 0, 6, 10, 16, 10), BASE_S = Block.box(4, 0, 4, 12, 16, 12);
    private static final VoxelShape[] HEAD_S = new VoxelShape[4];
    static {
        for (int i = 0; i < 4; i++) {
            Direction d = Direction.from2DDataValue(i);
            VoxelShape arm = switch (d) {
                case NORTH -> Block.box(5, 5, 0, 11, 14, 9);
                case SOUTH -> Block.box(5, 5, 7, 11, 14, 16);
                case WEST -> Block.box(0, 5, 5, 9, 14, 11);
                default -> Block.box(7, 5, 5, 16, 14, 11);
            };
            HEAD_S[i] = Shapes.or(Block.box(6, 0, 6, 10, 13, 10), arm);
        }
    }

    public LampBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(PART, Part.BASE).setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(PART, FACING, LIT); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
        return switch (s.getValue(PART)) { case BASE -> BASE_S; case POLE -> POLE_S; default -> HEAD_S[s.getValue(FACING).get2DDataValue()]; };
    }
    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) {
        return s.getValue(PART) == Part.HEAD ? Block.box(6, 0, 6, 10, 16, 10) : getShape(s, g, p, c);
    }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public ItemStack getCloneItemStack(LevelReader l, BlockPos p, BlockState s) { return new ItemStack(Routines.LAMP_ITEM.get()); }
    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder b) {
        return s.getValue(PART) == Part.BASE ? List.of(new ItemStack(Routines.LAMP_ITEM.get())) : List.of();
    }
    @Override protected boolean isRandomlyTicking(BlockState s) { return s.getValue(PART) == Part.HEAD; }
    @Override protected void randomTick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) { Lamps.sync(l, p, s, Hours.tod(l)); }

    /** Growing the post when a bare base is placed (idempotent: builders may also place the poles themselves). */
    @Override protected void onPlace(BlockState s, Level l, BlockPos p, BlockState old, boolean moved) {
        if (l.isClientSide || s.getValue(PART) != Part.BASE || old.is(this)) return;
        Lamps.grow(l, p, s.getValue(FACING), HEIGHT);
    }
    @Override protected BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor l, BlockPos p, BlockPos np) {
        Part part = s.getValue(PART);
        if (d == Direction.DOWN && part != Part.BASE && !n.is(this)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        if (d == Direction.UP && part != Part.HEAD && !n.is(this)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        return super.updateShape(s, d, n, l, p, np);
    }
}
