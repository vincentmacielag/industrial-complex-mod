/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.naval;

import net.indcomplex.client.model.RenderCtx;

/** Lofted hull helper: a hull is drawn as many thin cross-section slices whose width follows a profile curve. */
public final class ShipHull {
    private ShipHull() {}
    public interface F { float f(float z); }

    /**
     * One horizontal layer of the hull between z0 and z1.
     * @param half half-beam (px) at z, @param scale this layer's width scale, @param yA/yB layer bottom/top (px) at z
     * @param step slice length at z
     */
    public static void layer(RenderCtx r, float z0, float z1, F step, F half, float scale, F yA, F yB, boolean bottom) {
        int n = 0; float[] zs = new float[400];
        float z = z0; zs[n++] = z;
        while (z < z1 - 0.01f && n < 399) { z = Math.min(z1, z + Math.max(1f, step.f(z))); zs[n++] = z; }
        for (int i = 0; i < n - 1; i++) {
            float za = zs[i], zb = zs[i + 1], zc = (za + zb) / 2;
            float w = half.f(zc) * scale;
            float wPrev = i == 0 ? 0 : half.f((zs[i - 1] + za) / 2) * scale;
            float wNext = i == n - 2 ? 0 : half.f((zb + zs[i + 2]) / 2) * scale;
            int faces = 16 | 32;
            if (bottom) faces |= 1;
            if (wNext < w - 0.15f) faces |= 8;
            if (wPrev < w - 0.15f) faces |= 4;
            float y0 = yA.f(zc), y1 = yB.f(zc);
            if (y1 <= y0 + 0.01f) continue;
            r.box(-w, y0, za, w, y1, zb, faces);
        }
    }

    /** Flat deck strip over the hull top. */
    public static void deck(RenderCtx r, float z0, float z1, F step, F half, float scale, F top, float thick) {
        int n = 0; float[] zs = new float[400];
        float z = z0; zs[n++] = z;
        while (z < z1 - 0.01f && n < 399) { z = Math.min(z1, z + Math.max(1f, step.f(z))); zs[n++] = z; }
        for (int i = 0; i < n - 1; i++) {
            float za = zs[i], zb = zs[i + 1], zc = (za + zb) / 2;
            float w = half.f(zc) * scale;
            float t = top.f(zc);
            r.box(-w, t - thick, za, w, t, zb, 2 | 8 | 4);
        }
    }

    /** Thin side wall (bulwark / gunwale) on both sides. */
    public static void bulwark(RenderCtx r, float z0, float z1, F step, F half, float scale, F top, float height, float thick) {
        int n = 0; float[] zs = new float[400];
        float z = z0; zs[n++] = z;
        while (z < z1 - 0.01f && n < 399) { z = Math.min(z1, z + Math.max(1f, step.f(z))); zs[n++] = z; }
        for (int i = 0; i < n - 1; i++) {
            float za = zs[i], zb = zs[i + 1], zc = (za + zb) / 2;
            float w = half.f(zc) * scale;
            float t = top.f(zc);
            if (w < 1.6f) continue;
            float tk = Math.min(thick, w);
            r.box(w - tk, t, za, w, t + height, zb, 2 | 16 | 32);
            r.box(-w, t, za, -w + tk, t + height, zb, 2 | 16 | 32);
        }
    }

    public static float smooth(float a, float b, float x) { float t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t); }
}
