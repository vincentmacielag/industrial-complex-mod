/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.core.Lanes;
import net.indcomplex.machine.MachineType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Warships {
    private Warships() {}
    public static final String LANE = "navalyard";
    public static boolean on() { return Lanes.on(LANE); }

    public record Ship(String id, String maker, long price, Map<String, Double> buyers) {
        public long pay(String nation) { return Math.round(price * buyers.getOrDefault(nation, 0.0)); }
    }

    /** People of the yard that only warships & nuclear submarines need. Each stage needs one of its trade; every further one makes that stage faster. */
    public enum Trade {
        WELDER("naval_welder", "Naval welder"),
        FITTER("naval_fitter", "Fitter"),
        TECH("naval_technician", "Electronics technician"),
        NUCLEAR_ENG("nuclear_eng", "Nuclear Reactor Engineer"),
        ACOUSTIC_TECH("acoustic_tech", "Acoustic Hull Specialist");
        public final String id, title;
        Trade(String id, String title) { this.id = id; this.title = title; }
        static Trade of(String id) { for (Trade t : values()) if (t.id.equals(id)) return t; return null; }
    }
    public static final long TRADE_WAGE = 1400, TRADE_HIRE = 2500;
    public static final int TRADE_MAX = 4, TRADE_RATE = 5;

    private static final Trade[] TRADE = {Trade.WELDER, Trade.WELDER, Trade.FITTER, Trade.TECH, Trade.FITTER};
    private static final Trade[] SUB_TRADE = {Trade.WELDER, Trade.ACOUSTIC_TECH, Trade.NUCLEAR_ENG, Trade.TECH, Trade.FITTER};
    public static Trade trade(int stage) { return TRADE[Math.max(0, Math.min(TRADE.length - 1, stage))]; }
    public static Trade tradeFor(String shipId, int stage) {
        if (isSub(shipId)) return SUB_TRADE[Math.max(0, Math.min(SUB_TRADE.length - 1, stage))];
        return trade(stage);
    }

    /** What must stand at the dock for a stage (surface warships). */
    public static List<MachineType> gear(int stage) {
        return switch (stage) {
            case 0 -> List.of(MachineType.YARD_GANTRY);
            case 1 -> List.of(MachineType.YARD_GANTRY, MachineType.SECTION_LINE);
            case 2 -> List.of(MachineType.YARD_GANTRY);
            default -> List.of(MachineType.YARD_GANTRY, MachineType.FITTING_BAY);
        };
    }

    /** What must stand at the dock for a specific ship & stage (nuclear submarines require the 3 nuclear shipyard machines). */
    public static List<MachineType> gearFor(String shipId, int stage) {
        if (!isSub(shipId)) return gear(stage);
        return switch (stage) {
            case 0, 1 -> List.of(MachineType.YARD_GANTRY, MachineType.ANECHOIC_HULL_BAY);
            case 2 -> List.of(MachineType.YARD_GANTRY, MachineType.MARINE_REACTOR_CELL, MachineType.PROPULSOR_MILL);
            case 3 -> List.of(MachineType.YARD_GANTRY, MachineType.PROPULSOR_MILL, MachineType.FITTING_BAY);
            default -> SUB_GEAR;
        };
    }

    public static final List<MachineType> GEAR = List.of(MachineType.YARD_GANTRY, MachineType.SECTION_LINE, MachineType.FITTING_BAY);
    public static final List<MachineType> SUB_GEAR = List.of(
            MachineType.YARD_GANTRY, MachineType.MARINE_REACTOR_CELL, MachineType.ANECHOIC_HULL_BAY, MachineType.PROPULSOR_MILL);
    public static final List<MachineType> ALL_GEAR = List.of(
            MachineType.YARD_GANTRY, MachineType.SECTION_LINE, MachineType.FITTING_BAY,
            MachineType.MARINE_REACTOR_CELL, MachineType.ANECHOIC_HULL_BAY, MachineType.PROPULSOR_MILL);

    /** Share of the pay a country has paid in total: at signing, then after each of the five stages. The rest comes at the handing over. */
    static final double[] STEPS = {0.10, 0.24, 0.42, 0.60, 0.75, 0.85};

    public static final Map<String, Ship> ALL = new LinkedHashMap<>();
    private static Map<String, Double> pays(Object... kv) { Map<String, Double> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Double) kv[i + 1]); return m; }
    private static void add(String id, String maker, long price, Map<String, Double> buyers) { ALL.put(id, new Ship(id, maker, price, buyers)); }
    static {
        add("ffg_w", "valemont", 9_000_000L, pays("valemont", 1.5, "verdant", 1.0, "saltmarsh", 1.0, "sunreach", 1.0));
        add("ddg_w", "valemont", 14_000_000L, pays("valemont", 1.5, "sunreach", 1.0, "saltmarsh", 1.0));
        add("fmb_us", "valemont", 4_200_000L, pays("valemont", 1.5));
        add("cg_w", "valemont", 22_000_000L, pays("valemont", 1.5, "sunreach", 1.0));
        add("lcs_w", "valemont", 6_800_000L, pays("valemont", 1.4, "verdant", 1.0, "saltmarsh", 1.0, "sunreach", 1.0));
        add("ffg_n", "verdant", 8_200_000L, pays("verdant", 1.4, "sunreach", 1.1, "tarnfell", 1.0, "saltmarsh", 1.0));
        add("cor_g", "verdant", 5_000_000L, pays("verdant", 1.3, "tarnfell", 1.0, "saltmarsh", 1.0));
        add("cor_w", "sunreach", 4_800_000L, pays("sunreach", 1.3, "verdant", 1.0, "valemont", 1.0));
        add("fmb_w", "sunreach", 3_600_000L, pays("sunreach", 1.3, "verdant", 1.0, "saltmarsh", 1.0));
        add("cg_e", "ironhaven", 16_500_000L, pays("ironhaven", 1.4, "ostrand", 1.1));
        add("ddg_c", "ironhaven", 12_000_000L, pays("ironhaven", 1.4, "ostrand", 1.1, "kaldera", 1.0));
        add("ffg_c", "ironhaven", 7_400_000L, pays("ironhaven", 1.3, "ostrand", 1.1, "kaldera", 1.0, "brinehold", 1.0));
        add("cor_c", "ironhaven", 4_400_000L, pays("ironhaven", 1.3, "kaldera", 1.0, "brinehold", 1.0));
        add("cor_r", "ostrand", 4_400_000L, pays("ostrand", 1.4, "ironhaven", 1.0, "kaldera", 1.0));
        add("fmb_c", "ironhaven", 3_200_000L, pays("ironhaven", 1.3, "ostrand", 1.0, "brinehold", 1.0));
        // Faction-exclusive Nuclear Submarines: Western (+1) & Eastern (-1)
        add("sub_virginia", "valemont", 32_000_000L, pays("valemont", 1.5, "sunreach", 1.1, "verdant", 1.0));
        add("sub_seawolf", "valemont", 38_000_000L, pays("valemont", 1.55));
        add("sub_columbia", "valemont", 58_000_000L, pays("valemont", 1.6));
        add("sub_yasen", "ostrand", 28_000_000L, pays("ostrand", 1.45, "ironhaven", 1.1));
        add("sub_093b", "ironhaven", 25_000_000L, pays("ironhaven", 1.4, "kaldera", 1.0));
        add("sub_borei", "ostrand", 48_000_000L, pays("ostrand", 1.5, "ironhaven", 1.15));
    }
    public static Ship get(String id) { return ALL.get(id); }
    public static boolean is(String id) { return ALL.containsKey(id); }

    /** True if this ship id is one of the 6 nuclear submarines. */
    public static boolean isSub(String id) { return subBloc(id) != 0; }

    /** Faction submarine bloc: +1 = Western (US/NATO), -1 = Eastern (Russia/PLAN), 0 = surface ship. */
    public static int subBloc(String id) {
        if (id == null) return 0;
        return switch (id) {
            case "sub_virginia", "sub_seawolf", "sub_columbia" -> 1;
            case "sub_yasen", "sub_093b", "sub_borei" -> -1;
            default -> 0;
        };
    }

    public static String blocName(int bloc) {
        return bloc > 0 ? "Western (US/NATO)" : bloc < 0 ? "Eastern (Russia/PLAN)" : "Unlocked";
    }
    /** The contract issuer of a country's navy. */
    public static String navy(String nation) { return "navy_" + nation; }
    public static String nation(String issuer) { return issuer.startsWith("navy_") ? issuer.substring(5) : ""; }
}
