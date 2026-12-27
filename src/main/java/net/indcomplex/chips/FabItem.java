/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chips;

import net.indcomplex.aero.AeroPartItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A fab supply or half-made chip. Finished wafers say that they need inspecting before dicing. */
public class FabItem extends AeroPartItem {
    public FabItem(String material, Properties p) { super(material, p); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        super.appendHoverText(stack, ctx, tip, flag);
        String id = BuiltInRegistries.ITEM.getKey(this).getPath();
        boolean finished = ChipJobs.FAMILIES.stream().anyMatch(f -> id.equals(f.id() + "_wafer") || id.equals(f.id() + "_euv_wafer"));
        if (finished && !Boolean.TRUE.equals(stack.get(net.indcomplex.machine.Machines.INSPECTED.get())))
            tip.add(Component.literal("Inspect it in a CMM Quality Lab before dicing.").withStyle(ChatFormatting.GOLD));
        if (ChipJobs.SUPPLIES.contains("indcomplex:" + id)) tip.add(Component.literal("Volt & Wire sells it. A chip fab can also make it.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
