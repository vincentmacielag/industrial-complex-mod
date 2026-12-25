/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

/** The six crime factions. Standing runs -100..100: Hostile (<= -50), Wary (<= -15), Neutral (<= 29), Trusted (<= 69), Made man (70+). */
public record Fac(String id, String name, int color, String glyph, String[] home, String[] rivals, String blurb, String[] goods, Map<String, Double> wants, Block accent) {
    public static final Map<String, Fac> ALL = new LinkedHashMap<>();
    private static void add(Fac f) { ALL.put(f.id, f); }
    private static Map<String, Double> w(Object... kv) { Map<String, Double> m = new HashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue()); return m; }
    static {
        add(new Fac("black_ledger", "The Black Ledger", 0xFFC62828, "L", new String[]{"ostrand", "valemont", "ironhaven"}, new String[]{"castellan", "iron_street"},
                "The old network of front shops and back rooms. Quiet, careful, pays on time.", new String[]{"jewelry", "electronics", "cash"},
                w("jewelry", 1.2, "electronics", 1.1, "cash", 1.15, "art", 0.9, "contraband", 0.8, "carparts", 0.7), Blocks.RED_CONCRETE));
        add(new Fac("sol_negro", "Sol Negro Cartel", 0xFFF59E0B, "C", new String[]{"red_mesa", "verdant", "sunreach"}, new String[]{"tidewater", "dust_reckoning"},
                "Mesa and river cartel. Moves product and cash, shoots first.", new String[]{"contraband", "cash", "jewelry"},
                w("contraband", 1.3, "cash", 1.2, "jewelry", 1.0, "carparts", 0.9, "electronics", 0.8, "art", 0.7), Blocks.ORANGE_CONCRETE));
        add(new Fac("castellan", "Castellan Family", 0xFF8B5CF6, "F", new String[]{"valemont", "ostrand", "saltmarsh"}, new String[]{"black_ledger", "iron_street"},
                "Old-money mob family. Art, jewels and favours; they pay the best for class.", new String[]{"art", "jewelry", "cash"},
                w("art", 1.35, "jewelry", 1.2, "cash", 1.0, "electronics", 0.8, "contraband", 0.6, "carparts", 0.6), Blocks.PURPLE_CONCRETE));
        add(new Fac("iron_street", "Iron Street Crew", 0xFF0EA5E9, "S", new String[]{"ostrand", "ironhaven", "tarnfell"}, new String[]{"castellan", "black_ledger"},
                "Street gang of chop shops and hot phones. Loud, fast, always short of cash.", new String[]{"electronics", "carparts", "contraband"},
                w("electronics", 1.3, "carparts", 1.35, "contraband", 1.0, "jewelry", 0.9, "cash", 1.0, "art", 0.6), Blocks.BLUE_CONCRETE));
        add(new Fac("tidewater", "Tidewater Ring", 0xFF14B8A6, "T", new String[]{"brinehold", "saltmarsh", "kaldera"}, new String[]{"sol_negro", "castellan"},
                "Smuggling ring working the harbours. Buys cargo, art and parts by the crate.", new String[]{"contraband", "carparts", "art"},
                w("contraband", 1.25, "carparts", 1.2, "art", 1.1, "electronics", 1.0, "jewelry", 0.8, "cash", 0.8), Blocks.CYAN_CONCRETE));
        add(new Fac("dust_reckoning", "The Dust Reckoning", 0xFFC2A25A, "D", new String[]{"dust", "red_mesa", "sunreach"}, new String[]{"sol_negro", "tidewater"},
                "Desert insurgents. Their camps hold guns money and contraband; they buy anything that funds the war.", new String[]{"contraband", "cash", "carparts"},
                w("contraband", 1.2, "cash", 1.3, "carparts", 1.2, "electronics", 1.1, "jewelry", 0.7, "art", 0.5), Blocks.YELLOW_TERRACOTTA));
    }
    public static Fac get(String id) { return ALL.get(id); }
    public static List<String> ids() { return new ArrayList<>(ALL.keySet()); }
    public boolean rivalOf(String other) { for (String r : rivals) if (r.equals(other)) return true; return false; }
    public double want(String type) { return wants.getOrDefault(type, 0.9); }

    public static final int HOSTILE = -50, WARY = -15, TRUSTED = 30, MADE = 70;
    public static String tier(int st) { return st <= HOSTILE ? "Hostile" : st <= WARY ? "Wary" : st < TRUSTED ? "Neutral" : st < MADE ? "Trusted" : "Made man"; }
    /** Fence price modifier from standing: Wary 0.9, Neutral 1.0, Trusted 1.06, Made man 1.14. */
    public static double standingMult(int st) { return st <= WARY ? 0.9 : st < TRUSTED ? 1.0 : st < MADE ? 1.06 : 1.14; }
    public static int clamp(int v) { return Math.max(-100, Math.min(100, v)); }
}
