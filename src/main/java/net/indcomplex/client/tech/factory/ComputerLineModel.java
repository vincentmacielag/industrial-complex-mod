/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.tech.factory;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.util.Mth;

/**
 * Computer Assembly Line, 7 x 3 x 3 blocks (112 x 48 x 48 px, front = +z): a conveyor carries laptops and desktop cases past a
 * board placing arm, a screwdriving gantry, a card fitting arm and a screen test booth, under one lit service bridge.
 */
final class ComputerLineModel implements MachineModel {
    private static final int FRONT = 8;

    @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return null; }
    @Override public int effect() { return 2; }

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float p = on ? Mth.clamp(be.animProgress(pt), 0, 1) : 0, t = on ? be.animTime(pt) : 0;
        if (MeshDebug.demo) { on = true; p = 0.6f; t = 12.34f; }
        long start = System.nanoTime();
        Mesh mesh = MeshDraw.pick("computerline");
        if (mesh == null) draw(r, on, p, t);
        else drawFromMesh(r, mesh, MeshDraw.far(be.getBlockPos()), on, p, t);
        MeshDebug.drawn(start);
    }

    /** The mesh (tools/mesh/computerline.py), moved the same way as the box drawing below. */
    private static void drawFromMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        for (int k = 0; k < 4; k++) {
            float x = 2 + (k * 26 + 4 + t * 6) % 104;
            if (x > 100) continue;
            r.push().translate(x, 0, 0);
            if (k % 2 == 0) {
                MeshDraw.part(r, m, far, "lap_base");
                if (x > 30) MeshDraw.part(r, m, far, "lap_board");
                if (x > 68) {
                    boolean lit = on && x > 84;
                    MeshDraw.part(r, m, far, "lap_screen");
                    MeshDraw.part(r, m, far, "lap_picture", lit ? 0xFF9FD0FF : 0xFF404850, lit);
                }
            } else {
                MeshDraw.part(r, m, far, "pc_case");
                if (x > 30) MeshDraw.part(r, m, far, "pc_board");
                if (x > 62) MeshDraw.part(r, m, far, "pc_card");
                if (x > 84) {
                    MeshDraw.part(r, m, far, "pc_lid");
                    MeshDraw.part(r, m, far, "pc_light", 0xFF40C0FF, true);
                }
            }
            r.pop();
        }
        meshArm(r, m, far, "arm_a", 24, on ? Mth.sin(t * 2.2f) : -0.6f, on ? Math.max(0, Mth.sin(t * 4.4f)) : 0);
        meshArm(r, m, far, "arm_b", 72, on ? Mth.sin(t * 2.2f + 2) : 0.6f, on ? Math.max(0, Mth.sin(t * 4.4f + 2)) : 0);
        float dx = on ? 6 * Mth.sin(t * 1.7f) : 0, dz = on ? 3 * Mth.cos(t * 2.3f) : 0;
        r.push().translate(dx, 0, 0);
        MeshDraw.part(r, m, far, "carriage");
        r.push().translate(0, 0, 21);
        r.pose.scale(1, 1, 9 + dz);
        MeshDraw.part(r, m, far, "arm_y");
        r.pop().push().translate(0, 0, dz);
        MeshDraw.part(r, m, far, "head");
        r.translate(0, on ? -5 * Math.max(0, Mth.sin(t * 6)) : 0, 0);
        MeshDraw.part(r, m, far, "driver");
        r.pop().pop();
        MeshDraw.part(r, m, far, "monitor", on ? 0xFFFFFFFF : 0xFF808890, on);
        if (on) {
            r.push().translate((t * 14) % 14, 0, 0);
            MeshDraw.part(r, m, far, "scan", 0xFF50FF90, true);
            r.pop();
        }
        r.push().translate(4, 0, 0);
        r.pose.scale(Math.max(0.6f, 12 * p), 1, 1);
        MeshDraw.part(r, m, far, "prog", on ? 0xFFFFC040 : 0xFF40E060, true);
        r.pop();
        for (int i = 0, n = (int) (p * 4); i < n; i++) {
            r.push().translate((i % 2) * 6.5f, (i / 2) * 4, 0);
            MeshDraw.part(r, m, far, "box");
            r.pop();
        }
        MeshDraw.part(r, m, far, "lamp_green", on ? 0xFF55FF55 : 0xFF335533, on);
        MeshDraw.part(r, m, far, "lamp_yellow", on ? 0xFF665010 : 0xFFFFC020, !on);
    }

    private static void meshArm(RenderCtx r, Mesh m, boolean far, String name, float x, float swing, float dip) {
        r.push().rotate(1, swing * 32, x, 0, 18);
        MeshDraw.part(r, m, far, name);
        r.translate(0, -dip * 7, 0);
        MeshDraw.part(r, m, far, name + "_tool");
        r.pop();
    }

    private static void draw(RenderCtx r, boolean on, float p, float t) {
        // floor plate with walkway lines
        r.sprite("concrete").noTint().box(0.5f, 0, 2, 111.5f, 1.4f, 46);
        r.sprite("paint_yellow").noTint().box(0.5f, 1.4f, 44.5f, 111.5f, 1.6f, 46).box(0.5f, 1.4f, 2, 111.5f, 1.6f, 3.5f);
        // conveyor: white base cabinets, dark belt, chrome rails
        for (float x = 3; x < 100; x += 27) {
            r.sprite("paint_white").noTint().box(x, 1.4f, 24, x + 24, 10, 36);
            r.sprite("paint_dark").noTint().box(x + 2, 3, 36, x + 22, 8.4f, 36.4f, FRONT);
            r.sprite("chrome").noTint().box(x + 10, 6.6f, 36.4f, x + 14, 7.4f, 37, FRONT);
        }
        r.sprite("paint_light").noTint().box(1, 10, 23, 111, 11.6f, 37);
        r.sprite("rubber_black").noTint().box(1, 11.6f, 24.6f, 111, 12.4f, 35.4f);
        r.sprite("chrome").noTint().box(1, 11.6f, 23, 111, 14, 24.4f).box(1, 11.6f, 35.6f, 111, 13.4f, 37);

        // the units on the belt: what is fitted depends on how far along the line a unit is
        for (int k = 0; k < 4; k++) {
            float x = 2 + (k * 26 + 4 + t * 6) % 104;
            if (x > 100) continue;
            if (k % 2 == 0) laptop(r, x, x > 30, x > 68, on && x > 84);
            else desktop(r, x, x > 30, x > 62, x > 84);
        }

        // service bridge: rear posts, a white beam, arms to the front, two light bars
        for (float x : new float[]{2, 55, 107}) r.sprite("paint_white").noTint().box(x, 1.4f, 4, x + 3, 40, 7);
        r.sprite("paint_white").noTint().box(2, 40, 4, 110, 45, 10);
        r.sprite("paint_blue").tint(0xFF2F6FD8).box(2, 41.4f, 10, 110, 43, 10.4f, FRONT);
        r.noTint();
        for (float x : new float[]{2, 55, 107}) r.sprite("paint_white").box(x, 41, 10, x + 3, 43.5f, 34);
        for (float[] s : new float[][]{{5, 55}, {58, 107}}) {
            r.sprite("paint_light").noTint().box(s[0], 42, 26, s[1], 43.5f, 33);
            r.sprite("paint_white").glow(true).box(s[0] + 1, 41.4f, 27, s[1] - 1, 42, 32);
            r.glow(false);
        }
        // parts wall between the rear posts: bins of boards, cards and drives
        for (int row = 0; row < 2; row++) {
            float y = 15 + row * 8;
            r.sprite("steel_bare").noTint().box(5, y - 1, 5, 55, y, 12);
            for (int i = 0; i < 5; i++) {
                float x = 7 + i * 9.6f;
                r.sprite("paint_dark").noTint().box(x, y, 6, x + 7, y + 3, 11);
                r.sprite("paint_green").tint((i + row) % 3 == 0 ? 0xFF2E9A58 : (i + row) % 3 == 1 ? 0xFFC9A43A : 0xFF8C96A4).box(x + 1, y + 3, 7, x + 6, y + 4, 10);
                r.noTint();
            }
        }

        // station 1: board placing arm
        arm(r, 24, on ? Mth.sin(t * 2.2f) : -0.6f, on ? Math.max(0, Mth.sin(t * 4.4f)) : 0, 0xFF2E9A58);
        // station 2: screwdriving gantry over the belt
        r.sprite("paint_dark").noTint().box(40, 1.4f, 18, 43, 30, 21).box(58, 1.4f, 18, 61, 30, 21);
        r.sprite("chrome").noTint().box(40, 30, 18, 61, 32, 21);
        float hx = 50.5f + (on ? 6 * Mth.sin(t * 1.7f) : 0), hz = 30 + (on ? 3 * Mth.cos(t * 2.3f) : 0);
        float down = on ? 5 * Math.max(0, Mth.sin(t * 6)) : 0;
        r.sprite("chrome").noTint().box(hx - 0.7f, 30.2f, 21, hx + 0.7f, 31.8f, hz);
        r.sprite("paint_blue").tint(0xFF2F6FD8).box(hx - 2.5f, 25, hz - 2.5f, hx + 2.5f, 31, hz + 2.5f);
        r.sprite("paint_dark").noTint().cylinder(1, hx, 22.5f - down, hz, 1.3f, 5, 8);
        r.sprite("chrome").noTint().cylinder(1, hx, 19 - down, hz, 0.4f, 3, 6);
        // station 3: card fitting arm
        arm(r, 72, on ? Mth.sin(t * 2.2f + 2) : 0.6f, on ? Math.max(0, Mth.sin(t * 4.4f + 2)) : 0, 0xFF3A3F4A);
        // station 4: screen test booth with a scanning light
        r.sprite("paint_white").noTint().box(84, 12.4f, 18, 87, 34, 23).box(104, 12.4f, 18, 107, 34, 23).box(84, 30, 18, 107, 34, 38);
        r.sprite("paint_dark").noTint().box(87, 14, 18, 104, 30, 19);
        r.sprite("control_screen").glow(on).box(89, 18, 19, 102, 28, 19.3f, FRONT);
        if (on) {
            float sx = 88 + (t * 14) % 14;
            r.sprite("paint_green").glow(true).tint(0xFF50FF90).box(sx, 18, 19.3f, sx + 0.8f, 28, 19.6f, FRONT).box(sx, 29.4f, 24, sx + 0.8f, 30, 36);
        }
        r.glow(false).noTint();
        // operator screen on the infeed cabinet, progress bar
        r.sprite("paint_dark").noTint().box(6, 14, 40, 8, 17, 42).box(2, 17, 40, 18, 28, 42);
        r.sprite("control_screen").glow(true).box(3, 18, 42, 17, 27, 42.3f, FRONT);
        r.sprite("paint_white").tint(on ? 0xFFFFC040 : 0xFF40E060).box(4, 19, 42.3f, 4 + Math.max(0.6f, 12 * p), 20.6f, 42.6f, FRONT);
        r.glow(false).noTint();
        r.sprite("steel_bare").noTint().box(9, 1.4f, 40, 11, 17, 42);
        // finished goods on the outfeed table, one more for every quarter of the cycle
        r.sprite("steel_bare").noTint().box(96, 8, 39, 110, 9.5f, 45);
        r.box(97, 1.4f, 40, 98.5f, 8, 41.5f).box(107.5f, 1.4f, 40, 109, 8, 41.5f);
        for (int i = 0, n = (int) (p * 4); i < n; i++) r.sprite("paint_light").tint(0xFFC9A877).box(97 + (i % 2) * 6.5f, 9.5f + (i / 2) * 4, 39.5f, 102.5f + (i % 2) * 6.5f, 13.5f + (i / 2) * 4, 44.5f);
        r.noTint();
        // stack light on the bridge
        r.sprite("paint_dark").noTint().box(108, 45, 6, 110, 45.6f, 8);
        r.sprite("paint_green").glow(on).tint(on ? 0xFF55FF55 : 0xFF335533).box(107.8f, 45.6f, 5.8f, 110.2f, 46.6f, 8.2f);
        r.sprite("paint_yellow").glow(!on).tint(on ? 0xFF665010 : 0xFFFFC020).box(107.8f, 46.6f, 5.8f, 110.2f, 47.6f, 8.2f);
        r.glow(false).noTint();
    }

    /** A SCARA style arm behind the belt: turns by swing (-1..1), dips by dip (0..1) and holds a part. */
    private static void arm(RenderCtx r, float x, float swing, float dip, int part) {
        r.sprite("paint_dark").noTint().cylinder(1, x, 6, 18, 5, 9.2f, 12);
        r.sprite("paint_white").noTint().cylinder(1, x, 18, 18, 3, 15, 12);
        r.push().rotate(1, swing * 32, x, 0, 18);
        r.sprite("paint_blue").tint(0xFF2F6FD8).box(x - 2.4f, 25.5f, 16, x + 2.4f, 29, 30);
        r.sprite("chrome").noTint().cylinder(1, x, 27.3f, 18, 3.4f, 5, 12).cylinder(1, x, 27.3f, 29, 2.6f, 5, 10);
        float y = 24.5f - dip * 7;
        r.sprite("chrome").noTint().cylinder(1, x, y, 29, 0.9f, 8, 8);
        r.sprite("paint_dark").noTint().box(x - 2, y - 5, 27, x + 2, y - 4, 31);
        r.sprite("paint_green").tint(part).box(x - 3, y - 5.8f, 26.6f, x + 3, y - 5, 31.4f);
        r.pop();
        r.noTint();
    }

    private static void laptop(RenderCtx r, float x, boolean board, boolean screen, boolean lit) {
        r.sprite("chrome").tint(0xFFB8BEC8).box(x, 12.4f, 26, x + 10, 13.8f, 34);
        if (board) r.sprite("paint_green").tint(0xFF2E9A58).box(x + 1, 13.8f, 27, x + 9, 14.1f, 30);
        if (screen) {
            r.sprite("paint_dark").noTint().box(x + 1, 13.8f, 30.4f, x + 9, 14.3f, 33.4f);
            r.sprite("chrome").tint(0xFFB8BEC8).box(x, 13.8f, 25.2f, x + 10, 20.5f, 26);
            r.sprite("control_screen").glow(lit).tint(lit ? 0xFFFFFFFF : 0xFF404850).box(x + 0.8f, 14.6f, 26, x + 9.2f, 19.8f, 26.2f, FRONT);
            r.glow(false);
        }
        r.noTint();
    }

    private static void desktop(RenderCtx r, float x, boolean board, boolean card, boolean closed) {
        r.sprite("paint_dark").noTint().box(x, 12.4f, 26, x + 11, 14, 34).box(x, 14, 26, x + 11, 19, 27).box(x, 14, 26, x + 1, 19, 34).box(x + 10, 14, 26, x + 11, 19, 34);
        if (board) r.sprite("paint_green").tint(0xFF2E9A58).box(x + 2, 14, 27.5f, x + 9, 14.6f, 32.5f);
        if (card) r.sprite("paint_dark").tint(0xFF8890A0).box(x + 2.5f, 14.6f, 29, x + 8.5f, 17, 30.4f);
        if (closed) {
            r.sprite("paint_dark").noTint().box(x, 14, 33, x + 11, 19, 34);
            r.sprite("glass").noTint().box(x + 0.6f, 19, 26.6f, x + 10.4f, 19.4f, 33.4f);
            r.sprite("paint_blue").glow(true).tint(0xFF40C0FF).box(x + 1.5f, 15, 34, x + 9.5f, 15.6f, 34.3f, FRONT);
            r.glow(false);
        }
        r.noTint();
    }
}
