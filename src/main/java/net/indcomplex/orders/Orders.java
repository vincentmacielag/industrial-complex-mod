package net.indcomplex.orders;

import net.neoforged.neoforge.common.NeoForge;

public final class Orders {
    private Orders() {}
    public static void init() {
        NeoForge.EVENT_BUS.addListener(Triggers::commands);
        NeoForge.EVENT_BUS.addListener(Triggers::join);
        NeoForge.EVENT_BUS.addListener(Triggers::leave);
        NeoForge.EVENT_BUS.addListener(Triggers::tick);
        NeoForge.EVENT_BUS.addListener(Triggers::stopped);
        CrewCheck.init();
    }
}
