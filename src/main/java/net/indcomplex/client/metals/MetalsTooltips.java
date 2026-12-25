/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.metals;

import net.indcomplex.IndComplex;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.Smelters;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.LinkedHashSet;
import java.util.Set;

/** "Smelt in: ..." and "Made in: ..." lines on every ore, raw metal and ingot the smelters use or make. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class MetalsTooltips {
    private MetalsTooltips() {}

    @SubscribeEvent
    public static void tip(ItemTooltipEvent e) {
        Item it = e.getItemStack().getItem();
        Set<String> smelt = new LinkedHashSet<>(), made = new LinkedHashSet<>();
        for (SmeltRecipe r : Smelters.ALL) {
            for (SmeltRecipe.In in : r.inputs()) if (in.items().contains(it)) smelt.add(r.furnace().display);
            if (r.output().get() == it) made.add(r.furnace().display);
        }
        if (!smelt.isEmpty()) e.getToolTip().add(Component.literal("Smelt in: " + String.join(", ", smelt)).withStyle(ChatFormatting.GOLD));
        if (!made.isEmpty()) e.getToolTip().add(Component.literal("Made in: " + String.join(", ", made)).withStyle(ChatFormatting.AQUA));
    }
}
