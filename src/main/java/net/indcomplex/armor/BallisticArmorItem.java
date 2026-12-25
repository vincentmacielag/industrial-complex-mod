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
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** One piece of a ballistic armor set. */
public class BallisticArmorItem extends ArmorItem {
    public final ArmorTier tier;

    public BallisticArmorItem(Holder<ArmorMaterial> mat, Type type, Properties props, ArmorTier tier) {
        super(mat, type, props);
        this.tier = tier;
    }

    public float bullet() { return tier.bullet * ArmorTier.share(getEquipmentSlot()); }
    public float blast() { return tier.blast * ArmorTier.share(getEquipmentSlot()); }

    /** Armor model texture atlas (camo-aware for the tactical set). */
    public static ResourceLocation atlas(ArmorTier tier, ItemStack stack) {
        String name = tier.id;
        if (tier == ArmorTier.TACTICAL) name += "_" + Armor.camo(stack);
        return net.indcomplex.core.Reg.id("textures/armor/" + name + ".png");
    }

    @Override
    public ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, ArmorMaterial.Layer layer, boolean innerModel) {
        return atlas(tier, stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> out, TooltipFlag flag) {
        super.appendHoverText(stack, ctx, out, flag);
        String exo = tier == ArmorTier.EXO ? " (powered)" : "";
        out.add(Component.translatableWithFallback("tooltip.indcomplex.ballistic", "Ballistic protection: %s%%",
                Math.round(bullet() * 100)).append(exo).withStyle(ChatFormatting.AQUA));
        if (tier.blast >= 0.3f)
            out.add(Component.translatableWithFallback("tooltip.indcomplex.blast", "Blast protection: %s%%", Math.round(blast() * 100)).append(exo)
                    .withStyle(ChatFormatting.GOLD));
        out.add(Component.translatableWithFallback("tooltip.indcomplex.set_total", "Full set: %s%% bullets, %s%% blast",
                Math.round(tier.bullet * 100), Math.round(tier.blast * 100)).withStyle(ChatFormatting.DARK_GRAY));
        if (tier == ArmorTier.TACTICAL) {
            out.add(Component.translatableWithFallback("tooltip.indcomplex.camo", "Camo: %s", Armor.camoName(stack)).withStyle(ChatFormatting.GRAY));
            if (getEquipmentSlot() == EquipmentSlot.HEAD)
                out.add(Component.translatableWithFallback("tooltip.indcomplex.nvg_key", "Press N to toggle night vision (uses durability)").withStyle(ChatFormatting.GREEN));
        }
        if (tier == ArmorTier.EOD) out.add(Component.translatableWithFallback("tooltip.indcomplex.heavy", "Heavy: slows you down a little").withStyle(ChatFormatting.GRAY));
        if (tier == ArmorTier.EXO) {
            if (getEquipmentSlot() == EquipmentSlot.CHEST) {
                int e = Armor.energy(stack);
                out.add(Component.translatableWithFallback("tooltip.indcomplex.exo_power", "Power: %s%%", Math.round(100f * e / Armor.MAX_ENERGY))
                        .withStyle(e > 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
                out.add(Component.translatableWithFallback("tooltip.indcomplex.exo_load", "A Power Cell in your inventory loads itself when the suit runs low. Armor still protects at 0% power.").withStyle(ChatFormatting.DARK_GRAY));
            }
            if (getEquipmentSlot() == EquipmentSlot.HEAD)
                out.add(Component.translatableWithFallback("tooltip.indcomplex.nvg_key_exo", "Press N to toggle night vision (uses power)").withStyle(ChatFormatting.GREEN));
            out.add(Component.translatableWithFallback("tooltip.indcomplex.exo_set", "Full powered set: strength, no fall damage, no knockback, fire proof, higher step").withStyle(ChatFormatting.DARK_AQUA));
        }
    }
}
