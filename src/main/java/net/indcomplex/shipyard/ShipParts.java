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
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;
import java.util.function.Supplier;

/** The big ship sections a drydock project asks for, and the machine jobs that make them. */
final class ShipParts {
    private ShipParts() {}
    static final DeferredItem<Item> KEEL = Reg.item("keel_section", Reg.Tab.PARTS);
    static final DeferredItem<Item> HULL = Reg.item("hull_module", Reg.Tab.PARTS);
    static final DeferredItem<Item> SHAFT = Reg.item("propeller_shaft", Reg.Tab.PARTS);
    static final DeferredItem<Item> SUPER = Reg.item("superstructure_module", Reg.Tab.PARTS);
    static final DeferredItem<Item> OUTFIT = Reg.item("outfitting_kit", Reg.Tab.PARTS);

    static Supplier<Item> named(String id) { return () -> BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:" + id)); }
    static Item item(String full) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(full)); }

    static void init() {
        Supplier<Item> steelPlate = () -> Materials.PLATE.get(Metal.STEEL).get();
        Jobs.register(new Job("keel_section", KEEL, 1, MachineType.Kind.WELD, 1, List.of(
                Job.in(steelPlate, 10), Job.in(named("welded_frame"), 1)), 40 * 20, null, false));
        Jobs.register(new Job("hull_module", HULL, 1, MachineType.Kind.WELD, 2, List.of(
                Job.in(named("welded_hull_section"), 3), Job.in(named("hull_plate"), 4)), 60 * 20, null, false));
        Jobs.register(new Job("propeller_shaft", SHAFT, 1, MachineType.Kind.ASSEMBLY, 1, List.of(
                Job.in(named("hardened_shaft"), 1), Job.in(named("propeller"), 1), Job.in(named("bearing_ring"), 2)), 40 * 20, null, false));
        Jobs.register(new Job("superstructure_module", SUPER, 1, MachineType.Kind.ASSEMBLY, 1, List.of(
                Job.in(named("welded_frame"), 2), Job.in(named("steel_cut_panel"), 4), Job.in(named("circuit_board"), 1)), 60 * 20, null, false));
        Jobs.register(new Job("outfitting_kit", OUTFIT, 1, MachineType.Kind.ASSEMBLY, 1, List.of(
                Job.in(named("wiring_harness"), 2), Job.in(named("circuit_board"), 2), Job.in(named("hydraulic_line_set"), 1), Job.in(named("plastic_panel_set"), 1)), 60 * 20, null, false));
        java.util.Set<String> mine = java.util.Set.of("indcomplex:keel_section", "indcomplex:hull_module", "indcomplex:propeller_shaft", "indcomplex:superstructure_module", "indcomplex:outfitting_kit");
        net.indcomplex.core.Shops.Factor f = (item, day) -> mine.contains(item) ? 0.5 : 0;
        net.indcomplex.core.Shops.BUYERS.merge("port_authority", f, (a, b) -> (item, day) -> Math.max(a.of(item, day), b.of(item, day)));
    }
}
