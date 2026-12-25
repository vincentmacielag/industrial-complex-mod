package net.indcomplex.marine;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;

public final class Marine {
    private Marine() {}

    public static void init(IEventBus modBus) {
        MarineParts.init();
        if (FMLEnvironment.dist.isClient()) modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(MarineShopModel::register));
        MarineCheck.register();
    }
}
