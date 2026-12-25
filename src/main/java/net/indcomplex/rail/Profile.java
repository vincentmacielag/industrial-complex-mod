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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/** Vertical alignment: terrain heights smoothed over ~80 m, grade limited to 3 %, floors over water, flat station ends. */
final class Profile {
    static final double G = 0.03;
    static final int END = 150;

    /** fills track.y (rail top) and track.type, returns terrain heights */
    static int[] compute(ServerLevel lv, Track t) { return compute(lv, t, Integer.MIN_VALUE, Integer.MIN_VALUE); }
    /** pinA / pinB: rail level of a station that already stands at that end (its whole pad stays flat), or MIN_VALUE. */
    static final int PAD = 196;
    static int[] compute(ServerLevel lv, Track t, int pinA, int pinB) {
        boolean fa = pinA != Integer.MIN_VALUE, fb = pinB != Integer.MIN_VALUE;
        int n = t.n, sea = ChunkGate.sea(lv);
        int[] gt = new int[n];
        boolean[] wet = new boolean[n];
        for (int i = 0; i < n; i++) {
            int h = ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, (int) Math.floor(t.x[i]), (int) Math.floor(t.z[i]));
            gt[i] = h - 1;
            wet[i] = h - 1 < sea - 1;
        }
        if (fa) for (int i = 0; i < Math.min(PAD, n); i++) { gt[i] = pinA - 1; wet[i] = false; }
        if (fb) for (int i = Math.max(0, n - PAD); i < n; i++) { gt[i] = pinB - 1; wet[i] = false; }
        // smoothed terrain: effective surface (sea level over water)
        double[] eff = new double[n];
        for (int i = 0; i < n; i++) eff[i] = wet[i] ? sea : gt[i] + 1;
        double[] pre = new double[n + 1];
        for (int i = 0; i < n; i++) pre[i + 1] = pre[i] + eff[i];
        double[] p = new double[n];
        for (int i = 0; i < n; i++) { int a = Math.max(0, i - 40), b = Math.min(n - 1, i + 40); p[i] = (pre[b + 1] - pre[a]) / (b - a + 1); }
        int lo = Math.min(fa ? PAD : END, n / 2 - 1), hi = Math.max(n - 1 - (fb ? PAD : END), n / 2);
        double pa = fa ? pinA : p[Math.min(100, n - 1)], pb = fb ? pinB : p[Math.max(0, n - 1 - 100)];
        for (int i = 0; i <= lo; i++) p[i] = pa;
        for (int i = hi; i < n; i++) p[i] = pb;
        // grade limit between the flat ends (forward then backward until stable)
        for (int it = 0; it < 8; it++) {
            boolean ch = false;
            for (int i = lo + 1; i < hi; i++) { double q = Math.max(p[i - 1] - G, Math.min(p[i - 1] + G, p[i])); if (q != p[i]) { p[i] = q; ch = true; } }
            for (int i = hi - 1; i > lo; i--) { double q = Math.max(p[i + 1] - G, Math.min(p[i + 1] + G, p[i])); if (q != p[i]) { p[i] = q; ch = true; } }
            if (!ch) break;
        }
        // floors over water (deck 5 m above the surface), raise only
        boolean any = false;
        for (int i = 0; i < n; i++) if (wet[i]) { p[i] = Math.max(p[i], sea + 5); any = true; }
        if (any) for (int it = 0; it < 4; it++) {
            for (int i = 1; i < n; i++) p[i] = Math.max(p[i], p[i - 1] - G);
            for (int i = n - 2; i >= 0; i--) p[i] = Math.max(p[i], p[i + 1] - G);
        }
        // keep the stations flat at the level the profile arrives with
        if (fa) { p[lo] = pinA; for (int i = lo + 1; i < hi; i++) p[i] = Math.min(p[i], pinA + 0.05 * (i - lo)); }
        if (fb) { p[hi] = pinB; for (int i = hi - 1; i > lo; i--) p[i] = Math.min(p[i], pinB + 0.05 * (hi - i)); }
        double la = p[lo], lb = p[hi];
        for (int i = 0; i <= lo; i++) p[i] = la;
        for (int i = hi; i < n; i++) p[i] = lb;
        for (int i = 0; i < n; i++) t.y[i] = (float) Math.round(p[i] * 16.0) / 16f;
        // classification
        byte[] ty = t.type;
        boolean[] via = new boolean[n], tun = new boolean[n];
        for (int i = 0; i < n; i++) {
            double fill = p[i] - (gt[i] + 1);
            via[i] = wet[i] || fill >= 7;
            tun[i] = (gt[i] + 1) - p[i] >= 9.5;
        }
        dropShort(via, 14); dropShort(tun, 18);
        for (int i = 0; i < n; i++) ty[i] = (byte) (i <= lo + 20 || i >= hi - 20 ? 4 : tun[i] ? 2 : via[i] ? 1 : 0);
        return gt;
    }

    private static void dropShort(boolean[] a, int min) {
        int n = a.length;
        for (int i = 0; i < n; ) {
            if (!a[i]) { i++; continue; }
            int j = i; while (j < n && a[j]) j++;
            if (j - i < min) for (int k = i; k < j; k++) a[k] = false;
            i = j;
        }
    }
}
