/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.hq;

import net.indcomplex.IndComplex;
import net.indcomplex.hq.HqNet;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HqClient {
    private HqClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        HqNet.clientHandler = (kind, data) -> Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (kind.equals("open")) mc.setScreen(new HqScreen(data));
            else if (mc.screen instanceof HqScreen s) { if (kind.equals("rows")) s.update(data); else s.say(data.getString("say"), false); }
            else if (kind.equals("no") && mc.player != null) mc.player.displayClientMessage(Component.literal(data.getString("say")), false);
        });
    }
}
