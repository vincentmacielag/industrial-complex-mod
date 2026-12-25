/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.military.MilData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

final class Roads {
    private Roads() {}

    private static String curKey = "";
    private static int stage;
    private static int[] A, B;
    private static List<int[]> tiles;
    private static Set<Long> chunkSet;
    private static long since;
    private static List<List<int[]>> cols;     // per tile: {x, z, L, kind(0 road,1 deck,2 rail), ownerTile}
    private static int[] lev;
    private static boolean[] wetT;
    private static int next;
    private static int builtCols;
    private static Planner planner;
    private static List<BoundingBox> prot = List.of();   // r6 road fix: boxes a map road must not write into (buildings, stations)
    private static List<net.indcomplex.property.Claim> owned = List.of();   // land that has an owner: no road, shoulder, lamp or clearing on it
    private static int idxBase;                           // index of tiles[0] in the whole road (lamp spacing when a piece is re-laid)
    private static boolean repairMode;                    // re-laying an already built road: old road blocks count as road, not as ground

    /** Why the last map road stopped ("block at x y z"), null = it did not. MapSites reads it and closes the road. */
    static String stopped;
    private static int looked;                                          // tiles looked at before the start
    private static int cleared;                                         // tiles whose generated buildings (fresh land) are down
    private static final Set<Long> wrote = new HashSet<>(), seen = new HashSet<>();

    /** The 3 wide road of tile i with one shoulder on each side, and its lamp spot: null = clear. Columns this road wrote, and reserved ones it never writes, are not read. */
    private static String look(ServerLevel lv, int i) {
        int tx = tiles.get(i)[0], tz = tiles.get(i)[1];
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            String r = lookAt(lv, tx + dx, tz + dz);
            if (r != null) return r;
        }
        if ((i + idxBase) % 24 != 12 || i <= 4 || i >= tiles.size() - 4) return null;
        int[] p = lampSpot(i);
        return lookAt(lv, p[0], p[1]);
    }
    private static String lookAt(ServerLevel lv, int x, int z) {
        long k = BlockPos.asLong(x, 0, z);
        if (!seen.add(k) || wrote.contains(k) || isProt(x, z)) return null;
        for (var c : owned) if (c.contains(x, z)) { bad = new int[]{x, z}; return "an owned claim of " + c.ownerName + " at " + x + " " + z; }
        String r = RoadCheck.column(lv, x, z);
        if (r != null) { seen.remove(k); bad = new int[]{x, z}; }
        return r;
    }
    private static boolean loaded(ServerLevel lv, int i) {
        int x = tiles.get(i)[0], z = tiles.get(i)[1];
        return ChunkGate.ready(lv, x - 4, z - 4, x + 4, z + 4);
    }
    private static final List<BoundingBox> dodges = new ArrayList<>();
    private static int dodged, badAt = -1;
    private static int[] bad;
    /** true: the tiles were changed (round the block, or cut short where it sits at an end); false: give up. */
    private static boolean dodge(ServerLevel lv, Factions.Job j) {
        if (++dodged > 60 || bad == null || tiles.size() < 16) return false;
        if (badAt < 14 || badAt >= tiles.size() - 14) {   // at an end: the road stops short of it, at the street or yard that is there
            tiles = new ArrayList<>(badAt < 14 ? tiles.subList(Math.min(badAt + 4, tiles.size()), tiles.size()) : tiles.subList(0, badAt - 3));
            if (tiles.size() < 2) return false;
        } else {
            BoundingBox box = new BoundingBox(bad[0] - 3, -64, bad[1] - 3, bad[0] + 3, 320, bad[1] + 3);
            for (int k = dodges.size() - 1; k >= 0; k--) if (dodges.get(k).inflatedBy(10).intersects(box)) box = BoundingBox.encapsulatingBoxes(List.of(box, dodges.remove(k))).orElse(box);
            dodges.add(box);
            List<int[]> t = plan(lv, MapSites.roadPolyline(j.name()));
            for (BoundingBox b : dodges) t = around(t, b, 3, null);
            tiles = t;
        }
        chunkSet = new HashSet<>();
        for (int[] q : tiles) for (int a = -4; a <= 4; a += 4) for (int b = -4; b <= 4; b += 4) chunkSet.add(ChunkPosKey.of((q[0] + a) >> 4, (q[1] + b) >> 4));
        looked = 0; cleared = 0; seen.clear();
        return true;
    }
    private static boolean stop(String label, String what) {
        stopped = what;
        IndComplex.LOG.warn("roads: {} stopped, nothing cleared: {}", label, what);
        curKey = "";
        return true;
    }
    private static int[] lampSpot(int i) {
        int[] a = tiles.get(i - 2), b = tiles.get(i + 2);
        int dx = b[0] - a[0], dz = b[1] - a[1];
        int sgn = ((i + idxBase) / 24) % 2 == 0 ? 1 : -1;
        int px = tiles.get(i)[0], pz = tiles.get(i)[1];
        if (Math.abs(dx) >= Math.abs(dz)) pz += 3 * sgn; else px += 3 * sgn;
        return new int[]{px, pz};
    }

    // ------------------------------------------------------------------ job
    /** A road job was dropped: the next one starts from the beginning, also when it is the same road. */
    static void reset() { curKey = ""; stopped = null; }
    static boolean advance(ServerLevel lv, Factions.Job j, int tick) {
        long t0 = System.nanoTime();
        int was = curKey.isEmpty() ? 0 : stage;
        boolean done = step(lv, j, tick);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (ms > 25) IndComplex.LOG.info("roads: slow tick, {} ms in stage {} -> {}", ms, was, stage);
        return done;
    }
    private static boolean step(ServerLevel lv, Factions.Job j, int tick) {
        String key = j.nation() + "|" + j.name() + "|" + j.cx() + "|" + j.cz();
        if (!key.equals(curKey)) { curKey = key; HOUSE.clear(); stage = 0; since = tick; tiles = null; cols = null; next = 0; builtCols = 0; looked = 0; cleared = 0; stopped = null; wrote.clear(); seen.clear(); dodges.clear(); dodged = 0; profAt = 0; }
        String[] p = j.name().split("\\|");
        String label = p.length > 5 ? p[5] : "road";
        if (stage == 0 && j.name().startsWith("M|")) {
            List<int[]> poly = MapSites.roadPolyline(j.name());
            if (poly == null || poly.size() < 2) return true;
            A = poly.get(0); B = poly.get(poly.size() - 1);
            tiles = plan(lv, poly); idxBase = 0; repairMode = false; prot = protectedBoxes(lv, tiles); planner = null; chunkSet = new HashSet<>();
            for (int[] t : tiles) for (int a = -4; a <= 4; a += 4) for (int b = -4; b <= 4; b += 4) chunkSet.add(ChunkPosKey.of((t[0] + a) >> 4, (t[1] + b) >> 4));
            stage = 1; since = tick;
            IndComplex.LOG.info("roads: map road {} : {} tiles", label, tiles.size());
            return false;
        }
        if (stage == 0) {
            int dx = Integer.parseInt(p[3]), dz = Integer.parseInt(p[4]);
            A = endpoint(lv, j.nation(), p[1], j.cx(), j.cz(), dx, dz);
            B = endpoint(lv, j.nation(), p[2], dx, dz, j.cx(), j.cz());
            if (A == null || B == null) { IndComplex.LOG.warn("roads: {} skipped (endpoint missing: src {} dst {})", label, A == null ? "none" : "ok", B == null ? "none" : "ok"); return true; }
            planner = new Planner(lv, A[0], A[1], B[0], B[1], 1.0);
            stage = 5; return false;
        }
        if (stage == 5) {
            if (!planner.step(System.nanoTime() + 14_000_000L)) return false;
            if (planner.failed && planner.widen < 3.5) { planner = new Planner(lv, A[0], A[1], B[0], B[1], planner.widen * 1.8); return false; }
            if (planner.failed) IndComplex.LOG.warn("roads: no A* path {},{} -> {},{}: straight line", A[0], A[1], B[0], B[1]);
            tiles = raster(planner.result); planner = null; prot = List.of(); idxBase = 0; repairMode = false;
            chunkSet = new HashSet<>();
            for (int[] t : tiles) for (int a = -4; a <= 4; a += 4) for (int b = -4; b <= 4; b += 4) chunkSet.add(ChunkPosKey.of((t[0] + a) >> 4, (t[1] + b) >> 4));
            stage = 1; since = tick;
            IndComplex.LOG.info("roads: {} planned: {} tiles from {},{} to {},{}", label, tiles.size(), A[0], A[1], B[0], B[1]);
            return false;
        }
        if (stage == 1) {
            boolean all = true;
            for (long k : chunkSet) { int cx = ChunkPosKey.x(k), cz = ChunkPosKey.z(k); if (!ChunkGate.ready(lv, cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) all = false; }
            if (all || tick - since > 2400) {
                if (j.name().startsWith("M|")) stage = 6; else if (profile(lv, false)) stage = 2;
            }
            return false;
        }
        if (stage == 6) {   // the whole road is looked at before its first block
            owned = ownedClaims(lv);
            if (looked == 0) RoadCheck.rails(lv);
            long t1 = System.nanoTime() + 14_000_000L;
            while (looked < tiles.size() && System.nanoTime() < t1) {
                if (!loaded(lv, looked)) return false;
                String r = look(lv, looked);
                if (r != null) {
                    badAt = looked;
                    if (j.name().startsWith("M|") && dodge(lv, j)) { stage = 1; since = tick; return false; }
                    return stop(p[1], r);
                }
                looked++;
            }
            if (looked >= tiles.size()) {   // the whole road is free: now the generated buildings in its way come down, then the ground is read
                while (cleared < tiles.size() && System.nanoTime() < t1) {
                    if (!loaded(lv, cleared)) return false;
                    int[] t = tiles.get(cleared);
                    net.indcomplex.world.Fresh.clear(lv, t[0] - 3, t[1] - 3, t[0] + 3, t[1] + 3);
                    cleared++;
                }
                if (cleared >= tiles.size() && profile(lv, true)) { seen.clear(); stage = 2; }
            }
            return false;
        }
        // stage 2: build 36 tiles per call
        for (long k : chunkSet) { int cx = ChunkPosKey.x(k), cz = ChunkPosKey.z(k); ChunkGate.ready(lv, cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15); }
        owned = ownedClaims(lv);
        int end = Math.min(tiles.size(), next + 36), i = next;
        long stop = System.nanoTime() + 14_000_000L;   // the house test may ask the generator for a height (~1 ms): never a long tick
        boolean map = j.name().startsWith("M|");
        seen.clear();   // and every piece again right before it is built: something may have gone up since
        do {
            if (map) {
                if (!loaded(lv, i)) break;
                String r = look(lv, i);
                if (r != null) return stop(p[1], r);
            }
            buildTile(lv, i++);
        } while (i < end && System.nanoTime() < stop);
        next = i;
        if (next >= tiles.size()) {
            int bridge = 0; for (boolean w : wetT) if (w) bridge++;
            IndComplex.LOG.info("roads: built {} ({} tiles, {} bridge tiles, {} columns)", label, tiles.size(), bridge, builtCols);
            net.indcomplex.traffic.RoadNet.captureHighway(lv, j.nation(), label, tiles, lev, wetT);
            return true;
        }
        return false;
    }

    static final class ChunkPosKey {
        static long of(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
        static int x(long k) { return (int) (k >> 32); }
        static int z(long k) { return (int) k; }
    }

    // ------------------------------------------------------------------ endpoints
    /** Road end tile at a site (just outside its wall, at its gate / street), looking towards (tx,tz). {x, z}. */
    private static int[] endpoint(ServerLevel lv, String nation, String kind, int cx, int cz, int tx, int tz) {
        FactionData d = FactionData.get(lv.getServer().overworld());
        if (kind.equals("cap")) {
            int[] g = d.gates.get(nation);
            if (g != null) { Direction dir = Direction.values()[g[2]]; return new int[]{g[0] + dir.getStepX() * 2, g[1] + dir.getStepZ() * 2}; }
            return side(cx, cz, Cities.SIZE / 2, Cities.SIZE / 2, tx, tz, 0);
        }
        if (kind.equals("base")) {
            MilData.Site best = null; double bd = 1e18;
            for (MilData.Site s : MilData.get(lv.getServer().overworld()).sites) {
                if (!"base".equals(s.kind) || !nation.equals(s.nation)) continue;
                double dd = s.center.distSqr(new BlockPos(cx, s.center.getY(), cz));
                if (dd < bd) { bd = dd; best = s; }
            }
            if (best == null || bd > 600.0 * 600.0) return null;
            return side(best.center.getX(), best.center.getZ(), best.w / 2, best.d / 2, tx, tz, 0);
        }
        int size = kind.equals("out") ? Cities.OUT : Towns.SIZE;
        return side(cx, cz, size / 2, size / 2, tx, tz, kind.equals("estate") ? -1 : 0);
    }
    private static int[] side(int cx, int cz, int hx, int hz, int tx, int tz, int zOff) {
        double dx = tx - cx, dz = tz - cz;
        if (Math.abs(dx) * hz >= Math.abs(dz) * hx) return new int[]{cx + (dx >= 0 ? hx + 2 : -hx - 2), cz + zOff};
        return new int[]{cx, cz + (dz >= 0 ? hz + 2 : -hz - 2)};
    }

    // ------------------------------------------------------------------ path planning (A* on noise heights)
    private static int exempt = 34;
    private static boolean blocked(List<BoundingBox> boxes, boolean[] ownA, boolean[] ownB, int x, int z) {
        for (int i = 0; i < boxes.size(); i++) {
            BoundingBox b = boxes.get(i);
            if (x < b.minX() || x > b.maxX() || z < b.minZ() || z > b.maxZ()) continue;
            if (ownA[i] && Math.abs(x - A[0]) + Math.abs(z - A[1]) < exempt) continue;
            if (ownB[i] && Math.abs(x - B[0]) + Math.abs(z - B[1]) < exempt) continue;
            return true;
        }
        return false;
    }

    /** Incremental A* on noise heights inside a corridor around the straight line (noise heights cost ~ms each, so it runs in time slices). */
    static final class Planner {
        static final int S = 12;
        final ServerLevel lv; final int ax, az, bx, bz, sea, i0, i1, j0, j1, W, H, gi, gj, start, goal;
        final List<BoundingBox> boxes; final boolean[] ownA, ownB;
        final int[] ht; final byte[] bl; final double[] g; final int[] par; final boolean[] closed; final PriorityQueue<double[]> pq = new PriorityQueue<>(Comparator.comparingDouble(a -> a[0]));
        final double[] ln; final double halfW, widen; int expanded; boolean done, failed; List<int[]> result;
        static final int[][] NB = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        Planner(ServerLevel lv, int ax, int az, int bx, int bz, double widen) {
            this.widen = widen; exempt = widen >= 3 ? 130 : widen >= 1.7 ? 70 : 34; this.lv = lv; this.ax = ax; this.az = az; this.bx = bx; this.bz = bz; sea = ChunkGate.sea(lv);
            boxes = new ArrayList<>(Hooks.reservedAreas);
            ownA = new boolean[boxes.size()]; ownB = new boolean[boxes.size()];
            for (int i = 0; i < boxes.size(); i++) {
                BoundingBox b = boxes.get(i);
                ownA[i] = ax >= b.minX() - 2 && ax <= b.maxX() + 2 && az >= b.minZ() - 2 && az <= b.maxZ() + 2;
                ownB[i] = bx >= b.minX() - 2 && bx <= b.maxX() + 2 && bz >= b.minZ() - 2 && bz <= b.maxZ() + 2;
            }
            int pad = (int) Math.ceil(7 * widen);
            gi = Math.round((bx - ax) / (float) S); gj = Math.round((bz - az) / (float) S);
            i0 = Math.min(0, gi) - pad; i1 = Math.max(0, gi) + pad; j0 = Math.min(0, gj) - pad; j1 = Math.max(0, gj) + pad;
            W = i1 - i0 + 1; H = j1 - j0 + 1;
            ht = new int[W * H]; Arrays.fill(ht, Integer.MIN_VALUE);
            bl = new byte[W * H]; g = new double[W * H]; Arrays.fill(g, Double.MAX_VALUE);
            par = new int[W * H]; Arrays.fill(par, -1); closed = new boolean[W * H];
            start = (0 - i0) * H + (0 - j0); goal = (gi - i0) * H + (gj - j0);
            double len = Math.hypot(bx - ax, bz - az);
            halfW = Math.max(170, Math.min(240, len * 0.3)) * widen;   // corridor half-width in blocks
            ln = new double[]{ax, az, bx - ax, bz - az, Math.max(1, len)};
            g[start] = 0; pq.add(new double[]{Math.hypot(gi, gj) * S, start});
        }
        boolean inCorridor(int x, int z) {
            double t = ((x - ln[0]) * ln[2] + (z - ln[1]) * ln[3]) / (ln[4] * ln[4]);
            double px = ln[0] + t * ln[2], pz = ln[1] + t * ln[3];
            return Math.hypot(x - px, z - pz) <= halfW + (t < 0 || t > 1 ? 40 : 0);
        }
        /** true when finished (result set) */
        boolean step(long deadline) {
            while (!done) {
                if (System.nanoTime() > deadline) return false;
                if (pq.isEmpty() || expanded > 40000) { finish(); break; }
                int cur = (int) pq.poll()[1];
                if (closed[cur]) continue;
                closed[cur] = true; expanded++;
                if (cur == goal) { finish(); break; }
                int ci = cur / H + i0, cj = cur % H + j0;
                int ch = nodeH(cur, ax + ci * S, az + cj * S);
                for (int[] d : NB) {
                    int ni = ci + d[0], nj = cj + d[1];
                    if (ni < i0 || ni > i1 || nj < j0 || nj > j1) continue;
                    int idx = (ni - i0) * H + (nj - j0);
                    if (closed[idx]) continue;
                    int nx = ax + ni * S, nz = az + nj * S;
                    if (bl[idx] == 0) bl[idx] = (byte) (!inCorridor(nx, nz) || blocked(boxes, ownA, ownB, nx, nz) ? 2 : 1);
                    if (bl[idx] == 2) continue;
                    int nh = nodeH(idx, nx, nz);
                    double dist = S * (d[0] != 0 && d[1] != 0 ? 1.414 : 1.0);
                    double slope = Math.abs(nh - ch) / dist;
                    boolean cw = ch < sea, nw = nh < sea;
                    double mult = 1 + 14 * slope * slope + (slope > 0.6 ? 30 : 0);
                    if (cw && nw) mult += 1.6; else if (cw || nw) mult += 0.8;
                    double cost = dist * mult + (cw != nw ? 10 : 0);
                    double ng = g[cur] + cost;
                    if (ng < g[idx]) { g[idx] = ng; par[idx] = cur; pq.add(new double[]{ng + Math.hypot(gi - ni, gj - nj) * S, idx}); }
                }
            }
            return true;
        }
        int nodeH(int idx, int x, int z) { if (ht[idx] == Integer.MIN_VALUE) ht[idx] = Spots.h(lv, x, z); return ht[idx]; }
        void finish() {
            done = true;
            List<int[]> pts = new ArrayList<>();
            if (par[goal] == -1 && goal != start) {
                failed = true;
                pts.add(new int[]{ax, az}); pts.add(new int[]{bx, bz}); result = pts; return;
            }
            for (int c = goal; c != -1; c = par[c]) pts.add(new int[]{ax + (c / H + i0) * S, az + (c % H + j0) * S});
            Collections.reverse(pts);
            if (pts.size() < 2) pts.add(new int[]{bx, bz});
            pts.set(0, new int[]{ax, az});
            pts.set(pts.size() - 1, new int[]{bx, bz});
            // string pulling: skip waypoints while the straight line stays clear, equally dry/wet and not steep
            List<int[]> out = new ArrayList<>();
            int a = 0; out.add(pts.get(0));
            while (a < pts.size() - 1) {
                int best = a + 1;
                for (int b = pts.size() - 1; b > a + 1; b--) if (los(lv, pts.get(a), pts.get(b), boxes, ownA, ownB, sea)) { best = b; break; }
                out.add(pts.get(best)); a = best;
            }
            result = out;
        }
    }
    private static boolean los(ServerLevel lv, int[] p, int[] q, List<BoundingBox> boxes, boolean[] ownA, boolean[] ownB, int sea) {
        double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
        int n = (int) Math.ceil(len / 6);
        int prev = Spots.h(lv, p[0], p[1]);
        boolean wet0 = prev < sea;
        for (int i = 1; i <= n; i++) {
            int x = (int) Math.round(p[0] + (q[0] - p[0]) * (double) i / n), z = (int) Math.round(p[1] + (q[1] - p[1]) * (double) i / n);
            if (blocked(boxes, ownA, ownB, x, z)) return false;
            int h = Spots.h(lv, x, z);
            if ((h < sea) != wet0) return false;
            if (Math.abs(h - prev) > 3) return false;
            prev = h;
        }
        return true;
    }

    private static List<int[]> raster(List<int[]> poly) {
        List<int[]> t = new ArrayList<>();
        for (int i = 0; i + 1 < poly.size(); i++) {
            int[] p = poly.get(i), q = poly.get(i + 1);
            int dx = q[0] - p[0], dz = q[1] - p[1];
            int n = Math.max(Math.abs(dx), Math.abs(dz));
            for (int k = (i == 0 ? 0 : 1); k <= n; k++) {
                int x = p[0] + (int) Math.round(dx * (double) k / Math.max(1, n)), z = p[1] + (int) Math.round(dz * (double) k / Math.max(1, n));
                if (!t.isEmpty() && t.get(t.size() - 1)[0] == x && t.get(t.size() - 1)[1] == z) continue;
                t.add(new int[]{x, z});
            }
        }
        return t;
    }


    /** Corridor tiles of a map road with a detour around every station pad it would run through (the old roads drove over the platform and the office). */
    static List<int[]> plan(ServerLevel lv, List<int[]> poly) { return avoidKept(avoidPolice(lv, avoidStations(lv, raster(poly)))); }
    /** planned airport, hangar park and shipyard land is left alone, also while closed */
    private static List<int[]> avoidKept(List<int[]> t) {
        for (BoundingBox b : net.indcomplex.core.Planned.land()) {
            // an airport is checked for made blocks far round its box before it is built (AirCheck.RING = 56): a road at 3 blocks would hold it
            int pad = 3;
            if (net.indcomplex.aviation.Airports.all().stream().anyMatch(a -> a.fp[0] == b.minX() && a.fp[1] == b.minZ() && a.fp[2] == b.maxX() && a.fp[3] == b.maxZ())
                    && !in(t, 0, b.minX() - 64, b.minZ() - 64, b.maxX() + 64, b.maxZ() + 64)
                    && !in(t, t.size() - 1, b.minX() - 64, b.minZ() - 64, b.maxX() + 64, b.maxZ() + 64)) pad = 64;   // a road that ends nearer keeps the small detour
            t = around(t, b, pad, null);
        }
        return t;
    }
    static List<int[]> planNoPolice(ServerLevel lv, List<int[]> poly) { return avoidStations(lv, raster(poly)); }
    static List<int[]> rawTiles(List<int[]> poly) { return raster(poly); }

    private static boolean in(List<int[]> t, int i, int x0, int z0, int x1, int z1) { int[] q = t.get(i); return q[0] >= x0 && q[0] <= x1 && q[1] >= z0 && q[1] <= z1; }
    private static List<int[]> avoidStations(ServerLevel lv, List<int[]> t) {
        List<BoundingBox> boxes;
        try { boxes = net.indcomplex.rail.Rail.stationBoxes(lv); } catch (Throwable e) { return t; }
        for (BoundingBox b : boxes) t = around(t, b, 6, null);
        return t;
    }
    /** A police station in the way: the road goes past its front (the other side is its yard, and at Valemont the railway). */
    private static List<int[]> avoidPolice(ServerLevel lv, List<int[]> t) {
        for (var l : net.indcomplex.law.Stations.lots(lv)) t = around(t, l.box(), 5, l.street());
        return t;
    }
    private static List<int[]> around(List<int[]> t, BoundingBox b, int pad, Direction side) {
        int x0 = b.minX() - pad, x1 = b.maxX() + pad, z0 = b.minZ() - pad, z1 = b.maxZ() + pad;
        for (int guard = 0; guard < 4; guard++) {
            int n = t.size(), i0 = -1;
            for (int i = 0; i < n; i++) if (in(t, i, x0, z0, x1, z1)) { i0 = i; break; }
            if (i0 <= 0) break;                       // clear, or the road starts inside (an endpoint: leave it)
            int j = i0; while (j < n && in(t, j, x0, z0, x1, z1)) j++;
            int i1 = j - 1;
            if (i1 >= n - 1) break;
            int[] P = t.get(i0 - 1), Q = t.get(i1 + 1);
            List<int[]> verts = detour(P, Q, x0 - 1, z0 - 1, x1 + 1, z1 + 1, side);
            List<int[]> mid = raster(verts);
            List<int[]> out = new ArrayList<>(t.subList(0, i0 - 1));
            out.addAll(mid);
            out.addAll(t.subList(i1 + 2, n));
            IndComplex.LOG.info("roads: detour around {} {},{}..{},{} : {} tiles replaced by {}", side != null ? "police station" : "pad", b.minX(), b.minZ(), b.maxX(), b.maxZ(), i1 - i0 + 3, mid.size());
            t = out;
        }
        return t;
    }
    /** P -> round the outside of the rectangle (the shorter way) -> Q */
    private static List<int[]> detour(int[] P, int[] Q, int rx0, int rz0, int rx1, int rz1, Direction side) {
        int W = rx1 - rx0, H = rz1 - rz0, per = 2 * (W + H);
        int sp = ring(P, rx0, rz0, rx1, rz1), sq = ring(Q, rx0, rz0, rx1, rz1);
        int[][] corner = {{rx0, rz0}, {rx1, rz0}, {rx1, rz1}, {rx0, rz1}};
        int[] cpar = {0, W, W + H, 2 * W + H};
        int fwd = Math.floorMod(sq - sp, per), bwd = per - fwd;
        List<int[]> v = new ArrayList<>();
        v.add(P); v.add(at(sp, rx0, rz0, rx1, rz1));
        boolean forward = fwd <= bwd;
        if (side != null) {   // the way that runs along that side, not merely the shorter one
            int mid = switch (side) { case NORTH -> W / 2; case EAST -> W + H / 2; case SOUTH -> W + H + W / 2; default -> 2 * W + H + H / 2; };
            int d = Math.floorMod(mid - sp, per);
            forward = d <= fwd;
        }
        List<int[]> cs = new ArrayList<>(); List<Integer> ds = new ArrayList<>();
        for (int c = 0; c < 4; c++) {
            int d = forward ? Math.floorMod(cpar[c] - sp, per) : Math.floorMod(sp - cpar[c], per);
            if (d > 0 && d < (forward ? fwd : bwd)) { int k = 0; while (k < ds.size() && ds.get(k) < d) k++; ds.add(k, d); cs.add(k, corner[c]); }
        }
        v.addAll(cs);
        v.add(at(sq, rx0, rz0, rx1, rz1)); v.add(Q);
        return v;
    }
    private static int ring(int[] p, int rx0, int rz0, int rx1, int rz1) {
        int x = Math.max(rx0, Math.min(rx1, p[0])), z = Math.max(rz0, Math.min(rz1, p[1]));
        if (x > rx0 && x < rx1 && z > rz0 && z < rz1) {
            int dl = x - rx0, dr = rx1 - x, dt = z - rz0, db = rz1 - z, m = Math.min(Math.min(dl, dr), Math.min(dt, db));
            if (m == dt) z = rz0; else if (m == dr) x = rx1; else if (m == db) z = rz1; else x = rx0;
        }
        int W = rx1 - rx0, H = rz1 - rz0;
        if (z == rz0) return x - rx0;
        if (x == rx1) return W + (z - rz0);
        if (z == rz1) return W + H + (rx1 - x);
        return 2 * W + H + (rz1 - z);
    }
    private static int[] at(int s, int rx0, int rz0, int rx1, int rz1) {
        int W = rx1 - rx0, H = rz1 - rz0;
        if (s <= W) return new int[]{rx0 + s, rz0};
        if (s <= W + H) return new int[]{rx1, rz0 + (s - W)};
        if (s <= 2 * W + H) return new int[]{rx1 - (s - W - H), rz1};
        return new int[]{rx0, rz1 - (s - 2 * W - H)};
    }

    /** What this road must not write into: every reserved area (built sites, stations, houses, roads of the spawn town) except the ones its own ends stand in. */
    static List<BoundingBox> protectedBoxes(ServerLevel lv, List<int[]> t) {
        List<BoundingBox> all = new ArrayList<>(Hooks.reservedAreas);
        try { all.addAll(net.indcomplex.rail.Rail.stationBoxes(lv)); } catch (Throwable ignored) { }
        // police stations: their claim is only remembered until the next restart
        for (var l : net.indcomplex.law.Stations.lots(lv)) all.add(l.box().inflatedBy(1));
        int mnx = Integer.MAX_VALUE, mnz = Integer.MAX_VALUE, mxx = Integer.MIN_VALUE, mxz = Integer.MIN_VALUE;
        for (int[] q : t) { mnx = Math.min(mnx, q[0]); mxx = Math.max(mxx, q[0]); mnz = Math.min(mnz, q[1]); mxz = Math.max(mxz, q[1]); }
        int[] a = t.get(0), b = t.get(t.size() - 1);
        List<BoundingBox> out = new ArrayList<>();
        for (BoundingBox bb : all) {
            if (bb.maxX() < mnx - 2 || bb.minX() > mxx + 2 || bb.maxZ() < mnz - 2 || bb.minZ() > mxz + 2) continue;
            if (bb.isInside(new BlockPos(a[0], bb.minY(), a[1])) || bb.isInside(new BlockPos(b[0], bb.minY(), b[1]))) continue;
            if (bb.minX() - 6 <= a[0] && a[0] <= bb.maxX() + 6 && bb.minZ() - 6 <= a[1] && a[1] <= bb.maxZ() + 6) continue;
            if (bb.minX() - 6 <= b[0] && b[0] <= bb.maxX() + 6 && bb.minZ() - 6 <= b[1] && b[1] <= bb.maxZ() + 6) continue;
            out.add(bb);
        }
        return out;
    }
    private static boolean isProt(int x, int z) {
        if (net.indcomplex.world.FreshLand.keepRoad(curKey, x, z)) return true;
        for (BoundingBox b : prot) if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ()) return true;
        return false;
    }
    private static List<net.indcomplex.property.Claim> ownedClaims(ServerLevel lv) {
        var d = net.indcomplex.property.PropertyData.get(lv.getServer().overworld());
        List<net.indcomplex.property.Claim> out = new ArrayList<>();
        for (var c : d.lots.values()) if (c.owner != null) out.add(c);
        for (var c : d.deeds) if (c.owner != null) out.add(c);
        for (var c : d.exts) if (c.owner != null) out.add(c);
        return out;
    }
    private static boolean isOwned(int x, int z) {
        for (var c : owned) if (c.contains(x, z)) return true;
        return false;
    }
    static boolean roadish(BlockState s) {
        return s.is(Blocks.GRAVEL) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.DIRT_PATH)
            || s.is(Blocks.STONE_BRICK_SLAB) || s.is(Blocks.COBBLESTONE_SLAB) || s.is(Blocks.SPRUCE_PLANKS) || s.is(Blocks.SPRUCE_SLAB);
    }

    /** Re-lay tiles [s, e) of an already built road (its chunks must be loaded; the caller checks): old road blocks are read as road, a sunk road is lifted to the
     *  ground beside it, a road ghost standing above the new level is removed. */
    static void repairPiece(ServerLevel lv, List<int[]> all, int s, int e, int ctx, String label) {
        int a = Math.max(0, s - ctx), b = Math.min(all.size(), e + ctx);
        tiles = new ArrayList<>(all.subList(a, b)); idxBase = a; repairMode = true; prot = protectedBoxes(lv, all); HOUSE.clear();
        owned = ownedClaims(lv);
        profAt = 0; while (!profile(lv, false)) { }   // a short piece: all at once
        for (int i = s - a; i < e - a; i++) buildTile(lv, i);
        repairMode = false;
        IndComplex.LOG.info("roads: repaired {} tiles {}..{}", label, s, e);
    }
    /** Where the old road ran into a station pad: take the road off the ring of ground around the pad (grass again) so no dead stub is left in front of it. */
    static void eraseStub(ServerLevel lv, BoundingBox b, List<int[]> raw) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Set<Long> seen = new HashSet<>();
        owned = ownedClaims(lv);
        for (int[] q : raw) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            int x = q[0] + dx, z = q[1] + dz;
            if (x < b.minX() - 5 || x > b.maxX() + 5 || z < b.minZ() - 5 || z > b.maxZ() + 5) continue;
            if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ()) continue;
            if (!seen.add(BlockPos.asLong(x, 0, z)) || !net.indcomplex.core.ChunkGate.hasBlock(lv, x, z) || isOwned(x, z) || house(lv, x, z)) continue;
            int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            for (int k = 0; k < 6 && y > lv.getMinBuildHeight() + 2; k++, y--) {
                BlockState st = lv.getBlockState(m.set(x, y, z));
                if (st.isAir() || st.is(BlockTags.LEAVES)) continue;
                if (roadish(st) || st.is(Blocks.LANTERN) || st.is(Blocks.SPRUCE_FENCE)) { lv.setBlock(m, Blocks.AIR.defaultBlockState(), 2); continue; }
                if (y + 1 <= lv.getMaxBuildHeight() && lv.getBlockState(m.set(x, y + 1, z)).isAir()) { BlockState below = lv.getBlockState(m.set(x, y, z)); if (below.is(Blocks.DIRT) || below.is(Blocks.COARSE_DIRT)) lv.setBlock(m.set(x, y, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2); }
                break;
            }
        }
    }

    // ------------------------------------------------------------------ ground probe (loaded chunks)
    private static boolean soft(BlockState s) {
        return s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(Blocks.MANGROVE_ROOTS) || !s.blocksMotion() || s.canBeReplaced();
    }
    /** {ground y of the first solid block, water top y or MIN if dry} */
    private static int[] probe(ServerLevel lv, int x, int z) {
        int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        int waterTop = Integer.MIN_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
        for (; y > lv.getMinBuildHeight() + 1; y--) {
            m.setY(y);
            BlockState s = lv.getBlockState(m);
            if (!s.getFluidState().isEmpty()) { if (waterTop == Integer.MIN_VALUE) waterTop = y; continue; }
            if (soft(s)) continue;
            break;
        }
        return new int[]{y, waterTop};
    }

    /** A tile whose top block is road already (repair): the real ground is the lower of the natural ground three blocks to either side. */
    private static void unsink(ServerLevel lv, int i, int[] pr) {
        int x = tiles.get(i)[0], z = tiles.get(i)[1];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, pr[0], z);
        if (!roadish(lv.getBlockState(m))) return;
        int[] a = tiles.get(Math.max(0, i - 1)), b = tiles.get(Math.min(tiles.size() - 1, i + 1));
        int dx = b[0] - a[0], dz = b[1] - a[1];
        int[][] off = Math.abs(dx) >= Math.abs(dz) ? new int[][]{{0, 3}, {0, -3}} : new int[][]{{3, 0}, {-3, 0}};
        int low = Integer.MAX_VALUE;
        for (int[] o : off) {
            if (!net.indcomplex.core.ChunkGate.hasBlock(lv, x + o[0], z + o[1])) return;
            int[] q = probe(lv, x + o[0], z + o[1]);
            if (q[1] != Integer.MIN_VALUE || roadish(lv.getBlockState(m.set(x + o[0], q[0], z + o[1])))) return;
            low = Math.min(low, q[0]);
        }
        if (low > pr[0] && low - pr[0] <= 6) pr[0] = low;
    }

    // ------------------------------------------------------------------ profile
    private static int profAt;
    private static int[] profG, profFloor;
    private static double[] profRaw;
    /** The ground under every tile is read over as many ticks as it takes (a long road read in one tick froze the server); true when the levels are made. */
    private static boolean profile(ServerLevel lv, boolean onlyLoaded) {
        int n = tiles.size();
        if (profAt == 0 || profG == null || profG.length != n) { HOUSE.clear(); profG = new int[n]; wetT = new boolean[n]; profFloor = new int[n]; profRaw = new double[n]; profAt = 0; }
        int[] g = profG; int[] floor = profFloor;
        double[] raw = profRaw;
        long until = System.nanoTime() + 6_000_000L;
        for (; profAt < n; profAt++) {
            int i = profAt;
            if (System.nanoTime() > until || onlyLoaded && !loaded(lv, i)) return false;
            int[] pr = probe(lv, tiles.get(i)[0], tiles.get(i)[1]);
            if (house(lv, tiles.get(i)[0], tiles.get(i)[1])) pr = new int[]{natural(lv, tiles.get(i)[0], tiles.get(i)[1]), Integer.MIN_VALUE};   // a house on the line is not ground: the road keeps the land's level
            else if (repairMode && pr[1] == Integer.MIN_VALUE) unsink(lv, i, pr);
            boolean wet = pr[1] != Integer.MIN_VALUE;
            wetT[i] = wet; floor[i] = pr[0];
            g[i] = wet ? pr[1] + 1 : pr[0];
        }
        profAt = 0;
        int[] g0 = g.clone();
        for (int i = 0; i < n; i++) {
            if (wetT[i]) continue;
            int[] win = new int[25]; int c = 0;
            for (int k = Math.max(0, i - 12); k <= Math.min(n - 1, i + 12); k++) if (!wetT[k]) win[c++] = g0[k];
            if (c < 5) continue;
            int[] w = java.util.Arrays.copyOf(win, c); java.util.Arrays.sort(w);
            int med = w[c / 2];
            if (g0[i] > med + 6) { g[i] = med; floor[i] = med; }
        }
        for (int i = 0; i < n; i++) raw[i] = 2.0 * g[i] + 2;
        // bridge entry/exit tiles stay on the bank: a wet run of 1-2 tiles at a shore is just shoreline, still bridged
        lev = new int[n];
        for (int i = 0; i < n; i++) {
            if (wetT[i]) { lev[i] = (int) raw[i]; continue; }
            double s = 0; int c = 0;
            for (int k = Math.max(0, i - 5); k <= Math.min(n - 1, i + 5); k++) { s += raw[k]; c++; }
            lev[i] = (int) Math.round(s / c);
        }
        int[] wfloor = new int[n];
        for (int i = 0; i < n; i++) { if (wetT[i]) { if ((lev[i] & 1) == 1) lev[i]++; wfloor[i] = lev[i]; } else wfloor[i] = Integer.MIN_VALUE; }
        lev[0] = (int) raw[0]; lev[n - 1] = (int) raw[n - 1];
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 1; i < n - 1; i++) lev[i] = Math.max(lev[i], lev[i - 1] - 1);
            for (int i = n - 2; i > 0; i--) lev[i] = Math.max(lev[i], lev[i + 1] - 1);
            for (int i = 1; i < n - 1; i++) lev[i] = Math.max(wfloor[i], Math.min(lev[i], lev[i - 1] + 1));
            for (int i = n - 2; i > 0; i--) lev[i] = Math.max(wfloor[i], Math.min(lev[i], lev[i + 1] + 1));
            for (int i = 1; i < n - 1; i++) if (wetT[i] && (lev[i] & 1) == 1) lev[i]++;
        }
        // r6 road fix: the smoothing above could pull a dry tile below its own ground (a road sunk into a trench): never below the ground, only raised
        for (int i = 0; i < n; i++) if (!wetT[i]) lev[i] = Math.max(lev[i], (int) raw[i]);
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 1; i < n; i++) lev[i] = Math.max(lev[i], lev[i - 1] - 1);
            for (int i = n - 2; i >= 0; i--) lev[i] = Math.max(lev[i], lev[i + 1] - 1);
        }
        for (int i = 0; i < n; i++) if (wetT[i] && (lev[i] & 1) == 1) lev[i]++;
        // columns
        Map<Long, int[]> road = new HashMap<>();
        for (int i = 0; i < n; i++) {
            int tx = tiles.get(i)[0], tz = tiles.get(i)[1];
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                long k = BlockPos.asLong(tx + dx, 0, tz + dz);
                int d2 = dx * dx + dz * dz;
                int[] o = road.get(k);
                if (o == null || d2 < o[0]) road.put(k, new int[]{d2, i});
            }
        }
        Map<Long, int[]> rail = new HashMap<>();
        for (int i = 0; i < n; i++) {
            if (!wetT[i]) continue;
            int tx = tiles.get(i)[0], tz = tiles.get(i)[1];
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) continue;
                long k = BlockPos.asLong(tx + dx, 0, tz + dz);
                if (road.containsKey(k)) continue;
                int d2 = dx * dx + dz * dz;
                int[] o = rail.get(k);
                if (o == null || d2 < o[0]) rail.put(k, new int[]{d2, i});
            }
        }
        cols = new ArrayList<>();
        for (int i = 0; i < n; i++) cols.add(new ArrayList<>());
        for (var e : road.entrySet()) {
            BlockPos bp = BlockPos.of(e.getKey()); int i = e.getValue()[1];
            cols.get(i).add(new int[]{bp.getX(), bp.getZ(), lev[i], wetT[i] ? 1 : 0, i});
        }
        for (var e : rail.entrySet()) {
            BlockPos bp = BlockPos.of(e.getKey()); int i = e.getValue()[1];
            cols.get(i).add(new int[]{bp.getX(), bp.getZ(), lev[i], 2, i});
        }
        // the column levels of a deck must be even (full blocks); dry columns near a bridge keep their tile level
        return true;
    }

    private static final Map<Long, Boolean> HOUSE = new HashMap<>();

    /** y of the generator's own top ground block (buildings, trees and roads are not in it). */
    private static int natural(ServerLevel lv, int x, int z) {
        var cs = lv.getChunkSource();
        return cs.getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, lv, cs.randomState()) - 1;
    }
    private static boolean house(ServerLevel lv, int x, int z) {
        Boolean h = HOUSE.get(BlockPos.asLong(x, 0, z));
        if (h == null) HOUSE.put(BlockPos.asLong(x, 0, z), h = scanHouse(lv, x, z));
        return h;
    }
    private static boolean paving(BlockState s) {
        return s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.SPRUCE_PLANKS) || s.is(Blocks.COBBLESTONE_SLAB) || s.is(Blocks.STONE_BRICK_SLAB) || s.is(Blocks.SPRUCE_SLAB);
    }
    private static boolean scanHouse(ServerLevel lv, int x, int z) {
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, ng = Integer.MIN_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = top; y >= top - 24 && y > lv.getMinBuildHeight() + 1; y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            boolean rock = s.is(Blocks.STONE) || s.is(Blocks.SANDSTONE), log = s.is(BlockTags.LOGS), pave = paving(s);
            if (!rock && !log && !pave) continue;
            if (ng == Integer.MIN_VALUE) ng = natural(lv, x, z);
            if (y < ng - 2) break;                          // underground
            if (rock) { if (y > ng + 1 && builtRock(lv, m.immutable())) return true; }   // not hills, not a solid raised pad
            else if (log) { if (!tree(lv, m.immutable())) return true; }
            else if (!pavement(lv, x, y, z)) return true;
        }
        return false;
    }
    /** Stone with a man-made shape: air under it, open on two opposite sides (a wall), or a wall corner with a room inside. A solid pad or hill has none. */
    private static boolean builtRock(ServerLevel lv, BlockPos p) {
        if (open(lv, p.below())) return true;
        boolean e = open(lv, p.east()), w = open(lv, p.west()), n = open(lv, p.north()), so = open(lv, p.south());
        if (e && w || n && so) return true;
        if ((e || w) && (n || so)) return open(lv, p.relative(e ? Direction.WEST : Direction.EAST).relative(n ? Direction.SOUTH : Direction.NORTH));
        return false;
    }
    private static boolean open(ServerLevel lv, BlockPos p) { return !lv.getBlockState(p).isSolidRender(lv, p); }
    /** A road surface: rests on ground, water or a bridge pier and is open above. Walls, roofs, upper floors and floors under a roof are not. */
    private static boolean pavement(ServerLevel lv, int x, int y, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState self = lv.getBlockState(m.set(x, y, z)), below = lv.getBlockState(m.set(x, y - 1, z));
        boolean slab = self.getBlock() instanceof net.minecraft.world.level.block.SlabBlock;
        boolean rests = !below.getFluidState().isEmpty() || below.is(BlockTags.DIRT) || below.is(BlockTags.SAND) || below.is(BlockTags.BASE_STONE_OVERWORLD) || below.is(Blocks.GRAVEL)
                || below.is(Blocks.SANDSTONE) || below.is(Blocks.CLAY) || below.is(Blocks.STRIPPED_SPRUCE_LOG) || (slab && paving(below));
        if (!rests) return false;
        BlockState over = lv.getBlockState(m.set(x, y + 1, z));
        int from = !slab && over.getBlock() instanceof net.minecraft.world.level.block.SlabBlock && paving(over) ? y + 2 : y + 1;   // a ramp slab of a road on it
        for (int yy = from; yy <= from + 2; yy++) {
            BlockState s = lv.getBlockState(m.set(x, yy, z));
            if (!(s.isAir() || s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.FLOWERS) || s.is(Blocks.SPRUCE_FENCE) || s.is(Blocks.LANTERN) || s.is(BlockTags.RAILS))) return false;
        }
        return true;
    }
    /** Logs that belong together are a tree when natural leaves touch them and they form no wall (three in a line, two high). Bridge piers in water count as trees too. */
    private static boolean tree(ServerLevel lv, BlockPos at) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (!lv.getFluidState(at.relative(d)).isEmpty()) return true;
        Deque<BlockPos> q = new ArrayDeque<>(); Set<BlockPos> seen = new HashSet<>();
        q.add(at); seen.add(at);
        boolean leaves = false;
        while (!q.isEmpty() && seen.size() <= 160) {
            BlockPos p = q.poll();
            boolean wx = log(lv, p.east()) && log(lv, p.west()), wz = log(lv, p.north()) && log(lv, p.south());
            if ((wx || wz) && (log(lv, p.above()) && log(lv, p.above().relative(wx ? Direction.EAST : Direction.SOUTH))
                    || log(lv, p.below()) && log(lv, p.below().relative(wx ? Direction.EAST : Direction.SOUTH)))) return false;
            for (Direction d : Direction.values()) {
                BlockState s = lv.getBlockState(p.relative(d));
                if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock && !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) leaves = true;
            }
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = p.offset(dx, dy, dz);
                if (!seen.contains(n) && log(lv, n)) { seen.add(n); q.add(n); }
            }
        }
        return leaves;
    }
    private static boolean log(ServerLevel lv, BlockPos p) { return lv.getBlockState(p).is(BlockTags.LOGS); }

    // ------------------------------------------------------------------ building
    /** Is there a lantern on a post in this column already (at, just under or just over the probed ground)? */
    private static boolean hasLamp(ServerLevel lv, int x, int y, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
        for (int yy = y - 3; yy <= y + 4; yy++) {
            m.setY(yy);
            if (lv.getBlockState(m).is(Blocks.LANTERN) && lv.getBlockState(m.set(x, yy - 1, z)).is(Blocks.SPRUCE_FENCE)) return true;
        }
        return false;
    }
    /** True when the column from just under the road up to 9 above it holds something somebody built. */
    private static boolean built(ServerLevel lv, int x, int y, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
        for (int yy = y - 1; yy <= y + 9; yy++) {
            m.setY(yy);
            BlockState s = lv.getBlockState(m);
            if (s.isAir() || !s.getFluidState().isEmpty() || roadish(s) || net.indcomplex.townlife.Builder.natural(s) || net.indcomplex.townlife.Builder.passable(s)) continue;
            if (s.is(Blocks.SPRUCE_FENCE) || s.is(Blocks.LANTERN) || s.is(BlockTags.RAILS) || s.is(Blocks.STONE) || s.is(BlockTags.DIRT) || s.is(Blocks.MOSS_CARPET)) continue;   // moss carpet on swamp roots is not a building: those columns were skipped and left holes
            return true;
        }
        return false;
    }
    /** The flat road surface of a column. */
    static BlockState surface(int x, int z) { BlockState s = roadFull(x, z); return s.is(Blocks.DIRT_PATH) ? Blocks.COARSE_DIRT.defaultBlockState() : s; }
    private static BlockState roadFull(int x, int z) {
        int h = Math.floorMod(x * 73856093 ^ z * 19349663, 10);
        return switch (h) {
            case 0, 1, 2 -> Blocks.GRAVEL.defaultBlockState();
            case 3, 4 -> Blocks.COARSE_DIRT.defaultBlockState();
            case 5, 6 -> Blocks.COBBLESTONE.defaultBlockState();
            case 7 -> Blocks.STONE_BRICKS.defaultBlockState();
            case 8 -> Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            default -> Blocks.DIRT_PATH.defaultBlockState();
        };
    }

    private static void buildTile(ServerLevel lv, int i) {
        int n = tiles.size();
        for (int[] c : cols.get(i)) {
            int x = c[0], z = c[1], L = c[2], kind = c[3];
            if (isProt(x, z) || isOwned(x, z)) continue;   // a building, a station or somebody's land: the road stops at it
            if (kind == 0 && RoadRepair.deck(lv, x, z, L / 2.0)) { builtCols++; continue; }
            boolean even = (L & 1) == 0;
            int y = even ? (L - 2) / 2 : (L - 1) / 2;
            if (kind == 0 && !wetT[c[4]]) {   // dry road: never lower than the natural ground of its own column (no trench), rail and track bed stay as they are
                int[] gc = probe(lv, x, z);
                if (gc[1] == Integer.MIN_VALUE) {
                    BlockState top = lv.getBlockState(new BlockPos(x, gc[0], z));
                    if (top.is(BlockTags.RAILS) || lv.getBlockState(new BlockPos(x, gc[0] + 1, z)).is(BlockTags.RAILS)) continue;
                    if (!(repairMode && roadish(top)) && gc[0] > y && gc[0] - y <= 3) { y = gc[0]; even = true; }
                }
            }
            if (house(lv, x, z) || built(lv, x, y, z)) continue;   // a house, or anything that is not ground, plants or old road: never cut into it
            BlockState surf;
            if (kind == 0) {
                if (even) { surf = roadFull(x, z); if (surf.is(Blocks.DIRT_PATH)) surf = Blocks.COARSE_DIRT.defaultBlockState(); }
                else surf = ((x + z) & 3) == 0 ? Blocks.STONE_BRICK_SLAB.defaultBlockState() : Blocks.COBBLESTONE_SLAB.defaultBlockState();
            } else {
                surf = even ? Blocks.SPRUCE_PLANKS.defaultBlockState() : Blocks.SPRUCE_SLAB.defaultBlockState();
            }
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
            if (kind == 0) {
                // fill under the road down to solid ground
                for (int yy = y - 1; yy >= Math.max(lv.getMinBuildHeight() + 1, y - 14); yy--) {
                    m.setY(yy);
                    BlockState cur = lv.getBlockState(m);
                    if (!cur.getFluidState().isEmpty() || soft(cur)) lv.setBlock(m, yy == y - 1 && !even ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
                    else break;
                }
            }
            m.setY(y); lv.setBlock(m, surf, 2);
            int top = kind == 2 ? y + 2 : y + 1;
            if (repairMode && kind == 0) for (int yy = y + 1; yy <= y + 9; yy++) { m.setY(yy); if (roadish(lv.getBlockState(m)) || lv.getBlockState(m).is(Blocks.DIRT)) lv.setBlock(m, Blocks.AIR.defaultBlockState(), 2); }   // old road standing above the new level
            for (int yy = top; yy <= y + 4; yy++) { m.setY(yy); BlockState cur = lv.getBlockState(m); if (!cur.isAir()) lv.setBlock(m, Blocks.AIR.defaultBlockState(), 2); }
            if (kind == 2) {
                m.setY(y + 1); lv.setBlock(m, Blocks.SPRUCE_FENCE.defaultBlockState(), 3);
                if (c[4] % 6 == 0) {   // pier down to the sea floor
                    for (int yy = y - 1; yy > Math.max(lv.getMinBuildHeight() + 1, y - 50); yy--) {
                        m.setY(yy); BlockState cur = lv.getBlockState(m);
                        if (!cur.getFluidState().isEmpty() || soft(cur)) lv.setBlock(m, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), 2); else break;
                    }
                }
            }
            builtCols++; wrote.add(BlockPos.asLong(x, 0, z));
        }
        // lamp post every 24 tiles on dry road, alternating sides
        if ((i + idxBase) % 24 == 12 && !wetT[i] && i > 4 && i < n - 4) {
            int[] spot = lampSpot(i);
            int px = spot[0], pz = spot[1];
            int[] pr = probe(lv, px, pz);
            // re-laying a road: the probe stands on a lamp that is there already, never put a second one on top of it
            if (!hasLamp(lv, px, pr[0], pz) && pr[1] == Integer.MIN_VALUE && !isProt(px, pz) && !isOwned(px, pz) && !house(lv, px, pz) && !built(lv, px, pr[0] + 1, pz)) {
                wrote.add(BlockPos.asLong(px, 0, pz));
                BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(px, pr[0] + 1, pz);
                lv.setBlock(m, Blocks.SPRUCE_FENCE.defaultBlockState(), 3);
                m.setY(pr[0] + 2); lv.setBlock(m, Blocks.SPRUCE_FENCE.defaultBlockState(), 3);
                m.setY(pr[0] + 3); lv.setBlock(m, Blocks.LANTERN.defaultBlockState(), 3);
            }
        }
    }
}
