/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Ammunition of the launchers on the gunboat, of the Missile Launcher truck and of the jets. */
public class ShipMissileItem extends Item {
    private final String id;
    public ShipMissileItem(Properties p) { this("anti_ship_missile", p); }
    public ShipMissileItem(String id, Properties p) { super(p.stacksTo(4)); this.id = id; }
    @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.translatable("tip.indcomplex." + id + ".use").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("tip.indcomplex." + id + ".hit").withStyle(ChatFormatting.DARK_GRAY));
    }
}
