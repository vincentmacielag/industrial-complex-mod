package net.indcomplex.minemgmt;

import net.indcomplex.core.Lanes;
import net.neoforged.bus.api.IEventBus;

public final class MineMgmt {
    private MineMgmt() {}

    public static boolean on() { return Lanes.on("minemgmt") && net.indcomplex.mining.OreApi.on(); }

    public static void init(IEventBus modBus) {
        modBus.addListener(MineNet::register);
        MineMgmtCheck.register();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> MinePage.clear());
        if (!net.neoforged.fml.loading.FMLEnvironment.production) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(MineMgmtDemo::register);
    }
}
