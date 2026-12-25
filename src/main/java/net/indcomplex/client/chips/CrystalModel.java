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
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;

/** Crystal Growth Furnace, 3 x 3 x 6: water-jacketed chamber with an orange viewport, pull tower with the rising ingot, gas panel. */
public final class CrystalModel extends FabModel {
    @Override String mesh() { return "crystal"; }

    /** tools/mesh/fab2.py "crystal": the crystal is one mesh column stretched to its length. */
    @Override void poseMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        float len = Math.max(1.5f, 30 * p);
        r.push().translate(24, 46, 22);
        r.pose.scale(1, len / 10f, 1);
        MeshDraw.part(r, m, far, "ingot");
        r.pop();
        MeshDraw.moved(r, m, far, "crown", 24, 46 + len, 22);
        r.sprite("paint_dark").noTint().box(23.6f, 50 + len, 21.6f, 24.4f, 82, 22.4f);
        MeshDraw.spun(r, m, far, "head", 1, t * 200, 24, 0, 22);
        boolean bright = on && Math.sin(t * 4) > 0;
        MeshDraw.part(r, m, far, "melt", on ? (bright ? 0xFFFFB040 : 0xFFFF9020) : 0xFF3A2A20, on);
        screen(r, 34, 14, 45, p, on);
        meshLamps(r, m, far, on);
    }

    @Override void draw(RenderCtx r, boolean on, float p, float t) {
        floor(r, 48, 48);
        r.sprite("paint_dark").noTint().box(6, 2.4f, 6, 42, 7, 42);
        r.sprite("chrome").noTint().cylinder(1, 24, 22, 22, 15, 30, 18);
        r.sprite("steel_bare").noTint().cylinder(1, 24, 9, 22, 16, 3, 18).cylinder(1, 24, 37, 22, 16, 3, 18);
        r.sprite("chrome").noTint().cone(1, 24, 39, 22, 15, 7, 8, 18);
        // viewport with the melt glow
        r.sprite("paint_dark").noTint().cylinder(2, 24, 24, 37.4f, 6, 2, 12);
        float pulse = on ? 0.5f + 0.5f * (float) Math.sin(t * 4) : 0;
        r.sprite("paint_white").glow(on).tint(on ? (pulse > 0.5f ? 0xFFFFB040 : 0xFFFF9020) : 0xFF3A2A20).cylinder(2, 24, 24, 38.6f, 4.2f, 0.8f, 12);
        r.glow(false).noTint();
        // pull chamber: two rails round an open window where the ingot rises
        r.sprite("steel_bare").noTint().box(17, 43, 15, 19, 82, 29).box(29, 43, 15, 31, 82, 29).box(19, 43, 15, 29, 82, 17);
        float rise = 30 * p;
        r.sprite("chrome").tint(0xFF707888).cylinder(1, 24, 46 + rise / 2, 22, 4.2f, Math.max(1.5f, rise), 14);
        r.cone(1, 24, 46 + rise + 1.5f, 22, 4.2f, 0.8f, 3, 14);
        r.noTint().sprite("paint_dark").box(23.6f, 49 + rise, 21.6f, 24.4f, 82, 22.4f);
        r.sprite("glass").noTint().box(19, 43, 28.6f, 29, 82, 28.8f, FRONT);
        // cable head turning
        r.sprite("paint_blue").noTint().box(16, 82, 14, 32, 88, 30);
        r.push().rotate(1, t * 200, 24, 0, 22);
        r.sprite("paint_yellow").noTint().cylinder(1, 24, 89.5f, 22, 6, 3, 8).box(23, 91, 16, 25, 92, 28);
        r.pop();
        // water pipes and gas panel
        r.sprite("pipe_steel").noTint().box(8, 7, 20, 10, 40, 22).box(38, 7, 20, 40, 40, 22).box(10, 38, 20.4f, 17, 40, 21.6f).box(31, 38, 20.4f, 38, 40, 21.6f);
        r.sprite("paint_light").noTint().box(3, 2.4f, 34, 11, 34, 45);
        int[] c = {0xFFD04040, 0xFF4080D0, 0xFF40C060};
        for (int i = 0; i < 3; i++) r.sprite("paint_white").tint(c[i]).cylinder(2, 7, 14 + i * 7, 45.6f, 2, 1.2f, 8);
        screen(r, 34, 14, 45, p, on);
        r.sprite("paint_dark").noTint().box(39, 2.4f, 42, 41, 14, 44);
        stackLight(r, 29, 88, 26, on);
    }
}
