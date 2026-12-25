/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight.big;

import net.indcomplex.space.Big;
import net.indcomplex.space.Flight;
import net.minecraft.core.BlockPos;

/**
 * Where the tower arms are. Arm motion comes only from the flight record and the time, so server, world and feed agree.
 * <p>
 * For a big flight mountPos = the launch mount and padPos = the tower's base block. The arms reach from the tower toward
 * the mount; rockets come and go on the far side of the mount, so their path never crosses the tower.
 * With no flight running the arms stand OPEN_DEG apart at {@link #parkedY}.
 */
public final class CatchRules {
    private CatchRules() {}
    /** Arm angle from the tower-to-mount line, degrees: open while the rocket comes in, closed under its pins. */
    public static final float OPEN_DEG = 40, CLOSED_DEG = 5;
    /** A rocket standing on the mount has its origin this far above the mount block. */
    public static final double MOUNT_TOP = 5;

    /** World height a rocket's origin has when it stands on the mount. */
    public static double standY(BlockPos mount) { return mount.getY() + MOUNT_TOP; }
    /** World height the arms rest at (the top of the beams, where the pins sit). */
    public static double parkedY(BlockPos mount, BlockPos towerBase) {
        return Math.max(towerBase.getY() + BigPath.ARM_AT, standY(mount) + BigPath.BOOSTER_LEN + BigPath.SHIP_PIN + 2);   // a ship must still come down onto a booster
    }

    static boolean returning(Flight f) { return Big.RETURN.equals(f.profile); }
    /** Booster or ship origin height in the arms, above standY. */
    static double catchUp(Flight f) {
        return parkedY(f.mountPos, f.padPos) - standY(f.mountPos) - (returning(f) ? BigPath.SHIP_PIN : BigPath.BOOSTER_PIN);
    }
    /** Where the caught body is set down, above standY: the ship goes onto a standing booster. */
    static double setDown(Flight f) { return returning(f) && f.reveal.getBoolean("onBooster") ? BigPath.BOOSTER_LEN : 0; }

    private static double[] arms(Flight f, double t) {
        double parked = parkedY(f.mountPos, f.padPos) - standY(f.mountPos);
        return BigPath.arms(t, returning(f), AnvilProfile.failKind(f), f.reveal.getInt("failAt"), catchUp(f),
                returning(f) ? BigPath.SHIP_PIN : BigPath.BOOSTER_PIN, setDown(f), parked);
    }
    /** Arm angle of this flight at tick t. */
    public static float armDeg(Flight f, double t) { return (float) (OPEN_DEG + (CLOSED_DEG - OPEN_DEG) * arms(f, t)[0]); }
    /** World height of the arms of this flight at tick t: they ride down with the caught rocket and back up. */
    public static double armY(Flight f, double t) { return standY(f.mountPos) + arms(f, t)[1]; }
}
