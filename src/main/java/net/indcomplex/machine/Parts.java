/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.indcomplex.core.Reg;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static net.indcomplex.machine.MachineType.Kind.*;

/** Machined parts, bought components, and the jobs that make them. */
public final class Parts {
    private Parts() {}
    public static final Map<String, DeferredItem<Item>> ALL = new LinkedHashMap<>();

    // bought components (sold by suppliers, not machined)
    public static final DeferredItem<Item> CIRCUIT_BOARD = bought("circuit_board");
    public static final DeferredItem<Item> WIRING_HARNESS = bought("wiring_harness");
    public static final DeferredItem<Item> BATTERY_PACK = bought("battery_pack");
    public static final DeferredItem<Item> SOLAR_CELL = bought("solar_cell");
    public static final DeferredItem<Item> SPRING_KIT = bought("spring_kit");
    public static final DeferredItem<Item> PROPELLANT_CHARGE = bought("propellant_charge");
    public static final DeferredItem<Item> EXPLOSIVE_CHARGE = bought("explosive_charge");

    static {
        for (String id : new String[]{"logic_chip", "memory_chip", "power_chip", "package_substrate", "display_panel", "control_deck", "monitor", "keyboard", "mouse"}) bought(id);
        // no creative tab: these three only have a use once the chip fab is in
        for (String id : new String[]{"processor_chip", "ai_chip", "accelerator_card"}) ALL.put(id, Reg.ITEMS.registerSimpleItem(id));
    }

    private static DeferredItem<Item> bought(String id) {
        DeferredItem<Item> it = Reg.item(id, Reg.Tab.PARTS);
        ALL.put(id, it);
        return it;
    }

    private static DeferredItem<Item> part(String id, String material) {
        DeferredItem<Item> it = Reg.item(id, p -> new PartItem(material, p), new Item.Properties(), Reg.Tab.PARTS);
        ALL.put(id, it);
        return it;
    }

    public static DeferredItem<Item> get(String id) { return ALL.get(id); }


    /** id, material, kind, minTier, inputs, out count, seconds, metal */
    private static void job(String id, String material, MachineType.Kind kind, int tier, int out, float seconds, Metal metal,
                            Object... inputs) {
        DeferredItem<Item> item = part(id, material);
        Job.Input[] ins = new Job.Input[inputs.length / 2];
        for (int i = 0; i < inputs.length; i += 2) {
            @SuppressWarnings("unchecked") Supplier<Ingredient> sup = (Supplier<Ingredient>) inputs[i];
            ins[i / 2] = new Job.Input(sup, (Integer) inputs[i + 1]);
        }
        Jobs.register(new Job(id, item, out, kind, tier, List.of(ins), Math.round(seconds * 20), metal, true));
    }


    public static void init() {
        Metal ST = Metal.STEEL, AL = Metal.ALUMINUM, TI = Metal.TITANIUM, IN = Metal.INCONEL;
        // ---- lathe ----
        job("shaft", "Steel", TURNING, 1, 1, 6, ST, Ingr.ingot(ST), 1);
        job("bushing", "Steel", TURNING, 1, 2, 5, ST, Ingr.ingot(ST), 1);
        job("pistol_barrel", "Steel", TURNING, 1, 1, 8, ST, Ingr.ingot(ST), 1);
        job("rifle_barrel", "Steel", TURNING, 1, 1, 12, ST, Ingr.ingot(ST), 2);
        job("cartridge_case", "Copper", TURNING, 1, 8, 6, null, Ingr.item(() -> Items.COPPER_INGOT), 1);
        job("motor_casing", "Steel", TURNING, 1, 1, 12, ST, Ingr.plate(ST), 2);
        job("nose_cone", "Aluminum", TURNING, 1, 1, 10, AL, Ingr.ingot(AL), 2);
        job("nozzle", "Inconel", TURNING, 2, 1, 20, IN, Ingr.ingot(IN), 3);
        job("combustion_chamber", "Inconel", TURNING, 2, 1, 24, IN, Ingr.ingot(IN), 4);
        job("turbine_disk", "Inconel", TURNING, 2, 1, 18, IN, Ingr.ingot(IN), 2);
        // ---- mill ----
        job("receiver", "Aluminum", MILLING, 1, 1, 12, AL, Ingr.ingot(AL), 2);
        job("pistol_slide", "Steel", MILLING, 1, 1, 10, ST, Ingr.ingot(ST), 1);
        job("trigger_group", "Steel", MILLING, 1, 1, 8, ST, Ingr.ingot(ST), 1, Ingr.item(() -> SPRING_KIT.get()), 1);
        job("bracket", "Aluminum", MILLING, 1, 2, 6, AL, Ingr.ingot(AL), 1);
        job("gear", "Steel", MILLING, 1, 1, 8, ST, Ingr.ingot(ST), 1);
        job("propeller", "Bronze", MILLING, 1, 1, 14, null, Ingr.item(() -> Items.COPPER_INGOT), 4);
        job("guidance_housing", "Aluminum", MILLING, 2, 1, 14, AL, Ingr.ingot(AL), 2);
        job("manifold", "Aluminum", MILLING, 2, 1, 14, AL, Ingr.ingot(AL), 2);
        job("gimbal_mount", "Titanium", MILLING, 2, 1, 18, TI, Ingr.ingot(TI), 2);
        job("injector_plate", "Inconel", MILLING, 3, 1, 24, IN, Ingr.ingot(IN), 2);
        job("turbopump_housing", "Titanium", MILLING, 3, 1, 28, TI, Ingr.ingot(TI), 3);
        job("impeller", "Titanium", MILLING, 3, 1, 26, TI, Ingr.ingot(TI), 2);
        // ---- laser ----
        job("fin_set", "Aluminum", LASER, 1, 1, 6, AL, Ingr.plate(AL), 2);
        job("body_panel", "Aluminum", LASER, 1, 2, 6, AL, Ingr.plate(AL), 2);
        job("frame_rail", "Steel", LASER, 1, 2, 6, ST, Ingr.plate(ST), 2);
        job("heat_shield_panel", "Titanium", LASER, 1, 2, 10, TI, Ingr.plate(TI), 2);
        job("solar_panel_frame", "Aluminum", LASER, 1, 1, 6, AL, Ingr.plate(AL), 2);
        job("hull_plate", "Steel", LASER, 1, 2, 8, ST, Ingr.plate(ST), 3);
    }

    /** Lazy ingredient suppliers (items aren't registered when jobs are declared). */
    public static final class Ingr {
        public static Supplier<Ingredient> ingot(Metal m) { return () -> Ingredient.of(Materials.INGOT.get(m).get()); }
        public static Supplier<Ingredient> plate(Metal m) { return () -> Ingredient.of(Materials.PLATE.get(m).get()); }
        public static Supplier<Ingredient> item(Supplier<? extends ItemLike> s) { return () -> Ingredient.of(s.get()); }
    }
}
