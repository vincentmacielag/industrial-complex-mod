package net.indcomplex.client.tech.factory;

import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.machine.MachineType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** The Computer Factory's two machine models. */
@EventBusSubscriber(modid = "indcomplex", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TechModels {
    private TechModels() {}

    @SubscribeEvent static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.COMPUTER_LINE, new ComputerLineModel());
            MachineModels.register(MachineType.BURN_IN_RACK, new BurnInModel());
        });
    }
}
