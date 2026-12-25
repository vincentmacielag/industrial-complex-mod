/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.arsenal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.arsenal.GunRackBlock;
import net.indcomplex.arsenal.GunRackBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Draws the guns lying in the cradles of a gun rack. */
public class GunRackRenderer implements BlockEntityRenderer<GunRackBlockEntity> {
    public GunRackRenderer(BlockEntityRendererProvider.Context c) {}
    static final float[] LEVEL = {3.0f, 10.0f};   // cradle heights in px

    @Override
    public void render(GunRackBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        Direction f = be.getBlockState().getValue(GunRackBlock.FACING);
        float yRot = (f.toYRot() + 180) % 360;
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < 2; i++) {
            ItemStack st = be.items.get(i);
            if (st.isEmpty()) continue;
            ps.pushPose();
            ps.translate(0.5, 0, 0.5);
            ps.mulPose(Axis.YP.rotationDegrees(-yRot));
            ps.translate(0, (LEVEL[i] + 3.6f) / 16f, (11.4f - 8f) / 16f);
            ps.mulPose(Axis.YP.rotationDegrees(180));    // seen from the front the barrel points to the right
            var model = mc.getItemRenderer().getModel(st, be.getLevel(), null, 0);
            mc.getItemRenderer().render(st, ItemDisplayContext.FIXED, false, ps, buf, light, OverlayTexture.NO_OVERLAY, model);
            ps.popPose();
        }
    }
}
