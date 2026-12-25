/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.traffic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.traffic.TrafficVehicle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws a traffic vehicle with the pixel models; yaw/pitch come from the entity's own continuous client values (no wrap spin). */
public class TrafficRenderer extends EntityRenderer<TrafficVehicle> {
    public TrafficRenderer(EntityRendererProvider.Context ctx) { super(ctx); this.shadowRadius = 0.9f; }
    @Override public ResourceLocation getTextureLocation(TrafficVehicle e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(TrafficVehicle e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return net.indcomplex.client.Cull.visible(e, f, x, y, z, 8, 144); }

    @Override
    public void render(TrafficVehicle e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, pt, ps, buf, light);
        ps.pushPose();
        float vy = Mth.lerp(pt, e.visYawO, e.visYaw), pitch = Mth.lerp(pt, e.visPitchO, e.visPitch);
        ps.mulPose(Axis.YP.rotationDegrees(-vy));
        ps.mulPose(Axis.XP.rotationDegrees(pitch));
        if (e.hurtFlash > 0) ps.mulPose(Axis.ZP.rotationDegrees((float) Math.sin((e.hurtFlash + pt) * 2.4f) * 1.2f));
        RenderCtx r = new RenderCtx(ps, buf, light);
        boolean old = M.hidePeople; M.hidePeople = old || e.flag(TrafficVehicle.F_NODRIVER); TrafficModels.render(e, r, pt); M.hidePeople = old;
        ps.popPose();
    }
}
