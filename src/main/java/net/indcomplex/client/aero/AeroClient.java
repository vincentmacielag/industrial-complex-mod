package net.indcomplex.client.aero;

import net.indcomplex.IndComplex;
import net.indcomplex.aero.AeroRobots;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client wiring for the aerospace module: machine models and the robot renderer. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AeroClient {
    private AeroClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) { e.enqueueWork(AeroModels::registerAll); e.enqueueWork(net.indcomplex.client.special.SpecialModels::registerAll); }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(AeroRobots.BE.get(), AeroRobotRenderer::new);
    }
}
