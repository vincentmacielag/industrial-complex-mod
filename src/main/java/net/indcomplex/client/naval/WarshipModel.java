/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.NavalWar;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.minecraft.util.Mth;

public final class WarshipModel {
    private WarshipModel() {}
    static final int GREY = 0xFF8E9AA6, DECKC = 0xFF4F565D, OLIVE = 0xFF6E7A58, WHITE = 0xFFFFFFFF;
    static final String[] GLYPH = { "111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001",
            "111100111001111", "111100111101111", "111001001001001", "111101111101111", "111101111001111" };

    // hull profile in px
    private static float half(float z, float L, float hb) {
        float zb = 0.2f * L, h = L * 0.5f;
        if (z > zb) { float t = Math.min(1f, (z - zb) / (h - zb)); return Math.max(1.2f, hb * (float) Math.pow(1 - Math.pow(t, 2.2), 0.6)); }
        if (z < -0.36f * L) { float t = Math.min(1f, (-0.36f * L - z) / (0.14f * L)); return hb * (1f - 0.1f * t); }
        return hb;
    }
    private static float top(float z, float L, float D) {
        float zs = 0.22f * L;
        if (z > zs) { float t = (z - zs) / (L * 0.5f - zs); return D + 14f * t * t; }
        return D;
    }

    private static RenderCtx S(RenderCtx r, String sprite, int tint) { return r.sprite(sprite).tint(tint); }

    public static void render(WarShip s, RenderCtx r, float pt) {
        WarClass c = s.cls();
        final float k = c.k;
        float L = c.len / k * 16f, hb = c.half / k * 16f, W = c.draft / k * 16f, D = c.deck / k * 16f;
        r.push().scale(k);
        float time = s.tickCount + pt;
        int hull = s.hurtFlash > 0 ? 0xFFFFE6DE : (c.player() ? OLIVE : GREY);
        int fcol = NavalWar.color(s.faction());
        var mc = net.minecraft.client.Minecraft.getInstance();   // null in headless pictures (look.py)
        boolean detail = mc == null || mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(s.position()) < 110 * 110;

        var mesh = MeshDraw.pick("war_" + c.id);
        if (mesh != null) {
            mesh(s, r, c, mesh, ShipRenderer.far(s, c.len * 0.5), D, fcol, pt, time);
            ShipMissileModel.racks(s, r, D);
            VlsModel.render(s, r, D, pt);   // 043 navy
            if (detail) number(r, s.hullNumber(), 0.12f * L, W + 0.32f * Math.min(16f / k, W * 0.28f) + 1.2f, (D - W) * 0.13f, hb);
            r.pop();
            r.noTint().glow(false);
            return;
        }

        // ---------------------------------------------------------------- hull
        ShipHull.F half = z -> half(z, L, hb);
        ShipHull.F step = z -> z > 0.2f * L ? Math.max(1.5f, L / 36f) : L / 7f;
        float h2 = L * 0.5f;
        S(r, "paint_red", 0xFFA85A52);
        ShipHull.layer(r, -h2, h2, step, half, 0.8f, z -> 0f, z -> W - 2.5f, true);
        S(r, "paint_dark", 0xFF3A4048);
        ShipHull.layer(r, -h2, h2, step, half, 0.93f, z -> W - 2.5f, z -> W + 3.5f, false);
        S(r, "paint_light", hull);
        ShipHull.layer(r, -h2, h2, step, half, 1.0f, z -> W + 3.5f, z -> top(z, L, D) - 1f, false);
        S(r, "concrete", DECKC);
        ShipHull.deck(r, -h2, h2, step, half, 0.985f, z -> top(z, L, D), 1f);
        S(r, "paint_light", hull);
        ShipHull.bulwark(r, -h2 + 4, h2 - 4, step, half, 0.985f, z -> top(z, L, D), 3.6f, 1.2f);
        // transom
        S(r, "paint_light", hull).box(-hb * 0.9f, W - 2f, -h2 - 0.6f, hb * 0.9f, D, -h2, 4);
        // sheer stripe
        S(r, "paint_white", 0xFFE8ECEF);
        ShipHull.layer(r, -h2, h2, step, half, 1.008f, z -> top(z, L, D) - 2.6f, z -> top(z, L, D) - 1.5f, false);
        r.noTint();

        // hull number on the bow
        if (detail) number(r, s.hullNumber(), 0.12f * L, W + 7f, Math.max(0.55f, Math.min(2.2f, (D - W - 6f) / 6f)), hb);

        switch (c) {
            case PATROL -> patrol(r, s, L, hb, W, D, hull, time, fcol, detail);
            case CORVETTE -> corvette(r, s, L, hb, W, D, hull, time, fcol, detail);
            case FRIGATE -> frigate(r, s, L, hb, W, D, hull, time, fcol, detail);
            case DESTROYER -> destroyer(r, s, L, hb, W, D, hull, time, fcol, detail);
            default -> gunboat(r, s, L, hb, W, D, hull, time, fcol, detail);
        }
        // weapons
        for (int i = 0; i < c.mounts.length; i++) mount(r, s, c, i, hull, pt, time);
        ShipMissileModel.racks(s, r, D);
        r.pop();
        r.noTint().glow(false);
    }

    // ---------------------------------------------------------------- mesh drawing (same places, angles and recoil as the boxes)
    private static final int WHITE_TINT = 0xFFFFFFFF, HURT = 0xFFFFE6DE;

    private static void mesh(WarShip s, RenderCtx r, WarClass c, Mesh m, boolean far, float D, int fcol, float pt, float time) {
        int col = s.hurtFlash > 0 ? HURT : WHITE_TINT;
        MeshDraw.part(r, m, far, "body", col, false);
        MeshDraw.part(r, m, far, "fac", fcol, false);
        float M = 16f / c.k;
        switch (c) {
            case PATROL -> { spin(r, m, far, "radar", 0, D + 31f, -25f, time * 14f); pennant(r, 0, D + 29f, -26.2f, M * 0.7f, fcol, time); }
            case CORVETTE -> { spin(r, m, far, "radar", 0, D + 72f, -0.6f, time * 12f); pennant(r, 0, D + 14.2f, -159f, M, fcol, time); pennant(r, 0, D + 90f, -6.4f, M * 0.8f, fcol, time); }
            case FRIGATE -> { spin(r, m, far, "radar", 0, D + 112f, 72f, time * 6f); pennant(r, 0, D + 18f, -255f, M, fcol, time); pennant(r, 0, D + 107f, 70f, M * 0.8f, fcol, time); }
            case DESTROYER -> {
                spin(r, m, far, "radar", 0, D + 150f, 84f, time * 9f); spin(r, m, far, "radar2", 0, D + 138f, 84f, time * -22f);
                pennant(r, 0, D + 18.8f, -351f, M * 1.1f, fcol, time); pennant(r, 0, D + 165f, 83.4f, M * 0.8f, fcol, time);
            }
            default -> { spin(r, m, far, "radar", 0, D + 52f, -30f, time * 13f); pennant(r, 0, D + 47f, -32f, M * 0.8f, fcol, time); }
        }
        for (int i = 0; i < c.mounts.length; i++) meshMount(s, r, c, m, far, i, col, pt);
    }

    private static void spin(RenderCtx r, Mesh m, boolean far, String part, float x, float y, float z, float deg) {
        r.push().translate(x, y, z).rotate(1, deg, 0, 0, 0);
        MeshDraw.part(r, m, far, part);
        r.pop();
    }

    /** the nation's flag streaming aft from its staff; u = pixels per metre */
    private static void pennant(RenderCtx r, float x, float yTop, float z, float u, int color, float time) {
        float seg = 0.6f * u, h = 1.5f * u;
        for (int k = 0; k < 4; k++) {
            float wv = (float) Math.sin(time * 0.35f - k * 1.1f) * (0.03f + k * 0.05f) * u, zz = z - k * seg;
            S(r, "paint_white", color).box(x - 0.04f * u + wv, yTop - h, zz - seg, x + 0.04f * u + wv, yTop, zz);
            S(r, "paint_white", 0xFFF2F2F2).box(x - 0.05f * u + wv, yTop - h * 0.6f, zz - seg, x + 0.05f * u + wv, yTop - h * 0.4f, zz);
        }
        r.noTint();
    }

    private static void meshMount(WarShip s, RenderCtx r, WarClass c, Mesh mesh, boolean far, int i, int col, float pt) {
        WarClass.Mount m = c.mounts[i];
        float yaw = Mth.lerp(pt, s.mYawO[i], s.mYaw[i]), pitch = Mth.lerp(pt, s.mPitchO[i], s.mPitch[i]);
        float rec = Mth.lerp(pt, s.recoilO[i], s.recoil[i]);
        int fl = s.flash[i];
        r.push().translate(m.x() / c.k * 16f, m.y() / c.k * 16f, m.z() / c.k * 16f).scale(mountScale(c));
        switch (m.type()) {
            case WarClass.GUN -> {
                MeshDraw.part(r, mesh, far, "ring", col, false);
                r.push().rotate(1, -yaw, 0, 0, 0);
                MeshDraw.part(r, mesh, far, "turret", col, false);
                r.push().rotate(0, pitch, 0, 7.5f, 7.5f).translate(0, 0, -rec * 6f);
                MeshDraw.part(r, mesh, far, "barrel", col, false);
                if (fl > 0) {
                    boolean twin = c == WarClass.DESTROYER;
                    for (int b = 0; b < (twin ? 2 : 1); b++) {
                        float bx = twin ? (b == 0 ? -3f : 3f) : 0f;
                        S(r, "flame", WHITE).glow(true);
                        r.box(bx - 5f, 6.4f, 45f, bx + 5f, 8.6f, 58f).box(bx - 1.1f, 2.5f, 45f, bx + 1.1f, 12.5f, 58f).box(bx - 2.6f, 5f, 45f, bx + 2.6f, 10f, 66f);
                        r.glow(false);
                    }
                }
                r.pop().pop();
            }
            case WarClass.ROCKET -> {
                r.push().rotate(1, -yaw, 0, 0, 0);
                MeshDraw.part(r, mesh, far, "launcher", col, false);
                r.push().rotate(0, pitch, 0, 9f, 0f).translate(0, 0, -rec * 3f);
                MeshDraw.part(r, mesh, far, "tubes", col, false);
                if (fl > 0) { S(r, "flame", WHITE).glow(true).box(-9f, 8f, 21.5f, 9f, 18f, 32f).glow(false); }
                r.pop().pop();
            }
            default -> {
                r.push().rotate(1, -yaw, 0, 6f, 0);
                MeshDraw.part(r, mesh, far, "mg", col, false);
                r.push().translate(0, 0, -rec * 2f);
                MeshDraw.part(r, mesh, far, "mgbarrel", col, false);
                if (fl > 0) { S(r, "flame", WHITE).glow(true).box(-1.8f, 7f, 18.4f, 1.8f, 9f, 23f).glow(false); }
                r.pop().pop();
            }
        }
        r.pop();
        r.noTint().glow(false);
    }
    private static float mountScale(WarClass c) { return c == WarClass.DESTROYER ? 1.4f : c == WarClass.FRIGATE ? 1.2f : c == WarClass.GUNBOAT ? 0.9f : 1.0f; }

    // ---------------------------------------------------------------- pieces
    private static void number(RenderCtx r, int n, float zc, float y0, float ps, float hb) {
        int[] d = { n / 10, n % 10 };
        S(r, "paint_white", 0xFFF4F4F0);
        for (int side = -1; side <= 1; side += 2) {
            for (int k = 0; k < 2; k++) {
                String g = GLYPH[d[k]];
                for (int ry = 0; ry < 5; ry++) for (int cx = 0; cx < 3; cx++) {
                    if (g.charAt(ry * 3 + cx) != '1') continue;
                    float along = k * 4 + cx + 0.5f;                       // left-to-right text coordinate (0..7)
                    float z = side > 0 ? zc + (3.5f - along) * ps : zc + (along - 3.5f) * ps;
                    float y = y0 + (4 - ry) * ps;
                    if (side > 0) r.box(hb + 0.05f, y, z - ps / 2, hb + 0.6f, y + ps, z + ps / 2, 32);
                    else r.box(-hb - 0.6f, y, z - ps / 2, -hb - 0.05f, y + ps, z + ps / 2, 16);
                }
            }
        }
        r.noTint();
    }

    private static void house(RenderCtx r, float hw, float y0, float y1, float z0, float z1, int tint) {
        S(r, "paint_light", tint).box(-hw, y0, z0, hw, y1, z1);
        S(r, "paint_dark", 0xFF565E66).box(-hw - 1.2f, y1, z0 - 1.2f, hw + 1.2f, y1 + 1.4f, z1 + 1.2f);
        r.noTint();
    }
    private static void windows(RenderCtx r, float hw, float y0, float y1, float z0, float z1) {
        S(r, "glass", 0xFF2F4A63);
        r.box(-hw + 2.5f, y0, z1, hw - 2.5f, y1, z1 + 0.45f, 8);
        r.box(hw, y0, z0 + 3, hw + 0.45f, y1, z1 - 3, 32).box(-hw - 0.45f, y0, z0 + 3, -hw, y1, z1 - 3, 16);
        r.noTint();
    }
    private static void mast(RenderCtx r, float x, float z, float y0, float y1, float rad) {
        S(r, "steel_bare", 0xFFC8CDD2).cylinder(1, x, (y0 + y1) / 2, z, rad, y1 - y0, 8);
        r.noTint();
    }
    private static void radar(RenderCtx r, float x, float y, float z, float w, float time, float speed) {
        r.push().rotate(1, time * speed, x, y, z);
        S(r, "paint_dark", 0xFF40464E).box(x - w, y, z - 0.9f, x + w, y + 2.6f, z + 0.9f);
        S(r, "steel_bare", 0xFFBFC4C9).box(x - w, y + 2.6f, z - 0.5f, x + w, y + 3.2f, z + 0.5f);
        r.pop();
        S(r, "steel_bare", 0xFF9AA0A6).box(x - 0.9f, y - 3f, z - 0.9f, x + 0.9f, y, z + 0.9f);
        r.noTint();
    }
    private static void flag(RenderCtx r, float x, float y, float z, int color, float time) {
        S(r, "steel_bare", 0xFFB0B5BA).box(x - 0.3f, y, z - 0.3f, x + 0.3f, y + 14f, z + 0.3f);
        for (int k = 0; k < 4; k++) {
            float wv = (float) Math.sin(time * 0.35f - k * 1.1f) * (0.6f + k * 0.35f);
            float zz = z - 0.4f - k * 4.2f;
            S(r, "paint_white", color).box(x - 0.45f + wv * 0.25f, y + 6.5f, zz - 4.2f, x + 0.45f + wv * 0.25f, y + 14f, zz);
            // white cross bar
            S(r, "paint_white", 0xFFF2F2F2).box(x - 0.5f + wv * 0.25f, y + 9.5f, zz - 4.2f, x + 0.5f + wv * 0.25f, y + 10.8f, zz);
        }
        r.noTint();
    }
    private static void rail(RenderCtx r, float x, float y, float z0, float z1) {
        S(r, "chrome", 0xFFD0D4D8).box(x - 0.3f, y, z0 - 0.3f, x + 0.3f, y + 6f, z0 + 0.3f).box(x - 0.3f, y, z1 - 0.3f, x + 0.3f, y + 6f, z1 + 0.3f)
                .box(x - 0.25f, y + 5.6f, z0, x + 0.25f, y + 6.1f, z1);
        r.noTint();
    }

    // ---------------------------------------------------------------- weapon mounts
    private static void mount(RenderCtx r, WarShip s, WarClass c, int i, int hull, float pt, float time) {
        WarClass.Mount m = c.mounts[i];
        float yaw = Mth.lerp(pt, s.mYawO[i], s.mYaw[i]), pitch = Mth.lerp(pt, s.mPitchO[i], s.mPitch[i]);
        float rec = Mth.lerp(pt, s.recoilO[i], s.recoil[i]);
        int fl = s.flash[i];
        float f = mountScale(c);
        r.push().translate(m.x() / c.k * 16f, m.y() / c.k * 16f, m.z() / c.k * 16f).scale(f);
        switch (m.type()) {
            case WarClass.GUN -> {
                S(r, "steel_bare", 0xFF7C838A).cylinder(1, 0, 1.5f, 0, 10.5f, 3f, 12);
                r.push().rotate(1, -yaw, 0, 0, 0);
                S(r, "paint_light", hull).box(-8.5f, 3f, -11f, 8.5f, 10.5f, 7.5f);
                S(r, "paint_light", hull).box(-7.5f, 10.5f, -9f, 7.5f, 13f, 3f);
                r.push().rotate(0, -30f, 0, 10.5f, 5f);
                S(r, "paint_light", hull).box(-7.5f, 3.5f, 5f, 7.5f, 11f, 8f);
                r.pop();
                S(r, "paint_dark", 0xFF4A5159).box(-6f, 3f, -15f, 6f, 9.5f, -11f);
                // hatch + sight
                S(r, "paint_dark", 0xFF33393F).box(-2f, 13f, -7f, 2f, 13.8f, -3f);
                S(r, "glass", 0xFF30485C).box(3.5f, 11f, 3.2f, 6.5f, 13f, 5f);
                int barrels = c == WarClass.DESTROYER ? 2 : 1;
                r.push().rotate(0, pitch, 0, 7.5f, 7.5f);
                r.translate(0, 0, -rec * 6f);
                for (int b = 0; b < barrels; b++) {
                    float bx = barrels == 1 ? 0f : (b == 0 ? -3f : 3f);
                    S(r, "carbon", 0xFF3A3F45).cylinder(2, bx, 7.5f, 11f, 3.1f, 9f, 8);
                    S(r, "steel_bare", 0xFFA9B0B7).cylinder(2, bx, 7.5f, 28f, 1.6f, 30f, 8);
                    S(r, "carbon", 0xFF3A3F45).cylinder(2, bx, 7.5f, 43.5f, 2.2f, 3f, 8);
                    if (fl > 0) {
                        S(r, "flame", WHITE).glow(true);
                        r.box(bx - 5f, 6.4f, 45f, bx + 5f, 8.6f, 58f).box(bx - 1.1f, 2.5f, 45f, bx + 1.1f, 12.5f, 58f).box(bx - 2.6f, 5f, 45f, bx + 2.6f, 10f, 66f);
                        r.glow(false);
                    }
                }
                r.pop();
                r.pop();
            }
            case WarClass.ROCKET -> {
                S(r, "steel_bare", 0xFF7C838A).cylinder(1, 0, 1.5f, 0, 8f, 3f, 12);
                r.push().rotate(1, -yaw, 0, 0, 0);
                S(r, "paint_dark", 0xFF4A5159).box(-7f, 3f, -7f, 7f, 8f, 7f);
                r.push().rotate(0, pitch, 0, 9f, 0f);
                r.translate(0, 0, -rec * 3f);
                S(r, "paint_light", hull).box(-10f, 8f, -12f, 10f, 11f, 16f).box(-10f, 17f, -12f, 10f, 19f, 16f);
                S(r, "paint_light", hull).box(-10f, 8f, -12f, -8f, 19f, 16f).box(8f, 8f, -12f, 10f, 19f, 16f);
                for (int row = 0; row < 2; row++) for (int col = 0; col < 4; col++) {
                    float tx = -6f + col * 4f, ty = 10.5f + row * 5f;
                    S(r, "steel_bare", 0xFF9AA1A8).cylinder(2, tx, ty, 6f, 1.9f, 30f, 8);
                    S(r, "paint_red", 0xFFB04A3A).cylinder(2, tx, ty, 21.2f, 1.4f, 0.8f, 8);
                }
                if (fl > 0) { S(r, "flame", WHITE).glow(true).box(-9f, 8f, 21f, 9f, 18f, 32f).glow(false); }
                r.pop();
                r.pop();
            }
            default -> {
                S(r, "steel_bare", 0xFF8C939A).cylinder(1, 0, 3f, 0, 1.5f, 6f, 6);
                r.push().rotate(1, -yaw, 0, 6f, 0);
                S(r, "paint_dark", 0xFF40474F).box(-2.2f, 6f, -3f, 2.2f, 10f, 4f);
                r.push().translate(0, 0, -rec * 2f);
                S(r, "steel_bare", 0xFFB5BBC1).cylinder(2, 0, 8f, 11f, 0.75f, 14f, 6);
                S(r, "paint_dark", 0xFF2E3338).box(-1.2f, 9.5f, -1f, 1.2f, 12f, 4f);   // ammo can
                if (fl > 0) { S(r, "flame", WHITE).glow(true).box(-1.8f, 7f, 18f, 1.8f, 9f, 23f).glow(false); }
                r.pop();
                S(r, "steel_bare", 0xFF8C939A).box(-4f, 6f, 5.2f, 4f, 14f, 6f);   // shield
                r.pop();
            }
        }
        r.pop();
        r.noTint().glow(false);
    }

    // ---------------------------------------------------------------- classes
    private static void patrol(RenderCtx r, WarShip s, float L, float hb, float W, float D, int hull, float time, int fcol, boolean detail) {
        house(r, 11f, D, D + 13f, -34f, -6f, hull);
        windows(r, 11f, D + 4f, D + 11f, -34f, -6f);
        S(r, "paint_dark", 0xFF565E66).box(-12.5f, D + 13f, -36f, 12.5f, D + 14.6f, -4f);
        mast(r, 0, -20f, D + 14.6f, D + 31f, 0.9f);
        radar(r, 0, D + 31f, -20f, 6f, time, 14f);
        flag(r, 0, D + 34.5f, -20f, fcol, time);
        S(r, "paint_dark", 0xFF3A4048).box(-9f, D, -60f, 9f, D + 3f, -40f);
        for (int sd = -1; sd <= 1; sd += 2) {
            S(r, "carbon", 0xFF2A2E33).box(sd * 8f - 3f, D - 6f, -TAIL(L), sd * 8f + 3f, D + 6f, -TAIL(L) + 6f);
        }
        S(r, "paint_light", hull).box(-3f, D, 42f, 3f, 24f, 49f);
        r.noTint();
    }
    private static float TAIL(float L) { return L * 0.5f + 4f; }

    private static void corvette(RenderCtx r, WarShip s, float L, float hb, float W, float D, int hull, float time, int fcol, boolean detail) {
        house(r, 24f, D, D + 22f, -34f, 26f, hull);
        windows(r, 24f, D + 8f, D + 17f, -34f, 26f);
        house(r, 19f, D + 22f, D + 37f, -22f, 22f, hull);
        windows(r, 19f, D + 25f, D + 34f, -22f, 22f);
        S(r, "paint_dark", 0xFF565E66).box(-21f, D + 38.4f, -26f, 21f, D + 40f, 26f);
        // bridge wings (MG sponsons at x = +-23, z = -6)
        for (int sd = -1; sd <= 1; sd += 2) {
            S(r, "paint_dark", 0xFF565E66).box(sd * 24f - 5f, D + 24f, -16f, sd * 24f + 5f, D + 27f, 6f);
            rail(r, sd * 28.5f, D + 27f, -16f, 6f);
        }
        // aft deckhouse + funnel
        house(r, 18f, D, D + 22f, -76f, -40f, hull);
        windows(r, 18f, D + 9f, D + 16f, -76f, -40f);
        r.push().rotate(0, -6f, 0, D + 22f, -56f);
        S(r, "paint_light", 0xFF70777E).box(-7.5f, D + 22f, -64f, 7.5f, D + 52f, -48f);
        S(r, "paint_white", fcol).box(-7.7f, D + 40f, -64.2f, 7.7f, D + 44f, -47.8f);
        S(r, "paint_dark", 0xFF22262A).box(-7.7f, D + 50f, -64.2f, 7.7f, D + 52.6f, -47.8f);
        r.pop();
        mast(r, 0, 6f, D + 40f, D + 72f, 1.3f);
        S(r, "steel_bare", 0xFFC8CDD2).box(-13f, D + 57f, 5f, 13f, D + 58.2f, 7f);
        radar(r, 0, D + 72f, 6f, 9f, time, 12f);
        flag(r, 0, D + 76f, 6f, fcol, time);
        // aft deck: depth-charge racks and life rafts
        S(r, "paint_dark", 0xFF3A4048).box(-14f, D, -128f, -4f, D + 6f, -108f).box(4f, D, -128f, 14f, D + 6f, -108f);
        S(r, "paint_yellow", 0xFFE2792B).cylinder(2, -22f, D + 4f, -96f, 4f, 16f, 8).cylinder(2, 22f, D + 4f, -96f, 4f, 16f, 8);
        S(r, "paint_light", hull).box(-6f, D, 40f, 6f, D + 8f, 54f);   // anchor windlass house
        for (int sd = -1; sd <= 1; sd += 2) rail(r, sd * (hb - 2f), D + 3.6f, -140f, -80f);
        r.noTint();
    }

    private static void frigate(RenderCtx r, WarShip s, float L, float hb, float W, float D, int hull, float time, int fcol, boolean detail) {
        house(r, 30f, D, D + 28f, 34f, 100f, hull);
        windows(r, 30f, D + 10f, D + 22f, 34f, 100f);
        house(r, 24f, D + 28f, D + 46f, 50f, 96f, hull);
        windows(r, 24f, D + 31f, D + 43f, 50f, 96f);
        S(r, "paint_dark", 0xFF565E66).box(-26f, D + 47.4f, 46f, 26f, D + 49f, 100f);
        for (int sd = -1; sd <= 1; sd += 2) {
            S(r, "paint_dark", 0xFF565E66).box(sd * 34f - 5f, D + 22f, 54f, sd * 34f + 5f, D + 25.6f, 78f);
            rail(r, sd * 38.5f, D + 25.6f, 54f, 78f);
        }
        house(r, 30f, D, D + 40f, -70f, 28f, hull);
        windows(r, 30f, D + 14f, D + 28f, -70f, 28f);
        // funnel
        r.push().rotate(0, -5f, 0, D + 40f, -87f);
        S(r, "paint_light", 0xFF70777E).box(-14f, D + 40f, -100f, 14f, D + 76f, -74f);
        S(r, "paint_white", fcol).box(-14.2f, D + 58f, -100.2f, 14.2f, D + 64f, -73.8f);
        S(r, "paint_dark", 0xFF22262A).box(-14.2f, D + 73f, -100.2f, 14.2f, D + 76.6f, -73.8f);
        r.pop();
        // mast + sensors
        mast(r, 0, 72f, D + 49f, D + 112f, 2.2f);
        S(r, "steel_bare", 0xFFC8CDD2).box(-16f, D + 80f, 71f, 16f, D + 81.4f, 73f);
        S(r, "paint_white", 0xFFE4E7EA).box(-6f, D + 84f, 66f, 6f, D + 94f, 78f);
        radar(r, 0, D + 112f, 72f, 22f, time, 10f);
        flag(r, 0, D + 117f, 72f, fcol, time);
        // helideck aft
        S(r, "concrete", 0xFF3A4046).box(-34f, D, -232f, 34f, D + 0.9f, -178f);
        S(r, "paint_white", 0xFFEDEDED).box(-10f, D + 0.9f, -216f, -7f, D + 1.5f, -194f).box(7f, D + 0.9f, -216f, 10f, D + 1.5f, -194f).box(-7f, D + 0.9f, -206f, 7f, D + 1.5f, -203f);
        S(r, "paint_light", hull).box(-6f, D, 60f, 6f, D + 8f, 76f);
        for (int sd = -1; sd <= 1; sd += 2) { rail(r, sd * (hb - 2f), D + 3.6f, -230f, -140f); rail(r, sd * (hb - 2f), D + 3.6f, 110f, 200f); }
        r.noTint();
    }

    private static void destroyer(RenderCtx r, WarShip s, float L, float hb, float W, float D, int hull, float time, int fcol, boolean detail) {
        house(r, 36f, D, D + 30f, 24f, 120f, hull);
        windows(r, 36f, D + 11f, D + 25f, 24f, 120f);
        house(r, 30f, D + 30f, D + 54f, 40f, 116f, hull);
        windows(r, 30f, D + 34f, D + 50f, 40f, 116f);
        S(r, "paint_dark", 0xFF565E66).box(-32f, D + 55.4f, 36f, 32f, D + 57f, 120f);
        for (int sd = -1; sd <= 1; sd += 2) {
            S(r, "paint_dark", 0xFF565E66).box(sd * 38f - 8f, D + 40f, 22f, sd * 38f + 8f, D + 44.8f, 48f);
            rail(r, sd * 45.5f, D + 44.8f, 22f, 48f);
        }
        // barbette under the superfiring turret
        S(r, "paint_light", hull).box(-24f, D, 160f, 24f, 72f, 206f);
        // funnels
        house(r, 32f, D, D + 14f, -62f, 0f, hull);
        windows(r, 32f, D + 4f, D + 10f, -62f, 0f);
        for (float fz : new float[]{-22f, -58f}) {
            r.push().rotate(0, -5f, 0, D + 14f, fz - 9f);
            S(r, "paint_light", 0xFF70777E).box(-15f, D + 14f, fz - 18f, 15f, D + (fz > -30 ? 70f : 62f), fz);
            S(r, "paint_white", fcol).box(-15.2f, D + 44f, fz - 18.2f, 15.2f, D + 50f, fz + 0.2f);
            S(r, "paint_dark", 0xFF22262A).box(-15.2f, D + (fz > -30 ? 66.5f : 58.5f), fz - 18.2f, 15.2f, D + (fz > -30 ? 70.4f : 62.4f), fz + 0.2f);
            r.pop();
        }
        // rocket-launcher platform
        house(r, 30f, D, 54.4f - 1.4f, -112f, -66f, hull);
        // tower mast
        mast(r, 0, 84f, D + 57f, D + 165f, 3f);
        S(r, "steel_bare", 0xFFC8CDD2).box(-30f, D + 118f, 83f, 30f, D + 119.6f, 85f).box(-16f, D + 100f, 83f, 16f, D + 101.2f, 85f);
        S(r, "paint_white", 0xFFE4E7EA).box(-8f, D + 90f, 76f, 8f, D + 104f, 92f).box(-5f, D + 125f, 80f, 5f, D + 135f, 88f);
        for (int k = 0; k < 4; k++) mast(r, (k < 2 ? -1 : 1) * 6f, 84f + (k % 2 == 0 ? -6f : 6f), D + 57f, D + 120f, 0.6f);
        radar(r, 0, D + 150f, 84f, 26f, time, 9f);
        radar(r, 0, D + 138f, 84f, 10f, time, -22f);
        flag(r, 0, D + 168f, 84f, fcol, time);
        // torpedo tubes + aft detail
        for (int sd = -1; sd <= 1; sd += 2) {
            r.push().rotate(1, sd * 18f, sd * 20f, D + 8f, -150f);
            S(r, "paint_dark", 0xFF3E454C).box(sd * 20f - 8f, D, -162f, sd * 20f + 8f, D + 4f, -138f);
            for (int t = 0; t < 3; t++) S(r, "steel_bare", 0xFF9AA1A8).cylinder(2, sd * 20f + (t - 1) * 5f, D + 8f, -150f, 2.1f, 24f, 8);
            r.pop();
        }
        S(r, "paint_dark", 0xFF3A4048).box(-18f, D, -262f, -6f, D + 6f, -240f).box(6f, D, -262f, 18f, D + 6f, -240f);
        S(r, "paint_light", hull).box(-8f, D, 90f, 8f, D + 8f, 104f);
        for (int sd = -1; sd <= 1; sd += 2) { rail(r, sd * (hb - 2f), D + 3.6f, -300f, -170f); rail(r, sd * (hb - 2f), D + 3.6f, 150f, 260f); }
        r.noTint();
    }

    private static void gunboat(RenderCtx r, WarShip s, float L, float hb, float W, float D, int hull, float time, int fcol, boolean detail) {
        house(r, 16f, D, D + 18f, -52f, -4f, hull);
        windows(r, 16f, D + 6f, D + 15f, -52f, -4f);
        S(r, "paint_dark", 0xFF565E66).box(-17.5f, D + 19.4f, -54f, 17.5f, D + 21f, -2f);
        mast(r, 0, -30f, D + 21f, D + 52f, 1f);
        radar(r, 0, D + 52f, -30f, 8f, time, 13f);
        flag(r, 0, D + 55f, -30f, fcol, time);
        // gunner seat behind the gun, helm seats in the cabin
        S(r, "paint_dark", 0xFF30363C).box(-4.5f, D, 20f, 4.5f, D + 3.8f, 27f);
        S(r, "rubber_black", 0xFFFFFFFF).box(-4.5f, D + 3.8f, 20.3f, 4.5f, D + 4.6f, 26.5f, 2);
        S(r, "paint_dark", 0xFF30363C).box(-4.5f, D + 3.8f, 18.6f, 4.5f, D + 11f, 20f);
        for (float x : new float[]{-8.8f, 8.8f}) {
            S(r, "paint_dark", 0xFF30363C).box(x - 4f, D, -28f, x + 4f, D + 3.5f, -20f);
            S(r, "rubber_black", 0xFFFFFFFF).box(x - 4f, D + 3.5f, -27.5f, x + 4f, D + 4.2f, -20.5f, 2);
        }
        S(r, "paint_light", hull).box(-6f, D, -68f, 6f, D + 9.6f, -64f);
        // ammo locker for the deck gun
        S(r, "paint_olive", 0xFFFFFFFF).box(-9f, D, 66f, -3f, D + 8f, 76f);
        r.noTint();
    }
}
