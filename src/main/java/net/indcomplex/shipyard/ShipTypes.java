/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The ships a drydock can build: dimensions of the hull model in the basin, the five stages with their parts and work, and the payouts. */
public final class ShipTypes {
    private ShipTypes() {}

    public static final String KEEL = "indcomplex:keel_section", HULL = "indcomplex:hull_module", ENGINE = "indcomplex:marine_engine", SHAFT = "indcomplex:propeller_shaft",
            PROP = "indcomplex:propeller", SUPER = "indcomplex:superstructure_module", OUTFIT = "indcomplex:outfitting_kit", BARREL = "indcomplex:rifle_barrel";
    // ship parts of the marine package
    public static final String NAV = "indcomplex:nav_light_set", DOOR = "indcomplex:watertight_door", ANCHOR = "indcomplex:stockless_anchor", CHAIN_SHOT = "indcomplex:anchor_chain_shot",
            LINE_SHAFT = "indcomplex:line_shaft", RUDDER = "indcomplex:rudder_blade", HATCH = "indcomplex:hatch_cover", CPP = "indcomplex:controllable_pitch_propeller",
            STEERING = "indcomplex:steering_gear", WINDLASS = "indcomplex:anchor_windlass", THRUSTER = "indcomplex:tunnel_thruster", CRANE = "indcomplex:ship_deck_crane",
            LIFEBOAT = "indcomplex:lifeboat_davit_set", HVAC = "indcomplex:marine_hvac_unit", BRIDGE = "indcomplex:ship_bridge_console",
            GENSET_S = "indcomplex:generator_set_s", GENSET_M = "indcomplex:generator_set_m", PUMP_M = "indcomplex:cooling_pump_m", VALVE_M = "indcomplex:control_valve_m",
            SWITCHGEAR_M = "indcomplex:switchgear_m";

    // 043 yard: warship parts
    public static final String BLOCK = "indcomplex:naval_hull_block", ARMOR = "indcomplex:naval_armor_panel", TURBINE = "indcomplex:naval_gas_turbine", RADAR = "indcomplex:naval_radar_face",
            COMPUTER = "indcomplex:combat_computer", VLS = "indcomplex:naval_vls_module", DECK_GUN = "indcomplex:naval_deck_gun", CIWS = "indcomplex:naval_ciws";

    public static final String[] STAGE_NAMES = {"Keel laying & frames", "Hull modules", "Engine, shaft & propeller", "Superstructure & bridge", "Outfitting & paint"};
    public static final int STAGES = 5;

    public record Stage(String name, long work, Map<String, Integer> need) {}

    /**
     * @param len,beam,hgt hull model size in blocks (hgt = hull depth from keel to main deck)
     * @param minSize smallest dock that takes it
     * @param payout what the harbour master / navy pays for the finished ship
     * @param keep a real sailable ship entity can be launched (else it can only be delivered to the navy)
     * @param engines how many engines/shafts/propellers
     */
    public record Type(String id, String label, int len, int beam, int hgt, String minSize, long payout, boolean keep, int engines, int houseFloors, int houseLen, boolean funnel, int guns,
                       String topside, List<Stage> stages) {
        public long totalWork() { long w = 0; for (Stage s : stages) w += s.work(); return w; }
    }

    public static final Map<String, Type> ALL = new LinkedHashMap<>();
    private static Map<String, Integer> m(Object... kv) { Map<String, Integer> r = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], (Integer) kv[i + 1]); return r; }
    @SafeVarargs private static List<Stage> stages(long[] work, Map<String, Integer>... need) { return stages(STAGE_NAMES, work, need); }
    @SafeVarargs private static List<Stage> stages(String[] names, long[] work, Map<String, Integer>... need) {
        List<Stage> l = new ArrayList<>(); for (int i = 0; i < STAGES; i++) l.add(new Stage(names[i], work[i], need[i])); return l;
    }
    private static void add(Type t) { ALL.put(t.id, t); }

    /** Optional parts a finished ship can take before the launch; each adds four times its list price to the sale. */
    private static final Map<String, Map<String, Integer>> FITOUTS = new LinkedHashMap<>();
    public static final int FITOUT_BONUS = 4;
    public static Map<String, Integer> fitouts(String id) { return FITOUTS.getOrDefault(id, Map.of()); }

    public static boolean isNew(String id) { return id.equals("harbor_tug") || id.equals("car_ferry") || id.equals("supply_vessel") || id.equals("coastal_tanker"); }
    public static final String OFF = "This is switched off on this server right now.";

    /** Who takes a ship that is only for sale. */
    public static String buyer(String id) {
        return switch (id) { case "corvette" -> "the navy"; case "harbor_tug" -> "a towage company"; case "car_ferry" -> "a ferry line";
            case "supply_vessel" -> "an offshore operator"; case "coastal_tanker" -> "a tanker company"; default -> "the harbour master"; };
    }

    static {
        add(new Type("patrol_boat", "Patrol Boat", 34, 9, 6, "small", 420_000L, true, 1, 1, 6, false, 0, "gray",
                stages(new long[]{150, 600, 300, 300, 200}, m(KEEL, 2), m(HULL, 6), m(ENGINE, 1, SHAFT, 1, PROP, 1), m(SUPER, 1), m(OUTFIT, 1))));
        add(new Type("gunboat", "Gunboat", 40, 10, 7, "small", 640_000L, true, 2, 1, 7, false, 2, "gray",
                stages(new long[]{200, 900, 450, 450, 300}, m(KEEL, 2), m(HULL, 8), m(ENGINE, 2, SHAFT, 2, PROP, 2), m(SUPER, 1, BARREL, 2), m(OUTFIT, 2))));
        add(new Type("cargo_freighter", "Cargo Freighter", 84, 18, 11, "medium", 3_100_000L, true, 2, 3, 10, true, 0, "blue",
                stages(new long[]{400, 3000, 900, 1200, 700}, m(KEEL, 4), m(HULL, 20), m(ENGINE, 2, SHAFT, 2, PROP, 2), m(SUPER, 3), m(OUTFIT, 3))));
        add(new Type("corvette", "Corvette (navy order)", 70, 13, 9, "large", 7_400_000L, false, 3, 3, 12, true, 3, "navy",
                stages(new long[]{600, 4500, 1400, 1800, 1100}, m(KEEL, 6), m(HULL, 30), m(ENGINE, 3, SHAFT, 3, PROP, 3), m(SUPER, 4, BARREL, 4), m(OUTFIT, 6))));

        add(new Type("harbor_tug", "Harbor Tug", 32, 11, 7, "small", 520_000L, false, 2, 1, 8, false, 0, "black",
                stages(new long[]{150, 700, 350, 300, 300},
                        m(KEEL, 2), m(HULL, 6, DOOR, 2), m(ENGINE, 2, SHAFT, 2, CPP, 2, RUDDER, 2), m(SUPER, 1, BRIDGE, 1), m(OUTFIT, 1, ANCHOR, 1, CHAIN_SHOT, 2, WINDLASS, 1, NAV, 1))));
        add(new Type("car_ferry", "Car Ferry", 64, 17, 8, "medium", 1_600_000L, false, 2, 2, 48, false, 0, "white",
                stages(new long[]{350, 1500, 800, 800, 550},
                        m(KEEL, 3), m(HULL, 12, DOOR, 6, THRUSTER, 1), m(ENGINE, 2, SHAFT, 2, CPP, 2, LINE_SHAFT, 2, RUDDER, 2, STEERING, 1, GENSET_S, 2), m(SUPER, 2, BRIDGE, 1),
                        m(OUTFIT, 2, LIFEBOAT, 4, HVAC, 2, ANCHOR, 2, CHAIN_SHOT, 4, WINDLASS, 1, NAV, 1))));
        add(new Type("supply_vessel", "Offshore Supply Vessel", 68, 16, 9, "medium", 2_800_000L, false, 3, 3, 16, false, 0, "blue",
                stages(new long[]{450, 1900, 1200, 900, 750},
                        m(KEEL, 4), m(HULL, 16, DOOR, 8, THRUSTER, 2), m(ENGINE, 3, SHAFT, 3, CPP, 3, LINE_SHAFT, 3, RUDDER, 2, STEERING, 1, GENSET_M, 2, PUMP_M, 2),
                        m(SUPER, 2, BRIDGE, 1, CRANE, 1, SWITCHGEAR_M, 1), m(OUTFIT, 3, LIFEBOAT, 2, ANCHOR, 2, CHAIN_SHOT, 6, WINDLASS, 2, NAV, 1))));
        add(new Type("coastal_tanker", "Coastal Tanker", 108, 20, 11, "large", 4_600_000L, false, 2, 3, 12, true, 0, "black",
                stages(new long[]{700, 3000, 1500, 1300, 1000},
                        m(KEEL, 5), m(HULL, 26), m(ENGINE, 2, SHAFT, 2, PROP, 2, LINE_SHAFT, 4, RUDDER, 2, STEERING, 1, GENSET_M, 2, PUMP_M, 6),
                        m(SUPER, 3, BRIDGE, 1, CRANE, 1, HATCH, 6), m(OUTFIT, 3, LIFEBOAT, 2, HVAC, 1, VALVE_M, 8, ANCHOR, 2, CHAIN_SHOT, 8, WINDLASS, 2, NAV, 1))));
        add(new Type("coaster", "Coaster", 40, 11, 7, "small", net.indcomplex.cargo.CargoPrices.COASTER_PAYOUT, false, 1, 2, 8, true, 0, "blue",
                stages(new long[]{200, 900, 450, 500, 300}, m(KEEL, 2), m(HULL, 8), m(ENGINE, 1, SHAFT, 1, PROP, 1), m(SUPER, 2), m(OUTFIT, 2))));

        // 043 yard: warships ordered by countries (Warships holds buyers and pay)
        String[] ws = {STAGE_NAMES[0], "Hull blocks & armor", "Turbines, shafts & propellers", "Superstructure, radars & computers", "Weapons, outfitting & paint"};
        add(new Type("ffg_w", "Warden Frigate", 106, 17, 10, "medium", 9_000_000L, false, 2, 2, 16, false, 1, "gray",
                stages(ws, new long[]{1200, 7000, 3000, 3800, 3000},
                        m(KEEL, 6, BLOCK, 4), m(BLOCK, 12, HULL, 20, ARMOR, 24, DOOR, 8), m(TURBINE, 2, SHAFT, 2, CPP, 2, RUDDER, 2, STEERING, 1, GENSET_M, 4),
                        m(SUPER, 6, RADAR, 3, COMPUTER, 6, BRIDGE, 1, SWITCHGEAR_M, 2), m(VLS, 4, DECK_GUN, 1, CIWS, 1, OUTFIT, 6, HVAC, 2, ANCHOR, 2, CHAIN_SHOT, 6, WINDLASS, 1, NAV, 1))));
        add(new Type("ddg_w", "Alessandri Destroyer", 138, 20, 11, "large", 14_000_000L, false, 2, 3, 20, false, 1, "gray",
                stages(ws, new long[]{2000, 11000, 5000, 6500, 4500},
                        m(KEEL, 8, BLOCK, 5), m(BLOCK, 15, HULL, 30, ARMOR, 40, DOOR, 12), m(TURBINE, 4, SHAFT, 2, CPP, 2, LINE_SHAFT, 2, RUDDER, 2, STEERING, 1, GENSET_M, 6),
                        m(SUPER, 8, RADAR, 4, COMPUTER, 9, BRIDGE, 2, SWITCHGEAR_M, 4), m(VLS, 8, DECK_GUN, 1, CIWS, 2, OUTFIT, 8, HVAC, 3, ANCHOR, 2, CHAIN_SHOT, 8, WINDLASS, 2, NAV, 1))));
        add(new Type("fmb_us", "Viper Stealth Patrol Boat", 42, 11, 5, "small", 4_200_000L, false, 2, 1, 12, false, 1, "gray",
                stages(ws, new long[]{600, 3200, 1600, 2000, 1600},
                        m(KEEL, 3, BLOCK, 2), m(BLOCK, 6, HULL, 10, ARMOR, 14, DOOR, 4), m(TURBINE, 2, SHAFT, 2, CPP, 2, STEERING, 1, GENSET_S, 2),
                        m(SUPER, 3, RADAR, 2, COMPUTER, 4, BRIDGE, 1, SWITCHGEAR_M, 1), m(DECK_GUN, 1, CIWS, 1, OUTFIT, 4, HVAC, 1, ANCHOR, 1, CHAIN_SHOT, 2, WINDLASS, 1, NAV, 1))));

        FITOUTS.put("patrol_boat", m(NAV, 1, BRIDGE, 1));
        FITOUTS.put("gunboat", m(NAV, 1, BRIDGE, 1));
        FITOUTS.put("cargo_freighter", m(BRIDGE, 1, CRANE, 1, HATCH, 4, LIFEBOAT, 2, THRUSTER, 1));
        FITOUTS.put("corvette", m(BRIDGE, 1, HVAC, 2, LIFEBOAT, 2, THRUSTER, 1));
    }
    public static Type get(String id) { return ALL.get(id); }
    public static int sizeRank(String s) { return s.equals("small") ? 0 : s.equals("medium") ? 1 : 2; }
    public static boolean fits(Type t, DockDef d) { return sizeRank(d.size) >= sizeRank(t.minSize) && t.len + 14 <= d.L; }
}
