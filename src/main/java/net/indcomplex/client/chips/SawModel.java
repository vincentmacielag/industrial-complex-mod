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

/**
 * Crystal Wafer Saw, 3 x 2 x 3: the ingot comes down on its feed table into a web of diamond wire running over two grooved
 * rollers, coolant sprays on the cut and the wafers fill a cassette.
 */
public final class SawModel extends FabModel {
    @Override String mesh() { return "wafersaw"; }

    /** The mesh (tools/mesh/wafersaw.py), moved the same way as the box drawing below. */
    @Override void poseMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        float spin = on ? t * 520 : 0;
        r.push().rotate(2, spin, 12, 21, 17);
        MeshDraw.part(r, m, far, "roller_a");
        r.pop().push().rotate(2, spin, 36, 21, 17);
        MeshDraw.part(r, m, far, "roller_b");
        r.pop().push().translate(0, -8.5f * p, 0);
        MeshDraw.part(r, m, far, "feed");
        r.pop();
        if (on) {
            for (int i = 0; i < 4; i++) {
                float k = (t * 2.2f + i * 0.25f) % 1;
                drop(r, m, far, 17.4f + 4 * k, 29 - 3 * k, 14.7f);
                drop(r, m, far, 30.6f - 4 * k, 29 - 3 * k, 19.7f);
            }
        }
        meshCassette(r, m, far, 31, 14, 22.6f, Math.round(p * 8), 0xFFC0C8E0);
        meshLamps(r, m, far, on);
        screen(r, 5, 33, 24.6f, p, on);
        MeshDraw.part(r, m, far, "glass");
    }

    private static void drop(RenderCtx r, Mesh m, boolean far, float x, float y, float z) {
        r.push().translate(x, y, z);
        MeshDraw.part(r, m, far, "drop", 0xFF9FD8F0, true);
        r.pop();
    }

    @Override void draw(RenderCtx r, boolean on, float p, float t) {
        floor(r, 48, 32);
        // cabinet: coolant tank below, column and feed housing behind the cut
        r.sprite("paint_white").noTint().box(3, 2.4f, 4, 45, 13, 29);
        r.sprite("vent_grille").noTint().box(6, 4, 29, 18, 11, 29.4f);
        r.sprite("paint_blue").noTint().box(3, 11.4f, 29, 45, 13, 29.5f);
        r.sprite("paint_white").noTint().box(3, 13, 4, 45, 44, 9);
        r.box(3, 13, 9, 5, 42, 24).box(43, 13, 9, 45, 42, 24).box(3, 42, 4, 45, 45, 24);
        r.sprite("paint_dark").noTint().box(8, 14, 9, 40, 34, 9.4f);
        // two grooved wire rollers
        float spin = on ? t * 520 : 0;
        for (float x : new float[]{12, 36}) {
            r.push().rotate(2, spin, x, 21, 17);
            r.sprite("steel_bare").noTint().cylinder(2, x, 21, 17, 5, 15, 14);
            r.sprite("chrome").noTint();
            disc(r, x, 21, 4.2f, 24.2f, 25);
            r.sprite("steel_bare").noTint();
            disc(r, x, 21, 1.8f, 25, 25.8f);
            r.sprite("paint_dark").noTint().box(x - 0.6f, 17.4f, 25.8f, x + 0.6f, 24.6f, 26.2f);
            r.pop();
        }
        // the wire web: one wire, wound many times
        r.sprite("chrome").tint(0xFFE8D8A0);
        for (float z = 10.4f; z <= 23.8f; z += 1.34f) r.box(12, 26, z, 36, 26.35f, z + 0.3f).box(12, 15.65f, z, 36, 16, z + 0.3f);
        // ingot on the feed table, lowered through the web while the job runs
        float y = 33.5f - 8.5f * p;
        r.sprite("chrome").tint(0xFF7A86A4).cylinder(2, 24, y, 17, 4.6f, 13, 16);
        r.sprite("chrome").tint(0xFFB8C4E4);
        disc(r, 24, y, 4.4f, 23.5f, 24);
        r.tint(0xFF8C9ABC);
        disc(r, 24, y, 2.2f, 24, 24.2f);
        r.sprite("paint_dark").noTint().box(20, y + 4.2f, 10.5f, 28, y + 6.2f, 23.5f);
        r.sprite("steel_bare").noTint().box(22, y + 6.2f, 9, 26, y + 8, 18);
        r.sprite("chrome").noTint().box(19, 26, 9.4f, 20, 41, 10.4f).box(28, 26, 9.4f, 29, 41, 10.4f);
        // coolant nozzles
        r.sprite("steel_bare").noTint().box(5, 29, 14, 17, 30.4f, 15.4f).box(31, 29, 19, 43, 30.4f, 20.4f);
        if (on) {
            r.sprite("chrome").tint(0xFF9FD8F0).glow(true);
            for (int i = 0; i < 4; i++) {
                float k = (t * 2.2f + i * 0.25f) % 1;
                r.box(17 + 4 * k, 29 - 3 * k, 14.3f, 17.8f + 4 * k, 29.8f - 3 * k, 15.1f);
                r.box(30.2f - 4 * k, 29 - 3 * k, 19.3f, 31 - 4 * k, 29.8f - 3 * k, 20.1f);
            }
            r.glow(false);
        }
        // finished wafers drop into the cassette at the front
        r.sprite("steel_bare").noTint().box(30, 13, 22, 42, 14, 32);
        cassette(r, 31, 14, 22.6f, Math.round(p * 8), 0xFFC0C8E0);
        screen(r, 5, 33, 24.6f, p, on);
        r.sprite("glass").noTint().box(5, 13, 27.8f, 29, 32, 28, FRONT);
        r.sprite("chrome").noTint().box(5, 31.4f, 27.6f, 29, 32.4f, 28.4f).box(16, 20, 28, 17, 26, 28.8f);
        // back: service door, vents, coolant lines
        r.sprite("paint_light").noTint().box(6, 4, 3.6f, 30, 40, 4);
        r.sprite("vent_grille").noTint().box(9, 7, 3.2f, 27, 17, 3.6f);
        r.sprite("chrome").noTint().box(27, 22, 3, 28.4f, 28, 3.6f);
        r.sprite("pipe_steel").noTint().box(34, 2.4f, 2.4f, 36.4f, 36, 4).box(39, 2.4f, 2.4f, 41.4f, 30, 4);
        stackLight(r, 40, 45, 6, on);
    }
}
