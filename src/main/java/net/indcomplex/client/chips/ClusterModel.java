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

/** Thin-Film Process Cluster, 6 x 5 x 4: hexagonal transfer hub with a robot arm, four process chambers, gas cabinet. */
public final class ClusterModel extends FabModel {
    @Override String mesh() { return "cluster"; }

    /** Hub-to-chamber headings for chambers 0..3 (the arm points at the one that is lit). */
    private static final float[] AIM = {230, 130, 308, 52};
    private static final int[] PLASMA = {0xFFB050FF, 0xFF40A0FF, 0xFFFF8030, 0xFF60FFB0};

    /** tools/mesh/fab2.py "cluster". */
    @Override void poseMesh(RenderCtx r, Mesh m, boolean far, boolean on, float p, float t) {
        MeshDraw.part(r, m, far, "body");
        int at = on ? (int) (p * 8) % 4 : 0;
        float reach = on ? 6 * (float) Math.sin((p * 8 % 1) * Math.PI) : 0;
        r.push().rotate(1, on ? AIM[at] : AIM[3], 48, 0, 40);
        MeshDraw.part(r, m, far, "arm");
        r.translate(0, 0, reach);
        MeshDraw.part(r, m, far, "blade");
        r.pop();
        boolean bright = (t * 8) % 1 < 0.7f;
        for (int i = 0; i < 4; i++) {
            boolean lit = on && at == i;
            MeshDraw.part(r, m, far, "port" + i, lit ? (bright ? PLASMA[i] : 0xFF806090) : 0xFF303844, lit);
        }
        meshCassette(r, m, far, 43, 18, 62, 8 - Math.round(p * 8), 0xFF9C80C0);
        screen(r, 58, 20, 74, p, on);
        meshLamps(r, m, far, on);
        MeshDraw.part(r, m, far, "glass");
    }

    @Override void draw(RenderCtx r, boolean on, float p, float t) {
        floor(r, 96, 80);
        shellBack(r, 96, 80, 64);
        // hub
        r.sprite("paint_dark").noTint().cylinder(1, 48, 9, 40, 12, 14, 6);
        r.sprite("steel_bare").noTint().cylinder(1, 48, 18, 40, 16, 4, 6).cylinder(1, 48, 26.5f, 40, 16, 1, 6);
        // robot arm turns between the chambers
        float[] ang = {40, 140, 220, 320};
        int at = on ? (int) (p * 8) % 4 : 0;
        r.push().rotate(1, on ? ang[at] : 0, 48, 0, 40);
        float reach = on ? 6 * (float) Math.sin((p * 8 % 1) * Math.PI) : 0;
        r.sprite("chrome").noTint().cylinder(1, 48, 22, 40, 3, 4, 10).box(47, 23, 40, 49, 24.4f, 52 + reach);
        wafer(r, 48, 25, 52 + reach, 4, 0xFF9C80C0);
        r.pop();
        r.sprite("glass").noTint().cylinder(1, 48, 24, 40, 15.6f, 5, 6);
        chamber(r, 22, 18, 0xFFB050FF, on && at == 0, t);   // etch plasma
        chamber(r, 74, 18, 0xFF40A0FF, on && at == 1, t);   // implant
        chamber(r, 22, 60, 0xFFFF8030, on && at == 2, t);   // CVD
        chamber(r, 74, 60, 0xFF60FFB0, on && at == 3, t);   // PVD
        // gas cabinet and lines
        r.sprite("paint_yellow").noTint().box(40, 2.4f, 4, 56, 44, 14);
        r.sprite("paint_dark").noTint().box(41, 6, 14, 47.6f, 40, 14.4f).box(48.4f, 6, 14, 55, 40, 14.4f);
        r.sprite("pipe_steel").noTint().box(22, 46, 8, 74, 48, 10).box(47, 44, 8, 49, 46, 10);
        for (float x : new float[]{22, 72}) r.box(x, 34, 8, x + 2, 46, 10).box(x, 34, 10, x + 2, 36, 18);
        cassette(r, 43, 18, 62, 8 - Math.round(p * 8), 0xFF9C80C0);
        r.sprite("steel_bare").noTint().box(41, 2.4f, 61, 55, 18, 72);
        screen(r, 58, 20, 74, p, on);
        r.sprite("paint_dark").noTint().box(63, 2.4f, 72, 65, 20, 73.6f);
        stackLight(r, 88, 59, 74, on);
        shellFront(r, 96, 80, 64);
    }

    private static void chamber(RenderCtx r, float x, float z, int glow, boolean lit, float t) {
        r.sprite("steel_bare").noTint().box(x - 10, 2.4f, z - 10, x + 10, 14, z + 10);
        r.sprite("chrome").noTint().cylinder(1, x, 22, z, 11, 16, 14).cylinder(1, x, 31, z, 12, 2, 14);
        r.sprite("paint_dark").noTint().cylinder(1, x, 34, z, 4, 4, 10);
        boolean bright = lit && (t * 8) % 1 < 0.7f;
        r.sprite("paint_white").glow(lit).tint(lit ? (bright ? glow : 0xFF806090) : 0xFF303844).cylinder(2, x, 22, z + 11, 4, 0.8f, 12);
        r.glow(false).noTint();
    }
}
