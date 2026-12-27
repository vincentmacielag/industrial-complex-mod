/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.tank;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.Hooks;
import net.indcomplex.tank.TankEntity;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.util.Mth;

/**
 * Pixel model of the battle tank (fictional design), REAL SIZE: 16 px = 1 block = 1 m.
 * Hull + tracks 7.9 m long, 3.6 m wide, turret roof ~2.4 m, gun reaching ~2.5 m past the nose (~10 m overall).
 * x left+, y up, z forward+. All x coordinates are authored on a wide grid and squeezed by XS in the helpers.
 */
final class TankModel {
    private TankModel() {}

    static final float XS = 0.8f;
    static final String CAMO = "indcomplex:block/vehicle/camo_olive", ARMOR = "indcomplex:block/vehicle/armor_plate", TIRE = "indcomplex:block/vehicle/tire",
            RIB = "indcomplex:block/vehicle/ribbed", TREAD = "indcomplex:block/tank/tread";
    static final String DARK = "paint_dark", STEEL = "steel_bare", IRON = "cast_iron", GRILLE = "vent_grille", GLASS = "glass", PAINT = "paint_white",
            FLAME = "flame", RUBBER = "rubber_black", CHROME = "chrome", YELLOW = "paint_yellow";

    private static final float TR = 10.5f, TCY = 11.25f, TZC = 50f, TLEN = 100f, TARC = (float) Math.PI * TR;
    private static final float TLOOP = 2 * TLEN + 2 * TARC;
    private static final int TLINKS = 54;
    private static final float GUN_END = 100f;

    private static boolean dead;

    private static int c(int col) { return dead ? shade(col, 0.22f) : col; }
    private static int shade(int cl, float f) {
        return 0xFF000000 | Math.min(255, (int) (((cl >> 16) & 255) * f)) << 16 | Math.min(255, (int) (((cl >> 8) & 255) * f)) << 8 | Math.min(255, (int) ((cl & 255) * f));
    }
    private static void box(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(spr).tint(c(tint)).box(x0 * XS, y0, z0, x1 * XS, y1, z1);
    }
    private static void boxM(RenderCtx r, String spr, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        box(r, spr, tint, x0, y0, z0, x1, y1, z1); box(r, spr, tint, -x0, y0, z0, -x1, y1, z1);
    }
    private static void glass(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        r.sprite(GLASS).tint(c(tint)).box(x0 * XS, y0, z0, x1 * XS, y1, z1);
    }
    /** axis 0: length scaled; axis 1: radius scaled (round in plan after squeeze); axis 2: round barrel, radius kept */
    private static void cyl(RenderCtx r, String spr, int tint, int axis, float cx, float cy, float cz, float rad, float len, int sides) {
        r.sprite(spr).tint(c(tint)).cylinder(axis, cx * XS, cy, cz, axis == 1 ? rad * XS : rad, axis == 0 ? len * XS : len, sides);
    }
    private static void lamp(RenderCtx r, int tint, float x0, float y0, float z0, float x1, float y1, float z1) {
        if (dead) { box(r, PAINT, 0xFF303030, x0, y0, z0, x1, y1, z1); return; }
        r.sprite(PAINT).tint(tint).glow(true).box(x0 * XS, y0, z0, x1 * XS, y1, z1);
        r.glow(false);
    }
    private static boolean thrownL, thrownR;
    private static RenderCtx tr(RenderCtx r, float x, float y, float z) { return r.translate(x * XS, y, z); }

    private static void slabZY(RenderCtx r, String spr, int tint, float cx, float w, float t, float y0, float z0, float y1, float z1) {
        float dz = z1 - z0, dy = y1 - y0, len = (float) Math.hypot(dz, dy);
        float a = (float) Math.toDegrees(Math.atan2(-dy, dz));
        r.push(); tr(r, cx, (y0 + y1) / 2, (z0 + z1) / 2).rotate(0, a, 0, 0, 0);
        box(r, spr, tint, -w / 2, -t / 2, -len / 2, w / 2, t / 2, len / 2);
        r.pop();
    }
    /** plan-view slab between two points (authored x, squeezed here). */
    private static void slabXZ(RenderCtx r, String spr, int tint, float x0, float z0, float x1, float z1, float t, float y0, float y1) {
        x0 *= XS; x1 *= XS;
        float dx = x1 - x0, dz = z1 - z0, len = (float) Math.hypot(dx, dz);
        float a = (float) Math.toDegrees(Math.atan2(dx, dz));
        r.push().translate((x0 + x1) / 2, 0, (z0 + z1) / 2).rotate(1, a, 0, 0, 0);
        r.sprite(spr).tint(c(tint)).box(-t / 2, y0, -len / 2, t / 2, y1, len / 2);
        r.pop();
    }

    // ------------------------------------------------------------------------------------------------ main
    static void render(TankEntity v, RenderCtx r, float pt) {
        dead = v.isWrecked();
        thrownL = v.hasDmg(net.indcomplex.vehicles2.V2.TRK_L); thrownR = v.hasDmg(net.indcomplex.vehicles2.V2.TRK_R);
        float hullYaw = Mth.rotLerp(pt, v.yRotO, v.getYRot());
        float tl = Mth.lerp(pt, v.prevTrackL, v.trackL), trr = Mth.lerp(pt, v.prevTrackR, v.trackR);
        float rel = dead ? Mth.wrapDegrees(v.syncedTurretYaw() - hullYaw) : Mth.wrapDegrees(Mth.rotLerp(pt, v.prevCtYaw, v.ctYaw) - hullYaw);
        float gp = dead ? -9f : Mth.lerp(pt, v.prevGunPitch, v.gunPitch);
        float rec = Mth.lerp(pt, v.prevGunRec, v.gunRec);
        float time = v.tickCount + pt;
        int fac = v.faction().isEmpty() ? 0 : (Hooks.factionColor.argb(v.faction()) | 0xFF000000);
        boolean east = "tank_e".equals(v.modelId()) || net.indcomplex.factions.Sides.bloc(v.faction()) < 0;
        var mesh = net.indcomplex.client.mesh.MeshDraw.pick(east ? "fleet_tank_e" : "fleet_tank");
        if (mesh != null) {
            boolean far = net.indcomplex.client.mesh.MeshDraw.far(r, 48);
            int tint = dead ? 0xFF484848 : 0xFFFFFFFF;
            net.indcomplex.client.mesh.MeshDraw.part(r, mesh, far, "body", tint, false);
            float[] wz = east ? new float[]{34, 20.2f, 6.4f, -7.4f, -21.2f, -35} : new float[]{39, 26.4f, 13.8f, 1.2f, -11.4f, -24, -36.6f};
            float wx = east ? 22.8f : 23.4f, wy = east ? 7.8f : 7.0f;
            float iy = east ? 11.6f : 12.0f, iz = east ? 46f : 51.5f, sy = east ? 12.0f : 12.6f, sz = east ? -47.4f : -52f;
            for (int s = -1; s <= 1; s += 2) {
                float spin = (s > 0 ? tl : trr) * 18f;
                for (float z : wz) { r.push().translate(s * wx, wy, z).rotate(0, spin, 0, 0, 0); net.indcomplex.client.mesh.MeshDraw.part(r, mesh, far, "road", tint, false); r.pop(); }
                r.push().translate(s * wx, iy, iz).rotate(0, spin, 0, 0, 0); net.indcomplex.client.mesh.MeshDraw.part(r, mesh, far, "idler", tint, false); r.pop();
                r.push().translate(s * wx, sy, sz).rotate(0, spin, 0, 0, 0); net.indcomplex.client.mesh.MeshDraw.part(r, mesh, far, "sprocket", tint, false); r.pop();
            }
            r.push().translate(0, east ? 18.8f : 22f, east ? 0f : -3f);
            if (dead) { r.translate(2, -1.5f, -3); r.rotate(2, 7, 0, 6, 0); }
            r.rotate(1, -rel, 0, 0, 0);
            net.indcomplex.client.mesh.MeshDraw.part(r, mesh, far, "turret", tint, false);
            r.push().translate(0, east ? 6f : 7.6f, 21f).rotate(0, gp, 0, 0, 0).translate(0, 0, -rec * 4f);
            net.indcomplex.client.mesh.MeshDraw.part(r, mesh, far, "gun", tint, false);
            r.pop();
            r.pop();
            r.noTint();
            return;
        }

        hull(r, fac);
        track(r, 1, tl);
        track(r, -1, trr);
        r.push().translate(0, 27, -4);
        if (dead) { r.translate(2, -1.5f, -3); r.rotate(2, 7, 0, 6, 0); }
        r.rotate(1, -rel, 0, 0, 0);
        turret(r, v, fac, gp, rec, time);
        r.pop();
        if (!dead && v.flag(VehicleBase.F_ENGINE) && v.level().isNight()) {
            r.push().sprite(GLASS).tint(0xFFFFF0B0).glow(true);
            for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 3; i++) r.cone(2, s * 24 * XS, 26f, 63 + 38, 0.8f + i * 0.5f, 7 * (0.45f + i * 0.28f), 72, 10);
            r.glow(false).pop();
        }
        r.noTint();
    }

    // ------------------------------------------------------------------------------------------------ hull
    private static void hull(RenderCtx r, int fac) {
        box(r, DARK, 0xFFFFFFFF, -20, 4, -52, 20, 7, 50);
        box(r, CAMO, 0xFFFFFFFF, -20, 7, -52, 20, 27, 28);
        boxM(r, CAMO, 0xFFFFFFFF, 0, 7, 28, 20, 25, 36);
        boxM(r, CAMO, 0xFFFFFFFF, 0, 7, 36, 20, 22, 44);
        boxM(r, CAMO, 0xFFFFFFFF, 0, 7, 44, 20, 18, 52);
        box(r, CAMO, 0xFFFFFFFF, -20, 7, 28, 20, 20, 36);
        slabZY(r, ARMOR, 0xFFB8BEB0, 0, 40, 3, 6, 59, 18, 51);
        slabZY(r, CAMO, 0xFFFFFFFF, 0, 40, 3, 18, 51, 27.5f, 22);
        boxM(r, CAMO, 0xFFE0E4D8, 19, 18, 40, 20.2f, 24, 52);
        boxM(r, STEEL, 0xFF404448, 15, 8, 58, 18, 11, 61);
        box(r, DARK, 0xFFFFFFFF, -9, 12.5f, 56, 9, 14, 57.5f);
        box(r, ARMOR, 0xFFD0D6C8, -20, 7, -54, 20, 27, -52);
        box(r, GRILLE, 0xFFFFFFFF, -13, 11, -54.3f, 13, 20, -53.8f);
        lamp(r, 0xFFE02020, 16, 22, -54.6f, 19.5f, 25, -53.8f);
        lamp(r, 0xFFE02020, -19.5f, 22, -54.6f, -16, 25, -53.8f);
        box(r, STEEL, 0xFF303338, -2, 8, -58, 2, 11, -54);
        boxM(r, CAMO, 0xFFFFFFFF, 20, 25, -52, 33.5f, 27.5f, 40);
        boxM(r, ARMOR, 0xFFD0D6C8, 20.5f, 27.5f, -52, 33, 28.2f, -46);
        for (int s = -1; s <= 1; s += 2) {
            slabZY(r, CAMO, 0xFFE8ECE0, s * 26.5f, 14, 1.4f, 25.2f, 38, 22.5f, 63);
            slabZY(r, CAMO, 0xFFE8ECE0, s * 26.5f, 14, 1.4f, 24.4f, -50, 21f, -63);
            box(r, RUBBER, 0xFF2A2A2E, s * 20.5f, 13, -64.5f, s * 32.5f, 21.5f, -63.2f);
            for (int i = 0; i < 5; i++) {
                float z0 = -46 + i * 17.2f;
                box(r, ARMOR, 0xFFC8CEC0, s * 33.2f, 12.5f, z0, s * 35, 25, z0 + 16);
                box(r, CAMO, 0xFFFFFFFF, s * 35, 14, z0 + 1.2f, s * 35.4f, 24, z0 + 14.8f);
            }
            box(r, ARMOR, 0xFFD6DCCE, s * 32, 12.5f, 40, s * 36, 26, 47);
            slabXZ(r, ARMOR, 0xFFD6DCCE, s * 36, 47, s * 31, 60, 2.2f, 14, 25.5f);
            box(r, RIB, 0xFF8E9484, s * 35.4f, 20, -40, s * 37.6f, 25, -26);
            box(r, STEEL, 0xFF55595F, s * 35.4f, 17.5f, -24, s * 37, 19, -8);
            lamp(r, 0xFFFFF4D0, s * 22, 25, 61.5f, s * 27, 27, 63);
            box(r, DARK, 0xFFFFFFFF, s * 21.5f, 24.5f, 60, s * 27.5f, 27.5f, 61.5f);
            if (fac != 0) { r.sprite(PAINT).tint(fac); r.box(s * 36.1f * XS, 15, 41.5f, s * 36.5f * XS, 24, 46); }
        }
        box(r, CAMO, 0xFFE6EADE, -18, 27, -50, 18, 29, -16);
        box(r, GRILLE, 0xFFFFFFFF, -14, 29, -46, -2.5f, 29.4f, -20);
        box(r, GRILLE, 0xFFFFFFFF, 2.5f, 29, -46, 14, 29.4f, -20);
        box(r, ARMOR, 0xFFB8BEB0, -1.5f, 29, -48, 1.5f, 29.6f, -18);
        for (int s = -1; s <= 1; s += 2) {
            box(r, STEEL, 0xFF404348, s * 15.5f, 29, -52, s * 18, 33, -48);
            cyl(r, STEEL, 0xFF202226, 2, s * 16.75f, 31, -53, 2.0f, 5, 8);
        }
        box(r, RIB, 0xFF7E8470, -17, 29, -15, -10, 31.5f, -7);
        box(r, RIB, 0xFF7E8470, 10, 29, -15, 17, 31.5f, -7);
        box(r, CAMO, 0xFFE6EADE, -20, 27, -16, 20, 27.6f, 28);
        for (int i = 0; i < 4; i++) box(r, TREAD, 0xFFFFFFFF, 21 + i * 2.8f, 27.6f, -30, 22.8f + i * 2.8f, 29.4f, -22);
        cyl(r, ARMOR, 0xFFB0B6A8, 1, 0, 27.6f, 37, 5.6f, 1.6f, 10);
        for (int i = -1; i <= 1; i++) {
            box(r, DARK, 0xFFFFFFFF, i * 5.2f - 1.8f, 27.6f, 42, i * 5.2f + 1.8f, 29.6f, 44.4f);
            glass(r, 0xFF2C5A70, i * 5.2f - 1.4f, 28, 44.4f, i * 5.2f + 1.4f, 29, 44.8f);
        }
    }

    // ------------------------------------------------------------------------------------------------ tracks
    private static void track(RenderCtx r, int s, float tposBlocks) {
        float cx = s * 26f, off = tposBlocks * 16f;
        boolean thrown = s > 0 ? thrownL : thrownR;
        if (thrown) {
            for (int i = 0; i < TLINKS; i++) {
                float f = i / (float) (TLINKS - 1);
                float z = 38f - f * 86f, x = cx + s * (4f + 26f * Mth.sin(f * 2.4f) * (0.4f + 0.6f * f)), y = 0.8f + (f < 0.12f ? (0.12f - f) * 150f : 0f);
                float yawJ = ((i * 37) % 11 - 5) * 1.3f + s * 14f * Mth.sin(f * 2.4f);
                r.push(); tr(r, x, y, z).rotate(1, yawJ, 0, 0, 0);
                if (f < 0.12f) r.rotate(0, -(0.12f - f) * 260f, 0, 0, 0);
                box(r, TREAD, (i & 1) == 0 ? 0xFFB8B8BC : 0xFF9A9AA0, -5.8f, -0.8f, -2.4f, 5.8f, 0.8f, 2.4f);
                box(r, STEEL, 0xFF3C4046, -1.3f, 0.8f, -1.0f, 1.3f, 2.2f, 1.0f);
                r.pop();
            }
        }
        for (int i = 0; !thrown && i < TLINKS; i++) {
            float u = ((i * (TLOOP / TLINKS) + off) % TLOOP + TLOOP) % TLOOP;
            float z, y, ang;
            if (u < TLEN) { z = -TZC + u; y = TCY + TR; ang = 0; }
            else if (u < TLEN + TARC) { float p = (u - TLEN) / TR; z = TZC + TR * Mth.sin(p); y = TCY + TR * Mth.cos(p); ang = p; }
            else if (u < 2 * TLEN + TARC) { z = TZC - (u - TLEN - TARC); y = TCY - TR; ang = (float) Math.PI; }
            else { float p = (u - 2 * TLEN - TARC) / TR; z = -TZC - TR * Mth.sin(p); y = TCY - TR * Mth.cos(p); ang = p + (float) Math.PI; }
            r.push(); tr(r, cx, y, z).rotate(0, ang * Mth.RAD_TO_DEG, 0, 0, 0);
            int tint = (i & 1) == 0 ? 0xFFFFFFFF : 0xFFC4C4C8;
            box(r, TREAD, tint, -5.8f, -0.8f, -2.4f, 5.8f, 0.8f, 2.4f);
            box(r, STEEL, 0xFF3C4046, -1.3f, -3.0f, -1.0f, 1.3f, -0.8f, 1.0f);
            r.pop();
        }
        float spin = off / 8f * Mth.RAD_TO_DEG / 2f;
        float spinRoad = off / 6.5f * Mth.RAD_TO_DEG;
        for (int i = 0; i < 7; i++) {
            float z = -33 + i * 11f;
            r.push(); tr(r, cx, 8, z).rotate(0, spinRoad, 0, 0, 0);
            cyl(r, TIRE, 0xFFD0D0D8, 0, -3.3f, 0, 0, 6.5f, 3.4f, 14);
            cyl(r, TIRE, 0xFFD0D0D8, 0, 3.3f, 0, 0, 6.5f, 3.4f, 14);
            cyl(r, STEEL, 0xFF5A6068, 0, 0, 0, 0, 4.2f, 5.2f, 10);
            cyl(r, STEEL, 0xFF3A3E44, 0, s * 5.2f, 0, 0, 3.0f, 1.2f, 10);
            for (int b = 0; b < 6; b++) {
                r.push().rotate(0, b * 60f, 0, 0, 0);
                box(r, CHROME, 0xFF9A9EA4, s * 5.5f - 0.5f, 1.8f, -0.5f, s * 5.5f + 0.5f, 2.8f, 0.5f);
                r.pop();
            }
            r.pop();
        }
        for (int i = 0; i < 3; i++) {
            r.push(); tr(r, cx, 18.4f, -24 + i * 24f).rotate(0, off / 2.6f * Mth.RAD_TO_DEG, 0, 0, 0);
            cyl(r, IRON, 0xFF50545A, 0, 0, 0, 0, 2.6f, 6.5f, 8);
            box(r, STEEL, 0xFF9096A0, s * 3.3f - 0.4f, 1.0f, -0.4f, s * 3.3f + 0.4f, 2.0f, 0.4f);
            r.pop();
        }
        r.push(); tr(r, cx, TCY, TZC).rotate(0, spin, 0, 0, 0);
        cyl(r, IRON, 0xFF4A4E54, 0, 0, 0, 0, 8.8f, 9f, 14);
        cyl(r, STEEL, 0xFF7A808A, 0, s * 5, 0, 0, 5.4f, 1.4f, 12);
        for (int b = 0; b < 5; b++) { r.push().rotate(0, b * 72, 0, 0, 0); box(r, STEEL, 0xFF30343A, s * 5.4f - 0.5f, 3.2f, -0.5f, s * 5.4f + 0.5f, 5, 0.5f); r.pop(); }
        r.pop();
        r.push(); tr(r, cx, TCY, -TZC).rotate(0, spin * 1.15f, 0, 0, 0);
        cyl(r, IRON, 0xFF4A4E54, 0, 0, 0, 0, 7.8f, 9f, 14);
        for (int b = 0; b < 12; b++) {
            r.push().rotate(0, b * 30f, 0, 0, 0);
            box(r, STEEL, 0xFF5C626A, -4.7f, 7.0f, -1.3f, 4.7f, 9.8f, 1.3f);
            r.pop();
        }
        cyl(r, STEEL, 0xFF7A808A, 0, s * 5, 0, 0, 5.0f, 1.4f, 12);
        r.pop();
        box(r, STEEL, 0xFF2E3238, s * 20, 6, -50, s * 32, 7, 48);
    }

    // ------------------------------------------------------------------------------------------------ turret
    private static void turret(RenderCtx r, TankEntity v, int fac, float gp, float rec, float time) {
        cyl(r, STEEL, 0xFF4A4E54, 1, 0, 1, 0, 17.5f, 2.4f, 18);
        box(r, CAMO, 0xFFFFFFFF, -17, 2, -20, 17, 11, 12);
        for (int s = -1; s <= 1; s += 2) {
            slabXZ(r, ARMOR, 0xFFC4CABC, s * 7.5f, 23, s * 17.5f, 7, 4.4f, 2, 12.4f);
            slabXZ(r, CAMO, 0xFFFFFFFF, s * 7.8f, 23.4f, s * 17.8f, 7.2f, 0.8f, 3, 11.4f);
            for (int i = 0; i < 3; i++) {
                float t = 0.22f + i * 0.27f;
                float px = s * (7.5f + (17.5f - 7.5f) * t), pz = 23 + (7 - 23) * t;
                r.push(); tr(r, px + s * 2.8f, 0, pz).rotate(1, (float) Math.toDegrees(Math.atan2(s * 10 * XS, -16)), 0, 0, 0);
                box(r, ARMOR, 0xFF9AA090, -0.9f, 4, -2.4f, 0.9f, 10.5f, 2.4f);
                r.pop();
            }
        }
        box(r, CAMO, 0xFFE6EADE, -15, 11, -18, 15, 12.6f, 9);
        box(r, CAMO, 0xFFE6EADE, -9, 11, 9, 9, 12.6f, 21);
        slabZY(r, CAMO, 0xFFE0E4D8, 0, 18, 2, 12.6f, 21, 11.2f, 25);
        box(r, CAMO, 0xFFFFFFFF, -16, 3, -34, 16, 11.4f, -20);
        slabZY(r, CAMO, 0xFFE6EADE, 0, 32, 1.6f, 11.4f, -34, 6, -37);
        box(r, DARK, 0xFFFFFFFF, -9, 11.4f, -32, 9, 12.4f, -23);
        box(r, ARMOR, 0xFFB0B6A8, -6, 12.4f, -30, 6, 12.9f, -25);
        for (int s = -1; s <= 1; s += 2) {
            box(r, GRILLE, 0xFFFFFFFF, s * 17, 3.5f, -35, s * 20.5f, 9.5f, -21);
            box(r, STEEL, 0xFF3A3E44, s * 17, 9.5f, -35, s * 20.8f, 10.3f, -21);
            for (int i = 0; i < 4; i++) {
                r.push(); tr(r, s * 17.6f, 6.2f + (i / 2) * 2.8f, 5 + (i % 2) * 3.2f).rotate(1, s * 22f, 0, 0, 0);
                r.sprite(STEEL).tint(c(0xFF2A2D32)).cylinder(2, 0, 0, 3.2f, 1.1f, 6.4f, 6);
                r.pop();
            }
            box(r, STEEL, 0xFF30343A, s * 17, 5, 4, s * 18.4f, 11, 12);
        }
        box(r, ARMOR, 0xFFB8BEB0, 4.5f, 12.6f, 3, 11.5f, 17.5f, 12.5f);
        glass(r, 0xFF3A7A98, 5.2f, 14.2f, 12.5f, 10.8f, 16.6f, 13);
        box(r, DARK, 0xFFFFFFFF, 5.2f, 17.5f, 3.6f, 10.8f, 18.1f, 11.6f);
        cyl(r, ARMOR, 0xFFB0B6A8, 1, 9, 12.6f, -10, 5.2f, 1.6f, 12);
        cyl(r, DARK, 0xFFFFFFFF, 1, 9, 14.2f, -10, 4.2f, 0.8f, 12);
        box(r, STEEL, 0xFF2A2D32, 7.5f, 15, -10.6f, 10.5f, 15.8f, -9.4f);
        box(r, STEEL, 0xFF30343A, -4, 12.6f, 12, 4, 14.8f, 17);
        glass(r, 0xFFB04040, -1.2f, 13.2f, 17, 1.2f, 14.4f, 17.4f);
        // commander cupola (right rear)
        cyl(r, ARMOR, 0xFFB0B6A8, 1, -9, 12.6f, -9, 5.6f, 3.4f, 12);
        cyl(r, DARK, 0xFFFFFFFF, 1, -9, 16.1f, -9, 5.2f, 0.9f, 12);
        for (int i = 0; i < 4; i++) {
            r.push().rotate(1, i * 90f + 45f, -9 * XS, 0, -9);
            glass(r, 0xFF2C5A70, -10.6f, 13.8f, -3.2f, -7.4f, 15.2f, -2.8f);
            r.pop();
        }
        r.push().rotate(0, -68, 0, 17, -14.5f);
        box(r, ARMOR, 0xFFB0B6A8, -13.5f, 17, -17f, -4.5f, 17.9f, -12.5f);
        r.pop();
        if (!dead) crew(r, time);
        box(r, STEEL, 0xFF2E3238, -3.4f, 16.5f, -8, -1.6f, 19, -2);
        cyl(r, STEEL, 0xFF202226, 2, -2.5f, 18, 6, 0.8f, 18, 6);
        box(r, YELLOW, 0xFFB08A30, -4.6f, 15.6f, -6, -1.6f, 17.4f, -2);
        for (int s = -1; s <= 1; s += 2) {
            box(r, STEEL, 0xFF2A2D32, s * 14 - 2, 11.4f, -31, s * 14 + 2, 13, -27);
            cyl(r, STEEL, 0xFF16181B, 1, s * 14, 28, -29, 0.4f / XS, 31, 4);
        }
        if (fac != 0 && !dead) {
            for (int i = 0; i < 4; i++) {
                float w = Mth.sin(time * 0.35f - i * 0.9f) * (0.6f + i * 0.35f);
                r.sprite(PAINT).tint(fac).box(14 * XS - 0.4f, 38 + w * 0.3f, -31 - i * 2.4f, 14 * XS + 0.4f, 43, -33.4f - i * 2.4f);
            }
            r.sprite(PAINT).tint(0xFFE8E8E8).box(14 * XS - 0.5f, 44.2f, -29.3f, 14 * XS + 0.5f, 45, -28.5f);
        }
        if (fac != 0) {
            int n = v.number();
            drawNumber(r, n, 1);
            drawNumber(r, n, -1);
            r.sprite(PAINT).tint(fac);
            for (int s = -1; s <= 1; s += 2) r.box(s * 17.05f * XS, 2.4f, -19, s * 17.25f * XS, 3.8f, 8);
            r.box(-5 * XS, 12.65f, -3, 5 * XS, 12.8f, 6);
        }
        r.push().rotate(0, -gp, 0, 8, 20);
        gun(r, v, rec);
        r.pop();
    }

    private static void crew(RenderCtx r, float time) {
        float sway = Mth.sin(time * 0.06f) * 0.4f;
        r.push().translate(sway * 0.3f, 0, 0);
        box(r, CAMO, 0xFF7D8A5E, -12, 14, -12, -6, 22, -6.6f);
        box(r, STEEL, 0xFF3A3E44, -12.3f, 17, -12.3f, -5.7f, 19, -6.3f);
        box(r, CAMO, 0xFF6C7852, -13.8f, 17, -11, -12, 21, -8.5f);
        box(r, CAMO, 0xFF6C7852, -6, 17.5f, -11, -4.2f, 21, -8.5f);
        box(r, PAINT, 0xFFD9A57F, -4.6f, 18, -9, -3, 19.6f, -5);
        box(r, PAINT, 0xFFD9A57F, -11, 22, -10.4f, -7, 26, -6.6f);
        box(r, DARK, 0xFFFFFFFF, -11.2f, 24.1f, -7.2f, -6.8f, 25.2f, -6.2f);
        glass(r, 0xFF3A7A98, -10.4f, 24.3f, -6.15f, -7.6f, 25.0f, -5.95f);
        box(r, CAMO, 0xFF4B5A3A, -11.6f, 25.6f, -11, -6.4f, 27.6f, -6.2f);
        box(r, CAMO, 0xFF4B5A3A, -11.2f, 27.6f, -10.4f, -6.8f, 28.2f, -6.8f);
        box(r, DARK, 0xFFFFFFFF, -11.9f, 23.6f, -9.5f, -11.5f, 25.2f, -7.6f);
        r.pop();
    }

    private static final String[] FONT = {"111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001",
            "111100111001111", "111100111101111", "111001001001001", "111101111101111", "111101111001111"};
    private static void drawNumber(RenderCtx r, int n, int side) {
        String s = Integer.toString(Math.max(0, n) % 1000);
        while (s.length() < 3) s = "0" + s;
        float cell = 1.4f, gap = 1.1f, charW = 3 * cell + gap;
        r.sprite(PAINT).tint(c(0xFFF0F0F0));
        for (int d = 0; d < 3; d++) {
            String g = FONT[s.charAt(d) - '0'];
            for (int row = 0; row < 5; row++) for (int col = 0; col < 3; col++) {
                if (g.charAt(row * 3 + col) != '1') continue;
                float along = d * charW + col * cell;
                float z0 = side > 0 ? 4 - along - cell : -12 + along;
                float y1 = 10.8f - row * cell;
                r.box(side * 17.02f * XS, y1 - cell, z0, side * 17.32f * XS, y1, z0 + cell);
            }
        }
    }

    private static void gun(RenderCtx r, TankEntity v, float rec) {
        float back = 9f * rec;
        box(r, ARMOR, 0xFFB8BEB0, -7.5f, 3, 18.5f, 7.5f, 13, 25);
        box(r, CAMO, 0xFFFFFFFF, -6.8f, 3.4f, 24.6f, 6.8f, 12.6f, 25.6f);
        box(r, RUBBER, 0xFF2A2A2E, -5.6f, 4.6f, 25.6f, 5.6f, 11.4f, 28);
        cyl(r, IRON, 0xFF3A3E44, 2, 0, 8, 33 - back * 0.3f, 3.6f, 12, 10);
        float z0 = 27 - back, z1 = GUN_END - back;
        cyl(r, STEEL, 0xFF42464C, 2, 0, 8, (z0 + z1) / 2, 2.3f, z1 - z0, 10);
        for (float z : new float[]{44, 56, 78, 88}) cyl(r, STEEL, 0xFF2E3238, 2, 0, 8, z - back, 2.9f, 1.2f, 10);
        cyl(r, STEEL, 0xFF5A5F66, 2, 0, 8, 65 - back, 3.5f, 15, 10);
        cyl(r, STEEL, 0xFF2A2D32, 2, 0, 8, 57.5f - back, 3.8f, 1.2f, 10);
        cyl(r, STEEL, 0xFF2A2D32, 2, 0, 8, 72.5f - back, 3.8f, 1.2f, 10);
        cyl(r, STEEL, 0xFF30343A, 2, 0, 8, (GUN_END - 4.5f) - back, 3.3f, 9, 8);
        for (int i = 0; i < 3; i++) for (int s = -1; s <= 1; s += 2) box(r, DARK, 0xFFFFFFFF, s * 3.1f / XS - 0.4f, 7, GUN_END - 7.5f + i * 2.6f - back, s * 3.1f / XS + 0.4f, 9, GUN_END - 6.3f + i * 2.6f - back);
        box(r, DARK, 0xFFFFFFFF, -0.5f, 10.8f, GUN_END - 8 - back, 0.5f, 11.4f, GUN_END - back);
        box(r, STEEL, 0xFF30343A, -11.5f, 6, 18, -7.5f, 10.5f, 26);
        cyl(r, STEEL, 0xFF202226, 2, -9.5f, 8.2f, 33, 0.9f, 16, 6);
        if (v.flag(VehicleBase.F_FIRE) && !dead) lamp(r, 0xFFFFD060, -10.4f, 7.3f, 41, -8.6f, 9.1f, 44.5f);
        if (v.flash > 0 && !dead) {
            float k = v.flash / 3f, zt = GUN_END - back;
            r.push().sprite(FLAME).tint(0xFFFFFFFF).glow(true);
            r.cone(2, 0, 8, zt + 14 * k, 2.2f, 6.5f * k + 1, 24 * k + 6, 10);
            r.cone(2, 0, 8, zt + 7, 4.2f, 0.6f, 14, 8);
            r.tint(0xFFFFF4C0).box(-3.5f * k, 8 - 3.5f * k, zt + 1, 3.5f * k, 8 + 3.5f * k, zt + 4);
            r.glow(false).pop();
        }
    }
}
