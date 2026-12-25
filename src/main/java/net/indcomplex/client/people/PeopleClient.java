/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.people;

import com.mojang.blaze3d.platform.NativeImage;
import net.indcomplex.IndComplex;
import net.indcomplex.people.People;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Client: puts a person's skin together from a base person + a job outfit, caches the result (LRU). */
public final class PeopleClient {
    private PeopleClient() {}
    private static final int MAX = 360;
    private static final Map<String, ResourceLocation> CACHE = new LinkedHashMap<>(64, .75f, true);
    private static final Map<String, NativeImage> SRC = new java.util.HashMap<>();

    private static ResourceLocation rl(String p) { return ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, p); }

    /** Texture for any dressed person. */
    public static ResourceLocation tex(Entity e) {
        String region = People.regionOf(e), job = People.jobOf(e);
        String[] k = People.pick(e.getUUID(), region, job);
        return get(k[0], k[1], k[2]);
    }

    public static ResourceLocation get(String set, String nn, String outfit) {
        String base = "textures/entity/people/base/" + set + "_" + nn + ".png";
        if (outfit.equals("civilian")) return rl(base);
        String key = set + "_" + nn + "+" + outfit;
        ResourceLocation have = CACHE.get(key);
        if (have != null) return have;
        try {
            NativeImage b = src(base), o = src("textures/entity/people/outfit/" + outfit + ".png");
            if (b == null || o == null) return rl(base);
            NativeImage out = compose(b, o);
            ResourceLocation id = rl("people_dyn/" + key.toLowerCase().replaceAll("[^a-z0-9_+./-]", "_").replace('+', '/'));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(out));
            CACHE.put(key, id);
            if (CACHE.size() > MAX) {
                var it = CACHE.entrySet().iterator();
                var old = it.next(); it.remove();
                Minecraft.getInstance().getTextureManager().release(old.getValue());
            }
            return id;
        } catch (Exception ex) {
            IndComplex.LOG.warn("people texture {} failed: {}", key, ex.toString());
            return rl(base);
        }
    }

    private static NativeImage src(String path) throws Exception {
        NativeImage have = SRC.get(path);
        if (have != null) return have;
        var res = Minecraft.getInstance().getResourceManager().getResource(rl(path));
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().open()) { NativeImage n = NativeImage.read(in); SRC.put(path, n); return n; }
    }

    static NativeImage compose(NativeImage b, NativeImage o) {
        NativeImage out = new NativeImage(NativeImage.Format.RGBA, 64, 64, true);
        int tone = b.getPixelRGBA(11, 10);
        boolean hat = false;
        for (int y = 0; y < 16 && !hat; y++) for (int x = 32; x < 64; x++) if ((o.getPixelRGBA(x, y) >>> 24) > 0) { hat = true; break; }
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
            int p;
            if (y >= 16) p = o.getPixelRGBA(x, y);
            else if (x >= 32) p = hat ? o.getPixelRGBA(x, y) : b.getPixelRGBA(x, y);
            else { p = b.getPixelRGBA(x, y); int q = o.getPixelRGBA(x, y); if ((q >>> 24) > 0) p = q; }
            int a = p >>> 24, bl = (p >> 16) & 255, g = (p >> 8) & 255, r = p & 255;
            if (a > 0 && r > 120 && g < 20 && Math.abs(r - bl) < 12) {       // skin mark: skin tone shaded like the mark
                float f = r / 255f;
                int tr = tone & 255, tg = (tone >> 8) & 255, tb = (tone >> 16) & 255;
                p = (a << 24) | (Math.min(255, (int) (tb * f)) << 16) | (Math.min(255, (int) (tg * f)) << 8) | Math.min(255, (int) (tr * f));
            }
            out.setPixelRGBA(x, y, p);
        }
        return out;
    }
}
