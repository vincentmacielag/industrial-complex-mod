package net.indcomplex.client.townlife;

import net.indcomplex.IndComplex;
import net.indcomplex.townlife.Residents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TownLifeClient {
    private TownLifeClient() {}
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Residents.NPC.get(), TownNpcRenderer::new);
    }
}
