/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.bigrides.client;

import net.indcomplex.bigrides.SubEntity;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.VehicleMeshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.vehicles.VehicleBase;

/** The submarine in pixels (y up, z forward): yellow round hull, open dome frame with the crew visible, four ducted thrusters, one jointed arm. */
final class SubModel {
    private SubModel() {}
    private static final int YELLOW = 0xFFE9B21E, ORANGE = 0xFFD8641E;

    static void render(SubEntity s, RenderCtx r, float pt) {
        boolean lamp = s.flag(VehicleBase.F_AB);
        Mesh m = VehicleMeshes.rides();
        if (m != null) {
            boolean far = VehicleMeshes.far(r);
            MeshDraw.part(r, m, far, "sub_body");
            MeshDraw.part(r, m, far, "sub_lamp", lamp ? 0xFFFFF4C0 : 0xFFB8B8B8, lamp);
            MeshDraw.part(r, m, far, "sub_beacon", 0xFFFF5030, true);
            MeshDraw.part(r, m, far, "sub_glass");
            r.noTint();
            return;
        }
        // skids
        r.sprite("steel_bare").noTint();
        for (int x = -1; x <= 1; x += 2) {
            r.box(x * 15f - 2f, 0f, -22f, x * 15f + 2f, 3f, 24f);
            r.box(x * 15f - 1f, 3f, -16f, x * 15f + 1f, 10f, -13f); r.box(x * 15f - 1f, 3f, 14f, x * 15f + 1f, 10f, 17f);
        }
        // hull: a round body behind, a shallow tub in front with the two seats
        r.sprite("paint_white").tint(YELLOW);
        r.cylinder(2, 0f, 18f, -12f, 13f, 30f, 14);
        r.cylinder(2, 0f, 18f, -30f, 9f, 6f, 14);
        r.box(-14f, 8f, 3f, 14f, 14f, 24f);
        r.box(-15f, 14f, 3f, -12f, 20f, 24f); r.box(12f, 14f, 3f, 15f, 20f, 24f);
        r.box(-12f, 14f, 22f, 12f, 20f, 25f);
        r.tint(ORANGE); r.cylinder(2, 0f, 18f, -12f, 13.4f, 4f, 14);
        // seats and panel
        r.noTint().sprite("rubber_black");
        for (int x = -1; x <= 1; x += 2) { r.box(x * 5.6f - 4f, 12f, 4f, x * 5.6f + 4f, 14.5f, 13f); r.box(x * 5.6f - 4f, 14.5f, 3f, x * 5.6f + 4f, 24f, 5f); }
        r.sprite("paint_dark"); r.box(-11f, 14f, 18f, 11f, 20f, 22f);
        // dome frame and glass cap
        r.sprite("steel_bare");
        for (int x = -1; x <= 1; x += 2) {
            r.box(x * 13f - 1f, 20f, 23f, x * 13f + 1f, 36f, 25f);
            r.box(x * 13f - 1f, 36f, 3f, x * 13f + 1f, 38f, 25f);
        }
        r.box(-13f, 36f, 23f, 13f, 38f, 25f); r.box(-1f, 36f, 3f, 1f, 38f, 25f);
        r.sprite("glass"); r.box(-12f, 38f, 4f, 12f, 40f, 22f);
        r.sprite("paint_white").tint(YELLOW); r.box(-14f, 8f, 1f, 14f, 38f, 3.2f);
        // hatch and beacon
        r.noTint().sprite("steel_bare"); r.cylinder(1, 0f, 32f, -12f, 7f, 3f, 12);
        r.sprite("paint_dark"); r.cylinder(1, 0f, 35f, -12f, 2f, 3f, 8);
        r.glow(true).sprite("paint_white").tint(0xFFFF5030); r.box(-1.2f, 36.5f, -13.2f, 1.2f, 39f, -10.8f); r.glow(false).noTint();
        // thrusters
        for (int x = -1; x <= 1; x += 2) for (float z : new float[]{-22f, -2f}) {
            r.sprite("paint_dark"); r.cylinder(2, x * 18f, z < -10f ? 24f : 12f, z, 5f, 8f, 12);
            r.sprite("chrome"); r.cylinder(2, x * 18f, z < -10f ? 24f : 12f, z, 1.5f, 10f, 8);
            r.sprite("steel_bare"); r.box(x * 12f - 2f, (z < -10f ? 23f : 11f), z - 1.5f, x * 12f + 2f, (z < -10f ? 25f : 13f), z + 1.5f);
        }
        // arm: shoulder, upper arm, forearm, two fingers
        r.sprite("cast_iron"); r.cylinder(0, 8f, 8f, 24f, 2.5f, 5f, 8);
        r.sprite("steel_bare"); r.box(6.8f, 6.8f, 24f, 9.2f, 9.2f, 36f);
        r.sprite("cast_iron"); r.cylinder(0, 8f, 8f, 36f, 2f, 4f, 8);
        r.sprite("steel_bare"); r.box(7f, 3f, 35f, 9f, 8f, 37f); r.box(7f, 2f, 36f, 9f, 4f, 42f);
        r.sprite("paint_dark"); r.box(5.5f, 1.5f, 42f, 7f, 4.5f, 46f); r.box(9f, 1.5f, 42f, 10.5f, 4.5f, 46f);
        // lamps
        r.glow(lamp).sprite("paint_white").tint(lamp ? 0xFFFFF4C0 : 0xFFB8B8B8);
        r.box(-13f, 9f, 24f, -8f, 13f, 26f); r.box(-4f, 9f, 24f, 1f, 13f, 26f);
        r.glow(false).noTint();
    }
}
