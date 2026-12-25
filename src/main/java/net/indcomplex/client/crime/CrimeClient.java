package net.indcomplex.client.crime;

import net.indcomplex.IndComplex;
import net.indcomplex.crime.CrimeEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CrimeClient {
    private CrimeClient() {}
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerEntityRenderer(CrimeEntities.INSURGENT.get(), InsurgentRenderer::new); }
}
