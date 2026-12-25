/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.port;

import java.util.*;
import java.util.function.DoubleBinaryOperator;

final class SeaRoute {
    /** The height map of NationMap, sea below 62. A square here is 4 x 4 of its cells. */
    private static final int ORG = net.indcomplex.map.NationMap.ORG, CELL = net.indcomplex.map.NationMap.CELL, K = 4, N = net.indcomplex.map.NationMap.N / K, SIDE = CELL * K, SEA = 62;
    private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    /** Near the port the straight way out may cross what the map calls land (a dredged basin, a narrow quay). */
    private static final int FREE = 96, REACH = 8;

    private final DoubleBinaryOperator height;
    private final Map<String, List<List<int[]>>> targets;
    private final int[] from;
    private final byte[] water = new byte[N * N];
    private final float[] dist = new float[N * N];
    private final int[] prev = new int[N * N];
    private final PriorityQueue<Long> queue = new PriorityQueue<>();
    private Map<String, List<int[]>> result;
    private String problem = "";
    private boolean done;

    SeaRoute(DoubleBinaryOperator height, int x, int z, Map<String, List<List<int[]>>> targets) {
        this.height = height;
        this.targets = targets;
        this.from = new int[]{x, z};
        Arrays.fill(dist, Float.MAX_VALUE);
        Arrays.fill(prev, -1);
        int start = start(x, z);
        if (start < 0) { fail("The water here does not reach the open sea, so no ship could come."); return; }
        dist[start] = 0;
        queue.add((long) start);
    }

    boolean done() { return done; }
    /** Country port id to the points {x, z} from the own port to it. Null when there is no way. */
    Map<String, List<int[]>> result() { return result; }
    String problem() { return problem; }

    private void fail(String why) { problem = why; done = true; queue.clear(); }

    private static int centre(int i) { return ORG + i * SIDE + SIDE / 2; }
    private static int square(int w) { return Math.max(0, Math.min(N - 1, Math.floorDiv(w - ORG, SIDE))); }

    private boolean sea(int i, int j) {
        if (i < 0 || j < 0 || i >= N || j >= N) return false;
        int k = j * N + i;
        if (water[k] == 0) {
            byte w = 1;
            for (int a = 0; a < K && w == 1; a++) for (int b = 0; b < K; b++)
                if (height.applyAsDouble(ORG + (i * K + a) * CELL + CELL / 2.0, ORG + (j * K + b) * CELL + CELL / 2.0) >= SEA) { w = 2; break; }
            water[k] = w;
        }
        return water[k] == 1;
    }

    /** The nearest open square with water on the way to it. */
    private int start(int x, int z) {
        int ci = square(x), cj = square(z), best = -1;
        double bd = Double.MAX_VALUE;
        for (int dj = -REACH; dj <= REACH; dj++) for (int di = -REACH; di <= REACH; di++) {
            int i = ci + di, j = cj + dj;
            if (!sea(i, j)) continue;
            double d = Math.hypot(centre(i) - x, centre(j) - z);
            if (d >= bd || !wet(x, z, centre(i), centre(j))) continue;
            bd = d;
            best = j * N + i;
        }
        return best;
    }

    private boolean wet(int x0, int z0, int x1, int z1) {
        double len = Math.hypot(x1 - x0, z1 - z0);
        for (double d = FREE; d < len; d += 4)
            if (height.applyAsDouble(x0 + (x1 - x0) * d / len, z0 + (z1 - z0) * d / len) >= SEA) return false;
        return true;
    }

    /** Works for about this long; call once a tick until {@link #done}. */
    void step(long nanos) {
        if (done) return;
        long end = System.nanoTime() + nanos;
        int n = 0;
        while (!queue.isEmpty()) {
            if ((++n & 63) == 0 && System.nanoTime() > end) return;
            long e = queue.poll();
            int k = (int) (e & 0xFFFFF);
            if ((e >>> 20) / 16f > dist[k] + 0.1f) continue;
            int i = k % N, j = k / N;
            for (int[] s : STEPS) {
                int a = i + s[0], b = j + s[1];
                if (!sea(a, b)) continue;
                // a small dislike of the shore keeps the line off the beaches
                boolean shore = !sea(a + 1, b) || !sea(a - 1, b) || !sea(a, b + 1) || !sea(a, b - 1);
                float d = dist[k] + (s[0] != 0 && s[1] != 0 ? 1.414f : 1f) * (shore ? 1.6f : 1f);
                int to = b * N + a;
                if (d >= dist[to]) continue;
                dist[to] = d;
                prev[to] = k;
                queue.add(((long) (d * 16) << 20) | to);
            }
        }
        finish();
    }

    private void finish() {
        Map<String, List<int[]>> out = new LinkedHashMap<>();
        for (var t : targets.entrySet()) {
            double best = Double.MAX_VALUE;
            List<int[]> lane = null;
            int at = 0;
            for (List<int[]> l : t.getValue()) {
                double len = 0;
                for (int i = 0; i < l.size(); i++) {
                    int[] p = l.get(i);
                    if (i > 0) len += Math.hypot(p[0] - l.get(i - 1)[0], p[1] - l.get(i - 1)[1]);
                    int k = square(p[1]) * N + square(p[0]);
                    if (dist[k] == Float.MAX_VALUE) continue;
                    double total = dist[k] * SIDE + len;
                    if (total < best) { best = total; lane = l; at = i; }
                }
            }
            if (lane == null) { fail("No sea route from this water to every country port, so the lines would not come."); return; }
            List<int[]> way = new ArrayList<>();
            way.add(from);
            way.addAll(own(square(lane.get(at)[1]) * N + square(lane.get(at)[0])));
            for (int i = at; i >= 0; i--) way.add(lane.get(i));
            out.put(t.getKey(), way);
        }
        result = out;
        done = true;
    }

    /** The squares from the start to k, with the points that lie on a straight open line left out. */
    private List<int[]> own(int k) {
        List<Integer> path = new ArrayList<>();
        for (int c = k; c >= 0; c = prev[c]) path.add(c);
        Collections.reverse(path);
        List<int[]> out = new ArrayList<>();
        int i = 0;
        out.add(point(path.get(0)));
        while (i < path.size() - 1) {
            int j = Math.min(path.size() - 1, i + 80);
            while (j > i + 1 && !open(path.get(i), path.get(j))) j--;
            out.add(point(path.get(j)));
            i = j;
        }
        return out;
    }

    private static int[] point(int k) { return new int[]{centre(k % N), centre(k / N)}; }

    private boolean open(int a, int b) {
        double ai = a % N, aj = a / N, di = b % N - ai, dj = b / N - aj, len = Math.hypot(di, dj);
        int steps = (int) (len * 3) + 1;
        for (int s = 0; s <= steps; s++)
            if (!sea((int) Math.round(ai + di * s / steps), (int) Math.round(aj + dj * s / steps))) return false;
        return true;
    }
}
