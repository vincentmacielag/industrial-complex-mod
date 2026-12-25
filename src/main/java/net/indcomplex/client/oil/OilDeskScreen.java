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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static net.indcomplex.client.news.BuyUi.*;

public final class OilDeskScreen extends FitScreen {
    private static final int W = 400, H = 234, TOP = 36, BOTTOM = H - 24;
    private static final String[] LOOKS = {"steelworks", "brick", "concrete", "glasshouse"};
    private static final String[] PRODUCTS = {"crude oil", "refined oil", "gasoline", "diesel", "jet fuel"};
    private static final String[] TABS = {"Barrels", "People", "Buy equipment"};
    private static final int BARRELS = 0, PEOPLE = 1, BUY = 2;

    private final BuyUi ui = new BuyUi();
    private CompoundTag view = new CompoundTag();
    private int tab = PEOPLE, wait, tankProduct = 1, take = 2, pumps = 1, look;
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
            if (!t.getBoolean("facility")) tab = BUY; else if (view.contains("plot")) tab = PEOPLE;
            choosing = false; bundle = false; say = ""; pumps = 1;
            scroll[0] = scroll[1] = scroll[2] = 0;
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
    private void go(int t) { tab = t; choosing = false; bundle = false; say = ""; ui.forget(); }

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
        else list(g, x, y, mx, my, tab, BOTTOM);
        if (bundle) bundleBar(g, x, y, mx, my);
        if (!choosing) {
            String line = !say.isEmpty() ? say : tab == BARRELS ? view.getString("note") : "";
            text(g, font, line, x + 6, y + H - 20, W - 12, 2, ACC);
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
            int k = i, w = i == BUY ? 112 : 72;
            ui.button(g, font, bx, y + 18, w, 15, TABS[i], true, tab == i ? 0xFFFFFFFF : DIM, mx, my, () -> go(k));
            if (tab == i) { g.fill(bx, y + 18, bx + w, y + 33, 0x3038BDF8); g.fill(bx, y + 31, bx + w, y + 33, ACC); }
            bx += w + 3;
        }
        g.fill(x + 6, y + 33, x + W - 6, y + 34, EDGE);
    }

    /** The scrolling part of a tab: everything between the tabs and the answer line. */
    private void list(GuiGraphics g, int x, int y, int mx, int my, int which, int bottom) {
        int top = y + TOP, end = y + bottom;
        shownH = end - top;
        scroll[which] = Math.max(0, Math.min(scroll[which], content - shownH));
        int from = top - scroll[which];
        clip(g, x, top, x + W, end);
        ui.clip(top, end);
        int to = which == BARRELS ? barrels(g, x, from, mx, my) : which == PEOPLE ? people(g, x, from, mx, my) : equipment(g, x, from, mx, my);
        ui.unclip();
        g.disableScissor();
        content = to - from;
        if (content > shownH) {
            int th = Math.max(10, shownH * shownH / content);
            int ty = top + (shownH - th) * Math.min(scroll[which], content - shownH) / (content - shownH);
            g.fill(x + W - 4, ty, x + W - 2, ty + th, 0xFF5A6A80);
        }
    }

    // ------------------------------------------------------------------ barrels
    private int barrels(GuiGraphics g, int x, int y, int mx, int my) {
        boolean boss = view.getBoolean("manages"), building = view.getBoolean("building"), built = view.getBoolean("facility");
        g.drawString(font, "In tanks (barrels)", x + 90, y + 1, DIM, false);
        g.drawString(font, "At filler", x + 240, y + 1, DIM, false);
        g.drawString(font, "In depot", x + 320, y + 1, DIM, false);
        ListTag stock = view.getList("stock", Tag.TAG_COMPOUND);
        for (int i = 0; i < stock.size(); i++) {
            CompoundTag s = stock.getCompound(i);
            int ry = y + 12 + i * 13;
            long cap = Math.max(1, s.getLong("cap"));
            g.drawString(font, s.getString("name"), x + 8, ry + 2, TXT, false);
            g.fill(x + 90, ry, x + 230, ry + 11, 0xFF222731);
            g.fill(x + 90, ry, x + 90 + (int) (140 * Math.min(cap, s.getLong("tank")) / cap), ry + 11, 0xFF8A6A3A);
            g.drawString(font, s.getLong("tank") + " / " + s.getLong("cap"), x + 94, ry + 2, TXT, false);
            g.drawString(font, "" + s.getInt("filler"), x + 240, ry + 2, TXT, false);
            g.drawString(font, "" + s.getInt("depot"), x + 320, ry + 2, TXT, false);
        }
        g.drawString(font, "Pumpjacks: " + view.getInt("pumpjacks") + " of " + view.getInt("pumpMax") + "    Tanks: " + view.getInt("tanks") + " of 8"
                + (building ? "    Building: " + view.getInt("percent") + "% built, stay near" : ""), x + 8, y + 80, DIM, false);
        ui.button(g, font, x + 6, y + 92, 92, 16, "Move to depot", true, TXT, mx, my, () -> send("move"));
        if (boss) ui.button(g, font, x + 102, y + 92, 60, 16, "Sell now", true, TXT, mx, my, () -> send("sell"));
        ui.button(g, font, x + 166, y + 92, 128, 16, "Barrel: " + PRODUCTS[take], true, TXT, mx, my, () -> take = (take + 1) % PRODUCTS.length);
        ui.button(g, font, x + 298, y + 92, 42, 16, "Take", true, TXT, mx, my, () -> { CompoundTag d = new CompoundTag(); d.putInt("product", take); send("take", d); });
        // sitesec: below
        if (net.indcomplex.core.Lanes.on("sitesec")) ui.button(g, font, x + 344, y + 92, 50, 16, "Guards", true, TXT, mx, my, () -> {
            CompoundTag w = new CompoundTag(); w.putString("plot", view.getString("plot"));
            net.indcomplex.client.garrison.GarrisonClient.openFor(w);
        });
        if (!boss) return y + 112;
        text(g, font, view.getString("shipping"), x + 8, y + 113, W - 16, 1, TXT);
        ui.button(g, font, x + 6, y + 124, 104, 16, "Change shipping", true, TXT, mx, my, () -> send("ship"));
        g.drawString(font, "Diesel to jet units: " + view.getInt("jet") + "%", x + 122, y + 128, TXT, false);
        ui.button(g, font, x + 270, y + 124, 18, 16, "-", true, TXT, mx, my, () -> jet(false));
        ui.button(g, font, x + 292, y + 124, 18, 16, "+", true, TXT, mx, my, () -> jet(true));
        if (building) {
            boolean asked = ui.asked("cancel", view.getLong("back"));
            ui.button(g, font, x + 6, y + 144, 210, 16, asked ? "Press again: " + money(view.getLong("back")) + " back" : "Cancel building order", true, TXT, mx, my,
                    () -> { if (ui.press("cancel", view.getLong("back"))) send("cancel"); });
            return y + 162;
        }
        return y + 142;
    }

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
        if (mx >= x + 8 && mx < x + 170 && my >= y + 1 && my < y + 13 && my >= (height - H) / 2 + TOP)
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
        return y + 28;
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
