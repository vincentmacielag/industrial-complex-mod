/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.traffic;

import net.minecraft.nbt.IntArrayTag;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A flat polyline (x, y = road surface top, z) with cumulative length: what a vehicle follows. Server only. */
public final class Route {
    private double[] x = new double[32], y = new double[32], z = new double[32], cum = new double[32];
    private byte[] fl = new byte[32];
    public int n;
    public double len;

    public static final byte BRIDGE = 1, STREET = 2;

    public void add(double px, double py, double pz, byte flags) {
        if (n > 0) {
            double d = Math.hypot(px - x[n - 1], pz - z[n - 1]);
            if (d < 0.35) return;
            len += d;
        }
        if (n == x.length) {
            int c = n * 2;
            x = Arrays.copyOf(x, c); y = Arrays.copyOf(y, c); z = Arrays.copyOf(z, c); cum = Arrays.copyOf(cum, c); fl = Arrays.copyOf(fl, c);
        }
        x[n] = px; y[n] = py; z[n] = pz; cum[n] = len; fl[n] = flags; n++;
    }
    public void add(double px, double py, double pz) { add(px, py, pz, (byte) 0); }

    private int seg(double s) {
        int i = Arrays.binarySearch(cum, 0, n, s);
        if (i < 0) i = -i - 2;
        return Mth.clamp(i, 0, Math.max(0, n - 2));
    }

    /** out = {x, y, z}; s is clamped to the route */
    public void pos(double s, double[] out) {
        if (n == 0) { out[0] = out[1] = out[2] = 0; return; }
        if (n == 1) { out[0] = x[0]; out[1] = y[0]; out[2] = z[0]; return; }
        s = Mth.clamp(s, 0, len);
        int i = seg(s);
        double l = cum[i + 1] - cum[i], t = l < 1e-6 ? 0 : (s - cum[i]) / l;
        out[0] = x[i] + (x[i + 1] - x[i]) * t; out[1] = y[i] + (y[i + 1] - y[i]) * t; out[2] = z[i] + (z[i + 1] - z[i]) * t;
    }
    public boolean bridge(double s) { return n > 1 && (fl[seg(s)] & BRIDGE) != 0; }

    /** MC yaw (degrees) of the travel direction at s, smoothed over about 6 blocks so corners are not instant turns */
    public float yaw(double s) {
        if (n < 2) return 0f;
        double[] a = new double[3], b = new double[3];
        pos(s - 3.2, a); pos(s + 3.2, b);
        double dx = b[0] - a[0], dz = b[2] - a[2];
        if (dx * dx + dz * dz < 1e-6) { pos(s - 8, a); pos(s + 8, b); dx = b[0] - a[0]; dz = b[2] - a[2]; }
        if (dx * dx + dz * dz < 1e-6) {
            int i = seg(Mth.clamp(s, 0, len));
            dx = x[i + 1] - x[i];
            dz = z[i + 1] - z[i];
        }
        if (dx * dx + dz * dz < 1e-6) return 0f;
        return (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
    }
    /** how sharp the road bends over the next 14 blocks, degrees of heading change */
    public double bend(double s) {
        return Math.abs(Mth.wrapDegrees(yaw(s + 14) - yaw(s)));
    }

    public byte flagAt(double s) { return n > 1 ? fl[seg(s)] : 0; }
    /** copy of the route from distance `from` onward (its own s = 0 there) */
    public Route tail(double from) {
        Route r = new Route();
        double[] p = new double[3]; pos(from, p);
        r.add(p[0], p[1], p[2], flagAt(from));
        for (int i = 0; i < n; i++) if (cum[i] > from) r.add(x[i], y[i], z[i], fl[i]);
        return r;
    }
    public void addAll(Route o) { for (int i = 0; i < o.n; i++) add(o.x[i], o.y[i], o.z[i], o.fl[i]); }

    public double[] first() { return new double[]{x[0], y[0], z[0]}; }
    public double[] last() { return new double[]{x[n - 1], y[n - 1], z[n - 1]}; }

    // ------------------------------------------------------------------ nbt
    public IntArrayTag toTag() {
        int[] a = new int[n * 3 + 1];
        a[0] = n;
        for (int i = 0; i < n; i++) { a[1 + i * 3] = (int) Math.round(x[i] * 2); a[2 + i * 3] = ((int) Math.round((y[i] + 64) * 4) & 0xFFFFF) | ((fl[i] & 3) << 20); a[3 + i * 3] = (int) Math.round(z[i] * 2); }
        return new IntArrayTag(a);
    }
    public static Route fromTag(int[] a) {
        Route r = new Route();
        if (a.length < 1) return r;
        int cnt = a[0];
        for (int i = 0; i < cnt && 3 + i * 3 < a.length; i++) {
            int yy = a[2 + i * 3];
            r.add(a[1 + i * 3] / 2.0, (yy & 0xFFFFF) / 4.0 - 64, a[3 + i * 3] / 2.0, (byte) ((yy >> 20) & 3));
        }
        return r;
    }

    public List<double[]> points() {
        List<double[]> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(new double[]{x[i], y[i], z[i]});
        return l;
    }
}
