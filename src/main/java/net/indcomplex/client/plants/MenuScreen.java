/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.plants;

import net.indcomplex.client.progress.Rows;
import net.indcomplex.plants.PlantsNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** A title, a list of lines that scrolls, and a button on the lines that do something. */
public class MenuScreen extends Screen {
    private static final int W = 300, ROW = 16;
    private CompoundTag data;
    private int scroll;

    MenuScreen(CompoundTag data) {
        super(Component.literal(data.getString("title")));
        this.data = data;
    }
    String kind() { return data.getString("kind"); }
    private boolean hasHome() { return kind().equals("services") && net.indcomplex.core.Lanes.on("menus"); }
    private boolean overHome(double mx, double my) { return hasHome() && mx >= left() + W - 40 && mx < left() + W - 4 && my >= top() + 2 && my < top() + 14; }
    void apply(CompoundTag t) { data = t; if (minecraft != null) scroll = Math.min(scroll, maxScroll()); }

    private int room(CompoundTag r) { return r.getString("b").isEmpty() ? W - 12 : W - 74; }
    private int[] heights() {
        int[] out = new int[rows().size()];
        for (int i = 0; i < out.length; i++) out[i] = Math.max(ROW, 6 + 10 * Rows.wrap(font, rows().getCompound(i).getString("t"), room(rows().getCompound(i))).size());
        return out;
    }
    private int space() { return Math.min(height - 16, 240) - 40; }
    private int shown() { return Rows.fit(heights(), scroll, space()); }
    private ListTag rows() { return data.getList("rows", Tag.TAG_COMPOUND); }
    private int maxScroll() { return Rows.maxScroll(heights(), space()); }
    private int left() { return (width - W) / 2; }
    private java.util.List<net.minecraft.util.FormattedCharSequence> said() { return font.split(Component.literal(data.getString("said")), W - 12); }
    private int tall() { return Math.min(space(), java.util.Arrays.stream(heights()).sum()) + 40 + 10 * Math.max(0, said().size() - 1); }
    private int top() { return (height - tall()) / 2; }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        int x = left(), y = top(), h = tall();
        g.fill(x, y, x + W, y + h, 0xF0141A22);
        g.fill(x, y, x + W, y + 16, 0xFF0369A1);
        g.drawString(font, title, x + 6, y + 4, 0xFFFFFFFF, false);
        ListTag rows = rows();
        int[] hs = heights();
        for (int i = 0, ry = y + 20, n = shown(); i < n; ry += hs[i + scroll], i++) {
            CompoundTag r = rows.getCompound(i + scroll);
            boolean button = !r.getString("b").isEmpty();
            Rows.draw(g, font, Rows.wrap(font, r.getString("t"), room(r)), x + 6, ry + 3, button ? 0xFFE5E7EB : 0xFF93C5FD);
            if (button) {
                boolean on = r.getBoolean("on"), over = over(mx, my, ry);
                g.fill(x + W - 64, ry, x + W - 6, ry + 14, !on ? 0xFF374151 : over ? 0xFF0EA5E9 : 0xFF0369A1);
                g.drawCenteredString(font, r.getString("b"), x + W - 35, ry + 3, on ? 0xFFFFFFFF : 0xFF9CA3AF);
            }
        }
        if (maxScroll() > 0) g.drawString(font, "scroll: " + (scroll + 1) + "/" + (maxScroll() + 1), x + W - (hasHome() ? 124 : 80), y + 4, 0xFFE0F2FE, false);
        if (hasHome()) {
            g.fill(x + W - 40, y + 2, x + W - 4, y + 14, overHome(mx, my) ? 0xFF0EA5E9 : 0xFF024E73);
            g.drawCenteredString(font, "Home", x + W - 22, y + 4, 0xFFFFFFFF);
        }
        var said = said();
        for (int i = 0; i < said.size(); i++) g.drawString(font, said.get(i), x + 6, y + h - 14 - 10 * (said.size() - 1 - i), 0xFFFBBF24, false);
    }

    /** Test hook (AutoTest): press the button of the first row whose line or button contains the text. */
    public boolean press(String text) {
        for (Tag t : rows()) {
            CompoundTag r = (CompoundTag) t;
            if (r.getBoolean("on") && (r.getString("t") + " " + r.getString("b")).contains(text)) {
                PacketDistributor.sendToServer(new PlantsNet.Req(kind(), BlockPos.of(data.getLong("pos")), r.getString("a")));
                return true;
            }
        }
        return false;
    }

    private boolean over(double mx, double my, int ry) { return mx >= left() + W - 64 && mx < left() + W - 6 && my >= ry && my < ry + 14; }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (overHome(mx, my)) { net.indcomplex.client.news.TabletApps.home(); return true; }
        ListTag rows = rows();
        int[] hs = heights();
        for (int i = 0, ry = top() + 20, n = shown(); i < n; ry += hs[i + scroll], i++) {
            CompoundTag r = rows.getCompound(i + scroll);
            if (r.getBoolean("on") && over(mx, my, ry)) {
                PacketDistributor.sendToServer(new PlantsNet.Req(kind(), BlockPos.of(data.getLong("pos")), r.getString("a")));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }
    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(dy) * 2));
        return true;
    }
    @Override public boolean isPauseScreen() { return false; }
}
