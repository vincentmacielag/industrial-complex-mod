/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.scene;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.indcomplex.client.space.SceneLayers;
import net.indcomplex.space.Flight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/** Draws one camera's picture into a part of the screen: backdrop, ground, then the layers of the world renderer. */
public final class SceneRenderer {
    private SceneRenderer() {}
    private static boolean logged;

    /** x, y, w, h in screen (gui) units. */
    public static void draw(GuiGraphics g, int x, int y, int w, int h, Flight f, double t, float partial, Cameras.Cam cam) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || w <= 0 || h <= 0) return;
        g.flush();
        Window win = mc.getWindow();
        double s = win.getGuiScale();
        int pw = (int) Math.round(w * s), ph = (int) Math.round(h * s);
        RenderSystem.viewport((int) Math.round(x * s), win.getHeight() - (int) Math.round((y + h) * s), pw, ph);
        RenderSystem.clear(256, Minecraft.ON_OSX);                  // depth only

        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().perspective((float) Math.toRadians(cam.fov()), pw / (float) ph, 0.3f, 30_000f),
                VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        mv.mul(new Matrix4f().lookAt(0, 0, 0, cam.look().x, cam.look().y, cam.look().z, cam.up().x, cam.up().y, cam.up().z));
        RenderSystem.applyModelViewMatrix();
        try {
            FogRenderer.setupNoFog();
            RenderSystem.disableCull();
            RenderSystem.enableBlend();                             // the ground fades out high up
            RenderSystem.defaultBlendFunc();
            float day = (float) Math.max(0, Math.min(1, Math.cos(mc.level.getTimeOfDay(partial) * 2 * Math.PI) * 2 + 0.5));
            double base = Math.min(f.mountPos.getY(), f.padPos.getY());      // the pieces stand on the ground, so their floor is its top
            Scenes.Scene scene = Scenes.get(f.reveal.getString("scene"));
            Scenes.Frame frame = new Scenes.Frame(f, cam.x(), cam.y(), cam.z(), cam.height(), cam.altM(), base, day, cam.look());

            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            scene.backdrop(frame);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            scene.terrain(frame);
            RenderSystem.disableBlend();

            RenderSystem.enableCull();
            Lighting.setupLevel();
            MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            PoseStack pose = new PoseStack();
            SceneLayers.render(new SceneLayers.View(pose, buffers, new Vec3(cam.x(), cam.y(), cam.z()), true, f, t, partial, 0xF000F0));
            buffers.endBatch();
        } catch (RuntimeException ex) {
            if (!logged) { logged = true; net.indcomplex.IndComplex.LOG.error("space video could not be drawn", ex); }
        } finally {
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.viewport(0, 0, win.getWidth(), win.getHeight());
            RenderSystem.clear(256, Minecraft.ON_OSX);              // the text on top is not hidden behind the scene
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            Lighting.setupFor3DItems();
        }
    }
}
