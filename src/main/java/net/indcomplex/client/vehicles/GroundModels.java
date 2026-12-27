/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.VehicleMeshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.vehicles.*;
import net.minecraft.util.Mth;

import static net.indcomplex.client.vehicles.Mdl.*;

/** Pickup, forklift, armored cash truck and APC models. Pixels: x left+, y up, z forward+. */
final class GroundModels {
    private GroundModels() {}
    private static final int W = 0xFFFFFFFF;

    /** crates in the bed of the pickup */
    private static void bedLoad(RenderCtx r, int load) {
        int n = Math.min(6, (load + 2) / 3);
        for (int i = 0; i < n; i++) {
            float cx = (i % 2 == 0) ? -5.6f : 5.6f, cz = -32.5f + (i / 2) * 7.6f;
            box(r, WOOD, W, cx - 3.6f, 8.2f, cz - 3.4f, cx + 3.6f, 14.2f, cz + 3.4f);
            box(r, DARK, W, cx - 3.7f, 8.2f, cz - 3.5f, cx + 3.7f, 8.9f, cz + 3.5f);
            box(r, DARK, W, cx - 3.7f, 13.5f, cz - 3.5f, cx + 3.7f, 14.3f, cz + 3.5f);
        }
        if (load > 0) {
            box(r, YELLOW, W, -3, 14.4f, -33, 3, 15f, -18f);
        }
    }

    private static void wheel(RenderCtx r, float x, float y, float z, float rad, float w, float spin, float steer, int out, int hub) {
        boolean army = rad > 7 && w < 5.8f, big = rad > 7;
        if (!VehicleMeshes.wheel(r, army ? "wheel_army" : big ? "wheel_truck" : "wheel_off", big ? 8.4f : 6.6f, x, y, z, rad, spin, steer, out, false))
            Mdl.wheel(r, x, y, z, rad, w, spin, steer, out, hub);
    }

    static void pickup(Pickup v, RenderCtx r, float pt) {
        int col = palette(v.getId()), dk = shade(col, 0.72f);
        float spin = Mth.lerp(pt, v.prevWheelAngle, v.wheelAngle), steer = Mth.lerp(pt, v.prevSteerVis, v.steerVis);
        Mesh m = VehicleMeshes.cars();
        if (m != null) {
            boolean night = v.level().isNight() && v.flag(VehicleBase.F_ENGINE);
            VehicleMeshes.body(r, m, "farm", col, night, false);
            for (int s = -1; s <= 1; s += 2) {
                wheel(r, 13.2f * s, 6.5f, 22, 6.5f, 5, spin, steer, s, 0xFFC8CCD2);
                wheel(r, 13.2f * s, 6.5f, -22, 6.5f, 5, spin, 0, s, 0xFFC8CCD2);
            }
            bedLoad(r, v.load());
            if (night) { beam(r, -11, 15, 39, 78, 14); beam(r, 11, 15, 39, 78, 14); }
            VehicleMeshes.glass(r, m, "farm");
            return;
        }
        // frame + axles
        box(r, DARK, W, -10, 4, -36, 10, 7.5f, 36);
        cyl(r, STEEL, 0xFF606670, 0, 0, 6.5f, 22, 1.4f, 26, 8);
        cyl(r, STEEL, 0xFF606670, 0, 0, 6.5f, -22, 1.4f, 26, 8);
        // exhaust + tank
        cyl(r, STEEL, 0xFF8A9098, 2, -9, 5, -38, 1.1f, 5, 8);
        for (int s = -1; s <= 1; s += 2) {
            float f = s;
            wheel(r, 15.5f * f, 6.5f, 22, 6.5f, 5, spin, steer, s, 0xFFC8CCD2);
            wheel(r, 15.5f * f, 6.5f, -22, 6.5f, 5, spin, 0, s, 0xFFC8CCD2);
            // fender flares over each wheel
            box(r, PAINT, col, 13.2f * f, 13.4f, 15, 17.8f * f, 15.2f, 29);
            box(r, PAINT, col, 13.2f * f, 13.4f, -29, 17.8f * f, 15.2f, -15);
            box(r, PAINT, col, 17f * f, 11f, 28.5f, 17.8f * f, 14.2f, 29.5f);
            box(r, PAINT, col, 17f * f, 11f, 14.5f, 17.8f * f, 14.2f, 15.5f);
            box(r, PAINT, col, 17f * f, 11f, -29.5f, 17.8f * f, 14.2f, -28.5f);
            box(r, PAINT, col, 17f * f, 11f, -15.5f, 17.8f * f, 14.2f, -14.5f);
            // side skin (door/body) with wheel-well gaps
            box(r, PAINT, col, 12.5f * f, 6.5f, 29, 13.8f * f, 16.4f, 36);
            box(r, PAINT, col, 12.5f * f, 6.5f, -14.5f, 13.8f * f, 16.4f, 14.5f);
            box(r, PAINT, col, 12.5f * f, 6.5f, -36, 13.8f * f, 16.4f, -29);
            box(r, PAINT, col, 12.5f * f, 13.8f, 14.5f, 13.8f * f, 16.4f, 29);
            box(r, PAINT, col, 12.5f * f, 13.8f, -29, 13.8f * f, 16.4f, -14.5f);
            // headlamps, indicators, tail lamps
            lamp(r, 0xFFFFF4C8, 8.5f * f, 11.5f, 36.6f, 12.5f * f, 15, 37.4f);
            lamp(r, 0xFFFFA020, 12.8f * f, 11.5f, 36.2f, 13.8f * f, 13.5f, 37.2f);
            lamp(r, 0xFFE02020, 10.5f * f, 12.5f, -36.6f, 13.6f * f, 17, -35.8f);
            // mirror
            box(r, DARK, W, 13.2f * f, 24, 8, 15.5f * f, 24.8f, 10);
            box(r, DARK, W, 15.5f * f, 23, 8.2f, 17f * f, 27, 9.6f);
            // door handle + seam
            box(r, CHROME, W, 13.7f * f, 19.5f, -4.5f, 14.1f * f, 20.2f, -2);
            box(r, DARK, W, 13.7f * f, 8, 0.5f, 13.9f * f, 20, 1);
            // glazing (door windows) + pillars
            glass(r, 0xFF3A5A6C, 1, 13.0f * f, 21, -14, 13.3f * f, 34, 11);
            box(r, PAINT, col, 12.6f * f, 21, -1.2f, 13.6f * f, 34, 0.4f);
            box(r, PAINT, col, 12.6f * f, 21, 10, 13.6f * f, 34, 12.5f);
            box(r, PAINT, col, 12.6f * f, 21, -15.2f, 13.6f * f, 34, -13);
            // bed walls
            box(r, PAINT, dk, 12.5f * f, 8, -36, 13.8f * f, 20, -15.5f);
            box(r, CHROME, W, 12.2f * f, 20, -36, 14f * f, 20.8f, -15.5f);
            // wheel hump inside bed
            box(r, PAINT, dk, 8.5f * f, 8, -29, 12.5f * f, 13.5f, -15.5f);
            // seats
            float sx = 6.2f * f;
            box(r, SEAT, W, sx - 4.5f, 8, -9, sx + 4.5f, 11.5f, 3);
            box(r, SEAT, W, sx - 4.5f, 11.5f, -11, sx + 4.5f, 23, -9);
            box(r, SEAT, 0xFFB8B8C0, sx - 2.5f, 23, -10.6f, sx + 2.5f, 27.5f, -9.4f);
        }
        // front: hood, nose, grille, bumper
        box(r, PAINT, col, -13.2f, 8, 12, 13.2f, 16.2f, 36);
        box(r, PAINT, col, -12.6f, 16.2f, 12, 12.6f, 18.8f, 34.5f);
        box(r, PAINT, dk, -4, 18.8f, 16, 4, 19.6f, 31);       // hood scoop
        box(r, DARK, W, -3, 19.4f, 18, 3, 19.8f, 29);
        box(r, PAINT, col, -12.5f, 12, 36, 12.5f, 17.4f, 37.5f);
        box(r, GRILLE, W, -8, 9, 37.4f, 8, 15.6f, 37.9f);
        box(r, CHROME, W, -9, 12.2f, 37.9f, 9, 12.9f, 38.3f);
        box(r, CHROME, W, -14.5f, 6, 37.5f, 14.5f, 9.5f, 40);
        box(r, DARK, W, -6, 6.5f, 40, 6, 8.5f, 40.4f);
        // rear bumper + tailgate + bed floor
        box(r, CHROME, W, -14.5f, 6, -40, 14.5f, 9.5f, -36);
        box(r, PAINT, dk, -13, 8, -36.4f, 13, 20, -35.2f);
        box(r, CARBON, W, -12.4f, 6, -36, 12.4f, 8.2f, -15);
        // floor and firewall/cab back + roof
        box(r, DARK, W, -13, 6, -15, 13, 8, 12);
        box(r, PAINT, col, -13.4f, 8, -15.4f, 13.4f, 36, -14);
        glass(r, 0xFF3A5A6C, 1, -9, 23, -14.2f, 9, 33, -13.9f);
        box(r, PAINT, col, -14, 34, -16, 14, 36.5f, 12.5f);
        box(r, PAINT, dk, -10, 36.5f, -12, 10, 37.1f, 8);
        // windscreen (slanted)
        r.push().rotate(0, -22, 0, 21, 12);
        glass(r, 0xFF3A5A6C, 2, -12.5f, 21, 11.2f, 12.5f, 35.5f, 12.4f);
        r.pop();
        // dashboard + steering wheel
        box(r, DARK, W, -12.5f, 14, 6, 12.5f, 20.5f, 11.5f);
        r.push().translate(6.2f, 19, 4.6f).rotate(0, -58, 0, 0, 0).rotate(2, -steer * 70, 0, 0, 0);
        cyl(r, DARK, W, 2, 0, 0, 0, 3.4f, 0.7f, 12);
        cyl(r, STEEL, 0xFF909098, 2, 0, 0, 0.1f, 1.2f, 1.0f, 8);
        box(r, DARK, W, -3, -0.4f, 0.1f, 3, 0.4f, 0.7f);
        r.pop();
        bedLoad(r, v.load());
        if (v.level().isNight() && v.flag(VehicleBase.F_ENGINE)) { beam(r, -10, 13.4f, 38, 78, 14); beam(r, 10, 13.4f, 38, 78, 14); }
    }

    /** the block on the forks */
    private static void carried(Forklift v, RenderCtx r, float h) {
        if (v.cargo().getBlock() instanceof net.indcomplex.satellite.SatelliteBlock b) {   // 043
            r.push().translate(0, h + 2.8f, 32).scale(0.92f);
            net.indcomplex.client.satellite.SatelliteModels.draw(r, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath(), 5, 0, true);
            r.pop();
        } else if (!v.cargo().isAir()) {
            r.pose.pushPose();
            r.pose.translate(-0.5f * 0.92f * 1f + 0f, (h + 2.8f) / 16f, (32f - 7.4f) / 16f);
            r.pose.scale(0.92f, 0.92f, 0.92f);
            net.minecraft.client.Minecraft.getInstance().getBlockRenderer().renderSingleBlock(v.cargo(), r.pose, r.buffers(), r.light(), net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            r.pose.popPose();
        }
    }

    static void forklift(Forklift v, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, v.prevWheelAngle, v.wheelAngle), steer = Mth.lerp(pt, v.prevSteerVis, v.steerVis);
        float h = Mth.lerp(pt, v.prevVisFork, v.visFork) * (float) Forklift.MAX_FORK * 16f;
        int yel = 0xFFF0B820, ydk = 0xFFC08A10;
        Mesh m = VehicleMeshes.trucks();
        boolean lit = v.level().isNight() && v.flag(VehicleBase.F_ENGINE);
        if (m != null) {
            boolean far = VehicleMeshes.far(r);
            VehicleMeshes.body(r, m, "lift", W, lit, false);
            MeshDraw.part(r, m, far, "lift_lamp", 0xFFFFA020, true);
            MeshDraw.moved(r, m, far, "lift_mast", 0, h * 0.5f, 0);
            MeshDraw.moved(r, m, far, "lift_fork", 0, h, 0);
            for (int s = -1; s <= 1; s += 2) {
                VehicleMeshes.wheel(r, "wheel_off", 6.6f, 10.5f * s, 5.5f, 7, 5.5f, spin, 0, s, false);
                VehicleMeshes.wheel(r, "wheel_off", 6.6f, 8f * s, 4.2f, -15, 4.2f, spin * 1.3f, steer * 0.6f, s, false);
            }
            carried(v, r, h);
            if (lit) { beam(r, -6, 38, 12f, 60, 12); beam(r, 6, 38, 12f, 60, 12); }
            return;
        }
        // chassis, counterweight, hood
        box(r, PAINT, yel, -9.5f, 4, -21, 9.5f, 12, 14);
        box(r, PAINT, ydk, -9.5f, 12, -21, 9.5f, 20, -9);       // counterweight top
        box(r, WARN, W, -9.6f, 5, -21.1f, 9.6f, 9, -20.5f);
        box(r, PAINT, yel, -8, 12, -9, 8, 17, 0);                // engine hood
        box(r, DARK, W, -6, 17, -19, 6, 18.4f, -10);
        box(r, GRILLE, W, -6, 14, -21.2f, 6, 19, -20.6f);
        lamp(r, 0xFFE02020, -8, 15, -21.4f, -6, 17, -20.8f); lamp(r, 0xFFE02020, 6, 15, -21.4f, 8, 17, -20.8f);
        box(r, DARK, W, -8, 3.5f, 14, 8, 6.5f, 16);               // front bumper/axle housing
        // floor plate + pedal
        box(r, DARK, W, -8, 12, -1, 8, 13, 12);
        box(r, PAINT, ydk, -6, 13, 6, 6, 18, 11);               // dash housing
        // wheels (big drive wheels front, small steer wheels rear)
        for (int s = -1; s <= 1; s += 2) {
            wheel(r, 10.5f * s, 5.5f, 7, 5.5f, 5, spin, 0, s, 0xFFB0B4BA);
            wheel(r, 8f * s, 4.2f, -15, 4.2f, 4, spin * 1.3f, steer * 0.6f, s, 0xFFB0B4BA);
            box(r, PAINT, yel, 9.5f * s, 9.5f, 2.5f, 12.5f * s, 11f, 11.5f); // mudguards
            box(r, PAINT, yel, 9.5f * s, 11, 2.5f, 10.4f * s, 12.5f, 11.5f);
        }
        // seat
        box(r, SEAT, W, -4.5f, 13, -9.5f, 4.5f, 16.5f, -2);
        box(r, SEAT, W, -4.5f, 16.5f, -11, 4.5f, 26, -9.5f);
        // overhead guard
        for (int sx = -1; sx <= 1; sx += 2) {
            box(r, DARK, W, 7.2f * sx, 12, 9.5f, 8.8f * sx, 42, 11);
            box(r, DARK, W, 7.2f * sx, 18, -13, 8.8f * sx, 38, -11.5f);
        }
        box(r, DARK, W, -9, 42, -13, 9, 43.4f, 11);
        for (int i = 0; i < 6; i++) box(r, DARK, W, -8.5f, 43.4f, -12 + i * 4, 8.5f, 44.2f, -11 + i * 4);
        box(r, YELLOW, W, -9, 38, -13, 9, 38.8f, -11.4f);
        lamp(r, 0xFFFFA020, -1.2f, 44.2f, -2, 1.2f, 46.6f, 0.4f);   // beacon
        // steering wheel + column
        r.push().translate(0, 20, 4).rotate(0, -50, 0, 0, 0).rotate(2, -steer * 90, 0, 0, 0);
        cyl(r, DARK, W, 2, 0, 0, 0, 3.2f, 0.7f, 12);
        box(r, DARK, W, -2.8f, -0.4f, 0.1f, 2.8f, 0.4f, 0.8f);
        r.pop();
        // mast (outer fixed rails, inner moving rails)
        for (int sx = -1; sx <= 1; sx += 2) {
            box(r, DARK, W, 5 * sx, 2, 13.5f, 7.6f * sx, 46, 17.5f);
            box(r, STEEL, 0xFF9AA0A8, 5.4f * sx, h * 0.5f + 4, 17.5f, 7.2f * sx, h * 0.5f + 50, 19.5f);
        }
        box(r, DARK, W, -8, 44, 13.5f, 8, 47, 18.5f);
        box(r, DARK, W, -8, 14, 13.5f, 8, 16, 18.5f);
        // hydraulic ram + chains
        cyl(r, CHROME, W, 1, 0, 25, 15.5f, 1.2f, 40, 8);
        box(r, CHROME, 0xFF707880, -4.5f, 6 + h * 0.5f, 19.7f, -4.1f, 46 + h * 0.5f, 20.1f);
        box(r, CHROME, 0xFF707880, 4.1f, 6 + h * 0.5f, 19.7f, 4.5f, 46 + h * 0.5f, 20.1f);
        // carriage + tines
        box(r, DARK, W, -9, h + 1, 19.5f, 9, h + 14, 21.5f);
        box(r, STEEL, 0xFF707880, -9, h + 12, 19.5f, 9, h + 14, 22.5f);
        for (int sx = -1; sx <= 1; sx += 2) {
            box(r, STEEL, 0xFFB0B4BA, 3.2f * sx, h + 1, 21.5f, 6.4f * sx, h + 2.8f, 44);
            box(r, STEEL, 0xFFB0B4BA, 3.2f * sx, h + 1, 21.5f, 6.4f * sx, h + 10, 23.3f);
            box(r, STEEL, 0xFFB0B4BA, 3.2f * sx, h + 1, 40, 6.4f * sx, h + 1.9f, 46);
        }
        carried(v, r, h);
        if (v.level().isNight() && v.flag(VehicleBase.F_ENGINE)) {
            lamp(r, 0xFFFFF4C8, -7, 36, 11.2f, -5, 38, 12f); lamp(r, 0xFFFFF4C8, 5, 36, 11.2f, 7, 38, 12f);
            beam(r, -6, 37, 12f, 60, 12); beam(r, 6, 37, 12f, 60, 12);
        }
    }

    /** what the open vault shows */
    private static void cashStacks(RenderCtx r) {
        for (int i = 0; i < 5; i++) {
            float cx = -12 + (i % 3) * 11, cy = 19.5f + (i / 3) * 6;
            box(r, PAINT, 0xFF4C9A55, cx - 4, cy, -40, cx + 4, cy + 5f, -30);
            box(r, PAINT, 0xFFC9C28A, cx - 0.8f, cy, -40.1f, cx + 0.8f, cy + 5.1f, -29.9f);
        }
    }

    static void cashTruck(CashTruck v, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, v.prevWheelAngle, v.wheelAngle), steer = Mth.lerp(pt, v.prevSteerVis, v.steerVis);
        float door = Mth.lerp(pt, v.prevDoorProg, v.doorProg);
        int navy = 0xFF2B3A5C, nvd = 0xFF1C2742;
        Mesh m = VehicleMeshes.trucks();
        if (m != null) {
            boolean far = VehicleMeshes.far(r), lit = v.level().isNight() && v.flag(VehicleBase.F_ENGINE);
            VehicleMeshes.body(r, m, "cash", W, lit, false);
            for (int s = -1; s <= 1; s += 2) {
                VehicleMeshes.wheel(r, "wheel_truck", 8.4f, 17 * s, 7.5f, 29, 7.5f, spin, steer, s, false);
                // the two rear axles stand a wheel apart: closer, each tyre hid the other one's rim
                VehicleMeshes.wheel(r, "wheel_truck", 8.4f, 17 * s, 7.2f, -29.4f, 7.2f, spin, 0, s, false);
                VehicleMeshes.wheel(r, "wheel_truck", 8.4f, 17 * s, 7.2f, -14.6f, 7.2f, spin, 0, s, false);
                r.push().translate(17.5f * s, 0, -46).rotate(1, -s * door * 112f, 0, 0, 0);
                MeshDraw.part(r, m, far, s > 0 ? "cash_doorl" : "cash_doorr");
                r.pop();
            }
            if (door > 0.15f) cashStacks(r);
            lamp(r, 0xFFFFA020, -4, 51, -20, 4, 54, -14);
            if (lit) { beam(r, -13, 16, 48.5f, 80, 15); beam(r, 13, 16, 48.5f, 80, 15); }
            return;
        }
        box(r, DARK, W, -14, 5, -44, 14, 9, 44);
        cyl(r, STEEL, 0xFF505660, 0, 0, 8, 29, 1.6f, 30, 8);
        cyl(r, STEEL, 0xFF505660, 0, 0, 8, -27, 1.6f, 30, 8);
        for (int s = -1; s <= 1; s += 2) {
            wheel(r, 17 * s, 8, 29, 8, 6, spin, steer, s, 0xFFB8BCC2);
            wheel(r, 17 * s, 8, -27, 8, 6, spin, 0, s, 0xFFB8BCC2);
            wheel(r, 17 * s, 8, -17, 8, 6, spin, 0, s, 0xFFB8BCC2);
            // arches
            box(r, ARMOR, W, 14.5f * s, 15.6f, 19, 20.2f * s, 18, 39);
            box(r, ARMOR, W, 14.5f * s, 15.6f, -37, 20.2f * s, 18, -7);
            // armored side of the cargo box
            box(r, ARMOR, W, 17 * s, 18, -46, 20 * s, 50, 6);
            box(r, ARMOR, W, 17 * s, 8, -46, 20 * s, 15.6f, -37);
            box(r, ARMOR, W, 17 * s, 8, -7, 20 * s, 15.6f, 19);
            box(r, GOLD, W, 20 * s, 31, -44, 20.4f * s, 34, 4);
            // emblem
            box(r, SHIELD, W, 20 * s, 36, -28, 20.5f * s, 48, -16);
            box(r, DARK, W, 20 * s, 17, -46, 20.4f * s, 19, 6);
            // cab doors + glass
            box(r, PAINT, navy, 17 * s, 8, 7, 19.4f * s, 36, 40);
            box(r, GOLD, W, 19.4f * s, 24, 7, 19.7f * s, 26, 40);
            box(r, DARK, W, 19.4f * s, 8, 24, 19.6f * s, 36, 24.6f);
            glass(r, 0xFF223244, 2, 19.5f * s, 28, 12, 19.9f * s, 36, 22);
            glass(r, 0xFF223244, 1, 19.5f * s, 28, 26, 19.9f * s, 36, 34);
            box(r, CHROME, W, 19.6f * s, 23, 9, 20.1f * s, 24, 12);
            box(r, DARK, W, 19.4f * s, 31, 38, 21.5f * s, 34, 39);  // mirror stalk
            box(r, DARK, W, 20.5f * s, 28, 38, 23 * s, 38, 40);
            lamp(r, 0xFFFFF4C8, 11 * s, 15, 46.6f, 16 * s, 19, 47.4f);
            lamp(r, 0xFFE02020, 13 * s, 19, -46.6f, 17 * s, 25, -45.8f);
        }
        // cab shell
        box(r, PAINT, navy, -17, 8, 40, 17, 22, 48);                    // hood/nose
        box(r, PAINT, nvd, -17, 22, 36, 17, 25, 47);
        box(r, GRILLE, W, -11, 10, 47.4f, 11, 19, 48);
        box(r, STEEL, 0xFF70757D, -18, 7, 47, 18, 12, 52);              // bull bar
        box(r, STEEL, 0xFF70757D, -16, 12, 49.5f, -14, 24, 51.5f); box(r, STEEL, 0xFF70757D, 14, 12, 49.5f, 16, 24, 51.5f);
        box(r, PAINT, navy, -17, 36, 6, 17, 40, 36);                    // cab roof
        r.push().rotate(0, -20, 0, 36, 36);
        glass(r, 0xFF223244, 2, -15.5f, 24, 35.3f, 15.5f, 36.4f, 36.5f);
        r.pop();
        box(r, PAINT, nvd, -17, 22, 36, 17, 25, 40);
        box(r, DARK, W, -16, 14, 8, 16, 24, 12);                       // cab interior dash
        box(r, DARK, W, -2, 8, 8, 2, 12, 34);
        for (int s = -1; s <= 1; s += 2) {
            box(r, SEAT, W, 6.4f * s - 4.5f, 8, 15, 6.4f * s + 4.5f, 14, 27);
            box(r, SEAT, W, 6.4f * s - 4.5f, 14, 13, 6.4f * s + 4.5f, 26, 15);
        }
        r.push().translate(7, 28, 30).rotate(0, -55, 0, 0, 0).rotate(2, -steer * 70, 0, 0, 0);
        cyl(r, DARK, W, 2, 0, 0, 0, 3.2f, 0.7f, 12);
        r.pop();
        // roof beacon + rack
        box(r, DARK, W, -15, 50, -44, 15, 51, 2);
        lamp(r, 0xFFFFA020, -4, 51, -20, 4, 54, -14);
        box(r, STEEL, 0xFF3A3E44, -2, 50, 8, 2, 52, 30);
        // cargo box (armored vault): front wall, roof, back
        box(r, ARMOR, W, -17, 18, 2, 17, 50, 6);
        box(r, ARMOR, W, -20, 48, -46, 20, 51, 6);
        box(r, STEEL, 0xFF4A4F57, -17, 8, -46, 17, 18, 6);              // under-floor
        box(r, ARMOR, W, -17, 8, 5, 17, 20, 8);
        // rivet bands
        box(r, DARK, W, -20.2f, 49, -45, 20.2f, 49.6f, 5);
        // rear vault: floor, interior, doors
        boolean open = door > 0.15f;
        box(r, DARK, W, -17, 18, -46, 17, 19.5f, 2);
        if (open) {
            box(r, CARBON, W, -17, 19.5f, -45, 17, 48, -44);
            cashStacks(r);
        } else {
            box(r, CARBON, W, -17, 19.5f, -45.5f, 17, 48, -44);
        }
        // door leaves hinged at the corners
        for (int s = -1; s <= 1; s += 2) {
            r.push().translate(17.5f * s, 0, -46).rotate(1, (s > 0 ? -1 : 1) * door * 112f, 0, 0, 0);
            box(r, ARMOR, W, s > 0 ? -17f : 0.5f, 19, -2.4f, s > 0 ? -0.5f : 17f, 49, 0);
            box(r, GOLD, W, s > 0 ? -17f : 0.5f, 33, -2.6f, s > 0 ? -0.5f : 17f, 35.5f, -2.3f);
            r.pop();
        }
        // reinforcement + lock plates on the rear (visible when closed)
        if (door < 0.5f) {
            box(r, STEEL, 0xFF2A2E34, -1, 25, -48.7f, 1, 42, -48.2f);
            box(r, CHROME, W, -3, 32, -49.2f, 3, 35, -48.6f);
            box(r, WARN, W, -16, 20, -48.8f, -4, 23, -48.3f);
            box(r, WARN, W, 4, 20, -48.8f, 16, 23, -48.3f);
        }
        if (v.level().isNight() && v.flag(VehicleBase.F_ENGINE)) { beam(r, -13, 16, 48, 80, 15); beam(r, 13, 16, 48, 80, 15); }
    }

    private static final float[] AXLES = {37, 13, -13, -37};

    private static void muzzle(RenderCtx r) {
        lamp(r, 0xFFFFD060, -1.6f, 39.1f, 38, 1.6f, 42.3f, 44.5f);
        lamp(r, 0xFFFF8020, -0.8f, 39.9f, 44, 0.8f, 41.5f, 50);
    }

    static void apc(Apc v, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, v.prevWheelAngle, v.wheelAngle), steer = Mth.lerp(pt, v.prevSteerVis, v.steerVis);
        float tyaw = Mth.lerp(pt, v.prevTurretYaw, v.turretYaw), gp = Mth.lerp(pt, v.prevGunPitch, v.gunPitch);
        float rec = Mth.lerp(pt, v.prevRecoil, v.recoil);
        String mid = v.modelId();
        boolean east = "carrier_e".equals(mid) || mid.endsWith("_e") || net.indcomplex.factions.Sides.bloc(v.faction()) < 0;
        Mesh fm = !mid.isEmpty() ? MeshDraw.pick("fleet_" + mid) : null;
        if (fm == null) fm = MeshDraw.pick(east ? "fleet_carrier_e" : "fleet_apc");
        if (fm != null) {
            boolean far = VehicleMeshes.far(r);
            boolean tracked = "ifv_w".equals(mid) || "ifv_e".equals(mid) || "shorad_e".equals(mid);
            boolean mrap = "mrap_w".equals(mid) || "mrap_e".equals(mid);
            r.push().scale(1f / v.modelScale());
            MeshDraw.part(r, fm, far, "body");
            if (tracked) {
                float[] wz = {30f, 18f, 6f, -6f, -18f, -30f};
                for (int s = -1; s <= 1; s += 2) {
                    for (float z : wz) { r.push().translate(s * 19f, 7.5f, z).rotate(0, spin, 0, 0, 0); MeshDraw.part(r, fm, far, "road"); r.pop(); }
                    r.push().translate(s * 19f, 11f, 38f).rotate(0, spin, 0, 0, 0); MeshDraw.part(r, fm, far, "sprocket"); r.pop();
                    r.push().translate(s * 19f, 11f, -38f).rotate(0, spin, 0, 0, 0); MeshDraw.part(r, fm, far, "idler"); r.pop();
                }
            } else {
                float[] ax = mrap ? new float[]{24f, -22f} : (east ? new float[]{41f, 19.6f, -8f, -30f} : new float[]{34f, 14.5f, -11.5f, -31f});
                float wx = mrap ? 17f : (east ? 18.4f : 18f), wy = mrap ? 9.5f : (east ? 9.6f : 9.4f);
                for (int s = -1; s <= 1; s += 2) for (int i = 0; i < ax.length; i++) {
                    r.push().translate(s * wx, wy, ax[i]);
                    if (i == 0 || (!mrap && i < 2)) r.rotate(1, steer * 0.8f, 0, 0, 0);
                    if (s < 0) r.rotate(1, 180f, 0, 0, 0);
                    r.rotate(0, s < 0 ? -spin : spin, 0, 0, 0);
                    MeshDraw.part(r, fm, far, "wheel");
                    r.pop();
                }
            }
            float ty = tracked ? 32f : mrap ? 36f : (east ? 36f : 38.8f);
            float tz = tracked ? -4f : mrap ? -2f : (east ? 11f : -17f);
            float tx = (!tracked && !mrap && !east && (mid.isEmpty() || "apc".equals(mid))) ? -4f : 0f;
            r.push().translate(tx, ty, tz).rotate(1, -tyaw, 0, 0, 0);
            MeshDraw.part(r, fm, far, "turret");
            r.push().translate(0f, east ? 4.6f : 7.0f, east ? 6f : 2f).rotate(0, gp, 0, 0, 0).translate(0, 0, -rec * 3f);
            MeshDraw.part(r, fm, far, "gun");
            MeshDraw.part(r, fm, far, "pod");
            MeshDraw.part(r, fm, far, "missile");
            MeshDraw.part(r, fm, far, "ram");
            r.pop();
            r.pop();
            r.pop();
            return;
        }
        box(r, DARK, W, -17, 7, -46, 17, 11, 46);
        for (float z : new float[]{37, 13, -13, -37}) cyl(r, STEEL, 0xFF505660, 0, 0, 7.5f, z, 1.6f, 38, 8);
        float[] zs = {37, 13, -13, -37};
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < 4; i++) wheel(r, 22 * s, 7.5f, zs[i], 7.5f, 5.5f, spin, i < 2 ? steer * 0.8f : 0, s, 0xFF9AA0A6);
            // side armour skirts between wheels, fenders
            box(r, CAMO, W, 18.5f * s, 13, 28, 23 * s, 17, 46);
            box(r, CAMO, W, 18.5f * s, 13, -46, 23 * s, 17, -6);
            box(r, CAMO, W, 18.5f * s, 13, -6, 23 * s, 17, 28);
            box(r, ARMOR, W, 18.5f * s, 17, -46, 20.5f * s, 30, -8);   // troop bay wall
            box(r, CAMO, W, 17.5f * s, 17, -8, 22 * s, 30, 28);          // main hull side
            box(r, CAMO, W, 17 * s, 17, 28, 20 * s, 24, 46);
            box(r, DARK, W, 17.8f * s, 21, 22, 22.2f * s, 22.2f, 26);   // vision slit
            glass(r, 0xFF223244, 1, 17.9f * s, 22, 24, 22.3f * s, 26, 30);
            // troop benches + hatches
            box(r, SEAT, W, 6 * s, 9, -42, 15 * s, 12, -12);
            box(r, SEAT, W, 15 * s, 12, -42, 17 * s, 20, -12);
            box(r, STEEL, 0xFF3A3E44, 10 * s, 9, 20, 14 * s, 14, 28);
            lamp(r, 0xFFFFF0C0, 12 * s, 18, 46.4f, 16 * s, 22, 47.2f);
            lamp(r, 0xFFE02020, 14 * s, 17, -46.7f, 17 * s, 21, -46f);
            // tool boxes on fenders
            box(r, ARMOR, W, 21 * s, 17, -30, 24 * s, 21, -12);
        }
        // bay floor, rear ramp, front glacis, engine deck
        box(r, DARK, W, -18.5f, 8, -46, 18.5f, 10, -8);
        box(r, ARMOR, W, -19, 10, -47, 19, 26, -45.5f);
        glass(r, 0xFF223244, 1, -4, 18, -47.2f, 4, 22, -46.9f);
        box(r, CAMO, W, -19, 17, -8, 19, 30, -6);                          // bay front bulkhead
        box(r, CAMO, W, -17.5f, 28, -8, 17.5f, 31, 27);                    // roof deck
        box(r, ARMOR, W, -10, 31, -6, 10, 32, 8);                          // turret ring plate
        r.push().rotate(0, 24, 0, 24, 28);
        box(r, CAMO, W, -18, 20, 27, 18, 24.5f, 43.5f);                    // sloped glacis
        r.pop();
        box(r, CAMO, W, -18.5f, 14, 40, 18.5f, 24, 46.5f);
        box(r, ARMOR, W, -19, 11, 44, 19, 15, 47.5f);                      // bumper
        box(r, GRILLE, W, -9, 22.5f, -5.6f, 9, 29.5f, -4.8f);
        // driver hatch + windscreen
        box(r, ARMOR, W, 3, 24, 36.5f, 11, 27.5f, 38);
        box(r, ARMOR, W, 3, 24, 43, 11, 27.5f, 44.5f);
        box(r, ARMOR, W, 3, 24, 38, 4.5f, 27.5f, 43);
        box(r, ARMOR, W, 9.5f, 24, 38, 11, 27.5f, 43);
        box(r, DARK, W, 4.5f, 17, 38, 9.5f, 24.2f, 43);
        box(r, SEAT, W, 4.5f, 9, 37, 9.5f, 14, 44);
        box(r, SEAT, W, 4.5f, 14, 44, 9.5f, 22, 45.5f);
        box(r, STEEL, 0xFF303338, -12, 24, 30, -3, 25.5f, 40);
        // antenna
        cyl(r, STEEL, 0xFF202226, 1, -15, 44, -26, 0.4f, 28, 4);
        // turret mount: ring + shield + gun rotate with the gunner
        r.push().translate(0, 0, 3).rotate(1, -tyaw, 0, 0, 0);
        cyl(r, STEEL, 0xFF5A5F66, 1, 0, 32.6f, 0, 8.5f, 2.2f, 14);
        box(r, ARMOR, W, -9.5f, 33, 7, 9.5f, 46, 8.8f);                    // gun shield
        box(r, CAMO, W, -9.5f, 46, 5.8f, 9.5f, 47, 8.8f);
        box(r, DARK, W, -2.2f, 38, 8.8f, 2.2f, 43, 10);                    // cradle
        box(r, STEEL, 0xFF70757D, -1.8f, 39, 3, 1.8f, 42.5f, 8);
        r.push().rotate(0, gp, 0, 40.5f, 9);
        float back = rec * 3f;
        box(r, DARK, W, -1.5f, 39.2f, 7 - back, 1.5f, 42.2f, 20 - back);
        cyl(r, STEEL, 0xFF3A3E44, 2, 0, 40.7f, 28 - back, 1.0f, 18, 8);
        box(r, STEEL, 0xFF202226, -1.4f, 39.3f, 36.5f - back, 1.4f, 42.1f, 38 - back);
        box(r, YELLOW, W, -3, 41.5f, 12, -2, 43, 15);                      // ammo box
        if (v.flag(VehicleBase.F_FIRE)) {
            muzzle(r);
        }
        r.pop();
        r.pop();
        if (v.level().isNight() && v.flag(VehicleBase.F_ENGINE)) { beam(r, -13, 20, 47.5f, 80, 14); beam(r, 13, 20, 47.5f, 80, 14); }
    }
}
