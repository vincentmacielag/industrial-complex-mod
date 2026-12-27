/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.turnkey.milbase;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.turnkey.milbase.MilBaseNet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** 043 milbases: registers the "Military Base" selectable-layout builder app on the tablet. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MilBaseBuildClient {
    private MilBaseBuildClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MilBaseNet.clientHandler = d -> {
                if (Minecraft.getInstance().screen instanceof MilBaseBuildScreen s) s.show(d);
            };
            TabletApps.add(47, "milbase_build", "Mil Base", 0xFF3F6212,
                    () -> new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, "shore_battery"))),
                    MilBaseBuildClient::open, () -> 0);
        });
    }

    public static void open() { Minecraft.getInstance().setScreen(new MilBaseBuildScreen()); }
}
