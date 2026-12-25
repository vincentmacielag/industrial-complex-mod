/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine.brand;

import net.indcomplex.core.Reg;
import net.indcomplex.machine.*;
import net.indcomplex.material.Metal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static net.indcomplex.machine.MachineType.*;
import static net.indcomplex.machine.MachineType.Kind.*;
import static net.indcomplex.machine.Parts.Ingr.*;
import static net.indcomplex.machine.brand.PartSize.*;

public final class MoreParts {
    private MoreParts() {}
    /** New products by id, with the machines that make them (for the guide and the compare screen). */
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    public static final List<String> IDS = new ArrayList<>();

    private static void job(String id, String material, Kind kind, int tier, PartSize size, int out, float secs, Metal metal, Object... inputs) {
        DeferredItem<Item> item = Reg.item(id, p -> new PartItem(material, p), new Item.Properties(), Reg.Tab.PARTS);
        Parts.ALL.put(id, item); ITEMS.put(id, item); IDS.add(id);
        Job.Input[] ins = new Job.Input[inputs.length / 2];
        for (int i = 0; i < inputs.length; i += 2) {
            @SuppressWarnings("unchecked") Supplier<Ingredient> sup = (Supplier<Ingredient>) inputs[i];
            ins[i / 2] = new Job.Input(sup, (Integer) inputs[i + 1]);
        }
        Jobs.register(new Job(id, item, out, kind, tier, List.of(ins), Math.round(secs * 20), metal, true));
        Sizing.job(id, size);
    }
    private static Supplier<Ingredient> part(String id) { return () -> Ingredient.of(Parts.get(id).get()); }
    private static Supplier<Ingredient> petg() { return () -> Ingredient.of(net.indcomplex.printing.Printing.PETG.get()); }

    public static void init() {
        Metal ST = Metal.STEEL, AL = Metal.ALUMINUM, TI = Metal.TITANIUM, IN = Metal.INCONEL;
        // ---- lathes (any size; Swiss and gang-tool are made for the small ones in volume)
        job("micro_screw", "Steel", TURNING, 1, S, 12, 6, ST, ingot(ST), 1);
        job("valve_stem", "Steel", TURNING, 1, S, 4, 8, ST, ingot(ST), 1);
        job("titanium_fixation_pin", "Titanium", TURNING, 2, S, 6, 12, TI, ingot(TI), 1);
        job("piston_rod", "Steel", TURNING, 1, M, 2, 10, ST, ingot(ST), 2);
        job("hydraulic_tube", "Steel", TURNING, 2, L, 1, 16, ST, plate(ST), 3);
        job("flywheel", "Steel", TURNING, 2, L, 1, 18, ST, ingot(ST), 4);
        job("bearing_ring", "Steel", TURNING, 2, XL, 2, 22, ST, plate(ST), 4);
        job("brake_rotor", "Steel", TURNING, 2, L, 2, 14, ST, plate(ST), 3);
        job("turbine_main_shaft", "Inconel", TURNING, 3, XL, 1, 40, IN, ingot(IN), 6);
        Sizing.only("bearing_ring", VTL, LATHE_15, BIG_BORE_LATHE);
        Sizing.only("flywheel", VTL, LATHE_15, BIG_BORE_LATHE);
        Sizing.only("brake_rotor", VTL, LATHE_15, BIG_BORE_LATHE, CNC_LATHE);
        // ---- mills
        job("fixture_plate", "Aluminum", MILLING, 1, M, 1, 8, AL, plate(AL), 2);
        job("drilled_bracket", "Aluminum", MILLING, 1, S, 6, 6, AL, ingot(AL), 1);
        job("tapped_manifold_block", "Aluminum", MILLING, 2, S, 3, 10, AL, ingot(AL), 2);
        job("engine_block", "Aluminum", MILLING, 2, L, 1, 26, AL, ingot(AL), 6);
        job("gearbox_housing", "Aluminum", MILLING, 2, L, 1, 22, AL, ingot(AL), 4);
        job("mold_base", "Steel", MILLING, 2, XL, 1, 34, ST, ingot(ST), 8);
        job("blisk_rotor", "Titanium", MILLING, 3, M, 1, 30, TI, ingot(TI), 3);
        job("knee_implant", "Titanium", MILLING, 3, S, 2, 20, TI, ingot(TI), 1);
        job("wing_spar", "Titanium", MILLING, 3, XL, 1, 36, TI, ingot(TI), 5);
        Sizing.only("drilled_bracket", DRILL_TAP, BENCH_MILL, MANUAL_MILL, CNC_MILL);
        Sizing.only("tapped_manifold_block", DRILL_TAP, CNC_MILL, MILL_50, FIVE_AXIS_SMALL);
        // ---- EDM: wire cuts slots and profiles, sinker burns cavities
        job("die_insert", "Tool steel", EDM, 2, S, 2, 16, ST, plate(ST), 1);
        job("thin_slot_plate", "Titanium", EDM, 2, M, 1, 22, TI, plate(TI), 2);
        job("cooling_fin_stack", "Inconel", EDM, 2, M, 1, 28, IN, plate(IN), 2);
        job("forging_die", "Tool steel", EDM, 2, L, 1, 30, ST, ingot(ST), 4);
        job("mold_cavity", "Tool steel", EDM, 2, M, 1, 26, ST, ingot(ST), 2);
        job("turbine_blade", "Inconel", EDM, 2, S, 4, 24, IN, ingot(IN), 1);
        Sizing.only("die_insert", WIRE_EDM); Sizing.only("thin_slot_plate", WIRE_EDM); Sizing.only("cooling_fin_stack", WIRE_EDM);
        Sizing.only("forging_die", SINKER_EDM); Sizing.only("mold_cavity", SINKER_EDM); Sizing.only("turbine_blade", SINKER_EDM);
        // ---- grinders
        job("ground_plate", "Steel", GRIND, 1, M, 2, 10, ST, plate(ST), 1);
        job("gauge_block_set", "Steel", GRIND, 1, S, 1, 18, ST, ingot(ST), 1);
        job("ground_shaft", "Steel", GRIND, 1, M, 1, 12, ST, part("shaft"), 1);
        job("bearing_race", "Steel", GRIND, 2, S, 2, 14, ST, ingot(ST), 1);
        job("hydraulic_ram_rod", "Steel", GRIND, 2, L, 1, 16, ST, ingot(ST), 3);
        Sizing.only("ground_plate", SURFACE_GRINDER); Sizing.only("gauge_block_set", SURFACE_GRINDER);
        Sizing.only("ground_shaft", CYL_GRINDER); Sizing.only("bearing_race", CYL_GRINDER); Sizing.only("hydraulic_ram_rod", CYL_GRINDER);
        // ---- waterjet: any sheet, any metal, no heat
        job("steel_cut_panel", "Steel", JET, 1, L, 3, 8, ST, plate(ST), 3);
        job("titanium_cut_panel", "Titanium", JET, 1, L, 3, 12, TI, plate(TI), 3);
        job("inconel_cut_panel", "Inconel", JET, 1, L, 3, 16, IN, plate(IN), 3);
        job("aluminum_gasket_set", "Aluminum", JET, 1, S, 8, 5, AL, plate(AL), 1);
        // ---- plasma: cheap steel and aluminum sheet
        job("steel_sheet_blank", "Steel", PLASMA, 1, M, 4, 5, ST, plate(ST), 2);
        job("structural_gusset", "Steel", PLASMA, 1, M, 6, 6, ST, plate(ST), 2);
        job("ductwork_panel", "Aluminum", PLASMA, 1, M, 4, 5, AL, plate(AL), 2);
        // ---- press brake
        job("formed_chassis", "Steel", BEND, 1, M, 1, 8, ST, plate(ST), 3);
        job("electronics_enclosure", "Aluminum", BEND, 1, M, 2, 8, AL, plate(AL), 2);
        job("vehicle_fender", "Steel", BEND, 1, L, 2, 14, ST, plate(ST), 4);
        // ---- forging press
        job("forged_gear_blank", "Steel", FORGE, 1, S, 3, 10, ST, ingot(ST), 2);
        job("forged_crank_blank", "Steel", FORGE, 2, L, 1, 24, ST, ingot(ST), 4);
        job("titanium_landing_forging", "Titanium", FORGE, 2, XL, 1, 32, TI, ingot(TI), 5);
        // ---- saw: bar stock into blanks
        job("steel_bar_blanks", "Steel", SAW, 1, S, 6, 4, ST, ingot(ST), 1);
        job("aluminum_bar_blanks", "Aluminum", SAW, 1, S, 6, 3, AL, ingot(AL), 1);
        job("titanium_bar_blanks", "Titanium", SAW, 1, S, 5, 5, TI, ingot(TI), 1);
        // ---- gear hobber
        job("spur_gear_set", "Steel", GEAR, 1, S, 3, 8, ST, ingot(ST), 1);
        job("helical_gear", "Steel", GEAR, 2, M, 1, 14, ST, ingot(ST), 2);
        job("transmission_gearset", "Steel", GEAR, 2, L, 1, 22, ST, ingot(ST), 5);
        // ---- tube bender
        job("exhaust_pipe", "Steel", TUBE, 1, M, 2, 6, ST, ingot(ST), 1);
        job("roll_cage_tubes", "Steel", TUBE, 1, L, 1, 10, ST, ingot(ST), 3);
        job("hydraulic_line_set", "Aluminum", TUBE, 1, S, 4, 6, AL, ingot(AL), 1);
        job("airframe_tube_set", "Titanium", TUBE, 1, M, 1, 14, TI, ingot(TI), 2);
        // ---- robot welding cell
        job("welded_frame", "Steel", WELD, 1, L, 1, 14, ST, plate(ST), 4);
        job("pressure_vessel", "Steel", WELD, 2, L, 1, 20, ST, plate(ST), 5);
        job("welded_hull_section", "Steel", WELD, 2, XL, 1, 28, ST, plate(ST), 8);
        // ---- heat-treat oven: harden what other machines made
        job("hardened_gear", "Steel", HEAT, 1, S, 1, 10, ST, part("gear"), 1);
        job("hardened_shaft", "Steel", HEAT, 1, M, 1, 10, ST, part("shaft"), 1);
        job("hardened_barrel", "Steel", HEAT, 1, M, 1, 14, ST, part("rifle_barrel"), 1);
        job("annealed_plate_stack", "Steel", HEAT, 1, L, 4, 12, ST, plate(ST), 4);
        // ---- CNC router: wood, plastic, composites
        job("foundry_pattern", "Oak", ROUTER, 1, M, 1, 12, null, item(() -> Items.OAK_PLANKS), 4);
        job("plastic_panel_set", "PETG", ROUTER, 1, L, 2, 10, null, petg(), 1);
        job("router_jig_plate", "Oak and PETG", ROUTER, 1, M, 1, 12, null, item(() -> Items.OAK_PLANKS), 2, petg(), 1);
        // ---- injection molder: plastic housings in volume
        job("plastic_housing", "PETG", MOLD, 1, S, 8, 6, null, petg(), 1);
        job("connector_set", "PETG", MOLD, 1, S, 10, 6, null, petg(), 1);
        job("battery_case", "PETG", MOLD, 2, M, 4, 9, null, petg(), 1);
    }
}
