/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.construct;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** Site Planner and Wall Planner: right-click opens the builders' catalogue on the client. */
public class PlannerItem extends Item {
    private final boolean walls;
    public PlannerItem(boolean walls, Properties p) { super(p); this.walls = walls; }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) ConstructNet.openPlanner.accept(walls ? "walls" : "build");
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal(walls ? "Draw a wall with a gate between two points on your land." : "Choose a building and place its outline on your land.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Right-click to open the catalogue.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
