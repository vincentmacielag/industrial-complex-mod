/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.arsenal;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;

/** Third person: a player holds a gun like the soldiers do (see {@link NpcGunPose}): stock at the shoulder, second hand under the barrel. */
public final class PlayerGunPose {
    private PlayerGunPose() {}
    public static final EnumProxy<HumanoidModel.ArmPose> LONG = new EnumProxy<>(HumanoidModel.ArmPose.class, true, (IArmPoseTransformer) (m, e, arm) -> pose(m, arm, false));
    public static final EnumProxy<HumanoidModel.ArmPose> PISTOL = new EnumProxy<>(HumanoidModel.ArmPose.class, true, (IArmPoseTransformer) (m, e, arm) -> pose(m, arm, true));

    private static void pose(HumanoidModel<?> m, HumanoidArm arm, boolean pistol) {
        boolean right = arm == HumanoidArm.RIGHT; float s = right ? 1 : -1, up = Math.max(-0.9f, Math.min(0.9f, m.head.xRot)), hy = m.head.yRot;
        ModelPart main = right ? m.rightArm : m.leftArm, other = right ? m.leftArm : m.rightArm;
        main.xRot = (pistol ? -1.45f : -1.30f) + up; main.yRot = (pistol ? -0.12f : -0.25f) * s + hy; main.zRot = 0;
        other.xRot = (pistol ? -1.35f : -1.45f) + up; other.yRot = (pistol ? 0.38f : 0.62f) * s + hy; other.zRot = 0;
    }
}
