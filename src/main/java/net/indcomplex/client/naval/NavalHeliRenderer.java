/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.NavalHeli;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Renders a live airborne or deck-mounted NavalHeli entity using its .icm mesh and folding rig. */
public final class NavalHeliRenderer extends EntityRenderer<NavalHeli> {
    public NavalHeliRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 2.2f;
    }

    @Override public ResourceLocation getTextureLocation(NavalHeli e) {
        return ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");
    }

    @Override public void render(NavalHeli e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, pt, ps, buf, light);
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        float pitch = Mth.lerp(pt, e.prevPitchVis, e.pitchVis);
        float roll = Mth.lerp(pt, e.prevRollVis, e.rollVis);
        ps.translate(0, 1.2f, 0);
        ps.mulPose(Axis.XP.rotationDegrees(pitch));
        ps.mulPose(Axis.ZP.rotationDegrees(roll));
        ps.translate(0, -1.2f, 0);

        float rotor = Mth.lerp(pt, e.prevRotorAngle, e.rotorAngle);
        if (e.rotorAngle < e.prevRotorAngle) rotor = (e.prevRotorAngle + (e.rotorAngle + 360f - e.prevRotorAngle) * pt) % 360f;
        float door = Mth.lerp(pt, e.prevDoorOpen, e.doorOpen);
        boolean far = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(e.position()) > 85 * 85;
        int tint = e.hurtFlash > 0 ? 0xFFFFD8CC : 0xFFFFFFFF;
        RenderCtx r = new RenderCtx(ps, buf, light);
        NavalHeliModel.render(r, e.kindIdx(), e.fold(), rotor, door, e.ballYaw(), far, tint);
        ps.popPose();
    }
}
