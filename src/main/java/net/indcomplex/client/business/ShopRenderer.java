/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.business;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.business.ShopCounterBE;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/** Draws the business name and OPEN / CLOSED on the dark board at the back of the counter. Always full bright (a lit sign). */
public class ShopRenderer implements BlockEntityRenderer<ShopCounterBE> {
    private final Font font;
    public ShopRenderer(BlockEntityRendererProvider.Context ctx) { this.font = ctx.getFont(); }

    @Override
    public void render(ShopCounterBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        float yaw = be.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot();
        String name = be.signName.isEmpty() ? "SHOP" : be.signName;
        ps.pushPose();
        ps.translate(0.5, 0.0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        ps.translate(0.0, 0.0, -0.3125 + 0.004);          // front face of the board (model faces +z)
        // name
        line(ps, buf, name, 1.50f, 0.7f, tint(be.signColor), 0.012f);
        line(ps, buf, be.open ? "OPEN" : "CLOSED", 1.22f, 0.7f, be.open ? 0xFF4ADE80 : 0xFFF87171, 0.02f);
        ps.popPose();
        // goods on the counter top: the stocked items lie in a row
        int shown = 0;
        for (var l : be.listings) if (l.stock > 0) shown++;
        if (shown > 0) {
            int k = 0;
            for (var l : be.listings) {
                if (l.stock <= 0 || k >= 6) continue;
                ps.pushPose();
                ps.translate(0.5, 0.95, 0.5);
                ps.mulPose(Axis.YP.rotationDegrees(-yaw));
                ps.translate(-0.375 + 0.15 * k, 0.04, 0.12);
                ps.mulPose(Axis.XP.rotationDegrees(90));
                ps.scale(0.26f, 0.26f, 0.26f);
                net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(l.sample, net.minecraft.world.item.ItemDisplayContext.FIXED, 0xF000F0, overlay, ps, buf, be.getLevel(), 0);
                ps.popPose();
                k++;
            }
        }
    }

    private static int tint(int rgb) {
        int r = ((rgb >> 16) & 255), g = ((rgb >> 8) & 255), b = rgb & 255;
        r = (r + 255 * 2) / 3; g = (g + 255 * 2) / 3; b = (b + 255 * 2) / 3;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void line(PoseStack ps, MultiBufferSource buf, String s, float y, float maxW, int color, float scale) {
        ps.pushPose();
        ps.translate(0.0, y, 0.0);
        int w = font.width(s);
        if (w * scale > maxW) scale = maxW / w;
        ps.scale(scale, -scale, scale);
        font.drawInBatch(s, -w / 2.0f, -4, color, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, 0xF000F0);
        ps.popPose();
    }

    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(ShopCounterBE be) { return new net.minecraft.world.phys.AABB(be.getBlockPos()).inflate(1).expandTowards(0, 1, 0); }
}
