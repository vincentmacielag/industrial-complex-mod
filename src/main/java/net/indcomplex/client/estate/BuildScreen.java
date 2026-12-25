/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.estate;

import java.util.ArrayList;
import java.util.List;
import net.indcomplex.campus.CampusNet;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.construct.Looks;
import net.indcomplex.estate.Buildings;
import net.indcomplex.landsale.Area;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class BuildScreen extends FitScreen {
    private static final int W = 420, H = 250, LIST = 196, VIEW = 130, ROWS = 14;
    private record Hit(int x, int y, int w, String label, Runnable run) {}
    private final List<Hit> hits = new ArrayList<>();
    private CompoundTag st = new CompoundTag();
    private String say = "";
    private int scroll, look;   // a number from construct/Looks, 0 = standard
    private boolean layouts;

    BuildScreen() { super(Component.literal("Build on your site")); }

    void apply(CompoundTag t) {
        st = t;
        say = t.getString("say");
    }

    @Override protected void init() { fit(W, H); }
    @Override public boolean isPauseScreen() { return false; }

    private void ask(String action, String piece, int skip) {
        CompoundTag t = new CompoundTag();
        if (st.contains("claim")) t.putInt("claim", st.getInt("claim"));
        t.putString("firm", st.getString("firm")); t.putString("piece", piece); t.putInt("skip", skip); t.putInt("look", look);
        BuildClient.send(action, t);
    }

    private void button(int x, int y, int w, String label, Runnable run) { hits.add(new Hit(x, y, w, label, run)); }

    private void nextFirm() {
        ListTag f = st.getList("firms", Tag.TAG_COMPOUND);
        for (int i = 0; i < f.size(); i++)
            if (f.getCompound(i).getString("id").equals(st.getString("firm"))) {
                st.putString("firm", f.getCompound((i + 1) % f.size()).getString("id"));
                break;
            }
        ask("view", st.getString("piece"), 0);
    }

    private String firmName() {
        for (Tag t : st.getList("firms", Tag.TAG_COMPOUND))
            if (((CompoundTag) t).getString("id").equals(st.getString("firm"))) return ((CompoundTag) t).getString("name");
        return "";
    }

    private int lines(GuiGraphics g, String s, int x, int y, int w, int color, int most) {
        int n = 0;
        for (var l : font.split(Component.literal(s), w)) { if (n++ >= most) break; g.drawString(font, l, x, y, color, false); y += 9; }
        return y + 2;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(x, y, x + W, y + H, 0xF0111827);
        g.drawString(font, "Build on your site", x + 6, y + 5, 0xFFFFFFFF, false);
        hits.clear();
        button(x + W - 46, y + 2, 40, "Close", this::onClose);
        button(x + W - 90, y + 2, 40, "Home", net.indcomplex.client.news.TabletApps::home);
        if (!st.contains("list")) {
            lines(g, say, x + 6, y + 28, W - 12, 0xFFFCA5A5, 6);
        } else {
            button(x + 6, y + 18, 94, "Buildings", () -> { layouts = false; scroll = 0; });
            button(x + 102, y + 18, 94, "Ready layouts", () -> { layouts = true; scroll = 0; });
            if (layouts) drawLayouts(g, x, y);
            else drawList(g, x, y);
            drawRight(g, x + LIST + 8, y + 18, mx, my);
        }
        for (Hit h : hits) {
            boolean over = mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + 13;
            g.fill(h.x, h.y, h.x + h.w, h.y + 13, over ? 0xFF4C6E94 : 0xFF33475E);
            g.drawCenteredString(font, font.plainSubstrByWidth(h.label, h.w - 4), h.x + h.w / 2, h.y + 3, 0xFFFFFF);
        }
    }

    private void drawList(GuiGraphics g, int x, int y) {
        ListTag list = st.getList("list", Tag.TAG_COMPOUND);
        scroll = Math.max(0, Math.min(scroll, list.size() - ROWS));
        String chosen = st.getString("piece");
        for (int i = scroll; i < Math.min(list.size(), scroll + ROWS); i++) {
            CompoundTag o = list.getCompound(i);
            String piece = o.getString("piece");
            boolean sel = o.getInt("looks") > 1 ? !chosen.isEmpty() && chosen.startsWith(piece.substring(0, piece.length() - 1)) : piece.equals(chosen);
            button(x + 6, y + 34 + (i - scroll) * 14, LIST - 10, (sel ? "> " : "") + o.getString("label"), () -> ask("view", piece, 0));
        }
        if (scroll + ROWS < list.size()) g.drawString(font, "Scroll for more", x + 6, y + H - 12, 0xFF64748B, false);
    }

    private void drawLayouts(GuiGraphics g, int x, int y) {
        ListTag l = st.getList("layouts", Tag.TAG_COMPOUND);
        if (l.isEmpty()) lines(g, "Ready layouts need a single plot of 192 by 192 blocks (M) or bigger.", x + 6, y + 36, LIST - 10, 0xFFCBD5E1, 4);
        for (int i = 0; i < l.size() && i < ROWS; i++) {
            CompoundTag o = l.getCompound(i);
            button(x + 6, y + 34 + i * 14, LIST - 10, o.getString("label"), () -> {
                CompoundTag d = new CompoundTag();
                d.putInt("claim", st.getInt("claim")); d.putString("layout", o.getString("id")); d.putString("firm", st.getString("firm")); d.putInt("front", 0);
                onClose();
                PacketDistributor.sendToServer(new CampusNet.Req("survey", d));
            });
        }
    }

    private void drawRight(GuiGraphics g, int x, int y, int mx, int my) {
        int w = W - LIST - 14;
        button(x, y, w, "Builder: " + firmName(), this::nextFirm);
        plan(g, x, y + 16, w);
        int ty = y + 16 + VIEW + 3;
        String piece = st.getString("piece");
        CompoundTag entry = null;
        for (Tag t : st.getList("list", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) t;
            String id = o.getString("piece");
            if (!piece.isEmpty() && (o.getInt("looks") > 1 ? piece.startsWith(id.substring(0, id.length() - 1)) : id.equals(piece))) entry = o;
        }
        if (entry == null) {
            ty = lines(g, "Pick a building. Not on a site:", x, ty, w, 0xFFFFFFFF, 1);
            String why = null;
            for (Tag t : st.getList("no", Tag.TAG_STRING)) {
                String[] s = t.getAsString().split(":", 2);
                if (s.length > 1 && mx >= x && mx < x + w && my >= ty && my < ty + 11) why = s[1].trim();
                ty = lines(g, s[0], x, ty, w, 0xFFFCA5A5, 1);
            }
            ty = lines(g, why != null ? why : !say.isEmpty() ? say : "Point at one to see why.", x, ty + 2, w, why != null || say.isEmpty() ? 0xFF94A3B8 : 0xFFFFD27F, 4);
        } else {
            ty = lines(g, entry.getString("size") + " blocks, $" + String.format("%,d", entry.getLong("price")) + " plus ground works", x, ty, w, 0xFFFFFFFF, 3);
            if (entry.getInt("looks") > 1) {
                int k = piece.charAt(piece.length() - 1) - 'a';
                String stem = piece.substring(0, piece.length() - 1);
                button(x, ty, w, "Look: " + Buildings.LOOKS[k] + "  (change)", () -> ask("view", stem + (char) ('a' + (k + 1) % 4), st.getInt("skip")));
                ty += 15;
            } else if (!Looks.of(piece).isEmpty()) {   // the looks of construct/Looks (chip fab, headquarters, ...): same size and price
                button(x, ty, w, "Look: " + Looks.name(Looks.has(piece, look) ? look : 0) + "  (change)", () -> {
                    List<Integer> of = Looks.of(piece);
                    int k = of.indexOf(look) + 1;
                    look = k < of.size() ? of.get(k) : 0;
                });
                ty += 15;
            }
            ty = lines(g, say.isEmpty() ? st.getString("spot") : say, x, ty, w, !say.isEmpty() ? 0xFFFFD27F : st.contains("at") ? 0xFF86EFAC : 0xFFFCA5A5, 3);
            int by = y + H - 36;
            if (st.contains("at")) {
                button(x, by, 100, "Order it here", () -> ask("order", piece, st.getInt("skip")));
                button(x + 104, by, 100, "Another spot", () -> ask("view", piece, st.getInt("skip") + 1));
            } else if (st.getInt("skip") > 0) button(x, by, 100, "First spot", () -> ask("view", piece, 0));
        }
    }

    /** North-up plan: land green, buildings grey, the offered spot yellow with its road, you as a dot. */
    private void plan(GuiGraphics g, int x, int y, int w) {
        g.fill(x, y, x + w, y + VIEW, 0xFF1F2937);
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Tag t : st.getList("land", Tag.TAG_COMPOUND)) {
            Area a = Area.fromTag((CompoundTag) t);
            x0 = Math.min(x0, a.x0()); z0 = Math.min(z0, a.z0()); x1 = Math.max(x1, a.x1()); z1 = Math.max(z1, a.z1());
        }
        if (x1 < x0) return;
        double s = Math.min((w - 6.0) / (x1 - x0 + 1), (VIEW - 6.0) / (z1 - z0 + 1));
        int ox = x + (int) (w - (x1 - x0 + 1) * s) / 2, oy = y + (int) (VIEW - (z1 - z0 + 1) * s) / 2;
        for (Tag t : st.getList("land", Tag.TAG_COMPOUND)) box(g, Area.fromTag((CompoundTag) t), x0, z0, ox, oy, s, 0xFF2F5D3A);
        for (Tag t : st.getList("lots", Tag.TAG_COMPOUND)) {
            Area a = Area.fromTag((CompoundTag) t);
            box(g, new Area(Math.max(a.x0(), x0), Math.max(a.z0(), z0), Math.min(a.x1(), x1), Math.min(a.z1(), z1)), x0, z0, ox, oy, s, 0xFF4F7A58);
        }
        for (Tag t : st.getList("roads", Tag.TAG_COMPOUND)) box(g, Area.fromTag((CompoundTag) t), x0, z0, ox, oy, s, 0xFF4B5563);
        for (Tag t : st.getList("built", Tag.TAG_COMPOUND)) box(g, Area.fromTag((CompoundTag) t), x0, z0, ox, oy, s, 0xFF94A3B8);
        if (st.contains("at")) box(g, Area.fromTag(st.getCompound("at")), x0, z0, ox, oy, s, 0xFFFBBF24);
        int px = ox + (int) ((st.getInt("px") - x0) * s), pz = oy + (int) ((st.getInt("pz") - z0) * s);
        if (px > x && px < x + w && pz > y && pz < y + VIEW) { g.fill(px - 2, pz - 2, px + 3, pz + 3, 0xFF000000); g.fill(px - 1, pz - 1, px + 2, pz + 2, 0xFFFDE047); }
    }

    private void box(GuiGraphics g, Area a, int x0, int z0, int ox, int oy, double s, int color) {
        g.fill(ox + (int) ((a.x0() - x0) * s), oy + (int) ((a.z0() - z0) * s), ox + (int) Math.ceil((a.x1() - x0 + 1) * s), oy + (int) Math.ceil((a.z1() - z0 + 1) * s), color);
    }

    @Override protected boolean click(double mx, double my, int b) {
        for (Hit h : List.copyOf(hits))
            if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + 13) { h.run.run(); return true; }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        scroll -= (int) Math.signum(dy);
        return true;
    }
}
