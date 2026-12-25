/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A machined part. Carries a hidden quality grade that a CMM Quality Lab reveals. */
public class PartItem extends Item {
    public final String material;
    public PartItem(String material, Properties p) { super(p); this.material = material; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        if (material != null) tip.add(Component.literal("Material: " + material).withStyle(ChatFormatting.GRAY));
        Integer g = stack.get(Machines.GRADE.get());
        if (g != null) {
            if (Boolean.TRUE.equals(stack.get(Machines.INSPECTED.get())))
                tip.add(Component.literal("Grade " + MachineItems.gradeLetter(g) + " (inspected)")
                        .withStyle(g == 0 ? ChatFormatting.GREEN : g == 1 ? ChatFormatting.YELLOW : ChatFormatting.RED));
            else tip.add(Component.literal("Not inspected: a CMM Quality Lab reveals its grade").withStyle(ChatFormatting.DARK_GRAY));
        }
        Jobs.producing(this).ifPresent(j -> tip.add(Component.literal("Made on: " + switch (j.kind()) {
            case TURNING -> j.minTier() >= 2 ? "CNC lathe" : "any lathe";
            case MILLING -> j.minTier() >= 3 ? "5-axis mill" : j.minTier() == 2 ? "CNC mill" : "any mill";
            case LASER -> "laser cutter"; case ASSEMBLY -> "assembly bay"; case ELECTRONICS -> "Electronics Assembly Line"; case LAYUP -> "composite layup cell"; case CURING -> "autoclave";
            case PRINT -> j.minTier() >= 3 ? "metal 3D printer" : j.minTier() == 2 ? "large-format 3D printer" : "any 3D printer"; default -> { String mo = MakesIndex.madeOn(this, 2); yield mo.isEmpty() ? "any suitable machine" : mo; } }).withStyle(ChatFormatting.DARK_GRAY)));
    }
}
