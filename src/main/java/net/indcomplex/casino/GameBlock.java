/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A casino game controller block (rendered entirely by its block-entity renderer). */
public class GameBlock extends BaseEntityBlock {
    public static final MapCodec<GameBlock> CODEC = simpleCodec(p -> new GameBlock(p, GameKind.SLOT));
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public final GameKind kind;

    public GameBlock(Properties p, GameKind kind) {
        super(p);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.INVISIBLE; }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction f = c.getHorizontalDirection().getOpposite();
        for (BlockPos p : kind.cells(c.getClickedPos(), f)) {
            if (!c.getLevel().getBlockState(p).canBeReplaced()) return null;
            if (p.getY() >= c.getLevel().getMaxBuildHeight()) return null;
        }
        return defaultBlockState().setValue(FACING, f);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState st, LivingEntity by, ItemStack stack) {
        placeFillers(level, pos, st);
    }
    public void placeFillers(Level level, BlockPos pos, BlockState st) {
        if (level.isClientSide) return;
        Direction f = st.getValue(FACING);
        BlockState filler = Casino.FILLER.get().defaultBlockState();
        for (int y = 0; y < kind.h; y++) for (int x = 0; x < kind.w; x++) for (int z = 0; z < kind.d; z++) {
            if (x == 0 && y == 0 && z == 0) continue;
            level.setBlock(GameKind.cell(pos, f, x, y, z), filler.setValue(FillerBlock.TALL, y > 0), 3);
        }
    }

    @Override protected void onRemove(BlockState st, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!st.is(newState.getBlock()) && !level.isClientSide) {
            for (BlockPos p : kind.cells(pos, st.getValue(FACING)))
                if (level.getBlockState(p).is(Casino.FILLER.get())) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }
        super.onRemove(st, level, pos, newState, moving);
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return switch (kind) {
            case SLOT -> Block.box(1, 0, 1, 15, 16, 15);
            case CASHIER -> Block.box(0, 0, 0, 16, 16, 16);
            default -> Block.box(0, 0, 0, 16, 14, 16);
        };
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
        if (!level.isClientSide && pl instanceof ServerPlayer sp && kind == GameKind.CASHIER && CasinoCrime.tryRobTill(sp, pos, s)) return InteractionResult.SUCCESS;
        if (!level.isClientSide && pl instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof GameBE be) be.interact(sp);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState st) { return new GameBE(pos, st); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState st, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Casino.GAME_BE.get(), GameBE::serverTick);
    }
}
