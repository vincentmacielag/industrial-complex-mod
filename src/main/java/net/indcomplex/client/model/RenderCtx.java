/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.indcomplex.core.Reg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Small immediate-mode modelling API used to draw machines, rockets, boats and display parts out of textured boxes.
 * Coordinates are in PIXELS (1 block = 16). Textures come from the block atlas and tile every 16 px.
 */
public final class RenderCtx {
    private static final Map<String, TextureAtlasSprite> SPRITES = new HashMap<>();
    private static int spriteGen = -1;

    public final PoseStack pose;
    private final MultiBufferSource buffers;
    private final int baseLight;
    private int light;
    private int color = 0xFFFFFFFF;
    private boolean glass;
    public int brandBody, brandAccent;
    private String spriteName = "";
    private TextureAtlasSprite sprite;
    private final Vector3f pos = new Vector3f(), nrm = new Vector3f();

    public RenderCtx(PoseStack pose, MultiBufferSource buffers, int light) {
        this.pose = pose; this.buffers = net.indcomplex.client.graphics.PackDraw.glowing(buffers); this.baseLight = light; this.light = light;
        sprite("paint_light");
    }

    /** Clear sprite cache when textures reload. */
    public static void clearCache() { SPRITES.clear(); }

    /** Machine sprite name (textures/block/machine/NAME) or a full "ns:block/path" id. */
    public RenderCtx sprite(String name) {
        this.sprite = SPRITES.computeIfAbsent(name, n -> {
            ResourceLocation rl = n.contains(":") ? ResourceLocation.parse(n) : Reg.id("block/machine/" + n);
            return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(rl);
        });
        this.glass = name.equals("glass");
        this.spriteName = name;
        return this;
    }
    public RenderCtx tint(int argb) {
        if (brandBody != 0 && (spriteName.equals("paint_light") || spriteName.equals("paint_green") || spriteName.equals("paint_white"))) argb = brandBody;
        else if (brandAccent != 0 && (spriteName.equals("paint_blue") || spriteName.equals("paint_navy"))) argb = brandAccent;
        this.color = argb; return this;
    }
    public RenderCtx noTint() { this.color = 0xFFFFFFFF; return this; }
    public RenderCtx glow(boolean on) { this.light = on ? LightTexture.FULL_BRIGHT : baseLight; return this; }
    public RenderCtx push() { pose.pushPose(); return this; }
    public RenderCtx pop() { pose.popPose(); return this; }
    public RenderCtx translate(float x, float y, float z) { pose.translate(x / 16f, y / 16f, z / 16f); return this; }
    /** Rotate (degrees) about an axis through pivot (pixels). axis 0=x 1=y 2=z. */
    public RenderCtx rotate(int axis, float deg, float px, float py, float pz) {
        translate(px, py, pz);
        pose.mulPose(axis == 0 ? Axis.XP.rotationDegrees(deg) : axis == 1 ? Axis.YP.rotationDegrees(deg) : Axis.ZP.rotationDegrees(deg));
        translate(-px, -py, -pz);
        return this;
    }
    public MultiBufferSource buffers() { return buffers; }
    public int light() { return light; }
    public int color() { return color; }
    public TextureAtlasSprite current() { return sprite; }
    public RenderCtx scale(float s) { pose.scale(s, s, s); return this; }
    public RenderCtx scale(float x, float y, float z) { pose.scale(x, y, z); return this; }   // 042 airdef

    private static final VertexConsumer DROP = new VertexConsumer() {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    };

    private VertexConsumer vc() {
        if (glass && net.indcomplex.client.graphics.PackDraw.shadowPass()) return DROP;
        return buffers.getBuffer(glass ? RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS)
                : RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS));
    }

    /** Axis-aligned box from (x0,y0,z0) to (x1,y1,z1) in pixels, all six faces. */
    public RenderCtx box(float x0, float y0, float z0, float x1, float y1, float z1) {
        return box(x0, y0, z0, x1, y1, z1, 0b111111);
    }

    /** faces bitmask: 1=down 2=up 4=north(-z) 8=south(+z) 16=west(-x) 32=east(+x) */
    public RenderCtx box(float x0, float y0, float z0, float x1, float y1, float z1, int faces) {
        if (x1 < x0) { float t = x0; x0 = x1; x1 = t; }
        if (y1 < y0) { float t = y0; y0 = y1; y1 = t; }
        if (z1 < z0) { float t = z0; z0 = z1; z1 = t; }
        VertexConsumer vc = vc();
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        if ((faces & 8) != 0) face(vc, x0, y0, z1, 1, 0, 0, dx, 0, 1, 0, dy, 0, 0, 1);   // south
        if ((faces & 4) != 0) face(vc, x1, y0, z0, -1, 0, 0, dx, 0, 1, 0, dy, 0, 0, -1); // north
        if ((faces & 32) != 0) face(vc, x1, y0, z1, 0, 0, -1, dz, 0, 1, 0, dy, 1, 0, 0); // east
        if ((faces & 16) != 0) face(vc, x0, y0, z0, 0, 0, 1, dz, 0, 1, 0, dy, -1, 0, 0); // west
        if ((faces & 2) != 0) face(vc, x0, y1, z1, 1, 0, 0, dx, 0, 0, -1, dz, 0, 1, 0);   // up
        if ((faces & 1) != 0) face(vc, x0, y0, z0, 1, 0, 0, dx, 0, 0, 1, dz, 0, -1, 0);   // down
        return this;
    }

    /** Cylinder along an axis (0=x,1=y,2=z) approximated by `sides` boxes-as-faces (prism). Center (cx,cy,cz) in px. */
    public RenderCtx cylinder(int axis, float cx, float cy, float cz, float radius, float length, int sides) {
        VertexConsumer vc = vc();
        float half = length / 2f;
        boolean turn = turned(axis, length);
        for (int i = 0; i < sides; i++) {
            double a0 = 2 * Math.PI * i / sides, a1 = 2 * Math.PI * (i + 1) / sides;
            float c0 = (float) Math.cos(a0) * radius, s0 = (float) Math.sin(a0) * radius;
            float c1 = (float) Math.cos(a1) * radius, s1 = (float) Math.sin(a1) * radius;
            float nc = (float) Math.cos((a0 + a1) / 2), ns = (float) Math.sin((a0 + a1) / 2);
            float segLen = (float) Math.hypot(c1 - c0, s1 - s0);
            // side quad
            float[][] p = new float[4][];
            p[0] = axisPt(axis, cx, cy, cz, -half, c0, s0);
            p[1] = axisPt(axis, cx, cy, cz, -half, c1, s1);
            p[2] = axisPt(axis, cx, cy, cz, half, c1, s1);
            p[3] = axisPt(axis, cx, cy, cz, half, c0, s0);
            float[] n = axisPt(axis, 0, 0, 0, 0, nc, ns);
            quad(vc, turn ? back(p) : p, 0, 0, Math.min(1f, segLen / 16f), Math.min(1f, length / 16f), n[0], n[1], n[2]);
            // caps (triangle fans as degenerate quads)
            float[] a = axisPt(axis, cx, cy, cz, half, 0, 0);
            float[] b = axisPt(axis, cx, cy, cz, half, c0, s0);
            float[] c = axisPt(axis, cx, cy, cz, half, c1, s1);
            float[] na = axisPt(axis, 0, 0, 0, 1, 0, 0);
            quad(vc, turn ? new float[][]{a, c, b, a} : new float[][]{a, b, c, a}, 0.5f - c0 / 32f, 0.5f - s0 / 32f, 0.5f + c1 / 32f, 0.5f + s1 / 32f, na[0], na[1], na[2]);
            float[] a2 = axisPt(axis, cx, cy, cz, -half, 0, 0);
            float[] b2 = axisPt(axis, cx, cy, cz, -half, c1, s1);
            float[] c2 = axisPt(axis, cx, cy, cz, -half, c0, s0);
            quad(vc, turn ? new float[][]{a2, c2, b2, a2} : new float[][]{a2, b2, c2, a2}, 0.5f - c1 / 32f, 0.5f - s1 / 32f, 0.5f + c0 / 32f, 0.5f + s0 / 32f, -na[0], -na[1], -na[2]);
        }
        return this;
    }

    /** A frustum/cone segment along axis from r0 (at -length/2) to r1 (at +length/2). */
    public RenderCtx cone(int axis, float cx, float cy, float cz, float r0, float r1, float length, int sides) {
        VertexConsumer vc = vc();
        float half = length / 2f;
        boolean turn = turned(axis, length);
        for (int i = 0; i < sides; i++) {
            double a0 = 2 * Math.PI * i / sides, a1 = 2 * Math.PI * (i + 1) / sides;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float[][] p = {
                    axisPt(axis, cx, cy, cz, -half, c0 * r0, s0 * r0), axisPt(axis, cx, cy, cz, -half, c1 * r0, s1 * r0),
                    axisPt(axis, cx, cy, cz, half, c1 * r1, s1 * r1), axisPt(axis, cx, cy, cz, half, c0 * r1, s0 * r1)};
            float nc = (float) Math.cos((a0 + a1) / 2), ns = (float) Math.sin((a0 + a1) / 2);
            float slope = (r0 - r1) / Math.max(0.001f, length);
            float[] n = axisPt(axis, 0, 0, 0, slope, nc, ns);
            float len = (float) Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            quad(vc, turn ? back(p) : p, 0, 0, Math.min(1f, (float) (Math.max(r0, r1) * (a1 - a0)) / 16f), Math.min(1f, length / 16f), n[0] / len, n[1] / len, n[2] / len);
            // open at both ends: an upright one also keeps its inside (nozzles, hoppers, rims)
            if (axis == 1) quad(vc, turn ? p : back(p), 0, 0, Math.min(1f, (float) (Math.max(r0, r1) * (a1 - a0)) / 16f), Math.min(1f, length / 16f), n[0] / len, n[1] / len, n[2] / len);
        }
        return this;
    }

    /**
     * Part of a frustum round the y axis, wound to face OUT when the profile is walked upwards (as cylinder()
     * and cone() do). Segments from..from+count of sides; angle 0 = +x, a quarter turn = +z. r0 at y0, r1 at y1.
     * A flat ring: r0 &gt; r1 faces up, r0 &lt; r1 faces down.
     */
    public RenderCtx arc(float y0, float r0, float y1, float r1, int sides, int from, int count) {
        VertexConsumer vc = vc();
        float rise = y1 - y0, in = r0 - r1;
        float slant = (float) Math.sqrt(rise * rise + in * in);
        if (slant < 0.001f) return this;
        for (int i = from; i < from + count; i++) {
            double a0 = 2 * Math.PI * i / sides, a1 = 2 * Math.PI * (i + 1) / sides, mid = (a0 + a1) / 2;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float[][] p = {{c1 * r0, y0, s1 * r0}, {c0 * r0, y0, s0 * r0}, {c0 * r1, y1, s0 * r1}, {c1 * r1, y1, s1 * r1}};
            float n = rise / slant;
            quad(vc, p, 0, 0, Math.min(1f, (float) (Math.max(r0, r1) * (a1 - a0)) / 16f), Math.min(1f, slant / 16f),
                    (float) Math.cos(mid) * n, in / slant, (float) Math.sin(mid) * n);
        }
        return this;
    }

    /** One flat four-cornered face in pixels, corners in order round it, shown from the side {@code out} points to. */
    public RenderCtx face4(float[] a, float[] b, float[] c, float[] d, float[] out) {
        float ux = c[0] - a[0], uy = c[1] - a[1], uz = c[2] - a[2], vx = d[0] - b[0], vy = d[1] - b[1], vz = d[2] - b[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 0.0001f) return this;
        boolean flip = nx * out[0] + ny * out[1] + nz * out[2] < 0;
        float k = (flip ? -1 : 1) / len;
        float[][] p = flip ? new float[][] {b, a, d, c} : new float[][] {a, b, c, d};
        float across = (float) Math.max(Math.hypot(b[0] - a[0], Math.hypot(b[1] - a[1], b[2] - a[2])), Math.hypot(c[0] - d[0], Math.hypot(c[1] - d[1], c[2] - d[2])));
        float up = (float) Math.max(Math.hypot(d[0] - a[0], Math.hypot(d[1] - a[1], d[2] - a[2])), Math.hypot(c[0] - b[0], Math.hypot(c[1] - b[1], c[2] - b[2])));
        quad(vc(), p, 0, 0, Math.min(1f, across / 16f), Math.min(1f, up / 16f), nx * k, ny * k, nz * k);
        return this;
    }

    /** The corner order of cylinder() and cone() faces out along x and z and in along y: true = it has to be turned round. */
    private static boolean turned(int axis, float length) { return axis == 1 != length < 0; }
    private static float[][] back(float[][] p) { return new float[][]{p[1], p[0], p[3], p[2]}; }

    private static float[] axisPt(int axis, float cx, float cy, float cz, float along, float a, float b) {
        return switch (axis) {
            case 0 -> new float[]{cx + along, cy + a, cz + b};
            case 1 -> new float[]{cx + a, cy + along, cz + b};
            default -> new float[]{cx + a, cy + b, cz + along};
        };
    }

    private void quad(VertexConsumer vc, float[][] p, float u0, float v0, float u1, float v1, float nx, float ny, float nz) {
        PoseStack.Pose e = pose.last();
        e.transformNormal(nx, ny, nz, nrm);
        float[] us = {u0, u1, u1, u0}, vs = {v1, v1, v0, v0};
        for (int i = 0; i < 4; i++) {
            e.pose().transformPosition(p[i][0] / 16f, p[i][1] / 16f, p[i][2] / 16f, pos);
            vc.addVertex(pos.x, pos.y, pos.z, color, sprite.getU(us[i]), sprite.getV(vs[i]), OverlayTexture.NO_OVERLAY, light, nrm.x, nrm.y, nrm.z);
        }
    }

    /** One face with origin O, axis U (unit, length lu px) and V (unit, length lv px), tiled every 16 px. */
    private void face(VertexConsumer vc, float ox, float oy, float oz,
                      float ux, float uy, float uz, float lu, float vx, float vy, float vz, float lv,
                      float nx, float ny, float nz) {
        if (lu <= 0 || lv <= 0) return;
        PoseStack.Pose e = pose.last();
        e.transformNormal(nx, ny, nz, nrm);
        for (float s = 0; s < lu - 0.001f; s += 16) {
            float s1 = Math.min(lu, s + 16);
            for (float t = 0; t < lv - 0.001f; t += 16) {
                float t1 = Math.min(lv, t + 16);
                float uA = sprite.getU(0), uB = sprite.getU((s1 - s) / 16f);
                float vA = sprite.getV(1), vB = sprite.getV(1 - (t1 - t) / 16f);
                float[][] c = {
                        {ox + ux * s + vx * t, oy + uy * s + vy * t, oz + uz * s + vz * t},
                        {ox + ux * s1 + vx * t, oy + uy * s1 + vy * t, oz + uz * s1 + vz * t},
                        {ox + ux * s1 + vx * t1, oy + uy * s1 + vy * t1, oz + uz * s1 + vz * t1},
                        {ox + ux * s + vx * t1, oy + uy * s + vy * t1, oz + uz * s + vz * t1}};
                float[] us = {uA, uB, uB, uA}, vs = {vA, vA, vB, vB};
                for (int i = 0; i < 4; i++) {
                    e.pose().transformPosition(c[i][0] / 16f, c[i][1] / 16f, c[i][2] / 16f, pos);
                    vc.addVertex(pos.x, pos.y, pos.z, color, us[i], vs[i], OverlayTexture.NO_OVERLAY, light, nrm.x, nrm.y, nrm.z);
                }
            }
        }
    }
}
