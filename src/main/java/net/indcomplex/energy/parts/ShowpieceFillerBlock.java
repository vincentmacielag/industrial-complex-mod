/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Invisible cell of a showpiece. Breaking it takes the whole showpiece down. */
public class ShowpieceFillerBlock extends BaseEntityBlock {
    public static final MapCodec<ShowpieceFillerBlock> CODEC = simpleCodec(ShowpieceFillerBlock::new);
    public ShowpieceFillerBlock(Properties p) { super(p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ShowpieceFillerBE(pos, state); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.block(); }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }
    @Override protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) { return true; }

    static BlockPos controllerOf(BlockGetter level, BlockPos pos) { return level.getBlockEntity(pos) instanceof ShowpieceFillerBE f ? f.controller() : null; }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos c = controllerOf(level, pos);
        return c == null ? InteractionResult.PASS : level.getBlockState(c).useWithoutItem(level, player, hit.withPosition(c));
    }
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos c = controllerOf(level, pos);
        if (!level.isClientSide && c != null && level.getBlockState(c).getBlock() instanceof ShowpieceBlock) ShowpieceBlock.dismantle(level, c, !player.isCreative());
        return super.playerWillDestroy(level, pos, state, player);
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            BlockPos c = controllerOf(level, pos);
            if (c != null && level.getBlockState(c).getBlock() instanceof ShowpieceBlock) ShowpieceBlock.dismantle(level, c, true);
        }
        super.onRemove(state, level, pos, newState, moved);
    }
    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        BlockPos c = controllerOf(level, pos);
        return c == null ? ItemStack.EMPTY : new ItemStack(level.getBlockState(c).getBlock());
    }
}
