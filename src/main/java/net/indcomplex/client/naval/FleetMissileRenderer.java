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
import net.indcomplex.naval.TargetDrone;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** Air defence missile (thin, white, flame) and the target drone (orange, wings). */
public final class FleetMissileRenderer<T extends Entity> extends EntityRenderer<T> {
    public FleetMissileRenderer(EntityRendererProvider.Context c) { super(c); }
    @Override public ResourceLocation getTextureLocation(T e) { return TextureAtlas.LOCATION_BLOCKS; }
    @Override public void render(T e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
        ps.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, e.xRotO, e.getXRot())));
        RenderCtx r = new RenderCtx(ps, buf, light);
        if (e instanceof TargetDrone) {
            r.scale(1.6f);
            r.sprite("paint_white").tint(0xFFFF7A20).box(-3, -1, -16, 3, 5, 12).box(-2, 0, 12, 2, 4, 17).box(-20, 2, -5, 20, 3, 4).box(-8, 2, -17, 8, 3, -12).box(-0.5f, 3, -17, 0.5f, 10, -11);
            r.noTint().sprite("paint_dark").box(-1.5f, 5, -14, 1.5f, 8, -5);
        } else {
            r.sprite("paint_white").noTint().box(-1.6f, -1.6f, -22, 1.6f, 1.6f, 18).box(-1, -1, 18, 1, 1, 24);
            r.sprite("paint_dark").box(-5, -0.2f, -22, 5, 0.2f, -16).box(-0.2f, -5, -22, 0.2f, 5, -16).box(-3.4f, -0.2f, -6, 3.4f, 0.2f, 6).box(-0.2f, -3.4f, -6, 0.2f, 3.4f, 6);
            float f = 14 + 5 * Mth.sin((e.tickCount + pt) * 2.3f);
            r.glow(true).sprite("flame").box(-1.8f, -0.4f, -22 - f, 1.8f, 0.4f, -22).box(-0.4f, -1.8f, -22 - f, 0.4f, 1.8f, -22);
            r.glow(false);
        }
        ps.popPose();
    }
}
