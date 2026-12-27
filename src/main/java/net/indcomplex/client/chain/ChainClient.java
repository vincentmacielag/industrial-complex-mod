/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.chain;

import net.indcomplex.IndComplex;
import net.indcomplex.chain.ChainNet;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** 043 chain: client side of ChainNet. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ChainClient {
    private ChainClient() {}
    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        ChainNet.clientHandler = data -> Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (data.getBoolean("open")) mc.setScreen(new ChainScreen(data));
            else if (mc.screen instanceof ChainScreen s) s.update(data);
        });
    }
}
