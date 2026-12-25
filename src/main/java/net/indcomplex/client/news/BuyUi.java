/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.news;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The look and the buttons the buying screens share: flat buttons with a click list, text that is cut or wrapped to its
 * room, and "first press asks, second press pays" that a double click or a refresh cannot get around.
 */
public final class BuyUi {
    public static final int BG = 0xFF11151B, PANEL = 0xFF1A2029, EDGE = 0xFF3A4452, TXT = 0xFFE6EBF2, DIM = 0xFF9AA4B0,
            ACC = 0xFF38BDF8, GOOD = 0xFF7BE07B, BAD = 0xFFFF8080, WARN = 0xFFFFB46B, BTN = 0xFF2A3342, BTN_HI = 0xFF3B4A60,
            OFF = 0xFF222731, PAY = 0xFF2F6B3A, PAY_HI = 0xFF3D8A4B;
    /** the shortest time between asking and paying, and the longest a press stays blocked without an answer */
    private static final long ASK_MS = 400, BUSY_MS = 4000;

    private record Hit(int x, int y, int w, int h, Runnable run) {}
    private final List<Hit> hits = new ArrayList<>();
    private String armed = "";
    private long armedAt, armedAmount, busyUntil;
    /** where the list is cut off: buttons outside it cannot be pressed */
    private int clipTop = Integer.MIN_VALUE, clipBottom = Integer.MAX_VALUE;

    public void frame() { hits.clear(); unclip(); }
    public void clip(int top, int bottom) { clipTop = top; clipBottom = bottom; }
    public void unclip() { clipTop = Integer.MIN_VALUE; clipBottom = Integer.MAX_VALUE; }

    public boolean click(double mx, double my) {
        for (Hit h : List.copyOf(hits))
            if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) { h.run.run(); return true; }
        return false;
    }

    public void button(GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean on, int color, int mx, int my, Runnable run) {
        boolean hov = on && mx >= x && mx < x + w && my >= y && my < y + h && my >= clipTop && my < clipBottom;
        boolean pay = color == PAY;
        g.fill(x, y, x + w, y + h, !on ? OFF : pay ? hov ? PAY_HI : PAY : hov ? BTN_HI : BTN);
        g.fill(x, y, x + w, y + 1, 0x22FFFFFF);
        String s = cut(font, label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2 + 1, !on ? 0xFF6C7480 : pay ? TXT : color, false);
        int top = Math.max(y, clipTop), bottom = Math.min(y + h, clipBottom);
        if (on && bottom > top) hits.add(new Hit(x, top, w, bottom - top, run));
    }

    /** A button that spends money: "Buy" asks "Pay $x?", the next press pays. key names the thing; a changed price asks again. */
    public void buy(GuiGraphics g, Font font, int x, int y, int w, int h, String label, String key, long price, boolean on, int mx, int my, Runnable pay) {
        boolean asked = on && asked(key, price);
        button(g, font, x, y, w, h, asked ? "Pay " + net.indcomplex.economy.Money.fmt(price) + "?" : label, on, asked ? PAY : TXT, mx, my,
                () -> { if (press(key, price)) pay.run(); });
    }

    public boolean asked(String key, long price) { return armed.equals(key) && armedAmount == price; }

    /** True = pay now. */
    public boolean press(String key, long price) {
        long now = System.currentTimeMillis();
        if (now < busyUntil) return false;
        if (!asked(key, price)) { armed = key; armedAmount = price; armedAt = now; return false; }
        if (now - armedAt < ASK_MS) return false;
        armed = "";
        busyUntil = now + BUSY_MS;
        return true;
    }

    /** The server answered: the next purchase may start. */
    public void answered() { busyUntil = 0; }
    public void forget() { armed = ""; }

    public static String cut(Font font, String s, int w) {
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("..")) + "..";
    }

    public static List<String> wrap(Font font, String s, int w) {
        List<String> out = new ArrayList<>();
        for (var l : font.getSplitter().splitLines(Component.literal(s), Math.max(20, w), net.minecraft.network.chat.Style.EMPTY)) out.add(l.getString());
        return out;
    }

    /** At most this many lines; returns the height used. */
    public static int text(GuiGraphics g, Font font, String s, int x, int y, int w, int most, int color) {
        List<String> l = wrap(font, s, w);
        for (int i = 0; i < Math.min(most, l.size()); i++)
            g.drawString(font, i == most - 1 && l.size() > most ? cut(font, l.get(i) + " " + l.get(i + 1), w) : l.get(i), x, y + i * 9, color, false);
        return Math.min(most, l.size()) * 9;
    }
}
