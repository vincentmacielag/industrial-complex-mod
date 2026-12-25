package net.indcomplex.client.chips;

import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.machine.MachineType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** The chip fab machine models. */
@EventBusSubscriber(modid = "indcomplex", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ChipClient {
    private ChipClient() {}
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) { e.enqueueWork(ChipClient::registerAll); }

    private static void registerAll() {
        MachineModels.register(MachineType.CRYSTAL_PULLER, new CrystalModel());
        MachineModels.register(MachineType.WAFER_LINE, new WaferModel());
        MachineModels.register(MachineType.LITHOGRAPHY_CELL, new LithoModel());
        MachineModels.register(MachineType.PROCESS_CLUSTER, new ClusterModel());
        MachineModels.register(MachineType.ASSEMBLY_TEST_LINE, new PackModel());
        MachineModels.register(MachineType.WAFER_SAW, new SawModel());
        MachineModels.register(MachineType.EUV_SCANNER, new EuvModel());
    }
}
