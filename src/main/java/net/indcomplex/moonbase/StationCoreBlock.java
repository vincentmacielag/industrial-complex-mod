/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moonbase;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** The control rack of a station module; sneak and right-click to pack the module up. */
public class StationCoreBlock extends Block {
    public StationCoreBlock(Properties p) { super(p); }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel lv && player instanceof ServerPlayer p) {
            if (p.isShiftKeyDown()) StationItem.packUp(lv, pos, p);
            else p.displayClientMessage(Component.literal("Station module. Sneak and right-click to pack it up."), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
