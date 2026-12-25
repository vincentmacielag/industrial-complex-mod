package net.indcomplex.client.storage;

import net.indcomplex.IndComplex;
import net.indcomplex.storage.Storage;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class StorageClient {
    private StorageClient() {}

    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent e) { e.register(Storage.MENU.get(), StorageScreen::new); }
}
