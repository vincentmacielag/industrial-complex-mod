/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.special;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.util.Mth;

/**
 * Vehicle Assembly Line, 10 x 5 x 4 blocks (160 x 64 x 80 px, front = +z): a skid conveyor along x with the vehicle on it,
 * an overhead rail with a body hanger, two welding robots, wheel and door racks and a lift with the engine.
 * The job's progress builds the vehicle: frame, engine, body, doors and glass, wheels.
 * The vehicle is drawn in its own coordinates (x left, y up, z forward, wheels on y = 0); its nose points to +x of the line.
 */
public final class VehicleLineModel implements MachineModel {
    private static final float CX = 80, CY = 6, CZ = 44;   // where the vehicle stands: its local origin in line coordinates
    private static final int DARK_T = 0xFF202226, CHROME_T = 0xFFC8CCD2, INSIDE = 0xFF1B1E24, PANE = 0xC035505E;
    private static final String PAINT = "paint_white", CAMO = "indcomplex:block/vehicle/camo_olive",
            ARMOR = "indcomplex:block/vehicle/armor_plate", SEAT = "indcomplex:block/vehicle/seat", TIRE = "indcomplex:block/vehicle/tire";

    /** One vehicle outline. Sizes are the ones of the drivable models (client/traffic, client/vehicles). */
    private enum Kind {CAR, BOX, FORKLIFT, APC}

    private record Spec(String label, Kind kind, int paint, float s, float hl, float hw, float belt, float roofY,
                        float cabF, float roofF, float roofB, float cabB, float[] wheelZ, float wheelX, float rad, float wheelW,
                        float[][] doors, float engZ, float engY) {}

    private static final float[][] FOUR = {{-11.5f, -1.6f}, {-0.6f, 8.2f}};

    private static Spec spec(String id) {
        return switch (id) {
            case "car_hatchback" -> new Spec("HATCHBACK", Kind.CAR, 0xFFB3242B, 1.2f, 32, 14.8f, 14.5f, 24, 8, 4.5f, -22, -29,
                    new float[]{20.5f, -19}, 12.3f, 5.3f, 5, new float[][]{{-11.5f, -1.6f}, {-0.6f, 7.4f}}, 22, 12);
            case "car_pickup" -> new Spec("PICKUP", Kind.CAR, 0xFF2F6B3F, 1.05f, 43, 16.2f, 20, 32, 20, 12, -13, -15,
                    new float[]{28, -26}, 13.4f, 6.6f, 5.6f, new float[][]{{-12, 1}, {2, 18}}, 32, 15);
            case "car_van" -> new Spec("VAN", Kind.CAR, 0xFFE9EAEC, 1.1f, 42, 16, 19, 34, 24, 15, -40, -42,
                    new float[]{26, -26}, 13.2f, 6, 5.4f, new float[][]{{-18.5f, -1}, {1, 18}}, 33, 14);
            case "car_box_truck" -> new Spec("BOX TRUCK", Kind.BOX, 0xFF2A5FA8, 0.76f, 63, 19.5f, 28, 48, 62, 62, 36, 36,
                    new float[]{48, -34}, 16.5f, 8.3f, 7.5f, new float[][]{{39, 58}}, 50, 19);
            case "car_sports" -> new Spec("SPORTS CAR", Kind.CAR, 0xFFD6702A, 1.2f, 35, 15.2f, 12, 17.6f, 12, 0, -10, -18,
                    new float[]{22.5f, -22.5f}, 12.6f, 5.6f, 6.4f, new float[][]{{-13, 7}}, -20, 10);
            case "car_police" -> new Spec("POLICE CAR", Kind.CAR, 0xFFF2F2F2, 1.15f, 37.5f, 14.8f, 14.5f, 23, 9, 5, -11, -14.5f,
                    new float[]{24, -23}, 12.3f, 5.4f, 5, FOUR, 26, 12);
            case "pickup_truck" -> new Spec("PICKUP TRUCK", Kind.CAR, 0xFFA6ABB2, 1.1f, 40, 15.5f, 20, 36, 14, 12, -13, -15,
                    new float[]{22, -22}, 15.5f, 6.5f, 5, new float[][]{{-11, -1}, {1, 11}}, 27, 14);
            case "forklift" -> new Spec("FORKLIFT", Kind.FORKLIFT, 0xFFF0B820, 1.0f, 21, 9.5f, 12, 44, 11, 11, -13, -13,
                    new float[]{7, -15}, 10.5f, 5.5f, 5, new float[0][], -15, 12);
            case "apc" -> new Spec("APC", Kind.APC, 0xFF6B7048, 0.95f, 46, 22.5f, 17, 31, 28, 27, -46, -46,
                    new float[]{37, 13, -13, -37}, 22, 7.5f, 5.5f, new float[0][], -28, 15);
            // 042 airdef: below (the truck without and with what it carries)
            case "heavy_truck_chassis" -> new Spec("TRUCK CHASSIS", Kind.CAR, 0xFF5F6B45, 0.95f, 43, 16.2f, 20, 32, 20, 12, -13, -15,
                    new float[]{28, -26}, 13.4f, 6.6f, 5.6f, new float[][]{{-12, 1}, {2, 18}}, 32, 15);
            case "array_radar", "missile_battery" -> new Spec(id.equals("array_radar") ? "RADAR TRUCK" : "MISSILE TRUCK", Kind.BOX, 0xFF5F6B45, 0.76f, 63, 19.5f, 28, 48, 62, 62, 36, 36,
                    new float[]{48, -34}, 16.5f, 8.3f, 7.5f, new float[][]{{39, 58}}, 50, 19);
            default -> new Spec("SEDAN", Kind.CAR, 0xFF2A5FA8, 1.15f, 37.5f, 14.8f, 14.5f, 23, 9, 5, -11, -14.5f,
                    new float[]{24, -23}, 12.3f, 5.4f, 5, FOUR, 26, 12);
        };
    }

    private static Job job(MultiblockBlockEntity be) { return be instanceof ProductionMachineBlockEntity pm ? pm.job() : null; }
    private static float ins(float p, float a, float b) { return Mth.clamp((p - a) / (b - a), 0f, 1f); }
    private static float ease(float f) { return f * f * (3 - 2 * f); }

    // vehicle local -> line coordinates
    private static float wx(Spec v, float z) { return CX + z * v.s; }
    private static float wy(Spec v, float y) { return CY + y * v.s; }
    private static float wz(Spec v, float x) { return CZ - x * v.s; }

    private static void box(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(spr).tint(tint).box(x0, y0, z0, x1, y1, z1);
    }
    private static void cyl(RenderCtx r, String spr, int tint, int axis, float x, float y, float z, float rad, float len, int sides) {
        r.sprite(spr).tint(tint).cylinder(axis, x, y, z, rad, len, sides);
    }
    private static void metal(RenderCtx r, String spr, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(spr).noTint().box(x0, y0, z0, x1, y1, z1);
    }
    private static void lamp(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(PAINT).tint(tint).glow(true).box(x0, y0, z0, x1, y1, z1);
        r.glow(false);
    }
    private static int shade(int c, float f) {
        return 0xFF000000 | Math.min(255, (int) (((c >> 16) & 255) * f)) << 16 | Math.min(255, (int) (((c >> 8) & 255) * f)) << 8 | Math.min(255, (int) ((c & 255) * f));
    }

    /** The mesh of the frame being drawn (null = box drawing), set at the start of render: the render thread only. */
    private static Mesh mesh;
    private static boolean far;

    @Override public void render(MultiblockBlockEntity be, RenderCtx r, float pt) {
        boolean on = be.animActive();
        float t = be.animTime(pt), p = on ? be.animProgress(pt) : 0;
        Job j = job(be);
        Spec v = spec(j == null ? "car_sedan" : j.id());

        mesh = MeshDraw.pick("vline");
        far = mesh != null && MeshDraw.far(be.getBlockPos());
        if (mesh == null) {
            floor(r);
            conveyor(r, on ? t : 0);
        } else {
            MeshDraw.part(r, mesh, far, "body");
            float shift = ((on ? t : 0) * 0.5f) % 9;
            for (float x = 3 + shift; x < 154; x += 9) MeshDraw.moved(r, mesh, far, "lug", x, 0, 0);
        }
        skid(r, v);
        if (mesh == null) gantry(r);
        vehicle(r, v, p);
        hanger(r, v, p);
        wheelRack(r, v, p);
        doorRack(r, v, p);
        engineLift(r, v, p);
        float[] back = weldTarget(v, t, false), front = weldTarget(v, t, true);
        boolean weld = welding(on, p);
        arm(r, 108, 9, on ? back : null, weld);
        arm(r, 146, 73, on ? front : null, weld);
        station(r, v, j != null, on, p);
    }

    // ---------------------------------------------------------------------------------------------------- the line

    private static void floor(RenderCtx r) {
        metal(r, "concrete", 1, 0, 1, 159, 2, 79);
        metal(r, "warning_stripes", 2, 2, 70.5f, 130, 2.4f, 71.8f);
        metal(r, "warning_stripes", 2, 2, 16.2f, 100, 2.4f, 17.5f);
    }

    private static void conveyor(RenderCtx r, float t) {
        metal(r, "paint_dark", 3, 2, 21, 157, 3, 67);                                   // pit cover
        for (float x = 6; x < 156; x += 10) cyl(r, "steel_bare", 0xFFB0B6C0, 2, x, 3.2f, CZ, 0.8f, 44, 8);   // rollers
        float shift = (t * 0.5f) % 9;
        for (int side = 0; side < 2; side++) {
            float z = side == 0 ? 19 : 67;
            metal(r, "paint_yellow", 3, 2, z, 157, 3.6f, z + 2);
            for (float x = 3 + shift; x < 154; x += 9) metal(r, "paint_dark", x, 3.6f, z + 0.3f, x + 2.4f, 4.2f, z + 1.7f);   // chain lugs
        }
        metal(r, "paint_dark", 1.5f, 2, 19.5f, 3, 6, 68.5f);
        metal(r, "paint_dark", 157, 2, 19.5f, 158.5f, 6, 68.5f);
    }

    /** The sled under the vehicle: two runners and four posts that carry the frame. */
    private static void skid(RenderCtx r, Spec v) {
        float len = Math.min(72, v.hl * v.s * 1.5f), half = Math.min(9, v.hw * 0.55f) * v.s, top = wy(v, frameY(v)) - 0.05f;
        for (int s = -1; s <= 1; s += 2) {
            float z = CZ + s * half;
            metal(r, "paint_yellow", CX - len / 2, 4.1f, z - 1.5f, CX + len / 2, 5.6f, z + 1.5f);
            float a = Math.min(14, len * 0.28f);
            for (float x : new float[]{CX - a, CX + a}) metal(r, "paint_yellow", x - 1.2f, 5.6f, z - 1.1f, x + 1.2f, Math.max(5.7f, top), z + 1.1f);
        }
        for (float x : new float[]{CX - len / 2 + 3, CX + len / 2 - 3}) metal(r, "paint_dark", x - 1, 4.2f, CZ - half - 1.4f, x + 1, 5.4f, CZ + half + 1.4f);
    }

    private static void gantry(RenderCtx r) {
        for (float x : new float[]{6, 154}) {
            for (float z : new float[]{24, 64}) {
                metal(r, "paint_yellow", x - 1.8f, 2, z - 1.8f, x + 1.8f, 60.8f, z + 1.8f);
                metal(r, "paint_dark", x - 2.8f, 2, z - 2.8f, x + 2.8f, 3.4f, z + 2.8f);
            }
            metal(r, "paint_yellow", x - 2, 60.8f, 21.8f, x + 2, 63.8f, 66.2f);          // end cross beam
        }
        metal(r, "pipe_steel", 8, 59.4f, CZ - 2.4f, 152, 60.8f, CZ + 2.4f);             // I beam: top flange, web, bottom flange
        metal(r, "paint_dark", 8, 57.8f, CZ - 0.6f, 152, 59.4f, CZ + 0.6f);
        metal(r, "pipe_steel", 8, 56.6f, CZ - 2.4f, 152, 57.8f, CZ + 2.4f);
        for (float x : new float[]{8, 150}) metal(r, "paint_red", x, 55.6f, CZ - 2.8f, x + 2, 56.6f, CZ + 2.8f);
    }

    // ---------------------------------------------------------------------------------------------------- overhead hanger

    private static float lift(Spec v) { return Math.max(2, Math.min(22, 52 - wy(v, v.roofY))); }

    private static void hanger(RenderCtx r, Spec v, float p) {
        float down = ease(ins(p, 0.40f, 0.60f)), back = ease(ins(p, 0.61f, 0.70f));
        float held = wy(v, v.roofY) + lift(v) * (1 - down) + 0.6f;
        float y = Math.min(53.4f, Mth.lerp(back, held, 53.4f));
        float x = wx(v, (v.roofF + v.roofB) / 2);
        if (v.kind == Kind.BOX) x = wx(v, 4);
        if (v.kind == Kind.FORKLIFT) x = wx(v, -12);
        float span = v.kind == Kind.FORKLIFT ? 7 : v.kind == Kind.BOX ? 30 : Math.min(22, Math.max(7, (v.roofF - v.roofB) * v.s / 2));
        metal(r, "paint_red", x - 6, 54.4f, CZ - 3.4f, x + 6, 56.55f, CZ + 3.4f);          // trolley
        for (float dx : new float[]{-4, 4}) cyl(r, "chrome", 0xFFFFFFFF, 2, x + dx, 57.8f, CZ, 1.1f, 7.6f, 8);
        float half = v.hw * v.s + 2.2f;
        if (y < 53) metal(r, "pipe_steel", x - 0.6f, y + 1.8f, CZ - 0.6f, x + 0.6f, 54.4f, CZ + 0.6f);
        metal(r, "paint_yellow", x - span, y, CZ - 1.4f, x + span, y + 1.8f, CZ + 1.4f);    // spreader
        for (float dx : new float[]{-span + 1, span - 1}) {
            metal(r, "paint_yellow", x + dx - 1, y - 0.1f, CZ - half - 0.8f, x + dx + 1, y + 1.2f, CZ + half + 0.8f);
            // hooks reach down to the sill while the body hangs, and fold up after it is set down
            float low = Mth.lerp(back, held - (v.roofY - v.belt + 4) * v.s, y - 4);
            for (int s = -1; s <= 1; s += 2) {
                float z = CZ + s * half;
                metal(r, "paint_dark", x + dx - 0.7f, low, z - 0.7f, x + dx + 0.7f, y - 0.1f, z + 0.7f);
                metal(r, "paint_dark", x + dx - 0.6f, low, z - s * 2.6f, x + dx + 0.6f, low + 1.1f, z - s * 0.7f);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------- the vehicle

    private static float frameY(Spec v) { return v.kind == Kind.BOX ? 10.5f : v.kind == Kind.APC ? 7 : 4.2f; }

    private static void vehicle(RenderCtx r, Spec v, float p) {
        r.push().translate(CX, CY, CZ).rotate(1, 90, 0, 0, 0).scale(v.s);
        frame(r, v, p);
        float down = ease(ins(p, 0.40f, 0.60f));
        r.push().translate(0, lift(v) * (1 - down) / v.s, 0);
        switch (v.kind) {
            case CAR -> carBody(r, v);
            case BOX -> boxBody(r, v);
            case FORKLIFT -> forkBody(r, v);
            case APC -> apcBody(r, v);
        }
        r.pop();
        if (p >= 0.72f) finish(r, v, ease(ins(p, 0.72f, 0.80f)), p);
        wheels(r, v, p);
        r.pop();
        r.noTint();
    }

    private static void frame(RenderCtx r, Spec v, float p) {
        float y = frameY(v), top = y + (v.kind == Kind.BOX ? 3.9f : v.kind == Kind.APC ? 3.9f : 2.7f);
        float rx = v.kind == Kind.FORKLIFT ? 6 : v.kind == Kind.APC ? 14 : v.kind == Kind.BOX ? 11 : 8.4f;
        for (int i = 0; i < 2; i++) {                                                     // the two rails
            float f = ins(p, 0.02f + i * 0.03f, 0.07f + i * 0.03f);
            if (f <= 0) continue;
            float s = i == 0 ? 1 : -1, drop = (1 - ease(f)) * 16;
            box(r, "steel_bare", 0xFF8A919C, s * (rx - 1.6f), y + drop, -v.hl + 2.5f, s * (rx + 1.2f), top + drop, v.hl - 2.5f);
        }
        float span = 2 * v.hl - 10;
        for (int i = 0; i < 5; i++) {                                                     // cross members
            float f = ins(p, 0.09f + i * 0.014f, 0.12f + i * 0.014f);
            if (f <= 0) continue;
            float z = -v.hl + 5 + i * span / 4, drop = (1 - ease(f)) * 14;
            box(r, "paint_red", 0xFFFFFFFF, -rx + 1.6f, y + 0.4f + drop, z - 1.2f, rx - 1.6f, top - 0.3f + drop, z + 1.2f);
        }
        for (int i = 0; i < v.wheelZ.length; i++) {                                       // axles and hubs
            float f = ins(p, 0.16f + i * 0.012f, 0.19f + i * 0.012f);
            if (f <= 0) continue;
            float drop = (1 - ease(f)) * 12, len = 2 * (v.wheelX - v.wheelW / 2) - 0.4f;
            cyl(r, "chrome", 0xFFB8BEC8, 0, 0, v.rad + drop, v.wheelZ[i], 1.2f, len, 8);
            for (int s = -1; s <= 1; s += 2) cyl(r, "cast_iron", 0xFFFFFFFF, 0, s * (len / 2 - 1), v.rad + drop, v.wheelZ[i], v.rad * 0.45f, 1.6f, 10);
        }
    }

    private static void wheelShape(RenderCtx r, float rad, float w, int out) {
        if (mesh != null) {
            r.push();
            if (out < 0) r.rotate(1, 180, 0, 0, 0);
            r.pose.scale(w, rad, rad);
            MeshDraw.part(r, mesh, far, "wheel");
            r.pop();
            return;
        }
        r.sprite(TIRE).noTint().cylinder(0, 0, 0, 0, rad, w, 14);
        cyl(r, "chrome", CHROME_T, 0, out * w * 0.2f, 0, 0, rad * 0.56f, w * 0.75f, 10);
        cyl(r, "steel_bare", 0xFF50565E, 0, out * (w / 2 + 0.3f), 0, 0, rad * 0.22f, 0.7f, 8);
    }

    private static int wheelCount(Spec v) { return v.wheelZ.length * 2; }

    private static void wheels(RenderCtx r, Spec v, float p) {
        int n = wheelCount(v);
        for (int i = 0; i < n; i++) {
            float f = ease(ins(p, 0.80f + i * 0.16f / n, 0.80f + (i + 1) * 0.16f / n));
            if (f <= 0) continue;
            int s = i % 2 == 0 ? 1 : -1;
            boolean small = v.kind == Kind.FORKLIFT && i / 2 == 1;                    // the forklift steers on small rear wheels
            float x = small ? 8 : v.wheelX, rad = small ? 4.3f : v.rad;
            r.push().translate(s * (x + (1 - f) * 9), rad, v.wheelZ[i / 2]);
            wheelShape(r, rad, v.wheelW, s);
            r.pop();
        }
        r.noTint();
    }

    /** Car, van and pickup body without doors and glass: open door holes with the interior behind them. */
    private static void carBody(RenderCtx r, Spec v) {
        int col = v.paint, dk = shade(col, 0.72f);
        float hl = v.hl, hw = v.hw, belt = v.belt, in = hw - 2.6f, sill = 7f, arch = v.rad * 2 + 0.6f;
        float wf = v.wheelZ[0], wr = v.wheelZ[1], gap = v.rad + 1.4f;
        boolean bed = v.label.startsWith("PICKUP"), van = v.label.equals("VAN"), sports = v.label.equals("SPORTS CAR");
        if (sports) sill = 5;
        box(r, "paint_dark", 0xFFFFFFFF, -in + 0.3f, sill - 0.2f, -hl + 2, in - 0.3f, sill + 1.4f, hl - 2);       // floor pan
        for (int s = -1; s <= 1; s += 2) {
            // front and rear quarters with wheel arches
            box(r, PAINT, col, s * in, sill, wf + gap, s * hw, belt, hl);
            box(r, PAINT, col, s * in, Math.min(arch, belt - 1), wf - gap, s * hw, belt, wf + gap);
            box(r, PAINT, bed ? dk : col, s * in, sill, -hl, s * hw, belt, wr - gap);
            box(r, PAINT, bed ? dk : col, s * in, Math.min(arch, belt - 1), wr - gap, s * hw, belt, wr + gap);
            // body side between the arches: only where there is no door
            float z = wr + gap;
            for (float[] d : v.doors) {
                if (d[0] - z > 0.2f) box(r, PAINT, col, s * in, sill, z, s * hw, belt, d[0]);
                z = Math.max(z, d[1]);
            }
            if (wf - gap - z > 0.2f) box(r, PAINT, col, s * in, sill, z, s * hw, belt, wf - gap);
            box(r, "paint_dark", 0xFFFFFFFF, s * (in - 0.2f), sill - 1, wr + gap, s * (hw + 0.3f), sill, wf - gap);   // rocker
        }
        // hood, nose, bumpers, tail
        box(r, PAINT, col, -in, belt - 0.8f, v.cabF - 0.5f, in, belt + 1.2f, hl - 1);
        box(r, PAINT, col, -in, sill, hl - 2, in, belt - 0.8f, hl - 0.1f);
        box(r, "vent_grille", 0xFFFFFFFF, -in * 0.6f, sill + 2, hl - 0.1f, in * 0.6f, belt - 2, hl + 0.4f);
        box(r, PAINT, dk, -hw - 0.3f, sill - 1.4f, hl - 0.6f, hw + 0.3f, sill + 1.6f, hl + 1.2f);
        box(r, PAINT, dk, -hw - 0.3f, sill - 1.4f, -hl - 1.2f, hw + 0.3f, sill + 1.6f, -hl + 0.6f);
        box(r, PAINT, col, -in, sill, -hl + 0.1f, in, belt - 0.6f, -hl + 1.6f);
        // cabin: firewall, seats, pillars, roof
        box(r, PAINT, INSIDE, -in + 0.2f, sill + 1.4f, v.cabF - 1.4f, in - 0.2f, belt - 0.8f, v.cabF - 0.5f);
        float seatZ = (v.cabF + Math.max(v.cabB, -16)) / 2;
        for (int s = -1; s <= 1; s += 2) {
            box(r, SEAT, 0xFFFFFFFF, s * 2, sill + 1.4f, seatZ - 3, s * (in - 1), sill + 3.6f, seatZ + 3);
            box(r, SEAT, 0xFFFFFFFF, s * 2, sill + 3.6f, seatZ - 4.6f, s * (in - 1), Math.min(belt + 5, v.roofY - 1.6f), seatZ - 3);
        }
        box(r, PAINT, col, -in - 0.2f, v.roofY - 1.1f, v.roofB - 0.4f, in + 0.2f, v.roofY + 0.4f, v.roofF + 0.4f);
        for (int s = -1; s <= 1; s += 2) {
            pillar(r, col, s * (hw - 1.9f), belt, v.cabF, v.roofY - 1, v.roofF);
            pillar(r, col, s * (hw - 1.9f), belt, v.cabB, v.roofY - 1, v.roofB);
        }
        if (van) {                                                                      // closed cargo sides behind the doors
            for (int s = -1; s <= 1; s += 2) box(r, PAINT, col, s * in, belt, v.roofB, s * hw, v.roofY - 1.1f, v.doors[0][0]);
            box(r, PAINT, col, -in, belt, v.cabB, in, v.roofY - 1.1f, v.cabB + 1.4f);
        } else if (bed) {
            box(r, PAINT, dk, -in, belt - 0.6f, v.cabB - 1.6f, in, v.roofY - 1.1f, v.cabB - 0.4f);        // back wall of the cab
            box(r, PAINT, 0xFF1A1C20, -in + 0.1f, 11, -hl + 1.6f, in - 0.1f, 12, v.cabB - 1.6f);          // bed floor
            for (int s = -1; s <= 1; s += 2) {
                box(r, PAINT, dk, s * in, belt, -hl, s * hw, belt + 2.4f, v.cabB - 1.6f);
                box(r, "chrome", CHROME_T, s * (in - 0.2f), belt + 2.4f, -hl, s * (hw + 0.2f), belt + 3, v.cabB - 1.6f);
            }
            box(r, PAINT, dk, -in, 12, -hl - 0.2f, in, belt + 2.4f, -hl + 1.4f);                          // tailgate
        } else {
            box(r, PAINT, col, -in, belt - 0.6f, -hl + 1.6f, in, belt + (sports ? 0.8f : 2.2f), v.cabB + 0.4f);   // deck / trunk
            if (sports) {
                box(r, PAINT, dk, -in, belt + 2, -hl, in, belt + 2.8f, -hl + 5);
                for (int s = -1; s <= 1; s += 2) box(r, PAINT, dk, s * 8, belt + 0.8f, -hl + 1.4f, s * 9, belt + 2, -hl + 3.6f);
            }
        }
        if (v.label.equals("POLICE CAR")) {
            box(r, PAINT, 0xFF1A2A55, -in + 0.4f, belt + 1.2f, v.cabF + 1, in - 0.4f, belt + 1.5f, hl - 3);        // dark hood panel
            for (int s = -1; s <= 1; s += 2) box(r, PAINT, 0xFF1A2A55, s * (hw + 0.02f), sill + 1, wr + gap + 0.2f, s * (hw + 0.2f), belt - 0.6f, v.doors[0][0] - 0.2f);
        }
    }

    /** A leaning roof pillar from (y0, z0) at the belt line to (y1, z1) at the roof. */
    private static void pillar(RenderCtx r, int col, float x, float y0, float z0, float y1, float z1) {
        float len = (float) Math.hypot(y1 - y0, z1 - z0), ang = (float) Math.toDegrees(Math.atan2(z1 - z0, y1 - y0));
        r.push().rotate(0, ang, x, y0, z0);
        box(r, PAINT, col, x - 0.9f, y0, z0 - 0.9f, x + 0.9f, y0 + len, z0 + 0.9f);
        r.pop();
    }

    private static void boxBody(RenderCtx r, Spec v) {
        int col = v.paint, dk = shade(col, 0.7f);
        // cab
        box(r, PAINT, col, -19.3f, 14.6f, 36, 19.3f, 28, 62);
        box(r, PAINT, INSIDE, -16, 28, 37.4f, 16, 34, 50);
        box(r, PAINT, col, -19.3f, 28, 36, 19.3f, 46, 37.4f);
        for (int s = -1; s <= 1; s += 2) {
            box(r, PAINT, col, s * 17, 28, 37.4f, s * 19.3f, 46, 39);
            box(r, PAINT, col, s * 17, 28, 58, s * 19.3f, 46, 62);
            box(r, PAINT, col, s * 17, 44, 39, s * 19.3f, 46, 58);
        }
        box(r, PAINT, col, -19.7f, 46, 36.1f, 19.7f, 48.5f, 62.2f);
        box(r, "vent_grille", 0xFFFFFFFF, -13, 17, 62, 13, 26, 62.5f);
        box(r, "chrome", CHROME_T, -20, 11, 61.5f, 20, 15.5f, 64.2f);
        // cargo box with its ribs and roof bows
        box(r, PAINT, 0xFFEDEDEA, -19.5f, 15, -62, 19.5f, 55, 34);
        for (int s = -1; s <= 1; s += 2) {
            box(r, PAINT, col, s * 19.5f, 26, -61.8f, s * 19.75f, 32, 33.8f);
            for (int i = 0; i < 6; i++) box(r, "steel_bare", 0xFF9A9FA6, s * 19.75f, 15.2f, 30 - i * 16, s * 20, 54.8f, 30.8f - i * 16);
        }
        for (int i = 0; i < 6; i++) box(r, "steel_bare", 0xFFB4B8BE, -19, 55, 30 - i * 17, 19, 55.7f, 30.8f - i * 17);
        box(r, "steel_bare", 0xFFC4C8CE, -16, 18, -62.5f, 16, 53, -62);
        for (int i = 0; i < 11; i++) box(r, "paint_dark", 0xFF8A8E94, -16, 19 + i * 3, -62.8f, 16, 19.5f + i * 3, -62.5f);
        box(r, PAINT, dk, -19.7f, 14, -62.2f, 19.7f, 17, -61);
    }

    private static void forkBody(RenderCtx r, Spec v) {
        int yel = v.paint, ydk = 0xFFC08A10;
        box(r, PAINT, yel, -9.5f, 7, -21, 9.5f, 12, 14);
        box(r, PAINT, ydk, -9.5f, 12, -21, 9.5f, 20, -9);                          // counterweight
        box(r, "warning_stripes", 0xFFFFFFFF, -9.6f, 8, -21.4f, 9.6f, 11.5f, -21);
        box(r, PAINT, yel, -8, 12, -9, 8, 17, 0);                                  // engine hood
        box(r, "vent_grille", 0xFFFFFFFF, -6, 13, -21.6f, 6, 18, -21);
        box(r, "paint_dark", 0xFFFFFFFF, -8, 12, 0, 8, 13, 12);
        box(r, PAINT, ydk, -6, 13, 6, 6, 18, 11);                                  // dash
        box(r, SEAT, 0xFFFFFFFF, -4.5f, 17, -8.5f, 4.5f, 19.5f, -2);
        box(r, SEAT, 0xFFFFFFFF, -4.5f, 19.5f, -9, 4.5f, 27, -7.5f);
        for (int s = -1; s <= 1; s += 2) lamp(r, 0xFFE02020, s * 6.4f, 15, -21.3f, s * 8.6f, 17.4f, -21.05f);
    }

    private static void apcBody(RenderCtx r, Spec v) {
        box(r, "paint_dark", 0xFFFFFFFF, -17, 11, -45, 17, 13, 45);                 // belly
        for (int s = -1; s <= 1; s += 2) {
            box(r, CAMO, 0xFFFFFFFF, s * 18.5f, 16.5f, -46, s * 23, 18, 46);          // fender shelf over the wheels
            box(r, ARMOR, 0xFFFFFFFF, s * 17.5f, 18, -46, s * 20.5f, 30, -8);
            box(r, CAMO, 0xFFFFFFFF, s * 17.5f, 18, -8, s * 22, 30, 28);
            box(r, CAMO, 0xFFFFFFFF, s * 16.6f, 18, 28, s * 20, 24, 45);
            box(r, "paint_dark", 0xFFFFFFFF, s * 17.5f, 13, -44, s * 18.4f, 16.5f, 44);
        }
        box(r, CAMO, 0xFFFFFFFF, -17.4f, 28, -8, 17.4f, 31, 27);                    // roof deck
        box(r, CAMO, 0xFFFFFFFF, -17.4f, 24, -46, 17.4f, 29, -8.1f);                 // troop bay roof
        box(r, ARMOR, 0xFFFFFFFF, -10, 31, -6, 10, 32, 8);                           // turret ring
        r.push().rotate(0, 24, 0, 24, 28);
        box(r, CAMO, 0xFFFFFFFF, -16.5f, 20, 27, 16.5f, 24.5f, 43.5f);                // sloped glacis
        r.pop();
        box(r, CAMO, 0xFFFFFFFF, -16.5f, 14, 40, 16.5f, 23.6f, 46.3f);
        box(r, ARMOR, 0xFFFFFFFF, -19, 11.2f, 44, 19, 15, 47.5f);                    // bumper
    }

    /** Glass, lamps and the last fittings, shown once the doors are on. */
    private static void finish(RenderCtx r, Spec v, float g, float p) {
        float hl = v.hl, hw = v.hw, drop = (1 - g) * 10;
        int beam = p > 0.96f ? 0xFFFFFFE8 : 0xFFD8DCE0, tail = p > 0.96f ? 0xFFFF2A20 : 0xFF6A1410;
        r.push().translate(0, drop, 0);
        if (v.kind == Kind.CAR) {
            float belt = v.belt + 1.2f;
            pane(r, hw - 2.8f, belt, v.cabF, v.roofY - 1, v.roofF);
            pane(r, hw - 2.8f, belt, v.cabB, v.roofY - 1, v.roofB);
            for (int s = -1; s <= 1; s += 2) {
                lamp(r, beam, s * (hw * 0.52f), v.belt - 3, hl - 0.1f, s * (hw - 1), v.belt - 0.6f, hl + 0.7f);
                box(r, PAINT, tail, s * (hw * 0.55f), v.belt - 3, -hl - 0.6f, s * (hw - 0.6f), v.belt - 0.4f, -hl + 0.05f);
            }
            if (v.label.equals("POLICE CAR")) {
                box(r, "paint_dark", 0xFF16181C, -9, v.roofY + 0.4f, -6.4f, 9, v.roofY + 1.2f, 0.4f);
                lamp(r, 0xFFFF2A2A, -9, v.roofY + 1.2f, -6, -0.4f, v.roofY + 2.8f, 0);
                lamp(r, 0xFF2A5CFF, 0.4f, v.roofY + 1.2f, -6, 9, v.roofY + 2.8f, 0);
            }
        } else if (v.kind == Kind.BOX) {
            box(r, "glass", PANE, -16.9f, 28.2f, 61, 16.9f, 43.8f, 61.6f);
            box(r, PAINT, v.paint, -0.7f, 28, 61.7f, 0.7f, 44, 62.3f);
            for (int s = -1; s <= 1; s += 2) {
                lamp(r, beam, s * 13.5f, 18, 62.5f, s * 19, 22.5f, 63);
                box(r, PAINT, tail, s * 16.5f, 20, -63.2f, s * 19, 30, -62.3f);
            }
        } else if (v.kind == Kind.APC) {
            for (int s = -1; s <= 1; s += 2) {
                box(r, "glass", 0xE0223244, s * 22.05f, 22, 16, s * 22.4f, 26, 24);       // vision blocks
                box(r, "paint_dark", 0xFFFFFFFF, s * 22.05f, 23, 2, s * 22.4f, 24.2f, 10);
                lamp(r, 0xFFFFF0C0, s * 11.5f, 17, 46.4f, s * 15.5f, 21, 47.1f);
                lamp(r, tail, s * 14, 19, -46.8f, s * 17, 23, -46.1f);
            }
            box(r, "vent_grille", 0xFFFFFFFF, -9, 29, -40, 9, 29.6f, -20);
            cyl(r, "steel_bare", DARK_T, 1, -15, 36, -26, 0.4f, 14, 4);
        } else {
            for (int s = -1; s <= 1; s += 2) lamp(r, beam, s * 6, 38.5f, 11.05f, s * 8.6f, 40.5f, 12);
        }
        r.pop();
    }

    private static void pane(RenderCtx r, float x, float y0, float z0, float y1, float z1) {
        float len = (float) Math.hypot(y1 - y0, z1 - z0), ang = (float) Math.toDegrees(Math.atan2(z1 - z0, y1 - y0));
        r.push().rotate(0, ang, 0, y0, z0);
        box(r, "glass", PANE, -x, y0, z0 - 0.35f, x, y0 + len, z0 + 0.35f);
        r.pop();
    }

    // ---------------------------------------------------------------------------------------------------- doors and their rack

    /** Parts that wait at the back and are fitted after the body: doors; the forklift's mast and guard; the APC's ramp and turret. */
    private static int partCount(Spec v) {
        return v.kind == Kind.FORKLIFT || v.kind == Kind.APC ? 2 : v.doors.length * 2;
    }

    private static void doorRack(RenderCtx r, Spec v, float p) {
        float x0 = v.kind == Kind.APC ? 62 : 50, x1 = x0 + 40;
        if (v.kind == Kind.FORKLIFT) { x0 = 58; x1 = 96; }
        metal(r, "paint_blue", x0, 2, 4, x1, 3.6f, 15);
        float rackTop = v.kind == Kind.FORKLIFT ? 33 : v.kind == Kind.APC ? 14 : v.kind == Kind.BOX ? 27
                : Math.min(33, 5 + (v.roofY - 1.2f - (v.label.equals("SPORTS CAR") ? 5 : 7)) * v.s);      // no taller than what stands in it
        for (float x : new float[]{x0 + 0.6f, x1 - 2.2f}) metal(r, "paint_blue", x, 3.6f, 4.4f, x + 1.6f, rackTop, 6);
        metal(r, "paint_blue", x0, rackTop, 4.2f, x1, rackTop + 1.6f, 6.2f);
        int n = partCount(v);
        for (int i = 0; i < n; i++) {
            float f = ease(ins(p, 0.62f + i * 0.10f / n, 0.62f + (i + 1) * 0.10f / n));
            float rackX = x0 + 12 + (i % 2) * 17, rackZ = 8 + (i / 2) * 4.2f;
            switch (v.kind) {
                case FORKLIFT -> {
                    r.push().translate(Mth.lerp(f, x0 + 10 + i * 18, CX), Mth.lerp(f, 3.6f, CY) + Mth.sin(f * Mth.PI) * 8, Mth.lerp(f, 9, CZ));
                    r.rotate(1, 90 * f, 0, 0, 0).scale(Mth.lerp(f, 0.62f, v.s));
                    // on the rack each piece is centred on its own middle
                    r.translate(0, -(1 - f) * (i == 0 ? 2 : 12), (1 - f) * (i == 0 ? -28 : 1));      // standing on the rack base
                    if (i == 0) mast(r); else guard(r);
                    r.pop();
                }
                case APC -> {
                    if (i == 0) {                                                       // rear ramp
                        r.push().translate(Mth.lerp(f, x0 + 11, wx(v, -46.4f)), Mth.lerp(f, 3.6f, wy(v, 11)) + Mth.sin(f * Mth.PI) * 10, Mth.lerp(f, 9, CZ));
                        r.rotate(1, 90 * f, 0, 0, 0).scale(Mth.lerp(f, 0.5f, v.s));
                        box(r, ARMOR, 0xFFFFFFFF, -17.3f, 0, -0.8f, 17.3f, 15, 0.8f);
                        box(r, "glass", 0xE0223244, -4, 8, -1.2f, 4, 12, -0.85f);
                        r.pop();
                    } else {                                                            // turret with shield and gun
                        r.push().translate(Mth.lerp(f, x0 + 30, wx(v, 3)), Mth.lerp(f, 3.6f, wy(v, 32)) + Mth.sin(f * Mth.PI) * 6, Mth.lerp(f, 9.5f, CZ));
                        r.rotate(1, 90 * f, 0, 0, 0).scale(Mth.lerp(f, 0.75f, v.s));
                        turret(r);
                        r.pop();
                    }
                }
                default -> {
                    float[] d = v.doors[i / 2];
                    int side = i % 2 == 0 ? 1 : -1;
                    float len = (d[1] - d[0]) * v.s - 0.3f, low = v.label.equals("SPORTS CAR") ? 5 : 7;
                    float h = (v.belt - low) * v.s, top = (v.roofY - 1.2f - low) * v.s;
                    if (v.kind == Kind.BOX) { low = 14.8f; h = (28 - low) * v.s; top = (44 - low) * v.s; }
                    float cx = Mth.lerp(f, rackX, wx(v, (d[0] + d[1]) / 2));
                    float y = Mth.lerp(f, 3.6f, wy(v, low)) + Mth.sin(f * Mth.PI) * 7;
                    float z = Mth.lerp(f, rackZ, wz(v, side * (v.hw + 0.1f)));
                    float scale = Mth.lerp(f, Math.min(1, 15.5f / len), 1);
                    r.push().translate(cx, y, z).scale(scale);
                    door(r, v.label.equals("POLICE CAR") ? 0xFF1A2A55 : v.paint, len, h, top);
                    r.pop();
                }
            }
        }
        r.noTint();
    }

    /** One door, centred on x = 0 with its bottom at y = 0: skin, window frame, glass, handle. */
    private static void door(RenderCtx r, int col, float len, float h, float top) {
        float a = len / 2;
        box(r, PAINT, col, -a, 0, -0.55f, a, h, 0.55f);
        box(r, PAINT, col, -a, h, -0.45f, -a + 1.2f, top, 0.45f);
        box(r, PAINT, col, a - 1.2f, h, -0.45f, a, top, 0.45f);
        box(r, PAINT, col, -a + 1.2f, top - 1.2f, -0.45f, a - 1.2f, top, 0.45f);
        box(r, "glass", PANE, -a + 1.2f, h, -0.25f, a - 1.2f, top - 1.2f, 0.25f);
        box(r, "chrome", CHROME_T, -a + 1.6f, h - 2.6f, -0.9f, -a + 4.4f, h - 1.6f, 0.9f);
    }

    private static void mast(RenderCtx r) {
        for (int s = -1; s <= 1; s += 2) {
            box(r, "paint_dark", 0xFFFFFFFF, s * 5, 2, 13.5f, s * 7.6f, 46, 17.5f);
            box(r, "steel_bare", 0xFF9AA0A8, s * 5.4f, 4, 17.5f, s * 7.2f, 40, 19.5f);
            box(r, "steel_bare", 0xFFB0B4BA, s * 3.2f, 2.6f, 21.5f, s * 6.4f, 4.4f, 44);       // fork tines
            box(r, "steel_bare", 0xFFB0B4BA, s * 3.2f, 4.4f, 21.5f, s * 6.4f, 16, 23);
        }
        for (float y : new float[]{8, 24, 43}) box(r, "paint_dark", 0xFFFFFFFF, -5, y, 14, 5, y + 2.6f, 17);
        box(r, "paint_dark", 0xFFFFFFFF, -9, 6, 19.5f, 9, 18, 21.5f);                          // carriage
    }

    private static void guard(RenderCtx r) {
        for (int s = -1; s <= 1; s += 2) {
            box(r, "paint_dark", 0xFFFFFFFF, s * 7.2f, 12, 9.5f, s * 8.8f, 42, 11);
            box(r, "paint_dark", 0xFFFFFFFF, s * 7.2f, 18, -13, s * 8.8f, 42, -11.5f);
        }
        box(r, "paint_dark", 0xFFFFFFFF, -9, 42, -13, 9, 43.4f, 11);
        for (int i = 0; i < 6; i++) box(r, "paint_dark", 0xFFFFFFFF, -8.5f, 43.4f, -12 + i * 4, 8.5f, 44.2f, -11 + i * 4);
        box(r, "paint_yellow", 0xFFFFFFFF, -3, 44.2f, -3, 3, 46.4f, 1);
    }

    private static void turret(RenderCtx r) {
        cyl(r, "steel_bare", 0xFF5A5F66, 1, 0, 1.1f, 0, 8.5f, 2.2f, 14);
        box(r, ARMOR, 0xFFFFFFFF, -9.5f, 2.2f, 5, 9.5f, 13, 6.8f);
        box(r, CAMO, 0xFFFFFFFF, -9.5f, 13, 3.8f, 9.5f, 14.2f, 6.8f);
        box(r, "paint_dark", 0xFFFFFFFF, -2.2f, 6, 6.8f, 2.2f, 11, 8);
        cyl(r, "steel_bare", 0xFF50545C, 2, 0, 8.5f, 16, 1.2f, 17, 8);
        box(r, "steel_bare", 0xFF70757D, -1.8f, 7, -3, 1.8f, 10.5f, 5);
    }

    // ---------------------------------------------------------------------------------------------------- wheel rack, engine lift

    private static void wheelRack(RenderCtx r, Spec v, float p) {
        int n = wheelCount(v), cols = n / 2;
        float rad = Math.min(v.rad * v.s, cols > 2 ? 6.0f : 7.6f), w = v.wheelW * v.s * 0.8f, step = rad * 2 + 1.4f;
        float x0 = 9, x1 = x0 + cols * step + 2;
        for (float y : new float[]{3, 6 + rad * 2}) {
            metal(r, "paint_blue", x0, y, 5, x1, y + 1.2f, 6.6f);
            metal(r, "paint_blue", x0, y, 11.4f, x1, y + 1.2f, 13);
        }
        for (float x : new float[]{x0 - 1.4f, x1})
            for (float z : new float[]{4.8f, 11.6f}) metal(r, "paint_blue", x, 2, z, x + 1.4f, 8 + rad * 2.8f, z + 1.4f);
        for (int i = 0; i < n; i++) {
            if (p >= 0.80f + i * 0.16f / n) continue;                                 // this one is on its way to the vehicle
            float x = x0 + 1 + rad + (i % cols) * step, y = 4.2f + rad + (i / cols) * (rad * 2 + 3);
            r.push().translate(x, y, 9).rotate(1, -90, 0, 0, 0);
            wheelShape(r, rad, w, 1);
            r.pop();
        }
        r.noTint();
    }

    private static void engineLift(RenderCtx r, Spec v, float p) {
        float f = ease(ins(p, 0.22f, 0.38f)), x = 133, z = 9.5f;
        float h = p > 0.40f ? Mth.lerp(ins(p, 0.40f, 0.48f), 17, 8) : 17;
        if (mesh == null) metal(r, "paint_dark", x - 11, 2, z - 6.5f, x + 11, 4, z + 6.5f);
        float ang = (float) Math.toDegrees(Math.atan2(h - 5, 17)), len = (float) Math.hypot(17, h - 5);
        for (int s = -1; s <= 1; s += 2) {
            float side = z + s * 4.6f;
            for (int d = -1; d <= 1; d += 2) {                                         // crossed scissor bars, one in front of the other
                float zz = side + d * 0.55f;
                r.push().rotate(2, d * ang, x - d * 8.5f, 4.4f, zz);
                r.sprite("paint_yellow").noTint().box(d > 0 ? x - 8.5f : x + 8.5f - len, 3.8f, zz - 0.45f, d > 0 ? x - 8.5f + len : x + 8.5f, 5, zz + 0.45f);
                r.pop();
            }
        }
        metal(r, "steel_bare", x - 11, h, z - 6.5f, x + 11, h + 1.4f, z + 6.5f);
        // the engine: on the lift, then carried into the engine bay
        float k = Mth.lerp(f, 1, v.kind == Kind.FORKLIFT ? 0.55f : v.s * 0.8f);
        r.push().translate(Mth.lerp(f, x, wx(v, v.engZ)), Mth.lerp(f, h + 1.4f, wy(v, v.engY) - 8 * k) + Mth.sin(f * Mth.PI) * 14, Mth.lerp(f, z, CZ));
        r.scale(k);
        engine(r);
        r.pop();
        r.noTint();
    }

    /** A four cylinder engine with its gearbox, standing on y = 0, crank along x. */
    private static void engine(RenderCtx r) {
        if (mesh != null) { MeshDraw.part(r, mesh, far, "engine"); return; }
        box(r, "cast_iron", 0xFFFFFFFF, -8, 0, -3.5f, 5, 3, 3.5f);                    // sump
        box(r, "steel_bare", 0xFF9AA0AA, -8.5f, 3, -4.5f, 5.5f, 9, 4.5f);             // block
        box(r, "paint_red", 0xFFFFFFFF, -8, 9, -3.2f, 5, 11.6f, 3.2f);                // rocker cover
        cyl(r, "paint_dark", 0xFFFFFFFF, 1, -4, 12.2f, 0, 1.2f, 1.2f, 8);
        for (int i = 0; i < 4; i++) cyl(r, "rust", 0xFFB08060, 2, -6.4f + i * 3.4f, 6.6f, 5.4f, 1.1f, 2.4f, 8);
        cyl(r, "rust", 0xFFB08060, 0, -1.4f, 5, 6.6f, 1.2f, 12.4f, 8);                 // manifold
        cyl(r, "chrome", 0xFFFFFFFF, 0, 6.4f, 7, 0, 2.3f, 1.4f, 12);                   // pulleys
        cyl(r, "paint_dark", 0xFFFFFFFF, 0, 6.6f, 2.8f, 1.6f, 1.5f, 1.4f, 10);
        cyl(r, "steel_bare", 0xFF70767E, 0, -11, 5, 0, 3.6f, 5, 10);                   // bell housing and gearbox
        cyl(r, "steel_bare", 0xFF868C94, 0, -15, 5, 0, 2.4f, 3.4f, 8);
    }

    // ---------------------------------------------------------------------------------------------------- welding robots

    private static boolean welding(boolean on, float p) { return on && p > 0.06f && p < 0.62f && (p < 0.22f || p > 0.34f); }

    /** Where a robot's torch is: along the frame while it is built, along the sill while the body is set on. */
    private static float[] weldTarget(Spec v, float t, boolean front) {
        float along = Mth.sin(t * 0.07f + (front ? 2.2f : 0)) * v.hl * v.s * 0.45f;
        float x = front ? Math.min(134, CX + v.hl * v.s * 0.45f + along * 0.5f) : CX + 10 + along;
        float y = wy(v, frameY(v) + 3.4f) + Mth.sin(t * 0.31f) * 0.8f;
        float z = CZ + (front ? 1 : -1) * (v.hw * v.s + 1.4f);
        return new float[]{x, y, z};
    }

    /** Six-axis style arm: turntable, two links solved so the torch sits on the target, parked folded when idle. */
    private static void arm(RenderCtx r, float bx, float bz, float[] target, boolean weld) {
        float sy = 17, l1 = 24, l2 = 27;
        boolean back = bz < CZ;
        float tx = target == null ? bx : target[0], ty = target == null ? 22 : target[1], tz = target == null ? bz + (back ? 9 : -9) : target[2];
        float dx = tx - bx, dz = tz - bz, d = (float) Math.hypot(dx, dz), v = ty - sy;
        float len = Mth.clamp((float) Math.hypot(d, v), Math.abs(l2 - l1) + 0.5f, l1 + l2 - 0.5f);
        float beta = (float) Math.atan2(d, v), gamma = (float) Math.acos(Mth.clamp((l1 * l1 + len * len - l2 * l2) / (2 * l1 * len), -1f, 1f));
        float a1 = Math.max(-0.05f, beta - gamma);                                   // the elbow never leans out of the footprint
        float a2 = (float) Math.atan2(d - l1 * (float) Math.sin(a1), v - l1 * (float) Math.cos(a1));
        if (target == null) { a1 = 0; a2 = 2.5f; }                                    // parked: forearm folded down toward the line
        if (mesh != null) {
            r.push().translate(bx, 0, bz).rotate(1, (float) Math.toDegrees(Math.atan2(dx, dz)), 0, 0, 0);
            MeshDraw.part(r, mesh, far, "w_turn");
            r.translate(0, sy, 0).rotate(0, (float) Math.toDegrees(a1), 0, 0, 0);
            MeshDraw.part(r, mesh, far, "w_l1");
            r.translate(0, l1, 0).rotate(0, (float) Math.toDegrees(a2 - a1), 0, 0, 0);
            MeshDraw.part(r, mesh, far, "w_l2");
            if (weld) lamp(r, 0xFFBFE4FF, -1, l2 - 0.4f, -1, 1, l2 + 1.4f, 1);
            r.pop();
            r.noTint();
            return;
        }
        cyl(r, "paint_dark", 0xFFFFFFFF, 1, bx, 5, bz, 6, 6, 12);
        r.push().rotate(1, (float) Math.toDegrees(Math.atan2(dx, dz)), bx, sy, bz);
        metal(r, "paint_yellow", bx - 4, 8, bz - 4, bx + 4, sy - 1, bz + 4);
        cyl(r, "paint_dark", 0xFFFFFFFF, 0, bx, sy, bz, 3, 9.4f, 10);
        r.rotate(0, (float) Math.toDegrees(a1), bx, sy, bz);
        metal(r, "paint_yellow", bx - 2.4f, sy, bz - 2.4f, bx + 2.4f, sy + l1, bz + 2.4f);
        cyl(r, "paint_dark", 0xFFFFFFFF, 0, bx, sy + l1, bz, 2.6f, 7, 10);
        r.rotate(0, (float) Math.toDegrees(a2 - a1), bx, sy + l1, bz);
        metal(r, "paint_yellow", bx - 1.7f, sy + l1, bz - 1.7f, bx + 1.7f, sy + l1 + l2 - 6, bz + 1.7f);
        metal(r, "paint_dark", bx - 1.2f, sy + l1 + l2 - 6, bz - 1.2f, bx + 1.2f, sy + l1 + l2 - 3, bz + 1.2f);
        metal(r, "chrome", bx - 0.6f, sy + l1 + l2 - 3, bz - 0.6f, bx + 0.6f, sy + l1 + l2, bz + 0.6f);   // torch
        if (weld) lamp(r, 0xFFBFE4FF, bx - 1, sy + l1 + l2 - 0.4f, bz - 1, bx + 1, sy + l1 + l2 + 1.4f, bz + 1);
        r.pop();
        r.noTint();
    }

    // ---------------------------------------------------------------------------------------------------- control station

    private static void station(RenderCtx r, Spec v, boolean picked, boolean on, float p) {
        if (mesh == null) {
            metal(r, "paint_light", 8, 2, 72.5f, 40, 9, 78);
            metal(r, "paint_dark", 9, 9, 73, 39, 27, 76.6f);
        }
        r.sprite("paint_dark").glow(true).tint(0xFF3A4450).box(10, 10.5f, 76.6f, 38, 25.5f, 77, 8);      // plain dark glass so the text reads
        r.glow(false);
        metal(r, "control_screen", 10, 26.2f, 76.6f, 38, 27, 77);
        String stage = !on ? (picked ? "READY" : "SELECT VEHICLE") : p < 0.22f ? "FRAME" : p < 0.40f ? "ENGINE" : p < 0.62f ? "BODY"
                : p < 0.80f ? (v.kind == Kind.FORKLIFT ? "MAST + GUARD" : v.kind == Kind.APC ? "RAMP + TURRET" : "DOORS + GLASS") : p < 0.96f ? "WHEELS" : "FINAL CHECK";
        text(r, v.label, 11.5f, 24.8f, 77.2f, 25, 0xFF66FF99);
        text(r, stage, 11.5f, 20.9f, 77.2f, 25, 0xFFFFFFFF);
        text(r, on ? (int) (p * 100) + "%" : "IDLE", 11.5f, 17.0f, 77.2f, 25, on ? 0xFFFFC040 : 0xFFAAAAAA);
        metal(r, "paint_dark", 11, 11.4f, 77, 37, 12.6f, 77.3f);
        if (on && p > 0) lamp(r, 0xFF40E060, 11.4f, 11.6f, 77.3f, 11.4f + 25.2f * p, 12.4f, 77.5f);
        // light stack
        if (mesh == null) metal(r, "paint_dark", 43, 2, 74, 45, 17, 76);
        r.sprite(PAINT).glow(on).tint(on ? 0xFF40FF50 : 0xFF2C4A2C).box(42.4f, 17, 73.4f, 45.6f, 20.4f, 76.6f);
        r.glow(on && p > 0.96f).tint(on && p > 0.96f ? 0xFFFFD020 : 0xFF6A5410).box(42.4f, 20.4f, 73.4f, 45.6f, 23.8f, 76.6f);
        r.glow(!on).tint(!on ? 0xFFFF3830 : 0xFF54201C).box(42.4f, 23.8f, 73.4f, 45.6f, 27.2f, 76.6f);
        r.glow(false).noTint();
        metal(r, "paint_dark", 42.8f, 27.2f, 73.8f, 45.2f, 28, 76.2f);
    }

    private static void text(RenderCtx r, String s, float x, float y, float z, float maxW, int argb) {
        Font f = Minecraft.getInstance().font;
        float sc = Math.min(0.45f, maxW / Math.max(1, f.width(s)));
        r.push().translate(x, y, z);
        r.pose.scale(sc / 16f, -sc / 16f, sc / 16f);
        f.drawInBatch(s, 0, 0, argb, false, r.pose.last().pose(), r.buffers(), Font.DisplayMode.NORMAL, 0, 0xF000F0);
        r.pop();
    }

    @Override public float[] cutPoint(MultiblockBlockEntity be, float pt) {
        boolean on = be.animActive();
        float p = on ? be.animProgress(pt) : 0;
        if (!welding(on, p)) return null;
        Job j = job(be);
        return weldTarget(spec(j == null ? "car_sedan" : j.id()), be.animTime(pt), (be.clientTicks / 7 & 1) == 0);
    }

    @Override public int effect() { return 1; }
}
