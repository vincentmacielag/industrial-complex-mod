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
 * Burn-in Rack, 3 x 2 x 3 blocks (48 x 48 x 32 px, front = +z): three shelves of machines under full load, each with a test
 * screen and a lamp that turns green when it has passed, coolant pipes at the sides and two exhaust fans on top.
 */
final class BurnInModel implements MachineModel {
    private static final int FRONT = 8;

    @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return null; }
    @Override public int effect() { return 2; }

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float p = on ? Mth.clamp(be.animProgress(pt), 0, 1) : 0, t = on ? be.animTime(pt) : 0;
        if (MeshDebug.demo) { on = true; p = 0.6f; t = 12.34f; }
        long start = System.nanoTime();
        Mesh mesh = MeshDraw.pick("burnin");
        if (mesh == null) draw(r, on, p, t);
        else drawFromMesh(r, mesh, MeshDraw.far(be.getBlockPos()), on, p, t);
        MeshDebug.drawn(start);
    }

    /** The mesh (tools/mesh/burnin.py), lit and turned the same way as the box drawing below. */
    private static void drawFromMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        int passed = (int) (p * 9.001f);
        for (int row = 0; row < 3; row++) {
            for (int i = 0; i < 3; i++) {
                r.push().translate(i * 13.4f, row * 12.6f, 0);
                MeshDraw.part(r, m, far, "strip", on ? (row % 2 == 0 ? 0xFF40C0FF : 0xFF9060FF) : 0xFF303848, on);
                MeshDraw.part(r, m, far, "screen", on ? 0xFFFFFFFF : 0xFF303844, on);
                boolean pass = row * 3 + i < passed;
                MeshDraw.part(r, m, far, "lamp", !on ? 0xFF404448 : pass ? 0xFF40FF60 : 0xFFFFB020, on);
                if (on && !far) for (int b = 0; b < 5; b++) {
                    float h = 0.8f + 1.6f * (0.5f + 0.5f * Mth.sin(t * 5 + b * 1.3f + i * 2 + row * 3));
                    r.push().translate(b * 1.4f, 8.4f, 0);
                    r.pose.scale(1, h, 1);
                    MeshDraw.part(r, m, far, "bar", 0xFF50FF90, true);
                    r.pop();
                }
                r.pop();
            }
        }
        for (float x : new float[]{13, 35}) {
            r.push().translate(x, 0, 0).rotate(1, t * 720 + x, 0, 0, 16);
            MeshDraw.part(r, m, far, "fan");
            r.pop();
        }
        r.push().translate(4, 0, 0);
        r.pose.scale(Math.max(0.6f, 40 * p), 1, 1);
        MeshDraw.part(r, m, far, "prog", on ? 0xFF40E060 : 0xFF405048, on);
        r.pop();
    }

    private static void draw(RenderCtx r, boolean on, float p, float t) {
        r.sprite("paint_dark").noTint().box(1, 0, 2, 47, 3, 30);
        r.sprite("warning_stripes").noTint().box(1, 3, 28.6f, 47, 3.4f, 30);
        // posts, back panel, side rails
        r.sprite("paint_white").noTint();
        for (float x : new float[]{1, 44}) for (float z : new float[]{3, 26}) r.box(x, 3, z, x + 3, 42, z + 3);
        r.sprite("steel_bare").noTint().box(4, 3, 3, 44, 42, 4);
        // back of the rack: three vent panels and the mains cable duct
        for (int row = 0; row < 3; row++) {
            float y = 7 + row * 12.6f;
            r.sprite("paint_white").noTint().box(7, y - 1, 2.4f, 33, y + 8, 3, 4);
            r.sprite("vent_grille").noTint().box(9, y, 2, 31, y + 7, 2.4f, 4);
        }
        r.sprite("paint_yellow").noTint().box(36, 3, 2, 40, 42, 3);
        r.sprite("control_panel").noTint().box(35, 20, 1.6f, 41, 30, 2, 4);
        int passed = (int) (p * 9.001f);
        for (int row = 0; row < 3; row++) {
            float y = 4 + row * 12.6f;
            r.sprite("paint_light").noTint().box(2, y, 4, 46, y + 1.4f, 28);
            r.sprite("paint_dark").noTint().box(2, y - 0.2f, 28, 46, y + 1.6f, 28.6f, FRONT);
            for (int i = 0; i < 3; i++) {
                float x = 5 + i * 13.4f, top = y + 1.4f;
                // the machine on test, with a lit side window
                r.sprite("paint_dark").noTint().box(x, top, 6, x + 11, top + 9, 20);
                r.sprite("vent_grille").noTint().box(x + 1, top + 5, 20, x + 10, top + 8.4f, 20.3f, FRONT);
                r.sprite("paint_blue").glow(on).tint(on ? (row % 2 == 0 ? 0xFF40C0FF : 0xFF9060FF) : 0xFF303848).box(x + 1, top + 1, 20, x + 10, top + 1.8f, 20.3f, FRONT);
                r.glow(false);
                // test screen in front with a load graph that moves
                r.sprite("paint_dark").noTint().box(x + 3, top, 25, x + 8, top + 0.6f, 27).box(x + 5, top, 25, x + 6, top + 2, 26);
                r.box(x + 1, top + 2, 25, x + 10, top + 8, 26);
                r.sprite("control_screen").glow(on).tint(on ? 0xFFFFFFFF : 0xFF303844).box(x + 1.6f, top + 2.6f, 26, x + 9.4f, top + 7.4f, 26.2f, FRONT);
                if (on) for (int b = 0; b < 5; b++) {
                    float h = 0.8f + 1.6f * (0.5f + 0.5f * Mth.sin(t * 5 + b * 1.3f + i * 2 + row * 3));
                    r.sprite("paint_green").glow(true).tint(0xFF50FF90).box(x + 2.2f + b * 1.4f, top + 3, 26.2f, x + 3 + b * 1.4f, top + 3 + h, 26.4f, FRONT);
                }
                boolean pass = row * 3 + i < passed;
                r.sprite("paint_white").glow(on).tint(!on ? 0xFF404448 : pass ? 0xFF40FF60 : 0xFFFFB020).box(x + 4.5f, y + 0.2f, 28.6f, x + 6.5f, y + 1.2f, 28.9f, FRONT);
                r.glow(false).noTint();
            }
        }
        // coolant manifolds: cold supply on the left, warm return on the right
        r.sprite("paint_blue").tint(0xFF3080E0).cylinder(1, 2.4f, 22, 17, 1.2f, 36, 8).box(2.4f, 10, 16, 5, 11.4f, 18).box(2.4f, 22.6f, 16, 5, 24, 18).box(2.4f, 35.2f, 16, 5, 36.6f, 18);
        r.sprite("paint_red").tint(0xFFD05040).cylinder(1, 45.6f, 22, 17, 1.2f, 36, 8).box(43, 8, 16, 45.6f, 9.4f, 18).box(43, 20.6f, 16, 45.6f, 22, 18).box(43, 33.2f, 16, 45.6f, 34.6f, 18);
        // exhaust hood with two fans
        r.sprite("paint_white").noTint().box(1, 42, 3, 47, 45, 29);
        r.sprite("paint_dark").noTint().box(3, 42.6f, 29, 45, 44.4f, 29.3f, FRONT);
        for (float x : new float[]{13, 35}) {
            r.sprite("vent_grille").noTint().box(x - 9, 45, 7, x + 9, 45.4f, 25);
            r.push().rotate(1, t * 720 + x, x, 0, 16);
            r.sprite("chrome").noTint().box(x - 7, 45.5f, 15, x + 7, 46.1f, 17).box(x - 1, 45.5f, 9, x + 1, 46.1f, 23);
            r.pop();
            r.sprite("paint_dark").noTint().cylinder(1, x, 46.6f, 16, 1.8f, 1.4f, 10);
        }
        // overall progress along the hood
        r.sprite("paint_white").glow(on).tint(on ? 0xFF40E060 : 0xFF405048).box(4, 43, 29.3f, 4 + Math.max(0.6f, 40 * p), 44, 29.6f, FRONT);
        r.glow(false).noTint();
    }
}
