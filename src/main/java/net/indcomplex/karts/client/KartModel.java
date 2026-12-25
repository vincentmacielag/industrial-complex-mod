/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.karts.client;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.VehicleMeshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.karts.KartEntity;
import net.minecraft.util.Mth;

/**
 * The kart in pixels (x left, y up, z forward): tube frame, side pods, nose, bucket seat, a steering wheel that turns,
 * and either a petrol engine with a running chain or two battery packs and an electric motor.
 */
final class KartModel {
    private KartModel() {}

    private static final String PAINT = "paint_white", DARK = "paint_dark", CHROME = "chrome", STEEL = "steel_bare", CARBON = "carbon",
            RUBBER = "rubber_black", IRON = "cast_iron", GRILLE = "vent_grille", TIRE = "indcomplex:block/vehicle/tire",
            SEAT = "indcomplex:block/vehicle/seat";

    private static void box(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(spr).tint(tint).box(x0, y0, z0, x1, y1, z1);
    }
    private static void both(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        box(r, spr, tint, x0, y0, z0, x1, y1, z1);
        box(r, spr, tint, -x1, y0, z0, -x0, y1, z1);
    }
    private static void cyl(RenderCtx r, String spr, int tint, int axis, float x, float y, float z, float rad, float len, int sides) {
        r.sprite(spr).tint(tint).cylinder(axis, x, y, z, rad, len, sides);
    }

    static void render(KartEntity k, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, k.prevWheelAngle, k.wheelAngle);
        float steer = Mth.lerp(pt, k.prevSteerVis, k.steerVis);
        boolean ev = k.electric();
        int paint = ev ? 0xFF2F7DD0 : 0xFFC4352B, trim = 0xFFE8E9EC, tube = 0xFF30343A;

        Mesh m = VehicleMeshes.rides();
        if (m != null) {
            boolean far = VehicleMeshes.far(r);
            MeshDraw.part(r, m, far, "kart_body");
            MeshDraw.part(r, m, far, "kart_paint", paint, false);
            MeshDraw.part(r, m, far, "kart_trim");
            r.push().rotate(0, -37, 0, 2f, 9.5f);
            MeshDraw.spun(r, m, far, "kart_steer", 1, steer * 2.6f, 0, 11.2f, 9.5f);
            r.pop();
            for (int s = -1; s <= 1; s += 2) {
                VehicleMeshes.turning(r, m, far, "kart_front", 9.2f * s, 3.0f, 9.5f, spin, steer, s);
                VehicleMeshes.turning(r, m, far, "kart_rear", 10.2f * s, 3.5f, -10.5f, spin, 0, s);
            }
            if (ev) MeshDraw.part(r, m, far, "kart_ev");
            else {
                MeshDraw.moved(r, m, far, "kart_engine", 0, shake(k, pt), 0);
                MeshDraw.part(r, m, far, "kart_tank");
            }
            if (!far) chain(r, spin, ev ? -4.6f : -4.4f);
            r.noTint();
            return;
        }
        // frame: two main tubes, four cross tubes, front bumper and rear bumper
        for (float x : new float[]{-5.5f, 5.5f}) cyl(r, STEEL, tube, 2, x, 2.2f, 1.5f, 0.6f, 23, 8);
        for (float z : new float[]{12.5f, 9f, 1f, -7.5f}) cyl(r, STEEL, tube, 0, 0, 2.2f, z, 0.55f, 12, 8);
        cyl(r, STEEL, tube, 0, 0, 2.6f, 15.4f, 0.6f, 16, 8);
        both(r, STEEL, tube, 4.9f, 2.0f, 12.5f, 6.1f, 3.0f, 15.4f);
        cyl(r, STEEL, tube, 0, 0, 3.6f, -15.2f, 0.7f, 19, 8);
        both(r, STEEL, tube, 4.9f, 1.8f, -15.2f, 6.1f, 3.8f, -10f);
        box(r, CARBON, 0xFF9098A0, -5f, 1.4f, -6f, 5f, 1.8f, 12f);                     // floor pan

        // nose cone, number plate and side pods
        box(r, PAINT, paint, -6f, 2.0f, 12.6f, 6f, 3.6f, 14.8f);
        box(r, PAINT, paint, -4.5f, 3.6f, 12.2f, 4.5f, 4.6f, 14f);
        box(r, PAINT, trim, -1f, 3.7f, 12.2f, 1f, 4.7f, 14.1f);
        r.push().rotate(0, -28, 0, 6.5f, 10.8f);
        box(r, PAINT, paint, -3f, 5.4f, 10.4f, 3f, 9.6f, 11.2f);                        // front plate in front of the wheel
        box(r, PAINT, trim, -1.8f, 6.2f, 11.2f, 1.8f, 8.8f, 11.35f);
        r.pop();
        both(r, PAINT, paint, 6.4f, 1.8f, -5.5f, 9.8f, 5.0f, 5.5f);
        both(r, PAINT, paint, 6.8f, 5.0f, -4.5f, 9.4f, 5.8f, 3.5f);
        both(r, PAINT, trim, 9.8f, 3.0f, -5.0f, 9.95f, 3.9f, 5.0f);
        both(r, GRILLE, 0xFFFFFFFF, 7.0f, 2.4f, 5.5f, 9.2f, 4.4f, 5.7f);

        // bucket seat
        box(r, SEAT, 0xFFFFFFFF, -4.2f, 2.8f, -7f, 4.2f, 4.0f, 0.5f);
        r.push().rotate(0, -14, 0, 3.5f, -7f);
        box(r, SEAT, 0xFFFFFFFF, -4.2f, 3.5f, -8.2f, 4.2f, 12.5f, -6.8f);
        box(r, CARBON, 0xFFB0B4BA, -4.4f, 3.0f, -8.7f, 4.4f, 12.8f, -8.2f);
        r.pop();
        both(r, CARBON, 0xFFB0B4BA, 4.2f, 2.8f, -7.5f, 5.0f, 6.2f, -1.5f);

        // pedals
        both(r, CHROME, 0xFFD0D4DA, 2.2f, 2.0f, 10.4f, 3.6f, 4.6f, 11f);

        // steering column leaning back toward the driver, with the wheel on top
        r.push().rotate(0, -37, 0, 2f, 9.5f);
        cyl(r, STEEL, 0xFF50565E, 1, 0, 6.6f, 9.5f, 0.45f, 9.2f, 8);
        r.push().rotate(1, steer * 2.6f, 0, 11.2f, 9.5f);
        for (int i = 0; i < 12; i++) {
            r.push().rotate(1, i * 30f, 0, 11.2f, 9.5f);
            box(r, RUBBER, 0xFFFFFFFF, -0.85f, 10.8f, 12.2f, 0.85f, 11.6f, 13.0f);
            r.pop();
        }
        box(r, STEEL, 0xFF707880, -2.9f, 10.9f, 9.1f, 2.9f, 11.4f, 9.9f);
        box(r, STEEL, 0xFF707880, -0.4f, 10.9f, 6.6f, 0.4f, 11.4f, 9.5f);
        cyl(r, PAINT, paint, 1, 0, 11.4f, 9.5f, 1.1f, 0.5f, 10);
        r.pop();
        r.pop();

        // axles and wheels (the front pair steers)
        cyl(r, STEEL, 0xFF8A929C, 0, 0, 3.5f, -10.5f, 0.55f, 20, 8);
        cyl(r, STEEL, 0xFF8A929C, 0, 0, 3.0f, 9f, 0.45f, 15, 8);
        wheel(r, 9.2f, 3.0f, 9.5f, 3.0f, 2.8f, spin, steer, 1);
        wheel(r, -9.2f, 3.0f, 9.5f, 3.0f, 2.8f, spin, steer, -1);
        wheel(r, 10.2f, 3.5f, -10.5f, 3.5f, 3.8f, spin, 0, 1);
        wheel(r, -10.2f, 3.5f, -10.5f, 3.5f, 3.8f, spin, 0, -1);

        if (ev) battery(r, spin);
        else engine(r, k, spin, pt);
        r.noTint();
    }

    private static void wheel(RenderCtx r, float x, float y, float z, float rad, float w, float spin, float steer, int out) {
        r.push().translate(x, y, z);
        r.rotate(1, steer, 0, 0, 0);
        r.rotate(0, spin, 0, 0, 0);
        cyl(r, TIRE, 0xFFFFFFFF, 0, 0, 0, 0, rad, w, 14);
        float o = out * (w / 2 + 0.1f);
        cyl(r, CHROME, 0xFFD8DCE2, 0, o * 0.6f, 0, 0, rad * 0.55f, w * 0.9f, 10);
        for (int i = 0; i < 3; i++) {
            r.push().rotate(0, i * 120f, 0, 0, 0);
            box(r, STEEL, 0xFF404650, o - 0.3f, 0.2f, -0.35f, o + 0.3f, rad * 0.55f, 0.35f);
            r.pop();
        }
        r.pop();
    }

    private static float shake(KartEntity k, float pt) {
        return k.flag(net.indcomplex.vehicles.VehicleBase.F_ENGINE) ? Mth.sin((k.tickCount + pt) * 4.1f) * 0.12f : 0;
    }

    /** petrol engine beside the seat, chain down to a sprocket on the rear axle */
    private static void engine(RenderCtx r, KartEntity k, float spin, float pt) {
        float shake = shake(k, pt);
        r.push().translate(0, shake, 0);
        box(r, IRON, 0xFF9AA0A8, -9.2f, 2.6f, -6.8f, -4.8f, 5.6f, -3.2f);            // crankcase
        box(r, IRON, 0xFF70767E, -8.6f, 5.6f, -6.4f, -5.4f, 8.6f, -3.6f);            // cylinder
        for (int i = 0; i < 4; i++) box(r, STEEL, 0xFFC0C6CE, -9.0f, 6.0f + i * 0.7f, -6.8f, -5.0f, 6.3f + i * 0.7f, -3.2f);
        box(r, DARK, 0xFFFFFFFF, -8.4f, 8.8f, -6.2f, -5.6f, 9.6f, -3.8f);             // head cover
        cyl(r, PAINT, 0xFFD03028, 2, -7f, 7.4f, -2.2f, 1.3f, 2.2f, 10);               // air filter
        cyl(r, CHROME, 0xFFB8BEC6, 2, -7.2f, 7.2f, -10.5f, 0.6f, 8, 8);               // exhaust pipe
        cyl(r, CHROME, 0xFF9098A0, 2, -7.2f, 7.2f, -15f, 1.2f, 3.4f, 10);             // silencer
        r.pop();
        box(r, PAINT, 0xFFE8E9EC, -2f, 1.8f, 3.5f, 2f, 3.3f, 7.5f);                   // fuel tank between the legs
        cyl(r, DARK, 0xFFFFFFFF, 1, 0, 3.6f, 6.4f, 0.6f, 0.6f, 8);
        chain(r, spin, -4.4f);
    }

    /** two battery packs and a motor where the petrol engine would be */
    private static void battery(RenderCtx r, float spin) {
        both(r, DARK, 0xFFFFFFFF, 5.2f, 2.6f, -7f, 8.6f, 7.0f, -2f);
        both(r, PAINT, 0xFF38C060, 5.6f, 7.0f, -6.4f, 8.2f, 7.35f, -5.4f);
        both(r, STEEL, 0xFFB0B6BE, 5.4f, 4.4f, -7.15f, 8.4f, 4.9f, -7f);
        cyl(r, CHROME, 0xFFA8B0BA, 0, -2.2f, 4.4f, -8.4f, 1.7f, 4f, 12);             // motor
        cyl(r, PAINT, 0xFFE08020, 0, -1.0f, 4.4f, -8.4f, 1.85f, 0.6f, 12);
        box(r, PAINT, 0xFFE08020, -5.4f, 4.6f, -8.2f, -4.2f, 5.0f, -7f);             // power cable
        chain(r, spin, -4.6f);
    }

    private static void chain(RenderCtx r, float spin, float x) {
        r.push().translate(x, 4.4f, -7.6f).rotate(0, spin * 2f, 0, 0, 0);
        cyl(r, STEEL, 0xFF888E96, 0, 0, 0, 0, 1.0f, 0.7f, 8);
        r.pop();
        r.push().translate(x, 3.5f, -10.5f).rotate(0, spin, 0, 0, 0);
        cyl(r, STEEL, 0xFFC0A050, 0, 0, 0, 0, 2.2f, 0.6f, 12);
        box(r, STEEL, 0xFF303438, -0.4f, -1.6f, -0.3f, 0.4f, 1.6f, 0.3f);
        r.pop();
        // links run along the top and the bottom strand
        float run = Mth.positiveModulo(spin / 40f, 1f);
        for (int i = 0; i < 6; i++) {
            float t = (i + run) / 6f, u = (i + 1 - run) / 6f;
            link(r, x, Mth.lerp(t, 5.7f, 5.4f), Mth.lerp(t, -10.5f, -7.6f));
            link(r, x, Mth.lerp(u, 1.3f, 3.4f), Mth.lerp(u, -10.5f, -7.6f));
        }
    }
    private static void link(RenderCtx r, float x, float y, float z) {
        box(r, STEEL, 0xFF4A4E54, x - 0.25f, y - 0.2f, z - 0.2f, x + 0.25f, y + 0.2f, z + 0.2f);
    }
}
