/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.traffic;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.VehicleMeshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.traffic.Kinds;
import net.indcomplex.traffic.TrafficVehicle;
import net.minecraft.util.Mth;

import static net.indcomplex.client.traffic.M.*;

/** Pixel models of the traffic vehicles (real size: 16 px = 1 m). Wheels spin and steer, brake/head lamps follow the entity flags. */
final class TrafficModels {
    private TrafficModels() {}

    static void render(TrafficVehicle v, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, v.spinO, v.spin), steer = Mth.lerp(pt, v.steerO, v.steer);
        boolean night = v.flag(TrafficVehicle.F_LIGHTS), brake = v.flag(TrafficVehicle.F_BRAKE);
        int col = v.color(), seed = v.getId() * 31 + 7;
        switch (v.kind) {
            case Kinds.SEDAN -> car(r, true, col, seed, spin, steer, night, brake);
            case Kinds.HATCH -> car(r, false, col, seed, spin, steer, night, brake);
            case Kinds.PICKUP -> pickup(r, col, seed, spin, steer, night, brake);
            case Kinds.BOX -> boxTruck(r, col, seed, spin, steer, night, brake);
            case Kinds.SEMI -> semi(r, col, seed, spin, steer, Mth.lerp(pt, v.artO, v.art), night, brake);
            case Kinds.BUS -> bus(r, col, seed, spin, steer, night, brake);
            case Kinds.MIL_TRUCK -> milTruck(r, col, seed, spin, steer, night, brake);
            default -> escort(r, v.nation(), col, seed, spin, steer, night, brake);
        }
    }

    /** two axles, single wheels */
    static void wheels(RenderCtx r, float x, float rad, float front, float rear, float w, float spin, float steer) {
        for (int s = -1; s <= 1; s += 2) {
            wheel(r, x * s, rad, front, rad, w, spin, steer, s, false);
            wheel(r, x * s, rad, rear, rad, w, spin, 0, s, false);
        }
    }

    // =========================================================================== sedan / hatchback
    static void car(RenderCtx r, boolean sedan, int col, int seed, float spin, float steer, boolean night, boolean brake) {
        float hl = sedan ? 37.5f : 32f, hw = 14.8f, belt = 14.5f;
        float hoodY = sedan ? 16f : 15.6f, cabF = sedan ? 9f : 8f, roofF = sedan ? 5f : 4.5f, roofB = sedan ? -11f : -22f, cabB = sedan ? -14.5f : -29f, roofY = sedan ? 23f : 24f;
        float wf = sedan ? 24f : 20.5f, wr = sedan ? -23f : -19f, rad = sedan ? 5.4f : 5.3f;
        int dk = shade(col, 0.72f);
        Mesh m = VehicleMeshes.cars();
        if (m != null) {
            String n = sedan ? "sedan" : "hatch";
            VehicleMeshes.body(r, m, n, col, night, brake);
            wheels(r, 12.3f, rad, wf, wr, 5, spin, steer);
            if (night) { beam(r, 10.8f, 11.8f, hl + 1f, 52, 8); beam(r, -10.8f, 11.8f, hl + 1f, 52, 8); }
            person(r, seed, 6.3f, 10.8f, -3.4f, true);
            if ((seed & 3) != 0) person(r, seed >> 4, -6.3f, 10.8f, -3.4f, false);
            VehicleMeshes.glass(r, m, n);
            return;
        }
        box(r, PAINT, 0xFF16181C, -12, 4.2f, -hl + 1.5f, 12, 8, hl - 1.5f);
        box(r, PAINT, col, -12.2f, 7, -hl, 12.2f, belt, hl);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            box(r, PAINT, col, 12.2f * f, 7, wf + 6.8f, hw * f, belt + 0.1f, hl);
            box(r, PAINT, col, 12.2f * f, 7, wr + 6.8f, hw * f, belt + 0.1f, wf - 6.8f);
            box(r, PAINT, col, 12.2f * f, 7, -hl, hw * f, belt + 0.1f, wr - 6.8f);
            box(r, PAINT, col, 12.2f * f, 11.6f, wf - 6.8f, hw * f, belt + 0.1f, wf + 6.8f);
            box(r, PAINT, col, 12.2f * f, 11.6f, wr - 6.8f, hw * f, belt + 0.1f, wr + 6.8f);
            box(r, PAINT, dk, 14.6f * f, 6.4f, wr + 6.8f, 15.1f * f, 8f, wf - 6.8f);
            box(r, DARK, 0xFF202226, 14.7f * f, 7.5f, -1.4f, 14.95f * f, belt, -1.1f);
            box(r, DARK, 0xFF202226, 14.7f * f, 7.5f, cabF - 8.6f, 14.95f * f, belt, cabF - 8.3f);
            box(r, CHROME, 0xFFC8CCD2, 14.8f * f, 12.6f, 1.2f, 15.1f * f, 13.2f, 3.8f);
            box(r, DARK, 0xFF202226, 15f * f, 15f, cabF - 2.5f, 17.2f * f, 16.6f, cabF - 0.5f);
            box(r, DARK, 0xFF202226, 11.9f * f, belt - 0.1f, cabF - 2f, 15.4f * f, 15.5f, cabF - 1f);      // mirror stalk
            wheel(r, 12.3f * f, rad, wf, rad, 5, spin, steer, s, false);
            wheel(r, 12.3f * f, rad, wr, rad, 5, spin, 0, s, false);
        }
        box(r, PAINT, col, -14.2f, belt, cabF - 1, 14.2f, hoodY, hl - 0.4f);
        box(r, PAINT, col, -13.9f, 8.5f, hl - 1.5f, 13.9f, belt + 0.8f, hl + 0.2f);
        box(r, PAINT, dk, -14.8f, 6.2f, hl - 0.6f, 14.8f, 9.4f, hl + 1.2f);
        box(r, GRILLE, 0xFFFFFFFF, -7, 9.8f, hl + 0.2f, 7, 13.3f, hl + 0.6f);
        box(r, CHROME, 0xFFC8CCD2, -8f, 13.3f, hl + 0.1f, 8f, 13.8f, hl + 0.55f);
        for (int s = -1; s <= 1; s += 2) head(r, night, s * 7.8f, 11.6f, hl + 0.2f, s * 13.8f, 14.2f);
        box(r, PAINT, 0xFFE8E8E0, -3.5f, 7.6f, hl + 1.2f, 3.5f, 9.4f, hl + 1.5f);
        if (night) { beam(r, 10.8f, 12.8f, hl + 1f, 52, 8); beam(r, -10.8f, 12.8f, hl + 1f, 52, 8); }
        float tz = -hl;
        if (sedan) {
            box(r, PAINT, col, -14.2f, belt, tz, 14.2f, 16.9f, cabB);
            box(r, PAINT, col, -15f, 16.9f, tz + 2f, 15f, 17.6f, tz + 7f);
        } else {
            box(r, PAINT, col, -14.2f, belt, tz, 14.2f, 16.2f, cabB - 1);
        }
        box(r, PAINT, dk, -14.8f, 6.2f, tz - 1.2f, 14.8f, 9.4f, tz + 0.6f);
        for (int s = -1; s <= 1; s += 2) tail(r, brake, night, s * 8.5f, 11.4f, tz, s * 14.2f, 14.4f);
        box(r, PAINT, 0xFFE8E8E0, -3.5f, 7.6f, tz - 1.5f, 3.5f, 9.4f, tz - 1.2f);
        cyl(r, STEEL, 0xFF8A9098, 2, -8.5f, 5.4f, tz - 1.2f, 0.9f, 3, 8);
        // greenhouse
        box(r, PAINT, INTERIOR, -11.6f, belt, cabB + 0.5f, 11.6f, roofY - 0.8f, cabF - 0.5f);
        box(r, PAINT, col, -11.8f, roofY - 0.9f, roofB - 0.4f, 11.8f, roofY + 0.4f, roofF + 0.4f);
        float gh = roofY - belt - 1.2f;
        slope(r, GLASS_TINT, -11.7f, 11.7f, belt + 1.2f, cabF, gh + 0.6f, -(float) Math.toDegrees(Math.atan2(cabF - roofF, gh)), GLASS);
        slope(r, GLASS_TINT, -11.7f, 11.7f, belt + 1.2f, cabB, gh + 0.6f, (float) Math.toDegrees(Math.atan2(roofB - cabB, gh)), GLASS);
        for (int s = -1; s <= 1; s += 2) {
            float f = s, x0 = 11.9f * f;
            glass(r, x0, belt + 0.8f, roofB + 0.5f, x0 + 0.2f * f, roofY - 0.8f, -2.2f);
            glass(r, x0, belt + 0.8f, -0.4f, x0 + 0.2f * f, roofY - 0.8f, roofF - 0.6f);
            box(r, PAINT, col, x0 - 0.1f * f, belt + 0.5f, -2.2f, x0 + 0.4f * f, roofY - 0.5f, -0.4f);
            box(r, PAINT, dk, x0 - 0.1f * f, roofY - 1.2f, roofB - 0.4f, x0 + 0.5f * f, roofY, roofF + 0.4f);
        }
        float seatY = sedan ? 12.8f : 14f;        // sedan: lower, so no heads through the roof
        person(r, seed, 6.3f, seatY, -3.2f, true);
        wheelRod(r, 6.3f, 20.4f, 2.6f);
        if ((seed & 3) != 0) person(r, seed >> 4, -6.3f, seatY, -3.2f, false);
        if (!sedan && (seed & 5) == 5) person(r, seed >> 6, 0, 14f, -14f, false);
    }

    // =========================================================================== pickup
    static void pickup(RenderCtx r, int col, int seed, float spin, float steer, boolean night, boolean brake) {
        float hl = 43f, hw = 16.2f, belt = 20f;
        int dk = shade(col, 0.72f);
        Mesh m = VehicleMeshes.cars();
        if (m != null) {
            VehicleMeshes.body(r, m, "pickup", col, night, brake);
            wheels(r, 13.4f, 6.6f, 28, -26, 5.6f, spin, steer);
            if (night) { beam(r, 13f, 17f, hl + 1f, 58, 9); beam(r, -13f, 17f, hl + 1f, 58, 9); }
            person(r, seed, 6.3f, 15.4f, -4f, true);
            if ((seed & 1) == 0) person(r, seed >> 3, -6.3f, 15.4f, -4f, false);
            if ((seed & 6) == 6) { box(r, PAINT, 0xFF7A5A3A, -9, 11.4f, -39, 1, 17, -30); box(r, PAINT, 0xFF8A8F96, 4, 11.4f, -36, 8, 14, -28); }
            VehicleMeshes.glass(r, m, "pickup");
            return;
        }
        box(r, PAINT, 0xFF16181C, -12.5f, 6.5f, -hl + 2, 12.5f, 10, hl - 2);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            wheel(r, 13.4f * f, 6.6f, 28, 6.6f, 5.6f, spin, steer, s, false);
            wheel(r, 13.4f * f, 6.6f, -26, 6.6f, 5.6f, spin, 0, s, false);
            box(r, PAINT, col, 12.2f * f, 9, 35f, hw * f, belt + 0.1f, hl);
            box(r, PAINT, col, 12.2f * f, 9, -14f, hw * f, belt + 0.1f, 21.5f);
            box(r, PAINT, col, 12.2f * f, 15.4f, 21.5f, hw * f, belt + 0.1f, 35f);
            box(r, PAINT, dk, 12.2f * f, 9, -hl, hw * f, belt + 2.4f, -33f);
            box(r, PAINT, dk, 12.2f * f, 9, -19f, hw * f, belt + 2.4f, -14f);
            box(r, PAINT, dk, 12.2f * f, 15.4f, -33f, hw * f, belt + 2.4f, -19f);
            box(r, CHROME, 0xFFC8CCD2, 12f * f, belt + 2.4f, -hl, hw * f, belt + 3f, -14f);
            box(r, DARK, 0xFF202226, 16.3f * f, 9, 3f, 16.5f * f, belt, 3.3f);
            box(r, CHROME, 0xFFC8CCD2, 16.3f * f, 15f, 4.5f, 16.6f * f, 15.8f, 7.5f);
            box(r, DARK, 0xFF202226, 16.8f * f, 21f, 16.5f, 19.5f * f, 24f, 18.6f);
            box(r, DARK, 0xFF202226, 14.4f * f, 21.8f, 17f, 17f * f, 22.6f, 18f);      // mirror stalk
            box(r, PAINT, dk, 16.3f * f, 6.5f, -26f, 16.8f * f, 9.2f, 28f);
        }
        box(r, PAINT, col, -12.2f, 9, -hl, 12.2f, belt, hl);
        box(r, PAINT, dk, -12.5f, 10.5f, -hl + 1, 12.5f, belt + 2.4f, -14.5f);
        box(r, PAINT, 0xFF1A1C20, -12.3f, 11f, -hl + 2, 12.3f, 11.4f, -15f);
        box(r, PAINT, col, -16.4f, belt, 20f, 16.4f, 22.4f, hl - 1);
        box(r, PAINT, dk, -4, 22.4f, 26, 4, 23.4f, 38);
        box(r, PAINT, col, -16f, 10, hl - 1.5f, 16f, 20.5f, hl);
        box(r, GRILLE, 0xFFFFFFFF, -9.5f, 11.5f, hl, 9.5f, 19f, hl + 0.5f);
        box(r, CHROME, 0xFFC8CCD2, -16.6f, 6.6f, hl - 1, 16.6f, 10.5f, hl + 2.2f);
        box(r, CHROME, 0xFFC8CCD2, -16.6f, 6.6f, -hl - 2.2f, 16.6f, 10.5f, -hl + 1);
        for (int s = -1; s <= 1; s += 2) { head(r, night, s * 10.4f, 15.5f, hl + 0.5f, s * 15.8f, 19f); tail(r, brake, night, s * 14.2f, 14f, -hl - 0.3f, s * 16.2f, 19f); }
        if (night) { beam(r, 13f, 17f, hl + 1f, 58, 9); beam(r, -13f, 17f, hl + 1f, 58, 9); }
        box(r, PAINT, INTERIOR, -14.5f, belt, -14.5f, 14.5f, 31f, 20f);
        box(r, PAINT, col, -15f, belt, -15f, 15f, 21.5f, -13.5f);
        box(r, PAINT, col, -14.8f, 31f, -14f, 14.8f, 32.8f, 11f);
        slope(r, GLASS_TINT, -14.3f, 14.3f, 22f, 20f, 10.5f, -33f, GLASS);
        glass(r, -14.2f, 22f, -14.3f, 14.2f, 30.6f, -14.0f);
        for (int s = -1; s <= 1; s += 2) {
            float f = s, x0 = 14.7f * f;
            glass(r, x0, 21.5f, -12.5f, x0 + 0.2f * f, 30.8f, 0.3f);
            glass(r, x0, 21.5f, 2.2f, x0 + 0.2f * f, 30.8f, 11.5f);
            box(r, PAINT, col, x0 - 0.1f * f, 21f, 0.3f, x0 + 0.4f * f, 31f, 2.2f);
        }
        person(r, seed, 7f, 15f, -3f, true); wheelRod(r, 7f, 24f, 4.5f);
        if ((seed & 1) == 0) person(r, seed >> 3, -7f, 15f, -3f, false);
        if ((seed & 6) == 6) { box(r, PAINT, 0xFF7A5A3A, -9, 11.4f, -40, 3, 17, -28); box(r, PAINT, 0xFF8A8F96, 5, 11.4f, -36, 10, 14, -26); }
    }

    // =========================================================================== box truck
    static void boxTruck(RenderCtx r, int col, int seed, float spin, float steer, boolean night, boolean brake) {
        int dk = shade(col, 0.7f);
        Mesh m = VehicleMeshes.trucks();
        if (m != null) {
            VehicleMeshes.body(r, m, "box", col, night, brake);
            for (int s = -1; s <= 1; s += 2) {
                wheel(r, 16.5f * s, 8.3f, 48, 8.3f, 7.5f, spin, steer, s, false);
                wheel(r, 16.5f * s, 8.3f, -34, 8.3f, 7.5f, spin, 0, s, true);
            }
            if (night) { beam(r, 16f, 20.5f, 64f, 70, 11); beam(r, -16f, 20.5f, 64f, 70, 11); }
            return;
        }
        box(r, PAINT, 0xFF14161A, -14, 10.5f, -62, 14, 14.5f, 62);
        cyl(r, STEEL, 0xFF70767E, 0, 0, 12.5f, 48, 1.4f, 28, 8);
        cyl(r, STEEL, 0xFF70767E, 0, 0, 12.5f, -34, 1.4f, 28, 8);
        cyl(r, STEEL, 0xFF70767E, 0, 0, 12.5f, -44, 1.4f, 28, 8);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            wheel(r, 16.5f * f, 8.3f, 48, 8.3f, 7.5f, spin, steer, s, false);
            wheel(r, 16.5f * f, 8.3f, -34, 8.3f, 7.5f, spin, 0, s, true);
            box(r, DARK, 0xFF202226, 13f * f, 17.5f, 38, 21f * f, 19f, 58);
            box(r, DARK, 0xFF202226, 13f * f, 17.5f, -50, 21f * f, 19f, -26);
            cyl(r, STEEL, 0xFF9AA0A8, 2, 15f * f, 14.5f, 14, 4.2f, 20, 10);
            box(r, DARK, 0xFF202226, 20.1f * f, 21f, 40, 23.6f * f, 24f, 41.4f);
            box(r, DARK, 0xFF202226, 22f * f, 23f, 41.5f, 23.4f * f, 36f, 43);
        }
        box(r, PAINT, col, -19.5f, 14.5f, 36, 19.5f, 46, 62);
        box(r, PAINT, INTERIOR, -19.2f, 24, 36, 19.2f, 42, 61.5f);
        glass(r, -18.5f, 28f, 62.05f, 18.5f, 43.5f, 62.4f);
        box(r, PAINT, col, -0.7f, 28f, 62f, 0.7f, 43.5f, 62.5f);
        box(r, GRILLE, 0xFFFFFFFF, -14, 16, 62, 14, 26f, 62.5f);
        box(r, CHROME, 0xFFC8CCD2, -20, 11, 61.5f, 20, 15.5f, 64.2f);
        for (int s = -1; s <= 1; s += 2) {
            head(r, night, s * 13.5f, 18f, 62.4f, s * 19f, 22.5f);
            glass(r, 19.7f * s, 28.5f, 38.5f, 19.9f * s, 43.5f, 57.5f);
            box(r, PAINT, dk, 19.6f * s, 14.8f, 35.5f, 19.8f * s, 28f, 56.5f);
            box(r, DARK, 0xFF202226, 19.9f * s, 26f, 47f, 20.1f * s, 27f, 51f);
        }
        if (night) { beam(r, 15f, 20f, 63f, 70, 11); beam(r, -15f, 20f, 63f, 70, 11); }
        box(r, PAINT, col, -19.7f, 46, 36, 19.7f, 48.5f, 62);
        box(r, PAINT, dk, -12, 48.5f, 40, 12, 51f, 58);
        person(r, seed, 8f, 25f, 46f, true); wheelRod(r, 8f, 30f, 55f);
        if ((seed & 3) == 0) person(r, seed >> 2, -8f, 25f, 46f, false);
        box(r, PAINT, 0xFFEDEDEA, -19.5f, 15f, -62, 19.5f, 55f, 34);
        box(r, PAINT, col, -19.7f, 26, -62, 19.7f, 32, 34);
        for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 6; i++) box(r, STEEL, 0xFF9A9FA6, 19.55f * s, 15f, 30 - i * 16f, 19.8f * s, 55f, 30.6f - i * 16f);
        for (int i = 0; i < 7; i++) box(r, STEEL, 0xFFB4B8BE, -19.5f, 55f, 32 - i * 15f, 19.5f, 55.6f, 32.7f - i * 15f);
        box(r, DARK, 0xFF3A3E44, -19.5f, 15f, 33.6f, 19.5f, 55f, 34.2f);
        box(r, DARK, 0xFF2A2C30, -19.7f, 15f, -62.2f, 19.7f, 18f, -61.4f);
        box(r, STEEL, 0xFFC4C8CE, -16, 18f, -62.5f, 16, 54f, -62f);
        for (int i = 0; i < 12; i++) box(r, DARK, 0xFF8A8E94, -16, 18f + i * 3f, -62.7f, 16, 18.4f + i * 3f, -62.3f);
        box(r, DARK, 0xFF202226, -16.5f, 16f, -66f, 16.5f, 17.8f, -63f);
        for (int s = -1; s <= 1; s += 2) { tail(r, brake, night, s * 17.5f, 22f, -62.2f, s * 19.6f, 34f); box(r, RUBBER, 0xFF181A1E, s * 12.5f, 6, -48, s * 21f, 14, -47.4f); }
    }

    // =========================================================================== semi truck + trailer
    static void semi(RenderCtx r, int col, int seed, float spin, float steer, float art, boolean night, boolean brake) {
        int dk = shade(col, 0.7f);
        Mesh m = VehicleMeshes.trucks();
        if (m != null) {
            VehicleMeshes.body(r, m, "semi", col, night, brake);
            for (int s = -1; s <= 1; s += 2) {
                wheel(r, 17f * s, 8.4f, 108, 8.4f, 7.5f, spin, steer, s, false);
                wheel(r, 17f * s, 8.4f, 50, 8.4f, 7.5f, spin, 0, s, true);
                wheel(r, 17f * s, 8.4f, 38, 8.4f, 7.5f, spin, 0, s, true);
            }
            if (night) { beam(r, 16.5f, 19.6f, 132.5f, 80, 12); beam(r, -16.5f, 19.6f, 132.5f, 80, 12); }
            r.push().rotate(1, art, 0, 0, 34);
            VehicleMeshes.body(r, m, "trailer", col, night, brake);
            for (int s = -1; s <= 1; s += 2) {
                wheel(r, 17f * s, 8.4f, -96, 8.4f, 7.5f, spin, 0, s, true);
                wheel(r, 17f * s, 8.4f, -111, 8.4f, 7.5f, spin, 0, s, true);
            }
            r.pop();
            return;
        }
        box(r, PAINT, 0xFF14161A, -13, 12, 30, 13, 16, 132);
        cyl(r, STEEL, 0xFF70767E, 0, 0, 14f, 108, 1.5f, 36, 8);
        cyl(r, STEEL, 0xFF70767E, 0, 0, 14f, 50, 1.5f, 36, 8);
        cyl(r, STEEL, 0xFF70767E, 0, 0, 14f, 38, 1.5f, 36, 8);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            wheel(r, 17f * f, 8.4f, 108, 8.4f, 7.5f, spin, steer, s, false);
            wheel(r, 17f * f, 8.4f, 50, 8.4f, 7.5f, spin, 0, s, true);
            wheel(r, 17f * f, 8.4f, 38, 8.4f, 7.5f, spin, 0, s, true);
            box(r, PAINT, col, 12f * f, 17, 98, 20f * f, 19, 119);
            box(r, PAINT, col, 12f * f, 18, 31, 21f * f, 20, 58);
            cyl(r, CHROME, 0xFFD6DADE, 2, 16f * f, 18f, 76, 5.2f, 22, 12);
            box(r, DARK, 0xFF202226, 19f * f, 24f, 106, 25f * f, 25.6f, 108);
            box(r, DARK, 0xFF202226, 24f * f, 24f, 106, 25.4f * f, 38f, 108);
            cyl(r, CHROME, 0xFFD6DADE, 1, 12.5f * f, 62f, 36, 1.7f, 36, 8);
        }
        box(r, PAINT, col, -14, 17, 98, 14, 31, 131);
        box(r, PAINT, col, -12, 31, 100, 12, 33, 128);
        box(r, GRILLE, 0xFFFFFFFF, -9.5f, 19, 131, 9.5f, 30, 131.6f);
        box(r, CHROME, 0xFFD6DADE, -11, 18, 131.2f, 11, 19, 132.6f);
        box(r, CHROME, 0xFFD6DADE, -11, 30, 131.2f, 11, 31, 132.6f);
        box(r, CHROME, 0xFFD6DADE, -20, 12, 130, 20, 17, 133.5f);
        for (int s = -1; s <= 1; s += 2) { head(r, night, s * 10f, 22f, 131.4f, s * 15.5f, 27f); box(r, CHROME, 0xFFD6DADE, 13.8f * s, 25f, 100, 14.6f * s, 33f, 130); }
        if (night) { beam(r, 12.5f, 24.5f, 132f, 80, 12); beam(r, -12.5f, 24.5f, 132f, 80, 12); }
        box(r, PAINT, col, -19.5f, 17, 56, 19.5f, 56, 98);
        box(r, PAINT, INTERIOR, -19.2f, 30, 58, 19.2f, 53, 97.5f);
        slope(r, GLASS_TINT, -18.5f, 18.5f, 33, 97.8f, 20, -12, GLASS);
        box(r, PAINT, col, -19.7f, 56, 56, 19.7f, 59, 98);
        box(r, PAINT, dk, -17, 59, 60, 17, 66, 90);
        box(r, PAINT, col, -19.5f, 17, 34, 19.5f, 60, 56);
        box(r, STEEL, 0xFFBFC4CA, -19.8f, 24, 34, 19.8f, 28, 98);
        for (int s = -1; s <= 1; s += 2) { glass(r, 19.7f * s, 36, 62, 19.9f * s, 52, 91); glass(r, 19.7f * s, 38, 40, 19.9f * s, 50, 52); }
        person(r, seed, 8f, 28f, 74f, true); wheelRod(r, 8f, 35f, 83f);
        box(r, DARK, 0xFF202226, -14, 16, 26, 14, 19, 54);
        // trailer, articulated about the kingpin (z = 34)
        r.push().rotate(1, art, 0, 0, 34);
        int tcol = (seed & 1) == 0 ? 0xFFEDEDEA : 0xFFD8DCE0;
        box(r, PAINT, 0xFF14161A, -12, 17, -130, 12, 20, 44);
        box(r, PAINT, tcol, -20.4f, 20, -132, 20.4f, 70, 42);
        box(r, PAINT, col, -20.6f, 34, -132, 20.6f, 42, 42);
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 12; i++) box(r, STEEL, 0xFFA8ADB3, 20.4f * s, 20, 38 - i * 14.6f, 20.7f * s, 70, 38.6f - i * 14.6f);
            box(r, STEEL, 0xFF9A9FA6, 18.5f * s, 12, -112, 20.4f * s, 24, -70);
            wheel(r, 17f * s, 8.4f, -96, 8.4f, 7.5f, spin, 0, s, true);
            wheel(r, 17f * s, 8.4f, -111, 8.4f, 7.5f, spin, 0, s, true);
            tail(r, brake, night, s * 17f, 24, -132f, s * 19.8f, 38);
            box(r, RUBBER, 0xFF181A1E, s * 12.5f, 6, -126, s * 21f, 14, -125.4f);
        }
        cyl(r, STEEL, 0xFF70767E, 0, 0, 14f, -96, 1.5f, 36, 8);
        cyl(r, STEEL, 0xFF70767E, 0, 0, 14f, -111, 1.5f, 36, 8);
        for (int i = 0; i < 9; i++) box(r, STEEL, 0xFFC4C8CE, -20.4f, 70, 38 - i * 18f, 20.4f, 70.6f, 38.7f - i * 18f);
        box(r, STEEL, 0xFFC4C8CE, -18, 22, -132.4f, 18, 68, -132f);
        box(r, DARK, 0xFF3A3E44, -0.4f, 22, -132.6f, 0.4f, 68, -132.2f);
        box(r, DARK, 0xFF202226, -20, 17, -135f, 20, 19.5f, -132f);
        r.pop();
    }

    // =========================================================================== city bus
    static void bus(RenderCtx r, int col, int seed, float spin, float steer, boolean night, boolean brake) {
        float hw = 20.4f;
        int dk = shade(col, 0.7f);
        Mesh m = VehicleMeshes.trucks();
        if (m != null) {
            VehicleMeshes.body(r, m, "bus", col, night, brake);
            for (int s = -1; s <= 1; s += 2) {
                wheel(r, 17.6f * s, 8.4f, 62, 8.4f, 7.5f, spin, steer, s, false);
                wheel(r, 17.6f * s, 8.4f, -52, 8.4f, 7.5f, spin, 0, s, true);
            }
            if (night) { beam(r, 16.5f, 18f, 97.5f, 70, 11); beam(r, -16.5f, 18f, 97.5f, 70, 11); }
            return;
        }
        box(r, PAINT, 0xFF14161A, -14, 9, -92, 14, 13, 92);
        box(r, PAINT, 0xFFF0F0EC, -hw, 13, -96, hw, 51, 96);
        box(r, PAINT, col, -hw - 0.2f, 13, -96, hw + 0.2f, 24, 96);
        box(r, PAINT, col, -hw - 0.2f, 44, -96, hw + 0.2f, 51, 96);
        box(r, PAINT, 0xFFF0F0EC, -hw + 1, 51, -90, hw - 1, 52.5f, 90);
        box(r, PAINT, dk, -10, 52.5f, -40, 10, 56, 20);
        box(r, STEEL, 0xFF8A8F96, -8, 56, -36, 8, 56.8f, 16);
        box(r, PAINT, INTERIOR, -hw + 1, 24, -94, hw - 1, 44, 94);
        for (int s = -1; s <= 1; s += 2) {
            float f = s, x0 = hw * f;
            for (int i = 0; i < 9; i++) {
                float z0 = -90 + i * 20f;
                if (s < 0 && i >= 7) continue;
                glass(r, x0 + 0.1f * f, 26, z0 + 1.2f, x0 + 0.5f * f, 43f, z0 + 18.8f);
                box(r, PAINT, 0xFFF0F0EC, x0 - 0.1f * f, 24, z0 + 18.8f, x0 + 0.6f * f, 44, z0 + 21.2f);
            }
            box(r, DARK, 0xFF202226, x0 - 0.1f * f, 13, -96, x0 + 0.4f * f, 14.5f, 96);
            wheel(r, 17.6f * f, 8.4f, 62, 8.4f, 7.5f, spin, steer, s, false);
            wheel(r, 17.6f * f, 8.4f, -52, 8.4f, 7.5f, spin, 0, s, true);
            box(r, DARK, 0xFF202226, 14.5f * f, 18f, 51, 20.8f * f, 21f, 73);
            box(r, DARK, 0xFF202226, 14.5f * f, 18f, -66, 20.8f * f, 21f, -38);
            tail(r, brake, night, s * 17f, 26, -96f, s * 20.2f, 40);
        }
        for (float dz : new float[]{70, 10}) {
            glass(r, -hw - 0.15f, 15, dz - 9, -hw - 0.5f, 43, dz - 0.5f);
            glass(r, -hw - 0.15f, 15, dz + 0.5f, -hw - 0.5f, 43, dz + 9);
        }
        glass(r, -18.5f, 24, 96.05f, 18.5f, 46.5f, 96.4f);
        box(r, PAINT, 0xFFF0F0EC, -0.5f, 24, 96, 0.5f, 46.5f, 96.5f);
        lamp(r, 0xFFFFB020, -14, 46.8f, 96f, 14, 49.8f, 96.6f);
        box(r, GRILLE, 0xFFFFFFFF, -10, 13, 96, 10, 21, 96.4f);
        box(r, CHROME, 0xFFC8CCD2, -hw, 11, 95, hw, 14, 98);
        for (int s = -1; s <= 1; s += 2) head(r, night, s * 14f, 15f, 96.3f, s * 19.2f, 20f);
        if (night) { beam(r, 16.5f, 17.5f, 97f, 70, 11); beam(r, -16.5f, 17.5f, 97f, 70, 11); }
        for (int s = -1; s <= 1; s += 2) { box(r, DARK, 0xFF202226, 20.5f * s, 36, 90, 25f * s, 37.2f, 92); box(r, DARK, 0xFF202226, 24.6f * s, 30, 90.6f, 25.6f * s, 44, 91.6f); }
        person(r, seed, 11f, 24f, 82f, true); wheelRod(r, 11f, 30f, 90f);
        for (int i = 0; i < 14; i++) {
            int h = (seed * 7919 + i * 104729) & 0x7fffffff;
            if (h % 5 < 2) continue;
            float z = -82 + (i % 7) * 20.5f, x = (i < 7 ? 1 : -1) * 14f;
            if (z > 40 && x < 0) continue;
            box(r, PAINT, mix(0xFF3F5FA0, 0xFFA04040, (h % 7) / 7f), x - 3, 28, z - 3, x + 3, 37, z + 3);
            box(r, PAINT, SKIN, x - 2, 37, z - 2, x + 2, 41, z + 2);
        }
    }

    // =========================================================================== military supply truck
    static void milTruck(RenderCtx r, int col, int seed, float spin, float steer, boolean night, boolean brake) {
        int oliv = 0xFF6B7545, dk = 0xFF4E5733;
        Mesh m = VehicleMeshes.trucks();
        if (m != null) {
            VehicleMeshes.body(r, m, "army", col, night, brake);
            for (int s = -1; s <= 1; s += 2) {
                wheel(r, 16f * s, 8.8f, 46, 8.8f, 7.5f, spin, steer, s, false);
                wheel(r, 16f * s, 8.8f, -22, 8.8f, 7.5f, spin, 0, s, false);
                wheel(r, 16f * s, 8.8f, -40, 8.8f, 7.5f, spin, 0, s, false);
            }
            if (night) { beam(r, 17f, 24f, 63.5f, 60, 10); beam(r, -17f, 24f, 63.5f, 60, 10); }
            return;
        }
        box(r, PAINT, 0xFF14161A, -14, 12, -62, 14, 17, 62);
        for (float az : new float[]{46, -22, -40}) cyl(r, STEEL, 0xFF70767E, 0, 0, 12.5f, az, 1.5f, 34, 8);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            wheel(r, 16f * f, 8.8f, 46, 8.8f, 7.5f, spin, steer, s, false);
            wheel(r, 16f * f, 8.8f, -22, 8.8f, 7.5f, spin, 0, s, false);
            wheel(r, 16f * f, 8.8f, -40, 8.8f, 7.5f, spin, 0, s, false);
            box(r, PAINT, dk, 12f * f, 19f, 36, 21f * f, 21f, 56);
            box(r, PAINT, dk, 12f * f, 19f, -50, 21f * f, 21f, -12);
            box(r, PAINT, 0xFF3A4026, 19f * f, 10.5f, -4, 20.4f * f, 16.5f, 10);
            cyl(r, RUBBER, 0xFF181A1E, 0, 19.5f * f, 24f, -56, 7.5f, 5, 12);
            box(r, DARK, 0xFF202226, 20.1f * f, 29, 38, 23.6f * f, 30.4f, 39.4f);
            box(r, DARK, 0xFF202226, 22f * f, 28f, 39.5f, 23.4f * f, 42f, 41);
            tail(r, brake, night, s * 17f, 22, -62f, s * 19.5f, 27);
            head(r, night, s * 13f, 22, 62.2f, s * 18f, 27);
        }
        box(r, PAINT, oliv, -16.2f, 17, 44, 16.2f, 33.2f, 62);
        box(r, GRILLE, 0xFFFFFFFF, -11, 20, 62.1f, 11, 30, 62.6f);
        box(r, STEEL, 0xFF3A3E44, -20, 12, 61, 20, 17, 64.5f);
        box(r, PAINT, oliv, -18.5f, 17, 18, 18.5f, 50, 44);
        box(r, PAINT, INTERIOR, -18.3f, 31, 20, 18.3f, 47, 43.5f);
        glass(r, -17.5f, 33, 44.05f, 17.5f, 47.2f, 44.4f);
        box(r, PAINT, oliv, -18.7f, 50, 18, 18.7f, 52, 45);
        for (int s = -1; s <= 1; s += 2) glass(r, 18.5f * s, 33, 22, 18.7f * s, 47, 42);
        box(r, PAINT, col, -16.3f, 33.1f, 44, 16.3f, 34.4f, 62.2f);
        for (int s = -1; s <= 1; s += 2) { box(r, PAINT, col, 18.6f * s, 36, 28, 18.9f * s, 44, 36); box(r, PAINT, 0xFFEFEFEF, 18.9f * s, 38, 30, 19.1f * s, 42, 34); }
        if (night) { beam(r, 15f, 24.5f, 63f, 60, 10); beam(r, -15f, 24.5f, 63f, 60, 10); }
        person(r, seed, 8f, 31f, 30f, true); wheelRod(r, 8f, 37f, 38f);
        person(r, seed >> 3, -8f, 31f, 30f, false);
        box(r, PAINT, 0xFF3A4026, -19, 17, -62, 19, 22, 16);
        box(r, PAINT, dk, -19.5f, 22, -62, 19.5f, 33, 16);
        for (int i = 0; i < 6; i++) box(r, STEEL, 0xFF2E331E, -19.7f, 33, 14 - i * 12f, 19.7f, 34, 15 - i * 12f);
        box(r, RIBBED, 0xFF7C8656, -18.5f, 33, -62, 18.5f, 43, 14);
        box(r, RIBBED, 0xFF7C8656, -15, 43, -60, 15, 47, 13);
        box(r, RIBBED, 0xFF7C8656, -9, 47, -58, 9, 49, 11);
        box(r, PAINT, col, -18.6f, 36, -62.1f, 18.6f, 38, 14);
        box(r, DARK, 0xFF2E331E, -18, 22, -62.4f, 18, 33, -62f);
    }

    // =========================================================================== escort car (modern JLTV / Tigr MRAP)
    static void escort(RenderCtx r, String nation, int col, int seed, float spin, float steer, boolean night, boolean brake) {
        boolean east = net.indcomplex.factions.Sides.bloc(nation) < 0;
        Mesh fm = MeshDraw.pick(east ? "fleet_mrap_e" : "fleet_mrap_w");
        if (fm != null) {
            boolean far = VehicleMeshes.far(r);
            MeshDraw.part(r, fm, far, "body");
            float[] ax = {24f, -22f};
            for (int s = -1; s <= 1; s += 2) for (int i = 0; i < ax.length; i++) {
                r.push().translate(s * 17f, 9.5f, ax[i]);
                if (i == 0) r.rotate(1, steer * 0.8f, 0, 0, 0);
                if (s < 0) r.rotate(1, 180f, 0, 0, 0);
                r.rotate(0, s < 0 ? -spin : spin, 0, 0, 0);
                MeshDraw.part(r, fm, far, "wheel");
                r.pop();
            }
            r.push().translate(0f, 36f, -2f);
            MeshDraw.part(r, fm, far, "turret");
            r.push().translate(0f, east ? 4.6f : 7.0f, east ? 6f : 2f);
            MeshDraw.part(r, fm, far, "gun");
            r.pop();
            r.pop();
            if (night) { beam(r, 15f, 18f, 42f, 62, 10); beam(r, -15f, 18f, 42f, 62, 10); }
            return;
        }
        int oliv = 0xFF6B7545;
        box(r, PAINT, 0xFF14161A, -14, 8, -44, 14, 13, 44);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            wheel(r, 18f * f, 8f, 30, 8f, 8f, spin, steer, s, false);
            wheel(r, 18f * f, 8f, -28, 8f, 8f, spin, 0, s, false);
            box(r, ARMOR, 0xFFFFFFFF, 14f * f, 14, 20, 21.6f * f, 22, 42);
            box(r, ARMOR, 0xFFFFFFFF, 14f * f, 14, -38, 21.6f * f, 22, -18);
            box(r, ARMOR, 0xFFFFFFFF, 14f * f, 14, -18, 21.6f * f, 36, 20);
            box(r, PAINT, oliv, 21.7f * f, 13f, -18, 21.9f * f, 36.2f, 20);
            box(r, PAINT, col, 21.9f * f, 24, -2, 22.1f * f, 30, 8);
            box(r, DARK, 0xFF202226, 21.9f * f, 14, 20, 22.4f * f, 22, 24);
            box(r, PAINT, 0xFF3A4026, 19f * f, 36, -16, 21f * f, 38, 18);
            box(r, STEEL, 0xFF30343A, 21.8f * f, 29, 4, 22.2f * f, 32, 14);
            box(r, STEEL, 0xFF30343A, 21.8f * f, 29, -14, 22.2f * f, 32, -6);
            box(r, DARK, 0xFF202226, 22f * f, 33, 24, 27f * f, 34.4f, 25.6f);
            tail(r, brake, night, s * 17f, 22, -44f, s * 20.5f, 28);
            head(r, night, s * 14f, 20, 43.2f, s * 20.5f, 26);
            box(r, WARN, 0xFFFFFFFF, s * 14f, 13f, -44.3f, s * 21f, 14.4f, -44f);
        }
        box(r, PAINT, oliv, -21.6f, 14, 20, 21.6f, 25, 43);
        box(r, ARMOR, 0xFFFFFFFF, -21.8f, 25, 24, 21.8f, 27, 40);
        box(r, GRILLE, 0xFFFFFFFF, -12, 15, 43, 12, 23, 43.5f);
        box(r, STEEL, 0xFF3A3E44, -22, 11, 42, 22, 15.5f, 46);
        box(r, PAINT, oliv, -21.6f, 14, -44, 21.6f, 26, -38);
        box(r, PAINT, oliv, -20f, 36, -18, 20f, 38, 21);
        box(r, PAINT, INTERIOR, -20f, 26, -17, 20f, 36, 20);
        slope(r, 0xFF2A3A44, -20f, 20f, 26f, 20.5f, 11f, -22f, GLASS);
        person(r, seed, 9f, 20f, 3f, true); wheelRod(r, 9f, 28f, 10f);
        cyl(r, STEEL, 0xFF4A4E56, 1, 0, 38, -6, 8, 2.5f, 12);
        box(r, ARMOR, 0xFFFFFFFF, -8, 40, -6, 8, 51, -3);
        box(r, PAINT, oliv, -8.2f, 40, -6.2f, 8.2f, 44, -2.8f);
        person(r, seed >> 4, 0, 36, -10, false);
        box(r, STEEL, 0xFF2A2C30, -1.4f, 45, -3, 1.4f, 48.4f, 8);
        cyl(r, STEEL, 0xFF2A2C30, 2, 0, 46.8f, 16, 0.9f, 20, 8);
        box(r, PAINT, col, -17f, 25.2f, 41.6f, 17f, 26.6f, 42.6f);
        if (night) { beam(r, 17f, 23f, 44f, 62, 10); beam(r, -17f, 23f, 44f, 62, 10); }
        lamp(r, brake ? 0xFFFFA010 : 0xFF6A4A10, -2, 38, -16, 2, 40.2f, -13);
    }
}
