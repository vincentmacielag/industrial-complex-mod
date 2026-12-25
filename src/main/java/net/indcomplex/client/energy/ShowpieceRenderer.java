/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.energy;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.energy.parts.PartData;
import net.indcomplex.energy.parts.ShowpieceBE;
import net.indcomplex.energy.parts.ShowpieceBlock;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Draws a placed showpiece (client only). */
public class ShowpieceRenderer implements BlockEntityRenderer<ShowpieceBE> {
    public ShowpieceRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override public void render(ShowpieceBE be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null || !(be.getBlockState().getBlock() instanceof ShowpieceBlock b)) return;
        ShowpieceModels.Model m = ShowpieceModels.MODELS.get(b.display.id());
        if (m == null) return;
        PartData.Display d = b.display;
        int l2 = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above(d.h()));
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), LightTexture.block(l2)), Math.max(LightTexture.sky(light), LightTexture.sky(l2)));
        pose.pushPose();
        if (be.alongZ()) { pose.translate(0, 0, d.w()); pose.mulPose(Axis.YP.rotationDegrees(90)); }
        m.render(new RenderCtx(pose, buffers, lit), be.getLevel().getGameTime() + pt);
        pose.popPose();
    }

    @Override public boolean shouldRenderOffScreen(ShowpieceBE be) { return true; }
    @Override public int getViewDistance() { return 128; }
    @Override public AABB getRenderBoundingBox(ShowpieceBE be) {
        BlockPos p = be.getBlockPos(); int m = Math.max(((ShowpieceBlock) be.getBlockState().getBlock()).display.w(), ((ShowpieceBlock) be.getBlockState().getBlock()).display.d());
        int h = ((ShowpieceBlock) be.getBlockState().getBlock()).display.h();
        return new AABB(p.getX() - 9, p.getY() - 1, p.getZ() - 9, p.getX() + m + 9, p.getY() + h + 9, p.getZ() + m + 9);
    }
}
