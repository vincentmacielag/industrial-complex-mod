/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.machine.MachineType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class DefMath {
    private DefMath() {}
    /** Model-space pixel point (x right, y up, z toward the front) -> world position. Same as the machine renderer's transform. */
    public static Vec3 toWorld(BlockPos pos, Direction facing, MachineType t, double x, double y, double z) {
        double lx = x / 16.0 - 0.5, lz = (z + 16 - 16 * t.d) / 16.0 - 0.5;
        double th = Math.toRadians(-facing.toYRot());
        double wx = lx * Math.cos(th) + lz * Math.sin(th), wz = -lx * Math.sin(th) + lz * Math.cos(th);
        return new Vec3(pos.getX() + 0.5 + wx, pos.getY() + y / 16.0, pos.getZ() + 0.5 + wz);
    }
    /** Single-block prop: model pixels (x right, y up, z toward the front) -> world position. */
    public static Vec3 propToWorld(BlockPos pos, Direction facing, double x, double y, double z) {
        double lx = x / 16.0 - 0.5, lz = z / 16.0 - 0.5;
        double th = Math.toRadians(-facing.toYRot());
        return new Vec3(pos.getX() + 0.5 + lx * Math.cos(th) + lz * Math.sin(th), pos.getY() + y / 16.0, pos.getZ() + 0.5 - lx * Math.sin(th) + lz * Math.cos(th));
    }
    public static float wrap(float a) { a %= 360f; if (a > 180) a -= 360; if (a < -180) a += 360; return a; }
    public static float approach(float cur, float want, float step) {
        float d = want - cur;
        return Math.abs(d) <= step ? want : cur + Math.signum(d) * step;
    }
    public static float approachAngle(float cur, float want, float step) {
        float d = wrap(want - cur);
        return Math.abs(d) <= step ? want : cur + Math.signum(d) * step;
    }
}
