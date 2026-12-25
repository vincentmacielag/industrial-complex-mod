/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.arsenal;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** ONE place that poses both arms of every armed character (guard, soldier, police, bandit, insurgent). Renderers use {@link Model}
 *  instead of PlayerModel and call {@link #set} once per render. Client only. */
public final class NpcGunPose {
    private NpcGunPose() {}

    public enum Pose { NONE, CARRY, AIM }

    /** Kind of grip, from the item in the hand (by item path); anything unknown counts as a two-handed long gun. */
    public static boolean oneHanded(ItemStack s) {
        String p = s.isEmpty() ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        return p.contains("pistol") || p.contains("revolver");
    }

    /** Set before super.render: pose for this frame. */
    /** Test switch (autotest "aimforce"): every armed character aims. */
    public static boolean forceAim;
    public static void set(PlayerModel<?> m, Pose pose, boolean pistol) {
        if (forceAim && pose == Pose.CARRY) pose = Pose.AIM;
        if (m instanceof Model<?> g) { g.pose = pose; g.pistol = pistol; }
    }

    public static class Model<T extends LivingEntity> extends PlayerModel<T> {
        public Pose pose = Pose.NONE; public boolean pistol;
        public Model(ModelPart root, boolean slim) { super(root, slim); }

        @Override public void setupAnim(T e, float limb, float limbSwing, float age, float yaw, float pitch) {
            super.setupAnim(e, limb, limbSwing, age, yaw, pitch);
            if (pose == Pose.NONE) return;
            float hx = head.xRot, hy = head.yRot;
            if (pose == Pose.AIM) {
                // stock at the shoulder, right hand on the grip, left hand under the fore-end; muzzle follows where the head looks
                float up = Math.max(-0.5f, Math.min(0.5f, hx));
                if (pistol) {
                    rightArm.xRot = -1.45f + up; rightArm.yRot = -0.12f + hy; rightArm.zRot = 0;
                    leftArm.xRot = -1.35f + up;  leftArm.yRot = 0.38f + hy;  leftArm.zRot = 0;
                } else {
                    rightArm.xRot = -1.30f + up; rightArm.yRot = -0.25f + hy; rightArm.zRot = 0;
                    leftArm.xRot = -1.45f + up;  leftArm.yRot = 0.62f + hy;  leftArm.zRot = 0;
                }
            } else { // CARRY
                if (pistol) {
                    rightArm.xRot = -0.35f; rightArm.yRot = -0.1f; rightArm.zRot = 0.0f;
                } else {
                    // long gun across the chest, muzzle down: both forearms lifted, left hand crosses to the fore-end
                    rightArm.xRot = -0.95f; rightArm.yRot = -0.45f; rightArm.zRot = 0;
                    leftArm.xRot = -1.05f;  leftArm.yRot = 0.75f;  leftArm.zRot = 0;
                }
            }
            leftSleeve.copyFrom(leftArm); rightSleeve.copyFrom(rightArm);
        }
    }

    /** Hand layer that shows a real carbine model instead of the tiny simple guard_rifle item (same item, only drawn differently). */
    public static class HandLayer<T extends LivingEntity, M extends net.minecraft.client.model.EntityModel<T> & net.minecraft.client.model.ArmedModel>
            extends net.minecraft.client.renderer.entity.layers.ItemInHandLayer<T, M> {
        private static ItemStack stand;
        public HandLayer(net.minecraft.client.renderer.entity.RenderLayerParent<T, M> p, net.minecraft.client.renderer.ItemInHandRenderer r) { super(p, r); }
        @Override protected void renderArmWithItem(LivingEntity e, ItemStack st, net.minecraft.world.item.ItemDisplayContext ctx, net.minecraft.world.entity.HumanoidArm arm,
                                                   com.mojang.blaze3d.vertex.PoseStack ps, net.minecraft.client.renderer.MultiBufferSource b, int light) {
            if (!st.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath().equals("guard_rifle")) {
                if (stand == null) stand = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("indcomplex:carbine")));
                st = stand;
            }
            super.renderArmWithItem(e, st, ctx, arm, ps, b, light);
        }
    }
}
