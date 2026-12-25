/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.rides.CoasterCar;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Sits and tilts the car on the track the way the vanilla cart renderer does, then draws our own car. */
public class CoasterCarRenderer extends EntityRenderer<CoasterCar> {
    public CoasterCarRenderer(EntityRendererProvider.Context c) { super(c); shadowRadius = 0.6f; }

    @Override public ResourceLocation getTextureLocation(CoasterCar e) { return ResourceLocation.withDefaultNamespace("textures/entity/minecart.png"); }

    @Override public void render(CoasterCar e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, pt, ps, buf, light);
        ps.pushPose();
        float bank = Mth.lerp(pt, e.prevBank, e.bank);
        if (e.following() || e.looping()) {
            // on a loop or behind the front car the car knows its own heading and slope
            ps.mulPose(Axis.YP.rotationDegrees(-e.rideYaw));
            ps.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(pt, e.prevRidePitch, e.ridePitch)));
            ps.mulPose(Axis.ZP.rotationDegrees(bank));
            RideModels.coasterCar(e, new RenderCtx(ps, buf, light), pt);
            ps.popPose();
            return;
        }
        double x = Mth.lerp((double) pt, e.xOld, e.getX()), y = Mth.lerp((double) pt, e.yOld, e.getY()), z = Mth.lerp((double) pt, e.zOld, e.getZ());
        Vec3 on = e.getPos(x, y, z);
        float pitch = Mth.lerp(pt, e.xRotO, e.getXRot());
        if (on != null) {
            Vec3 a = e.getPosOffs(x, y, z, 0.3F), b = e.getPosOffs(x, y, z, -0.3F);
            if (a == null) a = on;
            if (b == null) b = on;
            ps.translate(on.x - x, (a.y + b.y) / 2.0 - y, on.z - z);
            Vec3 d = b.add(-a.x, -a.y, -a.z);
            if (d.length() != 0) {
                d = d.normalize();
                yaw = (float) (Math.atan2(d.z, d.x) * 180.0 / Math.PI);
                pitch = (float) (Math.atan(d.y) * 73.0);
            }
        }
        ps.translate(0, 0.375, 0);
        ps.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        ps.mulPose(Axis.ZP.rotationDegrees(-pitch));
        ps.translate(0, -0.375, 0);
        ps.mulPose(Axis.YP.rotationDegrees(90));   // the model's length runs along z, the track direction here along x
        // turn it to face the way it last moved, like the cars that follow it
        if (Math.abs(Mth.wrapDegrees(270 - yaw + e.rideYaw)) > 90) ps.mulPose(Axis.YP.rotationDegrees(180));
        ps.mulPose(Axis.ZP.rotationDegrees(bank));
        RideModels.coasterCar(e, new RenderCtx(ps, buf, light), pt);
        ps.popPose();
    }
}
