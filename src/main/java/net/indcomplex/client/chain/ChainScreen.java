/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.chain;

import net.indcomplex.chain.ChainNet;
import net.indcomplex.client.hq.my.MyClient;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** 043 chain: ground-up supply chain command screen for one contract. */
public final class ChainScreen extends FitScreen {
    private static final int W = 468, H = 266, ROW = 28, FOOT = 24;
    private static final int BG = 0xF212171E, PANEL = 0xFF1B222B, PANEL_HI = 0xFF232D38, CARD = 0xFF161C24,
            EDGE = 0xFF334150, BAR = 0xFF0C1016, GOLD = 0xFFE8A838, TXT = 0xFFF2F5F8, DIM = 0xFF9AA7B6,
            GREEN = 0xFF5CD07A, GREEN_BG = 0xFF153824, GREEN_BTN = 0xFF1B6E3E, GREEN_BTN_HI = 0xFF238A4F,
            CYAN = 0xFF38BDF8, CYAN_BG = 0xFF123244, CYAN_BTN = 0xFF175573, CYAN_BTN_HI = 0xFF1E7199,
            BLUE = 0xFF60A5FA, BLUE_BG = 0xFF162A48, INDIGO = 0xFF818CF8, INDIGO_BG = 0xFF1D234A,
            AMBER = 0xFFFBBF24, AMBER_BG = 0xFF3A2B10, AMBER_BTN = 0xFF6E4E14, AMBER_BTN_HI = 0xFF8C641B,
            RED = 0xFFF87171, RED_BG = 0xFF3D1719, RED_BTN = 0xFF7A2427, RED_BTN_HI = 0xFF9C2E32,
            BTN = 0xFF25303C, BTN_HI = 0xFF344354;

    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private CompoundTag data;
    private final List<Hit> hits = new ArrayList<>();
    private final Scroll scroll = new Scroll();
    private String say = "";
    private boolean sayOk = true;
    private int age;
    private List<Component> tip;

    public ChainScreen(CompoundTag d) {
        super(Component.literal("Supply Chain"));
        data = d;
    }

    void update(CompoundTag d) {
        if (d.getInt("cid") != data.getInt("cid")) return;
        if (!d.getString("say").isEmpty()) { say = d.getString("say"); sayOk = d.getBoolean("ok"); }
        data = d;
    }

    private void send(String action, CompoundTag d) {
        d.putInt("cid", data.getInt("cid"));
        PacketDistributor.sendToServer(new ChainNet.Req(action, d));
    }

    private static CompoundTag tag(String k, String v) {
        CompoundTag t = new CompoundTag();
        t.putString(k, v);
        return t;
    }

    @Override protected void init() { fit(W, H); }
    @Override public void tick() { if (++age % 60 == 0) send("refresh", new CompoundTag()); }
    @Override public boolean isPauseScreen() { return false; }

    private void back() {
        String root = data.getString("root");
        MyClient.openPlace(root, "", root.isEmpty() ? "" : "JOBS");
    }

    @Override public boolean keyPressed(int key, int sc, int mod) {
        if (key == 256) { back(); return true; }
        return super.keyPressed(key, sc, mod);
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        tip = null;
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(0, 0, width, height, 0x8C000000);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);

        // --- Header Bar ---
        g.fill(x, y, x + W, y + 21, BAR);
        g.fill(x, y + 20, x + W, y + 21, GOLD);
        int rx = x + W - 4;
        rx = topBtn(g, rx, y + 3, "Close", BTN, BTN_HI, EDGE, mx, my, this::onClose);
        String root = data.getString("root");
        rx = topBtn(g, rx, y + 3, "Back", BTN, BTN_HI, EDGE, mx, my, this::back);

        if (data.contains("gone")) {
            g.drawString(font, "SUPPLY CHAIN", x + 8, y + 6, GOLD, false);
            para(g, data.getString("gone"), x + 10, y + 34, W - 20, 6, TXT);
            return;
        }

        boolean on = data.getBoolean("on"), begun = data.getBoolean("begun");
        int stuck = data.getInt("stuck"), pct = data.getInt("pct");
        ListTag rowList = data.getList("rows", Tag.TAG_COMPOUND);
        boolean complete = rowList.isEmpty() || pct >= 100 && stuck == 0;

        String statusLabel;
        int statusFg, statusBg;
        if (complete) { statusLabel = "COMPLETE"; statusFg = GREEN; statusBg = GREEN_BG; }
        else if (stuck > 0) { statusLabel = "STALLED - " + stuck + (stuck == 1 ? " ACTION" : " ACTIONS"); statusFg = RED; statusBg = RED_BG; }
        else if (on) { statusLabel = "RUNNING"; statusFg = GREEN; statusBg = GREEN_BG; }
        else if (begun) { statusLabel = "PAUSED"; statusFg = AMBER; statusBg = AMBER_BG; }
        else { statusLabel = "READY TO START"; statusFg = GOLD; statusBg = AMBER_BG; }

        int pillW = font.width(statusLabel) + 10;
        int pillX = rx - pillW - 2;
        pill(g, pillX, y + 4, statusLabel, statusFg, statusBg);
        g.drawString(font, cut("SUPPLY CHAIN: " + data.getString("title"), pillX - x - 14), x + 8, y + 6, GOLD, false);

        // --- Pipeline KPI & Progress Card ---
        int ky = y + 24;
        g.fill(x + 5, ky, x + W - 5, ky + 64, CARD);
        g.renderOutline(x + 5, ky, W - 10, 64, EDGE);

        // Progress bar row
        int barX = x + 11, barY = ky + 6, barW = 190, barH = 8;
        g.fill(barX, barY, barX + barW, barY + barH, BAR);
        g.renderOutline(barX, barY, barW, barH, EDGE);
        int fillW = (int) Math.round((barW - 2) * Math.max(0, Math.min(100, pct)) / 100.0);
        if (fillW > 0) g.fill(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1, stuck > 0 ? AMBER : complete ? GREEN : CYAN);
        String pctStr = pct + "% Complete";
        g.drawString(font, pctStr, barX + barW + 6, barY, complete ? GREEN : TXT, false);

        // Pipeline stage counters right-aligned on progress row
        int doneR = data.getInt("doneRows"), makeR = data.getInt("makingRows"), shipR = data.getInt("shippingRows"), buyR = data.getInt("buyingRows");
        String breakdown = doneR + " Stock  " + makeR + " Make  " + shipR + " Transit  " + buyR + " Buy";
        int bw = font.width(breakdown);
        if (barX + barW + 10 + font.width(pctStr) + bw < x + W - 12) {
            g.drawString(font, breakdown, x + W - 11 - bw, barY, DIM, false);
        }

        // 4-column Financial KPI Strip
        long pay = data.getLong("pay"), spent = data.getLong("spent"), todo = data.getLong("todo"), limit = data.getLong("limit");
        long keep = pay - spent - todo;
        int fy = ky + 19, colW = (W - 22) / 4;
        kpi(g, x + 11, fy, "CONTRACT PAY", Money.fmt(pay), TXT);
        kpi(g, x + 11 + colW, fy, "SPENT SO FAR", Money.fmt(spent), spent > 0 ? TXT : DIM);
        kpi(g, x + 11 + colW * 2, fy, "EST. BUY LEFT", Money.fmt(todo), todo > 0 ? AMBER : GREEN);
        String prof = (keep >= 0 ? "+" : "-") + Money.fmt(Math.abs(keep)) + (pay > 0 ? " (" + (100 * keep / pay) + "%)" : "");
        kpi(g, x + 11 + colW * 3, fy, "EST. NET PROFIT", prof, keep < 0 ? RED : GREEN);
        if (inBox(mx, my, x + 11 + colW * 3, fy, colW, 20)) {
            tip = List.of(
                    Component.literal("Estimated Net Profit (Pre-Wage)"),
                    Component.literal("Contract Pay minus Spent So Far and Est. Buy Left."));
        }

        // Action Control Row
        int ay = ky + 44;
        String primaryLabel = on ? "Pause Chain" : begun ? "Resume Chain" : "Auto-Run Chain";
        int pFill = on ? AMBER_BTN : GREEN_BTN, pHov = on ? AMBER_BTN_HI : GREEN_BTN_HI, pEdge = on ? AMBER : GREEN;
        int primW = on ? 84 : begun ? 92 : 96;
        filledBtn(g, x + 11, ay, primW, 15, primaryLabel, pFill, pHov, pEdge, TXT, mx, my, () -> {
            CompoundTag t = new CompoundTag();
            t.putLong("limit", limit);
            send(on ? "stop" : "start", t);
        });

        int qx = x + 11 + primW + 6;
        int choiceCount = data.getInt("choiceCount"), makeChoice = data.getInt("makeChoiceCount");
        if (choiceCount > 0) {
            boolean allMake = makeChoice >= choiceCount;
            boolean allBuy = makeChoice == 0;
            filledBtn(g, qx, ay, 82, 15, "Make All I Can", allMake ? CYAN_BG : BTN, CYAN_BTN_HI, allMake ? CYAN : EDGE, allMake ? CYAN : TXT, mx, my, () -> send("all_mode", tag("to", "make")));
            if (inBox(mx, my, qx, ay, 82, 15)) {
                tip = List.of(
                        Component.literal("Make All I Can"),
                        Component.literal("Uses own stock first, manufactures every craftable part across all your companies, and buys only what you cannot make."));
            }
            qx += 86;
            filledBtn(g, qx, ay, 68, 15, "Buy Missing", allBuy ? AMBER_BG : BTN, AMBER_BTN_HI, allBuy ? AMBER : EDGE, allBuy ? AMBER : TXT, mx, my, () -> send("all_mode", tag("to", "buy")));
            if (inBox(mx, my, qx, ay, 68, 15)) {
                tip = List.of(
                        Component.literal("Buy Missing"),
                        Component.literal("Switches craftable items to market purchase for fastest delivery."));
            }
        }

        // Buying Limit compact stepper (right-aligned)
        int lx = x + W - 134;
        boolean overLim = spent + todo > limit;
        g.drawString(font, "Limit", lx, ay + 4, overLim ? RED : DIM, false);
        filledBtn(g, lx + 28, ay, 14, 15, "-", BTN, BTN_HI, EDGE, TXT, mx, my, () -> limit(limit - step(limit - 1)));
        String limTxt = shortMoney(limit);
        g.drawString(font, limTxt, lx + 44 + (58 - font.width(limTxt)) / 2, ay + 4, overLim ? RED : TXT, false);
        filledBtn(g, lx + 104, ay, 14, 15, "+", BTN, BTN_HI, EDGE, TXT, mx, my, () -> limit(limit + step(limit)));
        if (inBox(mx, my, lx, ay, 120, 15)) {
            tip = List.of(
                    Component.literal("Spend Limit: " + Money.fmt(limit)),
                    Component.literal(overLim
                            ? "Warning: Estimated spend (" + Money.fmt(spent + todo) + ") exceeds this limit."
                            : "Safety cap for automated part purchases and inter-site trucking."));
        }

        // --- Optional Shipyard / Action Banner ---
        String dock = data.getString("dock"), stall = data.getString("stall"), dockKey = data.getString("dockKey");
        boolean isShip = !dock.equals("none");
        boolean needBanner = isShip && (dock.isEmpty() || !stall.isEmpty());
        int listY = ky + 68;
        if (needBanner) {
            int by = ky + 67;
            boolean canStart = data.getBoolean("canStartDock");
            int bBg = dock.isEmpty() ? (canStart ? CYAN_BG : AMBER_BG) : RED_BG;
            int bEdge = dock.isEmpty() ? (canStart ? CYAN : AMBER) : RED;
            g.fill(x + 5, by, x + W - 5, by + 19, bBg);
            g.renderOutline(x + 5, by, W - 10, 19, bEdge);

            int brx = x + W - 9;
            String openTarget = dockKey.isEmpty() ? "" : dockKey;
            int openW = 78;
            brx -= openW;
            filledBtn(g, brx, by + 2, openW, 15, "Open Shipyard", BTN, BTN_HI, EDGE, TXT, mx, my,
                    () -> MyClient.openPlace(root, openTarget, !stall.isEmpty() && stall.contains("Staff") ? "STAFF" : "JOBS"));
            if (dock.isEmpty() && canStart) {
                String startLbl = "Start Hull";
                int sw = font.width(startLbl) + 14;
                brx -= sw + 4;
                filledBtn(g, brx, by + 2, sw, 15, startLbl, GREEN_BTN, GREEN_BTN_HI, GREEN, TXT, mx, my, () -> send("start_dock", new CompoundTag()));
            }
            String msg = dock.isEmpty()
                    ? (canStart ? "Hull not started yet — ready at " + data.getString("freeDockName") + "." : "Hull not started yet — check shipyard size, dry basin & required gear.")
                    : dock + ": " + stall;
            g.drawString(font, cut(msg, brx - x - 16), x + 10, by + 6, dock.isEmpty() && canStart ? TXT : bEdge, false);
            listY = by + 22;
        }

        // --- Supply Tree Rows ---
        int listH = y + H - FOOT - 3 - listY;
        rows(g, x + 5, listY, W - 14, listH, mx, my);

        // --- Footer ---
        g.fill(x, y + H - FOOT, x + W, y + H, BAR);
        g.fill(x, y + H - FOOT, x + W, y + H - FOOT + 1, EDGE);
        String foot = say.isEmpty()
                ? "Auto-uses own stock -> your companies' factories -> on-site carry or truck -> market buy for missing parts."
                : say;
        para(g, foot, x + 8, y + H - FOOT + 4, W - 16, 2, say.isEmpty() ? DIM : sayOk ? GREEN : RED);

        if (tip != null && !tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
    }

    private void kpi(GuiGraphics g, int x, int y, String label, String val, int valColor) {
        g.drawString(font, label, x, y, DIM, false);
        g.drawString(font, val, x, y + 10, valColor, false);
    }

    private void rows(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        ListTag rows = data.getList("rows", Tag.TAG_COMPOUND);
        if (rows.isEmpty()) {
            g.fill(x, y, x + w, y + 26, GREEN_BG);
            g.renderOutline(x, y, w, 26, GREEN);
            g.drawString(font, "All required parts for this contract are ready!", x + 10, y + 9, GREEN, false);
            return;
        }
        int off = scroll.set(rows.size() * ROW, h);
        clip(g, x, y, x + w + 5, y + h);
        for (int i = 0; i < rows.size(); i++) {
            int cy = y + i * ROW - off;
            if (cy + ROW > y && cy < y + h) row(g, rows.getCompound(i), x, cy, w, mx, my, y, y + h);
        }
        g.disableScissor();
        scroll.bar(g, x + w + 3, y, h);
    }

    private void row(GuiGraphics g, CompoundTag r, int x, int y, int w, int mx, int my, int top, int bottom) {
        int depth = r.getInt("depth"), in = Math.min(depth * 11, 55);
        int c = r.getInt("colour");
        String tag = r.getString("tag"), mode = r.getString("mode"), item = r.getString("item");
        if (tag.isEmpty()) tag = c == 2 ? "ACTION" : c == 1 ? "STOCK" : mode.equals("buy") ? "BUYING" : "MAKING";

        int pillFg, pillBg;
        switch (tag) {
            case "STOCK" -> { pillFg = GREEN; pillBg = GREEN_BG; }
            case "MAKING" -> { pillFg = CYAN; pillBg = CYAN_BG; }
            case "ON-SITE" -> { pillFg = BLUE; pillBg = BLUE_BG; }
            case "SHIPPING" -> { pillFg = INDIGO; pillBg = INDIGO_BG; }
            case "BUYING" -> { pillFg = AMBER; pillBg = AMBER_BG; }
            default -> { pillFg = RED; pillBg = RED_BG; }
        }
        int stateColor = c == 1 ? GREEN : c == 2 ? RED : c == 3 ? AMBER : DIM;

        int rx = x + in, rw = w - in, rh = ROW - 2;
        boolean hovered = inBox(mx, my, rx, Math.max(top, y), rw, Math.min(bottom, y + rh) - Math.max(top, y));
        g.fill(rx, y, x + w, y + rh, hovered ? PANEL_HI : PANEL);
        g.fill(rx, y, rx + 2, y + rh, pillFg);
        // Tree connector lines
        if (in > 0) {
            g.fill(rx - 7, y, rx - 6, y + 13, EDGE);
            g.fill(rx - 6, y + 12, rx, y + 13, EDGE);
        }

        g.renderItem(new ItemStack(Prices.item(item)), rx + 4, y + 5);
        int left = rx + 23, right = x + w - 4;

        // Right-side Make / Buy toggle with savings tooltip
        if (r.getBoolean("choice")) {
            int buyX = right - 31, makeX = right - 67;
            toggle(g, makeX, y + 6, 34, "Make", mode.equals("make"), CYAN_BTN, CYAN, mx, my, top, bottom, () -> mode(item, "make"));
            toggle(g, buyX, y + 6, 31, "Buy", mode.equals("buy"), AMBER_BTN, AMBER, mx, my, top, bottom, () -> mode(item, "buy"));
            if (inBox(mx, my, makeX, Math.max(top, y + 6), 67, Math.min(bottom, y + 20) - Math.max(top, y + 6))) {
                long bCost = r.getLong("buyCost"), mCost = r.getLong("makeCost");
                int eq = Math.max(1, r.getInt("evalQty"));
                List<Component> t = new ArrayList<>();
                t.add(Component.literal("Make vs Buy (" + eq + "x " + Prices.nice(item) + ")"));
                if (bCost > 0) {
                    long diff = bCost - mCost;
                    long unitSave = diff / eq;
                    t.add(Component.literal("In-house raw est.: " + Money.fmt(mCost) + "   |   Buy est.: " + Money.fmt(bCost)));
                    if (diff > 0) t.add(Component.literal("Making in-house saves ~" + Money.fmt(diff) + " (~" + Money.fmt(unitSave) + "/unit before wages)."));
                    else if (diff < 0) t.add(Component.literal("Buying is cheaper by ~" + Money.fmt(-diff) + " right now."));
                } else {
                    t.add(Component.literal("Toggle between crafting in your own facilities or buying from the market."));
                }
                tip = t;
            }
            right -= 72;
        } else {
            String fixed = mode.equals("make") || mode.equals("inner") ? "In-House" : "Market";
            int fw = font.width(fixed);
            g.drawString(font, fixed, right - fw - 2, y + 9, DIM, false);
            right -= fw + 8;
        }

        // 1-click Fix button when stuck
        String fix = r.getString("fix");
        if (!fix.isEmpty()) {
            String fixLabel = prettyFix(fix, r.getString("label"));
            int bw = Math.min(92, font.width(fixLabel) + 10);
            right -= bw;
            seenFilled(g, right, y + 6, bw, 14, fixLabel, RED_BTN, RED_BTN_HI, RED, mx, my, top, bottom, () -> fix(r));
            right -= 4;
        }

        // Top line: [PILL] have/need Item Name @ Facility  $cost
        int px = left;
        px += pill(g, px, y + 3, tag, pillFg, pillBg) + 4;
        int have = r.getInt("have"), need = r.getInt("need");
        String cnt = have + "/" + need;
        g.drawString(font, cnt, px, y + 4, have >= need ? GREEN : TXT, false);
        px += font.width(cnt) + 5;

        String where = r.getString("where");
        String cost = r.getLong("cost") > 0 ? " " + shortMoney(r.getLong("cost")) : "";
        String title = Prices.nice(item) + (where.isEmpty() ? "" : " @ " + where) + cost;
        g.drawString(font, cut(title, Math.max(10, right - px)), px, y + 4, TXT, false);

        // Bottom line: mini progress bar + status sentence
        int barY = y + 17;
        int miniW = 28;
        g.fill(left, barY + 1, left + miniW, barY + 5, BAR);
        int mf = need <= 0 ? miniW : (int) Math.round(miniW * Math.min(1.0, (double) have / need));
        if (mf > 0) g.fill(left, barY + 1, left + mf, barY + 5, have >= need ? GREEN : pillFg);

        int stX = left + miniW + 5;
        String state = r.getString("state");
        g.drawString(font, cut(state, Math.max(10, right - stX)), stX, y + 15, stateColor, false);

        if (tip == null && hovered && inBox(mx, my, left, Math.max(top, y), right - left, Math.min(bottom, y + rh) - Math.max(top, y))
                && (font.width(state) > right - stX || font.width(title) > right - px)) {
            tip = List.of(Component.literal(Prices.nice(item) + " (" + cnt + ")" + (where.isEmpty() ? "" : " — " + where)),
                    Component.literal(state));
        }
    }

    private static String prettyFix(String fix, String raw) {
        String head = fix.split("\\|")[0];
        return switch (head) {
            case "limit" -> "Raise Limit";
            case "buy" -> "Switch to Buy";
            case "make" -> "Make In-House";
            case "hire" -> "Hire Staff";
            case "money" -> "Add Funds";
            case "dock" -> "Start Hull";
            case "place" -> "Open Facility";
            case "again" -> "Restart Order";
            default -> raw.isEmpty() ? "Fix" : raw;
        };
    }

    private int pill(GuiGraphics g, int x, int y, String text, int fg, int bg) {
        int pw = font.width(text) + 8;
        g.fill(x, y, x + pw, y + 10, bg);
        g.renderOutline(x, y, pw, 10, fg);
        g.drawString(font, text, x + 4, y + 1, fg, false);
        return pw;
    }

    private void toggle(GuiGraphics g, int x, int y, int w, String label, boolean set, int onBg, int onEdge, int mx, int my, int top, int bottom, Runnable run) {
        int lo = Math.max(y, top), hi = Math.min(y + 14, bottom);
        boolean ok = hi - lo >= 9, over = ok && inBox(mx, my, x, lo, w, hi - lo);
        g.fill(x, y, x + w, y + 14, set ? onEdge : over ? TXT : EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + 13, set ? onBg : over ? BTN_HI : BTN);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + 3, set ? TXT : DIM, false);
        if (ok && !set) hits.add(new Hit(x, lo, w, hi - lo, run));
    }

    private void seenFilled(GuiGraphics g, int x, int y, int w, int h, String label, int bg, int hovBg, int edge, int mx, int my, int top, int bottom, Runnable run) {
        int lo = Math.max(y, top), hi = Math.min(y + h, bottom);
        boolean ok = hi - lo >= 9;
        filledBtn(g, x, y, w, h, label, bg, hovBg, edge, TXT, ok ? mx : -1, ok ? my : -1, ok ? run : null);
    }

    private int topBtn(GuiGraphics g, int rightX, int y, String label, int bg, int hovBg, int edge, int mx, int my, Runnable run) {
        int w = font.width(label) + 12;
        filledBtn(g, rightX - w, y, w, 14, label, bg, hovBg, edge, TXT, mx, my, run);
        return rightX - w - 4;
    }

    private void filledBtn(GuiGraphics g, int x, int y, int w, int h, String label, int bg, int hovBg, int edge, int fg, int mx, int my, Runnable run) {
        boolean over = run != null && inBox(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, over ? TXT : edge);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, over ? hovBg : bg);
        String s = cut(label, w - 6);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2, fg, false);
        if (run != null) hits.add(new Hit(x, y, w, h, run));
    }

    private static boolean inBox(int mx, int my, int x, int y, int w, int h) {
        return w > 0 && h > 0 && mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private String cut(String s, int w) {
        if (w <= 4) return "";
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(0, w - 7)) + "..";
    }

    private void para(GuiGraphics g, String s, int x, int y, int w, int most, int colour) {
        var l = font.split(Component.literal(s), w);
        for (int i = 0; i < Math.min(most, l.size()); i++) g.drawString(font, l.get(i), x, y + i * 10, colour, false);
    }

    private static String shortMoney(long v) {
        if (Math.abs(v) >= 1_000_000) return String.format("$%.1fM", v / 1_000_000.0);
        if (Math.abs(v) >= 10_000) return String.format("$%.0fk", v / 1_000.0);
        return Money.fmt(v);
    }

    private static long step(long limit) { return limit < 100_000 ? 5_000 : limit < 1_000_000 ? 50_000 : 250_000; }
    private void limit(long to) { CompoundTag t = new CompoundTag(); t.putLong("to", Math.max(1_000, to)); send("limit", t); }
    private void mode(String item, String to) { CompoundTag t = tag("item", item); t.putString("to", to); send("mode", t); }

    private void fix(CompoundTag r) {
        String[] f = r.getString("fix").split("\\|");
        String root = data.getString("root"), dockKey = data.getString("dockKey");
        switch (f[0]) {
            case "limit" -> limit(Math.max(data.getLong("limit"), data.getLong("spent") + data.getLong("todo") * 11 / 10 + 5_000));
            case "buy", "make" -> mode(f.length > 1 ? f[1] : r.getString("item"), f[0]);
            case "again" -> send("again", tag("path", r.getString("path")));
            case "dock" -> {
                if (data.getBoolean("canStartDock")) send("start_dock", new CompoundTag());
                else MyClient.openPlace(root, dockKey, "JOBS");
            }
            case "hire" -> MyClient.openPlace(f[1], f[2], "STAFF");
            case "place" -> MyClient.openPlace(f[1], f[2], "JOBS");
            case "money" -> MyClient.openPlace(root, "", "MONEY");
            case "companies" -> MyClient.openPlace(root, "", "FACILITIES");
            default -> MyClient.openPlace(root, "", "JOBS");
        }
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) for (Hit h : List.copyOf(hits)) if (h.in(mx, my)) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            say = "";
            h.run().run();
            return true;
        }
        return false;
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        scroll.wheel(dy, ROW);
        return true;
    }
}
