/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.factions;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.IndComplex;
import net.indcomplex.factions.Soldier;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Humanoid soldier: per-nation uniform skin, rifle pose, helmet/vest/rifle gear layer. */
public class SoldierRenderer extends MobRenderer<Soldier, PlayerModel<Soldier>> {
    public SoldierRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new net.indcomplex.client.arsenal.NpcGunPose.Model<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new GearLayer(this, ctx.getModelSet()));
        addLayer(new net.minecraft.client.renderer.entity.layers.ItemInHandLayer<>(this, ctx.getItemInHandRenderer()));
    }

    @Override public ResourceLocation getTextureLocation(Soldier s) {
        return net.indcomplex.client.people.PeopleClient.tex(s);
    }

    @Override public void render(Soldier s, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        net.indcomplex.client.arsenal.NpcGunPose.set(model, !s.armed() ? net.indcomplex.client.arsenal.NpcGunPose.Pose.NONE : s.isAggressive() ? net.indcomplex.client.arsenal.NpcGunPose.Pose.AIM : net.indcomplex.client.arsenal.NpcGunPose.Pose.CARRY, false);
        super.render(s, yaw, pt, ps, buf, light);
    }

    @Override protected boolean shouldShowName(Soldier s) {
        return (s.role().equals("officer") || s.role().equals("merchant")) && entityRenderDispatcher.distanceToSqr(s) < 16 * 16;
    }
}
