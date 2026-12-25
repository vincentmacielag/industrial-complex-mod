/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.site;

import net.indcomplex.world.Lamps;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;

/** Shared bigger pieces: the thermal-plant front (campus, hall, train, bay, control, reception), tanks, piles, conveyor. */
final class Kit {
    private Kit() {}

    /** Standard front of a steam/gas/biomass plant. Returns {z1, z2, zc} of the hall. */
    static int[] thermalFront(Gx g, String name, int hx1, int hx2, Object[][] seg, boolean control) {
        int c = g.c(), G = g.G(), rz = G - 15, crossZ = G - 22, z2 = crossZ - 4, z1 = z2 - 18, zc = (z1 + z2) / 2;
        Common.campus(g, 4, crossZ);
        Common.hall(g, hx1, z1, hx2, z2, 12, c - 1, "TURBINE HALL");
        Common.train(g, hx1 + 6, zc, seg);
        Common.bay(g, hx2 - 22, hx2, zc);
        if (control) Plants1.control(g, hx2 + 1, z1, hx2 + 17, z2);
        Common.reception(g, c + 9, rz, "TRADE & VISITOR CENTRE");
        Plants1.parking(g, c - 30, rz, 5);
        g.streetLight(c - 6, rz - 1, Direction.SOUTH);
        g.streetLight(c + 5, rz - 1, Direction.SOUTH);
        Common.gate(g, name);
        return new int[]{z1, z2, zc};
    }

    /** Heap of material: height falls off with distance. */
    static void pile(Gx g, double cx, double cz, double rx, double rz, int hMax, Block a, Block b) {
        for (int x = (int) (cx - rx); x <= cx + rx; x++) for (int z = (int) (cz - rz); z <= cz + rz; z++) {
            double d = Math.hypot((x - cx) / rx, (z - cz) / rz); if (d >= 1) continue;
            int hh = (int) Math.round(hMax * (1 - d * d)) + ((x * 7 + z * 13) % 5 == 0 ? 1 : 0);
            for (int y = 1; y <= hh; y++) g.set(x, y, z, (x + z + y) % 4 == 0 ? b : a);
        }
    }

    /** Enclosed sloped conveyor gallery along z from (x, z1, y1) up to (x, z2, y2). */
    static void incline(Gx g, int x, int z1, int y1, int z2, int y2) {
        for (int z = z1; z <= z2; z++) {
            int y = y1 + (int) Math.round((double) (z - z1) * (y2 - y1) / (z2 - z1));
            g.fill(x - 1, y, z, x + 1, y, z, Blocks.POLISHED_ANDESITE);
            g.fill(x - 1, y + 1, z, x - 1, y + 2, z, Blocks.LIGHT_GRAY_CONCRETE); g.fill(x + 1, y + 1, z, x + 1, y + 2, z, Blocks.LIGHT_GRAY_CONCRETE);
            g.fill(x - 1, y + 3, z, x + 1, y + 3, z, Blocks.GRAY_CONCRETE);
            g.set(x, y + 1, z, Blocks.BLACK_CONCRETE);
            if (z % 3 == 0) { g.set(x - 1, y + 2, z, Blocks.GLASS_PANE); g.set(x + 1, y + 2, z, Blocks.GLASS_PANE); }
            if (z % 4 == 0 && y > 2) g.fill(x, 1, z, x, y - 1, z, Blocks.IRON_BLOCK);
        }
    }
    /** Sphere on legs (gas storage). */
    static void sphere(Gx g, double cx, double cz, double r, Block a, Block band) {
        double cy = r + 3;
        for (int x = (int) (cx - r - 1); x <= cx + r + 1; x++) for (int z = (int) (cz - r - 1); z <= cz + r + 1; z++) for (int y = (int) (cy - r - 1); y <= cy + r + 1; y++) {
            double d = Math.sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz));
            if (d <= r + 0.4 && d > r - 1.0) g.set(x, y, z, Math.abs(y - cy) < 0.7 ? band : a);
        }
        for (int k = 0; k < 4; k++) { int lx = (int) Math.round(cx + Math.cos(k * Math.PI / 2 + Math.PI / 4) * r * 0.62), lz = (int) Math.round(cz + Math.sin(k * Math.PI / 2 + Math.PI / 4) * r * 0.62); g.fill(lx, 1, lz, lx, (int) (cy - r * 0.6), lz, Blocks.IRON_BLOCK); }
        g.cyl(cx, cz, 1.3, 1, (int) (cy - r) + 1, Blocks.LIGHT_GRAY_CONCRETE);
    }

    /** Vertical tank with ring bands, roof and a ladder; bund wall around it. */
    static void tank(Gx g, double cx, double cz, double r, int h, Block shell, Block band) {
        g.ring(cx, cz, r, 1, h, shell); g.cyl(cx, cz, r, 0, 0, g.pal.base());
        g.ring(cx, cz, r, h / 2, h / 2, band); g.ring(cx, cz, r, h, h, band); g.cyl(cx, cz, r - 1, h + 1, h + 1, band);
        int lx = (int) Math.round(cx + r + 0.5), lz = (int) Math.round(cz);
        for (int y = 1; y <= h + 1; y++) g.set(lx, y, lz, Blocks.IRON_BARS);
        g.ring(cx, cz, r + 3.5, 0, 1, g.pal.base());
    }

    /** Wind turbine: tower, nacelle, hub; the rotor is a set of block displays (PlantSites); for pictures only static blocks when INDC_STATIC_BLADES is set. */
    static void windTurbine(Gx g, int x, int z, int h, int len) {
        Gx.Pal pal = g.pal;
        g.cyl(x, z, 5, 0, 0, pal.base()); g.ring(x, z, 5, 0, 1, pal.trim());
        for (int y = 1; y <= h; y++) g.ring(x, z, 2.6 - 1.0 * y / h, y, y, y > h - 12 && y % 12 < 3 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE);
        g.fill(x - 2, h + 1, z - 3, x + 2, h + 4, z + 4, Blocks.WHITE_CONCRETE);
        g.fill(x - 1, h + 5, z - 1, x + 1, h + 5, z + 2, Blocks.LIGHT_GRAY_CONCRETE);
        g.cyl(x, z + 6, 2.2, h + 2, h + 3, Blocks.LIGHT_GRAY_CONCRETE);
        g.rotors.add(new int[]{x, h + 2, z + 8, 1, len});
        if (System.getenv("INDC_STATIC_BLADES") != null) {
            for (int b = 0; b < 3; b++) {
                double a = Math.toRadians(90 + b * 120);
                for (int t = 2; t <= len; t++) { int bx = (int) Math.round(x + Math.cos(a) * t), by = (int) Math.round(h + 2 + Math.sin(a) * t); g.set(bx, by, z + 8, Blocks.WHITE_CONCRETE); if (t < len * 0.4) g.set(bx, by, z + 9, Blocks.WHITE_CONCRETE); }
            }
        }
    }
}
