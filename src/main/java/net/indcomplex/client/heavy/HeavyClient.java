/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.heavy;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.client.defense.MissileModel;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.Reg;
import net.indcomplex.heavy.Heavy;
import net.indcomplex.heavy.HeavyNet;
import net.indcomplex.heavy.Sam;
import net.indcomplex.heavy.SamLauncherItem;
import net.indcomplex.heavy.SamMissileEntity;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class HeavyClient {
    private HeavyClient() {}
    private static int samTarget = -1, samProg = 0, samSeen = 0;

    public static void onSam(HeavyNet.SamState s) { samTarget = s.target(); samProg = s.prog(); samSeen = 0; }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("heavy_hud"), HeavyClient::hud); }
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(Heavy.SAM_MISSILE.get(), SamRenderer::new);
            e.registerEntityRenderer(Heavy.GRENADE40.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
    public static final class GameBus {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (++samSeen > 8) samTarget = -1;
            if (mc.player == null || mc.screen != null) return;
        }
    }

    // ---------------------------------------------------------------- HUD
    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (samTarget >= 0 && mc.player.getMainHandItem().getItem() instanceof SamLauncherItem) {
            Entity t = mc.level == null ? null : mc.level.getEntity(samTarget);
            if (t != null) {
                float pt = dt.getGameTimeDeltaPartialTick(false);
                Vec3 eye = mc.player.getEyePosition(pt), f = mc.player.getViewVector(pt);
                Vec3 right = f.cross(new Vec3(0, 1, 0)).normalize(), up = right.cross(f).normalize();
                Vec3 v = t.getBoundingBox().getCenter().subtract(eye);
                double z = v.dot(f);
                if (z > 1) {
                    double focal = (h / 2.0) / Math.tan(Math.toRadians(mc.options.fov().get()) / 2.0);
                    int sx = (int) (w / 2.0 + v.dot(right) / z * focal), sy = (int) (h / 2.0 - v.dot(up) / z * focal);
                    int half = (int) Mth.clamp(t.getBbWidth() * 0.6 / z * focal, 14, 90);
                    boolean locked = samProg >= Sam.LOCK_TICKS;
                    int col = locked ? 0xFFFF3030 : 0xFFFFD040;
                    int th = 2, c = Math.max(6, half / 3);
                    corner(g, sx - half, sy - half, c, th, col, 1, 1); corner(g, sx + half, sy - half, c, th, col, -1, 1);
                    corner(g, sx - half, sy + half, c, th, col, 1, -1); corner(g, sx + half, sy + half, c, th, col, -1, -1);
                    if (!locked) g.fill(sx - half, sy + half + 6, sx - half + (int) (2 * half * samProg / (float) Sam.LOCK_TICKS), sy + half + 9, col);
                    g.drawCenteredString(mc.font, locked ? "LOCK  " + (int) z + " m" : "TRACKING " + (int) z + " m", sx, sy + half + 12, col);
                }
            }
        }
    }
    private static void corner(GuiGraphics g, int x, int y, int len, int th, int col, int dx, int dy) {
        g.fill(Math.min(x, x + dx * len), Math.min(y, y + dy * th), Math.max(x, x + dx * len), Math.max(y, y + dy * th), col);
        g.fill(Math.min(x, x + dx * th), Math.min(y, y + dy * len), Math.max(x, x + dx * th), Math.max(y, y + dy * len), col);
    }

    // ---------------------------------------------------------------- renderers
    public static class SamRenderer extends EntityRenderer<SamMissileEntity> {
        public SamRenderer(EntityRendererProvider.Context c) { super(c); }
        @Override public boolean shouldRender(SamMissileEntity e, Frustum f, double x, double y, double z) { return true; }
        @Override public ResourceLocation getTextureLocation(SamMissileEntity e) { return TextureAtlas.LOCATION_BLOCKS; }
        @Override public void render(SamMissileEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, e.xRotO, e.getXRot())));
            pose.translate(0, 0, -0.2);
            RenderCtx r = new RenderCtx(pose, buf, 0xF000F0);
            r.scale(0.24f);
            MissileModel.draw(r, 1f, (e.tickCount + pt) / 20f);
            pose.popPose();
        }
    }
}
