/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.haul;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.economy.Money;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Hauling: your load on top with Load / Unload, the offers below. All texts come ready from the server. */
public class HaulScreen extends FitScreen {
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, GO = 0xFF1E7B4C, GO_HI = 0xFF27A064, CARD = 0xFF141B27;
    private record Zone(int x, int y, int w, int h, Runnable r) {}

    private final boolean viaTablet;
    private final List<Zone> zones = new ArrayList<>();
    private final Scroll list = new Scroll();
    private CompoundTag st = new CompoundTag();
    private String msg = "";
    private boolean msgOk = true, sureAbandon;
    private long msgAt;
    private int live;

    public HaulScreen(boolean viaTablet) { super(Component.literal("Hauling")); this.viaTablet = viaTablet; }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    public void apply(CompoundTag t) {
        st = t;
        if (!t.getString("msg").isEmpty()) { msg = t.getString("msg"); msgOk = t.getBoolean("ok"); msgAt = System.currentTimeMillis(); }
    }

    @Override public void tick() { if (++live >= 40) { live = 0; HaulClient.send("refresh", 0); } }

    @Override public boolean keyPressed(int key, int sc, int mod) {
        if (key == 256 && viaTablet) { TabletApps.home(); return true; }
        return super.keyPressed(key, sc, mod);
    }
    @Override protected boolean click(double mx, double my, int button) {
        for (int i = zones.size() - 1; i >= 0; i--) { Zone z = zones.get(i); if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; } }
        return super.click(mx, my, button);
    }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) { list.wheel(dy, 1); return true; }

    private void txt(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }
    private String clip(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("...")) + "..."; }
    private int wrapped(GuiGraphics g, String s, int x, int y, int w, int c) {
        for (FormattedCharSequence l : font.split(Component.literal(s), w)) { g.drawString(font, l, x, y, c, false); y += 10; }
        return y;
    }
    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, String label, boolean go, Runnable r) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + 14;
        g.fill(x, y, x + w, y + 14, go ? (hov ? GO_HI : GO) : (hov ? BTN_HI : BTN));
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + 3, TEXT, false);
        zones.add(new Zone(x, y, w, 14, r));
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        zones.clear();
        fit(400, 232);
        g.fill(0, 0, width, height, 0xAA000000);
        int pw = Math.min(width - 14, 440), ph = Math.min(height - 14, 270), px = (width - pw) / 2, py = (height - ph) / 2;
        g.fill(px - 4, py - 4, px + pw + 4, py + ph + 4, 0xFF080A0E);
        g.fill(px, py, px + pw, py + ph, 0xFF0F141D);
        txt(g, "Hauling", px + 6, py + 4, AMBER);
        String bal = "Balance " + Money.fmt(st.getLong("bal"));
        txt(g, bal, px + pw - font.width(bal) - (viaTablet ? 54 : 8), py + 4, TEXT);
        if (viaTablet) button(g, mx, my, px + pw - 48, py + 1, 44, "Home", false, TabletApps::home);
        button(g, mx, my, px + 60, py + 1, 74, HaulClient.showLine ? "Arrow: on" : "Arrow: off", false, () -> HaulClient.showLine = !HaulClient.showLine);
        int x = px + 8, w = pw - 16, y = py + 20;

        if (!msg.isEmpty() && System.currentTimeMillis() - msgAt < 8000) y = wrapped(g, msg, x, y, w, msgOk ? GREEN : RED) + 3;

        if (st.contains("job")) {
            CompoundTag j = st.getCompound("job");
            y = wrapped(g, j.getString("title"), x, y, w, AMBER) + 1;
            for (Tag l : j.getList("lines", Tag.TAG_STRING)) y = wrapped(g, l.getAsString(), x, y, w, TEXT);
            y += 3;
            boolean loaded = j.getBoolean("loaded");
            button(g, mx, my, x, y, 80, loaded ? "Unload" : "Load", true, () -> HaulClient.send(loaded ? "unload" : "load", 0));
            if (loaded && j.getBoolean("mine")) button(g, mx, my, x + 86, y, 96, "Reclaim cargo", false, () -> HaulClient.send("reclaim", 0));
            if (j.getBoolean("mine")) button(g, mx, my, x + w - 130, y, 130, sureAbandon ? "Yes, lose the deposit" : "Abandon load", false, () -> {
                if (sureAbandon) HaulClient.send("abandon", 0);
                sureAbandon = !sureAbandon;
            });
            y += 18;
            if (loaded && j.getBoolean("mine")) y = wrapped(g, "Reclaim: if the truck is lost or stuck, the cargo goes back to the pickup yard and the pay drops to three quarters.", x, y, w, DIM);
            y += 2;
        } else if (!st.getString("last").isEmpty()) y = wrapped(g, st.getString("last"), x, y, w, DIM) + 3;

        if (!st.getString("note").isEmpty()) y = wrapped(g, st.getString("note"), x, y, w, DIM) + 2;
        ListTag offers = st.getList("offers", Tag.TAG_COMPOUND);
        boolean free = !(st.contains("job") && st.getCompound("job").getBoolean("mine"));
        if (!offers.isEmpty()) { txt(g, free ? "Loads on offer, nearest first (scroll)" : "Finish your load to take the next one", x, y, DIM); y += 11; }
        int rows = Math.max(0, (py + ph - 4 - y) / 34), first = list.set(offers.size(), rows);
        for (int i = first; i < Math.min(offers.size(), first + rows); i++) {
            CompoundTag o = offers.getCompound(i);
            g.fill(x, y, x + w - 6, y + 32, CARD);
            int tw = w - 6 - (free ? 62 : 8);
            txt(g, clip(o.getString("title"), tw), x + 3, y + 2, TEXT);
            txt(g, clip(o.getString("from"), tw), x + 3, y + 12, DIM);
            txt(g, clip(o.getString("to"), tw), x + 3, y + 22, DIM);
            int id = o.getInt("id");
            if (free) button(g, mx, my, x + w - 62, y + 9, 52, "Accept", true, () -> HaulClient.send("accept", id));
            y += 34;
        }
        if (rows > 0) list.bar(g, x + w - 3, y - 34 * Math.min(rows, offers.size()), 34 * Math.min(rows, offers.size()));
    }
}
