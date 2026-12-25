/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.printing;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;
import java.util.function.Supplier;

import static net.indcomplex.machine.MachineType.Kind.*;

/**
 * 3D printing: the cheap way into defense work. Feedstock (Layerline Supply) -> printed parts (Kind.PRINT jobs in any printer,
 * big or metal ones for tier 2/3) -> finished drones and robots (assembly bay jobs) sold to nations and defense companies.
 */
public final class Printing {
    private Printing() {}

    public static final DeferredHolder<SoundEvent, SoundEvent> PRINTER_LOOP = Reg.sound("printer_loop");
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    private static final Set<String> BOUGHT_IDS = new LinkedHashSet<>();
    private static final Set<String> FEED_IDS = new LinkedHashSet<>();
    private static final Map<String, Long> STOCK_PRICE = new LinkedHashMap<>();

    // ---- feedstock (sold by Layerline Supply)
    public static final DeferredItem<Item> PLA = stock("pla_spool", 25), PETG = stock("petg_spool", 35), CF_NYLON = stock("carbon_nylon_spool", 90),
            AL_POWDER = stock("aluminum_powder", 400), TI_POWDER = stock("titanium_powder", 1200), IN_POWDER = stock("inconel_powder", 1800);
    // ---- bought drone/robot components (also Layerline)
    public static final DeferredItem<Item> MOTOR_SET = comp("brushless_motor_set", 350), CAMERA = comp("camera_module", 450),
            FLIGHT_CTRL = comp("flight_controller", 400), SERVO_PACK = comp("servo_pack", 900), TRACK_KIT = comp("track_drive_kit", 700),
            SENSOR_SUITE = comp("sensor_suite", 3500), DATALINK = comp("datalink_radio", 2000);

    // ---- printed parts. tier 1: any printer | 2: large-format or metal | 3: metal only
    public static final DeferredItem<Item> DRONE_FRAME = part("drone_frame", "PLA"), PROPELLER_SET = part("propeller_set", "PLA"),
            ROBOT_SHELL = part("robot_shell", "PETG"), GIMBAL_HOUSING = part("gimbal_housing", "PETG"),
            DESK_DRAGON = part("desk_dragon", "PLA"), ROCKET_MODEL = part("rocket_model", "PLA"), GEAR_FIDGET = part("gear_fidget", "PLA"),
            MINI_TANK = part("mini_tank", "PETG"),
            UAV_AIRFRAME = part("uav_airframe", "Carbon-fiber nylon"), ROBOT_CHASSIS = part("robot_chassis", "Carbon-fiber nylon"),
            SENTRY_HOUSING = part("sentry_turret_housing", "Carbon-fiber nylon"),
            INJECTOR = part("inconel_injector", "Inconel (printed)"), IMPELLER = part("inconel_turbopump_impeller", "Inconel (printed)"),
            LATTICE_BRACKET = part("titanium_lattice_bracket", "Titanium (printed)");
    // ---- finished products
    public static final DeferredItem<Item> QUADCOPTER = product("recon_quadcopter"), FPV_DRONE = product("fpv_strike_drone"),
            RECON_UAV = product("recon_uav"), EOD_ROBOT = product("eod_robot"), SENTRY_ROBOT = product("sentry_robot");


    private static DeferredItem<Item> stock(String id, long price) {
        DeferredItem<Item> it = Reg.item(id, Reg.Tab.MATERIALS); ITEMS.put(id, it); FEED_IDS.add(id); STOCK_PRICE.put(id, price); return it;
    }
    private static DeferredItem<Item> comp(String id, long price) {
        DeferredItem<Item> it = Reg.item(id, Reg.Tab.PARTS); ITEMS.put(id, it); BOUGHT_IDS.add(id); STOCK_PRICE.put(id, price); return it;
    }
    private static DeferredItem<Item> part(String id, String material) {
        DeferredItem<Item> it = Reg.item(id, p -> new PartItem(material, p), new Item.Properties(), Reg.Tab.PARTS);
        ITEMS.put(id, it); Parts.ALL.put(id, it); return it;
    }
    private static DeferredItem<Item> product(String id) {
        net.indcomplex.drones.DroneType dt = null;
        for (net.indcomplex.drones.DroneType t : net.indcomplex.drones.DroneType.values()) if (t.id.equals(id)) dt = t;
        final net.indcomplex.drones.DroneType fdt = dt;
        DeferredItem<Item> it = Reg.item(id, p -> fdt != null ? new net.indcomplex.drones.DroneItem(fdt, p) : new PartItem(null, p), new Item.Properties(), Reg.Tab.DEFENSE);
        ITEMS.put(id, it); Parts.ALL.put(id, it); return it;
    }

    private static Supplier<? extends net.minecraft.world.level.ItemLike> i(DeferredItem<Item> it) { return it; }
    private static void job(DeferredItem<Item> out, int n, MachineType.Kind kind, int tier, float secs, Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            @SuppressWarnings("unchecked") Supplier<? extends net.minecraft.world.level.ItemLike> s = (Supplier<? extends net.minecraft.world.level.ItemLike>) in[k];
            ins.add(Job.in(s, (Integer) in[k + 1]));
        }
        Jobs.register(new Job(out.getId().getPath(), out, n, kind, tier, List.copyOf(ins), Math.round(secs * 20), null, true));
    }

    private static void jobs() {
        Supplier<? extends net.minecraft.world.level.ItemLike> circuit = Parts.CIRCUIT_BOARD, battery = Parts.BATTERY_PACK, harness = Parts.WIRING_HARNESS,
                solar = Parts.SOLAR_CELL, charge = Parts.EXPLOSIVE_CHARGE;
        // tier 1: small plastic parts (any printer; the print farm makes 6 per cycle)
        job(DRONE_FRAME, 1, PRINT, 1, 20, i(PLA), 1);
        job(PROPELLER_SET, 1, PRINT, 1, 12, i(PLA), 1);
        job(ROBOT_SHELL, 1, PRINT, 1, 30, i(PETG), 1);
        job(GIMBAL_HOUSING, 1, PRINT, 1, 18, i(PETG), 1);
        job(DESK_DRAGON, 1, PRINT, 1, 25, i(PLA), 1);
        job(ROCKET_MODEL, 1, PRINT, 1, 16, i(PLA), 1);
        job(GEAR_FIDGET, 1, PRINT, 1, 10, i(PLA), 1);
        job(MINI_TANK, 1, PRINT, 1, 25, i(PETG), 1);
        // tier 2: big engineering-plastic parts (large-format or metal printer)
        job(UAV_AIRFRAME, 1, PRINT, 2, 60, i(CF_NYLON), 2);
        job(ROBOT_CHASSIS, 1, PRINT, 2, 70, i(CF_NYLON), 3);
        job(SENTRY_HOUSING, 1, PRINT, 2, 50, i(CF_NYLON), 2);
        // tier 3: metal powder bed (metal printer only); these sell straight to rocket companies
        job(INJECTOR, 1, PRINT, 3, 36, i(IN_POWDER), 1);
        job(IMPELLER, 1, PRINT, 3, 40, i(IN_POWDER), 1);
        job(LATTICE_BRACKET, 1, PRINT, 3, 28, i(TI_POWDER), 1);
        // finished products (assembly bay): printed parts + bought components
        job(QUADCOPTER, 1, ASSEMBLY, 1, 30, i(DRONE_FRAME), 1, i(PROPELLER_SET), 1, i(GIMBAL_HOUSING), 1, i(MOTOR_SET), 1, i(CAMERA), 1,
                i(FLIGHT_CTRL), 1, battery, 1, circuit, 1, harness, 1);
        job(FPV_DRONE, 1, ASSEMBLY, 1, 20, i(DRONE_FRAME), 1, i(PROPELLER_SET), 1, i(MOTOR_SET), 1, i(FLIGHT_CTRL), 1, battery, 1, circuit, 1, harness, 1, charge, 1);
        job(RECON_UAV, 1, ASSEMBLY, 1, 90, i(UAV_AIRFRAME), 1, i(MOTOR_SET), 2, i(SENSOR_SUITE), 1, i(DATALINK), 1, i(FLIGHT_CTRL), 1, battery, 2, solar, 4, circuit, 2, harness, 1);
        job(EOD_ROBOT, 1, ASSEMBLY, 1, 120, i(ROBOT_CHASSIS), 1, i(ROBOT_SHELL), 1, i(SERVO_PACK), 4, i(CAMERA), 2, i(TRACK_KIT), 1, i(SENSOR_SUITE), 1, i(DATALINK), 1,
                battery, 3, circuit, 3, harness, 3, charge, 1);
        job(SENTRY_ROBOT, 1, ASSEMBLY, 1, 120, i(ROBOT_CHASSIS), 1, i(SENTRY_HOUSING), 1, i(SERVO_PACK), 4, i(SENSOR_SUITE), 2, i(CAMERA), 2, i(DATALINK), 1, i(TRACK_KIT), 1,
                i(Parts.get("rifle_barrel")), 1, i(Parts.get("trigger_group")), 1, battery, 4, circuit, 4, harness, 3);
    }

    private static final Set<String> TRINKETS = Set.of("desk_dragon", "rocket_model", "gear_fidget", "mini_tank");
    private static final Set<String> NATION_PRODUCTS = Set.of("recon_quadcopter", "fpv_strike_drone", "recon_uav", "eod_robot", "sentry_robot");
    private static final Set<String> ROCKET_PARTS = Set.of("inconel_injector", "inconel_turbopump_impeller", "titanium_lattice_bracket");

    public static void init(IEventBus modBus) {
        Companies.register("layerline_supply", "Layerline Supply Co.", Companies.Kind.SUPPLIER, "electronics_rep",
                "filament spools, metal powders, drone and robot components");
        Companies.register("curio_cabinet", "The Curio Cabinet", Companies.Kind.TRADER, "salesperson", "buys printed trinkets and desk models from collectors");
        jobs();
        net.indcomplex.economy.Contracts.addPool("recon_quadcopter", 2, 6, "fdpa", 2, -1);
        net.indcomplex.economy.Contracts.addPool("fpv_strike_drone", 4, 10, "fdpa", 2, -1);
        net.indcomplex.economy.Contracts.addPool("recon_uav", 1, 3, "ironvale_defense", 3, -1);
        net.indcomplex.economy.Contracts.addPool("eod_robot", 1, 2, "fdpa", 3, -1);
        net.indcomplex.economy.Contracts.addPool("sentry_robot", 1, 2, "ironvale_defense", 3, -1);
        // base prices: feedstock + components (job outputs are priced by the economy from their inputs)
        for (var e : STOCK_PRICE.entrySet()) Shops.price("indcomplex:" + e.getKey(), e.getValue(), BOUGHT_IDS.contains(e.getKey()) ? "BOUGHT" : Shops.MATERIAL);
        Shops.SELLERS.put("layerline_supply", (id, day) -> {
            String p = id.startsWith("indcomplex:") ? id.substring(11) : "";
            return FEED_IDS.contains(p) || BOUGHT_IDS.contains(p) ? 1.0 : 0;
        });
        // nations + defense companies buy the products
        for (String p : NATION_PRODUCTS) Hooks.nationBuys.put("indcomplex:" + p, switch (p) {
            case "fpv_strike_drone" -> 1.5; case "sentry_robot" -> 1.45; case "eod_robot" -> 1.35; case "recon_uav" -> 1.3; default -> 1.25; });
        Shops.BUYERS.merge("fdpa", (id, d) -> id.startsWith("indcomplex:") && NATION_PRODUCTS.contains(id.substring(11)) ? 1.25 : 0,
                (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
        Shops.BUYERS.merge("ironvale_defense", (id, d) -> id.startsWith("indcomplex:") && Set.of("eod_robot", "sentry_robot", "recon_uav").contains(id.substring(11)) ? 1.15 : 0,
                (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
        for (String co : new String[]{"atlas_aerospace", "helix_propulsion"})
            Shops.BUYERS.merge(co, (id, d) -> id.startsWith("indcomplex:") && ROCKET_PARTS.contains(id.substring(11)) ? (co.equals("helix_propulsion") ? 1.22 : 1.15) : 0,
                    (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
        Shops.BUYERS.put("curio_cabinet", (id, d) -> id.startsWith("indcomplex:") && TRINKETS.contains(id.substring(11)) ? 2.0 : 0);
        NeoForge.EVENT_BUS.addListener(PrintCommands::register);
    }
}
