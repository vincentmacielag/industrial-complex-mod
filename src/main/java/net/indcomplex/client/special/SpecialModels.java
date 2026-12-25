package net.indcomplex.client.special;

import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.machine.MachineType;

public final class SpecialModels {
    private SpecialModels() {}
    public static void registerAll() {
        MachineModels.register(MachineType.PHARMA_CLEAN_ROOM, new CleanRoomModel());
        net.indcomplex.client.pharmalab.PharmaLineModel.registerAll();
        MachineModels.register(MachineType.MUNITIONS_CELL, new MunitionsCellModel());
        MachineModels.register(MachineType.VEHICLE_LINE, new VehicleLineModel());
    }
}
