/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

/**
 * One driver's run round one track. Gate 0 is the start and finish line; the others are checkpoints that must be
 * crossed in order. No Minecraft state in here, so the self check can drive it with made-up times.
 */
public final class LapRules {
    public enum Event { NONE, STARTED, SPLIT, FINISHED, MISSED, TOO_FAST }

    public final int gates;
    public final long minMillis;
    public int next = 0;           // gate expected next; 0 = not started
    public boolean valid;
    public long startedAt, lastLap;
    public int laps;

    public LapRules(int gates, long minMillis) { this.gates = gates; this.minMillis = minMillis; }

    /** the kart has just driven onto gate g at time now (milliseconds) */
    public Event cross(int g, long now) {
        if (gates < 2 || g < 0 || g >= gates) return Event.NONE;
        if (g == 0) {
            Event e = Event.STARTED;
            if (next > 0 && valid && next == gates) {
                lastLap = now - startedAt;
                if (lastLap >= minMillis) { laps++; e = Event.FINISHED; }
                else e = Event.TOO_FAST;
            } else if (next > 1) e = Event.MISSED;
            next = 1;
            valid = true;
            startedAt = now;
            return e;
        }
        if (next == 0 || !valid) return Event.NONE;
        if (g == next) { next++; return Event.SPLIT; }
        if (g > next) { valid = false; return Event.MISSED; }
        return Event.NONE;
    }

    /** "1:02.35" */
    public static String time(long millis) {
        long c = Math.round(millis / 10.0);
        return String.format("%d:%02d.%02d", c / 6000, (c / 100) % 60, c % 100);
    }
}
