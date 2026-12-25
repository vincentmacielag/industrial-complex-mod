/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.shop;

import net.indcomplex.IndComplex;
import net.indcomplex.automation.Automation;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.shop.ShopNet;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ShopClient {
    private ShopClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            TabletApps.add(20, "shop", "Shop floor", 0xFF0F766E, () -> new ItemStack(Automation.ROBOT_ARM_ITEM.get()), () -> ShopScreen.open(ShopScreen.Tab.MACHINES, true), () -> 0);
            ShopNet.clientHandler = (kind, data) -> Minecraft.getInstance().execute(() -> {
                var scr = Minecraft.getInstance().screen;
                if (kind.equals("hire")) {
                    if (!(scr instanceof ShopScreen)) ShopScreen.open(ShopScreen.Tab.HIRE, false);
                    scr = Minecraft.getInstance().screen;
                }
                if (scr instanceof ShopScreen s) s.apply(kind.equals("hire") ? "shop" : kind, data);
            });
        });
    }
}
