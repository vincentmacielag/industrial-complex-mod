/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.pharmalab;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;

/**
 * The nine pharma lab machines: polished stainless tanks, glass hoods and columns, white cabinets with a lit operator panel.
 * Model space: pixels, x right 0..16w, y up 0..16h, z toward the front 0..16d.
 */
public final class PharmaLineModel implements MachineModel {
    public static void registerAll() {
        PharmaLineModel m = new PharmaLineModel();
        for (MachineType t : MachineType.values()) if (t.kind == MachineType.Kind.PHARMALAB) MachineModels.register(t, m);
    }

    private static final int FRONT = 8;

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float p = on ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0, t = on ? be.animTime(pt) : 0;
        if (MeshDebug.demo) { on = true; p = 0.6f; t = 12.34f; }
        long start = System.nanoTime();
        Mesh m = MeshDraw.pick(meshName(be.machineType()));
        if (m != null) {
            poseMesh(r, m, MeshDraw.far(be.getBlockPos()), be.machineType(), on, p, t);
            MeshDebug.drawn(start);
            return;
        }
        switch (be.machineType()) {
            case PHARMA_REACTOR -> reactor(r, p, t, on);
            case PHARMA_TABLET_LINE -> tablets(r, p, t, on);
            case PHARMA_BLISTER_LINE -> packaging(r, p, t, on);
            case PHARMA_FILL_LINE -> filling(r, p, t, on);
            case PHARMA_BIOREACTOR -> bioreactor(r, p, t, on);
            case PHARMA_CHROMATOGRAPHY -> chromatography(r, p, t, on);
            case PHARMA_FREEZE_DRYER -> dryer(r, p, t, on);
            case PHARMA_STABILITY_CHAMBER -> chamber(r, p, on);
            case PHARMA_QC_LAB -> qcLab(r, p, t, on);
            default -> { }
        }
        MeshDebug.drawn(start);
    }

    private static String meshName(MachineType type) {
        return switch (type) {
            case PHARMA_REACTOR -> "pharma_reactor";
            case PHARMA_TABLET_LINE -> "pharma_tablets";
            case PHARMA_BLISTER_LINE -> "pharma_blister";
            case PHARMA_FILL_LINE -> "pharma_filling";
            case PHARMA_BIOREACTOR -> "pharma_bio";
            case PHARMA_CHROMATOGRAPHY -> "pharma_chroma";
            case PHARMA_FREEZE_DRYER -> "pharma_dryer";
            case PHARMA_STABILITY_CHAMBER -> "pharma_chamber";
            default -> "pharma_qc";
        };
    }

    /** The meshes (tools/mesh/pharma.py), moved the same way as the box drawings below; screens and liquids stay boxes. */
    private static void poseMesh(RenderCtx r, Mesh m, boolean far, MachineType type, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        MeshDraw.lamps(r, m, far, on);
        switch (type) {
            case PHARMA_REACTOR -> {
                MeshDraw.spun(r, m, far, "fan", 1, t * 420, 21, 0, 21);
                liquid(r, 21, 35.9f, 16, 30, on ? 0.25f + 0.65f * Math.min(1, p * 2) : 0.2f, 0xFF48D0C0);
                lit(r, 34, 36, 11, 30, p, on);
            }
            case PHARMA_TABLET_LINE -> {
                MeshDraw.spun(r, m, far, "turret", 1, t * 120, 18, 0, 22);
                MeshDraw.spun(r, m, far, "drum", 2, t * 160, 59, 22, 33);
                lit(r, 33, 38, 11, 30, p, on);
            }
            case PHARMA_BLISTER_LINE -> {
                MeshDraw.spun(r, m, far, "reel", 2, -t * 140, 8, 25, 12);
                MeshDraw.moved(r, m, far, "head", 0, on ? (float) Math.abs(Math.sin(t * 5)) * 3 : 3, 0);
                float shift = on ? (t * 8) % 12 : 0;
                for (float x = 12 + shift; x < 74; x += 12) MeshDraw.moved(r, m, far, x > 46 ? "pack" : "blister", x, 0, 0);
                lit(r, 67, 2, 10, 27, p, on);
            }
            case PHARMA_FILL_LINE -> {
                MeshDraw.spun(r, m, far, "table_a", 1, t * 90, 15, 0, 23);
                MeshDraw.spun(r, m, far, "table_b", 1, t * 90, 81, 0, 23);
                float shift = on ? (t * 6) % 6 : 0;
                for (float x = 24 + shift; x < 72; x += 6) MeshDraw.moved(r, m, far, "vial", x, 0, 0);
                MeshDraw.moved(r, m, far, "needles", 0, on ? (float) Math.abs(Math.sin(t * 4)) * 3 : 3, 0);
                MeshDraw.spun(r, m, far, "wheel", 2, t * 200, 64, 29, 20);
                lit(r, 78, 39, 12, 32, p, on);
            }
            case PHARMA_BIOREACTOR -> {
                MeshDraw.spun(r, m, far, "fan", 1, t * 420, 20, 0, 21);
                MeshDraw.spun(r, m, far, "fan2", 1, t * 588, 47, 0, 18);
                liquid(r, 20, 36.5f, 20, 42, on ? 0.45f + 0.45f * p : 0.3f, 0xFFD8B040);
                r.sprite("paint_white").glow(on).tint(on ? 0xFFE8C860 : 0xFF4A4430).cylinder(2, 12, 30, 34.6f, 2.5f, 0.6f, 14);
                if (on) for (int i = 0; i < 3; i++) {
                    float y = 28 + (t * 3 + i * 1.6f) % 4;
                    r.tint(0xFFFFFFFF).box(10.8f + i, y, 34.9f, 11.5f + i, y + 0.7f, 35.2f);
                }
                r.glow(false).noTint();
                lit(r, 49, 38, 13, 30, p, on);
            }
            case PHARMA_CHROMATOGRAPHY -> {
                for (int i = 0; i < 3; i++) MeshDraw.moved(r, m, far, "band" + i, 0, 31 - 20 * (on ? (p * 3 - i * 0.5f + 1) % 1 : 0.2f * i + 0.2f), 0);
                lit(r, 36, 14, 10, 34, p, on);
            }
            case PHARMA_FREEZE_DRYER -> {
                r.sprite("paint_white").glow(on).tint(on ? 0xFF80D8FF : 0xFF385060).box(8, 41.5f, 38, 32, 42.5f, 38.3f);
                r.glow(false).noTint();
                lit(r, 38, 38, 9, 30, p, on);
            }
            case PHARMA_STABILITY_CHAMBER -> {
                r.sprite("paint_white").glow(true).tint(on ? 0xFF2FD6FF : 0xFF274A5A).box(29, 41, 28.4f, 40, 44, 28.6f, FRONT);
                r.tint(0xFF50FF80).box(29, 40.2f, 28.4f, 29 + Math.max(0.4f, 11 * p), 40.8f, 28.6f);
                r.glow(false).noTint();
            }
            default -> {
                MeshDraw.spun(r, m, far, "carousel", 1, t * 80, 27, 0, 34);
                MeshDraw.moved(r, m, far, "probe", 0, on ? (float) Math.abs(Math.sin(t * 3)) * 3 : 3, 0);
                r.sprite("paint_white").glow(true).tint(on ? 0xFF2FD6FF : 0xFF274A5A).box(43.6f, 17.6f, 39.4f, 54.4f, 22.9f, 39.6f, FRONT);
                r.tint(0xFF50FF80);
                for (int i = 0; i < 6; i++) if (p * 6 >= i) r.box(44.6f + i * 1.6f, 18.2f, 39.6f, 45.6f + i * 1.6f, 19 + (i * 7 % 4), 39.8f);
                r.glow(false).noTint();
            }
        }
        MeshDraw.part(r, m, far, "glass");
    }

    private static void liquid(RenderCtx r, float x, float z, float y0, float y1, float fill, int color) {
        r.sprite("paint_white").tint(color).box(x - 0.8f, y0, z - 0.6f, x + 0.8f, y0 + (y1 - y0) * fill, z + 0.8f);
        r.noTint();
    }

    /** The lit screen and progress bar on a mesh cabinet placed like {@link #panel}. */
    private static void lit(RenderCtx r, float x, float z, float w, float h, float p, boolean on) {
        r.sprite("paint_white").glow(true).tint(on ? 0xFF2FD6FF : 0xFF274A5A).box(x + 1.5f, h - 7.3f, z + 4.5f, x + w - 1.5f, h - 2.2f, z + 4.7f, FRONT);
        r.tint(on ? 0xFF50FF80 : 0xFF31504A).box(x + 1.5f, h - 9.6f, z + 4.4f, x + 1.5f + Math.max(0.5f, (w - 3) * p), h - 8.6f, z + 4.7f);
        r.glow(false).noTint();
    }

    @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return null; }
    @Override public int effect() { return 2; }

    // ------------------------------------------------------------------ shared parts

    /** Low plinth with a painted safety line along the front. */
    private static void plinth(RenderCtx r, float w, float d) {
        r.sprite("paint_light").tint(0xFFBFC7CF).box(0.5f, 0, 0.5f, w - 0.5f, 1.6f, d - 0.5f);
        r.sprite("paint_yellow").noTint().box(2, 1.6f, d - 3, w - 2, 1.9f, d - 1.8f);
    }

    /** Stainless tank on three legs: cone outlet, shell with weld bands, domed lid. */
    private static void tank(RenderCtx r, float cx, float cz, float rad, float y0, float y1) {
        r.sprite("steel_bare").noTint();
        for (int i = 0; i < 3; i++) {
            double a = Math.PI * 2 * i / 3 + 0.5;
            float x = cx + (float) Math.cos(a) * rad * 0.8f, z = cz + (float) Math.sin(a) * rad * 0.8f;
            r.box(x - 0.8f, 1.6f, z - 0.8f, x + 0.8f, y0 + 3, z + 0.8f);
        }
        r.sprite("chrome").noTint().cone(1, cx, y0 - 2.5f, cz, rad * 0.25f, rad, 5, 16);
        r.cylinder(1, cx, (y0 + y1) / 2, cz, rad, y1 - y0, 16);
        r.cone(1, cx, y1 + 1.5f, cz, rad, rad * 0.45f, 3, 16);
        r.sprite("steel_bare").noTint();
        r.cylinder(1, cx, y0 + 1, cz, rad + 0.4f, 1.2f, 16).cylinder(1, cx, (y0 + y1) / 2, cz, rad + 0.3f, 0.8f, 16)
                .cylinder(1, cx, y1 - 0.5f, cz, rad + 0.5f, 1.4f, 16);
    }

    /** Agitator motor on a tank lid with a turning fan cap. */
    private static void motor(RenderCtx r, float cx, float cz, float y, float t) {
        r.sprite("paint_blue").noTint().cylinder(1, cx, y + 3, cz, 3, 6, 10);
        r.sprite("paint_dark").noTint().cylinder(1, cx, y + 6.5f, cz, 3.3f, 1, 10);
        r.push().rotate(1, t * 420, cx, 0, cz);
        r.sprite("paint_yellow").noTint().box(cx - 2.8f, y + 7, cz - 0.6f, cx + 2.8f, y + 7.7f, cz + 0.6f);
        r.pop();
    }

    /** Liquid level tube on the front of a tank. */
    private static void level(RenderCtx r, float x, float z, float y0, float y1, float fill, int color) {
        r.sprite("paint_dark").noTint().box(x - 1.4f, y0 - 1.5f, z - 1.2f, x + 1.4f, y0, z + 1.2f).box(x - 1.4f, y1, z - 1.2f, x + 1.4f, y1 + 1.5f, z + 1.2f);
        r.sprite("paint_white").tint(color).box(x - 0.8f, y0, z - 0.6f, x + 0.8f, y0 + (y1 - y0) * fill, z + 0.8f);
        r.noTint();
    }

    /** A straight stainless pipe between two corners. */
    private static void pipe(RenderCtx r, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite("pipe_steel").noTint().box(x0, y0, z0, x1, y1, z1);
    }

    /** White control cabinet with a lit screen (progress bar) and a red stop button. Screen faces the front. */
    private static void panel(RenderCtx r, float x, float z, float w, float h, float p, boolean on) {
        r.sprite("paint_white").noTint().box(x, 1.6f, z, x + w, h, z + 4);
        r.sprite("paint_dark").noTint().box(x + 0.8f, h - 8, z + 4, x + w - 0.8f, h - 1.5f, z + 4.5f);
        r.sprite("paint_white").glow(true).tint(on ? 0xFF2FD6FF : 0xFF274A5A).box(x + 1.5f, h - 7.3f, z + 4.5f, x + w - 1.5f, h - 2.2f, z + 4.7f, FRONT);
        r.tint(on ? 0xFF50FF80 : 0xFF31504A).box(x + 1.5f, h - 9.6f, z + 4, x + 1.5f + Math.max(0.5f, (w - 3) * p), h - 8.6f, z + 4.4f);
        r.glow(false);
        r.sprite("paint_red").noTint().box(x + w / 2 - 0.9f, h - 13, z + 4, x + w / 2 + 0.9f, h - 11.2f, z + 5);
        r.sprite("vent_grille").noTint().box(x + 1, 3, z + 4, x + w - 1, 8, z + 4.2f);
    }

    private static void beacon(RenderCtx r, float x, float y, float z, boolean on) {
        r.sprite("steel_bare").noTint().box(x - 0.4f, y, z - 0.4f, x + 0.4f, y + 3, z + 0.4f);
        r.sprite("paint_green").glow(on).tint(on ? 0xFF55FF55 : 0xFF335533).box(x - 1.1f, y + 3, z - 1.1f, x + 1.1f, y + 4.6f, z + 1.1f);
        r.sprite("paint_yellow").glow(!on).tint(!on ? 0xFFFFC020 : 0xFF665010).box(x - 1.1f, y + 4.6f, z - 1.1f, x + 1.1f, y + 6.2f, z + 1.1f);
        r.glow(false).noTint();
    }

    /** Flat belt on a steel bed between x0 and x1, with rollers. */
    private static void belt(RenderCtx r, float x0, float x1, float z0, float z1, float y, float t) {
        r.sprite("steel_bare").noTint();
        for (float x = x0 + 2; x < x1; x += 20) r.box(x, 1.6f, z0 + 1, x + 1.6f, y - 2, z0 + 2.6f).box(x, 1.6f, z1 - 2.6f, x + 1.6f, y - 2, z1 - 1);
        r.sprite("chrome").noTint().box(x0, y - 2, z0, x1, y - 0.5f, z0 + 1).box(x0, y - 2, z1 - 1, x1, y - 0.5f, z1);
        r.sprite("rubber_black").noTint().box(x0, y - 1.6f, z0 + 1, x1, y - 0.8f, z1 - 1);
        r.sprite("pipe_steel").noTint().cylinder(2, x0 + 1, y - 1.4f, (z0 + z1) / 2, 1, z1 - z0, 8).cylinder(2, x1 - 1, y - 1.4f, (z0 + z1) / 2, 1, z1 - z0, 8);
    }

    // ------------------------------------------------------------------ the machines

    /** 3 x 3 x 3: one jacketed reactor with agitator, level tube, charge chute, recirculation loop and panel. */
    private static void reactor(RenderCtx r, float p, float t, boolean on) {
        plinth(r, 48, 48);
        tank(r, 21, 21, 14, 12, 34);
        motor(r, 21, 21, 36.5f, t);
        level(r, 21, 35.6f, 16, 30, on ? 0.25f + 0.65f * Math.min(1, p * 2) : 0.2f, 0xFF48D0C0);
        // charge chute on the lid
        r.sprite("chrome").noTint().cone(1, 11, 40, 17, 1.5f, 4, 5, 10);
        pipe(r, 10, 34, 16, 12, 38, 18);
        // recirculation: out of the cone, along the side, back into the lid
        pipe(r, 20, 6, 20, 39, 8, 22); pipe(r, 37, 8, 20, 39, 42, 22); pipe(r, 25, 40, 20, 39, 42, 22);
        r.sprite("paint_green").noTint().box(34, 1.6f, 17, 42, 7, 25);      // pump
        r.sprite("paint_red").noTint().cylinder(2, 38, 20, 23.2f, 2, 1, 10);   // valve wheel
        panel(r, 34, 36, 11, 30, p, on);
        beacon(r, 39.5f, 30, 38, on);
    }

    /** 5 x 3 x 3: rotary tablet press under glass, then the drum coater with its tumbling drum. */
    private static void tablets(RenderCtx r, float p, float t, boolean on) {
        plinth(r, 80, 48);
        // press cabinet
        r.sprite("paint_white").noTint().box(3, 1.6f, 6, 33, 18, 38);
        r.sprite("chrome").noTint().box(3, 18, 6, 33, 19.2f, 38);
        r.push().rotate(1, t * 120, 18, 0, 22);
        r.sprite("steel_bare").noTint().cylinder(1, 18, 22, 22, 9, 5, 16);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            r.sprite("chrome").noTint().cylinder(1, 18 + (float) Math.cos(a) * 7, 26.5f, 22 + (float) Math.sin(a) * 7, 1.1f, 4, 6);
        }
        r.pop();
        r.sprite("chrome").noTint().cone(1, 18, 36, 22, 2, 6.5f, 8, 12).cylinder(1, 18, 42, 22, 6.5f, 4, 12);   // powder hopper
        pipe(r, 17, 28, 21, 19, 32, 23);
        r.sprite("paint_dark").noTint();
        for (float x : new float[]{3.5f, 31}) for (float z : new float[]{6.5f, 36}) r.box(x, 19.2f, z, x + 1.5f, 34, z + 1.5f);
        r.box(3.5f, 34, 6.5f, 32.5f, 35.5f, 37.5f);
        // chute to the coater
        pipe(r, 33, 17, 24, 44, 19, 28);
        // coater cabinet with a round window
        r.sprite("paint_white").noTint().box(44, 1.6f, 6, 74, 38, 30);
        r.box(44, 1.6f, 30, 48, 38, 36).box(70, 1.6f, 30, 74, 38, 36).box(48, 1.6f, 30, 70, 11, 36).box(48, 33, 30, 70, 38, 36);
        r.sprite("paint_dark").noTint().box(48, 11, 30, 70, 33, 30.6f);
        r.push().rotate(2, t * 160, 59, 22, 33);
        r.sprite("chrome").noTint().cylinder(2, 59, 22, 32.5f, 10, 3, 16);
        r.sprite("paint_yellow").tint(0xFFFFB050);
        for (int i = 0; i < 6; i++) {
            double a = Math.PI * 2 * i / 6;
            float x = 59 + (float) Math.cos(a) * 5.5f, y = 22 + (float) Math.sin(a) * 5.5f;
            r.box(x - 1.3f, y - 1.3f, 34, x + 1.3f, y + 1.3f, 35.4f);
        }
        r.noTint().pop();
        pipe(r, 62, 38, 14, 68, 46, 20); pipe(r, 62, 43, 2, 68, 46, 20);   // exhaust duct
        panel(r, 33, 38, 11, 30, p, on);
        beacon(r, 72, 38, 10, on);
        r.sprite("glass").noTint().box(5, 19.2f, 37, 31, 34, 37.2f, FRONT);
    }

    /** 5 x 2 x 2: blister former, sealing station and cartoner along one belt. */
    private static void packaging(RenderCtx r, float p, float t, boolean on) {
        plinth(r, 80, 32);
        belt(r, 3, 77, 11, 21, 14, t);
        // film reel and foil reel
        r.sprite("steel_bare").noTint().box(7, 1.6f, 7, 9, 26, 9);
        r.push().rotate(2, -t * 140, 8, 25, 12);
        r.sprite("chrome").noTint().cylinder(2, 8, 25, 12, 5.5f, 4, 14);
        r.sprite("paint_dark").noTint().box(4, 24.4f, 9.8f, 12, 25.6f, 10);
        r.pop();
        // sealing head going up and down
        float dip = on ? (float) Math.abs(Math.sin(t * 5)) * 3 : 3;
        r.sprite("paint_blue").noTint().box(21, 1.6f, 4, 35, 24, 9).box(21, 22, 9, 35, 27, 21);
        r.sprite("chrome").noTint().box(24, 16 + dip, 12, 32, 22, 20);
        // cartoner
        r.sprite("paint_white").noTint().box(47, 1.6f, 3, 63, 28, 9).box(47, 22, 9, 63, 28, 24);
        r.sprite("vent_grille").noTint().box(49, 24, 24, 61, 27, 24.2f);
        // packs riding the belt
        float shift = on ? (t * 8) % 12 : 0;
        for (float x = 12 + shift; x < 74; x += 12) {
            r.sprite("paint_white").noTint().box(x, 13.2f, 13, x + 6, x > 46 ? 17 : 14, 19);
            r.sprite("paint_blue").noTint().box(x + 1, x > 46 ? 17 : 14, 14, x + 5, x > 46 ? 17.2f : 14.3f, 18);
        }
        panel(r, 67, 2, 10, 27, p, on);
        beacon(r, 55, 25.5f, 6, on);
        r.sprite("glass").noTint().box(21, 14, 21, 35, 22, 21.2f, FRONT).box(47, 14, 24, 63, 22, 24.2f, FRONT);
    }

    /** 6 x 3 x 3: vial line in a glass isolator: infeed turntable, needles, stoppering wheel, filter hood on top. */
    private static void filling(RenderCtx r, float p, float t, boolean on) {
        plinth(r, 96, 48);
        r.sprite("paint_white").noTint().box(6, 1.6f, 9, 90, 15, 37);
        r.sprite("chrome").noTint().box(5, 15, 8, 91, 16.4f, 38);
        r.sprite("vent_grille").noTint();
        for (float x = 12; x < 80; x += 20) r.box(x, 4, 37, x + 14, 11, 37.2f);
        belt(r, 8, 88, 20, 26, 19, t);
        // turntables
        for (float cx : new float[]{15, 81}) {
            r.push().rotate(1, t * 90, cx, 0, 23);
            r.sprite("chrome").noTint().cylinder(1, cx, 17.5f, 23, 6.5f, 2, 16);
            r.sprite("glass").noTint();
            for (int i = 0; i < 6; i++) {
                double a = Math.PI * 2 * i / 6;
                float x = cx + (float) Math.cos(a) * 4.5f, z = 23 + (float) Math.sin(a) * 4.5f;
                r.box(x - 1, 18.5f, z - 1, x + 1, 22, z + 1);
            }
            r.pop();
        }
        // vials on the belt
        float shift = on ? (t * 6) % 6 : 0;
        for (float x = 24 + shift; x < 72; x += 6) {
            r.sprite("paint_white").tint(0xFFBFE8FF).box(x, 18.2f, 22, x + 2, 22, 24);
            r.sprite("steel_bare").noTint().box(x + 0.3f, 22, 22.3f, x + 1.7f, 23, 23.7f);
        }
        // needle gantry
        float dip = on ? (float) Math.abs(Math.sin(t * 4)) * 3 : 3;
        r.sprite("steel_bare").noTint().box(32, 16.4f, 14, 34, 34, 16).box(50, 16.4f, 14, 52, 34, 16).box(32, 31, 14, 52, 34, 24);
        r.sprite("chrome").noTint();
        for (int i = 0; i < 4; i++) r.box(35 + i * 4.5f, 24 + dip, 22.6f, 35.8f + i * 4.5f, 31, 23.4f);
        r.cylinder(1, 42, 38, 18, 4, 7, 12);   // header vessel
        pipe(r, 41.3f, 34, 19, 42.7f, 35, 23);
        // stoppering wheel
        r.sprite("steel_bare").noTint().box(63, 16.4f, 14, 65, 30, 16);
        r.push().rotate(2, t * 200, 64, 29, 20);
        r.sprite("paint_blue").noTint().cylinder(2, 64, 29, 20, 5, 3, 14);
        r.sprite("chrome").noTint().box(59.5f, 28.4f, 21.6f, 68.5f, 29.6f, 22);
        r.pop();
        // isolator frame and filter hood
        r.sprite("steel_bare").noTint();
        for (float x : new float[]{22, 47, 72}) for (float z : new float[]{8.5f, 36}) r.box(x, 16.4f, z, x + 1.4f, 40, z + 1.4f);
        r.sprite("paint_white").noTint().box(20, 40, 7, 76, 46, 39);
        r.sprite("vent_grille").noTint().box(24, 46, 11, 72, 46.6f, 35);
        r.sprite("paint_white").glow(true).noTint().box(24, 39.4f, 20, 72, 40, 26);
        r.glow(false);
        panel(r, 78, 39, 12, 32, p, on);
        beacon(r, 74, 46, 12, on);
        r.sprite("glass").noTint().box(22, 16.4f, 37.6f, 73.4f, 40, 37.8f, FRONT);
    }

    /** 4 x 4 x 3 (four high): main bioreactor, seed tank, media bag on a stand, pipe bridge. */
    private static void bioreactor(RenderCtx r, float p, float t, boolean on) {
        plinth(r, 64, 48);
        tank(r, 20, 21, 15, 14, 48);
        motor(r, 20, 21, 50.5f, t);
        level(r, 20, 36.6f, 20, 42, on ? 0.45f + 0.45f * p : 0.3f, 0xFFD8B040);
        // round sight windows with bubbles
        r.sprite("paint_dark").noTint().cylinder(2, 12, 30, 34.4f, 3.4f, 1.6f, 14);
        r.sprite("paint_white").glow(on).tint(on ? 0xFFE8C860 : 0xFF4A4430).cylinder(2, 12, 30, 35.2f, 2.5f, 0.6f, 14);
        if (on) for (int i = 0; i < 3; i++) {
            float y = 28 + (t * 3 + i * 1.6f) % 4;
            r.tint(0xFFFFFFFF).box(10.8f + i, y, 35.5f, 11.5f + i, y + 0.7f, 35.8f);
        }
        r.glow(false).noTint();
        tank(r, 47, 18, 8.5f, 12, 30);
        motor(r, 47, 18, 32.5f, t * 1.4f);
        pipe(r, 34, 44, 20, 49, 46, 22); pipe(r, 47, 40, 20, 49, 46, 22);
        pipe(r, 30, 6, 24, 47, 8, 26); pipe(r, 45, 8, 17, 47, 12, 26);
        // media stand
        r.sprite("steel_bare").noTint().box(57, 1.6f, 30, 58.4f, 46, 31.4f).box(50, 45, 30, 58.4f, 46.4f, 31.4f);
        r.sprite("paint_white").tint(0xFFE0A0A0).box(49.5f, 30, 29, 54.5f, 43, 33);
        pipe(r, 51.5f, 22, 20, 52.5f, 30, 31);
        r.sprite("paint_white").noTint().box(3, 56, 8, 36, 58, 34);   // service deck rail
        r.sprite("paint_yellow").noTint().box(3, 62, 33, 36, 63, 34).box(3, 58, 33, 4, 62, 34).box(19, 58, 33, 20, 62, 34).box(35, 58, 33, 36, 62, 34);
        panel(r, 49, 38, 13, 30, p, on);
        beacon(r, 58, 30, 40, on);
    }

    /** 3 x 2 x 3: three glass columns on a stainless skid with a manifold and pump. */
    private static void chromatography(RenderCtx r, float p, float t, boolean on) {
        plinth(r, 48, 32);
        r.sprite("steel_bare").noTint().box(2, 1.6f, 3, 34, 5, 27);
        int[] col = {0xFF6FB8FF, 0xFFD890E8, 0xFFFFD060};
        for (int i = 0; i < 3; i++) {
            float x = 7 + i * 11;
            r.sprite("chrome").noTint().cylinder(1, x, 7.5f, 11, 4.6f, 5, 12).cylinder(1, x, 38, 11, 4.6f, 4, 12);
            float band = on ? (p * 3 - i * 0.5f + 1) % 1 : 0.2f * i + 0.2f;
            r.sprite("paint_white").tint(0xFFE8E4D8).cylinder(1, x, 23, 11, 2.8f, 26, 10);
            r.tint(col[i]).cylinder(1, x, 33 - band * 20, 11, 3.0f, 4, 10);
            r.sprite("glass").noTint().cylinder(1, x, 23, 11, 3.6f, 26, 12);
            pipe(r, x - 0.6f, 40, 10.4f, x + 0.6f, 44, 11.6f);
        }
        pipe(r, 6, 43, 10.4f, 30, 44.4f, 11.6f);
        // valve manifold
        r.sprite("paint_dark").noTint().box(5, 8, 20, 31, 14, 23);
        for (float x = 8; x < 30; x += 5.5f) {
            r.sprite("chrome").noTint().cylinder(2, x, 11, 24, 1.6f, 2, 8);
            r.sprite("paint_white").glow(on).tint(on && ((int) (t * 2) + (int) x) % 3 == 0 ? 0xFF60FF90 : 0xFF406050).box(x - 0.5f, 14, 21, x + 0.5f, 15, 22);
            r.glow(false);
        }
        r.sprite("paint_blue").noTint().box(24, 5, 24, 32, 11, 29);
        panel(r, 36, 14, 10, 34, p, on);
        beacon(r, 41, 34, 16, on);
    }

    /** 3 x 3 x 3: horizontal stainless drum-door dryer with shelves of vials behind a window, and the cold trap. */
    private static void dryer(RenderCtx r, float p, float t, boolean on) {
        plinth(r, 48, 48);
        r.sprite("steel_bare").noTint().box(3, 1.6f, 8, 37, 8, 38);
        r.sprite("chrome").noTint().box(3, 8, 8, 37, 44, 34);
        r.box(3, 8, 34, 7, 44, 38).box(33, 8, 34, 37, 44, 38).box(7, 8, 34, 33, 12, 38).box(7, 40, 34, 33, 44, 38);
        r.sprite("paint_dark").noTint().box(7, 12, 34, 33, 40, 34.5f);
        for (int s = 0; s < 4; s++) {
            float y = 14 + s * 6.5f;
            r.sprite("pipe_steel").noTint().box(8, y, 34.5f, 32, y + 0.8f, 37);
            r.sprite("paint_white").tint(on && p > 0.5f ? 0xFFFFFFFF : 0xFFBFE8FF);
            for (float x = 9; x < 31; x += 3.5f) r.box(x, y + 0.8f, 35, x + 2, y + 3.8f, 37);
        }
        r.noTint();
        r.sprite("chrome").noTint().cylinder(2, 35, 26, 38.6f, 2.6f, 1.2f, 10);   // door wheel
        r.sprite("paint_dark").noTint().box(34.6f, 23.6f, 39.2f, 35.4f, 28.4f, 39.8f).box(32.6f, 25.6f, 39.2f, 37.4f, 26.4f, 39.8f);
        // cold trap and vacuum pump
        tank(r, 42.5f, 14, 5, 12, 30);
        pipe(r, 36, 36, 13, 43.5f, 38, 15); pipe(r, 41.5f, 32, 13, 43.5f, 38, 15);
        r.sprite("paint_green").noTint().box(38, 1.6f, 22, 46, 9, 30);
        r.sprite("paint_white").glow(on).tint(on ? 0xFF80D8FF : 0xFF385060).box(8, 41.5f, 38, 32, 42.5f, 38.3f);
        r.glow(false).noTint();
        panel(r, 38, 38, 9, 30, p, on);
        beacon(r, 8, 44, 12, on);
        r.sprite("glass").noTint().box(7, 12, 37.4f, 33, 40, 37.6f, FRONT);
    }

    /** 3 x 2 x 3: two-door glass fronted chamber with lit shelves of samples. */
    private static void chamber(RenderCtx r, float p, boolean on) {
        plinth(r, 48, 32);
        r.sprite("paint_white").noTint().box(2, 1.6f, 3, 46, 46, 22);
        r.box(2, 1.6f, 22, 5, 46, 28).box(43, 1.6f, 22, 46, 46, 28).box(5, 1.6f, 22, 43, 9, 28).box(5, 39, 22, 43, 46, 28);
        r.sprite("paint_light").tint(0xFFD8ECF4).box(5, 9, 22, 43, 39, 22.4f);
        r.noTint();
        for (int s = 0; s < 3; s++) {
            float y = 11 + s * 9;
            r.sprite("pipe_steel").noTint().box(5, y, 22.4f, 43, y + 0.6f, 27);
            for (float x = 7; x < 41; x += 6) {
                r.sprite("paint_white").tint(s == 0 ? 0xFFE8A040 : s == 1 ? 0xFF70B0E8 : 0xFF80C890).box(x, y + 0.6f, 23.5f, x + 3.6f, y + 5, 26);
                r.sprite("paint_white").noTint().box(x + 0.6f, y + 2, 26, x + 3, y + 3.6f, 26.2f);
            }
        }
        r.sprite("paint_white").glow(true).noTint().box(6, 38, 26, 42, 39, 27);
        r.glow(false);
        r.sprite("steel_bare").noTint().box(23.3f, 9, 27.4f, 24.7f, 39, 28.6f).box(20, 19, 28.4f, 21.2f, 29, 29.6f).box(26.8f, 19, 28.4f, 28, 29, 29.6f);
        r.sprite("vent_grille").noTint().box(6, 3, 28, 24, 7.5f, 28.2f);
        r.sprite("paint_dark").noTint().box(28, 40, 28, 41, 45, 28.4f);
        r.sprite("paint_white").glow(true).tint(on ? 0xFF2FD6FF : 0xFF274A5A).box(29, 41, 28.4f, 40, 44, 28.6f, FRONT);
        r.tint(0xFF50FF80).box(29, 40.2f, 28.4f, 29 + Math.max(0.4f, 11 * p), 40.8f, 28.6f);
        r.glow(false).noTint();
        beacon(r, 40, 46, 10, on);
        r.sprite("glass").noTint().box(5, 9, 27.6f, 43, 39, 27.8f, FRONT);
    }

    /** 4 x 3 x 3: lab bench with microscope, analyser and sample carousel, a fume hood and a specimen fridge. */
    private static void qcLab(RenderCtx r, float p, float t, boolean on) {
        plinth(r, 64, 48);
        // back run: fume hood
        r.sprite("paint_white").noTint().box(3, 1.6f, 3, 29, 16, 17).box(3, 16, 3, 29, 40, 6).box(3, 16, 3, 5, 40, 17).box(27, 16, 3, 29, 40, 17).box(3, 36, 3, 29, 44, 17);
        r.sprite("chrome").noTint().box(3, 16, 6, 29, 17.2f, 17);
        r.sprite("paint_white").tint(0xFF70D0FF).box(9, 17.2f, 9, 12, 22, 12);
        r.tint(0xFFFF90A0).box(15, 17.2f, 8, 18, 21, 11);
        r.tint(0xFFB0F090).box(20, 17.2f, 10, 23, 23, 13);
        r.noTint();
        r.sprite("paint_white").glow(true).noTint().box(6, 35, 8, 26, 36, 14);
        r.glow(false);
        // specimen fridge
        r.sprite("paint_white").noTint().box(47, 1.6f, 3, 61, 42, 16);
        r.sprite("steel_bare").noTint().box(48.5f, 10, 16, 49.5f, 30, 17.2f).box(47, 14.6f, 16, 61, 15.2f, 16.3f);
        // front bench
        r.sprite("paint_light").noTint().box(3, 1.6f, 27, 61, 13, 41);
        r.sprite("chrome").noTint().box(2, 13, 26, 62, 14.6f, 43);
        // microscope
        r.sprite("paint_dark").noTint().box(7, 14.6f, 30, 14, 16, 38).box(12, 16, 32, 14, 26, 35).box(8, 24, 32, 13, 26, 35);
        r.sprite("chrome").noTint().cylinder(1, 9.5f, 22, 33.5f, 1.4f, 4, 8).cylinder(1, 9.5f, 28, 33.5f, 1.1f, 4, 8);
        // sample carousel under an arm
        r.push().rotate(1, t * 80, 27, 0, 34);
        r.sprite("paint_white").noTint().cylinder(1, 27, 15.8f, 34, 6, 2.4f, 16);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            float x = 27 + (float) Math.cos(a) * 4.4f, z = 34 + (float) Math.sin(a) * 4.4f;
            r.sprite("paint_white").tint(i % 2 == 0 ? 0xFF70C0FF : 0xFFFFC060).box(x - 0.7f, 17, z - 0.7f, x + 0.7f, 20, z + 0.7f);
        }
        r.noTint().pop();
        float dip = on ? (float) Math.abs(Math.sin(t * 3)) * 3 : 3;
        r.sprite("steel_bare").noTint().box(34, 14.6f, 33, 36, 28, 35).box(26, 27, 33, 36, 28.6f, 35);
        r.sprite("chrome").noTint().box(27, 20 + dip, 33.6f, 27.8f, 27, 34.4f);
        // analyser with screen
        r.sprite("paint_white").noTint().box(41, 14.6f, 29, 57, 25, 39);
        r.sprite("paint_dark").noTint().box(43, 17, 39, 55, 23.5f, 39.4f);
        r.sprite("paint_white").glow(true).tint(on ? 0xFF2FD6FF : 0xFF274A5A).box(43.6f, 17.6f, 39.4f, 54.4f, 22.9f, 39.6f, FRONT);
        r.tint(0xFF50FF80);
        for (int i = 0; i < 6; i++) if (p * 6 >= i) r.box(44.6f + i * 1.6f, 18.2f, 39.6f, 45.6f + i * 1.6f, 19 + (i * 7 % 4), 39.8f);
        r.glow(false).noTint();
        beacon(r, 54, 25, 31, on);
        r.sprite("glass").noTint().box(5, 24, 17, 27, 35, 17.2f, FRONT);
    }
}
