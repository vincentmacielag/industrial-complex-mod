package net.indcomplex.turnkey.launch;

import net.neoforged.bus.api.IEventBus;

public final class LaunchModule {
    private LaunchModule() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(LaunchNet::register);
        LaunchCheck.init();
    }
}
