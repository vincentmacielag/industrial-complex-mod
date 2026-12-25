/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

/** Time-sliced A* on noise heights (nothing is loaded or generated): a rail corridor between two points that avoids water, steep ground,
 *  reserved sites and other rail lines, then string-pulled and thinned so every corner can take a 60 m curve. */
final class Planner {
    static final int S = 20;
    final ServerLevel lv; final int ax, az, bx, bz, sea, i0, i1, j0, j1, W, H, gi, gj, start, goal;
    final List<BoundingBox> boxes = new ArrayList<>();
    final List<int[]> otherPts;   // sample points of other lines {x, z}, thinned to every 8 m
    final int[] ht; final byte[] bl; final double[] g; final int[] par; final boolean[] closed;
    final PriorityQueue<double[]> pq = new PriorityQueue<>(Comparator.comparingDouble(a -> a[0]));
    final double[] ln; final double halfW;
    int expanded; boolean done, reached, failed; List<double[]> result = new ArrayList<>();
    double wetFrac, wetRun;
    static final int[][] NB = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    Planner(ServerLevel lv, int ax, int az, int bx, int bz, List<BoundingBox> avoid, List<int[]> otherPts) {
        this.lv = lv; this.ax = ax; this.az = az; this.bx = bx; this.bz = bz; this.otherPts = otherPts; sea = ChunkGate.sea(lv);
        boxes.addAll(avoid);
        int pad = 10;
        gi = Math.round((bx - ax) / (float) S); gj = Math.round((bz - az) / (float) S);
        i0 = Math.min(0, gi) - pad; i1 = Math.max(0, gi) + pad; j0 = Math.min(0, gj) - pad; j1 = Math.max(0, gj) + pad;
        W = i1 - i0 + 1; H = j1 - j0 + 1;
        ht = new int[W * H]; Arrays.fill(ht, Integer.MIN_VALUE);
        bl = new byte[W * H]; g = new double[W * H]; Arrays.fill(g, Double.MAX_VALUE);
        par = new int[W * H]; Arrays.fill(par, -1); closed = new boolean[W * H];
        start = (0 - i0) * H + (0 - j0); goal = (gi - i0) * H + (gj - j0);
        double len = Math.hypot(bx - ax, bz - az);
        halfW = Math.max(160, Math.min(320, len * 0.35));
        ln = new double[]{ax, az, bx - ax, bz - az, Math.max(1, len)};
        g[start] = 0; pq.add(new double[]{Math.hypot(gi, gj) * S, start});
    }

    boolean inCorridor(int x, int z) {
        double t = ((x - ln[0]) * ln[2] + (z - ln[1]) * ln[3]) / (ln[4] * ln[4]);
        double px = ln[0] + t * ln[2], pz = ln[1] + t * ln[3];
        return Math.hypot(x - px, z - pz) <= halfW + (t < 0 || t > 1 ? 60 : 0);
    }
    boolean blockedAt(int x, int z) {
        for (BoundingBox b : boxes) if (x >= b.minX() - 6 && x <= b.maxX() + 6 && z >= b.minZ() - 6 && z <= b.maxZ() + 6) return true;
        return false;
    }
    boolean nearOther(int x, int z) {
        for (int[] p : otherPts) if (Math.abs(p[0] - x) < 26 && Math.abs(p[1] - z) < 26) return true;
        return false;
    }
    int h(int x, int z) { return ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, x, z); }
    int nodeH(int idx, int x, int z) { if (ht[idx] == Integer.MIN_VALUE) ht[idx] = h(x, z); return ht[idx]; }

    /** true when finished */
    boolean step(long deadline) {
        while (!done && !reached) {
            if (System.nanoTime() > deadline) return false;
            if (pq.isEmpty() || expanded > 60000) { reached = true; break; }
            int cur = (int) pq.poll()[1];
            if (closed[cur]) continue;
            closed[cur] = true; expanded++;
            if (cur == goal) { reached = true; break; }
            int ci = cur / H + i0, cj = cur % H + j0;
            int ch = nodeH(cur, ax + ci * S, az + cj * S);
            for (int[] d : NB) {
                int ni = ci + d[0], nj = cj + d[1];
                if (ni < i0 || ni > i1 || nj < j0 || nj > j1) continue;
                int idx = (ni - i0) * H + (nj - j0);
                if (closed[idx]) continue;
                int nx = ax + ni * S, nz = az + nj * S;
                if (bl[idx] == 0) bl[idx] = (byte) (!inCorridor(nx, nz) || (idx != goal && blockedAt(nx, nz)) || nearOther(nx, nz) ? 2 : 1);
                if (bl[idx] == 2) continue;
                int nh = nodeH(idx, nx, nz);
                double dist = S * (d[0] != 0 && d[1] != 0 ? 1.414 : 1.0);
                double slope = Math.abs(nh - ch) / dist;
                boolean cw = ch < sea, nw = nh < sea;
                double mult = 1 + 22 * slope * slope + (slope > 0.45 ? 40 : 0);
                if (nw) mult += 7.0;
                if (cw != nw) mult += 3;
                double ng = g[cur] + dist * mult;
                if (ng < g[idx]) { g[idx] = ng; par[idx] = cur; pq.add(new double[]{ng + Math.hypot(gi - ni, gj - nj) * S, idx}); }
            }
        }
        return true;   // route found (or none): the caller runs finish()
    }

    /** Only sets fields at its end, so it can be stopped by ChunkGate's time budget and run again (the heights it had are cached). */
    void finish() {
        List<double[]> pts = new ArrayList<>();
        if (par[goal] == -1 && goal != start) {
            failed = true;
            pts.add(new double[]{ax, az}); pts.add(new double[]{bx, bz}); result = pts; done = true; return;
        }
        for (int c = goal; c != -1; c = par[c]) pts.add(new double[]{ax + (c / H + i0) * S, az + (c % H + j0) * S});
        Collections.reverse(pts);
        pts.set(0, new double[]{ax, az});
        pts.set(pts.size() - 1, new double[]{bx, bz});
        // string pulling
        List<double[]> out = new ArrayList<>();
        int a = 0; out.add(pts.get(0));
        while (a < pts.size() - 1) {
            int best = a + 1;
            for (int b = pts.size() - 1; b > a + 1; b--) if (los(pts.get(a), pts.get(b))) { best = b; break; }
            out.add(pts.get(best)); a = best;
        }
        // thin corners that cannot take a 60 m curve
        boolean changed = true; int guard = 0;
        while (changed && guard++ < 50) {
            changed = false;
            for (int k = 1; k < out.size() - 1; k++) {
                double[] p = out.get(k - 1), q = out.get(k), r = out.get(k + 1);
                double l1 = Math.hypot(q[0] - p[0], q[1] - p[1]), l2 = Math.hypot(r[0] - q[0], r[1] - q[1]);
                double dot = ((q[0] - p[0]) * (r[0] - q[0]) + (q[1] - p[1]) * (r[1] - q[1])) / Math.max(1e-6, l1 * l2);
                double th = Math.acos(Math.max(-1, Math.min(1, dot)));
                if (th < Math.toRadians(2)) continue;
                double need = 60 * Math.tan(th / 2);
                boolean first = k == 1, last = k == out.size() - 2;
                double have = Math.min(l1 * (first ? 0.98 : 0.5), l2 * (last ? 0.98 : 0.5));
                if (need > have && los(p, r)) { out.remove(k); changed = true; break; }
            }
        }
        result = out; done = true;
    }

    private boolean los(double[] p, double[] q) {
        double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
        int n = (int) Math.ceil(len / 8);
        int prev = h((int) p[0], (int) p[1]);
        boolean wet0 = prev < sea;
        for (int i = 1; i <= n; i++) {
            int x = (int) Math.round(p[0] + (q[0] - p[0]) * i / n), z = (int) Math.round(p[1] + (q[1] - p[1]) * i / n);
            if (blockedAt(x, z) && Math.hypot(x - ax, z - az) > 140 && Math.hypot(x - bx, z - bz) > 140) return false;
            if (nearOther(x, z)) return false;
            int hh = h(x, z);
            if ((hh < sea) != wet0) return false;
            if (Math.abs(hh - prev) > 4) return false;
            prev = hh;
        }
        return true;
    }

    /** share of the planned centre line that is over water, and the longest wet run (blocks) */
    void measure(List<double[]> poly) {
        int tot = 0, wet = 0, run = 0, best = 0;
        for (int i = 0; i + 1 < poly.size(); i++) {
            double[] p = poly.get(i), q = poly.get(i + 1);
            double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
            int n = Math.max(1, (int) (len / 8));
            for (int k = 0; k < n; k++) {
                int x = (int) (p[0] + (q[0] - p[0]) * k / n), z = (int) (p[1] + (q[1] - p[1]) * k / n);
                tot++;
                if (h(x, z) < sea) { wet++; run += 8; best = Math.max(best, run); } else run = 0;
            }
        }
        wetFrac = tot == 0 ? 0 : wet / (double) tot; wetRun = best;
    }
}
