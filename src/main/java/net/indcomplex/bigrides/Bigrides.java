/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.PartItem;
import net.indcomplex.machine.Parts;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;

public final class Bigrides {
    private Bigrides() {}

    /** the online dealer that sells the parts and the finished machines ready-made */
    public static final String DEALER = "roadline_motors";
    public static final double DEALER_MARKUP = 1.25;
    public static final String BUYER = "port_authority";

    public static final DeferredItem<Item> LOCOMOTIVE = Reg.item("locomotive", LocoItem::new, Reg.Tab.MACHINES);
    public static final List<String> SUB_PARTS = List.of("pressure_dome", "thruster_pod", "manipulator_arm", "life_support_pack");
    public static final List<String> LOCO_PARTS = List.of("rail_bogie", "traction_motor", "prime_mover", "loco_cab");
    static final List<String> SOLD = new ArrayList<>(LOCO_PARTS);
    /** and what Port Authority buys, with its factor */
    static final java.util.Map<String, Double> BOUGHT = new java.util.LinkedHashMap<>();
    static {
        SOLD.add("locomotive");
        for (String p : LOCO_PARTS) BOUGHT.put(p, 1.0);
        BOUGHT.put("locomotive", 0.85);
        SOLD.addAll(SUB_PARTS);
        SOLD.add("salvage_submarine");
        for (String s : SUB_PARTS) BOUGHT.put(s, 1.0);
        BOUGHT.put("salvage_submarine", 0.85);
        BOUGHT.put("salvage_crate", 1.0);
        BOUGHT.put("brass_sextant", 1.0);
    }

    public static boolean on() { return Lanes.on("bigrides"); }
    static final String OFF = "This is switched off on this server right now.";

    public static void init(IEventBus modBus) {
        for (String id : LOCO_PARTS) part(id);
        job("rail_bogie", 2, 60, PartSize.L, mod("welded_frame", 2), mod("flywheel", 4), mod("shaft", 4), mod("steel_plate", 8),
                mod("spring_kit", 4), mod("brake_rotor", 4));
        job("traction_motor", 2, 45, PartSize.M, mod("brushless_motor_set", 3), mod("gear", 4), mod("motor_casing", 1));
        job("loco_cab", 1, 45, PartSize.L, mod("body_panel", 8), in(() -> Items.GLASS, 6), mod("racing_seat", 1), mod("circuit_board", 3),
                mod("wiring_harness", 2));
        job("prime_mover", 2, 60, PartSize.L, mod("vehicle_engine", 4), mod("flywheel", 1), mod("brushless_motor_set", 2));
        job("locomotive", 2, 120, PartSize.L, mod("welded_hull_section", 8), mod("frame_rail", 20), mod("body_panel", 40),
                mod("rail_bogie", 2), mod("traction_motor", 4), mod("prime_mover", 1), mod("loco_cab", 1), mod("wiring_harness", 10),
                mod("circuit_board", 12));
        for (String id : SUB_PARTS) part(id);
        job("pressure_dome", 1, 30, PartSize.M, in(() -> Items.GLASS, 8), mod("bracket", 4));
        job("thruster_pod", 1, 30, PartSize.M, mod("brushless_motor_set", 1), mod("propeller", 1));
        job("manipulator_arm", 1, 40, PartSize.M, mod("hydraulic_tube", 2), mod("hydraulic_ram_rod", 2), mod("bracket", 4), mod("wiring_harness", 1));
        job("life_support_pack", 1, 30, PartSize.M, mod("hydraulic_tube", 2), mod("battery_pack", 1), mod("circuit_board", 2));
        job("salvage_submarine", 2, 90, PartSize.L, mod("welded_hull_section", 6), mod("pressure_dome", 1), mod("thruster_pod", 4),
                mod("manipulator_arm", 1), mod("life_support_pack", 2), mod("battery_pack", 8), mod("circuit_board", 10),
                mod("wiring_harness", 6), mod("racing_seat", 2));
        BigridesSea.init();
        net.indcomplex.economy.Contracts.addPool("locomotive", 1, 1, BUYER, 3, -1);
        net.indcomplex.economy.Contracts.addPool("salvage_submarine", 1, 1, BUYER, 3, -1);
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(Bigrides::market));
        Checks.add("bigrides", BigridesCheck::run);
    }

    private static void part(String id) {
        DeferredItem<Item> item = Reg.item(id, p -> new PartItem("Steel", p), new Item.Properties(), Reg.Tab.PARTS);
        Parts.ALL.put(id, item);
    }

    private static void job(String id, int tier, int seconds, PartSize size, Job.Input... ins) {
        Jobs.register(new Job(id, () -> item(id), 1, MachineType.Kind.ASSEMBLY, tier, List.of(ins), seconds * 20, null, false));
        Sizing.job(id, size);
    }
    private static Job.Input in(java.util.function.Supplier<Item> item, int count) { return Job.in(item, count); }
    private static Job.Input mod(String id, int count) { return new Job.Input(() -> Ingredient.of(item(id)), count); }

    public static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }

    private static void market() {
        Shops.Factor sell = (id, day) -> on() && id.startsWith("indcomplex:") && SOLD.contains(id.substring(11)) ? DEALER_MARKUP : 0;
        Shops.SELLERS.merge(DEALER, sell, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
        Shops.Factor buy = (id, day) -> on() && id.startsWith("indcomplex:") ? BOUGHT.getOrDefault(id.substring(11), 0.0) : 0;
        Shops.BUYERS.merge(BUYER, buy, (a, b) -> (id, day) -> Math.max(a.of(id, day), b.of(id, day)));
    }
}
