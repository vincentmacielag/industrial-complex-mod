/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.mesh;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The painted picture of a mesh (tools/mesh/skin.py: textures/skin/NAME_PAGE.png, and mesh/NAME.skn with the place of every face in it).
 * Read in the background when first seen (the flat look is drawn until it is there), sent to the graphics card in strips, thrown away when unseen for two minutes.
 */
final class Skin {
    private static final int STRIP = 512;   // rows per frame
    private static final long KEEP = 120_000;
    private static final List<Skin> LIVE = new ArrayList<>();
    private static long swept;

    static boolean on() { return Lanes.on("skin") && !MeshDebug.plain && Minecraft.getInstance() != null; }

    private final ResourceLocation file;
    private RenderType type;
    private Picture picture;
    private boolean broken;
    private long seen;

    private Skin(ResourceLocation file) { this.file = file; }

    /** Null while loading. Render thread only. */
    RenderType type() {
        long now = Util.getMillis();
        if (now - swept > 10_000) { swept = now; sweep(now); }
        seen = now;
        if (broken) return null;
        if (picture == null) {
            picture = new Picture(file);
            LIVE.add(this);
        }
        if (!picture.ready()) { broken = picture.failed; return null; }
        if (type == null) {
            Minecraft.getInstance().getTextureManager().register(file, picture);
            type = Type.of(file);
        }
        return type;
    }

    private static void sweep(long now) {
        LIVE.removeIf(s -> {
            if (now - s.seen < KEEP) return false;
            s.drop();
            return true;
        });
    }

    private void drop() {
        if (type != null) Minecraft.getInstance().getTextureManager().release(file);   // closes it
        else if (picture != null) picture.close();
        type = null;
        picture = null;
    }

    /** Resources reload: the meshes are read again and bring new skins. */
    static void forget() {
        for (Skin s : LIVE) s.drop();
        LIVE.clear();
    }

    /** The .skn file, read alongside the .icm in the same order of parts and groups. */
    static final class Map {
        private final ByteBuffer in;
        private final Skin[] skins;
        private Skin last;

        private Map(ByteBuffer in, Skin[] skins) { this.in = in; this.skins = skins; }

        /** Places for the next group (u v per vertex), or null when it has no picture. */
        short[] next(int vertices) {
            int page = in.get() & 0xFF;
            if (page == 0) return null;
            last = skins[page - 1];
            short[] uv = new short[vertices * 2];
            in.asShortBuffer().get(uv);
            in.position(in.position() + uv.length * 2);
            return uv;
        }

        Skin skin() { return last; }
    }

    /** Null when the mesh has no skin, or one painted for an older mesh. */
    static Map map(String name, byte[] mesh) {
        var found = Minecraft.getInstance().getResourceManager().getResource(Reg.id("mesh/" + name + ".skn"));
        if (found.isEmpty()) return null;
        try (var s = found.get().open()) {
            ByteBuffer in = ByteBuffer.wrap(s.readAllBytes());
            byte[] sum = java.security.MessageDigest.getInstance("SHA-1").digest(mesh);
            if (in.getInt() != 0x49534B31 || in.getLong() != ByteBuffer.wrap(sum).getLong()) {
                IndComplex.LOG.warn("skin {} was painted for another mesh: run tools/mesh/skin.py again", name);
                return null;
            }
            Skin[] skins = new Skin[in.get() & 0xFF];
            for (int i = 0; i < skins.length; i++) {
                byte[] b = new byte[in.getShort() & 0xFFFF];
                in.get(b);
                skins[i] = new Skin(Reg.id("textures/skin/" + new String(b, StandardCharsets.UTF_8) + ".png"));
            }
            return new Map(in, skins);
        } catch (Exception e) {
            IndComplex.LOG.error("skin {} could not be read, drawing flat colours", name, e);
            return null;
        }
    }

    private static final class Picture extends AbstractTexture {
        private final CompletableFuture<NativeImage> file;
        private int row;
        private boolean closed, failed, done;

        Picture(ResourceLocation at) {
            file = CompletableFuture.supplyAsync(() -> {
                try (var in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(at).open()) {
                    return grain(NativeImage.read(in));
                } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
            }, Util.backgroundExecutor());
        }

        /** Fine grain on every dot: kept out of the file, where it would cost ten times the size. */
        private static NativeImage grain(NativeImage m) {
            int s = 0x2545F491;
            for (int y = 0; y < m.getHeight(); y++) for (int x = 0; x < m.getWidth(); x++) {
                s ^= s << 13; s ^= s >>> 17; s ^= s << 5;
                int c = m.getPixelRGBA(x, y), d = ((s & 7) + (s >>> 8 & 7)) - 7, k = 256 + d * 2;
                m.setPixelRGBA(x, y, 0xFF000000 | Math.min(255, (c >> 16 & 255) * k >> 8) << 16 | Math.min(255, (c >> 8 & 255) * k >> 8) << 8 | Math.min(255, (c & 255) * k >> 8));
            }
            return m;
        }

        boolean ready() {
            if (done) return true;
            if (!file.isDone() || failed) return false;
            NativeImage m;
            try { m = file.join(); } catch (RuntimeException e) {
                failed = true;
                IndComplex.LOG.error("a skin picture could not be read, drawing flat colours", e);
                return false;
            }
            RenderSystem.assertOnRenderThread();
            int w = m.getWidth(), h = m.getHeight(), levels = Math.max(0, 31 - Integer.numberOfLeadingZeros(Math.min(w, h)) - 3);
            if (row == 0) TextureUtil.prepareImage(getId(), levels, w, h);
            bind();
            int n = Math.min(STRIP, h - row);
            m.upload(0, 0, row, 0, row, w, n, true, false);
            row += n;
            if (row < h) return false;
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic)   // decks are seen almost flat from the side
                GL11.glTexParameterf(GL11.GL_TEXTURE_2D, EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, Math.min(8, GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
            m.close();
            return done = true;
        }

        @Override public void load(ResourceManager rm) {}   // done in ready()

        @Override public void close() {
            if (closed) return;
            closed = true;
            if (!done) file.thenAcceptAsync(NativeImage::close, Minecraft.getInstance());
            releaseId();
        }
    }

    /** As entityCutout, with mip levels and smooth from close by. Shader packs know it by its shader. */
    private static final class Type extends RenderType {
        private Type() { super("", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {}); }

        static RenderType of(ResourceLocation at) {
            return create("indcomplex_skin", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_CUTOUT_SHADER).setTextureState(new RenderStateShard.TextureStateShard(at, true, true)).setTransparencyState(NO_TRANSPARENCY)
                    .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(true));
        }
    }
}
