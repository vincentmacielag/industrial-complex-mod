/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.heists;

import com.mojang.serialization.MapCodec;
import net.indcomplex.security.Alarms;
import net.indcomplex.security.SecConfig;
import net.indcomplex.security.SecItems;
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
import net.minecraft.world.phys.BlockHitResult;

/** Casino count-room rack of gold plaques. Same behaviour as the vault shelf: take when stocked, alarm, restock on the vault timer. */
public class PlaqueRackBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<PlaqueRackBlock> CODEC = simpleCodec(PlaqueRackBlock::new);
    public static final BooleanProperty STOCKED = BooleanProperty.create("stocked");

    public PlaqueRackBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(STOCKED, true));
    }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, STOCKED); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }

    /** 3-5 plaques, each worth $5k, $10k or $25k. */
    public static java.util.List<ItemStack> plaques(RandomSource r) {
        java.util.List<ItemStack> out = new java.util.ArrayList<>();
        int n = 3 + r.nextInt(3);
        for (int i = 0; i < n; i++) {
            float f = r.nextFloat();
            long v = f < 0.55f ? 5000 : f < 0.9f ? 10000 : 25000;
            ItemStack s = new ItemStack(HBlocks.CASINO_PLAQUE.get());
            s.set(SecItems.LOOT_VALUE.get(), v);
            out.add(s);
        }
        return out;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!(pl instanceof ServerPlayer sp) || !(l instanceof ServerLevel sl)) return InteractionResult.PASS;
        if (!SecConfig.heists()) { sp.displayClientMessage(Component.literal("Empty (heists are disabled)."), true); return InteractionResult.CONSUME; }
        if (!s.getValue(STOCKED)) { sp.displayClientMessage(Component.literal("Cleaned out. Restocks in about " + net.indcomplex.security.Restock.minutesLeft(sl, p, false) + " min."), true); return InteractionResult.CONSUME; }
        sl.setBlock(p, s.setValue(STOCKED, false), 3);
        var rackLoot = plaques(sl.random);
        for (ItemStack it : rackLoot) if (!sp.getInventory().add(it)) sp.drop(it, false);
        net.indcomplex.news.News.robbed(sl, sp, "casino", rackLoot, p);
        sl.playSound(null, p, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.BLOCKS, 1f, 1.2f);
        net.indcomplex.security.Restock.schedule(sl, p, false);
        net.indcomplex.security.Wanted.because(sp, "you robbed the casino");
        Alarms.raise(sl, p, sp, 48, false, 3);
        sp.displayClientMessage(Component.literal("Plaques grabbed. Get out of there!").withStyle(ChatFormatting.GOLD), true);
        return InteractionResult.CONSUME;
    }

    @Override protected void tick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) {
        if (!s.getValue(STOCKED)) l.setBlock(p, s.setValue(STOCKED, true), 3);
    }
}
