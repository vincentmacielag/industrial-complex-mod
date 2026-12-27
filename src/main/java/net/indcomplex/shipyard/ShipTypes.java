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

    // 043 nuclear submarines: marine nuclear & acoustic stealth parts
    public static final String REACTOR = "indcomplex:marine_reactor_core", PRESSURE_HULL = "indcomplex:pressure_hull_ring", ANECHOIC = "indcomplex:anechoic_cladding",
            PUMPJET = "indcomplex:pumpjet_propulsor", SONAR_SPHERE = "indcomplex:sonar_sphere_array", SLBM_TUBE = "indcomplex:slbm_launch_tube",
            HULL_PLATE = "indcomplex:hull_plate", SENSOR = "indcomplex:sensor_suite";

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

    public static boolean isLegacy(String id) { return id.equals("patrol_boat") || id.equals("gunboat") || id.equals("corvette"); }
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
                        m(KEEL, 3, BLOCK, 2), m(BLOCK, 6, HULL, 10, ARMOR, 10, DOOR, 4), m(TURBINE, 1, SHAFT, 2, CPP, 2, STEERING, 1, GENSET_S, 2),
                        m(SUPER, 3, RADAR, 1, COMPUTER, 3, BRIDGE, 1, SWITCHGEAR_M, 1), m(DECK_GUN, 1, CIWS, 1, OUTFIT, 4, HVAC, 1, ANCHOR, 1, CHAIN_SHOT, 2, WINDLASS, 1, NAV, 1))));
        add(new Type("cg_w", "Zumwalt Stealth Cruiser", 142, 22, 12, "large", 22_000_000L, false, 4, 3, 24, false, 2, "gray",
                stages(ws, new long[]{2400, 13000, 6000, 7800, 5600},
                        m(KEEL, 10, BLOCK, 10), m(BLOCK, 22, HULL, 36, ARMOR, 64, DOOR, 14), m(TURBINE, 7, SHAFT, 2, CPP, 2, LINE_SHAFT, 2, RUDDER, 2, STEERING, 1, GENSET_M, 8),
                        m(SUPER, 10, RADAR, 8, COMPUTER, 15, BRIDGE, 2, SWITCHGEAR_M, 6), m(VLS, 12, DECK_GUN, 2, CIWS, 2, OUTFIT, 10, HVAC, 4, ANCHOR, 2, CHAIN_SHOT, 8, WINDLASS, 2, NAV, 1))));
        add(new Type("lcs_w", "Freedom Littoral Combat Ship", 84, 15, 8, "medium", 6_800_000L, false, 2, 2, 16, false, 1, "gray",
                stages(ws, new long[]{900, 5000, 2400, 3000, 2200},
                        m(KEEL, 4, BLOCK, 3), m(BLOCK, 9, HULL, 16, ARMOR, 18, DOOR, 6), m(TURBINE, 2, SHAFT, 2, CPP, 2, RUDDER, 2, STEERING, 1, GENSET_M, 3),
                        m(SUPER, 4, RADAR, 2, COMPUTER, 5, BRIDGE, 1, SWITCHGEAR_M, 2), m(VLS, 2, DECK_GUN, 1, CIWS, 1, OUTFIT, 5, HVAC, 2, ANCHOR, 2, CHAIN_SHOT, 4, WINDLASS, 1, NAV, 1))));
        add(new Type("ffg_n", "Aquitaine FREMM Frigate", 102, 16, 10, "medium", 8_200_000L, false, 2, 2, 16, false, 1, "gray",
                stages(ws, new long[]{1100, 6400, 2800, 3400, 2800},
                        m(KEEL, 5, BLOCK, 4), m(BLOCK, 11, HULL, 18, ARMOR, 22, DOOR, 8), m(TURBINE, 2, SHAFT, 2, CPP, 2, RUDDER, 2, STEERING, 1, GENSET_M, 4),
                        m(SUPER, 5, RADAR, 3, COMPUTER, 5, BRIDGE, 1, SWITCHGEAR_M, 2), m(VLS, 4, DECK_GUN, 1, CIWS, 1, OUTFIT, 6, HVAC, 2, ANCHOR, 2, CHAIN_SHOT, 6, WINDLASS, 1, NAV, 1))));
        add(new Type("cor_g", "Braunschweig Corvette", 64, 12, 7, "small", 5_000_000L, false, 2, 2, 12, false, 1, "gray",
                stages(ws, new long[]{700, 3800, 1800, 2200, 1800},
                        m(KEEL, 3, BLOCK, 3), m(BLOCK, 8, HULL, 12, ARMOR, 10, DOOR, 6), m(TURBINE, 1, SHAFT, 2, CPP, 2, STEERING, 1, GENSET_S, 3),
                        m(SUPER, 3, RADAR, 1, COMPUTER, 3, BRIDGE, 1, SWITCHGEAR_M, 1), m(VLS, 2, DECK_GUN, 1, CIWS, 1, OUTFIT, 4, HVAC, 1, ANCHOR, 1, CHAIN_SHOT, 4, WINDLASS, 1, NAV, 1))));
        add(new Type("cor_w", "Visby Stealth Corvette", 56, 11, 6, "small", 4_800_000L, false, 2, 1, 12, false, 1, "gray",
                stages(ws, new long[]{650, 3600, 1700, 2100, 1700},
                        m(KEEL, 3, BLOCK, 3), m(BLOCK, 8, HULL, 11, ARMOR, 12, DOOR, 4), m(TURBINE, 1, SHAFT, 2, CPP, 2, STEERING, 1, GENSET_S, 2),
                        m(SUPER, 3, RADAR, 2, COMPUTER, 3, BRIDGE, 1, SWITCHGEAR_M, 1), m(DECK_GUN, 1, OUTFIT, 4, HVAC, 1, ANCHOR, 1, CHAIN_SHOT, 2, WINDLASS, 1, NAV, 1))));
        add(new Type("fmb_w", "Skjold Missile Boat", 38, 10, 5, "small", 3_600_000L, false, 2, 1, 10, false, 1, "gray",
                stages(ws, new long[]{500, 2600, 1400, 1700, 1400},
                        m(KEEL, 2, BLOCK, 1), m(BLOCK, 4, HULL, 8, ARMOR, 16, DOOR, 4), m(TURBINE, 1, SHAFT, 2, CPP, 2, STEERING, 1, GENSET_S, 2),
                        m(SUPER, 2, RADAR, 1, COMPUTER, 3, BRIDGE, 1, SWITCHGEAR_M, 1), m(DECK_GUN, 1, OUTFIT, 3, HVAC, 1, ANCHOR, 1, CHAIN_SHOT, 2, WINDLASS, 1, NAV, 1))));
        add(new Type("cg_e", "Type 055 Heavy Cruiser", 138, 20, 11, "large", 16_500_000L, false, 4, 3, 22, false, 1, "gray",
                stages(ws, new long[]{2200, 12000, 5500, 7000, 5000},
                        m(KEEL, 9, BLOCK, 8), m(BLOCK, 18, HULL, 34, ARMOR, 44, DOOR, 12), m(TURBINE, 5, SHAFT, 2, CPP, 2, LINE_SHAFT, 2, RUDDER, 2, STEERING, 1, GENSET_M, 6),
                        m(SUPER, 9, RADAR, 5, COMPUTER, 12, BRIDGE, 2, SWITCHGEAR_M, 5), m(VLS, 10, DECK_GUN, 1, CIWS, 2, OUTFIT, 9, HVAC, 3, ANCHOR, 2, CHAIN_SHOT, 8, WINDLASS, 2, NAV, 1))));
        add(new Type("ddg_c", "Type 052D Destroyer", 122, 18, 10, "large", 12_000_000L, false, 2, 3, 18, false, 1, "gray",
                stages(ws, new long[]{1700, 9500, 4200, 5400, 3800},
                        m(KEEL, 7, BLOCK, 7), m(BLOCK, 16, HULL, 26, ARMOR, 26, DOOR, 10), m(TURBINE, 3, SHAFT, 2, CPP, 2, RUDDER, 2, STEERING, 1, GENSET_M, 5),
                        m(SUPER, 7, RADAR, 4, COMPUTER, 8, BRIDGE, 2, SWITCHGEAR_M, 3), m(VLS, 4, DECK_GUN, 1, CIWS, 2, OUTFIT, 7, HVAC, 2, ANCHOR, 2, CHAIN_SHOT, 6, WINDLASS, 2, NAV, 1))));
        add(new Type("ffg_c", "Type 054A Frigate", 98, 16, 9, "medium", 7_400_000L, false, 2, 2, 16, false, 1, "gray",
                stages(ws, new long[]{1000, 5800, 2600, 3200, 2500},
                        m(KEEL, 5, BLOCK, 3), m(BLOCK, 10, HULL, 16, ARMOR, 20, DOOR, 8), m(TURBINE, 2, SHAFT, 2, CPP, 2, RUDDER, 2, STEERING, 1, GENSET_M, 3),
                        m(SUPER, 5, RADAR, 2, COMPUTER, 5, BRIDGE, 1, SWITCHGEAR_M, 2), m(VLS, 4, DECK_GUN, 1, CIWS, 1, OUTFIT, 5, HVAC, 2, ANCHOR, 2, CHAIN_SHOT, 6, WINDLASS, 1, NAV, 1))));
        add(new Type("cor_c", "Type 056 Corvette", 64, 12, 7, "small", 4_400_000L, false, 2, 2, 12, false, 1, "gray",
                stages(ws, new long[]{650, 3400, 1600, 2000, 1600},
                        m(KEEL, 3, BLOCK, 2), m(BLOCK, 7, HULL, 11, ARMOR, 6, DOOR, 5), m(TURBINE, 1, SHAFT, 2, CPP, 2, STEERING, 1, GENSET_S, 2),
                        m(SUPER, 3, RADAR, 1, COMPUTER, 3, BRIDGE, 1, SWITCHGEAR_M, 1), m(VLS, 1, DECK_GUN, 1, CIWS, 1, OUTFIT, 4, HVAC, 1, ANCHOR, 1, CHAIN_SHOT, 4, WINDLASS, 1, NAV, 1))));
        add(new Type("cor_r", "Karakurt Missile Corvette", 58, 11, 6, "small", 4_400_000L, false, 2, 1, 12, false, 1, "gray",
                stages(ws, new long[]{650, 3500, 1700, 2100, 1700},
                        m(KEEL, 3, BLOCK, 2), m(BLOCK, 6, HULL, 11, ARMOR, 7, DOOR, 4), m(TURBINE, 1, SHAFT, 2, CPP, 2, STEERING, 1, GENSET_S, 2),
                        m(SUPER, 3, RADAR, 1, COMPUTER, 3, BRIDGE, 1, SWITCHGEAR_M, 1), m(VLS, 1, DECK_GUN, 1, CIWS, 1, OUTFIT, 4, HVAC, 1, ANCHOR, 1, CHAIN_SHOT, 2, WINDLASS, 1, NAV, 1))));
        add(new Type("fmb_c", "Type 022 Missile Catamaran", 36, 10, 5, "small", 3_200_000L, false, 2, 1, 10, false, 1, "gray",
                stages(ws, new long[]{450, 2400, 1200, 1500, 1200},
                        m(KEEL, 2, BLOCK, 1), m(BLOCK, 4, HULL, 8, ARMOR, 15, DOOR, 4), m(TURBINE, 1, SHAFT, 2, CPP, 2, STEERING, 1, GENSET_S, 2),
                        m(SUPER, 2, RADAR, 1, COMPUTER, 2, BRIDGE, 1, SWITCHGEAR_M, 1), m(DECK_GUN, 1, OUTFIT, 3, HVAC, 1, ANCHOR, 1, CHAIN_SHOT, 2, WINDLASS, 1, NAV, 1))));

        // 043 nuclear submarines (faction-exclusive Western / Eastern SSN & SSBN classes, all require LARGE dock)
        String[] sub = {"Pressure hull keel & bulkheads", "HY-100 pressure rings & anechoic cladding", "Naval PWR reactor & pump-jet propulsor", "Bow sonar sphere, masts & combat systems", "Launch tubes, weapons & deep sea trials"};
        add(new Type("sub_virginia", "Virginia-Class Block V SSN", 96, 11, 10, "large", 32_000_000L, false, 1, 1, 10, false, 0, "black",
                stages(sub, new long[]{3000, 14000, 10000, 8500, 7500},
                        m(KEEL, 8, PRESSURE_HULL, 6, HULL_PLATE, 48, DOOR, 6),
                        m(PRESSURE_HULL, 12, ANECHOIC, 10, ARMOR, 18, HULL_PLATE, 64),
                        m(REACTOR, 2, PUMPJET, 2, PUMP_M, 8, VALVE_M, 12, SWITCHGEAR_M, 6),
                        m(SONAR_SPHERE, 2, RADAR, 2, COMPUTER, 8, SENSOR, 16, BRIDGE, 2),
                        m(SLBM_TUBE, 4, VLS, 8, ANECHOIC, 4, OUTFIT, 10, HVAC, 4))));
        add(new Type("sub_seawolf", "Seawolf-Class SSN", 90, 12, 11, "large", 38_000_000L, false, 1, 1, 10, false, 0, "black",
                stages(sub, new long[]{3400, 16000, 11500, 9500, 8200},
                        m(KEEL, 10, PRESSURE_HULL, 8, HULL_PLATE, 56, DOOR, 8),
                        m(PRESSURE_HULL, 14, ANECHOIC, 12, ARMOR, 24, HULL_PLATE, 72),
                        m(REACTOR, 2, PUMPJET, 3, PUMP_M, 10, VALVE_M, 14, SWITCHGEAR_M, 8),
                        m(SONAR_SPHERE, 3, RADAR, 2, COMPUTER, 10, SENSOR, 20, BRIDGE, 2),
                        m(SLBM_TUBE, 4, VLS, 8, ANECHOIC, 4, OUTFIT, 12, HVAC, 4))));
        add(new Type("sub_columbia", "Columbia-Class SSBN", 126, 13, 11, "large", 58_000_000L, false, 1, 1, 12, false, 0, "black",
                stages(sub, new long[]{4800, 22000, 15000, 12500, 11500},
                        m(KEEL, 14, PRESSURE_HULL, 12, HULL_PLATE, 80, DOOR, 10),
                        m(PRESSURE_HULL, 21, ANECHOIC, 14, ARMOR, 30, HULL_PLATE, 96),
                        m(REACTOR, 4, PUMPJET, 3, PUMP_M, 14, VALVE_M, 18, SWITCHGEAR_M, 10),
                        m(SONAR_SPHERE, 3, RADAR, 3, COMPUTER, 14, SENSOR, 24, BRIDGE, 3),
                        m(SLBM_TUBE, 14, VLS, 6, ANECHOIC, 6, OUTFIT, 16, HVAC, 6))));
        add(new Type("sub_yasen", "Yasen-M (Project 885M) SSN", 104, 12, 10, "large", 28_000_000L, false, 1, 1, 10, false, 0, "black",
                stages(sub, new long[]{2800, 12500, 9000, 7800, 7000},
                        m(KEEL, 8, PRESSURE_HULL, 5, HULL_PLATE, 44, DOOR, 6),
                        m(PRESSURE_HULL, 10, ANECHOIC, 8, ARMOR, 16, HULL_PLATE, 56),
                        m(REACTOR, 2, PUMPJET, 2, PUMP_M, 8, VALVE_M, 10, SWITCHGEAR_M, 6),
                        m(SONAR_SPHERE, 2, RADAR, 2, COMPUTER, 6, SENSOR, 14, BRIDGE, 2),
                        m(SLBM_TUBE, 4, VLS, 8, ANECHOIC, 3, OUTFIT, 8, HVAC, 4))));
        add(new Type("sub_093b", "Type 093B Shang SSN", 92, 11, 10, "large", 25_000_000L, false, 1, 1, 10, false, 0, "black",
                stages(sub, new long[]{2500, 11500, 8200, 7000, 6200},
                        m(KEEL, 7, PRESSURE_HULL, 5, HULL_PLATE, 40, DOOR, 6),
                        m(PRESSURE_HULL, 9, ANECHOIC, 8, ARMOR, 14, HULL_PLATE, 48),
                        m(REACTOR, 2, PUMPJET, 1, PUMP_M, 6, VALVE_M, 10, SWITCHGEAR_M, 5),
                        m(SONAR_SPHERE, 2, RADAR, 2, COMPUTER, 5, SENSOR, 12, BRIDGE, 2),
                        m(SLBM_TUBE, 2, VLS, 6, ANECHOIC, 3, OUTFIT, 8, HVAC, 3))));
        add(new Type("sub_borei", "Borei-A (Project 955A) SSBN", 122, 13, 11, "large", 48_000_000L, false, 1, 1, 12, false, 0, "black",
                stages(sub, new long[]{4200, 19000, 13500, 11000, 10000},
                        m(KEEL, 12, PRESSURE_HULL, 10, HULL_PLATE, 72, DOOR, 8),
                        m(PRESSURE_HULL, 17, ANECHOIC, 14, ARMOR, 24, HULL_PLATE, 84),
                        m(REACTOR, 3, PUMPJET, 3, PUMP_M, 12, VALVE_M, 16, SWITCHGEAR_M, 8),
                        m(SONAR_SPHERE, 3, RADAR, 2, COMPUTER, 12, SENSOR, 20, BRIDGE, 2),
                        m(SLBM_TUBE, 12, VLS, 4, ANECHOIC, 5, OUTFIT, 14, HVAC, 5))));

        FITOUTS.put("patrol_boat", m(NAV, 1, BRIDGE, 1));
        FITOUTS.put("gunboat", m(NAV, 1, BRIDGE, 1));
        FITOUTS.put("cargo_freighter", m(BRIDGE, 1, CRANE, 1, HATCH, 4, LIFEBOAT, 2, THRUSTER, 1));
        FITOUTS.put("corvette", m(BRIDGE, 1, HVAC, 2, LIFEBOAT, 2, THRUSTER, 1));
    }
    public static Type get(String id) { return ALL.get(id); }
    public static int sizeRank(String s) { return s.equals("small") ? 0 : s.equals("medium") ? 1 : 2; }
    public static boolean fits(Type t, DockDef d) { return sizeRank(d.size) >= sizeRank(t.minSize) && t.len + 14 <= d.L; }
}
