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
import net.indcomplex.naval.PatrolBoat;
import net.minecraft.util.Mth;

/** Pixel model of the patrol boat (1 block = 16 px; bow toward +z, left = +x, keel at y = 0). */
public final class PatrolModel {
    private PatrolModel() {}
    static final int HULL = 0xFF8995A6, DECK = 0xFF59616B, WHITE = 0xFFFFFFFF;

    static float half(float z) {
        if (z < -50) return 18.4f;
        if (z <= 8) return 20f;
        float t = (z - 8) / 48f;
        return Math.max(1.0f, 20f * (float) Math.pow(1 - Math.pow(t, 2.2), 0.6));
    }
    static float top(float z) {
        float y = 17f;
        if (z > 24) { float t = (z - 24) / 32f; y += 8f * t * t; }
        if (z < -40) y += (-40 - z) / 16f;
        return y;
    }

    private static void mesh(PatrolBoat b, RenderCtx r, Mesh m, boolean far, float time, float prop, float recoil, float gYaw, float gPitch, boolean hurt, float pt) {
        int col = hurt ? 0xFFFFE6DE : 0xFFFFFFFF;
        r.push().scale(2);
        MeshDraw.part(r, m, far, "body", col, false);
        r.pop();
        for (int s = -1; s <= 1; s += 2) {
            r.push();
            r.pose.translate(s * 1.15f, 0, 0);
            r.push().scale(2);
            MeshDraw.part(r, m, far, "motor", col, false);
            r.pop();
            r.push();
            r.pose.translate(0, 0.28f, -9.55f);
            r.pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(prop * s));
            r.scale(2);
            MeshDraw.part(r, m, far, "screw");
            r.pop();
            r.pop();
        }
        r.push();
        r.pose.translate(-0.50f, 3.22f, -0.15f);
        r.pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(b.turnVis * -9f));
        r.scale(2);
        MeshDraw.part(r, m, far, "wheel");
        r.pop();
        r.push();
        r.pose.translate(0, 6.55f, -2.75f);
        r.pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(time * 14f));
        r.scale(2);
        MeshDraw.part(r, m, far, "radar");
        r.pop();
        // Bow gun turret in true 1:1 metres (civ_geo.json pivots)
        r.push();
        r.pose.translate(0, 3.565f, 5.60f);
        r.pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-gYaw));
        r.push().scale(2);
        MeshDraw.part(r, m, far, "turret", col, false);
        r.pop();
        r.push();
        r.pose.translate(0, 0.62f, 0);
        r.pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(gPitch));
        r.push().scale(2);
        MeshDraw.part(r, m, far, "shield", col, false);
        r.pop();
        r.push();
        r.pose.translate(0, 0, -recoil * 0.22f);
        r.scale(2);
        MeshDraw.part(r, m, far, "gun", col, false);
        r.pop();
        if (recoil > 0.35f) r.sprite("flame").glow(true).box(-1.6f, -1.2f, 50f, 1.6f, 2.0f, 56f).glow(false);
        r.pop();
        r.pop();
        r.noTint().glow(false);
        net.indcomplex.client.naval.inside.InsideDraw.draw(b, r, pt);
    }

    public static void render(PatrolBoat b, RenderCtx r, float pt) {
        float time = b.tickCount + pt;
        float prop = Mth.lerp(pt, b.prevPropAngle, b.propAngle);
        float recoil = Mth.lerp(pt, b.prevRecoil, b.recoil);
        float gYaw = Mth.lerp(pt, b.prevGunYaw, b.gunYaw), gPitch = Mth.lerp(pt, b.prevGunPitch, b.gunPitch);
        boolean hurt = b.hurtFlash > 0;
        int tintHull = hurt ? 0xFFFFE6DE : HULL;
        Mesh mesh = MeshDraw.pick("ship_patrol");
        if (mesh != null) { mesh(b, r, mesh, ShipRenderer.far(b, 9), time, prop, recoil, gYaw, gPitch, hurt, pt); return; }

        // ---- hull layers (antifouling red, waterline stripe, gray topsides)
        ShipHull.F step = z -> z < -50 ? 6f : z < 8 ? Math.min(14f, 8 - z) : z > 30 ? 2f : 4f;
        ShipHull.F half = PatrolModel::half;
        r.noTint().sprite("paint_red").tint(0xFFB0605A);
        ShipHull.layer(r, -56, 56, step, half, 0.5f, z -> 0f, z -> 4f, true);
        ShipHull.layer(r, -56, 56, step, half, 0.78f, z -> 4f, z -> 7.2f, false);
        r.sprite("paint_white").noTint();
        ShipHull.layer(r, -56, 56, step, half, 0.93f, z -> 7.2f, z -> 8.6f, false);
        r.sprite("paint_light").tint(tintHull);
        ShipHull.layer(r, -56, 56, step, half, 1.0f, z -> 8.6f, z -> top(z) - 1f, false);
        r.sprite("concrete").tint(DECK);
        ShipHull.deck(r, -56, 56, step, half, 0.985f, PatrolModel::top, 1f);
        r.sprite("paint_light").tint(tintHull);
        ShipHull.bulwark(r, -54, 54, step, half, 0.985f, PatrolModel::top, 2.6f, 1.4f);
        // red sheer stripe
        r.sprite("paint_red").noTint();
        ShipHull.layer(r, -56, 56, step, half, 1.012f, z -> 12.6f, z -> 14f, false);
        // transom
        r.sprite("paint_light").tint(tintHull).box(-18.4f, 4, -56.6f, 18.4f, 16.8f, -56, 4);
        r.noTint();

        // ---- stern: outboards
        for (int s = -1; s <= 1; s += 2) {
            float x = s * 9f;
            r.sprite("paint_light").noTint().box(x - 3.5f, 11, -63, x + 3.5f, 25, -56);
            r.sprite("paint_dark").box(x - 3.6f, 22, -63.2f, x + 3.6f, 25.4f, -55.8f);
            r.sprite("carbon").box(x - 1.4f, -5, -61, x + 1.4f, 11, -57.5f);
            r.push().rotate(2, prop * s, x, -3, -62f);
            r.sprite("steel_bare").box(x - 5.5f, -3.5f, -62.4f, x + 5.5f, -2.5f, -61.8f).box(x - .5f, -8.5f, -62.4f, x + .5f, 2.5f, -61.8f);
            r.pop();
        }
        // ---- cabin
        float dk = 17f;
        r.sprite("paint_light").tint(tintHull).box(-14, dk, -33, 14, dk + 6, -8);
        r.noTint();
        // pillars + roof
        r.sprite("paint_dark");
        for (float x : new float[]{-14f, 13.4f}) for (float z : new float[]{-33f, -26f, -14f, -8.6f}) r.box(x, dk + 6, z, x + .6f, dk + 16, z + .6f);
        r.sprite("paint_light").tint(tintHull).box(-16.5f, dk + 16, -35, 16.5f, dk + 17.8f, -5);
        r.sprite("paint_white").noTint().box(-16.5f, dk + 17.8f, -35, 16.5f, dk + 18.2f, -5, 2);
        // glass: sides, rear, raked windscreen
        r.sprite("glass");
        r.box(-14.4f, dk + 6, -32, -13.8f, dk + 16, -9, 16 | 32).box(13.8f, dk + 6, -32, 14.4f, dk + 16, -9, 16 | 32);
        r.box(-13, dk + 6, -33.4f, 13, dk + 16, -32.8f, 4 | 8);
        r.push().rotate(0, -16, 0, dk + 6, -8);
        r.box(-13.6f, dk + 6, -8.5f, 13.6f, dk + 16.5f, -7.9f, 4 | 8);
        r.pop();
        r.noTint();
        // console + wheel
        r.sprite("control_panel").box(-12.5f, dk, -13.5f, 12.5f, dk + 4.5f, -9);
        r.sprite("control_screen").glow(true).box(-9, dk + 4.5f, -13f, -2, dk + 6.6f, -10.5f).box(2.5f, dk + 4.5f, -13f, 8, dk + 6.2f, -10.8f);
        r.glow(false);
        r.sprite("paint_dark");
        float wheelA = (b.turnVis * -9f);
        r.push().rotate(2, wheelA, -8f, dk + 7, -14f).box(-12f, dk + 6.4f, -14.3f, -4f, dk + 7.6f, -14f).box(-8.6f, dk + 3.4f, -14.3f, -7.4f, dk + 10.6f, -14f).pop();
        // seats in cabin (driver on the right, co-pilot on the left)
        for (float x : new float[]{-8f, 8f}) {
            r.sprite("paint_dark").box(x - 4.5f, dk, -21, x + 4.5f, dk + 3.5f, -14);
            r.sprite("rubber_black").box(x - 4.5f, dk + 3.5f, -21f, x + 4.5f, dk + 4.2f, -14.5f, 2);
            r.sprite("paint_dark").box(x - 4.5f, dk + 3.5f, -22.2f, x + 4.5f, dk + 13, -21);
        }
        // ---- mast, radar, lights
        r.sprite("chrome").cylinder(1, 0, dk + 26, -22, 1.1f, 17, 8);
        r.sprite("paint_light").noTint().box(-1.6f, dk + 34.5f, -23.6f, 1.6f, dk + 36f, -20.4f);
        r.push().rotate(1, time * 14f, 0, dk + 38f, -22);
        r.sprite("paint_dark").box(-8.5f, dk + 36f, -22.8f, 8.5f, dk + 37.6f, -21.2f);
        r.sprite("steel_bare").box(-8.5f, dk + 37.6f, -22.4f, 8.5f, dk + 38.2f, -21.6f);
        r.pop();
        r.sprite("steel_bare").box(-0.35f, dk + 38f, -22.35f, 0.35f, dk + 50f, -21.65f);
        r.sprite("paint_red").glow(true).box(-0.9f, dk + 50f, -22.9f, 0.9f, dk + 51.8f, -21.1f).glow(false);
        r.sprite("steel_bare").box(-11.35f, dk + 18, -10.35f, -10.65f, dk + 32, -9.65f).box(10.65f, dk + 18, -10.35f, 11.35f, dk + 38, -9.65f);
        // searchlight on cabin roof
        r.sprite("paint_dark").box(-3, dk + 18.2f, -10, 3, dk + 21f, -5).box(-2.2f, dk + 21f, -9.2f, 2.2f, dk + 23.6f, -4.6f);
        r.sprite("flame").glow(true).box(-1.7f, dk + 21.6f, -4.5f, 1.7f, dk + 23f, -4.2f).glow(false);
        // nav lights
        float lz = 38f, lt = top(lz) + 2.6f;
        float hw = half(lz) * 0.985f - 1f;
        r.sprite("paint_red").glow(true).tint(0xFFFF5555).box(hw - 1f, lt, lz, hw + 0.4f, lt + 2f, lz + 1.6f);
        r.sprite("paint_green").glow(true).tint(0xFF55FF55).box(-hw - 0.4f, lt, lz, -hw + 1f, lt + 2f, lz + 1.6f);
        r.noTint().glow(false);
        // ---- aft bench + rails
        r.sprite("paint_dark").box(-12, dk, -50, 12, dk + 4, -43);
        r.sprite("rubber_black").box(-12, dk + 4, -49.5f, 12, dk + 4.8f, -43.5f, 2);
        r.sprite("paint_dark").box(-12, dk + 4, -51, 12, dk + 14, -50);
        r.sprite("chrome");
        for (float z = -46; z <= 8; z += 18f) {
            float w = half(z) * 0.985f - 0.9f;
            if (z > -34 && z < -6) continue;
            r.box(w - .3f, top(z) + 2.6f, z - .3f, w + .3f, top(z) + 9, z + .3f).box(-w - .3f, top(z) + 2.6f, z - .3f, -w + .3f, top(z) + 9, z + .3f);
        }
        // bow pulpit rail
        for (float z = 22; z <= 52; z += 10f) {
            float w = half(z) * 0.985f - 0.9f; float t = top(z);
            r.box(w - .3f, t + 2.6f, z - .3f, w + .3f, t + 8, z + .3f).box(-w - .3f, t + 2.6f, z - .3f, -w + .3f, t + 8, z + .3f);
            r.box(w - .25f, t + 7.6f, z - 10.2f, w + .25f, t + 8.1f, z + .2f).box(-w - .25f, t + 7.6f, z - 10.2f, -w + .25f, t + 8.1f, z + .2f);
        }
        // anchor + cleat at the bow
        r.sprite("chrome").box(-1, top(54) + 2.6f, 50, 1, top(54) + 4, 54);
        r.sprite("paint_red").box(-3.5f, dk + 5, -33.8f, 3.5f, dk + 11, -33f); // fire box on cabin rear
        r.sprite("paint_yellow").tint(0xFFFF8A2A).cylinder(2, 0, dk + 14, -33.6f, 3.5f, 1.4f, 10).noTint(); // life ring

        // ---- gun mount (pedestal fixed, turret follows the gunner)
        float gz = 36f, gt = top(gz);
        r.sprite("steel_bare").cylinder(1, 0, gt + 4, gz, 4.2f, 8, 8);
        r.sprite("paint_dark").cylinder(1, 0, gt + 8.4f, gz, 5.2f, 1.6f, 10);
        r.push().rotate(1, -gYaw, 0, gt + 9.2f, gz);
        r.sprite("paint_dark").box(-4.5f, gt + 9.2f, gz - 3, 4.5f, gt + 12f, gz + 3);
        r.push().rotate(0, gPitch, 0, gt + 15f, gz);
        r.push().translate(0, 0, -recoil * 3.2f);
        r.sprite("carbon").box(-3f, gt + 12f, gz - 9f, 3f, gt + 18.5f, gz + 9f);
        r.sprite("steel_bare").box(-1.7f, gt + 14.4f, gz + 9f, 1.7f, gt + 17f, gz + 14f);
        r.sprite("vent_grille").cylinder(2, 0, gt + 15.7f, gz + 17f, 2.5f, 12, 8);
        r.sprite("chrome").cylinder(2, 0, gt + 15.7f, gz + 30f, 1.15f, 18, 8);
        r.sprite("carbon").cylinder(2, 0, gt + 15.7f, gz + 40.5f, 1.8f, 3.6f, 8);
        r.pop();
        // ammo can + grips (don't recoil)
        r.sprite("paint_olive").box(3.2f, gt + 12.5f, gz - 6f, 8.2f, gt + 18f, gz + 4f);
        r.sprite("paint_dark").box(-4.5f, gt + 17.5f, gz - 13f, -3.3f, gt + 19f, gz - 6f).box(3.3f, gt + 17.5f, gz - 13f, 4.5f, gt + 19f, gz - 6f)
                .box(-4.5f, gt + 18f, gz - 13.4f, 4.5f, gt + 19.2f, gz - 12.4f);
        // gun shield
        r.sprite("steel_bare").box(-8.5f, gt + 11.5f, gz + 11.5f, 8.5f, gt + 23f, gz + 12.7f);
        r.sprite("paint_dark").box(-1.6f, gt + 14f, gz + 11.4f, 1.6f, gt + 17.4f, gz + 12.8f);
        if (recoil > 0.35f) {
            r.sprite("flame").glow(true).box(-1.8f, gt + 13.9f, gz + 42f, 1.8f, gt + 17.5f, gz + 48f).glow(false);
        }
        r.pop().pop();
        // gunner seat
        r.sprite("paint_dark").box(-4.5f, gt + 0, 16.5f, 4.5f, gt + 3.8f, 23.5f);
        r.sprite("rubber_black").box(-4.5f, gt + 3.8f, 16.8f, 4.5f, gt + 4.5f, 23, 2);
        r.sprite("paint_dark").box(-4.5f, gt + 3.8f, 15.2f, 4.5f, gt + 11f, 16.5f);
        r.noTint().glow(false);
    }
}
