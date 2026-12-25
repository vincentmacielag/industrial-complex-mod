package net.indcomplex.turnkey.power;

import net.indcomplex.core.Checks;
import net.indcomplex.turnkey.Turnkey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class SitePowerModule {
    private SitePowerModule() {}

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> SitePower.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> SitePower.reset());
        Turnkey.powerLine = SitePower::line;
        Checks.add("turnkey_power", SitePowerCheck::run);
    }
}
