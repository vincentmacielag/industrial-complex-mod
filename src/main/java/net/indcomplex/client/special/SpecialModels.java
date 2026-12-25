/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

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
