/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.energy;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.energy.parts.EnergyNet;
import net.indcomplex.energy.parts.PlantMarket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;

/** Tablet app "Power Plants": plant list, what each plant buys at what price now, open contracts and a map with pins. Dark tablet look, 424 x 236 (smaller windows: scaled). */
public class PowerPlantsScreen extends net.indcomplex.client.news.FitScreen {
    static final int W = 424, H = 236, TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24, BLUE = 0xFF60A5FA, PANEL = 0xFF1B2230, BG = 0xFF111722;
    private static final Map<String, Integer> COLOR = new HashMap<>();
    static {
        COLOR.put("nuclear", 0xFF4ADE80); COLOR.put("coal", 0xFF9CA3AF); COLOR.put("gas", 0xFFFB923C); COLOR.put("hydro", 0xFF38BDF8); COLOR.put("wind", 0xFFE5E7EB);
        COLOR.put("solar", 0xFFFACC15); COLOR.put("geothermal", 0xFFF87171); COLOR.put("oil", 0xFFA78BFA); COLOR.put("biomass", 0xFF84CC16);
    }
    private CompoundTag st = new CompoundTag();
    private String tab = "buys", sel = "", group = "";
    private static final String[][] GROUPS = {{"All", ""}, {"Spares", "spares"}, {"Major", "major"}, {"Sets", "sets"}};
    private int px, py, scroll;
    private final net.indcomplex.client.news.Scroll goods = new net.indcomplex.client.news.Scroll(), deals = new net.indcomplex.client.news.Scroll();
    private int[][] pinBox = new int[0][];

    public PowerPlantsScreen() { super(Component.literal("Power Plants")); }

    public void apply(CompoundTag t) { st = t; if (t.contains("detail")) sel = t.getCompound("detail").getString("key"); rebuildWidgets(); }
    private ListTag plants() { return st.getList("plants", Tag.TAG_COMPOUND); }
    private CompoundTag detail() { return st.getCompound("detail"); }
    private CompoundTag plant(String key) { for (Tag x : plants()) if (((CompoundTag) x).getString("key").equals(key)) return (CompoundTag) x; return new CompoundTag(); }

    @Override protected void init() {
        fit(W, H);
        px = (width - W) / 2; py = (height - H) / 2;
        addRenderableWidget(Button.builder(Component.literal("Home"), b -> TabletApps.home()).bounds(px + W - 52, py + 4, 46, 14).build());
        tabButton("Buys", "buys", px + 156, py + 24, 50); tabButton("Contracts", "orders", px + 208, py + 24, 62); tabButton("Map", "map", px + 272, py + 24, 40);
        if (tab.equals("buys")) {
            int bx = px + 156;
            for (String[] g : GROUPS) {
                Button b = Button.builder(Component.literal(g[0]), t -> { group = g[1]; goods.off = 0; rebuildWidgets(); }).bounds(bx, py + 43, 44, 12).build();
                b.active = !group.equals(g[1]); addRenderableWidget(b); bx += 46;
            }
        }
    }
    private void tabButton(String l, String id, int x, int y, int w) { Button b = Button.builder(Component.literal(l), t -> { tab = id; rebuildWidgets(); }).bounds(x, y, w, 16).build(); b.active = !tab.equals(id); addRenderableWidget(b); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        g.fill(px, py, px + W, py + H, BG); g.renderOutline(px, py, W, H, 0xFF2A3446);
        g.drawString(font, "Power Plants", px + 8, py + 8, TEXT, false);
        g.drawString(font, "Prices: grade B now. Grade A pays 30% more", px + 156, py + H - 12, DIM, false);
        // plant list
        ListTag pl = plants(); int rows = (H - 32) / 20;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, pl.size() - rows)));
        g.fill(px + 6, py + 24, px + 150, py + H - 6, PANEL);
        if (pl.isEmpty()) g.drawString(font, st.isEmpty() ? "Loading..." : "No plants yet", px + 12, py + 30, DIM, false);
        for (int i = 0; i < rows && i + scroll < pl.size(); i++) {
            CompoundTag p = pl.getCompound(i + scroll); int y = py + 26 + i * 20; boolean on = p.getString("key").equals(sel);
            if (on) g.fill(px + 7, y, px + 149, y + 19, 0xFF2B3A52);
            g.fill(px + 9, y + 3, px + 13, y + 16, COLOR.getOrDefault(p.getString("type"), TEXT));
            g.drawString(font, font.plainSubstrByWidth(p.getString("title"), 108), px + 17, y + 2, on ? TEXT : 0xFFCBD5E1, false);
            boolean bad = !p.getBoolean("run") || !p.getList("urgent", Tag.TAG_STRING).isEmpty();
            g.drawString(font, font.plainSubstrByWidth(p.getString("nation").replaceAll(" [A-Za-z]+$", "") + ", " + String.format("%.1f km", 0.001 * Math.hypot(p.getInt("x") - st.getInt("px"), p.getInt("z") - st.getInt("pz"))), 121), px + 17, y + 10, DIM, false);
            if (bad) g.drawString(font, "!", px + 140, y + 2, RED, false);
            if (p.getInt("orders") > 0) g.drawString(font, "" + p.getInt("orders"), px + 140, y + 10, BLUE, false);
        }
        net.indcomplex.client.news.Scroll pb = new net.indcomplex.client.news.Scroll();
        pb.off = scroll; pb.set(pl.size(), rows); pb.bar(g, px + 151, py + 26, rows * 20 - 2);
        CompoundTag cur = plant(sel); CompoundTag d = detail();
        if (!cur.isEmpty()) {
            g.drawString(font, cur.getString("title") + ", " + cur.getString("nation"), px + 156, py + 8, TEXT, false);
            String s = !cur.getBoolean("run") ? "SHUT DOWN" : cur.getList("urgent", Tag.TAG_STRING).isEmpty() ? "running" : "urgent: " + urgent(cur);
            g.drawString(font, s, px + 318, py + 28, !cur.getBoolean("run") || s.startsWith("urgent") ? RED : GREEN, false);
        }
        int rx = px + 156, ry = py + 46;
        if (tab.equals("buys")) buys(g, d, rx, ry + 12);
        else if (tab.equals("orders")) orders(g, d, rx, ry);
        else map(g, mx, my, rx, ry);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
    }
    private String urgent(CompoundTag cur) { StringBuilder sb = new StringBuilder(); for (Tag x : cur.getList("urgent", Tag.TAG_STRING)) { if (sb.length() > 0) sb.append(", "); sb.append(x.getAsString()); } return font.plainSubstrByWidth(sb.toString(), 90); }

    private void buys(GuiGraphics g, CompoundTag d, int x, int y) {
        g.drawString(font, "Buys", x, y, DIM, false); g.drawString(font, "S", x + 140, y, DIM, false); g.drawString(font, "M", x + 182, y, DIM, false); g.drawString(font, "L", x + 224, y, DIM, false);
        ListTag bs = new ListTag();
        for (Tag t : d.getList("buys", Tag.TAG_COMPOUND)) if (group.isEmpty() || group.equals(((CompoundTag) t).getString("g"))) bs.add(t.copy());
        if (bs.isEmpty() && !d.isEmpty()) g.drawString(font, "This plant buys nothing in this group.", x, y + 13, DIM, false);
        if (d.getBoolean("cert")) g.drawString(font, "Certified A/B only", x + 50, y, AMBER, false);
        int room = (py + H - 16 - y - 11) / 12;
        goods.set(bs.size(), room);
        goods.bar(g, px + W - 5, y + 11, room * 12 - 2);
        for (int i = goods.off; i < bs.size() && i < goods.off + room; i++) {
            CompoundTag b = bs.getCompound(i); int yy = y + 11 + (i - goods.off) * 12;
            if (i % 2 == 0) g.fill(x - 2, yy - 1, x + 266, yy + 10, 0xFF161D2A);
            boolean u = b.getBoolean("u");
            g.drawString(font, (u ? "! " : "") + font.plainSubstrByWidth(b.getString("t"), 134), x, yy, u ? RED : TEXT, false);
            long[] pr = b.getLongArray("p"); int[] dm = b.getIntArray("d");
            for (int s = 0; s < 3 && s < pr.length; s++) {
                String v = "$" + pr[s]; int col = dm[s] >= 85 ? GREEN : dm[s] >= 65 ? AMBER : RED;
                g.drawString(font, v, x + 140 + s * 42, yy, col, false);
            }
        }
    }
    private void orders(GuiGraphics g, CompoundTag d, int x, int y) {
        ListTag os = d.getList("orders", Tag.TAG_COMPOUND);
        if (os.isEmpty()) { g.drawString(font, "No open contracts here right now.", x, y + 4, DIM, false); g.drawString(font, "New ones turn up every day.", x, y + 16, DIM, false); return; }
        int total = 0;
        for (Tag t : os) total += 13 + 10 * ((CompoundTag) t).getList("lines", Tag.TAG_COMPOUND).size();
        int room = py + H - 16 - y;
        deals.set(total, room);
        deals.bar(g, px + W - 5, y, room);
        int yy = y - deals.off;
        clip(g, x - 2, y, px + W - 6, y + room);
        for (int i = 0; i < os.size(); i++) {
            CompoundTag o = os.getCompound(i); ListTag ls = o.getList("lines", Tag.TAG_COMPOUND);
            g.drawString(font, PlantMarket.SCALE_NAME[Math.max(0, Math.min(2, o.getInt("scale")))] + "  $" + o.getLong("pay") + "  " + o.getInt("days") + " d left", x, yy, AMBER, false); yy += 10;
            for (Tag t : ls) { CompoundTag l = (CompoundTag) t; boolean full = l.getInt("d") >= l.getInt("q");
                g.drawString(font, "  " + l.getInt("d") + "/" + l.getInt("q") + "  " + font.plainSubstrByWidth(l.getString("n"), 150) + "  $" + l.getLong("u") + " each", x, yy, full ? GREEN : TEXT, false); yy += 10; }
            yy += 3;
        }
        g.disableScissor();
    }
    private void map(GuiGraphics g, int mx, int my, int x, int y) {
        int w = 262, h = 168; g.fill(x, y, x + w, y + h, 0xFF16202E); g.renderOutline(x, y, w, h, 0xFF2A3446);
        ListTag pl = plants(); int minX = st.getInt("px"), maxX = minX, minZ = st.getInt("pz"), maxZ = minZ;
        for (Tag t : pl) { CompoundTag p = (CompoundTag) t; minX = Math.min(minX, p.getInt("x")); maxX = Math.max(maxX, p.getInt("x")); minZ = Math.min(minZ, p.getInt("z")); maxZ = Math.max(maxZ, p.getInt("z")); }
        double sx = (w - 20) / (double) Math.max(1, maxX - minX), sz = (h - 20) / (double) Math.max(1, maxZ - minZ), s = Math.min(sx, sz);
        pinBox = new int[pl.size()][];
        for (int i = 0; i < pl.size(); i++) {
            CompoundTag p = pl.getCompound(i); int bx = x + 10 + (int) ((p.getInt("x") - minX) * s), bz = y + 10 + (int) ((p.getInt("z") - minZ) * s);
            boolean on = p.getString("key").equals(sel); pinBox[i] = new int[]{bx - 4, bz - 4, bx + 4, bz + 4};
            g.fill(bx - 3, bz - 3, bx + 4, bz + 4, 0xFF000000); g.fill(bx - 2, bz - 2, bx + 3, bz + 3, COLOR.getOrDefault(p.getString("type"), TEXT));
            if (!p.getBoolean("run")) g.fill(bx - 1, bz - 1, bx + 2, bz + 2, RED);
            if (on) g.renderOutline(bx - 5, bz - 5, 11, 11, TEXT);
        }
        int ppx = x + 10 + (int) ((st.getInt("px") - minX) * s), ppz = y + 10 + (int) ((st.getInt("pz") - minZ) * s);
        g.fill(ppx - 4, ppz, ppx + 5, ppz + 1, 0xFFFFFFFF); g.fill(ppx, ppz - 4, ppx + 1, ppz + 5, 0xFFFFFFFF);
        g.drawString(font, "+ you", x + 4, y + h - 11, DIM, false);
        for (int i = 0; i < pl.size(); i++) if (mx >= pinBox[i][0] && mx <= pinBox[i][2] && my >= pinBox[i][1] && my <= pinBox[i][3]) {
            CompoundTag p = pl.getCompound(i); g.renderTooltip(font, Component.literal(p.getString("title") + ", " + p.getString("nation")), mx, my);
        }
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (super.click(mx, my, b)) return true;
        ListTag pl = plants();
        if (mx >= px + 6 && mx <= px + 150 && my >= py + 26) {
            int i = (int) ((my - py - 26) / 20) + scroll;
            if (i >= 0 && i < pl.size()) { pick(pl.getCompound(i).getString("key")); return true; }
        }
        if (tab.equals("map")) for (int i = 0; i < pinBox.length && i < pl.size(); i++)
            if (mx >= pinBox[i][0] && mx <= pinBox[i][2] && my >= pinBox[i][1] && my <= pinBox[i][3]) { pick(pl.getCompound(i).getString("key")); return true; }
        return false;
    }
    private void pick(String key) { sel = key; PacketDistributor.sendToServer(new EnergyNet.Req("plant", key)); }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (mx < px + 154) scroll -= (int) Math.signum(dy); else if (tab.equals("orders")) deals.wheel(dy, 20); else if (tab.equals("buys")) goods.wheel(dy, 2);
        return true;
    }
    @Override public void onClose() { TabletApps.home(); }
    @Override public boolean isPauseScreen() { return false; }
}
