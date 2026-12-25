/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** The locomotive, delivered "on paper": it goes onto a railway line by using it on that line's engine. */
public class LocoItem extends Item {
    public LocoItem(Properties p) { super(p.stacksTo(1)); }

    @Override public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Right-click a stopped train's engine to put it on that line").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Then: a dye on the engine paints it, a named Name Tag names it").withStyle(ChatFormatting.DARK_GRAY));
    }
}
