/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.machine;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;

/** 043 yard: the three machines of a warship yard. Units are sixteenths of a block; x along the width, z along the depth. */
public final class YardModels {
    private YardModels() {}
    private static final int YELLOW = 0xFFE0A81C, DARK = 0xFF343A42, STEEL = 0xFF9AA2AC, RED = 0xFFB23A2E, BLUE = 0xFF2F5F96, GREY = 0xFF7C8791, WHITE = 0xFFE4E8EC, FLOOR = 0xFF8C8C88, SPARK = 0xFFFFE9A0;

    static void init() {
        MachineModels.register(MachineType.YARD_GANTRY, new Gantry());
        MachineModels.register(MachineType.SECTION_LINE, new Line());
        MachineModels.register(MachineType.FITTING_BAY, new Bay());
    }

    private static void b(RenderCtx r, int c, float x1, float y1, float z1, float x2, float y2, float z2) { r.sprite("paint_white").tint(c).box(x1, y1, z1, x2, y2, z2); }
    private static void tube(RenderCtx r, int c, int axis, float x, float y, float z, float rad, float len) { r.sprite("chrome").tint(c).cylinder(axis, x, y, z, rad, len, 12); }
    private static float prog(MultiblockBlockEntity be, float pt) { return be.animActive() ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0.4f; }
    private static float wave(float p, float n) { return 0.5f - 0.5f * (float) Math.cos(p * Math.PI * 2 * n); }
    private static void stripes(RenderCtx r, float x1, float x2, float y, float z) { for (float x = x1; x < x2; x += 8) b(r, ((int) ((x - x1) / 8)) % 2 == 0 ? YELLOW : DARK, x, y, z, Math.min(x2, x + 8), y + 3, z + 0.6f); }

    /** Heavy gantry crane, 9 x 7 x 5: two A-frames on rails, a double box girder, a trolley and a hull block on the hook. */
    static final class Gantry implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = prog(be, pt);
            b(r, FLOOR, 1, 0, 1, 143, 1.5f, 79);
            for (float x : new float[]{10, 128}) {
                b(r, STEEL, x, 1.5f, 2, x + 6, 3, 78);                       // rail
                b(r, DARK, x - 2, 3, 6, x + 8, 9, 74);                      // bogie beam
                for (float z : new float[]{12, 24, 56, 68}) tube(r, STEEL, 0, x + 3, 4.6f, z, 2.8f, 8);
                for (int i = 0; i < 9; i++) {                               // legs lean in towards the girder
                    float y = 9 + i * 9, in = i * 1.9f;
                    b(r, YELLOW, x - 1, y, 9 + in, x + 7, y + 9.2f, 17 + in);
                    b(r, YELLOW, x - 1, y, 63 - in, x + 7, y + 9.2f, 71 - in);
                }
                b(r, YELLOW, x, 38, 16, x + 6, 43, 64);
                b(r, YELLOW, x - 2, 88, 20, x + 8, 92, 60);
            }
            for (float z : new float[]{24, 46}) {
                b(r, YELLOW, 1, 92, z, 143, 104, z + 10);
                b(r, STEEL, 1, 104, z + 3, 143, 105.4f, z + 6);
                for (float x = 12; x < 140; x += 16) b(r, 0xFFC08E14, x, 92.4f, z - 0.3f, x + 1.5f, 103.6f, z + 10.3f);
            }
            for (float x : new float[]{1, 137}) b(r, YELLOW, x, 93, 34, x + 6, 103, 46);
            for (float x = 2; x < 142; x += 10) b(r, WHITE, x, 105, 57, x + 0.8f, 111, 57.8f);
            b(r, WHITE, 2, 110.4f, 57, 142, 111, 57.8f);
            // operator cabin
            b(r, BLUE, 108, 76, 58, 124, 90, 72); r.sprite("paint_dark").noTint().box(107.6f, 80, 60, 124.4f, 87, 72.4f);
            // trolley, ropes and load
            float tx = 72 + (on ? 26 * (float) Math.sin(p * Math.PI * 2) : 0), ly = 14 + (on ? 24 * wave(p, 2) : 4);
            b(r, DARK, tx - 12, 105.4f, 24, tx + 12, 108, 56);
            b(r, RED, tx - 9, 108, 28, tx + 9, 111.8f, 42); tube(r, STEEL, 2, tx, 109.5f, 49, 2.3f, 10);
            for (float dx : new float[]{-5, 5}) for (float dz : new float[]{37, 43}) b(r, DARK, tx + dx - 0.4f, ly + 24, dz - 0.4f, tx + dx + 0.4f, 105, dz + 0.4f);
            b(r, RED, tx - 8, ly + 20, 35, tx + 8, ly + 24, 45);
            b(r, YELLOW, tx - 22, ly + 17, 37, tx + 22, ly + 20, 43);
            // hull block: shell, decks and frames open to the ends
            b(r, GREY, tx - 24, ly, 22, tx + 24, ly + 2, 58); b(r, GREY, tx - 24, ly, 22, tx + 24, ly + 15, 24); b(r, GREY, tx - 24, ly, 56, tx + 24, ly + 15, 58);
            b(r, 0xFF6E3028, tx - 23, ly + 7, 24, tx + 23, ly + 8, 56);
            for (float dx = -23; dx <= 23; dx += 11.4f) { b(r, 0xFF6E3028, tx + dx - 0.6f, ly + 2, 24, tx + dx + 0.6f, ly + 14, 26.5f); b(r, 0xFF6E3028, tx + dx - 0.6f, ly + 2, 53.5f, tx + dx + 0.6f, ly + 14, 56); }
            b(r, GREY, tx - 24, ly + 14, 22, tx + 24, ly + 15.5f, 58);
            for (float dx : new float[]{-20, 20}) for (float dz : new float[]{30, 50}) b(r, DARK, tx + dx - 0.3f, ly + 15, dz - 0.3f, tx + dx + 0.3f, ly + 18, dz + 0.3f);
            stripes(r, 12, 132, 2, 78);
            // desk for the player
            b(r, DARK, 60, 1.5f, 70, 84, 14, 77); MachineModels.screen(r, be, 63, 15, 81, 24, 76.2f); b(r, DARK, 62, 14, 74, 82, 25, 76);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{72, 40, 40}; }
        @Override public int effect() { return 0; }
    }

    /** Section welding line, 7 x 3 x 4: a panel on a roller bed under a welding portal with two torches. */
    static final class Line implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = prog(be, pt), t = on ? p * 40 : 0;
            b(r, FLOOR, 1, 0, 1, 111, 1.5f, 63);
            for (float z : new float[]{8, 48}) { b(r, BLUE, 4, 1.5f, z, 108, 11, z + 4); }
            for (float x = 8; x < 108; x += 8) tube(r, STEEL, 2, x, 11.5f, 30, 2, 42);
            // the panel with its stiffeners
            b(r, GREY, 10, 13.6f, 11, 102, 14.8f, 49);
            int done = Math.round(p * 7);
            for (int i = 0; i < 7; i++) if (i <= done) { b(r, 0xFF8E4A3A, 16 + i * 13, 14.8f, 12, 17.2f + i * 13, 20, 48); b(r, 0xFF8E4A3A, 14.6f + i * 13, 19.4f, 12, 18.6f + i * 13, 20.4f, 48); }
            // portal
            float gx = 17 + p * 78;
            for (float z : new float[]{4, 53}) { b(r, STEEL, 2, 1.5f, z + 1, 110, 3, z + 5); b(r, YELLOW, gx - 7, 3, z, gx + 7, 40, z + 6); b(r, DARK, gx - 8, 3, z - 0.6f, gx + 8, 8, z + 6.6f); }
            b(r, YELLOW, gx - 6, 34, 4, gx + 6, 43, 59); b(r, DARK, gx - 6.4f, 37, 10, gx + 6.4f, 39, 53);
            for (int k = 0; k < 2; k++) {
                float tz = 14 + k * 17 + 14 * wave(p, 7);
                b(r, WHITE, gx + 5, 27, tz - 4, gx + 11, 41, tz + 4);
                tube(r, DARK, 1, gx + 8, 23, tz, 1.4f, 9);
                if (on) { r.glow(true); b(r, ((int) t + k) % 2 == 0 ? SPARK : 0xFFBFE4FF, gx + 6.6f, 15, tz - 1.4f, gx + 9.4f, 17.8f, tz + 1.4f); r.glow(false); }
            }
            for (int i = 0; i < 2; i++) { tube(r, RED, 1, 90 + i * 10, 11, 57.5f, 3.6f, 18); tube(r, STEEL, 1, 90 + i * 10, 21, 57.5f, 1.4f, 3); }
            b(r, DARK, 6, 1.5f, 56, 24, 20, 62); b(r, DARK, 6, 20, 58, 24, 30, 61); MachineModels.screen(r, be, 7.5f, 21, 22.5f, 29, 61.2f);
            stripes(r, 28, 84, 1.5f, 62.4f);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{25 + prog(be, pt) * 78, 15, 30}; }
        @Override public int effect() { return 1; }
    }

    /** Weapons and radar fitting bay, 7 x 5 x 5: a turret on a turning stand on the left, a radar face on its test frame on the right, a gallery behind them. */
    static final class Bay implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = prog(be, pt);
            b(r, FLOOR, 1, 0, 1, 111, 1.5f, 79);
            // back wall gallery with tool cabinets
            for (float x : new float[]{2, 54, 106}) { b(r, DARK, x, 1.5f, 3, x + 4, 76, 7); b(r, DARK, x, 1.5f, 20, x + 4, 36, 24); }
            b(r, STEEL, 2, 36, 3, 110, 38, 24); b(r, YELLOW, 2, 46, 23, 110, 47, 24); for (float x = 2; x < 110; x += 12) b(r, YELLOW, x, 38, 23, x + 1, 46, 24);
            for (int i = 0; i < 6; i++) b(r, i % 2 == 0 ? BLUE : GREY, 8 + i * 16, 1.5f, 5, 22 + i * 16, 28, 18);
            for (int i = 0; i < 6; i++) { r.glow(on); b(r, on && ((int) (p * 60) + i) % 3 != 0 ? 0xFF56E070 : 0xFF2F5038, 12 + i * 16, 22, 17.8f, 18 + i * 16, 24, 18.3f); r.glow(false); }
            // overhead rail with hoist
            b(r, YELLOW, 2, 72, 38, 110, 77, 44); for (float x : new float[]{2, 104}) { b(r, YELLOW, x, 1.5f, 38, x + 6, 72, 44); b(r, YELLOW, x, 66, 7, x + 6, 72, 38); }
            float hx = 34 + (on ? 40 * wave(p, 1) : 20); b(r, RED, hx - 5, 66, 36, hx + 5, 72, 46); b(r, DARK, hx - 0.5f, 58, 40.5f, hx + 0.5f, 66, 41.5f); b(r, DARK, hx - 2, 55, 40, hx + 2, 58, 42);
            // gun house on the turning stand
            tube(r, DARK, 1, 32, 5, 50, 20, 7); tube(r, STEEL, 1, 32, 9.5f, 50, 17, 2.4f);
            r.push().rotate(1, on ? p * 360 : 25, 32, 0, 50);
            b(r, GREY, 20, 10.6f, 38, 44, 25, 62); b(r, GREY, 22, 25, 40, 42, 30, 58); b(r, DARK, 27, 15, 61, 37, 24, 63);
            r.push().rotate(0, on ? -18 * wave(p, 3) : -8, 32, 20, 60);
            tube(r, STEEL, 2, 32, 20, 70, 1.7f, 24); tube(r, DARK, 2, 32, 20, 82, 2.3f, 3);
            r.pop(); r.pop();
            // radar face on its frame
            r.push().rotate(1, on ? 14 * (float) Math.sin(p * Math.PI * 6) : 0, 84, 0, 50);
            b(r, DARK, 68, 1.5f, 42, 100, 5, 60); b(r, YELLOW, 69, 5, 45, 72, 34, 49); b(r, YELLOW, 96, 5, 45, 99, 34, 49);
            b(r, GREY, 68, 12, 49, 100, 44, 54); b(r, 0xFF2A3036, 70, 14, 54, 98, 42, 54.8f);
            int lit = on ? (int) (p * 200) % 49 : -1;
            for (int i = 0; i < 49; i++) { boolean l = on && (i == lit || i / 7 == lit / 7); r.glow(l); b(r, l ? 0xFF6FE0FF : 0xFF56616C, 70.6f + i % 7 * 3.9f, 14.6f + i / 7 * 3.9f, 54.6f, 73.7f + i % 7 * 3.9f, 17.7f + i / 7 * 3.9f, 55.3f); }
            r.glow(false); r.pop();
            b(r, DARK, 50, 1.5f, 68, 66, 15, 76); b(r, DARK, 50, 15, 71, 66, 26, 74); MachineModels.screen(r, be, 51, 16, 65, 25, 74.2f);
            stripes(r, 4, 108, 1.5f, 78.4f);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{34, 26, 50}; }
        @Override public int effect() { return 0; }
    }
}
