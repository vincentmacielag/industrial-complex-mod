/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.render;

/**
 * Exhaust flames as plain coloured quads. Coordinates are BLOCKS in the body's own frame (origin = engine exit plane,
 * flame goes to -y). No Minecraft calls, so the pictures script can draw it too.
 */
public final class Plume {
    private Plume() {}

    /** xyz = 4 corners (12 floats); argb = one colour per corner; add = additive glow. */
    public interface Quads { void quad(float[] xyz, int[] argb, boolean add); }

    private static final int SIDES = 12;

    /**
     * engines in pixels as from VehicleModel.engines; lit = bit mask. thin: 0 at sea level to 1 in vacuum (the flame
     * gets wide and faint). power: 0 to 1 while the engine comes up. room: blocks of free air below the engines, the
     * flame is cut there and spreads flat over the ground.
     */
    public static void draw(Quads q, float[][] engines, long lit, float thin, float power, float time, float room) {
        if (lit == 0 || power <= 0.01f) return;
        thin = clamp(thin);
        int count = 0;
        float sx = 0, sz = 0;
        for (int i = 0; i < engines.length; i++) if ((lit >> i & 1) != 0) { count++; sx += engines[i][0]; sz += engines[i][1]; }
        if (count == 0) return;
        sx /= count * 16f; sz /= count * 16f;
        float alpha = 1f - 0.72f * thin;
        float biggest = 0;
        for (int i = 0; i < engines.length; i++) {
            if ((lit >> i & 1) == 0) continue;
            float x = engines[i][0] / 16f, z = engines[i][1] / 16f, e = engines[i][2] / 16f;
            biggest = Math.max(biggest, e);
            float fl = 1 + 0.09f * (float) Math.sin(time * 47 + i * 2.1) + 0.06f * (float) Math.sin(time * 83 + i);
            float len = (e * 19 + 1.0f) * (0.35f + 0.65f * power) * fl * (1 + 0.75f * thin);
            float cut = Math.max(0.05f, Math.min(len, room));
            float k = cut / len;
            float endR = e * (0.28f + 7.5f * thin);
            // blazing white-hot inner plasma core (additive + solid core)
            cone(q, x, z, e * 0.56f, lerp(e * 0.56f, e * 0.10f + endR * 0.18f, k * 0.45f), cut * 0.38f, argb(255 * alpha, 0xFFFFFF), argb(190 * alpha, 0xFFF2C0), true, time + i);
            cone(q, x, z, e * 0.78f, lerp(e * 0.78f, e * 0.16f + endR * 0.30f, k * 0.55f), cut * 0.50f, argb(255 * alpha, 0xFFF8DF), argb(155 * alpha, 0xFFE080), false, time + i * 1.3f);
            // golden-orange supersonic shear envelope & expanding translucent exhaust tail
            cone(q, x, z, e * 0.98f, lerp(e * 0.98f, endR * 0.74f, k * 0.82f), cut * 0.78f, argb(230 * alpha, 0xFFB838), argb(75 * alpha, 0xFF7610), false, time + i * 2.1f);
            cone(q, x, z, e * 1.14f, lerp(e * 1.14f, endR + e * 0.32f, k), cut, argb(175 * alpha, 0xFF6E0E), argb(0, 0xD83808), false, time + i * 2.9f);
            // glowing golden-orange Mach shock diamonds in dense sea-level / lower-atmosphere air
            if (thin < 0.58f) {
                float diaFade = (1f - thin / 0.58f) * power;
                float step = e * 2.35f * (0.88f + 0.12f * fl);
                for (int d = 1; d <= 5; d++) {
                    float yc = -step * d;
                    float hh = e * (0.85f + 0.08f * d);
                    if (-yc + hh * 0.5f > cut) break;
                    float wr = e * (0.72f - 0.06f * d) * (1 + 0.08f * (float) Math.sin(time * 61 + d * 1.7 + i));
                    float aCore = (185 - 26 * d) * diaFade;
                    float aHalo = (115 - 16 * d) * diaFade;
                    diamond(q, x, z, yc, hh, wr * 0.62f, argb(aCore, 0xFFFCE4), argb(0, 0xFFCC60));
                    diamond(q, x, z, yc, hh * 1.35f, wr * 1.05f, argb(aHalo, 0xFFAA30), argb(0, 0xE85010));
                }
            }
        }
        // one soft radiant glow around the whole cluster
        float spread = 0;
        for (int i = 0; i < engines.length; i++)
            if ((lit >> i & 1) != 0) spread = Math.max(spread, (float) Math.hypot(engines[i][0] / 16f - sx, engines[i][1] / 16f - sz));
        float g = spread + biggest;
        float len = (biggest * 26 + 1.8f + spread * 6.5f) * (0.4f + 0.6f * power) * (1 + thin);
        float cut = Math.max(0.05f, Math.min(len, room));
        cone(q, sx, sz, g * 1.28f, g * (1.85f + 6 * thin), cut, argb((75 - 40 * thin) * power, 0xFF9024), argb(0, 0xE04408), false, time);
        cone(q, sx, sz, g * 0.95f, g * (1.25f + 2.5f * thin), Math.min(cut, len * 0.42f), argb((110 - 65 * thin) * power, 0xFFD070), argb(0, 0xFF7018), true, time * 1.3f);
        // where the flame hits the flame deflector / ground, it spreads out into a scorching radial fire sheet
        if (room < len * 0.85f) {
            float hit = 1 - room / len;
            float pulse = 0.88f + 0.12f * (float) Math.sin(time * 37);
            float rad = g * (2.8f + 7.8f * hit) * pulse;
            float y = -Math.max(0.02f, room) + 0.12f;
            ring(q, sx, y, sz, 0.1f, rad * 0.36f, argb(250 * hit * power, 0xFFF8D8), argb(225 * hit * power, 0xFFD058), true);
            ring(q, sx, y + 0.03f, sz, g * 0.7f, rad * 0.62f, argb(235 * hit * power, 0xFFD060), argb(195 * hit * power, 0xFF8416), false);
            ring(q, sx, y + 0.06f, sz, rad * 0.55f, rad * 1.08f, argb(195 * hit * power, 0xFF8416), argb(0, 0xC83406), false);
            ring(q, sx, y + 0.12f, sz, 0.1f, rad * 1.45f, argb(85 * hit * power, 0xFFB854), argb(0, 0xFF6810), true);
        }
    }

    /**
     * The flame where there is no air: a wide, faint, see-through bell. Many thin shells, each fading to nothing along
     * its length, so no edge shows. amount 0..1 fades it in as the air thins.
     */
    public static void vacuum(Quads q, float[][] engines, long lit, float amount, float power, float time) {
        if (amount <= 0.01f) return;
        for (int i = 0; i < engines.length; i++) {
            if ((lit >> i & 1) == 0) continue;
            float x = engines[i][0] / 16f, z = engines[i][1] / 16f, e = engines[i][2] / 16f;
            float len = (e * 20 + 4) * (0.35f + 0.65f * power) * (1 + 0.03f * (float) Math.sin(time * 41)), far = e + len * 0.5f;
            for (int s = 1; s <= 12; s++) {
                float k = s / 12f;
                shell(q, x, z, e * 0.8f * k, far * k, 0, -len * (1.05f - 0.35f * k), 14 * amount * power, 0xF0ECFF, 0x5868C8, time, 0);
            }
            // the hot gas just below the nozzle
            for (float k : new float[] {1, 0.7f, 0.45f})
                shell(q, x, z, e * 0.75f * k, e * 1.5f * k, 0, -len * 0.22f, 70 * amount * power, 0xFFF0DC, 0xD890A0, time, 0);
        }
    }

    /** A booster firing into its own wind: the fire wraps the engine end and runs a little way back up the hull. */
    public static void sheath(Quads q, float amount, float time) {
        if (amount <= 0.01f) return;
        for (float k : new float[] {1, 0.88f, 0.76f, 0.64f, 0.52f}) {
            shell(q, 0, 0, 0.3f * k, 2.2f * k, -2.6f, -0.6f, 0, 0xFFF4D8, 0xFFB050, time, 60 * amount);
            shell(q, 0, 0, 2.2f * k, 2.5f * k, -0.6f, 14 * (1.15f - 0.4f * k), 60 * amount, 0xFFB050, 0xD84020, time + k * 5, 0);
        }
    }

    /** One additive shell from radius r0 at y0 to r1 at y1. Alpha runs from a to nothing, or from nothing to a1 (a = 0). */
    private static void shell(Quads q, float x, float z, float r0, float r1, float y0, float y1, float a, int near, int away, float time, float a1) {
        int segs = 8, sides = 24;
        for (int s = 0; s < segs; s++) {
            float u = s / (float) segs, v = (s + 1) / (float) segs;
            int cu = argb(a > 0 ? a * (float) Math.pow(1 - u, 1.4) : a1 * u, VehicleModel.mix(near, away, u));
            int cv = argb(a > 0 ? a * (float) Math.pow(1 - v, 1.4) : a1 * v, VehicleModel.mix(near, away, v));
            float pu = a > 0 ? (float) Math.pow(u, 0.7) : (float) Math.sqrt(u), pv = a > 0 ? (float) Math.pow(v, 0.7) : (float) Math.sqrt(v);
            for (int i = 0; i < sides; i++) {
                double t0 = 2 * Math.PI * i / sides, t1 = 2 * Math.PI * (i + 1) / sides;
                float l0 = a > 0 ? 1 + 0.06f * u * (float) Math.sin(t0 * 5 + time * 23 - u * 14) : 1;
                float l1 = a > 0 ? 1 + 0.06f * u * (float) Math.sin(t1 * 5 + time * 23 - u * 14) : 1;
                float m0 = a > 0 ? 1 + 0.06f * v * (float) Math.sin(t0 * 5 + time * 23 - v * 14) : 1;
                float m1 = a > 0 ? 1 + 0.06f * v * (float) Math.sin(t1 * 5 + time * 23 - v * 14) : 1;
                float ru = lerp(r0, r1, pu), rv = lerp(r0, r1, pv), yu = lerp(y0, y1, u), yv = lerp(y0, y1, v);
                float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
                q.quad(new float[] {x + c0 * ru * l0, yu, z + s0 * ru * l0, x + c1 * ru * l1, yu, z + s1 * ru * l1,
                        x + c1 * rv * m1, yv, z + s1 * rv * m1, x + c0 * rv * m0, yv, z + s0 * rv * m0}, new int[] {cu, cu, cv, cv}, true);
            }
        }
    }

    /** One glowing Mach shock diamond: two back-to-back additive cones meeting at yc. */
    private static void diamond(Quads q, float x, float z, float yc, float hh, float rad, int midCol, int tipCol) {
        int n = 10;
        for (int i = 0; i < n; i++) {
            double t0 = 2 * Math.PI * i / n, t1 = 2 * Math.PI * (i + 1) / n;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            float rTip = rad * 0.16f;
            q.quad(new float[] {x + c0 * rTip, yc + hh, z + s0 * rTip, x + c1 * rTip, yc + hh, z + s1 * rTip,
                    x + c1 * rad, yc, z + s1 * rad, x + c0 * rad, yc, z + s0 * rad}, new int[] {tipCol, tipCol, midCol, midCol}, true);
            q.quad(new float[] {x + c0 * rad, yc, z + s0 * rad, x + c1 * rad, yc, z + s1 * rad,
                    x + c1 * rTip, yc - hh, z + s1 * rTip, x + c0 * rTip, yc - hh, z + s0 * rTip}, new int[] {midCol, midCol, tipCol, tipCol}, true);
        }
    }

    private static void cone(Quads q, float x, float z, float r0, float r1, float len, int top, int end, boolean add, float time) {
        int segs = 6;
        for (int s = 0; s < segs; s++) {
            float a = s / (float) segs, b = (s + 1) / (float) segs;
            // a soft bulge widest below the nozzle + lively supersonic flame-lick oscillation
            float la = 1 + 0.08f * a * (float) Math.sin(time * 34 - a * 15);
            float lb = 1 + 0.08f * b * (float) Math.sin(time * 34 - b * 15);
            float ra = lerp(r0, r1, a) * (1 + 0.32f * (float) Math.sin(Math.PI * a)) * la;
            float rb = lerp(r0, r1, b) * (1 + 0.32f * (float) Math.sin(Math.PI * b)) * lb;
            if (s == segs - 1) rb *= 0.30f;
            int ca = blend(top, end, a), cb = blend(top, end, b);
            float ya = -len * a, yb = -len * b;
            for (int i = 0; i < SIDES; i++) {
                double t0 = 2 * Math.PI * i / SIDES, t1 = 2 * Math.PI * (i + 1) / SIDES;
                float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
                q.quad(new float[] {x + c0 * ra, ya, z + s0 * ra, x + c1 * ra, ya, z + s1 * ra, x + c1 * rb, yb, z + s1 * rb, x + c0 * rb, yb, z + s0 * rb},
                        new int[] {ca, ca, cb, cb}, add);
            }
        }
    }

    private static void ring(Quads q, float x, float y, float z, float r0, float r1, int in, int out, boolean add) {
        int n = 18;
        for (int i = 0; i < n; i++) {
            double t0 = 2 * Math.PI * i / n, t1 = 2 * Math.PI * (i + 1) / n;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            q.quad(new float[] {x + c0 * r0, y, z + s0 * r0, x + c1 * r0, y, z + s1 * r0, x + c1 * r1, y, z + s1 * r1, x + c0 * r1, y, z + s0 * r1},
                    new int[] {in, in, out, out}, add);
        }
    }

    static int argb(float a, int rgb) { return (int) Math.max(0, Math.min(255, a)) << 24 | rgb; }
    private static int blend(int a, int b, float k) {
        return (int) lerp(a >>> 24, b >>> 24, k) << 24 | VehicleModel.mix(a & 0xFFFFFF, b & 0xFFFFFF, k);
    }
    private static float lerp(float a, float b, float k) { return a + (b - a) * clamp(k); }
    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
}
