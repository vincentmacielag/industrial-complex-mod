package net.indcomplex.client.minegear;

import net.indcomplex.IndComplex;
import net.indcomplex.minegear.MineGear;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MineGearClient {
    private MineGearClient() {}
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(MineGear.DYNAMITE_ENTITY.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
    }
}
