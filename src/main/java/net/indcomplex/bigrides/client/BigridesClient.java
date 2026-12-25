/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides.client;

import net.indcomplex.IndComplex;
import net.indcomplex.bigrides.BigridesSea;
import net.indcomplex.client.vehicles.VehicleRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BigridesClient {
    private BigridesClient() {}

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(BigridesSea.SUB.get(), c -> new VehicleRenderer<>(c, SubModel::render, 3f, VehicleRenderer.Tilt.LAND));
        e.registerEntityRenderer(BigridesSea.WRECK.get(), WreckRenderer::new);
    }
}
