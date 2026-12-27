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
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.indcomplex.IndComplex;
import net.indcomplex.factions.Soldier;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Helmet (head), plate vest (body), rifle (right arm) in the nation's gear texture (128x64). */
public class GearLayer extends RenderLayer<Soldier, PlayerModel<Soldier>> {
    private final ModelPart helmet, vest, rifle;

    public GearLayer(RenderLayerParent<Soldier, PlayerModel<Soldier>> parent, EntityModelSet set) {
        super(parent);
        ModelPart root = set.bakeLayer(FactionsClient.GEAR);
        helmet = root.getChild("helmet"); vest = root.getChild("vest"); rifle = root.getChild("rifle");
    }

    public static LayerDefinition definition() {
        MeshDefinition m = new MeshDefinition();
        PartDefinition r = m.getRoot();
        r.addOrReplaceChild("helmet", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4.5f, -8.75f, -4.5f, 9, 5, 9)
                .texOffs(0, 14).addBox(-5.5f, -4.0f, -5.5f, 11, 1, 11)
                .texOffs(0, 26).addBox(-4.5f, -4.0f, -5.5f, 9, 1, 3), PartPose.ZERO);
        r.addOrReplaceChild("vest", CubeListBuilder.create()
                .texOffs(0, 30).addBox(-4.5f, 0f, -2.5f, 9, 8, 5)
                .texOffs(30, 30).addBox(-3.5f, 5f, -3.5f, 2, 2, 1)
                .texOffs(30, 30).addBox(1.5f, 5f, -3.5f, 2, 2, 1), PartPose.ZERO);
        // arm-local: arm raised forward -> +y points ahead, -z is up
        r.addOrReplaceChild("rifle", CubeListBuilder.create()
                .texOffs(96, 32).addBox(-2.5f, -3f, -5f, 2, 6, 3)      // wooden stock
                .texOffs(64, 32).addBox(-2.5f, 3f, -5f, 2, 8, 3)       // receiver
                .texOffs(64, 44).addBox(-2f, 11f, -4.5f, 1, 11, 1)     // barrel
                .texOffs(64, 52).addBox(-2f, 5f, -2f, 1, 4, 2), PartPose.ZERO); // magazine
        return LayerDefinition.create(m, 128, 64);
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buf, int light, Soldier s, float limb, float limbSwing, float pt, float age, float yaw, float pitch) {
        if (s.role().equals("merchant")) return;
        ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, "textures/entity/soldier/" + s.nation() + "_gear.png");
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(tex));
        PlayerModel<Soldier> pm = getParentModel();
        if (!s.role().equals("officer")) { helmet.copyFrom(pm.head); helmet.render(ps, vc, light, OverlayTexture.NO_OVERLAY); }
        if (s.armed()) {
            vest.copyFrom(pm.body); vest.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
            if (s.getMainHandItem().isEmpty()) {
                rifle.copyFrom(pm.rightArm); rifle.render(ps, vc, light, OverlayTexture.NO_OVERLAY);
            }
        }
    }
}
