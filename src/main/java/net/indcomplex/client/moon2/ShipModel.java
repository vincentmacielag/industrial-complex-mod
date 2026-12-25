/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.moon2;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.space.render.big.BigModel;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.space.render.big.BigMesh;
import net.indcomplex.core.Lanes;

/** The landed ships, in pixels around the middle of their footprint (x east, y up from the ground). */
public final class ShipModel {
    private ShipModel() {}

    private static final int N = 20;
    private static final String WHITE = "paint_white", DARK = "paint_dark", STEEL = "steel_bare", CARBON = "carbon", SOLAR = "solar_blue",
            GOLD = "copper_coil", CHROME = "chrome";

    private static void tube(RenderCtx r, String sprite, int tint, float y0, float y1, float radius) {
        r.sprite(sprite).tint(tint).cylinder(1, 0, (y0 + y1) / 2, 0, radius, y1 - y0, N);
    }
    private static void cone(RenderCtx r, String sprite, int tint, float y0, float y1, float r0, float r1) {
        r.sprite(sprite).tint(tint).cone(1, 0, (y0 + y1) / 2, 0, r0, r1, y1 - y0, N);
    }
    private static void box(RenderCtx r, String sprite, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(sprite).tint(tint).box(x0, y0, z0, x1, y1, z1);
    }

    /** four legs on the diagonals, from the hull at height top out to pads at radius foot */
    private static void legs(RenderCtx r, float hull, float top, float foot) {
        for (int i = 0; i < 4; i++) {
            float dy = top - 4, dz = foot - hull, len = (float) Math.hypot(dy, dz);
            r.push().rotate(1, 45 + i * 90, 0, 0, 0);
            r.push().translate(0, top, hull).rotate(0, -(float) Math.toDegrees(Math.atan2(dz, dy)), 0, 0, 0);
            box(r, STEEL, 0xFFFFFFFF, -2.5f, -len, -2.5f, 2.5f, 0, 2.5f);
            r.pop();
            box(r, DARK, 0xFFFFFFFF, -1.5f, top * 0.45f, hull - 4, 1.5f, top * 0.45f + 3, foot - dz * 0.45f);
            r.sprite(STEEL).tint(0xFFB8BEC6).cone(1, 0, 2.5f, foot, 9, 6, 5, 12);
            r.pop();
        }
    }

    private static void bells(RenderCtx r, float out, float exit) {
        for (int i = 0; i < 3; i++) {
            r.push().rotate(1, i * 120 + 30, 0, 0, 0);
            r.sprite(CARBON).tint(0xFF8A7E76).cone(1, 0, 17, out, exit, exit * 0.45f, 22, 14);
            r.pop();
        }
    }

    /** The Argosy standing on its own legs, hatch and ladder to the west. */
    public static void argosy(RenderCtx r) {
        float up = 26;
        r.push().translate(0, up, 0);
        BigModel.draw(r, "argosy_ship", new BigModel.Art(0, 0, 0, 0.25f, 1, -1));
        r.pop();
        r.noTint().glow(false);
        legs(r, BigModel.R - 1, 118, 78);
        // hatch above the skirt, porch and ladder down to the control block three blocks west
        float x = -BigModel.R;
        box(r, DARK, 0xFF3A424E, x - 2.5f, up + 52, -10, x + 1, up + 90, 10);
        box(r, STEEL, 0xFFFFFFFF, x - 3.5f, up + 90, -12, x + 1, up + 93, 12);
        r.glow(true);
        box(r, WHITE, 0xFFBFE6FF, x - 3, up + 76, -4, x - 2.4f, up + 84, 4);
        r.glow(false);
        box(r, STEEL, 0xFF9AA0A8, x - 17, up + 49, -12, x, up + 52, 12);
        for (float z : new float[] {-9, 7}) box(r, CHROME, 0xFFFFFFFF, x - 16, 16, z, x - 14, up + 66, z + 2);
        for (int y = 20; y < up + 50; y += 7) box(r, CHROME, 0xFFFFFFFF, x - 16, y, -7, x - 14, y + 1.5f, 7);
    }

    private static Mesh mesh() { return Lanes.on("mesh") && !MeshDebug.old ? Meshes.get("moonships") : null; }

    public static void lander(RenderCtx r) {
        r.noTint().glow(false);
        long start = System.nanoTime();
        Mesh m = mesh();
        if (m == null) landerBoxes(r);
        else {
            boolean far = BigMesh.far(r, 60);
            MeshDraw.part(r, m, far, "lander_engines");
            MeshDraw.part(r, m, far, "lander");
            MeshDraw.part(r, m, far, "lander_windows");
        }
        MeshDebug.drawn(start);
        r.noTint();
    }

    private static void landerBoxes(RenderCtx r) {
        bells(r, 16, 11);
        cone(r, DARK, 0xFF50545C, 27.4f, 28, 0.1f, 30);   // closes the bottom: from the ground you looked up inside the hull
        cone(r, STEEL, 0xFF9AA0A8, 28, 46, 30, 37);
        tube(r, WHITE, 0xFFF4F6F8, 46, 172, 37);
        for (float y : new float[] {46, 78, 116, 148, 172}) tube(r, STEEL, 0xFFB8BEC6, y, y + 2, 37.6f);
        tube(r, DARK, 0xFF2A3A5A, 122, 134, 37.3f);
        tube(r, WHITE, 0xFFE0761E, 108, 114, 37.4f);
        cone(r, WHITE, 0xFFF4F6F8, 174, 190, 37, 30);
        cone(r, WHITE, 0xFFF4F6F8, 190, 204, 30, 18);
        cone(r, CARBON, 0xFF50545C, 204, 214, 18, 6);
        r.sprite(CHROME).noTint().cylinder(1, 0, 220, 0, 1.2f, 12, 8);
        // crew windows all round, lit
        for (int i = 0; i < 8; i++) {
            r.push().rotate(1, i * 45 + 22.5f, 0, 0, 0);
            box(r, STEEL, 0xFF8A929C, -8, 151, 35, 8, 167, 38);
            r.glow(true);
            box(r, WHITE, 0xFFBFE6FF, -6, 153, 38, 6, 165, 38.6f);
            r.glow(false);
            r.pop();
        }
        // west side: hatch, porch and the ladder down to the control block
        box(r, DARK, 0xFF3A424E, -38.8f, 48, -11, -36, 84, 11);
        box(r, STEEL, 0xFFFFFFFF, -39.4f, 84, -13, -36, 87, 13);
        box(r, STEEL, 0xFF9AA0A8, -52, 45, -13, -36, 48, 13);
        for (float z : new float[] {-9, 7}) box(r, CHROME, 0xFFFFFFFF, -51, 16, z, -49, 62, z + 2);
        for (int y = 20; y < 46; y += 7) box(r, CHROME, 0xFFFFFFFF, -51, y, -7, -49, y + 1.5f, 7);
        // solar wings north and south
        for (int side = -1; side <= 1; side += 2) {
            box(r, STEEL, 0xFFFFFFFF, -1.5f, 96, side * 36, 1.5f, 99, side * 44);
            box(r, SOLAR, 0xFFFFFFFF, -18, 66, side * 43.5f - 0.7f, 18, 130, side * 43.5f + 0.7f);
        }
        legs(r, 33, 76, 54);
    }

    public static void cargo(RenderCtx r, boolean burning, float time) {
        r.noTint().glow(false);
        long start = System.nanoTime();
        Mesh m = mesh();
        if (m == null) cargoBoxes(r);
        else {
            boolean far = BigMesh.far(r, 60);
            MeshDraw.part(r, m, far, "cargo_engines");
            MeshDraw.part(r, m, far, "cargo");
        }
        MeshDebug.drawn(start);
        if (burning) flames(r, time);
        r.noTint();
    }

    private static void cargoBoxes(RenderCtx r) {
        bells(r, 17, 10);
        cone(r, STEEL, 0xFF9AA0A8, 28, 40, 28, 36);
        tube(r, GOLD, 0xFFFFD878, 40, 56, 36);
        tube(r, WHITE, 0xFFD8DCE0, 56, 108, 37);
        for (float y : new float[] {56, 82, 108}) tube(r, STEEL, 0xFFB8BEC6, y, y + 2.5f, 37.7f);
        tube(r, WHITE, 0xFFE0761E, 94, 102, 37.4f);
        cone(r, WHITE, 0xFFD8DCE0, 110, 124, 37, 22);
        tube(r, DARK, 0xFFFFFFFF, 124, 130, 22);
        for (int i = 0; i < 4; i++) {        // hold doors
            r.push().rotate(1, i * 90, 0, 0, 0);
            box(r, DARK, 0xFF4A525E, -14, 60, 36, 14, 92, 38.2f);
            box(r, STEEL, 0xFFFFFFFF, -0.8f, 60, 38, 0.8f, 92, 39);
            r.pop();
        }
        r.sprite(CHROME).noTint().cylinder(1, 10, 140, 0, 1, 20, 8);
        r.sprite(WHITE).tint(0xFFF4F6F8).cone(1, 10, 152, 0, 3, 11, 5, 12);
        legs(r, 32, 60, 50);
    }

    private static void flames(RenderCtx r, float time) {
            r.glow(true);
            float flick = (float) Math.sin(time * 2.1f) * 4;
            for (int i = 0; i < 3; i++) {
                r.push().rotate(1, i * 120 + 30, 0, 0, 0);
                r.sprite(WHITE).tint(0xFFFFB040).cone(1, 0, -16 - flick / 2, 17, 1, 8, 44 + flick, 10);
                r.sprite(WHITE).tint(0xFFFFF2C0).cone(1, 0, -4, 17, 1, 5, 20, 10);
                r.pop();
            }
            r.glow(false);
    }

    /** modules end to end along z, each with a pair of wings; seen from the cabin */
    public static void station(RenderCtx r, int n, float time) {
        r.noTint().glow(false);
        long start = System.nanoTime();
        Mesh m = mesh();
        boolean far = m != null && BigMesh.far(r, 60);
        for (int i = 0; i < n; i++) {
            float z = (i - (n - 1) / 2f) * 74;
            if (m != null) {
                r.push().translate(0, 0, z);
                MeshDraw.part(r, m, far, "module");
                MeshDraw.part(r, m, far, "module_window");
                r.pop();
                continue;
            }
            r.sprite(WHITE).tint(0xFFF0F2F4).cylinder(2, 0, 20, z, 22, 60, N);
            r.sprite(STEEL).tint(0xFFB8BEC6).cylinder(2, 0, 20, z - 33, 13, 8, N);
            r.sprite(GOLD).tint(0xFFFFD878).cylinder(2, 0, 20, z + 18, 22.6f, 8, N);
            r.glow(true);
            box(r, WHITE, 0xFFBFE6FF, -23, 18, z - 12, -21.5f, 28, z - 2);
            r.glow(false);
            for (int side = -1; side <= 1; side += 2) {
                box(r, STEEL, 0xFFFFFFFF, -1.5f, 20 + side * 20, z - 1.5f, 1.5f, 20 + side * 34, z + 1.5f);
                box(r, SOLAR, 0xFFFFFFFF, -1, Math.min(20 + side * 32, 20 + side * 90), z - 18, 1, Math.max(20 + side * 32, 20 + side * 90), z + 18);
            }
        }
        MeshDebug.drawn(start);
        r.noTint();
    }

    static void flag(RenderCtx r, int rgb) {
        r.noTint().glow(false);
        r.sprite(CHROME).cylinder(1, 0, 32, 0, 0.8f, 48, 8);
        box(r, WHITE, rgb, 0.8f, 38, -0.3f, 24, 54, 0.3f);
        box(r, WHITE, 0xFFFFFFFF, 0.8f, 44, -0.45f, 24, 48, 0.45f);
        box(r, CHROME, 0xFFFFFFFF, -0.5f, 54, -0.5f, 24, 55, 0.5f);      // the rod that holds it out: there is no wind
        r.noTint();
    }
}
