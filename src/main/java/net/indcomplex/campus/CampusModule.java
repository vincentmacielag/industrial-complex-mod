package net.indcomplex.campus;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

public final class CampusModule {
    private CampusModule() {}
    public static void init(IEventBus modBus) {
        modBus.addListener(CampusNet::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> Stepper.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> Stepper.forget());
        Crew.init();
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new Presets()));
        net.indcomplex.landsale.Busy.add(c -> Campus.busy(c.kind, c.id) ? "Builders are working on this land. Cancel the build order first." : null);
    }
}
