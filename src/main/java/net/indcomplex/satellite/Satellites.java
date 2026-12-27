/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.satellite;

import net.indcomplex.chips.Chips;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity.Status;
import net.indcomplex.power.Power;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.List;

public final class Satellites {
    private Satellites() {}

    public static final String LANE = "satellite";
    public static final List<String> IDS = List.of("comms_satellite", "gps_satellite", "recon_satellite");
    /** One satellite takes this long on the station. */
    public static final int SECONDS = 180;

    /** Item path (no namespace) of a satellite. */
    public static boolean is(String path) { return IDS.contains(path); }


    /** Why the station may not start here (switched off, or no power), or null. */
    public static Status held(Level level, BlockPos pos, MachineType t) {
        if (t.kind != MachineType.Kind.SATELLITE) return null;
        if (!Lanes.on(LANE)) return Status.SWITCHED_OFF;
        return Chips.powerFree() || Power.gridPowered(level, pos) ? null : Status.NO_POWER;
    }

    public static void init() {
        SatOrders.init();
        Retired.init();
        SatelliteCheck.register();
    }
}
