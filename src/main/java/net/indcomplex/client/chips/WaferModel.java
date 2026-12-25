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

/** Wafer Polishing Line (still slices, slower than the Crystal Wafer Saw), 5 x 2 x 3: multi-wire saw over the ingot, two-platen polisher, cassette racks. */
public final class WaferModel extends FabModel {
    @Override String mesh() { return "waferline"; }

    /** The mesh (tools/mesh/waferline.py), moved the same way as the box drawing below. */
    @Override void poseMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        float spin = t * 600;
        r.push().rotate(2, spin, 10, 21, 16);
        MeshDraw.part(r, m, far, "roller_a");
        r.pop().push().rotate(2, spin, 22, 21, 16);
        MeshDraw.part(r, m, far, "roller_b");
        r.pop().push().translate(0, -7 * p, 0);
        MeshDraw.part(r, m, far, "feed");
        r.pop();
        for (int i = 0; i < 2; i++) {
            r.push().rotate(1, spin * 0.5f, i == 0 ? 39.5f : 52.5f, 0, 17);
            MeshDraw.part(r, m, far, "platen_" + i);
            r.pop();
        }
        meshCassette(r, m, far, 64, 14, 6, 8, 0xFF808898);
        meshCassette(r, m, far, 64, 14, 18, Math.round(p * 8), 0xFFC0C8E0);
        meshLamps(r, m, far, on);
        screen(r, 40, 6, 29.4f, p, on);
    }

    @Override void draw(RenderCtx r, boolean on, float p, float t) {
        floor(r, 80, 32);
        // wire saw
        r.sprite("paint_white").noTint().box(4, 2.4f, 5, 28, 16, 27);
        r.box(4, 16, 5, 7, 40, 27).box(25, 16, 5, 28, 40, 27).box(4, 37, 5, 28, 42, 27);
        float spin = t * 600;
        for (float x : new float[]{10, 22}) {
            r.push().rotate(2, spin, x, 21, 16);
            r.sprite("steel_bare").noTint().cylinder(2, x, 21, 16, 3, 18, 10);
            r.sprite("paint_dark").noTint().box(x - 0.5f, 18, 24.8f, x + 0.5f, 24, 25.4f);
            r.pop();
        }
        r.sprite("chrome").noTint();
        for (float z = 8; z <= 24; z += 2.6f) r.box(10, 23.8f, z, 22, 24.1f, z + 0.2f);
        float down = 7 * p;
        r.sprite("chrome").tint(0xFF707888).cylinder(2, 16, 31 - down, 16, 3.6f, 15, 12);
        r.noTint().sprite("paint_blue").box(13, 34.4f - down, 9, 19, 37, 23);
        // polisher
        r.sprite("paint_light").noTint().box(32, 2.4f, 4, 60, 15, 28);
        for (float x : new float[]{39.5f, 52.5f}) {
            r.push().rotate(1, spin * 0.5f, x, 0, 17);
            r.sprite("steel_bare").noTint().cylinder(1, x, 16, 17, 6.4f, 2, 14);
            r.sprite("paint_dark").noTint().box(x - 6, 17, 16.6f, x + 6, 17.2f, 17.4f);
            r.pop();
            wafer(r, x + 2, 17.6f, 17, 2.6f, 0xFF9098A8);
            r.sprite("chrome").noTint().box(x + 1, 18, 16, x + 3, 27, 18);
        }
        r.sprite("paint_white").noTint().box(34, 27, 8, 58, 30, 19).box(34, 15, 5, 37, 30, 8).box(55, 15, 5, 58, 30, 8);
        // cassettes fill as the job runs
        cassette(r, 64, 14, 6, 8, 0xFF808898);
        cassette(r, 64, 14, 18, Math.round(p * 8), 0xFFC0C8E0);
        r.sprite("steel_bare").noTint().box(62, 12, 4, 76, 14, 29).box(63, 2.4f, 5, 65, 12, 7).box(73, 2.4f, 26, 75, 12, 28);
        screen(r, 40, 6, 29.4f, p, on);
        stackLight(r, 5, 42, 6, on);
    }
}
