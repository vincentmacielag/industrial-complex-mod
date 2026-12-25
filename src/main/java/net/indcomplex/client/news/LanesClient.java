package net.indcomplex.client.news;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Lanes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/** Leaving a server forgets which features it had switched off. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class LanesClient {
    private LanesClient() {}

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) { Lanes.forget(); }
}
