/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

/** Rolling stock catalogue. Real sizes (1 block = 1 m). Cars are listed from the +s end of the train. */
public final class Cars {
    private Cars() {}
    public static final double GAP = 1.2;
    public static double len(String c) {
        return switch (c) { case "LOCO", "LOCOR" -> 20.5; case "BOX" -> 15.2; case "TANK" -> 14.6; case "FLAT" -> 16.5; case "COACH" -> 21.0; case "VAN" -> 11.5; default -> 15; };
    }
    /** distance of each bogie centre from the car centre */
    public static double bogie(String c) {
        return switch (c) { case "LOCO", "LOCOR" -> 6.3; case "BOX" -> 5.2; case "TANK" -> 5.0; case "FLAT" -> 5.8; case "COACH" -> 7.4; case "VAN" -> 3.6; default -> 5; };
    }
    public static boolean cargo(String c) { return c.equals("BOX"); }
    public static boolean loco(String c) { return c.startsWith("LOCO"); }
    public static String label(String c) {
        return switch (c) { case "LOCO", "LOCOR" -> "locomotive"; case "BOX" -> "boxcar"; case "TANK" -> "tank car"; case "FLAT" -> "flatcar"; case "COACH" -> "passenger coach"; case "VAN" -> "guard van"; default -> c; };
    }
}
