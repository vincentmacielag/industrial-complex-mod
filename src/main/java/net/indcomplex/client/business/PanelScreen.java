/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.business;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Dark panel screen (430 x 262, centred) in the same look as the Tablet, with click zones and flat buttons. */
abstract class PanelScreen extends Screen {
    static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, BTN_GO = 0xFF1E7B4C, BTN_GO_HI = 0xFF27A064, BTN_BAD = 0xFF7B1E1E, BTN_BAD_HI = 0xFFA02727,
            PANEL = 0xFF121A26, HEAD = 0xFF1B2638, ROW = 0xFF182233;
    static final int W = 430, H = 262;

    record Zone(int x, int y, int w, int h, Runnable r) {}
    final List<Zone> zones = new ArrayList<>();
    int px, py;
    float sc = 1f;      // the panel shrinks to fit small windows / big GUI scales
    String status = ""; long statusAt;

    PanelScreen(String title) { super(Component.literal(title)); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    abstract void back();
    abstract void draw(GuiGraphics g, int mx, int my);

    void say(String s) { status = s; statusAt = System.currentTimeMillis(); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        sc = Math.min(1f, Math.min((width - 4f) / W, (height - 4f) / H));
        int vw = Math.round(width / sc), vh = Math.round(height / sc);
        mx = Math.round(mx / sc); my = Math.round(my / sc);
        px = (vw - W) / 2; py = (vh - H) / 2;
        zones.clear();
        g.pose().pushPose(); g.pose().scale(sc, sc, 1f);
        g.fill(0, 0, vw, vh, 0x88000000);
        g.fill(px - 2, py - 2, px + W + 2, py + H + 2, 0xFF05080D);
        g.fill(px, py, px + W, py + H, PANEL);
        g.fill(px, py, px + W, py + 24, HEAD);
        g.fill(px, py + 24, px + W, py + 25, 0xFF2B3A52);
        draw(g, mx, my);
        if (!status.isEmpty() && System.currentTimeMillis() - statusAt < 6000) {
            int w = font.width(status);
            int sx = px + W / 2 - Math.min(w, W - 20) / 2;
            g.fill(px + 6, py + H - 16, px + W - 6, py + H - 3, 0xFF0B1019);
            g.drawString(font, font.plainSubstrByWidth(status, W - 20), sx, py + H - 13, status.startsWith("!") ? RED : AMBER, false);
        }
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    void text(GuiGraphics g, String s, int x, int y, int color) { g.drawString(font, s, x, y, color, false); }
    void textR(GuiGraphics g, String s, int xr, int y, int color) { g.drawString(font, s, xr - font.width(s), y, color, false); }
    void textC(GuiGraphics g, String s, int cx, int y, int color) { g.drawString(font, s, cx - font.width(s) / 2, y, color, false); }

    void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean on, int base, int hi, Runnable r) {
        boolean over = on && mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, on ? (over ? hi : base) : 0xFF1A2230);
        g.fill(x, y, x + w, y + 1, on ? 0x33FFFFFF : 0x11FFFFFF);
        String l = font.plainSubstrByWidth(label, w - 4);
        g.drawString(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, on ? TEXT : 0xFF566275, false);
        if (on) zones.add(new Zone(x, y, w, h, r));
    }
    void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean on, Runnable r) { button(g, mx, my, x, y, w, h, label, on, BTN, BTN_HI, r); }
    void go(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean on, Runnable r) { button(g, mx, my, x, y, w, h, label, on, BTN_GO, BTN_GO_HI, r); }

    @Override
    public boolean mouseClicked(double rmx, double rmy, int b) {
        double mx = rmx / sc, my = rmy / sc;
        if (b == 0) for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; }
        }
        return super.mouseClicked(mx, my, b);
    }

    @Override
    public boolean keyPressed(int key, int sc, int mod) {
        if (key == 256) { back(); return true; }          // Esc
        return super.keyPressed(key, sc, mod);
    }

    static String money(long v) { return String.format("$%,d", v); }
    static long parse(String s) {
        try { return Long.parseLong(s.replace("$", "").replace(",", "").trim()); } catch (Exception e) { return 0; }
    }
    Minecraft mc() { return Minecraft.getInstance(); }
}
