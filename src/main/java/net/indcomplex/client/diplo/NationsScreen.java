/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.diplo;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.factions.Diplo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;


/** Tablet app "Nations": your standing with every nation, how the nations get on, and what you can do about it. */
public class NationsScreen extends net.indcomplex.client.news.FitScreen {
    static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24, BLUE = 0xFF60A5FA;
    private static final int W = 430, H = 262;
    static final ResourceLocation MAP = ResourceLocation.fromNamespaceAndPath("indcomplex", "textures/gui/nations_map.png");

    private CompoundTag st = new CompoundTag();
    private String tab = "standing";
    private int sel = 0, tgt = 1, act = 0;
    private int px, py;
    private String note = "";
    static int mapW = -2, mapH;
    private final NationsMapView mv = new NationsMapView();
    private static final int MAPX = 136, MAPY = 46;
    private static int cw(int n) { return n > 9 ? 21 : n > 7 ? 27 : 30; }
    private static int chh(int n) { return n > 9 ? 14 : n > 7 ? 19 : 21; }
    private static int lw(int n) { return n > 9 ? 50 : n > 7 ? 62 : 74; }
    private int rowH() { return Math.min(28, (H - 30) / Math.max(1, nations().size())); }

    public NationsScreen() { super(Component.literal("Nations")); }

    public void apply(CompoundTag t) {
        if (System.getenv("INDC_PAD") != null) t = pad(t, Integer.parseInt(System.getenv("INDC_PAD")));   // layout test only: pretend there are more nations
        st = t;
        String m = t.getString("msg");
        if (!m.isEmpty()) note = m;
        rebuildWidgets();
    }
    private static CompoundTag pad(CompoundTag t, int extra) {
        CompoundTag c = t.copy(); ListTag l = c.getList("nations", Tag.TAG_COMPOUND); int n = l.size(); int[] g = c.getIntArray("rel");
        int m = n + extra; int[] g2 = new int[m * m];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) g2[i * m + j] = g.length >= n * n ? g[i * n + j] : 0;
        for (int k = 0; k < extra; k++) { CompoundTag x = l.getCompound(k % n).copy(); x.putString("id", "pad" + k); x.putString("name", "Padland Number " + k); x.putInt("v", 10 * k - 20); l.add(x); }
        c.putIntArray("rel", g2); c.put("nations", l); return c;
    }
    private ListTag nations() { return st.getList("nations", Tag.TAG_COMPOUND); }
    private CompoundTag nat(int i) { ListTag l = nations(); return l.isEmpty() ? new CompoundTag() : l.getCompound(Math.floorMod(i, l.size())); }
    private void req(String action) { PacketDistributor.sendToServer(new Diplo.ReqPayload(action, nat(sel).getString("id"), nat(tgt).getString("id"))); }

    static boolean hasMap() {
        if (mapW == -2) {
            mapW = -1;
            try {
                var res = Minecraft.getInstance().getResourceManager().getResource(MAP);
                if (res.isPresent()) try (var in = res.get().open(); var img = com.mojang.blaze3d.platform.NativeImage.read(in)) { mapW = img.getWidth(); mapH = img.getHeight(); }
            } catch (Exception ignored) {}
        }
        return mapW > 0;
    }

    @Override protected void init() {
        fit(W, H);
        px = (width - W) / 2; py = (height - H) / 2;
        addRenderableWidget(Button.builder(Component.literal("Home"), b -> TabletApps.home()).bounds(px + W - 52, py + 4, 46, 14).build());
        if (st.isEmpty()) return;
        int tx = px + 136;
        tab("Standing", "standing", tx, py + 24, 56);
        tab("Relations", "relations", tx + 58, py + 24, 58);
        tab("Actions", "actions", tx + 118, py + 24, 52);
        tab("Policy", "policy", tx + 172, py + 24, 48);
        tab("Map", "map", tx + 222, py + 24, 36);
        int rx = px + 136, ry = py + 46;
        if (tab.equals("standing")) {
            CompoundTag n = nat(sel);
            boolean hc = n.contains("cx");
            Button way = Button.builder(Component.literal("Show me the way"), b -> { DiploClient.setTarget(n.getString("name") + " capital", n.getInt("cx"), n.getInt("cz")); note = "Look for the arrow at the top of your screen."; }).bounds(rx, py + H - 22, 100, 16).build();
            way.active = hc; addRenderableWidget(way);
            if (DiploClient.hasTarget()) addRenderableWidget(Button.builder(Component.literal("Stop"), b -> { DiploClient.clearTarget(); rebuildWidgets(); }).bounds(rx + 104, py + H - 22, 40, 16).build());
        } else if (tab.equals("map")) {
            int bx = rx + NationsMapView.VIEW + 8, by = ry + 100;
            addRenderableWidget(Button.builder(Component.literal("+"), b -> mv.zoomBy(1.6)).bounds(bx, by, 26, 14).build());
            addRenderableWidget(Button.builder(Component.literal("-"), b -> mv.zoomBy(1 / 1.6)).bounds(bx + 30, by, 26, 14).build());
            addRenderableWidget(Button.builder(Component.literal("Me"), b -> mv.centreOnMe()).bounds(bx + 60, by, 26, 14).build());
            Button wp = Button.builder(Component.literal("Set waypoint"), b -> { var pk = mv.picked(); if (pk != null) { DiploClient.setTarget(pk.name, pk.x, pk.z); note = "Waypoint set: arrow at the top of your screen."; } }).bounds(bx, by + 18, 86, 14).build();
            wp.active = mv.picked() != null; addRenderableWidget(wp);
            addRenderableWidget(Button.builder(Component.literal("Full map"), b -> WorldMapScreen.open()).bounds(bx, by + 52, 86, 14).build());
            if (DiploClient.hasTarget()) addRenderableWidget(Button.builder(Component.literal("Clear waypoint"), b -> { DiploClient.clearTarget(); rebuildWidgets(); }).bounds(bx, by + 34, 86, 14).build());
        } else if (tab.equals("actions")) {
            addRenderableWidget(Button.builder(Component.literal("With: " + nat(tgt).getString("name")), b -> { do { tgt++; } while (Math.floorMod(tgt, Math.max(2, nations().size())) == sel); rebuildWidgets(); }).bounds(rx, ry, 150, 16).build());
            ListTag al = st.getList("acts", Tag.TAG_COMPOUND);
            for (int i = 0; i < al.size(); i++) {
                final int idx = i;
                Button b = Button.builder(Component.literal(al.getCompound(i).getString("label")), x -> { act = idx; rebuildWidgets(); }).bounds(rx, ry + 20 + i * 17, 150, 15).build();
                b.active = act != i; addRenderableWidget(b);
            }
            if (!al.isEmpty()) {
                CompoundTag a = al.getCompound(Math.min(act, al.size() - 1));
                int cost = a.getInt("cost");
                Button go = Button.builder(Component.literal(a.getInt("wait") > 0 ? "Wait " + a.getInt("wait") + " s" : cost > 0 ? "Confirm: pay $" + cost : "Confirm"), x -> req(a.getString("id"))).bounds(rx + 160, py + H - 22, 124, 16).build();
                net.indcomplex.client.MenuUi.why(go, a.getInt("wait") <= 0 && st.getLong("balance") >= cost, a.getInt("wait") > 0 ? "Too soon after the last one." : "You need $" + cost + "."); addRenderableWidget(go);
            }
        }
    }
    private void tab(String label, String id, int x, int y, int w) {
        Button b = Button.builder(Component.literal(label), t -> { tab = id; rebuildWidgets(); }).bounds(x, y, w, 16).build();
        b.active = !tab.equals(id); addRenderableWidget(b);
    }

    static String word(int v) { return v <= -60 ? "Hated" : v <= -30 ? "Hostile" : v <= -10 ? "Cold" : v < 20 ? "Neutral" : v < 60 ? "Friendly" : "Ally"; }
    static int wordColor(int v) { return v <= -60 ? 0xFFDC2626 : v <= -30 ? RED : v <= -10 ? 0xFFFB923C : v < 20 ? 0xFFCBD5E1 : v < 60 ? 0xFF86EFAC : GREEN; }

    /** state of a pair: War, Truce, Alliance, Tense or Neutral */
    private String pairState(int i, int j) {
        String a = nat(i).getString("id"), b = nat(j).getString("id");
        String wa = st.getString("warA"), wb = st.getString("warB");
        if (!wa.isEmpty() && ((wa.equals(a) && wb.equals(b)) || (wa.equals(b) && wb.equals(a)))) return "War";
        ListTag tr = st.getList("truces", Tag.TAG_COMPOUND);
        for (int k = 0; k < tr.size(); k++) { CompoundTag c = tr.getCompound(k); String x = c.getString("a"), y = c.getString("b"); if ((x.equals(a) && y.equals(b)) || (x.equals(b) && y.equals(a))) return "Truce"; }
        int v = rel(i, j);
        if ((a.equals("dust_reckoning") || b.equals("dust_reckoning")) && v <= -85) return "War";
        return v >= 60 ? "Alliance" : v <= -21 ? "Tense" : "Neutral";
    }
    private int rel(int i, int j) { int[] g = st.getIntArray("rel"); int n = nations().size(); return i == j || g.length < n * n ? 0 : g[i * n + j]; }
    private static int stateColor(String s) { return switch (s) { case "War" -> 0xFFDC2626; case "Truce" -> BLUE; case "Alliance" -> GREEN; case "Tense" -> AMBER; default -> 0xFF64748B; }; }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x90000000);
        g.fill(px - 1, py - 1, px + W + 1, py + H + 1, 0xFF000000);
        g.fill(px, py, px + W, py + H, 0xF0141922);
        g.fill(px, py, px + W, py + 22, 0xFF1E2A3A);
        g.pose().pushPose(); g.pose().translate(px + 8, py + 6, 0); g.pose().scale(1.25f, 1.25f, 1f);
        g.drawString(font, "Nations", 0, 0, TEXT, false); g.pose().popPose();
        g.drawString(font, "Balance $" + st.getLong("balance"), px + 120, py + 7, GREEN, false);
        if (st.isEmpty()) { g.drawString(font, "Loading...", px + 150, py + 100, DIM, false); super.draw(g, mx, my, pt); return; }
        // nation list
        ListTag ns = nations();
        for (int i = 0; i < ns.size(); i++) {
            CompoundTag n = ns.getCompound(i);
            int rh = rowH(), y = py + 25 + i * rh, x = px + 6, bh = rh - 2;
            boolean on = i == sel, hov = mx >= x && mx < x + 124 && my >= y && my < y + bh;
            g.fill(x, y, x + 124, y + bh, on ? 0xFF2C3A4E : hov ? 0xFF222E3F : 0xFF1A2230);
            g.fill(x, y, x + 3, y + bh, n.getInt("color"));
            int v = n.getInt("v");
            g.drawString(font, font.plainSubstrByWidth(n.getString("name"), 110), x + 7, y + (bh > 22 ? 3 : 2), TEXT, false);
            g.drawString(font, word(v) + "  " + (v > 0 ? "+" : "") + v, x + 7, y + (bh > 22 ? 14 : 10), wordColor(v), false);
        }
        int rx = px + 136;
        if (tab.equals("standing")) drawStanding(g, rx, py + 46);
        else if (tab.equals("relations")) drawRelations(g, rx, py + 46, mx, my);
        else if (tab.equals("actions")) drawActions(g, rx + 160, py + 46);
        else if (tab.equals("map")) drawMap(g, rx, py + 46);
        else if (tab.equals("policy")) drawPolicy(g, rx, py + 46);
        if (!note.isEmpty()) g.drawString(font, font.plainSubstrByWidth(note, 284), px + 136, py + H - (tab.equals("relations") || tab.equals("map") || tab.equals("policy") ? 12 : 32), AMBER, false);
        super.draw(g, mx, my, pt);
    }

    private void drawStanding(GuiGraphics g, int x, int y) {
        CompoundTag n = nat(sel);
        int v = n.getInt("v");
        g.drawString(font, n.getString("name"), x, y, n.getInt("color") | 0xFF000000, false);
        g.drawString(font, "Leader: " + n.getString("leader"), x + 160, y, DIM, false);
        int bw = 284, by = y + 14;
        g.fill(x - 1, by - 1, x + bw + 1, by + 11, 0xFF000000);
        g.fill(x, by, x + bw, by + 10, 0xFF263040);
        int mid = x + bw / 2, pos = x + (int) ((v + 100) / 200f * bw);
        g.fill(Math.min(mid, pos), by, Math.max(mid, pos), by + 10, wordColor(v) | 0xFF000000);
        g.fill(mid, by - 2, mid + 1, by + 12, 0xFFFFFFFF);
        g.fill(pos - 1, by - 3, pos + 2, by + 13, 0xFFFFFFFF);
        g.drawString(font, word(v) + " (" + v + ")", x, by + 15, wordColor(v), false);
        int hostile = st.getInt("hostile");
        int lines = 0, ty = by + 28;
        String[] perk = {
                "Contract pay: " + (100 + v / 2) + "% of the listed price.",
                v < hostile ? "Guards: they attack you on sight in their land." : "Guards: they leave you alone unless provoked.",
                v < -40 ? "Contracts: closed to you (need -40 or better)." : "Contracts: open at their quartermaster.",
                v <= -60 ? "Shops: they refuse to serve you." : "Shops: they serve you.",
                v >= 25 ? "Diplomacy: you can broker deals for them." : "Diplomacy: you need 25+ to broker deals.",
                n.getBoolean("cit") ? (v < 25 ? "Citizen: papers at risk (lost below 0)." : "Citizen: cheaper shops, licences, fast pardons.") : v >= 60 ? "Citizenship: open, $" + n.getInt("citPrice") + " at their quartermaster." : "Citizenship: needs standing 60+, $" + n.getInt("citPrice") + ".",
        };
        boolean[] bad = {v < 0, v < hostile, v < -40, v <= -60, false, n.getBoolean("cit") && v < 25};   // red only for lines that hurt you
        for (String p : perk) { g.drawString(font, p, x, ty + lines * 10, bad[lines] ? 0xFFFCA5A5 : TEXT, false); lines++; }
        if (n.contains("agr")) g.drawString(font, font.plainSubstrByWidth("Supply deal: " + n.getString("agr"), 285), x, ty + lines * 10, 0xFF7CE0D0, false);
        ty += 66;
        g.drawString(font, "Why it changed:", x, ty, DIM, false);
        ListTag why = n.getList("why", Tag.TAG_STRING);
        if (why.isEmpty()) g.drawString(font, "Nothing yet.", x, ty + 11, DIM, false);
        for (int i = 0; i < why.size(); i++) g.drawString(font, font.plainSubstrByWidth(why.getString(i), 285), x, ty + 11 + i * 10, TEXT, false);
        // distance
        Minecraft mc = Minecraft.getInstance();
        if (n.contains("cx") && mc.player != null) {
            double dx = n.getInt("cx") - mc.player.getX(), dz = n.getInt("cz") - mc.player.getZ();
            g.drawString(font, "Capital " + (int) Math.sqrt(dx * dx + dz * dz) + " blocks away", x + 150, py + H - 18, TEXT, false);
        } else g.drawString(font, "Capital: not built yet.", x + 150, py + H - 18, DIM, false);
        String w = st.getString("warA");
        if (!w.isEmpty() && (w.equals(n.getString("id")) || st.getString("warB").equals(n.getString("id")))) g.drawString(font, "AT WAR", x + 232, y, 0xFFDC2626, false);
    }

    private void drawRelations(GuiGraphics g, int x, int y, int mx, int my) {
        ListTag ns = nations();
        int n = ns.size(), cw = cw(n), ch = chh(n), lw = lw(n);
        for (int j = 0; j < n; j++) {
            int cx = x + lw + j * cw;
            g.fill(cx + 1, y, cx + cw - 1, y + 3, ns.getCompound(j).getInt("color"));
            String ab = ns.getCompound(j).getString("name"); ab = ab.substring(0, Math.min(3, ab.length()));
            g.drawString(font, ab, cx + 4, y + 6, DIM, false);
        }
        y += 18;
        for (int i = 0; i < n; i++) {
            int ry = y + i * ch;
            g.fill(x, ry + 1, x + 3, ry + ch - 1, ns.getCompound(i).getInt("color"));
            g.drawString(font, font.plainSubstrByWidth(ns.getCompound(i).getString("name"), lw - 6), x + 6, ry + (ch - 8) / 2, i == sel ? TEXT : DIM, false);
            for (int j = 0; j < n; j++) {
                int cx = x + lw + j * cw;
                if (i == j) { g.fill(cx + 1, ry + 1, cx + cw - 1, ry + ch - 1, 0xFF0F141C); continue; }
                String s = pairState(i, j);
                int c = stateColor(s);
                boolean pick = (i == sel && j == tgt) || (j == sel && i == tgt);
                g.fill(cx + 1, ry + 1, cx + cw - 1, ry + ch - 1, pick ? 0xFFFFFFFF : 0xFF000000);
                g.fill(cx + 2, ry + 2, cx + cw - 2, ry + ch - 2, (c & 0x00FFFFFF) | 0xFF000000);
                g.fill(cx + 2, ry + 2, cx + cw - 2, ry + ch - 2, 0x99141922);
                String t = s.equals("War") ? "WAR" : s.equals("Truce") ? "TRC" : (rel(i, j) > 0 ? "+" : "") + rel(i, j);
                g.drawString(font, t, cx + cw / 2 - font.width(t) / 2, ry + (ch - 8) / 2, c | 0xFF000000, false);
            }
        }
        int ly = y + n * ch + 4;
        String[] names = {"War", "Tense", "Neutral", "Alliance", "Truce"};
        int lx = x;
        for (String s : names) { g.fill(lx, ly + 1, lx + 7, ly + 8, stateColor(s)); g.drawString(font, s, lx + 10, ly, TEXT, false); lx += 12 + font.width(s) + 8; }
        g.drawString(font, "Click a square to pick two nations for the Actions page.", x, ly + 12, DIM, false);
        if (n > 7 && n <= 9) g.drawString(font, "Last row: the Dust Reckoning, not a nation.", x, ly + 22, DIM, false);
        String wa = st.getString("warA");
        if (!wa.isEmpty()) {
            g.drawString(font, "At war: " + nameOf(wa) + " vs " + nameOf(st.getString("warB")) + " (until day " + st.getLong("warEnd") + ")", x, ly + 24, 0xFFFCA5A5, false);
        } else g.drawString(font, "No war right now.", x, ly + 24, DIM, false);
    }
    private String nameOf(String id) { for (int i = 0; i < nations().size(); i++) if (nat(i).getString("id").equals(id)) return nat(i).getString("name"); return id; }

    private void drawActions(GuiGraphics g, int x, int y) {
        ListTag al = st.getList("acts", Tag.TAG_COMPOUND);
        if (al.isEmpty()) return;
        CompoundTag a = al.getCompound(Math.min(act, al.size() - 1));
        boolean one = a.getString("id").equals("gift");
        String head = one ? nat(sel).getString("name") : nat(sel).getString("name") + "  ->  " + nat(tgt).getString("name");
        g.drawString(font, font.plainSubstrByWidth(head, 124), x, y, TEXT, false);
        g.drawString(font, a.getString("label"), x, y + 12, AMBER, false);
        int yy = y + 26;
        for (FormattedCharSequence l : font.split(FormattedText.of(a.getString("how")), 124)) { g.drawString(font, l, x, yy, TEXT, false); yy += 10; }
        yy += 4;
        g.drawString(font, "Cost: " + (a.getInt("cost") > 0 ? "$" + a.getInt("cost") : "free"), x, yy, a.getInt("cost") > st.getLong("balance") ? RED : GREEN, false); yy += 10;
        if (a.getInt("min") > -100) { g.drawString(font, "Standing needed: " + a.getInt("min") + "+", x, yy, DIM, false); yy += 10; }
        if (a.getInt("caught") > 0) { g.drawString(font, "Risk of being caught: " + a.getInt("caught") + "%", x, yy, AMBER, false); yy += 10; }
        g.drawString(font, "Cooldown: " + a.getInt("cd") + " min", x, yy, DIM, false); yy += 12;
        String m = st.getString("mission");
        if (!m.isEmpty()) for (FormattedCharSequence l : font.split(FormattedText.of(m), 124)) { g.drawString(font, l, x, yy, BLUE, false); yy += 10; }
    }


    private void drawPolicy(GuiGraphics g, int x, int y) {
        CompoundTag n = nat(sel);
        g.drawString(font, n.getString("name"), x, y, n.getInt("color") | 0xFF000000, false);
        int yy = y + 12;
        g.drawString(font, "Abroad: " + n.getString("pf"), x, yy, AMBER, false); yy += 10;
        for (FormattedCharSequence l : font.split(FormattedText.of(n.getString("pft")), 284)) { g.drawString(font, l, x, yy, TEXT, false); yy += 10; }
        g.drawString(font, "At home: " + n.getString("pd"), x, yy + 2, AMBER, false); yy += 12;
        for (FormattedCharSequence l : font.split(FormattedText.of(n.getString("pdt")), 284)) { g.drawString(font, l, x, yy, TEXT, false); yy += 10; }
        yy += 4;
        g.drawString(font, "What it means for you:", x, yy, DIM, false); yy += 11;
        ListTag pk = n.getList("perks", Tag.TAG_STRING);
        for (int i = 0; i < pk.size(); i++) for (FormattedCharSequence l : font.split(FormattedText.of(pk.getString(i)), 280)) { if (yy < py + H - 24) g.drawString(font, l, x, yy, TEXT, false); yy += 10; }
    }

    private void drawMap(GuiGraphics g, int x, int y) {
        mv.draw(g, font, hasMap() ? MAP : null, mapW, mapH, x, y, nations());
        drawMapSide(g, x + NationsMapView.VIEW + 8, y);
        g.drawString(font, "Towns appear once you have been near them.", x, y + NationsMapView.VIEW + 4, DIM, false);
    }

    /** Beside the map: what is picked, wrapped to the room there is, over the buttons. */
    private void drawMapSide(GuiGraphics g, int x, int y) {
        int w = px + W - x - 4;
        var m = mv.picked();
        java.util.List<MapDetails.Line> lines = new java.util.ArrayList<>();
        if (m != null) lines = MapDetails.of(font, m, w, true);
        else MapDetails.wrap(font, lines, "Click a place.\nWheel zooms, drag moves.\nLayers and search: Full map.", w, TEXT);
        int yy = y;
        int room = 10, shown = lines.size() <= room ? lines.size() : room - 1;   // the buttons start below
        for (int i = 0; i < shown; i++, yy += 9) g.drawString(font, lines.get(i).text(), x, yy, lines.get(i).color(), false);
        if (shown < lines.size()) g.drawString(font, "More: Full map", x, yy, DIM, false);
    }

    @Override protected boolean wheel(double mx, double my, double sx, double sy) {
        if (tab.equals("map") && mv.inside(mx, my, px + MAPX, py + MAPY)) { mv.scroll(mx, my, px + MAPX, py + MAPY, sy); return true; }
        return super.wheel(mx, my, sx, sy);
    }
    @Override protected boolean drag(double mx, double my, int button, double dx, double dy) {
        if (tab.equals("map") && button == 0 && mv.inside(mx - dx, my - dy, px + MAPX, py + MAPY)) { mv.drag(dx, dy); return true; }
        return super.drag(mx, my, button, dx, dy);
    }
    @Override protected boolean click(double mx, double my, int button) {
        ListTag ns = nations();
        if (tab.equals("map") && !mv.inside(mx, my, px + MAPX, py + MAPY) && super.click(mx, my, button)) return true;
        if (tab.equals("map") && mv.click(mx, my, px + MAPX, py + MAPY)) { rebuildWidgets(); return true; }
        for (int i = 0; i < ns.size(); i++) {
            int rh = rowH(), y = py + 25 + i * rh, x = px + 6;
            if (mx >= x && mx < x + 124 && my >= y && my < y + rh - 2) { sel = i; if (tgt == sel) tgt = (sel + 1) % ns.size(); note = ""; rebuildWidgets(); return true; }
        }
        if (tab.equals("relations")) {
            int n = ns.size(), cw = cw(n), ch = chh(n), rx = px + 136 + lw(n), ry = py + 46 + 18;
            int j = (int) Math.floor((mx - rx) / (double) cw), i = (int) Math.floor((my - ry) / (double) ch);
            if (i >= 0 && i < n && j >= 0 && j < n && i != j) { sel = i; tgt = j; return true; }
        }
        return super.click(mx, my, button);
    }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}
    @Override public void onClose() { TabletApps.home(); }
    @Override public boolean isPauseScreen() { return false; }
}
