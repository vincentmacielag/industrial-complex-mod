/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.show;

import net.indcomplex.cargo.CargoShow;
import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;

/** The show parts the server can prove: driveway rule and the loaders' round, on made-up ground. */
public final class ShowCheck {
    private ShowCheck() {}

    /** Called once at startup: the desk asks this whether a Loading Bay has a driveway. */
    public static void init() {
        CargoShow.driveway = (lv, p) -> Spots.driveway(Spots.of(lv), p) != null;
    }

    private interface Solid { boolean at(int x, int y, int z); }

    private static Spots.Ground made(Solid s) {
        return new Spots.Ground() {
            public boolean solid(int x, int y, int z) { return s.at(x, y, z); }
            public boolean water(int x, int y, int z) { return false; }
            public boolean loaded(int x, int z) { return true; }
        };
    }

    public static void run(Checks.Report r) {
        BlockPos bay = new BlockPos(0, 64, 0);
        r.check("show: open flat ground counts as a driveway", Spots.driveway(made((x, y, z) -> y < 64), bay) != null);
        r.check("show: a roofed bay has no driveway", Spots.driveway(made((x, y, z) -> y < 64 || y == 72), bay) == null);
        r.check("show: a walled-in bay has no driveway",
                Spots.driveway(made((x, y, z) -> y < 64 || (y < 68 && Math.max(Math.abs(x), Math.abs(z)) == 6)), bay) == null);
        boolean moves = true;
        for (double dist : new double[]{0, 4, 9, 30}) {
            double last = Walk.at(0, dist).f();
            int still = 0;
            for (int t = 1; t < 2400; t++) {
                double f = Walk.at(t, dist).f();
                still = f == last ? still + 1 : 0;
                last = f;
                if (still > 100) moves = false;
            }
        }
        r.check("show: no loader stands still for over 5 seconds", moves);
    }
}
