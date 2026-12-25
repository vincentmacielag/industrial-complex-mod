/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.indcomplex.core.Reg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** Minimal quad emitter (pixels, 16 per block) with per-vertex normals; used for the machined workpiece meshes. */
final class Painter {
    private final VertexConsumer vc;
    private final PoseStack.Pose pose;
    private final int light;
    private final float u, v;
    private int r = 255, g = 255, b = 255;

    Painter(MultiBufferSource buf, PoseStack ps, int light) {
        this.vc = buf.getBuffer(RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS));
        this.pose = ps.last();
        this.light = light;
        TextureAtlasSprite sp = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(Reg.id("block/machine/chrome"));
        this.u = sp.getU(0.5f);
        this.v = sp.getV(0.5f);
    }

    /** Colour = rgb * f (f clamped to 1.2). */
    void color(int rgb, float f) {
        r = Math.min(255, Math.round((rgb >> 16 & 255) * f));
        g = Math.min(255, Math.round((rgb >> 8 & 255) * f));
        b = Math.min(255, Math.round((rgb & 255) * f));
    }

    private void vert(float x, float y, float z, float nx, float ny, float nz) {
        vc.addVertex(pose, x / 16f, y / 16f, z / 16f).setColor(r, g, b, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    /** Quad with one flat normal. */
    void quad(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3,
              float nx, float ny, float nz) {
        vert(x0, y0, z0, nx, ny, nz); vert(x1, y1, z1, nx, ny, nz); vert(x2, y2, z2, nx, ny, nz); vert(x3, y3, z3, nx, ny, nz);
    }

    /** Quad with a normal per vertex: p and n hold 4 x 3 floats. */
    void quad(float[] p, float[] n) {
        for (int i = 0; i < 4; i++) vert(p[i * 3], p[i * 3 + 1], p[i * 3 + 2], n[i * 3], n[i * 3 + 1], n[i * 3 + 2]);
    }
}
