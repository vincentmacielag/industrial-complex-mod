package net.indcomplex.machine.brand;

import net.neoforged.bus.api.IEventBus;

public final class MachinesPlus {
    private MachinesPlus() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(MachineNet::register);
        net.indcomplex.core.Hooks.services.put("machine_catalog", MachineNet::open);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(MachineCommands::register);
    }
}
