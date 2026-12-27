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
import net.indcomplex.sentry.SentryBE;

import static net.indcomplex.client.sentry.Kit.*;

final class SentryModels {
    private SentryModels() {}

    private static final int PLAIN = 0xFFFFFFFF, GUN = 0xFF6C7078;

    // ------------------------------------------------------------------ materials
    static RenderCtx m(RenderCtx c, String sprite, int tint) { c.noTint().sprite(sprite); return tint == PLAIN ? c : c.tint(tint); }
    static RenderCtx dark(RenderCtx c) { return m(c, "paint_dark", PLAIN); }
    static RenderCtx gun(RenderCtx c) { return m(c, "steel_bare", GUN); }
    static RenderCtx iron(RenderCtx c) { return m(c, "cast_iron", PLAIN); }
    private static RenderCtx grating(RenderCtx c) { return m(c, "grating", PLAIN); }
    private static RenderCtx vent(RenderCtx c) { return m(c, "vent_grille", PLAIN); }
    static RenderCtx chrome(RenderCtx c) { return m(c, "chrome", PLAIN); }
    static RenderCtx black(RenderCtx c) { return m(c, "rubber_black", PLAIN); }
    static RenderCtx haz(RenderCtx c) { return m(c, "warning_stripes", PLAIN); }

    // ------------------------------------------------------------------ shapes
    private static float[] at(int axis, float cx, float cy, float cz, float along, float a, float b) {
        return axis == 0 ? new float[] {cx + along, cy + a, cz + b} : axis == 1 ? new float[] {cx + a, cy + along, cz + b} : new float[] {cx + a, cy + b, cz + along};
    }
    /** A closed prism (even number of sides) along x, y or z, flats square to the axes. r0 at the low end, r1 at the high end. */
    static void tube(RenderCtx c, int axis, float cx, float cy, float cz, float r0, float r1, float len, int n) {
        float[][] lo = new float[n][], hi = new float[n][];
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * (i + 0.5) / n;
            float co = (float) Math.cos(a), si = (float) Math.sin(a);
            lo[i] = at(axis, cx, cy, cz, -len / 2, co * r0, si * r0);
            hi[i] = at(axis, cx, cy, cz, len / 2, co * r1, si * r1);
        }
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * (i + 1) / n;
            c.face4(lo[i], lo[(i + 1) % n], hi[(i + 1) % n], hi[i], at(axis, 0, 0, 0, 0, (float) Math.cos(a), (float) Math.sin(a)));
        }
        float[] up = at(axis, 0, 0, 0, 1, 0, 0), down = at(axis, 0, 0, 0, -1, 0, 0);
        for (int i = 1; i + 2 < n; i += 2) {
            c.face4(hi[0], hi[i], hi[i + 1], hi[i + 2], up);
            c.face4(lo[0], lo[i], lo[i + 1], lo[i + 2], down);
        }
    }
    static void tube(RenderCtx c, int axis, float cx, float cy, float cz, float r, float len, int n) { tube(c, axis, cx, cy, cz, r, r, len, n); }

    /** A square bar from one point to another: legs, braces, cables, feed chutes. */
    static void bar(RenderCtx c, float x0, float y0, float z0, float x1, float y1, float z1, float w) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        boolean steep = Math.abs(dy) > 0.95f * (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float sx = steep ? 0 : -dz, sy = steep ? dz : 0, sz = steep ? -dy : dx;
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 0.001f) return;
        sx *= w / sl; sy *= w / sl; sz *= w / sl;
        float ux = sy * dz - sz * dy, uy = sz * dx - sx * dz, uz = sx * dy - sy * dx;
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux *= w / ul; uy *= w / ul; uz *= w / ul;
        float[][] a = new float[4][], b = new float[4][];
        int[][] k = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        for (int i = 0; i < 4; i++) {
            float ox = sx * k[i][0] + ux * k[i][1], oy = sy * k[i][0] + uy * k[i][1], oz = sz * k[i][0] + uz * k[i][1];
            a[i] = new float[] {x0 + ox, y0 + oy, z0 + oz};
            b[i] = new float[] {x1 + ox, y1 + oy, z1 + oz};
        }
        float[][] out = {{ux, uy, uz}, {-sx, -sy, -sz}, {-ux, -uy, -uz}, {sx, sy, sz}};
        for (int i = 0; i < 4; i++) c.face4(a[i], a[(i + 1) % 4], b[(i + 1) % 4], b[i], out[i]);
        c.face4(a[0], a[1], a[2], a[3], new float[] {-dx, -dy, -dz});
        c.face4(b[0], b[1], b[2], b[3], new float[] {dx, dy, dz});
    }

    /** The black hole in the end of a barrel whose tip is at {@code z}. */
    static void bore(RenderCtx c, float y, float z, float r) { black(c); tube(c, 2, 0, y, z, r, .3f, 8); }

    static void bolt(RenderCtx c, float x, float y, float z) { chrome(c).box(x - .45f, y, z - .45f, x + .45f, y + .5f, z + .45f); }

    /** Status lamp: off = dark lens, no ammo or engaged = red, ready = green (same states as before). */
    static void lamp(RenderCtx c, SentryBE be, boolean off, float x, float y, float z) {
        dark(c).box(x - 1f, y, z - 1f, x + 1f, y + .5f, z + 1f);
        if (off) { black(c).box(x - .7f, y + .5f, z - .7f, x + .7f, y + 1.7f, z + .7f); return; }
        boolean red = be.noAmmo || be.engaged;
        c.noTint().glow(true).sprite("paint_white").tint(red ? 0xFFFF3830 : 0xFF38FF60).box(x - .7f, y + .5f, z - .7f, x + .7f, y + 1.8f, z + .7f);
        c.glow(false);
        c.noTint();
    }

    static void flash(RenderCtx c, SentryBE be, float y, float z, float r) {
        if (be.recoil < 3) return;
        c.noTint().glow(true).sprite("paint_yellow").box(-r, y - r, z, r, y + r, z + 3.5f).box(-r * 2.2f, y - .4f, z, r * 2.2f, y + .4f, z + 1.5f).box(-.4f, y - r * 2.2f, z, .4f, y + r * 2.2f, z + 1.5f);
        c.glow(false);
    }

    private static float kick(SentryBE be, float k) { return be.recoil > 0 ? be.recoil * k : 0; }

    // ------------------------------------------------------------------ parts the gun mounts share
    private static final int OD = 0x5F6950, OD2 = 0x525B45, FDE = 0xA08D6B, FDE2 = 0x8B7A5C, IRON = 0x34373C, IRON2 = 0x43474D;

    /** Turning drive: flanged round housing with screws, motor and plug on its side. The fixed half is below y1 - .5. */
    static void drive(RenderCtx c, float y0, float y1, float r, int rgb, boolean far) {
        int n = far ? 10 : 16; float h = y1 - y0;
        col(c, STEEL); cup(c, 1, 1, 0, y0 + .25f, 0, r * 1.08f, .5f, n);
        col(c, rgb); rod(c, 1, 0, y0 + .5f + (h - 1.1f) / 2, 0, r * .92f, h - 1.1f, n);
        col(c, SEAM); rod(c, 1, 0, y1 - .5f, 0, r * .84f, .3f, n);
        col(c, STEEL); tube(c, 1, 0, y1 - .2f, 0, r, .4f, n);
        if (far) return;
        bolts(c, 1, 0, y0 + .6f, 0, r * .99f, 8, .17f, .25f);
        
        col(c, IRON); cup(c, 2, -1, 0, y0 + h * .5f, -r * .92f - .5f, .55f, 1.2f, 8);
    }
    /** Fork with cut arms, round bearing covers and the shaft the gun hangs on. */
    private static void yoke(RenderCtx c, float y0, float py, float xi, float xo, float zw, int rgb, boolean far) {
        col(c, rgb); cut(c, 1, -xo - .1f, y0, -zw, xo + .1f, y0 + .8f, zw, .5f);
        float y = y0 + .8f;
        for (int s = -1; s <= 1; s += 2) {
            col(c, rgb); prism(c, 0, s * xi, s * xo, -zw + .1f, y, zw - .1f, y, zw - .1f, y + 1.1f, 1.55f, py - .5f, 1.2f, py + 1f, .5f, py + 1.55f, -.5f, py + 1.55f, -1.2f, py + 1f, -1.55f, py - .5f, -zw + .1f, y + 1.1f);
            hub(c, s * xo, py, 0, 1.25f, rgb, far);
            col(c, STEEL); rod(c, 0, s * (xi - .35f), py, 0, .75f, .7f, far ? 6 : 8);
            if (far) continue;
            col(c, SEAM); lay(c, 0, s, s * xo, -.75f, y + .8f, .75f, py - 1.9f, .1f);                 // opening in the arm with a raised edge
            col(c, rgb); lay(c, 0, s, s * xo, -1f, y + .55f, 1f, y + .8f, .2f); lay(c, 0, s, s * xo, -1f, py - 1.9f, 1f, py - 1.65f, .2f);
            col(c, BOLT); for (int t = -1; t <= 1; t += 2) lay(c, 0, s, s * xo, t * (zw - .75f) - .2f, y + .3f, t * (zw - .75f) + .2f, y + .7f, .22f);
        }
    }
    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
    /** Three round legs: painted upper tube, clamp, thin steel tube, foot with a spike plate. */
    static void tripod(RenderCtx c, float top, float r0, float r1, float thick, int rgb, boolean far) {
        for (int a = 60; a < 360; a += 120) {
            float sx = (float) Math.sin(Math.toRadians(a)), sz = (float) Math.cos(Math.toRadians(a));
            float mx = mix(r0, r1, .58f), my = mix(top, 1f, .58f);
            col(c, rgb); pipe(c, thick, far ? 6 : 8, sx * r0, top, sz * r0, sx * mx, my, sz * mx);
            col(c, STEEL); pipe(c, thick * .62f, far ? 4 : 6, sx * mx * .9f, my + .7f, sz * mx * .9f, sx * r1, .9f, sz * r1);
            col(c, IRON); cup(c, 1, 1, sx * r1, .3f, sz * r1, 1.45f, .6f, far ? 6 : 10);
            rod(c, 1, sx * r1, .9f, sz * r1, .8f, .5f, .7f, far ? 4 : 6);
            if (far) continue;
            col(c, BLACK); float ax = mix(r0, r1, .54f), ay = mix(top, 1f, .54f), bx = mix(r0, r1, .61f), by = mix(top, 1f, .61f);
            pipe(c, thick * 1.28f, 6, sx * ax, ay, sz * ax, sx * bx, by, sz * bx);
            col(c, STEEL); cup(c, 1, 1, sx * mx, my + thick * 1.6f, sz * mx, .3f, .9f, 6);                                            // clamp screw
            bolts(c, 1, sx * r1, .65f, sz * r1, 1.05f, 3, .16f, .2f);
            float qx = mix(r0, r1, .4f), qy = mix(top, 1f, .4f);
            col(c, STEEL); pipe(c, .24f, 4, 0, top * .5f, 0, sx * qx, qy, sz * qx);
            col(c, rgb); cup(c, 1, 1, sx * r0, top + .1f, sz * r0, thick * 1.25f, 1.1f, 8);
        }
    }
    /** Belt-fed light gun without a stock: feed cover with a rail, gas tube, vented hand guard, slotted flash hider. */
    private static void belted(RenderCtx c, float y, float rear, float tip, boolean far) {
        float f = rear + .5f * (tip - rear);
        col(c, IRON); prism(c, 2, rear + .6f, f, -1.05f, y - 1.9f, 1.05f, y - 1.9f, 1.35f, y - 1.5f, 1.35f, y + .7f, -1.35f, y + .7f, -1.35f, y - 1.5f);
        col(c, IRON2); prism(c, 0, -1.15f, 1.15f, rear + 1.5f, y + .7f, f, y + .7f, f, y + 1.15f, f - 1f, y + 1.85f, rear + 2.4f, y + 1.85f, rear + 1.5f, y + 1.3f);
        rail(c, 0, y + 1.85f, rear + 2.6f, f - 1.2f, .75f, far);
        col(c, BLACK); tube(c, 2, 0, y - .5f, rear + .35f, 1.05f, .7f, far ? 8 : 12);
        col(c, OD2); cut(c, 2, -1.1f, y - 2f, f, 1.1f, y - .45f, f + 4.2f, .35f);
        col(c, 0x3A3D42); rod(c, 2, 0, y, (f + tip - 2.4f) / 2, .6f, tip - 2.4f - f, far ? 6 : 10);
        hider(c, y, tip, 1f, 2.7f, far);
        if (far) return;
        col(c, STEEL); rod(c, 2, 0, y - 1.05f, (f + tip - 5f) / 2, .4f, tip - 5f - f, 6);
        col(c, IRON); cut(c, 2, -.55f, y - 1.6f, tip - 5.4f, .55f, y + .75f, tip - 4.2f, .2f);
        col(c, IRON).box(-.12f, y + .7f, tip - 5f, .12f, y + 1.9f, tip - 4.5f).box(-.4f, y + .7f, tip - 5.1f, -.25f, y + 2f, tip - 4.4f).box(.25f, y + .7f, tip - 5.1f, .4f, y + 2f, tip - 4.4f);   // front sight between ears
        col(c, 0x4A4E54).box(-.8f, y + .55f, f + .3f, .8f, y + .8f, f + 4.4f);                                                                                                    // heat shield
        for (int i = 0; i < 5; i++) { col(c, BLACK); lay(c, 1, 1, y + .8f, -.4f, f + .7f + i * .75f, .4f, f + 1.1f + i * .75f, .06f); }
        for (int s = -1; s <= 1; s += 2) { slots(c, 0, s, s * 1.1f, f + .6f, y - 1.5f, f + 3.6f, y - .7f, 2); col(c, BOLT); for (int i = 0; i < 4; i++) lay(c, 0, s, s * 1.35f, rear + 1.2f + i * (f - rear - 2f) / 3, y - 1.35f, rear + 1.5f + i * (f - rear - 2f) / 3, y - 1.05f, .1f); }
        col(c, 0x121315); lay(c, 0, 1, 1.35f, f - 4.6f, y - .5f, f - 2.2f, y + .4f, .08f);                                                                                        // ejection opening, cocking handle
        col(c, STEEL).box(1.35f, y + .05f, f - 6f, 2.3f, y + .4f, f - 5.6f);
        col(c, IRON2); cut(c, 2, -.55f, y - 3.1f, rear + 1.6f, .55f, y - 1.9f, rear + 3.6f, .2f);
        col(c, BLACK); pipe(c, .28f, 4, .5f, y + .5f, f + 1f, 1.7f, y + 1.8f, f + 1f, 1.7f, y + 1.8f, f + 3.8f);                                                                       // carrying handle
        col(c, IRON2).box(-2f, y - .1f, f - 4.6f, -1.3f, y + .5f, f - 1.9f);                                                                                                       // feed tray
    }

    // ------------------------------------------------------------------ light: small tripod, belt-fed light gun, 200-round box
    static void light(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 16.8f;
        tripod(c, 8.6f, 1.7f, 7.4f, .68f, OD, far);
        col(c, OD); rod(c, 1, 0, 6.4f, 0, 1.15f, 5.4f, far ? 8 : 12);
        col(c, STEEL); tube(c, 1, 0, 4.2f, 0, 1.4f, .8f, far ? 8 : 14); tube(c, 1, 0, 8.7f, 0, 2.3f, 1.4f, far ? 8 : 14);
        drive(c, 9.4f, 11.6f, 2.9f, OD, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        yoke(c, 11.6f, py, 2.8f, 3.6f, 1.9f, OD, far);
        col(c, STEEL).box(-4.3f, 11.7f, -1.6f, -3.6f, 12.2f, 1.6f).box(-7.6f, 11.3f, -1.6f, -4.2f, 11.7f, 1.6f);       // tray for the box
        can(c, -7.4f, 11.7f, -2.9f, -4.3f, 15.6f, 3.6f, OD2, far);
        belt(c, -5.8f, 15.5f, -5.2f, 18.6f, -1.9f, py + .25f, 2.5f, 2.5f, .24f, far);
        col(c, STEEL).box(3.6f, 16.4f, -.9f, 4.6f, 17f, .5f);
        sensor(c, 6f, 17.6f, -.4f, .8f, OD, far);
        col(c, OD); tube(c, 1, 6f, 19.2f, -1.2f, .5f, .7f, 8);
        lamp(c, be, off, 6f, 19.4f, -1.2f);
        if (!far) { col(c, BLACK); pipe(c, .26f, 5, 5.4f, 17.3f, -2.6f, 5.4f, 16.6f, -3.8f, 4.8f, 13.4f, -3.9f, 2.2f, 12f, -3f, 1f, 10.6f, -2.9f);
            pipe(c, .2f, 5, 6.6f, 17.3f, -2.6f, 6.6f, 15.6f, -3.6f, 4.2f, 15f, -2.6f, 3.7f, 15.4f, -1f); }
        c.push().rotate(0, pitch, 0, py, 0);
        c.push(); c.translate(0, 0, -kick(be, .35f));
        belted(c, py, -5f, 16f, far);
        flash(c, be, py, 16f, .9f);
        c.pop();
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ rifle: levelled cross base, 7.62 gun with a pierced barrel jacket, big side drum
    static void rifle(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 17.6f; final int G = 0x737B6A, G2 = 0x646C5B;
        c.push().rotate(1, 45, 0, 0, 0);
        for (int k = 0; k < 2; k++) {                                       // two crossed beams with flanges, one a hair lower
            float y = k * -.12f;
            c.push().rotate(1, 90 * k, 0, 0, 0);
            col(c, G); c.box(-8.8f, 1.5f + y, -.95f, 8.8f, 1.9f + y, .95f).box(-8.8f, 3.1f + y, -.95f, 8.8f, 3.5f + y, .95f);
            col(c, G2); c.box(-8.6f, 1.9f + y, -.45f, 8.6f, 3.1f + y, .45f);
            for (int s = -1; s <= 1; s += 2) {
                col(c, G); cut(c, 1, s * 9.4f - 1.2f, 1.3f + y, -1.2f, s * 9.4f + 1.2f, 3.7f + y, 1.2f, .4f);
                jack(c, s * 9.4f, 0, 1.7f, 5.2f, far);
                if (far) continue;
                col(c, STEEL); cup(c, 1, 1, s * 9.4f, 3.95f + y, 0, .8f, .5f, 8); pipe(c, .18f, 4, s * 9.4f - 1.1f, 5f, 0, s * 9.4f + 1.1f, 5f, 0);
                for (int t = -1; t <= 1; t += 2) { col(c, G); prism(c, 2, t * .3f - .15f, t * .3f + .15f, s * 2.6f, 3.2f, s * 5.6f, 3.2f, s * 2.6f, 7.4f); }     // web plates to the column
                for (int i = 1; i < 2; i++) { col(c, G); c.box(s * (5.8f + i) - .12f, 1.9f + y, -.8f, s * (5.8f + i) + .12f, 3.1f + y, .8f); }
            }
            c.pop();
        }
        c.pop();
        col(c, G); tube(c, 1, 0, 6.2f, 0, 3.3f, 2.5f, 6.4f, far ? 10 : 20);
        col(c, STEEL); tube(c, 1, 0, 3.7f, 0, 3.9f, .6f, far ? 10 : 20);
        if (!far) { bolts(c, 1, 0, 4.1f, 0, 3.55f, 12, .2f, .3f); col(c, G).box(-1.5f, 4.2f, 2f, 1.5f, 8.2f, 3.25f); door(c, 2, 1, 3.25f, -1.2f, 4.5f, 1.2f, 7.9f, G); }
        drive(c, 9.3f, 11.4f, 3.7f, G, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        yoke(c, 11.4f, py, 3f, 4f, 2.3f, G, far);
        // ammunition drum: ribbed shell, rims, cover with a hub, carried on a bracket
        final float dx = -8.6f, dy = 14.2f; int n = far ? 10 : 16;
        col(c, STEEL).box(-6.4f, 11.6f, -1.6f, -3.9f, 12.1f, 1.2f); bar(c, -4f, 12.6f, -.2f, -6.4f, 13.6f, -.2f, .4f);
        col(c, G2); tube(c, 2, dx, dy, -.8f, 2.9f, 5.6f, n);
        col(c, G); for (float z : new float[] {-3.7f, -1.9f, -.1f, 1.9f}) tube(c, 2, dx, dy, z, 3.12f, z < -3 || z > 1 ? .6f : .3f, n);
        if (!far) {
            col(c, SEAM); disc(c, 2, 1, dx, dy, 2.28f, 2.6f, n);
            col(c, G); disc(c, 2, 1, dx, dy, 2.4f, 2.4f, n); col(c, STEEL); cup(c, 2, 1, dx, dy, 2.55f, .9f, .5f, 10); col(c, BOLT); cup(c, 2, 1, dx, dy, 2.95f, .4f, .4f, 6);
            for (int i = 0; i < 6; i++) { double a = Math.PI * i / 3 + .3; col(c, STEEL); bar(c, dx + (float) Math.cos(a) * .8f, dy + (float) Math.sin(a) * .8f, 2.42f, dx + (float) Math.cos(a) * 2.2f, dy + (float) Math.sin(a) * 2.2f, 2.42f, .13f); }
            bolts(c, 2, dx, dy, 2.15f, 2.85f, 10, .14f, .2f);
            col(c, 0xC9A227); rod(c, 2, dx, dy, .9f, 2.96f, .5f, n);
            col(c, BLACK); grab(c, dx, dy + 3f, -1.6f, dx, dy + 3f, .4f, 0, .9f, 0, .2f);
        }
        chute(c, new float[] {dx + 1.8f, dy + 2.4f, 1.3f}, new float[] {-4.8f, 20.4f, 1.3f}, new float[] {-1.7f, py + .5f, 1.3f}, .8f, 9, far);
        col(c, STEEL).box(4f, 17f, -1.6f, 5.2f, 17.7f, 0f);
        sensor(c, 6.7f, 18.1f, -1f, .9f, G, far);
        lamp(c, be, off, 6.7f, 19.6f, -2f);
        if (!far) { col(c, BLACK); pipe(c, .28f, 5, 6f, 17.7f, -3.5f, 6f, 16.8f, -4.8f, 5.4f, 13f, -4.8f, 2.6f, 11.8f, -4f, 1f, 10.4f, -3.6f); }
        c.push().rotate(0, pitch, 0, py, 0);
        c.push(); c.translate(0, 0, -kick(be, .4f));
        col(c, IRON); prism(c, 2, -5.2f, 5f, -1.35f, py - 2.1f, 1.35f, py - 2.1f, 1.6f, py - 1.8f, 1.6f, py + .9f, -1.6f, py + .9f, -1.6f, py - 1.8f);
        col(c, IRON2); prism(c, 0, -1.4f, 1.4f, -3.4f, py + .9f, 4.6f, py + .9f, 4.6f, py + 1.5f, 3.4f, py + 2.3f, -2.4f, py + 2.3f, -3.4f, py + 1.6f);
        rail(c, 0, py + 2.3f, -2.2f, 3.2f, .85f, far);
        col(c, BLACK); tube(c, 2, 0, py - .4f, -5.8f, 1.1f, 1.2f, far ? 8 : 14);
        col(c, 0x3A3D42); rod(c, 2, 0, py, 10.4f, .72f, 11f, far ? 6 : 10);
        hider(c, py, 17.9f, 1.1f, 2.4f, far);
        col(c, 0x4A4E54); if (far) tube(c, 2, 0, py, 9.2f, 1.45f, 8.4f, 8); else {
            rod(c, 2, 0, py, 9.2f, 1.45f, 8.4f, 12);                                                          // pierced jacket: rows of slots all round
            col(c, 0x141517); for (int i = 0; i < 4; i++) for (int k = 0; k < 6; k++) slit(c, 0, py, 1.4f, Math.PI * k / 3 + Math.PI / 6, .3f, 5.8f + i * 1.9f, 7f + i * 1.9f);
            col(c, STEEL); cup(c, 2, 1, 0, py, 5.2f, 1.7f, .7f, 12); cup(c, 2, 1, 0, py, 13.4f, 1.6f, .5f, 12);
            rod(c, 2, 0, py - 1.75f, 9f, .42f, 8f, 6); col(c, IRON).box(-.5f, py - 2.2f, 12.4f, .5f, py - .7f, 13.6f);                 // gas tube and block
            for (int s = -1; s <= 1; s += 2) { panel(c, 0, s, s * 1.6f, -4.4f, py - 1.5f, -1.4f, py + .4f, IRON2, true); col(c, BOLT); for (int i = 0; i < 3; i++) lay(c, 0, s, s * 1.6f, 1.4f + i * 1.4f, py - 1.6f, 1.75f + i * 1.4f, py - 1.25f, .1f); }
            col(c, 0x121315); lay(c, 0, 1, 1.6f, 1.2f, py - .7f, 4f, py + .4f, .08f);
            col(c, STEEL).box(1.6f, py + .4f, -.6f, 2.6f, py + .75f, -.2f);
            col(c, IRON2).box(-2.3f, py, .2f, -1.5f, py + .8f, 3.2f);
        }
        flash(c, be, py, 17.9f, 1.1f);
        c.pop();
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ heavy: bolted deck, round armoured column, two armour plates, heavy machine gun, two boxes
    static void heavy(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 19.2f;
        col(c, STEEL); cut(c, 1, -8f, 0, -8f, 8f, 1.1f, 8f, 1.6f);
        col(c, OD); cut(c, 1, -7.2f, 1.1f, -7.2f, 7.2f, 1.9f, 7.2f, 1.5f);
        if (!far) for (int s = -1; s <= 1; s += 2) {
            haz(c).box(-4.6f, .2f, s * 7.9f, 4.6f, .95f, s * 8.1f).box(s * 7.9f, .2f, -4.6f, s * 8.1f, .95f, 4.6f);
            for (int t = -1; t <= 1; t += 2) { col(c, STEEL); cup(c, 1, 1, 5.7f * s, 2.05f, 5.7f * t, 1.15f, .3f, 10); col(c, BOLT); cup(c, 1, 1, 5.7f * s, 2.5f, 5.7f * t, .72f, .6f, 6); cup(c, 1, 1, 5.7f * s, 3f, 5.7f * t, .3f, .6f, 5); }
            for (int t = -1; t <= 1; t += 2) { col(c, OD2); c.push().rotate(1, 45 * t, 0, 0, 0); prism(c, 2, -.25f, .25f, s * 4f, 1.8f, s * 6.6f, 1.8f, s * 4f, 6.2f); c.pop(); }
        }
        col(c, OD); rod(c, 1, 0, 6f, 0, 5f, 4.1f, 8.2f, far ? 10 : 16);
        col(c, STEEL); cup(c, 1, 1, 0, 2.15f, 0, 5.5f, .5f, far ? 10 : 16);
        if (!far) {
            bolts(c, 1, 0, 2.5f, 0, 5.2f, 12, .2f, .25f);
            col(c, OD).box(-2.2f, 3f, 2.8f, 2.2f, 8.6f, 4.9f); door(c, 2, 1, 4.9f, -1.8f, 3.4f, 1.8f, 8.2f, OD);
            slots(c, 2, 1, 5.2f, -1f, 6.4f, 1f, 7.8f, 4);
            col(c, STEEL); tube(c, 0, -3.5f, 8.6f, -2.2f, .52f, .7f, 8); tube(c, 0, -3.9f, 8f, -1.4f, .44f, .7f, 8);
            col(c, BLACK); pipe(c, .34f, 6, -2.6f, 8.6f, -2.2f, -4.6f, 8.3f, -2.6f, -6.1f, 5.4f, -2.8f, -6.3f, 2.2f, -2.8f); pipe(c, .26f, 5, -2.9f, 8f, -1.4f, -4.7f, 7.5f, -1.6f, -5.7f, 5.2f, -1.6f, -5.8f, 2.2f, -1.6f);
            col(c, STEEL).box(-6.9f, 1.8f, -3.4f, -5.2f, 2.7f, -1f);
        }
        drive(c, 10f, 11.7f, 5.2f, OD, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        yoke(c, 11.7f, py, 3.5f, 4.9f, 3f, OD, far);
        for (int s = -1; s <= 1; s += 2) {          // armour: thick plates leaning back, cut corners, welded edge, sight block, bolted brackets
            c.push(); c.translate(s * 5.9f, 12f, 6.6f); c.rotate(1, s * 14f, 0, 0, 0); c.rotate(0, -14f, 0, 0, 0);
            col(c, OD); prism(c, 2, -.45f, .45f, -s * 2.3f, 0, s * 1.5f, 0, s * 2.5f, 1.4f, s * 2.5f, 8.4f, s * .9f, 11.2f, -s * 1.5f, 11.2f, -s * 2.3f, 10f);
            if (!far) {
                col(c, OD2); prism(c, 2, .4f, .62f, -s * 1.6f, .8f, s * 1.1f, .8f, s * 1.8f, 1.7f, s * 1.8f, 6.6f, -s * 1.6f, 6.6f);
                col(c, SEAM).box(-1.3f, 7.8f, .4f, 1.3f, 9.2f, .6f, 63 - 4); m(c, "glass", 0xFF42666C).box(-1.05f, 8f, .5f, 1.05f, 9f, .68f, 63 - 4);
                col(c, OD).box(-1.5f, 9.2f, .4f, 1.5f, 9.5f, 1.1f);
                col(c, BOLT); for (int i = 0; i < 6; i++) { float x = i % 2 == 0 ? -1.3f : 1.3f, y = 1.6f + (i / 2) * 2.1f; c.box(x - .22f, y - .22f, .6f, x + .22f, y + .22f, .84f, 63 - 4); }
                haz(c).box(-1.5f, .9f, .6f, 1.1f, 1.4f, .72f, 63 - 4);
            }
            c.pop();
            col(c, STEEL); bar(c, s * 4.4f, 13.4f, 2.4f, s * 5.4f, 13.4f, 5.9f, .45f); bar(c, s * 4.4f, 18.4f, .9f, s * 5.4f, 18.4f, 4.7f, .4f);
        }
        for (int s = -1; s <= 1; s += 2) {
            col(c, STEEL).box(s * 4.8f, 11.8f, -5f, s * 9.6f, 12.3f, 1.2f);
            can(c, s * 5.7f, 12.3f, -5.2f, s * 9.6f, 17.8f, 1.4f, OD2, far);
            belt(c, s * 7f, 17.6f, s * 6f, 24.4f, s * 2.2f, py + .7f, -1.6f, 4.4f, .36f, far);
        }
        col(c, OD); tube(c, 1, -4.4f, 21.7f, -1f, .9f, 2.2f, 10); col(c, STEEL); tube(c, 1, -4.4f, 22.6f, -1f, 1.15f, .4f, 10);
        sensor(c, -4.4f, 24.3f, -.8f, 1f, OD, far);
        lamp(c, be, off, 4.2f, 20.6f, -.4f);
        if (!far) { col(c, STEEL); tube(c, 2, -4.1f, 12.2f, -1.65f, .46f, .6f, 8); col(c, BLACK); pipe(c, .3f, 5, -5.2f, 23.9f, -3.5f, -5.2f, 23f, -4.8f, -4.7f, 18f, -5.4f, -4.4f, 13.4f, -4.0f, -4.1f, 12.2f, -1.2f); }
        c.push().rotate(0, pitch, 0, py, 0);
        c.push(); c.translate(0, 0, -kick(be, .5f));
        heavyGun(c, py, 18.2f, far);
        flash(c, be, py, 18.2f, 1.4f);
        c.pop();
        c.pop();
        c.pop();
    }
    /** Heavy machine gun: slab-sided receiver with riveted plates, pierced barrel support, thick barrel, flared muzzle, two recoil cylinders. */
    private static void heavyGun(RenderCtx c, float y, float tip, boolean far) {
        col(c, IRON); cut(c, 2, -1.75f, y - 2.7f, -6.4f, 1.75f, y + 1.4f, 5f, .25f);
        col(c, IRON2); prism(c, 0, -1.55f, 1.55f, -5.2f, y + 1.4f, 4.6f, y + 1.4f, 4.6f, y + 1.9f, 3.4f, y + 2.6f, -4f, y + 2.6f, -5.2f, y + 2f);
        col(c, 0x4A4E54); cut(c, 2, -1.95f, y - 2.9f, -7.1f, 1.95f, y + 1.7f, -6.4f, .5f);
        col(c, 0x3A3D42); rod(c, 2, 0, y, 13.6f, 1.05f, 6.4f, far ? 8 : 12);
        if (far) { col(c, 0x4A4E54); tube(c, 2, 0, y, 7.9f, 1.9f, 5.8f, 8); tube(c, 2, 0, y, tip - 1.1f, 1.2f, 1.9f, 2.2f, 8); bore(c, y, tip, 1f); return; }
        col(c, 0x4A4E54); rod(c, 2, 0, y, 7.9f, 1.95f, 5.8f, 12);
        col(c, 0x121315); for (int i = 0; i < 4; i++) for (int k = 0; k < 6; k++) slit(c, 0, y, 1.93f, Math.PI * k / 3 + (i % 2) * Math.PI / 6, .36f, 5.8f + i * 1.25f, 6.6f + i * 1.25f);
        col(c, STEEL); cup(c, 2, 1, 0, y, 5.2f, 2.3f, .7f, 14); cup(c, 2, 1, 0, y, 10.8f, 2.05f, .5f, 12);
        col(c, 0x43474D); tube(c, 2, 0, y, tip - 3.2f, 1.45f, 1f, 12);
        rod(c, 2, 0, y, tip - 1.9f, 1.1f, 1.5f, 1.6f, 12); mouth(c, 0, y, tip, 1.95f, 1f, 1.2f, 0x3A3D42, 12);
        col(c, 0x121315); for (int i = 0; i < 6; i++) slit(c, 0, y, 1.32f, Math.PI * i / 3, .28f, tip - 2.3f, tip - 1.5f);
        for (int s = -1; s <= 1; s += 2) {
            col(c, STEEL); tube(c, 2, s * 2.3f, y - 1.9f, 2.6f, .6f, 6f, 8); col(c, BOLT); rod(c, 2, s * 2.3f, y - 1.9f, 6.4f, .28f, 1.8f, 6);
            col(c, IRON2).box(s * 1.7f, y - 2.5f, 1f, s * 2.6f, y - 1.3f, 2f).box(s * 1.7f, y - 2.5f, 7f, s * 2.6f, y - 1.3f, 7.5f).box(s * .9f, y - 2.4f, 7f, s * 1.8f, y - 1.6f, 7.5f);
            panel(c, 0, s, s * 1.75f, -5.4f, y - 1.9f, -1.8f, y + .7f, IRON2, true);
            col(c, BOLT); for (int i = 0; i < 6; i++) lay(c, 0, s, s * 1.75f, -1f + (i % 3) * 1.9f, i < 3 ? y - 1f : y + .7f, -.7f + (i % 3) * 1.9f, i < 3 ? y - .7f : y + 1f, .1f);
            col(c, 0x6A6F76); lay(c, 0, s, s * 1.75f, -.6f, y + .1f, 3.2f, y + .5f, .5f);
        }
        col(c, STEEL).box(1.75f, y - .5f, -3.2f, 3.1f, y - .1f, -2.7f); col(c, BLACK); tube(c, 0, 3.4f, y - .3f, -2.95f, .4f, .9f, 8);            // cocking handle
        col(c, BLACK); tube(c, 2, 0, y - .4f, -7.4f, 1f, .7f, 12); col(c, STEEL); tube(c, 2, 0, y - .4f, -7.8f, .5f, .3f, 8);
        rail(c, 0, y + 2.6f, -3.6f, 3f, .9f, false);
    }

    // ------------------------------------------------------------------ .50: tall wide tripod, long fluted barrel with an arrow brake, big sight
    static void sniper(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 20f;
        tripod(c, 12.2f, 1.8f, 10f, .8f, FDE, far);
        col(c, IRON); tube(c, 1, 0, 9f, 0, 1.1f, 7.6f, far ? 8 : 14);
        col(c, STEEL); tube(c, 1, 0, 6.2f, 0, 1.45f, .9f, far ? 8 : 14);
        col(c, FDE2); tube(c, 1, 0, 12.1f, 0, 2.4f, 1.8f, far ? 8 : 14);
        if (!far) { col(c, BLACK); tube(c, 1, 0, 4.7f, 0, .9f, 1f, 1f, 10); col(c, STEEL); pipe(c, .2f, 5, 0, 8.2f, 0, 2.6f, 8.2f, 0); col(c, BLACK); tube(c, 1, 2.6f, 7.8f, 0, .3f, 1.1f, 6); }     // crank and hook weight
        drive(c, 12.9f, 14.9f, 2.9f, FDE, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        yoke(c, 14.9f, py, 2.7f, 3.6f, 1.9f, FDE, far);
        col(c, STEEL).box(-7.5f, 13.4f, -5f, -4.4f, 13.8f, -.9f); bar(c, -3.6f, 15.3f, -1.2f, -5f, 13.6f, -1.6f, .4f);
        can(c, -7.6f, 13.8f, -5.4f, -4.4f, 18.6f, -.4f, FDE2, far);
        belt(c, -5.8f, 18.5f, -5.4f, 21.4f, -2f, py + .3f, -3.2f, 3.9f, .33f, far);
        col(c, FDE); soft(c, 3.7f, 15.8f, -3.4f, 6.6f, 18.8f, .2f, .4f);                                       // control box
        if (!far) { panel(c, 0, 1, 6.6f, -2.8f, 16.3f, -.4f, 18.2f, FDE2, true); slots(c, 2, 1, .2f, 4.4f, 16.4f, 5.9f, 18f, 4);
            col(c, BLACK); pipe(c, .28f, 5, 5.2f, 16.4f, -3.4f, 5.2f, 16f, -4.4f, 4.2f, 12.6f, -4.2f, 1.8f, 10.6f, -2.2f, .6f, 9.6f, -.9f); }
        lamp(c, be, off, 5.2f, 18.8f, -1.9f);
        c.push().rotate(0, pitch, 0, py, 0);
        c.push(); c.translate(0, 0, -kick(be, .7f));
        col(c, FDE); prism(c, 2, -7.6f, 5.4f, -1.25f, py - .9f, 1.25f, py - .9f, 1.55f, py - .5f, 1.55f, py + 1.1f, 1.1f, py + 1.7f, -1.1f, py + 1.7f, -1.55f, py + 1.1f, -1.55f, py - .5f);
        col(c, FDE2); cut(c, 2, -1.1f, py - 2f, -7.2f, 1.1f, py - .9f, 4.2f, .3f);
        col(c, BLACK); cut(c, 2, -1.3f, py - 1.9f, -8.8f, 1.3f, py + 1.4f, -7.6f, .5f);
        col(c, IRON); prism(c, 0, -.8f, .8f, -1.4f, py - 2f, 2f, py - 2f, 2.3f, py - 4.4f, -.9f, py - 4.1f);        // magazine
        rail(c, 0, py + 1.7f, -5.6f, 5f, .8f, far);
        col(c, 0x3A3D42); rod(c, 2, 0, py, 13f, .78f, 15.4f, far ? 6 : 10);
        // arrow-shaped brake: two swept chambers stopping clear of the muzzle ring
        for (int k = 0; k < 2; k++) { float z = 20.0f + k * 1.45f; col(c, IRON); prism(c, 1, py - .85f, py + .85f, -.8f, z, .8f, z, 2.1f, z - .85f, 2.1f, z + .1f, .8f, z + 1.3f, -.8f, z + 1.3f, -2.1f, z + .1f, -2.1f, z - .85f);
            if (!far) for (int s = -1; s <= 1; s += 2) { col(c, 0x101113); lay(c, 0, s, s * 2.1f, z - .72f, py - .55f, z - .05f, py + .55f, .06f); } }
        mouth(c, 0, py, 23.6f, .86f, .48f, .95f, IRON, far ? 8 : 12);
        if (!far) {
            col(c, 0x17181B); for (int i = 0; i < 5; i++) slit(c, 0, py, .76f, 2 * Math.PI * i / 5 + .5, .17f, 9f, 18.4f);     // flutes
            col(c, STEEL); tube(c, 2, 0, py, 6.4f, 1.15f, 2f, 14); tube(c, 2, 0, py, 8f, 1f, .5f, 14);
            col(c, 0x121315); lay(c, 0, 1, 1.55f, -1.6f, py - .1f, 1.8f, py + .8f, .08f); col(c, STEEL).box(1.55f, py + .3f, -3f, 2.7f, py + .7f, -2.5f);
            for (int s = -1; s <= 1; s += 2) { slots(c, 0, s, s * 1.55f, 2.6f, py - .3f, 5f, py + .9f, 3); col(c, BOLT); for (int i = 0; i < 4; i++) lay(c, 0, s, s * 1.55f, -7f + i * 1.3f, py - .4f, -6.7f + i * 1.3f, py - .1f, .1f); }
            for (int i = 0; i < 2; i++) { float z = -3.4f + i * 4f; col(c, IRON2); cut(c, 2, -.8f, py + 1.9f, z, .8f, py + 3.2f, z + .9f, .2f); tube(c, 2, 0, py + 4.1f, z + .45f, 1.35f, .9f, 10); }     // rings
        } else col(c, IRON2).box(-.7f, py + 1.7f, -3f, .7f, py + 3.2f, 1.4f);
        col(c, 0x26282C); rod(c, 2, 0, py + 4.1f, -1f, 1.08f, 7f, far ? 8 : 12); rod(c, 2, 0, py + 4.1f, 3.4f, 1.08f, 1.6f, 1.8f, far ? 8 : 12); cup(c, 2, 1, 0, py + 4.1f, 5f, 1.6f, 1.6f, far ? 8 : 12); tube(c, 2, 0, py + 4.1f, -5f, 1.35f, 1.4f, far ? 8 : 12);
        lens(c, 0, py + 4.1f, 5.8f, 1.35f, BLUE, far);
        if (!far) { col(c, 0x33363B); tube(c, 1, 0, py + 5.5f, -1.2f, .62f, 1f, 10); tube(c, 0, 1.4f, py + 4.1f, -1.2f, .62f, 1f, 10); tube(c, 0, -1.3f, py + 4.1f, -1.2f, .55f, .8f, 10);
            col(c, 0x101113); tube(c, 2, 0, py + 4.1f, -5.75f, 1f, .15f, 10);
            sensor(c, 2.9f, py + 2.9f, 1.6f, .5f, FDE2, false); col(c, STEEL).box(.6f, py + 2f, 1f, 2.4f, py + 2.4f, 2f); }                              // range finder on the rail
        flash(c, be, py, 23.6f, 1.6f);
        c.pop();
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ 043: the two gun turrets are drawn by GunModels, which knows nothing of blocks (ships use it too)
    static void bofors(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 24f;
        net.indcomplex.sentry.GunFit fit = be.fit();
        c.push();
        if (fit == net.indcomplex.sentry.GunFit.RAISED) { GunModels.post(c, 16f, far); c.translate(0, 16f, 0); }
        if (fit == net.indcomplex.sentry.GunFit.SMALL) { GunModels.post(c, py * (1 - GunModels.SMALL), far); c.translate(0, py * (1 - GunModels.SMALL), 0); c.scale(GunModels.SMALL); }
        GunModels.fifty(c, yaw, pitch, GunModels.back(be.kick(), 7f, 3.6f), lampState(be, off), far);
        c.pop();
    }
    static void five(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 42f;
        GunModels.pad(c, far);
        GunModels.five(c, yaw, pitch, GunModels.back(be.kick(), 18f, 15f), lampState(be, off), far);
    }
    private static int lampState(SentryBE be, boolean off) { return off ? 0 : be.noAmmo || be.engaged ? 1 : 2; }

    // ------------------------------------------------------------------ C-RAM, land version: sand-coloured skid with levelling jacks, white mount, drum under the six barrels, radar dome, camera on the side
    private static final int SAND = 0xA8966F, SAND2 = 0x927F5B, WHT = 0xDADEDC, WHT2 = 0xC4C9C8, DOME = 0xF0F3F2;

    static void cram(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 23.2f, rz = -8.2f;        // housing set back so the raised barrels pass in front of it
        final int n = far ? 12 : 24;
        // skid: two deep beams, cross beams, chequer deck, fork pockets, four jacks on arms
        for (int s = -1; s <= 1; s += 2) {
            col(c, SAND); c.box(s * 7.6f, .5f, -12f, s * 9.6f, .9f, 12f).box(s * 7.6f, 2.4f, -12f, s * 9.6f, 2.8f, 12f);
            col(c, SAND2); c.box(s * 8.3f, .9f, -11.9f, s * 8.9f, 2.4f, 11.9f);
            col(c, SAND); cut(c, 0, -7.6f, .6f, s * 11.3f - .7f, 7.6f, 2.7f, s * 11.3f + .7f, .25f);
            for (int t = -1; t <= 1; t += 2) {
                col(c, SAND); cut(c, 0, s * 8.8f, 1f, t * 9.6f - .8f, s * 12.6f, 2.5f, t * 9.6f + .8f, .25f);
                rod(c, 1, s * 11.8f, 2.6f, t * 9.6f, 1.05f, 3.6f, far ? 8 : 12);
                jack(c, s * 11.8f, t * 9.6f, 2.1f, 5.2f, far);
                if (far) continue;
                col(c, STEEL); cup(c, 1, 1, s * 11.8f, 4.4f, t * 9.6f, 1.2f, .4f, 12); cup(c, 1, 1, s * 11.8f, 5.2f, t * 9.6f, .6f, .4f, 6);
                col(c, 0x141517); lay(c, 2, s, s * 12f, t * 3.4f - 1.5f, 1.05f, t * 3.4f + 1.5f, 2.2f, .06f);                            // fork pockets
                for (int i = 0; i < 3; i++) { col(c, SAND); c.box(s * 7.8f, .9f, t * (1.4f + i * 2.6f) - .12f, s * 9.4f, 2.4f, t * (1.4f + i * 2.6f) + .12f, 63 - 3 - (s > 0 ? 16 : 32)); }
                col(c, STEEL); hollow(c, 0, s * 9.75f, 1.65f, t * 5.6f, .8f, .45f, .3f, 10);                                              // lifting eyes
            }
        }
        col(c, 0x74777A); c.box(-7.7f, 2.3f, -10.7f, 7.7f, 2.65f, 10.7f);
        if (!far) {
            grating(c).box(-7.4f, 2.6f, 9.4f, 7.4f, 2.8f, 10.6f).box(-7.4f, 2.6f, -10.6f, 7.4f, 2.8f, -9.4f);
            haz(c).box(-7.5f, 2f, 11.95f, 7.5f, 2.5f, 12.08f).box(-7.5f, 2f, -12.08f, 7.5f, 2.5f, -11.95f);
            // power and data plugs with hoses at the back
            col(c, SAND2); soft(c, 4.2f, 2.7f, -11.8f, 7.4f, 4.4f, -10f, .3f);
            for (int i = 0; i < 3; i++) { col(c, STEEL); tube(c, 2, 4.9f + i * .95f, 3.4f, -11.9f, .36f, .5f, 8); col(c, i == 1 ? 0x7A2A24 : BLACK); pipe(c, .26f, 5, 4.9f + i * .95f, 3.4f, -12f, 4.9f + i * .95f, 3f, -12.8f, 5.2f + i * .95f, .3f, -13f, 7.4f + i * .5f, .3f, -13.4f + i * .3f); }
        }
        // barbette and turning ring
        col(c, WHT2); cup(c, 1, 1, 0, 3.25f, 0, 9.3f, 1.2f, n);
        col(c, SEAM); rod(c, 1, 0, 4f, 0, 8.5f, .5f, n);
        if (!far) bolts(c, 1, 0, 3.95f, 0, 8.95f, 16, .22f, .25f);
        c.push().rotate(1, -yaw, 0, 0, 0);
        col(c, WHT); rod(c, 1, 0, 4.7f, 0, 9f, 1.2f, n); rod(c, 1, 0, 5.8f, 0, 9f, 8.6f, 1f, n); col(c, WHT2); cup(c, 1, 1, 0, 6.4f, 0, 8.4f, .4f, n);
        if (!far) for (int i = 0; i < 8; i++) { double a = Math.PI * i / 4; float x = (float) Math.cos(a) * 9f, z = (float) Math.sin(a) * 9f; col(c, SEAM); c.box(x - .14f, 4.3f, z - .14f, x + .14f, 5.2f, z + .14f); }
        // the two side supports: cut from the real outline, slanted front, big round bearing covers
        for (int s = -1; s <= 1; s += 2) {
            col(c, WHT); prism(c, 0, s * 5.9f, s * 8.6f, -7.6f, 6.5f, 5.4f, 6.5f, 5.4f, 8.4f, 2.9f, 18.6f, 2.9f, 25.6f, 1.6f, 27.4f, -7.6f, 27.4f);
            hub(c, s * 8.6f, py, 0, 2.5f, WHT2, far);
            if (far) { col(c, WHT2); lay(c, 0, s, s * 8.6f, -6.8f, 8f, 1.6f, 17.4f, .3f); continue; }
            door(c, 0, s, s * 8.6f, -6.6f, 8f, -.6f, 14.6f, WHT);
            panel(c, 0, s, s * 8.6f, .3f, 8f, 2.8f, 14.6f, WHT, true);
            panel(c, 0, s, s * 8.6f, -6.6f, 15.6f, 1.6f, 18.6f, WHT, true);
            slots(c, 0, s, s * 8.92f, -5.8f, 16.1f, -2.8f, 18.1f, 5);
            panel(c, 0, s, s * 8.6f, -6.9f, 19.8f, -3.4f, 26.4f, WHT, true);
            col(c, 0x9B2F27); lay(c, 0, s, s * 8.92f, -.9f, 16.6f, .8f, 17.6f, .05f); col(c, 0xF0F0EC); lay(c, 0, s, s * 8.92f, -.6f, 17f, .5f, 17.2f, .1f);               // red warning plate
            col(c, BOLT); for (int i = 0; i < 5; i++) lay(c, 0, s, s * 8.6f, -6.8f + i * 2.8f, 6.8f, -6.4f + i * 2.8f, 7.2f, .25f);
            col(c, WHT2); lay(c, 2, 1, 2.9f, s * 7.25f - 1f, 19.4f, s * 7.25f + 1f, 24.6f, .2f);
            col(c, STEEL); grab(c, s * 7.2f, 27.3f, .6f, s * 7.2f, 27.3f, -1f, 0, .9f, 0, .2f);
        }
        // back: equipment cabinet between the supports, two doors, steps
        col(c, WHT); cut(c, 1, -6f, 6.5f, -9.3f, 6f, 27.4f, -6.3f, .6f);
        if (!far) {
            door(c, 2, -1, -9.3f, -4.9f, 8f, -.4f, 16.8f, WHT); door(c, 2, -1, -9.3f, .6f, 8f, 5f, 16.8f, WHT);
            panel(c, 2, -1, -9.3f, -4.9f, 18.2f, 5f, 25.8f, WHT, true); slots(c, 2, -1, -9.62f, -3.8f, 19.4f, .2f, 24.4f, 9);
            for (int i = 0; i < 3; i++) { col(c, STEEL); tube(c, 2, 2f + i * 1f, 20f, -9.7f, .4f, .5f, 8); }
            col(c, BLACK); pipe(c, .3f, 5, 2f, 20f, -9.8f, 2f, 19.4f, -10.6f, 5.6f, 18f, -10.6f, 6.6f, 14f, -9.2f, 6.8f, 7f, -8.2f); pipe(c, .3f, 5, 3f, 20f, -9.8f, 3f, 19.8f, -10.9f, 6.2f, 18.6f, -10.9f, 7.4f, 14f, -9f, 7.6f, 7f, -8.2f);
        }
        // electronics box on the right with cooling ribs
        col(c, WHT); soft(c, -12f, 9.4f, -7.4f, -8.7f, 18.4f, -.4f, .5f);
        if (!far) {
            for (int i = 0; i < 8; i++) { col(c, WHT2); c.box(-12.5f, 10.4f, -6.7f + i * .8f, -11.9f, 17.2f, -6.45f + i * .8f, 63 - 32); }
            door(c, 2, 1, -.4f, -11.4f, 10f, -9.2f, 17.4f, WHT);
            col(c, STEEL); for (int i = 0; i < 2; i++) tube(c, 1, -10.9f + i * 1.1f, 9.2f, -3.4f, .38f, .5f, 8);
            col(c, BLACK); pipe(c, .28f, 5, -10.9f, 9.2f, -3.4f, -10.9f, 8f, -3.4f, -9.6f, 7f, -3.4f, -8.4f, 7f, -3.4f); pipe(c, .28f, 5, -9.8f, 9.2f, -3.4f, -9.8f, 8.4f, -3.4f, -9.2f, 7.6f, -3.6f, -8.4f, 7.6f, -3.6f);
        }
        // ammunition drum under the gun, its round cover looks ahead
        final float dy = 12.4f;
        col(c, 0x6F747A); tube(c, 2, 0, dy, -1.4f, 4.7f, 8.4f, n);
        col(c, WHT2); tube(c, 2, 0, dy, 2.6f, 5.2f, 1f, n);
        if (far) { col(c, WHT); tube(c, 2, 0, dy, 3.2f, 4.4f, .4f, n); }
        else {
            col(c, 0x4B4F55); for (int i = 0; i < 3; i++) rod(c, 2, 0, dy, -4.6f + i * 2.2f, 4.85f, .5f, n);
            col(c, SEAM); disc(c, 2, 1, 0, dy, 3.2f, 4.5f, n); col(c, WHT); cup(c, 2, 1, 0, dy, 3.3f, 4.25f, .3f, n);
            bolts(c, 2, 0, dy, 3.15f, 4.85f, 16, .2f, .25f);
            for (int i = 0; i < 8; i++) { double a = Math.PI * i / 4 + .2; float x = (float) Math.cos(a), y = (float) Math.sin(a); col(c, WHT2); bar(c, x * 1.4f, dy + y * 1.4f, 3.45f, x * 4f, dy + y * 4f, 3.45f, .2f); }
            col(c, STEEL); tube(c, 2, 0, dy, 3.6f, 1.5f, .5f, 14); col(c, 0x3A3D42); tube(c, 2, 0, dy, 4f, .8f, .5f, 6);
            bolts(c, 2, 0, dy, 3.9f, 1.18f, 6, .13f, .2f);
            for (int s = -1; s <= 1; s += 2) { col(c, WHT); prism(c, 2, -4.8f, 2f, s * 5.9f, 6.5f, s * 1.6f, 6.5f, s * 3.6f, 8.6f, s * 5.9f, 11f); }      // saddle
        }
        for (int s = -1; s <= 1; s += 2) chute(c, new float[] {s * 3.6f, dy + 3.8f, .9f}, new float[] {s * 5.4f, 19f, .9f}, new float[] {s * 4.1f, py - 1.4f, -.4f}, s > 0 ? 1.15f : .85f, 6, far);     // feed and return
        // roof, collar and dome
        col(c, WHT); prism(c, 1, 27.4f, 29.5f, -8.7f, -3f, -7f, -1.7f, 7f, -1.7f, 8.7f, -3f, 8.7f, -11.4f, 6f, -14f, -6f, -14f, -8.7f, -11.4f);
        col(c, WHT2); cup(c, 1, 1, 0, 29.8f, rz, 6.5f, .7f, n);
        col(c, SEAM); rod(c, 1, 0, 30.3f, rz, 6.05f, .5f, n);
        col(c, WHT2); tube(c, 1, 0, 30.9f, rz, 6.4f, .8f, n);
        col(c, DOME); rod(c, 1, 0, 37f, rz, 6.15f, 11.6f, n);
        c.push().translate(0, 0, rz);
        float[][] dome = far ? new float[][] {{42.8f, 6.15f}, {46.4f, 5.1f}, {48.9f, 2.9f}, {49.8f, 0f}} : new float[][] {{42.8f, 6.15f}, {44.4f, 5.98f}, {46f, 5.42f}, {47.4f, 4.5f}, {48.6f, 3.25f}, {49.4f, 1.8f}, {49.8f, 0f}};
        for (int i = 0; i + 1 < dome.length; i++) c.arc(dome[i][0], dome[i][1], dome[i + 1][0], dome[i + 1][1], n, 0, n);
        c.pop();
        if (!far) {
            bolts(c, 1, 0, 31.35f, rz, 6.22f, 16, .16f, .3f);
            col(c, 0xB4B9BA); rod(c, 1, 0, 36.6f, rz, 6.2f, .14f, n); tube(c, 1, 0, 42.6f, rz, 6.32f, .5f, n);                                          // joints of the dome shells
            bolts(c, 1, 0, 42.6f, rz, 6.32f, 12, .15f, .3f);
            for (int s = -1; s <= 1; s += 2) { col(c, 0xB4B9BA); c.box(s * 6.02f, 31.3f, rz - .12f, s * 6.24f, 42.4f, rz + .12f); col(c, STEEL); hollow(c, 0, s * 6.5f, 41.6f, rz, .7f, .4f, .3f, 10); }
            panel(c, 2, 1, rz + 6.02f, -1.9f, 32.4f, 1.9f, 35.6f, DOME, true);
            panel(c, 2, -1, rz - 6.02f, -2f, 32f, 2f, 40.6f, DOME, true); col(c, STEEL); lay(c, 2, -1, rz - 6.34f, 1.2f, 35.6f, 1.6f, 37.2f, .3f);
            col(c, WHT2); for (int s = -1; s <= 1; s += 2) panel(c, 2, 1, -1.7f, s * 4.2f - 1.8f, 27.8f, s * 4.2f + 1.8f, 29.1f, WHT, true);
            col(c, STEEL); tube(c, 1, 7.6f, 33.6f, -10f, .2f, 8.6f, 6); tube(c, 1, 7.6f, 29.9f, -10f, .5f, 1f, 8); col(c, BLACK); tube(c, 1, 7.6f, 38f, -10f, .35f, .5f, 6);
        }
        // camera turret on the left arm: round body, wide hood, big and small eye
        col(c, WHT); prism(c, 2, -4.6f, -1.6f, 8.5f, 25f, 11.6f, 27.6f, 11.6f, 28.4f, 8.5f, 28.4f);
        col(c, STEEL); tube(c, 1, 11.2f, 28.7f, -3f, 1.5f, .7f, far ? 8 : 14);
        col(c, WHT); tube(c, 1, 11.2f, 29.5f, -3f, 1.25f, 1f, far ? 8 : 14); tube(c, 2, 11.2f, 31.6f, -2.4f, 2.05f, 5.4f, far ? 10 : 18); tube(c, 2, 11.2f, 31.6f, -5.4f, 1.3f, 2.05f, .7f, far ? 10 : 18);
        col(c, WHT2); tube(c, 2, 11.2f, 31.6f, .1f, 2.2f, .5f, far ? 10 : 18); col(c, 0x17181A); tube(c, 2, 11.2f, 31.6f, .4f, 1.95f, .2f, far ? 10 : 18);
        lens(c, 10.7f, 31.8f, .5f, 1.05f, BLUE, far); lens(c, 12.2f, 31.1f, .5f, .42f, AMBER, far);
        if (!far) { col(c, WHT); c.box(9.6f, 33.5f, -2.6f, 12.8f, 33.8f, 1.9f); hollow(c, 2, 11.2f, 31.6f, -2.6f, 2.15f, 2f, .3f, 18); col(c, STEEL); tube(c, 2, 11.2f, 31.6f, -5.9f, .5f, .5f, 8); col(c, BLACK); pipe(c, .25f, 5, 11.2f, 31.6f, -6.1f, 11.2f, 31f, -7f, 10.4f, 28.6f, -7f, 8.9f, 27f, -6f, 8.4f, 26.6f, -5.6f); }
        lamp(c, be, off, -7.4f, 29.5f, -4f);
        c.push().rotate(0, pitch, 0, py, 0);
        float r = kick(be, .2f);
        col(c, WHT2); tube(c, 0, 0, py, 0, 1.9f, 11.7f, far ? 8 : 14);                                                                      // trunnion shaft
        c.push(); c.translate(0, 0, -r);
        col(c, IRON); tube(c, 2, 0, py, -2.6f, 2.7f, 5f, far ? 8 : 16);                                                                     // breech, gear case, front bearing
        col(c, IRON2); cut(c, 2, -3.5f, py - 2.9f, -1.6f, 3.5f, py + 2.9f, 2.2f, .9f);
        col(c, 0x4A4E54); tube(c, 2, 0, py, 2.9f, 3.2f, 1.4f, far ? 8 : 16); tube(c, 2, 0, py, 4.1f, 3.05f, 2.75f, 1f, far ? 8 : 16);
        if (!far) {
            bolts(c, 2, 0, py, 3.7f, 2.85f, 10, .2f, .4f);
            col(c, STEEL); tube(c, 2, 0, py, -5.2f, 1.6f, .5f, 12); for (int i = 0; i < 3; i++) tube(c, 2, 0, py, -4.4f + i * 1.1f, 2.85f, .35f, 12);
            for (int s = -1; s <= 1; s += 2) panel(c, 0, s, s * 3.5f, -1.1f, py - 1.4f, 1.7f, py + 1.4f, IRON2, true);
            col(c, IRON); tube(c, 2, 2.6f, py + 2.3f, -2.2f, .8f, 3.6f, 10);                                                                // drive motor
            for (int s = -1; s <= 1; s += 2) { col(c, 0x4A4E54); pipe(c, .3f, 5, s * 2.1f, py - 1.9f, 3.4f, s * 2.05f, py - 1.75f, 10.4f); }        // brace of the barrel bundle
            hollow(c, 2, 0, py, 10.5f, 2.95f, 2.72f, .7f, 16);
        }
        float spin = be.recoil > 0 ? be.recoil * 0.3f : 0;
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + spin;
            float bx = (float) (Math.cos(a) * 1.95), by = (float) (Math.sin(a) * 1.95);
            col(c, 0x43474D); rod(c, 2, bx, py + by, 10.6f, .6f, 12.4f, far ? 6 : 8);
            if (far) { col(c, 0x101113); tube(c, 2, bx, py + by, 17.1f, .4f, 1f, 6); }
            else mouth(c, bx, py + by, 17.6f, .66f, .38f, .8f, 0x6A6F76, 8);
        }
        col(c, 0x4A4E54); tube(c, 2, 0, py, 10.5f, 2.72f, .5f, far ? 8 : 16); tube(c, 2, 0, py, 15.8f, 2.75f, 1f, far ? 8 : 16);          // barrel clamps
        if (!far) { tube(c, 2, 0, py, 6.4f, 2.7f, .5f, 16); col(c, STEEL); tube(c, 2, 0, py, 16.45f, 1.1f, .4f, 12); tube(c, 2, 0, py, 10f, .8f, 12f, 8); bolts(c, 2, 0, py, 16.65f, .75f, 5, .12f, .2f); }
        flash(c, be, py, 17.6f, 2f);
        c.pop();
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ robot: tracked carrier, mast, gun cradle, sensor head
    private static final float[] TRACK = {-6.9f, 2.6f, -5.6f, .7f, -4.4f, 0, 4.6f, 0, 5.8f, .7f, 7.2f, 2.8f, 7.2f, 3.9f, 6.2f, 5f, -5.9f, 5f, -6.9f, 4f};
    static void robot(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 16f;
        for (int s = -1; s <= 1; s += 2) {
            col(c, 0x202225); prism(c, 0, s * 4.4f, s * 7.3f, TRACK);
            int k = TRACK.length / 2;
            if (!far) for (int i = 0; i < k; i++) {                        // tread blocks all round
                int j = (i + 1) % k; float z0 = TRACK[2 * i], y0 = TRACK[2 * i + 1], z1 = TRACK[2 * j], y1 = TRACK[2 * j + 1], l = (float) Math.hypot(z1 - z0, y1 - y0); int q = Math.max(1, Math.round(l / 1.1f));
                if (y0 == 0 && y1 == 0) continue;
                for (int e = 0; e < q; e++) { float t = (e + .5f) / q; col(c, 0x2D3034); bar(c, s * 4.3f, mix(y0, y1, t), mix(z0, z1, t), s * 7.4f, mix(y0, y1, t), mix(z0, z1, t), .22f); }
            }
            int n = far ? 8 : 12;
            for (int i = 0; i < 4; i++) { float z = -4.2f + i * 2.85f; col(c, 0x15161A); cup(c, 0, s, s * 7.4f, 1.55f, z, 1.3f, .3f, n); col(c, OD2); cup(c, 0, s, s * 7.6f, 1.55f, z, .95f, .2f, n); if (!far) { col(c, BOLT); cup(c, 0, s, s * 7.75f, 1.55f, z, .35f, .25f, 6); } }
            for (int e = -1; e <= 1; e += 2) { float z = e * 5.6f + .15f; col(c, OD2); cup(c, 0, s, s * 7.45f, 3.35f, z, 1.25f, .4f, n); if (!far) { bolts(c, 0, s * 7.65f, 3.35f, z, .8f, 6, .13f, .2f); col(c, STEEL); cup(c, 0, s, s * 7.7f, 3.35f, z, .4f, .3f, 6); } }
            col(c, OD); c.box(s * 3.9f, 5.4f, -7f, s * 7.9f, 5.8f, 7.2f);
            if (!far) { col(c, OD2); prism(c, 0, s * 4f, s * 7.8f, 7.2f, 5.4f, 7.2f, 5.8f, 8f, 4.9f, 8f, 4.6f); col(c, OD); soft(c, s * 4.5f, 5.8f, -5.6f, s * 7.6f, 7.4f, -1.4f, .35f); soft(c, s * 4.5f, 5.8f, -.6f, s * 7.6f, 7.2f, 3.2f, .35f);
                col(c, STEEL); lay(c, 0, s, s * 7.6f, -4f, 6.5f, -3f, 6.8f, .15f); lay(c, 0, s, s * 7.6f, .8f, 6.4f, 1.8f, 6.7f, .15f); }
        }
        col(c, OD); prism(c, 0, -4.3f, 4.3f, -6.4f, 2.2f, 4.8f, 2.2f, 7.4f, 3.9f, 7.4f, 4.7f, 4.9f, 7.8f, -5.8f, 7.8f, -6.4f, 7.2f);
        if (!far) {
            vent(c).box(-3f, 7.7f, -5.4f, 3f, 7.95f, -3f); col(c, OD2); for (int i = 0; i < 4; i++) c.box(-3f, 7.8f, -5.2f + i * .62f, 3f, 8.1f, -4.95f + i * .62f);
            panel(c, 2, -1, -6.4f, -3.4f, 3f, 3.4f, 6.4f, OD, true); haz(c).box(-3.2f, 2.3f, -6.55f, 3.2f, 2.7f, -6.38f);
            for (int s = -1; s <= 1; s += 2) { col(c, OD2); cut(c, 2, s * 2.9f - .9f, 4.2f, 6.6f, s * 2.9f + .9f, 5.6f, 7.7f, .3f); col(c, 0x0F1012); disc(c, 2, 1, s * 2.9f, 4.9f, 7.76f, .62f, 10); col(c, 0xF4EDD2); disc(c, 2, 1, s * 2.9f, 4.9f, 7.85f, .46f, 10); col(c, STEEL); hollow(c, 0, s * 1.4f, 3.4f, 7.5f, .55f, .3f, .3f, 8); }
            col(c, BLACK); tube(c, 1, 3.5f, 8.2f, -5.9f, .5f, 1f, 8); pipe(c, .14f, 6, 3.5f, 8.6f, -5.9f, 3.5f, 22f, -6.3f);
            col(c, BLACK).box(-1f, 4.2f, 7.3f, 1f, 5.2f, 7.6f); lens(c, 0, 4.7f, 7.6f, .35f, BLUE, false);
        }
        drive(c, 7.7f, 9.8f, 3.2f, OD, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        yoke(c, 9.8f, py, 2.6f, 3.4f, 1.8f, OD, far);
        col(c, STEEL).box(-6.3f, 10.6f, -2.6f, -3.3f, 11f, 1.2f);
        can(c, -6.5f, 11f, -2.9f, -3.6f, 14.8f, 3.4f, OD2, far);
        belt(c, -5f, 14.7f, -4.95f, 17.7f, -1.9f, py + .25f, 2.7f, 2.4f, .24f, far);
        col(c, OD2); c.box(-.9f, 10.6f, -3.4f, .9f, 19.4f, -2.4f); if (!far) { col(c, SEAM); lay(c, 2, -1, -3.4f, -.4f, 11.4f, .4f, 18.4f, .1f); col(c, STEEL); tube(c, 1, 0, 19.35f, -2.9f, .95f, .5f, 8); } else col(c, OD2).box(-.6f, 19.3f, -2.9f, .6f, 19.7f, -2f);
        sensor(c, 0, 20.9f, -3f, .9f, OD, far);
        lamp(c, be, off, 0, 22.4f, -3.6f);
        if (!far) { col(c, BLACK); pipe(c, .26f, 5, .7f, 20.6f, -5.5f, .7f, 19.4f, -6f, 1.4f, 14f, -4.6f, 1.4f, 11f, -3.4f, .6f, 9f, -3.2f); }
        c.push().rotate(0, pitch, 0, py, 0);
        c.push(); c.translate(0, 0, -kick(be, .3f));
        belted(c, py, -1.6f, 14.8f, far);
        flash(c, be, py, 14.8f, .8f);
        c.pop();
        c.pop();
        c.pop();
    }
}
