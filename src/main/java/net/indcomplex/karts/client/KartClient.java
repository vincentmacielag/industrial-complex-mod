package net.indcomplex.karts.client;

import net.indcomplex.IndComplex;
import net.indcomplex.client.vehicles.VehicleRenderer;
import net.indcomplex.karts.Karts;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class KartClient {
    private KartClient() {}

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Karts.GAS.get(), c -> new VehicleRenderer<>(c, KartModel::render, 3f, VehicleRenderer.Tilt.LAND));
        e.registerEntityRenderer(Karts.ELECTRIC.get(), c -> new VehicleRenderer<>(c, KartModel::render, 3f, VehicleRenderer.Tilt.LAND));
        e.registerBlockEntityRenderer(Karts.BOARD_BE.get(), TimingBoardRenderer::new);
    }
}
