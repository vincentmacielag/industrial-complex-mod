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

/** 043 defense_industry: 3D models for Heavy Vehicle Line, Gun Barrel Line, and Optics Clean Room. */
public final class DefenseMachineModels {
    private DefenseMachineModels() {}
    private static final int OLIVE = 0xFF566048, DARK = 0xFF2D333A, STEEL = 0xFF98A1AB, YELLOW = 0xFFE0A81C,
            GREY = 0xFF6E7780, WHITE = 0xFFE6ECF0, CLEAN_BLUE = 0xFF4CA8E0, GLASS = 0xAA88C4E8, FLOOR = 0xFF7E807C,
            RED = 0xFFB83A2E, SPARK = 0xFFFFEA9E;

    static void init() {
        MachineModels.register(MachineType.HEAVY_VEHICLE_LINE, new HeavyVehicleLine());
        MachineModels.register(MachineType.GUN_BARREL_LINE, new GunBarrelLine());
        MachineModels.register(MachineType.OPTICS_CLEAN_ROOM, new OpticsCleanRoom());
    }

    private static void b(RenderCtx r, int c, float x1, float y1, float z1, float x2, float y2, float z2) {
        r.sprite("paint_white").tint(c).box(x1, y1, z1, x2, y2, z2);
    }

    private static void tube(RenderCtx r, int c, int axis, float x, float y, float z, float rad, float len) {
        r.sprite("chrome").tint(c).cylinder(axis, x, y, z, rad, len, 12);
    }

    private static float prog(MultiblockBlockEntity be, float pt) {
        return be.animActive() ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0.35f;
    }

    /** Heavy Vehicle Line, 14 x 6 x 6 (224 x 96 x 96 px): heavy armored hull jig, overhead bridge cranes, welding arms. */
    static final class HeavyVehicleLine implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            float p = prog(be, pt);
            // heavy reinforced floor plate & rail tracks
            b(r, FLOOR, 2, 0, 2, 222, 2, 94);
            for (float z : new float[]{18, 74}) b(r, STEEL, 6, 2, z, 218, 4, z + 4);
            // heavy portal columns (4 pairs along X)
            for (float x : new float[]{10, 76, 142, 208}) {
                for (float z : new float[]{4, 84}) {
                    b(r, DARK, x, 2, z, x + 8, 84, z + 8);
                    b(r, YELLOW, x + 1, 2, z + 1, x + 7, 14, z + 7);
                }
                // cross roof truss
                b(r, DARK, x + 1, 78, 8, x + 7, 84, 88);
            }
            // longitudinal crane runway beams
            for (float z : new float[]{8, 82}) b(r, YELLOW, 8, 72, z, 216, 78, z + 6);
            // moving overhead bridge crane with heavy turret hoist
            float cx = 42 + (on ? 120 * (0.5f - 0.5f * (float) Math.cos(p * Math.PI * 2)) : 60);
            b(r, YELLOW, cx - 8, 78, 6, cx + 8, 84, 90);
            b(r, DARK, cx - 5, 84, 38, cx + 5, 90, 58);
            float lift = 36 + (on ? 14 * (0.5f - 0.5f * (float) Math.cos(p * Math.PI * 4)) : 4);
            for (float dz : new float[]{42, 54}) b(r, DARK, cx - 0.6f, lift + 12, dz - 0.6f, cx + 0.6f, 84, dz + 0.6f);
            b(r, RED, cx - 7, lift + 8, 40, cx + 7, lift + 12, 56);
            // armored hull on central heavy jig
            b(r, DARK, 40, 4, 24, 184, 10, 72);
            b(r, OLIVE, 54, 10, 26, 170, 28, 70);
            b(r, GREY, 62, 28, 30, 152, 34, 66);
            // suspended/seated armored turret + main gun tube
            b(r, OLIVE, cx - 18, lift - 10, 34, cx + 18, lift + 8, 62);
            tube(r, DARK, 0, cx + 38, lift - 1, 48, 2.5f, 44);
            // operator control booth & light stack
            b(r, DARK, 12, 2, 76, 36, 26, 92);
            MachineModels.screen(r, be, 15, 14, 33, 24, 92.2f);
            MachineModels.lightStack(r, be, 32, 26, 86);
            if (on) {
                r.glow(true);
                b(r, SPARK, cx - 10, lift - 12, 46, cx - 7, lift - 9, 49);
                r.glow(false);
            }
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{112, 34, 48}; }
        @Override public int effect() { return 1; }
    }

    /** Gun Barrel Line, 9 x 3 x 3 (144 x 48 x 48 px): long horizontal deep-hole rifling & autofrettage bed. */
    static final class GunBarrelLine implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            float p = prog(be, pt);
            b(r, FLOOR, 1, 0, 1, 143, 2, 47);
            // massive cast bed along X
            b(r, DARK, 4, 2, 10, 140, 14, 38);
            b(r, STEEL, 6, 14, 13, 138, 16, 17);
            b(r, STEEL, 6, 14, 31, 138, 16, 35);
            // heavy headstock at left end
            b(r, OLIVE, 4, 14, 8, 28, 42, 40);
            b(r, DARK, 6, 20, 6, 26, 36, 42);
            tube(r, STEEL, 0, 31, 27, 24, 7.5f, 6);
            // rotating heavy gun barrel along center axis
            tube(r, GREY, 0, 74, 27, 24, 3.6f, 84);
            tube(r, STEEL, 0, 122, 27, 24, 2.4f, 16);
            // steady rests supporting the barrel
            for (float x : new float[]{56, 94}) {
                b(r, YELLOW, x - 3, 16, 12, x + 3, 34, 36);
                b(r, DARK, x - 4, 22, 18, x + 4, 32, 30);
            }
            // travelling rifling / boring carriage at right end
            float bx = 114 + (on ? 16 * (float) Math.sin(p * Math.PI * 4) : 0);
            b(r, YELLOW, bx - 6, 16, 10, bx + 10, 38, 38);
            b(r, DARK, bx - 4, 22, 14, bx + 8, 34, 34);
            // coolant pump tank & control desk
            b(r, DARK, 36, 2, 38, 60, 18, 46);
            MachineModels.screen(r, be, 38, 18, 56, 28, 45.2f);
            b(r, DARK, 37, 17, 42, 57, 29, 45);
            MachineModels.lightStack(r, be, 24, 42, 36);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{80, 27, 24}; }
        @Override public int effect() { return 1; }
    }

    /** Optics Clean Room, 6 x 5 x 4 (96 x 80 x 64 px): HEPA ceiling, clean enclosure, vibration-isolated optical bench. */
    static final class OpticsCleanRoom implements MachineModel {
        @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
            boolean on = be.animActive();
            float p = prog(be, pt);
            b(r, WHITE, 2, 0, 2, 94, 2, 62);
            // corner posts & cleanroom frame
            for (float x : new float[]{2, 90}) for (float z : new float[]{2, 58}) b(r, WHITE, x, 2, z, x + 4, 72, z + 4);
            // back wall + HEPA filter ceiling box
            b(r, WHITE, 4, 2, 2, 92, 72, 6);
            b(r, WHITE, 2, 66, 2, 94, 78, 62);
            b(r, STEEL, 10, 64, 10, 86, 66.5f, 54);
            // glowing cleanroom ceiling light strip
            r.glow(true);
            b(r, on ? CLEAN_BLUE : 0xFF8FB8D0, 14, 63.5f, 16, 82, 64.5f, 48);
            r.glow(false);
            // side viewing walls (clean glass panels)
            b(r, GLASS, 4, 14, 58, 92, 64, 60);
            b(r, WHITE, 4, 2, 58, 92, 14, 61);
            // vibration-isolated granite optical bench inside
            for (float x : new float[]{20, 72}) for (float z : new float[]{18, 44}) tube(r, DARK, 1, x, 10, z, 2.5f, 16);
            b(r, DARK, 16, 18, 14, 80, 24, 50);
            b(r, STEEL, 18, 24, 16, 78, 25.5f, 48);
            // optical sensor housing & alignment laser head
            float lx = 34 + (on ? 28 * (0.5f - 0.5f * (float) Math.cos(p * Math.PI * 4)) : 14);
            b(r, DARK, 24, 25.5f, 26, 36, 36, 38);
            tube(r, CLEAN_BLUE, 0, 40, 31, 32, 3.2f, 8);
            b(r, WHITE, lx - 4, 38, 26, lx + 4, 48, 38);
            tube(r, DARK, 1, lx, 34, 32, 1.8f, 8);
            if (on) {
                r.glow(true);
                b(r, 0xFF33FF88, 36, 30.5f, 31.5f, lx, 31.5f, 32.5f);
                r.glow(false);
            }
            // outside control panel
            b(r, DARK, 70, 14, 60, 88, 30, 63);
            MachineModels.screen(r, be, 72, 16, 86, 28, 63.2f);
            MachineModels.lightStack(r, be, 88, 78, 56);
            r.noTint();
        }
        @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{48, 31, 32}; }
        @Override public int effect() { return 0; }
    }
}
