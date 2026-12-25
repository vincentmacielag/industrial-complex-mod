package net.indcomplex.client.casino;

import net.indcomplex.IndComplex;
import net.indcomplex.casino.Casino;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CasinoClientSetup {
    private CasinoClientSetup() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Casino.GAME_BE.get(), GameRenderer::new);
        e.registerBlockEntityRenderer(Casino.SIGN_BE.get(), SignRenderer::new);
    }
}
