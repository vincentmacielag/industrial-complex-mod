/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import net.indcomplex.core.Shops;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.*;

import static net.indcomplex.machine.MachineType.Kind.*;

/**
 * 043 defense_industry: registers all 15 defense component jobs, updates end-product recipes to use real components,
 * registers all Eastern twins & new Western items, adds 45% buyers for components (preventing buy-and-resell),
 * and provides pre-update legacy jobs (tank_old, missile_battery_old, interceptor_old, cram_old, flak_old).
 */
public final class DefenseJobs {
    private DefenseJobs() {}

    /** Legacy job id -> output item path for pre-update signed orders (Section 7). */
    public static final Map<String, String> LEGACY_MAP = Map.of(
            "tank_old", "tank",
            "missile_battery_old", "missile_battery",
            "interceptor_old", "interceptor_missile",
            "cram_old", "sentry_cram",
            "flak_old", "sentry_bofors"
    );

    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.parse(id.indexOf(':') >= 0 ? id : "indcomplex:" + id);
        return BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.BARRIER);
    }

    private static List<Job.Input> inputs(Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            final String src = (String) in[k];
            ins.add(new Job.Input(() -> Ingredient.of(item(src)), (Integer) in[k + 1]));
        }
        return List.copyOf(ins);
    }

    private static void add(String id, String outId, MachineType.Kind kind, int tier, PartSize size, float secs, int outCount, Metal metal, boolean graded, Object... in) {
        Job j = new Job(id, () -> item(outId), outCount, kind, tier, inputs(in), Math.round(secs * 20), metal, graded);
        if (Jobs.get(id) != null) Jobs.replace(j); else Jobs.register(j);
        Sizing.job(id, size);
    }

    private static void comp(String id, MachineType.Kind kind, int tier, PartSize size, float secs, Metal metal, Object... in) {
        add(id, id, kind, tier, size, secs, 1, metal, false, in);
    }

    private static void unit(String id, MachineType.Kind kind, int tier, PartSize size, float secs, boolean graded, Object... in) {
        add(id, id, kind, tier, size, secs, 1, null, graded, in);
    }

    private static void legacy(String id, String outId, MachineType.Kind kind, int tier, float secs, Object... in) {
        Jobs.legacy(new Job(id, () -> item(outId), 1, kind, tier, inputs(in), Math.round(secs * 20), null, false));
    }

    private static void buyer(String company, double f, Collection<String> paths) {
        Set<String> s = new HashSet<>();
        for (String p : paths) s.add("indcomplex:" + p);
        Shops.BUYERS.merge(company, (id, d) -> s.contains(id) ? f : 0,
                (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    static void init() {
        components();
        groundVehicles();
        airDefenseAndMissiles();
        sentriesAndAmmo();
        aircraft();
        legacyJobs();
        buyers();
    }

    private static void components() {
        // Section 1a: 15 new shared defense components
        comp("heavy_engine_pack", ASSEMBLY, 4, PartSize.XL, 180f, null,
                "vehicle_engine", 6, "transmission_gearset", 6, "gearbox_housing", 2, "cooling_fin_stack", 2, "engine_control_unit", 1);
        comp("track_set", ASSEMBLY, 4, PartSize.XL, 140f, Metal.STEEL,
                "track_drive_kit", 3, "steel_plate", 12, "bearing_ring", 8, "hydraulic_ram_rod", 6, "gear", 8);
        comp("wheel_drive_set", ASSEMBLY, 4, PartSize.XL, 110f, Metal.STEEL,
                "transmission_gearset", 4, "bearing_ring", 6, "hydraulic_ram_rod", 8, "shaft", 6, "frame_rail", 8);
        comp("rotor_gearbox", ASSEMBLY, 4, PartSize.L, 180f, Metal.TITANIUM,
                "transmission_gearset", 12, "helical_gear", 16, "bearing_ring", 12, "titanium_plate", 12, "gearbox_housing", 2);
        comp("armored_hull", WELD, 2, PartSize.XL, 180f, Metal.STEEL,
                "hull_plate", 64, "steel_plate", 56, "welded_hull_section", 2);
        comp("armored_turret", WELD, 2, PartSize.XL, 180f, Metal.STEEL,
                "composite_armor_plate", 1, "launcher_turntable", 1, "hull_plate", 4);
        comp("heavy_gun", BARREL, 3, PartSize.XL, 180f, Metal.STEEL,
                "hardened_barrel", 12, "hydraulic_ram_rod", 6, "launcher_turntable", 1, "servo_pack", 4, "gear", 16, "steel_plate", 16);
        comp("autocannon", BARREL, 3, PartSize.L, 120f, Metal.STEEL,
                "hardened_barrel", 10, "receiver", 5, "motor_casing", 4, "servo_pack", 2, "gear", 12);
        comp("fire_control_set", OPTICS, 3, PartSize.M, 120f, null,
                "sensor_suite", 1, "camera_module", 1, "laser_module", 2, "processor_chip", 1, "circuit_board", 6);
        comp("seeker_head", OPTICS, 3, PartSize.M, 140f, null,
                "sensor_suite", 1, "radar_processor", 1);
        comp("laser_unit", OPTICS, 3, PartSize.L, 360f, null,
                "laser_module", 32, "power_chip", 24, "cooling_fin_stack", 10, "sensor_suite", 4, "radar_processor", 2);
        comp("compact_radar", ELECTRONICS, 3, PartSize.L, 180f, null,
                "antenna_panel", 7, "radar_processor", 1, "servo_pack", 1);
        comp("mission_computer", PCLINE, 3, PartSize.M, 300f, null,
                "processor_chip", 12, "ai_chip", 2, "memory_chip", 8, "inertial_nav_unit", 1, "encrypted_radio", 1, "circuit_board", 24, "cooling_fin_stack", 2);
        comp("weapon_station_set", ASSEMBLY, 4, PartSize.L, 150f, Metal.TITANIUM,
                "titanium_plate", 16, "servo_pack", 3, "hydraulic_ram_rod", 6, "launch_canister", 2);
        comp("cockpit_set", AEROFAB, 4, PartSize.XL, 280f, Metal.TITANIUM,
                "avionics_suite", 4, "sensor_suite", 3, "camera_module", 4, "processor_chip", 2, "titanium_plate", 8, "composite_panel", 2);
    }

    private static void groundVehicles() {
        // Section 2a: Ground vehicles (Heavy Vehicle Line = ARMORLINE tier 4; Vehicle Assembly Line = VEHICLE)
        unit("tank", ARMORLINE, 4, PartSize.XL, 600f, false,
                "armored_hull", 1, "armored_turret", 1, "heavy_gun", 1, "heavy_engine_pack", 1, "track_set", 1,
                "fire_control_set", 2, "composite_armor_plate", 1, "hull_plate", 16, "heavy_mg_50cal", 1, "encrypted_radio", 1);
        unit("tank_e", ARMORLINE, 4, PartSize.XL, 480f, false,
                "armored_hull", 1, "armored_turret", 1, "heavy_gun", 1, "heavy_engine_pack", 1, "track_set", 1,
                "fire_control_set", 1, "composite_armor_plate", 1, "datalink_radio", 1, "steel_plate", 32, "heavy_mg_e", 1);
        unit("ifv_w", ARMORLINE, 4, PartSize.XL, 480f, false,
                "armored_hull", 1, "armored_turret", 1, "autocannon", 1, "heavy_engine_pack", 1, "track_set", 1,
                "fire_control_set", 1, "launch_canister", 2, "encrypted_radio", 1);
        unit("ifv_e", ARMORLINE, 4, PartSize.XL, 385f, false,
                "armored_hull", 1, "armored_turret", 1, "autocannon", 1, "heavy_engine_pack", 1, "track_set", 1,
                "camera_module", 2, "launch_canister", 1, "datalink_radio", 1);
        unit("apc", VEHICLE, 2, PartSize.XL, 360f, false,
                "armored_hull", 1, "wheel_drive_set", 1, "vehicle_engine", 8, "heavy_mg_50cal", 1,
                "servo_pack", 3, "camera_module", 2, "encrypted_radio", 1);
        unit("carrier_e", VEHICLE, 2, PartSize.XL, 290f, false,
                "armored_hull", 1, "wheel_drive_set", 1, "vehicle_engine", 8, "heavy_mg_e", 1,
                "servo_pack", 1, "camera_module", 1, "datalink_radio", 1);
        unit("mrap_w", VEHICLE, 2, PartSize.XL, 260f, false,
                "armored_hull", 1, "wheel_drive_set", 1, "vehicle_engine", 5, "heavy_mg_50cal", 1, "datalink_radio", 1);
        unit("mrap_e", VEHICLE, 2, PartSize.XL, 210f, false,
                "armored_hull", 1, "wheel_drive_set", 1, "vehicle_engine", 4, "heavy_mg_e", 1);
        unit("armored_truck", VEHICLE, 2, PartSize.XL, 300f, false,
                "armored_hull", 1, "wheel_drive_set", 1, "vehicle_engine", 6, "camera_module", 2, "datalink_radio", 1);
        unit("shorad_w", ARMORLINE, 4, PartSize.XL, 540f, false,
                "armored_hull", 1, "wheel_drive_set", 1, "vehicle_engine", 8, "armored_turret", 1, "autocannon", 1,
                "compact_radar", 3, "fire_control_set", 1, "mission_computer", 1, "launch_canister", 8);
        unit("shorad_e", ARMORLINE, 4, PartSize.XL, 640f, false,
                "armored_hull", 1, "track_set", 1, "heavy_engine_pack", 1, "armored_turret", 1,
                "compact_radar", 8, "fire_control_set", 2, "mission_computer", 2, "launch_canister", 4, "interceptor_e", 4);
        unit("laser_w", ARMORLINE, 4, PartSize.XL, 600f, false,
                "armored_hull", 1, "wheel_drive_set", 1, "vehicle_engine", 8, "armored_turret", 1,
                "laser_unit", 2, "compact_radar", 1, "fire_control_set", 2, "mission_computer", 1);
    }

    private static void airDefenseAndMissiles() {
        // Section 2b: Air defense & radars
        unit("missile_battery", VEHICLE, 3, PartSize.XL, 600f, false,
                "heavy_truck_chassis", 1, "launcher_turntable", 1, "launch_canister", 8, "hydraulic_ram_rod", 4,
                "mission_computer", 4, "compact_radar", 4, "fire_control_set", 2, "interceptor_missile", 8);
        unit("sam_long_e", VEHICLE, 3, PartSize.XL, 480f, false,
                "heavy_truck_chassis", 1, "launch_canister", 4, "hydraulic_ram_rod", 8,
                "mission_computer", 1, "fire_control_set", 3, "servo_pack", 4, "datalink_radio", 4, "interceptor_e", 4);
        unit("array_radar", VEHICLE, 3, PartSize.XL, 600f, false,
                "heavy_truck_chassis", 1, "launcher_turntable", 1, "antenna_panel", 64, "radar_processor", 16,
                "compact_radar", 12, "mission_computer", 7, "cooling_fin_stack", 8, "datalink_radio", 4, "gen_diesel", 1);
        unit("sam_radar_e", VEHICLE, 3, PartSize.XL, 480f, false,
                "heavy_truck_chassis", 1, "launcher_turntable", 1, "antenna_panel", 48, "radar_processor", 8,
                "compact_radar", 2, "mission_computer", 2, "cooling_fin_stack", 4);
        unit("radar_dish", ASSEMBLY, 2, PartSize.L, 140f, false,
                "antenna_panel", 4, "radar_processor", 1, "launcher_turntable", 1, "servo_pack", 2, "datalink_radio", 1,
                "frame_rail", 6, "wiring_harness", 4, "compact_radar", 2);
        unit("radar_dish_e", ASSEMBLY, 2, PartSize.L, 115f, false,
                "antenna_panel", 2, "radar_processor", 1, "launcher_turntable", 1, "servo_pack", 2, "datalink_radio", 1,
                "frame_rail", 6, "wiring_harness", 4, "compact_radar", 1);
        unit("aa_gun", MUNITIONS, 2, PartSize.L, 120f, false,
                "autocannon", 2, "compact_radar", 1, "frame_rail", 6, "servo_pack", 2, "circuit_board", 4);
        unit("aa_gun_e", MUNITIONS, 2, PartSize.L, 96f, false,
                "autocannon", 2, "camera_module", 1, "frame_rail", 8, "servo_pack", 1);

        // Section 2c: Missiles & shoulder launchers
        unit("interceptor_missile", MUNITIONS, 2, PartSize.L, 120f, false,
                "seeker_head", 1, "solid_rocket_motor", 5, "guidance_unit", 4, "warhead", 2, "fin_set", 2, "datalink_radio", 1);
        unit("interceptor_e", MUNITIONS, 2, PartSize.L, 96f, false,
                "seeker_head", 1, "solid_rocket_motor", 5, "guidance_unit", 2, "warhead", 3, "fin_set", 2);
        unit("manpads_missile", MUNITIONS, 1, PartSize.M, 40f, false,
                "solid_rocket_motor", 1, "guidance_unit", 1, "warhead", 1, "fin_set", 1, "camera_module", 1);
        unit("short_missile_e", MUNITIONS, 1, PartSize.M, 32f, false,
                "solid_rocket_motor", 1, "guidance_unit", 1, "warhead", 1, "fin_set", 1, "camera_module", 1);
        unit("tactical_missile", MUNITIONS, 1, PartSize.M, 50f, false,
                "solid_rocket_motor", 1, "guidance_unit", 2, "warhead", 1, "fin_set", 1, "camera_module", 1);
        unit("air_missile_e", MUNITIONS, 1, PartSize.M, 40f, false,
                "solid_rocket_motor", 1, "guidance_unit", 2, "warhead", 1, "fin_set", 1, "camera_module", 1);
        unit("anti_ship_missile", MUNITIONS, 2, PartSize.L, 120f, false,
                "seeker_head", 1, "jet_engine", 1, "solid_rocket_motor", 3, "guidance_unit", 3, "warhead", 3, "fin_set", 2, "datalink_radio", 1);
        unit("anti_ship_missile_e", MUNITIONS, 2, PartSize.L, 96f, false,
                "seeker_head", 1, "jet_engine", 1, "solid_rocket_motor", 3, "guidance_unit", 2, "warhead", 4, "fin_set", 2);
        unit("tow_missile", MUNITIONS, 1, PartSize.M, 50f, false,
                "solid_rocket_motor", 2, "guidance_unit", 1, "warhead", 1, "fin_set", 1, "camera_module", 1);
        unit("spike_missile", MUNITIONS, 1, PartSize.M, 70f, false,
                "solid_rocket_motor", 2, "guidance_unit", 2, "warhead", 1, "fin_set", 1, "camera_module", 1);
        unit("atgm_missile_e", MUNITIONS, 1, PartSize.M, 55f, false,
                "solid_rocket_motor", 2, "guidance_unit", 1, "warhead", 2, "fin_set", 1, "camera_module", 1);
        unit("manpads", ASSEMBLY, 1, PartSize.M, 50f, true,
                "launch_canister", 1, "receiver", 1, "circuit_board", 2, "bracket", 2, "battery_pack", 1, "trigger_group", 1);
        unit("manpads_e", ASSEMBLY, 1, PartSize.M, 40f, true,
                "launch_canister", 1, "receiver", 1, "circuit_board", 1, "bracket", 2, "battery_pack", 1, "trigger_group", 1);
        unit("heavy_mg_e", ASSEMBLY, 1, PartSize.M, 28f, true,
                "rifle_barrel", 2, "receiver", 3, "trigger_group", 1, "frame_rail", 3, "gear", 2, "spring_kit", 2, "shaft", 1);
    }

    private static void sentriesAndAmmo() {
        // Section 3a & 3b: Close-in guns, flak, 5-inch/130mm, and eastern turrets
        unit("sentry_cram", ASSEMBLY, 4, PartSize.XL, 180f, true,
                "autocannon", 2, "compact_radar", 1, "fire_control_set", 1, "launcher_turntable", 1, "servo_pack", 4, "hull_plate", 12, "sensor_suite", 1);
        unit("sentry_cram_e", ASSEMBLY, 4, PartSize.XL, 145f, true,
                "autocannon", 2, "compact_radar", 1, "camera_module", 2, "launcher_turntable", 1, "servo_pack", 4, "hull_plate", 16, "sensor_suite", 1);
        unit("sentry_bofors", ASSEMBLY, 4, PartSize.XL, 200f, true,
                "autocannon", 2, "fire_control_set", 1, "launcher_turntable", 1, "servo_pack", 5, "hull_plate", 12, "radar_processor", 1);
        unit("sentry_bofors_e", ASSEMBLY, 4, PartSize.XL, 160f, true,
                "autocannon", 2, "camera_module", 2, "sensor_suite", 2, "launcher_turntable", 1, "servo_pack", 4, "hull_plate", 16);
        unit("sentry_5in", MUNITIONS, 2, PartSize.XL, 420f, true,
                "heavy_gun", 1, "armored_turret", 2, "fire_control_set", 2, "compact_radar", 2, "launcher_turntable", 1, "servo_pack", 4);
        unit("sentry_5in_e", MUNITIONS, 2, PartSize.XL, 340f, true,
                "heavy_gun", 1, "armored_turret", 2, "fire_control_set", 2, "compact_radar", 1, "launcher_turntable", 1, "servo_pack", 2, "hull_plate", 48);

        // Heavy and sniper add hull_plate 4; eastern twins swap housing for steel_plate 8 and 1 fewer camera/sensor
        unit("sentry_heavy", ASSEMBLY, 2, PartSize.L, 150f, true,
                "sentry_turret_housing", 2, "servo_pack", 4, "sensor_suite", 1, "camera_module", 2, "rifle_barrel", 2,
                "trigger_group", 1, "circuit_board", 3, "battery_pack", 3, "wiring_harness", 2, "hull_plate", 4);
        unit("sentry_50", ASSEMBLY, 2, PartSize.L, 170f, true,
                "sentry_turret_housing", 2, "servo_pack", 3, "sensor_suite", 1, "camera_module", 2, "rifle_barrel", 2,
                "receiver", 2, "trigger_group", 1, "circuit_board", 3, "battery_pack", 2, "wiring_harness", 2, "hull_plate", 4);
        unit("sentry_light_e", ASSEMBLY, 1, PartSize.M, 75f, true,
                "steel_plate", 8, "servo_pack", 2, "rifle_barrel", 1, "trigger_group", 1, "circuit_board", 2, "battery_pack", 1, "wiring_harness", 1);
        unit("sentry_heavy_e", ASSEMBLY, 2, PartSize.L, 120f, true,
                "steel_plate", 16, "servo_pack", 4, "camera_module", 1, "rifle_barrel", 2, "trigger_group", 1,
                "circuit_board", 3, "battery_pack", 3, "wiring_harness", 2, "hull_plate", 4);
        unit("sentry_rifle_e", ASSEMBLY, 2, PartSize.M, 90f, true,
                "steel_plate", 8, "servo_pack", 2, "rifle_barrel", 1, "receiver", 1, "trigger_group", 1, "circuit_board", 2, "battery_pack", 1, "wiring_harness", 1);
        unit("sentry_50_e", ASSEMBLY, 2, PartSize.L, 136f, true,
                "steel_plate", 16, "servo_pack", 3, "camera_module", 1, "rifle_barrel", 2, "receiver", 2,
                "trigger_group", 1, "circuit_board", 3, "battery_pack", 2, "wiring_harness", 2, "hull_plate", 4);
        unit("sentry_robot_e", ASSEMBLY, 2, PartSize.M, 120f, true,
                "steel_plate", 8, "servo_pack", 2, "camera_module", 1, "rifle_barrel", 1, "receiver", 1,
                "circuit_board", 4, "battery_pack", 2, "wiring_harness", 2, "track_drive_kit", 1);

        // New Eastern ammo
        unit("ammo_30mm_belt", MUNITIONS, 2, PartSize.M, 70f, true,
                "cartridge_case", 42, "minecraft:gunpowder", 60, "minecraft:iron_ingot", 18, "wiring_harness", 1);
        unit("ammo_130mm_shell", MUNITIONS, 1, PartSize.L, 75f, true,
                "cartridge_case", 38, "minecraft:gunpowder", 64, "minecraft:iron_ingot", 32, "warhead", 1);
    }

    private static void aircraft() {
        // Section 2d: Aircraft (JIG tier 4). Existing jets keep their AeroJobs ids ("jig_fighter_jet", "jig_stealth_jet")
        add("jig_fighter_jet", "fighter_jet", JIG, 4, PartSize.XL, 600f, 1, null, true,
                "airframe_structure", 4, "landing_gear_assembly", 1, "turbojet_engine", 2, "cockpit_set", 1,
                "mission_computer", 4, "compact_radar", 4, "weapon_station_set", 4, "autocannon", 1, "titanium_plate", 60);
        unit("jet_medium_e", JIG, 4, PartSize.XL, 480f, true,
                "airframe_structure", 4, "landing_gear_assembly", 1, "turbojet_engine", 2, "cockpit_set", 1,
                "mission_computer", 3, "compact_radar", 4, "weapon_station_set", 4, "autocannon", 1, "titanium_plate", 40);
        unit("jet_light_w", JIG, 4, PartSize.XL, 480f, true,
                "airframe_structure", 2, "landing_gear_assembly", 1, "turbojet_engine", 1, "cockpit_set", 1,
                "mission_computer", 2, "compact_radar", 3, "weapon_station_set", 3, "autocannon", 1, "titanium_plate", 40);
        unit("jet_light_e", JIG, 4, PartSize.XL, 385f, true,
                "airframe_structure", 2, "landing_gear_assembly", 1, "turbojet_engine", 2, "cockpit_set", 1,
                "mission_computer", 1, "compact_radar", 2, "weapon_station_set", 3, "autocannon", 1);
        unit("jet_strike_w", JIG, 4, PartSize.XL, 720f, true,
                "airframe_structure", 5, "landing_gear_assembly", 1, "turbojet_engine", 1, "cockpit_set", 2,
                "mission_computer", 9, "compact_radar", 8, "weapon_station_set", 6, "stealth_skin_panel", 28, "stealth_inlet_duct", 2, "autocannon", 1);
        add("jig_stealth_jet", "stealth_jet", JIG, 4, PartSize.XL, 840f, 1, null, true,
                "airframe_structure", 6, "landing_gear_assembly", 1, "turbojet_engine", 2, "cockpit_set", 2,
                "mission_computer", 10, "compact_radar", 10, "weapon_station_set", 6, "stealth_skin_panel", 36, "stealth_inlet_duct", 4, "autocannon", 1);
        unit("jet_stealth_e", JIG, 4, PartSize.XL, 670f, true,
                "airframe_structure", 6, "landing_gear_assembly", 1, "turbojet_engine", 2, "cockpit_set", 2,
                "mission_computer", 6, "compact_radar", 8, "weapon_station_set", 6, "stealth_skin_panel", 20, "autocannon", 1);

        // Strategic Bombers (JIG tier 4)
        unit("bomber_stealth_w", JIG, 4, PartSize.XL, 1200f, true,
                "airframe_structure", 12, "landing_gear_assembly", 2, "turbojet_engine", 4, "cockpit_set", 2,
                "mission_computer", 14, "compact_radar", 12, "weapon_station_set", 10, "stealth_skin_panel", 64, "stealth_inlet_duct", 8);
        unit("bomber_fast_w", JIG, 4, PartSize.XL, 1020f, true,
                "airframe_structure", 12, "landing_gear_assembly", 2, "turbojet_engine", 4, "cockpit_set", 2,
                "mission_computer", 10, "compact_radar", 10, "weapon_station_set", 10, "stealth_skin_panel", 24, "titanium_plate", 64);
        unit("bomber_heavy_w", JIG, 4, PartSize.XL, 900f, true,
                "airframe_structure", 14, "landing_gear_assembly", 3, "turbojet_engine", 4, "cockpit_set", 2,
                "mission_computer", 8, "compact_radar", 8, "weapon_station_set", 10, "titanium_plate", 64);
        unit("bomber_fast_e", JIG, 4, PartSize.XL, 960f, true,
                "airframe_structure", 12, "landing_gear_assembly", 2, "turbojet_engine", 4, "cockpit_set", 2,
                "mission_computer", 8, "compact_radar", 8, "weapon_station_set", 8, "titanium_plate", 64);
        unit("bomber_heavy_e", JIG, 4, PartSize.XL, 780f, true,
                "airframe_structure", 12, "landing_gear_assembly", 3, "jet_engine", 4, "cockpit_set", 2,
                "mission_computer", 5, "compact_radar", 6, "weapon_station_set", 8, "aluminum_plate", 64);

        // Helicopters (JIG tier 3/4)
        unit("attack_helicopter", JIG, 3, PartSize.XL, 360f, false,
                "jet_engine", 2, "rotor_gearbox", 1, "composite_rotor_blade", 4, "composite_panel", 2,
                "weapon_station_set", 2, "autocannon", 1, "fire_control_set", 1, "mission_computer", 1, "landing_gear_assembly", 1);
        unit("heli_attack_e", JIG, 3, PartSize.XL, 290f, false,
                "jet_engine", 2, "rotor_gearbox", 1, "composite_rotor_blade", 5, "hull_plate", 24,
                "weapon_station_set", 2, "autocannon", 1, "fire_control_set", 2, "compact_radar", 1, "datalink_radio", 2);
        unit("transport_helicopter", JIG, 3, PartSize.XL, 280f, false,
                "jet_engine", 2, "rotor_gearbox", 2, "composite_rotor_blade", 4, "composite_panel", 4,
                "body_panel", 24, "avionics_suite", 1, "landing_gear_assembly", 1);
        unit("heli_transport_e", JIG, 3, PartSize.XL, 225f, false,
                "jet_engine", 2, "rotor_gearbox", 2, "composite_rotor_blade", 5, "body_panel", 32,
                "frame_rail", 12, "landing_gear_assembly", 1);
        unit("heavy_lift_helicopter", JIG, 3, PartSize.XL, 320f, false,
                "jet_engine", 3, "rotor_gearbox", 2, "composite_rotor_blade", 6, "composite_panel", 10,
                "gear", 8, "shaft", 4, "body_panel", 16, "frame_rail", 10, "circuit_board", 4);
        unit("helicopter", JIG, 3, PartSize.XL, 180f, false,
                "jet_engine", 1, "rotor_gearbox", 1, "composite_rotor_blade", 2, "gear", 4, "shaft", 2,
                "body_panel", 10, "frame_rail", 4, "fin_set", 1, "circuit_board", 2);
    }

    private static void legacyJobs() {
        // Section 7: Pre-update compatibility jobs (hidden from pickers, planner, and pricing; runnable only while a pre-update order is open)
        legacy("tank_old", "tank", ASSEMBLY, 4, 240f,
                "titanium_plate", 24, "steel_plate", 32, "vehicle_engine", 2, "circuit_board", 6, "wiring_harness", 4, "composite_armor_plate", 4);
        legacy("missile_battery_old", "missile_battery", VEHICLE, 2, 360f,
                "heavy_truck_chassis", 1, "launcher_turntable", 1, "launch_canister", 8, "servo_pack", 6, "hydraulic_ram_rod", 4,
                "datalink_radio", 2, "radar_processor", 1, "circuit_board", 12, "hull_plate", 12, "wiring_harness", 12);
        legacy("interceptor_old", "interceptor_missile", MUNITIONS, 2, 40f,
                "solid_rocket_motor", 2, "guidance_unit", 2, "warhead", 1, "fin_set", 2, "circuit_board", 4);
        legacy("cram_old", "sentry_cram", ASSEMBLY, 2, 240f,
                "sentry_turret_housing", 3, "servo_pack", 6, "sensor_suite", 2, "camera_module", 2, "rifle_barrel", 6,
                "receiver", 3, "gear", 6, "circuit_board", 5, "battery_pack", 4, "wiring_harness", 4);
        legacy("flak_old", "sentry_bofors", ASSEMBLY, 2, 260f,
                "sentry_turret_housing", 3, "servo_pack", 4, "sensor_suite", 1, "camera_module", 1, "rifle_barrel", 2,
                "receiver", 4, "body_panel", 4, "gear", 4, "circuit_board", 3, "battery_pack", 3, "wiring_harness", 3);
    }

    private static void buyers() {
        // Section 1 & 5c: Buyers pay 45% of list for the 15 components (always a loss vs buying at list/desk)
        buyer("ironvale_defense", 0.45, DefenseItems.COMPONENT_IDS);
        // Conservative 45% salvage/trade-in buyer for all new end products so every item has a buyer and zero arbitrage loops exist
        List<String> newEnd = new ArrayList<>();
        for (String id : DefenseBase.BASE.keySet()) {
            if (!DefenseItems.COMPONENT_IDS.contains(id)) newEnd.add(id);
        }
        buyer("ironvale_defense", 0.45, newEnd);
    }

    /** True when a legacy "_old" job may start on this machine: only while an open pre-update order still lacks pieces. */
    public static boolean legacyAllowed(ProductionMachineBlockEntity be, Job job) {
        if (job == null || !Jobs.LEGACY.contains(job.id())) return true;
        if (be == null || be.getLevel() == null || be.getLevel().getServer() == null) return false;
        String outPath = LEGACY_MAP.get(job.id());
        if (outPath == null) return false;
        return hasOpenLegacyOrder(be.getLevel().getServer(), Prices.ind(outPath));
    }

    /** True if any awarded pre-update (non-defense-country) order on the board still awaits this item. */
    public static boolean hasOpenLegacyOrder(MinecraftServer s, String namespacedItem) {
        if (s == null) return false;
        for (ContractBoard.Contract c : ContractBoard.get(s).contracts) {
            if (c.state == ContractBoard.S_AWARDED && c.item.equals(namespacedItem)
                    && c.delivered < c.qty && !DefenseContracts.ours(c)) {
                return true;
            }
        }
        return false;
    }

    /** Maps a moved job id to its "_old" fallback job id when an open pre-update order exists, else null. */
    public static String legacyIdFor(String jobId) {
        return switch (jobId) {
            case "tank" -> "tank_old";
            case "missile_battery" -> "missile_battery_old";
            case "interceptor_missile" -> "interceptor_old";
            case "sentry_cram" -> "cram_old";
            case "sentry_bofors" -> "flak_old";
            default -> null;
        };
    }
}
