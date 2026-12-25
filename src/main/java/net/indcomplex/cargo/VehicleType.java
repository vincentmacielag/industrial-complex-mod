/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

public enum VehicleType {
    BOX_TRUCK("box_truck", "Box truck", Mode.TRUCK, "indcomplex:car_box_truck", CargoPrices.BOX_TRUCK),
    SEMI("semi", "18-wheeler", Mode.TRUCK, "", CargoPrices.SEMI),
    TURBOPROP("turboprop", "Turboprop freighter", Mode.AIR, "indcomplex:transport_aircraft", CargoPrices.TURBOPROP),
    JET("jet", "Jet freighter", Mode.AIR, "indcomplex:airliner", CargoPrices.JET),
    COASTER("coaster", "Coaster", Mode.SEA, "", CargoPrices.COASTER),
    FREIGHTER("freighter", "Cargo freighter", Mode.SEA, "indcomplex:cargo_freighter", CargoPrices.FREIGHTER);

    public final String id, label, item;
    public final Mode mode;
    public final int loads, stacks, speed, payFixed, payKm, wageBase, wageMin, run, berth, repair;
    public final long buy, fitOut, capAdd;

    VehicleType(String id, String label, Mode mode, String item, CargoPrices.Veh v) {
        this.id = id; this.label = label; this.mode = mode; this.item = item;
        loads = v.loads(); stacks = v.stacks(); speed = v.speed(); payFixed = v.payFixed(); payKm = v.payKm(); wageBase = v.wageBase();
        wageMin = v.wageMin(); run = v.run(); berth = v.berth(); buy = v.buy(); fitOut = v.fitOut(); repair = v.repair(); capAdd = v.capAdd();
    }

    public static VehicleType of(String id) {
        for (VehicleType t : values()) if (t.id.equals(id)) return t;
        return null;
    }
}
