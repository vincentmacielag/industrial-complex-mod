/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.fortify;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.client.defense.MissileModel;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.core.Reg;
import net.indcomplex.fortify.Emplaced;
import net.indcomplex.fortify.Fortify;
import net.indcomplex.fortify.Gun;
import net.indcomplex.fortify.RocketEntity;
import net.indcomplex.heavy.Heavy;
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
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Mounted weapons, client side: models, trigger, HUD, ammo screen. */
public final class FortifyClient {
    private FortifyClient() {}

    public static void open(int entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getEntity(entity) instanceof Emplaced g) mc.setScreen(new FortifyScreen(g));
    }

    /** 042 milbase: the steel stand under a gun the installers put on a tower or in a bunker */
    private static final ModelResourceLocation STAND = ModelResourceLocation.standalone(Reg.id("item/gun/mount_stand"));
    private static String model(Gun g) {
        return switch (g) { case MG50 -> "item/gun/heavy_mg_body"; case MG30 -> "item/gun/mg30_body"; case RECOILLESS -> "item/gun/recoilless_body";
            default -> null; };   // 043: TOW and Spike are drawn by StandModels
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent public static void models(ModelEvent.RegisterAdditional e) {
            for (Gun g : Gun.values()) if (g != Gun.MG50 && model(g) != null) e.register(ModelResourceLocation.standalone(Reg.id(model(g))));   // .50 is registered by GunModels
            e.register(STAND);   // 042 milbase
        }
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("emplace_hud"), FortifyClient::hud); }
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(Heavy.MG.get(), GunRenderer::new);
            e.registerEntityRenderer(Fortify.MG30.get(), GunRenderer::new);
            e.registerEntityRenderer(Fortify.RECOILLESS.get(), GunRenderer::new);
            e.registerEntityRenderer(Fortify.TOW.get(), GunRenderer::new);
            e.registerEntityRenderer(Fortify.SPIKE.get(), GunRenderer::new);
            e.registerEntityRenderer(Fortify.ROCKET.get(), Rocket::new);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
    public static final class GameBus {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null) return;
            if (mc.player.getVehicle() instanceof Emplaced && (mc.options.keyAttack.isDown() || net.indcomplex.client.arsenal.GunClient.forceFire))
                PacketDistributor.sendToServer(new ArsNet.Fire(false));
        }
        @SubscribeEvent public static void attack(InputEvent.InteractionKeyMappingTriggered e) {
            Minecraft mc = Minecraft.getInstance();
            if (e.isAttack() && mc.player != null && mc.player.getVehicle() instanceof Emplaced) { e.setCanceled(true); e.setSwingHand(false); }
        }
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !(mc.player.getVehicle() instanceof Emplaced e)) return;
        int w = g.guiWidth(), h = g.guiHeight();
        Gun gun = e.gun();
        int x = w / 2 - 50, y = h - 52;
        g.fill(x - 2, y - 2, x + 102, y + 8, 0xAA000000);
        String line;
        if (gun.mg()) {
            int heat = Mth.clamp(e.heat(), 0, 100);
            g.fill(x, y, x + heat, y + 6, e.jammed() || heat >= 90 ? 0xFFE03030 : heat > 60 ? 0xFFE8A030 : 0xFF60C060);
            line = gun.title + "   rounds " + e.ammo() + (e.jammed() ? "   OVERHEAT" : "   heat " + heat + "%");
        } else {
            int left = e.reloading();
            g.fill(x, y, x + (int) (100 * (1 - left / (float) gun.reload)), y + 6, left > 0 ? 0xFFE8A030 : 0xFF60C060);
            line = gun.title + "   ammo " + e.ammo() + (left > 0 ? "   RELOADING" : e.ammo() > 0 ? "   READY" : "   EMPTY");
        }
        g.drawCenteredString(mc.font, line, w / 2, y - 12, 0xFFFFFF);
        g.fill(w / 2 - 1, h / 2 - 8, w / 2 + 1, h / 2 + 8, 0xCCFFFFFF);
        g.fill(w / 2 - 8, h / 2 - 1, w / 2 + 8, h / 2 + 1, 0xCCFFFFFF);
    }

    public static class GunRenderer<T extends Emplaced> extends EntityRenderer<T> {
        public GunRenderer(EntityRendererProvider.Context c) { super(c); }
        @Override public ResourceLocation getTextureLocation(T e) { return TextureAtlas.LOCATION_BLOCKS; }
        @Override public void render(T e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
            float aim = e.getEntityData().get(Emplaced.AIM_YAW);
            Entity rider = e.getFirstPassenger();
            if (rider != null) aim = Mth.rotLerp(pt, rider.yRotO, rider.getYRot());
            if (e.raised()) {   // 042 milbase: stands still while the gun turns
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180f - e.getYRot()));
                pose.translate(-0.5, -Emplaced.STAND, -0.5);
                Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(), buf.getBuffer(Sheets.cutoutBlockSheet()), null,
                        Minecraft.getInstance().getModelManager().getModel(STAND), 1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
            if (e.gun() == Gun.TOW || e.gun() == Gun.SPIKE) {   // 043: drawn launchers, +z is ahead
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(-aim));
                RenderCtx c = new RenderCtx(pose, buf, light);
                boolean far = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(e.position()) > 48 * 48;
                if (e.gun() == Gun.TOW) net.indcomplex.client.sentry.StandModels.tow(c, far); else net.indcomplex.client.sentry.StandModels.spike(c, far);
                pose.popPose();
                return;
            }
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180f - aim));
            pose.translate(-0.5, 0, e.gun() == Gun.MG50 ? -0.5 - 9 / 16.0 : -0.5);   // the .50 json is shifted 9 px back
            BakedModel m = Minecraft.getInstance().getModelManager().getModel(ModelResourceLocation.standalone(Reg.id(model(e.gun()))));
            Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(), buf.getBuffer(Sheets.cutoutBlockSheet()), null, m, 1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    public static class Rocket extends EntityRenderer<RocketEntity> {
        public Rocket(EntityRendererProvider.Context c) { super(c); }
        @Override public boolean shouldRender(RocketEntity e, Frustum f, double x, double y, double z) { return true; }
        @Override public ResourceLocation getTextureLocation(RocketEntity e) { return TextureAtlas.LOCATION_BLOCKS; }
        @Override public void render(RocketEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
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
