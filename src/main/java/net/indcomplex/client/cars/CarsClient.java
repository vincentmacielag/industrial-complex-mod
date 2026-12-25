/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cars;

import net.indcomplex.IndComplex;
import net.indcomplex.cars.CarKind;
import net.indcomplex.cars.Cars;
import net.indcomplex.client.traffic.CarModels;
import net.indcomplex.client.vehicles.VehicleRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CarsClient {
    private CarsClient() {}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        for (CarKind k : CarKind.values())
            e.registerEntityRenderer(Cars.TYPES.get(k).get(), ctx -> new VehicleRenderer<>(ctx, CarModels::render, 6f, VehicleRenderer.Tilt.LAND));
    }
}
