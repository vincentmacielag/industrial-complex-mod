/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.indcomplex.client.space.SceneLayers;
import net.indcomplex.core.Reg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Shared drawing rules: far objects, light, soft puffs and flame quads. */
final class Draw {
    private Draw() {}
    private static final ResourceLocation PUFF = Reg.id("textures/effect/space_puff.png");
    static final double GIVE_UP = 8000;

    /** The space features can be switched off on a server; then only the plain blocks show. */
    static boolean on() {
        return net.indcomplex.space.Space.enabled() && (net.indcomplex.core.Lanes.on("space") || net.indcomplex.core.Lanes.on("big"));
    }

    /**
     * Beyond about twice the view distance the object is pulled towards the camera and shrunk to the same angle,
     * so it is never cut off by the far plane. Returns the factor for a point (1 = draw where it is).
     */
    static double pull(SceneLayers.View v, Vec3 world) {
        if (v.feed()) return 1;
        double limit = (net.indcomplex.client.graphics.Packs.active() ? 0.75 : 2) * viewBlocks(),   // a shader pack hides everything beyond the view distance in haze
                 d = world.distanceTo(v.camera());
        return d > limit ? limit / d : 1;
    }

    static double viewBlocks() { return Math.max(64, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16); }

    /** True when the normal block renderer draws the piece at this spot; the level pass then leaves it alone. */
    static boolean blockDraws(BlockPos p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) return false;
        int view = mc.options.getEffectiveRenderDistance();
        var at = mc.gameRenderer.getMainCamera().getBlockPosition();
        return Math.abs((p.getX() >> 4) - (at.getX() >> 4)) <= view && Math.abs((p.getZ() >> 4) - (at.getZ() >> 4)) <= view;
    }

    /** Light at a spot; unloaded places get plain sky light. lit = at least this much lamp light. */
    static int light(Vec3 at, int lamps) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos p = BlockPos.containing(at);
        // open sky above the build height and over columns the client does not have (ClientLevel.hasChunk says yes to all)
        boolean known = mc.level != null && p.getY() < mc.level.getMaxBuildHeight() && mc.level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null;
        int l = known ? LevelRenderer.getLightColor(mc.level, p) : LightTexture.pack(0, 15);
        return LightTexture.pack(Math.max(LightTexture.block(l), lamps), LightTexture.sky(l));
    }

    /** 0.25 at night to 1 at noon. */
    static float daylight(float partial) {
        var lv = Minecraft.getInstance().level;
        return lv == null ? 1 : Math.max(0.25f, Math.min(1, lv.getSkyDarken(partial)));
    }

    /** A soft round billboard of radius size (blocks) at a world position. */
    static void puff(SceneLayers.View v, Vec3 world, double size, int argb) {
        if ((argb >>> 24) < 3 || size <= 0) return;
        double s = pull(v, world);
        Vec3 rel = world.subtract(v.camera()).scale(s);
        if (rel.lengthSqr() < 0.04) return;
        Vec3 dir = rel.normalize();
        Vec3 right = new Vec3(-dir.z, 0, dir.x);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(dir).normalize();
        double h = size * s;
        right = right.scale(h); up = up.scale(h);
        VertexConsumer vc = v.buffers().getBuffer(RenderType.entityTranslucentEmissive(PUFF));
        PoseStack.Pose e = v.pose().last();
        corner(vc, e, rel.subtract(right).subtract(up), 0, 1, argb);
        corner(vc, e, rel.add(right).subtract(up), 1, 1, argb);
        corner(vc, e, rel.add(right).add(up), 1, 0, argb);
        corner(vc, e, rel.subtract(right).add(up), 0, 0, argb);
    }

    private static void corner(VertexConsumer vc, PoseStack.Pose e, Vec3 p, float u, float w, int argb) {
        vc.addVertex(e, (float) p.x, (float) p.y, (float) p.z).setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24)
                .setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(e, 0, 1, 0);
    }

    /** Flame quads go into the current pose (body frame, blocks). */
    static Plume.Quads flames(SceneLayers.View v) {
        return (xyz, argb, add) -> {
            VertexConsumer vc = v.buffers().getBuffer(add ? RenderType.lightning() : RenderType.debugQuads());
            PoseStack.Pose e = v.pose().last();
            for (int i = 0; i < 4; i++)
                vc.addVertex(e, xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2]).setColor(argb[i] >> 16 & 255, argb[i] >> 8 & 255, argb[i] & 255, argb[i] >>> 24);
        };
    }

    /** Entry heat, in the current pose like flames: a coat that covers (add = false) or added light. Neither writes depth, both show from both sides. */
    static Plume.Quads heat(SceneLayers.View v) {
        return (xyz, argb, add) -> {
            VertexConsumer vc = v.buffers().getBuffer(add ? Heat.LIGHT : Heat.COAT);
            PoseStack.Pose e = v.pose().last();
            for (int i = 0; i < 4; i++)
                vc.addVertex(e, xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2]).setColor(argb[i] >> 16 & 255, argb[i] >> 8 & 255, argb[i] & 255, argb[i] >>> 24);
        };
    }

    /** The two drawing modes of the entry heat. */
    private static final class Heat extends RenderType {
        private Heat() { super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {}); }
        static final RenderType COAT = mode("indcomplex_heat_coat", TRANSLUCENT_TRANSPARENCY), LIGHT = mode("indcomplex_heat_light", LIGHTNING_TRANSPARENCY);
        private static RenderType mode(String name, TransparencyStateShard blend) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 65536, false, false, CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(blend).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).createCompositeState(false));
        }
    }
}
