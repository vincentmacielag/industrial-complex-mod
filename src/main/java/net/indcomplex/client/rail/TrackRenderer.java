/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.rail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.rail.RailSide;
import net.indcomplex.rail.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.Map;

/** Draws the rails and sleepers of every line from the synced centre line, so curves and slopes are smooth instead of block-stepped. */
@EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
public final class TrackRenderer {
    private TrackRenderer() {}
    static final double GAUGE = 0.7175, RANGE = 150;
    static TextureAtlasSprite steel, wood;

    @SubscribeEvent
    public static void leave(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) { RailSide.LINES.clear(); RailSide.BUILT.clear(); }

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || RailSide.LINES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;   // the railway is in the overworld only
        if (steel == null) {
            var atlas = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
            steel = atlas.apply(Reg.id("block/machine/steel_bare")); wood = atlas.apply(Reg.id("block/machine/deck_wood"));
        }
        var cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource bs = mc.renderBuffers().bufferSource();
        RenderType rt = RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS);
        VertexConsumer vc = bs.getBuffer(rt);
        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        PoseStack.Pose pose = ps.last();
        boolean any = false;
        for (Map.Entry<Integer, Track> en : RailSide.LINES.entrySet()) {
            Track t = en.getValue();
            int built = RailSide.BUILT.getOrDefault(en.getKey(), 0);
            // nearest sample (coarse scan, then refine)
            int bi = -1; double bd = 1e18;
            for (int i = 0; i < t.n; i += 8) { double dx = t.x[i] - cam.x, dz = t.z[i] - cam.z; double d = dx * dx + dz * dz; if (d < bd) { bd = d; bi = i; } }
            if (bi < 0 || bd > (RANGE + 40) * (RANGE + 40)) continue;
            int i0 = Math.max(0, bi - (int) RANGE - 8), i1 = Math.min(Math.min(t.n - 2, built - 1), bi + (int) RANGE + 8);
            for (int i = i0; i <= i1; i++) {
                double dx0 = t.x[i] - cam.x, dz0 = t.z[i] - cam.z;
                if (dx0 * dx0 + dz0 * dz0 > RANGE * RANGE) continue;
                any = true;
                segment(vc, pose, t, i, mc);
            }
        }
        ps.popPose();
        if (any) bs.endBatch(rt);
    }

    static void segment(VertexConsumer vc, PoseStack.Pose pose, Track t, int i, Minecraft mc) {
        int a = Math.max(0, i - 1), b = Math.min(t.n - 1, i + 2), ia = Math.max(0, i), ib = Math.min(t.n - 1, i + 1);
        // tangent smoothed at both ends of the 1 m piece
        double[] n0 = lateral(t, i), n1 = lateral(t, i + 1);
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(t.x[i], t.y[i] + 0.5, t.z[i]));
        for (int side = -1; side <= 1; side += 2) {
            double o = GAUGE * side;
            double x0 = t.x[i] + n0[0] * o, z0 = t.z[i] + n0[1] * o, x1 = t.x[ib] + n1[0] * o, z1 = t.z[ib] + n1[1] * o;
            // head 0.09 wide x 0.15 tall, foot 0.17 x 0.03
            box(vc, pose, x0, t.y[i], z0, x1, t.y[ib], z1, n0, n1, 0.045, 0.15, 0.0, steel, light, 0.55f);
            box(vc, pose, x0, t.y[i] - 0.12, z0, x1, t.y[ib] - 0.12, z1, n0, n1, 0.085, 0.03, 0.0, steel, light, 0.35f);
            box(vc, pose, x0, t.y[i] - 0.09, z0, x1, t.y[ib] - 0.09, z1, n0, n1, 0.02, 0.07, 0.0, steel, light, 0.4f);
        }
        // two sleepers per metre
        for (int k = 0; k < 2; k++) {
            double f = k * 0.5;
            double cx = t.x[i] + (t.x[ib] - t.x[i]) * f, cy = t.y[i] + (t.y[ib] - t.y[i]) * f, cz = t.z[i] + (t.z[ib] - t.z[i]) * f;
            double nx = n0[0] + (n1[0] - n0[0]) * f, nz = n0[1] + (n1[1] - n0[1]) * f;
            double tx = nz, tz = -nx;   // along track (horizontal)
            double hw = 1.3, hl = 0.13, top = cy - 0.12, bot = top - 0.14;
            double[][] c = {{cx - nx * hw - tx * hl, cz - nz * hw - tz * hl}, {cx + nx * hw - tx * hl, cz + nz * hw - tz * hl}, {cx + nx * hw + tx * hl, cz + nz * hw + tz * hl}, {cx - nx * hw + tx * hl, cz - nz * hw + tz * hl}};
            quad(vc, pose, c[0][0], top, c[0][1], c[1][0], top, c[1][1], c[2][0], top, c[2][1], c[3][0], top, c[3][1], 0, 1, 0, wood, light, 1f);
            quad(vc, pose, c[3][0], bot, c[3][1], c[2][0], bot, c[2][1], c[2][0], top, c[2][1], c[3][0], top, c[3][1], tx, 0, tz, wood, light, 0.8f);
            quad(vc, pose, c[0][0], top, c[0][1], c[1][0], top, c[1][1], c[1][0], bot, c[1][1], c[0][0], bot, c[0][1], -tx, 0, -tz, wood, light, 0.8f);
            quad(vc, pose, c[1][0], top, c[1][1], c[2][0], top, c[2][1], c[2][0], bot, c[2][1], c[1][0], bot, c[1][1], nx, 0, nz, wood, light, 0.7f);
            quad(vc, pose, c[3][0], top, c[3][1], c[0][0], top, c[0][1], c[0][0], bot, c[0][1], c[3][0], bot, c[3][1], -nx, 0, -nz, wood, light, 0.7f);
        }
    }

    /** unit lateral (left of travel) at sample i, from the smoothed tangent */
    static double[] lateral(Track t, int i) {
        int a = Math.max(0, i - 2), b = Math.min(t.n - 1, i + 2);
        double dx = t.x[b] - t.x[a], dz = t.z[b] - t.z[a], l = Math.hypot(dx, dz);
        if (l < 1e-6) return new double[]{1, 0};
        return new double[]{-dz / l, dx / l};
    }

    /** a long box between two centre points with the given half width / height (top at y) */
    static void box(VertexConsumer vc, PoseStack.Pose pose, double x0, double y0, double z0, double x1, double y1, double z1, double[] n0, double[] n1, double hw, double h, double unused, TextureAtlasSprite sp, int light, float shade) {
        double[] a = {x0 - n0[0] * hw, z0 - n0[1] * hw}, b = {x0 + n0[0] * hw, z0 + n0[1] * hw}, c = {x1 + n1[0] * hw, z1 + n1[1] * hw}, d = {x1 - n1[0] * hw, z1 - n1[1] * hw};
        double t0 = y0, t1 = y1, b0 = y0 - h, b1 = y1 - h;
        // top
        quad(vc, pose, a[0], t0, a[1], b[0], t0, b[1], c[0], t1, c[1], d[0], t1, d[1], 0, 1, 0, sp, light, shade + 0.4f);
        // inner/outer sides
        quad(vc, pose, d[0], t1, d[1], c[0], t1, c[1], c[0], b1, c[1], d[0], b1, d[1], 0, 0, 1, sp, light, shade);   // (side faces: normal approximated)
        quad(vc, pose, b[0], t0, b[1], a[0], t0, a[1], a[0], b0, a[1], b[0], b0, b[1], 0, 0, -1, sp, light, shade);
        quad(vc, pose, c[0], t1, c[1], b[0], t0, b[1], b[0], b0, b[1], c[0], b1, c[1], n0[0], 0, n0[1], sp, light, shade);
        quad(vc, pose, a[0], t0, a[1], d[0], t1, d[1], d[0], b1, d[1], a[0], b0, a[1], -n0[0], 0, -n0[1], sp, light, shade);
    }

    static void quad(VertexConsumer vc, PoseStack.Pose pose, double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz, double dx, double dy, double dz,
                     double nx, double ny, double nz, TextureAtlasSprite sp, int light, float shade) {
        float u0 = sp.getU(0.1f), u1 = sp.getU(0.9f), v0 = sp.getV(0.1f), v1 = sp.getV(0.9f);
        int c = (int) (Math.min(1f, shade) * 255);
        vertex(vc, pose, ax, ay, az, u0, v0, c, light, nx, ny, nz);
        vertex(vc, pose, bx, by, bz, u1, v0, c, light, nx, ny, nz);
        vertex(vc, pose, cx, cy, cz, u1, v1, c, light, nx, ny, nz);
        vertex(vc, pose, dx, dy, dz, u0, v1, c, light, nx, ny, nz);
        // back faces (rails are thin: draw both sides so culling never eats them)
        vertex(vc, pose, dx, dy, dz, u0, v1, c, light, -nx, -ny, -nz);
        vertex(vc, pose, cx, cy, cz, u1, v1, c, light, -nx, -ny, -nz);
        vertex(vc, pose, bx, by, bz, u1, v0, c, light, -nx, -ny, -nz);
        vertex(vc, pose, ax, ay, az, u0, v0, c, light, -nx, -ny, -nz);
    }

    static void vertex(VertexConsumer vc, PoseStack.Pose pose, double x, double y, double z, float u, float v, int c, int light, double nx, double ny, double nz) {
        vc.addVertex(pose, (float) x, (float) y, (float) z).setColor(c, c, c, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, (float) nx, (float) ny, (float) nz);
    }
}
