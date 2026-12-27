/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import java.util.Locale;
import java.util.Set;

/**
 * 043 military blocs & equipment doctrine (BRIEF_ARSENAL / PLAN_ARSENAL):
 * Western nations use western air defense & laser tech; Eastern nations use eastern Stolb air defense and NEVER get lasers.
 * Middle / non-aligned nations get mixed conventional gear and no lasers.
 */
public final class FactionDoctrine {
    private FactionDoctrine() {}

    public enum Bloc { WESTERN, EASTERN, MIDDLE }

    /** Western alliance + armed western-aligned neutral. */
    private static final Set<String> WEST = Set.of("valemont", "sunreach", "verdant", "tarnfell");
    /** Eastern alliance: Russian/Chinese-inspired gear (Stolb), NO lasers ever. */
    private static final Set<String> EAST = Set.of("ostrand", "ironhaven", "kaldera");

    public static Bloc of(String nation) {
        if (nation == null || nation.isEmpty()) return Bloc.MIDDLE;
        String id = net.indcomplex.world.OldNames.fix(nation.toLowerCase(Locale.ROOT));
        if (WEST.contains(id)) return Bloc.WESTERN;
        if (EAST.contains(id)) return Bloc.EASTERN;
        return Bloc.MIDDLE;
    }

    public static boolean isWestern(String nation) { return of(nation) == Bloc.WESTERN; }
    public static boolean isEastern(String nation) { return of(nation) == Bloc.EASTERN; }

    /** Eastern and non-aligned factions NEVER get laser weapons or laser air defense. */
    public static boolean allowsLasers(String nation) { return isWestern(nation); }

    /** Whether this nation may field or sell the given weapon/defense item id. */
    public static boolean allowsWeapon(String nation, String weaponId) {
        if (weaponId == null || weaponId.isEmpty()) return true;
        String id = weaponId.toLowerCase(Locale.ROOT);
        if (id.contains("laser")) return allowsLasers(nation);
        return true;
    }

    /** 043: whether this nation deploys active laser CIWS/sentry turrets on its primary bases (Valemont US-tier specialty; strictly NEVER Eastern). */
    public static boolean usesLaserSentry(String nation) {
        if (nation == null || nation.isEmpty()) return false;
        String id = net.indcomplex.world.OldNames.fix(nation.toLowerCase(Locale.ROOT));
        return id.equals("valemont") && allowsLasers(id);
    }

    /** 043: bloc-appropriate 4th/5th-gen fighter/stealth airframe ids (`indc_air:<id>`) for military airbases. */
    public static String[] airframes(String nation) {
        String id = nation == null ? "" : net.indcomplex.world.OldNames.fix(nation.toLowerCase(Locale.ROOT));
        if (id.equals("valemont")) return new String[]{"stealth_jet", "jet_strike_w", "fighter_jet", "jet_light_w"};       // F-22, F-35, F-15, F-16
        if (id.equals("sunreach") || id.equals("verdant")) return new String[]{"jet_strike_w", "fighter_jet", "jet_light_w"}; // F-35, F-15, F-16
        if (id.equals("tarnfell")) return new String[]{"fighter_jet", "jet_light_w"};                                         // Western-aligned neutral: F-15, F-16
        if (id.equals("ostrand") || id.equals("ironhaven")) return new String[]{"jet_stealth_e", "jet_medium_e", "jet_light_e"}; // J-20, Su-27, MiG-29
        if (id.equals("kaldera")) return new String[]{"jet_medium_e", "jet_light_e"};                                         // Su-27, MiG-29
        if (id.equals("red_mesa") || id.equals("brinehold")) return new String[]{"jet_light_w", "jet_medium_e"};              // regional mix
        return new String[]{"jet_light_w", "jet_light_e"};                                                                     // saltmarsh / independent mix
    }

    /** Whether this airframe id uses the StealthJet entity type (true) or Fighter entity type (false). */
    public static boolean isStealthAirframe(String airframeId) {
        return "stealth_jet".equals(airframeId) || "jet_strike_w".equals(airframeId) || "jet_stealth_e".equals(airframeId);
    }

    /** Ground armor label for inspections & reports (tank + APC match TankModel / GroundModels via Sides.bloc). */
    public static String armorDoctrine(String nation) {
        return switch (of(nation)) {
            case WESTERN -> "M1A2 Abrams + Stryker";
            case EASTERN -> "T-90M + BTR-82A";
            case MIDDLE -> "Regional MBT + Wheeled APC";
        };
    }

    /** Number of Large Naval Bases along this nation's coastline (Valemont 5, East 2-4 each, others 2-3 each). */
    public static int navalLargeCount(String nation) {
        String id = nation == null ? "" : net.indcomplex.world.OldNames.fix(nation.toLowerCase(Locale.ROOT));
        return switch (id) {
            case "valemont" -> 5;
            case "ironhaven" -> 4;
            case "ostrand" -> 3;
            case "kaldera" -> 2;
            case "sunreach", "brinehold" -> 3;
            default -> 2; // verdant, red_mesa, saltmarsh, tarnfell
        };
    }

    /** Number of Small Coastal Patrol Stations along this nation's coastline. */
    public static int navalPatrolCount(String nation) {
        String id = nation == null ? "" : net.indcomplex.world.OldNames.fix(nation.toLowerCase(Locale.ROOT));
        return switch (id) {
            case "valemont" -> 3;
            case "ostrand", "ironhaven", "kaldera", "sunreach", "saltmarsh", "brinehold" -> 2;
            default -> 1; // verdant, red_mesa, tarnfell
        };
    }

    /** US-based Valemont equips EVERY naval base & patrol station with LRASM/JASSM anti-ship launchers + 500-block phased-array naval radar. */
    public static boolean hasAllBaseLrasm(String nation) {
        return "valemont".equals(nation == null ? "" : net.indcomplex.world.OldNames.fix(nation.toLowerCase(Locale.ROOT)));
    }

    /** Naval coastal radar detection range in blocks (Valemont 500m high-power phased array; others shorter). */
    public static int navalRadarRange(String nation, boolean large) {
        if (hasAllBaseLrasm(nation)) return 500;
        return isEastern(nation) ? (large ? 360 : 240) : (large ? 380 : 260);
    }

    /** Preferred long-range SAM battery block id for this nation's forces and bases. */
    public static String longRangeBattery(String nation) {
        return isEastern(nation) ? net.indcomplex.airdef.AirDef.STOLB : net.indcomplex.airdef.AirDef.BATTERY;
    }

    /** Preferred long-range radar truck block id for this nation's forces and bases. */
    public static String longRangeRadar(String nation) {
        return isEastern(nation) ? net.indcomplex.airdef.AirDef.STOLB_RADAR : net.indcomplex.airdef.AirDef.ARRAY_RADAR;
    }

    /** 043: Real-world bloc-authentic small arms contract list for each country/alliance. */
    public static String[] smallArms(String nation) {
        String id = nation == null ? "" : net.indcomplex.world.OldNames.fix(nation.toLowerCase(Locale.ROOT));
        return switch (id) {
            case "valemont" -> new String[]{
                    "indcomplex:carbine", "indcomplex:battle_rifle", "indcomplex:light_machine_gun",
                    "indcomplex:service_pistol", "indcomplex:combat_shotgun", "indcomplex:bolt_sniper",
                    "indcomplex:anti_materiel_rifle", "indcomplex:grenade_launcher", "indcomplex:rail_rifle",
                    "indcomplex:frag_grenade"
            };
            case "sunreach", "verdant" -> new String[]{
                    "indcomplex:battle_rifle", "indcomplex:carbine", "indcomplex:bullpup_rifle",
                    "indcomplex:smg", "indcomplex:light_machine_gun", "indcomplex:bolt_sniper",
                    "indcomplex:service_pistol", "indcomplex:combat_shotgun", "indcomplex:grenade_launcher",
                    "indcomplex:frag_grenade"
            };
            case "tarnfell" -> new String[]{
                    "indcomplex:bullpup_rifle", "indcomplex:smg", "indcomplex:bolt_sniper",
                    "indcomplex:service_pistol", "indcomplex:carbine", "indcomplex:frag_grenade"
            };
            case "ostrand", "kaldera" -> new String[]{
                    "indcomplex:assault_rifle", "indcomplex:marksman_rifle", "indcomplex:rpg_launcher",
                    "indcomplex:light_machine_gun", "indcomplex:shotgun", "indcomplex:heavy_revolver",
                    "indcomplex:bolt_sniper", "indcomplex:frag_grenade"
            };
            case "ironhaven" -> new String[]{
                    "indcomplex:assault_rifle", "indcomplex:bullpup_rifle", "indcomplex:marksman_rifle",
                    "indcomplex:rpg_launcher", "indcomplex:light_machine_gun", "indcomplex:service_pistol",
                    "indcomplex:frag_grenade"
            };
            default -> new String[]{ // brinehold, red_mesa, saltmarsh: regional mix
                    "indcomplex:assault_rifle", "indcomplex:carbine", "indcomplex:battle_rifle",
                    "indcomplex:marksman_rifle", "indcomplex:smg", "indcomplex:shotgun",
                    "indcomplex:rpg_launcher", "indcomplex:service_pistol", "indcomplex:frag_grenade"
            };
        };
    }

    /** Standard-issue rifle carried by a nation's armed Soldier entities. */
    public static net.indcomplex.defense.GunType soldierWeapon(String nation, String role, int seed) {
        String id = nation == null ? "" : net.indcomplex.world.OldNames.fix(nation.toLowerCase(Locale.ROOT));
        int k = Math.floorMod(seed, 10);
        return switch (id) {
            case "valemont" -> k < 5 ? net.indcomplex.defense.GunType.CARBINE
                    : k < 8 ? net.indcomplex.defense.GunType.RIFLE
                    : net.indcomplex.defense.GunType.LMG;
            case "sunreach", "verdant" -> k < 5 ? net.indcomplex.defense.GunType.RIFLE
                    : k < 8 ? net.indcomplex.defense.GunType.CARBINE
                    : net.indcomplex.defense.GunType.BULLPUP;
            case "tarnfell" -> k < 6 ? net.indcomplex.defense.GunType.BULLPUP
                    : k < 8 ? net.indcomplex.defense.GunType.SMG
                    : net.indcomplex.defense.GunType.CARBINE;
            case "ostrand", "kaldera" -> k < 7 ? net.indcomplex.defense.GunType.ASSAULT
                    : k < 9 ? net.indcomplex.defense.GunType.DMR
                    : net.indcomplex.defense.GunType.LMG;
            case "ironhaven" -> k < 6 ? net.indcomplex.defense.GunType.ASSAULT
                    : k < 9 ? net.indcomplex.defense.GunType.BULLPUP
                    : net.indcomplex.defense.GunType.DMR;
            default -> k < 4 ? net.indcomplex.defense.GunType.ASSAULT
                    : k < 7 ? net.indcomplex.defense.GunType.CARBINE
                    : net.indcomplex.defense.GunType.RIFLE;
        };
    }
}
