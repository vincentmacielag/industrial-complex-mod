/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.rides.client;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.VehicleMeshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.rides.CoasterCar;
import net.indcomplex.rides.JetSki;
import net.indcomplex.rides.RaceCar;
import net.indcomplex.rides.RideBike;
import net.minecraft.util.Mth;

/** The ride models in pixels (x left, y up, z forward, 16 to a block). */
final class RideModels {
    private RideModels() {}

    private static final String PAINT = "paint_white", DARK = "paint_dark", CHROME = "chrome", STEEL = "steel_bare", CARBON = "carbon",
            RUBBER = "rubber_black", IRON = "cast_iron", TIRE = "indcomplex:block/vehicle/tire", SEAT = "indcomplex:block/vehicle/seat";
    private static final int WHITE = 0xFFFFFFFF;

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
    /** a round bar between two points of the side view (same x) */
    private static void bar(RenderCtx r, String spr, int tint, float x, float y0, float z0, float y1, float z1, float rad) {
        float dy = y1 - y0, dz = z1 - z0, len = Mth.sqrt(dy * dy + dz * dz);
        float deg = (float) Math.toDegrees(Math.atan2(-dy, dz));
        float my = (y0 + y1) / 2, mz = (z0 + z1) / 2;
        r.push().rotate(0, deg, 0, my, mz);
        cyl(r, spr, tint, 2, x, my, mz, rad, len, 8);
        r.pop();
    }

    private static void wheel(RenderCtx r, float x, float y, float z, float rad, float w, float spin, float steer, int hub, boolean knobs) {
        r.push().translate(x, y, z);
        r.rotate(1, steer, 0, 0, 0);
        r.rotate(0, spin, 0, 0, 0);
        cyl(r, TIRE, WHITE, 0, 0, 0, 0, rad, w, 18);
        cyl(r, CHROME, hub, 0, 0, 0, 0, rad * 0.62f, w + 0.15f, 14);
        cyl(r, RUBBER, 0xFF303236, 0, 0, 0, 0, rad * 0.50f, w + 0.25f, 14);
        for (int i = 0; i < 6; i++) {
            r.push().rotate(0, i * 60f, 0, 0, 0);
            box(r, STEEL, 0xFFC8CCD2, -w / 2 - 0.2f, 0, -0.2f, w / 2 + 0.2f, rad * 0.55f, 0.2f);
            r.pop();
        }
        cyl(r, STEEL, 0xFF50565E, 0, 0, 0, 0, rad * 0.16f, w + 1.4f, 8);
        if (knobs) for (int i = 0; i < 14; i++) {
            r.push().rotate(0, i * 360f / 14, 0, 0, 0);
            box(r, RUBBER, WHITE, -w / 2 - 0.1f, rad - 0.3f, -0.35f, w / 2 + 0.1f, rad + 0.55f, 0.35f);
            r.pop();
        }
        r.pop();
    }

    /** Motorcycle and dirt bike from tools/mesh/rides.py: same wheel, fork and wheelie pivots as the boxes. */
    private static void bikeMesh(RideBike k, RenderCtx r, float pt, Mesh m, String n, int paint, float wy, float yaw, float shake) {
        float spin = Mth.lerp(pt, k.prevWheelAngle, k.wheelAngle);
        boolean far = VehicleMeshes.far(r);
        r.push().rotate(0, -Mth.lerp(pt, k.prevWheelie, k.wheelie), 0, 0f, -10.5f);
        VehicleMeshes.turning(r, m, far, n + "_rear", 0, wy, -10.5f, spin, 0, 1);
        MeshDraw.part(r, m, far, n + "_body");
        MeshDraw.moved(r, m, far, n + "_engine", 0, shake, 0);
        MeshDraw.part(r, m, far, n + "_paint", paint, false);
        MeshDraw.part(r, m, far, n + "_trim");
        if (n.equals("moto")) {
            MeshDraw.part(r, m, far, "moto_head", WHITE, k.flag(net.indcomplex.vehicles.VehicleBase.F_ENGINE));
            MeshDraw.part(r, m, far, "moto_tail", 0xFFFF3020, false);
        }
        r.push().rotate(1, yaw, 0, 0, 8f);
        VehicleMeshes.turning(r, m, far, n + "_front", 0, wy, 11.5f, spin, 0, 1);
        MeshDraw.part(r, m, far, n + "_fork");
        MeshDraw.part(r, m, far, n + "_fender", paint, false);
        r.pop();
        r.pop();
        r.noTint();
    }

    static void motorcycle(RideBike k, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, k.prevWheelAngle, k.wheelAngle);
        float steer = Mth.lerp(pt, k.prevSteerVis, k.steerVis);
        float shake = k.visSpeed > 0.01f ? Mth.sin((k.tickCount + pt) * 3.3f) * 0.08f : 0;
        int paint = k.paintColor(0xFFB02028), trim = 0xFFE8E9EC, frame = 0xFF2A2E34;
        Mesh m = VehicleMeshes.rides();
        if (m != null) { bikeMesh(k, r, pt, m, "moto", paint, 5.5f, steer * 0.8f, shake); return; }
        r.push().rotate(0, -Mth.lerp(pt, k.prevWheelie, k.wheelie), 0, 0f, -10.5f);   // wheelie: about the back wheel's foot
        wheel(r, 0, 5.5f, -10.5f, 5.5f, 3.4f, spin, 0, 0xFFD8DCE2, false);
        // swingarm, frame and rear shocks
        for (float x : new float[]{-2.2f, 2.2f}) {
            bar(r, STEEL, 0xFF8A929C, x, 5.5f, -10.5f, 6.5f, -2.5f, 0.55f);
            bar(r, CHROME, 0xFFE0B030, x, 6.2f, -9.5f, 12f, -6.5f, 0.5f);
        }
        bar(r, STEEL, frame, 0, 6.5f, -3f, 14f, 6.5f, 0.9f);
        bar(r, STEEL, frame, 0, 11.5f, -10f, 11.5f, 0f, 0.8f);
        bar(r, STEEL, frame, 0, 5f, 3f, 13f, 6.5f, 0.7f);
        // engine: case, two cylinders with fins, exhaust
        r.push().translate(0, shake, 0);
        box(r, IRON, 0xFF8A9098, -2.6f, 3.2f, -3.4f, 2.6f, 7.4f, 3.4f);
        cyl(r, CHROME, 0xFFC0C6CE, 0, 0, 5.2f, -0.6f, 2.0f, 6.0f, 12);
        for (int c = 0; c < 2; c++) {
            r.push().rotate(0, c == 0 ? -20 : 22, 0, 7f, 0);
            float z = c == 0 ? 1.8f : -1.8f;
            box(r, IRON, 0xFF50565E, -2f, 7.2f, z - 1.4f, 2f, 10.6f, z + 1.4f);
            for (int i = 0; i < 4; i++) box(r, STEEL, 0xFFC0C6CE, -2.5f, 7.6f + i * 0.75f, z - 1.8f, 2.5f, 7.9f + i * 0.75f, z + 1.8f);
            r.pop();
        }
        r.pop();
        for (float y : new float[]{4.2f, 5.8f}) {
            bar(r, CHROME, 0xFFC8CCD2, -3.3f, y, 3.5f, y - 1.0f, -3f, 0.55f);
            cyl(r, CHROME, 0xFF9AA0A8, 2, -3.5f, y - 0.4f, -9f, 1.0f, 9f, 10);
        }
        // chain on the other side
        bar(r, STEEL, 0xFF4A4E54, 2.9f, 7.3f, -10.5f, 6.6f, -1.5f, 0.25f);
        bar(r, STEEL, 0xFF4A4E54, 2.9f, 3.7f, -10.5f, 4.2f, -1.5f, 0.25f);
        cyl(r, STEEL, 0xFFC0A050, 0, 2.9f, 5.5f, -10.5f, 1.9f, 0.5f, 12);
        // tank, seat, tail
        box(r, PAINT, paint, -3.2f, 11.2f, -1f, 3.2f, 14.6f, 6f);
        box(r, PAINT, paint, -2.4f, 14.6f, 0f, 2.4f, 15.6f, 5f);
        box(r, PAINT, trim, -3.3f, 12.4f, 0f, 3.3f, 13.2f, 5f);
        cyl(r, CHROME, 0xFFD8DCE2, 1, 0, 15.8f, 3f, 0.9f, 0.5f, 10);
        box(r, SEAT, WHITE, -2.4f, 11.2f, -10f, 2.4f, 12.8f, -1f);
        box(r, SEAT, WHITE, -2.2f, 12.8f, -10f, 2.2f, 13.5f, -6f);
        box(r, PAINT, paint, -2.2f, 10.4f, -14f, 2.2f, 12.6f, -10f);
        box(r, PAINT, 0xFFFF3020, -1.4f, 11f, -14.4f, 1.4f, 12.2f, -14f);
        box(r, PAINT, paint, -1.9f, 11.2f, -13.5f, 1.9f, 11.6f, -8f);
        both(r, PAINT, paint, 2.4f, 8.6f, -4f, 3.2f, 11.2f, 1f);
        // fairing
        both(r, PAINT, paint, 2.6f, 6.5f, 4f, 3.8f, 13f, 9f);
        both(r, PAINT, trim, 3.8f, 9f, 4.5f, 3.95f, 10f, 8.5f);
        box(r, PAINT, paint, -3.8f, 11.5f, 8.5f, 3.8f, 15.5f, 10.5f);
        box(r, CHROME, 0xFFFFF4C0, -1.6f, 12.4f, 10.5f, 1.6f, 14.4f, 11.1f);
        r.push().rotate(0, -28, 0, 15.5f, 9f);
        box(r, DARK, 0xFF6080A0, -2.8f, 15.4f, 8.6f, 2.8f, 19f, 9.2f);
        r.pop();
        // forks, front wheel, fender and handlebar all turn together
        r.push().rotate(1, steer * 0.8f, 0, 0, 8f);
        for (float x : new float[]{-2.3f, 2.3f}) bar(r, CHROME, 0xFFD8DCE2, x, 5.5f, 11.5f, 16.5f, 6.8f, 0.65f);
        wheel(r, 0, 5.5f, 11.5f, 5.5f, 2.6f, spin, 0, 0xFFD8DCE2, false);
        box(r, PAINT, paint, -1.8f, 11.3f, 9.4f, 1.8f, 12.1f, 14.2f);
        box(r, PAINT, paint, -1.8f, 10.2f, 14.2f, 1.8f, 11.6f, 15.4f);
        cyl(r, STEEL, 0xFF404650, 0, 0, 16.8f, 6.6f, 0.45f, 12f, 8);
        both(r, RUBBER, WHITE, 4.4f, 16.1f, 5.9f, 6.8f, 17.5f, 7.3f);
        both(r, STEEL, 0xFF707880, 4.6f, 17.2f, 6.4f, 5.0f, 19.2f, 6.8f);
        both(r, CHROME, 0xFFB8BEC6, 4.0f, 18.8f, 5.9f, 6.0f, 20.2f, 7.3f);
        r.pop();
        both(r, STEEL, 0xFF606870, 2.6f, 3.6f, -1f, 4.6f, 4.4f, 0.4f);   // foot pegs
        r.pop();
        r.noTint();
    }

    static void raceCar(RaceCar k, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, k.prevWheelAngle, k.wheelAngle);
        float steer = Mth.lerp(pt, k.prevSteerVis, k.steerVis);
        Mesh m = VehicleMeshes.rides();
        if (m != null) {
            boolean far = VehicleMeshes.far(r);
            MeshDraw.part(r, m, far, "race_body");
            MeshDraw.part(r, m, far, "race_tail", 0xFFFF2018, false);
            MeshDraw.spun(r, m, far, "race_wheel", 1, steer * 2.4f, 0, 0, 4f);
            for (int s = -1; s <= 1; s += 2) {
                VehicleMeshes.turning(r, m, far, "race_front", 13f * s, 5.5f, 15f, spin, steer, s);
                VehicleMeshes.turning(r, m, far, "race_rear", 13.2f * s, 6f, -13f, spin, 0, s);
            }
            r.noTint();
            return;
        }
        int paint = 0xFF1F5FC0, trim = 0xFFF0F0F0, accent = 0xFFE8C020;
        // floor, nose, tub and engine cover
        box(r, CARBON, 0xFF9098A0, -9f, 2f, -16f, 9f, 3f, 12f);
        box(r, PAINT, paint, -5f, 3f, -8f, 5f, 8f, 7f);
        box(r, PAINT, paint, -4f, 3f, 7f, 4f, 7.2f, 14f);
        box(r, PAINT, paint, -3f, 3f, 14f, 3f, 6f, 20f);
        box(r, PAINT, paint, -2f, 3f, 20f, 2f, 5f, 25f);
        box(r, PAINT, trim, -1f, 8f, 7f, 1f, 8.2f, 8f);
        box(r, PAINT, trim, -1f, 7.2f, 8f, 1f, 7.4f, 14f);
        box(r, PAINT, trim, -1f, 6f, 14f, 1f, 6.2f, 20f);
        // cockpit opening, seat back, steering wheel and halo
        box(r, DARK, WHITE, -3f, 7.9f, -7f, 3f, 8.15f, 3f);
        box(r, SEAT, WHITE, -2.8f, 8f, -8.4f, 2.8f, 12f, -6.8f);
        r.push().rotate(1, steer * 2.4f, 0, 0, 4f);
        box(r, RUBBER, WHITE, -2.4f, 8.6f, 3.4f, 2.4f, 10.6f, 4.4f);
        r.pop();
        both(r, CARBON, 0xFF404448, 4f, 8f, -7f, 4.9f, 13f, -6f);
        both(r, CARBON, 0xFF404448, 4f, 12f, -7f, 4.9f, 13f, 3f);
        box(r, CARBON, 0xFF404448, -4.9f, 12f, 3f, 4.9f, 13f, 4f);
        box(r, CARBON, 0xFF404448, -0.5f, 7.5f, 4f, 0.5f, 12.4f, 5f);
        // air box and shark fin behind the driver
        box(r, PAINT, paint, -3f, 8f, -15f, 3f, 14f, -8.4f);
        box(r, DARK, WHITE, -2.2f, 11.5f, -8.45f, 2.2f, 13.6f, -8.2f);
        box(r, PAINT, accent, -0.4f, 14f, -16f, 0.4f, 17f, -10f);
        box(r, PAINT, paint, -4f, 3f, -20f, 4f, 9f, -15f);
        // sidepods with intakes
        both(r, PAINT, paint, 5f, 3f, -12f, 10f, 7.6f, 3f);
        both(r, DARK, WHITE, 5.6f, 4f, 3f, 9.4f, 6.8f, 3.3f);
        both(r, PAINT, accent, 10f, 4.6f, -11f, 10.15f, 5.8f, 2f);
        both(r, PAINT, trim, 6f, 7.6f, -8f, 9f, 7.8f, -2f);
        // front wing
        box(r, CARBON, 0xFF606468, -15f, 1.8f, 23f, 15f, 2.8f, 27f);
        box(r, PAINT, trim, -15f, 2.8f, 22f, -3f, 3.6f, 24f);
        box(r, PAINT, trim, 3f, 2.8f, 22f, 15f, 3.6f, 24f);
        both(r, PAINT, accent, 15f, 1.8f, 21.5f, 15.8f, 6f, 27.5f);
        // rear wing on its two posts, with end plates and the rain light
        both(r, CARBON, 0xFF505458, 2f, 8f, -21f, 3f, 17f, -19f);
        box(r, PAINT, paint, -10f, 16.5f, -23.5f, 10f, 17.6f, -19f);
        box(r, PAINT, trim, -10f, 18.6f, -24.5f, 10f, 19.6f, -21.5f);
        both(r, PAINT, accent, 10f, 13f, -25f, 10.8f, 20.4f, -18.5f);
        box(r, PAINT, 0xFFFF2018, -1.2f, 6f, -20.5f, 1.2f, 7.6f, -20f);
        both(r, CHROME, 0xFFB8BEC6, 1.4f, 9f, -21.5f, 2.8f, 10.4f, -19f);
        // wishbones and pushrods out to the four open wheels
        for (float z : new float[]{15f, -13f}) {
            for (float y : new float[]{4f, 7f}) both(r, CARBON, 0xFF303438, 3.5f, y, z - 0.4f, 11f, y + 0.5f, z + 0.4f);
            both(r, CHROME, 0xFFA8AEB6, 6.5f, 5f, z - 0.3f, 7.1f, 7f, z + 0.3f);
        }
        wheel(r, 13f, 5.5f, 15f, 5.5f, 4.5f, spin, steer, 0xFFE0B030, false);
        wheel(r, -13f, 5.5f, 15f, 5.5f, 4.5f, spin, steer, 0xFFE0B030, false);
        wheel(r, 13.2f, 6f, -13f, 6f, 6f, spin, 0, 0xFFE0B030, false);
        wheel(r, -13.2f, 6f, -13f, 6f, 6f, spin, 0, 0xFFE0B030, false);
        r.noTint();
    }

    static void jetSki(JetSki k, RenderCtx r, float pt) {
        float steer = Mth.lerp(pt, k.prevSteerVis, k.steerVis);
        Mesh m = VehicleMeshes.rides();
        if (m != null) {
            boolean far = VehicleMeshes.far(r);
            MeshDraw.part(r, m, far, "ski_body");
            MeshDraw.spun(r, m, far, "ski_bar", 1, steer * 1.1f, 0, 0, 3.5f);
            r.noTint();
            return;
        }
        int paint = 0xFF18A0B8, white = 0xFFF2F4F6, dark = 0xFF282C32, accent = 0xFFE8561E;
        // hull: a keel, a wider chine and the deck, narrowing to the bow
        box(r, PAINT, dark, -5f, 0f, -16f, 5f, 2f, 10f);
        box(r, PAINT, white, -8f, 2f, -18f, 8f, 5.5f, 10f);
        box(r, PAINT, white, -6.5f, 2f, 10f, 6.5f, 5.5f, 16f);
        box(r, PAINT, white, -4f, 2.6f, 16f, 4f, 5.5f, 20f);
        box(r, PAINT, white, -2f, 3.4f, 20f, 2f, 5.5f, 22.5f);
        box(r, PAINT, dark, -8.3f, 4.6f, -18f, 8.3f, 5.4f, 10f);
        box(r, PAINT, paint, -7.4f, 5.5f, 5f, 7.4f, 7.5f, 11f);
        box(r, PAINT, paint, -5.6f, 5.5f, 11f, 5.6f, 7.2f, 16.5f);
        box(r, PAINT, paint, -3f, 5.5f, 16.5f, 3f, 6.6f, 20.5f);
        both(r, PAINT, accent, 4f, 7.5f, 5f, 5.4f, 7.8f, 11f);
        // foot wells with grip mats, raised side rails
        both(r, RUBBER, 0xFF505458, 3.6f, 5.5f, -14f, 6.4f, 5.8f, 4f);
        both(r, PAINT, paint, 6.4f, 5.5f, -16f, 8f, 7.6f, 5f);
        // the saddle housing and the two-up seat
        box(r, PAINT, paint, -3.4f, 5.5f, -13f, 3.4f, 9.5f, 3f);
        box(r, SEAT, WHITE, -3f, 9.5f, -13f, 3f, 11.2f, 0f);
        box(r, SEAT, WHITE, -2.6f, 11.2f, -12f, 2.6f, 11.8f, -7f);
        box(r, CHROME, 0xFFC8CCD2, -2.4f, 9.5f, -15f, 2.4f, 10.2f, -13f);       // grab rail
        // console, screen, handlebar
        box(r, PAINT, paint, -3.8f, 7f, 3f, 3.8f, 13f, 7f);
        box(r, PAINT, white, -2.6f, 9f, 7f, 2.6f, 11.6f, 9.5f);
        r.push().rotate(0, -30, 0, 13f, 6.5f);
        box(r, DARK, 0xFF6090B0, -2.8f, 13f, 6.2f, 2.8f, 16f, 6.8f);
        r.pop();
        r.push().rotate(1, steer * 1.1f, 0, 0, 3.5f);
        box(r, STEEL, 0xFF404650, -0.8f, 12f, 3f, 0.8f, 15f, 4.4f);
        cyl(r, STEEL, 0xFF404650, 0, 0, 15f, 3.5f, 0.5f, 11f, 8);
        both(r, RUBBER, WHITE, 4f, 14.3f, 2.8f, 6.6f, 15.7f, 4.2f);
        r.pop();
        both(r, CHROME, 0xFFD8DCE2, 3.8f, 12f, 7f, 5.6f, 13f, 7.6f);             // mirrors
        // jet nozzle and boarding step
        cyl(r, CHROME, 0xFF9098A0, 2, 0, 2.4f, -19f, 1.6f, 3f, 10);
        cyl(r, DARK, WHITE, 2, 0, 2.4f, -20.3f, 1.1f, 0.6f, 10);
        box(r, RUBBER, 0xFF505458, -6f, 4f, -21f, 6f, 4.8f, -18f);
        r.noTint();
    }

    /** y 1 is the top of the rails */
    static void coasterCar(CoasterCar c, RenderCtx r, float pt) {
        Mesh m = VehicleMeshes.rides();
        if (m != null) {
            boolean far = VehicleMeshes.far(r);
            MeshDraw.part(r, m, far, "coaster_body");
            MeshDraw.part(r, m, far, "coaster_lamp");
            r.noTint();
            return;
        }
        int paint = 0xFFD8341C, trim = 0xFFF0C020, frame = 0xFF303438;
        box(r, STEEL, frame, -6f, 3f, -8f, 6f, 5f, 8f);                                   // chassis
        for (float z : new float[]{-5.5f, 5.5f}) {
            cyl(r, STEEL, 0xFF8A929C, 0, 0, 3f, z, 0.5f, 13f, 8);
            for (float x : new float[]{-5f, 5f}) cyl(r, RUBBER, WHITE, 0, x, 3f, z, 2f, 1.6f, 12);
        }
        box(r, PAINT, paint, -7f, 5f, -8f, 7f, 7f, 8f);                                   // tub floor
        both(r, PAINT, paint, 5.4f, 7f, -8f, 7f, 11.5f, 5f);                             // sides
        both(r, PAINT, trim, 7f, 8.4f, -7f, 7.15f, 9.6f, 5f);
        box(r, PAINT, paint, -7f, 7f, 5f, 7f, 10.5f, 8f);                                 // nose
        box(r, PAINT, paint, -5.5f, 6f, 8f, 5.5f, 9.5f, 10f);
        box(r, PAINT, paint, -3.5f, 6f, 10f, 3.5f, 8.2f, 11.5f);
        box(r, PAINT, trim, -1f, 10.5f, 5f, 1f, 10.7f, 8f);
        box(r, PAINT, paint, -7f, 7f, -8f, 7f, 12f, -6f);                                 // back
        box(r, SEAT, WHITE, -4f, 7f, -6f, 4f, 8f, 0.5f);
        box(r, SEAT, WHITE, -4f, 8f, -6f, 4f, 15f, -4.6f);
        box(r, SEAT, WHITE, -2.6f, 15f, -6f, 2.6f, 17.5f, -4.8f);
        both(r, CHROME, 0xFFD0D4DA, 4.4f, 7f, 2f, 5.2f, 12f, 2.8f);                      // lap bar
        cyl(r, RUBBER, WHITE, 0, 0, 12f, 2.4f, 0.9f, 10.4f, 8);
        both(r, PAINT, 0xFFFFF4C0, 2f, 7f, 11.5f, 3.2f, 8f, 11.7f);                      // lamps
        r.noTint();
    }

    static void dirtBike(RideBike k, RenderCtx r, float pt) {
        float spin = Mth.lerp(pt, k.prevWheelAngle, k.wheelAngle);
        float steer = Mth.lerp(pt, k.prevSteerVis, k.steerVis);
        float shake = k.visSpeed > 0.01f ? Mth.sin((k.tickCount + pt) * 3.9f) * 0.12f : 0;
        int paint = k.paintColor(0xFFE87A18), trim = 0xFFF0F0F0, frame = 0xFF2F6AB0;
        Mesh m = VehicleMeshes.rides();
        if (m != null) { bikeMesh(k, r, pt, m, "dirt", paint, 6f, steer * 0.9f, shake); return; }
        r.push().rotate(0, -Mth.lerp(pt, k.prevWheelie, k.wheelie), 0, 0f, -10.5f);
        wheel(r, 0, 6f, -10.5f, 5.4f, 2.8f, spin, 0, 0xFF303438, true);
        for (float x : new float[]{-2f, 2f}) bar(r, STEEL, 0xFF8A929C, x, 6f, -10.5f, 8f, -2.5f, 0.55f);
        bar(r, CHROME, 0xFFE0C030, 0, 7f, -5f, 14f, -3f, 1.0f);              // single rear shock
        bar(r, STEEL, frame, 0, 8f, -2.5f, 16f, 5.5f, 0.8f);
        bar(r, STEEL, frame, 0, 14f, -8f, 14.5f, 3f, 0.7f);
        bar(r, STEEL, frame, 0, 6f, 3.5f, 15f, 5.8f, 0.65f);
        bar(r, STEEL, frame, 0, 6f, 3.5f, 7f, -3f, 0.65f);
        r.push().translate(0, shake, 0);
        box(r, IRON, 0xFF8A9098, -2.2f, 6.4f, -2.4f, 2.2f, 9.6f, 3.2f);
        cyl(r, CHROME, 0xFFC0C6CE, 0, 0, 8f, -0.2f, 1.7f, 5.2f, 12);
        box(r, IRON, 0xFF50565E, -1.8f, 9.6f, -0.6f, 1.8f, 12.8f, 2.6f);
        for (int i = 0; i < 4; i++) box(r, STEEL, 0xFFC0C6CE, -2.3f, 9.9f + i * 0.7f, -1f, 2.3f, 10.2f + i * 0.7f, 3f);
        r.pop();
        box(r, STEEL, 0xFF606870, -2.4f, 5.6f, -2f, 2.4f, 6.4f, 3.6f);       // skid plate
        bar(r, CHROME, 0xFF9098A0, -2.8f, 10f, 3f, 13f, -5f, 0.65f);         // high exhaust
        cyl(r, CHROME, 0xFFB8BEC6, 2, -3f, 13.4f, -9f, 1.2f, 8f, 10);
        bar(r, STEEL, 0xFF4A4E54, 2.4f, 8f, -10.5f, 9f, -1f, 0.25f);
        cyl(r, STEEL, 0xFFC0A050, 0, 2.4f, 6f, -10.5f, 1.8f, 0.5f, 12);
        // tank shrouds, long flat seat, number plates and high fenders
        box(r, PAINT, paint, -2.4f, 13.4f, 0f, 2.4f, 16.6f, 5.4f);
        both(r, PAINT, trim, 2.4f, 11.6f, 1.6f, 3.2f, 15f, 5.6f);
        box(r, SEAT, WHITE, -1.8f, 14.6f, -9.5f, 1.8f, 15.9f, 1f);
        both(r, PAINT, trim, 1.8f, 11.8f, -9f, 2.4f, 14.6f, -4f);
        box(r, PAINT, paint, -2.2f, 13.8f, -14.5f, 2.2f, 14.7f, -9f);
        r.push().rotate(0, 12, 0, 14f, -14.5f);
        box(r, PAINT, paint, -2f, 14f, -17f, 2f, 14.8f, -14.5f);
        r.pop();
        r.push().rotate(1, steer * 0.9f, 0, 0, 8f);
        for (float x : new float[]{-2f, 2f}) {
            bar(r, CHROME, 0xFFD8DCE2, x, 6f, 11.5f, 13f, 8.6f, 0.45f);
            bar(r, STEEL, 0xFFC8A030, x, 12f, 9f, 19f, 6.1f, 0.75f);
        }
        wheel(r, 0, 6f, 11.5f, 5.4f, 2.0f, spin, 0, 0xFF303438, true);
        box(r, PAINT, paint, -1.8f, 14.2f, 8.4f, 1.8f, 15f, 15.5f);          // high front fender
        box(r, PAINT, trim, -2.4f, 15.4f, 7.4f, 2.4f, 19f, 8.4f);            // number plate
        cyl(r, STEEL, 0xFF404650, 0, 0, 19.6f, 5.8f, 0.45f, 13f, 8);
        both(r, RUBBER, WHITE, 4.8f, 18.9f, 5.1f, 7.2f, 20.3f, 6.5f);
        both(r, PAINT, paint, 4.6f, 19f, 6.6f, 7.0f, 20.4f, 7.1f);           // hand guards
        r.pop();
        both(r, STEEL, 0xFF606870, 2.2f, 6.6f, -1.4f, 4.4f, 7.3f, 0f);
        r.pop();
        r.noTint();
    }
}
