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

import java.util.List;

/** A pharma lab supply, half-finished lot or medicine: one plain line saying what to do with it. */
public class LabItem extends Item {
    private final String[] lines;

    public LabItem(Properties p, String... lines) { super(p); this.lines = lines; }

    @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        for (String l : lines) tip.add(Component.literal(l).withStyle(ChatFormatting.GRAY));
    }
}
