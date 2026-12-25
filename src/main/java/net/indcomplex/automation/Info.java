/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** Tooltip helpers: every automation item shows what it does + where it sits in the progression. */
public final class Info {
    private Info() {}

    public static void tip(List<Component> out, String id) {
        out.add(Component.translatable("tooltip.indcomplex." + id + ".1").withStyle(ChatFormatting.GRAY));
        out.add(Component.translatable("tooltip.indcomplex." + id + ".2").withStyle(ChatFormatting.GRAY));
        out.add(Component.translatable("tooltip.indcomplex." + id + ".tier").withStyle(ChatFormatting.DARK_AQUA));
    }

    public static class InfoBlockItem extends BlockItem {
        private final String id;
        public InfoBlockItem(String id, Block b, Properties p) { super(b, p); this.id = id; }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) { tip(t, id); }
    }

    public static class InfoItem extends Item {
        private final String id;
        public InfoItem(String id, Properties p) { super(p); this.id = id; }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) { tip(t, id); }
    }
}
