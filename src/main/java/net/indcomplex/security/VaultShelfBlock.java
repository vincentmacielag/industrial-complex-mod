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
import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Rack inside the bank vault. Right-click while stocked to take the loot; restocks when the vault re-locks. */
public class VaultShelfBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<VaultShelfBlock> CODEC = simpleCodec(VaultShelfBlock::new);
    public static final BooleanProperty STOCKED = BooleanProperty.create("stocked");
    public static final EnumProperty<Loot.ShelfKind> KIND = EnumProperty.create("kind", Loot.ShelfKind.class);

    public VaultShelfBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(STOCKED, true).setValue(KIND, Loot.ShelfKind.CASH));
    }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, STOCKED, KIND); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!(pl instanceof ServerPlayer sp) || !(l instanceof ServerLevel sl)) return InteractionResult.PASS;
        if (!SecConfig.heists()) { sp.displayClientMessage(Component.literal("Empty (heists are disabled)."), true); return InteractionResult.CONSUME; }
        if (!s.getValue(STOCKED)) { sp.displayClientMessage(Component.literal("Cleaned out. Restocks in about " + Restock.minutesLeft(sl, p, false) + " min."), true); return InteractionResult.CONSUME; }
        sl.setBlock(p, s.setValue(STOCKED, false), 3);
        var shelfLoot = Loot.shelf(s.getValue(KIND), sl.random);
        for (ItemStack it : shelfLoot) {
            if (!sp.getInventory().add(it)) sp.drop(it, false);
        }
        net.indcomplex.news.News.robbed(sl, sp, "bank", shelfLoot, p);
        sl.playSound(null, p, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.BLOCKS, 1f, 1f);
        Restock.schedule(sl, p, false);
        Wanted.because(sp, "you robbed the bank");
        Alarms.raise(sl, p, sp, 48, false, 3);
        sp.displayClientMessage(Component.literal("Loot grabbed. Get out of there!").withStyle(ChatFormatting.GOLD), true);
        return InteractionResult.CONSUME;
    }

    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) {
        if (!s.getValue(STOCKED)) l.setBlock(p, s.setValue(STOCKED, true), 3);
    }
}
