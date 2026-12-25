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
import net.indcomplex.naval.ShellProjectile;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/** Naval shell (dark casing, brass band) or rocket (white body, red nose, glowing exhaust), pointing along its flight path. */
public class ShellRenderer extends EntityRenderer<ShellProjectile> {
    public ShellRenderer(EntityRendererProvider.Context c) { super(c); }
    @Override public ResourceLocation getTextureLocation(ShellProjectile e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(ShellProjectile e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { return true; }

    @Override
    public void render(ShellProjectile e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        ps.pushPose();
        float yRot = e.yRotO + (e.getYRot() - e.yRotO) * pt, xRot = e.xRotO + (e.getXRot() - e.xRotO) * pt;
        ps.mulPose(Axis.YP.rotationDegrees(-yRot));
        ps.mulPose(Axis.XP.rotationDegrees(xRot));
        RenderCtx r = new RenderCtx(ps, buf, light);
        if (e.kind() == ShellProjectile.ROCKET) {
            r.sprite("paint_white").noTint().box(-1.6f, -1.6f, -8, 1.6f, 1.6f, 6);
            r.sprite("paint_red").box(-1.2f, -1.2f, 6, 1.2f, 1.2f, 10);
            r.sprite("paint_dark").box(-2.4f, -0.4f, -8, 2.4f, 0.4f, -4).box(-0.4f, -2.4f, -8, 0.4f, 2.4f, -4);
            r.sprite("flame").glow(true).box(-1.2f, -1.2f, -14, 1.2f, 1.2f, -8).glow(false);
        } else {
            r.sprite("carbon").noTint().box(-2f, -2f, -7, 2f, 2f, 5);
            r.sprite("steel_bare").box(-1.4f, -1.4f, 5, 1.4f, 1.4f, 8);
            r.sprite("paint_yellow").box(-2.15f, -2.15f, -3.5f, 2.15f, 2.15f, -1.5f);
            r.sprite("flame").glow(true).box(-1f, -1f, -9, 1f, 1f, -7).glow(false);
        }
        ps.popPose();
    }
}
