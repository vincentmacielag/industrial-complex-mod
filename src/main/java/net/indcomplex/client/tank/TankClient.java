/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.tank;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.vehicles.VehicleRenderer;
import net.indcomplex.tank.Tank;
import net.indcomplex.tank.TankEntity;
import net.indcomplex.tank.TankNet;
import net.indcomplex.tank.TankShell;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of the tank: renderers, gun-fire input (LMB main gun, RMB coax MG), third-person camera pulled back for an 8 m vehicle. */
public final class TankClient {
    private TankClient() {}
    private static int lastBits = -1, timer;

    static final class ShellRenderer extends EntityRenderer<TankShell> {
        ShellRenderer(EntityRendererProvider.Context c) { super(c); }
        @Override public ResourceLocation getTextureLocation(TankShell e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
        @Override public boolean shouldRender(TankShell e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return true; }
        @Override public void render(TankShell e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
            ps.pushPose();
            ps.translate(0, 0.2, 0);
            ps.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
            ps.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, e.xRotO, e.getXRot())));
            RenderCtx r = new RenderCtx(ps, buf, 0xF000F0);
            r.sprite("steel_bare").tint(0xFF8A8F96).cylinder(2, 0, 0, 0, 1.6f, 9f, 8);
            r.sprite("flame").tint(0xFFFFB040).glow(true).cone(2, 0, 0, 5.6f, 1.6f, 0.2f, 3f, 8);
            r.sprite("flame").tint(0xFFFF7A20).glow(true).cone(2, 0, 0, -9f, 3.2f, 0.4f, 12f, 8);
            r.glow(false).noTint();
            ps.popPose();
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(Tank.TANK.get(), c -> new VehicleRenderer<TankEntity>(c, TankModel::render, 8f, VehicleRenderer.Tilt.LAND));
            e.registerEntityRenderer(Tank.SHELL.get(), ShellRenderer::new);
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || !(mc.player.getVehicle() instanceof TankEntity t) || !t.isGunnerSeat(mc.player)) { lastBits = -1; return; }
            int bits = 0;
            if (mc.screen == null) { if (mc.options.keyAttack.isDown()) bits |= 1; if (mc.options.keyUse.isDown()) bits |= 2; }
            if (bits != lastBits || ++timer >= 10) { timer = 0; lastBits = bits; PacketDistributor.sendToServer(new TankNet.Fire(bits)); }
        }
        @SubscribeEvent public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || !(mc.player.getVehicle() instanceof TankEntity t) || !t.isGunnerSeat(mc.player)) return;
            if (e.isAttack() || e.isUseItem()) { e.setCanceled(true); e.setSwingHand(false); }
        }
        /** closed armored vehicles: the crew sits inside the hull and is not drawn (they used to stick out through the armor) */
        @SubscribeEvent public static void crew(net.neoforged.neoforge.client.event.RenderLivingEvent.Pre<?, ?> e) {
            var v = e.getEntity().getVehicle();
            if (v instanceof TankEntity || v instanceof net.indcomplex.vehicles.Apc) e.setCanceled(true);
        }
        @SubscribeEvent public static void camera(CalculateDetachedCameraDistanceEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.getVehicle() instanceof TankEntity) e.setDistance(Math.max(e.getDistance(), 10f));
        }
    }
}
