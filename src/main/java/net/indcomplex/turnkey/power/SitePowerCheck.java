/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.power;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.indcomplex.core.Checks;
import net.indcomplex.machine.MachineType;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** /indc check turnkey_power: kW totals, the bill rule, offline fuel, and enough generator spots in every facility. Changes nothing. */
public final class SitePowerCheck {
    private SitePowerCheck() {}

    private static int kw(String... ids) {
        int n = 0;
        for (String id : ids) {
            n += SiteKw.piece(id);
            for (MachineType t : MachineType.values()) if (t.id.equals(id)) n += SiteKw.of(t);
        }
        return n;
    }

    private static List<String> many(String... base) { return new ArrayList<>(List.of(base)); }

    public static void run(Checks.Report r) throws Exception {
        total(r, "Heron area", 42, kw("launch_mount", "landing_pad", "flight_console", "tracking_dish", "propellant_tank"));
        total(r, "test facility", 9, kw("flame_deflector", "flame_deflector", "propellant_tank"));
        List<String> anvil = many("launch_mount", "catch_arm", "catch_arm", "flight_console", "flight_console", "tracking_dish", "tracking_dish");
        for (int i = 0; i < 8; i++) anvil.add("tower_section");
        for (int i = 0; i < 4; i++) anvil.add("propellant_tank");
        total(r, "Anvil add-on", 98, kw(anvil.toArray(new String[0])));
        total(r, "chip fab", 125, kw("quality_lab", "crystal_puller", "wafer_line", "lithography_cell", "process_cluster", "assembly_test_line", "wafer_saw"));
        total(r, "computer factory", 60, kw("computer_line", "burn_in_rack", "burn_in_rack", "smt_line"));
        total(r, "medicine works", 90, kw("pharma_reactor", "pharma_tablet_line", "pharma_blister_line", "pharma_qc_lab", "pharma_clean_room"));
        total(r, "machine shop", 30, kw("cnc_lathe", "cnc_mill", "quality_lab", "assembly_bay"));
        total(r, "automotive", 55, kw("vehicle_assembly_line", "robot_weld_cell", "press_brake"));
        total(r, "aircraft and space plant", 40, kw("aerostructure_hall"));
        total(r, "arms", 25, kw("munitions_assembly_cell", "cnc_lathe"));

        r.check("bill: no own power pays the fee", SitePower.due(100, 0, 50) == 100);
        r.check("bill: covered pays nothing", SitePower.due(100, 60, 60) == 0 && SitePower.due(100, 10, 0) == 0);
        r.check("bill: a third short pays a third, rounded up", SitePower.due(100, 60, 90) == 34);
        r.check("bill: never above the fee", SitePower.due(100, 1, 100_000) <= 100);
        r.check("fuel: time away is burnt, never below zero", SitePower.left(100, 0, false, 30) == 70 && SitePower.left(100, 40, true, 30) == 10
                && SitePower.left(100, 0, false, 500) == 0);

        for (String piece : pieces()) {
            List<Spot> spots = Spots.of(piece, 0);
            int make = 0;
            java.util.Map<String, Integer> sets = new java.util.HashMap<>();   // a factory is fitted out as one of its sets
            for (Spot t : spots) {
                if (t.generator()) make += SiteKw.supply(tier(t.item()));
                else if (t.needed()) sets.merge(t.set(), kw(t.item().substring(t.item().indexOf(':') + 1)), Integer::sum);
            }
            int need = sets.getOrDefault("", 0) + sets.entrySet().stream().filter(e -> !e.getKey().isEmpty()).mapToInt(java.util.Map.Entry::getValue).max().orElse(0);
            // the launch site shares one power yard over its pieces
            if (!piece.startsWith("launch_") && need > 0) r.check("generator spots cover " + piece + " (" + need + " kW)", make >= need, make);
        }
        r.done();
    }

    private static void total(Checks.Report r, String what, int want, int got) { r.check("kW of " + what, want == got, got + " wanted " + want); }

    private static int tier(String item) {
        for (net.indcomplex.power.Gen g : net.indcomplex.power.Gen.values()) if (item.equals("indcomplex:" + g.type.id)) return g.ordinal();
        return -1;
    }

    private static List<String> pieces() throws Exception {
        List<String> out = new ArrayList<>();
        try (Reader in = new InputStreamReader(SitePowerCheck.class.getClassLoader().getResourceAsStream("data/indcomplex/construct/catalogue.json"), StandardCharsets.UTF_8)) {
            walk(JsonParser.parseReader(in), out);
        }
        return out;
    }

    private static void walk(JsonElement e, List<String> out) {
        if (e.isJsonArray()) for (JsonElement c : e.getAsJsonArray()) walk(c, out);
        else if (e.isJsonObject()) {
            var o = e.getAsJsonObject();
            if (o.has("id") && o.get("id").isJsonPrimitive()) out.add(o.get("id").getAsString());
            for (var c : o.entrySet()) walk(c.getValue(), out);
        }
    }
}
