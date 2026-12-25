/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.automation;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Small shared drawing helpers. Model space = pixels, block corner origin, front = +z. */
final class Gfx {
    private Gfx() {}

    /** Start drawing a block-sized model rotated to face `f`. Caller must pose.popPose() afterwards. */
    static RenderCtx begin(PoseStack pose, MultiBufferSource b, int light, Direction f) {
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-f.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        return new RenderCtx(pose, b, light);
    }

    /** Entity-space start: origin at the entity's feet, rotated to body yaw. Caller pops the pose. */
    static RenderCtx beginEntity(PoseStack pose, MultiBufferSource b, int light, float yaw) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.translate(-0.5, 0, -0.5);
        return new RenderCtx(pose, b, light);
    }

    /** Draw an item with its model centred at (x,y,z) px. flat = lay a 2D item down on its back (like on a belt). */
    static void item(RenderCtx r, ItemStack stack, Level level, float x, float y, float z, float scale, float yRot, boolean flat) {
        if (stack.isEmpty()) return;
        r.push().translate(x, y, z);
        r.pose.mulPose(Axis.YP.rotationDegrees(yRot));
        if (flat && !(stack.getItem() instanceof BlockItem)) r.pose.mulPose(Axis.XP.rotationDegrees(90));
        r.pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, r.light(), OverlayTexture.NO_OVERLAY,
                r.pose, r.buffers(), level, 0);
        r.pop();
    }

    static float smooth(float t, float a, float b) {
        float u = Math.max(0, Math.min(1, (t - a) / (b - a)));
        return u * u * (3 - 2 * u);
    }
}
