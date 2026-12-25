/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.armor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;

/** Humanoid armor layer whose extra cubes are child parts. Glow parts are drawn a second time fullbright. */
public class ArmorModel extends HumanoidModel<LivingEntity> {
    private final List<ModelPart> solid = new ArrayList<>(), glow = new ArrayList<>(), nvgGlow = new ArrayList<>();
    /** set by the item extension just before render. */
    public boolean nvg, powered = true, minigun, launcher;
    private final List<ModelPart> mgParts = new ArrayList<>(), glParts = new ArrayList<>();

    public ArmorModel(ModelPart root, ArmorModels.Spec spec) {
        super(root);
        solid.addAll(List.of(head, hat, body, rightArm, leftArm, rightLeg, leftLeg));
        for (String[] p : spec.parts()) {
            ModelPart part = root.getChild(p[0]).getChild(p[1]);
            switch (p[2]) {
                case "g" -> glow.add(part);
                case "n" -> nvgGlow.add(part);
                case "mg" -> { mgParts.add(part); solid.add(part); }
                case "gl" -> { glParts.add(part); solid.add(part); }
                default -> solid.add(part);
            }
        }
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer buf, int light, int overlay, int color) {
        for (ModelPart g : glow) g.skipDraw = true;
        for (ModelPart g : nvgGlow) g.skipDraw = true;
        mods();
        super.renderToBuffer(pose, buf, light, overlay, color);
        boolean any = powered && (!glow.isEmpty() || (nvg && !nvgGlow.isEmpty()));
        if (any) {
            for (ModelPart s : solid) s.skipDraw = true;
            for (ModelPart g : glow) g.skipDraw = false;
            for (ModelPart g : nvgGlow) g.skipDraw = !nvg;
            float pulse = 0.82f + 0.18f * (float) Math.sin(System.nanoTime() / 2.5e8);
            int c = 0xFF000000 | ((int) (255 * pulse) << 16) | ((int) (255 * pulse) << 8) | (int) (255 * pulse);
            super.renderToBuffer(pose, buf, LightTexture.FULL_BRIGHT, overlay, c);
            for (ModelPart s : solid) s.skipDraw = false;
            mods();
        }
        for (ModelPart g : glow) g.skipDraw = false;
        for (ModelPart g : nvgGlow) g.skipDraw = false;
    }

    private void mods() { for (ModelPart m : mgParts) m.skipDraw = !minigun; for (ModelPart m : glParts) m.skipDraw = !launcher; }

    private static final java.util.Map<String, ModelPart> SLEEVES = new java.util.HashMap<>();
    private static ModelPart.Cube cube(ArmorModels.M m, float x, float y, float z, float w, float h, float d, float grow) {
        return new ModelPart.Cube((m.ordinal() % 4) * 64, (m.ordinal() / 4) * 64, x, y, z, w, h, d, grow, grow, grow, false, 256f, 256f,
                java.util.EnumSet.allOf(net.minecraft.core.Direction.class));
    }
    private static ModelPart sleeve(net.indcomplex.armor.ArmorTier t, boolean right, boolean glowPass) {
        return SLEEVES.computeIfAbsent(t.id + right + glowPass, k -> {
            float x = right ? -3f : -1f;
            List<ModelPart.Cube> c = new ArrayList<>();
            if (glowPass) {
                if (t == net.indcomplex.armor.ArmorTier.EXO) { float gx = right ? -3.55f : 2.35f; c.add(cube(ArmorModels.M.GLOW_A, gx, 0.5f, -1f, 1.2f, 4.5f, 2f, 0f)); }
            } else {
                boolean cloth = t == net.indcomplex.armor.ArmorTier.BALLISTIC || t == net.indcomplex.armor.ArmorTier.TACTICAL;
                c.add(cube(cloth ? ArmorModels.M.FABRIC : ArmorModels.M.PLATE_DARK, x, -2f, -2f, 4f, 8f, 4f, 0.3f));
                c.add(cube(t == net.indcomplex.armor.ArmorTier.EXO ? ArmorModels.M.METAL : cloth ? ArmorModels.M.WEBBING : ArmorModels.M.PLATE, x, 4.6f, -2f, 4f, 1.4f, 4f, 0.5f));
            }
            return new ModelPart(c, java.util.Map.of());
        });
    }

    /** First-person sleeve: draws a slim sleeve over one arm. */
    public void renderArm(net.indcomplex.armor.ArmorTier t, boolean right, PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, net.minecraft.resources.ResourceLocation tex, int light) {
        ModelPart arm = right ? rightArm : leftArm;
        arm.resetPose();
        arm.xRot = 0;
        ModelPart s = sleeve(t, right, false);
        s.setPos(arm.x, arm.y, arm.z);
        s.render(pose, buffers.getBuffer(net.minecraft.client.renderer.RenderType.armorCutoutNoCull(tex)), light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        if (powered && t == net.indcomplex.armor.ArmorTier.EXO) {
            ModelPart g = sleeve(t, right, true);
            g.setPos(arm.x, arm.y, arm.z);
            g.render(pose, buffers.getBuffer(net.minecraft.client.renderer.RenderType.armorCutoutNoCull(tex)), LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        }
    }
}
