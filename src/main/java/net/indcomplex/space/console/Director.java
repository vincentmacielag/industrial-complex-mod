/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.console;

import net.indcomplex.space.MissionProfile;

import java.util.List;

/** The automatic camera choice of the webcast. Pure: the same events and time always give the same shot. */
public final class Director {
    private Director() {}
    public static final int AUTO = 0, CHASE = 1, BOOSTER = 2, PAD = 3, TRACK = 4;
    public static final String[] NAMES = {"AUTO", "CHASE", "BOOSTER", "PAD", "TRACKING"};

    /** camera: CHASE..TRACK; booster: follow the booster body; split: show booster and upper stage side by side. */
    public record Shot(int camera, boolean booster, boolean split) {}

    /** bodies: how many separately drawn bodies the flight has. t: ticks since ignition. */
    public static Shot pick(List<MissionProfile.Event> events, double t, int bodies) {
        if (t < 0) return new Shot(t < -60 ? PAD : BOOSTER, true, false);
        String name = "ignition";
        double since = t;
        boolean separated = false, down = false;
        for (MissionProfile.Event e : events) {
            if (e.tick() > t) break;
            name = e.name();
            since = t - e.tick();
            if (name.equals("separation")) separated = true;
            if (name.equals("booster_down") || name.equals("booster_lost")) down = true;
        }
        boolean two = separated && bodies > 1 && !down;
        if (events.stream().noneMatch(e -> e.name().equals("liftoff")))       // held down (static fire, pad abort): watch the pad
            return new Shot((int) (t / 120) % 2 == 0 ? PAD : CHASE, false, false);
        return switch (name) {
            case "ignition" -> new Shot(PAD, true, false);
            case "liftoff" -> new Shot(since < 100 ? PAD : since < 220 ? TRACK : CHASE, false, false);
            case "max_q" -> new Shot(since < 120 ? CHASE : TRACK, false, false);
            case "meco" -> new Shot(CHASE, false, false);
            case "separation" -> new Shot(CHASE, false, two && since > 40);
            case "flip", "boostback" -> two ? new Shot(since < 80 ? CHASE : BOOSTER, true, since >= 80) : new Shot(CHASE, false, false);
            case "upper_ignition", "fairing" -> new Shot(CHASE, false, two);
            case "grid_fins" -> new Shot(BOOSTER, true, false);
            case "seco" -> new Shot(CHASE, false, false);
            case "apex" -> new Shot(since < 60 ? CHASE : TRACK, false, false);
            case "entry_burn" -> new Shot(since < 100 ? BOOSTER : CHASE, true, false);
            case "landing_burn" -> new Shot(since < 60 ? BOOSTER : PAD, true, false);
            case "legs", "touchdown", "booster_down" -> new Shot(since < 160 ? PAD : CHASE, since < 160, false);
            case "booster_lost" -> new Shot(since < 80 ? PAD : CHASE, since < 80, false);
            case "deploy", "done" -> new Shot(CHASE, false, false);
            case "ascent_fail" -> new Shot(TRACK, false, false);
            default -> two ? new Shot(CHASE, false, true) : new Shot(((int) (since / 160) % 2 == 0) ? CHASE : TRACK, false, false);
        };
    }
}
