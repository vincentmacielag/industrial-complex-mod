/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.defense;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.machine.MultiblockRenderer;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.defense.LaunchPadBlockEntity;
import net.indcomplex.defense.OrbitalRocketEntity;
import net.indcomplex.defense.TacticalMissileEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

public final class DefenseRenderers {
    private DefenseRenderers() {}

    /** Pad renderer: the tower and rocket rise ~12 blocks above the controller, so the culling box must too. */
    public static class PadRenderer extends MultiblockRenderer<LaunchPadBlockEntity> {
        public PadRenderer(BlockEntityRendererProvider.Context c) { super(c); }
        @Override public AABB getRenderBoundingBox(LaunchPadBlockEntity be) {
            return new AABB(be.getBlockPos()).inflate(2, 0, 2).expandTowards(0, 52, 0);
        }
        @Override public int getViewDistance() { return 512; }
    }

    public static class MissileRenderer extends EntityRenderer<TacticalMissileEntity> {
        public MissileRenderer(EntityRendererProvider.Context c) { super(c); }
        @Override public boolean shouldRender(TacticalMissileEntity e, Frustum f, double x, double y, double z) { return true; }
        @Override public ResourceLocation getTextureLocation(TacticalMissileEntity e) { return TextureAtlas.LOCATION_BLOCKS; }
        @Override
        public void render(TacticalMissileEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
            float pitch = Mth.lerp(pt, e.xRotO, e.getXRot());
            float b = Mth.clamp((e.tickCount + pt) / 28f, 0f, 1f); b = b * b * (3 - 2 * b);   // pitch over from vertical after launch
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(b, -90f, pitch)));
            pose.translate(0, 0, -5.5);   // model is 11 m long; centre it on the entity position
            RenderCtx r = new RenderCtx(pose, buf, 0xF000F0);
            float time = (e.tickCount + pt) / 20f;   // only the Missile Launcher truck fires this one
            if (!BallisticModel.fly(r, false, time)) MissileModel.drawBig(r, 1f, time);
            pose.popPose();
        }
    }

    public static class RpgRenderer extends EntityRenderer<net.indcomplex.defense.RpgRocketEntity> {
        public RpgRenderer(EntityRendererProvider.Context c) { super(c); }
        @Override public boolean shouldRender(net.indcomplex.defense.RpgRocketEntity e, Frustum f, double x, double y, double z) { return true; }
        @Override public ResourceLocation getTextureLocation(net.indcomplex.defense.RpgRocketEntity e) { return TextureAtlas.LOCATION_BLOCKS; }
        @Override
        public void render(net.indcomplex.defense.RpgRocketEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, e.xRotO, e.getXRot())));
            pose.translate(0, 0, -0.3);
            RenderCtx r = new RenderCtx(pose, buf, 0xF000F0);
            r.scale(0.36f);
            MissileModel.draw(r, 1f, (e.tickCount + pt) / 20f);
            pose.popPose();
        }
    }

    public static class RocketRenderer extends EntityRenderer<OrbitalRocketEntity> {
        public RocketRenderer(EntityRendererProvider.Context c) { super(c); }
        @Override public boolean shouldRender(OrbitalRocketEntity e, Frustum f, double x, double y, double z) { return true; }
        @Override public ResourceLocation getTextureLocation(OrbitalRocketEntity e) { return TextureAtlas.LOCATION_BLOCKS; }
        @Override
        public void render(OrbitalRocketEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
            int age = e.flightAge();
            pose.pushPose();
            float t = (age + pt) / 20f;
            float shake = age < OrbitalRocketEntity.HOLD ? 0.012f : 0.004f * Math.min(3, age / 40f);
            pose.translate(Mth.sin(t * 90f) * shake, 0, Mth.cos(t * 77f) * shake);
            RenderCtx r = new RenderCtx(pose, buf, 0xF000F0);
            float flame = age <= 0 ? 0.85f : Math.min(1f, 0.85f + age / 200f);
            RocketModel.drawFull(r, flame, t, 0f);
            pose.popPose();
        }
    }
}
