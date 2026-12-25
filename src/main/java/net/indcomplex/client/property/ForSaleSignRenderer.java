/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.property;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.property.ForSaleSignBE;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/** Draws the 4 text lines (lot, tier, size, price) on the white panel of a FOR SALE board. */
public class ForSaleSignRenderer implements BlockEntityRenderer<ForSaleSignBE> {
    private final Font font;
    public ForSaleSignRenderer(BlockEntityRendererProvider.Context ctx) { this.font = ctx.getFont(); }

    @Override
    public void render(ForSaleSignBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        float yaw = be.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot();
        ps.pushPose();
        ps.translate(0.5, 0.0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        // board front face is at z = 10/16 - 0.5 = 0.125 from centre; panel y from 14..30 px, white area below the 6 px banner
        ps.translate(0.0, 1.875 - 0.375 - 0.03, 0.125 + 0.002);
        if (be.getBlockState().getValue(net.indcomplex.property.ForSaleSignBlock.SOLD)) { sold(be, ps, buf, light); ps.popPose(); return; }
        float[] ys = {0.0f, 0.13f, 0.26f, 0.39f};
        for (int i = 0; i < 4; i++) {
            String s = be.lines[i];
            if (s == null || s.isEmpty()) continue;
            ps.pushPose();
            ps.translate(0.0, -ys[i] + 0.0, 0.0);
            float scale = 0.0125f;
            int w = font.width(s);
            float maxW = 1.4f / scale;
            if (w > maxW) scale *= maxW / w;
            ps.scale(scale, -scale, scale);
            int color = i == 3 ? 0xFF1A6B2C : (i == 0 ? 0xFF222222 : 0xFF333A44);
            font.drawInBatch(s, -w / 2.0f, 0, color, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, light);
            ps.popPose();
        }
        ps.popPose();
    }

    /** A SOLD board: the owner's name as large as it fits (1 or 2 lines), kind and region small under it. */
    private void sold(ForSaleSignBE be, PoseStack ps, MultiBufferSource buf, int light) {
        String name = be.lines[1] == null ? "" : be.lines[1], a = name, b = "";
        int best = font.width(name);
        for (int i = name.indexOf(' '); i > 0; i = name.indexOf(' ', i + 1)) {
            int w = Math.max(font.width(name.substring(0, i)), font.width(name.substring(i + 1)));
            if (w < best) { best = w; a = name.substring(0, i); b = name.substring(i + 1); }
        }
        boolean two = !b.isEmpty();
        float big = Math.min(two ? 0.022f : 0.03f, 1.4f / Math.max(1, best));
        line(ps, buf, light, a, two ? 0.02f : -0.03f, big, 0xFF111111);
        if (two) line(ps, buf, light, b, -0.19f, big, 0xFF111111);
        String small = be.lines[2] + (be.lines[3] == null || be.lines[3].isEmpty() ? "" : ", " + be.lines[3]);
        line(ps, buf, light, small, -0.41f, Math.min(0.009f, 1.4f / Math.max(1, font.width(small))), 0xFF333A44);
    }
    private void line(PoseStack ps, MultiBufferSource buf, int light, String s, float y, float scale, int color) {
        ps.pushPose();
        ps.translate(0.0, y, 0.0);
        ps.scale(scale, -scale, scale);
        font.drawInBatch(s, -font.width(s) / 2.0f, 0, color, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, light);
        ps.popPose();
    }

    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(ForSaleSignBE be) { return new net.minecraft.world.phys.AABB(be.getBlockPos()).inflate(1); }
}
