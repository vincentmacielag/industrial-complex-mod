/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.factions;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.IndComplex;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.sentry.GunFx;
import net.indcomplex.client.sentry.GunModels;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.ShoreBatteryBE;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * 043 milbases: renders the full-size 5x5x4 Shore Battery (concrete turning pad + 5-inch coastal turret + 8.8-block barrel)
 * with smooth tracking, recoil, status lamp, and muzzle flash/smoke/case ejection via GunModels & GunFx.
 */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ShoreBatteryRenderer {
    private ShoreBatteryRenderer() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Factions.BATTERY_BE.get(), R::new);
    }

    static final class R implements BlockEntityRenderer<ShoreBatteryBE> {
        R(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public void render(ShoreBatteryBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int ov) {
            if (be.getLevel() == null) return;
            float yaw = Mth.rotLerp(pt, be.prevYaw, be.aimYaw);
            float pitch = Mth.lerp(pt, be.prevPitch, be.aimPitch);
            boolean big = be.isBig();

            if (be.lastClientShot >= 0 && be.shotSeq != be.lastClientShot) {
                be.lastClientShot = be.shotSeq;
                be.kick = 14f;
                Vec3 muzzle = be.muzzlePos();
                Vec3 dir = ShoreBatteryBE.lookVec(yaw, pitch).normalize();
                GunFx.shot(big, muzzle, dir, 140.0, ShoreBatteryBE.SHELL_SPEED, big ? GunModels.FIVE_TIP / 16.0 : 2.0);
            }

            float kick = GunModels.back(Math.max(0f, be.kick - pt), 14f, 10f);
            int lamp = be.mode == ShoreBatteryBE.MODE_OFF ? 0 : be.hasRadar ? 2 : 1;
            boolean far = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
                    .distanceToSqr(be.getBlockPos().getCenter()) > 64 * 64;

            RenderCtx c = new RenderCtx(ps, buf, light);
            ps.pushPose();
            c.translate(8, 0, 8);
            if (big) {
                GunModels.pad(c, far);
                GunModels.five(c, yaw, pitch, kick, lamp, far);
            } else {
                ps.scale(0.32f, 0.32f, 0.32f);
                GunModels.five(c, yaw, pitch, kick, lamp, true);
            }
            ps.popPose();
        }

        @Override public AABB getRenderBoundingBox(ShoreBatteryBE be) { return new AABB(be.getBlockPos()).inflate(10); }
        @Override public int getViewDistance() { return 180; }
        @Override public boolean shouldRender(ShoreBatteryBE be, Vec3 cam) { return be.getBlockPos().getCenter().closerThan(cam, 180); }
    }
}
