/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.show;

/** A loader's round: pick up, walk over with the crate, put down, walk back. A function of time, so nobody can get stuck. */
public final class Walk {
    private Walk() {}
    /** Ticks spent bending at each end. */
    public static final int PAUSE = 20;
    /** Blocks a tick. */
    public static final double SPEED = 0.11;

    /** f = 0 at the pick-up end, 1 at the drop end; out = on the way over; carry = holds a crate; moving = legs swing. */
    public record Pose(double f, boolean out, boolean carry, boolean moving) {}

    public static double period(double dist) { return 2 * (Math.max(2, dist) / SPEED + PAUSE); }

    public static Pose at(double t, double dist) {
        double leg = Math.max(2, dist) / SPEED, u = t % period(dist);
        if (u < 0) u += period(dist);
        if (u < PAUSE) return new Pose(0, true, true, false);
        u -= PAUSE;
        if (u < leg) return new Pose(u / leg, true, true, true);
        u -= leg;
        if (u < PAUSE) return new Pose(1, false, false, false);
        return new Pose(1 - (u - PAUSE) / leg, false, false, true);
    }
}
