/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Range Control console. Use = pick the test tier (cycles 1-3). Sneak + use = start the test (or cancel a running one). */
public class RangeConsoleBlock extends PropBlock {
    public RangeConsoleBlock(Properties p) { super(p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(RangeConsoleBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new RangeConsoleBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide ? tick(t, Defense.CONSOLE_BE.get(), RangeConsoleBlockEntity::clientTick) : tick(t, Defense.CONSOLE_BE.get(), RangeConsoleBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof RangeConsoleBlockEntity be) {
            if (sp.isShiftKeyDown()) {
                if (be.running) be.finish(false, "Test cancelled.");
                else be.start(sp);
            } else if (be.running) sp.displayClientMessage(Component.literal("Test running: " + be.summary() + "  (sneak + use to cancel)"), true);
            else {
                be.cycleTier();
                sp.displayClientMessage(Component.literal("Missile certification tier " + be.tier + ": " + RangeConsoleBlockEntity.describe(be.tier)
                        + "   [sneak + use to start]"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
