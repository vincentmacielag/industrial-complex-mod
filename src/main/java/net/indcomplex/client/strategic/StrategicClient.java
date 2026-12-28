/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.strategic;

import net.indcomplex.IndComplex;
import net.indcomplex.strategic.SlbmNet;
import net.indcomplex.strategic.StrategicBridge;
import net.indcomplex.strategic.StrategicModule;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Client-side wiring for the SLBM / MIRV strategic module:
 * - Connects StrategicBridge.openSlbmScreen to SlbmLaunchScreen::openForShip
 * - Connects SlbmNet.clientHandler to SlbmLaunchScreen::onSync
 * - Registers 3D entity renderers for SlbmEntity and MirvEntity
 */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class StrategicClient {
    private StrategicClient() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            StrategicBridge.openSlbmScreen = SlbmLaunchScreen::openForShip;
            SlbmNet.clientHandler = SlbmLaunchScreen::onSync;
            SlbmNet.nukeDetonationHandler = NukeVfxClient::onDetonation;
        });
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(StrategicModule.SLBM.get(), SlbmRenderer::slbm);
        e.registerEntityRenderer(StrategicModule.MIRV.get(), SlbmRenderer::mirv);
    }
}
