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
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.plants.HumanoidRobotEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** A jointed two-legged robot: white shell, dark actuators at hips, knees, shoulders and elbows, sensor head. */
public class HumanoidRenderer extends EntityRenderer<HumanoidRobotEntity> {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    public HumanoidRenderer(EntityRendererProvider.Context c) { super(c); shadowRadius = 0.35f; }
    @Override public ResourceLocation getTextureLocation(HumanoidRobotEntity e) { return WHITE; }

    @Override public void render(HumanoidRobotEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource bufs, int light) {
        RenderCtx r = Gfx.beginEntity(pose, bufs, light, Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot));
        float pos = e.walkAnimation.position(pt), spd = Math.min(1f, e.walkAnimation.speed(pt) * 2.2f);
        float swing = (float) Math.sin(pos * 0.9f) * 34f * spd, time = e.tickCount + pt;
        boolean work = e.state() == AutomatonEntity.S_WORK, carry = !e.carried().isEmpty(), low = e.batteryFrac() < 0.25f;
        float arm = carry ? -60f : work ? -52f + (float) Math.sin(time * 0.6f) * 16f : -swing * 0.9f;
        int glow = low ? 0xFFFF5533 : work ? 0xFF4ADE80 : 0xFFFBBF24;
        body(r, swing, arm, work && !carry ? -1f : 1f, glow);
        if (carry) Gfx.item(r, e.carried(), e.level(), 8, 17.5f, 14f, 0.7f, 0, true);
        pose.popPose();
    }

    /** Model space: 16 units = 1 block, x 8 / z 8 is the middle, front = +z. */
    public static void body(RenderCtx r, float swing, float arm, float other, int glow) {
        if (RobotMeshes.humanoid(r, swing, arm, arm * other, glow)) return;
        for (int s = -1; s <= 1; s += 2) {
            float cx = 8 + s * 2.5f;
            r.push();
            r.rotate(0, swing * s, cx, 14f, 8);
            r.sprite("paint_dark").cylinder(0, cx, 14f, 8, 1.5f, 2.6f, 10);                       // hip actuator
            r.sprite("paint_light").box(cx - 1.2f, 8.4f, 7.0f, cx + 1.2f, 13.4f, 9.4f);            // thigh
            r.sprite("steel_bare").cylinder(0, cx, 7.8f, 8, 1.3f, 2.8f, 10);                      // knee
            r.sprite("paint_light").box(cx - 1.0f, 1.6f, 6.9f, cx + 1.0f, 7.2f, 9.0f);            // shin
            r.sprite("chrome").box(cx - 0.3f, 2.2f, 6.2f, cx + 0.3f, 7.0f, 6.9f);                 // calf push rod
            r.sprite("paint_dark").box(cx - 1.6f, 0, 6.2f, cx + 1.6f, 1.6f, 11.0f);              // foot
            r.pop();
        }
        r.sprite("paint_dark").box(4.6f, 13.6f, 6.4f, 11.4f, 16f, 9.6f);                             // pelvis
        r.sprite("steel_bare").box(6.4f, 16f, 6.8f, 9.6f, 18f, 9.2f);                                // waist
        r.sprite("paint_light").box(4.0f, 18f, 5.8f, 12f, 25.4f, 10.4f);                             // chest
        r.sprite("paint_blue").box(4.8f, 19f, 10.4f, 11.2f, 24.4f, 10.9f);                           // chest plate
        r.sprite("control_screen").tint(glow).glow(true).box(6.6f, 21.4f, 10.9f, 9.4f, 22.8f, 11.1f);
        r.noTint().glow(false);
        r.sprite("vent_grille").box(5.2f, 19f, 4.4f, 10.8f, 24f, 5.8f);                              // battery back
        for (int s = -1; s <= 1; s += 2) {
            float cx = 8 + s * 5.4f, a = s < 0 ? arm : arm * other;
            r.sprite("paint_dark").cylinder(0, cx - s * 0.2f, 23.8f, 8, 1.8f, 2.8f, 12);             // shoulder
            r.push();
            r.rotate(0, a, cx, 23.8f, 8);
            r.sprite("paint_light").box(cx - 0.9f, 18.6f, 7.1f, cx + 0.9f, 23f, 8.9f);             // upper arm
            r.sprite("steel_bare").cylinder(0, cx, 17.8f, 8, 1.1f, 2.4f, 10);                      // elbow
            r.sprite("paint_light").box(cx - 0.8f, 13.4f, 7.2f, cx + 0.8f, 17.2f, 8.8f);           // forearm
            r.sprite("paint_dark").box(cx - 1.0f, 11.8f, 7.0f, cx + 1.0f, 13.4f, 9.0f);            // palm
            r.sprite("chrome");
            for (int f = 0; f < 3; f++) r.box(cx - 0.9f + f * 0.7f, 10.2f, 8.2f, cx - 0.5f + f * 0.7f, 11.8f, 8.7f);
            r.box(cx - 0.3f, 10.6f, 7.0f, cx + 0.3f, 11.8f, 7.4f);                                 // thumb
            r.pop();
        }
        r.sprite("cast_iron").cylinder(1, 8, 26f, 8, 1.1f, 1.4f, 10);                                // neck
        r.sprite("paint_light").box(5.6f, 26.6f, 5.8f, 10.4f, 31f, 10.4f);                           // head
        r.sprite("paint_dark").box(5.9f, 27.4f, 10.4f, 10.1f, 30.4f, 10.8f);                         // face
        r.sprite("glass").tint(glow).glow(true).box(6.4f, 28.8f, 10.8f, 9.6f, 29.6f, 11.0f);
        r.noTint().glow(false);
        r.sprite("paint_dark").cylinder(1, 8, 31.5f, 8, 1.4f, 1.0f, 10);                             // lidar puck
    }
}
