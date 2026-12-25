/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.security;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.security.SecurityCameraBlock;
import net.indcomplex.security.SecurityCameraBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;

/** CCTV camera: static plate comes from the block model; arm + sweeping head are drawn here. */
public class CameraRenderer implements BlockEntityRenderer<SecurityCameraBlockEntity> {
    public CameraRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(SecurityCameraBlockEntity be, float pt, PoseStack ps, MultiBufferSource b, int light, int overlay) {
        var st = be.getBlockState();
        Direction f = st.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        boolean ceil = st.getValue(SecurityCameraBlock.CEILING);
        long gt = be.getLevel().getGameTime();
        float sweep = SecurityCameraBlockEntity.sweepAngle(gt, be.getBlockPos());
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-f.toYRot()));
        ps.translate(-0.5, 0, -0.5);
        RenderCtx c = new RenderCtx(ps, b, light);
        boolean alert = be.alertTicks > 0;
        if (!ceil) {
            c.sprite("indcomplex:block/security/cam_dark");
            c.box(7, 7, 2, 9, 9.5f, 5);                       // arm
            c.push().rotate(1, sweep, 8, 0, 5.5f);
            drawHead(c, 6.3f, 5.5f, alert);
            c.pop();
        } else {
            c.sprite("indcomplex:block/security/cam_dark");
            c.box(7, 11, 7, 9, 14, 9);
            c.push().rotate(1, sweep, 8, 0, 8);
            drawHead(c, 8.5f - 1.5f + 0, 3.5f + 0, alert, true);
            c.pop();
        }
        ps.popPose();
    }

    private static void drawHead(RenderCtx c, float y0, float zPivot, boolean alert) { drawHead(c, y0, zPivot, alert, false); }

    private static void drawHead(RenderCtx c, float y0, float zPivot, boolean alert, boolean ceil) {
        float y = ceil ? 7.2f : y0, z0 = ceil ? 3.5f : zPivot - 2f;
        c.sprite("indcomplex:block/security/cam_body");
        c.box(5.6f, y, z0, 10.4f, y + 3.8f, z0 + 9);             // body
        c.sprite("indcomplex:block/security/cam_dark");
        c.box(5.1f, y + 3.8f, z0 + 1.5f, 10.9f, y + 4.4f, z0 + 8.5f);   // sun shield
        c.box(5.9f, y + 0.4f, z0 + 9, 10.1f, y + 3.4f, z0 + 10.2f);      // lens hood
        c.sprite("indcomplex:block/security/cam_lens");
        c.box(6.2f, y + 0.7f, z0 + 10.2f, 9.8f, y + 3.1f, z0 + 10.35f, 8);
        c.sprite(alert ? "indcomplex:block/security/led_red" : "indcomplex:block/security/led_off").glow(alert);
        c.box(9.2f, y + 3.9f, z0 + 7.5f, 10.2f, y + 4.5f, z0 + 8.5f);
        c.glow(false);
    }
    @Override public boolean shouldRenderOffScreen(SecurityCameraBlockEntity be) { return false; }
}
