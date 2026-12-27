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
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/** The big ship sections a drydock project asks for, plus nuclear submarine components and the machine jobs that make them. */
public final class ShipParts {
    private ShipParts() {}
    static final DeferredItem<Item> KEEL = Reg.item("keel_section", Reg.Tab.PARTS);
    static final DeferredItem<Item> HULL = Reg.item("hull_module", Reg.Tab.PARTS);
    static final DeferredItem<Item> SHAFT = Reg.item("propeller_shaft", Reg.Tab.PARTS);
    static final DeferredItem<Item> SUPER = Reg.item("superstructure_module", Reg.Tab.PARTS);
    static final DeferredItem<Item> OUTFIT = Reg.item("outfitting_kit", Reg.Tab.PARTS);

    // 043 nuclear_sub: specialized high-tier nuclear submarine supply chain parts
    public static final DeferredItem<Item> MARINE_REACTOR_CORE = Reg.item("marine_reactor_core", Reg.Tab.PARTS);
    public static final DeferredItem<Item> PRESSURE_HULL_RING = Reg.item("pressure_hull_ring", Reg.Tab.PARTS);
    public static final DeferredItem<Item> ANECHOIC_CLADDING = Reg.item("anechoic_cladding", Reg.Tab.PARTS);
    public static final DeferredItem<Item> PUMPJET_PROPULSOR = Reg.item("pumpjet_propulsor", Reg.Tab.PARTS);
    public static final DeferredItem<Item> SONAR_SPHERE_ARRAY = Reg.item("sonar_sphere_array", Reg.Tab.PARTS);
    public static final DeferredItem<Item> SLBM_LAUNCH_TUBE = Reg.item("slbm_launch_tube", Reg.Tab.PARTS);

    public static final Set<String> NUCLEAR_PARTS = Set.of(
            "indcomplex:marine_reactor_core", "indcomplex:pressure_hull_ring", "indcomplex:anechoic_cladding",
            "indcomplex:pumpjet_propulsor", "indcomplex:sonar_sphere_array", "indcomplex:slbm_launch_tube");
    public static boolean isNuclearPart(String id) { return id != null && NUCLEAR_PARTS.contains(id); }

    static Supplier<Item> named(String id) { return () -> BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:" + id)); }
    static Item item(String full) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(full)); }

    static void init() {
        Supplier<Item> steelPlate = () -> Materials.PLATE.get(Metal.STEEL).get();
        Supplier<Item> titaniumPlate = () -> Materials.PLATE.get(Metal.TITANIUM).get();
        Supplier<Item> inconelPlate = () -> Materials.PLATE.get(Metal.INCONEL).get();
        Jobs.register(new Job("keel_section", KEEL, 1, MachineType.Kind.WELD, 1, List.of(
                Job.in(steelPlate, 10), Job.in(named("welded_frame"), 1)), 40 * 20, null, false));
        Jobs.register(new Job("hull_module", HULL, 1, MachineType.Kind.WELD, 2, List.of(
                Job.in(named("welded_hull_section"), 3), Job.in(named("hull_plate"), 4)), 60 * 20, null, false));
        Jobs.register(new Job("propeller_shaft", SHAFT, 1, MachineType.Kind.MARINE, 1, List.of(
                Job.in(named("hardened_shaft"), 1), Job.in(named("propeller"), 1), Job.in(named("bearing_ring"), 2)), 40 * 20, null, false));
        Jobs.register(new Job("superstructure_module", SUPER, 1, MachineType.Kind.MARINE, 1, List.of(
                Job.in(named("welded_frame"), 2), Job.in(named("steel_cut_panel"), 4), Job.in(named("circuit_board"), 1)), 60 * 20, null, false));
        Jobs.register(new Job("outfitting_kit", OUTFIT, 1, MachineType.Kind.MARINE, 1, List.of(
                Job.in(named("wiring_harness"), 2), Job.in(named("circuit_board"), 2), Job.in(named("hydraulic_line_set"), 1), Job.in(named("plastic_panel_set"), 1)), 60 * 20, null, false));

        // 043 nuclear_sub: hand-set list prices (protected in ProductLine.KEEP_LIST_PRICE) + tier-4 dedicated machine jobs
        Shops.price("indcomplex:marine_reactor_core", 1_450_000L, "PART");
        Shops.price("indcomplex:pressure_hull_ring", 420_000L, "PART");
        Shops.price("indcomplex:anechoic_cladding", 260_000L, "PART");
        Shops.price("indcomplex:pumpjet_propulsor", 580_000L, "PART");
        Shops.price("indcomplex:sonar_sphere_array", 490_000L, "PART");
        Shops.price("indcomplex:slbm_launch_tube", 380_000L, "PART");

        Jobs.register(new Job("marine_reactor_core", MARINE_REACTOR_CORE, 1, MachineType.Kind.MARINE_REACTOR, 4, List.of(
                Job.in(named("naval_gas_turbine"), 1), Job.in(named("combat_computer"), 1), Job.in(named("pressure_vessel"), 4),
                Job.in(titaniumPlate, 32), Job.in(inconelPlate, 24), Job.in(named("cooling_fin_stack"), 16),
                Job.in(named("cooling_pump_m"), 4), Job.in(named("control_valve_m"), 8), Job.in(named("switchgear_m"), 4),
                Job.in(named("ai_chip"), 8), Job.in(named("circuit_board"), 32), Job.in(named("wiring_harness"), 24)), 480 * 20, null, false));
        Sizing.job("marine_reactor_core", PartSize.XL);

        Jobs.register(new Job("pressure_hull_ring", PRESSURE_HULL_RING, 1, MachineType.Kind.ANECHOIC_HULL, 4, List.of(
                Job.in(named("naval_hull_block"), 2), Job.in(named("welded_hull_section"), 16), Job.in(named("hull_plate"), 48),
                Job.in(titaniumPlate, 24), Job.in(steelPlate, 48), Job.in(named("welded_frame"), 16), Job.in(named("watertight_door"), 2)),
                240 * 20, Metal.STEEL, false));
        Sizing.job("pressure_hull_ring", PartSize.XL);

        Jobs.register(new Job("anechoic_cladding", ANECHOIC_CLADDING, 1, MachineType.Kind.ANECHOIC_HULL, 4, List.of(
                Job.in(named("naval_armor_panel"), 8), Job.in(named("composite_armor_plate"), 4), Job.in(named("carbon_fiber_spool"), 16),
                Job.in(named("epoxy_resin"), 24), Job.in(named("plastic_panel_set"), 16), Job.in(named("hull_plate"), 24)),
                180 * 20, null, false));
        Sizing.job("anechoic_cladding", PartSize.XL);

        Jobs.register(new Job("pumpjet_propulsor", PUMPJET_PROPULSOR, 1, MachineType.Kind.PROPULSOR, 4, List.of(
                Job.in(named("naval_hull_block"), 2), Job.in(named("turbine_main_shaft"), 4), Job.in(named("blisk_rotor"), 8),
                Job.in(named("impeller"), 8), Job.in(titaniumPlate, 24), Job.in(named("bearing_ring"), 16),
                Job.in(named("transmission_gearset"), 8), Job.in(named("propeller"), 8)), 300 * 20, Metal.TITANIUM, false));
        Sizing.job("pumpjet_propulsor", PartSize.XL);

        Jobs.register(new Job("sonar_sphere_array", SONAR_SPHERE_ARRAY, 1, MachineType.Kind.PROPULSOR, 4, List.of(
                Job.in(named("naval_radar_face"), 1), Job.in(named("sensor_suite"), 16), Job.in(named("radar_processor"), 16),
                Job.in(named("ai_chip"), 4), Job.in(named("processor_chip"), 24), Job.in(titaniumPlate, 16),
                Job.in(named("datalink_radio"), 8), Job.in(named("circuit_board"), 32)),
                280 * 20, null, false));
        Sizing.job("sonar_sphere_array", PartSize.XL);

        Jobs.register(new Job("slbm_launch_tube", SLBM_LAUNCH_TUBE, 1, MachineType.Kind.PROPULSOR, 4, List.of(
                Job.in(named("naval_vls_module"), 1), Job.in(named("naval_hull_block"), 1), Job.in(named("launch_canister"), 16),
                Job.in(named("pressure_vessel"), 4), Job.in(named("hull_plate"), 32), Job.in(titaniumPlate, 16),
                Job.in(named("hydraulic_ram_rod"), 16), Job.in(named("servo_pack"), 16)),
                260 * 20, Metal.STEEL, false));
        Sizing.job("slbm_launch_tube", PartSize.XL);

        Set<String> mine = Set.of("indcomplex:keel_section", "indcomplex:hull_module", "indcomplex:propeller_shaft", "indcomplex:superstructure_module", "indcomplex:outfitting_kit");
        Shops.Factor f = (item, day) -> mine.contains(item) ? 0.5 : 0;
        Shops.BUYERS.merge("port_authority", f, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));

        Shops.Factor nf = (item, day) -> NUCLEAR_PARTS.contains(item) ? 0.45 : 0;
        Shops.BUYERS.merge("port_authority", nf, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));
        Shops.BUYERS.merge("ironvale_defense", nf, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));
    }
}
