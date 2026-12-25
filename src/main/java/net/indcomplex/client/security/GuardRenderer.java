/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.security;

import net.indcomplex.core.Reg;
import net.indcomplex.security.SecurityGuard;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

public class GuardRenderer extends MobRenderer<SecurityGuard, PlayerModel<SecurityGuard>> {
    private static final ResourceLocation SKIN = Reg.id("textures/entity/security_guard.png");

    public GuardRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new net.indcomplex.client.arsenal.NpcGunPose.Model<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new net.indcomplex.client.arsenal.NpcGunPose.HandLayer<>(this, ctx.getItemInHandRenderer()));
    }

    @Override public ResourceLocation getTextureLocation(SecurityGuard g) { return net.indcomplex.client.people.PeopleClient.tex(g); }

    @Override
    public void render(SecurityGuard g, float yaw, float pt, com.mojang.blaze3d.vertex.PoseStack ps, net.minecraft.client.renderer.MultiBufferSource b, int light) {
        PlayerModel<SecurityGuard> m = getModel();
        net.indcomplex.client.arsenal.NpcGunPose.set(m, g.isAiming() ? net.indcomplex.client.arsenal.NpcGunPose.Pose.AIM : net.indcomplex.client.arsenal.NpcGunPose.Pose.CARRY, net.indcomplex.client.arsenal.NpcGunPose.oneHanded(g.getMainHandItem()));
        super.render(g, yaw, pt, ps, b, light);
    }
}
