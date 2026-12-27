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
import org.joml.Vector3f;

/** Third person: a player holds a gun like the soldiers do (see {@link NpcGunPose}): stock at the shoulder, second hand under the barrel. */
public final class PlayerGunPose {
    private PlayerGunPose() {}
    public static final EnumProxy<HumanoidModel.ArmPose> LONG = new EnumProxy<>(HumanoidModel.ArmPose.class, true, (IArmPoseTransformer) (m, e, arm) -> { if (GunSize.low(e.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND))) low(m, arm); else pose(m, arm, false); });
    public static final EnumProxy<HumanoidModel.ArmPose> PISTOL = new EnumProxy<>(HumanoidModel.ArmPose.class, true, (IArmPoseTransformer) (m, e, arm) -> pose(m, arm, true));

    /** Heavy gun at the hip: grip arm low, body turned so the other hand reaches the side of the gun. Body, shoulders and arms all turn along with the
     *  head (the legs lag behind the look by up to 50 degrees), so the hold stays the same; the legs follow halfway, so the hip does not twist off. */
    private static void low(HumanoidModel<?> m, HumanoidArm arm) {
        boolean right = arm == HumanoidArm.RIGHT; float s = right ? 1 : -1, up = Math.max(-0.6f, Math.min(0.6f, m.head.xRot)), hy = m.head.yRot, b = GunSize.LOW[2] * s + hy;
        ModelPart main = right ? m.rightArm : m.leftArm, other = right ? m.leftArm : m.rightArm;
        m.body.yRot = b;
        if (!m.riding) { m.rightLeg.yRot += b * 0.5f; m.leftLeg.yRot += b * 0.5f; }
        main.x = -(float) Math.cos(b) * 5 * s; main.z = (float) Math.sin(b) * 5 * s; other.x = (float) Math.cos(b) * 5 * s; other.z = -(float) Math.sin(b) * 5 * s;
        float duck = m.crouching ? 0.4f : 0;   // the model tips both arms by this much afterwards when sneaking; the gun has to stay on the target
        // looking up or down swings the gun around the grip shoulder: the other hand goes to the same spot on the gun again
        Vector3f grip = new Vector3f(-(float) Math.cos(GunSize.LOW[2]) * 5, 0, (float) Math.sin(GunSize.LOW[2]) * 5), hand = new Vector3f(0, 10, 0).rotateX(GunSize.LOW[3]).rotateY(GunSize.LOW[4]);
        hand.sub(grip).sub(grip).rotateY(-GunSize.LOW[1]).rotateX(up).rotateY(GunSize.LOW[1]).add(grip).add(grip);   // the other shoulder is at -grip
        main.xRot = GunSize.LOW[0] + up - duck; main.yRot = GunSize.LOW[1] * s + hy; main.zRot = 0;
        other.xRot = -(float) Math.acos(hand.y / hand.length()) - duck; other.yRot = (float) Math.atan2(-hand.x, -hand.z) * s + hy; other.zRot = 0;
    }

    private static void pose(HumanoidModel<?> m, HumanoidArm arm, boolean pistol) {
        boolean right = arm == HumanoidArm.RIGHT; float s = right ? 1 : -1, up = Math.max(-0.9f, Math.min(0.9f, m.head.xRot)), hy = m.head.yRot;
        ModelPart main = right ? m.rightArm : m.leftArm, other = right ? m.leftArm : m.rightArm;
        main.xRot = (pistol ? -1.45f : -1.30f) + up; main.yRot = (pistol ? -0.12f : -0.25f) * s + hy; main.zRot = 0;
        other.xRot = (pistol ? -1.35f : -1.45f) + up; other.yRot = (pistol ? 0.38f : 0.62f) * s + hy; other.zRot = 0;
    }
}
