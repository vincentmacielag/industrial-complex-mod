/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.marine;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.util.Mth;

/**
 * Marine Outfit Shop, 8 x 5 x 5 blocks (128 x 80 x 80 px, front = +z): a yellow bridge crane on rails over a blue test bed,
 * a welding positioner, a control desk and tool racks. The part of the running job grows on the test bed with its progress.
 * Client only.
 */
public final class MarineShopModel implements MachineModel {
    public static void register() { MachineModels.register(MachineType.MARINE_SHOP, new MarineShopModel()); }

    private static final int WHITE = 0xFFFFFFFF, BLUE = 0xFF2C5CA0, YELLOW = 0xFFEAB828, BRASS = 0xFFB88A40, ORANGE = 0xFFE8701E,
            STEEL = 0xFF9AA2AC, DARK = 0xFF2C2F34, RED = 0xFFC02824;
    private static final String PAINT = "paint_white";

    private static void box(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(spr).tint(tint).box(x0, y0, z0, x1, y1, z1);
    }
    private static void paint(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) { box(r, PAINT, tint, x0, y0, z0, x1, y1, z1); }
    private static void cyl(RenderCtx r, int tint, int axis, float x, float y, float z, float rad, float len, int sides) {
        r.sprite(PAINT).tint(tint).cylinder(axis, x, y, z, rad, len, sides);
    }

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float t = be.animTime(pt), p = on ? Mth.clamp(be.animProgress(pt), 0, 1) : 0;
        Job j = be instanceof ProductionMachineBlockEntity pm ? pm.job() : null;

        Mesh mm = MeshDraw.pick("shops");
        if (mm != null) {
            boolean far = MeshDraw.far(be.getBlockPos());
            float x = on ? 62 + Mth.sin(t * 0.7f) * 26 : 20, z = on ? 38 + Mth.sin(t * 1.1f) * 8 : 38, h = on ? 46 + Mth.sin(t * 1.6f) * 5 : 56;
            MeshDraw.part(r, mm, far, "ms");
            MeshDraw.moved(r, mm, far, "ms_bridge", x, 0, 0);
            MeshDraw.moved(r, mm, far, "ms_trolley", x, 0, z);
            r.noTint().sprite("paint_dark").box(x - 1.2f, h, z - 0.25f, x - 0.7f, 69, z + 0.25f).box(x + 0.7f, h, z - 0.25f, x + 1.2f, 69, z + 0.25f);
            MeshDraw.moved(r, mm, far, "ms_hook", x, h, z);
            r.push().rotate(0, 30, 17, 24, 33).translate(17, 24.6f, 33).rotate(1, on ? t * 60 % 360 : 0, 0, 0, 0);
            MeshDraw.part(r, mm, far, "ms_turn");
            r.pop();
            for (float q : new float[]{51, 61}) r.sprite("control_screen").glow(true).box(114.4f, 19.6f, q + 0.4f, 114.6f, 29.4f, q + 7.6f).glow(false);
            r.sprite("paint_white").glow(on).tint(on ? 0xFF40E060 : 0xFF607060).cylinder(1, 104.5f, 18.4f, 53.5f, 1.4f, 1.6f, 10).glow(false).noTint();
            if (j != null) part(r, j.id(), on ? p : 0.35f, t, on);
            r.noTint();
            return;
        }
        box(r, "concrete", WHITE, 1, 0, 1, 127, 2, 79);
        box(r, "warning_stripes", WHITE, 30, 2, 64, 98, 2.4f, 66);
        box(r, "warning_stripes", WHITE, 30, 2, 14, 98, 2.4f, 16);

        // crane: four legs, two runway beams, a bridge that travels along x, a trolley and hook
        for (float x : new float[]{4, 120}) for (float z : new float[]{4, 72}) {
            paint(r, YELLOW, x, 2, z, x + 4, 68, z + 4);
            paint(r, DARK, x - 1, 2, z - 1, x + 5, 4, z + 5);
        }
        for (float z : new float[]{4, 72}) paint(r, YELLOW, 4, 68, z, 124, 72, z + 4);
        float bx = on ? 62 + Mth.sin(t * 0.7f) * 26 : 20, tz = on ? 38 + Mth.sin(t * 1.1f) * 8 : 38;
        paint(r, YELLOW, bx - 4, 72, 3, bx + 4, 77, 77);
        paint(r, DARK, bx - 6, 66, tz - 5, bx + 6, 72, tz + 5);
        float hy = on ? 46 + Mth.sin(t * 1.6f) * 5 : 56;
        box(r, "paint_dark", WHITE, bx - 0.6f, hy, tz - 0.6f, bx + 0.6f, 66, tz + 0.6f);
        paint(r, RED, bx - 2.5f, hy - 4, tz - 2, bx + 2.5f, hy, tz + 2);
        box(r, "chrome", WHITE, bx - 0.8f, hy - 8, tz - 0.8f, bx + 0.8f, hy - 4, tz + 0.8f);
        box(r, "chrome", WHITE, bx - 0.8f, hy - 8, tz - 0.8f, bx + 3.5f, hy - 6.6f, tz + 0.8f);

        // blue test bed with slots
        paint(r, BLUE, 34, 2, 22, 94, 10, 58);
        paint(r, 0xFF3A70BC, 36, 10, 24, 92, 12, 56);
        for (float z = 28; z < 56; z += 8) paint(r, DARK, 37, 12, z, 91, 12.2f, z + 1);

        // welding positioner: base, tilted turntable with a flange
        paint(r, ORANGE, 9, 2, 24, 25, 12, 42);
        paint(r, DARK, 13, 12, 29, 21, 22, 37);
        r.push().rotate(0, 30, 17, 24, 33);
        cyl(r, STEEL, 1, 17, 23, 33, 9, 3, 16);
        r.push().rotate(1, on ? t * 60 % 360 : 0, 17, 25, 33);
        paint(r, DARK, 9, 24.5f, 32, 25, 25.5f, 34);
        cyl(r, BRASS, 1, 17, 27, 33, 4, 4, 12);
        r.pop();
        r.pop();

        // control desk with lit screens
        paint(r, DARK, 102, 2, 50, 118, 16, 70);
        paint(r, STEEL, 101, 16, 49, 119, 18, 71);
        for (float z : new float[]{51, 61}) {
            paint(r, DARK, 114, 18, z, 117, 30, z + 8);
            r.sprite("control_screen").noTint().glow(true).box(113.6f, 20, z + 0.8f, 114, 29, z + 7.2f);
            r.glow(false);
        }
        paint(r, on ? 0xFF40E060 : 0xFF607060, 103, 18, 52, 106, 19.5f, 55);

        // tool racks along the back wall
        for (float x : new float[]{30, 62}) {
            paint(r, DARK, x, 2, 3, x + 2, 34, 9);
            paint(r, DARK, x + 28, 2, 3, x + 30, 34, 9);
            for (float y = 12; y <= 32; y += 10) paint(r, STEEL, x, y, 3, x + 30, y + 1.5f, 9);
            for (int i = 0; i < 4; i++) {
                cyl(r, i % 2 == 0 ? BRASS : STEEL, 2, x + 5 + i * 7, 16, 6, 2.6f, 4, 8);
                paint(r, i % 2 == 0 ? RED : BLUE, x + 3 + i * 7, 23.5f, 4, x + 7 + i * 7, 29, 8);
            }
        }

        if (j != null) part(r, j.id(), on ? p : 0.35f, t, on);
        r.noTint();
    }

    /** The work on the bed, drawn around x 64, z 40, top of the bed at y 12.2; more of it appears as the job runs. */
    private static void part(RenderCtx r, String id, float p, float t, boolean on) {
        float y = 12.2f;
        boolean a = p > 0.3f, b = p > 0.65f;
        switch (id) {
            case "controllable_pitch_propeller" -> {
                cyl(r, STEEL, 0, 64, y + 17, 40, 2.2f, 36, 10);
                paint(r, DARK, 50, y, 37, 56, y + 16, 43);
                if (a) cyl(r, BRASS, 0, 78, y + 17, 40, 6, 9, 12);
                if (b) for (int i = 0; i < 4; i++) {
                    r.push().rotate(0, i * 90 + (on && p > 0.85f ? t * 180 % 360 : 0), 78, y + 17, 40);
                    paint(r, BRASS, 76.5f, y + 22, 36, 79.5f, y + 33, 44);
                    r.pop();
                }
            }
            case "steering_gear" -> {
                paint(r, BLUE, 48, y, 30, 80, y + 4, 50);
                if (a) for (float z : new float[]{33, 47}) { cyl(r, STEEL, 0, 58, y + 8, z, 3.5f, 20, 10); cyl(r, WHITE, 0, 72, y + 8, z, 1.6f, 14, 8); }
                if (b) { cyl(r, YELLOW, 1, 78, y + 11, 40, 5, 14, 12); paint(r, DARK, 74, y + 16, 33, 82, y + 19, 47); }
            }
            case "anchor_windlass" -> {
                for (float x : new float[]{46, 76}) paint(r, DARK, x, y, 30, x + 5, y + 18, 50);
                if (a) cyl(r, STEEL, 0, 63.5f, y + 12, 40, 7, 25, 14);
                if (b) { cyl(r, DARK, 0, 63.5f, y + 12, 40, 10, 4, 14); paint(r, 0xFF2E8B57, 81, y, 32, 91, y + 14, 48); }
            }
            case "tunnel_thruster" -> {
                paint(r, DARK, 52, y, 30, 76, y + 4, 50);
                cyl(r, STEEL, 0, 64, y + 20, 40, 16, a ? 22 : 8, 16);
                if (a) cyl(r, DARK, 0, 64, y + 20, 40, 11, 22.4f, 16);
                if (b) {
                    for (int i = 0; i < 4; i++) {
                        r.push().rotate(0, i * 90 + (on ? t * 180 % 360 : 0), 75.6f, y + 20, 40);
                        paint(r, BRASS, 75.2f, y + 21, 38, 76, y + 30, 42);
                        r.pop();
                    }
                    paint(r, BLUE, 58, y + 36, 34, 70, y + 44, 46);
                }
            }
            case "ship_deck_crane" -> {
                paint(r, DARK, 40, y, 32, 56, y + 4, 48);
                paint(r, YELLOW, 45, y + 4, 37, 51, y + (a ? 30 : 14), 43);
                if (a) paint(r, YELLOW, 48, y + 28, 38, 86, y + 32, 42);
                if (b) { box(r, "paint_dark", WHITE, 83, y + 12, 39.5f, 84, y + 28, 40.5f); paint(r, RED, 81, y + 8, 37, 86, y + 12, 43);
                    cyl(r, STEEL, 0, 62, y + 20, 40, 1.8f, 20, 8); }
            }
            case "lifeboat_davit_set" -> {
                paint(r, DARK, 44, y, 30, 84, y + 3, 50);
                paint(r, ORANGE, 50, y + 6, 33, 78, y + 14, 47);
                if (a) { paint(r, ORANGE, 46, y + 10, 36, 50, y + 14, 44); paint(r, ORANGE, 78, y + 10, 36, 82, y + 14, 44); paint(r, WHITE, 52, y + 14, 34, 76, y + 19, 46); }
                if (b) for (float x : new float[]{46, 80}) { paint(r, STEEL, x, y + 3, 26, x + 2, y + 32, 28); paint(r, STEEL, x, y + 30, 28, x + 2, y + 32, 41); }
            }
            case "marine_hvac_unit" -> {
                paint(r, 0xFFCDD2D8, 46, y, 30, 82, y + (a ? 22 : 8), 50);
                if (a) { cyl(r, DARK, 2, 56, y + 11, 50.2f, 7, 0.6f, 16);
                    r.push().rotate(2, on ? t * 240 % 360 : 0, 56, y + 11, 50.8f); paint(r, STEEL, 50, y + 10, 50.6f, 62, y + 12, 51); paint(r, STEEL, 55, y + 5, 50.6f, 57, y + 17, 51); r.pop(); }
                if (b) { for (int i = 0; i < 4; i++) paint(r, DARK, 67, y + 4 + i * 4.5f, 50, 79, y + 5.5f + i * 4.5f, 50.6f); paint(r, STEEL, 62, y + 22, 34, 74, y + 30, 46); }
            }
            case "ship_bridge_console" -> {
                paint(r, DARK, 42, y, 32, 86, y + 12, 50);
                if (a) paint(r, STEEL, 41, y + 12, 34, 87, y + 15, 52);
                if (b) {
                    for (int i = 0; i < 3; i++) {
                        paint(r, DARK, 43 + i * 15, y + 15, 32, 56 + i * 15, y + 27, 36);
                        r.sprite("control_screen").noTint().glow(true).box(44 + i * 15, y + 16, 36, 55 + i * 15, y + 26, 36.4f);
                        r.glow(false);
                    }
                    cyl(r, BRASS, 2, 64, y + 17, 50, 4, 1.5f, 14);
                }
            }
            default -> paint(r, STEEL, 52, y, 32, 76, y + 4 + 10 * p, 48);
        }
    }
}
