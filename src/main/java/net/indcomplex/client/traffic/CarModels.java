/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.traffic;

import net.indcomplex.cars.CarKind;
import net.indcomplex.cars.CivilianCar;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.VehicleMeshes;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.util.Mth;

import static net.indcomplex.client.traffic.M.*;

public final class CarModels {
    private CarModels() {}

    public static void render(CivilianCar v, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, v.prevWheelAngle, v.wheelAngle), steer = Mth.lerp(pt, v.prevSteerVis, v.steerVis);
        boolean night = v.headlights(), brake = v.brakeLights();
        int col = v.paint();
        boolean old = M.hidePeople;
        M.hidePeople = true;
        try {
            switch (v.kind) {
                case SEDAN -> TrafficModels.car(r, true, col, 0, spin, steer, night, brake);
                case HATCH -> TrafficModels.car(r, false, col, 0, spin, steer, night, brake);
                case PICKUP -> TrafficModels.pickup(r, col, 0, spin, steer, night, brake);
                case BOX -> TrafficModels.boxTruck(r, col, 0, spin, steer, night, brake);
                case POLICE -> police(v, r, col, spin, steer, night, brake);
                case VAN -> van(r, col, spin, steer, night, brake);
                case SPORTS -> sports(r, col, spin, steer, night, brake);
            }
        } finally { M.hidePeople = old; }
    }

    private static void police(CivilianCar v, RenderCtx r, int col, float spin, float steer, boolean night, boolean brake) {
        TrafficModels.car(r, true, 0xFFF2F2F2, 0, spin, steer, night, brake);
        int navy = 0xFF1A2A55;
        Mesh m = VehicleMeshes.cars();
        if (m != null) {
            boolean far = VehicleMeshes.far(r), on = v.getFirstPassenger() != null && v.headlights(), red = v.level().getGameTime() / 6 % 2 == 0;
            MeshDraw.part(r, m, far, "cop_doors", navy, false);
            MeshDraw.part(r, m, far, "cop_bar");
            box(r, DARK, 0xFF16181C, -9, 24.6f, -3.4f, 9, 25.7f, 3.4f);
            lamp(r, on && red ? 0xFFFF2A2A : 0xFF8A1A1A, -9, 25.7f, -3f, -0.4f, 27.1f, 3f);
            lamp(r, on && !red ? 0xFF2A5CFF : 0xFF1A2E80, 0.4f, 25.7f, -3f, 9, 27.1f, 3f);
            return;
        }
        for (int s = -1; s <= 1; s += 2) box(r, PAINT, navy, 14.85f * s, 7.2f, -12, 15.15f * s, 13.6f, 18);   // door stripe
        box(r, PAINT, navy, -14.3f, 14.6f, 12, 14.3f, 16.2f, 36.5f);                                          // dark hood panel
        boolean flash = v.level().getGameTime() / 6 % 2 == 0 && v.getFirstPassenger() != null && v.headlights();
        box(r, DARK, 0xFF16181C, -9, 23.2f, -3.4f, 9, 24f, 3.4f);
        lamp(r, flash ? 0xFFFF2A2A : 0xFF8A1A1A, -9, 24f, -3f, -0.4f, 25.4f, 3f);
        lamp(r, !flash ? 0xFF2A5CFF : 0xFF1A2E80, 0.4f, 24f, -3f, 9, 25.4f, 3f);
    }

    private static void van(RenderCtx r, int col, float spin, float steer, boolean night, boolean brake) {
        float hl = 42f, hw = 16f;
        int dk = shade(col, 0.72f);
        Mesh m = VehicleMeshes.cars();
        if (m != null) {
            VehicleMeshes.body(r, m, "van", col, night, brake);
            TrafficModels.wheels(r, 13.2f, 6f, 26, -26, 5.4f, spin, steer);
            if (night) { beam(r, 10f, 13.8f, hl + 1, 56, 8); beam(r, -10f, 13.8f, hl + 1, 56, 8); }
            return;
        }
        box(r, PAINT, 0xFF16181C, -12, 5f, -hl + 2, 12, 9, hl - 2);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            wheel(r, 13.2f * f, 6f, 26, 6f, 5.4f, spin, steer, s, false);
            wheel(r, 13.2f * f, 6f, -26, 6f, 5.4f, spin, 0, s, false);
            box(r, PAINT, col, 12.2f * f, 7, 32.6f, hw * f, 19f, hl);
            box(r, PAINT, col, 12.2f * f, 7, -hl, hw * f, 19f, -32.6f);
            box(r, PAINT, col, 12.2f * f, 7, -19.4f, hw * f, 19f, 19.4f);
            box(r, PAINT, col, 12.2f * f, 12.4f, 19.4f, hw * f, 19f, 32.6f);
            box(r, PAINT, col, 12.2f * f, 12.4f, -32.6f, hw * f, 19f, -19.4f);
            box(r, PAINT, dk, 14.6f * f, 6.4f, -hl + 1, 15.1f * f, 8f, hl - 1);
            head(r, night, 8.5f * f, 12.4f, hl + 0.1f, 13.6f * f, 15.2f);
            tail(r, brake, night, 11.5f * f, 12.4f, -hl, 15.4f * f, 17.4f);
            glass(r, 15.9f * f, 22f, -34f, 16.1f * f, 31f, -8f);          // side windows (rear + sliding door)
            glass(r, 15.9f * f, 22f, 4f, 16.1f * f, 31f, 15f);
            box(r, DARK, 0xFF202226, 16.1f * f, 7.5f, -0.6f, 16.3f * f, 31f, -0.2f);   // door seams
            box(r, DARK, 0xFF202226, 16.1f * f, 7.5f, 17.8f, 16.3f * f, 31f, 18.2f);
            box(r, CHROME, 0xFFC8CCD2, 16.2f * f, 18f, 0.8f, 16.5f * f, 19f, 3.4f);
            box(r, DARK, 0xFF202226, 16.6f * f, 25f, 18.5f, 18f * f, 26.4f, 20.5f);      // mirrors
            box(r, DARK, 0xFF202226, 15.4f * f, 25.4f, 13.6f, 17f * f, 26f, 19.5f);
        }
        box(r, PAINT, col, -15.6f, 19f, -hl, 15.6f, 31f, 14);            // cargo + cabin
        box(r, PAINT, col, -15.6f, 31f, -hl, 15.6f, 34.6f, 14);          // roof
        box(r, PAINT, col, -15.6f, 19f, 14, 15.6f, 22f, 36f);            // cowl and hood
        box(r, PAINT, dk, -15.8f, 6.2f, hl - 1f, 15.8f, 10f, hl + 0.8f);
        box(r, PAINT, col, -15.6f, 10f, 36f, 15.6f, 19f, hl);
        box(r, GRILLE, 0xFFFFFFFF, -8f, 10.2f, hl + 0.1f, 8f, 15.2f, hl + 0.5f);
        slope(r, GLASS_TINT, -14.6f, 14.6f, 19.2f, 15f, 15f, -33f, GLASS);       // windscreen
        glass(r, -15.8f, 22f, 14f, 15.8f, 31f, 15.2f);
        box(r, PAINT, INTERIOR, -15f, 19f, -hl + 1, 15f, 30f, 13f);
        box(r, PAINT, dk, -15.8f, 6.2f, -hl - 0.8f, 15.8f, 10f, -hl + 1);
        if (night) { beam(r, 10f, 13.8f, hl + 1, 56, 8); beam(r, -10f, 13.8f, hl + 1, 56, 8); }
        wheelRod(r, 6.3f, 24.5f, 12f);
        box(r, PAINT, dk, -14.5f, 34.6f, -30f, 14.5f, 35.4f, -22f);              // roof vent
    }

    private static void sports(RenderCtx r, int col, float spin, float steer, boolean night, boolean brake) {
        float hl = 35f, hw = 15.2f;
        int dk = shade(col, 0.7f);
        Mesh m = VehicleMeshes.cars();
        if (m != null) {
            VehicleMeshes.body(r, m, "sports", col, night, brake);
            TrafficModels.wheels(r, 12.4f, 5.6f, 22.5f, -22.5f, 6.4f, spin, steer);
            if (night) { beam(r, 10f, 9f, hl + 1, 52, 8); beam(r, -10f, 9f, hl + 1, 52, 8); }
            VehicleMeshes.glass(r, m, "sports");
            return;
        }
        box(r, PAINT, 0xFF14161A, -11, 3.6f, -hl + 2, 11, 7, hl - 2);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            wheel(r, 12.6f * f, 5.6f, 22.5f, 5.6f, 6.4f, spin, steer, s, false);
            wheel(r, 12.8f * f, 5.6f, -22.5f, 5.6f, 7f, spin, 0, s, false);
            box(r, PAINT, col, 11f * f, 5f, 29f, hw * f, 11.2f, hl);
            box(r, PAINT, col, 11f * f, 5f, -hl, hw * f, 12f, -28f);
            box(r, PAINT, col, 11f * f, 5f, -16.8f, hw * f, 11.6f, 16.8f);
            box(r, PAINT, col, 11f * f, 9.6f, 16.8f, hw * f, 12.2f, 28.2f);
            box(r, PAINT, col, 11f * f, 9.6f, -28.2f, hw * f, 12.6f, -16.8f);
            box(r, PAINT, dk, 14.7f * f, 5f, -28f, 15.4f * f, 7f, 29f);          // side skirt
            box(r, DARK, 0xFF202226, 15.1f * f, 8.4f, 4f, 15.4f * f, 9f, 7f);    // door handle
            head(r, night, 7.5f * f, 8f, hl + 0.1f, 13f * f, 10f);
            tail(r, brake, night, 8f * f, 9.6f, -hl, 14.4f * f, 11.4f);
        }
        box(r, PAINT, col, -13.6f, 11.2f, 8f, 13.6f, 11.8f, hl - 1f);             // low hood
        box(r, PAINT, col, -14.2f, 8f, hl - 3f, 14.2f, 11.2f, hl + 0.3f);
        box(r, GRILLE, 0xFFFFFFFF, -9f, 6.3f, hl + 0.1f, 9f, 8.6f, hl + 0.5f);
        box(r, PAINT, dk, -14.8f, 4.2f, hl - 1f, 14.8f, 6.4f, hl + 1.2f);          // splitter
        box(r, PAINT, col, -13.8f, 11.6f, -hl + 1f, 13.8f, 12.8f, -22f);          // deck
        box(r, PAINT, dk, -14.6f, 13.2f, -hl, 14.6f, 13.8f, -hl + 6f);            // spoiler
        for (int s = -1; s <= 1; s += 2) box(r, PAINT, dk, 11.5f * s, 11.6f, -hl + 1f, 12.2f * s, 13.4f, -hl + 5f);
        box(r, PAINT, dk, -14.8f, 4.2f, -hl - 1f, 14.8f, 7f, -hl + 1f);
        // cabin: low and raked
        box(r, PAINT, INTERIOR, -12.4f, 11.6f, -17f, 12.4f, 17f, 12f);
        box(r, PAINT, col, -12.4f, 16.6f, -15f, 12.4f, 17.6f, 0f);
        slope(r, GLASS_TINT, -12.2f, 12.2f, 11.8f, 12f, 6f, -55f, GLASS);
        slope(r, GLASS_TINT, -12.2f, 12.2f, 11.8f, -17f, 6f, 50f, GLASS);
        for (int s = -1; s <= 1; s += 2) glass(r, 12.3f * s, 12f, -14f, 12.5f * s, 16.4f, 7f);
        if (night) { beam(r, 10f, 9f, hl + 1, 52, 8); beam(r, -10f, 9f, hl + 1, 52, 8); }
        wheelRod(r, 5.2f, 15.2f, 2f);
    }
}
