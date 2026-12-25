/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharmalab;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** The filtered air unit that makes a roofed room a clean zone. */
public class AirUnitBlock extends Block {
    public AirUnitBlock(Properties p) { super(p); }

    @Override public void appendHoverText(ItemStack s, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Makes a clean zone for pharma lab machines" + (net.indcomplex.chips.FabLane.on() ? " and the EUV scanner" : "") + " within " + CleanZone.RANGE + " blocks.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("The machine also needs a roof above it.").withStyle(ChatFormatting.GRAY));
    }
}
