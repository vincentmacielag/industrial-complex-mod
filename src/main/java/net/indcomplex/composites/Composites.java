/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.composites;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.*;
import net.indcomplex.material.Metal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.indcomplex.machine.MachineType.Kind.CURING;
import static net.indcomplex.machine.MachineType.Kind.LAYUP;

/**
 * Composites module (late game): carbon fiber + resin -> prepreg -> uncured layups (Composite Layup Cell) -> cured parts (Autoclave).
 * Feeds the stealth jet, tank composite armor, composite rotor blades and high-value contracts.
 * Raw materials only come from the remote Aerolite Composites plant, in person, with limited daily stock.
 */
public final class Composites {
    private Composites() {}
    public static final String MODID = Reg.MODID;
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();

    // raw (sold only by Aerolite in person)
    public static final DeferredItem<Item> CARBON_FIBER_SPOOL = plain("carbon_fiber_spool", 900, Shops.MATERIAL);
    public static final DeferredItem<Item> EPOXY_RESIN = plain("epoxy_resin", 250, Shops.MATERIAL);
    public static final DeferredItem<Item> RAM_COATING = plain("ram_coating", 3000, Shops.MATERIAL);
    // intermediate + uncured layups
    public static final DeferredItem<Item> PREPREG_SHEET = plain("prepreg_sheet", 350, Shops.MATERIAL);
    public static final DeferredItem<Item> UNCURED_COMPOSITE_PANEL = plain("uncured_composite_panel", 1600, Shops.MATERIAL);
    public static final DeferredItem<Item> UNCURED_ARMOR_LAYUP = plain("uncured_armor_layup", 4200, Shops.MATERIAL);
    public static final DeferredItem<Item> UNCURED_STEALTH_SKIN = plain("uncured_stealth_skin", 8500, Shops.MATERIAL);
    public static final DeferredItem<Item> UNCURED_ROTOR_BLADE = plain("uncured_rotor_blade", 3500, Shops.MATERIAL);
    public static final DeferredItem<Item> UNCURED_INLET_DUCT = plain("uncured_inlet_duct", 6500, Shops.MATERIAL);
    // finished, graded A/B/C
    public static final DeferredItem<Item> COMPOSITE_PANEL = graded("composite_panel", 2500);
    public static final DeferredItem<Item> COMPOSITE_ARMOR_PLATE = graded("composite_armor_plate", 6000);
    public static final DeferredItem<Item> STEALTH_SKIN_PANEL = graded("stealth_skin_panel", 12000);
    public static final DeferredItem<Item> COMPOSITE_ROTOR_BLADE = graded("composite_rotor_blade", 5000);
    public static final DeferredItem<Item> STEALTH_INLET_DUCT = graded("stealth_inlet_duct", 9000);

    private static DeferredItem<Item> plain(String id, long price, String cat) {
        DeferredItem<Item> it = Reg.item(id, Reg.Tab.MATERIALS);
        ITEMS.put(id, it);
        Shops.price(Reg.MODID + ":" + id, price, cat);
        return it;
    }
    private static DeferredItem<Item> graded(String id, long price) {
        DeferredItem<Item> it = Reg.item(id, p -> new PartItem("Carbon composite", p), new Item.Properties(), Reg.Tab.PARTS);
        ITEMS.put(id, it);
        Parts.ALL.put(id, it);   // so Parts.get("composite_panel") works for other modules
        Shops.price(Reg.MODID + ":" + id, price, "PART");
        return it;
    }

    private static void job(String id, MachineType.Kind kind, int tier, int out, float seconds, boolean graded, Object... inputs) {
        Job.Input[] ins = new Job.Input[inputs.length / 2];
        for (int i = 0; i < inputs.length; i += 2) {
            @SuppressWarnings("unchecked") java.util.function.Supplier<net.minecraft.world.level.ItemLike> s = (java.util.function.Supplier<net.minecraft.world.level.ItemLike>) inputs[i];
            ins[i / 2] = Job.in(s, (Integer) inputs[i + 1]);
        }
        DeferredItem<Item> item = ITEMS.get(id);
        Jobs.register(new Job(id, item, out, kind, tier, List.of(ins), Math.round(seconds * 20), null, graded));
    }
    private static java.util.function.Supplier<net.minecraft.world.level.ItemLike> s(java.util.function.Supplier<? extends net.minecraft.world.level.ItemLike> x) { return x::get; }

    public static void init(IEventBus modBus) {
        // ---- Composite Layup Cell (tier 3): prepreg, coating, layups
        job("prepreg_sheet", LAYUP, 3, 4, 8, false, s(CARBON_FIBER_SPOOL), 1, s(EPOXY_RESIN), 1);
        job("ram_coating", LAYUP, 3, 1, 20, false,
                s(() -> net.indcomplex.material.Materials.INGOT.get(Metal.NICKEL).get()), 4, s(() -> Items.IRON_INGOT), 4, s(EPOXY_RESIN), 2);
        job("uncured_composite_panel", LAYUP, 3, 1, 18, false, s(PREPREG_SHEET), 4);
        job("uncured_rotor_blade", LAYUP, 3, 1, 30, false, s(PREPREG_SHEET), 8);
        job("uncured_armor_layup", LAYUP, 3, 1, 30, false, s(PREPREG_SHEET), 6, s(() -> net.indcomplex.material.Materials.PLATE.get(Metal.TITANIUM).get()), 2);
        job("uncured_stealth_skin", LAYUP, 3, 1, 36, false, s(PREPREG_SHEET), 6, s(RAM_COATING), 2);
        job("uncured_inlet_duct", LAYUP, 3, 1, 40, false, s(PREPREG_SHEET), 8, s(RAM_COATING), 1);
        // ---- Autoclave (tier 4): long cure cycles under heat and pressure (minutes of game time), graded
        job("composite_panel", CURING, 4, 1, 90, true, s(UNCURED_COMPOSITE_PANEL), 1);
        job("composite_rotor_blade", CURING, 4, 1, 150, true, s(UNCURED_ROTOR_BLADE), 1);
        job("composite_armor_plate", CURING, 4, 1, 150, true, s(UNCURED_ARMOR_LAYUP), 1);
        job("stealth_skin_panel", CURING, 4, 1, 180, true, s(UNCURED_STEALTH_SKIN), 1);
        job("stealth_inlet_duct", CURING, 4, 1, 200, true, s(UNCURED_INLET_DUCT), 1);

        CompShop.init();
        CompWorld.init(modBus);
        CompCommands.init();
    }
}
