/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.core.Companies;
import net.indcomplex.material.Metal;

import java.util.*;

/** What each supplier sells and at what markup. Quotes = base x markup x daily fluctuation x bulk discount. */
public final class Catalog {
    private Catalog() {}

    /** Items Rusty's Salvage may stock (a few random ones each day, at salvage prices). */
    private static final String[] RUSTY_POOL = {"indcomplex:steel_ingot", "indcomplex:aluminum_ingot", "indcomplex:steel_plate",
            "indcomplex:aluminum_plate", "indcomplex:nickel_ingot", "minecraft:copper_ingot", "minecraft:iron_ingot",
            "indcomplex:spring_kit", "indcomplex:circuit_board", "indcomplex:wiring_harness", "indcomplex:carbide_insert",
            "indcomplex:manual_lathe", "indcomplex:manual_mill", "indcomplex:assembly_bay", "indcomplex:steel_nugget",
            "indcomplex:aluminum_nugget", "indcomplex:titanium_nugget", "indcomplex:battery_pack"};

    private static long rustyDay = Long.MIN_VALUE; private static Set<String> rustyCache = Set.of();
    public static synchronized Set<String> rustyToday(long day) {
        if (day != rustyDay || rustyCache.isEmpty()) { rustyCache = rustyCompute(day); rustyDay = day; }
        return rustyCache;
    }
    private static Set<String> rustyCompute(long day) {
        List<String> pool = new ArrayList<>();
        for (String s : RUSTY_POOL) if (Prices.priced(s)) pool.add(s);
        Collections.shuffle(pool, new Random(day * 7919L + 13));
        Set<String> out = new LinkedHashSet<>();
        boolean machine = false;
        for (String s : pool) {
            if (out.size() >= 8) break;
            out.add(s);
        }
        // guarantee one used machine in the window when any exists
        for (String s : out) if (Prices.cat(s).equals(Prices.MACHINE)) machine = true;
        if (!machine) for (String s : pool) if (Prices.cat(s).equals(Prices.MACHINE)) { out.add(s); break; }
        return out;
    }

    /** Aircraft, engines, rockets, satellites and ships: no shop sells them, so their orders can pay for the equipment. */
    private static final Set<String> NEVER_SOLD = Set.of("fighter_jet", "stealth_jet", "helicopter", "attack_helicopter", "transport_helicopter", "heavy_lift_helicopter",
            "jet_engine", "rocket_engine", "orbital_rocket", "launch_pad", "recon_satellite", "comms_satellite", "gps_satellite", "patrol_boat", "gunboat", "cargo_freighter",
            "cold_plate", "rack_rails",
            "silicon_ore", "deepslate_silicon_ore",
            // 042 airdef: below (ready-made only at the air defense spots and the fit-out crew; "launcher" is on a nation shop's word list)
            "radar_dish", "sam_launcher", "missile_battery", "array_radar", "interceptor_missile", "airdef_station", "airdef_wall", "ops_chair", "ops_cabinet",
            "heavy_truck_chassis", "antenna_panel", "radar_processor", "launch_canister", "launcher_turntable",
            "cruise_missile", "lrasm_missile", "jassm_missile", "aegis_console",   // 043 navy & aegis: made in munitions/assembly cell only
            // 043 defense_industry: 15 defense components + Eastern twins & new defense models (never leaked by nation shops)
            "heavy_engine_pack", "track_set", "wheel_drive_set", "rotor_gearbox", "armored_hull", "armored_turret",
            "heavy_gun", "autocannon", "fire_control_set", "seeker_head", "laser_unit", "compact_radar",
            "mission_computer", "weapon_station_set", "cockpit_set",
            "tank_e", "ifv_w", "ifv_e", "carrier_e", "mrap_w", "mrap_e", "armored_truck",
            "shorad_w", "shorad_e", "laser_w", "sam_long_e", "sam_radar_e", "radar_dish_e", "aa_gun_e",
            "interceptor_e", "short_missile_e", "air_missile_e", "anti_ship_missile_e", "atgm_missile_e", "manpads_e", "heavy_mg_e",
            "ammo_30mm_belt", "ammo_130mm_shell",
            "sentry_cram_e", "sentry_light_e", "sentry_heavy_e", "sentry_rifle_e", "sentry_50_e", "sentry_bofors_e", "sentry_5in_e", "sentry_robot", "sentry_robot_e",
            "jet_light_w", "jet_light_e", "jet_medium_e", "jet_strike_w", "jet_stealth_e", "heli_attack_e", "heli_transport_e",
            "bomber_stealth_w", "bomber_fast_w", "bomber_heavy_w", "bomber_fast_e", "bomber_heavy_e",
            "trident_slbm", "bulava_slbm", "conventional_rv", "nuclear_warhead",
            "marine_reactor_core", "pressure_hull_ring", "anechoic_cladding", "pumpjet_propulsor", "sonar_sphere_array", "slbm_launch_tube");

    /** Markup of a supplier for an item (0 = not sold). */
    public static double markup(String sup, String id, long day) {
        if (sup.equals("skyfield_robotics") && id.equals("indcomplex:humanoid_robot")) return net.indcomplex.core.Lanes.on("plants") ? 1.0 : 0;
        if (net.indcomplex.core.Lanes.hidden(id)) return 0;   // a switched-off feature sells nothing
        if (!Prices.priced(id)) return 0;
        if (id.startsWith("indcomplex:") && NEVER_SOLD.contains(Prices.path(id))) return 0;
        String cat = Prices.cat(id);
        String p = Prices.path(id);
        Metal m = Prices.metalOf(id);
        if (sup.equals("bedrock_builders") && java.util.Set.of("indcomplex:wall_shelf", "indcomplex:tool_cabinet", "indcomplex:steel_shelving",
                "indcomplex:bar_stock_rack", "indcomplex:storage_workbench", "indcomplex:pallet_rack").contains(id)) return 1.0;
        if (sup.equals("volt_wire") && net.indcomplex.chips.FabLane.soldByVoltWire(id)) return p.equals("tin_cartridge") ? 1.0 : 1.6;   // imported chips and cards at a markup
        switch (sup) {
            case "skyline_metals":
                return switch (cat) { case Prices.METAL -> 1.28; case Prices.BOUGHT -> 1.40; case Prices.TOOLING -> 1.35; default -> 0; };
            case "keystone_steel": return cat.equals(Prices.METAL) && m == Metal.STEEL ? 1.0 : 0;
            case "great_lakes_steel": return cat.equals(Prices.METAL) && m == Metal.STEEL ? 0.94 : 0;
            case "bauxite_bay": return cat.equals(Prices.METAL) && m == Metal.ALUMINUM ? 0.97 : 0;
            case "northfield_titanium": return cat.equals(Prices.METAL) && m == Metal.TITANIUM ? 1.0 : 0;
            case "apex_superalloys": return cat.equals(Prices.METAL) && (m == Metal.NICKEL || m == Metal.INCONEL) ? 1.0 : 0;
            case "sparrow_tooling": return cat.equals(Prices.TOOLING) || p.equals("jackhammer") || p.equals("ore_scanner") ? 1.0 : p.equals("spring_kit") ? 1.12 : 0;
            case "volt_wire": return p.matches("logic_chip|memory_chip|power_chip") ? 1.6 : p.matches("circuit_board|wiring_harness|battery_pack|solar_cell|spring_kit|photoresist|process_gas|uhp_water|fab_chemicals|mask_blank|solder_reel") ? 1.0 : 0;
            case "redline_chemical": return p.equals("propellant_charge") || p.equals("explosive_charge") ? 1.0 : 0;
            case "hartmann_machine_tools": return cat.equals(Prices.MACHINE) || p.equals("drill_rig") ? 1.0 : 0;
            case "bayside_shipyard": return p.equals("marine_engine") ? 1.05 : p.equals("hull_plate") || p.equals("propeller") || p.equals("export_dock") ? 1.0 : 0;
            case "ironvale_defense": return p.equals("vehicle_engine") || p.equals("coastal_asm_launcher") || p.equals("coastal_asm_launcher_e") || p.equals("heavy_naval_radar") ? 1.0 : 0;
            case "skyfield_robotics": return p.matches("conveyor_belt|robot_arm|part_bin|agv_robot|shop_robot|cargo_drone|drone_pad|charging_dock|task_tablet|shop_computer|ship_crate|command_console|network_key|display_panel|control_deck|video_wall_panel|lockdown_switch") ? 1.0 : 0;
            case "rustys_salvage": return rustyToday(day).contains(id) ? 0.60 : 0;
            case "bedrock_builders": return cat.equals(Prices.BLOCK) || cat.equals(Prices.MATERIAL) ? (m == null ? 1.15 : 0) : 0;
            case "greenfield_farms": return cat.equals(Prices.FOOD) ? 1.10 : 0;
            default: {
                var f = net.indcomplex.core.Shops.SELLERS.get(sup);
                if (f == null) return 0;
                try { return Math.max(0, f.of(id, day)); } catch (Exception e) { return 0; }
            }
        }
    }

    /** Rep tier needed to buy from this supplier (explosives are restricted). */
    public static int tierReq(String sup) { return sup.equals("redline_chemical") ? 2 : 0; }

    public static boolean sells(String sup, String id, long day) { return markup(sup, id, day) > 0; }

    /** Unit price (credits) at this quantity, before shipping/discount. */
    public static long unit(String sup, String id, long day, int qty) {
        if (id.startsWith("indcomplex:") && id.endsWith("_nugget")) return 0;   // nuggets were cheaper than the ingot they add up to
        double mk = markup(sup, id, day);
        if (mk <= 0) return 0;
        long fix = fixed(id);
        if (fix > 0) return fix;
        Long set = PriceRules.ASKS.get(id);   // a set asking price: no daily swing, bulk discount or market event
        long ask = set != null ? set : Math.max(1, Math.round(Prices.base(id) * mk * Prices.fluct(day, sup, id) * Prices.bulk(qty) * MarketEvents.askMult(sup, id, day)));
        return Math.max(ask, (long) Math.ceil(Prices.topBid(id, day) * (nationShop(sup) ? 1.16 : 1.06)));
    }

    /** Shop price that never moves with the day, the quantity or a sale (0 = the usual price). */
    public static long fixed(String id) {
        if (id.equals("indcomplex:humanoid_robot")) return 90000;
        if (!net.indcomplex.core.Lanes.on("robots")) return 0; return id.equals("indcomplex:agv_robot") ? 19000 : id.equals("indcomplex:shop_robot") ? 50000 : 0; }

    private static final java.util.Map<String, Boolean> NATION_SHOP = new java.util.concurrent.ConcurrentHashMap<>();
    /** Citizens get 8 % off here on top of the 5 % in-person price, so the margin over the best buyer has to be bigger. */
    private static boolean nationShop(String sup) {
        return NATION_SHOP.computeIfAbsent(sup, s -> net.indcomplex.factions.Nation.ALL.keySet().stream().anyMatch(n -> s.equals(n) || s.startsWith(n + "_")));
    }

    public static List<String> suppliers() {
        List<String> out = new ArrayList<>();
        for (Companies.Company c : Companies.ALL.values()) if (c.kind() == Companies.Kind.SUPPLIER || c.kind() == Companies.Kind.TRADER || c.id().equals("ironvale_defense")) out.add(c.id());
        return out;
    }

    /** Every item some supplier sells today. */
    public static Set<String> catalog(long day) {
        Set<String> out = new LinkedHashSet<>();
        for (String id : Prices.allIds()) for (String s : suppliers()) if (sells(s, id, day)) { out.add(id); break; }
        return out;
    }
}
