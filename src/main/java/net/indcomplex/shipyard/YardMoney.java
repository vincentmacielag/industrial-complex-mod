/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 043 yard: what a builder keeps of a warship order, worked out from the real parts lists, recipes and prices. "/indc check yard" prints and checks it. */
final class YardMoney {
    private YardMoney() {}

    /** Parts the builder makes himself at each level; everything else is bought into the dock or for the machines. */
    static final Set<String> WEAPONS = Set.of("naval_radar_face", "antenna_panel", "radar_processor", "naval_armor_panel", "hull_plate", "naval_vls_module", "launch_canister",
            "naval_deck_gun", "naval_ciws", "minigun", "rifle_barrel", "launcher_turntable", "servo_pack",
            "anechoic_cladding", "pumpjet_propulsor", "slbm_launch_tube");
    static final Set<String> CHIPS = Set.of("combat_computer", "ai_chip", "processor_chip", "memory_chip", "logic_chip", "power_chip", "circuit_board", "wiring_harness", "electronics_enclosure",
            "marine_reactor_core", "sonar_sphere_array");
    static final String[] LEVELS = {"all parts bought", "own radars, plates and guns", "own chips and computers too"};
    static final int[] GOAL = {25, 42, 55};
    /** Welders and trades for the days a ship takes with a normal crew, plus hiring them. */
    static final int DAYS = 2;

    record Line(String ship, int level, long pay, long parts, long wages) {
        long kept() { return pay - parts - wages; }
        double pct() { return 100.0 * kept() / pay; }
        String text() { return ship + ", " + LEVELS[level] + ": pay " + pay + ", parts " + parts + ", wages " + wages + ", kept " + kept() + " = " + Math.round(pct() * 10) / 10.0 + "%"; }
    }

    private static String path(String full) { return full.substring(full.indexOf(':') + 1); }

    /** What one piece costs somebody who makes the things in "own". */
    static double made(String full, Set<String> own, int depth) {
        double list = Prices.base(full);
        if (depth > 12 || !own.contains(path(full))) return list;
        Job j = Jobs.producing(ShipParts.item(full)).orElse(null);
        if (j == null) return list;
        double sum = 0;
        for (Job.Input in : j.inputs()) {
            double best = Double.MAX_VALUE;
            for (ItemStack s : in.ingredient().getItems()) best = Math.min(best, made(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), own, depth + 1));
            if (best < Double.MAX_VALUE) sum += best * in.count();
        }
        return sum / j.outCount();
    }

    static Line line(net.minecraft.server.MinecraftServer s, String ship, int level) {
        Set<String> own = new HashSet<>();
        if (level >= 1) own.addAll(WEAPONS);
        if (level >= 2) own.addAll(CHIPS);
        double parts = 0;
        for (ShipTypes.Stage g : ShipTypes.get(ship).stages()) for (Map.Entry<String, Integer> e : g.need().entrySet())
            parts += e.getValue() * (own.contains(path(e.getKey())) ? made(e.getKey(), own, 0) : YardDeals.partPrice(s, ship, e.getKey()));
        int w = DockDef.SIZES.get(ShipTypes.get(ship).minSize())[4], t = Warships.Trade.values().length * 2;
        long wages = (long) w * (DockOps.HIRE + DAYS * DockOps.WAGE) + (long) t * (Warships.TRADE_HIRE + DAYS * Warships.TRADE_WAGE);
        return new Line(ship, level, Warships.get(ship).price(), Math.round(parts), wages);
    }
    static List<Line> table(net.minecraft.server.MinecraftServer s) {
        List<Line> l = new java.util.ArrayList<>();
        for (String id : Warships.ALL.keySet()) for (int i = 0; i < 3; i++) l.add(line(s, id, i));
        return l;
    }
}
