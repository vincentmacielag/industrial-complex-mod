/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import java.util.LinkedHashMap;
import java.util.Map;

/** What each vehicle stage takes (contract section 4 and 5). Keys are full item ids. Final values: MONEY, SITE and the check all read these. */
public final class Kits {
    private Kits() {}
    public static final String CRICKET = "cricket", HERON = "heron";
    public static final String OXYGEN = "indcomplex:liquid_oxygen", KEROSENE = "indcomplex:jet_fuel_barrel";
    public static final String ENGINE = "indcomplex:rocket_engine";

    private static Map<String, Integer> m(Object... kv) {
        Map<String, Integer> o = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) o.put("indcomplex:" + kv[i], (Integer) kv[i + 1]);
        return java.util.Collections.unmodifiableMap(o);
    }
    public static final Map<String, Integer> CRICKET_KIT = m("combustion_chamber", 1, "nozzle", 1, "turbopump_housing", 1, "injector_plate", 1,
            "frame_rail", 8, "body_panel", 8, "circuit_board", 4, "wiring_harness", 4, "hydraulic_ram_rod", 4);
    public static final Map<String, Integer> HERON_BOOSTER = m("rocket_engine", 9, "fuel_tank", 6, "frame_rail", 8, "titanium_plate", 16,
            "hydraulic_ram_rod", 8, "servo_pack", 4, "avionics_bay", 1);
    /** Upper stage plus fairing: used up on every Heron flight. */
    public static final Map<String, Integer> HERON_UPPER = m("rocket_engine", 1, "fuel_tank", 1, "avionics_bay", 1, "frame_rail", 2, "payload_fairing", 1);
    /** Recovery service after a flown vehicle. */
    public static final Map<String, Integer> SERVICE = m("valve_stem", 4, "wiring_harness", 1, "circuit_board", 1);

    public static final int BUILD_TICKS_CRICKET = 20 * 20, BUILD_TICKS_HERON = 20 * 60 * 5, BUILD_TICKS_UPPER = 20 * 60 * 2, SERVICE_TICKS = 20 * 60 * 3;

    /** The reusable part of a vehicle (Cricket, or the Heron booster). */
    public static Map<String, Integer> reusable(String type) {
        if (Big.isBig(type)) return Big.ANVIL.equals(type) ? Big.ANVIL_KIT : Big.ARGOSY_KIT;
        return HERON.equals(type) ? HERON_BOOSTER : CRICKET_KIT;
    }
    public static Map<String, Integer> expended(String type) {
        if (Big.isBig(type)) return Map.of();
        return HERON.equals(type) ? HERON_UPPER : Map.of();
    }
    public static Map<String, Integer> propellant(String type) {
        if (Big.isBig(type)) return Big.propellant(type);
        Map<String, Integer> o = new LinkedHashMap<>();
        o.put(OXYGEN, HERON.equals(type) ? 9 : 2);
        o.put(KEROSENE, HERON.equals(type) ? 4 : 1);
        return o;
    }
}
