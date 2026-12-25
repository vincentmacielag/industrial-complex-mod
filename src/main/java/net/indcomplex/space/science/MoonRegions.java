/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.space.moon.MoonTravel;
import net.indcomplex.space.moon.terrain.MoonChunkGenerator;

/** The Moon's country, the same in every world: highlands, dark plains (maria), the cold north and the far side in the east. */
public final class MoonRegions {
    private MoonRegions() {}

    public static final int EDGE = 1450, NORTH = 700, FAR = 850;
    public enum Region {
        HIGHLANDS("highlands", Samples.SOIL_ID), MARIA("dark plains", Samples.BASALT_ID), POLAR("polar shade", Samples.ICE_ID);
        public final String words, sample;
        Region(String words, String sample) { this.words = words; this.sample = sample; }
    }

    public static boolean polar(int x, int z) { return z < MoonTravel.SITE.getZ() - NORTH; }
    public static boolean far(int x, int z) { return x > MoonTravel.SITE.getX() + FAR; }
    public static boolean maria(int x, int z) { return !polar(x, z) && MoonChunkGenerator.maria(x, z); }
    public static Region of(int x, int z) { return polar(x, z) ? Region.POLAR : maria(x, z) ? Region.MARIA : Region.HIGHLANDS; }

    static double fromSite(int x, int z) { return Math.hypot(x - MoonTravel.SITE.getX(), z - MoonTravel.SITE.getZ()); }

    private static final String[] WAYS = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
    /** compass word from a to b */
    static String way(double ax, double az, double bx, double bz) {
        return WAYS[Math.floorMod((int) Math.round(Math.atan2(bx - ax, az - bz) / (Math.PI / 4)), 8)];
    }
    /** "420 m north-east of the landing site" */
    static String where(int x, int z) {
        return Math.round(fromSite(x, z) / 10) * 10 + " m " + way(MoonTravel.SITE.getX(), MoonTravel.SITE.getZ(), x, z) + " of the landing site";
    }
}
