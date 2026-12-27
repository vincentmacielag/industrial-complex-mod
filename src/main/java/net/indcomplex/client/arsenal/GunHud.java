/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.arsenal;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.indcomplex.IndComplex;
import net.indcomplex.arsenal.Attach;
import net.indcomplex.core.Reg;
import net.indcomplex.defense.GunItem;
import net.indcomplex.defense.GunType;
import net.indcomplex.defense.Gunplay;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Magazine HUD, custom crosshair, hit marker, scope / sight overlays. */
@EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
public final class GunHud {
    private GunHud() {}

    private static ResourceLocation SCOPE_TEX, RING_TEX;
    private static void init() {
        if (SCOPE_TEX != null) return;
        Minecraft mc = Minecraft.getInstance();
        NativeImage im = new NativeImage(256, 256, true);
        for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) {
            float dx = (x - 127.5f) / 128f, dy = (y - 127.5f) / 128f;
            float r = (float) Math.sqrt(dx * dx + dy * dy);
            float a;
            if (r < 0.62f) a = 0;
            else if (r < 0.90f) a = 0.62f * ((r - 0.62f) / 0.28f) * ((r - 0.62f) / 0.28f);
            else if (r < 0.915f) a = 0.62f + 0.38f * ((r - 0.90f) / 0.015f);
            else a = 1f;
            if (r > 0.915f && r < 0.935f) a = 1f;
            int ia = Mth.clamp((int) (a * 255), 0, 255);
            im.setPixelRGBA(x, y, (ia << 24));
        }
        SCOPE_TEX = Reg.id("gen/scope");
        mc.getTextureManager().register(SCOPE_TEX, new DynamicTexture(im));
        NativeImage ring = new NativeImage(64, 64, true);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
            float dx = (x - 31.5f) / 32f, dy = (y - 31.5f) / 32f;
            float r = (float) Math.sqrt(dx * dx + dy * dy);
            float a = (r > 0.74f && r < 0.92f) ? 1f - Math.abs(r - 0.83f) / 0.09f : 0f;
            int ia = Mth.clamp((int) (a * 230), 0, 255);
            ring.setPixelRGBA(x, y, (ia << 24) | 0x40FF60);   // ABGR: green-ish
        }
        RING_TEX = Reg.id("gen/ring");
        mc.getTextureManager().register(RING_TEX, new DynamicTexture(ring));
    }

    @SubscribeEvent
    public static void noVanillaCrosshair(RenderGuiLayerEvent.Pre e) {
        if (e.getName().equals(VanillaGuiLayers.CROSSHAIR) && GunClient.holding()) e.setCanceled(true);
    }

    public static void render(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean hidden = mc.options.hideGui;
        ItemStack st = mc.player.getMainHandItem();
        GunGeo.Geo geo = GunClient.geoOf(st);
        if (geo == null) return;
        init();
        float pt = dt.getGameTimeDeltaPartialTick(false);
        float ads = GunClient.adsAmount(pt);
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        float zoom = GunClient.zoomOf(st);
        boolean scoped = zoom >= 3.9f;
        Attach at = Attach.of(st);

        // ---- scope overlay
        if (scoped && ads > 0.55f) {
            float a = Mth.clamp((ads - 0.55f) / 0.4f, 0, 1);
            int size = Math.min(w, h);
            int x0 = cx - size / 2, y0 = cy - size / 2;
            int blk = ((int) (a * 255) << 24);
            RenderSystem.enableBlend();
            g.setColor(1, 1, 1, a);
            g.blit(SCOPE_TEX, x0, y0, size, size, 0, 0, 256, 256, 256, 256);
            g.setColor(1, 1, 1, 1);
            if (x0 > 0) { g.fill(0, 0, x0, h, blk); g.fill(x0 + size, 0, w, h, blk); }
            if (y0 > 0) { g.fill(0, 0, w, y0, blk); g.fill(0, y0 + size, w, h, blk); }
            // reticle: duplex crosshair + mil dots
            int c = ((int) (a * 235) << 24);
            int R = (int) (size * 0.42f), gap = Math.max(3, size / 90), thick = Math.max(1, size / 380);
            g.fill(cx - R, cy - thick / 2, cx - gap * 5, cy + (thick + 1) / 2, c);
            g.fill(cx + gap * 5, cy - thick / 2, cx + R, cy + (thick + 1) / 2, c);
            g.fill(cx - thick / 2, cy + gap * 5, cx + (thick + 1) / 2, cy + R, c);
            g.fill(cx - thick / 2, cy - R, cx + (thick + 1) / 2, cy - gap * 5, c);
            int tk = thick * 3;
            g.fill(cx - R, cy - tk / 2, cx - R * 2 / 3, cy + (tk + 1) / 2, c);
            g.fill(cx + R * 2 / 3, cy - tk / 2, cx + R, cy + (tk + 1) / 2, c);
            g.fill(cx - tk / 2, cy + R * 2 / 3, cx + (tk + 1) / 2, cy + R, c);
            for (int i = 1; i <= 4; i++) {
                int d = i * gap * 5 / 2 + gap * 5;
                int ds = Math.max(1, thick);
                g.fill(cx + d - ds, cy + thick + 1, cx + d + ds, cy + thick + 1 + ds * 2, c);
                g.fill(cx - d - ds, cy + thick + 1, cx - d + ds, cy + thick + 1 + ds * 2, c);
                g.fill(cx - ds, cy + d, cx + ds, cy + d + ds * 2, c);
            }
            g.fill(cx - 1, cy - 1, cx + 1, cy + 1, ((int) (a * 255) << 24) | 0xFF2010);
            RenderSystem.disableBlend();
        } else if (ads > 0.5f && !scoped) {
            // red dot / holo reticle drawn in the sight window
            float a = Mth.clamp((ads - 0.5f) / 0.5f, 0, 1);
            int ia = (int) (a * 255);
            if (at.optic().equals("holo_sight")) {
                RenderSystem.enableBlend();
                g.setColor(1, 1, 1, a);
                g.blit(RING_TEX, cx - 12, cy - 12, 24, 24, 0, 0, 64, 64, 64, 64);
                g.setColor(1, 1, 1, 1);
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, (ia << 24) | 0x40FF60);
                RenderSystem.disableBlend();
            } else if (at.optic().equals("red_dot_sight")) {
                g.fill(cx - 4, cy - 4, cx + 4, cy + 4, ((int) (a * 60) << 24) | 0xFF2020);
                g.fill(cx - 2, cy - 2, cx + 2, cy + 2, (ia << 24) | 0xFF3030);
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, (ia << 24) | 0xFFC0C0);
            }
            // light vignette while aiming
            int v = (int) (a * 40);
            g.fillGradient(0, 0, w, h / 5, (v << 24), 0);
            g.fillGradient(0, h - h / 5, w, h, 0, (v << 24));
        }

        // ---- crosshair
        if (hidden) { /* F1: no crosshair */ } else if (ads < 0.5f || geo.rocket() || GunSize.of(geo.id()).low()) {
            float spread = geo.rocket() ? 8 : 3 + GunClient.spreadFx * 9 + GunClient.kick * 3;
            if (at.under().equals("laser_module")) spread *= 0.7f;
            int gp = Math.round(spread), len = 5;
            int col = 0xE0FFFFFF, sh = 0x90000000;
            for (int[] o : new int[][]{{gp, -1, len, 2}, {-gp - len, -1, len, 2}, {-1, gp, 2, len}, {-1, -gp - len, 2, len}}) {
                g.fill(cx + o[0] - 1, cy + o[1] - 1, cx + o[0] + o[2] + 1, cy + o[1] + o[3] + 1, sh);
            }
            for (int[] o : new int[][]{{gp, -1, len, 2}, {-gp - len, -1, len, 2}, {-1, gp, 2, len}, {-1, -gp - len, 2, len}}) {
                g.fill(cx + o[0], cy + o[1], cx + o[0] + o[2], cy + o[1] + o[3], col);
            }
            g.fill(cx, cy, cx + 1, cy + 1, 0xFFFFFFFF);
        } else if (!scoped && !geo.rocket()) {
            g.fill(cx, cy, cx + 1, cy + 1, 0x70FFFFFF);
        }

        // ---- hit marker
        if (!hidden && GunClient.hitTicks > 0) {
            float a = GunClient.hitTicks / 7f;
            int col = ((int) (a * 255) << 24) | (GunClient.hitKill ? 0xFF3030 : GunClient.hitHead ? 0xFFD040 : 0xFFFFFF);
            for (int k = 3; k <= 8; k++) for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) g.fill(cx + sx * k, cy + sy * k, cx + sx * k + 1, cy + sy * k + 1, col);
        }

        if (hidden) return;
        // ---- ammo HUD (bottom right)
        Font f = mc.font;
        int base = h - 14;
        String name = st.getHoverName().getString();
        int mag = 0, cap = 0; String reserve = "";
        if (st.getItem() instanceof GunItem gi) {
            mag = GunItem.mag(st); cap = GunItem.capacity(st);
            reserve = mc.player.getAbilities().instabuild ? "\u221E" : String.valueOf(Gunplay.countAmmo(mc.player, gi.gun));
        } else {
            int n = 0;
            for (ItemStack s : mc.player.getInventory().items) if (s.is(net.indcomplex.defense.DefItems.RPG_ROCKET.get())) n += s.getCount();
            mag = (GunClient.reloadTotal > 0 ? 0 : 1); cap = 1; reserve = mc.player.getAbilities().instabuild ? "\u221E" : String.valueOf(n);
        }
        boolean low = cap > 0 && mag * 4 <= cap;
        g.pose().pushPose();
        String right = " / " + reserve;
        int rx = w - 10 - f.width(right);   // spare rounds at the edge, the magazine count left of them
        g.pose().translate(rx + 1, base - 22, 0);
        g.pose().scale(2.5f, 2.5f, 1);
        String ms = String.valueOf(mag);
        g.drawString(f, ms, -f.width(ms), 0, low ? 0xFFFF5040 : 0xFFFFFFFF, true);
        g.pose().popPose();
        g.drawString(f, right, rx, base - 11, 0xFFB0B8C0, true);
        g.drawString(f, name, w - 18 - f.width(name) + 4, base - 38, 0xFFE8C040, true);
        String info = (st.getItem() instanceof GunItem gi2 ? (gi2.gun.auto ? "AUTO" : gi2.gun.boltAction() ? "BOLT" : gi2.gun.pump() ? "PUMP" : "SEMI") : "LAUNCHER");
        if (!at.suppressed()) info += ""; else info += "  SUPP";
        g.drawString(f, info, w - 18 - f.width(info) + 4, base - 50, 0xFF8090A0, true);
        // reload bar
        if (GunClient.reloadTotal > 0) {
            float r = Mth.clamp((GunClient.reloadAge + pt) / GunClient.reloadTotal, 0, 1);
            int bw = 90, bx = w - 18 - bw + 4;
            g.fill(bx - 1, base + 1, bx + bw + 1, base + 6, 0xA0000000);
            g.fill(bx, base + 2, bx + (int) (bw * r), base + 5, 0xFFE8C040);
            g.drawString(f, "RELOADING", bx, base - 8 + 12, 0xFFE8C040, true);
        }
    }
}
