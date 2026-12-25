/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.minemgmt;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class MineScreen extends FitScreen {
    private static final int W = 420, H = 236, HEAD = 22, FOOT = 26;
    private static final int BG = 0xF0151A20, PANEL = 0xFF1E252D, OVER = 0xFF2A333D, EDGE = 0xFF3A4652, BAR = 0xFF0E1216, GOLD = 0xFFE8A428,
            TXT = 0xFFF2F6FA, DIM = 0xFFB8C4D0, GREEN = 0xFF5CD07A, RED = 0xFFE5604F;
    /** text and stripe colours, by the server's number */
    private static final int[] COLOUR = {TXT, DIM, GREEN, RED, GOLD};

    final String pad;
    private final CompoundTag where = new CompoundTag();
    private final Screen back;
    private CompoundTag data = new CompoundTag();
    private String view = "", say = "";
    private boolean sayOk = true, loaded;
    public final Scroll scroll = new Scroll();
    private int ticks;
    /** a button waiting for "yes" */
    private CompoundTag ask;

    private record Hit(int x, int y, int w, int h, String label, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<Hit> hits = new ArrayList<>();

    MineScreen(String pad, CompoundTag start, Screen back) {
        super(Component.literal("Mine"));
        this.pad = pad;
        this.back = back;
        for (String k : new String[]{"desk", "computer", "mdesk"}) if (start.contains(k)) where.putLong(k, start.getLong(k));
    }

    void apply(CompoundTag d) {
        if (d.contains("no")) { say = d.getString("no"); sayOk = false; return; }
        if (!d.getString("view").equals(view)) scroll.off = 0;
        view = d.getString("view");
        data = d;
        loaded = true;
        if (!d.getString("say").isEmpty()) { say = d.getString("say"); sayOk = d.getBoolean("ok"); }
    }

    void send(String action, CompoundTag args) {
        CompoundTag t = where.copy();
        t.putString("pad", pad);
        t.putString("view", view);
        if (args != null) t.put("args", args);
        MineClient.send(action, t);
    }

    @Override public void tick() {
        if (++ticks % 40 == 0 && view.isEmpty() && ask == null) send("open", null);
    }

    private void press(CompoundTag b) {
        if (b.contains("ask")) { ask = b.copy(); return; }
        run(b);
    }

    private void run(CompoundTag b) {
        say = "";
        send(b.getString("id"), b.getCompound("args").copy());
    }

    private List<FormattedCharSequence> wrap(String s, int w) { return font.split(FormattedText.of(s), Math.max(20, w)); }

    private int text(GuiGraphics g, String s, int x, int y, int w, int colour) {
        for (FormattedCharSequence line : wrap(s, w)) { g.drawString(font, line, x, y, colour, false); y += 10; }
        return y;
    }

    private void button(GuiGraphics g, int x, int y, int w, String label, int tint, int mx, int my, int top, int bottom, Runnable run) {
        boolean seen = y >= top && y + 14 <= bottom, over = seen && mx >= x && mx < x + w && my >= y && my < y + 14;
        g.fill(x, y, x + w, y + 14, over ? TXT : tint);
        g.fill(x + 1, y + 1, x + w - 1, y + 13, over ? EDGE : OVER);
        String s = font.plainSubstrByWidth(label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 3, TXT, false);
        if (seen && run != null) hits.add(new Hit(x, y, w, 14, label, run));
    }

    private int buttonWidth(CompoundTag b, int max) { return Math.min(max, Math.max(48, font.width(b.getString("label")) + 12)); }

    private int textWidth(CompoundTag c, int w) { return w - 14 - (c.getString("icon").isEmpty() ? 0 : 20); }

    private int height(CompoundTag c, int w) {
        int iw = textWidth(c, w);
        int h = 8 + wrap(c.getString("head"), iw).size() * 10;
        if (c.contains("bar")) h += 7;
        ListTag lines = c.getList("lines", 10);
        for (int i = 0; i < lines.size(); i++) h += wrap(lines.getCompound(i).getString("t"), iw).size() * 10;
        ListTag buttons = c.getList("buttons", 10);
        if (!buttons.isEmpty()) {
            int rows = 1, used = 0;
            for (int i = 0; i < buttons.size(); i++) {
                int bw = buttonWidth(buttons.getCompound(i), iw);
                if (used > 0 && used + bw > iw) { rows++; used = 0; }
                used += bw + 4;
            }
            h += rows * 16 + 2;
        }
        return h;
    }

    private void card(GuiGraphics g, CompoundTag c, int x, int y, int w, int h, int mx, int my, int top, int bottom) {
        int stripe = c.getInt("stripe");
        g.fill(x, y, x + w, y + h, PANEL);
        g.fill(x, y, x + 3, y + h, stripe == 0 ? EDGE : COLOUR[stripe]);
        int in = x + 8, iw = textWidth(c, w), cy = y + 5;
        if (!c.getString("icon").isEmpty()) {
            g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.getString("icon")))), in, cy);
            in += 20;
        }
        cy = text(g, c.getString("head"), in, cy, iw, stripe == 0 ? TXT : COLOUR[stripe]);
        if (c.contains("bar")) {
            float f = c.getFloat("bar");
            g.fill(in, cy, in + iw, cy + 4, 0xFF0E1216);
            g.fill(in, cy, in + Math.round(iw * f), cy + 4, f >= 1f ? RED : f > 0.8f ? GOLD : GREEN);
            cy += 7;
        }
        ListTag lines = c.getList("lines", 10);
        for (int i = 0; i < lines.size(); i++) cy = text(g, lines.getCompound(i).getString("t"), in, cy, iw, COLOUR[lines.getCompound(i).getInt("c")]);
        cy += 2;
        int bx = in;
        ListTag buttons = c.getList("buttons", 10);
        for (int i = 0; i < buttons.size(); i++) {
            CompoundTag b = buttons.getCompound(i);
            int bw = buttonWidth(b, iw);
            if (bx > in && bx + bw > in + iw) { bx = in; cy += 16; }
            int t = b.getInt("tint");
            button(g, bx, cy, bw, b.getString("label"), t == 0 ? EDGE : COLOUR[t], mx, my, top, bottom, ask == null ? () -> press(b) : null);
            bx += bw + 4;
        }
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(W, H);
        hits.clear();
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);
        g.fill(x, y, x + W, y + HEAD, BAR);
        g.fill(x, y + HEAD - 1, x + W, y + HEAD, GOLD);
        button(g, x + 4, y + 3, 40, back == null ? "Close" : "Back", EDGE, mx, my, 0, height, this::onClose);
        String money = data.getString("money"), title = loaded ? data.getString("title") : "Mine";
        int room = W - 60 - font.width(money) - 8;
        if (room < 100) { money = ""; room = W - 60; }
        g.drawString(font, font.plainSubstrByWidth(title, room), x + 50, y + 7, GOLD, false);
        g.drawString(font, money, x + W - 6 - font.width(money), y + 7, TXT, false);

        int said = say.isEmpty() ? 1 : Math.min(4, wrap(say, W - 14).size()), footer = Math.max(FOOT, said * 10 + 8);
        int lx = x + 5, ly = y + HEAD + 3, lw = W - 14, lh = H - HEAD - footer - 4;
        ListTag cards = data.getList("cards", 10);
        if (!loaded) g.drawString(font, say.isEmpty() ? "Loading..." : "", lx + 4, ly + 6, DIM, false);
        int[] heights = new int[cards.size()];
        int total = 0;
        for (int i = 0; i < cards.size(); i++) total += (heights[i] = height(cards.getCompound(i), lw)) + 3;
        int cy = ly - scroll.set(total, lh);
        clip(g, lx, ly, lx + lw + 8, ly + lh);
        for (int i = 0; i < cards.size(); i++) {
            if (cy + heights[i] > ly && cy < ly + lh) card(g, cards.getCompound(i), lx, cy, lw, heights[i], mx, my, ly, ly + lh);
            cy += heights[i] + 3;
        }
        g.disableScissor();
        scroll.bar(g, lx + lw + 3, ly, lh);

        List<FormattedCharSequence> foot = wrap(say.isEmpty() ? (scroll.more() && view.isEmpty() ? "Scroll for more." : "") : say, W - 14);
        int fy = y + H - footer + 4;
        for (int i = 0; i < Math.min(4, foot.size()); i++) g.drawString(font, foot.get(i), x + 7, fy + i * 10, say.isEmpty() ? DIM : sayOk ? GREEN : RED, false);
        if (ask != null) confirm(g, x, y, mx, my);
    }

    private void confirm(GuiGraphics g, int x, int y, int mx, int my) {
        hits.clear();   // only the two answers can be clicked
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        List<FormattedCharSequence> lines = wrap(ask.getString("ask"), 260);
        int h = lines.size() * 10 + 40, bx = x + (W - 280) / 2, by = y + (H - h) / 2;
        g.fill(bx - 1, by - 1, bx + 281, by + h + 1, GOLD);
        g.fill(bx, by, bx + 280, by + h, PANEL);
        int cy = by + 8;
        for (FormattedCharSequence line : lines) { g.drawString(font, line, bx + 10, cy, TXT, false); cy += 10; }
        CompoundTag b = ask;
        button(g, bx + 60, cy + 8, 70, "Yes", GREEN, mx, my, 0, height, () -> { ask = null; run(b); });
        button(g, bx + 150, cy + 8, 70, "No", EDGE, mx, my, 0, height, () -> ask = null);
        g.pose().popPose();
    }

    @Override protected boolean click(double mx, double my, int b) {
        for (Hit h : List.copyOf(hits)) if (h.in(mx, my)) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            h.run.run();
            return true;
        }
        return super.click(mx, my, b);
    }

    /** For the picture runs: presses the first button on screen whose label starts with this. */
    public String test(String label) {
        if (label.startsWith("send:")) { send(label.substring(5), null); return "sent " + label; }
        if (label.startsWith("show ")) {   // scroll so the card with that button is at the top
            ListTag cards = data.getList("cards", 10);
            int y = 0;
            for (int i = 0; i < cards.size(); i++) {
                for (var b : cards.getCompound(i).getList("buttons", 10))
                    if (((CompoundTag) b).getString("label").startsWith(label.substring(5))) { scroll.off = y; return "showing " + label; }
                y += height(cards.getCompound(i), W - 14) + 3;
            }
            return "no card with " + label;
        }
        for (Hit h : List.copyOf(hits)) if (h.label.startsWith(label)) { h.run.run(); return "pressed " + h.label; }
        return "no button " + label + " in " + hits.stream().map(Hit::label).toList();
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) { scroll.wheel(dy, 24); return true; }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256 && ask != null) { ask = null; return true; }
        if (key == 256 && !view.isEmpty()) { send("back", null); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void onClose() { minecraft.setScreen(back); }

    @Override public boolean isPauseScreen() { return false; }
}
