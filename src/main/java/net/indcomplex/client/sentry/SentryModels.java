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

final class SentryModels {
    private SentryModels() {}

    private static final int PLAIN = 0xFFFFFFFF, GUN = 0xFF6C7078, WHITE = 0xFFE4E7E2, GREY = 0xFFA6ADB2, TAN = 0xFFB4A37E, SAGE = 0xFFB9C4A4;

    // ------------------------------------------------------------------ materials
    private static RenderCtx m(RenderCtx c, String sprite, int tint) { c.noTint().sprite(sprite); return tint == PLAIN ? c : c.tint(tint); }
    private static RenderCtx olive(RenderCtx c) { return m(c, "paint_olive", PLAIN); }
    private static RenderCtx dark(RenderCtx c) { return m(c, "paint_dark", PLAIN); }
    private static RenderCtx gun(RenderCtx c) { return m(c, "steel_bare", GUN); }
    private static RenderCtx iron(RenderCtx c) { return m(c, "cast_iron", PLAIN); }
    private static RenderCtx steel(RenderCtx c) { return m(c, "steel_bare", PLAIN); }
    private static RenderCtx chrome(RenderCtx c) { return m(c, "chrome", PLAIN); }
    private static RenderCtx black(RenderCtx c) { return m(c, "rubber_black", PLAIN); }
    private static RenderCtx white(RenderCtx c) { return m(c, "paint_light", WHITE); }
    private static RenderCtx radar(RenderCtx c) { return m(c, "minecraft:block/white_concrete", 0xFFEDF0EA); }
    private static RenderCtx grey(RenderCtx c) { return m(c, "paint_light", GREY); }
    private static RenderCtx tan(RenderCtx c) { return m(c, "paint_light", TAN); }
    private static RenderCtx sage(RenderCtx c) { return m(c, "paint_olive", SAGE); }
    private static RenderCtx haz(RenderCtx c) { return m(c, "warning_stripes", PLAIN); }
    private static RenderCtx brass(RenderCtx c) { return m(c, "pipe_yellow", PLAIN); }

    // ------------------------------------------------------------------ shapes
    private static float[] at(int axis, float cx, float cy, float cz, float along, float a, float b) {
        return axis == 0 ? new float[] {cx + along, cy + a, cz + b} : axis == 1 ? new float[] {cx + a, cy + along, cz + b} : new float[] {cx + a, cy + b, cz + along};
    }
    /** A closed prism (even number of sides) along x, y or z, flats square to the axes. r0 at the low end, r1 at the high end. */
    private static void tube(RenderCtx c, int axis, float cx, float cy, float cz, float r0, float r1, float len, int n) {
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
    private static void tube(RenderCtx c, int axis, float cx, float cy, float cz, float r, float len, int n) { tube(c, axis, cx, cy, cz, r, r, len, n); }

    /** A square bar from one point to another: legs, braces, cables, feed chutes. */
    private static void bar(RenderCtx c, float x0, float y0, float z0, float x1, float y1, float z1, float w) {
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
    private static void bore(RenderCtx c, float y, float z, float r) { black(c); tube(c, 2, 0, y, z, r, .3f, 8); }

    private static void bolt(RenderCtx c, float x, float y, float z) { chrome(c).box(x - .45f, y, z - .45f, x + .45f, y + .5f, z + .45f); }

    /** A foot pad flat on the ground with its anchor bolt. */
    private static void foot(RenderCtx c, float x, float z, float r, boolean far) {
        iron(c); tube(c, 1, x, .45f, z, r, r * .85f, .9f, 8);
        if (!far) bolt(c, x, .9f, z);
    }

    /** A hinge pin through a yoke arm, the arm's outer face at {@code x}. */
    private static void pin(RenderCtx c, float x, float y) {
        float s = Math.signum(x);
        iron(c); tube(c, 0, x + s * .25f, y, 0, 1.55f, .5f, 8);
        chrome(c); tube(c, 0, x + s * .8f, y, 0, .8f, .8f, 6);
    }

    /** Slew ring: dark race, bright gear edge, a ring of bolts. Top at y + 1.6. */
    private static void ring(RenderCtx c, float y, float r, boolean far) {
        iron(c); tube(c, 1, 0, y + .5f, 0, r, 1f, 12);
        chrome(c); tube(c, 1, 0, y + 1.3f, 0, r - .45f, .6f, 12);
        if (!far) for (int i = 0; i < 6; i++) { double a = Math.PI * i / 3 + .26; bolt(c, (float) Math.cos(a) * (r - .9f), y + 1.6f, (float) Math.sin(a) * (r - .9f)); }
    }

    /** Camera in a hooded housing looking forward, centred on (x,y,z). */
    private static void camera(RenderCtx c, float x, float y, float z, float s) {
        dark(c).box(x - 1.4f * s, y - 1.2f * s, z - 2.2f * s, x + 1.4f * s, y + 1.2f * s, z + 1.6f * s);
        grey(c).box(x - 1.6f * s, y + 1.2f * s, z - 2f * s, x + 1.6f * s, y + 1.7f * s, z + 2.8f * s);
        black(c); tube(c, 2, x, y, z + 1.9f * s, .95f * s, .7f * s, 8);
        m(c, "glass", PLAIN).box(x - .55f * s, y - .55f * s, z + 2.2f * s, x + .55f * s, y + .55f * s, z + 2.4f * s);
    }

    /** Ammunition box with lid, latch and a yellow band. */
    private static void ammoBox(RenderCtx c, float x0, float y0, float z0, float x1, float y1, float z1, boolean far) {
        sage(c).box(x0, y0, z0, x1, y1, z1);
        dark(c).box(x0 - .25f, y1, z0 - .25f, x1 + .25f, y1 + .7f, z1 + .25f);
        if (far) return;
        m(c, "paint_yellow", PLAIN).box(x0 - .1f, y0 + 1.1f, z0 - .1f, x1 + .1f, y0 + 1.8f, z1 + .1f);
        float mz = (z0 + z1) / 2;
        chrome(c).box((x0 < 0 ? x0 - .5f : x1), y1 - 1.3f, mz - .6f, (x0 < 0 ? x0 : x1 + .5f), y1 + .2f, mz + .6f);
    }

    /** Linked rounds climbing from a box into the side of the receiver. */
    private static void chute(RenderCtx c, float x0, float y0, float x1, float y1, float z, boolean far) {
        float mx = (x0 + x1) / 2, my = Math.max(y0, y1) + 1.3f;
        black(c); bar(c, x0, y0, z, mx, my, z, .75f); bar(c, mx, my, z, x1, y1, z, .75f);
        if (far) return;
        brass(c);
        for (int i = 1; i < 4; i++) { float k = i / 4f; bar(c, x0 + (mx - x0) * k, y0 + (my - y0) * k + .8f, z - 1.1f, x0 + (mx - x0) * k, y0 + (my - y0) * k + .8f, z + 1.1f, .3f); }
    }

    private static void cable(RenderCtx c, float... p) {
        black(c);
        for (int i = 0; i + 5 < p.length; i += 3) bar(c, p[i], p[i + 1], p[i + 2], p[i + 3], p[i + 4], p[i + 5], .35f);
    }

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

    // ------------------------------------------------------------------ light: small tripod, short carbine, side box
    static void light(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 16.8f;
        for (int a = 60; a < 360; a += 120) {
            float sx = (float) Math.sin(Math.toRadians(a)), sz = (float) Math.cos(Math.toRadians(a));
            olive(c); bar(c, sx * 1.2f, 9.2f, sz * 1.2f, sx * 7.4f, .9f, sz * 7.4f, .75f);
            foot(c, sx * 7.4f, sz * 7.4f, 1.6f, far);
            if (!far) { iron(c); bar(c, 0, 4, 0, sx * 4.4f, 4.9f, sz * 4.4f, .35f); }
        }
        gun(c); tube(c, 1, 0, 6.8f, 0, 1.3f, 6.4f, 8);
        ring(c, 9.4f, 3.2f, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        dark(c); tube(c, 1, 0, 11.3f, 0, 2.8f, .6f, 8);
        olive(c).box(-3.9f, 11.6f, -1.8f, 3.9f, 12.4f, 1.8f).box(-3.9f, 12.4f, -1.5f, -2.7f, 18.2f, 1.5f).box(2.7f, 12.4f, -1.5f, 3.9f, 18.2f, 1.5f);
        pin(c, -3.9f, py); pin(c, 3.9f, py);
        ammoBox(c, -7.6f, 11f, -3f, -4.2f, 15.2f, 2.6f, far);
        iron(c).box(-4.2f, 12f, -1f, -3.9f, 13f, 1f);
        chute(c, -5.9f, 15.8f, -2f, py, -.2f, far);
        camera(c, 6f, 18.6f, -.4f, .85f);
        iron(c).box(3.9f, 16.9f, -1f, 5.2f, 17.7f, .6f);
        lamp(c, be, off, 6f, 20f, -1.2f);
        if (!far) cable(c, 6f, 18f, -2.3f, 6f, 13f, -3.4f, 2f, 11.8f, -2.6f);
        c.push().rotate(0, pitch, 0, py, 0);
        float r = kick(be, .35f);
        dark(c).box(-2f, py - 2f, -5f - r, 2f, py + 1.8f, 5f - r);
        gun(c).box(-1.4f, py + 1.8f, -4f - r, 1.4f, py + 2.5f, 3f - r);
        black(c).box(-1f, py - 3.4f, -3f - r, 1f, py - 2f, -1.4f - r);
        gun(c); tube(c, 2, 0, py, 8f - r, 1.25f, 6f, 8);
        iron(c); tube(c, 2, 0, py, 12f - r, .65f, 2.4f, 8);
        iron(c); tube(c, 2, 0, py, 14.6f - r, 1.25f, 2.8f, 8); bore(c, py, 16f - r, .65f);
        if (!far) { black(c).box(-1.3f, py - .35f, 14.2f - r, 1.3f, py + .35f, 15.4f - r); chrome(c).box(-.35f, py + 2.5f, -3.5f - r, .35f, py + 3.3f, -2.7f - r); }
        flash(c, be, py, 16f - r, .9f);
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ rifle: cross base, open cradle, long slotted jacket, big side drum
    static void rifle(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 17.6f;
        for (int s = -1; s <= 1; s += 2) {
            sage(c); bar(c, -6.4f, 1.6f, -6.4f * s, 6.4f, 1.6f, 6.4f * s, 1.1f);
            foot(c, -6.6f, -6.6f * s, 1.9f, far); foot(c, 6.6f, 6.6f * s, 1.9f, far);
        }
        sage(c); tube(c, 1, 0, 6f, 0, 3.6f, 2.4f, 8, 8);
        if (!far) { dark(c).box(-1.7f, 3.6f, 2.5f, 1.7f, 7.6f, 3.3f); for (int s = -1; s <= 1; s += 2) { bolt(c, 1.2f * s, 7.6f, 3f); haz(c).box(s * 1.75f - .2f, 3.6f, 3f, s * 1.75f + .2f, 7.6f, 3.4f); } }
        ring(c, 9.6f, 4.4f, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        dark(c).box(-4.6f, 11.2f, -3.6f, -2.6f, 12.8f, 3.2f).box(2.6f, 11.2f, -3.6f, 4.6f, 12.8f, 3.2f).box(-2.6f, 11.2f, 1f, 2.6f, 12f, 3.2f);   // cradle open under the gun
        sage(c).box(-4.6f, 12.8f, -2f, -3f, 19.2f, 2f).box(3f, 12.8f, -2f, 4.6f, 19.2f, 2f);
        pin(c, -4.6f, py); pin(c, 4.6f, py);
        sage(c); tube(c, 2, -8.8f, 14.4f, -.8f, 3f, 5.4f, 12);                  // ammunition drum on the left
        dark(c); tube(c, 2, -8.8f, 14.4f, 2.1f, 3.25f, .6f, 12); tube(c, 2, -8.8f, 14.4f, -3.7f, 3.25f, .6f, 12);
        iron(c).box(-6f, 13f, -1.8f, -4.6f, 14.2f, .2f);
        if (!far) { m(c, "paint_yellow", PLAIN); tube(c, 2, -8.8f, 14.4f, .9f, 3.12f, .8f, 12); chrome(c); tube(c, 2, -8.8f, 14.4f, 2.7f, 1f, .6f, 6); }
        chute(c, -8.8f, 17.2f, -2f, py, -.6f, far);
        camera(c, 6.6f, 18.8f, -1.4f, .95f);
        iron(c).box(4.6f, 17f, -2.4f, 5.6f, 17.9f, -.4f);
        lamp(c, be, off, 6.6f, 20.4f, -2f);
        if (!far) cable(c, 6.6f, 18f, -3.6f, 6.4f, 13f, -5f, 3f, 11.8f, -3.8f);
        c.push().rotate(0, pitch, 0, py, 0);
        float r = kick(be, .4f);
        gun(c).box(-2f, py - 2.1f, -5.2f - r, 2f, py + 2f, 5f - r);
        dark(c).box(-2.1f, py + 2f, -4f - r, 2.1f, py + 2.7f, 1f - r);
        black(c).box(-1.2f, py - 1.7f, -6.4f - r, 1.2f, py + .9f, -5.2f - r);
        dark(c); tube(c, 2, 0, py, 9f - r, 1.45f, 8f, 8);
        iron(c); tube(c, 2, 0, py, 14.5f - r, .75f, 3.4f, 8);
        iron(c); tube(c, 2, 0, py, 17f - r, 1.3f, 1.8f, 8); bore(c, py, 17.9f - r, .7f);
        if (!far) for (int i = 0; i < 3; i++) chrome(c).box(-1.55f, py - .5f, 6f + i * 2.4f - r, 1.55f, py + .5f, 7f + i * 2.4f - r);
        flash(c, be, py, 17.9f - r, 1.1f);
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ heavy: bolted deck, armoured column, sloped mantlet, two boxes, fat jacket
    static void heavy(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 19.2f;
        iron(c).box(-8f, 0, -8f, 8f, 1.6f, 8f);
        steel(c).box(-7f, 1.6f, -7f, 7f, 2.4f, 7f);
        for (int s = -1; s <= 1; s += 2) {
            haz(c).box(-5f, .3f, s * 8f, 5f, 1.4f, s * 8.15f).box(s * 8f, .3f, -5f, s * 8.15f, 1.4f, 5f);
            if (!far) for (int t = -1; t <= 1; t += 2) { iron(c); tube(c, 1, 5.6f * s, 2.8f, 5.6f * t, 1f, .8f, 6); bolt(c, 5.6f * s, 3.2f, 5.6f * t); }
        }
        olive(c); tube(c, 1, 0, 6.2f, 0, 5.4f, 4.4f, 7.6f, 8);
        if (!far) {
            dark(c).box(-2.2f, 3.4f, 4.2f, 2.2f, 8.4f, 5.1f);
            for (int s = -1; s <= 1; s += 2) { bolt(c, 1.6f * s, 8.4f, 4.7f); chrome(c).box(1.3f * s - .2f, 5.4f, 5.1f, 1.3f * s + .2f, 6.6f, 5.4f); }
            cable(c, -5.4f, 8.6f, -1f, -6.6f, 4f, -1f, -6.6f, 2.4f, 2f);
        }
        ring(c, 10f, 5.8f, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        olive(c).box(-6f, 11.6f, -5f, -2.9f, 14f, 4f).box(2.9f, 11.6f, -5f, 6f, 14f, 4f).box(-2.9f, 11.6f, 1.5f, 2.9f, 12.6f, 4f);   // cradle open under the gun
        olive(c).box(-5.4f, 14f, -3f, -3.4f, 21.4f, 3f).box(3.4f, 14f, -3f, 5.4f, 21.4f, 3f);
        pin(c, -5.4f, py); pin(c, 5.4f, py);
        for (int s = -1; s <= 1; s += 2) {          // sloped armour cheeks in front of the yoke
            float a = s * 3.4f, b = s * 8f;
            olive(c).face4(new float[] {a, 12f, 7.6f}, new float[] {b, 12f, 6f}, new float[] {b, 23f, 3f}, new float[] {a, 23f, 4.6f}, new float[] {0, .3f, 1f});
            dark(c).face4(new float[] {a, 12f, 6.8f}, new float[] {b, 12f, 5.2f}, new float[] {b, 23f, 2.2f}, new float[] {a, 23f, 3.8f}, new float[] {0, -.3f, -1f});
            iron(c); bar(c, a, 23f, 4.2f, b, 23f, 2.6f, .55f); bar(c, b, 23f, 2.6f, b, 12f, 5.6f, .55f); bar(c, a, 23f, 4.2f, a, 12f, 7.2f, .55f);
            iron(c); bar(c, s * 4.4f, 13f, 2.5f, s * 4.4f, 13f, 6.8f, .7f); bar(c, s * 4.4f, 20f, 2.5f, s * 4.4f, 20f, 4.9f, .7f);   // brackets
            if (!far) { haz(c).box(s * 4.2f, 13f, 7.2f, s * 7f, 14.6f, 7.8f); black(c).box(s * 4.6f, 19.6f, 5.4f, s * 6.8f, 20.6f, 5.9f); }
        }
        ammoBox(c, -10f, 11.6f, -5.4f, -6f, 17.6f, 1.6f, far);
        ammoBox(c, 6f, 11.6f, -5.4f, 10f, 17.6f, 1.6f, far);
        chute(c, -7.6f, 18.2f, -2.8f, py, -1.2f, far);
        chute(c, 7.6f, 18.2f, 2.8f, py, -1.2f, far);
        gun(c).box(-5.2f, 21.4f, -2.6f, -3.6f, 23f, -1f);
        camera(c, -4.4f, 24.2f, -1.8f, 1f);
        lamp(c, be, off, 4.4f, 21.4f, -1.8f);
        if (!far) cable(c, -4.4f, 23.4f, -3.8f, -4.4f, 17f, -5.6f, -3.2f, 13f, -5.2f);
        c.push().rotate(0, pitch, 0, py, 0);
        float r = kick(be, .5f);
        dark(c).box(-2.8f, py - 2.8f, -6.4f - r, 2.8f, py + 2.6f, 5f - r);
        gun(c).box(-2.2f, py + 2.6f, -5f - r, 2.2f, py + 3.4f, 2f - r);
        black(c).box(-1.6f, py - 1.2f, -7.4f - r, 1.6f, py + 1.2f, -6.4f - r);
        gun(c); tube(c, 2, 0, py, 8.5f - r, 2.3f, 7f, 8);
        iron(c); tube(c, 2, 0, py, 14f - r, 1.3f, 4f, 8);
        iron(c); tube(c, 2, 0, py, 17f - r, 1.5f, 2.1f, 2.4f, 8); bore(c, py, 18.2f - r, 1f);
        if (!far) for (int i = 0; i < 3; i++) { iron(c); tube(c, 2, 0, py, 6.4f + i * 2.1f - r, 2.55f, .7f, 8); }
        flash(c, be, py, 18.2f - r, 1.4f);
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ .50: tall wide tripod, very long barrel, big day/night optic
    static void sniper(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 20f;
        for (int a = 60; a < 360; a += 120) {
            float sx = (float) Math.sin(Math.toRadians(a)), sz = (float) Math.cos(Math.toRadians(a));
            tan(c); bar(c, sx * 1.4f, 13f, sz * 1.4f, sx * 6f, 6.4f, sz * 6f, .85f);
            gun(c); bar(c, sx * 5.8f, 6.7f, sz * 5.8f, sx * 10f, .9f, sz * 10f, .6f);
            foot(c, sx * 10f, sz * 10f, 1.7f, far);
            if (!far) { black(c); tube(c, 1, sx * 6f, 6.4f, sz * 6f, 1.15f, 1.4f, 6); iron(c); bar(c, 0, 5.4f, 0, sx * 6f, 6.4f, sz * 6f, .35f); }
        }
        gun(c); tube(c, 1, 0, 9f, 0, 1.2f, 9f, 8);
        if (!far) { iron(c); tube(c, 1, 0, 5f, 0, 1.6f, 1.4f, 8); }
        ring(c, 12.8f, 3.2f, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        dark(c); tube(c, 1, 0, 14.7f, 0, 2.8f, .6f, 8);
        tan(c).box(-3.8f, 14.9f, -2f, 3.8f, 15.6f, 2f).box(-3.8f, 15.6f, -1.5f, -2.7f, 21.4f, 1.5f).box(2.7f, 15.6f, -1.5f, 3.8f, 21.4f, 1.5f);
        pin(c, -3.8f, py); pin(c, 3.8f, py);
        ammoBox(c, -7.8f, 13.6f, -5.6f, -4.4f, 18.4f, -.6f, far);
        iron(c).box(-4.4f, 15.4f, -2f, -3.8f, 16.2f, -.6f);
        chute(c, -5.8f, 19f, -2f, py, -1.8f, far);
        tan(c).box(3.8f, 16f, -3.4f, 6.6f, 18.6f, -.4f);
        lamp(c, be, off, 5.2f, 18.6f, -1.9f);
        if (!far) cable(c, 5.2f, 16f, -3f, 3f, 12f, -4f, 1.3f, 7f, -1.3f);
        c.push().rotate(0, pitch, 0, py, 0);
        float r = kick(be, .7f);
        tan(c).box(-2f, py - 2f, -7.6f - r, 2f, py + 1.8f, 5f - r);
        black(c).box(-1.6f, py - 1.8f, -9f - r, 1.6f, py + 1.4f, -7.6f - r);
        dark(c).box(-1.2f, py - 4f, -1f - r, 1.2f, py - 2f, 2.4f - r);
        gun(c); tube(c, 2, 0, py, 7f - r, 1.4f, 4f, 8);
        iron(c); tube(c, 2, 0, py, 14.5f - r, .8f, 11f, 8);
        gun(c); tube(c, 2, 0, py, 21.8f - r, 1.1f, 3.6f, 8); bore(c, py, 23.6f - r, .6f);
        iron(c).box(-2.2f, py - .7f, 21f - r, 2.2f, py + .7f, 22f - r).box(-2.2f, py - .7f, 22.8f - r, 2.2f, py + .7f, 23.5f - r);
        iron(c).box(-.7f, py + 1.8f, -5f - r, .7f, py + 2.8f, -3.6f - r).box(-.7f, py + 1.8f, 1.4f - r, .7f, py + 2.8f, 2.8f - r);
        black(c); tube(c, 2, 0, py + 4.2f, -1.2f - r, 1.4f, 9f, 8); tube(c, 2, 0, py + 4.2f, 4.6f - r, 1.4f, 2.1f, 2.8f, 8);
        m(c, "glass", PLAIN).box(-1f, py + 3.2f, 6f - r, 1f, py + 5.2f, 6.2f - r);
        if (!far) { chrome(c); tube(c, 1, 0, py + 6f, -1.2f - r, .6f, .9f, 6); camera(c, 3f, py + 1.4f, 1f - r, .7f); }
        flash(c, be, py, 23.6f - r, 1.6f);
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ Bofors: outriggers with jacks, deck, tall cheeks, clip loader, long barrel
    static void bofors(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 24f;
        for (int s = -1; s <= 1; s += 2) {
            sage(c); bar(c, -11f, 2.6f, -11f * s, 11f, 2.6f, 11f * s, 1.4f);
            for (int e = -1; e <= 1; e += 2) {
                float x = 11.4f * e, z = 11.4f * e * s;
                foot(c, x, z, 2.5f, far);
                chrome(c); tube(c, 1, x, 2.5f, z, .7f, 3.2f, 6);
                iron(c); tube(c, 1, x, 3.2f, z, 1.6f, 2.2f, 8);
                if (!far) { dark(c).box(x - 2f, 4.6f, z - .4f, x + 2f, 5.2f, z + .4f); haz(c).box(x - 1.5f, 4.2f, z - 1.5f, x + 1.5f, 4.4f, z + 1.5f); }
            }
        }
        sage(c); tube(c, 1, 0, 3.4f, 0, 7.4f, 4.4f, 12);
        ring(c, 5.6f, 6.6f, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        olive(c).box(-8.4f, 7.2f, -8f, 8.4f, 9f, 7f);
        if (!far) { gun(c).box(-8f, 9f, -7.6f, -5.6f, 9.4f, 6.6f).box(5.6f, 9f, -7.6f, 8f, 9.4f, 6.6f); haz(c).box(-8.4f, 7.5f, -8.2f, 8.4f, 8.7f, -8f); }
        for (int s = -1; s <= 1; s += 2) {          // A-shaped side frames
            float x0 = s * 4.4f, x1 = s * 6.2f, lo = Math.min(x0, x1), hi = Math.max(x0, x1);
            for (float x : new float[] {x0, x1}) olive(c).face4(new float[] {x, 9f, -7f}, new float[] {x, 9f, 6f}, new float[] {x, 26.4f, 2.4f}, new float[] {x, 26.4f, -2.4f}, new float[] {x == hi ? 1 : -1, 0, 0});
            olive(c).face4(new float[] {lo, 9f, 6f}, new float[] {hi, 9f, 6f}, new float[] {hi, 26.4f, 2.4f}, new float[] {lo, 26.4f, 2.4f}, new float[] {0, .2f, 1})
                    .face4(new float[] {lo, 9f, -7f}, new float[] {hi, 9f, -7f}, new float[] {hi, 26.4f, -2.4f}, new float[] {lo, 26.4f, -2.4f}, new float[] {0, .25f, -1});
            dark(c).box(lo - .2f, 26.4f, -2.6f, hi + .2f, 27.2f, 2.6f);
            if (!far) { dark(c).box(s * 6.2f, 11f, -3.4f, s * 6.6f, 17f, 2.4f); for (int i = 0; i < 4; i++) chrome(c).box(s * 6.6f, 11.4f + (i / 2) * 4.4f, -3.2f + (i % 2) * 4.6f, s * 6.9f, 12.2f + (i / 2) * 4.4f, -2.4f + (i % 2) * 4.6f); }
        }
        pin(c, -6.2f, py); pin(c, 6.2f, py);
        dark(c).box(-9.6f, 9f, -6.4f, -6.6f, 12.4f, 2f);           // ready rounds
        if (!far) for (int i = 0; i < 4; i++) { brass(c); tube(c, 1, -8.1f, 14.2f, -5.2f + i * 2f, .75f, 3.6f, 6); chrome(c); tube(c, 1, -8.1f, 16.6f, -5.2f + i * 2f, .75f, .15f, 1.4f, 6); }
        grey(c).box(6.1f, 16f, -3.6f, 10f, 22f, 1.6f);             // fire-control box
        camera(c, 8.3f, 19.8f, 2f, 1f);
        lamp(c, be, off, 8.3f, 22f, -1.6f);
        if (!far) cable(c, 8.3f, 16f, -2.4f, 8.6f, 11f, -5f, 6f, 9.2f, -6.6f);
        c.push().rotate(0, pitch, 0, py, 0);
        float r = kick(be, .9f);
        dark(c).box(-3.6f, py - 3.2f, -10f - r, 3.6f, py + 3f, 4f - r);
        gun(c).box(-2.6f, py - 2.4f, -12f - r, 2.6f, py + 2f, -10f - r);
        sage(c).box(-2.6f, py + 3f, -7f - r, 2.6f, py + 7f, 0f - r);   // clip loader
        gun(c).box(-3f, py + 7f, -7.4f - r, 3f, py + 7.8f, .4f - r);
        if (!far) for (int i = 0; i < 4; i++) { brass(c); tube(c, 1, 0, py + 8.8f, -6f + i * 1.7f - r, .65f, 2f, 6); chrome(c); tube(c, 1, 0, py + 10.3f, -6f + i * 1.7f - r, .65f, .15f, 1f, 6); }
        gun(c); tube(c, 2, 0, py, 7.5f - r, 2.2f, 7f, 10);
        iron(c); tube(c, 2, 0, py, 16f - r, 1.25f, 10f, 10);
        iron(c); tube(c, 2, 0, py, 22.6f - r, 1.4f, 2.6f, 3.6f, 10); bore(c, py, 24.4f - r, 1.5f);
        chrome(c); tube(c, 2, 0, py - 2.8f, 7.5f - r, .9f, 10f, 8);      // recuperator
        if (!far) { iron(c); tube(c, 2, 0, py, 11.4f - r, 2.45f, .9f, 10); iron(c).box(-1.2f, py - 3.8f, 11.6f - r, 1.2f, py, 12.8f - r); }
        flash(c, be, py, 24.4f - r, 2f);
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ C-RAM: wide base, drum, white-grey housing with rounded top, six barrels low in front
    static void cram(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 23.2f, rz = -8.2f;        // housing set back so the raised barrels pass in front of it
        iron(c).box(-12f, 0, -9f, 12f, 1.6f, 9f).box(-9f, 0, -12f, 9f, 1.6f, -9f).box(-9f, 0, 9f, 9f, 1.6f, 12f);
        grey(c).box(-10f, 1.6f, -10f, 10f, 3f, 10f);
        for (int s = -1; s <= 1; s += 2) {
            haz(c).box(-8f, .3f, s * 12f, 8f, 1.4f, s * 12.15f).box(s * 12f, .3f, -7f, s * 12.15f, 1.4f, 7f);
            for (int t = -1; t <= 1; t += 2) {
                foot(c, 11.6f * s, 11.6f * t, 2.3f, far);
                gun(c); bar(c, 8.5f * s, 1.6f, 8.5f * t, 11.6f * s, 1.2f, 11.6f * t, .9f);
                if (!far) { bolt(c, 8.6f * s, 3f, 6f * t); bolt(c, 6f * s, 3f, 8.6f * t); }
            }
        }
        ring(c, 3f, 9.6f, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        grey(c).box(-8.6f, 4.6f, -9f, 8.6f, 7.4f, 6f);
        dark(c); tube(c, 0, 0, 12.4f, -2f, 4.8f, 12f, 12);                  // ammunition drum, lying across between the towers
        for (int s = -1; s <= 1; s += 2) { gun(c); tube(c, 0, s * 4.6f, 12.4f, -2f, 5.15f, 1.1f, 12); }
        if (!far) {
            haz(c).box(-2.4f, 9.6f, 2.5f, 2.4f, 11.2f, 2.9f);
            grey(c).box(-2.4f, 12.6f, 2.4f, 2.4f, 15.6f, 3f);
            for (int i = 0; i < 4; i++) chrome(c).box(-2f + (i % 2) * 3.4f, 13f + (i / 2) * 1.7f, 3f, -1.4f + (i % 2) * 3.4f, 13.6f + (i / 2) * 1.7f, 3.3f);
        }
        for (int s = -1; s <= 1; s += 2) {          // yoke towers
            white(c).box(s * 6f, 7.4f, -8f, s * 9f, 27.4f, 2.4f);
            white(c).face4(new float[] {s * 6f, 7.4f, 6f}, new float[] {s * 9f, 7.4f, 6f}, new float[] {s * 9f, 19f, 2.4f}, new float[] {s * 6f, 19f, 2.4f}, new float[] {0, .3f, 1});
            for (float x : new float[] {s * 6f, s * 9f}) white(c).face4(new float[] {x, 7.4f, 2.4f}, new float[] {x, 7.4f, 6f}, new float[] {x, 19f, 2.4f}, new float[] {x, 13f, 2.4f}, new float[] {x == s * 9f ? s : -s, 0, 0});
            if (!far) {
                grey(c).box(s * 9f, 9f, -6.8f, s * 9.3f, 17.4f, -.4f);
                for (int i = 0; i < 4; i++) chrome(c).box(s * 9.3f, 9.6f + (i / 2) * 6.4f, -6.2f + (i % 2) * 4.6f, s * 9.55f, 10.4f + (i / 2) * 6.4f, -5.4f + (i % 2) * 4.6f);
                m(c, "vent_grille", PLAIN).box(s * 9f, 19.6f, -6.8f, s * 9.25f, 21.6f, -2f);
                haz(c).box(s * 9f, 7.8f, -8f, s * 9.2f, 8.8f, 2.4f);
                cable(c, s * 8f, 7.4f, -8.3f, s * 7.4f, 20f, -8.3f, s * 6.6f, 27.6f, -8.3f);
            }
        }
        pin(c, -9f, py); pin(c, 9f, py);
        white(c).box(-9f, 27.4f, -13f, 9f, 29.6f, -2f);                 // collar under the radar housing
        dark(c); tube(c, 1, 0, 30.3f, rz, 6.6f, 1.4f, 16);
        radar(c); tube(c, 1, 0, 37f, rz, 6.2f, 12f, 16);
        c.push().translate(0, 0, rz);                                    // rounded top
        float[][] dome = {{43f, 6.2f}, {45.4f, 5.7f}, {47.4f, 4.6f}, {48.8f, 3.1f}, {49.6f, 1.35f}};
        radar(c);
        for (int i = 0; i + 1 < dome.length; i++) c.arc(dome[i][0], dome[i][1], dome[i + 1][0], dome[i + 1][1], 16, 0, 16);
        c.arc(49.6f, 1.35f, 49.8f, 0f, 16, 0, 16);
        c.pop();
        grey(c); tube(c, 1, 0, 42.7f, rz, 6.45f, .7f, 16);
        if (!far) {
            grey(c).box(-2.4f, 32.4f, rz + 5.9f, 2.4f, 39.4f, rz + 6.5f);          // access hatch
            for (int i = 0; i < 4; i++) bolt(c, -1.7f + (i % 2) * 3.4f, 39.4f, rz + 6.15f);
            haz(c).box(-1.6f, 33f, rz + 6.5f, 1.6f, 34.2f, rz + 6.65f);
        }
        grey(c).box(9f, 28.4f, -5f, 10f, 30f, -2f);
        camera(c, 11.2f, 30f, -3f, 1.25f);                               // electro-optic turret
        lamp(c, be, off, -8f, 29.6f, -6f);
        if (!far) { gun(c); tube(c, 1, 7.6f, 33.6f, -8f, .3f, 8f, 6); chrome(c); tube(c, 1, 7.6f, 37.8f, -8f, .7f, .7f, 6); }
        gun(c); bar(c, -4f, 15.4f, 1.2f, -4.8f, 18.6f, 1.6f, 1.2f); bar(c, -4.8f, 18.6f, 1.6f, -3.4f, py - 1f, 1f, 1.2f);
        if (!far) { dark(c); bar(c, -4.4f, 17f, 1.4f, -4.55f, 17.6f, 1.48f, 1.45f); bar(c, -4.5f, 19.9f, 1.45f, -4.2f, 20.9f, 1.3f, 1.45f); }
        c.push().rotate(0, pitch, 0, py, 0);
        float r = kick(be, .2f);
        dark(c).box(-4.2f, py - 3.4f, -5f - r, 4.2f, py + 3.4f, 3f - r);      // breech and drive
        gun(c).box(-6f, py - 1.6f, -2f, 6f, py + 1.6f, 2f);                   // trunnion shaft housing
        gun(c); tube(c, 2, 0, py, 4.4f - r, 3.5f, 2.8f, 12);
        float spin = be.recoil > 0 ? be.recoil * 0.3f : 0;
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + spin;
            float bx = (float) (Math.cos(a) * 2.15), by = (float) (Math.sin(a) * 2.15);
            iron(c); tube(c, 2, bx, py + by, 11.4f - r, .7f, 11.4f, 6);
            if (!far) { chrome(c); tube(c, 2, bx, py + by, 17.3f - r, .65f, .6f, 6); }
        }
        gun(c); tube(c, 2, 0, py, 10.5f - r, 3.1f, .9f, 12);                  // barrel clamps
        gun(c); tube(c, 2, 0, py, 16.2f - r, 3.1f, 1.3f, 12);
        if (!far) for (int i = 0; i < 6; i++) { double a = i * Math.PI / 3 + spin; black(c); tube(c, 2, (float) (Math.cos(a) * 2.15), py + (float) (Math.sin(a) * 2.15), 17.65f - r, .46f, .1f, 6); }
        flash(c, be, py, 17.6f - r, 2f);
        c.pop();
        c.pop();
    }

    // ------------------------------------------------------------------ robot: tracked carrier, mast, gun cradle, sensor head
    static void robot(RenderCtx c, SentryBE be, float yaw, float pitch, boolean off, boolean far) {
        final float py = 16f;
        for (int s = -1; s <= 1; s += 2) {
            black(c).box(s * 4.3f, 0, -5f, s * 7.5f, 1f, 5f).box(s * 4.3f, 4.4f, -5f, s * 7.5f, 5.4f, 5f);
            for (int e = -1; e <= 1; e += 2) { black(c); tube(c, 0, s * 5.9f, 2.7f, 5f * e, 2.7f, 3.4f, 8); }
            iron(c).box(s * 4.4f, 1f, -5f, s * 6.8f, 4.4f, 5f);
            for (int i = -1; i <= 1; i++) { steel(c); tube(c, 0, s * 7.45f, 2.6f, i * 4.6f, 1.7f, .6f, 8); if (!far) { chrome(c); tube(c, 0, s * 7.85f, 2.6f, i * 4.6f, .6f, .4f, 6); } }
            sage(c).box(s * 3.8f, 5.4f, -6.6f, s * 8f, 6.2f, 6.6f);
            if (!far) for (int i = 0; i < 6; i++) iron(c).box(s * 4.1f, -.0f, -4.9f + i * 1.85f, s * 7.9f, .5f, -4.1f + i * 1.85f);
        }
        olive(c).box(-4.4f, 2.2f, -6f, 4.4f, 8f, 4.6f);
        olive(c).face4(new float[] {-4.4f, 2.2f, 4.6f}, new float[] {4.4f, 2.2f, 4.6f}, new float[] {4.4f, 4f, 7.4f}, new float[] {-4.4f, 4f, 7.4f}, new float[] {0, -1, .6f})
                .face4(new float[] {-4.4f, 4f, 7.4f}, new float[] {4.4f, 4f, 7.4f}, new float[] {4.4f, 8f, 4.6f}, new float[] {-4.4f, 8f, 4.6f}, new float[] {0, .7f, 1});
        for (float x : new float[] {-4.4f, 4.4f}) olive(c).face4(new float[] {x, 2.2f, 4.6f}, new float[] {x, 4f, 7.4f}, new float[] {x, 8f, 4.6f}, new float[] {x, 4f, 4.6f}, new float[] {Math.signum(x), 0, 0});
        if (!far) {
            m(c, "vent_grille", PLAIN).box(-3f, 8f, -5.6f, 3f, 8.3f, -2.4f);
            haz(c).box(-4f, 3f, -6.2f, 4f, 4.4f, -6f);
            for (int s = -1; s <= 1; s += 2) m(c, "paint_white", PLAIN).box(s * 1.8f, 4.6f, 6.8f, s * 3.4f, 5.8f, 7.2f);
            chrome(c); bar(c, 3.4f, 8f, -5.2f, 3.4f, 21f, -5.8f, .25f); black(c).box(2.9f, 21f, -6.3f, 3.9f, 22.2f, -5.3f);
        }
        ring(c, 7.8f, 3.6f, far);
        c.push().rotate(1, -yaw, 0, 0, 0);
        dark(c).box(-2.4f, 9.4f, -2.4f, 2.4f, 10.6f, 2.4f);
        sage(c).box(-3.6f, 10.6f, -1.6f, -2.4f, 17.6f, 1.6f).box(2.4f, 10.6f, -1.6f, 3.6f, 17.6f, 1.6f);
        pin(c, -3.6f, py); pin(c, 3.6f, py);
        ammoBox(c, -6.6f, 11f, -3f, -3.6f, 14.6f, 1.8f, far);
        chute(c, -4.8f, 15.2f, -1.6f, py, -.6f, far);
        gun(c).box(-.8f, 10.6f, -3.4f, .8f, 19f, -2f);              // sensor mast behind the gun
        dark(c).box(-2.6f, 19f, -4f, 2.6f, 22.3f, -1f);
        camera(c, 0, 20.7f, -.6f, 1f);
        lamp(c, be, off, 0, 22.4f, -2.8f);
        if (!far) cable(c, 0, 19f, -3.8f, 1.6f, 14f, -4.2f, 1.6f, 10f, -2.6f);
        c.push().rotate(0, pitch, 0, py, 0);
        float r = kick(be, .3f);
        dark(c).box(-1.8f, py - 1.7f, -.8f - r, 1.8f, py + 1.6f, 7f - r);
        gun(c); tube(c, 2, 0, py, 10f - r, .9f, 6f, 8);
        iron(c); tube(c, 2, 0, py, 13.8f - r, 1.2f, 2f, 8); bore(c, py, 14.8f - r, .7f);
        flash(c, be, py, 14.8f - r, .8f);
        c.pop();
        c.pop();
    }
}
