/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

final class Spots {
    private Spots() {}

    /** A planned (not yet built) site: footprint centre + side length. */
    record P(int x, int z, int size, String kind, String nation) {}

    record Score(double wet, int range, double slope, boolean dryCentre, double cost, boolean ok) {}

    static int h(ServerLevel lv, int x, int z) { return ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, x, z); }

    /** landFrac < 1: only the first landFrac of the footprint (local z, seaward = +z) has to be dry (coastal capitals and ports). */
    static Score score(ServerLevel lv, int cx, int cz, int size, Rotation rot, double landFrac, int rangeMax, int cells) {
        int sea = ChunkGate.sea(lv);
        int margin = Math.max(10, size / 8);
        int half = size / 2;
        int x0 = cx - half, z0 = cz - half;
        int step = Math.max(6, (size + 2 * margin) / cells);
        int n = (size + 2 * margin) / step + 1;
        int[][] g = new int[n][n];
        boolean[][] core = new boolean[n][n];
        int land = 0, wet = 0, mWet = 0, mTot = 0;
        List<Integer> hs = new ArrayList<>();
        for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) {
            int x = x0 - margin + a * step, z = z0 - margin + b * step;
            int hh = h(lv, x, z);
            g[a][b] = hh;
            boolean in = x >= x0 && x < x0 + size && z >= z0 && z < z0 + size;
            boolean isWet = hh < sea;
            if (in) {
                int lx = x - x0, lz = z - z0;
                int[] loc = local(rot, lx, lz, size);
                if (loc[1] <= landFrac * size) {
                    core[a][b] = true; land++;
                    if (isWet) wet++;
                }
            } else {
                mTot++; if (isWet) mWet++;
            }
            if (!isWet && (in ? core[a][b] : true)) hs.add(hh);
        }
        double wetFrac = land == 0 ? 1 : (double) wet / land;
        int range = 0;
        if (hs.size() > 3) { Collections.sort(hs); range = hs.get((int) (hs.size() * 0.92) - 1 < 0 ? 0 : (int) (hs.size() * 0.92) - 1) - hs.get((int) (hs.size() * 0.08)); }
        int maxStep = 0;
        for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) {
            if (g[a][b] < sea) continue;
            if (a + 1 < n && g[a + 1][b] >= sea) maxStep = Math.max(maxStep, Math.abs(g[a][b] - g[a + 1][b]));
            if (b + 1 < n && g[a][b + 1] >= sea) maxStep = Math.max(maxStep, Math.abs(g[a][b] - g[a][b + 1]));
        }
        double slope = (double) maxStep / step;
        boolean dry = h(lv, cx, cz) >= sea;
        double mw = mTot == 0 ? 0 : (double) mWet / mTot;
        double cost = wetFrac * 400 + range * 1.5 + slope * 40 + (landFrac >= 1 ? mw * 60 : mw * 15);
        boolean ok = dry && wetFrac <= 0.03 && range <= rangeMax && slope <= 1.6;
        return new Score(wetFrac, range, slope, dry, cost, ok);
    }

    /** world offset inside the footprint -> local (x,z) for a Canvas rotation (inverse of Canvas.wX/wZ). */
    static int[] local(Rotation rot, int lx, int lz, int size) {
        return switch (rot) {
            case NONE -> new int[]{lx, lz};
            case CLOCKWISE_90 -> new int[]{lz, size - 1 - lx};        // wX = sz-1-z, wZ = x
            case CLOCKWISE_180 -> new int[]{size - 1 - lx, size - 1 - lz};
            case COUNTERCLOCKWISE_90 -> new int[]{size - 1 - lz, lx}; // wX = z, wZ = sx-1-x
        };
    }

    /** Footprints keep a gap, towns and outposts keep a distance from every other site. */
    static boolean spaceOk(List<P> planned, String kind, int size, int x, int z) { return spaceOk(planned, kind, size, x, z, 1.0, 28); }
    static boolean spaceOk(List<P> planned, String kind, int size, int x, int z, double sf, int minGap) {
        for (P p : planned) {
            double dx = x - p.x, dz = z - p.z;
            double eu = Math.sqrt(dx * dx + dz * dz);
            double gap = Math.max(Math.abs(dx), Math.abs(dz)) - (size + p.size) / 2.0;
            boolean estCap = kind.equals("estate") && p.kind.equals("capital");
            if (gap < (estCap ? Math.min(8, minGap) : minGap)) return false;
            if (kind.equals("capital") && p.kind.equals("capital") && eu < 900 * sf) return false;
            if ((kind.equals("outpost") || p.kind.equals("outpost")) && eu < 250 * sf) return false;
            if (kind.equals("town") && p.kind.equals("town") && eu < 170 * sf) return false;
        }
        return true;
    }

    /** Resumable best-candidate search (noise heights are slow: one candidate at a time, within a time budget). Result {x, z, ok(1/0)} or null. Never a wet or very steep spot. */
    static final class Picker {
        final ServerLevel lv; final List<P> planned; final BlockPos spawn; final String kind; final int size; final boolean sea; final List<int[]> cands; final int maxEval, rangeMax;
        double sf = 1; int minGap = 28; int idx, ev; int[] best; double bc = Double.MAX_VALUE; boolean done;
        Picker(ServerLevel lv, List<P> planned, BlockPos spawn, String kind, int size, boolean sea, List<int[]> cands, int maxEval, int rangeMax) {
            this.lv = lv; this.planned = planned; this.spawn = spawn; this.kind = kind; this.size = size; this.sea = sea; this.cands = cands; this.maxEval = maxEval; this.rangeMax = rangeMax;
        }
        /** true when finished */
        boolean step(long deadlineNanos) {
            long safe = FactionConfig.SAFE_RADIUS.get() + 100;
            boolean[] stop = {false};
            while (!done) {
                if (idx >= cands.size() || ev >= maxEval) { done = true; break; }
                if (System.nanoTime() > deadlineNanos) return false;
                int[] c = cands.get(idx);
                if (!ChunkGate.within(deadlineNanos, () -> stop[0] = eval(c, safe))) return false;
                idx++;
                if (stop[0]) { done = true; break; }
            }
            return true;
        }

        /** Scores one candidate. Nothing is changed before the last noise height is read, so a retry gives the same result. True = good enough to stop. */
        private boolean eval(int[] c, long safe) {
            double sx = c[0] - spawn.getX(), sz = c[1] - spawn.getZ();
            if (sx * sx + sz * sz < (double) safe * safe) return false;
            if (!spaceOk(planned, kind, size, c[0], c[1], sf, minGap)) return false;
            if (h(lv, c[0], c[1]) < ChunkGate.sea(lv)) return false;   // wet centre: reject with one sample
            Rotation rot = Rotation.NONE; double lf = 1;
            if (sea) { rot = Factions.seaward(lv, c[0], c[1]); if (rot == null) return false; lf = size >= 140 ? 0.66 : 0.55; }
            Score q = score(lv, c[0], c[1], size, rot, lf, rangeMax, 3);   // cheap pre-filter
            if (!q.dryCentre || q.wet > 0.25 || q.range > rangeMax * 3) return false;
            Score s = score(lv, c[0], c[1], size, rot, lf, rangeMax, 7);
            if (!s.dryCentre || s.wet > 0.12 || s.range > rangeMax * 2) return false;
            double cost = s.cost + (s.ok ? 0 : 500);
            if (cost < bc) { bc = cost; best = new int[]{c[0], c[1], s.ok ? 1 : 0}; }
            ev++;
            return s.ok && s.cost < 20;
        }
    }
}
