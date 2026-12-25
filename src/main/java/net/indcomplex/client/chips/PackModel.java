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

/** Chip Assembly and Test Line, 7 x 3 x 3: probe station, dicing saw, wire bonder, mold press, test handler, tray conveyor. */
public final class PackModel extends FabModel {
    @Override String mesh() { return "assembly"; }

    /** The mesh (tools/mesh/assembly.py), moved the same way as the box drawing below. */
    @Override void poseMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        for (int k = 0; k < 4; k++) {
            r.push().translate(8 + (k * 24 + t * 7) % 92, 0, 0);
            MeshDraw.part(r, m, far, "carrier");
            r.pop();
        }
        r.push().translate(0, on ? 1.6f * (0.5f + 0.5f * (float) Math.sin(t * 9)) : 0, 0);
        MeshDraw.part(r, m, far, "probe");
        r.pop().push().rotate(2, t * 900, 38, 19, 0);
        MeshDraw.part(r, m, far, "blade");
        r.pop().push().translate(0, on ? 2 * (0.5f + 0.5f * (float) Math.sin(t * 14)) : 0, 0);
        MeshDraw.part(r, m, far, "bond");
        r.pop().push().translate(0, on ? 5 * (0.5f + 0.5f * (float) Math.sin(t * 2.5f)) : 4, 0);
        MeshDraw.part(r, m, far, "press");
        r.pop();
        int done = Math.round(p * 8);
        for (int i = 0; i < done; i++) {
            r.push().translate((i % 4) * 4, (i / 4) * 1.2f, 0);
            MeshDraw.part(r, m, far, "tray");
            r.pop();
        }
        meshLamps(r, m, far, on);
        screen(r, 91, 23, 27, p, on);
        MeshDraw.part(r, m, far, "glass");
    }

    @Override void draw(RenderCtx r, boolean on, float p, float t) {
        floor(r, 112, 48);
        shellBack(r, 112, 48, 48);
        // bench and conveyor
        r.sprite("steel_bare").noTint().box(5, 12, 10, 107, 14, 30);
        for (float x = 7; x < 106; x += 24) r.box(x, 2.4f, 12, x + 2, 12, 14).box(x, 2.4f, 26, x + 2, 12, 28);
        r.sprite("rubber_black").noTint().box(6, 14, 30, 106, 15.4f, 38);
        r.sprite("chrome").noTint().box(6, 14, 29, 106, 16, 30).box(6, 14, 38, 106, 16, 39);
        for (int k = 0; k < 4; k++) {
            float x = 8 + (k * 24 + t * 7) % 92;
            r.sprite("paint_dark").noTint().box(x, 15.4f, 31, x + 7, 16, 37);
            r.sprite("chrome").noTint();
            for (float dx = 1; dx < 6; dx += 2.4f) r.box(x + dx, 16, 32, x + dx + 1.4f, 16.6f, 33.4f).box(x + dx, 16, 34.6f, x + dx + 1.4f, 16.6f, 36);
        }
        // probe station
        wafer(r, 15, 14.4f, 20, 6, 0xFF9C80C0);
        float tap = on ? 1.6f * (0.5f + 0.5f * (float) Math.sin(t * 9)) : 0;
        r.sprite("paint_white").noTint().box(7, 14, 10, 23, 26, 13).box(12, 22, 13, 18, 25, 21);
        r.sprite("chrome").noTint().box(14.6f, 16.4f + tap, 19.6f, 15.4f, 22, 20.4f);
        // dicing saw
        r.sprite("paint_blue").noTint().box(28, 14, 10, 32, 30, 24).box(28, 24, 14, 40, 28, 22);
        wafer(r, 38, 14.4f, 20, 5.4f, 0xFF808898);
        r.push().rotate(2, t * 900, 38, 19, 0);
        r.sprite("chrome").noTint().cylinder(2, 38, 19, 20, 4, 0.8f, 14);
        r.sprite("paint_dark").noTint().box(34.5f, 18.6f, 19.4f, 41.5f, 19.4f, 20.6f);
        r.pop();
        // wire bonder
        float nod = on ? 2 * (0.5f + 0.5f * (float) Math.sin(t * 14)) : 0;
        r.sprite("paint_light").noTint().box(47, 14, 10, 62, 20, 16).box(52, 20, 10, 57, 30, 15);
        r.sprite("paint_dark").noTint().box(53.6f, 24 + nod, 15, 55.4f, 26 + nod, 24);
        r.sprite("paint_yellow").noTint().box(54.2f, 17 + nod, 22.6f, 54.8f, 24 + nod, 23.4f);
        r.sprite("chrome").noTint().cylinder(2, 50, 27, 13, 3, 2, 10);
        // mold press
        float press = on ? 5 * (0.5f + 0.5f * (float) Math.sin(t * 2.5f)) : 4;
        r.sprite("paint_dark").noTint().box(68, 14, 12, 82, 17, 26).box(68, 32, 12, 82, 36, 26);
        r.sprite("chrome").noTint().box(69, 17, 13, 71, 32, 15).box(79, 17, 13, 81, 32, 15);
        r.sprite("steel_bare").noTint().box(71, 19 + press, 14, 79, 23 + press, 24).box(74, 23 + press, 18, 76, 32, 20);
        // test handler with screen
        r.sprite("paint_white").noTint().box(88, 14, 9, 106, 34, 26);
        r.sprite("paint_dark").noTint().box(90, 17, 26, 104, 22, 26.4f);
        screen(r, 91, 23, 27, p, on);
        int done = Math.round(p * 8);
        for (int i = 0; i < done; i++) r.sprite("paint_dark").noTint().box(90 + (i % 4) * 4, 34 + (i / 4) * 1.2f, 14, 93 + (i % 4) * 4, 35 + (i / 4) * 1.2f, 22);
        stackLight(r, 104, 43, 42, on);
        shellFront(r, 112, 48, 48);
    }
}
