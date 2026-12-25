package net.indcomplex.client.fixtures;

import net.indcomplex.IndComplex;
import net.indcomplex.fixtures.Directory;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Hooks the directory screen up on the client. */
@EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FixturesClient {
    private FixturesClient() {}
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        Directory.clientList = t -> Minecraft.getInstance().setScreen(new DirectoryScreen(t));
    }
}
