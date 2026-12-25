/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.fixtures;

import net.indcomplex.IndComplex;
import net.indcomplex.fixtures.Directory;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Hooks the directory screen up on the client. */
@EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FixturesClient {
    private FixturesClient() {}
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        Directory.clientList = t -> Minecraft.getInstance().setScreen(new DirectoryScreen(t));
    }
}
