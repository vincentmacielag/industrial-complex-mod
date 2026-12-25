/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.chips;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.MultiblockBlockEntity;

/** Lithography Cell, 6 x 4 x 4: clean room under amber light, tall stepper with lens barrel and stepping stage, coat/develop track. */
public final class LithoModel extends FabModel {
    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float p = on ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0, t = on ? be.animTime(pt) : 0;
        if (MeshDebug.demo) { on = true; p = 0.6f; t = 12.34f; }
        long start = System.nanoTime();
        Mesh mesh = Lanes.on("mesh") && !MeshDebug.old ? Meshes.get("litho") : null;
        if (mesh == null) draw(r, on, p, t);
        else drawMesh(r, mesh, MeshDraw.far(be.getBlockPos()), on, p, t);
        MeshDebug.drawn(start);
    }

    private static void drawMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        int step = (int) (t * 5);
        float sx = on ? (step % 4) * 1.6f - 2.4f : 0, sz = on ? (step / 4 % 3) * 1.6f - 1.6f : 0;
        r.push().translate(sx, 0, sz);
        MeshDraw.part(r, m, far, "stage");
        MeshDraw.part(r, m, far, "stage_wafer", 0xFF9C80C0, false);
        r.pop();
        boolean flash = on && (t * 5) % 1 < 0.45f;
        MeshDraw.part(r, m, far, "flash", flash ? 0xFFC060FF : 0xFF3A3048, flash);
        for (float z : new float[]{20, 42}) {
            r.push().translate(0, 0, z).rotate(1, t * 900, 78, 0, 0);
            MeshDraw.part(r, m, far, "chuck");
            MeshDraw.part(r, m, far, "chuck_wafer", z < 30 ? 0xFFB08060 : 0xFF9098A8, false);
            r.pop();
        }
        int done = Math.round(p * 8);
        cassette(r, m, far, 34, 8 - done, 0xFFC0C8E0);
        cassette(r, m, far, 18, done, 0xFF9C80C0);
        MeshDraw.part(r, m, far, "lamps");
        MeshDraw.part(r, m, far, "lamp_green", on ? 0xFF55FF55 : 0xFF335533, on);
        MeshDraw.part(r, m, far, "lamp_yellow", on ? 0xFF665010 : 0xFFFFC020, !on);
        screen(r, 22, 22, 46, p, on);
        MeshDraw.part(r, m, far, "glass");
    }

    /** n of 8 wafers on edge in the rack at depth z. */
    private static void cassette(RenderCtx r, Mesh m, boolean far, float z, int n, int colour) {
        r.push().translate(0, 0, z);
        MeshDraw.part(r, m, far, "cassette");
        for (int i = 0; i < Math.min(8, n); i++) {
            MeshDraw.part(r, m, far, "cass_wafer", colour, false);
            r.translate(0, 0, 1);
        }
        r.pop();
    }

    @Override void draw(RenderCtx r, boolean on, float p, float t) {
        floor(r, 96, 64);
        shellBack(r, 96, 64, 64);
        // stepper
        r.sprite("steel_bare").noTint().box(30, 2.4f, 12, 62, 16, 44);
        r.sprite("paint_dark").noTint().box(31, 16, 13, 61, 17, 43);
        int step = (int) (t * 5);
        float sx = on ? (step % 4) * 1.6f - 2.4f : 0, sz = on ? (step / 4 % 3) * 1.6f - 1.6f : 0;
        r.sprite("chrome").noTint().box(40 + sx, 17, 22 + sz, 52 + sx, 19, 34 + sz);
        wafer(r, 46 + sx, 19.4f, 28 + sz, 5, 0xFF9C80C0);
        r.sprite("paint_white").noTint().box(32, 16, 14, 36, 48, 19).box(56, 16, 14, 60, 48, 19).box(32, 36, 14, 60, 40, 30);
        r.sprite("paint_dark").noTint().cylinder(1, 46, 30, 28, 5, 14, 14);
        r.sprite("chrome").noTint().cylinder(1, 46, 34, 28, 5.6f, 2, 14).cylinder(1, 46, 26, 28, 5.6f, 2, 14).cone(1, 46, 22, 28, 3, 5, 3, 14);
        r.sprite("paint_white").noTint().box(38, 40, 20, 54, 50, 36);
        r.sprite("paint_dark").noTint().box(41, 40, 22, 51, 41, 34);
        // exposure flash under the lens
        boolean flash = on && (t * 5) % 1 < 0.45f;
        r.sprite("paint_white").glow(flash).tint(flash ? 0xFFC060FF : 0xFF3A3048).cylinder(1, 46, 20.6f, 28, 1.8f, 0.6f, 10);
        r.glow(false).noTint();
        // coat and develop track
        r.sprite("paint_light").noTint().box(66, 2.4f, 10, 90, 18, 54);
        for (float z : new float[]{20, 42}) {
            r.sprite("paint_dark").noTint().cylinder(1, 78, 19, z, 8, 2, 14);
            r.push().rotate(1, t * 900, 78, 0, z);
            wafer(r, 78, 20.4f, z, 5.4f, z < 30 ? 0xFFB08060 : 0xFF9098A8);
            r.sprite("paint_dark").noTint().box(73, 20.6f, z - 0.3f, 83, 20.8f, z + 0.3f);
            r.pop();
            r.sprite("chrome").noTint().box(88, 18, z - 1, 89, 28, z + 1).box(78, 27, z - 0.6f, 89, 28, z + 0.6f).box(77.6f, 23, z - 0.4f, 78.4f, 27, z + 0.4f);
        }
        // cassettes on the load ports
        cassette(r, 8, 18, 34, 8 - Math.round(p * 8), 0xFFC0C8E0);
        cassette(r, 8, 18, 18, Math.round(p * 8), 0xFF9C80C0);
        r.sprite("steel_bare").noTint().box(6, 2.4f, 16, 20, 18, 45);
        // amber lamps
        r.sprite("paint_white").glow(true).tint(0xFFFFB020);
        for (float x : new float[]{12, 40, 68}) r.box(x, 54.6f, 12, x + 16, 55.8f, 16).box(x, 54.6f, 46, x + 16, 55.8f, 50);
        r.glow(false).noTint();
        screen(r, 22, 22, 46, p, on);
        r.sprite("paint_dark").noTint().box(27, 2.4f, 44, 29, 22, 45.6f);
        stackLight(r, 88, 59, 58, on);
        shellFront(r, 96, 64, 64);
    }
}
