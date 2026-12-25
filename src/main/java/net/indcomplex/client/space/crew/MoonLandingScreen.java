/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.crew;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.moon2.ShipModel;
import net.indcomplex.client.space.render.Plume;
import net.indcomplex.client.space.render.big.BigModel;
import net.indcomplex.client.space.render.big.BigPlume;
import net.indcomplex.core.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

final class MoonLandingScreen extends Screen {
    private static final int TOUCH = 240, END = 320;
    private static final double FROM = 90;
    private final boolean argosy;
    private int ticks;
    private boolean told;

    MoonLandingScreen(boolean argosy) {
        super(Component.literal("Moon landing"));
        this.argosy = argosy;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    @Override public void tick() {
        if (ticks == 0) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.ROCKET_LAUNCH.get(), 0.7f, 0.5f));
        if (++ticks >= END || minecraft.player == null || minecraft.player.hurtTime > 0) onClose();
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    /** Height of the ship's feet, blocks: fast at first, very gently at the end. */
    static double altitude(double t) {
        double k = Math.max(0, 1 - t / TOUCH);
        return FROM * Math.pow(k, 1.8);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0xFF000000);
        partial = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        double t = ticks + partial, alt = altitude(t);
        scene(g, t, alt);
        g.drawString(font, "MOON LANDING", 6, 5, 0xFFFFFFFF);
        g.drawString(font, argosy ? "ARGOSY" : "MOON LANDER", 6, 16, 0xFFB8C8D8);
        g.drawString(font, "SIMULATED FEED", width - 6 - font.width("SIMULATED FEED"), 5, 0xFFB8C8D8);
        double speed = (altitude(t) - altitude(t + 20)) * 10;
        String state = t >= TOUCH ? "TOUCHDOWN" : alt < 4 ? "FINAL DESCENT" : alt < 35 ? "POWERED DESCENT" : "APPROACH";
        g.drawCenteredString(font, state, width / 2, height - 44, 0xFFFFD873);
        g.drawCenteredString(font, String.format(Locale.ROOT, "HEIGHT %.0f m    DESCENT %.1f m/s", alt * 10, t >= TOUCH ? 0 : speed), width / 2, height - 30, 0xFFFFFFFF);
        g.drawCenteredString(font, "Enter or Esc: step out", width / 2, height - 14, 0xFF8FA0B0);
    }

    /** It stands back and climbs while the ship is high, so the ground and the ship are both in the picture. */
    private static Vector3f eye(double far, double tall, double alt) {
        double back = far * (1 + alt / 110);
        return new Vector3f((float) (back * 0.8), (float) (tall * 0.45 + 3 + alt * 0.35), (float) (back * 0.6));
    }

    private void scene(GuiGraphics g, double t, double alt) {
        g.flush();
        Window win = minecraft.getWindow();
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().perspective((float) Math.toRadians(52), win.getWidth() / (float) win.getHeight(), 0.3f, 6000f),
                VertexSorting.DISTANCE_TO_ORIGIN);
        double tall = argosy ? 32 : 13, far = argosy ? 66 : 32;
        Vector3f eye = eye(far, tall, alt);
        Vector3f look = new Vector3f(0, (float) (alt * 0.55 + tall * 0.4), 0).sub(eye).normalize();
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        mv.mul(new Matrix4f().lookAt(0, 0, 0, look.x, look.y, look.z, 0, 1, 0));
        RenderSystem.applyModelViewMatrix();
        try {
            FogRenderer.setupNoFog();
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.disableDepthTest();
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            sky(b);
            BufferUploader.drawWithShader(b.buildOrThrow());
            RenderSystem.enableDepthTest();
            b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            ground(b, eye);
            dust(b, eye, t, alt);
            BufferUploader.drawWithShader(b.buildOrThrow());
            RenderSystem.enableCull();
            Lighting.setupLevel();
            MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
            PoseStack pose = new PoseStack();
            pose.translate(-eye.x, alt - eye.y, -eye.z);
            RenderCtx r = new RenderCtx(pose, buffers, 0xF000F0);
            if (argosy) ShipModel.argosy(r); else ShipModel.lander(r);
            flames(pose, buffers, t, alt);
            buffers.endBatch();
        } finally {
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.clear(256, Minecraft.ON_OSX);
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            Lighting.setupFor3DItems();
        }
    }

    private void flames(PoseStack pose, MultiBufferSource buffers, double t, double alt) {
        if (t >= TOUCH) return;
        Plume.Quads q = (xyz, argb, add) -> {
            VertexConsumer vc = buffers.getBuffer(add ? RenderType.lightning() : RenderType.debugQuads());
            PoseStack.Pose e = pose.last();
            for (int i = 0; i < 4; i++)
                vc.addVertex(e, xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2]).setColor(argb[i] >> 16 & 255, argb[i] >> 8 & 255, argb[i] & 255, argb[i] >>> 24);
        };
        float power = (float) Math.min(1, 0.5 + t / 120), time = (float) (t / 20);
        // the engines' exits are a little above the feet; the flame stops at the ground
        float exit = argosy ? 26 / 16f : 1.5f;
        pose.pushPose();
        pose.translate(0, exit, 0);
        if (argosy) BigPlume.draw(q, BigModel.engines("argosy_ship"), 7, 1, power * 0.8f, time, (float) (alt + exit));
        else Plume.draw(q, new float[][] {{-20, -20, 6}, {20, -20, 6}, {-20, 20, 6}, {20, 20, 6}}, 15, 0.6f, power, time, (float) (alt + exit));
        pose.popPose();
    }

    private static void v(BufferBuilder b, double x, double y, double z, int argb) { b.addVertex((float) x, (float) y, (float) z).setColor(argb); }

    private static double hash(int i, int salt) {
        double x = Math.sin(i * 127.1 + salt * 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    /** Black, stars and the home planet. */
    private static void sky(BufferBuilder b) {
        for (int i = 0; i < 400; i++) {
            double y = hash(i, 1) * 2 - 1, a = hash(i, 2) * Math.PI * 2, r = Math.sqrt(1 - y * y);
            double x = r * Math.cos(a) * 900, z = r * Math.sin(a) * 900, s = i % 11 == 0 ? 1.8 : 0.9;
            y *= 900;
            int c = 140 + (int) (hash(i, 3) * 115), argb = 0xFF000000 | c << 16 | c << 8 | c;
            v(b, x - s, y - s, z, argb); v(b, x + s, y - s, z, argb); v(b, x + s, y + s, z, argb); v(b, x - s, y + s, z, argb);
        }
        Vector3f centre = new Vector3f(-700, 250, -120), look = new Vector3f(centre).negate().normalize();
        Vector3f side = new Vector3f(look).cross(0, 1, 0).normalize(), up = new Vector3f(side).cross(look).normalize();
        int rings = 14, cols = 40;
        for (int i = 0; i < rings; i++) for (int j = 0; j < cols; j++)
            for (int k = 0; k < 4; k++) {
                double th = Math.PI / 2 * (i + (k == 1 || k == 2 ? 1 : 0)) / rings, ph = Math.PI * 2 * (j + (k >= 2 ? 1 : 0)) / cols;
                Vector3f n = new Vector3f(look).mul((float) Math.cos(th)).add(new Vector3f(side).mul((float) (Math.sin(th) * Math.cos(ph))))
                        .add(new Vector3f(up).mul((float) (Math.sin(th) * Math.sin(ph))));
                double lit = 0.15 + 0.85 * Math.max(0, Math.min(1, n.x * 0.3 + n.y * 0.5 + n.z * 0.8 + 0.4));
                double land = Math.sin(n.x * 5.1 + n.y * 2.3) + Math.sin(n.y * 7.7 - n.z * 4.2) + Math.sin(n.z * 9.3 + n.x * 6.1);
                int rgb = Math.abs(n.y) > 0.85 || land > 1.9 ? 0xE8EEF4 : land > 0.7 ? 0x4C7A40 : 0x2868A8;
                Vector3f p = n.mul(60).add(centre);
                v(b, p.x, p.y, p.z, 0xFF000000 | (int) ((rgb >> 16 & 255) * lit) << 16 | (int) ((rgb >> 8 & 255) * lit) << 8 | (int) ((rgb & 255) * lit));
            }
    }

    /** How much lower (bowl) or higher (rim) the ground is here: a few dozen craters, none under the ship. */
    private static double[] crater(double x, double z) {
        double h = 0, shade = 0;
        for (int i = 0; i < 46; i++) {
            double cx = (hash(i, 4) - 0.5) * 360, cz = (hash(i, 5) - 0.5) * 360, r = 4 + 18 * hash(i, 6) * hash(i, 7);
            if (Math.hypot(cx, cz) < r + 14) continue;
            double d = Math.hypot(x - cx, z - cz) / r;
            if (d >= 1.5) continue;
            double bowl = d < 1 ? -(1 - d * d) : 0, rim = Math.max(0, 1 - Math.abs(d - 1.1) * 3);
            h += (bowl * 0.28 + rim * 0.1) * r;
            shade += bowl * 0.22 + rim * 0.22;
        }
        return new double[] {h, shade};
    }

    private static void ground(BufferBuilder b, Vector3f eye) {
        int step = 4, half = 260;
        for (int x = -half; x < half; x += step) for (int z = -half; z < half; z += step)
            for (int k = 0; k < 4; k++) {
                int px = x + (k >= 2 ? step : 0), pz = z + (k == 1 || k == 2 ? step : 0);
                double[] c = crater(px, pz);
                int grey = (int) Math.max(30, Math.min(220, 118 * (1 + c[1]) + 16 * (hash(px * 31 + pz, 8) - 0.5)));
                v(b, px - eye.x, c[0] - eye.y, pz - eye.z, 0xFF000000 | grey << 16 | grey << 8 | grey);
            }
    }

    /** Dust thrown flat and fast by the engines near the ground: no air holds it, so it settles at once. */
    private void dust(BufferBuilder b, Vector3f eye, double t, double alt) {
        double near = Math.max(0, 1 - alt / 22) * Math.max(0, Math.min(1, (TOUCH + 30 - t) / 30));
        if (near <= 0) return;
        double reach = argosy ? 40 : 26;
        for (int i = 0; i < 260; i++) {
            double wave = (t * 0.035 + hash(i, 9)) % 1, a = hash(i, 10) * Math.PI * 2, out = 2 + wave * reach * (0.6 + 0.4 * hash(i, 11));
            double len = 1.5 + 4 * wave, y = 0.15 + wave * 1.6 * hash(i, 12), w = 0.12 + wave * 0.5;
            double sx = Math.cos(a), sz = Math.sin(a), ax = -sz * w, az = sx * w;
            int c0 = (int) (170 * near * (1 - wave)) << 24 | 0xB4B0AA, c1 = c0 & 0xFFFFFF;
            v(b, sx * out + ax - eye.x, y - eye.y, sz * out + az - eye.z, c0);
            v(b, sx * out - ax - eye.x, y - eye.y, sz * out - az - eye.z, c0);
            v(b, sx * (out + len) - ax - eye.x, y + 0.3 - eye.y, sz * (out + len) - az - eye.z, c1);
            v(b, sx * (out + len) + ax - eye.x, y + 0.3 - eye.y, sz * (out + len) + az - eye.z, c1);
        }
    }
}
