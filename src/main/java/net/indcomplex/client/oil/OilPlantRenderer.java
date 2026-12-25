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
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.oil.site.OilPlantBlocks;
import net.indcomplex.oil.site.OilStaff;
import net.indcomplex.oil.site.Product;
import net.indcomplex.oil.site.UnitKind;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

public final class OilPlantRenderer implements BlockEntityRenderer<OilPlantBlocks.CoreBE> {
    private final Font font;

    public OilPlantRenderer(BlockEntityRendererProvider.Context c) { font = c.getFont(); }

    /** no word from the site for this long (the site has stopped): the unit stands and its lamps are dark */
    private static final int STALE = 800;

    @Override
    public void render(OilPlantBlocks.CoreBE be, float pt, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        if (be.getLevel() == null || be.spot.isEmpty()) return;
        long now = be.getLevel().getGameTime();
        boolean live = now - be.seen < STALE;
        int state = live ? be.state : 0;
        int lamp = live && be.kind != UnitKind.TANK ? net.indcomplex.oil.site.OilUnits.State.of(state).lamp() : 0;
        // light from above the unit: the anchor itself sits under it
        BlockPos top = be.getBlockPos().above(be.h + 1);
        int l2 = LevelRenderer.getLightColor(be.getLevel(), top);
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), LightTexture.block(l2)), Math.max(LightTexture.sky(light), LightTexture.sky(l2)));
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-90 * be.rot));
        pose.translate(-0.5, 0, -0.5);
        pose.translate(0, 0, 1 - be.d);
        RenderCtx r = new RenderCtx(pose, buf, lit);
        float t = lamp == 1 ? now % 72000 + pt : 0;
        switch (be.kind) {
            case CRUDE_UNIT -> OilUnitModels.crude(r, t, lamp);
            case CRACKER -> OilUnitModels.gasoline(r, t, lamp);
            case HYDRO -> OilUnitModels.diesel(r, t, lamp);
            case JET_UNIT -> OilUnitModels.jet(r, t, lamp);
            case FILLER -> OilUnitModels.filler(r, t, lamp);
            case TANK -> {
                be.shown = be.shown < 0 ? be.level : be.shown + (be.level - be.shown) * 0.05f;
                OilUnitModels.tank(r, be.shown, be.product, be.look);
            }
        }
        if (be.kind == UnitKind.TANK && be.product >= 0) {
            String name = OilStaff.name(Product.values()[be.product % Product.values().length]).toUpperCase(java.util.Locale.ROOT);
            words(pose, buf, name, 120, 135, 226 + 2.8f, 1.0f, 0xFFFFFFFF, 56);
            words(pose, buf, Math.round(be.level * 100) + "% full", 120, 125, 226 + 2.8f, 0.8f, 0xFFD0E8FF, 56);
        }
        pose.popPose();
    }

    /** centred text facing the front, at (x, y, z) model pixels, scale in pixels per font pixel, shrunk to max width */
    private void words(PoseStack pose, MultiBufferSource buf, String s, float x, float y, float z, float scale, int colour, float max) {
        float k = Math.min(scale, max / Math.max(1, font.width(s))) / 16f;
        pose.pushPose();
        pose.translate(x / 16f, y / 16f, z / 16f);
        pose.scale(k, -k, k);
        font.drawInBatch(s, -font.width(s) / 2f, -4, colour, false, pose.last().pose(), buf, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    @Override public boolean shouldRenderOffScreen(OilPlantBlocks.CoreBE be) { return true; }
    @Override public int getViewDistance() { return 160; }

    @Override
    public AABB getRenderBoundingBox(OilPlantBlocks.CoreBE be) {
        int reach = Math.max(be.w, be.d);
        return new AABB(be.getBlockPos()).inflate(reach, 0, reach).expandTowards(0, be.h + 2, 0);
    }
}
