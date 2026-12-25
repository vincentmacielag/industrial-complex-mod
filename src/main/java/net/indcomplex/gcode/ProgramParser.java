/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gcode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tolerant G-code line parser that flattens a program into a polyline path (arcs linearised to 0.02 mm chord error).
 * Package private; Simulator is the public face.
 */
final class ProgramParser {
    static final double CHORD_TOL = 0.02;
    static final int F_RAPID = 1, F_SPINDLE = 2;

    static final class Result {
        double[] x, y, z, cum;      // per point, stock coordinates
        byte[] flags;               // per segment ending at point i
        short[] tool;
        int[] line;
        int n;                      // point count
        final List<String> warnings = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
        boolean anyFeed;
        double minX = 1e300, maxX = -1e300, minY = 1e300, maxY = -1e300, minZ = 1e300, maxZ = -1e300;
        double total() { return n > 0 ? cum[n - 1] : 0; }
    }

    private final MachineKind kind;
    private final StockSpec stock;
    private final boolean lathe;
    private final Result r = new Result();
    private final Set<String> seen = new HashSet<>();
    private int cap = 4096;

    private final double[] cur = new double[3];   // program coords (lathe: x = radius)
    private int motion = 0;
    private int plane;
    private boolean absMode = true, arcAbs = false, diam = true, inch = false, spindle = false, ended = false;
    private int tool = 1;
    private int lineNo = 0;

    private ProgramParser(MachineKind kind, StockSpec stock) {
        this.kind = kind; this.stock = stock; this.lathe = kind == MachineKind.LATHE;
        this.plane = lathe ? 18 : 17;
        r.x = new double[cap]; r.y = new double[cap]; r.z = new double[cap]; r.cum = new double[cap];
        r.flags = new byte[cap]; r.tool = new short[cap]; r.line = new int[cap];
    }

    static Result parse(String text, MachineKind kind, StockSpec stock) {
        ProgramParser p = new ProgramParser(kind, stock);
        p.run(text == null ? "" : text);
        return p.r;
    }

    // ------------------------------------------------------------------ geometry helpers
    private double[] home() {
        if (lathe) return new double[]{stock.radiusMm() + 10, 0, 10};
        return new double[]{stock.xMinMm + stock.sizeXMm / 2, stock.yMinMm + stock.sizeYMm / 2, 25};
    }

    private void warn(String msg) {
        String m = lineNo > 0 ? "L" + lineNo + ": " + msg : msg;
        if (r.warnings.size() < 200 && seen.add(m)) r.warnings.add(m);
    }
    private void warnOnce(String key, String msg) {
        if (seen.add("K:" + key)) warn(msg);
    }
    private void error(String msg) {
        if (r.errors.size() < 50) r.errors.add((lineNo > 0 ? "L" + lineNo + ": " : "") + msg);
    }

    private void grow() {
        cap *= 2;
        r.x = Arrays.copyOf(r.x, cap); r.y = Arrays.copyOf(r.y, cap); r.z = Arrays.copyOf(r.z, cap);
        r.cum = Arrays.copyOf(r.cum, cap); r.flags = Arrays.copyOf(r.flags, cap);
        r.tool = Arrays.copyOf(r.tool, cap); r.line = Arrays.copyOf(r.line, cap);
    }

    private void addPoint(double[] p, boolean rapid) {
        double sx = lathe ? p[0] : p[0] - stock.xMinMm;
        double sy = lathe ? 0 : p[1] - stock.yMinMm;
        double sz = p[2];
        if (r.n >= cap) grow();
        if (r.n > 0) {
            double dx = sx - r.x[r.n - 1], dy = sy - r.y[r.n - 1], dz = sz - r.z[r.n - 1];
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-9) return;
            r.cum[r.n] = r.cum[r.n - 1] + d;
        } else r.cum[0] = 0;
        r.x[r.n] = sx; r.y[r.n] = sy; r.z[r.n] = sz;
        r.flags[r.n] = (byte) ((rapid ? F_RAPID : 0) | (spindle ? F_SPINDLE : 0));
        r.tool[r.n] = (short) tool;
        r.line[r.n] = lineNo;
        r.n++;
        if (!rapid && r.n > 1) {
            r.anyFeed = true;
            r.minX = Math.min(r.minX, p[0]); r.maxX = Math.max(r.maxX, p[0]);
            r.minY = Math.min(r.minY, p[1]); r.maxY = Math.max(r.maxY, p[1]);
            r.minZ = Math.min(r.minZ, p[2]); r.maxZ = Math.max(r.maxZ, p[2]);
        }
    }

    // ------------------------------------------------------------------ word container
    private static final class Words {
        final double[] v = new double[26];
        final boolean[] has = new boolean[26];
        final double[] g = new double[24]; int ng;
        final double[] m = new double[16]; int nm;
        boolean bad;
        boolean has(char c) { return has[c - 'A']; }
        double val(char c) { return v[c - 'A']; }
    }

    private Words tokenize(String line) {
        Words w = new Words();
        String s = GUtil.stripComments(line).toUpperCase();
        int n = s.length(), i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '%' || c == '/' || c == '\r') { i++; continue; }
            if (c == '#' || c == '[' || c == ']' || c == '=') { w.bad = true; return w; }
            if (c >= 'A' && c <= 'Z') {
                i++;
                while (i < n && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) i++;
                int st = i;
                if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                int digits = 0; boolean dot = false;
                while (i < n) {
                    char d = s.charAt(i);
                    if (d >= '0' && d <= '9') { digits++; i++; }
                    else if (d == '.' && !dot) { dot = true; i++; }
                    else break;
                }
                if (i < n && (s.charAt(i) == '[' || s.charAt(i) == '#')) { w.bad = true; return w; }
                if (digits == 0) { warn("word '" + c + "' has no number, ignored"); continue; }
                double val;
                try { val = Double.parseDouble(s.substring(st, i)); } catch (Exception e) { warn("bad number after '" + c + "'"); continue; }
                if (c == 'G') { if (w.ng < w.g.length) w.g[w.ng++] = val; }
                else if (c == 'M') { if (w.nm < w.m.length) w.m[w.nm++] = val; }
                else { w.v[c - 'A'] = val; w.has[c - 'A'] = true; }
            } else {
                warn("unexpected character '" + c + "' ignored");
                i++;
            }
        }
        return w;
    }

    // ------------------------------------------------------------------ main loop
    private void run(String text) {
        double[] h = home();
        System.arraycopy(h, 0, cur, 0, 3);
        spindle = false;
        addPoint(cur, true);
        String[] lines = text.split("\r?\n|\r");
        for (int i = 0; i < lines.length && !ended; i++) {
            lineNo = i + 1;
            try { execLine(lines[i]); }
            catch (RuntimeException e) { error("internal error: " + e); }
        }
        lineNo = 0;
    }

    private void execLine(String raw) {
        Words w = tokenize(raw);
        if (w.bad) { warn("expressions / parameters are not supported, line skipped"); return; }
        boolean skipMotion = false, g28 = false, g53 = false;

        // T word
        if (w.has('T')) {
            int t = (int) Math.round(w.val('T'));
            if (lathe) { if (t >= 100) t = t / 100; else if (t >= 10) t = t / 10; }
            tool = t;
        }
        // M words (spindle before motion)
        boolean end = false;
        for (int i = 0; i < w.nm; i++) {
            int m = (int) Math.round(w.m[i]);
            switch (m) {
                case 3: case 4: spindle = true; break;
                case 5: spindle = false; break;
                case 0: case 1: case 6: case 7: case 8: case 9: case 48: case 49: break;
                case 2: case 30: end = true; break;
                default: warn("M" + m + " not supported, ignored");
            }
        }
        // G words
        int mot = -1;
        for (int i = 0; i < w.ng; i++) {
            int g = (int) Math.round(w.g[i] * 10);
            switch (g) {
                case 0: mot = 0; break;
                case 10: mot = 1; break;
                case 20: mot = 2; break;
                case 30: mot = 3; break;
                case 40: break; // dwell
                case 70: if (lathe) diam = true; else warnOnce("g7", "G7 ignored on the mill"); break;
                case 80: if (lathe) diam = false; else warnOnce("g8", "G8 ignored on the mill"); break;
                case 100: case 920: case 500: case 520: warnOnce("g" + g, "G" + w.g[i] + " ignored (no offsets simulated)"); skipMotion = true; break;
                case 170: plane = 17; break;
                case 180: plane = 18; break;
                case 190: plane = 19; break;
                case 200: inch = true; break;
                case 210: inch = false; break;
                case 280: case 300: g28 = true; break;
                case 281: case 301: skipMotion = true; break;
                case 400: case 490: case 800: case 610: case 640: case 171: case 181: case 191: break;
                case 410: case 420: warnOnce("comp", "cutter compensation (G41/G42) ignored"); break;
                case 430: case 440: warnOnce("tlo", "tool length offset ignored"); break;
                case 530: g53 = true; break;
                case 540: case 550: case 560: case 570: case 580: case 590:
                case 591: case 592: case 593: break;
                case 900: absMode = true; break;
                case 910: absMode = false; break;
                case 901: arcAbs = true; break;
                case 911: arcAbs = false; break;
                case 940: case 950: case 960: case 970: case 980: case 990: break;
                case 700: case 710: case 730: case 760: case 810: case 820: case 830: case 840: case 850:
                case 860: case 870: case 880: case 890:
                    warnOnce("g" + g, "canned cycle G" + w.g[i] + " is not simulated, line skipped"); skipMotion = true; break;
                default: warn("unknown code G" + w.g[i] + " ignored");
            }
        }
        if (mot >= 0) motion = mot;
        if (w.has('A') || w.has('B') || (w.has('C') && !lathe)) warnOnce("rot", "rotary axes A/B/C are ignored");

        if (!skipMotion) {
            if (g28) doHome(w);
            else if (hasAxes(w)) doMotion(w, g53);
        }
        if (end) ended = true;
    }

    private boolean hasAxes(Words w) {
        if (lathe) return w.has('X') || w.has('Z') || w.has('U') || w.has('W');
        return w.has('X') || w.has('Y') || w.has('Z');
    }

    private double[] target(Words w) {
        double[] t = cur.clone();
        double conv = inch ? 25.4 : 1.0;
        if (lathe) {
            double k = conv * (diam ? 0.5 : 1.0);
            if (w.has('X')) t[0] = absMode ? w.val('X') * k : cur[0] + w.val('X') * k;
            if (w.has('U')) t[0] = cur[0] + w.val('U') * k;
            if (w.has('Z')) t[2] = absMode ? w.val('Z') * conv : cur[2] + w.val('Z') * conv;
            if (w.has('W')) t[2] = cur[2] + w.val('W') * conv;
        } else {
            char[] ax = {'X', 'Y', 'Z'};
            for (int i = 0; i < 3; i++)
                if (w.has(ax[i])) t[i] = absMode ? w.val(ax[i]) * conv : cur[i] + w.val(ax[i]) * conv;
        }
        return t;
    }

    private void doHome(Words w) {
        double[] h = home();
        double[] mid = hasAxes(w) ? target(w) : cur.clone();
        if (hasAxes(w)) { addPoint(mid, true); System.arraycopy(mid, 0, cur, 0, 3); }
        double[] t = cur.clone();
        boolean all = !hasAxes(w);
        if (lathe) {
            if (all || w.has('X') || w.has('U')) t[0] = h[0];
            if (all || w.has('Z') || w.has('W')) t[2] = h[2];
        } else {
            if (all || w.has('Z')) t[2] = h[2];
            // retract Z first, then XY
            if (t[2] != cur[2]) { double[] a = cur.clone(); a[2] = t[2]; addPoint(a, true); System.arraycopy(a, 0, cur, 0, 3); }
            if (all || w.has('X')) t[0] = h[0];
            if (all || w.has('Y')) t[1] = h[1];
        }
        addPoint(t, true);
        System.arraycopy(t, 0, cur, 0, 3);
    }

    private void doMotion(Words w, boolean g53) {
        double[] t = target(w);
        switch (motion) {
            case 0: addPoint(t, true); break;
            case 1: addPoint(t, false); break;
            case 2: case 3: arc(t, motion == 3, w); break;
        }
        System.arraycopy(t, 0, cur, 0, 3);
    }

    // ------------------------------------------------------------------ arcs
    private void arc(double[] t, boolean ccw, Words w) {
        int a, b, c; char la, lb;
        switch (plane) {
            case 17: a = 0; b = 1; c = 2; la = 'I'; lb = 'J'; break;
            case 18: a = 2; b = 0; c = 1; la = 'K'; lb = 'I'; break;
            default: a = 1; b = 2; c = 0; la = 'J'; lb = 'K'; break;
        }
        double conv = inch ? 25.4 : 1.0;
        double sa = cur[a], sb = cur[b], ea = t[a], eb = t[b];
        double ca, cb;
        if (w.has('R')) {
            double R = w.val('R') * conv;
            double dx = ea - sa, dy = eb - sb, d = Math.hypot(dx, dy);
            if (d < 1e-9) { warn("R arc with identical start and end ignored"); return; }
            double h2 = R * R - d * d / 4;
            if (h2 < 0) { if (-h2 > 0.05 * Math.max(1, Math.abs(R))) warn("arc radius too small for chord (R" + R + ", chord " + f2(d) + ")"); h2 = 0; }
            double hh = Math.sqrt(h2);
            double ux = -dy / d, uy = dx / d;
            double sign = ccw ? 1 : -1;
            if (R < 0) sign = -sign;
            ca = sa + dx / 2 + sign * ux * hh;
            cb = sb + dy / 2 + sign * uy * hh;
        } else if (w.has(la) || w.has(lb)) {
            double oa = w.has(la) ? w.val(la) * conv : 0, ob = w.has(lb) ? w.val(lb) * conv : 0;
            if (arcAbs) { ca = w.has(la) ? oa : sa; cb = w.has(lb) ? ob : sb; }
            else { ca = sa + oa; cb = sb + ob; }
        } else {
            warn("arc without center or radius, treated as a line");
            addPoint(t, false);
            return;
        }
        double rs = Math.hypot(sa - ca, sb - cb), re = Math.hypot(ea - ca, eb - cb);
        if (Math.abs(rs - re) > 0.05) warn("arc radius mismatch " + f2(Math.abs(rs - re)) + " mm (start " + f2(rs) + ", end " + f2(re) + ")");
        double th0 = Math.atan2(sb - cb, sa - ca), th1 = Math.atan2(eb - cb, ea - ca);
        double sweep;
        if (Math.hypot(ea - sa, eb - sb) < 1e-6) sweep = ccw ? 2 * Math.PI : -2 * Math.PI;
        else {
            sweep = th1 - th0;
            if (ccw) { while (sweep <= 1e-9) sweep += 2 * Math.PI; while (sweep > 2 * Math.PI + 1e-9) sweep -= 2 * Math.PI; }
            else { while (sweep >= -1e-9) sweep -= 2 * Math.PI; while (sweep < -2 * Math.PI - 1e-9) sweep += 2 * Math.PI; }
        }
        double rmax = Math.max(rs, re);
        int nseg;
        if (rmax <= CHORD_TOL) nseg = 1;
        else {
            double dth = 2 * Math.acos(1 - CHORD_TOL / rmax);
            nseg = (int) Math.ceil(Math.abs(sweep) / dth);
        }
        nseg = Math.max(1, Math.min(nseg, 20000));
        double c0 = cur[c], c1 = t[c];
        double[] p = new double[3];
        for (int i = 1; i <= nseg; i++) {
            if (i == nseg) { addPoint(t, false); break; }
            double f = (double) i / nseg;
            double ang = th0 + sweep * f, rad = rs + (re - rs) * f;
            p[a] = ca + rad * Math.cos(ang);
            p[b] = cb + rad * Math.sin(ang);
            p[c] = c0 + (c1 - c0) * f;
            addPoint(p, false);
        }
    }

    private static String f2(double v) { return String.format(java.util.Locale.ROOT, "%.3f", v); }
}
