/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.fencerun;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.fencerun.FenceRun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.Set;

/** 0362 fencerun: the list of goods, the sum, and the send button. Every number is checked again on the server. */
public final class FenceRunScreen extends FitScreen {
    private CompoundTag st = new CompoundTag();
    private final Set<String> off = new HashSet<>();
    private final Scroll bar = new Scroll();
    private int scroll;
    private int listTop, listBottom, rowX, rowW, sendX, sendY, backX, backY;
    private long get;
    private boolean can, waiting;   // waiting: pressed, no answer yet, so a double click sends once

    public FenceRunScreen() { super(Component.literal("Send courier to sell")); }

    public static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof FenceRunScreen)) mc.setScreen(new FenceRunScreen());
        if (mc.screen instanceof FenceRunScreen s) { s.st = t; s.waiting = false; }
    }

    public static void open() {
        CompoundTag t = new CompoundTag();
        t.putString("a", "open");
        PacketDistributor.sendToServer(new FenceRun.Act(t));
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { TabletApps.home(); }
    @Override protected boolean wheel(double mx, double my, double sx, double sy) { scroll = Math.max(0, scroll - (int) (sy * 20)); return true; }

    @Override protected boolean click(double mx, double my, int b) {
        if (mx >= backX && mx < backX + 34 && my >= backY && my < backY + 14) { onClose(); return true; }
        if (can && mx >= sendX && mx < sendX + 90 && my >= sendY && my < sendY + 16) { send(); return true; }
        if (mx >= rowX && mx < rowX + rowW && my >= listTop && my < listBottom) {
            ListTag l = st.getList("l", Tag.TAG_COMPOUND);
            int i = (int) (my - listTop + scroll) / 20;
            if (i < l.size()) { String k = l.getCompound(i).getString("k"); if (!off.remove(k)) off.add(k); return true; }
        }
        return super.click(mx, my, b);
    }

    private void send() {
        ListTag keys = new ListTag();
        ListTag l = st.getList("l", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (!off.contains(l.getCompound(i).getString("k"))) keys.add(StringTag.valueOf(l.getCompound(i).getString("k")));
        CompoundTag t = new CompoundTag();
        t.putString("a", "send"); t.put("k", keys); t.putLong("get", get);
        PacketDistributor.sendToServer(new FenceRun.Act(t));
        can = false;
        waiting = true;
    }

    private static String money(long v) { return "$" + String.format("%,d", v); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(400, 232);
        renderBackground(g, mx, my, pt);
        int pw = Math.min(420, width - 6), ph = Math.min(264, height - 6), px = (width - pw) / 2, py = (height - ph) / 2;
        g.fillGradient(px, py, px + pw, py + ph, 0xFF2A1416, 0xFF0E0A0B);
        g.fill(px, py, px + pw, py + 14, 0xFF0C1016);
        g.drawString(font, "SEND COURIER TO SELL", px + 6, py + 3, 0xFFE8B84A, false);
        backX = px + pw - 34; backY = py;
        g.drawString(font, "Back", px + pw - 30, py + 3, 0xFFFFFFFF, false);
        int x = px + 6, w = pw - 12, y = py + 18;
        if (st.isEmpty()) { g.drawString(font, "Loading...", x, y, 0xFF8892A0, false); return; }
        y = para(g, st.getString("who"), x, y, w, 0xFFE6EAF0);
        ListTag out = st.getList("o", Tag.TAG_STRING);
        for (int i = 0; i < out.size() && i < 3; i++) y = para(g, out.getString(i), x, y, w, 0xFF6BD68A);
        ListTag l = st.getList("l", Tag.TAG_COMPOUND);
        long sale = 0;
        int n = 0, secs = 0;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            if (off.contains(c.getString("k"))) continue;
            sale += c.getLong("s"); n += c.getInt("c"); secs = Math.max(secs, c.getInt("t"));
        }
        int pct = st.getInt("pct");
        get = sale - FenceRun.cut(sale, pct);
        int foot = py + ph - 62;
        listTop = y + 2; listBottom = foot - 3; rowX = x; rowW = w - 6;
        if (l.isEmpty()) para(g, "Nothing to sell. A fence takes stolen goods and marked cash, from your inventory or storage on your own land.", x, listTop + 2, w, 0xFF8892A0);
        clip(g, x, listTop, x + w, listBottom);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            int ry = listTop + i * 20 - scroll;
            boolean tick = !off.contains(c.getString("k"));
            g.fill(x, ry, x + rowW, ry + 19, tick ? 0xFF3A2226 : 0xFF1A1214);
            g.fill(x + 4, ry + 5, x + 13, ry + 14, 0xFFB8C4D4);
            g.fill(x + 5, ry + 6, x + 12, ry + 13, tick ? 0xFF2E7D46 : 0xFF1A1214);
            String price = money(c.getLong("s"));
            int pricew = font.width(price);
            g.drawString(font, font.plainSubstrByWidth(c.getString("n") + " x" + c.getInt("c"), rowW - pricew - 28), x + 18, ry + 2, tick ? 0xFFFFFFFF : 0xFF8892A0, false);
            g.drawString(font, price, x + rowW - pricew - 4, ry + 2, tick ? 0xFF6BD68A : 0xFF8892A0, false);
            g.drawString(font, font.plainSubstrByWidth(c.getString("w"), rowW - 22), x + 18, ry + 11, 0xFF8892A0, false);
        }
        g.disableScissor();
        bar.off = scroll; scroll = bar.set(l.size() * 20, listBottom - listTop); bar.bar(g, x + w - 3, listTop, listBottom - listTop);
        g.fill(x, foot - 1, x + w, foot, 0xFF5A3A40);
        g.drawString(font, "Goods: " + n + "   Sale price: " + money(sale), x, foot + 3, 0xFFE6EAF0, false);
        g.drawString(font, "Courier's cut (" + pct + "%): " + money(sale - get), x, foot + 13, 0xFFE06060, false);
        g.drawString(font, "You get: " + money(get), x, foot + 23, 0xFF6BD68A, false);
        g.drawString(font, n == 0 ? "Time: -" : "Time: about " + (secs + 59) / 60 + " min", x, foot + 33, 0xFFB8C4D4, false);
        can = st.getBoolean("can") && n > 0 && !waiting;
        sendX = px + pw - 96; sendY = foot + 12;
        g.fill(sendX, sendY, sendX + 90, sendY + 16, can ? 0xFF2E7D46 : 0xFF3A3A3A);
        g.drawCenteredString(font, "Send courier", sendX + 45, sendY + 4, can ? 0xFFFFFFFF : 0xFF8892A0);
        String msg = st.getString("msg");
        if (!msg.isEmpty()) g.drawString(font, font.plainSubstrByWidth(msg, w), x, py + ph - 14, 0xFFE8B84A, false);
    }

    private int para(GuiGraphics g, String text, int x, int y, int w, int col) {
        for (var line : font.split(Component.literal(text), w)) { g.drawString(font, line, x, y, col, false); y += 9; }
        return y + 1;
    }
}
