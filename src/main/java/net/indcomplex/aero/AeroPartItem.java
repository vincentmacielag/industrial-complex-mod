/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aero;

import net.indcomplex.machine.Machines;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.MakesIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** An aerospace part, engine or airframe: carries a quality grade and says which machine makes it. */
public class AeroPartItem extends Item {
    public final String material;
    public AeroPartItem(String material, Properties p) { super(p); this.material = material; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        if (material != null && !material.isEmpty()) tip.add(Component.literal("Material: " + material).withStyle(ChatFormatting.GRAY));
        Integer g = stack.get(Machines.GRADE.get());
        if (g != null) {
            if (Boolean.TRUE.equals(stack.get(Machines.INSPECTED.get())))
                tip.add(Component.literal("Grade " + MachineItems.gradeLetter(g) + " (inspected)").withStyle(g == 0 ? ChatFormatting.GREEN : g == 1 ? ChatFormatting.YELLOW : ChatFormatting.RED));
            else tip.add(Component.literal("Not inspected: a CMM Quality Lab reveals its grade").withStyle(ChatFormatting.DARK_GRAY));
        }
        String on = MakesIndex.madeOn(this, 3);
        if (!on.isEmpty()) tip.add(Component.literal("Made on: " + on).withStyle(ChatFormatting.DARK_GRAY));
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(this).getPath();
        if (id.endsWith("_untested")) tip.add(Component.literal("Untested: run it in a test stand to certify it (worth far more)").withStyle(ChatFormatting.RED));
        else if (id.endsWith("_engine") && AeroJobs.CERTIFIED.contains(id)) tip.add(Component.literal("Certified after a full test run").withStyle(ChatFormatting.GREEN));
    }
}
