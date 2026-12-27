/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.graphics;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What our own drawing needs while a shader pack is active. A pack lights everything solid in one go, right after the entities, so our solid scenes
 * must be in the world before that moment. Flames, heat, smoke and tracers are drawn over the finished picture with the game's own drawing instead:
 * every pack treats that kind of light differently (white, blue or not at all), this way it always has its real colour.
 * Without a pack nothing here changes a pixel.
 */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT)
public final class PackDraw {
    private PackDraw() {}
    private static boolean world;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void begin(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) world = Packs.active();
        else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) { world = false; finishSky(); SCENE.drawLate(e.getModelViewMatrix()); }
    }
    /** Last of all at this moment, so that rockets and ships of our own scenes count as solid too. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void end(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || skyDraw == null) return;
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();      // the loader holds players and machines back until later
        keepDepth();
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Pre e) { world = false; skyDraw = null; SCENE.drop(); }

    /** The stage for scenes of our own that hold solid things: after the particles as always, before the pack's lighting while one is active. */
    public static boolean solidStage(RenderLevelStageEvent.Stage s) {
        return s == (Packs.active() ? RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES : RenderLevelStageEvent.Stage.AFTER_PARTICLES);
    }

    /** True while the pack draws the world once more from the sun, for its shadows: nothing may be collected for the screen then. */
    public static boolean shadowPass() { return world && Packs.shadowPass(); }

    /** Where flames and other light of our own go. */
    public static VertexConsumer glow(MultiBufferSource normal, RenderType t) { return (world ? SCENE : normal).getBuffer(t); }

    // ------------------------------------------------------------------ solid now, see-through at the end
    public static final Split SCENE = new Split();

    /** Collects a scene; its solid part is drawn at once, the rest over the finished picture. */
    public static final class Split implements MultiBufferSource {
        private static final class Part { final ByteBufferBuilder mem = new ByteBufferBuilder(1 << 16); BufferBuilder b; }
        private final Map<RenderType, Part> parts = new LinkedHashMap<>();
        private Split() {}

        @Override public VertexConsumer getBuffer(RenderType t) {
            Part p = parts.computeIfAbsent(t, k -> new Part());
            if (p.b == null) p.b = new BufferBuilder(p.mem, t.mode(), t.format());
            return p.b;
        }
        private static boolean solid(RenderType t) {
            if (t.sortOnUpload() || t == RenderType.lightning() || t == RenderType.debugQuads()) return false;
            String s = t.toString();
            return (s.contains("indcomplex_skin") || !s.contains("indcomplex_")) && !s.contains("[lightning") && !s.contains("[debug_quads");
        }
        private static boolean additive(RenderType t) {
            if (t == RenderType.lightning()) return true;
            String s = t.toString();
            return s.contains("[lightning") || s.contains("indcomplex_glow") || s.contains("indcomplex_heat_light");
        }
        private void draw(boolean solid, boolean addPass) {
            for (var e : parts.entrySet()) {
                Part p = e.getValue();
                RenderType t = e.getKey();
                if (p.b == null || solid(t) != solid || (!solid && additive(t) != addPass)) continue;
                MeshData m = p.b.build();
                p.b = null;
                if (m == null) continue;
                if (t.sortOnUpload()) m.sortQuads(p.mem, RenderSystem.getVertexSorting());
                t.draw(m);
            }
        }
        public void drawSolid() { draw(true, false); }
        private void drawLate(Matrix4f view) {
            var mv = RenderSystem.getModelViewStack();
            mv.pushMatrix(); mv.set(view);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            FogRenderer.setupNoFog();
            Lighting.setupLevel();
            draw(false, false);
            draw(false, true);
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            drop();
        }
        /** Nothing may be left for the next picture. */
        private void drop() {
            for (Part p : parts.values()) if (p.b != null) { MeshData m = p.b.build(); p.b = null; if (m != null) m.close(); }
        }
    }

    // ------------------------------------------------------------------ lamps, screens and hot metal
    /** Models mark a lit part only by full light. A pack lights that like any wall beside a torch, so the part is drawn once more as the game's glowing eyes, which packs let shine. */
    public static MultiBufferSource glowing(MultiBufferSource b) {
        if (!world || b == null || b instanceof Lit || Packs.shadowPass()) return b;
        if (b instanceof MultiBufferSource.BufferSource && b != Minecraft.getInstance().renderBuffers().bufferSource()) return b;
        return new Lit(b);
    }
    /** Translucent glass for machines and cleanrooms drawn over the shader pack's finished world so deferred G-buffer packs never turn it opaque. */
    private static final RenderType GLASS = GlassType.make();
    private static final class GlassType extends RenderType {
        private GlassType() { super("", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {}); }
        static RenderType make() {
            return create("indcomplex_glass", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));
        }
    }

    private static final class Lit implements MultiBufferSource, VertexConsumer {
        private static final RenderType SOLID = RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS),
                GLOW = RenderType.eyes(TextureAtlas.LOCATION_BLOCKS),
                CLEAR = RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
        private final MultiBufferSource all;
        private VertexConsumer solid, glow;
        Lit(MultiBufferSource all) { this.all = all; }

        @Override public VertexConsumer getBuffer(RenderType t) {
            if (t == CLEAR || t.equals(CLEAR)) return SCENE.getBuffer(GLASS);
            VertexConsumer v = all.getBuffer(t);
            if (t != SOLID) return v;
            solid = v; glow = null;
            return this;
        }
        @Override public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            solid.addVertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
            if (light != LightTexture.FULL_BRIGHT) return;
            if (glow == null) glow = all.getBuffer(GLOW);
            glow.addVertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
        }
        // vertices given piece by piece (none of our models do): no extra light
        @Override public VertexConsumer addVertex(float x, float y, float z) { return solid.addVertex(x, y, z); }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return solid.setColor(r, g, b, a); }
        @Override public VertexConsumer setUv(float u, float v) { return solid.setUv(u, v); }
        @Override public VertexConsumer setUv1(int u, int v) { return solid.setUv1(u, v); }
        @Override public VertexConsumer setUv2(int u, int v) { return solid.setUv2(u, v); }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return solid.setNormal(x, y, z); }
    }

    // ------------------------------------------------------------------ the sky of the Moon and of the orbit cabin
    private static Runnable skyDraw;
    private static boolean kept;
    private static float skyAlpha;
    private static TextureTarget sky;

    /** A pack paints the Earth's sky and air over everything. Our own sky is laid over its finished picture instead, wherever nothing solid stands. */
    public static void skyLater(float alpha, Runnable draw) {
        if (Packs.shadowPass()) return;
        skyDraw = draw; skyAlpha = alpha; kept = false;
    }

    private static void keepDepth() {
        var main = Minecraft.getInstance().getMainRenderTarget();
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), write = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (sky == null) sky = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        else if (sky.width != main.width || sky.height != main.height) sky.resize(main.width, main.height, Minecraft.ON_OSX);
        sky.copyDepthFrom(main);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, write);
        kept = true;
    }

    private static void finishSky() {
        Runnable draw = skyDraw;
        skyDraw = null;
        if (draw == null || !kept) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        RenderSystem.clearColor(0, 0, 0, 0);
        sky.bindWrite(true);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(false);
        GL11.glDepthRange(1, 1);          // as far as the sky: only where nothing was drawn
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        screen(false);
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix(); mv.identity();
        RenderSystem.applyModelViewMatrix();
        draw.run();
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
        main.bindWrite(true);
        GL11.glDepthRange(0.7, 0.7);      // in front of the world, behind the hand
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, skyAlpha);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, sky.getColorTextureId());
        screen(true);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        GL11.glDepthRange(0, 1);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
    }

    /** One quad over the whole picture: black, or the texture that is set. */
    private static void screen(boolean picture) {
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix(); mv.identity();
        RenderSystem.applyModelViewMatrix();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, picture ? DefaultVertexFormat.POSITION_TEX : DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < 4; i++) {
            float x = i == 1 || i == 2 ? 1 : -1, y = i > 1 ? 1 : -1;
            var v = b.addVertex(x, y, 0);
            if (picture) v.setUv((x + 1) / 2, (y + 1) / 2); else v.setColor(0xFF000000);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
    }
}
