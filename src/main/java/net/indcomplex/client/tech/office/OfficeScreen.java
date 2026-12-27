/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.tech.office;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.economy.Money;
import net.indcomplex.tech.office.OfficeNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class OfficeScreen extends FitScreen {
    private static final int W = 396, H = 248, ROW = 20, SHOWN = 5;
    private static final int BG = 0xF212171E, PANEL = 0xFF1B222B, CARD = 0xFF161C24, EDGE = 0xFF334150, BAR = 0xFF0C1016;
    private static final int TXT = 0xFFF2F5F8, DIM = 0xFF9AA7B6, GOLD = 0xFFE8A838, SEL = 0xFF1F4E78;
    private static final int GREEN = 0xFF5CD07A, GREEN_BG = 0xFF153824, GREEN_BTN = 0xFF1B6E3E, GREEN_BTN_HI = 0xFF238A4F;
    private static final int CYAN = 0xFF38BDF8, CYAN_BTN = 0xFF175573, CYAN_BTN_HI = 0xFF1E7199;
    private static final int AMBER = 0xFFFBBF24, AMBER_BG = 0xFF3A2B10, GREY = 0xFF64748B, BTN = 0xFF25303C, BTN_HI = 0xFF344354;

    private final BlockPos pos;
    private CompoundTag st;
    private int tab = 0;
    private int first, tick;
    private final List<int[]> zones = new ArrayList<>();
    private final List<Runnable> runs = new ArrayList<>();

    OfficeScreen(BlockPos pos, CompoundTag first) {
        super(Component.literal("Office Computer"));
        this.pos = pos;
        this.st = first;
    }

    boolean at(BlockPos p) { return pos.equals(p); }
    void apply(CompoundTag t) { st = t; }

    private void send(String action, String arg) { PacketDistributor.sendToServer(new OfficeNet.Req(pos, action, arg)); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (++tick % 40 == 0) send("refresh", ""); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    private String cut(String s, int w) {
        if (s == null || w <= 8) return "";
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("...")) + "...";
    }

    private void box(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        g.fill(x, y, x + w, y + h, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private void button(GuiGraphics g, int x, int y, int w, int h, int col, int hi, String label, int mx, int my, Runnable run) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, over ? hi : col);
        String c = cut(label, w - 8);
        g.drawString(font, c, x + (w - font.width(c)) / 2, y + (h - 8) / 2, TXT, false);
        zones.add(new int[]{x, y, w, h});
        runs.add(run);
    }

    private void row(GuiGraphics g, int x, int y, boolean sel, int swatch, String name, String right, int mx, int my, String id) {
        int rw = W - 24;
        boolean over = mx >= x && mx < x + rw && my >= y && my < y + ROW - 2;
        g.fill(x, y, x + rw, y + ROW - 2, sel ? SEL : over ? BTN_HI : PANEL);
        g.fill(x + 5, y + 5, x + 13, y + 13, swatch);
        g.drawString(font, cut(name, rw - 36 - font.width(right)), x + 18, y + 5, TXT, false);
        g.drawString(font, right, x + rw - 6 - font.width(right), y + 5, sel ? TXT : DIM, false);
        zones.add(new int[]{x, y, rw, ROW - 2});
        runs.add(() -> send("pick", id));
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(W, H);
        zones.clear();
        runs.clear();
        int px = (width - W) / 2, py = (height - H) / 2;

        box(g, px, py, W, H, BG, EDGE);
        g.fill(px + 1, py + 1, px + W - 1, py + 22, BAR);
        g.drawString(font, st.getString("kind").toUpperCase(java.util.Locale.ROOT), px + 10, py + 7, TXT, false);
        String power = st.getString("power");
        g.drawString(font, power, px + W - 10 - font.width(power), py + 7, GREEN, false);

        if (!st.getBoolean("signed")) {
            String hello = cut("Welcome, " + st.getString("user"), W - 24);
            g.drawString(font, hello, px + (W - font.width(hello)) / 2, py + 74, TXT, false);
            button(g, px + (W - 150) / 2, py + 96, 150, 24, GREEN_BTN, GREEN_BTN_HI, "Sign in", mx, my, () -> send("signin", ""));
            String note = "Access your companies, My Company HQ, and Chip Fab / Computer Line telemetry.";
            g.drawString(font, cut(note, W - 24), px + (W - font.width(cut(note, W - 24))) / 2, py + 132, DIM, false);
            return;
        }

        // Tabs
        int ty = py + 26;
        String[] tabs = {"Companies & HQ", "Chip Fab & PC Pipeline"};
        int tx = px + 12;
        for (int i = 0; i < tabs.length; i++) {
            int tw = font.width(tabs[i]) + 18;
            boolean sel = tab == i;
            int idx = i;
            button(g, tx, ty, tw, 18, sel ? CYAN_BTN : PANEL, sel ? CYAN_BTN_HI : BTN_HI, tabs[i], mx, my, () -> tab = idx);
            if (sel) g.fill(tx, ty + 16, tx + tw, ty + 18, CYAN);
            tx += tw + 6;
        }
        g.fill(px + 12, ty + 18, px + W - 12, ty + 19, EDGE);

        int cy = ty + 24;
        if (tab == 0) drawCompanies(g, px, cy, mx, my);
        else drawPipeline(g, px, cy, mx, my);

        String msg = st.getString("msg");
        if (!msg.isEmpty()) g.drawString(font, cut(msg, W - 24), px + 12, py + H - 40, AMBER, false);

        button(g, px + 12, py + H - 28, 220, 20, GREEN_BTN, GREEN_BTN_HI, "Open My Company HQ", mx, my, () -> send("open", ""));
        button(g, px + W - 92, py + H - 28, 80, 20, BTN, BTN_HI, "Sign out", mx, my, () -> send("signout", ""));
    }

    private void drawCompanies(GuiGraphics g, int px, int y, int mx, int my) {
        ListTag list = st.getList("list", Tag.TAG_COMPOUND);
        String pick = st.getString("pick");
        g.drawString(font, "Select active company scope:", px + 12, y, DIM, false);
        if (list.size() > SHOWN) {
            String sc = "Scroll for more";
            g.drawString(font, sc, px + W - 12 - font.width(sc), y, DIM, false);
        }
        long total = 0;
        for (int i = 0; i < list.size(); i++) total += list.getCompound(i).getLong("bal");
        int ry = y + 12;
        row(g, px + 12, ry, pick.isEmpty(), 0xFFE8EEF5, "All my companies together", list.isEmpty() ? "" : Money.fmt(total), mx, my, "");
        first = Math.max(0, Math.min(first, Math.max(0, list.size() - SHOWN)));
        for (int i = first; i < Math.min(list.size(), first + SHOWN); i++) {
            CompoundTag c = list.getCompound(i);
            ry += ROW;
            row(g, px + 12, ry, pick.equals(c.getString("id")), 0xFF000000 | c.getInt("color"),
                    c.getString("name") + " (" + c.getString("role") + ")", Money.fmt(c.getLong("bal")), mx, my, c.getString("id"));
        }
        if (list.isEmpty()) g.drawString(font, "No company yet — click 'Open My Company HQ' to start one.", px + 12, y + 40, DIM, false);
    }

    private void drawPipeline(GuiGraphics g, int px, int y, int mx, int my) {
        CompoundTag pipe = st.getCompound("pipe");
        g.drawString(font, "SILICON-TO-SERVER & DEFENSE SUPPLY PIPELINE", px + 12, y, GOLD, false);

        String[] titles = {"1. Wafer", "2. Litho / EUV", "3. Package", "4. PC / Server"};
        String[] desc = {"Puller / Saw", "Litho / Film", "Pack + Lab", "SMT / PC Line"};
        int[] counts = {pipe.getInt("s1M"), pipe.getInt("s2M"), pipe.getInt("s3M"), pipe.getInt("s4M")};
        int[] states = {pipe.getInt("s1St"), pipe.getInt("s2St"), pipe.getInt("s3St"), pipe.getInt("s4St")};

        int stepW = (W - 24 - 30) / 4;
        int sx = px + 12;
        int sy = y + 14;
        for (int i = 0; i < 4; i++) {
            int col = states[i] == 2 ? GREEN : states[i] == 1 ? AMBER : GREY;
            int bg = states[i] == 2 ? GREEN_BG : states[i] == 1 ? AMBER_BG : CARD;
            box(g, sx, sy, stepW, 56, bg, col);
            g.drawString(font, titles[i], sx + 5, sy + 5, TXT, false);
            g.drawString(font, desc[i], sx + 5, sy + 17, DIM, false);
            g.drawString(font, counts[i] + " mach.", sx + 5, sy + 29, TXT, false);
            g.drawString(font, states[i] == 2 ? "READY" : states[i] == 1 ? "ATTN" : "NONE", sx + 5, sy + 42, col, false);
            if (i < 3) g.drawString(font, "->", sx + stepW + 1, sy + 24, DIM, false);
            sx += stepW + 10;
        }

        int by = sy + 64;
        box(g, px + 12, by, W - 24, 34, PANEL, EDGE);
        g.drawString(font, "CREW & ORDERS", px + 18, by + 5, GOLD, false);
        g.drawString(font, "Chip Fab Crew: " + pipe.getInt("fabCrew") + "   |   Computer Plant Crew: " + pipe.getInt("pcCrew")
                + "   |   Open Orders: " + pipe.getInt("openOrders"), px + 18, by + 18, TXT, false);

        int ny = by + 40;
        box(g, px + 12, ny, W - 24, 38, CARD, CYAN);
        g.drawString(font, "PIPELINE STATUS & NEXT STEP:", px + 18, ny + 5, CYAN, false);
        String bn = pipe.getString("bottleneck");
        g.drawString(font, cut(bn, W - 36), px + 18, ny + 17, TXT, false);
        String link = "Auto-feeds Data Centers, Mission Computers, Avionics, Tanks, Jets & Warships.";
        g.drawString(font, cut(link, W - 36), px + 18, ny + 27, DIM, false);
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) {
            for (int i = 0; i < zones.size(); i++) {
                int[] z = zones.get(i);
                if (mx >= z[0] && mx < z[0] + z[2] && my >= z[1] && my < z[1] + z[3]) {
                    runs.get(i).run();
                    return true;
                }
            }
        }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (tab == 0) first -= (int) Math.signum(dy);
        return true;
    }
}
