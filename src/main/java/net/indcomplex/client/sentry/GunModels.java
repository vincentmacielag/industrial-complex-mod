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

import net.minecraft.util.Mth;

import static net.indcomplex.client.sentry.Kit.*;
import static net.indcomplex.client.sentry.SentryModels.*;
import static net.indcomplex.sentry.Sentry.Kind.BOFORS;
import static net.indcomplex.sentry.Sentry.Kind.FIVE;

/**
 * 043: the closed 50 mm and 5-inch gun turrets. Nothing here knows a block, a block entity or an owner: a ship or a shore battery calls
 * {@link #fifty} / {@link #five} with its own yaw, pitch and recoil. Pixels (16 = 1 block), origin = middle of the ring on the deck, +z = ahead at yaw 0.
 * Both guns tip about {@link #FIFTY_Y} / {@link #FIVE_Y}; pitch is Minecraft's (up is negative). The shot effects are in {@link GunFx}.
 */
public final class GunModels {
    private GunModels() {}

    /** height of the barrel axis, and how far the muzzle is from it */
    public static final float FIFTY_Y = 24f, FIFTY_TIP = 71f, FIVE_Y = 42f, FIVE_TIP = 142f;
    /** the 50 mm on a spot without room for the big one */
    public static final float SMALL = 0.45f;
    private static final int LIGHT = 0xFFB3BAC1, PANEL = 0xFFA3ABB3, NAVY = 0xFFA2ABB4, NAVY2 = 0xFF929BA5, EDGE = 0xFF7D868F, CONCRETE = 0xFFB9B7B0;

    private static RenderCtx paint(RenderCtx c, int tint) { return m(c, "minecraft:block/white_concrete", tint); }

    /** Recoil in pixels: straight back at once, then a slow slide forward. left = ticks left of all. */
    public static float back(float left, float all, float px) {
        if (left <= 0) return 0;
        float t = 1 - Math.min(1, left / all);                       // 0 = just fired
        return t < 0.12f ? px * t / 0.12f : px * (float) Math.pow(1 - (t - 0.12f) / 0.88f, 1.6);
    }
    /** How far the drawn gun can tip: housing and slot allow no more. */
    public static float tip(boolean five, float pitch) { return Mth.clamp(pitch, five ? -FIVE.up() : -BOFORS.up(), five ? FIVE.down() : BOFORS.down()); }

    // ------------------------------------------------------------------ faceted housing
    // one level: y, half width, front, back, half width of the front and back face, where the front chamfer ends, where the back chamfer starts, half width of the back face
    private static float[][] outline(float[] l, float slot, int s) {
        return new float[][] {{s * slot, l[0], l[2]}, {s * l[4], l[0], l[2]}, {s * l[1], l[0], l[5]}, {s * l[1], l[0], -l[6]}, {s * l[7], l[0], -l[3]}, {s * slot, l[0], -l[3]}};
    }
    private static float at(float[][] p, int k, float y) {
        for (int i = 0; i + 1 < p.length; i++) if (y <= p[i + 1][0]) { float t = (y - p[i][0]) / (p[i + 1][0] - p[i][0]); return p[i][k] + (p[i + 1][k] - p[i][k]) * t; }
        return p[p.length - 1][k];
    }
    /** Two halves with flat slanted faces, an open slot for the barrel between them from {@code sill} to the top, closed behind {@code -shut}. */
    private static void housing(RenderCtx c, float[][] p, float slot, float sill, float shut, int tint) {
        int n = p.length;
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i + 1 < n; i++) {
                float[][] a = outline(p[i], slot, s), b = outline(p[i + 1], slot, s);
                paint(c, tint);
                for (int k = 0; k < 5; k++) {
                    float[] q = a[k], r = a[k + 1];
                    float ox = k == 0 || k == 4 ? 0 : s, oz = k < 2 ? 1 : k > 2 ? -1 : 0;
                    c.face4(q, r, b[k + 1], b[k], new float[] {ox, .02f, oz});
                }
                dark(c).face4(a[0], a[5], b[5], b[0], new float[] {-s, 0, 0});
            }
            float[][] t = outline(p[n - 1], slot, s), u = outline(p[0], slot, s);
            for (float[][] e : new float[][][] {t, u}) {
                float[] up = {0, e == t ? 1 : -1, 0};
                paint(c, e == t ? tint : EDGE).face4(e[0], e[1], e[2], e[3], up).face4(e[0], e[3], e[4], e[5], up);
            }
        }
        // between the halves: back, roof behind the slot, front plate below it
        float in = .8f;
        for (int i = 0; i + 1 < n; i++) {
            float y0 = p[i][0], y1 = p[i + 1][0];
            paint(c, tint).face4(v(-slot, y0, -p[i][3] + .01f), v(slot, y0, -p[i][3] + .01f), v(slot, y1, -p[i + 1][3] + .01f), v(-slot, y1, -p[i + 1][3] + .01f), v(0, 0, -1));
            if (y0 >= sill) continue;
            float e = Math.min(y1, sill), f0 = at(p, 2, y0) - in, f1 = at(p, 2, e) - in;
            paint(c, EDGE).face4(v(-slot, y0, f0), v(slot, y0, f0), v(slot, e, f1), v(-slot, e, f1), v(0, 0, 1));
        }
        float top = p[n - 1][0], back = p[n - 1][3], f = at(p, 2, sill) - in;
        paint(c, tint).face4(v(-slot, top, -back), v(slot, top, -back), v(slot, top, -shut), v(-slot, top, -shut), v(0, 1, 0));
        dark(c).face4(v(-slot, sill, -shut), v(slot, sill, -shut), v(slot, top, -shut), v(-slot, top, -shut), v(0, 0, 1))
                .face4(v(-slot, sill, -shut), v(slot, sill, -shut), v(slot, sill, f), v(-slot, sill, f), v(0, 1, 0));
        paint(c, EDGE).face4(v(-slot, p[0][0], -p[0][3]), v(slot, p[0][0], -p[0][3]), v(slot, p[0][0], p[0][2] - in), v(-slot, p[0][0], p[0][2] - in), v(0, -1, 0));
    }
    /** A thick plate beside the slot that stands out from the front and follows its slope. */
    private static void cheek(RenderCtx c, int s, float[][] p, float x0, float x1) {
        float[] y = {p[0][0] + .6f, p[1][0], p[1][0] + 9f};
        paint(c, PANEL);
        for (int i = 0; i < 2; i++) {
            float a = at(p, 2, y[i]), b = at(p, 2, y[i + 1]), out = 2f;
            for (float x : new float[] {x0, x1}) c.face4(v(s * x, y[i], a - 3f), v(s * x, y[i], a + out), v(s * x, y[i + 1], b + out), v(s * x, y[i + 1], b - 3f), v(x == x0 ? -s : s, 0, 0));
            c.face4(v(s * x0, y[i], a + out), v(s * x1, y[i], a + out), v(s * x1, y[i + 1], b + out), v(s * x0, y[i + 1], b + out), v(0, 0, 1));
            float k = i == 0 ? a : b, h = i == 0 ? y[0] : y[2];
            c.face4(v(s * x0, h, k - 3f), v(s * x1, h, k - 3f), v(s * x1, h, k + out), v(s * x0, h, k + out), v(0, i == 0 ? -1 : 1, 0));
        }
    }
    private static float[] v(float x, float y, float z) { return new float[] {x, y, z}; }

    /** A flat plate on the face with the corners q (round it): u0..u1 along the first edge, v0..v1 along the second, raised by h. */
    private static void plate(RenderCtx c, float[][] q, float u0, float v0, float u1, float v1, float h) { plate(c, q, u0, v0, u1, v1, h, true); }
    private static void plate(RenderCtx c, float[][] q, float u0, float v0, float u1, float v1, float h, boolean sides) {
        float[][] a = {on(q, u0, v0), on(q, u1, v0), on(q, u1, v1), on(q, u0, v1)};
        float ux = a[1][0] - a[0][0], uy = a[1][1] - a[0][1], uz = a[1][2] - a[0][2], wx = a[3][0] - a[0][0], wy = a[3][1] - a[0][1], wz = a[3][2] - a[0][2];
        float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx, l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float cx = (a[0][0] + a[2][0]) / 2, cz = (a[0][2] + a[2][2]) / 2;
        if (nx * cx + nz * cz < 0) l = -l;                            // outward
        nx /= l; ny /= l; nz /= l;
        float[][] b = new float[4][];
        for (int i = 0; i < 4; i++) { b[i] = v(a[i][0] + nx * h, a[i][1] + ny * h, a[i][2] + nz * h); a[i] = v(a[i][0] - nx * .3f, a[i][1] - ny * .3f, a[i][2] - nz * .3f); }
        c.face4(b[0], b[1], b[2], b[3], v(nx, ny, nz));
        if (!sides) return;
        float mx = (b[0][0] + b[2][0]) / 2, my = (b[0][1] + b[2][1]) / 2, mz = (b[0][2] + b[2][2]) / 2;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            c.face4(a[i], a[j], b[j], b[i], v((b[i][0] + b[j][0]) / 2 - mx, (b[i][1] + b[j][1]) / 2 - my, (b[i][2] + b[j][2]) / 2 - mz));
        }
    }
    private static float dist(float[] a, float[] b) { return (float) Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2])); }
    /** A cover on a slanted face: dark joint, raised plate, screws along its edge. */
    private static void cover(RenderCtx c, float[][] q, float u0, float v0, float u1, float v1, int tint, int screws) {
        float w = dist(on(q, 0, .5f), on(q, 1, .5f)), h = dist(on(q, .5f, 0), on(q, .5f, 1)), a = .32f / w, b = .32f / h;
        col(c, SEAM); plate(c, q, u0 - a, v0 - b, u1 + a, v1 + b, .12f, false);
        paint(c, tint); plate(c, q, u0, v0, u1, v1, .4f);
        col(c, 0x6E757C);
        for (int i = 0; i < screws; i++) for (int s = 0; s < 2; s++) {
            float t = v0 + (v1 - v0) * (i + .5f) / screws, u = s == 0 ? u0 + 2 * a : u1 - 2 * a;
            plate(c, q, u - a * .7f, t - b * .7f, u + a * .7f, t + b * .7f, .5f, false);
        }
    }
    /** A thin line over a face: welded joint or plate edge. */
    private static void line(RenderCtx c, float[][] q, float u0, float v0, float u1, float v1) {
        float a = .14f / dist(on(q, 0, .5f), on(q, 1, .5f)), b = .14f / dist(on(q, .5f, 0), on(q, .5f, 1)); boolean up = u0 == u1;
        paint(c, EDGE); plate(c, q, up ? u0 - a : u0, up ? v0 : v0 - b, up ? u1 + a : u1, up ? v1 : v1 + b, .14f, false);
    }
    /** A round handle or step between two points of a face. */
    private static void rung(RenderCtx c, float[][] q, float u0, float v0, float u1, float v1, float out, float r) {
        float[] a = on(q, u0, v0), b = on(q, u1, v1), e = on(q, 1, 0), f = on(q, 0, 1), o = on(q, 0, 0);
        float[] x = v(e[0] - o[0], e[1] - o[1], e[2] - o[2]), y = v(f[0] - o[0], f[1] - o[1], f[2] - o[2]);
        float nx = x[1] * y[2] - x[2] * y[1], ny = x[2] * y[0] - x[0] * y[2], nz = x[0] * y[1] - x[1] * y[0], l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nx * a[0] + nz * a[2] < 0) l = -l;
        nx *= out / l; ny *= out / l; nz *= out / l;
        pipe(c, r, 4, a[0], a[1], a[2], a[0] + nx, a[1] + ny, a[2] + nz, b[0] + nx, b[1] + ny, b[2] + nz, b[0], b[1], b[2]);
    }
    /** Corners of one face of a housing: k = 0 front, 1 front chamfer, 2 side, 3 back chamfer, 4 back; from level i to i + 1; first edge along the bottom. */
    private static float[][] face(float[][] p, int i, int k, float slot, int s) {
        float[][] a = outline(p[i], slot, s), b = outline(p[i + 1], slot, s);
        return new float[][] {a[k], a[k + 1], b[k + 1], b[k]};
    }

    private static void lampAt(RenderCtx c, int lamp, float x, float y, float z) {
        dark(c).box(x - 1f, y, z - 1f, x + 1f, y + .6f, z + 1f);
        if (lamp == 0) { black(c).box(x - .7f, y + .6f, z - .7f, x + .7f, y + 1.8f, z + .7f); return; }
        c.noTint().glow(true).sprite("paint_white").tint(lamp == 1 ? 0xFFFF3830 : 0xFF38FF60).box(x - .7f, y + .6f, z - .7f, x + .7f, y + 1.9f, z + .7f);
        c.glow(false).noTint();
    }

    /** Steel post of one block under a turret that needs height. */
    static void post(RenderCtx c, float h, boolean far) {
        iron(c); tube(c, 1, 0, .8f, 0, 7.8f, 1.6f, 12);
        paint(c, PANEL); tube(c, 1, 0, 1.6f + (h - 3f) / 2, 0, 6.2f, h - 3f, 12);
        iron(c); tube(c, 1, 0, h - .7f, 0, 7.6f, 1.4f, 12);
        if (far) return;
        dark(c).box(-2.4f, 3f, 5.6f, 2.4f, h - 3.4f, 6.5f);
        chrome(c).box(1.2f, h / 2 - 1f, 6.5f, 1.8f, h / 2 + 1f, 7f);
        for (int i = 0; i < 8; i++) { double a = Math.PI * i / 4 + .39; bolt(c, (float) Math.cos(a) * 7f, 1.6f, (float) Math.sin(a) * 7f); }
    }

    // ------------------------------------------------------------------ 50 mm: faceted closed housing on a ring, long barrel with spring and flared muzzle, camera head
    private static final float[][] H50 = {{6f, 14.5f, 15f, 15f, 7f, 3.1f, 7.8f, 8f}, {20f, 20f, 22f, 20f, 8f, 3f, 10f, 11f}, {38f, 11.5f, 5f, 13.5f, 6.5f, -2.9f, 9.6f, 8f}};

    /** kick = recoil in pixels ({@link #back}); lamp 0 off, 1 red, 2 green. */
    public static void fifty(RenderCtx c, float yaw, float pitch, float kick, int lamp, boolean far) {
        final float py = FIFTY_Y, slot = 5f;
        iron(c); tube(c, 1, 0, .7f, 0, 15f, 1.4f, 16);
        paint(c, PANEL); tube(c, 1, 0, 2.9f, 0, 13f, 3f, 16);
        gun(c); tube(c, 1, 0, 5.2f, 0, 13.8f, 1.6f, 16);
        if (!far) for (int i = 0; i < 16; i++) { double a = Math.PI * (i + .5) / 8; bolt(c, (float) Math.cos(a) * 13.9f, 1.4f, (float) Math.sin(a) * 13.9f); }
        c.push().rotate(1, -yaw, 0, 0, 0);
        housing(c, H50, slot, 9.5f, 8f, LIGHT);
        if (!far) for (int s = -1; s <= 1; s += 2) {
            float[][] low = face(H50, 0, 2, slot, s), up = face(H50, 1, 2, slot, s);
            cover(c, up, .26f, .28f, .74f, .72f, PANEL, 3);                          // plain covers on the upper faces
            cover(c, face(H50, 1, 1, slot, s), .28f, .28f, .74f, .68f, PANEL, 2);
            cover(c, face(H50, 1, 3, slot, s), .25f, .26f, .75f, .7f, PANEL, 2);
            cover(c, low, .16f, .2f, .7f, .86f, LIGHT, 0);                           // service door: hinges, bar handle, latch plate
            iron(c); plate(c, low, .12f, .3f, .2f, .38f, .8f); plate(c, low, .12f, .66f, .2f, .74f, .8f);
            col(c, 0x2A2D31); plate(c, low, .58f, .42f, .66f, .66f, .46f, false); chrome(c); rung(c, low, .62f, .46f, .62f, .62f, .9f, .22f);
            line(c, low, .8f, .02f, .8f, .98f); line(c, up, .02f, .06f, .98f, .06f); line(c, up, .02f, .92f, .98f, .92f);
            line(c, face(H50, 1, 1, slot, s), .02f, .06f, .98f, .06f); line(c, face(H50, 1, 3, slot, s), .02f, .06f, .98f, .06f);
            cover(c, face(H50, 0, 3, slot, s), .18f, .24f, .82f, .8f, PANEL, 0);
            col(c, 0x1D1F22); for (int i = 0; i < 4; i++) plate(c, face(H50, 0, 3, slot, s), .24f, .3f + i * .12f, .76f, .36f + i * .12f, .5f, false);
            iron(c); rung(c, face(H50, 1, 3, slot, s), .2f, .8f, .8f, .8f, 1.1f, .25f);
            cover(c, face(H50, 1, 4, slot, s), .12f, .2f, .88f, .74f, PANEL, 3); cover(c, face(H50, 0, 4, slot, s), .12f, .2f, .88f, .82f, LIGHT, 2);        // back: cable cover and steps
            for (int i = 0; i < 2; i++) { iron(c); rung(c, face(H50, 0, 4, slot, s), .2f, .36f + i * .3f, .8f, .36f + i * .3f, 1.3f, .28f); }
            float[][] f = face(H50, 1, 0, slot, s);
            cover(c, f, .18f, .24f, .82f, .76f, PANEL, 2);
            float[][] lf = face(H50, 0, 0, slot, s), lc = face(H50, 0, 1, slot, s);
            cover(c, lc, .14f, .18f, .86f, .82f, PANEL, 3); line(c, lc, .04f, .08f, .96f, .08f);
            cover(c, lf, .14f, .2f, .86f, .8f, PANEL, 2);
            iron(c); rung(c, lc, .25f, .12f, .75f, .12f, .9f, .24f);
            iron(c); hollow(c, 0, s * 9.4f, 38.3f, 1.5f, .9f, .5f, .4f, 8); hollow(c, 0, s * 9.4f, 38.3f, -11.4f, .9f, .5f, .4f, 8);     // lifting eyes
        }
        // fixed rear roof shutter closing the back of the gun slot
        paint(c, PANEL).box(-slot + .15f, 37.3f, -8.2f, slot - .15f, 38.05f, -3.2f);
        if (!far) { col(c, SEAM).box(-slot + .1f, 38.06f, -3.5f, slot - .1f, 38.18f, -3.1f); }
        for (int s = -1; s <= 1; s += 2) cheek(c, s, H50, 4.7f, 6.8f);
        // camera head on the roof
        dark(c); tube(c, 1, -7.8f, 39.2f, -7f, 2.4f, 2.4f, 10);
        c.push().rotate(0, tip(false, pitch) * .5f, 0, 44f, -7f);
        sensor(c, -7.8f, 44f, -7f, 2.2f, LIGHT & 0xFFFFFF, far);
        c.pop();
        lampAt(c, lamp, 7f, 38f, -8f);
        // the gun
        c.push().rotate(0, tip(false, pitch), 0, py, 0);
        float r = kick;
        // curved mantlet shield and sliding roof shutter: concentric around trunnion so it seals the slot from 0 to 60 deg
        curvedShield(c, py, slot - .18f, 11.4f, 12.8f, -44f, 44f, far ? 5 : 8, PANEL, EDGE);
        dark(c).box(-4.4f, py - 4.4f, -6.5f, 4.4f, py + 4.4f, 12.8f);    // armoured cradle & breech block
        gun(c).box(-3.6f, py - 5.8f, 5.5f, 3.6f, py - 4.2f, 16.5f).box(-3.8f, py + 4.2f, 7f, 3.8f, py + 5.4f, 17f);
        iron(c); tube(c, 2, 0, py, 17.5f, 3.5f, 7f, 10);
        if (!far) {
            col(c, 0x3A3E44).box(-3.2f, py - 3.6f, -7.2f, 3.2f, py + 3.8f, 3f);                   // breech block & feed housing
            col(c, 0x6A6F76); for (int s = -1; s <= 1; s += 2) tube(c, 2, s * 2.5f, py + 3.2f, 4f, .9f, 8f, 8);   // twin recoil buffers
            dark(c).box(-2f, py + 5.4f, 12f, 1.8f, py + 9.2f, 16.4f);    // sight box and hoses
            black(c).box(-1.4f, py + 6.1f, 16.4f, 1.2f, py + 8.5f, 16.7f);
            gun(c).box(-2.6f, py - 7.5f, 7f, 2.6f, py - 5.8f, 13.5f); bolts(c, 2, 0, py, 20.9f, 2.8f, 8, .25f, .4f);
            for (int s = -1; s <= 1; s += 2) panel(c, 0, s, s * 4.4f, 5f, py - 2.8f, 11.5f, py + 2.8f, 0x3A3E44, true);
            for (int s = -1; s <= 1; s += 2) { col(c, 0x1C1D20); pipe(c, .42f, 6, s * 2.6f, py - 5f, 15f, s * 3.4f, py - 5.2f, 18f, s * 3.7f, py - 3f, 20.4f, s * 3f, py - 1.4f, 20.6f); col(c, 0x6A6F76); tube(c, 2, s * 2.6f, py - 5f, 16.7f, .6f, .7f, 8); }
        }
        gun(c); tube(c, 2, 0, py, 27f - r * .5f, 2f, 14f, 10);
        for (int i = 0; i < (far ? 3 : 7); i++) { iron(c); tube(c, 2, 0, py, 22f + i * (far ? 4.2f : 1.75f) * (1 - r * .06f), 2.9f, far ? 3f : 1f, 10); }   // recoil spring, squeezed
        iron(c); rod(c, 2, 0, py, 49f - r, 1.75f, 1.35f, 32f, far ? 8 : 14);
        m(c, "paint_yellow", PLAIN_); tube(c, 2, 0, py, 45f - r, 1.75f, .8f, 10);
        gun(c); tube(c, 2, 0, py, 63f - r, 1.6f, 1.9f, 3f, 10);
        iron(c); rod(c, 2, 0, py, 67.2f - r, 1.7f, 3.3f, 5.4f, far ? 8 : 16);
        if (far) bore(c, py, 70.5f - r, 2.6f); else { mouth(c, 0, py, 70.8f - r, 3.5f, 2.1f, 1.6f, 0x43474D, 16); for (int i = 0; i < 8; i++) { col(c, 0x17181B); slit(c, 0, py, 2.6f, Math.PI * i / 4, .35f, 66.6f - r, 67.8f - r); } }
        c.pop();
        c.pop();
    }
    private static final int PLAIN_ = 0xFFFFFFFF;

    // ------------------------------------------------------------------ 5-inch
    private static final float[][] H5 = {{9f, 23f, 25f, 27f, 12f, 14f, 19f, 15f}, {18f, 30f, 33f, 34f, 14f, 17f, 24f, 20f}, {54f, 24.5f, 22f, 29f, 12f, 9.5f, 21.5f, 17f}, {64f, 17f, 11f, 22f, 10f, 4f, 17f, 12f}};

    /** Ground version: concrete ring with the red turning circle, 5 x 5 blocks. A ship leaves it out. */
    public static void pad(RenderCtx c, boolean far) {
        m(c, "minecraft:block/light_gray_concrete", CONCRETE); tube(c, 1, 0, .4f, 0, 39.5f, .8f, 24);
        for (int i = 0; i < 24; i++) {
            if (i % 4 == 3) continue;                                  // broken line, as on a deck
            double a = Math.PI * i / 12, b = Math.PI * (i + 1) / 12;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b);
            m(c, "minecraft:block/red_concrete", 0xFFE06058).face4(v(ca * 35f, .95f, sa * 35f), v(cb * 35f, .95f, sb * 35f), v(cb * 37.4f, .95f, sb * 37.4f), v(ca * 37.4f, .95f, sa * 37.4f), v(0, 1, 0));
        }
    }

    /** The turret alone, from its foot plate up. */
    public static void five(RenderCtx c, float yaw, float pitch, float kick, int lamp, boolean far) {
        final float py = FIVE_Y, slot = 7f;
        iron(c); tube(c, 1, 0, 1.6f, 0, 22f, 1.8f, 20);
        paint(c, NAVY2); tube(c, 1, 0, 4.6f, 0, 19.5f, 18f, 4.4f, 20);
        gun(c); tube(c, 1, 0, 7.8f, 0, 19f, 2.2f, 20);
        if (!far) for (int i = 0; i < 20; i++) { double a = Math.PI * (i + .5) / 10; bolt(c, (float) Math.cos(a) * 20.8f, 2.5f, (float) Math.sin(a) * 20.8f); }
        // equipment box beside the foot
        paint(c, NAVY2).box(23f, .8f, -7f, 32f, 8.2f, 3f);
        if (!far) {
            door(c, 0, 1, 32f, -5.8f, 1.8f, 1.8f, 7.2f, NAVY & 0xFFFFFF); slots(c, 0, 1, 32.33f, -4.8f, 5f, -2f, 6.8f, 4); panel(c, 1, 1, 8.2f, 24f, -6f, 31f, 2f, NAVY & 0xFFFFFF, true);
            for (int i = 0; i < 3; i++) { col(c, 0x1C1D20); pipe(c, .5f, 6, 23.2f, 5.6f, -5.4f + i * 2.4f, 21.4f, 5.4f, -5.4f + i * 2.4f, 20.6f, 4f, -5.2f + i * 2.2f, 17.4f, 3.6f, -4.8f + i * 1.8f); col(c, 0x6A6F76); tube(c, 0, 22.7f, 5.6f, -5.4f + i * 2.4f, .8f, .7f, 8); }
        }
        c.push().rotate(1, -yaw, 0, 0, 0);
        housing(c, H5, slot, 20.5f, 11f, NAVY);
        for (int s = -1; s <= 1; s += 2) {
            float[][] side = face(H5, 1, 2, slot, s), cham = face(H5, 1, 1, slot, s);
            dark(c);
            for (int i = 0; i < 4; i++) plate(c, cham, .2f, .08f + i * .075f, .8f, .12f + i * .075f, .45f);   // vent slots low at the front
            if (far) continue;
            float[][] back = face(H5, 1, 4, slot, s), bend = face(H5, 1, 3, slot, s), top = face(H5, 2, 2, slot, s), foot = face(H5, 0, 2, slot, s);
            cover(c, side, .31f, .07f, .71f, .69f, NAVY, 0);                                                  // crew door in its frame, three hinges, long handle
            for (int i = 0; i < 3; i++) { iron(c); plate(c, side, .285f, .15f + i * .19f, .345f, .2f + i * .19f, .9f); }
            col(c, 0x2A2D31); plate(c, side, .6f, .32f, .665f, .48f, .5f, false); chrome(c); rung(c, side, .633f, .34f, .633f, .46f, 1.2f, .3f);
            cover(c, side, .07f, .6f, .21f, .8f, NAVY, 2); cover(c, side, .77f, .12f, .94f, .44f, NAVY2, 3); cover(c, side, .77f, .54f, .94f, .8f, NAVY2, 2);
            cover(c, bend, .22f, .12f, .78f, .45f, NAVY2, 3); cover(c, bend, .22f, .55f, .78f, .86f, NAVY, 2);
            cover(c, top, .24f, .26f, .76f, .76f, NAVY2, 2); cover(c, cham, .2f, .5f, .8f, .84f, NAVY2, 3);
            for (int i = 0; i < 5; i++) { iron(c); rung(c, back, .15f, .1f + i * .18f, .7f, .1f + i * .18f, 1.5f, .32f); }                                                          // steps at the back
            line(c, side, .02f, .03f, .98f, .03f); line(c, side, .02f, .96f, .98f, .96f); line(c, side, .245f, .04f, .245f, .95f); line(c, side, .735f, .04f, .735f, .95f);
            line(c, cham, .04f, .44f, .96f, .44f); line(c, top, .03f, .08f, .97f, .08f);
            col(c, 0x6E757C); for (int i = 0; i < 9; i++) plate(c, foot, .05f + i * .11f, .8f, .068f + i * .11f, .87f, .3f, false);
            iron(c); rung(c, top, .1f, .86f, .9f, .86f, 1.3f, .3f);                                                                                                              // rail at the roof edge
            float[][] f = face(H5, 1, 0, slot, s), lf = face(H5, 0, 0, slot, s), lc = face(H5, 0, 1, slot, s);
            cover(c, f, .18f, .16f, .82f, .52f, NAVY2, 3); cover(c, f, .18f, .6f, .82f, .88f, NAVY2, 2);
            cover(c, lf, .12f, .18f, .88f, .82f, NAVY2, 2); cover(c, lc, .1f, .18f, .9f, .82f, NAVY2, 3);
            iron(c); rung(c, f, .24f, .1f, .76f, .1f, 1.1f, .28f);
            iron(c); hollow(c, 0, s * 14f, 64.6f, -18f, 1.3f, .7f, .5f, 8); hollow(c, 0, s * 12f, 64.6f, 6f, 1.3f, .7f, .5f, 8);
        }
        // fixed rear roof shutter closing the back of the 5-inch slot
        paint(c, NAVY2).box(-slot + .15f, 63.1f, -11.2f, slot - .15f, 64.05f, -5.5f);
        if (!far) { col(c, SEAM).box(-slot + .1f, 64.06f, -5.9f, slot - .1f, 64.2f, -5.4f); }
        if (!far) {                                                                     // back: large service door between the steps
            float[][] q = {v(-slot, 18f, -34.05f), v(slot, 18f, -34.05f), v(slot, 54f, -29.05f), v(-slot, 54f, -29.05f)};
            cover(c, q, .02f, .08f, .98f, .56f, NAVY, 0); cover(c, q, .02f, .64f, .98f, .9f, NAVY2, 3);
            col(c, 0x1D1F22); for (int i = 0; i < 5; i++) plate(c, q, .18f, .38f + i * .03f, .82f, .395f + i * .03f, .5f, false);
            iron(c); plate(c, q, -.02f, .14f, .1f, .18f, .8f); plate(c, q, -.02f, .46f, .1f, .5f, .8f); chrome(c); rung(c, q, .84f, .2f, .84f, .32f, 1.2f, .3f);
        }
        lampAt(c, lamp, 9f, 64f, -14f);
        paint(c, NAVY2); cut(c, 1, -13f, 64f, -17f, -7.5f, 65f, -10f, .8f); sensor(c, -10.2f, 66.6f, -13.4f, 1.1f, NAVY & 0xFFFFFF, far);
        c.push().rotate(0, tip(true, pitch), 0, py, 0);
        float r = kick;
        // curved mantlet shield and sliding roof shutter: concentric around trunnion so it seals the slot across 0..65 deg
        curvedShield(c, py, slot - .18f, 18.8f, 20.6f, -40f, 48f, far ? 5 : 9, NAVY2, EDGE);
        dark(c).box(-6f, py - 6.5f, -8f, 6f, py + 6.5f, 12f);
        if (!far) {
            col(c, 0x3A3E44).box(-5.2f, py - 5.2f, -9.5f, 5.2f, py + 5.6f, 5f);           // breech block inside slot
            col(c, 0x6A6F76); for (int s = -1; s <= 1; s += 2) tube(c, 2, s * 3.8f, py + 5.2f, 5f, 1.3f, 11f, 10);
        }
        paint(c, NAVY2).box(-6.6f, py - 8f, 12f, 6.6f, py + 9f, 19.6f);                 // shield in the slot, turns with the gun
        paint(c, EDGE).box(-6.6f, py - 19f, 12f, 6.6f, py - 8f, 14.8f);                 // apron: closes the slot under the level gun
        paint(c, EDGE); tube(c, 2, 0, py, 21.5f, 6.4f, 5.8f, 7f, 14);
        gun(c); tube(c, 2, 0, py, 32f - r * .15f, 5.2f, 4.6f, 14f, 14);              // thick collar
        if (!far) { iron(c); tube(c, 2, 0, py, 26.5f, 5.9f, 1.6f, 14); tube(c, 2, 0, py, 38.6f - r * .15f, 5f, 1.4f, 14); }
        paint(c, NAVY); rod(c, 2, 0, py, 60f - r, 3.6f, 3.0f, 46f, far ? 8 : 16);
        paint(c, NAVY); rod(c, 2, 0, py, 110f - r, 2.8f, 2.3f, 56f, far ? 8 : 16);
        gun(c); tube(c, 2, 0, py, 84f - r, 3.2f, 2.6f, 12);
        if (far) { gun(c); tube(c, 2, 0, py, 139.4f - r, 2.8f, 5f, 8); bore(c, py, 141.8f - r, 1.8f); }
        else {
            gun(c); tube(c, 2, 0, py, 138f - r, 2.8f, 2.6f, 16); mouth(c, 0, py, 141.9f - r, 2.9f, 1.6f, 2.6f, 0x4A4E54, 16);
            for (int i = 0; i < 4; i++) { col(c, 0x5E666F); tube(c, 2, 0, py, 21f + i * 2.4f - r * .1f, 6.1f - i * .28f, .9f, 14); }               // folds of the weather sleeve
            bolts(c, 2, 0, py, 19.2f, 7.4f, 12, .35f, .5f);
            for (int s = -1; s <= 1; s += 2) panel(c, 2, 1, 19f, s * 5.2f - 1f, py - 7f, s * 5.2f + 1f, py - 4f, 0x868F98, true);
        }
        c.pop();
        c.pop();
    }

    /** Concentric curved mantlet / sliding slot shutter around the gun trunnion (0, py, 0). Seals the slot at all elevations without clipping. */
    private static void curvedShield(RenderCtx c, float py, float hw, float rIn, float rOut, float deg0, float deg1, int segs, int faceTint, int edgeTint) {
        for (int i = 0; i < segs; i++) {
            double a0 = Math.toRadians(deg0 + (deg1 - deg0) * i / segs);
            double a1 = Math.toRadians(deg0 + (deg1 - deg0) * (i + 1) / segs);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float cm = (float) Math.cos((a0 + a1) * .5), sm = (float) Math.sin((a0 + a1) * .5);
            float[] o0 = v(-hw, py + s0 * rOut, c0 * rOut), o1 = v(hw, py + s0 * rOut, c0 * rOut);
            float[] o2 = v(hw, py + s1 * rOut, c1 * rOut), o3 = v(-hw, py + s1 * rOut, c1 * rOut);
            float[] i0 = v(-hw, py + s0 * rIn, c0 * rIn), i1 = v(hw, py + s0 * rIn, c0 * rIn);
            float[] i2 = v(hw, py + s1 * rIn, c1 * rIn), i3 = v(-hw, py + s1 * rIn, c1 * rIn);
            paint(c, i % 2 == 0 ? faceTint : edgeTint).face4(o0, o1, o2, o3, v(0, sm, cm));
            dark(c).face4(i3, i2, i1, i0, v(0, -sm, -cm));
            paint(c, edgeTint).face4(i0, o0, o3, i3, v(-1, 0, 0)).face4(o1, i1, i2, o2, v(1, 0, 0));
            if (i == 0) paint(c, edgeTint).face4(i0, i1, o1, o0, v(0, -c0, s0));
            if (i == segs - 1) paint(c, edgeTint).face4(o3, o2, i2, i3, v(0, c1, -s1));
        }
    }
}
