/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

/** Government job kinds that are not satellites. */
public final class Kinds {
    private Kinds() {}
    public static final String CREW_ORBIT = "crew_orbit", CREW_MOON = "crew_moon", MOON_CARGO = "moon_cargo";
    public static final long CREW_ORBIT_FEE = 35000, CREW_MOON_FEE = 150000, MOON_CARGO_FEE = 90000;
    /** flown by the Moon ships, never by a Heron launch */
    public static boolean moon(String kind) { return CREW_MOON.equals(kind) || MOON_CARGO.equals(kind); }
    public static boolean crew(String kind) { return CREW_ORBIT.equals(kind) || CREW_MOON.equals(kind); }
    public static String words(String kind) { return kind.replace('_', ' '); }
}
