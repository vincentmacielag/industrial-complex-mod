/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.cnc.DisplayStandBlock;
import net.indcomplex.cnc.DisplayStandBlockEntity;
import net.indcomplex.cnc.PartData;
import net.indcomplex.gcode.MachineKind;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** Display stand: the piece turns slowly on top, name plate on the front. */
public class StandRenderer implements BlockEntityRenderer<DisplayStandBlockEntity> {
    private final Font font;
    public StandRenderer(BlockEntityRendererProvider.Context ctx) { this.font = ctx.getFont(); }

    @Override
    public void render(DisplayStandBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        PartData pd = be.part();
        if (pd == null || be.getLevel() == null) return;
        float t = be.getLevel().getGameTime() + pt;
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-be.getBlockState().getValue(DisplayStandBlock.FACING).toYRot()));
        ps.translate(-0.5, 0, -0.5);
        ps.pushPose();
        ps.translate(0.5, 5 / 16.0, 0.5);
        boolean mill = pd.machineKind() == MachineKind.MILL;
        PartRender.drawPiece(ps, buf, light, pd.result(), pd.material, mill ? 13 : 11, t * 1.2f, mill ? 38 : 0);
        ps.popPose();
        // name plate
        RenderCtx c = new RenderCtx(ps, buf, light);
        c.sprite("chrome").box(3.5f, 1.0f, 13.2f, 12.5f, 3.6f, 14.4f);
        String name = pd.name;
        float w = Math.max(1, font.width(name));
        float scale = Math.min(0.012f / 16f * 6f, 8.0f / 16f / w);
        scale = Math.min(scale, 0.0075f);
        ps.pushPose();
        ps.translate(8 / 16.0, 2.3 / 16.0, 14.43 / 16.0);
        ps.scale(scale, -scale, scale);
        font.drawInBatch(name, -w / 2f, -3.5f, 0x202428, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, light);
        ps.popPose();
        ps.popPose();
    }

    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(DisplayStandBlockEntity be) {
        return new net.minecraft.world.phys.AABB(be.getBlockPos()).expandTowards(0, 1, 0);
    }
}
