/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.milbase;

import net.indcomplex.client.people.PeopleClient;
import net.indcomplex.milbase.CrewMember;
import net.indcomplex.people.People;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Control center people: the officer in uniform, the operators in work clothes; seated ones with their hands on the desk. */
public class CrewRenderer extends MobRenderer<CrewMember, PlayerModel<CrewMember>> {
    public CrewRenderer(EntityRendererProvider.Context c) { super(c, new Desk(c.bakeLayer(ModelLayers.PLAYER)), 0.5f); }

    @Override public ResourceLocation getTextureLocation(CrewMember m) {
        String job = switch (m.role()) { case RADAR -> "worker"; case BATTERY -> "trooper"; case OFFICER -> "officer"; case LOADER -> "worker"; };
        String[] k = People.pick(m.getUUID(), "spawn", job);
        return PeopleClient.get(k[0], k[1], k[2]);
    }
    /** The seated pose has the hips a little above a chair's seat. */
    @Override public Vec3 getRenderOffset(CrewMember m, float pt) { return m.sitting() ? new Vec3(0, -0.12, 0) : super.getRenderOffset(m, pt); }

    private static final class Desk extends PlayerModel<CrewMember> {
        Desk(ModelPart root) { super(root, false); }
        @Override public void setupAnim(CrewMember m, float swing, float amount, float age, float yaw, float pitch) {
            riding = m.sitting();
            super.setupAnim(m, swing, amount, age, yaw, pitch);
            if (!m.sitting()) return;
            float type = Mth.sin(age * 0.35f + m.getId()) * 0.05f;
            rightArm.xRot = -1.15f + type; leftArm.xRot = -1.15f - type;
            rightArm.yRot = -0.2f; leftArm.yRot = 0.2f;
            rightArm.zRot = 0; leftArm.zRot = 0;
            rightSleeve.copyFrom(rightArm); leftSleeve.copyFrom(leftArm);
        }
    }
}
