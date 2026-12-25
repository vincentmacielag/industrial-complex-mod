/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.bigrides.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.bigrides.WreckEntity;
import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.model.RenderCtx;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/** Three wrecks on the sea bed: a small freighter, a trawler and the fuselage of a lost plane. */
public class WreckRenderer extends EntityRenderer<WreckEntity> {
    private static final int RUST = 0xFF7A4A34, HULL = 0xFF39463F, WEED = 0xFF3F6B3A, SKIN = 0xFFAEB8BA;

    public WreckRenderer(EntityRendererProvider.Context c) { super(c); shadowRadius = 0; }

    @Override public ResourceLocation getTextureLocation(WreckEntity e) { return ResourceLocation.withDefaultNamespace("textures/entity/boat/oak.png"); }

    @Override public void render(WreckEntity e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));
        ps.mulPose(Axis.ZP.rotationDegrees(9f));   // it lies listing
        draw(e.kind(), new RenderCtx(ps, buf, light));
        ps.popPose();
    }

    static void draw(int kind, RenderCtx r) {
        Mesh m = MeshDraw.pick("props");
        if (m != null) { MeshDraw.part(r, m, MeshDraw.far(r, 40), "wreck" + (kind == 0 ? 0 : kind == 1 ? 1 : 2)); return; }
        if (kind == 0) freighter(r); else if (kind == 1) trawler(r); else plane(r);
    }

    static void freighter(RenderCtx r) {
        r.sprite("paint_white").tint(HULL); r.box(-26f, 0f, -64f, 26f, 18f, 30f); r.box(-20f, 0f, 30f, 20f, 16f, 52f); r.box(-10f, 2f, 52f, 10f, 15f, 68f);
        r.tint(RUST); r.box(-26.3f, 0f, -64f, 26.3f, 6f, 30f); r.box(-22f, 18f, -60f, 22f, 20f, 26f);
        r.tint(SKIN); r.box(-18f, 20f, -60f, 18f, 40f, -38f);
        r.noTint().sprite("glass"); r.box(-18.3f, 30f, -56f, 18.3f, 36f, -42f);
        r.sprite("paint_white").tint(RUST); r.cylinder(1, 0f, 46f, -50f, 6f, 12f, 10);
        r.noTint().sprite("steel_bare"); r.box(-1.5f, 20f, 6f, 1.5f, 52f, 9f); r.box(-1f, 46f, -12f, 1f, 48f, 30f);
        r.sprite("paint_white").tint(0xFF8A5A2A); r.box(-16f, 20f, -30f, -2f, 30f, -12f); r.tint(0xFF2F5C6E); r.box(2f, 20f, -20f, 17f, 29f, -2f);
        r.tint(WEED); r.box(-27f, 16f, 2f, -25f, 24f, 8f); r.box(14f, 18f, 18f, 18f, 27f, 21f);
    }

    static void trawler(RenderCtx r) {
        r.sprite("paint_white").tint(0xFF6E3A32); r.box(-18f, 0f, -36f, 18f, 14f, 20f); r.box(-12f, 1f, 20f, 12f, 14f, 36f); r.box(-6f, 3f, 36f, 6f, 13f, 44f);
        r.tint(SKIN); r.box(-12f, 14f, 0f, 12f, 30f, 20f); r.tint(HULL); r.box(-13f, 30f, -1f, 13f, 32f, 21f);
        r.noTint().sprite("glass"); r.box(-12.3f, 21f, 4f, 12.3f, 27f, 16f);
        r.sprite("steel_bare"); r.box(-16f, 14f, -30f, -13f, 40f, -27f); r.box(13f, 14f, -30f, 16f, 40f, -27f); r.box(-16f, 40f, -30f, 16f, 43f, -27f);
        r.cylinder(0, 0f, 20f, -20f, 6f, 22f, 10);
        r.sprite("paint_white").tint(WEED); r.box(-10f, 14f, -34f, 8f, 17f, -24f); r.box(-19f, 8f, 4f, -17f, 18f, 12f);
    }

    static void plane(RenderCtx r) {
        r.sprite("paint_white").tint(SKIN); r.cylinder(2, 0f, 14f, 0f, 14f, 80f, 14); r.cylinder(2, 0f, 14f, 46f, 10f, 14f, 14); r.cylinder(2, 0f, 14f, 58f, 5f, 10f, 12);
        r.tint(RUST); r.cylinder(2, 0f, 14f, -42f, 11f, 6f, 14);                           // the torn tail
        r.tint(0xFF2F5C6E); r.cylinder(2, 0f, 14f, 0f, 14.3f, 6f, 14);
        r.tint(SKIN); r.box(12f, 8f, -8f, 62f, 11f, 14f); r.box(-30f, 8f, -8f, -12f, 11f, 14f);   // one whole wing, one broken
        r.tint(RUST); r.box(-50f, 0f, -22f, -34f, 3f, -6f);
        r.noTint().sprite("glass"); for (float z = -24f; z <= 30f; z += 12f) r.box(-14.4f, 17f, z, 14.4f, 21f, z + 5f);
        r.sprite("cast_iron"); r.cylinder(2, 34f, 6f, 4f, 6f, 18f, 10);
        r.sprite("paint_white").tint(WEED); r.box(-4f, 27f, 10f, 3f, 34f, 14f);
    }
}
