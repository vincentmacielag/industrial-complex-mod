/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.sentry;

import net.indcomplex.client.model.RenderCtx;

import static net.indcomplex.client.sentry.SentryModels.*;

/**
 * 043: the small real parts the drawn guns and launchers share: cut profiles, round hoses, hollow muzzles, panels with a dark seam, lenses, belts.
 * Pixels (16 = 1 block). Nothing here knows a block or an entity.
 */
final class Kit {
    private Kit() {}

    /** Paint of an exact colour. */
    static RenderCtx col(RenderCtx c, int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        boolean pale = r > 0xCF || g > 0xD5 || b > 0xD6;              // both blocks are nearly one flat tone, so round things show no stripes
        int br = pale ? 0xF9 : 0xCF, bg = pale ? 0xFE : 0xD5, bb = pale ? 0xFE : 0xD6;
        c.noTint().sprite(pale ? "minecraft:block/snow" : "minecraft:block/white_concrete");
        return c.tint(0xFF000000 | Math.min(255, r * 255 / br) << 16 | Math.min(255, g * 255 / bg) << 8 | Math.min(255, b * 255 / bb));
    }
    static final int STEEL = 0x5C6067, BLACK = 0x25272B, SEAM = 0x2C2F33, BOLT = 0x9A9FA5, BRASS = 0xB8923C, COPPER = 0xA5603A;

    // ------------------------------------------------------------------ shapes
    private static float[] pt(int axis, float a, float b, float t) { return axis == 0 ? new float[] {t, b, a} : axis == 1 ? new float[] {a, t, b} : new float[] {a, b, t}; }
    /** A convex outline pushed along an axis. Outline points: x axis (z, y), y axis (x, z), z axis (x, y). */
    static void prism(RenderCtx c, int axis, float lo, float hi, float... p) {
        int n = p.length / 2;
        float ca = 0, cb = 0;
        for (int i = 0; i < n; i++) { ca += p[2 * i] / n; cb += p[2 * i + 1] / n; }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float a0 = p[2 * i], b0 = p[2 * i + 1], a1 = p[2 * j], b1 = p[2 * j + 1], na = b1 - b0, nb = a0 - a1;
            if (na * ((a0 + a1) / 2 - ca) + nb * ((b0 + b1) / 2 - cb) < 0) { na = -na; nb = -nb; }
            c.face4(pt(axis, a0, b0, lo), pt(axis, a1, b1, lo), pt(axis, a1, b1, hi), pt(axis, a0, b0, hi), pt(axis, na, nb, 0));
        }
        for (int i = 1; i + 1 < n; i += 2) {
            int j = i + 1, k = Math.min(i + 2, n - 1);
            c.face4(pt(axis, p[0], p[1], hi), pt(axis, p[2 * i], p[2 * i + 1], hi), pt(axis, p[2 * j], p[2 * j + 1], hi), pt(axis, p[2 * k], p[2 * k + 1], hi), pt(axis, 0, 0, 1));
            c.face4(pt(axis, p[0], p[1], lo), pt(axis, p[2 * i], p[2 * i + 1], lo), pt(axis, p[2 * j], p[2 * j + 1], lo), pt(axis, p[2 * k], p[2 * k + 1], lo), pt(axis, 0, 0, -1));
        }
    }
    /** A box with the four edges along {@code axis} cut off by {@code k}. */
    static void cut(RenderCtx c, int axis, float x0, float y0, float z0, float x1, float y1, float z1, float k) {
        float a0 = axis == 0 ? z0 : x0, a1 = axis == 0 ? z1 : x1, b0 = axis == 1 ? z0 : y0, b1 = axis == 1 ? z1 : y1, lo = axis == 0 ? x0 : axis == 1 ? y0 : z0, hi = axis == 0 ? x1 : axis == 1 ? y1 : z1;
        if (a1 < a0) { float t = a0; a0 = a1; a1 = t; }
        if (lo > hi) { float t = lo; lo = hi; hi = t; }
        prism(c, axis, lo, hi, a0 + k, b0, a1 - k, b0, a1, b0 + k, a1, b1 - k, a1 - k, b1, a0 + k, b1, a0, b1 - k, a0, b0 + k);
    }
    /** An upright box with cut corners and a sloped rim round the top. */
    static void soft(RenderCtx c, float x0, float y0, float z0, float x1, float y1, float z1, float k) {
        if (x1 < x0) { float t = x0; x0 = x1; x1 = t; }
        float[][] a = {{x0 + k, z0}, {x1 - k, z0}, {x1, z0 + k}, {x1, z1 - k}, {x1 - k, z1}, {x0 + k, z1}, {x0, z1 - k}, {x0, z0 + k}};
        float mx = (x0 + x1) / 2, mz = (z0 + z1) / 2, sx = 1 - 2 * k / (x1 - x0), sz = 1 - 2 * k / (z1 - z0), ym = y1 - k * .7f;
        float[] low = new float[16];
        for (int i = 0; i < 8; i++) { low[2 * i] = a[i][0]; low[2 * i + 1] = a[i][1]; }
        float[][] t = new float[8][];
        for (int i = 0; i < 8; i++) t[i] = new float[] {mx + (a[i][0] - mx) * sx, y1, mz + (a[i][1] - mz) * sz};
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            float ox = (a[i][0] + a[j][0]) / 2 - mx, oz = (a[i][1] + a[j][1]) / 2 - mz;
            float nx = a[j][1] - a[i][1], nz = a[i][0] - a[j][0]; if (nx * ox + nz * oz < 0) { nx = -nx; nz = -nz; }
            float[] p = {a[i][0], ym, a[i][1]}, q = {a[j][0], ym, a[j][1]};
            c.face4(new float[] {a[i][0], y0, a[i][1]}, new float[] {a[j][0], y0, a[j][1]}, q, p, new float[] {nx, 0, nz});
            float l = (float) Math.hypot(nx, nz);
            c.face4(p, q, t[j], t[i], new float[] {nx / l, .7f, nz / l});
        }
        for (int i = 1; i < 7; i += 2) {
            c.face4(t[0], t[i], t[i + 1], t[Math.min(7, i + 2)], new float[] {0, 1, 0});
            c.face4(new float[] {a[0][0], y0, a[0][1]}, new float[] {a[i][0], y0, a[i][1]}, new float[] {a[i + 1][0], y0, a[i + 1][1]}, new float[] {a[Math.min(7, i + 2)][0], y0, a[Math.min(7, i + 2)][1]}, new float[] {0, -1, 0});
        }
    }
    /** An open pipe: outside, inside and both rims. */
    static void hollow(RenderCtx c, int axis, float cx, float cy, float cz, float ro, float ri, float len, int n) { hollow(c, axis, cx, cy, cz, ro, ri, len, n, axis != 2); }
    static void hollow(RenderCtx c, int axis, float cx, float cy, float cz, float ro, float ri, float len, int n, boolean rear) {
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * (i + .5) / n, b = 2 * Math.PI * (i + 1.5) / n, m = (a + b) / 2;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b), cm = (float) Math.cos(m), sm = (float) Math.sin(m), h = len / 2;
            float[][] o = {q(axis, cx, cy, cz, -h, ca * ro, sa * ro), q(axis, cx, cy, cz, -h, cb * ro, sb * ro), q(axis, cx, cy, cz, h, cb * ro, sb * ro), q(axis, cx, cy, cz, h, ca * ro, sa * ro)};
            float[][] v = {q(axis, cx, cy, cz, -h, ca * ri, sa * ri), q(axis, cx, cy, cz, -h, cb * ri, sb * ri), q(axis, cx, cy, cz, h, cb * ri, sb * ri), q(axis, cx, cy, cz, h, ca * ri, sa * ri)};
            c.face4(o[0], o[1], o[2], o[3], q(axis, 0, 0, 0, 0, cm, sm)).face4(v[0], v[1], v[2], v[3], q(axis, 0, 0, 0, 0, -cm, -sm));
            c.face4(o[2], o[3], v[3], v[2], q(axis, 0, 0, 0, 1, 0, 0));
            if (rear) c.face4(o[0], o[1], v[1], v[0], q(axis, 0, 0, 0, -1, 0, 0));
        }
    }
    private static float[] q(int axis, float cx, float cy, float cz, float along, float a, float b) {
        return axis == 0 ? new float[] {cx + along, cy + a, cz + b} : axis == 1 ? new float[] {cx + a, cy + along, cz + b} : new float[] {cx + a, cy + b, cz + along};
    }
    /** The side of a tube without its two ends, for parts whose ends sit inside something. */
    static void rod(RenderCtx c, int axis, float cx, float cy, float cz, float r0, float r1, float len, int n) {
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * (i + .5) / n, b = 2 * Math.PI * (i + 1.5) / n, m = (a + b) / 2;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b), h = len / 2;
            c.face4(q(axis, cx, cy, cz, -h, ca * r0, sa * r0), q(axis, cx, cy, cz, -h, cb * r0, sb * r0), q(axis, cx, cy, cz, h, cb * r1, sb * r1), q(axis, cx, cy, cz, h, ca * r1, sa * r1), q(axis, 0, 0, 0, 0, (float) Math.cos(m), (float) Math.sin(m)));
        }
    }
    static void rod(RenderCtx c, int axis, float cx, float cy, float cz, float r, float len, int n) { rod(c, axis, cx, cy, cz, r, r, len, n); }
    /** A round plate seen from one side only. */
    static void disc(RenderCtx c, int axis, int s, float cx, float cy, float cz, float r, int n) {
        float[][] p = new float[n][];
        for (int i = 0; i < n; i++) { double a = 2 * Math.PI * (i + .5) / n; p[i] = q(axis, cx, cy, cz, 0, (float) Math.cos(a) * r, (float) Math.sin(a) * r); }
        for (int i = 1; i + 1 < n; i += 2) c.face4(p[0], p[i], p[i + 1], p[Math.min(n - 1, i + 2)], q(axis, 0, 0, 0, s, 0, 0));
    }
    /** Rod with a closed end on side s: a cap, a knob, a stepped flange. */
    static void cup(RenderCtx c, int axis, int s, float cx, float cy, float cz, float r, float len, int n) {
        rod(c, axis, cx, cy, cz, r, len, n); float[] p = q(axis, cx, cy, cz, s * len / 2, 0, 0); disc(c, axis, s, p[0], p[1], p[2], r, n);
    }
    /** A dark opening lying on a round tube along z: a = where on the ring, w = half width. */
    static void slit(RenderCtx c, float cx, float cy, float r, double a, float w, float z0, float z1) {
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a), k = r + .05f;
        float[][] p = {{cx + ca * k - sa * w, cy + sa * k + ca * w}, {cx + ca * k + sa * w, cy + sa * k - ca * w}};
        c.face4(new float[] {p[0][0], p[0][1], z0}, new float[] {p[1][0], p[1][1], z0}, new float[] {p[1][0], p[1][1], z1}, new float[] {p[0][0], p[0][1], z1}, new float[] {ca, sa, 0});
    }

    /** A round hose, leg or rail through the points x, y, z, x, y, z ... */
    static void pipe(RenderCtx c, float r, int n, float... p) {
        int k = p.length / 3;
        float[][] d = new float[k][];
        for (int i = 0; i < k; i++) {
            int a = Math.max(0, i - 1), b = Math.min(k - 1, i + 1);
            float x = 0, y = 0, z = 0;
            for (int j = a; j < b; j++) {
                float ux = p[3 * j + 3] - p[3 * j], uy = p[3 * j + 4] - p[3 * j + 1], uz = p[3 * j + 5] - p[3 * j + 2], l = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
                x += ux / l; y += uy / l; z += uz / l;
            }
            float l = (float) Math.sqrt(x * x + y * y + z * z);
            d[i] = new float[] {x / l, y / l, z / l};
        }
        float best = 9; int up = 0;                                 // the axis furthest from every stretch, so the hose does not twist
        for (int a = 0; a < 3; a++) { float m = 0; for (float[] v : d) m = Math.max(m, Math.abs(v[a])); if (m < best) { best = m; up = a; } }
        float[][][] g = new float[k][n][], o = new float[k][n][];
        for (int i = 0; i < k; i++) {
            float[] u = {up == 0 ? 1 : 0, up == 1 ? 1 : 0, up == 2 ? 1 : 0}, s = cross(d[i], u), w = cross(s, d[i]);
            for (int j = 0; j < n; j++) {
                double a = 2 * Math.PI * (j + .5) / n;
                float co = (float) Math.cos(a), si = (float) Math.sin(a);
                o[i][j] = new float[] {s[0] * co + w[0] * si, s[1] * co + w[1] * si, s[2] * co + w[2] * si};
                g[i][j] = new float[] {p[3 * i] + o[i][j][0] * r, p[3 * i + 1] + o[i][j][1] * r, p[3 * i + 2] + o[i][j][2] * r};
            }
        }
        for (int i = 0; i + 1 < k; i++) for (int j = 0; j < n; j++) {
            int m = (j + 1) % n;
            c.face4(g[i][j], g[i][m], g[i + 1][m], g[i + 1][j], new float[] {o[i][j][0] + o[i][m][0], o[i][j][1] + o[i][m][1], o[i][j][2] + o[i][m][2]});
        }
        for (int e = 0; e < 2; e++) {
            int i = e == 0 ? 0 : k - 1; float s = e == 0 ? -1 : 1;
            for (int j = 1; j + 1 < n; j += 2) c.face4(g[i][0], g[i][j], g[i][j + 1], g[i][Math.min(n - 1, j + 2)], new float[] {d[i][0] * s, d[i][1] * s, d[i][2] * s});
        }
    }
    private static float[] cross(float[] a, float[] b) {
        float x = a[1] * b[2] - a[2] * b[1], y = a[2] * b[0] - a[0] * b[2], z = a[0] * b[1] - a[1] * b[0], l = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[] {x / l, y / l, z / l};
    }

    // ------------------------------------------------------------------ small parts
    /** A block standing out of a face: axis 0 (u = z, v = y), 1 (u = x, v = z), 2 (u = x, v = y); s = which way the face looks, at = where the face is. */
    static void lay(RenderCtx c, int axis, int s, float at, float u0, float v0, float u1, float v1, float h) {
        float a = at - s * .15f, b = at + s * h;
        int skip = axis == 0 ? (s > 0 ? 16 : 32) : axis == 1 ? (s > 0 ? 1 : 2) : (s > 0 ? 4 : 8);
        int one = axis == 0 ? (s > 0 ? 32 : 16) : axis == 1 ? (s > 0 ? 2 : 1) : (s > 0 ? 8 : 4);
        if (h <= .16f) skip = 63 - one;                                // too thin to show an edge
        if (axis == 0) c.box(a, v0, u0, b, v1, u1, 63 - skip); else if (axis == 1) c.box(u0, a, v0, u1, b, v1, 63 - skip); else c.box(u0, v0, a, u1, v1, b, 63 - skip);
    }
    private static void stud(RenderCtx c, int axis, int s, float at, float u, float v, float w) { lay(c, axis, s, at - s * .05f, u, v, u + w, v + w, .05f); }
    /** A cover plate with a dark joint round it and a screw in every corner. */
    static void panel(RenderCtx c, int axis, int s, float at, float u0, float v0, float u1, float v1, int rgb, boolean screws) {
        col(c, SEAM); lay(c, axis, s, at, u0 - .22f, v0 - .22f, u1 + .22f, v1 + .22f, .13f);
        col(c, rgb); lay(c, axis, s, at, u0, v0, u1, v1, .32f);
        if (!screws) return;
        col(c, BOLT);
        for (int i = 0; i < 4; i++) { float u = i % 2 == 0 ? u0 + .3f : u1 - .6f, v = i < 2 ? v0 + .3f : v1 - .6f; stud(c, axis, s, at + s * .4f, u, v, .3f); }
    }
    /** Dark slots, one above the other. */
    static void slots(RenderCtx c, int axis, int s, float at, float u0, float v0, float u1, float v1, int n) {
        col(c, BLACK); float d = (v1 - v0) / n;
        for (int i = 0; i < n; i++) lay(c, axis, s, at, u0, v0 + i * d, u1, v0 + (i + .5f) * d, .12f);
    }
    /** A door: panel, hinges on the low-u side, a bar handle on the other. */
    static void door(RenderCtx c, int axis, int s, float at, float u0, float v0, float u1, float v1, int rgb) {
        panel(c, axis, s, at, u0, v0, u1, v1, rgb, false);
        col(c, STEEL);
        for (int i = 0; i < 2; i++) { float v = v0 + (v1 - v0) * (i == 0 ? .18f : .74f); lay(c, axis, s, at, u0 - .45f, v, u0 + .3f, v + .8f, .6f); }
        float m = (v0 + v1) / 2;
        col(c, BLACK); lay(c, axis, s, at, u1 - 1.1f, m - .7f, u1 - .4f, m + .7f, .42f);
        col(c, BOLT); lay(c, axis, s, at, u1 - .9f, m - .15f, u1 - .1f, m + .2f, .75f);
    }
    /** Bolts in a ring round an axis. */
    static void bolts(RenderCtx c, int axis, float cx, float cy, float cz, float r, int n, float size, float h) {
        col(c, BOLT);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * (i + .5) / n; float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
            float[] p = q(axis, cx, cy, cz, 0, x, y);
            float w = size * 1.15f, t = h * .5f; int e = axis == 0 && cx < 0 ? -1 : 1;                // a small raised point: four faces
            float[] top = q(axis, p[0], p[1], p[2], e * t, 0, 0);
            float[][] k = {q(axis, p[0], p[1], p[2], -e * .1f, -w, -w), q(axis, p[0], p[1], p[2], -e * .1f, w, -w), q(axis, p[0], p[1], p[2], -e * .1f, w, w), q(axis, p[0], p[1], p[2], -e * .1f, -w, w)};
            float[][] o = {q(axis, 0, 0, 0, e, 0, -1), q(axis, 0, 0, 0, e, 1, 0), q(axis, 0, 0, 0, e, 0, 1), q(axis, 0, 0, 0, e, -1, 0)};
            for (int j = 0; j < 4; j++) c.face4(k[j], k[(j + 1) % 4], top, top, o[j]);
        }
    }
    /** A grab handle standing out from a face along axis 1 (up) or 0 / 2 (sideways), between two points in one line. */
    static void grab(RenderCtx c, float x0, float y0, float z0, float x1, float y1, float z1, float ox, float oy, float oz, float r) {
        pipe(c, r, 6, x0, y0, z0, x0 + ox, y0 + oy, z0 + oz, x1 + ox, y1 + oy, z1 + oz, x1, y1, z1);
    }
    /** A lens looking ahead: hood, black inside, blue coated glass with a bright spot. z = front of the housing. */
    static void lens(RenderCtx c, float x, float y, float z, float r, int tone, boolean far) {
        int n = far || r < .8f ? 8 : 12;
        if (far || r < .8f) { col(c, 0x0C0D10); disc(c, 2, 1, x, y, z + .06f, r * 1.2f, n); eye(c, x, y, z + .16f, r, tone, n); return; }
        col(c, 0x1A1B1E); hollow(c, 2, x, y, z + r * .25f, r * 1.22f, r * .98f, r * .7f, n);
        eye(c, x, y, z + .12f, r, tone, n);
    }
    /** Coated glass: dark rim, coloured middle, a bright streak of sky. */
    private static void eye(RenderCtx c, float x, float y, float z, float r, int tone, int n) {
        col(c, tone >> 1 & 0x7F7F7F); disc(c, 2, 1, x, y, z, r, n);
        col(c, tone & 0xFFFFFF); disc(c, 2, 1, x, y - r * .08f, z + .06f, r * .68f, n);
        col(c, 0xDDEBF4).face4(new float[] {x - r * .62f, y + r * .12f, z + .12f}, new float[] {x - r * .36f, y + r * .12f, z + .12f}, new float[] {x - r * .05f, y + r * .62f, z + .12f}, new float[] {x - r * .32f, y + r * .62f, z + .12f}, new float[] {0, 0, 1});
    }
    static final int BLUE = 0xFF4478B0, AMBER = 0xFFB4622A, TEAL = 0xFF3F8C80;

    /** Camera group in a cut metal housing with a sun roof: day camera, heat camera, range finder. s = size, x y z = middle. */
    static void sensor(RenderCtx c, float x, float y, float z, float s, int rgb, boolean far) {
        col(c, rgb); cut(c, 2, x - 2f * s, y - 1.5f * s, z - 2.6f * s, x + 2f * s, y + 1.5f * s, z + 1.9f * s, far ? .3f * s : .45f * s);
        col(c, BLACK).box(x - 1.65f * s, y - 1.15f * s, z + 1.9f * s, x + 1.65f * s, y + 1.15f * s, z + 2.02f * s, 63 - 4);
        lens(c, x - .7f * s, y + .1f * s, z + 2.05f * s, .78f * s, BLUE, far);
        lens(c, x + .85f * s, y + .42f * s, z + 2.05f * s, .5f * s, AMBER, far);
        if (far) return;
        lens(c, x + .85f * s, y - .7f * s, z + 2.05f * s, .3f * s, TEAL, false);
        col(c, rgb).box(x - 2.05f * s, y + 1.5f * s, z - 1.6f * s, x + 2.05f * s, y + 1.72f * s, z + 3f * s);
        for (int e = -1; e <= 1; e += 2) col(c, rgb).box(x + e * 2.05f * s, y + .7f * s, z + .9f * s, x + e * 1.87f * s, y + 1.6f * s, z + 2.8f * s);
        for (int e = -1; e <= 1; e += 2) panel(c, 0, e, x + e * 2f * s, z - 2f * s, y - .8f * s, z + .4f * s, y + .8f * s, rgb, false);
        col(c, STEEL); for (int i = -1; i <= 1; i += 2) cup(c, 2, -1, x + i * .8f * s, y - .4f * s, z - 2.8f * s, .4f * s, .5f * s, 6);
    }
    /** Point on the curve a, b, c. */
    private static float bez(float a, float b, float e, float t) { return a * (1 - t) * (1 - t) + 2 * b * t * (1 - t) + e * t * t; }
    /** Linked rounds along a curve in the x-y plane, each round lying along z and pointing ahead. */
    static void belt(RenderCtx c, float x0, float y0, float mx, float my, float x1, float y1, float z, float len, float r, boolean far) {
        if (far) { col(c, BRASS); bar(c, x0, y0, z, bez(x0, mx, x1, .5f), bez(y0, my, y1, .5f), z, len / 2.6f); bar(c, bez(x0, mx, x1, .5f), bez(y0, my, y1, .5f), z, x1, y1, z, len / 2.6f); return; }
        float l = 0, px = x0, py = y0;
        for (int i = 1; i <= 8; i++) { float x = bez(x0, mx, x1, i / 8f), y = bez(y0, my, y1, i / 8f); l += (float) Math.hypot(x - px, y - py); px = x; py = y; }
        int n = Math.max(3, Math.round(l / (r * 2.3f)));
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n, x = bez(x0, mx, x1, t), y = bez(y0, my, y1, t);
            col(c, BRASS); c.box(x - r * .85f, y - r * .85f, z - len * .5f, x + r * .85f, y + r * .85f, z + len * .14f, 63 - 8);
            col(c, COPPER); rod(c, 2, x, y, z + len * .31f, r * .85f, r * .1f, len * .36f, 4);
            if (i < n) { float u = (i + 1f) / n; c.noTint(); col(c, BLACK).face4(new float[] {x, y + r * .9f, z - len * .3f}, new float[] {x, y + r * .9f, z}, new float[] {bez(x0, mx, x1, u), bez(y0, my, y1, u) + r * .9f, z}, new float[] {bez(x0, mx, x1, u), bez(y0, my, y1, u) + r * .9f, z - len * .3f}, new float[] {0, 1, 0}); }
        }
    }
    /** Bendable ammunition chute: flat steel links with dark gaps, along a curve through three points. w = half width along the round, h = half thickness. */
    static void chute(RenderCtx c, float[] a, float[] b, float[] e, float w, int n, boolean far) {
        int k = far ? 3 : n;
        for (int i = 0; i < k; i++) {
            float t = i / (float) k, u = (i + 1f) / k, f = far ? 1 : .72f;
            float[] p = new float[3], q = new float[3], s = new float[3];
            for (int j = 0; j < 3; j++) { p[j] = bez(a[j], b[j], e[j], t); q[j] = bez(a[j], b[j], e[j], u); s[j] = p[j] + (q[j] - p[j]) * f; }
            if (!far) { if (i == 0) { col(c, BLACK); for (int j = 0; j < 3; j++) { float t0 = j / 3f, t1 = (j + 1) / 3f; bar(c, bez(a[0], b[0], e[0], t0), bez(a[1], b[1], e[1], t0), bez(a[2], b[2], e[2], t0), bez(a[0], b[0], e[0], t1), bez(a[1], b[1], e[1], t1), bez(a[2], b[2], e[2], t1), w * .74f); } } }
            float o = far ? 0 : .08f; col(c, 0x6A6F76); bar(c, p[0] + (q[0] - p[0]) * o, p[1] + (q[1] - p[1]) * o, p[2] + (q[2] - p[2]) * o, s[0], s[1], s[2], w);
        }
    }
    /** Steel ammunition box: pressed ribs, hinged lid, latch, carrying handle, yellow marking. */
    static void can(RenderCtx c, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, boolean far) {
        int out = x0 + x1 < 0 ? -1 : 1; float xo = out < 0 ? Math.min(x0, x1) : Math.max(x0, x1), mz = (z0 + z1) / 2, mx = (x0 + x1) / 2, w = Math.abs(x1 - x0) / 2;
        col(c, rgb); cut(c, 1, mx - w, y0, z0, mx + w, y1 - .9f, z1, .35f);
        col(c, SEAM).box(mx - w + .15f, y1 - .9f, z0 + .15f, mx + w - .15f, y1 - .7f, z1 - .15f);
        col(c, rgb); soft(c, mx - w - .15f, y1 - .7f, z0 - .15f, mx + w + .15f, y1, z1 + .15f, .35f);
        if (far) return;
        col(c, 0xC9A227); lay(c, 0, out, xo, z0 + .7f, y0 + .9f, z1 - .7f, y0 + 1.25f, .1f);
        float h = y1 - y0;
        col(c, rgb); lay(c, 0, out, xo, z0 + .8f, y0 + h * .62f, z1 - .8f, y0 + h * .7f, .22f);
        for (int e = -1; e <= 1; e += 2) { float f = e < 0 ? z0 : z1; col(c, STEEL); lay(c, 2, e, f, mx - .45f, y1 - 2f, mx + .45f, y1 - .1f, .3f); col(c, BOLT); lay(c, 2, e, f, mx - .6f, y1 - 1.2f, mx + .6f, y1 - .9f, .45f); }
        col(c, BLACK); grab(c, mx, y1 - .1f, mz - 1.2f, mx, y1 - .1f, mz + 1.2f, 0, .7f, 0, .17f);
    }
    /** Picatinny rail on top of something: base strip and teeth. */
    static void rail(RenderCtx c, float x, float y, float z0, float z1, float w, boolean far) {
        col(c, 0x33363B).box(x - w * .7f, y - .05f, z0, x + w * .7f, y + .25f, z1);
        if (far) return;
        int n = Math.round((z1 - z0) / 1.05f);
        for (int i = 0; i < n; i++) { float z = z0 + (z1 - z0) * i / n; c.box(x - w, y + .2f, z, x + w, y + .55f, z + (z1 - z0) / n * .55f, 63 - 1); }
    }
    /** Slotted flash hider with an open mouth; tip = its front. */
    static void hider(RenderCtx c, float y, float tip, float r, float len, boolean far) {
        col(c, 0x3A3D42);
        if (far) { tube(c, 2, 0, y, tip - len / 2, r * .85f, r, len, 8); bore(c, y, tip, r * .6f); return; }
        rod(c, 2, 0, y, tip - len * .8f, r * .8f, r, len * .4f, 12);
        hollow(c, 2, 0, y, tip - len * .3f, r, r * .62f, len * .6f, 12);
        col(c, 0x101113); disc(c, 2, 1, 0, y, tip - len * .5f, r * .64f, 12);
        for (int i = 0; i < 6; i++) slit(c, 0, y, r, Math.PI * i / 3, r * .2f, tip - len * .52f, tip - len * .12f);
    }
    /** Gun barrel with an open, black mouth. */
    static void mouth(RenderCtx c, float x, float y, float z, float ro, float ri, float len, int rgb, int n) {
        col(c, rgb); hollow(c, 2, x, y, z - len / 2, ro, ri, len, n);
        col(c, 0x0E0F11); disc(c, 2, 1, x, y, z - len + .2f, ri * 1.02f, n);
    }
    /** Bearing cover on a yoke arm: stepped discs and a ring of screws. x = outer face, looks to x's side. */
    static void hub(RenderCtx c, float x, float y, float z, float r, int rgb, boolean far) {
        int s = x < 0 ? -1 : 1, n = far ? 8 : r > 2 ? 18 : 10;
        col(c, SEAM); disc(c, 0, s, x + s * .1f, y, z, r * 1.1f, n);
        col(c, rgb); cup(c, 0, s, x + s * .25f, y, z, r, .5f, n);
        if (far) return;
        col(c, STEEL); cup(c, 0, s, x + s * .6f, y, z, r * .55f, .4f, r > 2 ? 12 : 8);
        col(c, BOLT); cup(c, 0, s, x + s * .9f, y, z, r * .26f, .3f, 6);
        bolts(c, 0, x + s * .5f, y, z, r * .78f, r > 2 ? 10 : 6, r * .09f, .26f);
    }
    /** A levelling foot: pad, ball, screw. */
    static void jack(RenderCtx c, float x, float z, float r, float top, boolean far) {
        col(c, 0x4A4D52); cup(c, 1, 1, x, .3f, z, r, .6f, far ? 8 : 12);
        rod(c, 1, x, .85f, z, r * .7f, r * .35f, .7f, far ? 6 : 10);
        col(c, BOLT); rod(c, 1, x, (top + 1f) / 2, z, r * .22f, top - 1f, far ? 4 : 6);
    }

    // ------------------------------------------------------------------ flat plates on slanted faces
    static float[] on(float[][] q, float u, float w) {
        float[] r = new float[3];
        for (int i = 0; i < 3; i++) r[i] = (q[0][i] * (1 - u) + q[1][i] * u) * (1 - w) + (q[3][i] * (1 - u) + q[2][i] * u) * w;
        return r;
    }
}
