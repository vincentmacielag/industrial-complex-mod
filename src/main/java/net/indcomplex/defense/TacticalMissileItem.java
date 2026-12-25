/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class TacticalMissileItem extends Item {
    public TacticalMissileItem(Properties p) { super(p.stacksTo(4)); }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Load into a Missile Launcher, set X/Z, fire.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Range 40 - 600 blocks. Explodes on impact.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
