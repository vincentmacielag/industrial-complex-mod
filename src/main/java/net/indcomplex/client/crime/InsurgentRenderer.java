/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.crime;

import net.indcomplex.core.Reg;
import net.indcomplex.crime.Insurgent;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

public class InsurgentRenderer extends MobRenderer<Insurgent, PlayerModel<Insurgent>> {
    private static final ResourceLocation DUST = Reg.id("textures/entity/insurgent_dust.png"), SYN = Reg.id("textures/entity/insurgent_syndicate.png");
    public InsurgentRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new net.indcomplex.client.arsenal.NpcGunPose.Model<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new net.indcomplex.client.arsenal.NpcGunPose.HandLayer<>(this, ctx.getItemInHandRenderer()));
    }
    @Override public ResourceLocation getTextureLocation(Insurgent e) { return net.indcomplex.client.people.PeopleClient.tex(e); }
    @Override public void render(Insurgent e, float yaw, float pt, com.mojang.blaze3d.vertex.PoseStack ps, net.minecraft.client.renderer.MultiBufferSource b, int light) {
        PlayerModel<Insurgent> m = getModel();
        net.indcomplex.client.arsenal.NpcGunPose.set(m, e.isAggressive() ? net.indcomplex.client.arsenal.NpcGunPose.Pose.AIM : net.indcomplex.client.arsenal.NpcGunPose.Pose.CARRY, net.indcomplex.client.arsenal.NpcGunPose.oneHanded(e.getMainHandItem()));
        super.render(e, yaw, pt, ps, b, light);
    }
}
