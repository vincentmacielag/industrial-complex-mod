/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides.client;

import net.indcomplex.IndComplex;
import net.indcomplex.client.vehicles.VehicleRenderer;
import net.indcomplex.rides.Rides;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RideClient {
    private RideClient() {}

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Rides.MOTORCYCLE.get(), c -> new VehicleRenderer<>(c, RideModels::motorcycle, 0f, VehicleRenderer.Tilt.LAND));
        e.registerEntityRenderer(Rides.DIRT_BIKE.get(), c -> new VehicleRenderer<>(c, RideModels::dirtBike, 0f, VehicleRenderer.Tilt.LAND));
        e.registerEntityRenderer(Rides.RACE_CAR.get(), c -> new VehicleRenderer<>(c, RideModels::raceCar, 4f, VehicleRenderer.Tilt.LAND));
        e.registerEntityRenderer(Rides.JET_SKI.get(), c -> new VehicleRenderer<>(c, RideModels::jetSki, 3f, VehicleRenderer.Tilt.LAND));
        e.registerEntityRenderer(Rides.CAR.get(), CoasterCarRenderer::new);
        e.registerBlockEntityRenderer(Rides.LOOP_BE.get(), c -> new CoasterLoopRenderer());
    }
}
