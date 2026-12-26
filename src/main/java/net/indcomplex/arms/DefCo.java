/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.arms;

import java.util.*;

/** The fictional defense companies: two per nation. Each buys certain kinds of goods and has a character. */
public final class DefCo {
    private DefCo() {}

    /** 042: finished air defense units are not in here: they are ordered on the Contracts page, which pays many times the list price. */
    public enum Cat {
        SMALL_ARMS("Small arms", "service_pistol", "carbine", "shotgun", "battle_rifle", "smg", "assault_rifle", "marksman_rifle", "light_machine_gun", "pistol_ammo", "rifle_ammo", "shotgun_shells", "bullpup_rifle", "combat_shotgun", "anti_materiel_rifle", "minigun", "bmg_ammo", "ammo_belt"),
        ARMOR("Armor", "ballistic_vest", "ballistic_helmet", "ballistic_pants", "ballistic_boots", "tactical_carrier", "tactical_helmet", "composite_armor_plate", "steel_plate"),
        MISSILES("Missiles and rockets", "tactical_missile", "warhead", "guidance_unit", "solid_rocket_motor", "rpg_launcher", "rpg_rocket", "frag_grenade", "manpads", "manpads_missile", "grenade_launcher", "grenade_40mm", "heavy_mg_50cal", "cannon_shell", "tank_shell", "anti_ship_missile"),
        VEHICLES("Vehicles", "pickup_truck", "apc", "tank", "mini_tank", "track_drive_kit", "vehicle_engine", "frame_rail", "body_panel", "heavy_truck_chassis"),
        AIRCRAFT("Aircraft parts", "jet_engine", "composite_rotor_blade", "stealth_skin_panel", "avionics_bay", "flight_controller", "uav_airframe", "propeller", "recon_uav", "fin_set", "antenna_panel"),
        METALS("Metals", "steel_ingot", "steel_plate", "aluminum_ingot", "aluminum_plate", "titanium_ingot", "titanium_plate", "nickel_ingot", "inconel_ingot", "inconel_plate");
        public final String label; public final List<String> items = new ArrayList<>();
        Cat(String label, String... ids) { this.label = label; for (String s : ids) items.add("indcomplex:" + s); }
    }

    /** priceMul: what they pay against list price; minGrade: worst machining grade they accept (-1 = any); bulk: minimum order size multiplier. */
    public record Co(String id, String name, String nation, int color, List<Cat> wants, double priceMul, int minGrade, double bulk, String note) {}

    public static final Map<String, Co> ALL = new LinkedHashMap<>();
    private static void add(String id, String name, String nation, int color, double mul, int grade, double bulk, String note, Cat... c) {
        ALL.put(id, new Co(id, name, nation, color, List.of(c), mul, grade, bulk, note));
    }
    static {
        add("krenz_waffen", "Kernstahl Works", "ostrand", 0xFFB02A2A, 1.30, 1, 1.0, "Pays the most, takes only top-grade parts.", Cat.SMALL_ARMS, Cat.METALS);
        add("halder_panzer", "Hollen Armor Works", "ostrand", 0xFF7A3030, 1.10, 2, 1.8, "Big orders for armor and vehicles.", Cat.VEHICLES, Cat.ARMOR);
        add("corvi_aero", "Corvi & Sarto Aerotecnica", "valemont", 0xFF3AA0D8, 1.35, 0, 0.8, "Clean, small, expensive aircraft work.", Cat.AIRCRAFT, Cat.MISSILES);
        add("bellandi_cantieri", "Bellandi Cantieri Armati", "valemont", 0xFF2C6FB0, 1.15, 2, 1.0, "Ship parts, light vehicles and armor.", Cat.VEHICLES, Cat.ARMOR, Cat.METALS);
        add("cordero_arms", "Cordero Frontier Arms", "red_mesa", 0xFFE0A030, 0.95, -1, 1.0, "Buys anything that shoots, asks no grades.", Cat.SMALL_ARMS, Cat.MISSILES);
        add("mesa_ordnance", "Mesa Iron & Ordnance", "red_mesa", 0xFFB86A20, 1.00, -1, 1.5, "Rockets, shells and raw metal in bulk.", Cat.MISSILES, Cat.METALS);
        add("okoro_riverworks", "Okoro Riverworks", "verdant", 0xFF3FA05A, 1.05, 3, 0.8, "Short on guns: small lots, fair prices.", Cat.SMALL_ARMS, Cat.METALS);
        add("kamau_light", "Kamau Light Industries", "verdant", 0xFF68C07A, 1.00, 3, 0.8, "Armor and light trucks for the river towns.", Cat.ARMOR, Cat.VEHICLES);
        add("kroll_marine", "Kroll Marine Ordnance", "ironhaven", 0xFF2A8C9A, 1.25, 1, 1.6, "Shells and missiles by the crate, strict grades.", Cat.MISSILES, Cat.METALS);
        add("brask_aero", "Brask Aeronautics", "ironhaven", 0xFF4AB0C0, 1.20, 1, 1.0, "Jet and helicopter parts for the fleet air arm.", Cat.AIRCRAFT, Cat.ARMOR);
        add("marrow_chandlery", "Marrow & Teague Chandlery", "brinehold", 0xFF8A4AB0, 0.90, -1, 1.2, "Fences everything, pays a little less.", Cat.SMALL_ARMS, Cat.VEHICLES, Cat.METALS);
        add("blackwell_gunworks", "Blackwell Gunworks", "brinehold", 0xFF6A3A8A, 1.05, 3, 1.0, "Guns and rockets for the corsair fleets.", Cat.SMALL_ARMS, Cat.MISSILES);
        add("delacroix_trading", "Delacroix Trading Concern", "saltmarsh", 0xFF2E7A4A, 1.00, 3, 1.0, "Takes a bit of everything, sells it onward.", Cat.METALS, Cat.SMALL_ARMS, Cat.ARMOR);
        add("boudreau_delta", "Boudreau Delta Works", "saltmarsh", 0xFF4A9A6A, 0.95, 3, 1.4, "Boats, trucks and armor for the delta.", Cat.VEHICLES, Cat.ARMOR);
        // ten-nation additions: skipped at runtime while the nation id does not exist (see Arms.state / ArmsCheck)
        add("gletsch_precision", "Gletsch Precision", "tarnfell", 0xFFC9CED6, 1.40, 0, 0.7, "Sensors and tight-tolerance parts: only grade 0.", Cat.METALS, Cat.AIRCRAFT);
        add("hollin_optics", "Hollin Optics", "tarnfell", 0xFF8FB8D8, 1.30, 0, 0.6, "Sights and guidance glass, tiny expensive lots.", Cat.SMALL_ARMS, Cat.MISSILES);
        add("basalt_dynamics", "Basalt Dynamics", "kaldera", 0xFF8A2A1A, 1.15, 2, 1.8, "Armor and tanks, huge orders.", Cat.ARMOR, Cat.VEHICLES);
        add("combine_robotics", "Combine Robotics", "kaldera", 0xFFD05A20, 1.10, 2, 1.2, "Drones, robots and the metal to make them.", Cat.VEHICLES, Cat.METALS);
        add("longday_aero", "Longday Aerospace", "sunreach", 0xFFE0C040, 1.10, 1, 1.0, "Aircraft parts for the savanna fleets. Peaceful trade only.", Cat.AIRCRAFT);
        add("meridian_launch", "Meridian Launch", "sunreach", 0xFFF0A860, 1.05, 1, 1.0, "Rocket and satellite parts. No weapons.", Cat.AIRCRAFT, Cat.METALS);
    }
    /** Short names for narrow lists. */
    public static String shortName(Co c) {
        return switch (c.id()) {
            case "kroll_marine" -> "Kroll Marine"; case "corvi_aero" -> "Corvi & Sarto"; case "bellandi_cantieri" -> "Bellandi Cantieri";
            case "cordero_arms" -> "Cordero Arms"; case "mesa_ordnance" -> "Mesa Ordnance"; case "kamau_light" -> "Kamau Light";
            case "marrow_chandlery" -> "Marrow & Teague"; case "delacroix_trading" -> "Delacroix Trading"; case "boudreau_delta" -> "Boudreau Delta";
            case "okoro_riverworks" -> "Okoro Riverworks"; case "brask_aero" -> "Brask Aero"; case "blackwell_gunworks" -> "Blackwell Guns";
            default -> c.name().length() > 18 ? c.name().substring(0, 18) : c.name(); };
    }
    public static boolean live(Co c) { return net.indcomplex.factions.Nation.get(c.nation()) != null; }
    public static List<Co> of(String nation) { List<Co> o = new ArrayList<>(); for (Co c : ALL.values()) if (c.nation().equals(nation)) o.add(c); return o; }
    public static Co get(String id) { return ALL.get(id); }
}
