/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.power;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Rotates a box modelled hanging from a ceiling (attach face = top, y = 16) to any of the six facings, like the blockstate rotations do. */
final class Orient {
    private Orient() {}
    /** box in pixels {x0,y0,z0,x1,y1,z1}; facing = direction the light points; alt = extra quarter turn around the facing axis (tubes). */
    static VoxelShape shape(double[] b, Direction f, boolean alt) {
        double[] c = b.clone();
        if (alt) c = yRot(c, 1);
        switch (f) {
            case DOWN -> {}
            case UP -> c = new double[]{c[0], 16 - c[4], 16 - c[5], c[3], 16 - c[1], 16 - c[2]};
            default -> {
                c = new double[]{c[0], c[2], 16 - c[4], c[3], c[5], 16 - c[1]};       // x = 90: down -> south
                int k = switch (f) { case SOUTH -> 0; case WEST -> 1; case NORTH -> 2; default -> 3; };
                c = yRot(c, k);
            }
        }
        return net.minecraft.world.level.block.Block.box(Math.min(c[0], c[3]), Math.min(c[1], c[4]), Math.min(c[2], c[5]),
                Math.max(c[0], c[3]), Math.max(c[1], c[4]), Math.max(c[2], c[5]));
    }
    /** y rotation clockwise seen from above, k quarter turns: (dx,dz) -> (-dz, dx) around the block centre. */
    static double[] yRot(double[] b, int k) {
        double[] c = b.clone();
        for (int i = 0; i < k; i++) {
            double x0 = -(c[5] - 8) + 8, x1 = -(c[2] - 8) + 8, z0 = c[0], z1 = c[3];
            c = new double[]{x0, c[1], z0, x1, c[4], z1};
        }
        return c;
    }
}
