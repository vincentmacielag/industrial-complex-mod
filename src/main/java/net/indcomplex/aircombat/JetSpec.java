/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aircombat;

import java.util.Map;

/**
 * The numbers of one jet type. A new jet needs one of these, a model and its registration; lock, stealth, flares, flame and fuel follow from it.
 * Speeds in blocks per tick. stealth 0..1: how much shorter the lock distance, how much longer the lock time and how often a missile misses by itself.
 *
 * Doctrine balance: American aircraft (F-22, F-35, F-15, F-16, B-2, B-1B, B-52) clearly outperform Eastern equivalents
 * (J-20, Su-27, MiG-29, Tu-160, Tu-95) in stealth RCS, radar/BVR lock range, speed, missile load, and countermeasures.
 */
public record JetSpec(double dry, double burner, double rotate, int missiles, int flares, double lockRange, double stealth, float burnerFuel) {
    /** Baseline US Air Superiority Fighter (F-15) and Stealth Fighter (F-22) — preserved exact for JetsCheck. */
    public static final JetSpec FIGHTER = new JetSpec(2.09, 3.6, 0.52, 2, 30, 320, 0, 5f);
    public static final JetSpec STEALTH = new JetSpec(2.09, 3.6, 0.52, 4, 30, 320, 1, 5f);

    /** Complete 12-aircraft fleet specification table (keys match client FleetPoints.ALL). */
    public static final Map<String, JetSpec> FLEET = Map.ofEntries(
            // US Fighters — best in class
            Map.entry("stealth_jet",      STEALTH),                                                       // F-22 Raptor: #1 stealth air superiority (1.00 stealth, 3.60 burner, 320 lock)
            Map.entry("jet_strike_w",     new JetSpec(1.98, 3.35, 0.50, 4, 32, 340, 0.95, 4.8f)),        // F-35 Lightning II: #1 multirole stealth strike + longest AESA sensor lock (340)
            Map.entry("fighter_jet",      FIGHTER),                                                       // F-15 Eagle: #1 4th-gen air superiority (3.60 burner, 320 lock)
            Map.entry("jet_light_w",      new JetSpec(2.00, 3.40, 0.48, 4, 28, 300, 0.15, 4.2f)),        // F-16 Fighting Falcon: outclasses MiG-29 in speed, radar, missiles & flares
            // US Bombers — best in class
            Map.entry("bomber_stealth_w", new JetSpec(1.65, 2.15, 0.46, 8, 36, 340, 1.00, 3.8f)),        // B-2 Spirit: unmatched full-stealth strategic penetrator
            Map.entry("bomber_fast_w",    new JetSpec(1.85, 3.10, 0.52, 8, 30, 300, 0.35, 5.2f)),        // B-1B Lancer: faster, stealthier & heavier stand-off payload than Tu-160
            Map.entry("bomber_heavy_w",   new JetSpec(1.48, 1.95, 0.45, 10, 28, 290, 0.0, 3.6f)),        // B-52H Stratofortress: outranges & outloads Tu-95
            // Eastern Fighters
            Map.entry("jet_stealth_e",    new JetSpec(1.95, 3.30, 0.54, 4, 24, 285, 0.72, 5.4f)),        // J-20: lower stealth, slower & shorter radar than F-22/F-35
            Map.entry("jet_medium_e",     new JetSpec(1.95, 3.35, 0.54, 2, 22, 260, 0.0, 5.5f)),         // Su-27: behind F-15 in speed, radar & flares
            Map.entry("jet_light_e",      new JetSpec(1.85, 3.15, 0.52, 2, 18, 235, 0.0, 5.0f)),         // MiG-29: behind F-16 in speed, radar, missiles & flares
            // Eastern Bombers
            Map.entry("bomber_fast_e",    new JetSpec(1.70, 2.85, 0.56, 6, 20, 245, 0.0, 6.0f)),         // Tu-160: no stealth, slower & shorter sensor lock than B-1B
            Map.entry("bomber_heavy_e",   new JetSpec(1.30, 1.65, 0.48, 6, 16, 215, 0.0, 4.2f))          // Tu-95: turboprop, slowest & lowest countermeasures
    );

    public static JetSpec byId(String id) { return FLEET.getOrDefault(id, FIGHTER); }

    /** Authentic air-to-air / stand-off ordnance label per airframe (US AMRAAM / AIM-9X / JASSM beat Eastern R-77 / PL-15 / Kh-101). */
    public static String ordnance(String id) {
        return switch (id) {
            case "stealth_jet" -> "AIM-120D AMRAAM / AIM-9X";
            case "jet_strike_w" -> "AIM-120D / JSM";
            case "fighter_jet" -> "AIM-120D AMRAAM";
            case "jet_light_w" -> "AIM-120C / AIM-9X";
            case "bomber_stealth_w" -> "AGM-158B JASSM-ER";
            case "bomber_fast_w" -> "AGM-158C LRASM / JASSM";
            case "bomber_heavy_w" -> "AGM-158 JASSM";
            case "jet_stealth_e" -> "PL-15 / PL-10";
            case "jet_medium_e" -> "R-77 / R-73";
            case "jet_light_e" -> "R-27 / R-73";
            case "bomber_fast_e" -> "Kh-101";
            case "bomber_heavy_e" -> "Kh-55";
            default -> "AIM-120 AMRAAM";
        };
    }

    /** Real-life US stealth LRASM / JASSM-ER airframe compatibility (F-22 Raptor is strictly air-superiority and excluded). */
    public static boolean canCarryLrasm(String id) {
        if (id == null) return false;
        return switch (id) {
            case "fighter_jet", "jet_light_w", "jet_strike_w",
                    "bomber_fast_w", "bomber_supersonic_w", "bomber_stealth_w", "bomber_heavy_w" -> true;
            default -> false;
        };
    }

    /** Real-life Eastern air-launched anti-ship missile compatibility (Su-27, MiG-29, J-20, Tu-160, Tu-95). */
    public static boolean canCarryEastAsm(String id) {
        if (id == null) return false;
        return switch (id) {
            case "jet_medium_e", "jet_light_e", "jet_stealth_e", "bomber_fast_e", "bomber_heavy_e" -> true;
            default -> false;
        };
    }

    /** Maximum air-launched standoff missile load per airframe. */
    public static int standoffCapacity(String id) {
        if (id == null) return 0;
        return switch (id) {
            case "bomber_fast_w", "bomber_supersonic_w", "bomber_heavy_w" -> 12;
            case "bomber_stealth_w" -> 8;
            case "bomber_fast_e", "bomber_heavy_e" -> 6;
            case "fighter_jet", "jet_strike_w" -> 4;
            case "jet_light_w", "jet_medium_e", "jet_light_e", "jet_stealth_e" -> 2;
            default -> 0;
        };
    }
}
