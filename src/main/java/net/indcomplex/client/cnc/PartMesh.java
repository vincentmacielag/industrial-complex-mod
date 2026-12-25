/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import net.indcomplex.gcode.LatheProfile;
import net.indcomplex.gcode.MillHeightfield;

/**
 * Turns the engine's results into quads. Lathe: surface of revolution about +x (face at x=0, chuck side at +x).
 * Mill: heightfield columns with the stock's minimum corner at the origin: x = X, y = height, z = -Y.
 */
final class PartMesh {
    private PartMesh() {}
    static final int SIDES = 26;
    private static final float[] P = new float[12], N = new float[12];

    // ------------------------------------------------------------------ lathe
    static void lathe(Painter p, LatheProfile pr, float s, int rgb, boolean pieceOnly, float spinDeg, boolean bands) {
        int n = pieceOnly ? pr.pieceSlices() : LatheProfile.N;
        double dz = pr.sliceHeightMm();
        int i = 0;
        while (i < n) {
            if (!pr.hasMaterial(i)) { i++; continue; }
            int j = i;
            while (j < n && pr.hasMaterial(j)) j++;
            run(p, pr, i, j, dz, s, rgb, spinDeg, bands);
            i = j;
        }
    }

    private static void run(Painter p, LatheProfile pr, int i0, int j0, double dz, float s, int rgb, float spinDeg, boolean bands) {
        int cnt = j0 - i0 + 2;
        double[] a = new double[cnt], ro = new double[cnt], ri = new double[cnt];
        a[0] = i0 * dz; ro[0] = pr.outerRadius[i0]; ri[0] = pr.innerRadius[i0];
        for (int k = i0; k < j0; k++) {
            int ix = k - i0 + 1;
            a[ix] = (k + 0.5) * dz; ro[ix] = pr.outerRadius[k]; ri[ix] = Math.min(pr.innerRadius[k], pr.outerRadius[k]);
        }
        a[cnt - 1] = j0 * dz; ro[cnt - 1] = pr.outerRadius[j0 - 1]; ri[cnt - 1] = Math.min(pr.innerRadius[j0 - 1], pr.outerRadius[j0 - 1]);
        // simplify: drop points that lie on the line between the last kept point and the next one
        int[] kept = new int[cnt];
        int kc = 0;
        kept[kc++] = 0;
        for (int m = 1; m < cnt - 1; m++) {
            int q = kept[kc - 1];
            double t = (a[m] - a[q]) / Math.max(1e-9, a[m + 1] - a[q]);
            double eo = ro[m] - (ro[q] + (ro[m + 1] - ro[q]) * t), ei = ri[m] - (ri[q] + (ri[m + 1] - ri[q]) * t);
            if (Math.abs(eo) > 0.03 || Math.abs(ei) > 0.03) kept[kc++] = m;
        }
        kept[kc++] = cnt - 1;
        int K = kc;
        float[] A = new float[K], RO = new float[K], RI = new float[K];
        for (int t = 0; t < K; t++) { A[t] = (float) (a[kept[t]] * s); RO[t] = (float) (ro[kept[t]] * s); RI[t] = (float) (ri[kept[t]] * s); }
        float[] cs = new float[SIDES + 1], sn = new float[SIDES + 1];
        for (int f = 0; f <= SIDES; f++) {
            double th = Math.toRadians(spinDeg) + 2 * Math.PI * f / SIDES;
            cs[f] = (float) Math.cos(th); sn[f] = (float) Math.sin(th);
        }
        // segment normals in the (x, radial) plane
        float[] sx = new float[K - 1], sr = new float[K - 1], ix = new float[K - 1], ir = new float[K - 1];
        for (int t = 0; t < K - 1; t++) {
            float da = A[t + 1] - A[t];
            float dro = RO[t + 1] - RO[t], dri = RI[t + 1] - RI[t];
            float lo = (float) Math.hypot(da, dro), li = (float) Math.hypot(da, dri);
            sx[t] = lo < 1e-6f ? 0 : -dro / lo; sr[t] = lo < 1e-6f ? 1 : da / lo;
            ix[t] = li < 1e-6f ? 0 : dri / li; ir[t] = li < 1e-6f ? -1 : -da / li;
        }
        for (int t = 0; t < K - 1; t++) {
            // outer surface
            float[] n0 = smooth(sx, sr, t, false), n1 = smooth(sx, sr, t, true);
            for (int f = 0; f < SIDES; f++) {
                p.color(rgb, bands && (f & 1) == 1 ? 0.92f : 1.0f);
                fillRing(A[t], RO[t], A[t + 1], RO[t + 1], n0, n1, cs, sn, f);
                p.quad(P, N);
            }
            if (RI[t] > 0.02f || RI[t + 1] > 0.02f) {
                float[] m0 = smooth(ix, ir, t, false), m1 = smooth(ix, ir, t, true);
                for (int f = 0; f < SIDES; f++) {
                    p.color(rgb, 0.72f);
                    fillRing(A[t], RI[t], A[t + 1], RI[t + 1], m0, m1, cs, sn, f);
                    p.quad(P, N);
                }
            }
        }
        // end caps
        for (int end = 0; end < 2; end++) {
            int t = end == 0 ? 0 : K - 1;
            float nxc = end == 0 ? -1 : 1;
            for (int f = 0; f < SIDES; f++) {
                p.color(rgb, bands && (f & 1) == 1 ? 0.96f : 1.05f);
                p.quad(A[t], RI[t] * cs[f], RI[t] * sn[f], A[t], RI[t] * cs[f + 1], RI[t] * sn[f + 1],
                        A[t], RO[t] * cs[f + 1], RO[t] * sn[f + 1], A[t], RO[t] * cs[f], RO[t] * sn[f], nxc, 0, 0);
            }
        }
    }

    /** Vertex normal (x, radial) at the start (end=false) or end (end=true) of segment t, smoothed with its neighbour. */
    private static float[] smooth(float[] nx, float[] nr, int t, boolean end) {
        int o = end ? t + 1 : t - 1;
        float x = nx[t], r = nr[t];
        if (o >= 0 && o < nx.length) {
            float dot = x * nx[o] + r * nr[o];
            if (dot > 0.55f) {
                float sx = x + nx[o], sr = r + nr[o], l = (float) Math.hypot(sx, sr);
                if (l > 1e-6f) { x = sx / l; r = sr / l; }
            }
        }
        return new float[]{x, r};
    }

    private static void fillRing(float a0, float r0, float a1, float r1, float[] n0, float[] n1, float[] cs, float[] sn, int f) {
        int[] fi = {f, f, f + 1, f + 1};
        float[] aa = {a0, a1, a1, a0}, rr = {r0, r1, r1, r0};
        float[][] nn = {n0, n1, n1, n0};
        int[] ff = {f, f, f + 1, f + 1};
        for (int k = 0; k < 4; k++) {
            int c = ff[k];
            P[k * 3] = aa[k]; P[k * 3 + 1] = rr[k] * cs[c]; P[k * 3 + 2] = rr[k] * sn[c];
            N[k * 3] = nn[k][0]; N[k * 3 + 1] = nn[k][1] * cs[c]; N[k * 3 + 2] = nn[k][1] * sn[c];
        }
    }

    // ------------------------------------------------------------------ mill
    /** Darker the deeper the cut, so engraving and pockets read clearly. */
    private static float shade(float depthMm) { return (float) (1.0 - 0.52 * (1.0 - Math.exp(-depthMm / 0.45))); }

    static void mill(Painter p, MillHeightfield h, float s, float zs, int rgb) {
        final int N = MillHeightfield.N;
        float cxp = (float) (h.sizeXMm / N * s), cyp = (float) (h.sizeYMm / N * s);
        float sz = (float) h.sizeZMm;
        // bottom
        p.color(rgb, 0.45f);
        p.quad(0, 0, 0, N * cxp, 0, 0, N * cxp, 0, -N * cyp, 0, 0, -N * cyp, 0, -1, 0);
        for (int j = 0; j < N; j++) {
            float zf = -j * cyp, zb = -(j + 1) * cyp;
            int i = 0;
            while (i < N) {
                float ht = h.at(i, j);
                int e = i + 1;
                while (e < N && Math.abs(h.at(e, j) - ht) < 0.02f) e++;
                if (ht > 0.01f) {
                    float f = shade(sz - ht);
                    p.color(rgb, f);
                    p.quad(i * cxp, ht * zs, zf, e * cxp, ht * zs, zf, e * cxp, ht * zs, zb, i * cxp, ht * zs, zb, 0, 1, 0);
                }
                i = e;
            }
            for (int c = 0; c < N; c++) {
                float ht = h.at(c, j);
                if (ht <= 0.01f) continue;
                float f = shade(sz - ht) * 0.95f;
                float x0 = c * cxp, x1 = (c + 1) * cxp;
                float w = c > 0 ? h.at(c - 1, j) : 0, ea = c < N - 1 ? h.at(c + 1, j) : 0;
                float fr = j > 0 ? h.at(c, j - 1) : 0, bk = j < N - 1 ? h.at(c, j + 1) : 0;
                if (w < ht - 0.02f) { p.color(rgb, f * 0.80f); p.quad(x0, w * zs, zf, x0, w * zs, zb, x0, ht * zs, zb, x0, ht * zs, zf, -1, 0, 0); }
                if (ea < ht - 0.02f) { p.color(rgb, f * 0.80f); p.quad(x1, ea * zs, zf, x1, ea * zs, zb, x1, ht * zs, zb, x1, ht * zs, zf, 1, 0, 0); }
                if (fr < ht - 0.02f) { p.color(rgb, f * 0.92f); p.quad(x0, fr * zs, zf, x1, fr * zs, zf, x1, ht * zs, zf, x0, ht * zs, zf, 0, 0, 1); }
                if (bk < ht - 0.02f) { p.color(rgb, f * 0.70f); p.quad(x0, bk * zs, zb, x1, bk * zs, zb, x1, ht * zs, zb, x0, ht * zs, zb, 0, 0, -1); }
            }
        }
    }
}
