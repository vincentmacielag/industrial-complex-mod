/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render;

import net.indcomplex.client.model.RenderCtx;

/**
 * The big shapes of the six facility pieces (drawn only, no collision). Pixels; origin = the block's lowest corner,
 * so the block's own centre is at (8, *, 8). Designed facing north; the renderer turns them.
 * No Minecraft calls here, so the pictures script can draw it without the game.
 */
public final class PieceModel {
    private PieceModel() {}

    /**
     * clamp: 0 closed to 1 swung open. holds: radius of the vehicle held (pixels, 0 = none). lamp: landing pad lamp colour.
     * yaw/pitch: where the dish looks (degrees). venting: frost on the tank. time: seconds.
     */
    public record State(float clamp, float holds, int lamp, float yaw, float pitch, boolean venting, boolean busy, float time) {
        public static State idle(float time) { return new State(1, 0, GREEN, 0, 35, false, false, time); }
    }
    public static final int GREEN = 0xFF38E060, AMBER = 0xFFFFB020, RED = 0xFFFF3428;

    public static void draw(RenderCtx r, String piece, State s) {
        r.noTint().glow(false);
        switch (piece) {
            case "launch_mount" -> mount(r, s);
            case "landing_pad" -> pad(r, s);
            case "flight_console" -> console(r, s);
            case "tracking_dish" -> dish(r, s);
            case "propellant_tank" -> tank(r, s);
            case "flame_deflector" -> deflector(r);
            default -> { }
        }
        r.noTint().glow(false);
    }

    /** A 9 x 9 launch table, 4 high, with the flame hole in the middle. A vehicle stands with its engines at height 5. */
    private static void mount(RenderCtx r, State s) {
        r.push().translate(8, 0, 8);
        r.sprite("concrete").box(-76, 0, -76, -24, 1.5f, 76).box(24, 0, -76, 76, 1.5f, 76).box(-24, 0, -76, 24, 1.5f, -24);
        r.sprite("concrete").tint(0xFF6A665F).box(-24, 0, 24, 24, 1.6f, 76);        // scorched trench out the back
        r.noTint();
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            r.sprite("paint_dark").box(sx * 54 - 7, 1, sz * 54 - 7, sx * 54 + 7, 52, sz * 54 + 7);
            r.sprite("steel_bare").box(sx * 54 - 10, 1, sz * 54 - 10, sx * 54 + 10, 4, sz * 54 + 10);
        }
        for (int i = 0; i < 3; i++) {                                                 // braces on the three closed sides
            r.push().rotate(1, i == 0 ? 180 : i == 1 ? 90 : -90, 0, 0, 0);
            beam(r, "steel_bare", -48, 6, 54, 48, 48, 54, 4);
            beam(r, "steel_bare", 48, 6, 54, -48, 48, 54, 4);
            r.pop();
        }
        // deck frame around the hole
        r.sprite("steel_bare").box(-72, 52, -72, 72, 62, -24).box(-72, 52, 24, 72, 62, 72).box(-72, 52, -24, -24, 62, 24).box(24, 52, -24, 72, 62, 24);
        r.sprite("grating").box(-70, 62, -70, 70, 64, -24).box(-70, 62, 24, 70, 64, 70).box(-70, 62, -24, -24, 64, 24).box(24, 62, -24, 70, 64, 24);
        r.sprite("warning_stripes").box(-72, 60, -72, 72, 64.3f, -70).box(-72, 60, 70, 72, 64.3f, 72).box(-72, 60, -70, -70, 64.3f, 70).box(70, 60, -70, 72, 64.3f, 70);
        r.sprite("cast_iron").box(-27, 50, -27, 27, 64.2f, -24).box(-27, 50, 24, 27, 64.2f, 27).box(-27, 50, -24, -24, 64.2f, 24).box(24, 50, -24, 27, 64.2f, 24);
        // flame deflector under the hole: a steel wedge that turns the exhaust sideways
        for (int i = 0; i < 6; i++) r.sprite("cast_iron").tint(0xFFB0A8A0).box(-26 + i * 4, 1 + i * 4, -22 + i * 3, 26 - i * 4, 5 + i * 4, 22 - i * 3);
        r.noTint();
        // four hold-down clamps
        float grip = s.holds() > 0 ? s.holds() + 0.6f : 17;
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, i * 90, 0, 0, 0);
            float wide = s.holds() > 30 ? 14 : 0, tip = grip - wide;      // the big booster: the clamps stand further out
            r.translate(0, 0, wide);
            r.sprite("paint_dark").box(-6, 64, 27, 6, 72, 38);
            r.rotate(0, 38 * s.clamp(), 0, 70, 33);                                   // swing back to release
            r.sprite("paint_red").box(-4, 68, 29, 4, 106, 35);
            r.box(-3, 101, tip, 3, 106, 30);
            r.sprite("steel_bare").box(-3.6f, 100.5f, tip - 0.4f, 3.6f, 106.5f, tip + 2);
            r.pop();
        }
        // propellant feed from the west side, umbilical on top
        r.sprite("pipe_steel").box(-76, 8, -8, -54, 14, -2).box(-60, 8, -8, -54, 58, -2).box(-60, 64, -8, -40, 68, -2);
        r.sprite("pipe_yellow").box(-76, 8, 4, -58, 14, 10).box(-64, 8, 4, -58, 52, 10);
        // ladder up the front left leg
        r.sprite("paint_yellow").box(-66, 2, -64, -64, 64, -62).box(-56, 2, -64, -54, 64, -62);
        for (int y = 6; y < 62; y += 6) r.box(-64, y, -63.5f, -56, y + 1, -62.5f);
        // handrail
        r.sprite("paint_yellow");
        for (int x = -68; x <= 68; x += 17) r.box(x - 0.6f, 64, -69, x + 0.6f, 78, -67.8f).box(x - 0.6f, 64, 67.8f, x + 0.6f, 78, 69);
        r.box(-69, 77, -69, 69, 78.2f, -67.8f).box(-69, 77, 67.8f, 69, 78.2f, 69);
        // lightning mast
        for (int i = 0; i < 6; i++) {
            float w = 5 - i * 0.7f;
            r.sprite("steel_bare").box(66 - w, 64 + i * 32, 66 - w, 66 - w + 1.2f, 96 + i * 32, 66 - w + 1.2f).box(66 + w - 1.2f, 64 + i * 32, 66 - w, 66 + w, 96 + i * 32, 66 - w + 1.2f);
            r.box(66 - w, 64 + i * 32, 66 + w - 1.2f, 66 - w + 1.2f, 96 + i * 32, 66 + w).box(66 + w - 1.2f, 64 + i * 32, 66 + w - 1.2f, 66 + w, 96 + i * 32, 66 + w);
            r.box(66 - w, 94 + i * 32, 66 - w, 66 + w, 95.2f + i * 32, 66 + w);
        }
        r.sprite("chrome").cylinder(1, 66, 268, 66, 0.6f, 24, 6);
        lamp(r, 66, 257, 66, 3, RED, (s.time() % 1.4f) < 0.7f);
        // floodlights on the four corners
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            if (sx == 1 && sz == 1) continue;
            r.sprite("paint_dark").box(sx * 70 - 1.5f, 64, sz * 70 - 1.5f, sx * 70 + 1.5f, 90, sz * 70 + 1.5f);
            r.box(sx * 68 - 6, 88, sz * 68 - 6, sx * 68 + 6, 98, sz * 68 + 6);
            r.sprite("paint_white").glow(true).tint(0xFFFFF4C8).box(sx * 62 - 3, 89.5f, sz * 62 - 3, sx * 62 + 3, 96.5f, sz * 62 + 3);
            r.noTint().glow(false);
        }
        r.pop();
    }

    /** An 11 x 11 round landing pad, flush with the ground, with a ring, a cross and 12 edge lamps. */
    private static void pad(RenderCtx r, State s) {
        r.push().translate(8, 0, 8);
        disc(r, "concrete", 0xFFC9C9C9, 88, 0, 0.8f);
        disc(r, "concrete", 0xFF77736C, 36, 0, 1.0f);                                 // scorched middle
        r.sprite("paint_white");
        int n = 40;
        for (int i = 0; i < n; i++) {
            r.push().rotate(1, 360f * i / n, 0, 0, 0);
            r.box(-4.8f, 0, 54, 4.8f, 1.3f, 61);
            r.pop();
        }
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, 45 + i * 90, 0, 0, 0);
            r.sprite("paint_yellow").box(-4, 0, 14, 4, 1.4f, 46);
            r.pop();
        }
        boolean pulse = s.lamp() != AMBER || (s.time() % 0.8f) < 0.5f;
        for (int i = 0; i < 12; i++) {
            r.push().rotate(1, 30 * i + 15, 0, 0, 0);
            r.sprite("paint_dark").box(-3, 0, 80, 3, 2.5f, 86);
            lamp(r, 0, 4, 83, 2, s.lamp(), pulse);
            r.pop();
        }
        r.pop();
    }

    private static void console(RenderCtx r, State s) {
        r.push().translate(8, 0, 8);
        r.sprite("paint_dark").box(-23, 0, -2, -19, 12, 10).box(19, 0, -2, 23, 12, 10).box(-2, 0, 2, 2, 12, 9);
        r.sprite("steel_bare").box(-24, 12, -12, 24, 14, 11);
        r.sprite("control_panel").box(-22, 14, -11, 22, 16.5f, -3);
        for (int i = -1; i <= 1; i++) {
            r.push().rotate(1, -i * 18, i * 15, 0, 4).translate(i * 15, 0, 4);
            r.sprite("paint_dark").box(-1.5f, 14, 1, 1.5f, 20, 3);
            r.box(-7.4f, 18, 0, 7.4f, 29, 2.4f);
            r.sprite("control_screen").glow(true).box(-6.6f, 18.8f, -0.4f, 6.6f, 28.2f, 0);
            r.glow(false);
            r.pop();
        }
        for (int i = 0; i < 6; i++) lamp(r, -15 + i * 6, 17, -7, 1, i % 3 == 0 ? RED : i % 3 == 1 ? AMBER : GREEN, !s.busy() || ((s.time() * 3 + i) % 2) < 1);
        r.sprite("paint_navy").box(-8, 0, -23, 8, 9, -15).box(-8, 9, -17, 8, 22, -15);   // chair
        r.pop();
    }

    /** A turning dish on a pedestal, 5 wide, about 6 high. yaw: 0 = towards +z (Minecraft heading), pitch: degrees above the horizon. */
    private static void dish(RenderCtx r, State s) {
        r.push().translate(8, 0, 8);
        r.sprite("concrete").box(-14, 0, -14, 14, 16.4f, 14);
        r.sprite("paint_white").cylinder(1, 0, 32, 0, 7, 32, 14);
        r.sprite("steel_bare").cylinder(1, 0, 47, 0, 9, 3, 14);
        r.rotate(1, -s.yaw(), 0, 0, 0);
        r.sprite("paint_white").box(-12, 48, -5, 12, 54, 5).box(-12, 48, -4, -8, 70, 4).box(8, 48, -4, 12, 70, 4);
        r.sprite("steel_bare").cylinder(0, 0, 66, 0, 2.2f, 26, 8);
        r.translate(0, 66, 0).rotate(0, -s.pitch(), 0, 0, 0);                           // from here +z is where it looks
        float[][] prof = {{0, 3}, {11, 4.4f}, {21, 8}, {30, 13}, {40, 20}};           // {radius, depth}
        int n = 18;
        for (int i = 0; i < n; i++) {
            r.push().rotate(2, 360f * i / n, 0, 0, 0);
            for (int k = 0; k + 1 < prof.length; k++) {
                float r0 = prof[k][0], z0 = prof[k][1], r1 = prof[k + 1][0], z1 = prof[k + 1][1];
                float len = (float) Math.hypot(r1 - r0, z1 - z0), tilt = (float) Math.toDegrees(Math.atan2(z1 - z0, r1 - r0));
                float w = (r0 + r1) / 2 * (float) Math.tan(Math.PI / n) + 0.45f;
                r.push().translate(0, r0, z0).rotate(0, tilt, 0, 0, 0);
                r.sprite("paint_light").box(-w, 0, -0.9f, w, len + 0.2f, 0.4f);
                r.pop();
            }
            r.sprite("steel_bare").box(-1.6f, 38.6f, 19, 1.6f, 40.6f, 21);                  // rim
            r.pop();
        }
        r.sprite("paint_dark").box(-8, -8, -3, 8, 8, 3);                              // back hub
        for (int i = 0; i < 3; i++) {
            double a = Math.PI * 2 * i / 3;
            beam(r, "steel_bare", (float) Math.sin(a) * 30, (float) Math.cos(a) * 30, 14, 0, 0, 36, 1.2f);
        }
        r.sprite("cast_iron").cylinder(2, 0, 0, 36, 3.2f, 6, 10);
        lamp(r, 0, 0, 40.5f, 1.5f, RED, (s.time() % 2f) < 1);
        r.pop();
    }

    /** A white propellant tank, 3 wide and 9 high, on four short legs. */
    private static void tank(RenderCtx r, State s) {
        r.push().translate(8, 0, 8);
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
            r.sprite("paint_dark").box(sx * 14 - 3, 0, sz * 14 - 3, sx * 14 + 3, 24, sz * 14 + 3);
        r.sprite("paint_white").cone(1, 0, 17, 0, 12, 22.5f, 10, 20);
        r.cylinder(1, 0, 74, 0, 23, 104, 20);
        r.cone(1, 0, 131, 0, 23, 17, 10, 20).cone(1, 0, 139, 0, 17, 4, 6, 20);
        r.sprite("steel_bare").cylinder(1, 0, 24, 0, 23.4f, 2, 20).cylinder(1, 0, 74, 0, 23.3f, 1.2f, 20).cylinder(1, 0, 125, 0, 23.4f, 2, 20);
        r.sprite("paint_blue").tint(0xFF2F62B8).cylinder(1, 0, 100, 0, 23.15f, 9, 20);
        r.noTint();
        if (s.venting()) r.sprite("paint_white").tint(0xFFD8F2FF).cylinder(1, 0, 40, 0, 23.25f, 30, 20).noTint();
        r.sprite("steel_bare").box(-6, 2, -26, -4.8f, 134, -24.8f).box(4.8f, 2, -26, 6, 134, -24.8f);
        for (int y = 8; y < 132; y += 7) r.box(-5, y, -25.8f, 5, y + 1, -24.8f);
        r.sprite("pipe_steel").box(20, 8, -3, 30, 14, 3).box(26, 0, -3, 30, 14, 3).cylinder(1, 0, 145, 0, 2, 8, 8);
        lamp(r, 0, 151, 0, 2, RED, (s.time() % 2f) < 1);
        r.pop();
    }

    /** A 5 long steel wedge between two 2 high trench walls, running front to back. */
    private static void deflector(RenderCtx r) {
        r.push().translate(8, 0, 8);
        for (int sx = -1; sx <= 1; sx += 2) {
            r.sprite("concrete").box(sx * 24 - 6, 0, -40, sx * 24 + 6, 30, 40);
            r.sprite("warning_stripes").box(sx * 24 - 6.2f, 30, -40.2f, sx * 24 + 6.2f, 32.5f, 40.2f);
            r.sprite("steel_bare").box(sx * 18 - 1, 1, -40, sx * 18 + 1, 28, 40);
        }
        r.sprite("concrete").tint(0xFF66625C).box(-18, 0, -40, 18, 1.2f, 40);
        for (int i = 0; i < 9; i++) r.sprite("cast_iron").tint(0xFFC8C0B8).box(-17, 1 + i * 2.3f, -34 + i * 4.3f, 17, 3.4f + i * 2.3f, 40);
        r.sprite("pipe_red").cylinder(2, -20, 33.5f, 0, 1.8f, 80, 8).cylinder(2, 20, 33.5f, 0, 1.8f, 80, 8);   // water deluge
        r.noTint();
        r.pop();
    }

    private static void disc(RenderCtx r, String sprite, int tint, float radius, float y0, float y1) {
        r.sprite(sprite).tint(tint);
        for (float z = -radius; z < radius - 0.01f; z += 4) {
            float mid = Math.min(Math.abs(z + 2), radius);
            float half = (float) Math.sqrt(Math.max(0, radius * radius - mid * mid));
            r.box(-half, y0, z, half, y1, Math.min(radius, z + 4));
        }
        r.noTint();
    }

    private static void lamp(RenderCtx r, float x, float y, float z, float h, int argb, boolean on) {
        r.sprite("paint_white").glow(on).tint(on ? argb : 0xFF000000 | VehicleModel.mix(argb & 0xFFFFFF, 0, 0.65f))
                .box(x - h, y - h, z - h, x + h, y + h, z + h);
        r.noTint().glow(false);
    }

    private static void beam(RenderCtx r, String sprite, float x0, float y0, float z0, float x1, float y1, float z1, float t) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        r.push().translate(x0, y0, z0);
        r.rotate(1, (float) Math.toDegrees(Math.atan2(dx, dz)), 0, 0, 0);
        r.rotate(0, (float) Math.toDegrees(Math.acos(dy / len)), 0, 0, 0);
        r.sprite(sprite).box(-t / 2, 0, -t / 2, t / 2, len, t / 2);
        r.pop();
    }
}
