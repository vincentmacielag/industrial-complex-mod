/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.machine.store;

import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.economy.Money;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.*;

public final class CatalogScreen extends net.indcomplex.client.news.FitScreen {
    private static final int BG = 0xFF11151B, PANEL = 0xFF1A2029, EDGE = 0xFF3A4452, TXT = 0xFFE6EBF2, DIM = 0xFF9AA4B0, ACC = 0xFF38BDF8, GOOD = 0xFF7BE07B, BAD = 0xFFFF8080, BTN = 0xFF2A3342, BTN_HI = 0xFF3B4A60;
    private static final int ROW = 12;

    // state kept between openings of the screen
    private static int famIx, sizeIx, brandIx, sortIx, sel, scroll;
    private static MachineType pinned;

    private final List<Specs.Family> fams = new ArrayList<>();
    private List<MachineType> shown = new ArrayList<>();
    private int px, py, pw, ph, listX, listY, listW, listRows, detX, detW, bodyTop, bodyBot;
    private final List<int[]> hits = new ArrayList<>();      // x0,y0,x1,y1,action id
    private final List<ItemStack> iconStacks = new ArrayList<>();
    /** only the two-press rule of BuyUi: this screen draws its own buttons */
    private final BuyUi ui = new BuyUi();
    private String answer = "";

    public CatalogScreen() {
        super(Component.literal("Machine catalog"));
        fams.add(null); fams.addAll(Arrays.asList(Specs.Family.values()));
        fams.remove(Specs.Family.OTHER);
    }

    // ---------------------------------------------------------------- data
    private Brand brand() { Brand[] all = Brand.values(); return all[Math.floorMod(brandIx, all.length)]; }
    private static final PartSize[] SIZES = {null, PartSize.S, PartSize.M, PartSize.L, PartSize.XL};
    private PartSize sizeFilter() { return SIZES[Math.floorMod(sizeIx, SIZES.length)]; }
    private static final String[] SORTS = {"Price: low to high", "Price: high to low", "Name", "Size limit"};

    private void rebuild() {
        Specs.Family f = fams.get(Math.floorMod(famIx, fams.size()));
        PartSize ps = sizeFilter();
        Brand b = brand();
        shown = new ArrayList<>();
        for (MachineType t : Specs.catalog()) {
            if (f != null && Specs.family(t) != f) continue;
            if (ps != null && Sizing.max(t) != ps) continue;
            shown.add(t);
        }
        Comparator<MachineType> c = switch (Math.floorMod(sortIx, SORTS.length)) {
            case 1 -> Comparator.comparingLong((MachineType t) -> -Brands.price(t, b));
            case 2 -> Comparator.comparing((MachineType t) -> t.display);
            case 3 -> Comparator.comparingInt((MachineType t) -> Sizing.max(t).ordinal()).thenComparingLong(t -> t.price);
            default -> Comparator.comparingLong((MachineType t) -> Brands.price(t, b));
        };
        shown.sort(c);
        if (sel >= shown.size()) sel = Math.max(0, shown.size() - 1);
        int maxScroll = Math.max(0, shown.size() - listRows);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
    }

    private MachineType current() { return shown.isEmpty() ? null : shown.get(Math.min(sel, shown.size() - 1)); }

    // ---------------------------------------------------------------- layout
    @Override protected void init() {
        fit(400, 232);
        pw = Math.min(430, width - 6); ph = Math.min(262, height - 6);
        px = (width - pw) / 2; py = (height - ph) / 2;
        bodyTop = py + 45; bodyBot = py + ph - 16;
        listX = px + 6; listW = Math.max(150, pw * 48 / 100); listY = bodyTop + 1;
        listRows = Math.max(4, (bodyBot - bodyTop - 2) / ROW);
        detX = listX + listW + 6; detW = px + pw - 6 - detX;
        rebuild();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    // ---------------------------------------------------------------- drawing
    private void button(GuiGraphics g, int x, int y, int w, int h, String label, int action, int mx, int my, int color) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, hov ? BTN_HI : BTN);
        g.fill(x, y, x + w, y + 1, 0x22FFFFFF);
        String s = font.plainSubstrByWidth(label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2 + 1, color, false);
        hits.add(new int[]{x, y, x + w, y + h, action});
    }
    private void text(GuiGraphics g, String s, int x, int y, int c) { g.drawString(font, s, x, y, c, false); }
    private static String size(MachineType t) { return Sizing.max(t).tag; }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(400, 232);
        hits.clear(); iconStacks.clear();
        if (StoreClient.message != answer) { answer = StoreClient.message; if (!answer.isEmpty()) ui.answered(); }
        g.fill(0, 0, width, height, 0xAA000000);
        g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, EDGE);
        g.fill(px, py, px + pw, py + ph, BG);
        // title
        text(g, "Machine catalog", px + 8, py + 5, TXT);
        String cash = "Cash " + Money.fmt(StoreClient.balance);
        text(g, cash, px + pw - font.width(cash) - 50, py + 5, GOOD);
        button(g, px + pw - 44, py + 3, 40, 12, "Home", 9, mx, my, TXT);
        // filters
        int fw = (pw - 12 - 3 * 4) / 4, fy = py + 19, fx = px + 6;
        Specs.Family f = fams.get(Math.floorMod(famIx, fams.size()));
        button(g, fx, fy, fw, 14, "Type: " + (f == null ? "All" : f.label), 1, mx, my, TXT);
        PartSize ps = sizeFilter();
        button(g, fx + (fw + 4), fy, fw, 14, "Size: " + (ps == null ? "Any" : "up to " + ps.tag), 2, mx, my, TXT);
        Brand b = brand();
        button(g, fx + 2 * (fw + 4), fy, fw, 14, "Brand: " + (b.plain() ? "Plain" : b.display), 3, mx, my, b.plain() ? TXT : 0xFF000000 | b.accent);
        button(g, fx + 3 * (fw + 4), fy, fw, 14, SORTS[Math.floorMod(sortIx, SORTS.length)], 4, mx, my, TXT);
        text(g, "Click a filter to change it. Right-click goes back.", px + 8, py + 36, DIM);
        // list
        g.fill(listX - 1, bodyTop, listX + listW + 1, bodyBot + 1, PANEL);
        for (int i = 0; i < listRows; i++) {
            int ix = scroll + i;
            if (ix >= shown.size()) break;
            MachineType t = shown.get(ix);
            int y = listY + i * ROW;
            boolean on = ix == sel, hov = mx >= listX && mx < listX + listW && my >= y && my < y + ROW;
            if (on) g.fill(listX, y, listX + listW, y + ROW, 0xFF24405E); else if (hov) g.fill(listX, y, listX + listW, y + ROW, 0xFF222B38);
            String price = Money.fmt(Brands.price(t, b));
            int pwid = font.width(price);
            String name = (Specs.goodFirstBuy(t) ? "* " : "") + t.display;
            text(g, font.plainSubstrByWidth(name, listW - pwid - 30), listX + 3, y + 2, on ? TXT : 0xFFCBD3DE);
            text(g, size(t), listX + listW - pwid - 20, y + 2, DIM);
            text(g, price, listX + listW - pwid - 2, y + 2, GOOD);
            hits.add(new int[]{listX, y, listX + listW, y + ROW, 100 + ix});
        }
        if (shown.isEmpty()) text(g, "No machine matches. Change a filter.", listX + 4, listY + 4, BAD);
        if (shown.size() > listRows) {
            int th = Math.max(8, (bodyBot - bodyTop) * listRows / shown.size());
            int ty = bodyTop + (bodyBot - bodyTop - th) * scroll / Math.max(1, shown.size() - listRows);
            g.fill(listX + listW - 2, ty, listX + listW, ty + th, 0xFF5A6A80);
        }
        // detail or compare
        g.fill(detX - 1, bodyTop, detX + detW + 1, bodyBot + 1, PANEL);
        MachineType t = current();
        if (t != null) { if (pinned != null && pinned != t) compare(g, pinned, t, b, mx, my); else detail(g, t, b, mx, my); }
        // bottom line: hint or message
        int by = py + ph - 12;
        if (!StoreClient.message.isEmpty()) text(g, font.plainSubstrByWidth(StoreClient.message, pw - 14), px + 8, by, StoreClient.messageOk ? GOOD : BAD);
        else {
            MachineType first = Specs.firstBuyOf(f == null ? Specs.Family.LATHE : f);
            text(g, "* = good first buy" + (first == null ? "" : ". Start with: " + first.display + " " + Money.fmt(first.price)), px + 8, by, DIM);
        }
        // tooltip over output icons
        for (int i = 0; i < iconStacks.size(); i++) { }
        super.draw(g, mx, my, pt);
        if (!StoreClient.message.isEmpty() && font.width(StoreClient.message) > pw - 14 && my >= by - 2 && my < by + 10)
            g.renderTooltip(font, font.split(Component.literal(StoreClient.message), 220), mx, my);
        for (int[] h : hits) if (h[4] >= 1000 && mx >= h[0] && mx < h[2] && my >= h[1] && my < h[3]) g.renderTooltip(font, iconStacks.get(h[4] - 1000), mx, my);
    }

    private static String speedTxt(MachineType t, Brand b) { return "x" + String.format(Locale.ROOT, "%.2f", t.speed * b.speed); }

    private void detail(GuiGraphics g, MachineType t, Brand b, int mx, int my) {
        int x = detX + 5, y = bodyTop + 4, w = detW - 10;
        text(g, font.plainSubstrByWidth(Brands.name(t, b).getString(), w), x, y, b.plain() ? TXT : 0xFF000000 | b.accent);
        y += 11;
        if (!b.plain()) { text(g, font.plainSubstrByWidth(b.line, w), x, y, DIM); y += 10; }
        text(g, "Price " + Money.fmt(Brands.price(t, b)) + "   Speed " + speedTxt(t, b), x, y, GOOD); y += 10;
        text(g, "Parts up to " + Sizing.max(t).tag + " (" + Sizing.max(t).word + ")   Power " + String.format(Locale.ROOT, "%.1f", Specs.kw(t, b)) + " kW", x, y, TXT); y += 10;
        text(g, "Floor space " + Specs.footprint(t), x, y, TXT); y += 10;
        if (Specs.goodFirstBuy(t)) { text(g, "Good first buy", x, y, GOOD); y += 10; }
        for (String ln : wrap("Best at: " + Specs.bestAt(t, b), w)) { text(g, ln, x, y, ACC); y += 9; }
        if (!b.plain()) for (String ln : wrap("Downside: " + b.weak, w)) { text(g, ln, x, y, 0xFFE0B070); y += 9; }
        // what it can make
        List<Job> js = Specs.jobs(t);
        text(g, "Makes " + js.size() + " parts:", x, y + 2, DIM); y += 12;
        int ix = x, perRow = Math.max(1, w / 17), n = 0;
        for (Job j : js) {
            if (n >= perRow * 2 - 1 && js.size() > perRow * 2) { text(g, "+" + (js.size() - n), ix + 3, y + 5, DIM); break; }
            ItemStack st = new ItemStack(j.output().get());
            g.renderItem(st, ix, y);
            if (!Sizing.fits(t, j)) g.fill(ix, y + 14, ix + 16, y + 16, 0xFFFF5050);   // red bar: too big for this machine
            iconStacks.add(st);
            hits.add(new int[]{ix, y, ix + 16, y + 16, 1000 + iconStacks.size() - 1});
            ix += 17; n++;
            if (ix + 16 > x + w) { ix = x; y += 17; }
        }
        // buttons
        int bh = 14, byy = bodyBot - bh - 3;
        buyButton(g, t, b, x, byy, 100, bh, mx, my);
        button(g, x + 104, byy, Math.min(110, w - 104), bh, pinned == null ? "Compare..." : "Stop comparing", 11, mx, my, TXT);
    }

    private void compare(GuiGraphics g, MachineType a, MachineType c, Brand b, int mx, int my) {
        int x = detX + 4, y = bodyTop + 3, w = detW - 8;
        int lw = 52, cw = (w - lw) / 2;
        text(g, "Comparing (red = worse)", x, y, DIM); y += 10;
        text(g, font.plainSubstrByWidth(a.display, cw - 2), x + lw, y, ACC);
        text(g, font.plainSubstrByWidth(c.display, cw - 2), x + lw + cw, y, ACC); y += 11;
        long pa = Brands.price(a, b), pc = Brands.price(c, b);
        y = row(g, x, y, lw, cw, "Price", Money.fmt(pa), Money.fmt(pc), Long.compare(pc, pa));
        y = row(g, x, y, lw, cw, "Size limit", Sizing.max(a).tag, Sizing.max(c).tag, -Integer.compare(Sizing.max(c).ordinal(), Sizing.max(a).ordinal()));
        float sa = a.speed * b.speed, sc = c.speed * b.speed;
        y = row(g, x, y, lw, cw, "Speed", speedTxt(a, b), speedTxt(c, b), -Float.compare(sc, sa));
        float ka = Specs.kw(a, b), kc = Specs.kw(c, b);
        y = row(g, x, y, lw, cw, "Power", String.format(Locale.ROOT, "%.1f kW", ka), String.format(Locale.ROOT, "%.1f kW", kc), Float.compare(kc, ka));
        y = row(g, x, y, lw, cw, "Floor", a.w + "x" + a.d + "x" + a.h, c.w + "x" + c.d + "x" + c.h, Integer.compare(c.w * c.d, a.w * a.d));
        y = row(g, x, y, lw, cw, "Parts", String.valueOf(Specs.jobs(a).size()), String.valueOf(Specs.jobs(c).size()), -Integer.compare(Specs.jobs(c).size(), Specs.jobs(a).size()));
        text(g, "Best at", x, y + 1, DIM);
        List<String> la = wrap(Specs.bestAt(a, b), cw - 3), lc = wrap(Specs.bestAt(c, b), cw - 3);
        for (int i = 0; i < Math.max(la.size(), lc.size()); i++) {
            if (i < la.size()) text(g, la.get(i), x + lw, y + 1, TXT);
            if (i < lc.size()) text(g, lc.get(i), x + lw + cw, y + 1, TXT);
            y += 9;
        }
        int bh = 14, byy = bodyBot - bh - 3;
        buyButton(g, c, b, x + lw + cw, byy, cw, bh, mx, my);
        button(g, x, byy, Math.min(110, lw + cw - 4), bh, "Stop comparing", 11, mx, my, TXT);
    }

    private String key(MachineType t) { return t.id + "/" + (brand().plain() ? "" : brand().id); }

    /** "Buy $x", then "Pay $x?". Greyed with the reason over it when the money is not there. */
    private void buyButton(GuiGraphics g, MachineType t, Brand b, int x, int y, int w, int h, int mx, int my) {
        long price = Brands.price(t, b);
        if (StoreClient.balance < price) {
            g.fill(x, y, x + w, y + h, BuyUi.OFF);
            String off = "Buy " + Money.fmt(price);
            text(g, off, x + (w - font.width(off)) / 2, y + 4, 0xFF6C7480);
            String why = "Not enough money: you have " + Money.fmt(StoreClient.balance);
            text(g, BuyUi.cut(font, why, detW - 10), detX + 5, y - 11, BuyUi.WARN);
            return;
        }
        boolean asked = ui.asked(key(t), price);
        if (asked) g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BuyUi.PAY_HI);
        button(g, x, y, w, h, asked ? "Pay " + Money.fmt(price) + "?" : "Buy " + Money.fmt(price), 10, mx, my, asked ? TXT : GOOD);
    }

    /** worse: positive = the right one is worse (shown red), negative = better (green), 0 = same. */
    private int row(GuiGraphics g, int x, int y, int lw, int cw, String label, String l, String r, int worse) {
        text(g, label, x, y, DIM);
        text(g, l, x + lw, y, TXT);
        text(g, r, x + lw + cw, y, worse > 0 ? BAD : worse < 0 ? GOOD : TXT);
        return y + 10;
    }

    private List<String> wrap(String s, int w) {
        List<String> out = new ArrayList<>();
        for (var ln : font.getSplitter().splitLines(s, Math.max(20, w), net.minecraft.network.chat.Style.EMPTY)) out.add(ln.getString());
        return out;
    }

    // ---------------------------------------------------------------- input
    @Override protected boolean click(double mx, double my, int button) {
        boolean back = button == 1;
        for (int i = hits.size() - 1; i >= 0; i--) {
            int[] h = hits.get(i);
            if (mx < h[0] || mx >= h[2] || my < h[1] || my >= h[3]) continue;
            int a = h[4], dir = back ? -1 : 1;
            switch (a) {
                case 1 -> { famIx += dir; scroll = 0; sel = 0; rebuild(); }
                case 2 -> { sizeIx += dir; scroll = 0; sel = 0; rebuild(); }
                case 3 -> { brandIx += dir; rebuild(); }
                case 4 -> { sortIx += dir; rebuild(); }
                case 9 -> TabletApps.home();
                case 10 -> {
                    MachineType t = current();
                    if (t != null && !back && ui.press(key(t), Brands.price(t, brand()))) {
                        StoreClient.message = "";
                        StoreClient.buy(t.id, brand().plain() ? "" : brand().id);
                    }
                }
                case 11 -> pinned = pinned == null ? current() : null;
                default -> { if (a >= 100 && a < 1000) { sel = a - 100; } }
            }
            return true;
        }
        return super.click(mx, my, button);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(Math.max(0, shown.size() - listRows), scroll - (int) Math.signum(dy)));
        return true;
    }

    @Override public boolean keyPressed(int key, int sc, int mod) {
        if (key == GLFW.GLFW_KEY_ESCAPE) { TabletApps.home(); return true; }
        if (key == GLFW.GLFW_KEY_DOWN && sel < shown.size() - 1) { sel++; if (sel >= scroll + listRows) scroll++; return true; }
        if (key == GLFW.GLFW_KEY_UP && sel > 0) { sel--; if (sel < scroll) scroll--; return true; }
        return super.keyPressed(key, sc, mod);
    }
}
