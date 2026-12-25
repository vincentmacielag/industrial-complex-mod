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
import net.indcomplex.automation.PartBinBE;
import net.indcomplex.automation.PartBinBlock;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;

public class BinRenderer implements BlockEntityRenderer<PartBinBE> {
    public BinRenderer(BlockEntityRendererProvider.Context c) {}
    private static final float[][] SPOTS = {{4, 3}, {8, 4.5f}, {12, 3.5f}, {5.5f, 8}, {10.5f, 8.5f}, {4, 12}, {8.5f, 12}, {12, 11.5f}, {7, 6.5f}};

    @Override
    public void render(PartBinBE be, float pt, PoseStack pose, MultiBufferSource bufs, int light, int overlay) {
        RenderCtx r = Gfx.begin(pose, bufs, light, be.getBlockState().getValue(PartBinBlock.FACING));
        if (!RobotMeshes.bin(r)) {
        // pallet base
        r.sprite("paint_dark").box(1, 0, 1, 15, 1.6f, 15);
        r.sprite("cast_iron").box(1, 0, 1, 4, 2, 4).box(12, 0, 1, 15, 2, 4).box(1, 0, 12, 4, 2, 15).box(12, 0, 12, 15, 2, 15);
        // tub
        r.sprite("paint_blue");
        r.box(0.5f, 2, 0.5f, 15.5f, 12.5f, 1.6f);            // back
        r.box(0.5f, 2, 1.6f, 1.6f, 12.5f, 14.4f);            // left
        r.box(14.4f, 2, 1.6f, 15.5f, 12.5f, 14.4f);          // right
        r.box(0.5f, 2, 14.4f, 15.5f, 8, 15.5f);              // low front wall (scoop opening)
        r.sprite("steel_bare").box(1.6f, 2, 1.6f, 14.4f, 3, 14.4f);
        // reinforcing ribs on the outside
        r.sprite("paint_dark").box(0.3f, 4, 5, 0.5f, 5.2f, 11).box(15.5f, 4, 5, 15.7f, 5.2f, 11)
                .box(0.3f, 9, 5, 0.5f, 10.2f, 11).box(15.5f, 9, 5, 15.7f, 10.2f, 11);
        // rim
        r.sprite("paint_yellow").box(0, 12.5f, 0, 16, 13.2f, 1.3f).box(0, 12.5f, 1.3f, 1.3f, 13.2f, 14.7f).box(14.7f, 12.5f, 1.3f, 16, 13.2f, 14.7f);
        r.sprite("warning_stripes").box(0.4f, 8, 15.5f, 15.6f, 9, 15.7f, 8);
        // handles
        r.sprite("chrome").box(-0.4f, 8, 6, 0.5f, 9.2f, 10).box(15.5f, 8, 6, 16.4f, 9.2f, 10);
        }
        // contents
        float fill = be.fill;
        if (fill > 0.01f) {
            float top = 3 + fill * 8.2f;
            r.sprite("cast_iron").box(1.6f, 3, 1.6f, 14.4f, top, 14.4f, 0b100010 | 2);
            ItemStack d = be.display;
            int n = 2 + (int) (fill * 7);
            for (int i = 0; i < Math.min(n, SPOTS.length); i++)
                Gfx.item(r, d, be.getLevel(), SPOTS[i][0] + 0.5f, top + 1.6f, SPOTS[i][1] + 2, 0.55f, i * 47f, true);
        }
        // front label
        if (net.indcomplex.client.mesh.MeshDraw.pick("robots") == null)
        r.sprite("paint_white").box(3.5f, 3.4f, 15.5f, 12.5f, 7.6f, 16.1f);
        if (net.indcomplex.client.mesh.MeshDraw.pick("robots") == null)
        r.sprite("paint_dark").box(3.2f, 3.2f, 15.45f, 12.8f, 3.6f, 16.05f).box(3.2f, 7.4f, 15.45f, 12.8f, 7.8f, 16.05f);
        if (!be.display.isEmpty()) Gfx.item(r, be.display, be.getLevel(), 8, 5.5f, 16.35f, 0.42f, 180, false);
        // fill gauge LEDs
        for (int i = 0; i < 4; i++) {
            boolean on = be.fill > (i + 0.5f) / 4.5f;
            r.sprite("paint_green").tint(on ? (i == 3 ? 0xFFFF5533 : 0xFF55FF66) : 0xFF1C2A1C).glow(on).box(13.2f + 0, 3.6f + i * 1.0f, 15.7f, 15.2f, 4.3f + i * 1.0f, 15.9f);
        }
        r.noTint().glow(false);
        pose.popPose();
    }
}
