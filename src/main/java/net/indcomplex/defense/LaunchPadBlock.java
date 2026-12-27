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
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.minecraft.core.BlockPos;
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

public class LaunchPadBlock extends MultiblockControllerBlock {
    public LaunchPadBlock(Properties p) { super(MachineType.LAUNCH_PAD, p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(LaunchPadBlock::new); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new LaunchPadBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        return level.isClientSide ? createTickerHelper(t, Defense.PAD_BE.get(), LaunchPadBlockEntity::clientTick)
                : createTickerHelper(t, Defense.PAD_BE.get(), LaunchPadBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof LaunchPadBlockEntity be) {
            if (be.phase == LaunchPadBlockEntity.IDLE) net.indcomplex.satellite.Retired.click(sp, be);   // 043: bought back
            else if (be.phase == LaunchPadBlockEntity.COUNTDOWN) sp.displayClientMessage(net.minecraft.network.chat.Component.literal("Countdown in progress: T-" + (be.countdown / 20 + 1)), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void dropContents(Level level, BlockPos pos, BlockEntity be) {
        if (be instanceof LaunchPadBlockEntity m)
            for (int i = 0; i < m.inv.getSlots(); i++)
                net.minecraft.world.Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, m.inv.getStackInSlot(i));
    }
}
