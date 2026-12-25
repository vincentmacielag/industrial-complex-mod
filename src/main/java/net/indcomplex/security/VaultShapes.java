/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;

/** Collision of the 3x3 vault door cells once the door is open: everything outside the round opening stays solid. */
public final class VaultShapes {
    private VaultShapes() {}
    public static final double CX = 8, CY = 24, R_OPEN = 21.5;
    private static final Map<Integer, VoxelShape> CACHE = new HashMap<>();

    /** i = column 0..2 (local +x), dy = row 0..2. */
    public static VoxelShape open(Direction facing, int i, int dy) {
        int key = facing.get2DDataValue() * 16 + i * 4 + dy;
        return CACHE.computeIfAbsent(key, k -> build(facing, i, dy));
    }

    private static VoxelShape build(Direction facing, int i, int dy) {
        double cx = CX - (i - 1) * 16, cy = CY - dy * 16;
        VoxelShape out = Shapes.empty();
        double th = Math.toRadians(-facing.toYRot());
        double c = Math.cos(th), s = Math.sin(th);
        for (int xi = 0; xi < 8; xi++) {
            double x0 = xi * 2, x1 = x0 + 2, xm = x0 + 1;
            double dx = xm - cx;
            double h2 = R_OPEN * R_OPEN - dx * dx;
            double lo, hi; // y range inside the circle (cell-local)
            if (h2 <= 0) { lo = 99; hi = -99; } else { double h = Math.sqrt(h2); lo = cy - h; hi = cy + h; }
            double[][] ranges;
            if (lo > 16 || hi < 0) ranges = new double[][]{{0, 16}};
            else {
                double a = Math.max(0, lo), b = Math.min(16, hi);
                java.util.ArrayList<double[]> l = new java.util.ArrayList<>();
                if (a > 0.01) l.add(new double[]{0, a});
                if (b < 15.99) l.add(new double[]{b, 16});
                ranges = l.toArray(new double[0][]);
            }
            for (double[] r : ranges) {
                // rotate box about block centre (8,8) in x/z
                double[] xs = {x0, x1}, zs = {0, 16};
                double mnx = 99, mxx = -99, mnz = 99, mxz = -99;
                for (double px : xs) for (double pz : zs) {
                    double rx = 8 + (px - 8) * c + (pz - 8) * s, rz = 8 - (px - 8) * s + (pz - 8) * c;
                    mnx = Math.min(mnx, rx); mxx = Math.max(mxx, rx); mnz = Math.min(mnz, rz); mxz = Math.max(mxz, rz);
                }
                out = Shapes.or(out, Shapes.box(mnx / 16, r[0] / 16, mnz / 16, mxx / 16, r[1] / 16, mxz / 16));
            }
        }
        return out.optimize();
    }
}
