/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.machine;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

/** Draws any multi-block machine using its registered MachineModel. */
public class MultiblockRenderer<T extends MultiblockBlockEntity> implements BlockEntityRenderer<T> {
    public MultiblockRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(T be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        MachineType t = be.machineType();
        MachineModel model = MachineModels.MODELS.get(t);
        if (model == null || be.getLevel() == null) return;
        // brightest light around the machine's top (the controller cell itself can read dark)
        BlockPos top = Multiblock.cell(be.getBlockPos(), be.facing(), 0, t.h, 0);
        int l2 = LevelRenderer.getLightColor(be.getLevel(), top);
        int sky = Math.max(LightTexture.sky(light), LightTexture.sky(l2)), blk = Math.max(LightTexture.block(light), LightTexture.block(l2));
        int lit = LightTexture.pack(blk, sky);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-be.facing().toYRot()));
        pose.translate(-0.5, 0, -0.5);
        pose.translate(0, 0, (16 - 16 * t.d) / 16.0);
        RenderCtx rc = new RenderCtx(pose, buffers, lit);
        net.indcomplex.client.machine.BrandPaint.apply(be, rc, t);
        model.render(be, rc, pt);
        net.indcomplex.client.machine.BrandPaint.plate(be, rc, t);
        pose.popPose();
    }

    @Override public boolean shouldRenderOffScreen(T be) { return false; }
    @Override public int getViewDistance() { return 72; }

    @Override
    public AABB getRenderBoundingBox(T be) {
        MachineType t = be.machineType();
        Direction f = be.facing();
        BlockPos a = be.getBlockPos(), b = Multiblock.cell(a, f, t.w - 1, t.h - 1, t.d - 1);
        return new AABB(a.getCenter(), b.getCenter()).inflate(1.5, 1.5, 1.5);
    }
}
