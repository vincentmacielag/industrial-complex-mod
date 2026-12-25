/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.oil;

import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.economy.Money;
import net.indcomplex.oil.site.DeskNet;
import net.indcomplex.oil.site.OilStatus;
import net.indcomplex.oil.site.RefinerySite;
import net.indcomplex.oil.site.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static net.indcomplex.client.news.BuyUi.*;

public final class OilDeskScreen extends FitScreen {
    private static final int W = 400, H = 234, TOP = 36, BOTTOM = H - 24;
    /** where a tab's list starts: under the line that says whether the site earns */
    private static final int UNDER = 57;
    private static final String[] LOOKS = {"steelworks", "brick", "concrete", "glasshouse"};
    private static final String[] PRODUCTS = {"crude oil", "refined oil", "gasoline", "diesel", "jet fuel"};
    private static final String[] TABS = {"Barrels", "Shipping", "People", "Buy equipment"};
    private static final int BARRELS = 0, SHIPPING = 1, PEOPLE = 2, BUY = 3;
    private static final int[] TAB_W = {52, 58, 46, 90};

    private final BuyUi ui = new BuyUi();
    private CompoundTag view = new CompoundTag();
    private int tab = PEOPLE, wait, tankProduct = 1, pumps = 1, look;
    /** products ticked for selling, bit = Product ordinal */
    private int ticked;
    private long soldAt;
    private final int[] scroll = new int[TABS.length];
    private int content, shownH = 1;
    /** the building order page (four pictures) and, from there, the order with equipment */
    private boolean choosing, bundle;
    private int[] want = new int[0];
    private String say = "", tip = "";

    public OilDeskScreen() { super(Component.literal("Refinery")); }

    void got(CompoundTag t) {
        if (!t.getString("plot").equals(view.getString("plot"))) {
            // a site with no building opens on the buying tab: that is where the building is ordered
            boolean staffed = false;
            for (Tag r : t.getList("roles", Tag.TAG_COMPOUND)) staffed |= ((CompoundTag) r).getBoolean("hired");
            tab = !t.getBoolean("facility") ? BUY : staffed ? BARRELS : PEOPLE;
            ticked = 0;
            choosing = false; bundle = false; say = ""; pumps = 1;
            java.util.Arrays.fill(scroll, 0);
            ui.forget();
        }
        view = t;
        if (t.getBoolean("facility") || t.getBoolean("building")) { choosing = false; bundle = false; }
        for (int i = 0; i < LOOKS.length; i++) if (LOOKS[i].equals(t.getString("oldLook"))) look = i;
        if (!t.getString("say").isEmpty()) { say = t.getString("say"); ui.answered(); }
    }

    private void send(String action, CompoundTag d) {
        d.putString("plot", view.getString("plot"));
        PacketDistributor.sendToServer(new DeskNet.Act(action, d));
    }
    private void send(String action) { send(action, new CompoundTag()); }

    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() { fit(W, H); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0xAA000000); }

    @Override public void tick() {
        if (++wait % 40 == 0) send("open");
    }

    private static String money(long v) { return Money.fmt(v); }
    private ListTag kinds() { return view.getList("kinds", Tag.TAG_COMPOUND); }
    private void go(int t) { tab = t; choosing = false; choosing = false; bundle = false; say = ""; ui.forget(); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        ui.frame();
        tip = "";
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);
        if (!view.contains("plot")) {
            text(g, font, view.contains("say") ? "You own no oil plot yet. Buy one first; then hire your people here." : "Loading...", x + 40, y + 90, W - 80, 4, TXT);
            if (net.indcomplex.core.Lanes.on("menus")) ui.button(g, font, x + W / 2 - 30, y + H - 40, 60, 15, "Home", true, TXT, mx, my, net.indcomplex.client.news.TabletApps::home);
            return;
        }
        header(g, x, y, mx, my);
        if (choosing) choosing(g, x, y, mx, my);
        else if (bundle) list(g, x, y, mx, my, BUY, BOTTOM - 24);
        else {
            verdict(g, x, y, mx, my);
            list(g, x, y, mx, my, tab, BOTTOM);
        }
        if (bundle) bundleBar(g, x, y, mx, my);
        if (!choosing) {
            text(g, font, say, x + 6, y + H - 20, W - 12, 2, ACC);
        }
        if (!tip.isEmpty()) g.renderTooltip(font, font.split(Component.literal(tip), 220), mx, my);
    }

    private void header(GuiGraphics g, int x, int y, int mx, int my) {
        ListTag plots = view.getList("plots", Tag.TAG_STRING);
        int right = x + W - 6;
        if (net.indcomplex.core.Lanes.on("menus")) {
            ui.button(g, font, right - 40, y + 3, 40, 13, "Home", true, TXT, mx, my, net.indcomplex.client.news.TabletApps::home);
            right -= 46;
        }
        if (plots.size() > 1) {
            ui.button(g, font, right - 60, y + 3, 60, 13, "Next site", true, TXT, mx, my, () -> {
                int i = 0;
                while (i < plots.size() && !plots.getString(i).equals(view.getString("plot"))) i++;
                CompoundTag d = new CompoundTag(); d.putString("plot", plots.getString((i + 1) % plots.size()));
                PacketDistributor.sendToServer(new DeskNet.Act("open", d));
            });
            right -= 66;
        }
        String cash = "";
        if (view.contains("funds")) cash = (view.getBoolean("company") ? "Company money " : "Your money ") + money(view.getLong("funds"));
        g.drawString(font, cash, right - font.width(cash), y + 6, GOOD, false);
        g.drawString(font, cut(font, view.getString("name"), right - x - 14 - font.width(cash)), x + 6, y + 6, 0xFFFFD27F, false);
        if (choosing || bundle) {
            g.drawString(font, choosing ? "Choose the building" : "Order the building with equipment", x + 6, y + 22, TXT, false);
            ui.button(g, font, x + W - 66, y + 18, 60, 15, "Back", true, TXT, mx, my, () -> {
                if (bundle) { bundle = false; choosing = true; } else choosing = false;
                ui.forget();
            });
            return;
        }
        int bx = x + 6;
        for (int i = 0; i < TABS.length; i++) {
            int k = i, w = TAB_W[i];
            ui.button(g, font, bx, y + 18, w, 15, TABS[i], true, tab == i ? 0xFFFFFFFF : DIM, mx, my, () -> go(k));
            if (tab == i) { g.fill(bx, y + 18, bx + w, y + 33, 0x3038BDF8); g.fill(bx, y + 31, bx + w, y + 33, ACC); }
            bx += w + 3;
        }
        if (view.getBoolean("facility")) ui.button(g, font, x + W - 110, y + 18, 56, 15, "Machines", true, TXT, mx, my, () -> OilPlantClient.open(view.getString("plot"), true));
        // sitesec: below
        if (net.indcomplex.core.Lanes.on("sitesec")) ui.button(g, font, x + W - 51, y + 18, 45, 15, "Guards", true, TXT, mx, my, () -> {
            CompoundTag w = new CompoundTag(); w.putString("plot", view.getString("plot"));
            net.indcomplex.client.garrison.GarrisonClient.openFor(w);
        });
        g.fill(x + 6, y + 33, x + W - 6, y + 34, EDGE);
    }

    /** Whether the site earns, the first thing in the way, and the button to it. */
    private void verdict(GuiGraphics g, int x, int y, int mx, int my) {
        int state = view.getInt("vState"), fix = view.getInt("vFix");
        int color = state == OilStatus.GOOD ? GOOD : state == OilStatus.PART ? WARN : BAD;
        g.fill(x + 6, y + 36, x + W - 6, y + 55, PANEL);
        g.fill(x + 6, y + 36, x + 9, y + 55, color);
        boolean button = fix != OilStatus.NONE && fix != tab;
        int w = W - 24 - (button ? 80 : 0);
        String s = view.getString("verdict");
        int lines = Math.min(2, wrap(font, s, w).size());
        text(g, font, s, x + 13, y + (lines == 1 ? 42 : 37), w, 2, color);
        if (mx >= x + 6 && mx < x + 6 + w && my >= y + 36 && my < y + 55 && wrap(font, s, w).size() > 2) tip = s;
        if (!button) return;
        String label = fix == OilStatus.MACHINES ? "Machines" : fix == OilStatus.BUY ? "Buy" : TABS[fix];
        ui.button(g, font, x + W - 82, y + 38, 74, 15, "> " + label, true, TXT, mx, my, () -> {
            if (fix == OilStatus.MACHINES) OilPlantClient.open(view.getString("plot"), true);
            else go(fix);
        });
    }

    /** The scrolling part of a tab: everything between the tabs and the answer line. */
    private void list(GuiGraphics g, int x, int y, int mx, int my, int which, int bottom) {
        int top = y + (bundle ? TOP : UNDER), end = y + bottom;
        shownH = end - top;
        scroll[which] = Math.max(0, Math.min(scroll[which], content - shownH));
        int from = top - scroll[which];
        clip(g, x, top, x + W, end);
        ui.clip(top, end);
        int to = which == BARRELS ? barrels(g, x, from, mx, my) : which == SHIPPING ? shipping(g, x, from, mx, my)
                : which == PEOPLE ? people(g, x, from, mx, my) : equipment(g, x, from, mx, my);
        ui.unclip();
        g.disableScissor();
        content = to - from;
        if (content > shownH) {
            int th = Math.max(10, shownH * shownH / content);
            int ty = top + (shownH - th) * Math.min(scroll[which], content - shownH) / (content - shownH);
            g.fill(x + W - 4, ty, x + W - 2, ty + th, 0xFF5A6A80);
        }
    }

    // ------------------------------------------------------------------ barrels: sell them, or carry them off
    private int barrels(GuiGraphics g, int x, int y, int mx, int my) {
        boolean boss = view.getBoolean("manages");
        g.drawString(font, boss ? "Pick to sell" : "Product", x + 8, y + 1, DIM, false);
        g.drawString(font, "In tank", x + 100, y + 1, DIM, false);
        right(g, "At filler", x + 228, y + 1, DIM);
        right(g, "In depot", x + 280, y + 1, DIM);
        right(g, "Price", x + 326, y + 1, DIM);
        right(g, "Left today", x + W - 10, y + 1, DIM);
        ListTag stock = view.getList("stock", Tag.TAG_COMPOUND);
        int[] depot = new int[PRODUCTS.length], left = new int[PRODUCTS.length];
        int filled = 0;
        for (int i = 0; i < Math.min(stock.size(), PRODUCTS.length); i++) {
            CompoundTag s = stock.getCompound(i);
            int ry = y + 11 + i * 12, bit = 1 << i;
            long cap = Math.max(1, s.getLong("cap"));
            depot[i] = s.getInt("depot");
            left[i] = s.getInt("left");
            filled += s.getInt("filler");
            boolean on = (ticked & bit) != 0;
            if (on) g.fill(x + 6, ry - 1, x + W - 6, ry + 11, 0x3038BDF8);
            // the whole name is the tick box
            if (boss) ui.button(g, font, x + 8, ry, 10, 10, on ? "x" : "", true, GOOD, mx, my, () -> ticked ^= bit);
            g.drawString(font, s.getString("name"), x + 23, ry + 1, TXT, false);
            g.fill(x + 96, ry, x + 180, ry + 10, 0xFF222731);
            g.fill(x + 96, ry, x + 96 + (int) (84 * Math.min(cap, s.getLong("tank")) / cap), ry + 10, 0xFF8A6A3A);
            g.drawString(font, s.getLong("tank") + "/" + s.getLong("cap"), x + 100, ry + 1, TXT, false);
            right(g, "" + s.getInt("filler"), x + 228, ry + 1, s.getInt("filler") > 0 ? TXT : DIM);
            right(g, "" + depot[i], x + 280, ry + 1, depot[i] > 0 ? TXT : DIM);
            right(g, money(s.getLong("price")), x + 326, ry + 1, GOOD);
            right(g, String.format("%,d", left[i]), x + W - 10, ry + 1, left[i] > 0 ? TXT : WARN);
        }
        y += 72;
        if (boss) {
            sellButton(g, x + 6, y, 190, "Sell picked", ticked, depot, left, stock, mx, my);
            sellButton(g, x + 200, y, W - 206, "Sell everything", -1, depot, left, stock, mx, my);
            y += 18;
            g.drawString(font, "Best price first. One press sells up to " + view.getInt("most") + " barrels.", x + 8, y + 1, DIM, false);
            y += 12;
        } else {
            g.drawString(font, "Only the owner or a company partner can sell.", x + 8, y + 1, DIM, false);
            y += 12;
        }
        if (filled > 0) {
            ui.button(g, font, x + 6, y, 190, 14, "Move " + filled + " filled barrels to the depot", true, TXT, mx, my, () -> send("move"));
            y += 17;
        }
        g.fill(x + 6, y + 1, x + W - 6, y + 2, EDGE);
        g.drawString(font, "Take barrels with you (into your bag, up to 64, at the refinery)", x + 8, y + 5, TXT, false);
        for (int i = 0; i < PRODUCTS.length; i++) {
            int k = i;
            ui.button(g, font, x + 6 + i * 78, y + 15, 76, 14, PRODUCTS[i], depot[i] > 0, TXT, mx, my, () -> {
                CompoundTag d = new CompoundTag(); d.putInt("product", k); send("take", d);
            });
        }
        y += 31;
        java.util.List<String> kept = new java.util.ArrayList<>();
        for (int i = 0; i < PRODUCTS.length; i++) if ((view.getInt("barrel") & 1 << i) == 0) kept.add(PRODUCTS[i]);
        y += text(g, font, kept.isEmpty() ? "Tanks stay near 0 while the Barrel Filler puts everything straight into barrels."
                : "Kept in the tank, not barrelled: " + String.join(", ", kept) + ". Change: Machines > Products > Barrel it. Other tanks stay near 0.",
                x + 8, y, W - 16, 3, DIM);
        return y;
    }

    private void right(GuiGraphics g, String s, int rx, int y, int color) { g.drawString(font, s, rx - font.width(s), y, color, false); }

    /** mask -1 = every product. The total is worked out as the server will; the server counts again. */
    private void sellButton(GuiGraphics g, int x, int y, int w, String name, int mask, int[] depot, int[] left, ListTag stock, int mx, int my) {
        int[] n = RefinerySite.plan(depot, left, mask, view.getInt("most"));
        int barrels = 0;
        long total = 0;
        for (int i = 0; i < Math.min(stock.size(), n.length); i++) {
            barrels += n[i];
            total += n[i] * stock.getCompound(i).getLong("price");
        }
        String label = barrels > 0 ? name + ": " + barrels + " for " + money(total) : mask == 0 ? "Pick products above to sell" : name + ": nothing to sell";
        ui.button(g, font, x, y, w, 16, label, barrels > 0, barrels > 0 ? PAY : TXT, mx, my, () -> {
            if (System.currentTimeMillis() - soldAt < 600) return;
            soldAt = System.currentTimeMillis();
            CompoundTag d = new CompoundTag();
            d.putInt("mask", mask);
            ticked = 0;
            say = "";
            send("sell", d);
        });
    }

    // ------------------------------------------------------------------ shipping: what happens to finished barrels
    private int shipping(GuiGraphics g, int x, int y, int mx, int my) {
        boolean boss = view.getBoolean("manages"), driver = view.getBoolean("driver");
        int now = view.getInt("ship");
        String wage = money(view.getLong("driverWage"));
        String missing = view.getString("truckMissing");
        String[] names = {"Driver sells them", "Your trucks store them", "Keep in depot"};
        String[] what = {"Your driver sells them. You get paid. Wage " + wage + " a day.",
                "To a port or airport. NOT sold. Needs truck + truck driver.",
                "Stay here, up to 2,000. NOT sold until you sell."};
        String[] lack = {driver ? "" : "No Shipping Driver.", missing.isEmpty() ? "" : missing.endsWith("no truck.") ? "No truck." : missing.contains("driver") ? "No truck driver." : "No port in reach.", ""};
        g.drawString(font, "Depot barrels go:", x + 8, y + 1, TXT, false);
        // left to right: Shipping STAFF_SELLS, OWN_COMPANY, KEEP
        for (int i = 0; i < 3; i++) {
            int k = i, bx = x + 6 + i * 131, by = y + 11;
            boolean current = now == i;
            g.fill(bx, by, bx + 126, by + 68, PANEL);
            if (current) {
                g.fill(bx, by, bx + 126, by + 1, GOOD); g.fill(bx, by + 67, bx + 126, by + 68, GOOD);
                g.fill(bx, by, bx + 1, by + 68, GOOD); g.fill(bx + 125, by, bx + 126, by + 68, GOOD);
            }
            g.drawString(font, names[i], bx + 4, by + 4, current ? GOOD : 0xFFFFD27F, false);
            text(g, font, what[i], bx + 4, by + 14, 119, 3, DIM);
            if (!lack[i].isEmpty()) g.drawString(font, lack[i], bx + 4, by + 42, WARN, false);
            boolean asked = !current && i != 0 && ui.asked("ship" + i, 0);
            ui.button(g, font, bx + 4, by + 52, 118, 14, current ? "Chosen now" : asked ? "Earns nothing. Sure?" : "Choose",
                    boss && !current, asked ? WARN : TXT, mx, my, () -> {
                        if (k != 0 && !ui.press("ship" + k, 0)) return;
                        ui.forget();
                        say = "";
                        CompoundTag d = new CompoundTag(); d.putInt("to", k); send("ship", d);
                    });
        }
        y += 81;
        // what the chosen way still needs
        String need = now == 0 && !driver ? "Nothing is sold until a Shipping Driver is hired (" + wage + " a day)."
                : now == 1 && missing.endsWith("no truck.") ? "Get a truck and hire a truck driver in the Tablet app Shipping co. Until then barrels only pile up here."
                : now == 1 && missing.contains("driver") ? "Hire a truck driver in the Tablet app Shipping co. Until then barrels only pile up here."
                : now == 1 && !missing.isEmpty() ? "No port or airport warehouse is in reach, so no truck can come."
                : now == 1 ? "Your trucks store them at " + view.getString("warehouse") + ", not sold. " + view.getString("truckNote") : "";
        if (!need.isEmpty()) y += text(g, font, need, x + 8, y, W - 16, 3, now == 1 && missing.isEmpty() ? DIM : WARN) + 2;
        if (boss && now == 0 && !driver) {
            ui.button(g, font, x + 6, y, 190, 14, "Hire the Shipping Driver", true, TXT, mx, my, () -> role("hire", Role.DRIVER));
            y += 17;
        }
        if (boss && now != 0 && driver) {
            g.drawString(font, "Refinery Shipping Driver not needed: " + wage + " a day.", x + 8, y + 3, WARN, false);
            ui.button(g, font, x + W - 106, y, 100, 14, "Let the driver go", true, TXT, mx, my, () -> role("fire", Role.DRIVER));
            y += 17;
        }
        if (!boss) return y;
        int jet = view.getInt("jet");
        g.fill(x + 6, y + 1, x + W - 6, y + 2, EDGE);
        g.drawString(font, "Diesel made into jet fuel: up to " + jet + "%", x + 8, y + 7, TXT, false);
        ui.button(g, font, x + W - 48, y + 4, 19, 14, "-", jet > 0, TXT, mx, my, () -> jet(false));
        ui.button(g, font, x + W - 25, y + 4, 19, 14, "+", jet < 100, TXT, mx, my, () -> jet(true));
        y += 19;
        y += text(g, font, "The Jet Fuel Unit may turn this share of new diesel into jet fuel, which pays more. The rest stays diesel.",
                x + 8, y, W - 16, 2, DIM);
        return y;
    }

    private void role(String action, Role r) { CompoundTag d = new CompoundTag(); d.putInt("role", r.ordinal()); send(action, d); }

    private void jet(boolean up) { CompoundTag d = new CompoundTag(); d.putBoolean("up", up); send("jet", d); }

    // ------------------------------------------------------------------ people
    private int people(GuiGraphics g, int x, int y, int mx, int my) {
        boolean boss = view.getBoolean("manages");
        ListTag roles = view.getList("roles", Tag.TAG_COMPOUND);
        if (view.getBoolean("noManager")) {
            text(g, font, "Hire a Site Manager to keep earning while you are offline", x + 8, y + 2, W - 16, 2, WARN);
            y += 14;
        }
        for (int i = 0; i < roles.size(); i++) {
            CompoundTag r = roles.getCompound(i);
            boolean hired = r.getBoolean("hired");
            int ry = y + i * 33, role = i;
            g.fill(x + 6, ry, x + W - 6, ry + 31, PANEL);
            g.fill(x + 6, ry, x + 9, ry + 31, hired ? 0xFF4CAF50 : 0xFF777777);
            g.drawString(font, r.getString("title"), x + 14, ry + 3, TXT, false);
            text(g, font, r.getString("status"), x + 14, ry + 13, W - 80, 2, DIM);
            if (boss) ui.button(g, font, x + W - 56, ry + 7, 46, 16, hired ? "Fire" : "Hire", true, TXT, mx, my, () -> {
                CompoundTag d = new CompoundTag(); d.putInt("role", role); send(hired ? "fire" : "hire", d);
            });
        }
        int end = y + roles.size() * 33;
        if (boss) ui.button(g, font, x + 6, end + 1, 104, 16, "Hire everyone", true, TXT, mx, my, () -> send("hireall"));
        return end + (boss ? 19 : 0);
    }

    // ------------------------------------------------------------------ buying equipment
    private int equipment(GuiGraphics g, int x, int y, int mx, int my) {
        if (!view.getBoolean("facility") && !bundle) y = buildingRow(g, x, y, mx, my);
        ListTag k = kinds();
        if (want.length != k.size()) want = new int[k.size()];
        for (int i = 0; i < k.size(); i++) y = bundle ? bundleRow(g, x, y, i, mx, my) : kindRow(g, x, y, i, mx, my);
        g.drawString(font, "Prices include installation.", x + 8, y + 3, DIM, false);
        if (mx >= x + 8 && mx < x + 170 && my >= y + 1 && my < y + 13 && my >= (height - H) / 2 + UNDER)
            tip = "A crew sets each piece up: list price plus 10%. A storage tank from the builders has no extra fee.";
        return y + 14;
    }

    private void card(GuiGraphics g, int x, int y, int h) { g.fill(x + 6, y, x + W - 6, y + h - 2, PANEL); }

    private int buildingRow(GuiGraphics g, int x, int y, int mx, int my) {
        boolean building = view.getBoolean("building");
        String why = building ? "" : !view.getBoolean("manages") ? "Only the owner or a company partner can order it."
                : view.contains("funds") && view.getLong("funds") < view.getLong("buildPrice") ? "Not enough money: you have " + money(view.getLong("funds")) : "";
        card(g, x, y, 28);
        g.drawString(font, "Refinery building", x + 12, y + 4, 0xFFFFD27F, false);
        text(g, font, building ? "Being built: " + view.getInt("percent") + "% done. Stay near the plot." : !why.isEmpty() ? why : "Order this first: the equipment goes in it.",
                x + 12, y + 15, W - 124, 1, why.isEmpty() ? DIM : WARN);
        if (!building) ui.button(g, font, x + W - 108, y + 4, 98, 17, "Choose " + money(view.getLong("buildPrice")), view.getBoolean("manages"), TXT, mx, my,
                () -> { choosing = true; say = ""; ui.forget(); });
        if (!building || !view.getBoolean("manages")) return y + 28;
        boolean asked = ui.asked("cancel", view.getLong("back"));
        ui.button(g, font, x + 6, y + 28, 210, 14, asked ? "Press again: " + money(view.getLong("back")) + " back" : "Cancel building order", true, TXT, mx, my,
                () -> { if (ui.press("cancel", view.getLong("back"))) send("cancel"); });
        return y + 45;
    }

    private int kindRow(GuiGraphics g, int x, int y, int i, int mx, int my) {
        CompoundTag r = kinds().getCompound(i);
        boolean tank = r.getBoolean("tank"), pump = r.getBoolean("pump");
        int have = r.getInt("have"), max = r.getInt("max"), free = r.getInt("free"), waiting = r.getInt("waiting");
        if (pump) pumps = Math.max(1, Math.min(pumps, free));
        int n = pump ? pumps : 1;
        long price = n * r.getLong("each");
        String why = r.getString("why");
        if (why.isEmpty() && view.contains("funds") && view.getLong("funds") < price) why = "Not enough money: you have " + money(view.getLong("funds"));
        int h = 29 + 9 * Math.min(2, wrap(font, why, W - 24).size()) + (why.isEmpty() ? 0 : 1);
        card(g, x, y, h);
        g.drawString(font, r.getString("name"), x + 12, y + 4, TXT, false);
        g.drawString(font, "You have " + have + " of " + max + (waiting > 0 ? " (" + waiting + " paid)" : ""), x + 128, y + 4, have >= max ? GOOD : DIM, false);
        String cost = money(price);
        g.drawString(font, cost, x + W - 114 - font.width(cost), y + 4, GOOD, false);
        int tx = x + 12;
        if (tank) {
            ui.button(g, font, tx, y + 14, 106, 12, "Holds: " + PRODUCTS[tankProduct], true, ACC, mx, my,
                    () -> { tankProduct = (tankProduct + 1) % PRODUCTS.length; ui.forget(); });
            tx += 111;
        } else if (pump) {
            ui.button(g, font, tx, y + 14, 14, 12, "-", pumps > 1, TXT, mx, my, () -> { pumps--; ui.forget(); });
            String s = "" + pumps;
            g.drawString(font, s, tx + 25 - font.width(s) / 2, y + 16, TXT, false);
            ui.button(g, font, tx + 36, y + 14, 14, 12, "+", pumps < free, TXT, mx, my, () -> { pumps++; ui.forget(); });
            tx += 55;
        }
        text(g, font, r.getString("what"), tx, y + 16, x + W - 112 - tx, 1, DIM);
        if (!why.isEmpty()) text(g, font, why, x + 12, y + 28, W - 24, 2, WARN);
        String key = tank ? "tank" + tankProduct : "kind" + i + "x" + n;
        ui.buy(g, font, x + W - 108, y + 5, 98, 18, n > 1 ? "Buy " + n : "Buy", key, price, why.isEmpty(), mx, my, () -> {
            say = "";
            CompoundTag d = new CompoundTag();
            d.putLong("shown", price);
            if (tank) { d.putInt("product", tankProduct); send("tank", d); return; }
            int[] one = new int[kinds().size()];
            one[i] = n;
            d.putIntArray("want", one);
            d.putInt("kind", i);
            send("equip", d);
        });
        return y + h;
    }

    // ------------------------------------------------------------------ the first order, with equipment
    private int bundleRow(GuiGraphics g, int x, int y, int i, int mx, int my) {
        CompoundTag r = kinds().getCompound(i);
        int free = r.getInt("free");
        want[i] = Math.max(0, Math.min(want[i], free));
        card(g, x, y, 21);
        g.drawString(font, r.getString("name"), x + 12, y + 6, TXT, false);
        String each = money(r.getLong("installed"));
        g.drawString(font, each, x + 196 - font.width(each), y + 6, DIM, false);
        ui.button(g, font, x + 206, y + 3, 16, 14, "-", want[i] > 0, TXT, mx, my, () -> { want[i]--; ui.forget(); });
        String s = want[i] + " of " + free;
        g.drawString(font, s, x + 248 - font.width(s) / 2, y + 6, TXT, false);
        ui.button(g, font, x + 274, y + 3, 16, 14, "+", want[i] < free, TXT, mx, my, () -> { want[i]++; ui.forget(); });
        String cost = money(want[i] * r.getLong("installed"));
        g.drawString(font, cost, x + W - 12 - font.width(cost), y + 6, want[i] > 0 ? GOOD : DIM, false);
        return y + 21;
    }

    /** what the server will charge at most for the equipment on the list */
    private long chosen() {
        long n = 0;
        ListTag k = kinds();
        for (int i = 0; i < Math.min(want.length, k.size()); i++) n += want[i] * k.getCompound(i).getLong("installed");
        return n;
    }

    private void bundleBar(GuiGraphics g, int x, int y, int mx, int my) {
        long starter = 0;
        for (Tag t : kinds()) starter += Math.min(((CompoundTag) t).getInt("start"), ((CompoundTag) t).getInt("free")) * ((CompoundTag) t).getLong("installed");
        long all = view.getLong("buildPrice") + chosen();
        int by = y + BOTTOM - 20;
        ui.button(g, font, x + 6, by, 160, 18, "Add a starter set (" + money(starter) + ")", true, ACC, mx, my, () -> {
            for (int i = 0; i < want.length; i++) want[i] = Math.min(kinds().getCompound(i).getInt("start"), kinds().getCompound(i).getInt("free"));
            ui.forget();
        });
        boolean can = !view.contains("funds") || view.getLong("funds") >= all;
        orderButton(g, x + 172, by, W - 178, all, can, "Order all for " + money(all), mx, my);
        if (!can && say.isEmpty()) text(g, font, "Not enough money: you have " + money(view.getLong("funds")), x + 6, y + H - 20, W - 12, 2, WARN);
    }

    private void orderButton(GuiGraphics g, int x, int y, int w, long all, boolean on, String label, int mx, int my) {
        boolean withEquipment = bundle;
        ui.buy(g, font, x, y, w, 18, label, "order" + look + withEquipment, all, on, mx, my, () -> {
            CompoundTag d = new CompoundTag();
            d.putInt("look", look);
            if (withEquipment && chosen() > 0) { d.putIntArray("want", want.clone()); d.putLong("shown", chosen()); }
            say = "";
            send("order", d);
            choosing = false; bundle = false; tab = BUY;
        });
    }

    // ------------------------------------------------------------------ the building order page
    private void choosing(GuiGraphics g, int x, int y, int mx, int my) {
        String old = view.getString("oldLook");
        for (int i = 0; i < LOOKS.length; i++) {
            int k = i, px = x + 60 + i % 2 * 148, py = y + 37 + i / 2 * 84;
            boolean open = old.isEmpty() || old.equals(LOOKS[i]);
            if (look == i) g.fill(px - 2, py - 2, px + 134, py + 68, 0xFFFFD27F);
            g.blit(net.indcomplex.core.Reg.id("textures/gui/oil/look_" + LOOKS[i] + ".png"), px, py, 132, 66, 0, 0, 328, 164, 328, 164);
            if (!open) g.fill(px, py, px + 132, py + 66, 0xB0202020);
            ui.button(g, font, px, py + 68, 132, 13, look == i ? "> " + LOOKS[i] + " <" : LOOKS[i], open, TXT, mx, my, () -> { look = k; ui.forget(); });
        }
        long price = view.getLong("buildPrice");
        boolean can = view.getBoolean("manages") && (!view.contains("funds") || view.getLong("funds") >= price);
        boolean turnkey = view.getBoolean("turnkey");
        orderButton(g, x + 6, y + H - 27, turnkey ? 210 : W - 12, price, can, "Order " + LOOKS[look] + " for " + money(price), mx, my);
        if (turnkey) ui.button(g, font, x + 222, y + H - 27, W - 228, 18, "Order with equipment...", view.getBoolean("manages"), TXT, mx, my, () -> {
            want = new int[kinds().size()];
            choosing = false; bundle = true; scroll[BUY] = 0; say = ""; ui.forget();
        });
        String why = !view.getBoolean("manages") ? "Only the owner or a company partner can order it."
                : !can ? "Not enough money: you have " + money(view.getLong("funds")) : "";
        g.drawString(font, why, x + 6, y + H - 8, WARN, false);
    }

    @Override protected boolean click(double mx, double my, int b) {
        return b == 0 && ui.click(mx, my) || super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        int which = bundle ? BUY : tab;
        scroll[which] = Math.max(0, Math.min(scroll[which] - (int) Math.signum(dy) * 16, content - shownH));
        return true;
    }
}
