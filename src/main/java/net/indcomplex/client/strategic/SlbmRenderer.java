/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.strategic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.strategic.MirvEntity;
import net.indcomplex.strategic.SlbmEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * 3D procedural renderers for:
 * - SlbmEntity (Trident II D5LE & RSM-56 Bulava multi-stage submarine ballistic missiles)
 * - MirvEntity (Hypersonic carbon-ablative MIRV reentry cone with blazing plasma sheath)
 */
public final class SlbmRenderer<T extends Entity> extends EntityRenderer<T> {
    private final boolean mirvMode;

    private SlbmRenderer(EntityRendererProvider.Context ctx, boolean mirvMode) {
        super(ctx);
        this.mirvMode = mirvMode;
    }

    public static EntityRenderer<SlbmEntity> slbm(EntityRendererProvider.Context ctx) {
        return new SlbmRenderer<>(ctx, false);
    }

    public static EntityRenderer<MirvEntity> mirv(EntityRendererProvider.Context ctx) {
        return new SlbmRenderer<>(ctx, true);
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(T e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
        ps.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, e.xRotO, e.getXRot())));

        RenderCtx r = new RenderCtx(ps, buf, light);
        if (mirvMode && e instanceof MirvEntity mirv) {
            renderMirv(r, mirv, pt);
        } else if (e instanceof SlbmEntity slbm) {
            renderSlbm(r, slbm, pt);
        }

        ps.popPose();
    }

    /** Multi-stage SLBM along +Z (tail at negative Z, nose cone at positive Z). */
    private static void renderSlbm(RenderCtx r, SlbmEntity slbm, float pt) {
        boolean trident = slbm.variant() == SlbmEntity.VARIANT_TRIDENT;
        r.scale(1.65f);

        // First-stage booster hull
        r.sprite("paint_white")
                .tint(trident ? 0xFFE6ECF2 : 0xFF8C948A)
                .cylinder(2, 0, 0, -14, 4.6f, 28, 12);

        // Interstage ring & national tactical band
        r.sprite("paint_dark")
                .tint(trident ? 0xFF1A2A42 : 0xFF2A2E2A)
                .cylinder(2, 0, 0, 1, 4.75f, 4, 12);
        r.sprite("paint_white")
                .tint(trident ? 0xFFF2C14E : 0xFFC9302C)
                .cylinder(2, 0, 0, 5, 4.7f, 4, 12);

        // Second-stage & MIRV payload bus housing
        r.sprite("paint_white")
                .tint(trident ? 0xFFCFD9E3 : 0xFFB8C0B6)
                .cylinder(2, 0, 0, 15, 4.3f, 16, 12);

        // Tapered aerodynamic nose fairing & aerospike tip
        r.sprite("paint_dark")
                .tint(slbm.isNuclear() ? 0xFF282022 : 0xFF2B3540)
                .cone(2, 0, 0, 29, 4.3f, 0.8f, 12, 12);
        r.sprite("paint_white")
                .tint(slbm.isNuclear() ? 0xFFFFD43B : 0xFFE8EDF2)
                .cone(2, 0, 0, 36.5f, 0.8f, 0.1f, 3, 8);

        // Nuclear hazard band on fairing if armed with thermonuclear warheads
        if (slbm.isNuclear()) {
            r.sprite("paint_white").tint(0xFFFFC107).cylinder(2, 0, 0, 23.5f, 4.45f, 1.8f, 12);
        }

        // Rocket nozzle skirt + stabilizer fins
        r.sprite("paint_dark").noTint()
                .cone(2, 0, 0, -30, 5.2f, 3.8f, 5, 10)
                .box(-7.5f, -0.5f, -29, 7.5f, 0.5f, -22)
                .box(-0.5f, -7.5f, -29, 0.5f, 7.5f, -22);

        // Roaring glowing rocket exhaust plume once ignited above waves
        if (slbm.isIgnited()) {
            float flicker = 26f + 9f * Mth.sin((slbm.tickCount + pt) * 2.7f);
            r.glow(true).sprite("flame").tint(0xFFFFCC66)
                    .cone(2, 0, 0, -32 - flicker * 0.5f, 0.6f, 4.4f, flicker, 10);
            r.sprite("flame").tint(0xFFFFFFFF)
                    .cone(2, 0, 0, -32 - flicker * 0.28f, 0.4f, 2.6f, flicker * 0.55f, 8);
            r.glow(false).noTint();
        }
    }

    /** Sleek conical carbon-ablative MIRV reentry vehicle engulfed in hypersonic plasma. */
    private static void renderMirv(RenderCtx r, MirvEntity mirv, float pt) {
        r.scale(1.45f);
        boolean nuke = mirv.isNuclear();

        // Ablative carbon-phenolic reentry cone body
        r.sprite("paint_dark")
                .tint(nuke ? 0xFF221A1A : 0xFF28303A)
                .cone(2, 0, 0, 2, 3.6f, 0.5f, 20, 12);

        // Tactical identification band
        r.sprite("paint_white")
                .tint(nuke ? 0xFFFFB300 : 0xFF38BDF8)
                .cylinder(2, 0, 0, -5, 3.3f, 2.2f, 12);

        // Incandescent white-hot plasma bow shock at the nose tip
        float pulse = 1.0f + 0.16f * Mth.sin((mirv.tickCount + pt) * 3.4f);
        r.glow(true).sprite("flame")
                .tint(nuke ? 0xFFFFF4C2 : 0xFFFFE4A8)
                .cone(2, 0, 0, 11.5f, 2.2f * pulse, 0.2f, 6.0f, 10);

        // Blazing hypersonic plasma tail wake
        float wake = (nuke ? 28f : 22f) + 6f * Mth.sin((mirv.tickCount + pt) * 3.1f);
        r.sprite("flame")
                .tint(nuke ? 0xFFFF7A18 : 0xFFFF9636)
                .cone(2, 0, 0, -8 - wake * 0.5f, 0.5f, 4.2f * pulse, wake, 10);
        r.sprite("flame")
                .tint(0xFFFFFFFF)
                .cone(2, 0, 0, -8 - wake * 0.25f, 0.3f, 2.2f, wake * 0.5f, 8);
        r.glow(false).noTint();
    }
}
