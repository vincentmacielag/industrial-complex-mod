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
import net.indcomplex.rides.CoasterLoopBlock;
import net.indcomplex.rides.CoasterLoopBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The ring of a loop: two red rails and ties along the car's path, and two legs holding the top. */
public class CoasterLoopRenderer implements BlockEntityRenderer<CoasterLoopBlockEntity> {
    private static final int SEGMENTS = 48;

    @Override public void render(CoasterLoopBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        if (!(be.getBlockState().getBlock() instanceof CoasterLoopBlock)) return;
        ring(be.getBlockState().getValue(CoasterLoopBlock.FACING), new RenderCtx(ps, buf, light), ps);
    }

    static void ring(Direction d, RenderCtx r, PoseStack ps) {
        for (int i = 0; i < SEGMENTS; i++) {
            Vec3 a = CoasterLoopBlock.point(d, i / (double) SEGMENTS), b = CoasterLoopBlock.point(d, (i + 1) / (double) SEGMENTS);
            Vec3 v = b.subtract(a);
            double along = v.x * d.getStepX() + v.z * d.getStepZ(), side = v.x * d.getClockWise().getStepX() + v.z * d.getClockWise().getStepZ();
            float len = (float) v.length() * 16 + 0.6f;
            ps.pushPose();
            ps.translate((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2);
            ps.mulPose(Axis.YP.rotationDegrees(-d.toYRot()));
            // the car's right is model -x
            ps.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(-side, Math.max(0.05, Math.abs(along)))) * (along < 0 ? -1 : 1)));
            ps.mulPose(Axis.XP.rotationDegrees((float) -Math.toDegrees(Math.atan2(v.y, along))));
            r.sprite("paint_white").tint(0xFFC43424);
            r.box(-5f, -1f, -len / 2, -3f, 1f, len / 2);
            r.box(3f, -1f, -len / 2, 5f, 1f, len / 2);
            r.sprite("steel_bare").tint(0xFF464C56).box(-1f, -2f, -len / 2, 1f, -1f, len / 2);
            if (i % 2 == 0) r.box(-7f, -1.8f, -1f, 7f, -0.8f, 1f);
            r.noTint();
            ps.popPose();
        }
        // a post under the front and the back of the ring, where the rails stand upright
        for (double t : new double[]{0.25, 0.75}) {
            Vec3 p = CoasterLoopBlock.point(d, t);
            ps.pushPose();
            ps.translate(p.x, 0, p.z);
            ps.mulPose(Axis.YP.rotationDegrees(-d.toYRot()));
            float out = t < 0.5 ? 5f : -5f, top = (float) p.y * 16;
            r.sprite("steel_bare").tint(0xFF8A929C);
            r.box(-2f, 0f, out - 2f, 2f, top, out + 2f);
            r.box(-4f, 0f, out - 4f, 4f, 1.5f, out + 4f);
            r.box(-6f, top - 2f, out - 2f, 6f, top, out + 2f);
            r.noTint();
            ps.popPose();
        }
    }

    @Override public AABB getRenderBoundingBox(CoasterLoopBlockEntity be) { return new AABB(be.getBlockPos()).inflate(3.5, 0, 3.5).expandTowards(0, 5, 0); }
    @Override public boolean shouldRenderOffScreen(CoasterLoopBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 128; }
}
