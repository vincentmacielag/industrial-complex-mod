/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/** The buyer's counter of a jewelry / pawn shop: pays 50% for clean goods; refuses stolen ones (take those to a fence). */
public class CounterBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<CounterBlock> CODEC = simpleCodec(CounterBlock::new);
    public static final double RATE = 0.50;
    public CounterBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos p, Player pl, InteractionHand h, BlockHitResult hit) {
        if (!Jewelry.isGoods(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (l.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!(pl instanceof ServerPlayer sp)) return ItemInteractionResult.CONSUME;
        if (Jewelry.isStolen(stack)) {
            sp.displayClientMessage(Component.literal("\"Where did you get THAT? I don't buy hot goods. Find a fence.\"").withStyle(ChatFormatting.RED), true);
            return ItemInteractionResult.CONSUME;
        }
        if (Hooks.isWanted.is(sp)) { sp.displayClientMessage(Component.literal("\"Not while the police are after you.\"").withStyle(ChatFormatting.RED), true); return ItemInteractionResult.CONSUME; }
        long pay = Math.round(Jewelry.value(stack) * RATE);
        int n = stack.getCount();
        stack.setCount(0);
        Hooks.deposit.deposit(sp, pay, "Buyer's counter");
        l.playSound(null, p, ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 1f, 1f);
        sp.displayClientMessage(Component.literal("Sold " + n + " for $" + String.format("%,d", pay) + " (50% of value)").withStyle(ChatFormatting.GREEN), true);
        return ItemInteractionResult.CONSUME;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (!l.isClientSide) pl.displayClientMessage(Component.literal("Buyer's counter: hold jewelry or gadgets and right-click to sell for half their value. Stolen goods: ask a fence."), true);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
}
