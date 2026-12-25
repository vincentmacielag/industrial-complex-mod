/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Conveyor belt: flat, rising (UP) or falling (DOWN). Carries items to the block in front; pulls from a container/machine behind. */
public class ConveyorBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<Slope> SLOPE = EnumProperty.create("slope", Slope.class);

    public enum Slope implements StringRepresentable {
        FLAT, UP, DOWN;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
        public Slope next() { return values()[(ordinal() + 1) % 3]; }
    }

    private static final VoxelShape[][] SHAPES = new VoxelShape[4][3];
    private static final float[] STEP_UP = {6, 10, 13, 16};

    static {
        Direction[] hs = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
        for (int i = 0; i < 4; i++) {
            Direction f = hs[i];
            SHAPES[i][0] = rot(f, 0, 0, 0, 16, 5, 16);
            VoxelShape up = Shapes.empty(), down = Shapes.empty();
            for (int s = 0; s < 4; s++) {
                up = Shapes.or(up, rot(f, 0, 0, s * 4, 16, STEP_UP[s], s * 4 + 4));
                down = Shapes.or(down, rot(f, 0, 0, s * 4, 16, STEP_UP[3 - s], s * 4 + 4));
            }
            SHAPES[i][1] = up;
            SHAPES[i][2] = down;
        }
    }

    private static int idx(Direction f) {
        return switch (f) { case NORTH -> 0; case SOUTH -> 1; case WEST -> 2; default -> 3; };
    }

    /** Box in local coordinates (forward = +z) mapped onto facing f. */
    private static VoxelShape rot(Direction f, double x0, double y0, double z0, double x1, double y1, double z1) {
        double a = Math.toRadians(-f.toYRot());
        double c = Math.cos(a), s = Math.sin(a);
        double[] xs = new double[2], zs = new double[2];
        double[][] pts = {{x0 - 8, z0 - 8}, {x1 - 8, z1 - 8}};
        for (int i = 0; i < 2; i++) {
            xs[i] = pts[i][0] * c + pts[i][1] * s + 8;
            zs[i] = -pts[i][0] * s + pts[i][1] * c + 8;
        }
        return Block.box(Math.min(xs[0], xs[1]), y0, Math.min(zs[0], zs[1]), Math.max(xs[0], xs[1]), y1, Math.max(zs[0], zs[1]));
    }

    public ConveyorBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SLOPE, Slope.FLAT));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(ConveyorBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, SLOPE); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return SHAPES[idx(s.getValue(FACING))][s.getValue(SLOPE).ordinal()];
    }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ConveyorBE(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        return createTickerHelper(t, Automation.CONVEYOR_BE.get(), ConveyorBE::tick);
    }

    /** Empty-hand click cycles flat -> rising -> falling. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            Slope n = state.getValue(SLOPE).next();
            level.setBlock(pos, state.setValue(SLOPE, n), 3);
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.indcomplex.conveyor_slope_" + n.getSerializedName()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Things standing on the belt ride it. */
    @Override public void stepOn(Level level, BlockPos pos, BlockState state, Entity e) {
        if (e instanceof ItemEntity || e.isShiftKeyDown() || e instanceof net.indcomplex.automation.AutomatonEntity) return;
        Direction f = state.getValue(FACING);
        Vec3 d = e.getDeltaMovement();
        double along = d.x * f.getStepX() + d.z * f.getStepZ();
        if (along < 0.14) e.setDeltaMovement(d.add(f.getStepX() * 0.035, 0, f.getStepZ() * 0.035));
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof ConveyorBE be)
            for (var e : be.items) net.minecraft.world.Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, e.stack);
        super.onRemove(state, level, pos, newState, moved);
    }
}
