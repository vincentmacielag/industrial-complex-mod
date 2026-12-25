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
import net.indcomplex.cnc.Cnc;
import net.indcomplex.cnc.PartData;
import net.indcomplex.gcode.MachineKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** machined_part in the inventory, hand and on the ground, drawn in 3D from its stored result. */
public class PartItemRenderer extends BlockEntityWithoutLevelRenderer {
    public PartItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        PartData pd = stack.get(Cnc.PART.get());
        if (pd == null) return;
        boolean gui = ctx == ItemDisplayContext.GUI;
        float spin = gui ? 25f : (Minecraft.getInstance().level != null ? (Minecraft.getInstance().level.getGameTime() % 360) * 2.0f : 0);
        boolean mill = pd.machineKind() == MachineKind.MILL;
        ps.pushPose();
        ps.translate(0.5, mill ? 0.28 : 0.1, 0.5);
        PartRender.drawPiece(ps, buf, light, pd.result(), pd.material, mill ? 13.5f : 13f, spin, mill ? 38 : 0);
        ps.popPose();
    }
}
