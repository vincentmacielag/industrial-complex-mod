/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.defense;

import net.indcomplex.client.machine.MachineModel;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.defense.MissileLauncherBlockEntity;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.util.Mth;

/**
 * Real-size 8x8 TEL truck (1 block = 1 m): footprint 3 wide x 12 long x 4 tall = 48 x 192 x 64 px, front (cab) at z=192.
 * An 11 m ballistic missile (BallisticModel) rides an erector hinged at the rear; outriggers lower, the erector stands the missile upright (it then
 * reaches about 14.5 m, render only), and the booster lights.
 */
public final class LauncherModel implements MachineModel {
    static final float HX = 24, HY = 56, HZ = 12;   // erector hinge (tail of the missile)
    static final float TX = 24, TZ = 12;            // turntable axis (same column as the hinge)
    static final String TRUCK = "missile_truck";    // tools/mesh/missile_truck.py: foot of the rams, length of one stage
    static final float FOOT_Y = 30, FOOT_Z = 22, STAGE = 25;

    @Override
    public void render(MultiblockBlockEntity be0, RenderCtx r, float pt) {
        if (!(be0 instanceof MissileLauncherBlockEntity be)) return;
        float yaw = Mth.rotLerp(pt, be.pYaw, be.rYaw);
        float elev = Mth.lerp(pt, be.pElev, be.rElev);
        float phi = be.facing().toYRot() - yaw;
        int load = !be.loaded() || be.phase == MissileLauncherBlockEntity.COOLDOWN ? 0 : MissileLauncherBlockEntity.antiShip(be.inv.getStackInSlot(0)) ? 2 : 1;
        draw(r, phi, elev, load, be.flash, be.phase != MissileLauncherBlockEntity.IDLE, (be.clientTicks + pt) / 20f);
    }

    /** load: 0 empty, 1 tactical, 2 anti-ship */
    private static void draw(RenderCtx r, float phi, float elev, int load, int flash, boolean busy, float time) {
        var mesh = MeshDraw.pick(BallisticModel.MESH);
        boolean far = MeshDraw.far(r, 55);
        // ------------------------------------------------------------ hardstand
        r.sprite("concrete").box(0, 0, 0, 48, 1, 192, 0b111110);
        r.sprite("warning_stripes").box(0, 1, 0, 48, 1.1f, 1.5f, 2).box(0, 1, 190.5f, 48, 1.1f, 192, 2).box(0, 1, 1.5f, 1.5f, 1.1f, 190.5f, 2).box(46.5f, 1, 1.5f, 48, 1.1f, 190.5f, 2);
        var truck = mesh == null ? null : MeshDraw.pick(TRUCK);
        if (truck != null) { truck(r, truck, mesh, phi, elev, load, flash, busy, time, far); return; }
        // ------------------------------------------------------------ chassis
        r.sprite("paint_dark").box(9, 12, 3, 39, 17, 190);
        r.sprite("steel_bare").box(8, 12.5f, 3, 9, 16.5f, 190).box(39, 12.5f, 3, 40, 16.5f, 190);
        r.sprite("steel_bare").box(8, 17, 2, 40, 18, 158);             // deck plate
        r.sprite("steel_bare").box(8, 12, 190, 40, 19, 192);           // front bumper
        float[] axles = {18, 40, 160, 181};
        for (int ai = 0; ai < axles.length; ai++) {
            float az = axles[ai];
            for (int s = 0; s < 2; s++) {
                float wx = s == 0 ? 4.6f : 43.4f;
                r.sprite("rubber_black").cylinder(0, wx, 10.6f, az, 9.6f, 7f, 18);
                r.sprite("steel_bare").cylinder(0, s == 0 ? 0.9f : 47.1f, 10.6f, az, 5.6f, 0.5f, 12);
                r.sprite("paint_dark").cylinder(0, s == 0 ? 0.7f : 47.3f, 10.6f, az, 2.2f, 0.6f, 8);
                r.sprite("paint_dark").box(s == 0 ? 0.5f : 38f, 20.2f, az - 10.5f, s == 0 ? 10f : 47.5f, 21.4f, az + 10.5f);   // mudguard
            }
            r.sprite("steel_bare").cylinder(0, 24, 10.6f, az, 1.5f, 40, 8);
        }
        // fuel tanks + toolboxes + spare wheel
        r.sprite("steel_bare").cylinder(2, 5.5f, 24, 100, 4.2f, 22, 12).cylinder(2, 42.5f, 24, 100, 4.2f, 22, 12);
        r.sprite("paint_olive").box(8, 17, 62, 16, 25, 84).box(32, 17, 62, 40, 25, 84).box(8, 17, 120, 16, 26, 140).box(32, 17, 120, 40, 26, 140);
        r.sprite("rubber_black").cylinder(0, 41.5f, 27, 150, 7.5f, 4f, 14);
        // ------------------------------------------------------------ cab
        r.sprite("paint_olive").box(7, 17, 158, 41, 42, 190);
        r.sprite("paint_olive").box(8, 42, 158, 40, 46, 186);
        r.sprite("glass").box(9, 30, 190, 39, 42, 190.3f).box(6.9f, 30, 164, 7.1f, 41, 186).box(40.9f, 30, 164, 41.1f, 41, 186);
        r.sprite("paint_dark").box(7, 17, 190, 41, 29, 190.5f);
        r.sprite("vent_grille").box(11, 19, 190.5f, 37, 27, 190.7f);
        r.sprite("paint_yellow").glow(true).box(8, 21, 190.5f, 11, 25, 190.8f).box(37, 21, 190.5f, 40, 25, 190.8f).glow(false);
        r.sprite("chrome").box(4, 26, 184, 5.2f, 40, 185.2f).box(42.8f, 26, 184, 44, 40, 185.2f);
        r.sprite("paint_dark").box(7, 17, 157, 41, 24, 158).box(14, 46, 160, 34, 46.6f, 176);
        // exhaust stacks behind the cab
        r.sprite("steel_bare").cylinder(1, 6, 36, 154, 1.6f, 38, 8).cylinder(1, 42, 36, 154, 1.6f, 38, 8);
        // ------------------------------------------------------------ outriggers (extend, then the legs drop)
        float ext = Mth.clamp(elev / 3f, 0, 1), drop = Mth.clamp((elev - 3f) / 3f, 0, 1);
        for (int k = 0; k < 2; k++) for (int s = 0; s < 2; s++) {
            float jz = k == 0 ? 74 : 124;
            boolean left = s == 0;
            float x0 = left ? 9 : 39, dir = left ? -1 : 1;
            float tip = x0 + dir * (3 + 4.5f * ext);
            r.sprite("paint_yellow").box(Math.min(x0, tip) - (left ? 0 : 0), 13, jz - 2, Math.max(x0, tip), 16.5f, jz + 2);
            float bot = 12.5f - 11.5f * drop;
            float fx = tip + (left ? 0.9f : -0.9f);
            r.sprite("chrome").box(fx - 1.1f, bot, jz - 1.1f, fx + 1.1f, 14, jz + 1.1f);
            r.sprite("steel_bare").box(fx - 3, bot - 0.3f, jz - 3, fx + 3, bot + 0.5f, jz + 3);
        }
        // ------------------------------------------------------------ turntable + erector
        r.sprite("steel_bare").cylinder(1, TX, 17.5f, TZ, 11.5f, 1f, 20);
        r.push().rotate(1, phi, TX, 0, TZ);
        r.sprite("paint_dark").cylinder(1, TX, 21, TZ, 11f, 4f, 20);
        if (mesh != null) {   // wide yoke: the missile and the side arms of the erector swing between the pillars
            r.sprite("paint_olive").box(5, 23, 4, 43, 27, 24);
            r.box(5, 27, 6, 8.6f, 60, 18).box(39.4f, 27, 6, 43, 60, 18);
            r.sprite("paint_dark").box(8.6f, 27, 8, 11, 36, 16).box(37, 27, 8, 39.4f, 36, 16).box(8.6f, 30, 10, 39.4f, 33, 14);
            r.sprite("steel_bare").cylinder(0, 7, HY, HZ, 3f, 5.4f, 12).cylinder(0, 41, HY, HZ, 3f, 5.4f, 12);
            // travel rest under the front of the boom
            r.sprite("paint_dark").box(15, 18, 139, 18, 42.4f, 143).box(30, 18, 139, 33, 42.4f, 143).box(13, 42.4f, 139, 35, 44, 143);
            r.sprite("rubber_black").box(13.6f, 44, 139.4f, 16.6f, 44.9f, 142.6f).box(31.4f, 44, 139.4f, 34.4f, 44.9f, 142.6f);
        } else {
            r.sprite("paint_olive").box(11, 23, 4, 37, 27, 24);
            r.sprite("paint_olive").box(11, 23, 6, 16, 62, 19).box(32, 23, 6, 37, 62, 19);
            r.sprite("steel_bare").box(10.5f, 23, 4, 16.5f, 25, 21).box(31.5f, 23, 4, 37.5f, 25, 21).box(16, 34, 8, 32, 37, 16);
            r.sprite("chrome").cylinder(0, HX, HY, HZ, 3f, 30f, 12);
        }
        // hydraulic rams (two)
        float ay = 26, az = 38;
        float dyC = mesh != null ? -13f : -10f, dzC = 44f;
        float e = (float) Math.toRadians(elev);
        float cy = HY + dyC * Mth.cos(e) + dzC * Mth.sin(e), cz = HZ - dyC * Mth.sin(e) + dzC * Mth.cos(e);
        float ddy = cy - ay, ddz = cz - az, len = Mth.sqrt(ddy * ddy + ddz * ddz);
        float ang = (float) Math.toDegrees(Math.atan2(ddy, ddz));
        for (float rx : new float[]{16.5f, 31.5f}) {
            r.push().rotate(0, -ang, rx, ay, az);
            r.sprite("paint_yellow").cylinder(2, rx, ay, az + len * 0.27f, 2.2f, len * 0.54f, 10);
            r.sprite("chrome").cylinder(2, rx, ay, az + len * 0.72f, 1.3f, len * 0.56f, 8);
            r.sprite("steel_bare").cylinder(2, rx, ay, az + 0.8f, 2.8f, 1.6f, 8);
            r.pop();
            r.sprite("steel_bare").cylinder(0, rx, ay, az, 1.4f, 4f, 8);
            r.sprite("paint_dark").box(rx - 2, 23, az - 4, rx + 2, ay, az + 4);
        }
        // ---- erector boom + missile (rotates about the hinge)
        r.push().rotate(0, -elev, HX, HY, HZ);
        if (mesh != null) {
            BallisticModel.onTruck(r, mesh, far, load, elev);
        } else {
        r.sprite("paint_dark").box(20.5f, 46.6f, 8, 27.5f, 49f, 188);
        r.sprite("steel_bare").box(15, 47.6f, 8, 16.2f, 50f, 188).box(31.8f, 47.6f, 8, 33f, 50f, 188);
        for (float cz2 : new float[]{34, 78, 122, 166}) {
            r.sprite("paint_dark").box(15, 46.6f, cz2 - 3, 33, 48.2f, cz2 + 3);
            r.box(15, 48.2f, cz2 - 1.4f, 16.6f, 55, cz2 + 1.4f).box(31.4f, 48.2f, cz2 - 1.4f, 33, 55, cz2 + 1.4f);
        }
        r.sprite("steel_bare").box(17, 44, 40, 31, 46.6f, 44);   // ram clevis block
        r.box(15, 46f, 40, 17, 48, 48).box(31, 46f, 40, 33, 48, 48);
        if (load > 0) {
            r.push().translate(HX, HY, HZ);
            boolean anti = load == 2;
            if (anti) net.indcomplex.client.naval.ShipMissileModel.onTruck(r); else MissileModel.drawBig(r, 0f, time);
            r.pop();
            r.sprite("steel_bare");
            if (!anti) for (float bz : new float[]{34, 78, 122, 166}) r.cylinder(2, HX, HY, bz, 7.7f, 1.6f, 14);
        }
        }
        if (flash > 0) {
            float f = flash / 24f;
            r.push().translate(HX, mesh != null ? HY + BallisticModel.UP : HY, HZ);
            MissileModel.bigPlume(r, 0.4f + 0.6f * f, time, 1.7f);
            r.pop();
        }
        r.pop();   // boom
        r.pop();   // turntable
        // status beacon on the cab roof
        r.sprite(busy ? "red_button" : "paint_green").glow(true).box(22, 46.6f, 170, 26, 49, 174).glow(false);
        r.sprite("steel_bare").box(38.6f, 46, 160, 39.4f, 62, 160.8f);
        r.noTint();
    }

    /** The truck from its mesh: jacks slide out and go down, the turntable turns, two rams of three stages push the erector up. */
    private static void truck(RenderCtx r, Mesh truck, Mesh missile, float phi, float elev, int load, int flash, boolean busy, float time, boolean far) {
        float ext = 2.4f * Mth.clamp(elev / 3f, 0, 1), drop = 9.6f * Mth.clamp((elev - 3f) / 3f, 0, 1);
        r.push().translate(TX, 0, 96).rotate(1, -90, 0, 0, 0);
        MeshDraw.part(r, truck, far, "base");
        MeshDraw.part(r, truck, far, "lamp", busy ? 0xFFFF4030 : 0xFF40E060, true);
        for (int s = -1; s < 2; s += 2) {
            String side = s > 0 ? "l" : "r";
            MeshDraw.moved(r, truck, far, "jack_" + side, 0, 0, s * ext);
            MeshDraw.moved(r, truck, far, "leg_" + side, 0, -drop, s * ext);
        }
        r.pop();
        r.push().rotate(1, phi, TX, 0, TZ);
        r.push().translate(TX, 0, TZ);
        MeshDraw.part(r, truck, far, "turret");
        float e = (float) Math.toRadians(elev), c = Mth.cos(e), s = Mth.sin(e);
        float dy = HY - 13 * c + 44 * s - FOOT_Y, dz = 13 * s + 44 * c - FOOT_Z, reach = Mth.sqrt(dy * dy + dz * dz), out = Math.max(0, reach - STAGE);
        for (float x : new float[]{-7.5f, 7.5f}) {
            r.push().translate(x, FOOT_Y, FOOT_Z).rotate(0, -(float) Math.toDegrees(Math.atan2(dy, dz)), 0, 0, 0);
            MeshDraw.part(r, truck, far, "ram_body");
            MeshDraw.moved(r, truck, far, "ram_mid", 0, 0, out / 2);
            MeshDraw.moved(r, truck, far, "ram_rod", 0, 0, out);
            r.pop();
        }
        r.pop();
        r.push().rotate(0, -elev, HX, HY, HZ);
        BallisticModel.onTruck(r, missile, far, load, elev);
        if (flash > 0) {
            r.push().translate(HX, HY + BallisticModel.UP, HZ);
            MissileModel.bigPlume(r, 0.4f + 0.6f * flash / 24f, time, 1.7f);
            r.pop();
        }
        r.pop();
        r.pop();
        r.noTint();
    }
}
