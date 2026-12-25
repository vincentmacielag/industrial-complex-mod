/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render.big;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.space.flight.big.BigPath;

/**
 * The Anvil booster, the Argosy ship and the stack of both, drawn from parts. Units are pixels (16 = 1 block).
 * Origin = engine exit plane on the long axis, +y up. +z of the ship is its belly (dark tiles); the catch pins stick
 * out along x on both bodies. No Minecraft calls here, so the pictures script can draw it without the game.
 *
 * Every surface of revolution goes through RenderCtx.arc: it is wound to face out, so nothing shows its inside.
 */
public final class BigModel {
    private BigModel() {}

    public static final int SIDES = 32;
    /** Hull radius in pixels (5 blocks across). */
    public static final float R = 40;
    /** Heights in blocks. The ship stands on the booster's hot-stage ring, so the stack is their sum. */
    public static final float BOOSTER = (float) BigPath.BOOSTER_LEN, SHIP = (float) BigPath.SHIP_LEN, STACK = BOOSTER + SHIP;
    /** Underside of the catch pins above the body's origin, in pixels: the tower arms' top surface goes here. */
    public static final float BOOSTER_PIN = (float) BigPath.BOOSTER_PIN * 16, SHIP_PIN = (float) BigPath.SHIP_PIN * 16;
    /** How far a catch pin reaches from the hull axis. */
    public static final float PIN_OUT = R + 10;

    /**
     * fins: grid fin tilt, -1 to 1. flaps: 0 folded back to 1 out. lit: engine mask (used for the glow in the bells).
     * soot: 0 clean to 1. flights: painted number (0 = none). deploy: ticks since the side slot began to open (PayloadSlot), below 0 = shut.
     */
    public record Art(float fins, float flaps, long lit, float soot, int flights, float deploy) {
        public static Art idle(int flights) { return new Art(0, 1, 0, 0, flights, -1); }
    }

    public static boolean is(String model) {
        return "anvil_stack".equals(model) || "anvil_booster".equals(model) || "argosy_ship".equals(model);
    }

    /** Height in blocks. */
    public static float height(String model) {
        return "anvil_stack".equals(model) ? STACK : "anvil_booster".equals(model) ? BOOSTER : SHIP;
    }

    /**
     * Engines in pixels, {x, z, exit radius}; index = bit in Pose.lit. Anvil (booster and stack): bits 0-2 centre,
     * 3-12 middle ring, 13-32 outer ring. Argosy: bits 0-2 sea level, 3-5 vacuum.
     */
    public static float[][] engines(String model) {
        if ("argosy_ship".equals(model)) {
            float[][] e = new float[6][];
            for (int i = 0; i < 3; i++) {
                e[i] = at(Math.PI * 2 * i / 3, 11, 7.5f);
                e[i + 3] = at(Math.PI * 2 * i / 3 + Math.PI / 3, 27, 11.5f);
            }
            return e;
        }
        float[][] e = new float[33][];
        for (int i = 0; i < 3; i++) e[i] = at(Math.PI * 2 * i / 3, 6.4f, 5.2f);
        for (int i = 0; i < 10; i++) e[i + 3] = at(Math.PI * 2 * i / 10, 19, 5.2f);
        for (int i = 0; i < 20; i++) e[i + 13] = at(Math.PI * 2 * (i + 0.5) / 20, 33.5f, 5.0f);
        return e;
    }
    private static float[] at(double a, float radius, float exit) {
        return new float[] {(float) Math.sin(a) * radius, (float) Math.cos(a) * radius, exit};
    }

    public static void draw(RenderCtx r, String model, Art a) {
        long start = System.nanoTime();
        r.noTint().glow(false);
        if (!BigMesh.draw(r, model, a)) switch (model) {
            case "anvil_booster" -> booster(r, a);
            case "argosy_ship" -> ship(r, a);
            case "anvil_stack" -> {
                booster(r, a);
                r.push().translate(0, BOOSTER * 16, 0);
                ship(r, new Art(0, a.flaps(), 0, a.soot() * 0.3f, 0, -1));
                r.pop();
            }
            default -> { }
        }
        r.noTint().glow(false);
        net.indcomplex.client.mesh.MeshDebug.drawn(start);
    }

    // ------------------------------------------------------------------ shared skin
    /** Bare stainless. */
    private static final String STEELS = "chrome";
    private static final int STEEL = 0xC9CED4, STEEL_B = 0xBAC0C8, WELD = 0x767D86, SOOT = 0x4A443E;

    private static int tone(int rgb, float soot) { return 0xFF000000 | mix(rgb, SOOT, soot); }

    /** A round wall from y0 to y1, facing out. */
    private static void wall(RenderCtx r, float y0, float y1, float radius) { r.arc(y0, radius, y1, radius, SIDES, 0, SIDES); }

    /** Welded steel barrel sections: alternate tone, a raised seam between each, staggered vertical welds. */
    private static void barrel(RenderCtx r, float y0, float y1, float soot, float sootTo) {
        float step = 22;
        int n = Math.max(1, Math.round((y1 - y0) / step));
        float h = (y1 - y0) / n;
        for (int i = 0; i < n; i++) {
            float y = y0 + i * h;
            float k = soot <= 0 ? 0 : soot * clamp(1.1f - (y - y0) / Math.max(1, sootTo - y0));
            float grain = (i * 7 % 5) / 5f * 0.5f;
            r.sprite(STEELS).tint(tone(mix(STEEL, STEEL_B, i % 2 == 0 ? grain : 1 - grain), k));
            for (int y2 = 0; y2 < 2; y2++) wall(r, y + y2 * h / 2, y + (y2 + 1) * h / 2, R);
            r.tint(tone(WELD, k * 0.6f));
            r.arc(y - 0.7f, R, y - 0.3f, R + 0.45f, SIDES, 0, SIDES);
            r.arc(y - 0.3f, R + 0.45f, y + 0.5f, R + 0.45f, SIDES, 0, SIDES);
            r.arc(y + 0.5f, R + 0.45f, y + 0.9f, R, SIDES, 0, SIDES);
            for (int s = 0; s < 2; s++) {                                     // the seam up each sheet
                r.push().rotate(1, (i * 67 + s * 180 + 31) % 360, 0, 0, 0);
                r.box(-0.35f, y + 0.9f, R - 0.3f, 0.35f, y + h - 0.7f, R + 0.2f);
                r.pop();
            }
        }
        r.noTint();
    }

    private static void bell(RenderCtx r, float x, float z, float len, float exit, boolean lit) {
        float throat = exit * 0.42f;
        float[][] p = {{0, exit}, {len * 0.3f, exit * 0.9f}, {len * 0.62f, exit * 0.7f}, {len, throat}};
        r.push().translate(x, 0, z);
        int sides = exit > 8 ? 16 : 10;
        for (int i = 0; i + 1 < p.length; i++) {
            r.sprite("carbon").tint(0xFF9C8F86).arc(p[i][0], p[i][1], p[i + 1][0], p[i + 1][1], sides, 0, sides);
            // the inside, so a bell seen from below is open
            r.tint(lit ? 0xFFFFD9A0 : 0xFF3E2C28).glow(lit)
                    .arc(p[i + 1][0], p[i + 1][1] * 0.96f, p[i][0], p[i][1] * 0.96f, sides, 0, sides);
            r.glow(false);
        }
        r.sprite(STEELS).tint(0xFFD7DCE2).arc(0, exit + 0.3f, 1.4f, exit + 0.15f, sides, 0, sides);
        r.arc(len * 0.62f - 0.6f, exit * 0.7f + 0.5f, len * 0.62f + 0.6f, exit * 0.7f + 0.3f, sides, 0, sides);
        r.sprite("copper_coil").noTint().arc(len, throat * 1.5f, len + 4, throat * 1.2f, sides, 0, sides);
        r.arc(len + 4, throat * 1.2f, len + 4.2f, 0.1f, sides, 0, sides);
        r.pop();
    }

    /** Catch pins on both x sides, their undersides at height y. */
    private static void pins(RenderCtx r, float y) {
        for (int s = -1; s <= 1; s += 2) {
            r.sprite("paint_dark").box(s * (R - 2), y, -7, s * (R + 1.4f), y + 12, 7);
            r.sprite(STEELS).tint(0xFFDDE2E8).box(s * R, y, -3.5f, s * PIN_OUT, y + 7, 3.5f);
            r.sprite("paint_dark").noTint().box(s * (PIN_OUT - 2), y - 0.4f, -4, s * (PIN_OUT + 0.6f), y + 7.4f, 4);
        }
    }

    // ------------------------------------------------------------------ Anvil
    private static void booster(RenderCtx r, Art a) {
        float[][] e = engines("anvil_booster");
        for (int i = 0; i < e.length; i++) bell(r, e[i][0], e[i][1], 20, e[i][2], (a.lit() >> i & 1) != 0);
        // base heat shield above the chambers, seen from below
        r.sprite("carbon").tint(0xFF55504C).arc(23, 0.5f, 23, R - 0.5f, SIDES, 0, SIDES);
        // aft skirt: darker, with a heavy lower ring
        float soot = a.soot();
        r.sprite(STEELS).tint(tone(0x6F757E, soot)).arc(12, R + 0.3f, 14, R + 1.3f, SIDES, 0, SIDES);
        wall(r, 14, 19, R + 1.3f);
        r.arc(19, R + 1.3f, 21, R, SIDES, 0, SIDES);
        r.tint(tone(0x3C4046, soot)).arc(23, R - 0.6f, 12, R - 0.6f, SIDES, 0, SIDES);                  // inside of the skirt
        r.tint(tone(0x9AA1AA, soot));
        wall(r, 21, 36, R); wall(r, 36, 52, R);
        for (int i = 0; i < 16; i++) {                                                                 // hold-down sockets
            r.push().rotate(1, i * 22.5f + 11, 0, 0, 0);
            r.sprite("paint_dark").box(-2.5f, 22, R - 1, 2.5f, 34, R + 0.9f);
            r.pop();
        }
        barrel(r, 52, 592, soot, 260);
        // two long chines low down and the raceway up one side
        for (int s = 0; s < 2; s++) {
            r.push().rotate(1, s * 180, 0, 0, 0);
            r.sprite(STEELS).tint(tone(0x8D949D, soot)).box(-6, 24, R - 1, 6, 206, R + 3);
            r.box(-4, 206, R - 1, 4, 214, R + 2.2f).box(-2.5f, 214, R - 1, 2.5f, 222, R + 1.4f);
            r.sprite("paint_dark").noTint().box(-0.5f, 30, R + 2.8f, 0.5f, 200, R + 3.3f);
            r.pop();
        }
        r.push().rotate(1, 28, 0, 0, 0);
        r.sprite("paint_dark").tint(0xFF9098A2).box(-2, 40, R - 1, 2, 588, R + 1.6f);
        r.pop();
        boosterMarks(r, a);
        pins(r, BOOSTER_PIN);
        // four grid fins, always out
        for (int i = 0; i < 4; i++) gridFin(r, 45 + i * 90, a.fins() * (i < 2 ? 1 : -1));
        hotStageRing(r, soot);
    }

    private static void gridFin(RenderCtx r, float az, float tilt) {
        r.push().rotate(1, az, 0, 0, 0).translate(0, 618, R);
        r.sprite("paint_dark").box(-7, -7, -1.5f, 7, 9, 4);                            // hinge housing
        r.sprite(STEELS).tint(0xFFB4BAC2).box(-3, -2, 3, 3, 3, 8);
        r.rotate(0, clamp(Math.abs(tilt)) * 22 * Math.signum(tilt), 0, 0, 6);
        float w = 16, z0 = 7, z1 = 39;
        r.sprite(STEELS).tint(0xFF7E858F);
        r.box(-w, -3, z0, -w + 2, 4, z1).box(w - 2, -3, z0, w, 4, z1).box(-w, -3, z0, w, 4, z0 + 2.4f).box(-w, -3, z1 - 2, w, 4, z1);
        r.tint(0xFF9AA1AB);
        for (float x = -w + 6.5f; x < w - 3; x += 6.4f) r.box(x - 0.5f, -1.5f, z0 + 1, x + 0.5f, 2.5f, z1 - 1);
        for (float z = z0 + 7; z < z1 - 3; z += 6.4f) r.box(-w + 1, -1.5f, z - 0.5f, w - 1, 2.5f, z + 0.5f);
        r.noTint();
        r.pop();
    }

    /** The vented ring the ship sits on: open slats, a scorched dome inside. */
    private static void hotStageRing(RenderCtx r, float soot) {
        r.sprite(STEELS).tint(tone(0x8A9099, soot));
        r.arc(592, R, 593, R + 1.2f, SIDES, 0, SIDES);
        wall(r, 593, 598, R + 1.2f);
        r.arc(598, R + 1.2f, 599, R - 4, SIDES, 0, SIDES);
        // the dome under the ship, blackened by its exhaust
        r.sprite("cast_iron").tint(0xFF8A7A70);
        float[][] dome = {{594, R - 5}, {606, R - 8}, {614, R - 16}, {619, R - 28}, {621, 0.5f}};
        for (int i = 0; i + 1 < dome.length; i++) r.arc(dome[i][0], dome[i][1], dome[i + 1][0], dome[i + 1][1], SIDES, 0, SIDES);
        r.arc(599, R - 4, 599, R - 8, SIDES, 0, SIDES);
        for (int i = 0; i < 20; i++) {                                                   // vent slats
            r.push().rotate(1, i * 18 + 9, 0, 0, 0);
            r.sprite(STEELS).tint(tone(0xA8AFB8, soot)).box(-2.2f, 598, R - 4, 2.2f, 632, R + 0.6f);
            r.sprite("paint_dark").noTint().box(-0.6f, 598, R + 0.4f, 0.6f, 632, R + 1.1f);
            r.pop();
        }
        r.sprite(STEELS).tint(tone(0xB4BAC3, soot));
        r.arc(631, R - 4, 632, R + 1.1f, SIDES, 0, SIDES);
        wall(r, 632, 639, R + 1.1f);
        r.arc(639, R + 1.1f, 640, R - 5, SIDES, 0, SIDES);
        r.tint(0xFF50545C).arc(640, R - 5, 631, R - 5, SIDES, 0, SIDES);
        r.noTint();
    }

    // ------------------------------------------------------------------ Argosy
    /** Hull radius at height y (pixels) of the ship. */
    static float hull(float y) {
        if (y <= 320) return R;
        float t = clamp((y - 320) / 160f);
        return Math.max(1.5f, R * (float) Math.pow(1 - t * t, 0.62));
    }

    private static void ship(RenderCtx r, Art a) {
        float[][] e = engines("argosy_ship");
        for (int i = 0; i < 3; i++) bell(r, e[i][0], e[i][1], 24, e[i][2], (a.lit() >> i & 1) != 0);
        for (int i = 3; i < 6; i++) bell(r, e[i][0], e[i][1], 30, e[i][2], (a.lit() >> i & 1) != 0);
        r.sprite("carbon").tint(0xFF55504C).arc(36, 0.5f, 36, R - 0.5f, SIDES, 0, SIDES);
        float soot = a.soot();
        r.sprite(STEELS).tint(tone(0x3C4046, soot)).arc(36, R - 0.8f, 3, R - 0.8f, SIDES, 0, SIDES);   // inside the skirt
        r.tint(tone(0x8D949D, soot)).arc(2, R, 4, R + 0.6f, SIDES, 0, SIDES);
        wall(r, 4, 8, R + 0.6f);
        r.arc(2, R - 0.8f, 2, R, SIDES, 0, SIDES);
        barrel(r, 8, 320, soot, 120);
        // nose
        int n = 14;
        for (int i = 0; i < n; i++) {
            float y0 = 320 + 160f * i / n, y1 = 320 + 160f * (i + 1) / n;
            r.sprite(STEELS).tint(tone(i % 2 == 0 ? STEEL : mix(STEEL, STEEL_B, 0.6f), 0)).arc(y0, hull(y0), y1, hull(y1), SIDES, 0, SIDES);
            if (i % 3 == 0 && i > 0) r.tint(tone(WELD, 0)).arc(y0 - 0.6f, hull(y0 - 0.6f) + 0.4f, y0 + 0.6f, hull(y0 + 0.6f) + 0.4f, SIDES, 0, SIDES);
        }
        r.tint(tone(STEEL_B, 0)).arc(480, hull(480), 483, 0.2f, SIDES, 0, SIDES);
        // heat tiles over the whole belly half
        r.sprite("indcomplex:block/machine/big_tile").noTint();
        int half = SIDES / 2;
        for (float y = 3; y < 320; y += 16) r.arc(y, R + 0.8f, Math.min(320, y + 16), R + 0.8f, SIDES, 0, half);
        for (int i = 0; i < n; i++) {
            float y0 = 320 + 160f * i / n, y1 = 320 + 160f * (i + 1) / n;
            r.arc(y0, hull(y0) + 0.8f, y1, hull(y1) + 0.8f, SIDES, 0, half);
        }
        r.arc(480, hull(480) + 0.8f, 484, 0.2f, SIDES, 0, half);
        shipMarks(r, a);
        pins(r, SHIP_PIN);
        flaps(r, a);
        r.sprite("chrome").noTint().box(-0.5f, 480, -0.5f, 0.5f, 492, 0.5f);
    }

    static void boosterMarks(RenderCtx r, Art a) {
        // name down two sides
        for (float az : new float[] {315, 135}) word(r, "ANVIL", R + 0.7f, 430, 3.2f, 0xFF1C2430, az);
        if (a.flights() > 0) number(r, a.flights(), R + 0.7f, 470, 3f, 0xFF1C2430);
    }

    /** Tile edge line, payload door (and what leaves it), name and number. */
    static void shipMarks(RenderCtx r, Art a) {
        tileEdge(r);
        PayloadSlot.draw(r, a.deploy());                     // side slot and what leaves it
        for (float az : new float[] {180}) word(r, "ARGOSY", R + 0.8f, 232, 2.6f, 0xFF1C2430, az);
        if (a.flights() > 0) number(r, a.flights(), R + 0.7f, 254, 2.4f, 0xFF1C2430);
    }

    static void flaps(RenderCtx r, Art a) {
        float fold = (1 - clamp(a.flaps())) * 68;
        for (int side = -1; side <= 1; side += 2) {
            flap(r, side, fold, AFT_FLAP, 22);
            flap(r, side, fold, FORE_FLAP, 17);
        }
    }

    /** The two flap outlines, {height, width} in pixels from the bottom up (also traced by the entry glow). */
    static final float[][] AFT_FLAP = {{14, 24}, {50, 36}, {96, 35}, {152, 18}};
    static final float[][] FORE_FLAP = {{366, 22}, {384, 27}, {410, 24}, {452, 9}};

    /**
     * A body flap on side s (+x or -x). outline = {height, width} points from the bottom up. It hinges on the hull about the
     * long direction; fold turns it towards the leeward side (-z). Tiles in front, steel behind, a dark edge. Built from
     * slanted faces that follow the outline and the hull, so no edge is stepped.
     */
    private static void flap(RenderCtx r, int s, float fold, float[][] outline, float hinge) {
        float cos = (float) Math.cos(Math.toRadians(fold)), sin = (float) Math.sin(Math.toRadians(fold));
        float[] front = turned(s, cos, sin, 0, 1), back = turned(s, cos, sin, 0, -1), out = turned(s, cos, sin, 1, 0);
        for (int i = 0; i + 1 < outline.length; i++) {
            float[] a = outline[i], b = outline[i + 1];
            int rows = Math.max(1, (int) Math.ceil((b[0] - a[0]) / 16));
            for (int j = 0; j < rows; j++) {
                float y0 = a[0] + (b[0] - a[0]) * j / rows, y1 = a[0] + (b[0] - a[0]) * (j + 1) / rows;
                float w0 = a[1] + (b[1] - a[1]) * j / rows, w1 = a[1] + (b[1] - a[1]) * (j + 1) / rows;
                int cols = (int) Math.ceil(Math.max(w0, w1) / 16);
                for (int c = 0; c < cols; c++) {
                    float d0 = 3 + (w0 - 3) * c / cols, d1 = 3 + (w0 - 3) * (c + 1) / cols;
                    float e0 = 3 + (w1 - 3) * c / cols, e1 = 3 + (w1 - 3) * (c + 1) / cols;
                    r.sprite("indcomplex:block/machine/big_tile").noTint().face4(at(s, cos, sin, y0, d0, 2.4f), at(s, cos, sin, y0, d1, 2.4f),
                            at(s, cos, sin, y1, e1, 2.4f), at(s, cos, sin, y1, e0, 2.4f), front);
                    r.sprite(STEELS).tint(0xFFAAB1BA).face4(at(s, cos, sin, y0, d0, -2.2f), at(s, cos, sin, y0, d1, -2.2f),
                            at(s, cos, sin, y1, e1, -2.2f), at(s, cos, sin, y1, e0, -2.2f), back);
                }
                // the dark edge: its outer face, and a lip on both sides
                r.sprite("carbon").noTint().face4(at(s, cos, sin, y0, w0 + 0.6f, -2.4f), at(s, cos, sin, y0, w0 + 0.6f, 2.6f),
                        at(s, cos, sin, y1, w1 + 0.6f, 2.6f), at(s, cos, sin, y1, w1 + 0.6f, -2.4f), out);
                r.face4(at(s, cos, sin, y0, w0 - 0.8f, 2.6f), at(s, cos, sin, y0, w0 + 0.6f, 2.6f), at(s, cos, sin, y1, w1 + 0.6f, 2.6f), at(s, cos, sin, y1, w1 - 0.8f, 2.6f), front);
                r.face4(at(s, cos, sin, y0, w0 - 0.8f, -2.4f), at(s, cos, sin, y0, w0 + 0.6f, -2.4f), at(s, cos, sin, y1, w1 + 0.6f, -2.4f), at(s, cos, sin, y1, w1 - 0.8f, -2.4f), back);
            }
        }
        // the bottom and top ends
        for (int end = 0; end < 2; end++) {
            float[] p = outline[end == 0 ? 0 : outline.length - 1];
            r.sprite("carbon").noTint().face4(at(s, cos, sin, p[0], 3, -2.4f), at(s, cos, sin, p[0], p[1] + 0.6f, -2.4f),
                    at(s, cos, sin, p[0], p[1] + 0.6f, 2.6f), at(s, cos, sin, p[0], 3, 2.6f), new float[] {0, end == 0 ? -1 : 1, 0});
        }
        // hinge fairing
        float bottom = outline[0][0], top = outline[outline.length - 1][0];
        for (float y = bottom; y < top - 1; y += hinge) {
            float y1 = Math.min(top, y + hinge);
            float root = hull((y + y1) / 2) - 1.2f;
            r.sprite("paint_dark").tint(0xFF7A8088).box(s * (root - 2), y + 1, -3.2f, s * (root + 3.4f), y1 - 1, 3.6f);
        }
        r.noTint();
    }
    /** A flap point: d out from the hinge, z through the thickness, turned by the fold. */
    private static float[] at(int s, float cos, float sin, float y, float d, float z) {
        return new float[] {s * (hull(y) - 1.2f + d * cos + z * sin), y, -d * sin + z * cos};
    }
    private static float[] turned(int s, float cos, float sin, float d, float z) {
        return new float[] {s * (d * cos + z * sin), 0, -d * sin + z * cos};
    }

    /** The dark line where the tiles end, down both sides to the nose: one smooth band that follows the hull. */
    private static void tileEdge(RenderCtx r) {
        r.sprite("carbon").noTint();
        for (int s = -1; s <= 1; s += 2) {
            float y0 = 3;
            while (y0 < 479.9f) {
                float y1 = Math.min(480, y0 + (y0 < 320 ? Math.min(16, 320 - y0) : 8));
                float a = hull(y0), b = hull(y1);
                float ai = Math.max(0, a - 1.4f), bi = Math.max(0, b - 1.4f);
                r.face4(new float[] {s * ai, y0, 1.1f}, new float[] {s * (a + 1.3f), y0, 1.1f}, new float[] {s * (b + 1.3f), y1, 1.1f}, new float[] {s * bi, y1, 1.1f}, new float[] {0, 0, 1});
                r.face4(new float[] {s * ai, y0, -0.6f}, new float[] {s * (a + 1.3f), y0, -0.6f}, new float[] {s * (b + 1.3f), y1, -0.6f}, new float[] {s * bi, y1, -0.6f}, new float[] {0, 0, -1});
                r.face4(new float[] {s * (a + 1.3f), y0, -0.6f}, new float[] {s * (a + 1.3f), y0, 1.1f}, new float[] {s * (b + 1.3f), y1, 1.1f}, new float[] {s * (b + 1.3f), y1, -0.6f}, new float[] {s, 0, 0});
                y0 = y1;
            }
        }
    }

    // ------------------------------------------------------------------ letters
    private static int[] glyph(char c) {
        return switch (c) {
            case 'A' -> new int[] {7, 5, 7, 5, 5}; case 'G' -> new int[] {7, 4, 5, 5, 7}; case 'I' -> new int[] {7, 2, 2, 2, 7};
            case 'L' -> new int[] {4, 4, 4, 4, 7}; case 'N' -> new int[] {5, 7, 7, 7, 5}; case 'O' -> new int[] {7, 5, 5, 5, 7};
            case 'R' -> new int[] {6, 5, 6, 6, 5}; case 'S' -> new int[] {7, 4, 7, 1, 7}; case 'V' -> new int[] {5, 5, 5, 5, 2};
            case 'Y' -> new int[] {5, 5, 2, 2, 2};
            case '0' -> new int[] {7, 5, 5, 5, 7}; case '1' -> new int[] {2, 6, 2, 2, 7}; case '2' -> new int[] {7, 1, 7, 4, 7};
            case '3' -> new int[] {7, 1, 7, 1, 7}; case '4' -> new int[] {5, 5, 7, 1, 1}; case '5' -> new int[] {7, 4, 7, 1, 7};
            case '6' -> new int[] {7, 4, 7, 5, 7}; case '7' -> new int[] {7, 1, 1, 1, 1}; case '8' -> new int[] {7, 5, 7, 5, 7};
            case '9' -> new int[] {7, 5, 7, 1, 7}; default -> new int[] {0, 0, 0, 0, 0};
        };
    }

    private static void word(RenderCtx r, String text, float radius, float top, float px, int argb, float az) {
        r.push().rotate(1, az, 0, 0, 0);
        float y = top;
        for (char c : text.toCharArray()) { letter(r, c, -1.5f * px, y, radius, px, argb); y -= 6 * px; }
        r.pop();
    }

    private static void number(RenderCtx r, int n, float radius, float top, float px, int argb) {
        String s = Integer.toString(Math.min(n, 99));
        for (float az : new float[] {225, 45}) {
            if (az == 45 && radius > R) continue;
            r.push().rotate(1, az, 0, 0, 0);
            float x = -(s.length() * 4 - 1) * px / 2;
            for (char c : s.toCharArray()) { letter(r, c, x, top, radius, px, argb); x += 4 * px; }
            r.pop();
        }
    }

    private static void letter(RenderCtx r, char c, float x, float top, float radius, float px, int argb) {
        int[] g = glyph(c);
        r.sprite("paint_white").tint(argb);
        for (int row = 0; row < 5; row++)
            for (int col = 0; col < 3; col++)
                if ((g[row] >> (2 - col) & 1) != 0)
                    r.box(x + col * px, top - (row + 1) * px, radius - 1.2f, x + (col + 1) * px, top - row * px, radius);
        r.noTint();
    }

    private static int mix(int a, int b, float k) {
        k = clamp(k);
        int rr = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k);
        int g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * k);
        return rr << 16 | g << 8 | bl;
    }
    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
}
