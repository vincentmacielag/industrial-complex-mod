/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.turnkey.milbase;

import net.indcomplex.campus.Campus;
import net.indcomplex.campus.SiteLand;
import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Money;
import net.indcomplex.turnkey.milbase.MilBaseNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static net.indcomplex.client.news.BuyUi.*;

final class MilBaseBuildScreen extends FitScreen {
    private static final int W = 432, H = 240, PLAN = 136;
    private static final String[] FRONTS = {"South", "West", "North", "East"};

    private final BuyUi ui = new BuyUi();
    private CompoundTag st = new CompoundTag();
    private final CompoundTag pick = new CompoundTag();
    private String tab = "new", say = "";
    private int claimIdx, addonIdx, addonRot, selOrder, selSpot = -1, scroll, content, ticks;
    private boolean tall, asked;

    MilBaseBuildScreen() { super(Component.literal("Military Base Builder")); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0xAA000000); }
    @Override protected void init() {
        fit(W, H);
        if (asked) return;
        asked = true;
        pick.putString("layout", "military_base");
        pick.putBoolean("walls", true);
        pick.putBoolean("pads", true);
        ask("open");
    }
    @Override public void tick() { if (++ticks % 40 == 0 && st.getBoolean("on")) ask("refresh"); }

    void show(CompoundTag t) {
        st = t;
        if (!t.getBoolean("on")) return;
        tab = t.getString("tab");
        if (!t.getString("say").isEmpty()) { say = t.getString("say"); ui.answered(); }
        ListTag claims = t.getList("claims", Tag.TAG_COMPOUND);
        if (claims.isEmpty()) claimIdx = 0;
        else if (claimIdx >= claims.size()) claimIdx = 0;
        if (t.contains("detail")) selOrder = t.getCompound("detail").getInt("id");
    }

    private void ask(String action) { ask(action, 0, d -> {}); }
    private void ask(String action, long shown, java.util.function.Consumer<CompoundTag> more) {
        CompoundTag d = pick.copy();
        d.putString("tab", tab);
        d.putInt("order", selOrder);
        d.putLong("shown", shown);
        more.accept(d);
        PacketDistributor.sendToServer(new MilBaseNet.Req(action, d));
    }

    private void go(String to) { tab = to; scroll = 0; say = ""; ui.forget(); ask("refresh"); }
    private static String money(long v) { return Money.fmt(v); }

    private void setOverride(int idx, String val) {
        CompoundTag ov = pick.getCompound("ov");
        if (val == null) ov.remove(String.valueOf(idx));
        else ov.putString(String.valueOf(idx), val);
        pick.put("ov", ov);
        ask("refresh");
    }

    private boolean holds(CompoundTag claim, int pw, int pd, int front) {
        boolean across = (front & 1) == 1;
        ListTag near = claim.getList("land", Tag.TAG_INT_ARRAY);
        int[][] boxes = new int[near.size()][];
        for (int i = 0; i < boxes.length; i++) boxes[i] = near.getIntArray(i);
        return SiteLand.place(claim.getIntArray("box"), boxes, across ? pd : pw, across ? pw : pd) != null;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        ui.frame();
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);
        g.drawString(font, title, x + 8, y + 6, TXT, false);
        if (Lanes.on("menus")) ui.button(g, font, x + W - 52, y + 3, 46, 14, "Home", true, TXT, mx, my, TabletApps::home);
        if (!st.contains("on")) { g.drawString(font, "Asking the builders...", x + 8, y + 26, DIM, false); return; }
        if (!st.getBoolean("on")) { text(g, font, st.getString("say"), x + 8, y + 26, W - 16, 6, WARN); return; }
        String cash = st.getString("payer") + ": " + money(st.getLong("balance"));
        g.drawString(font, cut(font, cash, 190), x + W - 58 - Math.min(190, font.width(cash)), y + 6, DIM, false);

        int n = st.getList("orders", Tag.TAG_COMPOUND).size();
        tab(g, x + 6, y + 19, 138, "New Military Base", "new", mx, my);
        tab(g, x + 147, y + 19, 138, "Site Defense Add-On", "addon", mx, my);
        tab(g, x + 288, y + 19, 138, "My Base Orders" + (n > 0 ? " (" + n + ")" : ""), "orders", mx, my);

        switch (tab) {
            case "addon" -> drawAddon(g, x, y, mx, my);
            case "orders" -> drawOrders(g, x, y, mx, my);
            default -> drawNew(g, x, y, mx, my);
        }
    }

    private void tab(GuiGraphics g, int x, int y, int w, String label, String id, int mx, int my) {
        ui.button(g, font, x, y, w, 15, label, true, tab.equals(id) ? 0xFFFFFFFF : DIM, mx, my, () -> go(id));
        if (tab.equals(id)) g.fill(x, y + 14, x + w, y + 15, ACC);
    }

    private int list(GuiGraphics g, int x, int top, int w, int end) {
        scroll = Math.max(0, Math.min(scroll, Math.max(0, content - (end - top))));
        clip(g, x, top, x + w, end);
        ui.clip(top, end);
        return top - scroll;
    }

    private void listEnd(GuiGraphics g, int row, int x, int top, int end) {
        ui.unclip();
        g.disableScissor();
        content = row - (top - scroll);
        int shown = end - top;
        if (content > shown) {
            int th = Math.max(10, shown * shown / content), ty = top + (shown - th) * scroll / (content - shown);
            g.fill(x, top, x + 2, top + shown, OFF);
            g.fill(x, ty, x + 2, ty + th, 0xFF5A6A80);
        }
    }

    private void drawNew(GuiGraphics g, int x, int y, int mx, int my) {
        ListTag layouts = st.getList("layouts", Tag.TAG_COMPOUND);
        ListTag claims = st.getList("claims", Tag.TAG_COMPOUND);
        ListTag looks = st.getList("looks", Tag.TAG_COMPOUND);
        int lw = W - PLAN - 22;
        int ly = y + 38;

        // 1. Layout selector buttons (5 selectable layouts in compact strip)
        String curLayout = st.getString("layout");
        int bx = x + 6;
        int bw = (W - 12 - (Math.max(1, layouts.size()) - 1) * 3) / Math.max(1, layouts.size());
        String roleDesc = "";
        for (int i = 0; i < layouts.size(); i++) {
            CompoundTag l = layouts.getCompound(i);
            String lid = l.getString("id");
            boolean on = lid.equals(curLayout);
            if (on) roleDesc = l.getString("size") + " — " + l.getString("role");
            ui.button(g, font, bx + i * (bw + 3), ly, bw, 15, l.getString("name"), true, on ? ACC : DIM, mx, my, () -> {
                pick.putString("layout", lid);
                pick.remove("ov");
                selSpot = -1;
                scroll = 0;
                say = "";
                ask("refresh");
            });
            if (on) g.renderOutline(bx + i * (bw + 3), ly, bw, 15, ACC);
        }
        g.drawString(font, cut(font, roleDesc, W - 16), x + 8, ly + 17, 0xFF9FB3C8, false);

        // 2. Controls row (Land, Front, Look, Walls, Pads)
        int cy = ly + 28;
        boolean hasLand = !claims.isEmpty();
        CompoundTag land = hasLand ? claims.getCompound(claimIdx % claims.size()) : null;
        int pw = st.getInt("pw"), pd = st.getInt("pd"), front = st.getInt("front");
        boolean fits = hasLand && holds(land, pw, pd, front);
        String landLabel = hasLand ? land.getString("name") + " (" + land.getInt("w") + "x" + land.getInt("d") + ")" : "No owned land — buy land first";
        ui.button(g, font, x + 6, cy, lw, 14, "Land: " + landLabel, hasLand, fits ? TXT : WARN, mx, my, () -> { claimIdx++; say = ""; });

        int half = (lw - 3) / 2;
        ui.button(g, font, x + 6, cy + 16, half, 14, "Front: " + FRONTS[front & 3], true, TXT, mx, my, () -> { pick.putInt("front", (front + 1) & 3); ask("refresh"); });

        String lookName = "Standard";
        int curLook = st.getInt("look");
        int curLookPos = 0;
        for (int i = 0; i < looks.size(); i++) {
            if (looks.getCompound(i).getInt("id") == curLook) { lookName = looks.getCompound(i).getString("name"); curLookPos = i; break; }
        }
        int nextLook = looks.isEmpty() ? 0 : looks.getCompound((curLookPos + 1) % looks.size()).getInt("id");
        ui.button(g, font, x + 6 + half + 3, cy + 16, lw - half - 3, 14, "Style: " + lookName, looks.size() > 1, TXT, mx, my, () -> { pick.putInt("look", nextLook); ask("refresh"); });

        boolean wallsOn = st.getBoolean("walls"), padsOn = st.getBoolean("pads");
        boolean hasPads = !st.getList("padRects", Tag.TAG_INT_ARRAY).isEmpty();
        ui.button(g, font, x + 6, cy + 32, half, 14, (wallsOn ? "[x] " : "[ ] ") + "Walls " + money(st.getLong("wallsCost")), true, wallsOn ? GOOD : DIM, mx, my, () -> { pick.putBoolean("walls", !wallsOn); ask("refresh"); });
        ui.button(g, font, x + 6 + half + 3, cy + 32, lw - half - 3, 14, (padsOn && hasPads ? "[x] " : "[ ] ") + (hasPads ? "Helipads " + money(st.getLong("padsCost")) : "No Helipads"), hasPads, padsOn && hasPads ? GOOD : DIM, mx, my, () -> { pick.putBoolean("pads", !padsOn); ask("refresh"); });

        // 3. Numbered spot customization list (toggle on/off + swap compatible piece)
        g.drawString(font, "Components (toggle or swap per spot):", x + 8, cy + 49, DIM, false);
        int listTop = cy + 59, listEndY = y + H - 26;
        int row = list(g, x + 6, listTop, lw - 4, listEndY);
        ListTag spots = st.getList("spots", Tag.TAG_COMPOUND);
        for (int i = 0; i < spots.size(); i++) {
            CompoundTag sp = spots.getCompound(i);
            int idx = sp.getInt("i");
            boolean on = sp.getBoolean("on");
            boolean swapped = sp.getBoolean("swapped");
            ListTag opts = sp.getList("opts", Tag.TAG_STRING);
            boolean canSwap = on && opts.size() > 1;
            int rowW = lw - 6;
            if (selSpot == idx) g.fill(x + 6, row, x + 6 + rowW, row + 15, 0xFF223344);
            // Toggle button on left
            ui.button(g, font, x + 6, row, 18, 14, on ? "ON" : "--", true, on ? GOOD : DIM, mx, my, () -> {
                selSpot = idx;
                setOverride(idx, on ? "" : null);
            });
            // Name & price in middle
            int swapW = canSwap ? 40 : 0;
            String titleStr = (idx + 1) + ". " + sp.getString("name");
            String priceStr = on ? money(sp.getLong("price")) : "$0";
            int pwTxt = font.width(priceStr);
            int nameMax = rowW - 22 - swapW - pwTxt - 8;
            g.drawString(font, cut(font, titleStr, Math.max(20, nameMax)), x + 26, row + 3, swapped ? ACC : on ? TXT : DIM, false);
            g.drawString(font, priceStr, x + 6 + rowW - swapW - pwTxt - 3, row + 3, on ? GOOD : DIM, false);
            // Swap button on right (cycles through compatible pieces for that spot)
            if (canSwap) {
                String cur = sp.getString("cur");
                int pos = 0;
                for (int k = 0; k < opts.size(); k++) if (opts.getString(k).equals(cur)) { pos = k; break; }
                String nextPiece = opts.getString((pos + 1) % opts.size());
                String defPiece = sp.getString("def");
                ui.button(g, font, x + 6 + rowW - swapW, row, swapW, 14, "Swap", true, swapped ? ACC : TXT, mx, my, () -> {
                    selSpot = idx;
                    setOverride(idx, nextPiece.equals(defPiece) ? null : nextPiece);
                });
            }
            row += 16;
        }
        listEnd(g, row, x + 6 + lw - 2, listTop, listEndY);

        // 4. Right column: interactive blueprint map + pricing summary
        int px = x + W - PLAN - 8, py = cy;
        drawPlan(g, px, py, pw, pd, front, spots, wallsOn, padsOn, mx, my);

        int sy = py + PLAN + 4;
        long total = st.getLong("estTotal");
        g.drawString(font, "Est. Total: " + money(total), px, sy, GOOD, false);
        g.drawString(font, cut(font, "Builder: " + st.getString("firmName"), PLAN), px, sy + 10, DIM, false);
        if (!fits && hasLand) {
            String hint = holds(land, pw, pd, front + 1) ? "Rotate Front to fit!" : "Land too small (" + pw + "x" + pd + ")";
            g.drawString(font, cut(font, hint, PLAN), px, sy + 20, WARN, false);
        }

        // Bottom bar: status message + Survey button
        String bad = st.getString("bad");
        String foot = !say.isEmpty() ? say : !bad.isEmpty() ? bad : "Free survey first — pay only after review.";
        text(g, font, foot, x + 8, y + H - 21, W - 154, 2, !say.isEmpty() && say.contains("surveying") ? GOOD : !bad.isEmpty() ? WARN : DIM);
        boolean canSurvey = fits && bad.isEmpty() && land != null;
        int claimId = land == null ? 0 : land.getInt("id");
        ui.button(g, font, x + W - 140, y + H - 21, 134, 16, "Start Free Survey", canSurvey, PAY, mx, my, () -> {
            say = "";
            ask("survey", 0, d -> d.putInt("claim", claimId));
        });
    }

    private void drawPlan(GuiGraphics g, int px, int py, int pw, int pd, int front, ListTag spots, boolean wallsOn, boolean padsOn, int mx, int my) {
        g.fill(px, py, px + PLAN, py + PLAN, 0xFF233824);
        if (pw <= 0 || pd <= 0) return;
        int side = Math.max(pw, pd);
        for (Tag t : st.getList("roads", Tag.TAG_INT_ARRAY)) planBox(g, px, py, side, turned(((IntArrayTag) t).getAsIntArray(), pw, pd, front), 0xFF4F555C, "");
        for (Tag t : st.getList("parking", Tag.TAG_INT_ARRAY)) planBox(g, px, py, side, turned(((IntArrayTag) t).getAsIntArray(), pw, pd, front), 0xFF7D858D, "");
        if (wallsOn) for (Tag t : st.getList("wallRects", Tag.TAG_INT_ARRAY)) planBox(g, px, py, side, turned(((IntArrayTag) t).getAsIntArray(), pw, pd, front), 0xFFD8DEE4, "");
        if (padsOn) for (Tag t : st.getList("padRects", Tag.TAG_INT_ARRAY)) planBox(g, px, py, side, turned(((IntArrayTag) t).getAsIntArray(), pw, pd, front), 0xFF5A7A9A, "H");
        for (int i = 0; i < spots.size(); i++) {
            CompoundTag sp = spots.getCompound(i);
            int idx = sp.getInt("i");
            boolean on = sp.getBoolean("on"), swapped = sp.getBoolean("swapped");
            int[] r = turned(sp.getIntArray("r"), pw, pd, front);
            int ax = px + r[0] * PLAN / side, ay = py + r[1] * PLAN / side;
            int bx = Math.max(ax + 3, px + (r[2] + 1) * PLAN / side), by = Math.max(ay + 3, py + (r[3] + 1) * PLAN / side);
            int col = !on ? 0x55303840 : selSpot == idx ? 0xFF38BDF8 : swapped ? 0xFF60D8A0 : 0xFFB8C4D0;
            g.fill(ax, ay, bx, by, col);
            if (selSpot == idx || !on) g.renderOutline(ax, ay, bx - ax, by - ay, selSpot == idx ? 0xFFFFFFFF : 0xFF607080);
            if (spots.size() <= 24) {
                String num = String.valueOf(idx + 1);
                g.drawString(font, num, (ax + bx - font.width(num) + 1) / 2, (ay + by - 7) / 2, on ? 0x101418 : 0x90A0B0, false);
            }
            // Allow clicking directly on map spot to select it
            ui.button(g, font, ax, ay, Math.max(4, bx - ax), Math.max(4, by - ay), "", false, 0, -999, -999, () -> {});
            if (mx >= ax && mx < bx && my >= ay && my < by) g.renderOutline(ax, ay, bx - ax, by - ay, 0xFFFFD27F);
        }
        g.renderOutline(px, py, PLAN, PLAN, EDGE);
    }

    private int[] turned(int[] r, int w, int d, int front) {
        if (r.length < 4) return new int[]{0, 0, 1, 1};
        int[] a = Campus.turn(r[0], r[1], w, d, front), b = Campus.turn(r[2], r[3], w, d, front);
        return new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1])};
    }

    private void planBox(GuiGraphics g, int px, int py, int side, int[] r, int color, String lbl) {
        int ax = px + r[0] * PLAN / side, ay = py + r[1] * PLAN / side;
        int bx = Math.max(ax + 1, px + (r[2] + 1) * PLAN / side), by = Math.max(ay + 1, py + (r[3] + 1) * PLAN / side);
        g.fill(ax, ay, bx, by, color);
        if (!lbl.isEmpty()) g.drawString(font, lbl, (ax + bx - font.width(lbl) + 1) / 2, (ay + by - 7) / 2, 0x101418, false);
    }

    /** Tab 2: Place military/defense buildings onto ANY owned site (factories, fabs, launch sites, ports). */
    private void drawAddon(GuiGraphics g, int x, int y, int mx, int my) {
        int top = y + 40;
        text(g, font, "Add military buildings to ANY owned site (factory, fab, launch site, port, or plot). Stand where you want it centered.", x + 8, top, W - 16, 2, DIM);
        int hereClaim = st.getInt("hereClaim");
        g.drawString(font, hereClaim > 0 ? "Standing on your owned land (deed #" + hereClaim + ") — ready to survey here." : "Stand inside any of your owned land first.", x + 8, top + 20, hereClaim > 0 ? GOOD : WARN, false);

        ListTag addons = st.getList("addons", Tag.TAG_COMPOUND);
        if (addons.isEmpty()) return;
        if (addonIdx >= addons.size()) addonIdx = 0;

        int listTop = top + 34, listEndY = y + H - 46;
        int row = list(g, x + 6, listTop, W - 16, listEndY);
        for (int i = 0; i < addons.size(); i++) {
            CompoundTag a = addons.getCompound(i);
            int idx = i;
            boolean sel = i == addonIdx;
            ui.button(g, font, x + 6, row, W - 20, 17, "", true, TXT, mx, my, () -> { addonIdx = idx; say = ""; });
            if (sel) { g.fill(x + 6, row, x + 8, row + 17, ACC); g.renderOutline(x + 6, row, W - 20, 17, ACC); }
            String name = a.getString("name");
            String dim = a.getInt("w") + " x " + a.getInt("d") + " blocks";
            String price = money(a.getLong("price"));
            g.drawString(font, name, x + 14, row + 4, sel ? 0xFFFFFFFF : TXT, false);
            g.drawString(font, dim, x + 190, row + 4, DIM, false);
            g.drawString(font, price, x + W - 20 - font.width(price), row + 4, GOOD, false);
            row += 19;
        }
        listEnd(g, row, x + W - 8, listTop, listEndY);

        CompoundTag chosen = addons.getCompound(addonIdx);
        ui.button(g, font, x + 6, y + H - 40, 130, 15, "Facing: " + FRONTS[addonRot & 3], true, TXT, mx, my, () -> addonRot = (addonRot + 1) & 3);
        text(g, font, say.isEmpty() ? "Builds around where you stand. Survey is free." : say, x + 144, y + H - 39, W - 152, 2, say.contains("surveying") ? GOOD : WARN);

        ui.button(g, font, x + W - 180, y + H - 21, 174, 16, "Survey " + cut(font, chosen.getString("name"), 100) + " Here", hereClaim > 0, PAY, mx, my, () -> {
            say = "";
            ask("addon", 0, d -> {
                d.putString("addon", chosen.getString("id"));
                d.putInt("claim", hereClaim);
                d.putInt("rot", addonRot & 3);
                d.putInt("look", st.getInt("look"));
            });
        });
    }

    private void drawOrders(GuiGraphics g, int x, int y, int mx, int my) {
        ListTag orders = st.getList("orders", Tag.TAG_COMPOUND);
        if (orders.isEmpty()) {
            text(g, font, "No active military base orders. Pick one of the 5 layouts on New Military Base or add a defense building on Site Defense Add-On.", x + 8, y + 44, W - 16, 3, DIM);
            ui.button(g, font, x + 8, y + 74, 140, 16, "Plan a Military Base", true, TXT, mx, my, () -> go("new"));
            return;
        }
        for (int i = 0; i < orders.size() && i < 6; i++) {
            CompoundTag o = orders.getCompound(i);
            int oid = o.getInt("id"), ry = y + 38 + i * 28;
            boolean on = oid == selOrder;
            ui.button(g, font, x + 6, ry, 114, 26, "", true, TXT, mx, my, () -> { selOrder = oid; say = ""; ui.forget(); ask("refresh"); });
            g.drawString(font, cut(font, o.getString("title"), 104), x + 12, ry + 4, on ? 0xFFFFFFFF : DIM, false);
            g.drawString(font, cut(font, o.getString("note"), 104), x + 12, ry + 14, o.getString("state").equals("REVIEW") ? WARN : DIM, false);
            if (on) g.fill(x + 6, ry, x + 8, ry + 26, ACC);
        }
        CompoundTag d = st.getCompound("detail");
        if (!d.contains("id")) return;
        int rx = x + 126, rw = W - 134, row = y + 40;
        int id = d.getInt("id");
        String state = d.getString("state");
        g.drawString(font, cut(font, d.getString("title"), rw), rx, row, 0xFFFFD27F, false);
        row += 13;
        if (state.equals("REVIEW")) {
            long cost = d.getLong("total");
            g.drawString(font, d.getInt("buildings") + " buildings + site works", rx, row, DIM, false);
            String cStr = money(cost);
            g.drawString(font, cStr, rx + rw - font.width(cStr), row, GOOD, false);
            row += 12;
            if (!d.getString("note").isEmpty()) row += text(g, font, d.getString("note"), rx, row, rw, 3, WARN) + 2;
            ListTag gone = d.getList("gone", Tag.TAG_STRING);
            g.drawString(font, gone.isEmpty() ? "Nothing cleared away." : "Cleared during site prep:", rx, row + 2, DIM, false);
            row += 13;
            int end = y + H - (d.getBoolean("tall") ? 56 : 40);
            int at = list(g, rx, row, rw, end);
            for (int i = 0; i < gone.size(); i += 2) {
                g.drawString(font, cut(font, gone.getString(i), rw / 2 - 4), rx + 2, at, TXT, false);
                if (i + 1 < gone.size()) g.drawString(font, cut(font, gone.getString(i + 1), rw / 2 - 4), rx + rw / 2, at, TXT, false);
                at += 10;
            }
            listEnd(g, at, rx + rw + 1, row, end);
            if (d.getBoolean("tall")) ui.button(g, font, rx, end + 2, rw, 14, (tall ? "[x]" : "[ ]") + " Also clear natural ground in the way", true, tall ? GOOD : TXT, mx, my, () -> tall = !tall);
            ui.button(g, font, rx, y + H - 21, 90, 16, "Drop order", true, DIM, mx, my, () -> { say = ""; ask("drop", 0, p -> p.putInt("order", id)); });
            ui.buy(g, font, rx + rw - 176, y + H - 21, 176, 16, "Build for " + money(cost), "mbpay" + id, cost, true, mx, my,
                    () -> { say = ""; ask("pay", cost, p -> { p.putInt("order", id); p.putBoolean("tall", tall); }); });
        } else {
            row += text(g, font, d.getString("status"), rx, row, rw, 4, TXT) + 6;
            if (state.equals("ACTIVE")) {
                g.fill(rx, row, rx + rw, row + 8, OFF);
                g.fill(rx, row, rx + rw * d.getInt("pct") / 100, row + 8, 0xFF2F6B3A);
                g.drawCenteredString(font, d.getInt("pct") + "%", rx + rw / 2, row, TXT);
                row += 14;
                long need = d.getLong("need");
                if (need > 0) {
                    ui.buy(g, font, rx, row, 170, 16, "Pay rest: " + money(need), "mbrest" + id, need, true, mx, my,
                            () -> ask("rest", need, p -> p.putInt("order", id)));
                }
            }
            if (!state.equals("ACTIVE")) ui.button(g, font, rx, y + H - 21, 90, 16, "Drop order", true, DIM, mx, my, () -> { say = ""; ask("drop", 0, p -> p.putInt("order", id)); });
            else ui.button(g, font, rx, y + H - 21, 140, 16, "Details / Cancel (Sites)", true, DIM, mx, my, net.indcomplex.client.campus.CampusClient::openSites);
        }
        if (!say.isEmpty()) text(g, font, say, rx, y + H - 38, rw, 2, say.startsWith("Paid") ? GOOD : WARN);
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0 && tab.equals("new")) {
            // Direct click on blueprint map spots highlights that spot
            int x = (width - W) / 2, y = (height - H) / 2;
            int px = x + W - PLAN - 8, py = y + 66;
            int pw = st.getInt("pw"), pd = st.getInt("pd"), front = st.getInt("front");
            if (pw > 0 && pd > 0 && mx >= px && mx < px + PLAN && my >= py && my < py + PLAN) {
                int side = Math.max(pw, pd);
                ListTag spots = st.getList("spots", Tag.TAG_COMPOUND);
                for (int i = 0; i < spots.size(); i++) {
                    CompoundTag sp = spots.getCompound(i);
                    int[] r = turned(sp.getIntArray("r"), pw, pd, front);
                    int ax = px + r[0] * PLAN / side, ay = py + r[1] * PLAN / side;
                    int bx = Math.max(ax + 3, px + (r[2] + 1) * PLAN / side), by = Math.max(ay + 3, py + (r[3] + 1) * PLAN / side);
                    if (mx >= ax && mx < bx && my >= ay && my < by) {
                        selSpot = sp.getInt("i");
                        scroll = Math.max(0, i * 16 - 32);
                        return true;
                    }
                }
            }
        }
        return b == 0 && ui.click(mx, my) || super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, scroll - (int) Math.signum(dy) * 16);
        return true;
    }
}
