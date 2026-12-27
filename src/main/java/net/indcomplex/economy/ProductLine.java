/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.*;

import static net.indcomplex.machine.MachineType.Kind.*;

public final class ProductLine {
    private ProductLine() {}

    /** Items that already had a list price in Shops.EXTRA before they got a job: the job must not replace it (Prices reads this). */
    public static final Set<String> KEEP_LIST_PRICE = Set.of("indcomplex:missile_launcher", "indcomplex:power_plant_kit", "indcomplex:bolt_cutters", "indcomplex:lockpick",
            "indcomplex:breaching_charge", "indcomplex:wrench", "indcomplex:gps_unit", "indcomplex:trade_atlas", "indcomplex:jerrycan", "indcomplex:fuel_pump", "indcomplex:aviation_fuel_pump", "indcomplex:cruise_missile",
            "indcomplex:marine_reactor_core", "indcomplex:pressure_hull_ring", "indcomplex:anechoic_cladding", "indcomplex:pumpjet_propulsor", "indcomplex:sonar_sphere_array", "indcomplex:slbm_launch_tube");

    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.parse(id.indexOf(':') >= 0 ? id : "indcomplex:" + id);
        return BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.BARRIER);
    }

    /** in = pairs of (item id, count); ids without a namespace are indcomplex. */
    private static void job(String id, MachineType.Kind kind, int tier, float secs, int out, Metal metal, Object... in) {
        if (Jobs.get(id) != null) return;   // another module already makes it
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            final String src = (String) in[k];
            ins.add(new Job.Input(() -> Ingredient.of(item(src)), (Integer) in[k + 1]));
        }
        Jobs.register(new Job(id, () -> item(id), out, kind, tier, List.copyOf(ins), Math.round(secs * 20), metal, false));
    }

    private static void electronics() {
        job("package_substrate", MachineType.Kind.LASER, 2, 14, 8, null, "minecraft:copper_ingot", 4, "epoxy_resin", 1);
        job("display_panel", MachineType.Kind.ASSEMBLY, 1, 12, 1, null, "minecraft:glass_pane", 3, "minecraft:quartz", 2, "circuit_board", 1, "wiring_harness", 1);
        job("control_deck", MachineType.Kind.ASSEMBLY, 1, 10, 1, null, "plastic_housing", 1, "circuit_board", 1, "connector_set", 1);
        job("monitor", MachineType.Kind.ASSEMBLY, 1, 10, 1, null, "display_panel", 1, "plastic_housing", 1);
        job("keyboard", MachineType.Kind.ASSEMBLY, 1, 8, 1, null, "control_deck", 1, "plastic_housing", 1);
        job("mouse", MachineType.Kind.ASSEMBLY, 1, 8, 1, null, "circuit_board", 1, "plastic_housing", 1, "spring_kit", 1);
        if (Jobs.get("circuit_board_smt") == null) {
            List<Job.Input> ins = new ArrayList<>();
            for (Object[] in : new Object[][]{{"logic_chip", 1}, {"package_substrate", 1}, {"minecraft:copper_ingot", 2}})
                ins.add(new Job.Input(() -> Ingredient.of(item((String) in[0])), (Integer) in[1]));
            Jobs.register(new Job("circuit_board_smt", () -> item("circuit_board"), 4, MachineType.Kind.ASSEMBLY, 2, List.copyOf(ins), 240, null, false));
        }
        buyer("meridian_motors", 0.8, "logic_chip", "memory_chip", "power_chip", "ai_chip", "accelerator_card", "package_substrate");
        buyer("atlas_aerospace", 0.8, "processor_chip");
        buyer("meridian_motors", 0.88, "display_panel", "control_deck", "monitor", "keyboard", "mouse");
    }

    /** 042: after the jobs above are all in: these two are mostly display panels, which had no price yet when ProductLine.jobs ran. */
    public static void airdefRoom() {
        job("airdef_station", ASSEMBLY, 1, 45f, 1, null, "display_panel", 3, "control_deck", 1, "electronics_enclosure", 2, "circuit_board", 4, "wiring_harness", 2);
        job("airdef_wall", ASSEMBLY, 1, 120f, 1, null, "display_panel", 24, "electronics_enclosure", 4, "wiring_harness", 8, "circuit_board", 8);
    }

    private static void buyer(String company, double f, String... paths) {
        Set<String> s = new HashSet<>();
        for (String p : paths) s.add("indcomplex:" + p);
        Shops.BUYERS.merge(company, (id, d) -> s.contains(id) ? f : 0,
                (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    public static void init() {
        jobs();
        Sizing.job("spring_kit", PartSize.S);
        prices();
        buyers();
        contracts();
        electronics();
        job("command_console", ASSEMBLY, 1, 45f, 1, null, "display_panel", 3, "control_deck", 1, "electronics_enclosure", 2, "circuit_board", 4, "wiring_harness", 2, "connector_set", 4);
        job("network_key", ASSEMBLY, 1, 12f, 1, null, "plastic_housing", 1, "circuit_board", 1, "battery_pack", 1);
        job("video_wall_panel", ASSEMBLY, 1, 14f, 1, null, "display_panel", 1, "electronics_enclosure", 1, "wiring_harness", 1);
        job("lockdown_switch", ASSEMBLY, 1, 12f, 1, null, "electronics_enclosure", 1, "circuit_board", 1, "wiring_harness", 1);
    }

    private static void jobs() {
        job("circuit_board", ASSEMBLY, 1, 10f, 1, null, "minecraft:copper_ingot", 1, "minecraft:redstone", 2, "minecraft:quartz", 1);
        job("wiring_harness", ASSEMBLY, 1, 8f, 1, null, "minecraft:copper_ingot", 2, "minecraft:string", 2);
        job("battery_pack", ASSEMBLY, 1, 14f, 1, null, "aluminum_ingot", 1, "nickel_ingot", 1, "minecraft:redstone", 2);
        job("solar_cell", ASSEMBLY, 1, 10f, 1, null, "minecraft:quartz", 2, "minecraft:copper_ingot", 1, "minecraft:glass_pane", 1);
        job("spring_kit", TURNING, 1, 5f, 2, Metal.STEEL, "steel_ingot", 1);
        job("propellant_charge", ASSEMBLY, 1, 12f, 1, null, "minecraft:gunpowder", 4, "minecraft:paper", 2);
        job("explosive_charge", ASSEMBLY, 1, 14f, 1, null, "minecraft:gunpowder", 6, "minecraft:paper", 2, "minecraft:copper_ingot", 1);
        job("brushless_motor_set", ASSEMBLY, 1, 20f, 1, null, "motor_casing", 1, "minecraft:copper_ingot", 6, "shaft", 1, "circuit_board", 1, "wiring_harness", 1);
        job("servo_pack", ASSEMBLY, 1, 24f, 1, null, "brushless_motor_set", 1, "gear", 2, "circuit_board", 1, "wiring_harness", 1, "bracket", 1);
        job("camera_module", ASSEMBLY, 1, 16f, 1, null, "circuit_board", 2, "minecraft:glass_pane", 3, "minecraft:quartz", 4, "bushing", 2, "plastic_housing", 1, "minecraft:gold_nugget", 4, "wiring_harness", 1);
        job("flight_controller", ASSEMBLY, 1, 14f, 1, null, "circuit_board", 3, "minecraft:redstone", 4, "plastic_housing", 1, "connector_set", 2, "minecraft:gold_nugget", 3);
        job("track_drive_kit", ASSEMBLY, 1, 24f, 1, null, "gear", 4, "frame_rail", 2, "bushing", 4, "motor_casing", 1, "minecraft:copper_ingot", 6, "steel_plate", 2);
        job("sensor_suite", ASSEMBLY, 1, 40f, 1, null, "camera_module", 2, "circuit_board", 4, "wiring_harness", 2, "minecraft:quartz", 8, "minecraft:gold_nugget", 8, "flight_controller", 1, "plastic_housing", 2);
        job("datalink_radio", ASSEMBLY, 1, 30f, 1, null, "circuit_board", 8, "wiring_harness", 3, "battery_pack", 1, "flight_controller", 1, "minecraft:copper_ingot", 8, "connector_set", 4, "body_panel", 1, "minecraft:gold_nugget", 6);
        job("guard_radio", ASSEMBLY, 1, 12f, 1, null, "circuit_board", 2, "battery_pack", 1, "wiring_harness", 1, "plastic_housing", 1);
        job("pla_spool", MOLD, 1, 8f, 1, null, "minecraft:sugar", 4);
        job("petg_spool", MOLD, 1, 10f, 1, null, "minecraft:coal", 4, "minecraft:sugar", 2);
        job("carbon_nylon_spool", MOLD, 2, 14f, 1, null, "petg_spool", 1, "minecraft:string", 5, "minecraft:coal", 4);
        job("epoxy_resin", MOLD, 2, 16f, 2, null, "crude_oil_barrel", 3, "fuel_barrel", 1, "minecraft:slime_ball", 6);
        job("carbon_fiber_spool", HEAT, 1, 40f, 1, null, "minecraft:coal_block", 6, "fuel_barrel", 2, "minecraft:string", 6);
        job("aluminum_powder", GRIND, 2, 20f, 1, Metal.ALUMINUM, "aluminum_ingot", 18);
        job("titanium_powder", GRIND, 2, 28f, 1, Metal.TITANIUM, "titanium_ingot", 15);
        job("inconel_powder", GRIND, 2, 32f, 1, Metal.INCONEL, "inconel_ingot", 12);
        job("marine_engine", MARINE, 1, 60f, 1, null, "vehicle_engine", 4, "engine_block", 2, "gearbox_housing", 1, "shaft", 2, "steel_plate", 6, "propeller", 1);
        job("car_hatchback", VEHICLE, 2, 60f, 1, null, "vehicle_engine", 1, "frame_rail", 3, "body_panel", 8, "gear", 2, "circuit_board", 2, "battery_pack", 1, "wiring_harness", 2, "aluminum_plate", 7, "steel_plate", 6, "minecraft:glass_pane", 2);
        job("car_sedan", VEHICLE, 2, 90f, 1, null, "vehicle_engine", 3, "frame_rail", 10, "body_panel", 24, "gear", 6, "circuit_board", 7, "battery_pack", 4, "wiring_harness", 5, "aluminum_plate", 20, "steel_plate", 17, "minecraft:glass_pane", 8);
        job("car_pickup", VEHICLE, 2, 120f, 1, null, "vehicle_engine", 5, "frame_rail", 19, "body_panel", 45, "gear", 12, "circuit_board", 12, "battery_pack", 7, "wiring_harness", 9, "aluminum_plate", 38, "steel_plate", 32, "minecraft:glass_pane", 14);
        job("car_van", VEHICLE, 2, 140f, 1, null, "vehicle_engine", 7, "frame_rail", 25, "body_panel", 58, "gear", 15, "circuit_board", 16, "battery_pack", 9, "wiring_harness", 12, "aluminum_plate", 49, "steel_plate", 42, "minecraft:glass_pane", 18);
        job("car_box_truck", VEHICLE, 2, 170f, 1, null, "vehicle_engine", 10, "frame_rail", 36, "body_panel", 84, "gear", 22, "circuit_board", 23, "battery_pack", 13, "wiring_harness", 17, "aluminum_plate", 71, "steel_plate", 60, "minecraft:glass_pane", 26);
        job("car_sports", VEHICLE, 2, 200f, 1, null, "vehicle_engine", 16, "servo_pack", 10, "titanium_plate", 40, "body_panel", 40, "circuit_board", 30, "battery_pack", 10, "wiring_harness", 12, "aluminum_plate", 40, "minecraft:glass_pane", 8);
        job("car_police", VEHICLE, 2, 100f, 1, null, "car_sedan", 1, "circuit_board", 4, "battery_pack", 1, "wiring_harness", 2, "steel_plate", 6);
        job("aa_gun", ASSEMBLY, 1, 60f, 1, null, "rifle_barrel", 4, "receiver", 3, "gear", 6, "frame_rail", 6, "motor_casing", 3, "servo_pack", 1, "circuit_board", 4, "wiring_harness", 3);
        // 042 airdef: below. Truck from the vehicle line, antenna and computer from the electronics line, tubes welded, ring turned; then put together.
        job("heavy_truck_chassis", VEHICLE, 2, 180f, 1, null, "vehicle_engine", 6, "frame_rail", 24, "gear", 16, "steel_plate", 40, "wiring_harness", 12, "battery_pack", 6, "circuit_board", 8, "body_panel", 16, "minecraft:glass_pane", 8);
        job("antenna_panel", ELECTRONICS, 3, 20f, 1, null, "circuit_board", 5, "aluminum_plate", 2, "minecraft:copper_ingot", 6, "connector_set", 1);
        job("radar_processor", ELECTRONICS, 2, 40f, 1, null, "logic_chip", 8, "memory_chip", 4, "power_chip", 2, "circuit_board", 4, "electronics_enclosure", 1);
        job("launch_canister", WELD, 2, 40f, 1, null, "hull_plate", 2, "aluminum_plate", 4, "steel_plate", 2);
        job("launcher_turntable", TURNING, 2, 50f, 1, Metal.STEEL, "bearing_ring", 2, "gear", 4, "steel_plate", 8);
        Sizing.job("launcher_turntable", PartSize.XL); Sizing.only("launcher_turntable", MachineType.VTL, MachineType.LATHE_15, MachineType.BIG_BORE_LATHE);
        Sizing.job("launch_canister", PartSize.L);
        job("sam_launcher", VEHICLE, 2, 80f, 1, null, "launcher_turntable", 1, "launch_canister", 4, "radar_processor", 1, "guidance_housing", 2, "servo_pack", 2, "datalink_radio", 1, "circuit_board", 6, "wiring_harness", 4, "frame_rail", 6);
        job("radar_dish", ASSEMBLY, 1, 70f, 1, null, "antenna_panel", 4, "radar_processor", 1, "launcher_turntable", 1, "servo_pack", 2, "datalink_radio", 1, "frame_rail", 6, "wiring_harness", 4);
        job("array_radar", VEHICLE, 2, 360f, 1, null, "heavy_truck_chassis", 1, "gen_diesel", 1, "antenna_panel", 32, "radar_processor", 4, "launcher_turntable", 1, "servo_pack", 4, "datalink_radio", 2, "cooling_fin_stack", 4, "hull_plate", 12);
        job("missile_battery", VEHICLE, 2, 360f, 1, null, "heavy_truck_chassis", 1, "launcher_turntable", 1, "launch_canister", 8, "servo_pack", 6, "hydraulic_ram_rod", 4, "datalink_radio", 2, "radar_processor", 1, "circuit_board", 12, "hull_plate", 12, "wiring_harness", 12);
        // 043 milbases: Eastern Stolb long-range SAM battery & mast radar + full-size Shore Battery
        job("sam_radar_e", VEHICLE, 2, 240f, 1, null, "heavy_truck_chassis", 1, "gen_diesel", 1, "antenna_panel", 8, "radar_processor", 2, "launcher_turntable", 1, "servo_pack", 2, "datalink_radio", 1, "hull_plate", 6);
        job("sam_long_e", VEHICLE, 2, 240f, 1, null, "heavy_truck_chassis", 1, "launcher_turntable", 1, "launch_canister", 4, "servo_pack", 3, "hydraulic_ram_rod", 2, "datalink_radio", 1, "radar_processor", 1, "circuit_board", 6, "hull_plate", 8, "wiring_harness", 6);
        job("shore_battery", MUNITIONS, 2, 160f, 1, null, "launcher_turntable", 1, "hull_plate", 10, "steel_plate", 16, "servo_pack", 4, "hydraulic_ram_rod", 2, "datalink_radio", 1, "circuit_board", 6, "wiring_harness", 4);
        // 043 coastal defense: Western LRASM coastal launcher, Eastern coastal ASM launcher & Heavy Phased-Array Naval Radar
        job("coastal_asm_launcher", VEHICLE, 3, 420f, 1, null, "heavy_truck_chassis", 1, "launch_canister", 4, "radar_processor", 4, "datalink_radio", 4, "servo_pack", 8, "hydraulic_ram_rod", 4, "hull_plate", 16, "wiring_harness", 12, "sensor_suite", 4);
        job("coastal_asm_launcher_e", VEHICLE, 3, 340f, 1, null, "heavy_truck_chassis", 1, "launch_canister", 4, "radar_processor", 2, "datalink_radio", 2, "servo_pack", 6, "hydraulic_ram_rod", 4, "hull_plate", 16, "wiring_harness", 10);
        job("heavy_naval_radar", VEHICLE, 3, 380f, 1, null, "antenna_panel", 48, "radar_processor", 8, "launcher_turntable", 2, "gen_diesel", 1, "datalink_radio", 4, "cooling_fin_stack", 8, "steel_plate", 32, "hull_plate", 16, "sensor_suite", 4);
        job("interceptor_missile", MUNITIONS, 2, 40f, 1, null, "solid_rocket_motor", 2, "guidance_unit", 2, "warhead", 1, "fin_set", 2, "circuit_board", 4);
        job("ops_chair", ASSEMBLY, 1, 10f, 1, null, "plastic_housing", 2, "bracket", 2);
        job("ops_cabinet", ASSEMBLY, 1, 25f, 1, null, "electronics_enclosure", 2, "circuit_board", 6, "wiring_harness", 2);
        job("missile_launcher", VEHICLE, 3, 90f, 1, null, "frame_rail", 8, "hull_plate", 6, "gear", 8, "motor_casing", 4, "circuit_board", 6, "wiring_harness", 4, "servo_pack", 2);
        job("target_designator", ASSEMBLY, 1, 24f, 1, null, "camera_module", 1, "circuit_board", 2, "battery_pack", 1, "plastic_housing", 1, "bracket", 1);
        job("satellite_uplink", ASSEMBLY, 1, 36f, 1, null, "datalink_radio", 1, "circuit_board", 4, "battery_pack", 2, "solar_cell", 4, "body_panel", 2);
        job("engine_test_stand", ASSEMBLY, 1, 60f, 1, null, "steel_plate", 16, "frame_rail", 8, "gear", 4, "motor_casing", 2, "circuit_board", 4, "wiring_harness", 4, "sensor_suite", 1);
        job("drone_controller", ASSEMBLY, 1, 30f, 1, null, "circuit_board", 6, "datalink_radio", 1, "battery_pack", 2, "plastic_housing", 2, "flight_controller", 1);
        job("welding_robot", ASSEMBLY, 2, 120f, 1, null, "robot_arm", 8, "sensor_suite", 1, "servo_pack", 4, "circuit_board", 6, "wiring_harness", 4);
        job("aircraft_assembly_robot", ASSEMBLY, 2, 160f, 1, null, "robot_arm", 12, "sensor_suite", 2, "servo_pack", 6, "datalink_radio", 1, "battery_pack", 4, "circuit_board", 8);
        job("composite_layup_cell", ASSEMBLY, 2, 200f, 1, null, "robot_arm", 20, "sensor_suite", 4, "servo_pack", 8, "steel_plate", 64, "circuit_board", 16, "wiring_harness", 8);
        job("tbc_coating_booth", ASSEMBLY, 2, 180f, 1, null, "robot_arm", 16, "sensor_suite", 3, "servo_pack", 6, "steel_plate", 48, "circuit_board", 12, "wiring_harness", 8);
        job("dsx_casting_cell", ASSEMBLY, 2, 240f, 1, null, "robot_arm", 24, "sensor_suite", 5, "servo_pack", 10, "steel_plate", 64, "circuit_board", 20, "wiring_harness", 10);
        job("power_plant_kit", ASSEMBLY, 2, 240f, 1, null, "steel_plate", 64, "hull_plate", 32, "motor_casing", 24, "gear", 40, "circuit_board", 48, "wiring_harness", 32, "servo_pack", 16, "robot_arm", 20);
        job("security_camera", ASSEMBLY, 1, 16f, 1, null, "camera_module", 1, "circuit_board", 2, "plastic_housing", 1, "bracket", 1);
        job("alarm_siren", ASSEMBLY, 1, 12f, 1, null, "circuit_board", 2, "battery_pack", 1, "bushing", 1, "minecraft:redstone", 3);
        job("thermal_drill", ASSEMBLY, 1, 30f, 1, null, "motor_casing", 1, "bushing", 2, "battery_pack", 2, "circuit_board", 1, "bracket", 2, "steel_ingot", 4);
        job("bolt_cutters", ASSEMBLY, 1, 10f, 1, null, "steel_ingot", 4, "bracket", 2, "minecraft:leather", 1);
        job("lockpick", ASSEMBLY, 1, 8f, 1, null, "steel_plate", 1, "spring_kit", 2, "minecraft:gold_nugget", 2, "steel_ingot", 2);
        job("breaching_charge", ASSEMBLY, 1, 16f, 1, null, "explosive_charge", 2, "circuit_board", 1, "wiring_harness", 1, "steel_plate", 2);
        job("police_baton", ASSEMBLY, 1, 8f, 1, null, "steel_ingot", 2, "minecraft:leather", 2);
        job("police_taser", ASSEMBLY, 1, 14f, 1, null, "battery_pack", 1, "circuit_board", 1, "plastic_housing", 1, "minecraft:copper_ingot", 2);
        job("drug_cabinet", ASSEMBLY, 1, 24f, 1, null, "steel_plate", 4, "minecraft:glass_pane", 4, "circuit_board", 1, "bushing", 4);
        job("lab_fridge", ASSEMBLY, 1, 24f, 1, null, "steel_plate", 3, "circuit_board", 1, "battery_pack", 1, "wiring_harness", 1, "minecraft:glass_pane", 2);
        job("wrench", FORGE, 1, 10f, 1, Metal.STEEL, "steel_ingot", 4);
        job("gps_unit", ASSEMBLY, 1, 14f, 1, null, "circuit_board", 2, "battery_pack", 1, "plastic_housing", 1, "minecraft:quartz", 4);
        job("trade_atlas", ASSEMBLY, 1, 8f, 1, null, "minecraft:paper", 8, "minecraft:leather", 2, "minecraft:ink_sac", 2);
        job("jerrycan", BEND, 1, 6f, 2, Metal.STEEL, "minecraft:iron_ingot", 3);
        job("fuel_pump", ASSEMBLY, 1, 30f, 1, null, "steel_plate", 6, "motor_casing", 1, "gear", 2, "circuit_board", 2, "wiring_harness", 2, "bushing", 4, "minecraft:string", 6);
        job("spindle_upgrade_1", ASSEMBLY, 1, 20f, 1, null, "motor_casing", 1, "shaft", 2, "gear", 2, "circuit_board", 1, "bushing", 4, "minecraft:copper_ingot", 8);
        job("spindle_upgrade_2", ASSEMBLY, 1, 30f, 1, null, "brushless_motor_set", 1, "motor_casing", 1, "shaft", 3, "gear", 4, "circuit_board", 3, "bearing_race", 4, "servo_pack", 3);
        job("spindle_upgrade_3", ASSEMBLY, 1, 40f, 1, null, "servo_pack", 7, "brushless_motor_set", 1, "ground_shaft", 3, "gear", 6, "circuit_board", 4, "bearing_race", 8);
        job("automation_module", ASSEMBLY, 1, 30f, 1, null, "brushless_motor_set", 1, "circuit_board", 5, "wiring_harness", 2, "flight_controller", 1);
        job("precision_kit", ASSEMBLY, 1, 40f, 1, null, "camera_module", 2, "circuit_board", 6, "ground_shaft", 4, "plastic_housing", 2);
        job("aviation_fuel_pump", ASSEMBLY, 1, 30f, 1, null, "steel_plate", 6, "motor_casing", 1, "gear", 2, "circuit_board", 2, "wiring_harness", 2, "bushing", 4, "minecraft:string", 6, "jet_fuel_barrel", 1);
    }

    /** Items that are crafted by hand or placed as fixtures and had no price at all. Hand-craft cost x about 1.4. */
    private static void prices() {
        Shops.price("indcomplex:gunsmith_bench", 140, Shops.GEAR);
        Shops.price("indcomplex:gun_rack", 60, Shops.GEAR);
        Shops.price("indcomplex:storage_tank", 220, Shops.GEAR);
        Shops.price("indcomplex:charging_station", 420, Shops.GEAR);
        Shops.price("indcomplex:ship_crate", 80, Shops.GEAR);
        Shops.price("indcomplex:helipad_kit", 90, Shops.GEAR);
        Shops.price("indcomplex:desktop_cnc_lathe", 380, Prices.MACHINE);
        Shops.price("indcomplex:desktop_cnc_mill", 380, Prices.MACHINE);
        Shops.price("indcomplex:display_stand", 90, Shops.GEAR);
        Shops.price("indcomplex:tablet", 200, Shops.GEAR);
        Shops.price("indcomplex:shop_counter", 40, Shops.GEAR);
        Shops.price("indcomplex:market_terminal", 200, Shops.GEAR);
        Shops.price("indcomplex:oil_pumpjack", 18000, Prices.MACHINE);
        Shops.price("indcomplex:refinery", 160000, Prices.MACHINE);
        Shops.price("indcomplex:oil_survey_kit", 120, Shops.GEAR);
        Shops.price("indcomplex:aviation_fuel_pump", 1100, Shops.GEAR);
        Shops.price("indcomplex:tactical_helmet", 700, Shops.GEAR);
        Shops.price("indcomplex:tactical_pants", 540, Shops.GEAR);
        Shops.price("indcomplex:tactical_boots", 280, Shops.GEAR);
        Shops.price("indcomplex:eod_helmet", 240, Shops.GEAR);
        Shops.price("indcomplex:eod_chestplate", 300, Shops.GEAR);
        Shops.price("indcomplex:eod_leggings", 150, Shops.GEAR);
        Shops.price("indcomplex:eod_boots", 215, Shops.GEAR);
    }

    private static void buyers() {
        // industry (machine shops, motor and drone makers) take the electronics, kits, tooling and filament at 0.88 of list: they cost about half to make
        buyer("meridian_motors", 0.88, "circuit_board", "wiring_harness", "battery_pack", "solar_cell", "spring_kit", "brushless_motor_set", "servo_pack",
                "track_drive_kit", "camera_module", "flight_controller", "gps_unit", "wrench", "jerrycan", "fuel_pump", "aviation_fuel_pump",
                "spindle_upgrade_1", "automation_module", "precision_kit", "pla_spool", "petg_spool",
                "carbon_nylon_spool", "trade_atlas", "desktop_cnc_lathe", "desktop_cnc_mill", "charging_station", "welding_robot");
        buyer("ironvale_defense", 1.0, "sensor_suite", "datalink_radio", "aa_gun", "sam_launcher", "radar_dish", "missile_launcher", "target_designator",
                "satellite_uplink", "drone_controller", "engine_test_stand", "car_police", "tactical_helmet", "tactical_pants", "tactical_boots",
                "eod_helmet", "eod_chestplate", "eod_leggings", "eod_boots", "guard_radio");
        buyer("fdpa", 1.1, "car_police", "police_baton", "police_taser", "security_camera", "alarm_siren", "tactical_helmet", "tactical_pants", "tactical_boots",
                "eod_helmet", "eod_chestplate", "eod_leggings", "eod_boots", "radar_dish", "sam_launcher", "aa_gun", "target_designator", "breaching_charge",
                "thermal_drill", "bolt_cutters", "lockpick", "guard_radio");
        // 042 airdef: below (never over list price + 10%: AirPartsCheck)
        buyer("ironvale_defense", 0.85, "heavy_truck_chassis", "antenna_panel", "radar_processor", "launch_canister", "launcher_turntable", "array_radar", "missile_battery",
                "sam_radar_e", "sam_long_e", "shore_battery", "coastal_asm_launcher", "coastal_asm_launcher_e", "heavy_naval_radar", "interceptor_missile", "airdef_station", "airdef_wall");
        buyer("ironvale_defense", 0.75, "ops_chair", "ops_cabinet");
        buyer("northgate_arms", 0.9, "propellant_charge", "explosive_charge", "breaching_charge");
        buyer("helix_propulsion", 0.9, "aluminum_powder", "titanium_powder", "inconel_powder", "carbon_fiber_spool", "epoxy_resin", "carbon_nylon_spool");
        buyer("meridian_motors", 0.65, "spindle_upgrade_2", "spindle_upgrade_3");
        buyer("atlas_aerospace", 0.9, "aircraft_assembly_robot", "satellite_uplink",
                "carbon_fiber_spool", "titanium_powder");
        buyer("atlas_aerospace", 0.5, "composite_layup_cell", "tbc_coating_booth", "dsx_casting_cell");
        buyer("meridian_motors", 0.5, "power_plant_kit");
        buyer("port_authority", 1.0, "marine_engine", "ship_crate", "helipad_kit");
        buyer("stores_guns", 0.85, "gunsmith_bench", "gun_rack", "bolt_cutters", "lockpick");
        buyer("pioneer_petroleum", 0.9, "storage_tank", "aviation_fuel_pump", "fuel_pump", "oil_pumpjack", "refinery", "oil_survey_kit", "jerrycan");
        buyer("meridian_pharma", 1.0, "drug_cabinet", "lab_fridge");
        Shops.price("indcomplex:steel_door", 24, Shops.BLOCK);   // had no price, so no buyer: builders' yards buy and sell it now
        // nations buy the military hardware (capped at 1.15 by the faction economy)
        for (String p : new String[]{"aa_gun", "sam_launcher", "missile_launcher", "radar_dish", "target_designator", "car_police"}) Hooks.nationBuys.putIfAbsent(p, 1.12);
        Hooks.nationBuys.putIfAbsent("marine_engine", 1.1);
        Hooks.nationBuys.putIfAbsent("explosive_charge", 1.05);
    }

    private static void contracts() {
        Contracts.addPool("servo_pack", 2, 6, "meridian_motors", 1, -1);
        Contracts.addPool("brushless_motor_set", 2, 8, "meridian_motors", 1, -1);
        Contracts.addPool("track_drive_kit", 1, 4, "meridian_motors", 2, -1);
        Contracts.addPool("aluminum_powder", 2, 6, "helix_propulsion", 2, -1);
        Contracts.addPool("titanium_powder", 1, 4, "helix_propulsion", 2, -1);
        Contracts.addPool("inconel_powder", 1, 3, "helix_propulsion", 3, -1);
        Contracts.addPool("marine_engine", 1, 2, "port_authority", 2, -1);
        Contracts.addPool("datalink_radio", 1, 3, "ironvale_defense", 2, -1);
        Contracts.addPool("sensor_suite", 1, 2, "ironvale_defense", 3, -1);
        Contracts.addPool("ifv_w", 1, 2, "ironvale_defense", 3, -1);
        Contracts.addPool("mrap_w", 1, 3, "ironvale_defense", 2, -1);
        Contracts.addPool("shorad_w", 1, 2, "fdpa", 3, -1);
        Contracts.addPool("laser_w", 1, 1, "fdpa", 4, -1);
        Contracts.addPool("coastal_asm_launcher", 1, 2, "fdpa", 3, -1);
        Contracts.addPool("heavy_naval_radar", 1, 2, "fdpa", 3, -1);
        Contracts.addPool("aegis_console", 1, 2, "fdpa", 3, -1);
        Contracts.addPool("car_hatchback", 1, 3, "ironvale_defense", 2, -1);
        Contracts.addPool("car_sedan", 1, 2, "ironvale_defense", 3, -1);
    }
}
