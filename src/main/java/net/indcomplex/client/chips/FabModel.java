/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.chips;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.core.Lanes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MultiblockBlockEntity;

/** Shared pieces of the chip fab machines: floor, clean-room shell, screen, stack light, wafers. Units: 16 per block, front is +z. */
abstract class FabModel implements MachineModel {
    static final int FRONT = 8, WEST = 16, EAST = 32;

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float p = on ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0, t = on ? be.animTime(pt) : 0;
        if (MeshDebug.demo && mesh() != null) { on = true; p = 0.6f; t = 12.34f; }
        long start = System.nanoTime();
        Mesh m = mesh() != null && Lanes.on("mesh") && !MeshDebug.old ? Meshes.get(mesh()) : null;
        if (m == null) draw(r, on, p, t);
        else poseMesh(r, m, MeshDraw.far(be.getBlockPos()), on, p, t);
        if (mesh() != null) MeshDebug.drawn(start);
    }

    String mesh() { return null; }
    void poseMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {}

    /** The two stack light lamps of a mesh (tools/mesh/parts.py stack_light), coloured like {@link #stackLight}. */
    static void meshLamps(RenderCtx r, Mesh m, boolean far, boolean on) {
        MeshDraw.part(r, m, far, "lamp_green", on ? 0xFF55FF55 : 0xFF335533, on);
        MeshDraw.part(r, m, far, "lamp_yellow", on ? 0xFF665010 : 0xFFFFC020, !on);
    }

    /** n of 8 wafers on edge in a mesh cassette whose corner is (x, y, z). */
    static void meshCassette(RenderCtx r, Mesh m, boolean far, float x, float y, float z, int n, int colour) {
        r.push().translate(x, y, z);
        MeshDraw.part(r, m, far, "cassette");
        for (int i = 0; i < Math.min(8, n); i++) {
            MeshDraw.part(r, m, far, "cass_wafer", colour, false);
            r.translate(0, 0, 1);
        }
        r.pop();
    }

    abstract void draw(RenderCtx r, boolean on, float p, float t);

    @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return null; }
    @Override public int effect() { return 2; }

    static void floor(RenderCtx r, float w, float d) {
        r.sprite("concrete").noTint().box(1, 0, 1, w - 1, 1.6f, d - 1);
        r.sprite("paint_light").tint(0xFFC4DCE0).box(3, 1.6f, 3, w - 3, 2.4f, d - 3);
        r.noTint();
    }

    /** White frame, back wall, ceiling with filter units and front glass of a clean-room shell h units high. */
    static void shellBack(RenderCtx r, float w, float d, float h) {
        r.sprite("paint_white").noTint().box(3, 2.4f, 2, w - 3, h - 8, 3.2f);
        r.sprite("paint_light").noTint();
        for (float x = 20; x < w - 8; x += 18) r.box(x, 6, 3.2f, x + 0.6f, h - 10, 3.6f);
    }

    static void shellFront(RenderCtx r, float w, float d, float h) {
        float top = h - 8;
        r.sprite("paint_white").noTint();
        for (float x : new float[]{1, w - 3}) for (float z : new float[]{1, d - 3}) r.box(x, 1.6f, z, x + 2, top, z + 2);
        r.box(1, top, d - 3, w - 1, top + 3, d - 1).box(1, top, 1, w - 1, top + 3, 3).box(1, top, 3, 3, top + 3, d - 3).box(w - 3, top, 3, w - 1, top + 3, d - 3);
        r.box(3, 1.6f, d - 2.6f, w - 3, 6, d - 1.4f);
        r.sprite("paint_light").noTint().box(3, top, 3, w - 3, top + 1.2f, d - 3);
        for (float x = 8; x + 20 <= w - 4; x += 28) {
            r.sprite("paint_white").noTint().box(x, top + 1.2f, d / 2 - 9, x + 20, top + 5, d / 2 + 9);
            r.sprite("vent_grille").noTint().box(x + 3, top + 5, d / 2 - 6, x + 17, top + 5.6f, d / 2 + 6);
        }
        r.sprite("glass").noTint().box(3, 6, d - 2.1f, w - 3, top, d - 1.9f, FRONT);
        r.box(1.9f, 6, 3, 2.1f, top, d - 3, WEST).box(w - 2.1f, 6, 3, w - 1.9f, top, d - 3, EAST);
    }

    /** Small operator screen with a progress bar, facing front at (x, y, z). */
    static void screen(RenderCtx r, float x, float y, float z, float p, boolean on) {
        r.sprite("paint_dark").noTint().box(x, y, z - 1, x + 12, y + 9, z);
        r.sprite("control_screen").glow(true).box(x + 1, y + 1, z, x + 11, y + 8, z + 0.3f, FRONT);
        r.sprite("paint_white").tint(on ? 0xFFFFC040 : 0xFF40E060).box(x + 1.5f, y + 1.6f, z + 0.3f, x + 1.5f + Math.max(0.6f, 9 * p), y + 3, z + 0.6f, FRONT);
        r.glow(false).noTint();
    }

    static void stackLight(RenderCtx r, float x, float y, float z, boolean on) {
        r.sprite("paint_dark").noTint().box(x, y, z, x + 2, y + 2, z + 2);
        r.sprite("paint_green").glow(on).tint(on ? 0xFF55FF55 : 0xFF335533).box(x - 0.4f, y + 2, z - 0.4f, x + 2.4f, y + 3.6f, z + 2.4f);
        r.sprite("paint_yellow").glow(!on).tint(on ? 0xFF665010 : 0xFFFFC020).box(x - 0.4f, y + 3.6f, z - 0.4f, x + 2.4f, y + 5.2f, z + 2.4f);
        r.glow(false).noTint();
    }

    /** A round face turned to the front, built from slices (z0..z1 is its depth). */
    static void disc(RenderCtx r, float cx, float cy, float rad, float z0, float z1) {
        int n = Math.max(3, Math.round(rad * 1.4f));
        float step = 2 * rad / n;
        for (int i = 0; i < n; i++) {
            float dy = -rad + (i + 0.5f) * step, half = (float) Math.sqrt(Math.max(0, rad * rad - dy * dy));
            r.box(cx - half, cy + dy - step / 2, z0, cx + half, cy + dy + step / 2, z1);
        }
    }

    /** A wafer lying flat. */
    static void wafer(RenderCtx r, float x, float y, float z, float rad, int color) {
        r.sprite("chrome").tint(color).cylinder(1, x, y, z, rad, 0.4f, 12);
        r.noTint();
    }

    /** White cassette rack holding wafers on edge; n of 8 slots filled. */
    static void cassette(RenderCtx r, float x, float y, float z, int n, int color) {
        r.sprite("paint_white").noTint().box(x, y, z, x + 10, y + 1, z + 9).box(x, y + 1, z, x + 0.8f, y + 8, z + 9).box(x + 9.2f, y + 1, z, x + 10, y + 8, z + 9);
        r.sprite("chrome").tint(color);
        for (int i = 0; i < Math.min(8, n); i++) r.cylinder(2, x + 5, y + 5, z + 1 + i, 4, 0.35f, 10);
        r.noTint();
    }
}
