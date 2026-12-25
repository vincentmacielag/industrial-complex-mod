package net.indcomplex.estate;

import net.indcomplex.core.Checks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class EstateModule {
    private EstateModule() {}

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (Estate.on() && e.getServer().getTickCount() % Sorters.EVERY_TICKS == 0) Sorters.tick(e.getServer());
        });
        Sorters.listen();
        net.indcomplex.hq.my.Lines.register(new SortLine());
        OilKeepOff.listen();
        modBus.addListener(EstateNet::register);
        modBus.addListener(BuildNet::register);
        NeoForge.EVENT_BUS.addListener(BuildNet::commands);
        modBus.addListener(HangarNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 200 == 100) Hangars.tick(e.getServer());
        });
        Checks.add("estate", EstateCheck::run);
    }
}
