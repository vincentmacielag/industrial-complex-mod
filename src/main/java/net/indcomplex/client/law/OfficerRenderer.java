/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.law;

import net.indcomplex.core.Reg;
import net.indcomplex.law.PoliceOfficer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

public class OfficerRenderer extends MobRenderer<PoliceOfficer, PlayerModel<PoliceOfficer>> {
    private static final ResourceLocation OFFICER = Reg.id("textures/entity/law/officer.png"), SWAT = Reg.id("textures/entity/law/swat.png");
    public OfficerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new net.indcomplex.client.arsenal.NpcGunPose.Model<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new ItemInHandLayer<>(this, ctx.getItemInHandRenderer()));
    }
    @Override public ResourceLocation getTextureLocation(PoliceOfficer o) { return net.indcomplex.client.people.PeopleClient.tex(o); }
    @Override public void render(PoliceOfficer o, float yaw, float pt, com.mojang.blaze3d.vertex.PoseStack ps, net.minecraft.client.renderer.MultiBufferSource b, int light) {
        PlayerModel<PoliceOfficer> m = getModel();
        boolean aim = o.isAiming();
        net.indcomplex.client.arsenal.NpcGunPose.set(m, o.getMainHandItem().isEmpty() ? net.indcomplex.client.arsenal.NpcGunPose.Pose.NONE : aim ? net.indcomplex.client.arsenal.NpcGunPose.Pose.AIM : net.indcomplex.client.arsenal.NpcGunPose.Pose.CARRY, net.indcomplex.client.arsenal.NpcGunPose.oneHanded(o.getMainHandItem()));
        super.render(o, yaw, pt, ps, b, light);
    }
}
