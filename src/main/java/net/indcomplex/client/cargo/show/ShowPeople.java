/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cargo.show;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import java.util.UUID;

/** Loaders in orange vests and the crates they carry. Drawn only: there is no entity behind them. */
final class ShowPeople {
    private ShowPeople() {}
    private static PlayerModel<LivingEntity> model;

    /** Feet at x/y/z (relative to the pose), walking towards yaw; swing = distance walked. */
    static void person(PoseStack ps, MultiBufferSource buf, int light, double x, double y, double z, float yaw, int who, double swing, boolean moving, boolean carry) {
        if (model == null) model = new PlayerModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        model.young = false;
        float a = moving ? (float) Math.sin(swing * 2.6) * 0.7f : 0;
        model.rightLeg.xRot = a; model.leftLeg.xRot = -a;
        model.rightArm.xRot = carry ? -1.25f : -a * 0.8f; model.leftArm.xRot = carry ? -1.25f : a * 0.8f;
        model.body.xRot = !moving ? 0.35f : 0; model.head.xRot = !moving ? 0.3f : 0;
        model.leftPants.copyFrom(model.leftLeg); model.rightPants.copyFrom(model.rightLeg);
        model.leftSleeve.copyFrom(model.leftArm); model.rightSleeve.copyFrom(model.rightArm);
        model.jacket.copyFrom(model.body); model.hat.copyFrom(model.head);
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(Axis.YP.rotationDegrees(-yaw));
        RenderCtx r = new RenderCtx(ps, buf, light);
        r.sprite("paint_white").tint(0xFFE87722);
        r.box(-4.3f, 12.5f, -2.3f, 4.3f, 21.5f, 2.3f);              // vest
        r.sprite("paint_white").tint(0xFFE8D040);
        r.box(-4.6f, 30, -4.6f, 4.6f, 33, 4.6f);                    // hard hat
        ps.mulPose(Axis.YP.rotationDegrees(180));
        ps.scale(-0.9375f, -0.9375f, 0.9375f);
        ps.translate(0, -1.501f, 0);
        ResourceLocation skin = DefaultPlayerSkin.get(new UUID(who * 7919L, who)).texture();
        model.renderToBuffer(ps, buf.getBuffer(RenderType.entityCutoutNoCull(skin)), light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
        if (carry) {
            double rad = Math.toRadians(yaw);
            crate(ps, buf, light, x - Math.sin(rad) * 0.55, y + 0.85, z + Math.cos(rad) * 0.55, 0.55f);
        }
    }

    static void crate(PoseStack ps, MultiBufferSource buf, int light, double x, double y, double z, float size) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("indcomplex:ship_crate"));
        ps.pushPose();
        ps.translate(x - size / 2, y, z - size / 2);
        ps.scale(size, size, size);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(), ps, buf, light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    /** A small stack waiting by the warehouse. */
    static void stack(PoseStack ps, MultiBufferSource buf, int light, double x, double y, double z) {
        crate(ps, buf, light, x - 0.45, y, z, 0.8f);
        crate(ps, buf, light, x + 0.45, y, z, 0.8f);
        crate(ps, buf, light, x, y + 0.8, z, 0.8f);
    }
}
