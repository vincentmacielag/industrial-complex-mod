/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.news;

import net.indcomplex.client.property.RealtyClient;
import net.indcomplex.client.security.ClientWanted;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Money;
import net.indcomplex.news.NewsNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;
import java.util.function.Consumer;

public class TabletScreen extends Screen {
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24,
            BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270, BTN_GO = 0xFF1E7B4C, BTN_GO_HI = 0xFF27A064;
    // newspaper palette
    private static final int PAPER = 0xFFEDE6D3, PAPER2 = 0xFFE2DAC3, INK = 0xFF1B1812, INK2 = 0xFF4A4436, RULE = 0xFF2B261B;
    private static final ResourceLocation STAR = Reg.id("textures/gui/wanted_star.png"), STAR_OFF = Reg.id("textures/gui/wanted_star_off.png");

    private enum Mode { HOME, NEWS, DETAIL, WANTED }
    private record Zone(int x, int y, int w, int h, Runnable r) {}
    private record Area(int x, int y, int w, int h, String key, int rowPx, int total) {}

    private final List<Zone> zones = new ArrayList<>();
    private final List<Area> areas = new ArrayList<>();
    private final Map<String, Integer> scroll = new HashMap<>();

    private CompoundTag st = new CompoundTag();
    private Mode mode = Mode.HOME;
    private String filter = "all";
    private int selId = -1;
    private int seenAtOpen = -1;
    private String status = "";
    private long statusAt;
    private int live;
    private int px, py, pw, ph;

    public TabletScreen() { super(Component.literal("Tablet")); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    public void apply(CompoundTag t) {
        st = t;
        if (seenAtOpen < 0) {
            // everything newer than what you had read when you opened the tablet counts as unread inside the News app
            List<CompoundTag> l = stories();
            int unread = t.getInt("unread");
            seenAtOpen = unread >= l.size() ? 0 : unread == 0 ? (l.isEmpty() ? 0 : l.get(0).getInt("id")) : l.get(unread).getInt("id");
        }
    }

    public void goTo(String app) {
        switch (app) {
            case "news" -> openNews();
            case "wanted" -> mode = Mode.WANTED;
            case "market", "contracts", "bank" -> launch(app);
            case "detail", "waypoint" -> {
                CompoundTag pick = null;
                for (CompoundTag c : stories()) if (c.getBoolean("pos") && (pick == null || (c.getBoolean("big") && !pick.getBoolean("big")))) pick = c;
                if (pick != null) {
                    selId = pick.getInt("id"); mode = Mode.DETAIL;
                    if (app.equals("waypoint")) RealtyClient.setWaypoint(new BlockPos(pick.getInt("x"), pick.getInt("y"), pick.getInt("z")), pick.getString("h"));
                }
            }
            default -> mode = Mode.HOME;
        }
    }

    private void send(String action, Consumer<CompoundTag> fill) {
        CompoundTag a = new CompoundTag();
        fill.accept(a);
        PacketDistributor.sendToServer(new NewsNet.Act(action, a));
    }

    @Override public void tick() {
        if (++live > 100) { live = 0; send("refresh", a -> { }); }
    }

    /** Typing on the home screen opens the manual's search with what was typed. */
    @Override public boolean charTyped(char c, int mod) {
        if (mode == Mode.HOME && Character.isLetter(c)) { net.indcomplex.client.guide.GuideScreen.openSearch(String.valueOf(c)); return true; }
        return super.charTyped(c, mod);
    }

    @Override public boolean keyPressed(int key, int sc, int mod) {
        if (key == 256) { // Esc: back out of an app, then close
            if (mode == Mode.DETAIL) { mode = Mode.NEWS; return true; }
            if (mode != Mode.HOME) { mode = Mode.HOME; return true; }
        }
        if (mode == Mode.HOME && home != null) {   // arrow keys, page up/down, home, end
            int d = switch (key) { case 264 -> HomeLayout.ROW; case 265 -> -HomeLayout.ROW; case 267 -> home.vh() - 20; case 266 -> 20 - home.vh(); case 268 -> -99999; case 269 -> 99999; default -> 0; };
            if (d != 0) { homeScroll = home.clamp(homeScroll + d); return true; }
        }
        return super.keyPressed(key, sc, mod);
    }

    // ------------------------------------------------------------------ helpers

    public static String kindLabel(String k) {
        return switch (k) {
            case "heist" -> "HEIST"; case "war" -> "WAR"; case "naval" -> "NAVAL"; case "contract" -> "CONTRACT"; case "market" -> "MARKET";
            case "police" -> "POLICE"; case "crime" -> "CRIME"; case "traffic" -> "TRAFFIC"; case "rail" -> "RAIL"; case "oil" -> "OIL";
            case "military" -> "MILITARY"; case "town" -> "TOWN"; case "space" -> "SPACE"; default -> k.toUpperCase(Locale.ROOT);
        };
    }
    public static int kindColor(String k) {
        return switch (k) {
            case "heist" -> 0xFFE5484D; case "war" -> 0xFFB91C1C; case "naval" -> 0xFF3B82F6; case "contract" -> 0xFF22C55E; case "market" -> 0xFFFBBF24;
            case "police" -> 0xFF60A5FA; case "crime" -> 0xFFA855F7; case "traffic" -> 0xFF94A3B8; case "rail" -> 0xFFF97316; case "oil" -> 0xFFA8845B;
            case "military" -> 0xFF84CC16; case "town" -> 0xFF14B8A6; case "space" -> 0xFF818CF8; default -> 0xFF94A3B8;
        };
    }
    private static String ago(long ticks) {
        long min = ticks / 1200;
        if (ticks < 1200) return "just now";
        if (min < 60) return min + " min ago";
        long h = min / 60;
        if (h < 48) return h + " h ago";
        return (h / 24) + " d ago";
    }
    private long now() {
        var lv = Minecraft.getInstance().level;
        return lv != null ? lv.getGameTime() : st.getLong("now");
    }
    private String clock() {
        var lv = Minecraft.getInstance().level;
        long t = lv != null ? lv.getDayTime() : st.getLong("dayTime");
        t = ((t % 24000) + 24000) % 24000;
        int h = (int) ((t / 1000 + 6) % 24), m = (int) ((t % 1000) * 60 / 1000);
        return String.format("%02d:%02d", h, m);
    }
    private long day() {
        var lv = Minecraft.getInstance().level;
        return (lv != null ? lv.getDayTime() / 24000L : st.getLong("day")) + 1;
    }

    private void txt(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }
    private void txtR(GuiGraphics g, String s, int xr, int y, int c) { g.drawString(font, s, xr - font.width(s), y, c, false); }
    private void txtC(GuiGraphics g, String s, int xc, int y, int c) { g.drawString(font, s, xc - font.width(s) / 2, y, c, false); }
    private String clip(String s, int w) {
        if (font.width(s) <= w) return s;
        return font.plainSubstrByWidth(s, Math.max(0, w - font.width(".."))) + "..";
    }
    private void scaled(GuiGraphics g, String s, int x, int y, float sc, int c, boolean bold) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(sc, sc, 1f);
        g.drawString(font, bold ? Component.literal(s).withStyle(net.minecraft.ChatFormatting.BOLD) : Component.literal(s), 0, 0, c, false);
        g.pose().popPose();
    }
    private boolean in(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private void zone(int x, int y, int w, int h, Runnable r) { zones.add(new Zone(x, y, w, h, r)); }

    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean go, Runnable r) {
        boolean hov = in(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, go ? (hov ? BTN_GO_HI : BTN_GO) : (hov ? BTN_HI : BTN));
        g.fill(x, y, x + w, y + 1, 0x22FFFFFF);
        txtC(g, label, x + w / 2, y + (h - 8) / 2, TEXT);
        zone(x, y, w, h, r);
    }
    private void chip(GuiGraphics g, int x, int y, String label, int col) {
        int w = font.width(label) + 6;
        g.fill(x, y, x + w, y + 10, col);
        g.drawString(font, label, x + 3, y + 1, 0xFF10131A, false);
    }
    private int chipW(String label) { return font.width(label) + 6; }

    private void roundRect(GuiGraphics g, int x, int y, int w, int h, int r, int c) {
        g.fill(x + r, y, x + w - r, y + h, c);
        g.fill(x, y + r, x + w, y + h - r, c);
        for (int i = 0; i < r; i++) {
            double d = r - i - 0.5;
            int inset = r - (int) Math.round(Math.sqrt((double) r * r - d * d));
            g.fill(x + inset, y + i, x + r, y + i + 1, c);
            g.fill(x + w - r, y + i, x + w - inset, y + i + 1, c);
            g.fill(x + inset, y + h - 1 - i, x + r, y + h - i, c);
            g.fill(x + w - r, y + h - 1 - i, x + w - inset, y + h - i, c);
        }
    }

    private int scrollOf(String key, int total, int visible) {
        int max = Math.max(0, total - visible);
        int v = Math.max(0, Math.min(max, scroll.getOrDefault(key, 0)));
        scroll.put(key, v);
        return v;
    }
    private void scrollbar(GuiGraphics g, int x, int y, int h, int total, int visible, int off, int track, int thumb) {
        if (total <= visible) return;
        g.fill(x, y, x + 3, y + h, track);
        int th = Math.max(8, h * visible / total);
        int ty = y + (h - th) * off / Math.max(1, total - visible);
        g.fill(x, ty, x + 3, ty + th, thumb);
    }

    private List<CompoundTag> stories() {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag x : st.getList("stories", Tag.TAG_COMPOUND)) out.add((CompoundTag) x);
        return out;
    }
    private CompoundTag story(int id) { for (CompoundTag c : stories()) if (c.getInt("id") == id) return c; return null; }

    private void openNews() {
        mode = Mode.NEWS;
        scroll.clear();
        int max = 0;
        for (CompoundTag c : stories()) max = Math.max(max, c.getInt("id"));
        final int m = max;
        if (m > 0) send("seen", a -> a.putInt("id", m));
    }

    // ------------------------------------------------------------------ render

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        zones.clear(); areas.clear();
        g.fill(0, 0, width, height, 0xAA000000);
        pw = Math.min(width - 14, 430); ph = Math.min(height - 14, 262);
        px = (width - pw) / 2; py = (height - ph) / 2;
        // bezel
        roundRect(g, px - 6, py - 6, pw + 12, ph + 12, 7, 0xFF05070A);
        roundRect(g, px - 5, py - 5, pw + 10, ph + 10, 6, 0xFF2B3446);
        roundRect(g, px - 4, py - 4, pw + 8, ph + 8, 5, 0xFF080A0E);
        g.fill(px - 3, py + ph / 2 - 3, px - 1, py + ph / 2 + 3, 0xFF1C2433);   // camera lens
        switch (mode) {
            case HOME -> drawHome(g, mx, my);
            case NEWS -> drawNews(g, mx, my);
            case DETAIL -> drawDetail(g, mx, my);
            case WANTED -> drawWanted(g, mx, my);
        }
        drawStatusBar(g, mx, my);
        if (homeTip != null && !homeTip.isEmpty()) {
            g.renderTooltip(font, Component.literal(homeTip), mx, my);
        }
        if (System.currentTimeMillis() < noticeUntil) {
            var lines = font.split(net.minecraft.network.chat.Component.literal(notice), pw - 40);
            int top = py + ph - 14 - lines.size() * 10;
            g.pose().pushPose(); g.pose().translate(0, 0, 400);
            g.fill(px + 12, top - 5, px + pw - 12, top + lines.size() * 10 + 3, 0xF0101620);
            for (int i = 0; i < lines.size(); i++) g.drawCenteredString(font, lines.get(i), px + pw / 2, top + i * 10, 0xFFFFD27A);
            g.pose().popPose();
        }
    }

    private String notice = "";
    private long noticeUntil;
    public void notice(String s) { notice = s; noticeUntil = System.currentTimeMillis() + 7000; }

    private void drawStatusBar(GuiGraphics g, int mx, int my) {
        boolean paper = mode == Mode.NEWS || mode == Mode.DETAIL;
        g.fill(px, py, px + pw, py + 13, paper ? 0xFF0C1016 : 0x77000000);
        txt(g, clock(), px + 6, py + 3, TEXT);
        txtC(g, mode == Mode.HOME ? "Tablet" : mode == Mode.WANTED ? "Wanted" : "The Industrial Times", px + pw / 2, py + 3, DIM);
        String bal = Money.fmt(st.getLong("bal"));
        txtR(g, bal, px + pw - 6, py + 3, GREEN);
        txtR(g, "Day " + day() + "   ", px + pw - 6 - font.width(bal), py + 3, DIM);
        if (mode != Mode.HOME) {
            boolean hov = in(mx, my, px + 38, py, 40, 13);
            txt(g, "< Home", px + 42, py + 3, hov ? TEXT : AMBER);
            zone(px + 38, py, 40, 13, () -> mode = Mode.HOME);
        }
    }

    // ---- home

    private static final String[] IDS = {"market", "contracts", "bank", "news", "wanted", "world_map"}, LABELS = {"Market", "Contracts", "Bank", "News", "Wanted", "World Map"};
    private HomeLayout home;
    private int homeScroll;
    private boolean dragBar;
    // swipe to scroll: a press on a scrolling part is a tap only if it is let go within 4 px
    private boolean swiping, swiped;
    private double pressX, pressY;
    private int pressScroll;
    private Area swipeArea;   // null = the home page
    private static int lastScroll, lastCat;
    /** Active home category tab: 0 = All, 1..4 = Business / Build & Sites / Defense & World / Market & Tools. */
    private int homeCat = 0;
    private String homeTip = "";
    private static final String[] CAT_TABS = {"All", "Business", "Build & Sites", "Defense & World", "Market & Tools"};
    /** Coming back from an app: show the same category and rows as before. */
    TabletScreen keepScroll() { homeCat = lastCat; homeScroll = lastScroll; return this; }

    // Clean 4-category organization: every registered app has an intentional home (0 apps dumped into MORE).
    private static final String[][] GROUPS = {
            {"BUSINESS", "mybusinesses", "companies", "business", "cargo", "shipping", "hauling", "trains", "power_plants", "power", "refinery", "mill", "services"},
            {"BUILD & SITES", "sites", "coastal_yard", "milbase_build", "launch_site", "property", "land", "builders", "machines"},
            {"DEFENSE & WORLD", "nations", "world_map", "war", "base", "defenses", "defense", "aegis_radar", "aegis_ashore", "ground_patrol", "security", "flights", "moonjobs"},
            {"MARKET & TOOLS", "market", "contracts", "bank", "shop", "licenses", "news", "wanted", "underworld", "progress", "guide", "graphics"}};
    private record Tile(String id, TabletApps.App app) {}
    private record Tiles(List<Tile> all, List<String> heads, int[] sizes) {}

    private static String tileLabel(Tile t) {
        return switch (t.id()) {
            case "cargo" -> "Freight Co.";
            case "shipping" -> "Deliveries";
            case "hauling" -> "Trucking Jobs";
            case "machines" -> "Machine Store";
            case "shop" -> "Machine Control";
            case "world_map" -> "World Map";
            default -> t.app() != null ? t.app().label() : LABELS[java.util.Arrays.asList(IDS).indexOf(t.id())];
        };
    }

    private static Tiles tiles() { return tilesForCategory(0); }

    private static Tiles tilesForCategory(int cat) {
        Map<String, Tile> left = new java.util.LinkedHashMap<>();
        for (String id : IDS) left.put(id, new Tile(id, null));
        for (TabletApps.App a : TabletApps.all()) left.put(a.id(), new Tile(a.id(), a));
        List<Tile> all = new ArrayList<>();
        List<String> heads = new ArrayList<>();
        List<Integer> sizes = new ArrayList<>();
        for (int gi = 0; gi < GROUPS.length; gi++) {
            String[] g = GROUPS[gi];
            int before = all.size();
            for (int i = 1; i < g.length; i++) {
                Tile t = left.remove(g[i]);
                if (t != null && (cat == 0 || cat == gi + 1)) all.add(t);
            }
            if (all.size() > before) { heads.add(g[0]); sizes.add(all.size() - before); }
        }
        if (cat == 0 && !left.isEmpty()) { heads.add("MORE"); sizes.add(left.size()); all.addAll(left.values()); }
        return new Tiles(all, heads, sizes.stream().mapToInt(Integer::intValue).toArray());
    }

    private HomeLayout layoutHome(Tiles tiles) {
        int widest = 0;
        for (String s : LABELS) widest = Math.max(widest, font.width(s));
        for (Tile t : tiles.all()) widest = Math.max(widest, font.width(tileLabel(t)));
        return HomeLayout.of(width, height, tiles.sizes(), widest);
    }

    /** The scrolling page (category pills + split hero/news header + apps) is cut off at its own edges. */
    private void drawHome(GuiGraphics g, int mx, int my) {
        homeTip = "";
        g.fillGradient(px, py, px + pw, py + ph, 0xFF142138, 0xFF0A101C);
        lastCat = homeCat;
        Tiles tiles = tilesForCategory(homeCat);
        final HomeLayout l = home = layoutHome(tiles);
        homeScroll = lastScroll = l.clamp(homeScroll);
        boolean over = in(mx, my, l.vx(), l.vy(), l.vw(), l.vh());
        g.enableScissor(px, l.vy(), px + pw, l.vy() + l.vh());
        int cx = l.vx(), cy = l.vy() + HomeLayout.CARD_Y - homeScroll, cw = l.vw();

        // Top 14px Category Pill Bar (All | Business | Build & Sites | Defense & World | Market & Tools)
        int pillX = cx;
        for (int ci = 0; ci < CAT_TABS.length; ci++) {
            String lbl = CAT_TABS[ci];
            int pwPill = font.width(lbl) + 10;
            if (pillX + pwPill > cx + cw) break;
            boolean on = homeCat == ci;
            boolean hov = over && in(mx, my, pillX, cy, pwPill, 13);
            roundRect(g, pillX, cy, pwPill, 13, 3, on ? 0xFF1E5B9A : hov ? 0xFF24354D : 0xFF162235);
            if (on) g.renderOutline(pillX, cy, pwPill, 13, 0xFF60A5FA);
            txtC(g, lbl, pillX + pwPill / 2, cy + 3, on ? 0xFFFFFFFF : hov ? TEXT : DIM);
            final int pickCat = ci;
            pageZone(l, pillX, cy, pwPill, 13, () -> { homeCat = lastCat = pickCat; homeScroll = lastScroll = 0; });
            pillX += pwPill + 3;
        }

        // Split Header Card (46px): Left = Industrial Times News Card, Right = My Company Hero Card
        int cardY = cy + 16, cardH = HomeLayout.CARD_H - 16;
        TabletApps.App myCo = TabletApps.get("mybusinesses");
        int heroW = myCo != null && cw >= 260 ? Math.min(134, cw / 3) : 0;
        int newsW = heroW > 0 ? cw - heroW - 4 : cw;

        List<CompoundTag> list = stories();
        CompoundTag top = null;
        long now = now();
        for (CompoundTag c : list) if (c.getBoolean("big") && now - c.getLong("t") < 24000) { top = c; break; }
        if (top == null && !list.isEmpty()) top = list.get(0);
        roundRect(g, cx, cardY, newsW, cardH, 4, 0xFFEDE6D3);
        g.fill(cx + 4, cardY + 3, cx + 6, cardY + cardH - 3, top == null ? 0xFF8794A8 : (top.getInt("col") | 0xFF000000));
        if (top != null) {
            final CompoundTag tp = top;
            String k = top.getString("kind");
            txt(g, "THE INDUSTRIAL TIMES", cx + 10, cardY + 3, INK2);
            txtR(g, ago(now - top.getLong("t")), cx + newsW - 6, cardY + 3, INK2);
            chip(g, cx + 10, cardY + 13, kindLabel(k), kindColor(k));
            if (top.getBoolean("big")) chip(g, cx + 10 + chipW(kindLabel(k)) + 3, cardY + 13, "BREAKING", 0xFFE5484D);
            List<FormattedCharSequence> ls = font.split(Component.literal(top.getString("h")), newsW - 18);
            for (int i = 0; i < Math.min(2, ls.size()); i++) {
                g.drawString(font, ls.get(i), cx + 10, cardY + 25 + i * 9, INK, false);
            }
            pageZone(l, cx, cardY, newsW, cardH, () -> { openNews(); selId = tp.getInt("id"); mode = Mode.DETAIL; });
        } else {
            txtC(g, "No news yet. Make some.", cx + newsW / 2, cardY + 19, INK2);
        }

        if (heroW > 0 && myCo != null) {
            int hx = cx + newsW + 4;
            boolean hHov = over && in(mx, my, hx, cardY, heroW, cardH);
            roundRect(g, hx, cardY, heroW, cardH, 4, hHov ? 0xFF284366 : 0xFF1A2D46);
            g.fill(hx, cardY + 3, hx + 3, cardY + cardH - 3, 0xFFF59E0B);
            g.renderOutline(hx, cardY, heroW, cardH, hHov ? 0xFFFBBF24 : 0xFF334E73);
            txt(g, "MY COMPANY", hx + 8, cardY + 4, AMBER);
            txt(g, "HQ, Staff & Fleet", hx + 8, cardY + 14, TEXT);
            txt(g, clip("Balance: " + Money.fmt(st.getLong("bal")), heroW - 14), hx + 8, cardY + 25, GREEN);
            txt(g, "Open Dashboard >", hx + 8, cardY + 35, hHov ? 0xFFFFFFFF : 0xFF93C5FD);
            pageZone(l, hx, cardY, heroW, cardH, myCo.open());
        }
        // app tiles by group: the built-in five and every app another module registered in TabletApps
        int unread = st.getInt("unread");
        int wantedN = st.getList("wanted", Tag.TAG_COMPOUND).size();
        int tile = HomeLayout.TILE;
        for (int i = 0; i < tiles.heads().size(); i++) {
            int hy = l.vy() + l.headY()[i] - homeScroll;
            if (!l.inView(hy, HomeLayout.HEAD)) continue;
            txt(g, tiles.heads().get(i), l.vx() + 2, hy + 1, 0xFF93C5FD);
            g.fill(l.vx() + font.width(tiles.heads().get(i)) + 8, hy + 5, l.vx() + l.vw(), hy + 6, 0x3360A5FA);
        }
        for (int i = 0; i < tiles.all().size(); i++) {
            Tile tileObj = tiles.all().get(i);
            TabletApps.App app = tileObj.app();
            String key = tileObj.id();
            int x = l.tileX(i), y = l.tileY(i, homeScroll);
            if (!l.inView(y - 5, tile + 5 + HomeLayout.LABEL)) continue;
            boolean hov = over && in(mx, my, x, y, tile, tile + 12);
            if (hov) {
                roundRect(g, x - 4, y - 4, tile + 8, tile + 18, 6, 0x26FFFFFF);
                g.renderOutline(x - 4, y - 4, tile + 8, tile + 18, 0x5593C5FD);
            }
            if (app == null) {   // these icons are drawn for 46 px: scale them
                g.pose().pushPose(); g.pose().translate(x, y, 0); g.pose().scale(tile / 46f, tile / 46f, 1f);
                drawIcon(g, key, 0, 0, 46); g.pose().popPose();
            } else TabletApps.drawIcon(g, app, x, y, tile);
            String label = tileLabel(tileObj);
            txtC(g, clip(label, l.cell() - 2), x + tile / 2, y + tile + 3, hov ? 0xFFFFFFFF : TEXT);
            int badge = app != null ? app.badge().getAsInt() : key.equals("news") ? unread : key.equals("wanted") ? wantedN : 0;
            if (badge > 0) {
                String b = badge > 99 ? "99+" : String.valueOf(badge);
                int bw = Math.max(11, font.width(b) + 6);
                roundRect(g, x + tile - bw + 5, y - 5, bw, 11, 4, 0xFFE5484D);
                txtC(g, b, x + tile - bw / 2 + 5, y - 3, 0xFFFFFFFF);
            }
            pageZone(l, x, y, tile, tile + 12, app == null ? () -> launch(key) : app.open());
        }
        g.disableScissor();
        if (l.maxScroll() > 0) {
            int bx = l.barX();
            boolean bh = dragBar || in(mx, my, bx - 2, l.vy(), HomeLayout.BAR + 4, l.vh());
            g.fill(bx, l.vy() + 2, bx + HomeLayout.BAR, l.vy() + l.vh() - 2, 0x33FFFFFF);
            g.fill(bx, l.thumbY(homeScroll) + 2, bx + HomeLayout.BAR, l.thumbY(homeScroll) + l.thumbH() - 2, bh ? 0xFFE6EAF0 : 0xFF8FA3C0);
        }
        int dy = l.dockY(), by = dy + 3;
        g.fill(px, dy, px + pw, l.tickY(), 0xFF0E1726);
        g.fill(px, dy, px + pw, dy + 1, 0x22FFFFFF);
        int sw = Math.min(110, pw - 166);
        boolean sh = in(mx, my, px + 8, by, sw, 13);
        g.fill(px + 7, by - 1, px + 9 + sw, by + 14, sh ? 0xFFE6EAF0 : 0xFF5A6F8F);
        g.fill(px + 8, by, px + 8 + sw, by + 13, 0xFF05080D);
        txt(g, "Type to search", px + 12, by + 3, sh ? TEXT : DIM);
        zone(px + 8, by, sw, 13, () -> net.indcomplex.client.guide.GuideScreen.openSearch(""));
        if (homeScroll < l.maxScroll() && px + sw + 16 + font.width("Scroll for more apps") <= px + pw - 154) txt(g, "Scroll for more apps", px + sw + 16, by + 3, AMBER);
        button(g, mx, my, px + pw - 150, by, 72, 13, "TP Spawn", true, () -> travelCmd("spawn"));
        if (in(mx, my, px + pw - 150, by, 72, 13)) homeTip = "Teleport to world spawn (/spawn)";
        button(g, mx, my, px + pw - 74, by, 66, 13, "TP Back", false, () -> travelCmd("back"));
        if (in(mx, my, px + pw - 74, by, 66, 13)) homeTip = "Teleport to your previous location (/back)";
        // stock ticker strip
        int ty = l.tickY();
        g.fill(px, ty, px + pw, py + ph, 0xFF05080D);
        g.enableScissor(px, ty, px + pw, py + ph);
        ListTag ticks = st.getList("ticks", Tag.TAG_STRING);
        if (ticks.isEmpty()) txt(g, "Markets open. Prices change every day.", px + 8, ty + 3, DIM);
        else {
            int total = 0;
            for (int i = 0; i < ticks.size(); i++) total += font.width(ticks.getString(i)) + 18;
            int off = (int) ((System.currentTimeMillis() / 28) % Math.max(1, total));
            for (int rep = 0; rep < 2; rep++) {
                int x = px - off + rep * total;
                for (int i = 0; i < ticks.size(); i++) {
                    String s = ticks.getString(i);
                    int sp = s.indexOf(' ');
                    String sym = sp > 0 ? s.substring(0, sp) : s, rest = sp > 0 ? s.substring(sp + 1) : "";
                    txt(g, sym, x, ty + 3, TEXT);
                    txt(g, rest, x + font.width(sym) + 4, ty + 3, rest.contains("-") ? RED : GREEN);
                    x += font.width(s) + 18;
                }
            }
        }
        g.disableScissor();
    }

    /** A click zone on the scrolling page: only the part you can see. */
    private void pageZone(HomeLayout l, int x, int y, int w, int h, Runnable r) {
        int a = Math.max(y, l.vy()), b = Math.min(y + h, l.vy() + l.vh());
        if (b > a) zone(x, a, w, b - a, r);
    }

    /** Test/dev (autotest "tablet audit"): every app must have been clickable at some scroll position. Returns the ones that never were. */
    public List<String> auditHome() {
        Tiles tiles = tiles();
        HomeLayout l = layoutHome(tiles);
        List<String> miss = new ArrayList<>();
        for (int i = 0; i < tiles.all().size(); i++) {
            boolean ok = false;
            for (int s = 0; s <= l.maxScroll() && !ok; s++) { int y = l.tileY(i, s); ok = y - 5 >= l.vy() && y + HomeLayout.TILE + HomeLayout.LABEL <= l.vy() + l.vh(); }
            if (!ok) miss.add(tiles.all().get(i).id());
        }
        return miss;
    }
    public int appCount() { return tiles().all().size(); }

    private void travelCmd(String cmd) {
        var mc = Minecraft.getInstance();
        if (mc.getConnection() != null) mc.getConnection().sendCommand(cmd);
        onClose();
    }

    private void launch(String app) {
        switch (app) {
            case "news" -> openNews();
            case "wanted" -> { mode = Mode.WANTED; send("refresh", a -> { }); }
            case "world_map" -> {
                Minecraft.getInstance().setScreen(new net.indcomplex.client.diplo.WorldMapScreen());
                try { PacketDistributor.sendToServer(new net.indcomplex.factions.Diplo.ReqPayload("open", "", "")); } catch (Throwable ignored) {}
            }
            default -> send(app, a -> { });
        }
    }

    private void drawIcon(GuiGraphics g, String id, int x, int y, int s) {
        switch (id) {
            case "market" -> {
                roundRect(g, x, y, s, s, 8, 0xFF0F6B45);
                g.fillGradient(x + 2, y + 2, x + s - 2, y + s / 2, 0x2AFFFFFF, 0x00FFFFFF);
                int bx = x + 8;
                int[] hs = {10, 17, 13, 24};
                for (int i = 0; i < 4; i++) g.fill(bx + i * 8, y + s - 9 - hs[i], bx + i * 8 + 6, y + s - 9, 0xFFE9FFF3);
                g.fill(x + 7, y + s - 9, x + s - 7, y + s - 8, 0xFFB5E8CC);
                g.fill(x + 8, y + 22, x + 16, y + 24, AMBER);
                g.fill(x + 15, y + 17, x + 23, y + 19, AMBER);
                g.fill(x + 22, y + 20, x + 30, y + 22, AMBER);
                g.fill(x + 29, y + 11, x + 38, y + 13, AMBER);
            }
            case "contracts" -> {
                roundRect(g, x, y, s, s, 8, 0xFF2456B8);
                g.fillGradient(x + 2, y + 2, x + s - 2, y + s / 2, 0x2AFFFFFF, 0x00FFFFFF);
                g.fill(x + 12, y + 8, x + s - 12, y + s - 7, 0xFFF3F0E6);
                g.fill(x + 17, y + 5, x + s - 17, y + 11, 0xFF9AA4B5);
                for (int i = 0; i < 4; i++) g.fill(x + 16, y + 16 + i * 6, x + s - 17 - (i == 3 ? 8 : 0), y + 17 + i * 6, 0xFF55607A);
                g.fill(x + s - 21, y + s - 17, x + s - 18, y + s - 13, 0xFF1E7B4C);
                g.fill(x + s - 18, y + s - 20, x + s - 15, y + s - 13, 0xFF1E7B4C);
            }
            case "bank" -> {
                roundRect(g, x, y, s, s, 8, 0xFF8A6A1E);
                g.fillGradient(x + 2, y + 2, x + s - 2, y + s / 2, 0x2AFFFFFF, 0x00FFFFFF);
                for (int r = 0; r < 8; r++) g.fill(x + s / 2 - 3 - r * 2, y + 8 + r, x + s / 2 + 3 + r * 2, y + 9 + r, 0xFFF5E6B8);
                for (int i = 0; i < 4; i++) g.fill(x + 10 + i * 8, y + 18, x + 14 + i * 8, y + s - 11, 0xFFF5E6B8);
                g.fill(x + 8, y + s - 10, x + s - 8, y + s - 7, 0xFFF5E6B8);
            }
            case "news" -> {
                roundRect(g, x, y, s, s, 8, PAPER);
                g.fill(x + 7, y + 7, x + s - 7, y + 10, INK);
                g.fill(x + 7, y + 12, x + s - 7, y + 13, RULE);
                g.fill(x + 7, y + 15, x + 22, y + 26, 0xFF6C6755);
                for (int i = 0; i < 3; i++) g.fill(x + 25, y + 15 + i * 4, x + s - 7, y + 16 + i * 4, INK2);
                for (int i = 0; i < 4; i++) { g.fill(x + 7, y + 29 + i * 3, x + 22, y + 30 + i * 3, INK2); g.fill(x + 25, y + 29 + i * 3, x + s - 7, y + 30 + i * 3, INK2); }
            }
            case "world_map" -> {
                roundRect(g, x, y, s, s, 8, 0xFF0E5A78);
                g.fillGradient(x + 2, y + 2, x + s - 2, y + s / 2, 0x2AFFFFFF, 0x00FFFFFF);
                g.fill(x + 8, y + 10, x + 22, y + 24, 0xFF2D8A4E);
                g.fill(x + 12, y + 14, x + 26, y + 28, 0xFF3CA35E);
                g.fill(x + 25, y + 20, x + 38, y + 35, 0xFF2D8A4E);
                g.fill(x + 30, y + 10, x + 38, y + 16, 0xFF3CA35E);
                g.fill(x + 20, y + 14, x + 24, y + 18, AMBER);
                g.fill(x + 31, y + 26, x + 35, y + 30, RED);
                g.renderOutline(x + 6, y + 7, s - 12, s - 14, 0x8893C5FD);
            }
            default -> {
                roundRect(g, x, y, s, s, 8, 0xFF7A1717);
                g.fillGradient(x + 2, y + 2, x + s - 2, y + s / 2, 0x2AFFFFFF, 0x00FFFFFF);
                g.blit(STAR, x + s / 2 - 12, y + 7, 0, 0, 24, 24, 24, 24);
                txtC(g, "WANTED", x + s / 2, y + s - 11, 0xFFFFD6D6);
            }
        }
    }

    // ---- news

    private void drawNews(GuiGraphics g, int mx, int my) {
        g.fill(px, py, px + pw, py + ph, PAPER);
        for (int i = 0; i < ph; i += 3) g.fill(px, py + i, px + pw, py + i + 1, 0x08000000);
        int cx = px + 8, cw = pw - 16, y = py + 17;
        String title = "THE INDUSTRIAL TIMES";
        float sc = 1.9f;
        int tw = (int) (font.width(Component.literal(title).withStyle(net.minecraft.ChatFormatting.BOLD)) * sc);
        scaled(g, title, px + (pw - tw) / 2, y, sc, INK, true);
        y += 18;
        g.fill(cx, y, cx + cw, y + 2, RULE);
        g.fill(cx, y + 3, cx + cw, y + 4, RULE);
        txt(g, "Vol. I  -  Day " + day(), cx, y + 6, INK2);
        if (px + pw / 2 - font.width("All the news that fits the industry") / 2 > cx + font.width("Vol. I  -  Day " + day()) + 8)
            txtC(g, "All the news that fits the industry", px + pw / 2, y + 6, INK2);
        txtR(g, "Price: free", cx + cw, y + 6, INK2);
        y += 16;
        g.fill(cx, y, cx + cw, y + 1, RULE);
        y += 3;
        List<CompoundTag> all = stories();
        LinkedHashSet<String> kinds = new LinkedHashSet<>();
        for (CompoundTag c : all) kinds.add(c.getString("kind"));
        int x = cx;
        List<String> labels = new ArrayList<>();
        labels.add("all"); labels.addAll(kinds);
        for (String k : labels) {
            String lab = k.equals("all") ? "ALL" : kindLabel(k);
            int w = chipW(lab);
            if (x + w > cx + cw) break;
            boolean on = filter.equals(k);
            int col = k.equals("all") ? 0xFF3A3629 : kindColor(k);
            g.fill(x, y, x + w, y + 11, on ? col : PAPER2);
            g.renderOutline(x, y, w, 11, on ? INK : col);
            g.drawString(font, lab, x + 3, y + 2, on ? (k.equals("all") ? PAPER : 0xFF10131A) : INK2, false);
            final String kk = k;
            zone(x, y, w, 11, () -> { filter = kk; scroll.put("news", 0); });
            x += w + 3;
        }
        y += 15;
        List<CompoundTag> list = new ArrayList<>();
        for (CompoundTag c : all) if (filter.equals("all") || c.getString("kind").equals(filter)) list.add(c);
        long now = now();
        if (list.isEmpty()) { txtC(g, "Nothing to report.", px + pw / 2, y + 30, INK2); return; }
        CompoundTag lead = list.get(0);
        int leadH = 46;
        {
            String k = lead.getString("kind");
            g.fill(cx, y, cx + cw, y + leadH, PAPER2);
            g.fill(cx, y, cx + 3, y + leadH, lead.getInt("col") | 0xFF000000);
            chip(g, cx + 8, y + 3, kindLabel(k), kindColor(k));
            int ox = cx + 8 + chipW(kindLabel(k)) + 4;
            if (lead.getBoolean("big")) { chip(g, ox, y + 3, "BREAKING", 0xFFE5484D); ox += chipW("BREAKING") + 4; }
            String nn = lead.getString("natName");
            txt(g, (nn.isEmpty() ? "" : nn + "  -  ") + ago(now - lead.getLong("t")), ox, y + 4, INK2);
            if (lead.getInt("id") > seenAtOpen) txtR(g, "NEW", cx + cw - 5, y + 4, 0xFFC81E1E);
            List<FormattedCharSequence> ls = font.split(Component.literal(lead.getString("h")), (int) ((cw - 16) / 1.3f));
            for (int i = 0; i < Math.min(2, ls.size()); i++) {
                g.pose().pushPose();
                g.pose().translate(cx + 8, y + 17 + i * 12, 0);
                g.pose().scale(1.3f, 1.3f, 1f);
                g.drawString(font, ls.get(i), 0, 0, INK, false);
                g.pose().popPose();
            }
            final int lid = lead.getInt("id");
            if (in(mx, my, cx, y, cw, leadH)) g.renderOutline(cx, y, cw, leadH, INK2);
            zone(cx, y, cw, leadH, () -> { selId = lid; mode = Mode.DETAIL; });
        }
        y += leadH + 3;
        int rowH = 17, rest = list.size() - 1;
        int visible = Math.max(1, (py + ph - 4 - y) / rowH);
        int off = scrollOf("news", rest, visible);
        areas.add(new Area(cx, y, cw, visible * rowH, "news", rowH, rest));
        for (int i = 0; i < visible && off + i < rest; i++) {
            CompoundTag c = list.get(1 + off + i);
            int ry = y + i * rowH;
            String k = c.getString("kind");
            boolean hov = in(mx, my, cx, ry, cw - 6, rowH);
            g.fill(cx, ry, cx + cw - 6, ry + rowH - 1, hov ? 0xFFD8CFB4 : (i % 2 == 0 ? PAPER : PAPER2));
            g.fill(cx, ry, cx + 3, ry + rowH - 1, c.getInt("col") | 0xFF000000);
            String lab = kindLabel(k);
            int lw = 52;
            g.fill(cx + 6, ry + 3, cx + 6 + lw, ry + 13, kindColor(k));
            txtC(g, lab, cx + 6 + lw / 2, ry + 4, 0xFF10131A);
            String when = ago(now - c.getLong("t"));
            int ww = font.width(when);
            boolean fresh = c.getInt("id") > seenAtOpen;
            txt(g, clip(c.getString("h"), cw - 6 - 6 - lw - 8 - ww - 14), cx + 6 + lw + 5, ry + 5, INK);
            txtR(g, when, cx + cw - 10, ry + 5, INK2);
            if (fresh) g.fill(cx + cw - 15 - ww, ry + 6, cx + cw - 12 - ww, ry + 9, 0xFFC81E1E);
            final int id = c.getInt("id");
            zone(cx, ry, cw - 6, rowH, () -> { selId = id; mode = Mode.DETAIL; });
        }
        scrollbar(g, cx + cw - 3, y, visible * rowH, rest, visible, off, 0xFFCFC6AA, 0xFF6C6755);
    }

    // ---- detail

    private void drawDetail(GuiGraphics g, int mx, int my) {
        g.fill(px, py, px + pw, py + ph, PAPER);
        for (int i = 0; i < ph; i += 3) g.fill(px, py + i, px + pw, py + i + 1, 0x08000000);
        CompoundTag s = story(selId);
        int cx = px + 12, cw = pw - 24, y = py + 18;
        if (s == null) { txtC(g, "That story is no longer in the archive.", px + pw / 2, y + 40, INK2); return; }
        String k = s.getString("kind");
        long now = now();
        chip(g, cx, y, kindLabel(k), kindColor(k));
        int ox = cx + chipW(kindLabel(k)) + 4;
        if (s.getBoolean("big")) { chip(g, ox, y, "BREAKING", 0xFFE5484D); ox += chipW("BREAKING") + 4; }
        String nn = s.getString("natName");
        if (!nn.isEmpty()) { g.fill(ox, y + 1, ox + 3, y + 9, s.getInt("col") | 0xFF000000); txt(g, nn, ox + 6, y + 1, INK2); }
        txtR(g, ago(now - s.getLong("t")) + "  (day " + (s.getLong("t") / 24000L + 1) + ")", cx + cw, y + 1, INK2);
        y += 14;
        g.fill(cx, y, cx + cw, y + 2, RULE);
        y += 6;
        float hs = 1.45f;
        List<FormattedCharSequence> hl = font.split(Component.literal(s.getString("h")), (int) (cw / hs));
        for (FormattedCharSequence l : hl) {
            g.pose().pushPose();
            g.pose().translate(cx, y, 0);
            g.pose().scale(hs, hs, 1f);
            g.drawString(font, l, 0, 0, INK, false);
            g.pose().popPose();
            y += 13;
        }
        y += 3;
        g.fill(cx, y, cx + cw, y + 1, RULE);
        y += 5;
        int footerH = 44;
        int bodyH = py + ph - 6 - footerH - y;
        List<FormattedCharSequence> body = new ArrayList<>();
        String det = s.getString("d");
        for (String para : det.split("\n")) {
            if (para.isBlank()) continue;
            body.addAll(font.split(Component.literal(para), cw - 8));
            body.add(FormattedCharSequence.EMPTY);
        }
        if (det.isBlank()) body.addAll(font.split(Component.literal("No further details have been filed."), cw - 8));
        int lh = 10, visible = Math.max(1, bodyH / lh);
        int off = scrollOf("detail", body.size(), visible);
        areas.add(new Area(cx, y, cw, bodyH, "detail", lh, body.size()));
        g.enableScissor(cx, y, cx + cw, y + bodyH);
        for (int i = 0; i < visible && off + i < body.size(); i++) g.drawString(font, body.get(off + i), cx, y + i * lh, INK, false);
        g.disableScissor();
        scrollbar(g, cx + cw - 3, y, bodyH, body.size(), visible, off, 0xFFCFC6AA, 0xFF6C6755);
        int fy = py + ph - 6 - footerH;
        g.fill(cx, fy, cx + cw, fy + 1, RULE);
        fy += 4;
        String pl = s.getString("pl");
        long amt = s.getLong("amt");
        if (!pl.isEmpty()) txt(g, "Involved: " + clip(pl, cw / 2 - 40), cx, fy, INK2);
        if (amt > 0) txtR(g, "Amount: " + Money.fmt(amt), cx + cw, fy, INK2);
        if (s.getBoolean("pos")) {
            final int sx = s.getInt("x"), sy = s.getInt("y"), sz = s.getInt("z");
            var me = Minecraft.getInstance().player;
            String where = "Location: " + sx + ", " + sy + ", " + sz;
            if (me != null) {
                double dx = sx + 0.5 - me.getX(), dz = sz + 0.5 - me.getZ();
                int dist = (int) Math.sqrt(dx * dx + dz * dz);
                double ang = Math.toDegrees(Math.atan2(dx, -dz));
                String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
                String dir = dirs[(int) Math.floorMod(Math.round(ang / 45.0), 8L)];
                where += "   (" + dist + " m " + dir + ")";
            }
            txt(g, where, cx, fy + 11, INK2);
            boolean active = RealtyClient.waypoint != null && RealtyClient.waypoint.getX() == sx && RealtyClient.waypoint.getZ() == sz;
            int bw = 92;
            final String head = s.getString("h");
            button(g, mx, my, cx + cw - bw, fy + 8, bw, 16, active ? "Clear waypoint" : "Set waypoint", !active, () -> {
                if (active) { RealtyClient.clearWaypoint(); status = "Waypoint cleared"; }
                else { RealtyClient.setWaypoint(new BlockPos(sx, sy, sz), clip(head, 150)); status = "Waypoint set: follow the arrow at the top of the screen"; }
                statusAt = System.currentTimeMillis();
            });
        } else txt(g, "No location filed for this story.", cx, fy + 11, INK2);
        if (!status.isEmpty() && System.currentTimeMillis() - statusAt < 4000) txt(g, status, cx, fy + 27, 0xFF1E7B4C);
        button(g, mx, my, cx + cw - 60, fy + 27, 60, 13, "< Back", false, () -> mode = Mode.NEWS);
    }


    private void drawWanted(GuiGraphics g, int mx, int my) {
        g.fillGradient(px, py, px + pw, py + ph, 0xFF2A1114, 0xFF120A0C);
        int cx = px + 10, cw = pw - 20, y = py + 20;
        scaled(g, "MOST WANTED", cx, y, 1.6f, 0xFFFFD6D6, true);
        txtR(g, "Players with a police record", cx + cw, y + 3, 0xFFB08A8A);
        y += 20;
        g.fill(cx, y, cx + cw, y + 1, 0xFF6A1A1A);
        y += 6;
        int lvl = ClientWanted.level;
        roundRect(g, cx, y, cw, 24, 4, 0xFF24181B);
        txt(g, "Your status", cx + 8, y + 8, 0xFFB08A8A);
        if (lvl <= 0) txtR(g, "Clean record", cx + cw - 8, y + 8, GREEN);
        else for (int i = 0; i < 5; i++) g.blit(i < lvl ? STAR : STAR_OFF, cx + cw - 8 - (5 - i) * 14, y + 6, 0, 0, 11, 11, 11, 11);
        y += 30;
        ListTag w = st.getList("wanted", Tag.TAG_COMPOUND);
        if (w.isEmpty()) {
            txtC(g, "Nobody is wanted right now.", px + pw / 2, y + 22, 0xFFB08A8A);
            txtC(g, "Rob a bank or hit a cash truck and you will be on this list.", px + pw / 2, y + 36, 0xFF7C6466);
            return;
        }
        int rowH = 22, visible = Math.max(1, (py + ph - 8 - y) / rowH);
        int off = scrollOf("wanted", w.size(), visible);
        areas.add(new Area(cx, y, cw, visible * rowH, "wanted", rowH, w.size()));
        for (int i = 0; i < visible && off + i < w.size(); i++) {
            CompoundTag c = w.getCompound(off + i);
            int ry = y + i * rowH;
            g.fill(cx, ry, cx + cw - 6, ry + rowH - 2, i % 2 == 0 ? 0xFF2A1A1D : 0xFF22151A);
            g.fill(cx, ry, cx + 3, ry + rowH - 2, 0xFFC81E1E);
            txt(g, c.getString("name") + (c.getBoolean("you") ? "  (you)" : ""), cx + 9, ry + 3, TEXT);
            txt(g, c.getString("area"), cx + 9, ry + 12, 0xFFB08A8A);
            int stars = c.getInt("stars");
            for (int k = 0; k < 5; k++) g.blit(k < stars ? STAR : STAR_OFF, cx + cw - 12 - (5 - k) * 14, ry + 4, 0, 0, 11, 11, 11, 11);
        }
        scrollbar(g, cx + cw - 3, y, visible * rowH, w.size(), visible, off, 0xFF2A1A1D, 0xFF8A4A4A);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mode == Mode.HOME && home != null && home.maxScroll() > 0 && in((int) mx, (int) my, home.barX() - 2, home.vy(), HomeLayout.BAR + 4, home.vh())) {
            dragBar = true; homeScroll = home.scrollAt(my); return true;
        }
        if (button == 0) {
            swipeArea = null;
            boolean page = mode == Mode.HOME && home != null && home.maxScroll() > 0 && in((int) mx, (int) my, px, home.vy(), pw, home.vh());
            if (!page) for (Area a : areas) if (mx >= a.x && mx < a.x + a.w && my >= a.y && my < a.y + a.h) swipeArea = a;
            if (page || swipeArea != null) {
                swiping = true; swiped = false; pressX = mx; pressY = my;
                pressScroll = page ? homeScroll : scroll.getOrDefault(swipeArea.key, 0);
                return true;
            }
            if (tap(mx, my)) return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private boolean tap(double mx, double my) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; }
        }
        return false;
    }

    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragBar && home != null) { homeScroll = home.scrollAt(my); return true; }
        if (swiping) {
            double d = my - pressY;
            if (Math.abs(d) > 4) swiped = true;
            if (!swiped) return true;
            Area a = swipeArea;
            if (a == null) { if (home != null) homeScroll = home.clamp(pressScroll - (int) Math.round(d)); }
            else {   // on the thin bar at the right edge the list follows the mouse, on the text it follows the finger
                double rows = pressX >= a.x + a.w - 6 ? d * a.total / Math.max(1, a.h) : -d / a.rowPx;
                scroll.put(a.key, Math.max(0, Math.min(a.total, pressScroll + (int) Math.round(rows))));
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }
    @Override public boolean mouseReleased(double mx, double my, int button) {
        dragBar = false;
        if (swiping && button == 0) {
            swiping = false;
            if (!swiped) tap(pressX, pressY);
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mode == Mode.HOME && home != null) { homeScroll = home.clamp(homeScroll - (int) Math.round(dy * 29)); return true; }
        for (Area a : areas) if (mx >= a.x && mx < a.x + a.w && my >= a.y && my < a.y + a.h) {
            scroll.merge(a.key, dy > 0 ? -2 : 2, Integer::sum);
            return true;
        }
        if (!areas.isEmpty()) { scroll.merge(areas.get(0).key, dy > 0 ? -2 : 2, Integer::sum); return true; }
        return super.mouseScrolled(mx, my, dx, dy);
    }
}
