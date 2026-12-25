/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.machine;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.material.Metal;

public final class PlateMillModel implements MachineModel {
    private static final float Z = 26, PASS = 16;

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float p = on ? Math.max(0, Math.min(1, be.animProgress(pt))) : 0;
        if (MeshDebug.demo) { on = true; p = 0.33f; }
        long start = System.nanoTime();
        Mesh m = Lanes.on("mesh") && !MeshDebug.old ? Meshes.get("platemill") : null;
        // five passes a cycle, starting and ending on the left table
        float cx = on ? 40 - 22 * (float) Math.cos(p * Math.PI * 5) : 18;
        float h = 2.6f - 1.4f * p, len = 1 + 0.5f * p, lift = h - 0.4f;
        float roll = on ? cx * 19 : 0;   // degrees: the rolls turn with the slab (radius 3)
        Metal metal = be.animMetal();
        boolean hot = on && metal != null && metal != Metal.ALUMINUM;   // aluminum rolls warm, the others glow
        int colour = hot ? 0xFFFF8438 : metal == Metal.ALUMINUM ? 0xFFD8DCE4 : 0xFF8A8F98;
        if (m == null) {
            r.sprite("concrete").noTint().box(1, 0, 1, 79, 2.4f, 47);
            r.sprite("paint_dark").box(2, 2.4f, 14, 29, PASS, 38).box(51, 2.4f, 14, 78, PASS, 38).box(54, 2.4f, 2, 70, 18, 11);
            r.sprite("paint_blue").box(31, 2.4f, 10, 49, 37, 14).box(31, 2.4f, 38, 49, 37, 42).box(31, 32, 14, 49, 37, 38);
            r.sprite("chrome").cylinder(2, 40, 12.8f, 26, 3, 25, 16).cylinder(2, 40, 19.2f + lift, 26, 3, 25, 16);
            r.sprite("paint_white").glow(hot).tint(colour).box(cx - 9 * len, PASS, 17, cx + 9 * len, PASS + h, 35);
            r.glow(false).noTint();
        } else {
            boolean far = MeshDraw.far(be.getBlockPos());
            MeshDraw.part(r, m, far, "body");
            roll(r, m, far, "roll_bottom", -roll, 12.8f, 0);
            roll(r, m, far, "backup_bottom", roll, 6, 0);
            roll(r, m, far, "roll_top", roll, 19.2f, lift);
            roll(r, m, far, "backup_top", -roll, 26.2f, lift);
            r.push().translate(cx, PASS, Z);
            r.pose.scale(len, h, 1);
            MeshDraw.part(r, m, far, "work", colour, hot);
            r.pop();
            int stacked = Math.round(p * 4);
            for (int i = 0; i < stacked; i++) {
                r.push().translate(0, i * 1.1f, 0);
                MeshDraw.part(r, m, far, "sheet", metal == Metal.ALUMINUM ? 0xFFD8DCE4 : 0xFFA0A6B0, false);
                r.pop();
            }
            MeshDraw.part(r, m, far, "lamp_green", on ? 0xFF55FF55 : 0xFF335533, on);
            MeshDraw.part(r, m, far, "lamp_yellow", on ? 0xFF665010 : 0xFFFFC020, !on);
        }
        MachineModels.screen(r, be, 58.6f, 17.4f, 69.4f, 25.6f, 42);
        if (m != null) MeshDebug.drawn(start);
    }

    private static void roll(RenderCtx r, Mesh m, boolean far, String name, float deg, float y, float lift) {
        r.push().translate(0, lift, 0).rotate(2, deg, 40, y, 0);
        MeshDraw.part(r, m, far, name);
        r.pop();
    }

    @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) { return new float[]{40, PASS + 1, 36}; }
    @Override public int effect() { return 1; }
}
