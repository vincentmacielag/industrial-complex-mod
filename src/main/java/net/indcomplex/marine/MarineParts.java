/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.marine;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Contracts;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.PartItem;
import net.indcomplex.machine.Parts;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static net.indcomplex.machine.MachineType.Kind.*;

/** The 15 ship parts: items, the machine jobs that make them, who buys them and which orders ask for them. */
public final class MarineParts {
    private MarineParts() {}

    /** Item id (no namespace) to item, in the order of the design. */
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();

    static Item item(String id) {
        ResourceLocation rl = ResourceLocation.parse(id.indexOf(':') >= 0 ? id : "indcomplex:" + id);
        return BuiltInRegistries.ITEM.get(rl);
    }

    /** in = pairs of (item id, count); ids without a namespace are indcomplex. */
    private static void part(String id, String material, MachineType.Kind kind, int tier, PartSize size, int secs, int out, Metal metal, Object... in) {
        DeferredItem<Item> it = Reg.item(id, p -> new PartItem(material, p), new Item.Properties(), Reg.Tab.PARTS);
        ITEMS.put(id, it);
        Parts.ALL.put(id, it);
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            final String src = (String) in[k];
            ins.add(new Job.Input(() -> Ingredient.of(item(src)), (Integer) in[k + 1]));
        }
        Jobs.register(new Job(id, it, out, kind, tier, List.copyOf(ins), secs * 20, metal, true));
        Sizing.job(id, size);
    }

    public static void init() {
        parts();
        buyers();
        contracts();
    }

    private static void parts() {
        part("nav_light_set", "Plastic", MOLD, 2, PartSize.M, 16, 2, null,
                "plastic_housing", 4, "circuit_board", 1, "wiring_harness", 1, "minecraft:glass_pane", 4);
        part("watertight_door", "Steel", WELD, 1, PartSize.L, 20, 1, Metal.STEEL, "steel_plate", 4, "gear", 1, "spring_kit", 1);
        part("stockless_anchor", "Steel", FORGE, 2, PartSize.XL, 40, 1, Metal.STEEL, "steel_ingot", 20);
        part("anchor_chain_shot", "Steel", FORGE, 1, PartSize.L, 20, 1, Metal.STEEL, "steel_ingot", 8);
        part("line_shaft", "Steel", TURNING, 2, PartSize.XL, 50, 1, Metal.STEEL, "steel_ingot", 16, "bushing", 4);
        part("rudder_blade", "Steel", WELD, 2, PartSize.XL, 45, 1, Metal.STEEL, "steel_plate", 10, "hardened_shaft", 1);
        part("hatch_cover", "Steel", WELD, 2, PartSize.XL, 40, 1, Metal.STEEL, "steel_plate", 12, "hydraulic_ram_rod", 1);
        part("controllable_pitch_propeller", "Steel", MARINE, 3, PartSize.XL, 90, 1, null,
                "propeller", 4, "hydraulic_ram_rod", 1, "main_shaft_bearing_s", 1, "hydraulic_line_set", 2);
        part("steering_gear", "Steel", MARINE, 3, PartSize.L, 60, 1, null,
                "hydraulic_ram_rod", 2, "hydraulic_tube", 2, "hydraulic_line_set", 2, "control_valve_s", 2);
        part("anchor_windlass", "Steel", MARINE, 2, PartSize.L, 60, 1, null,
                "transmission_gearset", 1, "brake_rotor", 2, "welded_frame", 1, "brushless_motor_set", 1);
        part("tunnel_thruster", "Steel", MARINE, 3, PartSize.XL, 80, 1, null,
                "propeller", 1, "brushless_motor_set", 2, "helical_gear", 2, "steel_cut_panel", 3, "switchgear_s", 1);
        part("ship_deck_crane", "Steel", MARINE, 3, PartSize.XL, 100, 1, null,
                "hydraulic_ram_rod", 2, "hydraulic_tube", 2, "welded_frame", 3, "transmission_gearset", 1, "hydraulic_line_set", 3, "wiring_harness", 2);
        part("lifeboat_davit_set", "Composite", MARINE, 2, PartSize.XL, 90, 1, null,
                "plastic_panel_set", 6, "welded_frame", 2, "transmission_gearset", 1, "hydraulic_line_set", 2);
        part("marine_hvac_unit", "Steel", MARINE, 2, PartSize.L, 80, 1, null,
                "heat_exchanger_s", 1, "cooling_pump_s", 1, "ductwork_panel", 6, "brushless_motor_set", 1, "circuit_board", 2);
        part("ship_bridge_console", "Electronics", MARINE, 3, PartSize.L, 90, 1, null,
                "electronics_enclosure", 3, "circuit_board", 10, "wiring_harness", 6, "gps_unit", 2, "datalink_radio", 1);
    }

    /** No shipyard needed to sell them: the port authority takes all of them at the list price. */
    private static void buyers() {
        Set<String> mine = ITEMS.keySet().stream().map(s -> "indcomplex:" + s).collect(Collectors.toSet());
        Shops.BUYERS.merge("port_authority", (id, d) -> mine.contains(id) ? 1.0 : 0,
                (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    private static void pool(String item, int min, int max, String issuer, int tier) { Contracts.addPool(item, min, max, issuer, tier, -1); }

    private static void contracts() {
        pool("nav_light_set", 4, 12, "bayside_shipyard", 1);
        pool("anchor_chain_shot", 6, 16, "bayside_shipyard", 1);
        pool("watertight_door", 4, 10, "bayside_shipyard", 1);
        pool("stockless_anchor", 2, 5, "bayside_shipyard", 1);
        pool("line_shaft", 1, 3, "port_authority", 2);
        pool("rudder_blade", 1, 3, "port_authority", 2);
        pool("hatch_cover", 3, 8, "port_authority", 2);
        pool("anchor_windlass", 1, 2, "port_authority", 2);
        pool("lifeboat_davit_set", 2, 4, "port_authority", 2);
        pool("marine_hvac_unit", 1, 3, "port_authority", 2);
        pool("controllable_pitch_propeller", 1, 3, "port_authority", 3);
        pool("steering_gear", 1, 2, "port_authority", 3);
        pool("tunnel_thruster", 1, 2, "port_authority", 3);
        pool("ship_deck_crane", 1, 2, "port_authority", 3);
        pool("ship_bridge_console", 1, 2, "port_authority", 3);
    }
}
