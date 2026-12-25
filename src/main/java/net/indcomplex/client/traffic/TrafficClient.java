/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.traffic;

import net.indcomplex.IndComplex;
import net.indcomplex.traffic.Kinds;
import net.indcomplex.traffic.Traffic;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TrafficClient {
    private TrafficClient() {}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        for (int k = 0; k < Kinds.COUNT; k++) e.registerEntityRenderer(Traffic.TYPES[k].get(), TrafficRenderer::new);
    }
}
