/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/** A counter that opens an in-person shop: pharmacy counter (CityCare), HQ reception desk (that company's contracts), street dealer's table (syndicate meds). */
public class ShopBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<ShopBlock> CODEC = simpleCodec(p -> new ShopBlock(p, 0));
    /** 0 pharmacy counter, 1 HQ reception, 2 street dealer */
    public final int kind;
    public ShopBlock(Properties p, int kind) { super(p); this.kind = kind; registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide || !(pl instanceof ServerPlayer sp)) return InteractionResult.sidedSuccess(l.isClientSide);
        switch (kind) {
            case 0 -> Hooks.openService(sp, "citycare_pharmacy", true);
            case 1 -> {
                PharmaData.Placed hq = PharmaData.get(sp.getServer()).hqAt(p);
                String co = hq == null || hq.company.isEmpty() ? "halvorsen_biologics" : hq.company;
                Hooks.openService(sp, co, true);
            }
            default -> PharmaLabs.openDealer(sp, p);
        }
        return InteractionResult.CONSUME;
    }
}
