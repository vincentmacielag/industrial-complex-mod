/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.arms;

import net.indcomplex.IndComplex;
import net.indcomplex.arms.Arms;
import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ArmsClient {
    private ArmsClient() {}

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> TabletApps.add(32, "defense", "Arms deals", 0xFF6B7A2E,
                () -> { var it = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "carbine")); return it == Items.AIR ? new ItemStack(Items.IRON_SWORD) : new ItemStack(it); },
                () -> PacketDistributor.sendToServer(new Arms.ActPayload("open", "buy")), () -> 0));
    }

    public static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DefenseScreen s) { s.apply(t); return; }
        if (t.getBoolean("open")) { DefenseScreen s = new DefenseScreen(); mc.setScreen(s); s.apply(t); }
    }
}
