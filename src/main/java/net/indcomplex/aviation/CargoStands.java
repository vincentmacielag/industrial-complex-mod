/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aviation;

import net.minecraft.core.BlockPos;

import java.util.List;

/** Where cargo planes stand at an airport, and the runway each stand uses. Clear of the terminal, both hangars and the two display airliners. */
public final class CargoStands {
    private CargoStands() {}

    /** at = the plane's middle, it stands with its nose away from the runway; corner = the runway's middle line abreast of it; far = the runway end it lands from and takes off to. y = the air above the pavement. */
    public record Stand(BlockPos at, BlockPos corner, BlockPos far, boolean big) {
        public List<BlockPos> points() { return List.of(at, corner, far); }
    }

    // {u, v, runway end u, jets too}: by the first and last link to the taxiway; between the parked airliners there is only room for a turboprop
    private static final int[][] INTL = {{29, 40, 319, 1}, {291, 40, 0, 1}, {155, 32, 319, 0}}, STRIP = {{22, 28, 127, 1}};

    public static List<Stand> of(Ap a) {
        if (a.isPark()) return List.of();
        List<Stand> l = new java.util.ArrayList<>();
        for (int[] s : a.intl() ? INTL : STRIP) l.add(new Stand(a.pos(s[0], 1, s[1]), a.pos(s[0], 1, 0), a.pos(s[2], 1, 0), s[3] == 1));
        return l;
    }

    /** For the check: do all of this airport's chunks stand in this world? */
    public static boolean built(net.minecraft.server.MinecraftServer sv, Ap a) {
        return !a.isPark() && Airports.ready(sv, a) && Airports.missing(AirData.get(sv), a, null, 0).isEmpty();
    }

    public static BlockPos roadSide(Ap a) { return a.intl() ? a.pos(163, 1, 142) : a.pos(64, 1, 61); }

    /**
     * For the check: what of the airport's own plan (buildings, poles, parked planes) a cargo plane would touch at its stands and on its way,
     * "" = nothing. shape = points of the plane in blocks {left, up, forward}.
     */
    public static String touches(Ap a, float[][] prop, float[][] jet) { return touches(a, of(a), prop, jet); }
    public static String touches(Ap a, List<Stand> stands, float[][] prop, float[][] jet) {
        AirLayout plan = new AirLayout(a);
        java.util.Map<Long, int[]> cols = new java.util.HashMap<>();   // lowest and highest block above the pavement
        for (AirLayout.Op o : plan.ops) {
            if (o.s().isAir() || o.y1() <= a.g()) continue;
            for (int x = o.x0(); x <= o.x1(); x++) for (int z = o.z0(); z <= o.z1(); z++) add(cols, x, Math.max(o.y0(), a.g() + 1), o.y1(), z);
        }
        for (AirLayout.Sp s : plan.sp) if (s.k().equals("plane")) {
            boolean liner = s.a()[0].equals("passenger_airliner");
            int fx = s.f().getStepX(), fz = s.f().getStepZ();
            for (int n = liner ? -25 : -5; n <= (liner ? 24 : 5); n++)
                for (int w = -(liner ? 20 : 6); w <= (liner ? 20 : 6); w++)
                    if (Math.abs(w) <= 3 || n >= -(liner ? 14 : 3) && n <= (liner ? 7 : 2)) add(cols, s.p().getX() + fx * n - fz * w, a.g() + 1, a.g() + 12, s.p().getZ() + fz * n + fx * w);
        }
        StringBuilder out = new StringBuilder();
        int i = 0;
        for (Stand s : stands) {
            i++;
            var way = new net.indcomplex.cargo.show.PlaneWay(s.points());
            // the server hides a plane when anything at all stands on its way or stand (PlaneShow.clear)
            List<double[]> floor = way.ground();
            floor.add(new double[]{s.at().getX(), s.at().getZ()});
            for (double[] p : floor) if (cols.containsKey(BlockPos.asLong((int) Math.floor(p[0]), 0, (int) Math.floor(p[1])))) { out.append("stand ").append(i).append(" way blocked at ").append((int) p[0]).append(",").append((int) p[1]).append("; "); break; }
            for (boolean big : new boolean[]{false, true}) {
                if (big && !s.big()) continue;
                String hit = "";
                for (int t = 0; t <= 800 && hit.isEmpty(); t++) {
                    var p = t <= 400 ? way.arrive(t / 400.0, 0.14) : way.leave((t - 400) / 400.0, 0.2);
                    double r = Math.toRadians(p.yaw()), c = Math.cos(r), n = Math.sin(r);
                    for (float[] q : big ? jet : prop) {
                        int x = (int) Math.floor(p.x() + q[0] * c - q[2] * n), z = (int) Math.floor(p.z() + q[0] * n + q[2] * c);
                        double y = p.y() + q[1];
                        int[] b = cols.get(BlockPos.asLong(x, 0, z));
                        if (b != null && y >= b[0] && y < b[1] + 1) { hit = "stand " + i + (big ? " jet" : " turboprop") + " t" + t + " at " + x + "," + (int) y + "," + z + "; "; break; }
                    }
                }
                out.append(hit);
            }
        }
        return out.toString();
    }
    private static void add(java.util.Map<Long, int[]> cols, int x, int lo, int hi, int z) {
        int[] b = cols.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> new int[]{lo, hi});
        b[0] = Math.min(b[0], lo);
        b[1] = Math.max(b[1], hi);
    }
}
