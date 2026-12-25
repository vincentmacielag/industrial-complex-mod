/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fixtures;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Boxes in pixels for facing=north, turned to the four facings. */
final class Shapes4 {
    private final VoxelShape[] s = new VoxelShape[4];
    Shapes4(double[]... north) {
        for (int i = 0; i < 4; i++) {
            VoxelShape v = Shapes.empty();
            for (double[] b0 : north) {
                double[] b = b0.clone();
                for (int t = 0; t < i; t++) b = new double[]{16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3]};   // clockwise seen from above
                v = Shapes.or(v, Block.box(b[0], b[1], b[2], b[3], b[4], b[5]));
            }
            s[i] = v;
        }
    }
    VoxelShape get(Direction d) { return s[switch (d) { case NORTH -> 0; case EAST -> 1; case SOUTH -> 2; default -> 3; }]; }
    static double[] box(double x0, double y0, double z0, double x1, double y1, double z1) { return new double[]{x0, y0, z0, x1, y1, z1}; }
}
