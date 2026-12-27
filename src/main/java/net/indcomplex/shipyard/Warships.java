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

    /** People of the yard that only warships need. Each stage needs one of its trade; every further one makes that stage faster. */
    public enum Trade {
        WELDER("naval_welder", "Naval welder"), FITTER("naval_fitter", "Fitter"), TECH("naval_technician", "Electronics technician");
        public final String id, title;
        Trade(String id, String title) { this.id = id; this.title = title; }
        static Trade of(String id) { for (Trade t : values()) if (t.id.equals(id)) return t; return null; }
    }
    public static final long TRADE_WAGE = 1400, TRADE_HIRE = 2500;
    public static final int TRADE_MAX = 4, TRADE_RATE = 5;

    private static final Trade[] TRADE = {Trade.WELDER, Trade.WELDER, Trade.FITTER, Trade.TECH, Trade.FITTER};
    public static Trade trade(int stage) { return TRADE[Math.max(0, Math.min(TRADE.length - 1, stage))]; }

    /** What must stand at the dock for a stage. */
    public static List<MachineType> gear(int stage) {
        return switch (stage) {
            case 0 -> List.of(MachineType.YARD_GANTRY);
            case 1 -> List.of(MachineType.YARD_GANTRY, MachineType.SECTION_LINE);
            case 2 -> List.of(MachineType.YARD_GANTRY);
            default -> List.of(MachineType.YARD_GANTRY, MachineType.FITTING_BAY);
        };
    }
    public static final List<MachineType> GEAR = List.of(MachineType.YARD_GANTRY, MachineType.SECTION_LINE, MachineType.FITTING_BAY);

    /** Share of the pay a country has paid in total: at signing, then after each of the five stages. The rest comes at the handing over. */
    static final double[] STEPS = {0.10, 0.24, 0.42, 0.60, 0.75, 0.85};

    public static final Map<String, Ship> ALL = new LinkedHashMap<>();
    private static Map<String, Double> pays(Object... kv) { Map<String, Double> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Double) kv[i + 1]); return m; }
    private static void add(String id, String maker, long price, Map<String, Double> buyers) { ALL.put(id, new Ship(id, maker, price, buyers)); }
    static {
        add("ffg_w", "valemont", 9_000_000L, pays("valemont", 1.5, "verdant", 1.0, "saltmarsh", 1.0, "kaldera", 1.0, "sunreach", 1.0));
        add("ddg_w", "valemont", 14_000_000L, pays("valemont", 1.5, "kaldera", 1.0, "sunreach", 1.0, "saltmarsh", 1.0));
        add("fmb_us", "valemont", 5_600_000L, pays("valemont", 1.5));
    }
    public static Ship get(String id) { return ALL.get(id); }
    public static boolean is(String id) { return ALL.containsKey(id); }
    /** The contract issuer of a country's navy. */
    public static String navy(String nation) { return "navy_" + nation; }
    public static String nation(String issuer) { return issuer.startsWith("navy_") ? issuer.substring(5) : ""; }
}
