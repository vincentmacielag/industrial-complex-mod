/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.underworld;

import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Tablet "Underworld" page: the six crime factions, your standing and heat with each, what their fences buy, and the locations you have found. */
public final class UwScreen extends net.indcomplex.client.news.FitScreen {
    private CompoundTag st = new CompoundTag();
    private int sel = 0, scroll;
    private final net.indcomplex.client.news.Scroll bar = new net.indcomplex.client.news.Scroll();
    private record Hit(int x, int y, int w, int h, Runnable r) {}
    private final List<Hit> hits = new ArrayList<>();

    public UwScreen() { super(Component.literal("Underworld")); }
    public void apply(CompoundTag t) { st = t; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { TabletApps.home(); }
    @Override protected boolean click(double mx, double my, int b) {
        for (int i = hits.size() - 1; i >= 0; i--) { Hit h = hits.get(i); if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) { h.r.run(); return true; } }
        return super.click(mx, my, b);
    }
    @Override protected boolean wheel(double mx, double my, double sx, double sy) { scroll = Math.max(0, scroll - (int) (sy * 14)); return true; }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(400, 232);
        hits.clear();
        renderBackground(g, mx, my, pt);
        int pw = Math.min(440, width - 6), ph = Math.min(264, height - 6), px = (width - pw) / 2, py = (height - ph) / 2;
        g.fillGradient(px, py, px + pw, py + ph, 0xFF2A1416, 0xFF0E0A0B);
        g.fill(px, py, px + pw, py + 14, 0xFF0C1016);
        g.drawString(font, "UNDERWORLD", px + 6, py + 3, 0xFFE8B84A, false);
        g.drawString(font, "Back", px + pw - 30, py + 3, 0xFFFFFFFF, false);
        hits.add(new Hit(px + pw - 34, py, 34, 14, this::onClose));
        ListTag fs = st.getList("f", Tag.TAG_COMPOUND);
        if (fs.isEmpty()) { g.drawString(font, "Loading...", px + 8, py + 24, 0xFF8892A0, false); return; }
        sel = Math.max(0, Math.min(fs.size() - 1, sel));
        // left: faction list
        int lx = px + 4, ly = py + 18, lw = 128;
        for (int i = 0; i < fs.size(); i++) {
            CompoundTag f = fs.getCompound(i); int y = ly + i * 30, col = f.getInt("color");
            final int idx = i;
            g.fill(lx, y, lx + lw, y + 27, i == sel ? 0xFF3A2226 : 0xFF1A1214);
            g.fill(lx, y, lx + 3, y + 27, col);
            g.drawString(font, f.getString("glyph") + "  " + f.getString("name"), lx + 6, y + 2, 0xFFFFFFFF, false);
            int s = f.getInt("st");
            g.drawString(font, f.getString("tier") + " " + s, lx + 6, y + 14, s <= -15 ? 0xFFE06060 : s >= 30 ? 0xFF6BD68A : 0xFFB8C4D4, false);
            hits.add(new Hit(lx, y, lw, 27, () -> { sel = idx; scroll = 0; }));
        }
        if (net.indcomplex.fencerun.FenceRun.on()) {   // 0362 fencerun
            int by = ly + 182;
            g.fill(lx, by, lx + lw, by + 16, 0xFF2E7D46);
            g.drawCenteredString(font, "Send courier to sell", lx + lw / 2, by + 4, 0xFFFFFFFF);
            hits.add(new Hit(lx, by, lw, 16, net.indcomplex.client.fencerun.FenceRunScreen::open));
        }
        // right: details
        CompoundTag f = fs.getCompound(sel); int col = f.getInt("color");
        int rx = px + lx - px + lw + 8, rw = px + pw - rx - 4, top = py + 18, bottom = py + ph - 4;
        String job = st.getString("job");
        if (!job.isEmpty()) { g.fill(rx, bottom - 12, rx + rw, bottom, 0xFF3A2A10); g.drawString(font, font.plainSubstrByWidth(job, rw - 4), rx + 2, bottom - 10, 0xFFE8B84A, false); bottom -= 14; }
        clip(g, rx, top, rx + rw, bottom);
        int y = top - scroll;
        g.drawString(font, f.getString("name"), rx, y, col, false); y += 11;
        for (var line : font.split(Component.literal(f.getString("blurb")), rw)) { g.drawString(font, line, rx, y, 0xFFB8C4D4, false); y += 9; }
        y += 3;
        // standing bar -100..100
        int bx = rx, bw = Math.min(rw - 4, 200);
        g.fill(bx, y, bx + bw, y + 8, 0xFF1A1214);
        int mid = bx + bw / 2, s = f.getInt("st"), hx = mid + Math.round(s / 100f * (bw / 2));
        g.fill(Math.min(mid, hx), y, Math.max(mid, hx) + 1, y + 8, s < 0 ? 0xFFB91C1C : 0xFF2E7D46);
        g.fill(mid, y - 1, mid + 1, y + 9, 0xFFFFFFFF);
        y += 11;
        g.drawString(font, "Standing " + s + " (" + f.getString("tier") + ")   Heat on you: " + f.getInt("heat") + "/100", rx, y, 0xFFE6EAF0, false); y += 10;
        y = para(g, "Hostile <= -50, Wary <= -15, Trusted 30+, Made man 70+", rx, y, rw, 0xFF8892A0) + 2;
        y = para(g, "Home: " + join(f.getList("home", Tag.TAG_STRING)), rx, y, rw, 0xFFB8C4D4);
        y = para(g, "Rivals: " + join(f.getList("rivals", Tag.TAG_STRING)), rx, y, rw, 0xFFE06060) + 2;
        y = para(g, "Their fence pays (x base; +30% for rival goods; never their own):", rx, y, rw, 0xFFE8B84A);
        ListTag wn = f.getList("wants", Tag.TAG_STRING);
        for (int i = 0; i < wn.size(); i++) { g.drawString(font, font.plainSubstrByWidth(wn.getString(i), rw - 8), rx + 6, y, 0xFFB8C4D4, false); y += 9; }
        y += 4;
        g.drawString(font, "Locations you have found:", rx, y, 0xFFE8B84A, false); y += 10;
        ListTag ss = st.getList("s", Tag.TAG_COMPOUND); int shown = 0;
        for (int i = 0; i < ss.size(); i++) {
            CompoundTag c = ss.getCompound(i); if (!c.getString("f").equals(f.getString("id"))) continue; shown++;
            g.fill(rx, y + 1, rx + 4, y + 8, col);
            g.drawString(font, font.plainSubstrByWidth(c.getString("n") + "  " + c.getInt("x") + ", " + c.getInt("z"), rw - 10), rx + 8, y, 0xFFFFFFFF, false); y += 9;
            g.drawString(font, c.getString("status"), rx + 8, y, 0xFF8892A0, false); y += 10;
        }
        if (shown == 0) { y = para(g, "None yet. Listen for rumours, ask fences, or find one.", rx + 6, y, rw - 6, 0xFF8892A0); }
        g.disableScissor();
        bar.off = scroll; scroll = bar.set(y + scroll - top, bottom - top); bar.bar(g, rx + rw - 1, top, bottom - top);
    }
    private int para(GuiGraphics g, String text, int x, int y, int w, int col) {
        for (var line : font.split(Component.literal(text), w)) { g.drawString(font, line, x, y, col, false); y += 9; }
        return y + 1;
    }
    private static String join(ListTag l) { StringBuilder b = new StringBuilder(); for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(", "); b.append(l.getString(i)); } return b.toString(); }
}
