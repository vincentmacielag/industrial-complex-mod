/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Rechargeable power cell. Charge lives in the indcomplex:energy component (other modules' docks can charge it through Armor.setEnergy). */
public class PowerCellItem extends Item {
    public PowerCellItem(Properties p) { super(p.stacksTo(1)); }
    @Override public boolean isBarVisible(ItemStack s) { return true; }
    @Override public int getBarWidth(ItemStack s) { return Math.round(13f * Armor.energy(s) / Armor.MAX_ENERGY); }
    @Override public int getBarColor(ItemStack s) { float f = (float) Armor.energy(s) / Armor.MAX_ENERGY; return Mth.hsvToRgb(0.5f * f, 0.85f, 1f) ; }
    @Override
    public void appendHoverText(ItemStack s, Item.TooltipContext ctx, List<Component> out, TooltipFlag f) {
        int e = Armor.energy(s);
        out.add(Component.translatableWithFallback("tooltip.indcomplex.charge", "Charge: %s%%", Math.round(100f * e / Armor.MAX_ENERGY))
                .withStyle(e > 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
        out.add(Component.translatableWithFallback("tooltip.indcomplex.cell_use", "Keep it in your inventory: the Exo suit loads it by itself when empty. Recharge in a Charging Station.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
