/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.SonobuoyEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Renders the floating ASW Sonobuoy: orange/white cylinder, collar ring, whip antenna, and blinking beacon. */
public final class SonobuoyRenderer extends EntityRenderer<SonobuoyEntity> {
    public SonobuoyRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    @Override public ResourceLocation getTextureLocation(SonobuoyEntity e) { return TextureAtlas.LOCATION_BLOCKS; }

    @Override public void render(SonobuoyEntity e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        ps.pushPose();
        float t = e.tickCount + pt;
        float sway = e.deployed() ? Mth.sin(t * 0.08f + e.getId()) * 5.0f : 0f;
        ps.mulPose(Axis.ZP.rotationDegrees(sway));
        ps.mulPose(Axis.XP.rotationDegrees(sway * 0.6f));

        RenderCtx r = new RenderCtx(ps, buf, light);
        r.sprite("paint_dark").noTint().box(-2.4f, -6.0f, -2.4f, 2.4f, 1.0f, 2.4f);
        // High-visibility international orange flotation body
        r.sprite("paint_white").tint(0xFFFF6818).box(-2.8f, 1.0f, -2.8f, 2.8f, 6.5f, 2.8f);
        // Crisp white stripe band
        r.sprite("paint_white").tint(0xFFF2F6FA).box(-2.9f, 6.5f, -2.9f, 2.9f, 9.5f, 2.9f);
        // Orange top cap
        r.sprite("paint_white").tint(0xFFFF6818).box(-2.4f, 9.5f, -2.4f, 2.4f, 11.2f, 2.4f);
        // Dark antenna base + slender vertical whip antenna
        r.noTint().sprite("paint_dark").box(-1.0f, 11.2f, -1.0f, 1.0f, 13.0f, 1.0f)
                .box(-0.35f, 13.0f, -0.35f, 0.35f, 27.5f, 0.35f);

        // Blinking beacon light on top of antenna (fast red/amber when submarine heard, slow cyan when clear)
        boolean alert = e.contactCount() > 0;
        boolean blink = alert ? ((e.tickCount / 4) % 2 == 0) : ((e.tickCount / 14) % 2 == 0);
        if (blink) {
            r.glow(true).sprite("paint_white").tint(alert ? 0xFFFF3824 : 0xFF38F0C0)
                    .box(-1.1f, 26.8f, -1.1f, 1.1f, 29.0f, 1.1f);
            r.glow(false);
        } else {
            r.sprite("paint_dark").noTint().box(-0.8f, 27.0f, -0.8f, 0.8f, 28.6f, 0.8f);
        }
        ps.popPose();
    }
}
