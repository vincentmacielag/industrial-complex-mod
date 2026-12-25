/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.ship;

import net.indcomplex.economy.Money;
import net.indcomplex.ship.TravelNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Ticket counter: pick a destination, see the price and who travels with you, buy. Same dark look as the Tablet pages. */
public class TravelScreen extends Screen {
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, GO = 0xFF1E7B4C, GO_HI = 0xFF27A064, CARD = 0xFF141B27, CARD_SEL = 0xFF22324A;
    private record Zone(int x, int y, int w, int h, Runnable r) {}

    private final List<Zone> zones = new ArrayList<>();
    private CompoundTag st;
    private long sel = Long.MIN_VALUE;
    private int scroll;
    private String msg = ""; private long msgAt;

    private TravelScreen(CompoundTag t) { super(Component.literal("Tickets")); st = t; }

    public static void show(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (t.getBoolean("close")) { if (mc.screen instanceof TravelScreen) mc.setScreen(null); return; }
        if (mc.screen instanceof TravelScreen s) { s.st = t; if (!t.getString("msg").isEmpty()) { s.msg = t.getString("msg"); s.msgAt = System.currentTimeMillis(); } return; }
        if (t.getBoolean("open")) mc.setScreen(new TravelScreen(t));
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        for (int i = zones.size() - 1; i >= 0; i--) { Zone z = zones.get(i); if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; } }
        return super.mouseClicked(mx, my, button);
    }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { scroll = Math.max(0, scroll - (int) Math.signum(sy)); return true; }

    private void txt(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }
    private void txtR(GuiGraphics g, String s, int xr, int y, int c) { g.drawString(font, s, xr - font.width(s), y, c, false); }
    private String clip(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("...")) + "..."; }
    private boolean in(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        zones.clear();
        g.fill(0, 0, width, height, 0xAA000000);
        int pw = Math.min(width - 14, 430), ph = Math.min(height - 14, 262);
        int px = (width - pw) / 2, py = (height - ph) / 2;
        g.fill(px - 5, py - 5, px + pw + 5, py + ph + 5, 0xFF2B3446);
        g.fill(px - 4, py - 4, px + pw + 4, py + ph + 4, 0xFF080A0E);
        g.fill(px, py, px + pw, py + ph, 0xFF0F141D);
        g.fill(px, py, px + pw, py + 14, 0xFF0C1016);
        boolean air = st.getBoolean("air");
        txt(g, (air ? "Flights" : "Ferry") + " from " + st.getString("name"), px + 6, py + 3, AMBER);
        txtR(g, "Balance " + Money.fmt(st.getLong("bal")), px + pw - 6, py + 3, TEXT);

        ListTag d = st.getList("dests", Tag.TAG_COMPOUND);
        int party = Math.max(1, st.getInt("party"));
        txt(g, "Where to?", px + 6, py + 20, DIM);
        txtR(g, "Distance", px + pw - 66, py + 20, DIM); txtR(g, party > 1 ? "Price x" + party : "Price", px + pw - 8, py + 20, DIM);
        int rows = Math.max(1, (ph - 100) / 20);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, d.size() - rows)));
        int y = py + 32;
        CompoundTag chosen = null;
        for (int i = scroll; i < d.size() && i < scroll + rows; i++) {
            CompoundTag c = d.getCompound(i);
            boolean isSel = c.getLong("id") == sel;
            if (isSel) chosen = c;
            boolean hov = in(mx, my, px + 6, y, pw - 12, 18);
            g.fill(px + 6, y, px + pw - 6, y + 18, isSel ? CARD_SEL : hov ? 0xFF1B2638 : CARD);
            g.fill(px + 6, y, px + 8, y + 18, air ? 0xFF60A5FA : 0xFF34D399);
            txt(g, clip(c.getString("n"), pw - 190), px + 12, y + 5, TEXT);
            txtR(g, c.getInt("dist") + " blocks", px + pw - 66, y + 5, DIM);
            txtR(g, Money.fmt((long) c.getInt("price") * party), px + pw - 12, y + 5, GREEN);
            long id = c.getLong("id");
            zones.add(new Zone(px + 6, y, pw - 12, 18, () -> sel = id));
            y += 20;
        }
        if (d.isEmpty()) txt(g, "No other " + (air ? "airfield" : "harbour") + " is known yet.", px + 12, py + 40, DIM);
        if (d.size() > rows) txt(g, (scroll + 1) + "-" + Math.min(d.size(), scroll + rows) + " of " + d.size() + " (mouse wheel)", px + 6, py + ph - 64, DIM);

        // party, note
        String with = st.getString("with");
        txt(g, clip(party > 1 ? "Travelling together: you, " + with : "Travelling: just you", pw - 12), px + 6, py + ph - 52, TEXT);
        var note = font.split(net.minecraft.network.chat.Component.literal(st.getString("note")), pw - 12);   // up to two lines above the buttons
        for (int i = 0; i < Math.min(2, note.size()); i++) g.drawString(font, note.get(i), px + 6, py + ph - 41 + i * 10, DIM, false);
        if (!msg.isEmpty() && System.currentTimeMillis() - msgAt < 9000) txt(g, clip(msg, pw - 140), px + 6, py + ph - 17, RED);
        // buttons
        final CompoundTag fc = chosen;
        long total = chosen == null ? 0 : (long) chosen.getInt("price") * party;
        boolean can = chosen != null && !(air && st.getBoolean("veh"));
        int bx = px + pw - 130, by = py + ph - 20;
        boolean hov = can && in(mx, my, bx, by, 124, 14);
        g.fill(bx, by, bx + 124, by + 14, !can ? 0xFF1B222E : hov ? GO_HI : GO);
        String lab = chosen == null ? "Pick a destination" : "Buy " + Money.fmt(total);
        g.drawString(font, lab, bx + (124 - font.width(lab)) / 2, by + 3, can ? TEXT : 0xFF566176, false);
        if (can) zones.add(new Zone(bx, by, 124, 14, () -> PacketDistributor.sendToServer(new TravelNet.Go(st.getLong("pos"), fc.getLong("id")))));
        hov = in(mx, my, px + pw - 190, by, 52, 14);
        g.fill(px + pw - 190, by, px + pw - 138, by + 14, hov ? BTN_HI : BTN);
        g.drawString(font, "Close", px + pw - 190 + (52 - font.width("Close")) / 2, by + 3, TEXT, false);
        zones.add(new Zone(px + pw - 190, by, 52, 14, () -> Minecraft.getInstance().setScreen(null)));
    }
}
