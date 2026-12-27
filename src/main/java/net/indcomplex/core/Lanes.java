/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Lanes {
    private Lanes() {}

    private static volatile Set<String> remote = Set.of();

    public static boolean on(String lane) { return !Config.lanesOff().contains(lane) && !remote.contains(lane); }

    static void remote(List<String> off) { remote = Set.copyOf(off); }

    public static void forget() { remote = Set.of(); }

    /** Changes when the list changes, for things built once (the manual). */
    public static String state() { return remote.toString() + Config.lanesOff(); }

    private static final Map<String, String> SHOWN_BY = new HashMap<>();

    private static void of(String lane, String... keys) { for (String k : keys) SHOWN_BY.put(k, lane); }

    private static void goods(String lane, String... paths) { for (String p : paths) SHOWN_BY.put("indcomplex:" + p, lane); }

    static {
        goods("space", "launch_mount", "landing_pad", "flight_console", "tracking_dish", "propellant_tank", "flame_deflector", "liquid_oxygen");
        of("heli", "topic:helicopters", "app:flights");
        of("fabstaff", "topic:chipfab_people");
        of("careers", "topic:skills_crew", "topic:rivals_loans", "topic:big_projects");
        of("space", "topic:space_site", "topic:space_rocket", "topic:space_engine_test", "topic:space_launch", "topic:space_jobs");
        goods("bigrides", "locomotive", "rail_bogie", "traction_motor", "prime_mover", "loco_cab", "salvage_submarine", "pressure_dome",
                "thruster_pod", "manipulator_arm", "life_support_pack", "salvage_crate", "brass_sextant");
        of("bigrides", "topic:drive_loco", "topic:salvage_sub");
        goods("cargo", "dispatch_desk", "loading_bay", "port_office", "cargo_pier", "cargo_shed", "cargo_crane");
        of("cargo", "app:cargo", "topic:shipping_company", "topic:shipping_abroad", "topic:own_port");
        of("haul", "app:hauling", "topic:hauling");
        of("company", "app:companies", "topic:companies");
        goods("pharma", "formula_drum", "culture_media", "vial_pack", "pack_stock", "gmp_air_unit",
                "allergy_tablets", "rehydration_salts", "saline_vials", "vaccine_vials", "injector_pens");
        of("pharma", "topic:pharma_lab", "topic:medicine_works");
        of("tech", "topic:computers", "topic:techcooling", "topic:officecomputers");
        goods("hq", "hq_desk", "hq_wall_screen");
        of("hq", "app:land", "app:sites", "topic:headquarters", "topic:land", "topic:sites");
        of("group", "topic:parent_company");
        of("data", "topic:datacenter");
        of("chips", "topic:chipfab");
        of("clients", "topic:electronics_customers");
        goods("fab", "wafer_saw", "euv_scanner", "tin_cartridge");
        of("fab", "topic:silicon");
        of("turnkey", "app:launch_site", "topic:launch_site", "topic:equipment", "topic:site_power");
        goods("big", "tower_section", "catch_arm", "liquid_methane");
        of("big", "topic:space_big_tower", "topic:space_big_rocket", "topic:space_big_flying", "topic:space_big_jobs");
        of("manage", "app:mybusinesses", "topic:my_businesses", "topic:hired_staff", "topic:launch_crew");
        of("estate", "topic:estate_site", "topic:estate_sorters", "topic:estate_hangars");
        of("siteworks", "topic:site_works");
        goods("rides", "motorcycle", "dirt_bike", "damper_set", "fairing_kit", "race_car", "jet_pump", "jet_ski",
                "coaster_track", "coaster_lift", "coaster_station", "coaster_brake", "coaster_support", "coaster_car", "coaster_loop");
        of("rides", "topic:rides", "topic:coaster");
        goods("clients", "rad_processor_wafer", "rad_memory_wafer", "signal_wafer", "hightemp_wafer", "inertial_wafer", "crypto_wafer", "rad_processor_chip", "rad_memory_chip", "signal_chip",
                "hightemp_power_chip", "inertial_sensor_chip", "crypto_chip", "flight_computer", "engine_control_unit", "inertial_nav_unit", "star_tracker", "satcom_unit", "encrypted_radio");
        of("clients", "topic:avionics");
        goods("moontrip", "crew_gantry", "crew_capsule", "moon_lander");
        of("moontrip", "topic:space_crew");
        goods("moon2", "moon_oxygen_plant", "lunar_lab", "rover_charger", "company_flag", "sample_kit");
        of("moon2", "topic:moon_more");
        goods("moonbase", "space_helmet", "space_suit_torso", "space_suit_legs", "space_suit_boots", "moon_console", "hab_kit", "power_kit", "pad_kit", "greenhouse_kit", "garage_kit", "lunar_builder_robot",
                "space_station_module", "planetary_rover", "space_telescope");
        of("moonbase", "topic:moon_base", "topic:space_products");
        // 040 moonsci: below
        goods("moonsci", "sample_analyser", "oxygen_extractor", "core_drill_rig", "seismometer_station", "survey_telescope", "regolith_printer", "ice_electrolyser", "cryo_freezer", "solar_mast",
                "rover_science_rig", "data_cartridge", "core_tube", "moon_data", "water_canister", "moon_brick", "moon_tile", "moon_brick_slab", "moon_brick_stairs", "printed_regolith");
        of("moonsci", "topic:moon_lab", "topic:moon_lab_staff");
        // 040 moonmis: below
        goods("moonmis", "moon_rock", "moon_regolith_sample", "basalt_core", "polar_ice_core", "meteorite_fragment", "moon_crystal", "core_drill", "moon_scanner", "survey_camera", "survey_station", "sample_rocket");
        of("moonmis", "topic:moon_missions", "app:moonjobs");
        goods("goods", "chuck_jaws", "end_mill_set", "collet_set", "lathe_chuck", "precision_vise",
                "drill_chuck", "planetary_gearset", "cordless_drill",
                "knife_blade", "chef_knife", "espresso_boiler", "espresso_machine", "key_switch_set", "keycap_set", "mech_keyboard", "guitar_body", "guitar_neck", "guitar_pickup_set", "electric_guitar",
                "mri_magnet_coil", "mri_gradient_coil", "mri_cryostat", "mri_scanner", "hip_stem", "hip_cup", "hip_implant", "prosthetic_hand");
        of("goods", "topic:shop_goods");
        goods("plants", "machine_build_bench", "welded_machine_base", "cast_machine_base", "epoxy_granite_base", "linear_rail_set", "box_way_set", "rolled_ball_screw_set", "ground_ball_screw_set", "belt_spindle", "highspeed_spindle", "stepper_drive_kit", "servo_drive_kit", "hobby_control_kit", "machine_enclosure", "strain_wave_gearbox", "rotary_actuator", "linear_actuator", "gripper_hand", "robot_torso", "humanoid_robot", "infusion_pump", "hospital_bed_kit", "exam_monitor", "surgical_tool_set", "hip_implant", "reactor_fuel_assembly", "fusion_fuel_cell", "gen_reactor", "gen_fusion");
        of("plants", "app:services", "topic:plants_build", "topic:plants_reactor", "topic:plants_services", "topic:plants_humanoid", "topic:plants_hospital");
        of("progress", "app:progress", "topic:progress", "topic:marks", "topic:research");
        goods("progress", "records_cabinet", "research_desk", "materials_tester", "cutting_rig", "al_li_ingot", "maraging_steel_ingot", "liner_alloy_ingot", "blade_alloy_ingot", "superconductor_wire", "reusable_tile");
        goods("labs", "propulsion_cell", "plasma_cell", "vacuum_chamber");
        // 0362 fencerun: below
        of("fencerun", "topic:fence_courier");
        of("tools", "topic:movers", "topic:measuring");
        goods("tools", "digital_caliper", "micrometer", "dial_indicator", "magnetic_base", "caliper_beam", "micrometer_frame");
        goods("platemill", "plate_rolling_mill");
        of("platemill", "topic:plate_mill");
        // 043 satellite
        goods("satellite", "satellite_assembly_station");
        of("satellite", "topic:satellite_station");
        goods("shipmissile", "anti_ship_missile");
        of("shipmissile", "topic:ship_missiles");
        // 040 parity
        of("plantdesk", "topic:plant_desk");
    }

    static { of("millserv", "app:mill", "topic:mill_service"); }
    // 042 milbase: below
    static { of("milbase", "app:base", "topic:my_base"); }
    // 042 milsite: below
    static { of("milsite", "topic:military_site"); }
    // 042 airdef: below
    static {
        goods("airdef", "heavy_truck_chassis", "array_radar", "missile_battery", "interceptor_missile", "airdef_station", "airdef_wall", "ops_chair", "ops_cabinet");
        of("airdef", "topic:air_defense");
        of("radarstation", "topic:radar_station");   // 043 radarstation
    }

    // 043 waterpump: below
    static { of("waterpump", "topic:water_pump"); }
    // 043 navy: below
    static { goods("cruise", "cruise_missile"); }
    // 043 chain: below
    static { of("supplychain", "topic:supply_chain"); }
    // 043 yard: below
    static {
        goods("navalyard", "naval_hull_block", "naval_armor_panel", "naval_gas_turbine", "naval_radar_face", "combat_computer", "naval_vls_module", "naval_deck_gun", "naval_ciws",
                "yard_gantry_crane", "section_welding_line", "naval_fitting_bay");
        of("navalyard", "topic:warship_yard");
    }
    // 043 sides: below
    static { of("sides", "topic:sides", "topic:countrywar"); }

    public static boolean hidden(String key) {
        String lane = SHOWN_BY.get(key);
        return lane != null && !on(lane);
    }
}
