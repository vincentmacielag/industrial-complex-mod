/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.sentry;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.IndComplex;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.indcomplex.sentry.SentryNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Sentry turret renderers (cuboids, like the AA gun) and the control screen. */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SentryClient {
    private SentryClient() {}
    static final Map<BlockPos, List<String>> FRIENDS = new HashMap<>();

    public static void onFriends(SentryNet.Friends f) {
        FRIENDS.put(f.pos(), f.names());
        if (Minecraft.getInstance().screen instanceof SentryScreen s && s.getMenu().pos.equals(f.pos())) s.setFriends(f.names());
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) { e.registerBlockEntityRenderer(Sentry.BE.get(), SentryR::new); }
    @SubscribeEvent public static void screens(RegisterMenuScreensEvent e) { e.register(Sentry.MENU.get(), SentryScreen::new); }

    static final class SentryR implements BlockEntityRenderer<SentryBE> {
        SentryR(BlockEntityRendererProvider.Context c) {}

        @Override public void render(SentryBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int ov) {
            if (be.getLevel() == null) return;
            be.part = pt;
            float yaw = Mth.rotLerp(pt, be.prevYaw, be.yaw), pitch = Mth.lerp(pt, be.prevPitch, be.pitch);
            Sentry.Kind k = be.getBlockState().getBlock() instanceof net.indcomplex.sentry.SentryBlock sb ? sb.kind : Sentry.Kind.LIGHT;
            boolean off = be.effMode == Sentry.OFF;
            RenderCtx c = new RenderCtx(ps, buf, light);
            ps.pushPose(); c.translate(8, 0, 8);
            boolean far = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(be.getBlockPos().getCenter()) > 48 * 48;
            if (be.laser) {
                var m = net.indcomplex.client.mesh.MeshDraw.pick("fleet_sentry_laser");
                if (m != null) {
                    net.indcomplex.client.mesh.MeshDraw.part(c, m, far, "base");
                    c.push().rotate(1, -yaw, 0, 0, 0);
                    net.indcomplex.client.mesh.MeshDraw.part(c, m, far, "turret");
                    c.push().translate(0, 22, 0).rotate(0, pitch, 0, 0, 0).translate(0, -22, 0);
                    net.indcomplex.client.mesh.MeshDraw.part(c, m, far, "emitter");
                    c.pop().pop();
                } else {
                    SentryModels.cram(c, be, yaw, pitch, off, far);
                }
            } else switch (k) { case HEAVY, HEAVY_E -> SentryModels.heavy(c, be, yaw, pitch, off, far); case ROBOT, ROBOT_E -> SentryModels.robot(c, be, yaw, pitch, off, far); case RIFLE, RIFLE_E -> SentryModels.rifle(c, be, yaw, pitch, off, far); case S50, S50_E -> SentryModels.sniper(c, be, yaw, pitch, off, far);
                case CRAM, CRAM_E -> SentryModels.cram(c, be, yaw, pitch, off, far); case BOFORS, BOFORS_E -> SentryModels.bofors(c, be, yaw, pitch, off, far); case FIVE, FIVE_E -> SentryModels.five(c, be, yaw, pitch, off, far); default -> SentryModels.light(c, be, yaw, pitch, off, far); }
            ps.popPose();
            if (be.noAmmo && !off) label(ps, buf, light, "NO AMMO", 0xFFFF5050, switch (k) { case LIGHT, LIGHT_E -> 1.65f; case ROBOT, ROBOT_E, RIFLE, RIFLE_E -> 1.75f; case HEAVY, HEAVY_E -> 1.95f; case S50, S50_E -> 2.05f; case BOFORS, BOFORS_E -> be.fit() == net.indcomplex.sentry.GunFit.SMALL ? 2.6f : be.fit() == net.indcomplex.sentry.GunFit.RAISED ? 4.4f : 3.4f; case CRAM, CRAM_E -> 3.35f; case FIVE, FIVE_E -> 4.6f; });
        }

        /** floating billboard text over the turret */
        static void label(PoseStack ps, MultiBufferSource buf, int light, String text, int color, float h) {
            Minecraft mc = Minecraft.getInstance();
            Font f = mc.font;
            ps.pushPose();
            ps.translate(0.5, h, 0.5);
            ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            ps.scale(-0.025f, -0.025f, 0.025f);
            f.drawInBatch(Component.literal(text), -f.width(text) / 2f, 0, color, false, ps.last().pose(), buf, Font.DisplayMode.SEE_THROUGH, 0x66000000, 0xF000F0);
            ps.popPose();
        }

        @Override public AABB getRenderBoundingBox(SentryBE be) { return new AABB(be.getBlockPos()).inflate(gun(be) ? 10 : 3); }
        private static boolean gun(SentryBE be) { return be.getBlockState().getBlock() instanceof net.indcomplex.sentry.SentryBlock b && b.kind.gun(); }
        // the big turrets are seen from further than the 64 blocks of a small block
        @Override public int getViewDistance() { return 160; }
        @Override public boolean shouldRender(SentryBE be, net.minecraft.world.phys.Vec3 cam) { return be.getBlockPos().getCenter().closerThan(cam, gun(be) ? 160 : 64); }
    }
}
