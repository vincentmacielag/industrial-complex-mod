/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.group;

import net.indcomplex.IndComplex;
import net.indcomplex.group.GroupNet;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GroupClient {
    private GroupClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        GroupNet.clientHandler = (kind, data) -> Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (kind.equals("open")) mc.setScreen(new GroupScreen(data));
            else if (mc.screen instanceof GroupScreen s) { if (kind.equals("found")) s.found(data); else s.update(data); }
        });
    }
}
