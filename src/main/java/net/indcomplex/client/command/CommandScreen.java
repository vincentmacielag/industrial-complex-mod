/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.command;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.command.CommandMap;
import net.indcomplex.command.CommandNet;
import net.indcomplex.command.CommandStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** The Command Console's screen: an operations room look, pages down the left side, the site's state on the right. */
public class CommandScreen extends FitScreen {
    private static final int BG = 0xFA05100C, RAIL = 0xFF0A1A14, EDGE = 0xFF1F6B47, SEL = 0xFF134A31,
            TEXT = 0xFFD5F5E3, DIM = 0xFF6FA58A, GOOD = 0xFF4DF09A, BAD = 0xFFFF6B5E, WARN = 0xFFFFC247, HEAD = 0xFF7FD8FF;
    private static final int W = 420, H = 236, RAIL_W = 86;

    private final BlockPos pos;
    private CompoundTag st = new CompoundTag();
    private final List<String> tabs = new ArrayList<>();
    private int page, tick, px, py;
    private final Scroll bar = new Scroll();

    CommandScreen(BlockPos pos) {
        super(Component.literal("Command console"));
        this.pos = pos;
    }
    boolean at(BlockPos p) { return pos.equals(p); }

    void apply(CompoundTag t) {
        if (t.getInt("page") != page) bar.off = 0;
        st = t;
        page = t.getInt("page");
        tabs.clear();
        ListTag l = t.getList("tabs", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) tabs.add(l.getString(i));
    }

    private record Button(int x, int y, int w, CompoundTag b) {}
    private final List<Button> buttons = new ArrayList<>();

    private void ask(int p) { send("show", p, new CompoundTag()); }
    private void send(String action, int p, CompoundTag d) {
        var c = minecraft.getConnection();
        if (c == null || !c.hasChannel(CommandNet.Req.TYPE)) return;
        d.putInt("page", p);
        PacketDistributor.sendToServer(new CommandNet.Req(pos, action, d));
    }
    private void push(CompoundTag b) {
        CompoundTag d = new CompoundTag();
        d.putLong("at", b.getLong("at"));
        send(b.getString("a"), page, d);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (++tick % 40 == 0) ask(page); }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float pt) { }

    /** For AutoTest: open the page whose name starts with this. */
    public boolean press(String name) {
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).startsWith(name.replace('_', ' '))) { ask(i); return true; }
        for (Button b : buttons) if (b.b.getString("l").startsWith(name.replace('_', ' '))) { push(b.b); return true; }
        if (name.equals("Close")) { onClose(); return true; }
        return false;
    }

    private void left() { px = (width - W) / 2; py = (height - H) / 2; }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(W, H);
        left();
        g.fill(0, 0, width, height, 0x90000000);
        g.fill(px - 2, py - 2, px + W + 2, py + H + 2, EDGE);
        g.fill(px, py, px + W, py + H, BG);
        g.fill(px, py, px + W, py + 18, RAIL);
        g.fill(px, py + 18, px + W, py + 19, EDGE);
        g.drawString(font, "COMMAND CONSOLE", px + 6, py + 5, GOOD, false);
        g.drawString(font, font.plainSubstrByWidth(st.getString("site"), W - 170), px + 108, py + 5, DIM, false);
        boolean on = st.getBoolean("powered");
        String power = on ? "POWER OK" : "NO POWER";
        g.drawString(font, power, px + W - 6 - font.width(power), py + 5, on ? GOOD : BAD, false);

        g.fill(px, py + 19, px + RAIL_W, py + H, RAIL);
        g.fill(px + RAIL_W, py + 19, px + RAIL_W + 1, py + H, EDGE);
        for (int i = 0; i < tabs.size(); i++) {
            int y = py + 23 + i * 17;
            boolean over = mx >= px + 3 && mx < px + RAIL_W - 3 && my >= y && my < y + 15;
            if (i == page) g.fill(px + 3, y, px + RAIL_W - 3, y + 15, SEL);
            else if (over) g.fill(px + 3, y, px + RAIL_W - 3, y + 15, 0x20FFFFFF);
            g.drawString(font, font.plainSubstrByWidth(tabs.get(i), RAIL_W - 12), px + 8, y + 4, i == page ? GOOD : TEXT, false);
        }
        g.drawString(font, "Close", px + 8, py + H - 12, DIM, false);

        int x = px + RAIL_W + 7, w = W - RAIL_W - 18, top = py + 23, bot = py + H - (st.getString("msg").isEmpty() ? 4 : 15);
        clip(g, x, top, px + W - 6, bot);
        int y = top - bar.off;
        ListTag lines = st.getList("lines", Tag.TAG_COMPOUND);
        buttons.clear();
        for (int i = 0; i < lines.size(); i++) {
            CompoundTag line = lines.getCompound(i);
            if (line.contains("b")) {
                ListTag l = line.getList("b", Tag.TAG_COMPOUND);
                int bx = x + 6;
                for (int k = 0; k < l.size(); k++) {
                    String label = l.getCompound(k).getString("l");
                    int bw = font.width(label) + 10;
                    boolean over = mx >= bx && mx < bx + bw && my >= y && my < y + 13 && my >= top && my < bot;
                    g.fill(bx, y, bx + bw, y + 13, over ? EDGE : SEL);
                    g.drawString(font, label, bx + 5, y + 3, TEXT, false);
                    if (y >= top && y + 13 <= bot) buttons.add(new Button(bx, y, bw, l.getCompound(k)));
                    bx += bw + 4;
                }
                y += 16;
                continue;
            }
            int c = line.getByte("c");
            if (c == CommandStatus.HEAD && i > 0) y += 5;
            int color = switch (c) { case CommandStatus.DIM -> DIM; case CommandStatus.GOOD -> GOOD; case CommandStatus.BAD -> BAD;
                case CommandStatus.WARN -> WARN; case CommandStatus.HEAD -> HEAD; default -> TEXT; };
            for (var part : font.split(Component.literal(line.getString("s")), w)) {
                g.drawString(font, part, x, y, color, false);
                y += 10;
            }
            if (c == CommandStatus.HEAD) { g.fill(x, y, x + w, y + 1, EDGE); y += 3; }
        }
        g.disableScissor();
        if (st.contains("map")) drawMap(g, st.getCompound("map"), x, y + 2, w, bot - y - 4, mx, my);
        bar.set(y + bar.off - top, bot - top);
        bar.bar(g, px + W - 5, top, bot - top);
        if (!st.getString("msg").isEmpty()) g.drawString(font, font.plainSubstrByWidth(st.getString("msg"), w), x, py + H - 11, WARN, false);
    }

    /** North up, one scale both ways; hover a mark to read what it is. */
    private void drawMap(GuiGraphics g, CompoundTag m, int x, int y, int w, int h, int mx, int my) {
        int[] bounds = m.getIntArray("bounds"), boxes = m.getIntArray("boxes"), points = m.getIntArray("points");
        if (bounds.length < 4) return;
        int lw = 78, mw = w - lw;
        float s = Math.min((mw - 8f) / Math.max(1, bounds[2] - bounds[0] + 1), (h - 8f) / Math.max(1, bounds[3] - bounds[1] + 1));
        float ox = x + (mw - (bounds[2] - bounds[0] + 1) * s) / 2, oy = y + (h - (bounds[3] - bounds[1] + 1) * s) / 2;
        for (int i = 0; i + 3 < boxes.length; i += 4) {
            int ax = (int) (ox + (boxes[i] - bounds[0]) * s), ay = (int) (oy + (boxes[i + 1] - bounds[1]) * s);
            int bx = (int) (ox + (boxes[i + 2] + 1 - bounds[0]) * s), by = (int) (oy + (boxes[i + 3] + 1 - bounds[1]) * s);
            g.fill(ax, ay, bx, by, 0xFF0D2A1D);
            g.renderOutline(ax, ay, bx - ax, by - ay, EDGE);
        }
        String hover = null;
        boolean[] seen = new boolean[CommandMap.NAMES.length];
        for (int i = points.length - 3; i >= 0; i -= 3) {   // the console last, on top
            int type = points[i + 2];
            int cx = (int) (ox + (points[i] + 0.5f - bounds[0]) * s), cy = (int) (oy + (points[i + 1] + 0.5f - bounds[1]) * s);
            g.fill(cx - 2, cy - 2, cx + 2, cy + 2, CommandMap.COLORS[type]);
            seen[type] = true;
            if (Math.abs(mx - cx) <= 2 && Math.abs(my - cy) <= 2) hover = CommandMap.NAMES[type] + " at " + points[i] + ", " + points[i + 1];
        }
        int ly = y + 2;
        for (int t = 0; t < seen.length; t++) {
            if (!seen[t]) continue;
            g.fill(x + mw + 4, ly + 2, x + mw + 8, ly + 6, CommandMap.COLORS[t]);
            g.drawString(font, font.plainSubstrByWidth(CommandMap.NAMES[t], lw - 12), x + mw + 11, ly, DIM, false);
            ly += 10;
        }
        if (hover != null) g.renderTooltip(font, Component.literal(hover), mx, my);
    }

    @Override protected boolean click(double mx, double my, int b) {
        left();
        if (mx >= px + 3 && mx < px + RAIL_W - 3) {
            for (int i = 0; i < tabs.size(); i++) { int y = py + 23 + i * 17; if (my >= y && my < y + 15) { ask(i); return true; } }
            if (my >= py + H - 15 && my < py + H) { onClose(); return true; }
        }
        for (Button bt : buttons) if (mx >= bt.x && mx < bt.x + bt.w && my >= bt.y && my < bt.y + 13) { push(bt.b); return true; }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) { bar.wheel(dy, 20); return true; }
}
