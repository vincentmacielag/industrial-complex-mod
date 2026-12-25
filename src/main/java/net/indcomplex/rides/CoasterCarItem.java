/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Right-click track to set the car on it. */
public class CoasterCarItem extends Item {
    public CoasterCarItem(Properties p) { super(p.stacksTo(1)); }

    @Override public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState state = level.getBlockState(pos);
        if (!state.is(BlockTags.RAILS)) return InteractionResult.PASS;
        Player player = ctx.getPlayer();
        if (level instanceof ServerLevel sl) {
            if (!Rides.on()) {
                if (player != null) player.displayClientMessage(Component.literal(Rides.OFF), true);
                return InteractionResult.FAIL;
            }
            CoasterCar car = Rides.CAR.get().create(sl);
            if (car == null) return InteractionResult.FAIL;
            double up = state.getBlock() instanceof BaseRailBlock rail && rail.getRailDirection(state, level, pos, null).isAscending() ? 0.5 : 0;
            if (player != null) car.setOwner(player.getUUID());
            car.setPos(pos.getX() + 0.5, pos.getY() + 0.0625 + up, pos.getZ() + 0.5);
            sl.addFreshEntity(car);
            if (player == null || !player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Right-click coaster track. Hold forward at a station to set off.").withStyle(ChatFormatting.DARK_GRAY));
        tip.add(Component.literal("Right-click a stopped car with another car to make a train (up to 6).").withStyle(ChatFormatting.DARK_GRAY));
    }
}
