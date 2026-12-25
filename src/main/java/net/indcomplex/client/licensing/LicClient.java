/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.licensing;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.licensing.Gate;
import net.indcomplex.licensing.Licensing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of firearms licensing: the Tablet "Licenses" app and the "License required" tooltip line. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LicClient {
    private LicClient() {}

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            TabletApps.add(33, "licenses", "Licenses", 0xFF8A6D1F,
                    () -> new ItemStack(Items.WRITABLE_BOOK),
                    () -> PacketDistributor.sendToServer(new Licensing.ActPayload("open", "")), () -> 0);
            NeoForge.EVENT_BUS.addListener(LicClient::tooltip);
        });
    }

    static void tooltip(ItemTooltipEvent e) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(e.getItemStack().getItem());
        if (!id.getNamespace().equals(IndComplex.MODID)) return;
        String k = Gate.itemKind(id.getPath());
        if (k != null) e.getToolTip().add(Component.literal("License required: " + Gate.licenseName(k) + " (for the nation it is made in)").withStyle(ChatFormatting.GOLD));
    }

    public static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof LicScreen s) { s.apply(t); return; }
        if (t.getBoolean("open")) { LicScreen s = new LicScreen(); mc.setScreen(s); s.apply(t); }
    }
}
