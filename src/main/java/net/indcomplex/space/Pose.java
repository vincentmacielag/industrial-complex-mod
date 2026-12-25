/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

/**
 * Where one vehicle body is. x,y,z: world position of the BASE of the body (engine exit plane).
 * pitch: degrees tilted away from straight up; yaw: heading of the tilt, Minecraft convention (0 = +z, 90 = -x); roll: about the long axis.
 * Draw order: translate to base, rotate Y by -yaw, rotate X by pitch, rotate Y by roll.
 * lit: bit mask of burning engines (bit 0 = centre). legs, gridFins, flaps: 0 folded to 1 out.
 * altM and speedMs are the HUD numbers (Heron shows real-scale values, not blocks).
 */
public record Pose(double x, double y, double z, float yaw, float pitch, float roll, long lit, float legs, float gridFins, float flaps,
                   boolean visible, double altM, double speedMs) {
    public static final Pose HIDDEN = new Pose(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, 0, 0);
    public static Pose standing(double x, double y, double z, float legs) { return new Pose(x, y, z, 0, 0, 0, 0, legs, 0, 0, true, 0, 0); }
}
