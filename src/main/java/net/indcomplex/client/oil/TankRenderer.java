/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.oil;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.oil.StorageTankBlockEntity;
import net.indcomplex.oil.Barrels;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;

/** One-block vertical storage tank: shell, domed roof, kind-coloured band, valve, and a fill gauge on every side. */
public class TankRenderer implements BlockEntityRenderer<StorageTankBlockEntity> {
    public TankRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(StorageTankBlockEntity be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        if (be.getLevel() == null) return;
        int lit = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above());
        RenderCtx r = new RenderCtx(pose, buf, Math.max(light, lit) == 0 ? light : lit);
        float fill = be.kind == null ? 0 : Math.min(1f, be.amount / (float) Barrels.TANK_CAP);
        String band = be.kind == null ? "steel_bare" : be.kind == Barrels.Kind.CRUDE ? "crude_black" : be.kind == Barrels.Kind.FUEL ? "paint_red" : "paint_yellow";
        r.sprite("indcomplex:block/storage_tank_side").cylinder(1, 8, 7.5f, 8, 7.2f, 14, 16);
        r.sprite(band).cylinder(1, 8, 12.5f, 8, 7.3f, 2.2f, 16).cylinder(1, 8, 2.5f, 8, 7.3f, 1.2f, 16);
        r.sprite("indcomplex:block/storage_tank_top").cone(1, 8, 15, 8, 7.2f, 3.4f, 2, 16);
        r.sprite("steel_bare").cylinder(1, 8, 16.2f, 8, 1.4f, 1, 8);
        r.sprite("concrete").box(2, 0, 2, 14, 1, 14, 0b111110);
        // valve and gauge on the front (+z); the gauge shows the fill
        r.sprite("paint_red").cylinder(0, 8, 5, 15.2f, 0.9f, 3, 8).cylinder(2, 8, 5, 14, 0.8f, 2, 8);
        r.sprite("indcomplex:block/gauge_empty").box(11, 4, 14.9f, 13, 12, 15.2f, 8);
        if (fill > 0) r.sprite("indcomplex:block/gauge_full").box(11, 4, 15.2f, 13, 4 + 8 * fill, 15.5f, 8);
    }
    @Override public boolean shouldRenderOffScreen(StorageTankBlockEntity be) { return false; }
}
