/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A back-room fence: buys hot loot at 70%. */
public class FenceDeskBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<FenceDeskBlock> CODEC = simpleCodec(FenceDeskBlock::new);
    public static final double RATE = 0.70;
    private static final VoxelShape SHAPE = Block.box(0, 0, 1, 16, 15, 15);

    public FenceDeskBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos p, Player pl, InteractionHand h, BlockHitResult hit) {
        if (net.indcomplex.underworld.Hot.is(stack)) { if (!l.isClientSide && pl instanceof ServerPlayer sp0) net.indcomplex.underworld.Fences.sell(sp0, l, p); return ItemInteractionResult.sidedSuccess(l.isClientSide); }
        if (!SecItems.isLoot(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (l.isClientSide) return ItemInteractionResult.SUCCESS;
        if (pl instanceof ServerPlayer sp) redeem(sp, l, p);
        return ItemInteractionResult.CONSUME;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (!l.isClientSide && pl instanceof ServerPlayer sp0) { net.indcomplex.underworld.Fences.talk(sp0, l, p); return InteractionResult.CONSUME; }
        if (!l.isClientSide) pl.displayClientMessage(Component.literal("\"Got hot cash, bonds or gold? I pay 70 cents on the dollar. No questions.\" (hold the loot and right-click)"), true);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    static void redeem(ServerPlayer sp, Level l, BlockPos p) {
        long total = 0; int n = 0;
        var inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (SecItems.isLoot(s)) { total += SecItems.value(s); n += s.getCount(); inv.setItem(i, ItemStack.EMPTY); }
        }
        long pay = Math.round(total * RATE);
        Hooks.deposit.deposit(sp, pay, "Fence");
        l.playSound(null, p, ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 1f, 1f);
        sp.displayClientMessage(Component.literal("Fence paid $" + String.format("%,d", pay) + " for " + n + " items (70% of $" + String.format("%,d", total) + ")").withStyle(ChatFormatting.GREEN), true);
    }
}
