/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.indcomplex.machine.MachineType.Kind.*;

/** 043 yard: the big parts of a warship. The dock buys them in at the list price; made at home they cost a fraction, and a buyer pays less than half, so only a ship brings their full worth. */
public final class NavalParts {
    private NavalParts() {}
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    /** hand-set list prices: the jobs below do not replace them (Prices reads this) */
    public static boolean listed(String id) { return id.startsWith("indcomplex:") && ITEMS.containsKey(id.substring(11)); }

    static {
        for (String s : new String[]{"naval_hull_block", "naval_armor_panel", "naval_gas_turbine", "naval_radar_face", "combat_computer", "naval_vls_module", "naval_deck_gun", "naval_ciws"})
            ITEMS.put(s, Reg.item(s, Reg.Tab.PARTS));
    }

    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.indexOf(':') >= 0 ? id : "indcomplex:" + id)); }

    private static void job(String id, MachineType.Kind kind, int tier, float secs, int out, Metal metal, Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) { final String src = (String) in[k]; ins.add(new Job.Input(() -> Ingredient.of(item(src)), (Integer) in[k + 1])); }
        Jobs.register(new Job(id, () -> item(id), out, kind, tier, List.copyOf(ins), Math.round(secs * 20), metal, false));
        Sizing.job(id, PartSize.XL);
    }
    private static void part(String id, long list, MachineType.Kind kind, int tier, float secs, Metal metal, Object... in) {
        Shops.price("indcomplex:" + id, list, "PART");
        job(id, kind, tier, secs, 1, metal, in);
    }
    private static void buyer(String company, double f, String... paths) {
        Set<String> s = new HashSet<>();
        for (String p : paths) s.add("indcomplex:" + p);
        Shops.BUYERS.merge(company, (id, d) -> s.contains(id) ? f : 0, (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    static void init() {
        // The materials are about half of the list price and buyers pay a little more than the materials: only a ship brings the full worth.
        part("naval_hull_block", 94_000, GANTRY, 3, 180f, Metal.STEEL, "hull_module", 20, "welded_frame", 48, "steel_plate", 64, "hydraulic_line_set", 16, "wiring_harness", 48, "nav_light_set", 1);
        part("naval_armor_panel", 15_000, WELD, 3, 40f, Metal.STEEL, "hull_plate", 48, "composite_armor_plate", 1);
        part("naval_gas_turbine", 370_000, JETASM, 4, 600f, null, "gas_turbine_set_l", 16, "turbine_blade", 64, "transmission_gearset", 16, "control_valve_m", 16, "bearing_ring", 32);
        part("naval_radar_face", 300_000, NAVAL, 3, 420f, null, "antenna_panel", 64, "radar_processor", 24, "cooling_fin_stack", 16, "switchgear_l", 4, "datalink_radio", 8, "sensor_suite", 8);
        part("combat_computer", 225_000, PCLINE, 3, 300f, null, "ai_chip", 16, "processor_chip", 48, "memory_chip", 64, "circuit_board", 64, "power_chip", 16, "electronics_enclosure", 8, "wiring_harness", 16);
        part("naval_vls_module", 112_000, NAVAL, 3, 240f, null, "launch_canister", 40, "welded_hull_section", 32, "servo_pack", 16, "cooling_fin_stack", 16, "switchgear_m", 8, "hull_plate", 64, "circuit_board", 32);
        part("naval_deck_gun", 300_000, NAVAL, 3, 600f, null, "servo_pack", 64, "launcher_turntable", 16, "radar_processor", 16, "sensor_suite", 16, "hull_plate", 64, "bearing_ring", 64, "gear", 64, "hydraulic_ram_rod", 64);
        part("naval_ciws", 240_000, NAVAL, 3, 420f, null, "minigun", 16, "launcher_turntable", 4, "servo_pack", 32, "radar_processor", 16, "antenna_panel", 32, "sensor_suite", 12);

        buyer("ironvale_defense", 0.45, "naval_armor_panel", "naval_radar_face", "combat_computer", "naval_vls_module", "naval_deck_gun", "naval_ciws");
        buyer("port_authority", 0.5, "naval_hull_block", "naval_gas_turbine");
    }
}
