/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

public final class LandNumbers {
    private LandNumbers() {}
    /** Parcels per owner or company. */
    public static final int MAX_PARCELS = 6;
    public static final double COAST = 1.25, PER_STANDING = 0.0015;
    public static final long STEP = 500;
    /** Blocks between a parcel and: the middle of the spawn town, a town pad, another owner's land, a road or rail line, the launch rule. */
    public static final int SPAWN = 200, TOWN = 64, NEIGHBOUR = 16, ROAD = 8, LAUNCH = 600;
    /** Most water a parcel may hold: S, then M and L (they can be ports). */
    public static final double WATER_S = 0.25, WATER_BIG = 0.60;
    /** Edge of the nations map. */
    public static final int EDGE = 12032;

    /** chunks to pay for x the deed price per chunk there x size factor x country factor x coast x standing discount, to the next $500. */
    public static long price(int chunks, long perChunk, double sizeFactor, double nationFactor, boolean coast, int standing) {
        double v = chunks * (double) perChunk * sizeFactor * nationFactor * (coast ? COAST : 1.0) * (1 - PER_STANDING * Math.max(0, Math.min(100, standing)));
        return Math.max(STEP, Math.round(v / STEP) * STEP);
    }
}
