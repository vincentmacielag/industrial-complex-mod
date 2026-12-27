/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.vehicles.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws any vehicle with a RenderCtx pixel model + suspension pitch/roll and bob. */
public class VehicleRenderer<T extends VehicleBase> extends EntityRenderer<T> {
    public interface Model<T extends VehicleBase> { void render(T v, RenderCtx r, float pt); }
    public enum Tilt { LAND, FIGHTER, HELI }

    private final Model<T> model;
    private final float pivotY;
    private final Tilt tilt;

    public VehicleRenderer(EntityRendererProvider.Context ctx, Model<T> model, float pivotY, Tilt tilt) {
        super(ctx);
        this.model = model; this.pivotY = pivotY; this.tilt = tilt;
        this.shadowRadius = tilt == Tilt.LAND ? 0.9f : 0f;
    }

    @Override public ResourceLocation getTextureLocation(T e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(T e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return e.hasPassenger(net.minecraft.client.Minecraft.getInstance().player) || net.indcomplex.client.Cull.visible(e, f, x, y, z, 8, 192); }

    @Override
    public void render(T e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, pt, ps, buf, light);
        ps.pushPose();
        float pitch, roll;
        if (tilt == Tilt.FIGHTER) { pitch = Mth.lerp(pt, e.xRotO, e.getXRot()); roll = Mth.lerp(pt, e.prevRollVis, e.rollVis); }
        else { pitch = Mth.lerp(pt, e.prevPitchVis, e.pitchVis); roll = Mth.lerp(pt, e.prevRollVis, e.rollVis); }
        ps.translate(0, Mth.lerp(pt, e.prevBobVis, e.bobVis), 0);
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        float k = e.modelScale();
        if (RideCamera.firstPersonRider(e) && e.cockpitFrame()) { if (!GroundOpticsHud.isZoomed()) cockpitFrame(e, ps, buf, light, pitch, roll); ps.popPose(); return; }
        ps.scale(k, k, k);
        ps.translate(0, pivotY / 16f, 0);
        ps.mulPose(Axis.XP.rotationDegrees(pitch));
        ps.mulPose(Axis.ZP.rotationDegrees(roll));
        ps.translate(0, -pivotY / 16f, 0);
        // hurt flash: tiny shudder
        if (e.hurtFlash > 0) ps.mulPose(Axis.ZP.rotationDegrees((float) Math.sin((e.hurtFlash + pt) * 2.4f) * 1.4f));
        RenderCtx r = new RenderCtx(ps, buf, light);
        Mdl.cur = e;
        model.render(e, r, pt);
        Mdl.cur = null;
        ps.popPose();
    }

    /** first person: the body would swallow the camera, so draw only a dash and two windscreen pillars at the rider's seat */
    private void cockpitFrame(T e, PoseStack ps, MultiBufferSource buf, int light, float pitch, float roll) {
        net.minecraft.world.phys.Vec3 s = e.seatPos(e.getPassengers().indexOf(net.minecraft.client.Minecraft.getInstance().player));
        ps.translate(s.x, s.y + (e.seatIsCushion() ? e.seatLift() + 0.6 : 0), s.z);   // the frame was tuned with the eye 0.6 lower (see VehicleBase.seatLift)
        ps.mulPose(Axis.XP.rotationDegrees(pitch * 0.5f));
        ps.mulPose(Axis.ZP.rotationDegrees(roll * 0.5f));
        RenderCtx r = new RenderCtx(ps, buf, light);
        r.sprite("paint_dark").noTint();
        r.box(-18f, 5f, 12f, 18f, 9f, 20f);               // dash
        r.box(-18f, 9f, 15f, -17f, 26f, 16f);
        r.box(17f, 9f, 15f, 18f, 26f, 16f);               // right windscreen pillar
    }

    public static VehicleRenderer<Pickup> pickup(EntityRendererProvider.Context c) { return new VehicleRenderer<>(c, GroundModels::pickup, 7f, Tilt.LAND); }
    public static VehicleRenderer<Forklift> forklift(EntityRendererProvider.Context c) { return new VehicleRenderer<>(c, GroundModels::forklift, 5f, Tilt.LAND); }
    public static VehicleRenderer<CashTruck> cash(EntityRendererProvider.Context c) { return new VehicleRenderer<>(c, GroundModels::cashTruck, 8f, Tilt.LAND); }
    public static VehicleRenderer<Apc> apc(EntityRendererProvider.Context c) { return new VehicleRenderer<>(c, GroundModels::apc, 8f, Tilt.LAND); }
    public static VehicleRenderer<Fighter> jet(EntityRendererProvider.Context c) { return new VehicleRenderer<>(c, (e, r, pt) -> { if (e instanceof StealthJet sj) StealthModel.render(sj, r, pt); else AirModels.jet(e, r, pt); }, 12f, Tilt.FIGHTER); }
    public static VehicleRenderer<Helicopter> heli(EntityRendererProvider.Context c) { return new VehicleRenderer<>(c, HeliModels::render, 8f, Tilt.HELI); }
    public static VehicleRenderer<StealthJet> stealth(EntityRendererProvider.Context c) { return new VehicleRenderer<>(c, StealthModel::render, 12f, Tilt.FIGHTER); }
}
