/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One cell of a garage door. It has no block entity; the whole door works out its size from its neighbours. */
public class DoorPanelBlock extends Block {
    public static final MapCodec<DoorPanelBlock> CODEC = simpleCodec(DoorPanelBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty LIFT = IntegerProperty.create("lift", 0, 4);
    /** how far the bottom seal stays below the lintel when open, in blocks */
    public static final double LIP = 0.5;

    public DoorPanelBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIFT, 0));
    }

    @Override protected MapCodec<? extends Block> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, LIFT); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean isPathfindable(BlockState s, PathComputationType t) { return s.getValue(LIFT) == 4; }

    /** A box in "facing north" coordinates (pixels, front at z = 0), turned to the facing. */
    static VoxelShape box(Direction f, double x0, double y0, double z0, double x1, double y1, double z1) {
        return switch (f) {
            case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
            case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
            case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }

    /** Height of the curtain's bottom edge above the door's bottom, in blocks. */
    public static double bottom(int lift, int height) { return lift / 4.0 * (height - LIP); }

    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int lift = s.getValue(LIFT);
        Direction f = s.getValue(FACING);
        if (lift == 0) return box(f, 0, 0, 0, 16, 16, 3);
        if (lift == 4) return Shapes.empty();
        int[] at = Door.place(level, pos, s);
        double from = bottom(lift, at[3]) - at[2];
        if (from >= 1) return Shapes.empty();
        return box(f, 0, Math.max(0, from) * 16, 0, 16, 16, 3);
    }

    /** Outline (what the crosshair can hit): the curtain; when open only the roll at the top and the two jamb tracks. */
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int lift = s.getValue(LIFT);
        Direction f = s.getValue(FACING);
        if (lift == 0) return box(f, 0, 0, 0, 16, 16, 3);
        int[] at = Door.place(level, pos, s);
        double from = lift == 4 ? 2 : bottom(lift, at[3]) - at[2];
        VoxelShape out = from >= 1 ? Shapes.empty() : box(f, 0, Math.max(0, from) * 16, 0, 16, 16, 3);
        if (at[2] == at[3] - 1) out = Shapes.or(out, box(f, 0, 8, 0, 16, 16, 7));
        if (at[0] == 0) out = Shapes.or(out, box(f, 14.5, 0, 0, 16, 16, 4));          // viewer's left = high x when facing north
        if (at[0] == at[1] - 1) out = Shapes.or(out, box(f, 0, 0, 0, 1.5, 16, 4));
        return out;
    }

    @Override protected VoxelShape getOcclusionShape(BlockState s, BlockGetter l, BlockPos p) { return Shapes.empty(); }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player p, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;   // the server side runs in DoorEvents, ahead of claim protection
        return InteractionResult.CONSUME;
    }

    @Override protected void neighborChanged(BlockState s, Level level, BlockPos pos, Block block, BlockPos from, boolean moved) {
        if (level instanceof ServerLevel sl) DoorControl.redstone(sl, pos);
    }

    @Override protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource rnd) { DoorControl.tick(level, pos); }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState s, Player p) {
        if (level instanceof ServerLevel sl) DoorControl.breakDoor(sl, pos, !p.isCreative());
        return super.playerWillDestroy(level, pos, s, p);
    }

    @Override public void onBlockExploded(BlockState s, Level level, BlockPos pos, Explosion ex) {
        if (level instanceof ServerLevel sl) DoorControl.breakDoor(sl, pos, true);
        super.onBlockExploded(s, level, pos, ex);
    }
}
