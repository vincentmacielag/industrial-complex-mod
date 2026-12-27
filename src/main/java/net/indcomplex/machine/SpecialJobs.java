/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.machine;

import net.minecraft.world.item.Item;

import java.util.List;

public final class SpecialJobs {
    private SpecialJobs() {}
    /** Item ids (without "indcomplex:") in the order the bay menu shows them under "Made elsewhere". */
    public static final List<String> LEFT_BAY = List.of(
            // aircraft
            "fighter_jet", "stealth_jet", "helicopter", "attack_helicopter", "transport_helicopter", "heavy_lift_helicopter",
            // engines and space
            "jet_engine", "rocket_engine", "fuel_tank", "payload_fairing", "recon_satellite", "comms_satellite", "gps_satellite",
            // ships & nuclear submarine components
            "patrol_boat", "gunboat", "cargo_freighter",
            "marine_reactor_core", "pressure_hull_ring", "anechoic_cladding", "pumpjet_propulsor", "sonar_sphere_array", "slbm_launch_tube",
            // medicine
            "street_adrenaline", "combat_stims", "black_tar", "tablet_press", "blister_packer", "centrifuge", "chromatography_column",
            "bioreactor_vessel", "lyophilizer", "cleanroom_air_handler", "sterile_filling_line", "hepa_filter_bank",
            // munitions
            "tactical_missile", "solid_rocket_motor", "guidance_unit", "warhead", "rpg_rocket", "frag_grenade", "grenade_40mm", "cannon_shell", "anti_ship_missile", "cruise_missile",
            // road vehicles
            "pickup_truck", "forklift", "apc", "car_hatchback", "car_sedan", "car_pickup", "car_van", "car_box_truck", "car_sports", "car_police",
            // second move: defense equipment
            "aa_gun", "missile_launcher", "sam_launcher",
            // second move: heavy industry, Robotic Assembly Line only
            "power_plant_kit",
            "steam_turbine_set_s", "steam_turbine_set_m", "steam_turbine_set_l", "gas_turbine_set_s", "gas_turbine_set_m", "gas_turbine_set_l",
            "hydro_turbine_set_s", "hydro_turbine_set_m", "hydro_turbine_set_l", "wind_turbine_set_s", "wind_turbine_set_m", "wind_turbine_set_l",
            "generator_set_l", "cooling_system_l", "steam_generator_l", "dsx_casting_cell", "composite_layup_cell", "tbc_coating_booth",
            "welding_robot", "aircraft_assembly_robot", "engine_test_stand", "display_wind_turbine_set", "display_wind_blade");

    /** The job as machines run it. The price table keeps reading the declared job, so a move never changes a price. */
    static Job place(Job j) {
        boolean cell = j.id().equals("aa_gun") || j.id().equals("missile_launcher") || j.id().equals("sam_launcher");
        boolean robot = !cell && LEFT_BAY.indexOf(j.id()) >= LEFT_BAY.indexOf("power_plant_kit");
        if (!cell && !robot) return j;
        return new Job(j.id(), j.output(), j.outCount(), cell ? MachineType.Kind.MUNITIONS : MachineType.Kind.ASSEMBLY,
                robot ? MachineType.ROBOTIC_LINE.tier : j.minTier(), j.inputs(), j.ticks(), j.metal(), j.graded());
    }

    /** A saved job this machine no longer runs: retired, or now another kind of machine. */
    public static boolean moved(MachineType type, Job j) {
        if (j != null && Jobs.LEGACY.contains(j.id()) && j.kind() == type.kind && j.minTier() <= type.tier) return false;
        return j != null && (Jobs.retired(j.id()) != null || j.kind() != type.kind || j.minTier() > type.tier);
    }
    /** Where the item is made now: a machine name, or the shipyard for ships. */
    public static String madeWhere(Item item) {
        List<MachineType> l = MakesIndex.machinesFor(item);
        return l.isEmpty() ? "Shipyard" : l.get(0).display;
    }
    /** One sentence for a chat message about a job that left a machine. */
    public static String movedText(Job j) {
        Item it = j.output().get();
        if (net.indcomplex.satellite.Retired.is(new net.minecraft.world.item.ItemStack(it))) return "Orbital Rockets are not made any more. This one is finished, then the cell is free.";
        return new net.minecraft.world.item.ItemStack(it).getHoverName().getString() + " is not made here any more. Now made on: " + madeWhere(it) + ".";
    }
}
