/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.render;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDebug;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.space.render.big.BigMesh;
import net.indcomplex.core.Lanes;

/**
 * Cricket, Heron and the crew capsule drawn from meshes (tools/mesh/heron.py): same sizes, engine places, leg and fin
 * hinges as VehicleModel's box drawing, which stays as the fallback. Names, numbers and soot streaks come from there.
 */
final class VehicleMesh {
    private VehicleMesh() {}

    private static final float CR = 12, HR = 17;

    static boolean draw(RenderCtx r, String model, VehicleModel.Art a) {
        if (!Lanes.on("mesh") || MeshDebug.old) return false;
        Mesh m = Meshes.get(model.equals("cricket") ? "cricket" : "heron");
        if (m == null) return false;
        boolean far = BigMesh.far(r, 80);
        switch (model) {
            case "cricket" -> cricket(r, m, far, a);
            case "heron_booster" -> booster(r, m, far, a);
            case "heron_upper" -> upper(r, m, far, a.lit(), a.sat());
            case "fairing_left" -> fairing(r, m, far, 1);
            case "fairing_right" -> fairing(r, m, far, -1);
            case "heron_stack", "heron_stack_capsule", "heron_upper_capsule" -> {
                boolean alone = model.equals("heron_upper_capsule");
                if (!alone) {
                    booster(r, m, far, a);
                    r.push().translate(0, VehicleModel.STACK_UPPER * 16, 0);
                }
                upper(r, m, far, alone ? a.lit() : 0, false);
                r.push().translate(0, VehicleModel.FAIRING_ON_UPPER * 16, 0);
                if (model.equals("heron_stack")) {
                    fairing(r, m, far, -1);
                    fairing(r, m, far, 1);
                } else MeshDraw.part(r, m, far, "capsule");
                r.pop();
                if (!alone) r.pop();
            }
            default -> { }
        }
        r.noTint().glow(false);
        return true;
    }

    /** A painted band of the hull, darker the more it has been through (sooted most at the bottom). */
    private static void skin(RenderCtx r, Mesh m, boolean far, String part, float soot, float mid, float from, float to) {
        float k = soot <= 0 ? 0 : soot * clamp(1.05f - 0.75f * (mid - from) / Math.max(1, to - from));
        MeshDraw.part(r, m, far, part, 0xFF000000 | VehicleModel.mix(0xFFFFFF, 0x4C4640, k), false);
    }

    private static void bell(RenderCtx r, Mesh m, boolean far, String part, float x, float z, boolean lit) {
        r.push().translate(x, 0, z);
        MeshDraw.part(r, m, far, part);
        MeshDraw.part(r, m, far, part + "_in", lit ? 0xFFFFD9A0 : 0xFF4A302A, lit);
        r.pop();
    }

    private static void cricket(RenderCtx r, Mesh m, boolean far, VehicleModel.Art a) {
        bell(r, m, far, "bell", 0, 0, (a.lit() & 1) != 0);
        MeshDraw.part(r, m, far, "engine");
        MeshDraw.part(r, m, far, "body");
        skin(r, m, far, "skin0", a.soot(), 51, 34.5f, 150);
        skin(r, m, far, "skin1", a.soot(), 84, 34.5f, 150);
        skin(r, m, far, "skin2", a.soot(), 109, 34.5f, 150);
        if (a.soot() < 0.05f) MeshDraw.part(r, m, far, "frost");
        VehicleModel.streaks(r, CR, 34.5f, 118, a.soot());
        VehicleModel.word(r, "CRICKET", CR + 0.35f, 96, 1.0f, 0xFF20252E, 90);
        for (int i = 0; i < 4; i++) leg(r, m, far, 45 + i * 90, CR, 42, 38, -16, a.legs(), 66);
    }

    private static void booster(RenderCtx r, Mesh m, boolean far, VehicleModel.Art a) {
        float[][] e = VehicleModel.engines("heron_booster");
        for (int i = 0; i < e.length; i++) bell(r, m, far, "hb_bell", e[i][0], e[i][1], (a.lit() >> i & 1) != 0);
        MeshDraw.part(r, m, far, "hb_base");
        skin(r, m, far, "hb_aft", a.soot(), 24, 0, 368);
        skin(r, m, far, "hb_skin0", a.soot(), 64, 0, 368);
        skin(r, m, far, "hb_skin1", a.soot(), 132, 0, 368);
        skin(r, m, far, "hb_skin2", a.soot(), 220, 0, 368);
        skin(r, m, far, "hb_skin3", a.soot(), 320, 0, 368);
        MeshDraw.part(r, m, far, "hb_body");
        if (a.soot() < 0.05f) MeshDraw.part(r, m, far, "hb_frost");
        VehicleModel.streaks(r, HR, 33, 368, a.soot());
        VehicleModel.word(r, "HERON", HR + 0.5f, 312, 1.8f, 0xFF1F3A6E, 58);
        VehicleModel.word(r, "HERON", HR + 0.5f, 312, 1.8f, 0xFF1F3A6E, 238);
        if (a.flights() > 0) VehicleModel.number(r, a.flights(), HR + 0.5f, 350, 2.0f, 0xFF20252E);
        for (int i = 0; i < 4; i++) {                                 // grid fins: up against the interstage until deployed
            r.push().rotate(1, i * 90 + 45, 0, 0, 0).translate(0, 408, HR + 1.2f).rotate(0, 90 * clamp(a.fins()), 0, 0, 0);
            MeshDraw.part(r, m, far, "hb_fin");
            r.pop();
        }
        for (int i = 0; i < 4; i++) leg(r, m, far, i * 90, HR, 40, 80, -16, a.legs(), 118);
    }

    /** As VehicleModel.leg: hinged at radius hr, height hy; folded it lies up the body, out its pad is at fr, fy. */
    private static void leg(RenderCtx r, Mesh m, boolean far, float az, float hr, float hy, float fr, float fy, float out, float braceY) {
        float len = (float) Math.hypot(fr - hr, hy - fy);
        double down = Math.atan2(fr - hr, hy - fy), folded = Math.toRadians(179);
        double th = folded + (down - folded) * clamp(out);
        float er = hr + 0.9f + (float) Math.sin(th) * len, ey = hy - (float) Math.cos(th) * len;
        float mr = (hr + er) / 2 + 0.45f, my = (hy + ey) / 2;
        r.push().rotate(1, az, 0, 0, 0);
        r.push().translate(0, hy, hr + 0.9f).rotate(0, (float) -Math.toDegrees(th), 0, 0, 0);
        MeshDraw.part(r, m, far, "leg");
        r.pop();
        strut(r, m, far, braceY, hr, my, mr);
        strut(r, m, far, hy + 4, hr, my, mr);
        if (out > 0.05f) {
            r.push().translate(0, ey + 0.8f, er);
            MeshDraw.part(r, m, far, "leg_pad");
            r.pop();
        }
        r.pop();
    }

    /** A hydraulic strut in the leg's plane, from (y0, z0) to (y1, z1). */
    private static void strut(RenderCtx r, Mesh m, boolean far, float y0, float z0, float y1, float z1) {
        float dy = y1 - y0, dz = z1 - z0, len = (float) Math.hypot(dy, dz);
        if (len < 0.01f) return;
        r.push().translate(0, y0, z0).rotate(0, (float) -Math.toDegrees(Math.atan2(dy, dz)), 0, 0, 0);
        r.pose.scale(1, 1, len / 32);
        MeshDraw.part(r, m, far, "strut");
        r.pop();
    }

    private static void upper(RenderCtx r, Mesh m, boolean far, long lit, boolean sat) {
        r.push().translate(0, VehicleModel.engineY("heron_upper") * 16, 0);
        bell(r, m, far, "hu_bell", 0, 0, (lit & 1) != 0);
        MeshDraw.part(r, m, far, "hu_body");
        if (sat) MeshDraw.part(r, m, far, "sat");
        r.pop();
    }

    private static void fairing(RenderCtx r, Mesh m, boolean far, int side) {
        r.push().rotate(1, side > 0 ? 0 : 180, 0, 0, 0);
        MeshDraw.part(r, m, far, "fairing");
        r.pop();
    }

    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
}
