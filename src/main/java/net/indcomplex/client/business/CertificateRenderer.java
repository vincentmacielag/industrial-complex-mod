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
import net.indcomplex.business.CertificateBE;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/** Prints the business name on the wall certificate (dark ink on the cream paper). */
public class CertificateRenderer implements BlockEntityRenderer<CertificateBE> {
    private final Font font;
    public CertificateRenderer(BlockEntityRendererProvider.Context ctx) { this.font = ctx.getFont(); }

    @Override
    public void render(CertificateBE be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        float yaw = be.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot();
        ps.pushPose();
        ps.translate(0.5, 0.0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        ps.translate(0.0, 0.0, -0.5 + 0.0625 + 0.004);
        boolean logo = !be.icon.isEmpty();
        line(ps, buf, "CERTIFICATE OF BUSINESS", logo ? 0.81f : 0.78f, 0.74f, 0xFF7A5A1E, 0.006f, light);
        line(ps, buf, be.bizName.isEmpty() ? "-" : be.bizName, logo ? 0.47f : 0.52f, 0.74f, 0xFF1B1812, 0.014f, light);
        line(ps, buf, "signed by all partners", logo ? 0.23f : 0.30f, 0.74f, 0xFF4A4436, 0.006f, light);
        if (logo) {
            line(ps, buf, be.type, 0.35f, 0.74f, 0xFF4A4436, 0.006f, light);
            line(ps, buf, "\u2588\u2588\u2588\u2588", 0.15f, 0.3f, 0xFF000000 | be.color, 0.008f, light);
            line(ps, buf, "\u2588\u2588", 0.15f, 0.12f, 0xFF000000 | be.color2, 0.008f, light);
            ps.pushPose();
            ps.translate(0.0, 0.645, 0.004);
            ps.scale(0.2f, 0.2f, 0.02f);
            net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(
                    new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id(be.icon))),
                    net.minecraft.world.item.ItemDisplayContext.GUI, light, overlay, ps, buf, be.getLevel(), 0);
            ps.popPose();
        }
        ps.popPose();
    }

    private void line(PoseStack ps, MultiBufferSource buf, String s, float y, float maxW, int color, float scale, int light) {
        ps.pushPose();
        ps.translate(0.0, y, 0.0);
        int w = font.width(s);
        if (w * scale > maxW) scale = maxW / w;
        ps.scale(scale, -scale, scale);
        font.drawInBatch(s, -w / 2.0f, -4, color, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, 0, light);
        ps.popPose();
    }
}
