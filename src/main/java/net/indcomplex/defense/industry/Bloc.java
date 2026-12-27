/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Sides;
import net.indcomplex.licensing.Gate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 043 defense_industry: bloc-to-model mapping (Section 3d and Section 6).
 * West = Valemont, Sunreach, Verdant.
 * East = Ostrand, Ironhaven, Kaldera.
 * Middle/Neutral = Red Mesa, Saltmarsh, Tarnfell, Brinehold.
 * Rule: an Eastern nation NEVER orders or accepts a Western id; a Western nation NEVER orders or accepts an Eastern id.
 */
public final class Bloc {
    private Bloc() {}

    public enum Role {
        TANK("Main Battle Tank", "tank", "tank_e", 2, 8),
        IFV("Fighting Vehicle", "ifv_w", "ifv_e", 2, 6),
        CARRIER("Armored Carrier", "apc", "carrier_e", 2, 8),
        MRAP("Patrol Truck", "mrap_w", "mrap_e", 2, 8),
        SHORAD("Mobile Air Defense", "shorad_w", "shorad_e", 1, 4),
        LASER("Laser Air Defense Vehicle", "laser_w", null, 1, 2),
        SAM_BATTERY("Long-Range Missile Battery", "missile_battery", "sam_long_e", 1, 2),
        ARRAY_RADAR("Long-Range Radar Truck", "array_radar", "sam_radar_e", 1, 2),
        RADAR_DISH("Radar Dish", "radar_dish", "radar_dish_e", 2, 6),
        AA_GUN("Anti-Aircraft Gun", "aa_gun", "aa_gun_e", 2, 6),
        INTERCEPTOR("Interceptor Missile", "interceptor_missile", "interceptor_e", 4, 16),
        CIWS("Close-In Gun", "sentry_cram", "sentry_cram_e", 2, 12),
        FLAK("Medium Air Defense Turret", "sentry_bofors", "sentry_bofors_e", 2, 12),
        HEAVY_TURRET("Heavy Gun Turret", "sentry_5in", "sentry_5in_e", 2, 8),
        LIGHT_TURRET("Light Turret", "sentry_light", "sentry_light_e", 4, 12),
        HEAVY_MG_TURRET("Heavy Turret", "sentry_heavy", "sentry_heavy_e", 4, 12),
        RIFLE_TURRET("Rifle Turret", "sentry_rifle", "sentry_rifle_e", 4, 12),
        SNIPER_TURRET("Sniper Turret", "sentry_50", "sentry_50_e", 4, 12),
        JET_LIGHT("Light Fighter", "jet_light_w", "jet_light_e", 1, 3),
        JET_MEDIUM("Multirole Fighter", "fighter_jet", "jet_medium_e", 1, 3),
        JET_STRIKE("Strike Fighter", "jet_strike_w", null, 1, 2),
        JET_STEALTH("Stealth Fighter", "stealth_jet", "jet_stealth_e", 1, 2),
        HELI_ATTACK("Attack Helicopter", "attack_helicopter", "heli_attack_e", 1, 3),
        HELI_TRANSPORT("Transport Helicopter", "transport_helicopter", "heli_transport_e", 1, 3);

        public final String label, west, east;
        public final int minQty, maxQty;
        Role(String label, String west, String east, int minQty, int maxQty) {
            this.label = label; this.west = west; this.east = east; this.minQty = minQty; this.maxQty = maxQty;
        }
    }

    /** Short model names for clear refusal messages ("Ostrand flies and drives its own models: Tverd, not Bulwark"). */
    private static final Map<String, String> SHORT_NAMES = new LinkedHashMap<>();
    static {
        SHORT_NAMES.put("tank", "Bulwark"); SHORT_NAMES.put("tank_e", "Tverd");
        SHORT_NAMES.put("ifv_w", "Catamount"); SHORT_NAMES.put("ifv_e", "Dornik");
        SHORT_NAMES.put("apc", "Pronghorn"); SHORT_NAMES.put("carrier_e", "Brodar");
        SHORT_NAMES.put("mrap_w", "Anvil"); SHORT_NAMES.put("mrap_e", "Kamen");
        SHORT_NAMES.put("shorad_w", "Kingbird"); SHORT_NAMES.put("shorad_e", "Strazhar");
        SHORT_NAMES.put("laser_w", "Lantern");
        SHORT_NAMES.put("missile_battery", "Missile Battery"); SHORT_NAMES.put("sam_long_e", "Stolb Launcher");
        SHORT_NAMES.put("array_radar", "Array Radar"); SHORT_NAMES.put("sam_radar_e", "Stolb Radar");
        SHORT_NAMES.put("radar_dish", "Radar Dish"); SHORT_NAMES.put("radar_dish_e", "Eastern Radar Dish");
        SHORT_NAMES.put("aa_gun", "AA Gun"); SHORT_NAMES.put("aa_gun_e", "Eastern AA Gun");
        SHORT_NAMES.put("interceptor_missile", "Western Interceptor"); SHORT_NAMES.put("interceptor_e", "Eastern Interceptor");
        SHORT_NAMES.put("sentry_cram", "CRAM"); SHORT_NAMES.put("sentry_cram_e", "Gromnik");
        SHORT_NAMES.put("sentry_bofors", "50 mm Gun Turret"); SHORT_NAMES.put("sentry_bofors_e", "Kostyor");
        SHORT_NAMES.put("sentry_5in", "5-inch Turret"); SHORT_NAMES.put("sentry_5in_e", "Kamnik");
        SHORT_NAMES.put("sentry_light", "Light Sentry"); SHORT_NAMES.put("sentry_light_e", "Storozh");
        SHORT_NAMES.put("sentry_heavy", "Heavy Sentry"); SHORT_NAMES.put("sentry_heavy_e", "Tesak");
        SHORT_NAMES.put("sentry_rifle", "Rifle Sentry"); SHORT_NAMES.put("sentry_rifle_e", "Rubak");
        SHORT_NAMES.put("sentry_50", "Sniper Sentry"); SHORT_NAMES.put("sentry_50_e", "Dalnik");
        SHORT_NAMES.put("jet_light_w", "Redtail"); SHORT_NAMES.put("jet_light_e", "Vetra");
        SHORT_NAMES.put("fighter_jet", "Stormcrow"); SHORT_NAMES.put("jet_medium_e", "Grozna");
        SHORT_NAMES.put("jet_strike_w", "Halberd");
        SHORT_NAMES.put("stealth_jet", "Vesper"); SHORT_NAMES.put("jet_stealth_e", "Cernik");
        SHORT_NAMES.put("attack_helicopter", "Attack Helicopter"); SHORT_NAMES.put("heli_attack_e", "Eastern Attack Helicopter");
        SHORT_NAMES.put("transport_helicopter", "Transport Helicopter"); SHORT_NAMES.put("heli_transport_e", "Eastern Transport Helicopter");
    }

    /** Middle nations' mixed line-ups (Section 3d). */
    private static final Map<Role, String> RED_MESA = Map.of(
            Role.CARRIER, "apc", Role.IFV, "ifv_e", Role.TANK, "tank_e",
            Role.JET_LIGHT, "jet_light_w", Role.MRAP, "mrap_e", Role.CIWS, "sentry_cram_e",
            Role.FLAK, "sentry_bofors_e", Role.AA_GUN, "aa_gun_e"
    );
    private static final Map<Role, String> SALTMARSH = Map.of(
            Role.CARRIER, "carrier_e", Role.MRAP, "mrap_w", Role.JET_LIGHT, "jet_light_e",
            Role.JET_MEDIUM, "fighter_jet", Role.CIWS, "sentry_cram", Role.FLAK, "sentry_bofors",
            Role.AA_GUN, "aa_gun"
    );
    private static final Set<String> STEALTH_ROLES = Set.of("stealth_jet", "jet_stealth_e", "jet_strike_w");
    private static final Set<String> WESTERN_ONLY = Set.of(
            "tank", "ifv_w", "apc", "mrap_w", "shorad_w", "laser_w", "missile_battery", "array_radar",
            "radar_dish", "aa_gun", "interceptor_missile", "sentry_cram", "sentry_bofors", "sentry_5in",
            "sentry_light", "sentry_heavy", "sentry_rifle", "sentry_50", "sentry_robot",
            "jet_light_w", "fighter_jet", "jet_strike_w", "stealth_jet", "attack_helicopter", "transport_helicopter"
    );
    private static final Set<String> EASTERN_ONLY = Set.of(
            "tank_e", "ifv_e", "carrier_e", "mrap_e", "shorad_e", "sam_long_e", "sam_radar_e",
            "radar_dish_e", "aa_gun_e", "interceptor_e", "sentry_cram_e", "sentry_bofors_e", "sentry_5in_e",
            "sentry_light_e", "sentry_heavy_e", "sentry_rifle_e", "sentry_50_e", "sentry_robot_e",
            "jet_light_e", "jet_medium_e", "jet_stealth_e", "heli_attack_e", "heli_transport_e",
            "short_missile_e", "air_missile_e", "anti_ship_missile_e", "atgm_missile_e", "manpads_e", "heavy_mg_e",
            "ammo_30mm_belt", "ammo_130mm_shell"
    );

    /** +1 West, -1 East, 0 middle/neutral. */
    public static int side(String nation) { return Sides.defaultBloc(nation); }

    /** +1 if item is Western, -1 if Eastern, 0 if shared/civil. */
    public static int itemSide(String path) {
        if (path == null) return 0;
        String p = strip(path);
        if (WESTERN_ONLY.contains(p)) return 1;
        if (EASTERN_ONLY.contains(p)) return -1;
        return 0;
    }

    /** Resolves which exact item path this nation orders for a role, or null if it has no model for that role. */
    public static String pick(Role role, String nation) {
        if (role == null || nation == null) return null;
        return switch (nation) {
            case "valemont" -> role.west;
            case "sunreach", "verdant" -> (role == Role.JET_STEALTH || role == Role.JET_STRIKE) ? null : role.west;
            case "ostrand" -> role.east;
            case "ironhaven", "kaldera" -> role == Role.JET_STEALTH ? null : role.east;
            case "tarnfell" -> (role == Role.JET_STEALTH || role == Role.JET_STRIKE || role == Role.LASER) ? null : role.west;
            case "red_mesa" -> RED_MESA.get(role);
            case "saltmarsh" -> SALTMARSH.get(role);
            case "brinehold" -> role == Role.AA_GUN ? "aa_gun" : null;
            default -> null;
        };
    }

    /** True when this nation is allowed to order/buy this item (strictly enforces never-across-sides). */
    public static boolean allows(String nation, String itemId) {
        if (nation == null || itemId == null) return false;
        String p = strip(itemId);
        int nb = side(nation), ib = itemSide(p);
        if (nb > 0) return ib >= 0;
        if (nb < 0) return ib <= 0;
        // Middle nations: allow shared items and what their table explicitly lists
        if (ib == 0) return true;
        if ("tarnfell".equals(nation)) return ib > 0 && !STEALTH_ROLES.contains(p) && !p.equals("laser_w");
        if ("red_mesa".equals(nation)) return RED_MESA.containsValue(p);
        if ("saltmarsh".equals(nation)) return SALTMARSH.containsValue(p);
        if ("brinehold".equals(nation)) return p.equals("aa_gun");
        return false;
    }

    /** Role of an item path, or null if not a role-mapped weapon system. */
    public static Role roleOf(String itemId) {
        String p = strip(itemId);
        for (Role r : Role.values()) if (p.equals(r.west) || p.equals(r.east)) return r;
        return null;
    }

    /** True reason shown when offering the wrong side's model to a country contract. */
    public static String wrongSideMessage(String nation, String expectedPath, String offeredPath) {
        String n = Nation.shortName(nation);
        String exp = shortName(expectedPath);
        String off = shortName(offeredPath);
        return n + " flies and drives its own models: " + exp + ", not " + off;
    }

    public static String shortName(String itemId) {
        String p = strip(itemId);
        return SHORT_NAMES.getOrDefault(p, p);
    }

    /** Pay multiplier on P (Section 5b): Valemont 1.5, Ostrand 1.3, all others 1.0. */
    public static double payFactor(String nation) {
        if ("valemont".equals(nation)) return 1.5;
        if ("ostrand".equals(nation)) return 1.3;
        return 1.0;
    }

    /** Advance paid at signing (Section 5b): East 25%, West/others 10%. */
    public static double advanceShare(String nation) {
        return side(nation) < 0 ? 0.25 : 0.10;
    }

    /** Minimum nation standing required to sign a contract for this item (Section 6). */
    public static int minStanding(String itemId) {
        String p = strip(itemId);
        if (STEALTH_ROLES.contains(p)) return 60;
        Role r = roleOf(p);
        if (r == null) return 0;
        return switch (r) {
            case SAM_BATTERY, ARRAY_RADAR, SHORAD, LASER, JET_LIGHT, JET_MEDIUM, HELI_ATTACK, HELI_TRANSPORT -> 40;
            case TANK, IFV, CARRIER, MRAP -> 20;
            default -> 0;
        };
    }

    /** Defense license kind needed to build this item for country contracts, or null for shared/civil items. */
    public static String requiredLicense(String itemId) {
        int s = itemSide(itemId);
        return s > 0 ? Gate.DEFENSE_WEST : s < 0 ? Gate.DEFENSE_EAST : null;
    }

    static String strip(String id) {
        int c = id.indexOf(':');
        return c >= 0 ? id.substring(c + 1) : id;
    }
}
