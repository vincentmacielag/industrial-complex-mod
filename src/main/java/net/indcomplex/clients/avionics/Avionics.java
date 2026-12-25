/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.clients.avionics;

import net.indcomplex.aero.AeroPartItem;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.FabMade;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

public final class Avionics {
    private Avionics() {}

    /** Chips: marked "fab made" like the other chips (FabMade). */
    public static final List<String> CHIPS = List.of("rad_processor_chip", "rad_memory_chip", "signal_chip",
            "hightemp_power_chip", "inertial_sensor_chip", "crypto_chip");
    public static final List<String> WAFERS = List.of("rad_processor_wafer", "rad_memory_wafer", "signal_wafer",
            "hightemp_wafer", "inertial_wafer", "crypto_wafer");
    public static final List<String> BOXES = List.of("flight_computer", "engine_control_unit", "inertial_nav_unit",
            "star_tracker", "satcom_unit", "encrypted_radio");
    /** Every item of this package, in registration (and pricing) order. */
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();

    public static boolean on() { return Lanes.on("clients"); }

    public static boolean held(String job) { return ITEMS.containsKey(job) && !on(); }

    /** Robots cannot plan the wafer inspection, as with the other chips. */
    public static boolean byHandOnly(String path) { return CHIPS.contains(path); }

    private static Item lookup(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.indexOf(':') < 0 ? "indcomplex:" + id : id));
    }
    private static Job.Input in(String id, int n) { return new Job.Input(() -> Ingredient.of(lookup(id)), n); }
    /** Only wafers that passed a CMM Quality Lab. */
    private static Job.Input part(String id, int n) {
        return new Job.Input(() -> DataComponentIngredient.of(false, Machines.INSPECTED.get(), true, lookup(id)), n);
    }
    private static void job(String id, MachineType.Kind kind, int tier, int out, int secs, boolean graded, Job.Input... ins) {
        Jobs.register(new Job(id, () -> lookup(id), out, kind, tier, List.of(ins), secs * 20, null, graded));
        Sizing.job(id, PartSize.S);
    }

    /** Called at the end of Modules.init: the parts these jobs use are registered and priced before them. */
    public static void init(IEventBus modBus) {
        for (List<String> group : List.of(WAFERS, CHIPS, BOXES))
            for (String id : group) {
                String material = group == BOXES ? "Electronics" : "Silicon";
                ITEMS.put(id, Reg.item(id, p -> new AeroPartItem(material, p), new Item.Properties(), Reg.Tab.PARTS));
            }

        MachineType.Kind FILM = MachineType.Kind.THINFILM, PACK = MachineType.Kind.PACK, EL = MachineType.Kind.ELECTRONICS;

        // wafer: a device wafer of an existing family gets its own layers, then has to pass inspection
        job("rad_processor_wafer", FILM, 4, 4, 240, true, in("processor_device_wafer", 4), in("process_gas", 8),
                in("fab_chemicals", 6), in("sputter_target", 4));
        job("rad_memory_wafer", FILM, 4, 4, 180, true, in("memory_device_wafer", 4), in("process_gas", 6),
                in("fab_chemicals", 4), in("sputter_target", 3));
        job("signal_wafer", FILM, 4, 4, 180, true, in("processor_device_wafer", 4), in("process_gas", 4),
                in("fab_chemicals", 4), in("sputter_target", 4));
        job("hightemp_wafer", FILM, 4, 4, 150, true, in("power_device_wafer", 4), in("process_gas", 6),
                in("fab_chemicals", 4), in("sputter_target", 4));
        job("inertial_wafer", FILM, 4, 4, 180, true, in("logic_device_wafer", 4), in("process_gas", 6),
                in("fab_chemicals", 6), in("sputter_target", 2));
        job("crypto_wafer", FILM, 4, 4, 180, true, in("logic_device_wafer", 4), in("process_gas", 4),
                in("fab_chemicals", 6), in("sputter_target", 4));

        // packaging; part() = a wafer that passed a CMM Quality Lab
        job("rad_processor_chip", PACK, 4, 4, 120, false, part("rad_processor_wafer", 4), in("uhp_water", 2),
                in("package_substrate", 8), in("epoxy_resin", 1), in("solder_reel", 2), in("minecraft:gold_nugget", 4));
        job("rad_memory_chip", PACK, 4, 8, 90, false, part("rad_memory_wafer", 4), in("uhp_water", 2),
                in("package_substrate", 8), in("epoxy_resin", 1), in("solder_reel", 2), in("minecraft:gold_nugget", 4));
        job("signal_chip", PACK, 4, 8, 90, false, part("signal_wafer", 4), in("uhp_water", 2),
                in("package_substrate", 8), in("epoxy_resin", 1), in("solder_reel", 2));
        job("hightemp_power_chip", PACK, 4, 8, 60, false, part("hightemp_wafer", 4), in("uhp_water", 2),
                in("package_substrate", 4), in("epoxy_resin", 1), in("minecraft:gold_nugget", 8));
        job("inertial_sensor_chip", PACK, 4, 8, 90, false, part("inertial_wafer", 4), in("uhp_water", 2),
                in("package_substrate", 8), in("epoxy_resin", 1), in("minecraft:gold_nugget", 8));
        job("crypto_chip", PACK, 4, 6, 90, false, part("crypto_wafer", 4), in("uhp_water", 2),
                in("package_substrate", 6), in("epoxy_resin", 1), in("solder_reel", 2), in("minecraft:gold_nugget", 4));

        // finished units
        job("flight_computer", EL, 3, 1, 240, true, in("rad_processor_chip", 2), in("rad_memory_chip", 4), in("circuit_board", 6),
                in("capacitor_set", 2), in("electronics_enclosure", 1), in("connector_set", 4));
        job("engine_control_unit", EL, 3, 1, 120, true, in("hightemp_power_chip", 4), in("processor_chip", 1), in("circuit_board", 2),
                in("wiring_harness", 2), in("connector_set", 2), in("electronics_enclosure", 1));
        job("inertial_nav_unit", EL, 3, 1, 240, true, in("inertial_sensor_chip", 6), in("signal_chip", 2), in("circuit_board", 4),
                in("connector_set", 2), in("electronics_enclosure", 1));
        job("star_tracker", EL, 3, 1, 210, true, in("camera_module", 1), in("signal_chip", 1), in("rad_processor_chip", 1), in("rad_memory_chip", 2),
                in("circuit_board", 2), in("electronics_enclosure", 1));
        job("satcom_unit", EL, 3, 1, 300, true, in("signal_chip", 4), in("crypto_chip", 1), in("power_chip", 4), in("circuit_board", 6),
                in("capacitor_set", 4), in("heat_sink", 2), in("electronics_enclosure", 1));
        job("encrypted_radio", EL, 3, 1, 150, true, in("crypto_chip", 2), in("signal_chip", 1), in("circuit_board", 3), in("battery_pack", 2),
                in("connector_set", 2), in("electronics_enclosure", 1));

        // so they can be sold before any order of the new customers is around
        Set<String> sold = new HashSet<>();
        for (List<String> group : List.of(CHIPS, BOXES)) for (String p : group) sold.add("indcomplex:" + p);
        Shops.BUYERS.merge("atlas_aerospace", (id, d) -> sold.contains(id) ? 0.85 : 0, (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));

        Checks.add("avionics", Avionics::check);
    }

    /** /indc check avionics: every job's parts exist and are priced, a machine runs it, goods are sold by no shop and have a buyer. */
    private static void check(Checks.Report r) {
        for (String path : ITEMS.keySet()) {
            String id = "indcomplex:" + path;
            Job j = Jobs.get(path);
            if (!r.check("job exists: " + path, j != null)) continue;
            for (Job.Input in : j.inputs()) {
                ItemStack[] alt = in.ingredient().getItems();
                r.check("part exists and is priced for " + path, alt.length > 0 && !alt[0].is(Items.BARRIER)
                        && Prices.priced(BuiltInRegistries.ITEM.getKey(alt[0].getItem()).toString()), in.ingredient());
            }
            r.check("priced: " + path, Prices.priced(id), Prices.base(id));
            r.check("a machine can run it: " + path, Arrays.stream(MachineType.values()).anyMatch(m -> m.canRun(j) && Sizing.fits(m, j)));
            r.check("no shop sells it: " + path, OrderPay.soldBy(id).isEmpty(), OrderPay.soldBy(id));
            r.check("no equipment bonus: " + path, OrderPay.orderBonus(id) == 0, OrderPay.orderBonus(id));
        }
        for (AvionicsGoods.Good g : AvionicsGoods.ALL) {
            r.check("a buyer pays for it: " + g.id(), !Prices.bids("indcomplex:" + g.id(), 0, ItemStack.EMPTY, "").isEmpty());
            r.check("sells for more than its parts: " + g.id(), g.listPrice() > g.materialCost(), g.listPrice() + " / " + g.materialCost());
        }
        for (String c : CHIPS) r.check("marked as fab made: " + c, FabMade.item(c));
        r.done();
    }
}
