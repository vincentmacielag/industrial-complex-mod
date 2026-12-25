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

/** The office computer: sign in, choose one company or all together, open the control screens. */
public class OfficeScreen extends FitScreen {
    private static final int W = 270, H = 214, ROW = 18, SHOWN = 5;
    private static final int BACK = 0xF0101820, BAR = 0xFF1D4E89, TEXT = 0xFFE8EEF5, DIM = 0xFF8FA3B8, ROWC = 0xFF1B2733, SEL = 0xFF27598F, BTN = 0xFF2E7D32;

    private final BlockPos pos;
    private CompoundTag st;
    private int first, tick;
    private final List<int[]> zones = new ArrayList<>();
    private final List<Runnable> runs = new ArrayList<>();

    OfficeScreen(BlockPos pos, CompoundTag first) {
        super(Component.literal("Office computer"));
        this.pos = pos;
        this.st = first;
    }

    boolean at(BlockPos p) { return pos.equals(p); }
    void apply(CompoundTag t) { st = t; }

    private void send(String action, String arg) { PacketDistributor.sendToServer(new OfficeNet.Req(pos, action, arg)); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (++tick % 40 == 0) send("refresh", ""); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    private String cut(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("...")) + "..."; }

    private void button(GuiGraphics g, int x, int y, int w, int h, int color, String label, int mx, int my, Runnable run) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, over ? (color | 0x00303030) : color);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, TEXT, false);
        zones.add(new int[]{x, y, w, h});
        runs.add(run);
    }

    private void row(GuiGraphics g, int x, int y, boolean sel, int swatch, String name, String right, int mx, int my, String id) {
        boolean over = mx >= x && mx < x + W - 20 && my >= y && my < y + ROW - 2;
        g.fill(x, y, x + W - 20, y + ROW - 2, sel ? SEL : over ? 0xFF25384A : ROWC);
        g.fill(x + 4, y + 4, x + 12, y + 12, swatch);
        g.drawString(font, cut(name, W - 36 - font.width(right) - 14), x + 16, y + 4, TEXT, false);
        g.drawString(font, right, x + W - 24 - font.width(right), y + 4, DIM, false);
        zones.add(new int[]{x, y, W - 20, ROW - 2});
        runs.add(() -> send("pick", id));
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(W, H);
        zones.clear(); runs.clear();
        int px = (width - W) / 2, py = (height - H) / 2;
        g.fill(px - 2, py - 2, px + W + 2, py + H + 2, 0xFF05080C);
        g.fill(px, py, px + W, py + H, BACK);
        g.fill(px, py, px + W, py + 20, BAR);
        g.drawString(font, st.getString("kind"), px + 8, py + 6, TEXT, false);
        String power = st.getString("power");
        g.drawString(font, power, px + W - 8 - font.width(power), py + 6, TEXT, false);

        if (!st.getBoolean("signed")) {
            String hello = cut("Hello, " + st.getString("user"), W - 20);
            g.drawString(font, hello, px + (W - font.width(hello)) / 2, py + 70, TEXT, false);
            button(g, px + 65, py + 92, 140, 22, BTN, "Sign in", mx, my, () -> send("signin", ""));
            String note = "You only see your own companies.";
            g.drawString(font, note, px + (W - font.width(note)) / 2, py + 124, DIM, false);
            return;
        }

        ListTag list = st.getList("list", Tag.TAG_COMPOUND);
        String pick = st.getString("pick");
        g.drawString(font, "Which company?", px + 10, py + 26, DIM, false);
        long total = 0;
        for (int i = 0; i < list.size(); i++) total += list.getCompound(i).getLong("bal");
        int y = py + 38;
        row(g, px + 10, y, pick.isEmpty(), 0xFFE8EEF5, "All my companies together", list.isEmpty() ? "" : Money.fmt(total), mx, my, "");
        first = Math.max(0, Math.min(first, list.size() - SHOWN));
        for (int i = first; i < Math.min(list.size(), first + SHOWN); i++) {
            CompoundTag c = list.getCompound(i);
            y += ROW;
            row(g, px + 10, y, pick.equals(c.getString("id")), 0xFF000000 | c.getInt("color"),
                    c.getString("name") + " (" + c.getString("role") + ")", Money.fmt(c.getLong("bal")), mx, my, c.getString("id"));
        }
        if (list.isEmpty()) g.drawString(font, "You have no company yet. Open to start one.", px + 10, py + 62, DIM, false);
        if (list.size() > SHOWN) g.drawString(font, "Scroll for more", px + W - 10 - font.width("Scroll for more"), py + 26, DIM, false);

        String msg = st.getString("msg");
        if (!msg.isEmpty()) g.drawString(font, cut(msg, W - 20), px + 10, py + H - 42, 0xFFFFB74D, false);
        button(g, px + 10, py + H - 28, 170, 20, BTN, "Open control screens", mx, my, () -> send("open", ""));
        button(g, px + 186, py + H - 28, 74, 20, 0xFF455A64, "Sign out", mx, my, () -> send("signout", ""));
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) for (int i = 0; i < zones.size(); i++) {
            int[] z = zones.get(i);
            if (mx >= z[0] && mx < z[0] + z[2] && my >= z[1] && my < z[1] + z[3]) { runs.get(i).run(); return true; }
        }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) { first -= (int) Math.signum(dy); return true; }
}
