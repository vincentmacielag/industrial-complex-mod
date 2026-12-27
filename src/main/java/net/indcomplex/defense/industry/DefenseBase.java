/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * 043 defense_industry:
 *  - BASE: frozen counter/market base values read BEFORE the job loop in Prices.build() so existing items
 *    keep their pre-update counter values (never spiking when recipes move to components) and the 15 new
 *    components keep their exact list prices.
 *  - ASK_P: dealer ask and country contract base pay (at nation factor 1.0) for all defense end products.
 */
public final class DefenseBase {
    private DefenseBase() {}

    /** Item path -> frozen base price (credits). Components = exact list price; old units = frozen counter base. */
    public static final Map<String, Long> BASE;
    /** Item path -> P (dealer price = contract pay at nation factor 1.0). */
    public static final Map<String, Long> ASK_P;

    static {
        Map<String, Long> b = new LinkedHashMap<>();
        // ---- 15 shared intermediate components (Section 1a list prices) ----
        b.put("heavy_engine_pack", 10_000L);
        b.put("track_set", 6_000L);
        b.put("wheel_drive_set", 4_000L);
        b.put("rotor_gearbox", 9_000L);
        b.put("armored_hull", 10_000L);
        b.put("armored_turret", 10_000L);
        b.put("heavy_gun", 9_000L);
        b.put("autocannon", 5_000L);
        b.put("fire_control_set", 5_000L);
        b.put("seeker_head", 7_500L);
        b.put("laser_unit", 45_000L);
        b.put("compact_radar", 12_000L);
        b.put("mission_computer", 40_000L);
        b.put("weapon_station_set", 8_000L);
        b.put("cockpit_set", 35_000L);

        // ---- Existing items with updated recipes: frozen counter values (Section 5c #4) ----
        b.put("tank", 35_888L);
        b.put("apc", 30_000L);
        b.put("armored_truck", 22_000L);
        b.put("sentry_cram", 19_375L);
        b.put("sentry_bofors", 12_199L);
        b.put("sentry_5in", 36_000L);
        b.put("sentry_light", 1_650L);
        b.put("sentry_heavy", 4_800L);
        b.put("sentry_rifle", 1_800L);
        b.put("sentry_50", 4_400L);
        b.put("aa_gun", 2_215L);
        b.put("radar_dish", 5_470L);
        b.put("missile_battery", 26_600L);
        b.put("array_radar", 44_000L);
        b.put("sam_long_e", 18_500L);
        b.put("sam_radar_e", 21_000L);
        b.put("interceptor_missile", 3_400L);
        b.put("fighter_jet", 125_000L);
        b.put("stealth_jet", 195_000L);
        b.put("attack_helicopter", 38_000L);
        b.put("transport_helicopter", 26_000L);
        b.put("heavy_lift_helicopter", 34_000L);
        b.put("helicopter", 18_000L);
        b.put("manpads", 3_600L);
        b.put("manpads_missile", 1_400L);
        b.put("tactical_missile", 1_650L);
        b.put("anti_ship_missile", 3_100L);
        b.put("tow_missile", 1_200L);
        b.put("spike_missile", 2_400L);

        // ---- New Eastern & Western end products: same conservative counter base share of P as their twin ----
        b.put("tank_e", 31_900L);
        b.put("ifv_w", 26_000L);
        b.put("ifv_e", 23_200L);
        b.put("carrier_e", 24_000L);
        b.put("mrap_w", 16_000L);
        b.put("mrap_e", 14_000L);
        b.put("shorad_w", 62_000L);
        b.put("shorad_e", 160_000L);
        b.put("laser_w", 92_000L);
        b.put("radar_dish_e", 4_740L);
        b.put("aa_gun_e", 1_900L);
        b.put("interceptor_e", 2_890L);
        b.put("short_missile_e", 1_200L);
        b.put("air_missile_e", 1_400L);
        b.put("anti_ship_missile_e", 2_700L);
        b.put("atgm_missile_e", 1_100L);
        b.put("manpads_e", 3_100L);
        b.put("heavy_mg_e", 2_200L);
        b.put("ammo_30mm_belt", 2_900L);
        b.put("ammo_130mm_shell", 2_700L);
        b.put("sentry_cram_e", 16_100L);
        b.put("sentry_light_e", 1_400L);
        b.put("sentry_heavy_e", 4_100L);
        b.put("sentry_rifle_e", 1_550L);
        b.put("sentry_50_e", 3_800L);
        b.put("sentry_bofors_e", 10_300L);
        b.put("sentry_5in_e", 32_000L);
        b.put("sentry_robot_e", 7_200L);
        b.put("jet_light_w", 72_000L);
        b.put("jet_light_e", 65_000L);
        b.put("jet_medium_e", 112_000L);
        b.put("jet_strike_w", 160_000L);
        b.put("jet_stealth_e", 140_000L);
        b.put("heli_attack_e", 33_000L);
        b.put("heli_transport_e", 23_000L);
        b.put("bomber_stealth_w", 340_000L);
        b.put("bomber_fast_w", 260_000L);
        b.put("bomber_heavy_w", 210_000L);
        b.put("bomber_fast_e", 230_000L);
        b.put("bomber_heavy_e", 175_000L);
        BASE = Collections.unmodifiableMap(b);

        // ---- Dealer asking price & country contract base pay P (Sections 2 & 3) ----
        Map<String, Long> p = new LinkedHashMap<>();
        // Ground
        p.put("tank", 90_000L);
        p.put("tank_e", 80_000L);
        p.put("ifv_w", 66_000L);
        p.put("ifv_e", 59_000L);
        p.put("apc", 38_000L);
        p.put("carrier_e", 27_000L);
        p.put("mrap_w", 24_000L);
        p.put("mrap_e", 21_000L);
        p.put("armored_truck", 28_000L);
        p.put("shorad_w", 160_000L);
        p.put("shorad_e", 420_000L);
        p.put("laser_w", 240_000L);
        // Air defense & radars
        p.put("missile_battery", 550_000L);
        p.put("sam_long_e", 200_000L);
        p.put("array_radar", 750_000L);
        p.put("sam_radar_e", 240_000L);
        p.put("radar_dish", 45_000L);
        p.put("radar_dish_e", 39_000L);
        p.put("aa_gun", 18_000L);
        p.put("aa_gun_e", 15_500L);
        // Missiles
        p.put("interceptor_missile", 28_000L);
        p.put("interceptor_e", 24_000L);
        p.put("anti_ship_missile", 30_000L);
        p.put("anti_ship_missile_e", 26_000L);
        // Turrets (Section 3a & 3b)
        p.put("sentry_light", 3_500L);
        p.put("sentry_light_e", 3_000L);
        p.put("sentry_heavy", 11_500L);
        p.put("sentry_heavy_e", 10_000L);
        p.put("sentry_rifle", 3_800L);
        p.put("sentry_rifle_e", 3_300L);
        p.put("sentry_50", 10_500L);
        p.put("sentry_50_e", 9_200L);
        p.put("sentry_cram", 48_000L);
        p.put("sentry_cram_e", 40_000L);
        p.put("sentry_bofors", 32_000L);
        p.put("sentry_bofors_e", 27_000L);
        p.put("sentry_5in", 90_000L);
        p.put("sentry_5in_e", 80_000L);
        p.put("sentry_robot", 18_300L);
        p.put("sentry_robot_e", 16_000L);
        // Aircraft
        p.put("jet_light_w", 350_000L);
        p.put("jet_light_e", 315_000L);
        p.put("fighter_jet", 600_000L);
        p.put("jet_medium_e", 540_000L);
        p.put("jet_strike_w", 1_300_000L);
        p.put("stealth_jet", 1_600_000L);
        p.put("jet_stealth_e", 1_150_000L);
        p.put("attack_helicopter", 150_000L);
        p.put("heli_attack_e", 130_000L);
        p.put("transport_helicopter", 95_000L);
        p.put("heli_transport_e", 84_000L);
        p.put("bomber_stealth_w", 3_200_000L);
        p.put("bomber_fast_w", 2_200_000L);
        p.put("bomber_heavy_w", 1_650_000L);
        p.put("bomber_fast_e", 1_900_000L);
        p.put("bomber_heavy_e", 1_350_000L);
        ASK_P = Collections.unmodifiableMap(p);
    }

    /** True when this namespaced item id has a frozen entry in DefenseBase (Prices skips job calculation for it). */
    public static boolean listed(String namespacedId) {
        if (namespacedId == null || !namespacedId.startsWith("indcomplex:")) return false;
        return BASE.containsKey(namespacedId.substring(11));
    }

    /** Called by Prices.build() BEFORE the job loop so existing items keep frozen counter values. */
    public static void apply(BiConsumer<String, Long> put) {
        BASE.forEach((path, price) -> put.accept("indcomplex:" + path, price));
    }

    /** True when this item path has a dealer/contract base price P. */
    public static boolean hasP(String path) { return ASK_P.containsKey(path); }

    /** Dealer/contract base price P (0 if not a defense P-priced product). */
    public static long askP(String path) { return ASK_P.getOrDefault(path, 0L); }
}
