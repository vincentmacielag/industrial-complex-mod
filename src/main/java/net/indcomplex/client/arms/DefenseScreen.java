/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.arms;

import net.indcomplex.arms.Arms;
import net.indcomplex.client.news.TabletApps;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Defense page: who buys what (and who will be angry), the underground jobs with your heat, and your record. */
public class DefenseScreen extends Screen {
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, BTN_GO = 0xFF1E7B4C, BTN_GO_HI = 0xFF27A064, BTN_BAD = 0xFF7B2B2B, BTN_BAD_HI = 0xFFA03C3C;
    private CompoundTag st = new CompoundTag();
    private String tab = "buy", company = "krenz_waffen", msg = "";
    private boolean tabSet;
    private int px, py, pw, ph, top, bottom, scroll, contentH;
    private record Hit(int x, int y, int w, int h, Runnable r, int kind) {
        Hit(int x, int y, int w, int h, Runnable r) { this(x, y, w, h, r, 0); }
    }
    private final List<Hit> hits = new ArrayList<>();

    public DefenseScreen() { super(Component.literal("Arms deals")); }

    public void apply(CompoundTag t) {
        st = t;
        if (t.contains("msg") && !t.getString("msg").isEmpty()) msg = t.getString("msg");
        if (t.getBoolean("open") || !tabSet) {
            if (!t.getString("tab").isEmpty()) tab = t.getString("tab");
            if (!t.getString("company").isEmpty()) company = t.getString("company");
            tabSet = true;
        }
    }
    private void send(String a, String arg) { PacketDistributor.sendToServer(new Arms.ActPayload(a, arg)); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { TabletApps.home(); }

    @Override public boolean mouseClicked(double mx, double my, int b) {
        for (int i = hits.size() - 1; i >= 0; i--) { Hit h = hits.get(i); if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) { h.r.run(); return true; } }
        return super.mouseClicked(mx, my, b);
    }

    /** Test keys (used by the autotest): TAB = next tab, ENTER = press the first green button on this page. Same code path as a mouse click. */
    @Override public boolean keyPressed(int key, int sc, int mods) {
        if (key == 258) { tab = tab.equals("buy") ? "run" : tab.equals("run") ? "rec" : "buy"; return true; }
        if (key == 257) { for (Hit h : hits) if (h.kind == 1) { h.r.run(); return true; } return true; }
        return super.keyPressed(key, sc, mods);
    }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int max = Math.max(0, contentH - (bottom - top));
        scroll = Math.max(0, Math.min(max, scroll - (int) (sy * 14)));
        return true;
    }
    private boolean in(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, String label, int kind, boolean on, Runnable r) {
        boolean hov = on && in(mx, my, x, y, w, 12);
        int c = !on ? 0xFF222A36 : kind == 1 ? (hov ? BTN_GO_HI : BTN_GO) : kind == 2 ? (hov ? BTN_BAD_HI : BTN_BAD) : (hov ? BTN_HI : BTN);
        g.fill(x, y, x + w, y + 12, c);
        g.fill(x, y, x + w, y + 1, 0x22FFFFFF);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + 2, on ? 0xFFFFFFFF : 0xFF6A7484, false);
        if (on && (y >= top || y < py + 30) && (y + 12 <= bottom || y < py + 30)) hits.add(new Hit(x, y, w, 12, r, kind));
    }
    /** Draws text wrapped to the width and returns the y below it; nothing is cut off. */
    private int wrap(GuiGraphics g, String s, int x, int y, int w, int color) {
        for (var line : font.split(Component.literal(s), Math.max(20, w))) { g.drawString(font, line, x, y, color, false); y += 10; }
        return y;
    }
    private int lines(String s, int w) { return font.split(Component.literal(s), Math.max(20, w)).size(); }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        renderBackground(g, mx, my, pt);
        pw = Math.min(430, width - 6); ph = Math.min(262, height - 6);
        px = (width - pw) / 2; py = (height - ph) / 2;
        g.fillGradient(px, py, px + pw, py + ph, 0xFF16263F, 0xFF0B1220);
        g.fill(px, py, px + pw, py + 14, 0xFF0C1016);
        g.drawString(font, "ARMS DEALS", px + 6, py + 3, AMBER, false);
        g.drawString(font, "$" + st.getLong("balance"), px + 14 + font.width("ARMS DEALS"), py + 3, GREEN, false);
        button(g, mx, my, px + pw - 40, py + 1, 36, "Home", 0, true, this::onClose);
        String[][] tabs = {{"buy", "Buyers"}, {"run", "Underground"}, {"rec", "My record"}};
        int tw = Math.min(80, (pw - 12) / 3 - 4);
        top = py + 32;
        for (int i = 0; i < tabs.length; i++) { final String id = tabs[i][0]; button(g, mx, my, px + 6 + i * (tw + 4), py + 17, tw, tabs[i][1], 0, !tab.equals(id), () -> { tab = id; scroll = 0; }); }
        if (st.isEmpty()) { g.drawString(font, "Loading...", px + 10, py + 44, DIM, false); return; }
        int ml = msg.isEmpty() ? 0 : Math.min(3, lines(msg, pw - 12));
        bottom = py + ph - 3 - (ml > 0 ? ml * 10 + 3 : 0);
        if (ml > 0) {
            g.fill(px + 3, bottom, px + pw - 3, py + ph - 2, 0xFF0C1016);
            int yy = bottom + 2; int n = 0;
            for (var line : font.split(Component.literal(msg), pw - 12)) { if (n++ >= ml) break; g.drawString(font, line, px + 6, yy, AMBER, false); yy += 10; }
        }
        g.enableScissor(px, top, px + pw, bottom);
        int end;
        if (tab.equals("buy")) end = drawBuy(g, mx, my); else if (tab.equals("run")) end = drawRun(g, mx, my); else end = drawRec(g);
        g.disableScissor();
        contentH = end + scroll - top;
        int max = Math.max(0, contentH - (bottom - top)); if (scroll > max) scroll = max;
        if (max > 0) {   // scroll bar
            int bh = Math.max(12, (bottom - top) * (bottom - top) / contentH), by = top + (int) ((bottom - top - bh) * (scroll / (double) max));
            g.fill(px + pw - 4, top, px + pw - 2, bottom, 0xFF0C1016); g.fill(px + pw - 4, by, px + pw - 2, by + bh, 0xFF6A7484);
        }
    }

    private int drawBuy(GuiGraphics g, int mx, int my) {
        ListTag cs = st.getList("cos", Tag.TAG_COMPOUND);
        int lw = Math.min(134, pw / 3), lx = px + 4, y0 = top - scroll;
        int rh = 11;
        CompoundTag sel = null;
        for (int i = 0; i < cs.size(); i++) {
            CompoundTag c = cs.getCompound(i);
            boolean s = c.getString("id").equals(company);
            if (s) sel = c;
            int ry = y0 + i * rh;
            g.fill(lx, ry, lx + lw, ry + rh - 1, s ? 0xFF2A3F61 : in(mx, my, lx, ry, lw, rh - 1) ? 0xFF1E2C44 : 0xFF121B2B);
            g.fill(lx + 2, ry + 3, lx + 7, ry + 8, c.getInt("color") | 0xFF000000);
            boolean war = c.getBoolean("war");
            g.drawString(font, font.plainSubstrByWidth(c.getString("short"), lw - 14 - (war ? 22 : 0)), lx + 11, ry + 1, TEXT, false);
            if (war) g.drawString(font, "WAR", lx + lw - 22, ry + 1, RED, false);
            final String id = c.getString("id");
            if (ry >= top - 2 && ry + rh <= bottom + 2) hits.add(new Hit(lx, ry, lw, rh - 1, () -> { company = id; scroll = 0; }));
        }
        int listEnd = y0 + cs.size() * rh;
        if (sel == null) return listEnd;
        int rx = px + lw + 10, rw = pw - lw - 18, y = y0;
        y = wrap(g, sel.getString("name"), rx, y, rw, TEXT);
        int natStanding = sel.getInt("standing");
        y = wrap(g, natName(sel.getString("nation")) + "   standing " + natStanding, rx, y, rw, natStanding >= 0 ? GREEN : RED);
        y = wrap(g, sel.getString("note"), rx, y, rw, DIM);
        y = wrap(g, "Buys: " + sel.getString("wants") + "   |   " + sel.getString("grade"), rx, y, rw, DIM);
        String enemy = enemyOf(sel.getString("nation"));
        if (!enemy.isEmpty()) y = wrap(g, "AT WAR with " + enemy + ": higher prices, bigger orders", rx, y, rw, RED);
        y += 3;
        boolean counter = st.getBoolean("counter");
        ListTag os = sel.getList("orders", Tag.TAG_COMPOUND);
        for (int i = 0; i < os.size(); i++) {
            CompoundTag o = os.getCompound(i);
            int have = o.getInt("have"), rem = o.getInt("rem");
            String nm = (o.getBoolean("prem") ? "* " : "") + o.getString("name");
            String need = "needs " + rem + " of " + o.getInt("qty") + " @ $" + o.getLong("unit") + "   (you have " + have + ")";
            String warn = have > 0 ? o.getString("warn") : "";
            boolean btn = rem > 0 && have > 0;
            int h = lines(nm, rw - 8) * 10 + lines(need, rw - 8) * 10 + (btn ? 15 : 0) + (warn.isEmpty() ? 0 : lines(warn, rw - 8) * 10) + 4;
            g.fill(rx, y, rx + rw, y + h - 2, o.getBoolean("prem") ? 0xFF2A2A18 : 0xFF121B2B);
            int yy = wrap(g, nm, rx + 4, y + 2, rw - 8, TEXT);
            yy = wrap(g, need, rx + 4, yy, rw - 8, rem > 0 ? DIM : 0xFF566070);
            if (btn) {
                final int idx = o.getInt("idx"); final String cid = sel.getString("id");
                button(g, mx, my, rx + 4, yy + 1, Math.min(rw - 8, 150), "Sell " + have + " for $" + o.getLong("value"), 1, counter, () -> send("sell", cid + ":" + idx));
                yy += 15;
            }
            if (!warn.isEmpty()) wrap(g, warn, rx + 4, yy, rw - 8, RED);
            y += h;
        }
        if (!sel.getString("side").isEmpty()) y = wrap(g, sel.getString("side"), rx, y + 2, rw, RED);   // 043 sides
        if (!counter) y = wrap(g, "To sell, talk to a sales officer.", rx, y + 2, rw, DIM);
        return Math.max(y, listEnd);
    }
    private String natName(String id) { ListTag ns = st.getList("nations", Tag.TAG_COMPOUND); for (int i = 0; i < ns.size(); i++) if (ns.getCompound(i).getString("id").equals(id)) return ns.getCompound(i).getString("name"); return id; }
    private String enemyOf(String id) { ListTag ns = st.getList("nations", Tag.TAG_COMPOUND); for (int i = 0; i < ns.size(); i++) if (ns.getCompound(i).getString("id").equals(id)) return ns.getCompound(i).getString("enemy"); return ""; }

    private int drawRun(GuiGraphics g, int mx, int my) {
        int x = px + 6, y = top - scroll, w = pw - 14;
        double heat = st.getDouble("heat");
        g.drawString(font, "Heat", x, y, TEXT, false);
        int bw = Math.min(150, w - 40);
        g.fill(x + 30, y + 1, x + 30 + bw, y + 8, 0xFF0C1016);
        int hc = heat < 33 ? GREEN : heat < 66 ? AMBER : RED;
        g.fill(x + 30, y + 1, x + 30 + (int) (bw * heat / 100.0), y + 8, hc | 0xFF000000);
        y += 11;
        y = wrap(g, Math.round(heat) + "/100  (cools 1 a minute; more heat = more likely to be caught)", x, y, w, DIM) + 2;
        ListTag ac = st.getList("active", Tag.TAG_COMPOUND);
        for (int i = 0; i < ac.size(); i++) {
            CompoundTag a = ac.getCompound(i);
            String l1 = "ACTIVE: " + (a.getString("mode").equals("own") ? "your guns" : "crate") + " for " + a.getString("buyer") + ", drop near " + a.getInt("x") + ", " + a.getInt("z") + (a.getBoolean("night") ? " (night)" : "");
            String l2 = a.getInt("secs") / 60 + " min left, pays $" + a.getInt("reward") + ", caught " + a.getInt("chance") + "% if you went now";
            int h = (lines(l1, w - 8) + lines(l2, w - 8)) * 10 + 17;
            g.fill(x, y, x + w, y + h - 2, 0xFF2A2A18);
            int yy = wrap(g, l1, x + 4, y + 2, w - 8, AMBER);
            yy = wrap(g, l2, x + 4, yy, w - 8, DIM);
            final String key = a.getString("key");
            button(g, mx, my, x + 4, yy + 1, 70, "Drop job", 2, true, () -> send("cancel", key));
            y += h;
        }
        ListTag of = st.getList("offers", Tag.TAG_COMPOUND);
        for (int i = 0; i < of.size(); i++) {
            CompoundTag o = of.getCompound(i);
            String l1 = o.getString("src") + " wants guns run to " + o.getString("buyer") + (o.getBoolean("war") ? " (at war)" : "") + (o.getBoolean("night") ? ", night only" : "");
            String l2 = o.getString("goods");
            int h = (lines(l1, w - 8) + lines(l2, w - 8)) * 10 + 17;
            g.fill(x, y, x + w, y + h - 2, 0xFF121B2B);
            int yy = wrap(g, l1, x + 4, y + 2, w - 8, TEXT);
            yy = wrap(g, l2, x + 4, yy, w - 8, DIM);
            boolean free = !o.getBoolean("taken") && ac.size() < 2;
            final String key = o.getString("key");
            button(g, mx, my, x + 4, yy + 1, 96, "Crate $" + o.getInt("crate"), 1, free, () -> send("run", key + ":crate"));
            button(g, mx, my, x + 104, yy + 1, 96, "Mine $" + o.getInt("own"), 1, free, () -> send("run", key + ":own"));
            y += h;
        }
        return wrap(g, "Not caught: paid, and NO standing change. Caught: goods gone, wanted, standing crash (both sides if you armed both).", x, y + 2, w, DIM);
    }

    private int drawRec(GuiGraphics g) {
        int x = px + 8, y = top - scroll, w = pw - 16;
        g.drawString(font, "Standing with nations", x, y, TEXT, false);
        ListTag ns = st.getList("nations", Tag.TAG_COMPOUND);
        y += 12;
        int nw = Math.min(130, w / 3), bx = x + nw + 6, bwid = Math.min(120, w / 3);
        for (int i = 0; i < ns.size(); i++) {
            CompoundTag n = ns.getCompound(i);
            int v = n.getInt("v");
            g.drawString(font, font.plainSubstrByWidth(n.getString("name"), nw), x, y, n.getBoolean("war") ? RED : TEXT, false);
            g.fill(bx, y + 1, bx + bwid, y + 8, 0xFF0C1016);
            int mid = bx + bwid / 2;
            g.fill(Math.min(mid, mid + (int) (v * bwid / 200.0)), y + 1, Math.max(mid, mid + (int) (v * bwid / 200.0)), y + 8, (v >= 0 ? GREEN : RED) | 0xFF000000);
            g.drawString(font, String.valueOf(v), bx + bwid + 6, y, TEXT, false);
            y += 10;
            if (n.getBoolean("war")) { y = wrap(g, "   at war with " + n.getString("enemy"), x, y, w, RED); }
            y += 2;
        }
        y += 6;
        y = wrap(g, "Open sales to defense companies: $" + st.getLong("openSold"), x, y, w, TEXT);
        y = wrap(g, "Gun runs delivered: " + st.getInt("ok") + "   caught: " + st.getInt("caught") + "   earned $" + st.getLong("earned"), x, y, w, TEXT);
        return wrap(g, "Heat now: " + Math.round(st.getDouble("heat")) + "/100", x, y, w, DIM);
    }
}
