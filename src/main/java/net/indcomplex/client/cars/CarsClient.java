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
