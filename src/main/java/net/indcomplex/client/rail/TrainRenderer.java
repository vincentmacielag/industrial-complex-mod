/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.rail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.rail.TrainEntity;
import net.indcomplex.rail.TrainPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws the whole consist: each car from the interpolated track position, with two bogies pitched/yawed to the rail. */
public class TrainRenderer extends EntityRenderer<TrainEntity> {
    public TrainRenderer(EntityRendererProvider.Context ctx) { super(ctx); this.shadowRadius = 0; }

    @Override public ResourceLocation getTextureLocation(TrainEntity e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }
    @Override public boolean shouldRender(TrainEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) { view = f; return e.track != null; }
    /** what the camera sees: a train is longer than its own box, so render() asks per car */
    private net.minecraft.client.renderer.culling.Frustum view;

    @Override
    public void render(TrainEntity e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        if (e.track == null || e.cars.length == 0) return;
        double s = Mth.lerp(pt, e.csO, e.cs);
        TrainPose.Car[] cars = TrainPose.compute(e.track, s, e.cars);
        double bx = Mth.lerp(pt, e.xo, e.getX()), by = Mth.lerp(pt, e.yo, e.getY()), bz = Mth.lerp(pt, e.zo, e.getZ());
        int flags = e.flags();
        boolean head = (flags & 2) != 0, dead = (flags & 1) != 0;
        boolean night = e.level().getDayTime() % 24000 > 12500 && e.level().getDayTime() % 24000 < 23500;
        float wheelDeg = (float) Math.toDegrees(e.wheel + e.cv * 0.05 * pt / 0.46);
        for (int i = 0; i < cars.length; i++) {
            TrainPose.Car c = cars[i];
            double half = c.len / 2 + 3;
            if (view != null && !view.isVisible(new net.minecraft.world.phys.AABB(c.x - half, c.y - half, c.z - half, c.x + half, c.y + half, c.z + half))) continue;
            ps.pushPose();
            ps.translate(c.x - bx, c.y - by, c.z - bz);
            boolean rev = c.type.equals("LOCOR");
            ps.mulPose(Axis.YP.rotationDegrees((float) -c.yaw + (rev ? 180f : 0f)));
            ps.mulPose(Axis.XP.rotationDegrees((float) (rev ? c.pitch : -c.pitch)));
            int lt = net.minecraft.client.renderer.LevelRenderer.getLightColor(e.level(), net.minecraft.core.BlockPos.containing(c.x, c.y + 2, c.z));
            RenderCtx r = new RenderCtx(ps, buf, lt);
            if ((flags & 16) != 0 && i == (e.getEntityData().get(TrainEntity.DIR) > 0 ? 0 : cars.length - 1) && c.type.startsWith("LOCO"))
            {
                TrainModels.playerLoco(r, e.getEntityData().get(TrainEntity.PAINT), head, wheelDeg, night);
                String title = e.getEntityData().get(TrainEntity.TITLE);
                if (!title.isEmpty()) title(ps, buf, lt, title);
            }
            else TrainModels.draw(c.type, r, e.looted(i), head && !rev ? true : (head && rev), dead, wheelDeg, night);
            ps.popPose();
        }
    }

    /** the name on both sides of the long hood, over the cream band (pixels: x +-20.4, y 46, z -66) */
    private void title(PoseStack ps, MultiBufferSource buf, int light, String title) {
        net.minecraft.client.gui.Font font = getFont();
        for (int side = -1; side <= 1; side += 2) {
            ps.pushPose();
            ps.translate(side * 20.8f / 16f, 45.5f / 16f, -66f / 16f);
            ps.mulPose(Axis.YP.rotationDegrees(side * 90f));
            float k = Math.min(0.03f, 4.5f / Math.max(1, font.width(title)));
            ps.scale(k, -k, k);
            font.drawInBatch(title, -font.width(title) / 2f, -4, 0xFFF4E8C8, false, ps.last().pose(), buf,
                    net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, light);
            ps.popPose();
        }
    }
}
