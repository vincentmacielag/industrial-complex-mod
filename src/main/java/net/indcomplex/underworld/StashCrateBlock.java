/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import com.mojang.serialization.MapCodec;
import net.indcomplex.security.BoltCuttersItem;
import net.indcomplex.security.ThermalDrillItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A faction's stash: a goods crate (stolen goods) or a safe (clean cash). Needs bolt cutters or a thermal drill. Refills when the site restocks. */
public class StashCrateBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<StashCrateBlock> CODEC = simpleCodec(StashCrateBlock::new);
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    public static final BooleanProperty CASH = BooleanProperty.create("cash");
    private static final VoxelShape SHAPE = Block.box(0.5, 0, 1.5, 15.5, 13, 14.5);

    public StashCrateBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false).setValue(CASH, false)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, OPEN, CASH); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(FACING).getAxis() == Direction.Axis.X ? Block.box(1.5, 0, 0.5, 14.5, 13, 15.5) : SHAPE;
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos p, Player pl, InteractionHand h, BlockHitResult hit) {
        boolean tool = stack.getItem() instanceof BoltCuttersItem || stack.getItem() instanceof ThermalDrillItem;
        if (!tool) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (l.isClientSide) return ItemInteractionResult.SUCCESS;
        if (pl instanceof ServerPlayer sp && l instanceof ServerLevel sl) Underworld.crack(sl, p, sp);
        return ItemInteractionResult.CONSUME;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (pl instanceof ServerPlayer sp && l instanceof ServerLevel sl) {
            Underworld.touch(sl, p, sp);
            sp.displayClientMessage(Component.literal(s.getValue(CASH) ? "A locked safe. Bolt cutters or a thermal drill, right-click. The guards will not like it." : "A locked stash crate. Bolt cutters or a thermal drill, right-click. The guards will not like it.").withStyle(ChatFormatting.GOLD), true);
        }
        return InteractionResult.CONSUME;
    }
}
