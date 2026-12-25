/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.clients;

import net.indcomplex.economy.Prices;

import java.util.*;

public final class Customers {
    private Customers() {}

    public record Customer(String id, String name, String sells, List<String> goods) {}

    public static final Map<String, Customer> ALL = new LinkedHashMap<>();

    private static void add(String id, String name, String sells, String goods) {
        ALL.put(id, new Customer(id, name, sells, List.of(goods.split(" "))));
    }

    static {
        add("nimbusfield_cloud", "Nimbusfield Cloud", "servers, accelerator cards, AI chips",
                "compute_server storage_server ai_server accelerator_card ai_chip loaded_server_rack storage_drive");
        add("quillon_computers", "Quillon Computers", "PC parts and computers",
                "motherboard boxed_cpu processor_chip ram_kit graphics_card desktop_computer gaming_desktop workstation power_supply memory_module");
        add("pebblewave_mobile", "Pebblewave Mobile", "chips and laptops",
                "logic_chip memory_chip processor_chip power_chip laptop storage_drive");
        add("cardrift_automotive", "Cardrift Automotive Electronics", "car electronics",
                "power_chip logic_chip circuit_board sensor_suite flight_controller processor_chip");
        add("tinwhistle_robotics", "Tinwhistle Robotics", "robot parts and robots",
                "servo_pack robot_chassis robot_arm cargo_drone shop_robot brushless_motor_set logic_chip power_chip");
        add("larkspur_telecom", "Larkspur Telecom Networks", "network gear",
                "network_switch datalink_radio compute_server power_chip logic_chip router");
        add("glimmerbox_games", "Glimmerbox Games", "game console parts",
                "graphics_card processor_chip memory_chip gaming_desktop ram_kit");
        add("willowmere_medical", "Willowmere Medical Systems", "hospital equipment electronics",
                "desktop_computer memory_chip logic_chip laptop circuit_board silicon_wafer");
        // the three aerospace and defense buyers: their goods come with the avionics package (AvionicsGoods has the same list)
        add("larkwing_avionics", "Larkwing Avionics", "aircraft electronics",
                "signal_chip hightemp_power_chip inertial_sensor_chip flight_computer engine_control_unit inertial_nav_unit encrypted_radio");
        add("tessaly_orbital", "Tessaly Orbital", "spacecraft electronics",
                "rad_processor_chip rad_memory_chip signal_chip crypto_chip flight_computer inertial_nav_unit star_tracker satcom_unit");
        add("wrenfield_defense", "Wrenfield Defense Electronics", "defense electronics, no weapons",
                "rad_processor_chip rad_memory_chip signal_chip inertial_sensor_chip crypto_chip satcom_unit encrypted_radio");
        add("thornbury_tool", "Thornbury Tool Supply", "shop tooling and drills",
                "end_mill_set collet_set lathe_chuck precision_vise drill_chuck planetary_gearset cordless_drill");
        add("maplecourt_home", "Maplecourt Home Goods", "kitchen and desk goods", "chef_knife espresso_machine mech_keyboard cordless_drill");
        add("riverbend_music", "Riverbend Music Works", "guitars and studio gear", "electric_guitar guitar_pickup_set guitar_neck mech_keyboard");
        add("harrowgate_medical", "Harrowgate Medical Group", "scanners, implants and hands", "mri_scanner prosthetic_hand hip_implant knee_implant");
    }

    private static final Set<String> CHIP = Set.of("silicon_wafer", "logic_chip", "power_chip", "memory_chip", "processor_chip", "ai_chip",
            "rad_processor_chip", "rad_memory_chip", "signal_chip", "hightemp_power_chip", "inertial_sensor_chip", "crypto_chip");
    private static final Set<String> BOX = Set.of("laptop", "desktop_computer", "gaming_desktop", "workstation", "network_switch",
            "robot_chassis", "cargo_drone", "datalink_radio", "flight_computer", "engine_control_unit", "inertial_nav_unit", "star_tracker", "satcom_unit", "encrypted_radio");
    private static final Set<String> BIG = Set.of("compute_server", "storage_server", "ai_server", "loaded_server_rack", "robot_arm", "shop_robot");

    /** 0 chips, 1 parts and cards, 2 computers and boxed units, 3 servers and robots. */
    public static int size(String path) {
        if (path.equals("mri_scanner")) return 3;
        if (net.indcomplex.goods.Goods.BOXED.contains(path)) return 2;
        return CHIP.contains(path) ? 0 : BIG.contains(path) ? 3 : BOX.contains(path) ? 2 : 1;
    }

    public static boolean is(String issuer) { return ALL.containsKey(issuer); }

    /** What this customer buys that exists in this game. */
    public static List<String> goods(String id) {
        List<String> out = new ArrayList<>();
        Customer c = ALL.get(id);
        if (c != null) for (String p : c.goods)
            if (Prices.priced("indcomplex:" + p) && !net.indcomplex.core.Lanes.hidden("indcomplex:" + p)) out.add("indcomplex:" + p);
        return out;
    }
}
