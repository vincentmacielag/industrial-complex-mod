/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.crew;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.indcomplex.client.graphics.PackDraw;
import net.indcomplex.client.graphics.Packs;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A black sky with stars and the home planet: huge below the orbit cabin, small and fixed in the Moon's sky. */
final class SpaceSky extends DimensionSpecialEffects {
    private final boolean orbit;

    SpaceSky(boolean orbit) {
        super(Float.NaN, false, SkyType.NONE, false, false);
        this.orbit = orbit;
    }

    @Override public Vec3 getBrightnessDependentFogColor(Vec3 c, float light) { return Vec3.ZERO; }
    @Override public boolean isFoggyAt(int x, int z) { return false; }
    @Override public float[] getSunriseColor(float time, float partial) { return null; }

    @Override public boolean renderSky(ClientLevel level, int ticks, float partial, Matrix4f view, Camera camera, Matrix4f projection,
                                       boolean foggy, Runnable fog) {
        if (Packs.active()) {
            later(level, partial, view, projection, 1);
            return true;
        }
        paint(level, partial, view);
        return true;
    }

    private void later(ClientLevel level, float partial, Matrix4f view, Matrix4f projection, float alpha) {
        Matrix4f m = new Matrix4f(view), p = new Matrix4f(projection);
        PackDraw.skyLater(alpha, () -> {
            RenderSystem.backupProjectionMatrix();
            RenderSystem.setProjectionMatrix(p, VertexSorting.DISTANCE_TO_ORIGIN);
            paint(level, partial, m);
            RenderSystem.restoreProjectionMatrix();
        });
    }

    private static final SpaceSky HIGH = new SpaceSky(true);
    /** Far above the Earth a shader pack still paints blue haze all around: there the black sky comes in, fully from 2600 blocks up. */
    static void above(net.neoforged.neoforge.client.event.RenderLevelStageEvent e) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        double y = e.getCamera().getPosition().y;
        if (y < 1200 || level == null || level.dimension() != net.minecraft.world.level.Level.OVERWORLD || !Packs.active()
                || e.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_SKY) return;
        HIGH.later(level, e.getPartialTick().getGameTimeDeltaPartialTick(false), e.getModelViewMatrix(), e.getProjectionMatrix(), (float) Math.min(1, (y - 1200) / 1400));
    }

    private void paint(ClientLevel level, float partial, Matrix4f view) {
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        stars(b, view);
        double time = level.getDayTime() + partial;
        float a = (float) (time / 24000.0 * Math.PI * 2);
        Vector3f sun = new Vector3f((float) Math.cos(a), (float) Math.sin(a), 0.35f).normalize();
        disc(b, view, sun, 4f, 0xFFFFF6D8);
        if (orbit) {
            // a planet filling the view below, turning slowly under the cabin
            globe(b, view, new Vector3f(0, -130, 0), 100f, sun, (float) (time * 0.0004), 96, 192, true);
        } else {
            globe(b, view, new Vector3f(-45, 62, -60), 9f, sun, (float) (time * 0.0003), 36, 72, false);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
    }

    private static void v(BufferBuilder b, Matrix4f m, Vector3f p, int argb) { b.addVertex(m, p.x, p.y, p.z).setColor(argb); }

    private static void disc(BufferBuilder b, Matrix4f m, Vector3f dir, float size, int argb) {
        Vector3f side = new Vector3f(dir).cross(0, 0, 1).normalize(size), up = new Vector3f(dir).cross(side).normalize(size);
        Vector3f c = new Vector3f(dir).mul(100);
        v(b, m, new Vector3f(c).sub(side).sub(up), argb);
        v(b, m, new Vector3f(c).add(side).sub(up), argb);
        v(b, m, new Vector3f(c).add(side).add(up), argb);
        v(b, m, new Vector3f(c).sub(side).add(up), argb);
    }

    private static double hash(int i, int salt) {
        double x = Math.sin(i * 127.1 + salt * 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    private static void stars(BufferBuilder b, Matrix4f m) {
        for (int i = 0; i < 500; i++) {
            double y = hash(i, 1) * 2 - 1, a = hash(i, 2) * Math.PI * 2, r = Math.sqrt(1 - y * y);
            Vector3f d = new Vector3f((float) (r * Math.cos(a)), (float) y, (float) (r * Math.sin(a)));
            int g = 140 + (int) (hash(i, 3) * 115);
            disc(b, m, d, i % 11 == 0 ? 0.28f : 0.14f, 0xFF000000 | g << 16 | g << 8 | g);
        }
    }

    private static double cell(int x, int y, int z) {
        double s = Math.sin(x * 127.1 + y * 311.7 + z * 74.7) * 43758.5453;
        return s - Math.floor(s);
    }

    private static double noise(double x, double y, double z) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y), k = (int) Math.floor(z);
        double fx = x - i, fy = y - j, fz = z - k, out = 0;
        for (int c = 0; c < 8; c++) {
            int a = c & 1, bb = c >> 1 & 1, d = c >> 2;
            out += cell(i + a, j + bb, k + d) * (a == 1 ? fx : 1 - fx) * (bb == 1 ? fy : 1 - fy) * (d == 1 ? fz : 1 - fz);
        }
        return out;
    }

    private static int mix(int a, int b, double k) {
        k = Math.max(0, Math.min(1, k));
        int r = (int) ((a >> 16 & 255) * (1 - k) + (b >> 16 & 255) * k), g = (int) ((a >> 8 & 255) * (1 - k) + (b >> 8 & 255) * k);
        return r << 16 | g << 8 | (int) ((a & 255) * (1 - k) + (b & 255) * k);
    }

    /** Sea, land, ice and cloud, lit from the sun's side. */
    private static int colour(Vector3f n, Vector3f sun, float turn, boolean tipped) {
        double px = n.x, py = tipped ? n.z : n.y, pz = tipped ? -n.y : n.z;        // tipped: poles at the north and south horizon
        double c = Math.cos(turn), s = Math.sin(turn), x = px * c - pz * s, y = py, z = px * s + pz * c;
        double land = noise(x * 2.3, y * 2.3, z * 2.3) * 0.65 + noise(x * 6, y * 6, z * 6) * 0.25 + noise(x * 17, y * 17, z * 17) * 0.1;
        int col = land < 0.52 ? mix(0x0B2F5E, 0x2868A8, (land - 0.3) * 4) : mix(0x3F6B35, 0x9A8A58, (land - 0.52) * 7);
        if (Math.abs(y) > 0.82) col = mix(col, 0xEDF3F8, (Math.abs(y) - 0.82) * 12);
        double cloud = noise(x * 4 + 9, y * 8, z * 4) * 0.65 + noise(x * 12, y * 18, z * 12) * 0.35;
        col = mix(col, 0xF4F7FA, (cloud - 0.55) * 3.5);
        double lit = 0.14 + 0.86 * Math.max(0, Math.min(1, n.dot(sun) * 1.6 + 0.55));
        return 0xFF000000 | mix(0, col, lit);
    }

    /** Only the half facing the camera, so no depth test is needed. */
    private static void globe(BufferBuilder b, Matrix4f m, Vector3f centre, float radius, Vector3f sun, float turn, int rings, int cols, boolean tipped) {
        Vector3f look = new Vector3f(centre).negate().normalize();
        Vector3f side = new Vector3f(look).cross(0, 0, 1).normalize(), up = new Vector3f(look).cross(side).normalize();
        float cap = (float) Math.acos(radius / centre.length());        // how far round the edge can be seen
        for (int i = 0; i < rings; i++) for (int j = 0; j < cols; j++) {
            Vector3f[] p = new Vector3f[4];
            int[] col = new int[4];
            for (int k = 0; k < 4; k++) {
                double th = cap * (i + (k == 1 || k == 2 ? 1 : 0)) / rings, ph = Math.PI * 2 * (j + (k >= 2 ? 1 : 0)) / cols;
                Vector3f n = new Vector3f(look).mul((float) Math.cos(th))
                        .add(new Vector3f(side).mul((float) (Math.sin(th) * Math.cos(ph))))
                        .add(new Vector3f(up).mul((float) (Math.sin(th) * Math.sin(ph))));
                p[k] = new Vector3f(n).mul(radius).add(centre);
                col[k] = i >= rings - 3 ? 0xFF000000 | mix(colour(n, sun, turn, tipped), 0x6FB4FF, 0.35 + (i - rings + 3) * 0.3) : colour(n, sun, turn, tipped);
            }
            for (int k = 0; k < 4; k++) v(b, m, p[k], col[k]);
        }
    }
}
