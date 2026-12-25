/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.chips;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.*;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.Smelters;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;
import java.util.function.Supplier;

public final class ChipJobs {
    private ChipJobs() {}

    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    /** Bought from Volt & Wire. */
    public static final Set<String> SUPPLIES = new LinkedHashSet<>();

    public record Family(String id, String name, int tier, int blanks, int resist, int gas, int target,
                         String lead, int leadN, String wire, int wireN, int chips, int[] secs) {}
    public static final List<Family> FAMILIES = List.of(
            new Family("logic", "Logic", 2, 1, 1, 1, 1, "lead_frame", 16, "gold_nugget", 4, 16, new int[]{30, 30, 30, 40, 30, 40}),
            new Family("power", "Power", 2, 1, 1, 2, 2, "lead_frame", 16, "gold_nugget", 2, 8, new int[]{30, 30, 45, 45, 30, 40}),
            new Family("memory", "Memory", 3, 3, 3, 3, 2, "package_substrate", 12, "solder_reel", 3, 12, new int[]{60, 60, 60, 60, 40, 60}),
            new Family("processor", "Processor", 3, 4, 4, 4, 3, "package_substrate", 4, "solder_reel", 1, 4, new int[]{90, 80, 80, 90, 50, 80}),
            new Family("ai", "AI", 4, 8, 8, 8, 6, "package_substrate", 8, "solder_reel", 1, 2, new int[]{150, 120, 120, 150, 80, 150}));

    public static String chipId(String family) { return family + "_chip"; }

    static Item lookup(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }

    static DeferredItem<Item> item(String id, String material) {
        DeferredItem<Item> it = Reg.item(id, p -> new FabItem(material, p), new Item.Properties(), Reg.Tab.PARTS);
        ITEMS.put(id, it);
        return it;
    }

    static void supply(String id, long price) {
        item(id, "Fab supply");
        SUPPLIES.add("indcomplex:" + id);
        Shops.price("indcomplex:" + id, price, Prices.BOUGHT);
    }

    static void items() {
        supply("photoresist", 40); supply("process_gas", 30); supply("uhp_water", 8);
        supply("fab_chemicals", 20); supply("mask_blank", 90); supply("solder_reel", 25);
        item("metallurgical_silicon", "Silicon");
        Shops.price("indcomplex:metallurgical_silicon", 40, "PART");
        item("quartz_crucible", "Fused quartz");
        item("sputter_target", "Copper and aluminum");
        item("lead_frame", "Copper");
        item("polysilicon_rod", "Silicon");
        item("silicon_ingot", "Silicon");
        item("sawn_wafer", "Silicon");
        item("silicon_wafer", "Silicon");
        for (Family f : FAMILIES) for (String s : new String[]{"_mask_set", "_patterned_wafer", "_device_wafer", "_wafer", "_die_tray"})
            item(f.id() + s, "Silicon");
    }

    static Job.Input in(String id, int n) { return new Job.Input(() -> Ingredient.of(lookup(id)), n); }
    private static Job.Input vanilla(Item it, int n) { return new Job.Input(() -> Ingredient.of(it), n); }
    private static Job.Input ingot(Metal m, int n) { return new Job.Input(() -> Ingredient.of(Materials.INGOT.get(m).get()), n); }
    /** Die trays and chips. Robots cannot plan the wafer inspection in between, so they do not take these orders. */
    public static boolean byHandOnly(Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).getPath();
        if (net.indcomplex.clients.avionics.Avionics.byHandOnly(id)) return true;
        return FAMILIES.stream().anyMatch(f -> id.equals(f.id() + "_die_tray") || id.equals(chipId(f.id())));
    }

    /** Only wafers that passed a CMM Quality Lab. */
    static Job.Input inspected(String id, int n) {
        return new Job.Input(() -> DataComponentIngredient.of(false, Machines.INSPECTED.get(), true, lookup(id)), n);
    }

    static void job(String id, MachineType.Kind kind, int tier, int out, int secs, Metal metal, boolean graded, Job.Input... ins) {
        Jobs.register(new Job(id, () -> lookup(id), out, kind, tier, List.of(ins), secs * 20, metal, graded));
        Sizing.job(id, PartSize.S);
    }

    static void jobs() {
        job("quartz_crucible", MachineType.Kind.HEAT, 1, 1, 30, null, false, vanilla(Items.QUARTZ, 8));
        job("sputter_target", MachineType.Kind.TURNING, 2, 2, 20, Metal.ALUMINUM, false, vanilla(Items.COPPER_INGOT, 4), ingot(Metal.ALUMINUM, 4));
        job("lead_frame", MachineType.Kind.BEND, 1, 16, 8, null, false, vanilla(Items.COPPER_INGOT, 2));

        job("polysilicon_rod", MachineType.Kind.CRYSTAL, 3, 1, 40, null, false, in("metallurgical_silicon", 3), in("process_gas", 2));
        job("silicon_ingot", MachineType.Kind.CRYSTAL, 3, 1, 60, null, false, in("polysilicon_rod", 2), in("quartz_crucible", 1), in("process_gas", 1));
        job("sawn_wafer", MachineType.Kind.WAFER, 3, 8, 30, null, false, in("silicon_ingot", 1), in("fab_chemicals", 1));
        job("silicon_wafer", MachineType.Kind.WAFER, 3, 8, 30, null, false, in("sawn_wafer", 8), in("fab_chemicals", 2), in("uhp_water", 2));

        for (Family f : FAMILIES) {
            String p = f.id();
            int[] s = f.secs();
            job(p + "_mask_set", MachineType.Kind.LITHO, f.tier(), 1, s[0], null, false, in("mask_blank", f.blanks()), in("fab_chemicals", 1));
            job(p + "_patterned_wafer", MachineType.Kind.LITHO, f.tier(), 4, s[1], null, false,
                    in(p + "_mask_set", 1), in("silicon_wafer", 4), in("photoresist", f.resist()));
            job(p + "_device_wafer", MachineType.Kind.THINFILM, f.tier(), 4, s[2], null, false,
                    in(p + "_patterned_wafer", 4), in("process_gas", f.gas()), in("fab_chemicals", f.resist()));
            job(p + "_wafer", MachineType.Kind.THINFILM, f.tier(), 4, s[3], null, true,   // graded: the CMM Quality Lab inspects it
                    in(p + "_device_wafer", 4), in("sputter_target", f.target()), in("fab_chemicals", f.target()));
            job(p + "_die_tray", MachineType.Kind.PACK, f.tier(), 4, s[4], null, false, inspected(p + "_wafer", 4), in("uhp_water", 2));
            job(chipId(p), MachineType.Kind.PACK, f.tier(), f.chips(), s[5], null, false,
                    in(p + "_die_tray", 1), in(f.lead(), f.leadN()), in("epoxy_resin", 1),
                    f.wire().equals("gold_nugget") ? vanilla(Items.GOLD_NUGGET, f.wireN()) : in(f.wire(), f.wireN()));
        }
        job("accelerator_card", MachineType.Kind.PACK, 4, 1, 60, null, false, in("ai_chip", 1), in("memory_chip", 1), in("package_substrate", 1));
    }

    static void job(String id, String product, MachineType.Kind kind, int tier, int out, int secs, boolean graded, Job.Input... ins) {
        Jobs.register(new Job(id, () -> lookup(product), out, kind, tier, List.of(ins), secs * 20, null, graded));
        Sizing.job(id, PartSize.S);
    }

    /** Metallurgical silicon out of the Electric Arc Furnace. */
    static void smelting() {
        Smelters.ALL.add(new SmeltRecipe("mg_silicon_arc", Smelters.Kind.ARC,
                List.of(new SmeltRecipe.In(() -> List.of(Items.QUARTZ), 4), new SmeltRecipe.In(() -> List.of(Items.COAL), 2)),
                () -> lookup("metallurgical_silicon"), 1, 400));
    }
}
