/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.drones;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.vehicles.AirMesh;
import net.indcomplex.drones.DroneEntity;
import net.indcomplex.drones.DroneType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Pixel-style models for the three drones (16 px = 1 m). Origin = hitbox bottom centre, front = +z, left wing = +x. */
public class DroneRenderer extends EntityRenderer<DroneEntity> {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    public DroneRenderer(EntityRendererProvider.Context c) { super(c); shadowRadius = 0.12f; }
    @Override public ResourceLocation getTextureLocation(DroneEntity e) { return WHITE; }

    @Override
    public void render(DroneEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource bufs, int light) {
        DroneType t = e.droneType();
        if (DroneClient.drone == e && net.minecraft.client.Minecraft.getInstance().options.getCameraType().isFirstPerson()) return;   // we are looking through its lens
        float yRot = Mth.rotLerp(pt, e.yRotO, e.getYRot());
        float xRot = Mth.lerp(pt, e.xRotO, e.getXRot());
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yRot));
        pose.translate(-0.5, 0, -0.5);
        RenderCtx r = new RenderCtx(pose, bufs, light);
        float time = e.tickCount + pt;
        float spin = Mth.lerp(pt, e.propSpinO, e.propSpin);
        boolean landed = e.isLanded();
        switch (t) {
            case QUAD -> quad(r, e, xRot, spin, time, landed, pt);
            case FPV -> fpv(r, e, xRot, spin, time, landed, pt);
            case UAV -> uav(r, e, xRot, spin, time, landed, pt);
        }
        pose.popPose();
    }

    private static boolean blink(float time, int period) { return (((int) time) / period) % 2 == 0; }

    /** local forward / sideways speed in m/s from this tick's movement (client entities are moved by packets) */
    private static float[] localSpeed(DroneEntity e, float yawDeg) {
        double dx = (e.getX() - e.xo) * 20, dz = (e.getZ() - e.zo) * 20;
        float yr = yawDeg * Mth.DEG_TO_RAD;
        float fwd = (float) (-Mth.sin(yr) * dx + Mth.cos(yr) * dz), side = (float) (Mth.cos(yr) * dx + Mth.sin(yr) * dz);
        return new float[]{fwd, side};
    }

    // ------------------------------------------------------------------ recon quadcopter (0.6 m across)
    private void quad(RenderCtx r, DroneEntity e, float xRot, float spin, float time, boolean landed, float pt) {
        float[] ls = localSpeed(e, e.getYRot());
        float lean = landed ? 0 : Mth.clamp(ls[0] * 1.4f, -16, 16), sideLean = landed ? 0 : Mth.clamp(ls[1] * 1.2f, -14, 14);
        float bob = landed ? 0 : Mth.sin(time * 0.35f) * 0.12f;
        r.push();
        r.translate(0, bob, 0);
        r.rotate(0, lean, 8, 2.5f, 8);
        r.rotate(2, -sideLean, 8, 2.5f, 8);
        // landing skids + struts
        for (int s = -1; s <= 1; s += 2) {
            float x = 8 + s * 2.3f;
            r.sprite("paint_dark").box(x - 0.22f, 0, 4.6f, x + 0.22f, 0.5f, 11.4f);
            r.sprite("paint_dark").box(x - 0.2f, 0.5f, 6.0f, x + 0.2f, 1.9f, 6.4f).box(x - 0.2f, 0.5f, 9.6f, x + 0.2f, 1.9f, 10.0f);
            r.sprite("rubber_black").box(x - 0.3f, 0, 4.4f, x + 0.3f, 0.3f, 4.8f).box(x - 0.3f, 0, 11.2f, x + 0.3f, 0.3f, 11.6f);
        }
        // body: battery, main shell, top cover, GPS puck
        r.sprite("paint_dark").box(6.5f, 1.35f, 6.2f, 9.5f, 1.95f, 9.8f);
        r.sprite("paint_white").box(6.1f, 1.95f, 5.9f, 9.9f, 3.25f, 10.3f);
        r.sprite("paint_light").box(6.5f, 3.25f, 6.4f, 9.5f, 3.75f, 9.7f);
        r.sprite("paint_blue").box(7.5f, 3.3f, 6.2f, 8.5f, 3.8f, 9.9f);
        r.sprite("paint_dark").cylinder(1, 8, 3.95f, 6.9f, 0.55f, 0.35f, 8);
        r.sprite("vent_grille").box(6.2f, 2.3f, 5.8f, 9.8f, 2.9f, 5.95f);
        // nose camera gimbal (pitches with the pilot's look)
        r.sprite("paint_dark").box(7.3f, 1.55f, 10.3f, 8.7f, 1.8f, 10.9f).box(7.3f, 1.55f, 10.3f, 7.5f, 2.9f, 10.9f).box(8.5f, 1.55f, 10.3f, 8.7f, 2.9f, 10.9f);
        r.push();
        r.rotate(0, e.isPiloted() ? Mth.clamp(xRot, -70, 70) : 12f, 8, 2.35f, 10.6f);
        r.sprite("paint_dark").cylinder(0, 8, 2.35f, 10.6f, 0.7f, 1.0f, 8);
        r.sprite("glass").tint(0xFF1B2A44).box(7.55f, 2.0f, 10.95f, 8.45f, 2.7f, 11.2f);
        r.sprite("red_button").glow(true).tint(0xFF4A90FF).box(7.9f, 2.25f, 11.2f, 8.1f, 2.45f, 11.28f);
        r.noTint().glow(false).pop();
        // arms, motors, props
        float[][] mt = {{-1, 1}, {1, 1}, {-1, -1}, {1, -1}};
        float reach = 2.65f;
        for (int i = 0; i < 4; i++) {
            float mx = 8 + mt[i][0] * reach, mz = 8 + mt[i][1] * reach;
            float ang = (float) Math.toDegrees(Math.atan2(mx - 8, mz - 8));
            float len = (float) Math.hypot(mx - 8, mz - 8);
            r.push();
            r.rotate(1, ang, 8, 0, 8);
            r.sprite("carbon").box(7.75f, 2.55f, 8, 8.25f, 3.0f, 8 + len);
            r.pop();
            r.sprite("paint_dark").box(mx - 0.5f, 2.7f, mz - 0.5f, mx + 0.5f, 3.05f, mz + 0.5f);
            r.sprite("cast_iron").cylinder(1, mx, 3.5f, mz, 0.55f, 0.8f, 8);
            r.sprite("chrome").cylinder(1, mx, 3.95f, mz, 0.2f, 0.12f, 6);
            r.push();
            r.rotate(1, (i == 0 || i == 3 ? 1 : -1) * spin, mx, 4, mz);
            r.sprite("carbon").box(mx - 2.05f, 4.0f, mz - 0.17f, mx + 2.05f, 4.1f, mz + 0.17f);
            if (!landed) r.sprite("glass").tint(0x44CCDDFF).cylinder(1, mx, 4.05f, mz, 2.0f, 0.04f, 14);
            r.noTint().pop();
            // arm LEDs: front white, rear red/green
            boolean on = blink(time, 5 + i);
            int col = mt[i][1] > 0 ? 0xFFFFFFFF : (mt[i][0] > 0 ? 0xFFFF2828 : 0xFF28FF50);
            r.sprite("red_button").tint(on ? col : 0xFF222222).glow(on).box(mx - 0.22f, 2.5f, mz - 0.22f, mx + 0.22f, 2.72f, mz + 0.22f);
            r.noTint().glow(false);
        }
        // rear antennas
        r.sprite("paint_dark").box(7.0f, 3.75f, 5.7f, 7.18f, 5.4f, 5.88f).box(8.82f, 3.75f, 5.7f, 9.0f, 5.4f, 5.88f);
        r.sprite("red_button").tint(0xFFFF8030).box(6.98f, 5.4f, 5.68f, 7.2f, 5.6f, 5.9f).box(8.8f, 5.4f, 5.68f, 9.02f, 5.6f, 5.9f).noTint();
        r.pop();
    }

    // ------------------------------------------------------------------ FPV strike drone (0.3 m)
    private void fpv(RenderCtx r, DroneEntity e, float xRot, float spin, float time, boolean landed, float pt) {
        float[] ls = localSpeed(e, e.getYRot());
        float lean = landed ? 0 : Mth.clamp(ls[0] * 1.5f, -45, 45), sideLean = landed ? 0 : Mth.clamp(ls[1] * 1.5f, -30, 30);
        r.push();
        r.rotate(0, lean, 8, 1.4f, 8);
        r.rotate(2, -sideLean, 8, 1.4f, 8);
        // frame: carbon bottom plate + top plate, stack between
        r.sprite("carbon").box(6.8f, 0.85f, 6.0f, 9.2f, 1.05f, 10.1f);
        r.sprite("carbon").box(6.9f, 1.75f, 6.3f, 9.1f, 1.95f, 9.9f);
        r.sprite("paint_dark").box(7.2f, 1.05f, 6.6f, 8.8f, 1.75f, 9.0f);
        r.sprite("paint_green").box(7.15f, 1.5f, 6.5f, 8.85f, 1.62f, 9.1f);
        // battery pack strapped on top with a yellow band
        r.sprite("paint_dark").box(7.15f, 1.95f, 6.2f, 8.85f, 2.7f, 9.5f);
        r.sprite("paint_yellow").box(7.1f, 2.1f, 7.4f, 8.9f, 2.5f, 7.8f);
        // camera pod at the nose, canted up
        r.push();
        r.rotate(0, -22f, 8, 1.6f, 9.8f);
        r.sprite("paint_dark").box(7.35f, 1.1f, 9.7f, 8.65f, 2.1f, 10.3f);
        r.sprite("glass").tint(0xFF16202E).box(7.6f, 1.35f, 10.3f, 8.4f, 1.9f, 10.42f).noTint();
        r.pop();
        // warhead under the nose: olive body + red ogive tip
        r.sprite("paint_olive").cylinder(2, 8, 0.7f, 8.9f, 0.62f, 2.4f, 10);
        r.sprite("paint_red").cone(2, 8, 0.7f, 10.5f, 0.62f, 0.12f, 0.9f, 10);
        r.sprite("warning_stripes").box(7.5f, 0.2f, 8.1f, 8.5f, 0.32f, 8.4f);
        // arms + motors + props (X frame)
        float[][] mt = {{-1, 1}, {1, 1}, {-1, -1}, {1, -1}};
        for (int i = 0; i < 4; i++) {
            float mx = 8 + mt[i][0] * 1.45f, mz = 8 + mt[i][1] * 1.7f;
            float ang = (float) Math.toDegrees(Math.atan2(mx - 8, mz - 8));
            float len = (float) Math.hypot(mx - 8, mz - 8);
            r.push();
            r.rotate(1, ang, 8, 0, 8);
            r.sprite("carbon").box(7.84f, 0.9f, 8, 8.16f, 1.2f, 8 + len);
            r.pop();
            r.sprite("cast_iron").cylinder(1, mx, 1.45f, mz, 0.38f, 0.55f, 8);
            r.push();
            r.rotate(1, (i == 0 || i == 3 ? 1 : -1) * spin * 1.4f, mx, 2, mz);
            r.sprite("carbon").box(mx - 1.15f, 1.78f, mz - 0.1f, mx + 1.15f, 1.84f, mz + 0.1f);
            if (!landed) r.sprite("glass").tint(0x44CCDDFF).cylinder(1, mx, 1.8f, mz, 1.1f, 0.03f, 10);
            r.noTint().pop();
            r.sprite("rubber_black").box(mx - 0.2f, 0, mz - 0.2f, mx + 0.2f, 0.9f, mz + 0.2f);
        }
        // antenna + blinking LED
        r.sprite("paint_dark").box(7.9f, 2.0f, 5.9f, 8.05f, 3.4f, 6.05f);
        r.sprite("red_button").tint(0xFFFF50A0).box(7.88f, 3.4f, 5.88f, 8.07f, 3.58f, 6.07f).noTint();
        boolean on = blink(time, 3);
        r.sprite("red_button").tint(on ? 0xFFFF2020 : 0xFF331010).glow(on).box(7.7f, 2.7f, 6.2f, 8.3f, 2.9f, 6.5f);
        r.noTint().glow(false);
        r.pop();
    }

    // ------------------------------------------------------------------ recon UAV (3 m wingspan, 1.4 m long)
    private void uav(RenderCtx r, DroneEntity e, float xRot, float spin, float time, boolean landed, float pt) {
        float bank = Mth.lerp(pt, e.bankO, e.bankCur);
        float cy = 2.4f;
        r.push();
        r.rotate(0, xRot, 8, cy, 8);
        r.rotate(2, -bank, 8, cy, 8);
        float aileron = Mth.clamp(bank * 0.35f, -16, 16);
        float elevator = Mth.clamp(-xRot * 0.3f, -14, 14);
        Mesh m = AirMesh.get("air_drone_uav");
        if (m != null) { uavMesh(r, m, AirMesh.far(e, 2), aileron, elevator, spin, time, landed); r.pop(); return; }
        // fuselage pod
        r.sprite("paint_white").cylinder(2, 8, cy, 10f, 1.55f, 9f, 12);
        r.sprite("paint_light").cone(2, 8, cy, 16.2f, 1.55f, 0.95f, 3.4f, 12);       // nose
        r.sprite("paint_white").cone(2, 8, cy, 3.5f, 0.5f, 1.55f, 4f, 12);           // tail cone
        r.sprite("paint_navy").box(7.3f, cy + 1.45f, 6.5f, 8.7f, cy + 1.7f, 12.5f);    // dorsal hatch
        r.sprite("paint_blue").cylinder(2, 8, cy, 13.2f, 1.6f, 0.9f, 12);              // colour band
        r.sprite("paint_dark").cylinder(2, 8, cy, 7.0f, 1.58f, 0.5f, 12);
        // belly sensor ball + skid
        r.sprite("paint_dark").box(7.9f, 0.6f, 11.6f, 8.1f, 1.0f, 12.0f);
        r.sprite("paint_dark").cylinder(0, 8, 0.55f, 12.4f, 0.85f, 1.2f, 8);
        r.sprite("glass").tint(0xFF0E1622).box(7.5f, 0.2f, 12.9f, 8.5f, 0.9f, 13.2f).noTint();
        r.sprite("paint_dark").box(7.75f, 0.45f, 3.5f, 8.25f, 1.0f, 8.0f);
        // high wing: inner + outer panels each side, solar strips on top
        float wy = cy + 1.7f;
        r.sprite("paint_dark").box(7.0f, cy + 1.45f, 6.4f, 9.0f, wy, 11.0f);
        for (int s = -1; s <= 1; s += 2) {
            float xa = 8 + s * 1.0f, xb = 8 + s * 12.5f, xc = 8 + s * 24f;
            r.sprite("paint_white").box(Math.min(xa, xb), wy, 6.4f, Math.max(xa, xb), wy + 0.5f, 11.2f);
            r.sprite("paint_white").box(Math.min(xb, xc), wy + 0.05f, 6.9f, Math.max(xb, xc), wy + 0.45f, 10.8f);
            r.sprite("solar_blue").box(Math.min(xa + s * 0.8f, xb - s * 0.4f), wy + 0.5f, 7.2f, Math.max(xa + s * 0.8f, xb - s * 0.4f), wy + 0.56f, 10.6f);
            r.sprite("solar_blue").box(Math.min(xb + s * 0.4f, xc - s * 1.2f), wy + 0.45f, 7.6f, Math.max(xb + s * 0.4f, xc - s * 1.2f), wy + 0.51f, 10.3f);
            r.sprite("paint_navy").box(Math.min(xa, xb), wy, 11.2f, Math.max(xa, xb), wy + 0.5f, 11.45f);       // leading edge stripe
            // aileron (hinged at the trailing edge), opposite deflection each side
            r.push();
            r.rotate(0, aileron * s, 8, wy + 0.25f, 6.4f);
            r.sprite("paint_navy").box(Math.min(xb, xc - 0.5f), wy + 0.1f, 5.45f, Math.max(xb, xc - 0.5f), wy + 0.4f, 6.4f);
            r.pop();
            // winglet + tip light
            r.sprite("paint_white").box(xc - 0.2f, wy, 7.2f, xc + 0.2f, wy + 1.5f, 10.4f);
        }
        boolean on = blink(time, 7);
        r.sprite("red_button").tint(on ? 0xFFFF2020 : 0xFF3A0E0E).glow(on).box(8 + 23.8f, wy + 1.3f, 7.0f, 8 + 24.2f, wy + 1.6f, 7.4f);
        r.sprite("red_button").tint(on ? 0xFF22FF44 : 0xFF0E3A14).glow(on).box(8 - 24.2f, wy + 1.3f, 7.0f, 8 - 23.8f, wy + 1.6f, 7.4f);
        r.noTint().glow(false);
        // wing pylons
        r.sprite("paint_dark").box(7.0f, cy + 1.3f, 7.2f, 7.35f, wy, 10.2f).box(8.65f, cy + 1.3f, 7.2f, 9.0f, wy, 10.2f);
        // tail boom, H-stab, fin + rudder
        r.sprite("carbon").box(7.75f, cy + 0.1f, -4.4f, 8.25f, cy + 0.55f, 3.6f);
        r.sprite("paint_white").box(8 - 6.5f, cy + 0.2f, -5.0f, 8 + 6.5f, cy + 0.42f, -1.9f);
        r.push();
        r.rotate(0, elevator, 8, cy + 0.31f, -5.0f);
        r.sprite("paint_navy").box(8 - 6.4f, cy + 0.22f, -6.2f, 8 + 6.4f, cy + 0.4f, -5.0f);
        r.pop();
        r.sprite("paint_white").box(7.8f, cy + 0.4f, -5.0f, 8.2f, cy + 4.3f, -1.9f);
        r.sprite("paint_navy").box(7.78f, cy + 0.5f, -6.0f, 8.22f, cy + 4.1f, -5.0f);
        boolean strobe = blink(time, 4);
        r.sprite("red_button").tint(strobe ? 0xFFFFFFFF : 0xFF444444).glow(strobe).box(7.75f, cy + 4.3f, -5.6f, 8.25f, cy + 4.6f, -5.1f);
        r.noTint().glow(false);
        // nose motor + spinner + prop
        r.sprite("cast_iron").cylinder(2, 8, cy, 18.4f, 0.8f, 1.1f, 10);
        r.sprite("chrome").cone(2, 8, cy, 19.6f, 0.8f, 0.15f, 1.3f, 10);
        r.push();
        r.rotate(2, spin * 1.5f, 8, cy, 20f);
        r.sprite("carbon").box(8 - 3.1f, cy - 0.3f, 19.8f, 8 + 3.1f, cy + 0.3f, 20.0f);
        if (!landed) r.sprite("glass").tint(0x40CCDDFF).cylinder(2, 8, cy, 19.9f, 3.1f, 0.05f, 16);
        r.noTint().pop();
        r.pop();
    }

    private static void uavMesh(RenderCtx r, Mesh m, boolean far, float aileron, float elevator, float spin, float time, boolean landed) {
        r.translate(8, 0, 8);
        AirMesh.part(r, m, far, "body");
        for (int s = -1; s <= 1; s += 2) {
            r.push().rotate(0, aileron * s, 0, 4.7f, -1.2f);
            AirMesh.part(r, m, far, s > 0 ? "ail_l" : "ail_r");
            r.pop();
            r.push().rotate(0, elevator, 0, 2.75f, -12.8f);
            AirMesh.part(r, m, far, s > 0 ? "elev_l" : "elev_r");
            r.pop();
        }
        boolean on = blink(time, 7), strobe = blink(time, 4);
        r.sprite("red_button").tint(on ? 0xFFFF2020 : 0xFF3A0E0E).glow(on).box(24.05f, 6.7f, -1.3f, 24.35f, 6.95f, -0.8f);
        r.tint(on ? 0xFF22FF44 : 0xFF0E3A14).box(-24.35f, 6.7f, -1.3f, -24.05f, 6.95f, -0.8f);
        r.tint(strobe ? 0xFFFFFFFF : 0xFF444444).glow(strobe).box(-0.2f, 6.8f, -13.4f, 0.2f, 7.05f, -12.9f);
        r.noTint().glow(false);
        r.push().translate(0, 2.4f, 12.1f).rotate(2, spin * 1.5f, 0, 0, 0);
        AirMesh.part(r, m, far, "prop");
        r.pop();
        if (!landed) { r.sprite("glass").tint(0x40CCDDFF).cylinder(2, 0, 2.4f, 12.1f, 3.1f, 0.05f, 16); r.noTint(); }
    }
}
