/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.moonbase;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.space.render.big.BigMesh;
import net.indcomplex.core.Lanes;
import net.indcomplex.moonbase.Rover;
import net.minecraft.util.Mth;

/** The rover in pixels (x left, y up, z forward): six mesh wheels, a flat deck, two seats, camera mast, dish and a rear locker. */
public final class RoverModel {
    private RoverModel() {}
    private static final String PAINT = "paint_white", DARK = "paint_dark", CHROME = "chrome", STEEL = "steel_bare", RUBBER = "rubber_black",
            SEAT = "indcomplex:block/vehicle/seat", GOLD = "indcomplex:block/vehicle/gold", PANEL = "indcomplex:block/vehicle/panel_light";

    private static void box(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(spr).tint(tint).box(x0, y0, z0, x1, y1, z1);
    }
    private static void cyl(RenderCtx r, String spr, int tint, int axis, float x, float y, float z, float rad, float len) {
        r.sprite(spr).tint(tint).cylinder(axis, x, y, z, rad, len, 12);
    }

    static void render(Rover k, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, k.prevWheelAngle, k.wheelAngle);
        float steer = Mth.lerp(pt, k.prevSteerVis, k.steerVis);
        long start = System.nanoTime();
        Mesh m = Lanes.on("mesh") && !MeshDebug.old ? Meshes.get("rover") : null;
        if (m == null) boxes(r, spin, steer);
        else mesh(r, m, spin, steer);
        if (k.rig()) rig(r, spin);
        MeshDebug.drawn(start);
    }

    /** 040 moonsci: the science rig on the rear locker: a camera mast, a dish and a sensor boom */
    private static void rig(RenderCtx r, float spin) {
        box(r, DARK, 0xFF3A4048, -7f, 17.6f, -19f, 7f, 18.4f, -11f);
        box(r, STEEL, 0xFFD8DCE2, -5.6f, 18.4f, -17.6f, -4.4f, 33f, -16.4f);
        box(r, PAINT, 0xFFE4E7EA, -7.4f, 33f, -18.6f, -2.6f, 36f, -15.2f);
        box(r, PANEL, 0xFF9AD4F0, -6.8f, 33.6f, -15.2f, -5.4f, 35f, -14.9f);
        box(r, PANEL, 0xFF9AD4F0, -4.6f, 33.6f, -15.2f, -3.2f, 35f, -14.9f);
        box(r, GOLD, 0xFFFFFFFF, 0f, 18.4f, -18f, 5.6f, 22f, -13f);
        box(r, STEEL, 0xFF8A9098, 2.4f, 22f, -16f, 3.2f, 25f, -15.2f);
        cyl(r, PAINT, 0xFFE4E7EA, 1, 2.8f, 25.4f, -15.6f, 3.4f, 0.8f);
        box(r, STEEL, 0xFFD8DCE2, 7f, 14f, -16f, 12.6f, 15f, -15f);
        box(r, PAINT, 0xFFDE782A, 11.4f, 10.6f, -17f, 13.6f, 14f, -14f);
    }

    /** A parked rover without the entity, for test pictures. */
    public static void still(RenderCtx r) {
        Mesh m = Lanes.on("mesh") && !MeshDebug.old ? Meshes.get("rover") : null;
        long start = System.nanoTime();
        if (m == null) boxes(r, 0, 0);
        else mesh(r, m, 0, 0);
        MeshDebug.drawn(start);
    }

    /** tools/mesh/moon.py: same wheel places and size; the wheel is one part drawn six times. */
    private static void mesh(RenderCtx r, Mesh m, float spin, float steer) {
        boolean far = BigMesh.far(r, 32);
        for (float x : new float[]{-12f, 12f}) for (float z : new float[]{15f, 0f, -15f}) {
            r.push().translate(x, 5f, z);
            r.rotate(1, z > 0 ? steer : z < 0 ? -steer : 0, 0, 0, 0);
            r.rotate(0, spin, 0, 0, 0);
            if (x < 0) r.rotate(1, 180, 0, 0, 0);
            MeshDraw.part(r, m, far, "wheel");
            r.pop();
        }
        MeshDraw.part(r, m, far, "body");
        MeshDraw.part(r, m, far, "lamps");
    }

    private static void boxes(RenderCtx r, float spin, float steer) {
        for (float x : new float[]{-12f, 12f}) for (float z : new float[]{15f, 0f, -15f}) {
            r.push().translate(x, 5f, z);
            r.rotate(1, z > 0 ? steer : z < 0 ? -steer : 0, 0, 0, 0);
            r.rotate(0, spin, 0, 0, 0);
            cyl(r, RUBBER, 0xFF6A6E74, 0, 0, 0, 0, 5f, 4f);
            cyl(r, CHROME, 0xFFC8CCD2, 0, x > 0 ? 2.2f : -2.2f, 0, 0, 2.4f, 0.6f);
            for (int i = 0; i < 8; i++) {   // grousers, so the turning shows
                r.push().rotate(0, i * 45f, 0, 0, 0);
                box(r, STEEL, 0xFF8A9098, -2.1f, 4.7f, -0.6f, 2.1f, 5.5f, 0.6f);
                r.pop();
            }
            r.pop();
            box(r, STEEL, 0xFF50565E, Math.min(x * 0.55f, x * 0.85f), 4.5f, z - 1f, Math.max(x * 0.55f, x * 0.85f), 6.5f, z + 1f);
        }
        box(r, PAINT, 0xFFE4E7EA, -8f, 6f, -20f, 8f, 9f, 20f);                  // deck
        box(r, DARK, 0xFF3A4048, -6f, 4.5f, -17f, 6f, 6f, 17f);
        box(r, GOLD, 0xFFFFFFFF, -8.2f, 6.4f, -8f, 8.2f, 8.4f, 2f);             // foil around the battery bay
        for (float x : new float[]{1.5f, -7f}) {                                // two seats
            box(r, SEAT, 0xFFFFFFFF, x, 9f, -2f, x + 5.5f, 11f, 4f);
            box(r, SEAT, 0xFFFFFFFF, x, 11f, -3.5f, x + 5.5f, 20f, -2f);
        }
        box(r, DARK, 0xFF2A3038, -3f, 9f, 9f, 3f, 14f, 11f);                    // console and hand controller
        box(r, PANEL, 0xFF9AD4F0, -2.4f, 11.5f, 8.8f, 2.4f, 13.5f, 9f);
        box(r, PAINT, 0xFFDE782A, -8f, 9f, 16f, 8f, 11f, 20f);                  // nose with lamps
        r.sprite(PAINT).tint(0xFFFFF2C0).glow(true).box(-6.5f, 9.4f, 20f, -3.5f, 10.6f, 20.4f).box(3.5f, 9.4f, 20f, 6.5f, 10.6f, 20.4f);
        r.glow(false);
        box(r, PAINT, 0xFFC9CED4, -8f, 9f, -20f, 8f, 17f, -10f);                // rear locker
        box(r, DARK, 0xFF4A525C, -7f, 17f, -19f, 7f, 17.6f, -11f);
        box(r, PAINT, 0xFFDE782A, -8.2f, 13f, -20.2f, 8.2f, 14f, -9.8f);
        cyl(r, STEEL, 0xFFB0B6BE, 1, 6.5f, 17f, 14f, 0.7f, 17f);                // camera mast
        box(r, PAINT, 0xFFE4E7EA, 4f, 25f, 12.5f, 9f, 29f, 15.5f);
        box(r, DARK, 0xFF182028, 5f, 26f, 15.5f, 8f, 28f, 16f);
        cyl(r, STEEL, 0xFF8A9098, 1, -6f, 20f, -15f, 0.6f, 8f);                 // high gain dish
        r.push().translate(-6f, 25f, -15f);
        r.rotate(0, -35f, 0, 0, 0);
        cyl(r, CHROME, 0xFFE8EAEE, 1, 0, 0, 0, 6f, 0.8f);
        cyl(r, STEEL, 0xFF606870, 1, 0, 2f, 0, 0.5f, 3.5f);
        r.pop();
    }
}
