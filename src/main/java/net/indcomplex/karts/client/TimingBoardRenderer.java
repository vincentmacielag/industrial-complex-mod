/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.karts.TimingBoardBlock;
import net.indcomplex.karts.TimingBoardBlockEntity;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** Writes the lap times on the front of the board's panel (2 blocks wide, 1.5 blocks tall). */
public class TimingBoardRenderer implements BlockEntityRenderer<TimingBoardBlockEntity> {
    private final Font font;

    public TimingBoardRenderer(BlockEntityRendererProvider.Context c) { font = c.getFont(); }

    @Override public void render(TimingBoardBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-be.getBlockState().getValue(TimingBoardBlock.FACING).toYRot()));
        ps.translate(0, 30.5 / 16.0, 1.05 / 16.0);       // top of the panel, just in front of it
        List<String> lines = be.lines;
        int widest = 1;
        for (String s : lines) widest = Math.max(widest, font.width(s));
        // fit the panel: 30 by 22 pixels of text area
        float scale = Math.min(30f / 16f / widest, 22f / 16f / (lines.size() * 10f));
        scale = Math.min(scale, 1.0f / 64f);
        ps.scale(scale, -scale, scale);
        float y = 0;
        for (int i = 0; i < lines.size(); i++, y += 10) {
            String s = lines.get(i);
            boolean head = i == 0 || !Character.isDigit(s.charAt(0));
            font.drawInBatch(s, -font.width(s) / 2f, y, head ? 0xFFFFC040 : 0xFFFFFFFF, false, ps.last().pose(), buf,
                    Font.DisplayMode.POLYGON_OFFSET, 0, 0xF000F0);
        }
        ps.popPose();
    }

    @Override public AABB getRenderBoundingBox(TimingBoardBlockEntity be) { return new AABB(be.getBlockPos()).inflate(1, 1.5, 1); }
}
