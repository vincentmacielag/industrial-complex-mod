/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import java.util.ArrayList;
import java.util.List;

/** A railway centre line sampled every 1 m of arc length (x, y = rail top height, z). Shared by server and client. */
public final class Track {
    public final int n;
    public final float[] x, y, z;
    /** per sample: 0 ground, 1 viaduct, 2 tunnel, 3 level crossing, 4 station zone */
    public final byte[] type;
    private float[] vlim;   // speed limit per sample (m/s), lazily built

    public Track(float[] x, float[] y, float[] z, byte[] type) { this.n = x.length; this.x = x; this.y = y; this.z = z; this.type = type; }

    public double length() { return n - 1; }

    /** out = {x, y, z, yawDeg(MC: 0 = +z), pitchDeg(+ = nose up)} */
    public void at(double s, double[] out) {
        if (s < 0) s = 0; if (s > n - 1.001) s = n - 1.001;
        int i = (int) Math.floor(s); double f = s - i;
        out[0] = x[i] + (x[i + 1] - x[i]) * f; out[1] = y[i] + (y[i + 1] - y[i]) * f; out[2] = z[i] + (z[i + 1] - z[i]) * f;
        int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 2);
        double dx = x[b] - x[a], dz = z[b] - z[a], dy = y[b] - y[a];
        out[3] = Math.toDegrees(Math.atan2(-dx, dz));
        out[4] = Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
    }

    /** MC yaw of the tangent at sample i (smoothed over +-2 m) */
    public double yawAt(double s) { double[] o = new double[5]; at(s, o); return o[3]; }

    /** curvature radius at s (blocks), 1e9 when straight */
    public double radiusAt(int i) {
        i = Math.max(2, Math.min(n - 3, i));
        double a1 = Math.atan2(z[i] - z[i - 2], x[i] - x[i - 2]), a2 = Math.atan2(z[i + 2] - z[i], x[i + 2] - x[i]);
        double d = a2 - a1; while (d > Math.PI) d -= 2 * Math.PI; while (d < -Math.PI) d += 2 * Math.PI;
        double k = Math.abs(d) / 2.0;
        return k < 1e-6 ? 1e9 : 1.0 / k;
    }

    /** Speed limit envelope: curve limit (v = sqrt(1.8 R)) plus braking ahead of every slower stretch (decel 0.7). */
    public float[] limits(float vmax) {
        if (vlim != null && vlim.length == n && vlim[0] > 0) return vlim;
        float[] v = new float[n];
        for (int i = 0; i < n; i++) v[i] = (float) Math.min(vmax, Math.sqrt(1.8 * radiusAt(i)));
        for (int i = n - 2; i >= 0; i--) v[i] = (float) Math.min(v[i], Math.sqrt(v[i + 1] * v[i + 1] + 2 * 0.7));
        for (int i = 1; i < n; i++) v[i] = (float) Math.min(v[i], Math.sqrt(v[i - 1] * v[i - 1] + 2 * 0.7));
        v[0] = Math.max(v[0], 1f); vlim = v; return v;
    }

    public double minRadius() { double m = 1e9; for (int i = 2; i < n - 2; i++) m = Math.min(m, radiusAt(i)); return m; }

    // ------------------------------------------------------------------ build from a polyline
    /** Round every corner with a circular arc of radius up to R (shrunk when the legs are short), sample every 1 m. y is left at 0. */
    public static Track fromPolyline(List<double[]> pts, double R) {
        int m = pts.size();
        double[][] p = pts.toArray(new double[0][]);
        // unit directions + lengths
        double[] len = new double[m - 1]; double[][] d = new double[m - 1][2];
        for (int i = 0; i < m - 1; i++) { double dx = p[i + 1][0] - p[i][0], dz = p[i + 1][1] - p[i][1]; len[i] = Math.hypot(dx, dz); d[i][0] = dx / Math.max(1e-9, len[i]); d[i][1] = dz / Math.max(1e-9, len[i]); }
        double[] tan = new double[m], rad = new double[m];
        for (int k = 1; k < m - 1; k++) {
            double dot = Math.max(-1, Math.min(1, d[k - 1][0] * d[k][0] + d[k - 1][1] * d[k][1]));
            double th = Math.acos(dot);
            if (th < Math.toRadians(0.4)) continue;
            double tmax = Math.min(len[k - 1] * (k == 1 ? 0.98 : 0.5), len[k] * (k == m - 2 ? 0.98 : 0.5));
            double r = Math.min(R, tmax / Math.tan(th / 2));
            tan[k] = r * Math.tan(th / 2); rad[k] = r;
        }
        List<double[]> dense = new ArrayList<>();
        dense.add(new double[]{p[0][0], p[0][1]});
        for (int k = 1; k < m - 1; k++) {
            if (tan[k] <= 0) { dense.add(new double[]{p[k][0], p[k][1]}); continue; }
            double[] a = {p[k][0] - d[k - 1][0] * tan[k], p[k][1] - d[k - 1][1] * tan[k]};
            double cross = d[k - 1][0] * d[k][1] - d[k - 1][1] * d[k][0];   // >0: turning towards +z side (left in x,z plane)
            double sgn = cross > 0 ? 1 : -1;
            double nx = -d[k - 1][1] * sgn, nz = d[k - 1][0] * sgn;          // unit normal towards the circle centre
            double cx = a[0] + nx * rad[k], cz = a[1] + nz * rad[k];
            double a0 = Math.atan2(a[1] - cz, a[0] - cx);
            double dot = Math.max(-1, Math.min(1, d[k - 1][0] * d[k][0] + d[k - 1][1] * d[k][1]));
            double th = Math.acos(dot);
            int steps = Math.max(2, (int) Math.ceil(th * rad[k] / 0.5));
            for (int s = 0; s <= steps; s++) {
                double aa = a0 + sgn * th * s / steps;
                dense.add(new double[]{cx + Math.cos(aa) * rad[k], cz + Math.sin(aa) * rad[k]});
            }
        }
        dense.add(new double[]{p[m - 1][0], p[m - 1][1]});
        // resample at 1 m
        List<float[]> out = new ArrayList<>();
        double acc = 0, next = 0;
        out.add(new float[]{(float) dense.get(0)[0], (float) dense.get(0)[1]}); next = 1;
        for (int i = 0; i + 1 < dense.size(); i++) {
            double[] a = dense.get(i), b = dense.get(i + 1);
            double sl = Math.hypot(b[0] - a[0], b[1] - a[1]);
            while (acc + sl >= next - 1e-9) {
                double f = (next - acc) / Math.max(1e-9, sl);
                out.add(new float[]{(float) (a[0] + (b[0] - a[0]) * f), (float) (a[1] + (b[1] - a[1]) * f)});
                next += 1;
            }
            acc += sl;
        }
        int n = out.size();
        float[] x = new float[n], y = new float[n], z = new float[n];
        for (int i = 0; i < n; i++) { x[i] = out.get(i)[0]; z[i] = out.get(i)[1]; }
        return new Track(x, y, z, new byte[n]);
    }
}
