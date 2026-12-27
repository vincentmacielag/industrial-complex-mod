/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.render.big;

import net.indcomplex.client.space.render.Plume;

/**
 * Methane flames: a white-hot core with an orange glow at every engine and one wide flaring plume round the cluster, blue
 * violet further out, with soft shock bands low down, growing longer and wider as the air thins. Blocks in the body's
 * frame, flame to -y. No Minecraft calls.
 */
public final class BigPlume {
    private BigPlume() {}
    private static final int SIDES = 18, SEGS = 10;

    /** engines in pixels as from BigModel.engines. thin 0 sea level to 1 vacuum; power 0..1; room = free air below, blocks. */
    public static void draw(Plume.Quads q, float[][] engines, long lit, float thin, float power, float time, float room) {
        if (lit == 0 || power <= 0.01f) return;
        thin = clamp(thin);
        float sx = 0, sz = 0;
        int n = 0;
        for (int i = 0; i < engines.length; i++) if ((lit >> i & 1) != 0) { n++; sx += engines[i][0]; sz += engines[i][1]; }
        if (n == 0) return;
        sx /= n * 16f; sz /= n * 16f;
        float fade = (1 - 0.55f * thin) * clamp(power * 1.4f), spread = 0;
        for (int i = 0; i < engines.length; i++) {
            if ((lit >> i & 1) == 0) continue;
            float x = engines[i][0] / 16f, z = engines[i][1] / 16f, e = engines[i][2] / 16f;
            spread = Math.max(spread, (float) Math.hypot(x - sx, z - sz) + e);
            float fl = 1 + 0.1f * (float) Math.sin(time * 47 + i * 2.1);
            float len = (e * 13 + 0.8f) * (0.35f + 0.65f * power) * fl * (1 + thin), cut = Math.max(0.05f, Math.min(len, room));
            // the jet of each engine: white hot, then yellow, then orange
            tube(q, x, z, e * 0.78f, e * 0.2f, 0, -cut * 0.5f, argb(255 * fade, 0xFFFFFF), argb(90 * fade, 0xFFF0C0), 8, false);
            tube(q, x, z, e * 1.0f, e * 0.45f, 0, -cut * 0.9f, argb(215 * fade, 0xFFD080), argb(0, 0xFF7830), 8, false);
        }
        float len = (spread * 17 + 4) * (0.35f + 0.65f * power) * (1 + 1.1f * thin) * (1 + 0.04f * (float) Math.sin(time * 29));
        float cut = Math.max(0.05f, Math.min(len, room)), k = cut / len;
        // how wide the far part gets: about 1.6 hull widths in thick air, a broad fan in vacuum
        float wide = spread * (2.3f + 3.5f * thin);
        // the body of the plume, built as soft shells, brightest in the middle so the edge has no line
        float[][] shell = {{1.2f, 60}, {0.98f, 90}, {0.74f, 110}, {0.5f, 130}};
        for (int i = 0; i < shell.length; i++)
            flame(q, sx, sz, spread * Math.min(1.02f, 0.35f + 0.67f * shell[i][0]), wide * shell[i][0], len, k, time + i * 1.7f, shell[i][1] * fade,
                    i >= 2 ? 0xFFD8A0 : 0xFFA458, i >= 2 ? 0xFF9C70 : 0xE8807C, 0x8068C0);
        // the glow at the nozzles
        tube(q, sx, sz, spread * 1.12f, spread * 0.95f, 0.5f, -Math.min(cut, spread * 1.2f), argb(150 * fade, 0xFF9030), argb(0, 0xFF6020), SIDES, true);
        tube(q, sx, sz, spread * 0.92f, spread * 0.5f, 0.2f, -Math.min(cut, len * 0.34f), argb(235 * fade, 0xFFFAEC), argb(0, 0xFFD890), SIDES, false);
        tube(q, sx, sz, spread * 0.7f, spread * 0.3f, 0, -Math.min(cut, len * 0.2f), argb(170 * fade, 0xFFF4DC), argb(0, 0xFFC060), SIDES, true);
        // crisp glowing Mach shock diamonds in thick air: white-violet inner shock nodes + golden-orange outer shock rings
        if (thin < 0.55f) for (int d = 1; d <= 5; d++) {
            float y = -spread * 1.75f * d, h = spread * 0.85f;
            if (-y + h > cut) break;
            float w = spread * (0.76f + 0.08f * d) * (1 + 0.06f * (float) Math.sin(time * 53 + d * 1.9));
            float a = (95 - 14 * d) * (1 - thin / 0.55f) * power;
            for (float soft : new float[] {1, 0.68f, 0.38f}) {
                int coreCol = soft < 0.5f ? 0xFFFDF0 : 0xFFD898;
                tube(q, sx, sz, w * soft * 0.28f, w * soft, y + h, y, argb(0, 0xFFE8C8), argb(a, coreCol), SIDES, true);
                tube(q, sx, sz, w * soft, w * soft * 0.28f, y, y - h, argb(a, coreCol), argb(0, 0xFF9050), SIDES, true);
            }
        }
        // hitting the mount / flame deflector: a blazing white-gold splash + expanding fiery skirt
        if (room < len * 0.82f) {
            float hit = 1 - room / len, rad = spread * (2.1f + 5.8f * hit) * (0.9f + 0.1f * (float) Math.sin(time * 33)), y = -Math.max(0.02f, room) + 0.15f;
            disc(q, sx, y, sz, 0.1f, rad * 0.38f, argb(255 * hit * power, 0xFFFDF0), argb(220 * hit * power, 0xFFD878));
            disc(q, sx, y + 0.04f, sz, spread * 0.65f, rad * 0.62f, argb(240 * hit * power, 0xFFE8B0), argb(200 * hit * power, 0xFF8C28));
            disc(q, sx, y + 0.08f, sz, rad * 0.55f, rad * 1.1f, argb(200 * hit * power, 0xFF8C28), argb(0, 0xC03C0E));
        }
    }

    /** One shell of the flame: swells from the nozzle width to the far width, its edge licking, fading to nothing. */
    private static void flame(Plume.Quads q, float x, float z, float r0, float far, float len, float k, float time, float alpha, int hot, int mid, int cold) {
        float[] px = new float[SIDES + 1], pz = new float[SIDES + 1];
        for (int i = 0; i <= SIDES; i++) {
            double a = 2 * Math.PI * (i % SIDES) / SIDES;
            px[i] = (float) Math.cos(a); pz[i] = (float) Math.sin(a);
        }
        for (int s = 0; s < SEGS; s++) {
            float u = k * s / SEGS, v = k * (s + 1) / SEGS;
            int cu = tint(u, alpha, hot, mid, cold), cv = tint(v, alpha, hot, mid, cold);
            for (int i = 0; i < SIDES; i++) {
                float a = radius(r0, far, u, i, time), b = radius(r0, far, u, (i + 1) % SIDES, time);
                float c = radius(r0, far, v, (i + 1) % SIDES, time), d = radius(r0, far, v, i, time);
                q.quad(new float[] {x + px[i] * a, -len * u, z + pz[i] * a, x + px[i + 1] * b, -len * u, z + pz[i + 1] * b,
                        x + px[i + 1] * c, -len * v, z + pz[i + 1] * c, x + px[i] * d, -len * v, z + pz[i] * d}, new int[] {cu, cu, cv, cv}, false);
            }
        }
    }
    private static float radius(float r0, float far, float u, int side, float time) {
        float grow = (float) (1 - Math.pow(1 - u, 1.35));
        float lick = 1 + 0.11f * u * (float) Math.sin(side * 2.4 + time * 23 - u * 17) + 0.07f * u * (float) Math.sin(side * 1.1 - time * 37 + u * 29);
        return (r0 + (far - r0) * grow) * lick ;
    }
    private static int tint(float u, float alpha, int hot, int mid, int cold) {
        int rgb = u < 0.3f ? blend(hot, mid, u / 0.3f) : blend(mid, cold, clamp((u - 0.3f) / 0.5f));
        return argb(alpha * (float) Math.pow(1 - clamp(u), 0.8), rgb);
    }
    private static int blend(int a, int b, float k) {
        int r = (int) mix(a >> 16 & 255, b >> 16 & 255, k), g = (int) mix(a >> 8 & 255, b >> 8 & 255, k), bl = (int) mix(a & 255, b & 255, k);
        return r << 16 | g << 8 | bl;
    }

    private static void tube(Plume.Quads q, float x, float z, float r0, float r1, float y0, float y1, int top, int end, int sides, boolean add) {
        for (int i = 0; i < sides; i++) {
            double a = 2 * Math.PI * i / sides, b = 2 * Math.PI * (i + 1) / sides;
            float c0 = (float) Math.cos(a), s0 = (float) Math.sin(a), c1 = (float) Math.cos(b), s1 = (float) Math.sin(b);
            q.quad(new float[] {x + c0 * r0, y0, z + s0 * r0, x + c1 * r0, y0, z + s1 * r0, x + c1 * r1, y1, z + s1 * r1, x + c0 * r1, y1, z + s0 * r1},
                    new int[] {top, top, end, end}, add);
        }
    }

    private static void disc(Plume.Quads q, float x, float y, float z, float r0, float r1, int in, int out) {
        for (int i = 0; i < 20; i++) {
            double a = 2 * Math.PI * i / 20, b = 2 * Math.PI * (i + 1) / 20;
            float c0 = (float) Math.cos(a), s0 = (float) Math.sin(a), c1 = (float) Math.cos(b), s1 = (float) Math.sin(b);
            q.quad(new float[] {x + c0 * r0, y, z + s0 * r0, x + c1 * r0, y, z + s1 * r0, x + c1 * r1, y, z + s1 * r1, x + c0 * r1, y, z + s0 * r1},
                    new int[] {in, in, out, out}, false);
        }
    }

    private static int argb(float a, int rgb) { return (int) Math.max(0, Math.min(255, a)) << 24 | rgb; }
    private static float mix(float a, float b, float k) { return a + (b - a) * clamp(k); }
    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
}
