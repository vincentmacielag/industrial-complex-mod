/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.automation;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.AgvEntity;
import net.indcomplex.automation.CargoDroneEntity;
import net.indcomplex.automation.ShopRobotEntity;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

public final class RobotRenderers {
    private RobotRenderers() {}
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    private static boolean blink(Entity e, float pt, int period) { return (((int) (e.tickCount + pt)) / period) % 2 == 0; }

    // ------------------------------------------------------------------ AGV
    public static class Agv extends EntityRenderer<AgvEntity> {
        public Agv(EntityRendererProvider.Context c) { super(c); shadowRadius = 0.5f; }
        @Override public ResourceLocation getTextureLocation(AgvEntity e) { return WHITE; }

        @Override public void render(AgvEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource bufs, int light) {
            RenderCtx r = Gfx.beginEntity(pose, bufs, light, Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot));
            float wheel = e.walkAnimation.position(pt) * 90f;
            float time = e.tickCount + pt;
            boolean moving = e.state() == AutomatonEntity.S_MOVE;
            boolean lamp = e.state() == AutomatonEntity.S_CHARGE ? blink(e, pt, 10) : (moving || e.state() == AutomatonEntity.S_WORK) && blink(e, pt, 4);
            if (!RobotMeshes.agv(r, wheel, time, e.batteryFrac(), e.state() == AutomatonEntity.S_CHARGE, lamp)) {
            // wheels (axis x) on 4 corners
            for (float x : new float[]{1.2f, 14.8f}) for (float z : new float[]{3.6f, 12.4f}) {
                r.push();
                r.rotate(0, wheel, x, 2.6f, z);
                r.sprite("rubber_black").cylinder(0, x, 2.6f, z, 2.6f, 2.2f, 12);
                r.sprite("steel_bare").cylinder(0, x + (x < 8 ? -0.1f : 0.1f), 2.6f, z, 1.3f, 2.3f, 8);
                r.sprite("paint_dark").box(x - 0.4f, 2.0f, z - 0.3f, x + 0.4f, 3.2f, z + 0.3f);
                r.pop();
            }
            // chassis
            r.sprite("paint_blue").box(2.2f, 2.2f, 1.2f, 13.8f, 7.2f, 14.8f);
            r.sprite("paint_dark").box(2.8f, 1.0f, 2f, 13.2f, 2.4f, 14f);
            r.sprite("paint_yellow").box(2.0f, 7.2f, 1.0f, 14.0f, 8.2f, 15.0f);
            // bumpers w/ warning stripes
            r.sprite("warning_stripes").box(2.4f, 3.0f, 14.8f, 13.6f, 5.6f, 15.5f).box(2.4f, 3.0f, 0.5f, 13.6f, 5.6f, 1.2f);
            // side skirts with panel lines
            r.sprite("paint_light").box(1.9f, 3.4f, 4.6f, 2.2f, 6.0f, 11.4f).box(13.8f, 3.4f, 4.6f, 14.1f, 6.0f, 11.4f);
            // front sensor (safety scanner) + headlight
            r.sprite("glass").tint(0xFF223355).box(5, 4f, 15.5f, 11, 5.2f, 15.8f);
            r.sprite("red_button").glow(true).box(3, 3.7f, 15.5f, 4.4f, 4.7f, 15.8f).box(11.6f, 3.7f, 15.5f, 13, 4.7f, 15.8f);
            r.noTint().glow(false);
            // battery bar (side)
            float bat = e.batteryFrac();
            for (int i = 0; i < 4; i++) {
                boolean on = bat > i * 0.25f + 0.05f;
                int col = bat < 0.25f ? 0xFFFF4433 : bat < 0.5f ? 0xFFFFCC33 : 0xFF55FF77;
                r.sprite("paint_green").tint(on ? col : 0xFF1C2418).glow(on).box(13.9f, 3.6f + i * 0.9f, 7.2f, 14.3f, 4.3f + i * 0.9f, 9.2f);
            }
            r.noTint().glow(false);
            // roller deck
            r.sprite("paint_dark").box(2.6f, 8.2f, 2.2f, 13.4f, 8.9f, 13.8f);
            r.sprite("chrome");
            for (float z = 3.4f; z < 13f; z += 2.2f) r.cylinder(0, 8, 9.4f, z, 0.7f, 10.6f, 8);
            // lidar mast (rear) + spinning scanner
            r.sprite("paint_dark").box(6.6f, 8.9f, 1.4f, 9.4f, 15f, 3.4f);
            r.sprite("paint_dark").box(5.6f, 15f, 0.6f, 10.4f, 16f, 4.2f);
            r.push();
            r.rotate(1, time * 40f, 8, 16, 2.4f);
            r.sprite("paint_dark").cylinder(1, 8, 16f, 2.4f, 2.0f, 2.2f, 12);
            r.sprite("glass").tint(0xFF111122).box(7.6f, 16.2f, 3.9f, 8.4f, 17.6f, 4.5f).box(7.6f, 16.2f, 0.3f, 8.4f, 17.6f, 0.9f);
            r.noTint().pop();
            // warning beacon
            boolean on = e.state() == AutomatonEntity.S_CHARGE ? blink(e, pt, 10) : (moving || e.state() == AutomatonEntity.S_WORK) ? blink(e, pt, 4) : false;
            r.sprite("paint_yellow").tint(e.state() == AutomatonEntity.S_CHARGE ? (on ? 0xFF66AAFF : 0xFF223355) : (on ? 0xFFFFC030 : 0xFF6A5A20)).glow(on)
                    .cylinder(1, 11.6f, 9.7f, 2.4f, 1.0f, 2.0f, 8);
            r.noTint().glow(false);
            }
            // carried goods
            if (!e.carried().isEmpty()) {
                int n = Math.min(3, e.carried().getCount());
                r.sprite("deck_wood").box(4, 8.9f, 5.6f, 12, 9.7f, 13.4f);
                for (int i = 0; i < n; i++)
                    Gfx.item(r, e.carried(), e.level(), 5.6f + i * 2.4f, 11.2f + (i == 1 ? 0.4f : 0), 9.6f, 0.62f, 18f + i * 33f, true);
            }
            pose.popPose();
        }
    }

    // ------------------------------------------------------------------ Shop robot
    public static class Shop extends EntityRenderer<ShopRobotEntity> {
        public Shop(EntityRendererProvider.Context c) { super(c); shadowRadius = 0.35f; }
        @Override public ResourceLocation getTextureLocation(ShopRobotEntity e) { return WHITE; }

        @Override public void render(ShopRobotEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource bufs, int light) {
            RenderCtx r = Gfx.beginEntity(pose, bufs, light, Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot));
            float pos = e.walkAnimation.position(pt), spd = Math.min(1f, e.walkAnimation.speed(pt) * 2.2f);
            float swing = (float) Math.sin(pos * 0.9f) * 38f * spd;
            float time = e.tickCount + pt;
            boolean work = e.state() == AutomatonEntity.S_WORK;
            boolean carry = !e.carried().isEmpty();
            float ar = work ? -50f + (float) Math.sin(time * 0.5f - 1) * 14f : carry ? -62f : swing * 0.9f, al = work ? -50f + (float) Math.sin(time * 0.5f + 1) * 14f : carry ? -62f : -swing * 0.9f;
            if (!RobotMeshes.shop(r, swing, ar, al, e.batteryFrac(), blink(e, pt, work ? 5 : 12))) {
            // legs
            for (int s = -1; s <= 1; s += 2) {
                float a = swing * s;
                r.push();
                r.rotate(0, a, 8 + s * 2.4f, 14f, 8);
                float cx = 8 + s * 2.4f;
                r.sprite("paint_dark").box(cx - 1.4f, 11f, 6.8f, cx + 1.4f, 14.2f, 9.2f);       // hip
                r.sprite("paint_light").box(cx - 1.5f, 5.4f, 6.6f, cx + 1.5f, 11f, 9.4f);       // thigh/shin
                r.sprite("chrome").cylinder(0, cx, 8.2f, 8, 1.4f, 3.2f, 8);                      // knee joint
                r.sprite("paint_dark").box(cx - 1.9f, 0, 5.8f, cx + 1.9f, 2f, 10.6f);          // foot
                r.sprite("paint_yellow").box(cx - 1.7f, 2f, 6.6f, cx + 1.7f, 5.4f, 9.4f);
                r.pop();
            }
            // torso
            r.sprite("paint_light").box(4.2f, 14f, 5.8f, 11.8f, 24.6f, 10.2f);
            r.sprite("paint_yellow").box(4.0f, 14f, 5.6f, 12f, 16.4f, 10.4f);
            r.sprite("paint_dark").box(5.4f, 16.4f, 10.2f, 10.6f, 23.2f, 10.5f);
            r.sprite("control_screen").glow(true).box(6.0f, 19.4f, 10.5f, 10f, 22.6f, 10.7f).glow(false);
            float bat = e.batteryFrac();
            for (int i = 0; i < 4; i++) {
                boolean on = bat > i * 0.25f + 0.05f;
                r.sprite("paint_green").tint(on ? (bat < 0.25f ? 0xFFFF4433 : 0xFF55FF77) : 0xFF1C2418).glow(on).box(6.2f + i * 1.0f, 17.2f, 10.5f, 6.9f + i * 1.0f, 18.2f, 10.7f);
            }
            r.noTint().glow(false);
            // backpack battery pack
            r.sprite("paint_dark").box(5.4f, 16f, 3.4f, 10.6f, 23f, 5.8f);
            r.sprite("vent_grille").box(5.8f, 17f, 3.0f, 10.2f, 22f, 3.4f);
            // shoulders + arms
            for (int s = -1; s <= 1; s += 2) {
                float cx = 8 + s * 5.6f;
                r.sprite("paint_yellow").box(cx - 1.9f, 22.4f, 5.8f, cx + 1.9f, 25f, 10.2f);
                float a = carry ? -62f : -swing * s * 0.9f;
                if (work) a = -50f + (float) Math.sin(time * 0.5f + s) * 14f;
                r.push();
                r.rotate(0, a, cx, 22.6f, 8);
                r.sprite("paint_light").box(cx - 1.2f, 15.6f, 6.8f, cx + 1.2f, 22.6f, 9.2f);
                r.sprite("chrome").cylinder(0, cx, 17.4f, 8, 1.2f, 2.8f, 8);
                r.sprite("paint_dark").box(cx - 1.4f, 13.4f, 6.6f, cx + 1.4f, 16f, 9.4f);
                r.pop();
            }
            // neck + head
            r.sprite("cast_iron").box(6.6f, 24.6f, 6.6f, 9.4f, 26f, 9.4f);
            r.sprite("paint_light").box(4.8f, 26f, 5.2f, 11.2f, 31.6f, 10.8f);
            r.sprite("paint_dark").box(5.2f, 27.6f, 10.8f, 10.8f, 30.6f, 11.0f);
            boolean low = bat < 0.25f;
            r.sprite("glass").tint(low ? 0xFFFF5533 : 0xFF55CCFF).glow(true).box(5.6f, 28.1f, 11.0f, 10.4f, 29.9f, 11.2f);
            r.noTint().glow(false);
            r.sprite("paint_yellow").box(4.6f, 31.6f, 5.0f, 11.4f, 32.4f, 11f);                       // hard-hat brim
            r.sprite("paint_dark").box(7.6f, 32.4f, 7.6f, 8.4f, 35f, 8.4f);                           // antenna
            boolean on = blink(e, pt, work ? 5 : 12);
            r.sprite("red_button").tint(on ? 0xFFFF7733 : 0xFF552211).glow(on).box(7.2f, 35f, 7.2f, 8.8f, 36.2f, 8.8f);
            r.noTint().glow(false);
            }
            if (carry) {
                r.sprite("deck_wood").box(4.4f, 14.6f, 11.2f, 11.6f, 15.4f, 15.8f);
                Gfx.item(r, e.carried(), e.level(), 8, 17.2f, 13.6f, 0.75f, 0, true);
            }
            pose.popPose();
        }
    }

    // ------------------------------------------------------------------ Cargo drone
    public static class Drone extends EntityRenderer<CargoDroneEntity> {
        public Drone(EntityRendererProvider.Context c) { super(c); shadowRadius = 0.4f; }
        @Override public ResourceLocation getTextureLocation(CargoDroneEntity e) { return WHITE; }
        @Override public boolean shouldRender(CargoDroneEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return net.indcomplex.client.Cull.visible(e, f, x, y, z, 3, 256); }

        @Override public void render(CargoDroneEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource bufs, int light) {
            float vx = (float) (e.getX() - e.xo), vz = (float) (e.getZ() - e.zo);
            float yRot = Mth.rotLerp(pt, e.yRotO, e.getYRot());
            RenderCtx r = Gfx.beginEntity(pose, bufs, light, yRot);
            float speed = Mth.sqrt(vx * vx + vz * vz);
            // forward tilt proportional to speed
            float tilt = Math.min(18f, speed * 26f);
            if (e.phase() == CargoDroneEntity.LANDED) tilt = 0;
            r.push();
            r.rotate(0, tilt, 8, 4, 8);
            float time = e.tickCount + pt;
            boolean landed = e.phase() == CargoDroneEntity.LANDED;
            float spin = landed ? 0 : time * 70f;
            if (!RobotMeshes.drone(r, spin, !landed, (((int) time) / 6) % 2 == 0, e.hasCrate())) {
            // body shell
            r.sprite("paint_white").box(5, 3.2f, 3.2f, 11, 7.2f, 12.8f);
            r.sprite("paint_blue").box(5.2f, 7.2f, 4f, 10.8f, 8.2f, 12f);
            r.sprite("paint_dark").box(6f, 2.6f, 4f, 10f, 3.2f, 12f);
            r.sprite("glass").tint(0xFF2A4A6A).box(6.2f, 4.4f, 12.8f, 9.8f, 6.4f, 13.1f);
            r.noTint();
            // arms + motors + props at the 4 diagonals
            float[][] mt = {{1.2f, 1.2f}, {14.8f, 1.2f}, {1.2f, 14.8f}, {14.8f, 14.8f}};
            for (int i = 0; i < 4; i++) {
                float mx = mt[i][0], mz = mt[i][1];
                // boom: from body centre to motor
                float len = (float) Math.hypot(mx - 8, mz - 8);
                float ang = (float) Math.toDegrees(Math.atan2(mx - 8, mz - 8));
                r.push();
                r.rotate(1, ang, 8, 0, 8);
                r.sprite("paint_dark").box(7.2f, 5.4f, 8, 8.8f, 6.6f, 8 + len);
                r.pop();
                r.sprite("cast_iron").cylinder(1, mx, 6.2f, mz, 1.5f, 2.2f, 8);
                r.sprite("chrome").cylinder(1, mx, 7.6f, mz, 0.6f, 0.6f, 6);
                r.push();
                r.rotate(1, (i % 2 == 0 ? 1 : -1) * spin, mx, 8, mz);
                r.sprite("carbon").box(mx - 4.2f, 7.9f, mz - 0.5f, mx + 4.2f, 8.2f, mz + 0.5f);
                if (!landed) r.sprite("glass").tint(0x55CCDDFF).cylinder(1, mx, 8.1f, mz, 4.3f, 0.1f, 14);
                r.noTint().pop();
                // landing legs
                r.sprite("paint_dark").box(mx > 8 ? mx - 0.5f : mx - 0.2f, 0f, mz > 8 ? mz - 0.5f : mz - 0.2f, mx + 0.5f, 5.8f, mz + 0.5f);
                r.sprite("rubber_black").box(mx - 1, 0, mz - 1, mx + 1, 0.6f, mz + 1);
            }
            // nav lights
            boolean on = (((int) time) / 6) % 2 == 0;
            r.sprite("red_button").tint(0xFFFF3030).glow(on).box(4.6f, 5f, 3.4f, 5.2f, 5.8f, 4f);
            r.sprite("red_button").tint(0xFF30FF50).glow(on).box(10.8f, 5f, 3.4f, 11.4f, 5.8f, 4f);
            r.noTint().glow(false);
            // crate on the winch
            if (e.hasCrate()) {
                r.sprite("paint_dark").box(7.7f, 0.6f, 7.7f, 8.3f, 2.6f, 8.3f);
                r.sprite("deck_wood").box(4.4f, -5.4f, 4.4f, 11.6f, 0.6f, 11.6f);
                r.sprite("steel_bare").box(4.3f, -2.6f, 4.3f, 11.7f, -2.0f, 11.7f).box(4.3f, -5.4f, 4.3f, 11.7f, -4.9f, 11.7f);
                r.sprite("warning_stripes").box(4.4f, -1.8f, 11.6f, 11.6f, 0.2f, 11.7f);
            }
            }
            r.pop();
            pose.popPose();
        }
    }
}
