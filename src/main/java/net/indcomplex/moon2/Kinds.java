/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moon2;

import net.indcomplex.space.Big;

/** Government job kinds that are not satellites. What they pay is in space/SpaceConfig.fee. */
public final class Kinds {
    private Kinds() {}
    /** A Heron's crew jobs (an Argosy may fly them too), and the pod on a cargo flight. */
    public static final String CREW_ORBIT = "crew_orbit", CREW_MOON = "crew_moon", MOON_CARGO = "moon_cargo";
    /** The big rocket's crew jobs: only an Anvil with an Argosy earns them. */
    public static final String ARGOSY_ORBIT = "argosy_orbit", ARGOSY_MOON = "argosy_moon";

    public static boolean crewOrbit(String kind) { return CREW_ORBIT.equals(kind) || ARGOSY_ORBIT.equals(kind); }
    public static boolean crewMoon(String kind) { return CREW_MOON.equals(kind) || ARGOSY_MOON.equals(kind); }
    /** flown by the Moon ships, never by a Heron launch */
    public static boolean moon(String kind) { return crewMoon(kind) || MOON_CARGO.equals(kind); }
    public static boolean crew(String kind) { return crewOrbit(kind) || crewMoon(kind); }
    /** Only the big rocket flies it. */
    public static boolean stack(String kind) { return Big.HEAVY.equals(kind) || ARGOSY_ORBIT.equals(kind) || ARGOSY_MOON.equals(kind); }
    /** The rocket a job is listed under: "big", "cargo" or "heron". */
    public static String group(String kind) { return stack(kind) ? "big" : MOON_CARGO.equals(kind) ? "cargo" : "heron"; }
    public static String words(String kind) {
        return crewOrbit(kind) ? "crew to orbit" : crewMoon(kind) ? "crew to the Moon" : Big.HEAVY.equals(kind) ? "heavy deploy" : kind.replace('_', ' ');
    }
}
