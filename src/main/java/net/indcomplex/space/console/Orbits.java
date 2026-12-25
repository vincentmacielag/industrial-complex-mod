/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.console;

/** Ground track of a satellite or an orbital flight. Pure numbers, used by the map tab, the wall panel and the check. */
public final class Orbits {
    private Orbits() {}
    /** altKm, inclination (deg) and the real period in minutes. */
    public record Orbit(String name, int altKm, double incl, double periodMin) {}
    public static final Orbit PARKING = new Orbit("Parking orbit", 200, 53, 88.4), NETWORK = new Orbit("Network orbit", 550, 53, 95.5),
            OBSERVATION = new Orbit("Sun-synchronous orbit", 500, 97.4, 94.5), NAVIGATION = new Orbit("Navigation orbit", 20200, 55, 718.4),
            WEATHER = new Orbit("Weather orbit", 800, 98.6, 100.7);
    /** Game ticks one turn takes on screen (the label shows the real period). */
    public static final double TURN_TICKS = 2400;

    public static Orbit of(String kind) {
        String k = kind == null ? "" : kind.toLowerCase(java.util.Locale.ROOT);
        if (k.startsWith("net") || k.contains("comm")) return NETWORK;
        if (k.startsWith("obs") || k.contains("recon")) return OBSERVATION;
        if (k.startsWith("nav") || k.contains("gps")) return NAVIGATION;
        if (k.startsWith("weather")) return WEATHER;
        return PARKING;
    }

    /** {latitude, longitude} in degrees, "ticks" after leaving from longitude lon0 on the equator crossing. */
    public static double[] track(Orbit o, double lon0, double ticks) {
        double turns = ticks / TURN_TICKS, u = 2 * Math.PI * turns, i = Math.toRadians(o.incl());
        double lat = Math.toDegrees(Math.asin(Math.sin(i) * Math.sin(u)));
        double lon = lon0 + Math.toDegrees(Math.atan2(Math.cos(i) * Math.sin(u), Math.cos(u))) - 360 * turns * (o.periodMin() / 1440.0);
        lon = ((lon + 180) % 360 + 360) % 360 - 180;
        return new double[] {lat, lon};
    }

    /** Where a spot of the game world sits on the flat planet map: {latitude, longitude}. */
    public static double[] mapSpot(int x, int z) {
        return new double[] {Math.max(-60, Math.min(60, -z / 120.0)), Math.max(-170, Math.min(170, x / 120.0))};
    }

    /** Land (true) or sea at a map position. Made-up continents, the same everywhere they are drawn. */
    public static boolean land(double lat, double lon) {
        double a = Math.toRadians(lon), b = Math.toRadians(lat);
        return Math.sin(3 * a + 1.3) * Math.cos(2 * b) + 0.7 * Math.sin(5 * b + 2 * a) + 0.5 * Math.cos(7 * a - 4 * b) > 0.45;
    }
}
