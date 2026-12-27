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
        MachineModels.register(MachineType.MARINE_REACTOR_CELL, new ReactorCell());
        MachineModels.register(MachineType.ANECHOIC_HULL_BAY, new AnechoicBay());
        MachineModels.register(MachineType.PROPULSOR_MILL, new PropulsorMill());
    }

    private static void b(RenderCtx r, int c, float x1, float y1, float z1, float x2, float y2, float z2) { r.sprite("steel_bare").tint(c).box(x1, y1, z1, x2, y2, z2); }
    private static void p(RenderCtx r, int c, float x1, float y1, float z1, float x2, float y2, float z2) { r.sprite("paint_white").tint(c).box(x1, y1, z1, x2, y2, z2); }
    private static void dk(RenderCtx r, float x1, float y1, float z1, float x2, float y2, float z2) { r.sprite("paint_dark").noTint().box(x1, y1, z1, x2, y2, z2); }
    private static void tube(RenderCtx r, int c, int axis, float x, float y, float z, float rad, float len) { r.sprite("chrome").tint(c).cylinder(axis, x, y, z, rad, len, 12); }
    private static float prog(MultiblockBlockEntity be, float pt) { return be.animActive() ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0.4f; }
    private static float wave(float p, float n) { return 0.5f - 0.5f * (float) Math.cos(p * Math.PI * 2 * n); }
    private static void stripes(RenderCtx r, float x1, float x2, float y, float z) { r.sprite("warning_stripes").noTint().box(x1, y, z, x2, y + 3, z + 0.8f); }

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
            // stealth faceted naval gun house on heavy rotary test stand (Mk 45 / Mk 110 style)
            tube(r, DARK, 1, 32, 4.5f, 50, 21, 6); tube(r, STEEL, 1, 32, 9.0f, 50, 18, 2.8f);
            for (int k = 0; k < 4; k++) { float a = (float) (k * Math.PI / 2); b(r, YELLOW, 32 + 18 * (float) Math.cos(a) - 1.5f, 1.5f, 50 + 18 * (float) Math.sin(a) - 1.5f, 32 + 18 * (float) Math.cos(a) + 1.5f, 6, 50 + 18 * (float) Math.sin(a) + 1.5f); }
            r.push().rotate(1, on ? p * 360 : 25, 32, 0, 50);
            b(r, GREY, 19, 10.6f, 36, 45, 22, 62); b(r, GREY, 21, 22, 38, 43, 28, 59); b(r, STEEL, 23, 28, 41, 41, 31.5f, 56);
            dk(r, 27, 15, 61.5f, 37, 25, 63.2f);                                                                // gun trunnion shield
            b(r, DARK, 39, 28, 47, 44, 33, 53); tube(r, WHITE, 2, 41.5f, 30.5f, 53.5f, 1.4f, 1.4f);             // EO/IR fire-control sight
            r.push().rotate(0, on ? -18 * wave(p, 3) : -8, 32, 20, 60);
            tube(r, DARK, 2, 32, 20, 65, 2.6f, 9); tube(r, STEEL, 2, 32, 20, 74, 1.7f, 22); tube(r, DARK, 2, 32, 20, 86, 2.3f, 3.5f);
            r.pop(); r.pop();
            // SPY-6 phased-array radar face on calibrated tilt-frame with waveguide cooling pipes
            r.push().rotate(1, on ? 14 * (float) Math.sin(p * Math.PI * 6) : 0, 84, 0, 50);
            dk(r, 67, 1.5f, 41, 101, 5.5f, 61); b(r, YELLOW, 68, 5.5f, 44, 72, 36, 49); b(r, YELLOW, 96, 5.5f, 44, 100, 36, 49);
            b(r, STEEL, 67, 11, 48, 101, 45, 54.2f); dk(r, 69.5f, 13.5f, 54, 98.5f, 42.5f, 55.0f);
            for (float vx : new float[]{74, 84, 94}) tube(r, 0xFF3A7EA8, 1, vx, 24, 46, 1.2f, 22);              // liquid cooling waveguides
            int lit = on ? (int) (p * 200) % 49 : -1;
            for (int i = 0; i < 49; i++) { boolean l = on && (i == lit || i / 7 == lit / 7); r.glow(l); p(r, l ? 0xFF6FE0FF : 0xFF56616C, 70.6f + i % 7 * 3.9f, 14.6f + i / 7 * 3.9f, 54.8f, 73.7f + i % 7 * 3.9f, 17.7f + i / 7 * 3.9f, 55.5f); }
            r.glow(false); r.pop();
            dk(r, 46, 1.5f, 67, 70, 15, 76); dk(r, 46, 15, 70, 70, 27, 74);
            MachineModels.screen(r, be, 47.5f, 16, 57.5f, 25.5f, 74.2f);
            MachineModels.screen(r, be, 58.5f, 16, 68.5f, 25.5f, 74.2f);
            stripes(r, 4, 108, 1.5f, 78.4f);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{34, 26, 50}; }
        @Override public int effect() { return 0; }
    }

    /** Marine Reactor Assembly Bay (4x3x4 = 64x48x64): shielded PWR containment vessel, animated control-rod drive cluster, Cherenkov glow & cleanroom bridge hoist. */
    static final class ReactorCell implements MachineModel {
        private static final int CHERENKOV = 0xFF28D8FF, SHIELD = 0xFF56606A, CLEAN = 0xFFDCE4EC;
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = prog(be, pt);
            // Cleanroom armored base deck & perimeter radiation hazard stripes
            b(r, FLOOR, 1, 0, 1, 63, 2, 63);
            stripes(r, 3, 61, 2, 61.6f);
            stripes(r, 3, 61, 2, 1.6f);
            // 4 corner structural cleanroom columns & overhead gantry frame
            for (float x : new float[]{2, 58}) for (float z : new float[]{2, 58}) b(r, DARK, x, 2, z, x + 4, 46, z + 4);
            b(r, YELLOW, 2, 42, 2, 62, 46, 6);
            b(r, YELLOW, 2, 42, 58, 62, 46, 62);
            for (float x : new float[]{2, 58}) b(r, STEEL, x, 42, 6, x + 4, 45, 58);
            // Moving overhead cleanroom bridge hoist
            float hz = 24 + (on ? 10 * (float) Math.sin(p * Math.PI * 2) : 6);
            b(r, YELLOW, 5, 41, hz - 2.5f, 59, 44.5f, hz + 2.5f);
            b(r, RED, 28, 38.5f, hz - 3.2f, 36, 41.5f, hz + 3.2f);
            // Radiation-shielded cylindrical biological containment skirt & flanged PWR vessel
            tube(r, SHIELD, 1, 32, 9, 30, 16.5f, 14);
            tube(r, STEEL, 1, 32, 21, 30, 13.5f, 16);
            tube(r, DARK, 1, 32, 29.5f, 30, 14.8f, 2.4f); // heavy bolted head flange
            tube(r, CLEAN, 1, 32, 32.2f, 30, 11.2f, 3.6f); // upper reactor dome
            // Glowing Cherenkov core inspection ports around vessel circumference
            r.glow(true);
            int coreCol = on ? (wave(p, 4) > 0.5f ? CHERENKOV : 0xFF60ECFF) : 0xFF165A78;
            for (int k = 0; k < 4; k++) {
                float a = (float) (k * Math.PI / 2 + Math.PI / 4);
                float gx = 32 + 13.4f * (float) Math.cos(a), gz = 30 + 13.4f * (float) Math.sin(a);
                p(r, coreCol, gx - 2.0f, 17, gz - 2.0f, gx + 2.0f, 25, gz + 2.0f);
            }
            r.glow(false);
            // Animated control-rod drive mechanism cluster (vertical stroke when active)
            float rodLift = on ? 4.2f * wave(p, 2) : 1.0f;
            for (float dx : new float[]{-4.5f, 0, 4.5f}) for (float dz : new float[]{-4.5f, 0, 4.5f}) {
                if (Math.abs(dx) + Math.abs(dz) > 6.5f) continue;
                tube(r, STEEL, 1, 32 + dx, 36 + rodLift * 0.5f, 30 + dz, 0.9f, 7 + rodLift);
                b(r, YELLOW, 32 + dx - 1.2f, 39.2f + rodLift, 30 + dz - 1.2f, 32 + dx + 1.2f, 40.6f + rodLift, 30 + dz + 1.2f);
            }
            // Twin primary coolant loop heat exchangers & stainless piping on left & right
            for (float sx : new float[]{10.5f, 53.5f}) {
                tube(r, BLUE, 1, sx, 16, 26, 4.4f, 26);
                tube(r, STEEL, 1, sx, 30.5f, 26, 3.2f, 3);
                tube(r, CLEAN, 0, sx < 32 ? 17.5f : 46.5f, 24, 26, 1.8f, 12);
                tube(r, CLEAN, 0, sx < 32 ? 17.5f : 46.5f, 11, 26, 1.8f, 12);
                b(r, DARK, sx - 3.5f, 2, 22, sx + 3.5f, 5, 30);
            }
            // Dual radiation telemetry & core diagnostics console at front
            dk(r, 18, 2, 51, 46, 15, 60);
            dk(r, 19, 15, 53, 45, 25, 58);
            MachineModels.screen(r, be, 20.5f, 16, 31.5f, 24, 58.2f);
            MachineModels.screen(r, be, 32.5f, 16, 43.5f, 24, 58.2f);
            r.glow(on);
            p(r, on ? 0xFF4ADE80 : 0xFF8C2F2F, 48, 26, 58, 52, 29, 60);
            r.glow(false);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{32, 24, 30}; }
        @Override public int effect() { return 0; }
    }

    /** Anechoic Pressure Hull Bay (4x3x4 = 64x48x64): heavy HY-100 steel ring rollers, autoclave hood & animated acoustic stealth tile applicator arm. */
    static final class AnechoicBay implements MachineModel {
        private static final int TILE = 0xFF1B1F26, HY100 = 0xFF606C78, LASER = 0xFF38BDF8;
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = prog(be, pt);
            b(r, FLOOR, 1, 0, 1, 63, 2, 63);
            stripes(r, 4, 60, 2, 61.6f);
            // Heavy roller bed frames supporting the submarine pressure-hull ring
            for (float z : new float[]{10, 44}) b(r, BLUE, 4, 2, z, 60, 10, z + 5);
            for (float x : new float[]{16, 48}) tube(r, STEEL, 2, x, 11.5f, 29, 3.2f, 34);
            // Massive curved HY-100 pressure hull ring cradle (octagonal ring of heavy curved plates)
            r.push().rotate(2, on ? p * 90f : 12f, 32, 23, 29);
            for (int i = 0; i < 12; i++) {
                float a = (float) (i * Math.PI * 2 / 12);
                float px = 32 + 13.5f * (float) Math.cos(a), py = 23 + 13.5f * (float) Math.sin(a);
                b(r, HY100, px - 3.2f, py - 3.2f, 15, px + 3.2f, py + 3.2f, 43);
                // Outer matte-black anechoic acoustic stealth tiles being bonded around ring
                if (i < (on ? 4 + (int) (p * 9) : 8)) {
                    b(r, TILE, px - 3.6f, py - 3.6f, 16, px + 3.6f, py + 3.6f, 42);
                }
            }
            r.pop();
            // Overhead autoclave curing arch & hydraulic compression rams
            for (float z : new float[]{8, 46}) {
                b(r, DARK, 3, 2, z, 8, 44, z + 5);
                b(r, DARK, 56, 2, z, 61, 44, z + 5);
                b(r, YELLOW, 3, 41, z, 61, 46, z + 5);
            }
            b(r, STEEL, 8, 41, 13, 56, 44, 46);
            // Animated robotic anechoic tile applicator head sweeping along Z
            float az = 17 + (on ? 24 * wave(p, 2) : 12);
            b(r, YELLOW, 26, 36, az - 3, 38, 41.5f, az + 3);
            tube(r, STEEL, 1, 32, 33, az, 1.8f, 6);
            if (on) {
                r.glow(true);
                p(r, LASER, 31.2f, 27, az - 0.8f, 32.8f, 31, az + 0.8f);
                r.glow(false);
            }
            // Twin high-pressure autoclave accumulator tanks at rear
            for (float x : new float[]{16, 48}) {
                tube(r, RED, 1, x, 19, 5, 4.2f, 32);
                tube(r, STEEL, 1, x, 36, 5, 2.2f, 4);
            }
            // Operator control desk with live status screen
            dk(r, 8, 2, 53, 28, 14, 60);
            dk(r, 9, 14, 55, 27, 24, 59);
            MachineModels.screen(r, be, 10.5f, 15, 25.5f, 23, 59.2f);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{32, 28, 29}; }
        @Override public int effect() { return 1; }
    }

    /** Pump-Jet Propulsor Mill (3x3x3 = 48x48x48): 5-axis CNC acoustic propulsor mill with rotating shrouded bronze pump-jet rotor & precision spindle. */
    static final class PropulsorMill implements MachineModel {
        private static final int BRONZE = 0xFFC89B42, TITANIUM = 0xFF9EB0C0, CYAN = 0xFF38BDF8;
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive(); float p = prog(be, pt);
            b(r, FLOOR, 1, 0, 1, 47, 2, 47);
            stripes(r, 3, 45, 2, 45.6f);
            // Rigid cast-iron 5-axis CNC bed & twin bridge columns
            dk(r, 3, 2, 4, 45, 11, 38);
            for (float x : new float[]{3, 40}) {
                b(r, WHITE, x, 11, 14, x + 5, 44, 24);
                b(r, BLUE, x + 0.4f, 11, 13.6f, x + 4.6f, 15, 24.4f);
            }
            b(r, WHITE, 3, 39, 14, 45, 46, 24);
            b(r, DARK, 8, 37, 15, 40, 39.5f, 23);
            // Rotary indexing table spinning a shrouded multi-blade bronze/titanium pump-jet propulsor
            tube(r, DARK, 1, 24, 12.5f, 21, 12.5f, 3.2f);
            r.push().rotate(1, on ? p * 360f : 30f, 24, 14, 21);
            tube(r, TITANIUM, 1, 24, 17, 21, 11.2f, 5.5f); // outer acoustic shroud ring
            tube(r, BRONZE, 1, 24, 17.5f, 21, 4.0f, 7.5f); // central propulsor hub
            for (int k = 0; k < 7; k++) {
                float a = (float) (k * Math.PI * 2 / 7);
                float bx = 24 + 7.2f * (float) Math.cos(a), bz = 21 + 7.2f * (float) Math.sin(a);
                b(r, BRONZE, bx - 1.5f, 14.8f, bz - 1.5f, bx + 1.5f, 19.8f, bz + 1.5f);
            }
            r.pop();
            // 5-axis precision milling head & laser acoustic probe tracking across the rotor
            float sx = 24 + (on ? 8.5f * (float) Math.sin(p * Math.PI * 4) : 4f);
            float sy = 27 + (on ? 3.5f * wave(p, 3) : 2f);
            b(r, YELLOW, sx - 4, 33, 16, sx + 4, 41, 25);
            b(r, DARK, sx - 2.5f, sy, 18.5f, sx + 2.5f, 33, 23.5f);
            tube(r, STEEL, 1, sx, sy - 3.5f, 21, 1.1f, 7);
            if (on) {
                r.glow(true);
                p(r, CYAN, sx - 1.1f, sy - 7.5f, 19.9f, sx + 1.1f, sy - 5.5f, 22.1f);
                r.glow(false);
            }
            // CNC acoustic metrology control pedestal on front-right
            dk(r, 26, 2, 39, 44, 16, 45);
            dk(r, 27, 16, 40, 43, 26, 44);
            MachineModels.screen(r, be, 28.5f, 17, 41.5f, 25, 44.2f);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{24, 20, 21}; }
        @Override public int effect() { return 1; }
    }
}
