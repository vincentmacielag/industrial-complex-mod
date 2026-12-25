package net.indcomplex.client.vehicles2;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.vehicles2.Vehicles2;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class V2Client {
    private V2Client() {}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Vehicles2.PUMP_BE.get(), PumpRenderer::new);
    }
    @SubscribeEvent public static void gui(RegisterGuiLayersEvent e) {
        e.registerAboveAll(Reg.id("vehicle_status"), V2Hud::render);
    }
}
