/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.indcomplex.core.Reg;

/** A small CPU-painted image shown in a GUI box (toolpath / result previews). */
final class PreviewTex {
    private static int counter;
    final int w, h;
    final int[] px;                // ARGB
    private final DynamicTexture tex;
    private final ResourceLocation id;

    PreviewTex(int w, int h) {
        this.w = Math.max(4, w); this.h = Math.max(4, h);
        px = new int[this.w * this.h];
        tex = new DynamicTexture(this.w, this.h, true);
        id = Reg.id("cnc_preview_" + (counter++));
        Minecraft.getInstance().getTextureManager().register(id, tex);
    }

    void clear(int argb) { java.util.Arrays.fill(px, argb); }
    void set(int x, int y, int argb) { if (x >= 0 && y >= 0 && x < w && y < h) px[y * w + x] = argb; }
    void rect(int x0, int y0, int x1, int y1, int argb) {
        for (int y = Math.max(0, y0); y < Math.min(h, y1); y++) for (int x = Math.max(0, x0); x < Math.min(w, x1); x++) px[y * w + x] = argb;
    }
    void line(double x0, double y0, double x1, double y1, int argb, int thick) {
        int n = (int) Math.max(1, Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))));
        for (int i = 0; i <= n; i++) {
            int x = (int) Math.round(x0 + (x1 - x0) * i / n), y = (int) Math.round(y0 + (y1 - y0) * i / n);
            for (int a = 0; a < thick; a++) for (int b = 0; b < thick; b++) set(x + a, y + b, argb);
        }
    }

    void upload() {
        NativeImage img = tex.getPixels();
        if (img == null) return;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int c = px[y * w + x];
            int abgr = (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16);
            img.setPixelRGBA(x, y, abgr);
        }
        tex.upload();
    }

    void draw(GuiGraphics g, int x, int y, int bw, int bh) { g.blit(id, x, y, bw, bh, 0f, 0f, w, h, w, h); }

    void close() { Minecraft.getInstance().getTextureManager().release(id); }
}
