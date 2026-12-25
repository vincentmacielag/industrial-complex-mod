/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.progress;

import net.indcomplex.IndComplex;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.progress.ProgressNet;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ProgressClient {
    private ProgressClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            TabletApps.add(15, "progress", "Progress", 0xFF7C3AED, () -> new ItemStack(Items.NETHER_STAR),
                    () -> PacketDistributor.sendToServer(new ProgressNet.Act("open", 0, "")), () -> 0);
            ProgressNet.clientHandler = data -> Minecraft.getInstance().execute(() -> {
                var mc = Minecraft.getInstance();
                if (mc.screen instanceof ProgressScreen s) s.apply(data);
                else { ProgressScreen s = new ProgressScreen(); mc.setScreen(s); s.apply(data); }
            });
        });
    }
}
