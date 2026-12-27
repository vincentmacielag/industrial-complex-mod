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
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class BankTillBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<BankTillBlock> CODEC = simpleCodec(BankTillBlock::new);
    static final long RESTOCK = 36000;   // 30 real minutes
    private static final Map<Long, Long> EMPTY_UNTIL = new HashMap<>();   // pos -> game time it refills (resets on restart: full tills)
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 12, 14);

    public BankTillBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!(pl instanceof ServerPlayer sp) || !(l instanceof ServerLevel sl)) return InteractionResult.PASS;
        if (!rob(sp, sl, p, s)) sp.displayClientMessage(Component.literal("Teller window. Deposits and withdrawals: ask a teller.").withStyle(ChatFormatting.GRAY), true);
        return InteractionResult.CONSUME;
    }

    /** True when the player stands on the staff side (the till faces its customers). */
    static boolean behind(ServerPlayer p, BlockPos pos, BlockState st) {
        Direction f = st.getValue(FACING);
        Vec3 d = p.position().subtract(Vec3.atCenterOf(pos));
        return d.x * f.getStepX() + d.z * f.getStepZ() < -0.3;
    }

    /** Also used by /indc heist banktill. True = it was a robbery attempt from behind the counter (handled). */
    public static boolean rob(ServerPlayer sp, ServerLevel sl, BlockPos p, BlockState s) {
        if (!behind(sp, p, s)) return false;
        if (!SecConfig.heists()) { sp.displayClientMessage(Component.literal("The till is locked (heists are disabled)."), true); return true; }
        long gt = sl.getGameTime();
        long until = EMPTY_UNTIL.getOrDefault(p.asLong(), 0L);
        if (gt < until) { sp.displayClientMessage(Component.literal("This till is empty. Back in " + Math.max(1, (until - gt) / 1200) + " min.").withStyle(ChatFormatting.GRAY), true); return true; }
        EMPTY_UNTIL.put(p.asLong(), gt + RESTOCK);
        int total = 2000 + sl.random.nextInt(4001);   // $2-6k as 2-3 bundles
        int n = 2 + sl.random.nextInt(2);
        List<ItemStack> loot = new ArrayList<>();
        int left = total;
        for (int i = 0; i < n; i++) { int v = i == n - 1 ? left : left / (n - i); left -= v; loot.add(SecItems.cash(v)); }
        for (ItemStack it : loot) if (!sp.getInventory().add(it)) sp.drop(it, false);
        try { net.indcomplex.news.News.robbed(sl, sp, "bank", loot, p); } catch (Throwable ignored) { }
        sl.playSound(null, p, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1f, 1.2f);
        sp.displayClientMessage(Component.literal("Till robbed: $" + String.format("%,d", total)).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        try { Wanted.because(sp, "you robbed the bank"); Alarms.raise(sl, p, sp, 40, false, 2); } catch (Exception ex) { Wanted.raise(sp, 2, 0); }
        return true;
    }
}
