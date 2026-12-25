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

/**
 * The launch tower: a red lattice in 10-block sections, a carriage that rides up its front face and two catch arms
 * that swing on it. Pixels. Origin = the middle of the tower's foot, +z towards the launch mount. No Minecraft calls.
 */
public final class TowerModel {
    private TowerModel() {}

    public static final float HALF = 40, SECTION = 160;
    /** The nearest the drawn tower's middle may stand to the rocket's axis: a tower built closer is drawn pushed back. */
    public static final float MIN_REACH = BigModel.R + HALF + 12;

    /**
     * sections: 0 to 8 built. arms: 0 to 2 built. cy: height of the arms' top surface. angle: degrees of each arm from the
     * tower-to-mount line. reach: from the tower's middle to the rocket's axis. closed: the closed angle. time: seconds.
     */
    public record State(int sections, int arms, float cy, float angle, float reach, float closed, float time, boolean bent) {
        public State(int sections, int arms, float cy, float angle, float reach, float closed, float time) {
            this(sections, arms, cy, angle, reach, closed, time, false);
        }
    }

    /** Where an arm's hinge sits sideways so that, closed, its middle passes just outside the hull. */
    static float hingeX(float reach, float closed) {
        return Math.max(14, Math.min(HALF + 2, BigModel.R + 4 - (reach - HALF) * (float) Math.tan(Math.toRadians(closed))));
    }

    public static void draw(RenderCtx r, State s) {
        long start = System.nanoTime();
        r.noTint().glow(false);
        if (!TowerMesh.draw(r, s)) boxes(r, s);
        r.noTint().glow(false);
        net.indcomplex.client.mesh.MeshDebug.drawn(start);
    }

    private static void boxes(RenderCtx r, State s) {
        for (int i = 0; i < s.sections(); i++) section(r, i);
        float top = s.sections() * SECTION;
        if (s.sections() >= 8) crown(r, top, s.time());
        if (s.arms() > 0 && s.sections() >= 8) {
            float cy = Math.max(64, Math.min(top - 40, s.cy()));
            carriage(r, cy, top);
            arm(r, 1, s, cy);
            if (s.arms() > 1) arm(r, -1, s, cy);
        }
    }

    private static final int RED = 0xFFD2392B, RED_D = 0xFFA82A20, DARK = 0xFF3A3E46;

    private static void section(RenderCtx r, int i) {
        float y0 = i * SECTION, y1 = y0 + SECTION, h = HALF - 4;
        r.push().translate(0, y0, 0);
        if (i == 0) r.sprite("concrete").box(-HALF - 10, 0, -HALF - 10, HALF + 10, 6, HALF + 10);
        r.sprite("paint_white").tint(RED);
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
            r.box(sx * h - 4, 0, sz * h - 4, sx * h + 4, SECTION, sz * h + 4);
        r.tint(RED_D);
        for (int k = 0; k < 2; k++) {
            float a = k * 80, b = a + 80;
            r.tint(RED_D).box(-h, b - 5, h - 2, h, b, h + 2).box(-h, b - 5, -h - 2, h, b, -h + 2)
                    .box(h - 2, b - 5, -h, h + 2, b, h).box(-h - 2, b - 5, -h, -h + 2, b, h);
            // cross braces: back and both sides (the front stays clear for the carriage)
            r.tint(RED);
            beam(r, "paint_white", -h, a, -h, h, b - 4, -h, 3.6f);
            beam(r, "paint_white", h, a, -h, -h, b - 4, -h, 3.6f);
            for (int sx = -1; sx <= 1; sx += 2) {
                beam(r, "paint_white", sx * h, a, -h, sx * h, b - 4, h, 3.6f);
                beam(r, "paint_white", sx * h, a, h, sx * h, b - 4, -h, 3.6f);
            }
        }
        // guide rails for the carriage
        r.sprite("steel_bare").noTint();
        for (int sx = -1; sx <= 1; sx += 2) r.box(sx * 18 - 2, 0, h + 2, sx * 18 + 2, SECTION, h + 6);
        for (int y = 12; y < SECTION; y += 40) r.box(-20, y, h - 1, 20, y + 3, h + 3);
        // propellant pipes and a stair inside the back face
        r.sprite("pipe_steel").box(-20, 0, -h + 6, -14, SECTION, -h + 12);
        r.sprite("pipe_yellow").box(-8, 0, -h + 7, -4, SECTION, -h + 11);
        r.sprite("steel_bare").box(2, 0, -h + 8, 4, SECTION, -h + 10);
        for (int k = 0; k < 2; k++) {
            float a = k * 80;
            r.sprite("grating").box(8, a, -h + 5, h - 5, a + 2, -h + 24);
            beam(r, "grating", k == 0 ? 10 : h - 7, a + 2, -h + 30, k == 0 ? h - 7 : 10, a + 80, -h + 30, 7);
            r.sprite("paint_yellow").box(8, a + 14, -h + 24, h - 5, a + 15.4f, -h + 25.4f);
        }
        // a small work lamp on each section
        r.sprite("paint_white").glow(true).tint(0xFFFFF1C4).box(h - 2, 132, h + 4, h + 3, 137, h + 7);
        r.glow(false).noTint();
        r.pop();
    }

    private static void crown(RenderCtx r, float top, float time) {
        float h = HALF - 4;
        r.push().translate(0, top, 0);
        r.sprite("grating").noTint().box(-HALF - 6, 0, -HALF - 6, HALF + 6, 4, HALF + 6);
        r.sprite("paint_yellow");
        for (int i = -2; i <= 2; i++) {
            float p = i * 22;
            r.box(p - 0.8f, 4, -HALF - 5, p + 0.8f, 20, -HALF - 3.4f).box(-HALF - 5, 4, p - 0.8f, -HALF - 3.4f, 20, p + 0.8f)
                    .box(HALF + 3.4f, 4, p - 0.8f, HALF + 5, 20, p + 0.8f);
        }
        r.box(-HALF - 5, 19, -HALF - 5, HALF + 5, 20.6f, -HALF - 3.4f).box(-HALF - 5, 19, -HALF - 5, -HALF - 3.4f, 20.6f, HALF + 5)
                .box(HALF + 3.4f, 19, -HALF - 5, HALF + 5, 20.6f, HALF + 5);
        // winch house and the sheaves the carriage cables run over
        r.sprite("paint_dark").box(-22, 4, -26, 22, 30, 4);
        r.sprite("steel_bare").box(-24, 30, -28, 24, 33, 6);
        for (int sx = -1; sx <= 1; sx += 2) {
            r.sprite("paint_white").tint(RED).box(sx * 18 - 3, 4, -10, sx * 18 + 3, 14, h + 14);
            r.sprite("paint_dark").noTint().box(sx * 18 - 2.5f, 6, h + 8, sx * 18 + 2.5f, 18, h + 16);
        }
        // lightning mast
        r.sprite("paint_white").tint(RED);
        for (int i = 0; i < 4; i++) {
            float w = 9 - i * 1.8f, a = 33 + i * 16;
            r.box(-w - 12, a, -w - 16, -w - 10, a + 16, -w - 14).box(w - 14, a, -w - 16, w - 12, a + 16, -w - 14)
                    .box(-w - 12, a, w - 18, -w - 10, a + 16, w - 16).box(w - 14, a, w - 18, w - 12, a + 16, w - 16);
            r.box(-12 - w, a + 14, -16 - w, -12 + w, a + 16, -16 + w);
        }
        r.sprite("chrome").noTint().box(-13, 97, -17, -11, 128, -15);
        boolean on = time % 1.4f < 0.7f;
        r.sprite("paint_white").glow(on).tint(on ? 0xFFFF3428 : 0xFF5A1612).box(-15, 126, -19, -9, 132, -13);
        r.glow(false).noTint();
        r.pop();
    }

    private static void carriage(RenderCtx r, float cy, float top) {
        float z = HALF - 2;
        r.sprite("paint_dark").noTint();
        for (int sx = -1; sx <= 1; sx += 2) {
            r.box(sx * (HALF + 2) - 5, cy - 60, z, sx * (HALF + 2) + 5, cy + 2, z + 10);      // side posts
            r.box(sx * (HALF + 2) - 5, cy - 60, -HALF + 6, sx * (HALF + 2) + 3, cy - 50, z);  // the sleeve round the sides
            r.box(sx * (HALF + 2) - 5, cy - 12, -HALF + 6, sx * (HALF + 2) + 3, cy - 2, z);
        }
        r.box(-HALF - 6, cy - 14, z + 2, HALF + 6, cy - 2, z + 10).box(-HALF - 6, cy - 60, z + 2, HALF + 6, cy - 50, z + 10);
        r.sprite("warning_stripes").box(-HALF + 3, cy - 36, z + 4, HALF - 3, cy - 28, z + 9);
        r.sprite("steel_bare");
        for (int sx = -1; sx <= 1; sx += 2)
            for (float y : new float[] {cy - 52, cy - 10}) r.box(sx * 18 - 5, y, z - 2, sx * 18 + 5, y + 8, z + 3);
        cables(r, cy, top);
    }

    /** The two cables from the carriage up to the crown. */
    static void cables(RenderCtx r, float cy, float top) {
        float z = HALF - 2;
        r.sprite("steel_bare").noTint();
        for (int sx = -1; sx <= 1; sx += 2)
            if (top > cy + 4) r.box(sx * 18 - 0.8f, cy, z + 11, sx * 18 + 0.8f, top + 12, z + 12.6f);
    }

    /** One arm, in its own frame: +z along the arm from the hinge. */
    static void arm(RenderCtx r, int side, State s, float cy) {
        float hx = hingeX(s.reach(), s.closed()), hz = HALF + 8;
        float len = (s.reach() - hz) / (float) Math.cos(Math.toRadians(s.closed())) + 60;
        r.push().translate(side * hx, cy, hz);
        r.sprite("steel_bare").noTint().box(-6, -56, -5, 6, 3, 5);                                  // hinge
        r.sprite("paint_dark").box(-7, -52, -6, 7, -44, 6).box(-7, -12, -6, 7, -4, 6);
        r.rotate(1, side * s.angle(), 0, 0, 0);
        boolean bent = s.bent() && side > 0;
        if (bent) {
            // the arm that was struck: the root holds, the rest is kinked down and sideways and burnt black
            r.sprite("paint_dark").tint(DARK).box(-3, -8, 0, 3, -2, len * 0.3f);
            beam(r, "paint_dark", 0, -48, 0, 0, -40, len * 0.3f, 5);
            r.sprite("cast_iron").tint(0xFF2A211C).box(-4.5f, -46, len * 0.3f - 5, 4.5f, 0, len * 0.3f + 4);
            r.translate(0, -5, len * 0.3f).rotate(0, 17, 0, 0, 0).rotate(1, side * 9, 0, 0, 0).translate(0, 5, -len * 0.3f);
            r.sprite("cast_iron").tint(0xFF3A2E28).box(-3.2f, -8.2f, len * 0.3f, 3.2f, -1.8f, len);
            for (float z = len * 0.3f; z < len - 8; z += 29) r.tint(0xFF100C0A).box(-3.5f, -8.5f, z, 3.5f, -1.5f, z + 13);
        } else {
            r.sprite("paint_dark").tint(DARK);
            r.box(-3, -8, 0, 3, -2, len);                                                            // top chord
        }
        beam(r, "paint_dark", 0, bent ? -40 : -48, bent ? len * 0.3f : 0, 0, -22, len * 0.82f, 5);    // bottom chord
        beam(r, "paint_dark", 0, -22, len * 0.82f, 0, -6, len, 4);
        r.tint(0xFF565C66);
        int n = Math.max(3, Math.round(len / 34));
        for (int i = 0; i <= n; i++) {
            float z = len * i / (float) n, low = bottom(z, len);
            if (bent && z < len * 0.3f) continue;
            r.box(-2, low, z - 1.8f, 2, -6, z + 1.8f);
            if (i < n) beam(r, "paint_dark", 0, low, z, 0, -7, len * (i + 1) / (float) n, 2.6f);
        }
        // the rail the pins come down on
        r.sprite("steel_bare").tint(bent ? 0xFF5A463A : 0xFFFFFFFF).box(-3.6f, -2, bent ? len * 0.3f + 4 : 14, 3.6f, 0, len - 2);
        r.noTint();
        r.sprite("warning_stripes").box(-3.8f, -8.2f, len - 16, 3.8f, -1.8f, len + 1);
        r.sprite("paint_white").tint(RED).box(-4, -9, len - 2, 4, 2, len + 3);
        r.noTint();
        r.pop();
        // hydraulic ram from the carriage to a third of the way out
        double a = Math.toRadians(s.angle());
        float along = Math.min(len * 0.34f, 60);
        float ex = side * (hx + (float) Math.sin(a) * along), ez = hz + (float) Math.cos(a) * along;
        float bx = side * 8, bz = hz + 2, mx = (ex + bx) / 2, mz = (ez + bz) / 2;
        beam(r, "cast_iron", bx, cy - 30, bz, mx, cy - 24, mz, 6);
        beam(r, "chrome", mx, cy - 24, mz, ex, cy - 18, ez, 3.4f);
    }

    private static float bottom(float z, float len) {
        return z <= len * 0.82f ? -48 + 26 * z / (len * 0.82f) : -22 + 16 * (z - len * 0.82f) / (len * 0.18f);
    }

    private static void beam(RenderCtx r, String sprite, float x0, float y0, float z0, float x1, float y1, float z1, float t) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.01f) return;
        r.push().translate(x0, y0, z0);
        r.rotate(1, (float) Math.toDegrees(Math.atan2(dx, dz)), 0, 0, 0);
        r.rotate(0, (float) Math.toDegrees(Math.acos(dy / len)), 0, 0, 0);
        r.sprite(sprite).box(-t / 2, 0, -t / 2, t / 2, len, t / 2);
        r.pop();
    }
}
