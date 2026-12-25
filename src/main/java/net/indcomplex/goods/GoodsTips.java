/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.goods;

import net.indcomplex.IndComplex;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.HashMap;
import java.util.Map;

/** A line of "what is this for" under each of the goods module's items. */
@EventBusSubscriber(modid = IndComplex.MODID)
public final class GoodsTips {
    private GoodsTips() {}

    public static final Map<String, String> TIPS = new HashMap<>();
    static {
        TIPS.put("chuck_jaws", "Part of a Lathe Chuck or Precision Vise");
        TIPS.put("end_mill_set", "Upgrade slot of a mill: 20% faster, wears out");
        TIPS.put("collet_set", "Upgrade slot of a lathe or mill: 1 part in 3 a grade better");
        TIPS.put("lathe_chuck", "Upgrade slot of a lathe: 20% faster");
        TIPS.put("precision_vise", "Upgrade slot of a mill: 15% faster");
        TIPS.put("cordless_drill", "Fast on stone and soil. Charges from a Power Cell you carry");
        TIPS.put("drill_chuck", "Part of a Cordless Drill");
        TIPS.put("planetary_gearset", "Part of a Cordless Drill");
        TIPS.put("electric_guitar", "Right-click to strum, crouch for the minor chords");
        TIPS.put("knife_blade", "Grind it with planks into a Chef Knife");
        TIPS.put("chef_knife", "Cuts cobwebs and leaves fast");
        TIPS.put("espresso_boiler", "Part of an Espresso Machine");
        TIPS.put("espresso_machine", "Place it, hold 3 cocoa beans and right-click for a Coffee");
        TIPS.put("key_switch_set", "Part of a Mechanical Keyboard");
        TIPS.put("keycap_set", "Part of a Mechanical Keyboard");
        TIPS.put("mech_keyboard", "Place it and right-click to type");
        TIPS.put("guitar_body", "Part of an Electric Guitar");
        TIPS.put("guitar_neck", "Part of an Electric Guitar");
        TIPS.put("guitar_pickup_set", "Part of an Electric Guitar");
        TIPS.put("mri_magnet_coil", "Part of an MRI Scanner");
        TIPS.put("mri_gradient_coil", "Part of an MRI Scanner");
        TIPS.put("mri_cryostat", "Part of an MRI Scanner");
        TIPS.put("mri_scanner", "Place it (2 wide, 2 high, bed toward you) and right-click for a full check-up");
        TIPS.put("hip_stem", "Grind with a Hip Cup into a Hip Implant");
        TIPS.put("hip_cup", "Grind with a Hip Stem into a Hip Implant");
        TIPS.put("hip_implant", "Hospitals order these: see the Contracts app (Civic Health Trust)");
        TIPS.put("prosthetic_hand", "Hospitals order these: see the Contracts app (Civic Health Trust)");
    }

    @SubscribeEvent static void tip(ItemTooltipEvent e) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(e.getItemStack().getItem());
        if (!id.getNamespace().equals(IndComplex.MODID)) return;
        String line = TIPS.get(id.getPath());
        if (line != null) e.getToolTip().add(Math.min(1, e.getToolTip().size()), Component.literal(line).withStyle(ChatFormatting.DARK_GRAY));
    }
}
