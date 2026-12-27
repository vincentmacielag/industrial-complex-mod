/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.turnkey.launch;

import net.indcomplex.client.diplo.DiploClient;
import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.turnkey.install.EquipScreen;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Money;
import net.indcomplex.turnkey.launch.LaunchNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static net.indcomplex.client.news.BuyUi.*;

final class LaunchScreen extends FitScreen {
    private static final int W = 420, H = 234, TOP = 54, BOTTOM = H - 26;
    private static final String[] STEPS = {"1 Land", "2 Style", "3 What to build", "4 Check"}, FRONTS = {"South", "West", "North", "East"};

    private final BuyUi ui = new BuyUi();
    private CompoundTag st = new CompoundTag();
    private final CompoundTag pick = new CompoundTag();
    private String tab = "", sel = "", say = "";
    private int step, scroll, content, ticks;
    private boolean tall, asked;
    private double mapOffX, mapOffZ, mapReach = 280;
    private int mapX, mapY, mapW, mapH;
    private double mapCx, mapCz, mapK;
    private boolean draggingMap;

    LaunchScreen() { super(Component.translatable("turnkey.launch.title")); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0xAA000000); }
    @Override protected void init() {
        fit(W, H);
        if (asked) return;
        asked = true;
        pick.putBoolean("first", true);
        ask("open");
    }
    @Override public void tick() { if (++ticks % 40 == 0 && st.getBoolean("on")) ask("refresh"); }

    void show(CompoundTag t) {
        String was = tab + ":" + sel, state = st.getCompound("site").getString("state");
        st = t;
        if (!t.getBoolean("on")) return;
        tab = t.getString("tab");
        if (tab.equals("new")) {
            if (!t.getBoolean("wait") || !t.getString("land").isEmpty()) pick.remove("first");
            pick.putString("land", t.getString("land"));
        }
        sel = tab.equals("mine") ? t.getCompound("site").getString("key") : "";
        if (!was.equals(tab + ":" + sel)) scroll = 0;
        else if (!state.equals(t.getCompound("site").getString("state"))) say = "";   // the last answer was about the step before
        if (!t.getString("say").isEmpty()) { say = t.getString("say"); ui.answered(); }
    }

    private void ask(String action) { ask(action, 0, d -> {}); }
    private void ask(String action, long shown, java.util.function.Consumer<CompoundTag> more) {
        CompoundTag d = pick.copy();
        d.putString("tab", tab); d.putString("sel", sel); d.putLong("shown", shown);
        more.accept(d);
        PacketDistributor.sendToServer(new LaunchNet.Req(action, d));
    }
    private void go(String to) { tab = to; scroll = 0; say = ""; ui.forget(); ask("refresh"); }
    private void step(int to) { step = to; scroll = 0; say = ""; ui.forget(); ask("refresh"); }
    private void flip(String key) {
        ListTag f = pick.getList("flips", Tag.TAG_STRING);
        StringTag k = StringTag.valueOf(key);
        if (!f.remove(k)) f.add(k);
        pick.put("flips", f);
        ask("refresh");
    }
    private void land(String key, CompoundTag here) {
        pick.remove("first");
        pick.putString("land", key);
        if (here != null) { pick.putInt("lx", here.getInt("x")); pick.putInt("lz", here.getInt("z")); }
        ask("refresh");
    }
    private static String money(long v) { return Money.fmt(v); }

    // ------------------------------------------------------------------ frame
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
        g.drawString(font, cut(font, cash, 200), x + W - 58 - Math.min(200, font.width(cash)), y + 6, DIM, false);
        int n = st.getList("mine", Tag.TAG_COMPOUND).size();
        tab(g, x + 6, y + 19, 134, "My sites" + (n > 0 ? " (" + n + ")" : ""), "mine", mx, my);
        tab(g, x + 143, y + 19, 134, "New launch site", "new", mx, my);
        tab(g, x + 280, y + 19, 134, "Add an Anvil Pad", "add", mx, my);
        switch (tab) {
            case "mine" -> mine(g, x, y, mx, my);
            case "add" -> add(g, x, y, mx, my);
            default -> fresh(g, x, y, mx, my);
        }
    }
    private void tab(GuiGraphics g, int x, int y, int w, String label, String id, int mx, int my) {
        ui.button(g, font, x, y, w, 15, label, true, tab.equals(id) ? 0xFFFFFFFF : DIM, mx, my, () -> go(id));
        if (tab.equals(id)) g.fill(x, y + 14, x + w, y + 15, ACC);
    }
    private void bar(GuiGraphics g, int x, int top, int shown) {
        if (content <= shown) return;
        int th = Math.max(10, shown * shown / content), ty = top + (shown - th) * scroll / (content - shown);
        g.fill(x, top, x + 2, top + shown, OFF); g.fill(x, ty, x + 2, ty + th, 0xFF5A6A80);
    }
    /** starts a scrolled list; returns the y of its first row */
    private int list(GuiGraphics g, int x, int top, int w, int end) {
        scroll = Math.max(0, Math.min(scroll, content - (end - top)));
        clip(g, x, top, x + w, end); ui.clip(top, end);
        return top - scroll;
    }
    private void listEnd(GuiGraphics g, int row, int x, int top, int end) {
        ui.unclip(); g.disableScissor();
        content = row - (top - scroll);
        bar(g, x, top, end - top);
    }
    private void said(GuiGraphics g, int x, int y, int w) { text(g, font, say, x, y, w, 2, say.startsWith("Paid") || say.contains("measure the ground now") ? GOOD : WARN); }

    // ------------------------------------------------------------------ a new site
    private void fresh(GuiGraphics g, int x, int y, int mx, int my) {
        for (int i = 0; i < 4; i++) {
            int at = i;
            ui.button(g, font, x + 6 + i * 102, y + 37, 100, 13, STEPS[i], true, step == i ? ACC : i < step ? GOOD : DIM, mx, my, () -> step(at));
        }
        boolean landed = !pick.getString("land").isEmpty() && st.contains("landName");
        switch (step) {
            case 0 -> land(g, x, y, mx, my);
            case 1 -> style(g, x, y, mx, my);
            case 2 -> what(g, x, y, mx, my);
            default -> check(g, x, y, mx, my);
        }
        if (step > 0) ui.button(g, font, x + 6, y + H - 21, 60, 16, "Back", true, TXT, mx, my, () -> step(step - 1));
        if (step == 3) return;
        String foot = step == 0 ? landed ? st.getString("landName") : "Pick your land" : step == 1 ? "Style only changes the looks, not the price."
                : !st.getString("bad").isEmpty() ? st.getString("bad") : "About " + money(st.getLong("buildings") + st.getLong("equipment")) + " with ground works";
        int fx = x + (step > 0 ? 74 : 8);
        text(g, font, foot, fx, y + H - 20, x + W - 84 - fx, 2, step == 2 && !st.getString("bad").isEmpty() ? WARN : step == 0 && !landed ? DIM : TXT);
        ui.button(g, font, x + W - 76, y + H - 21, 70, 16, "Next", step != 0 || landed, TXT, mx, my, () -> step(step + 1));
    }

    private void land(GuiGraphics g, int x, int y, int mx, int my) {
        int top = y + TOP, end = y + BOTTOM - 22, w = 244;
        int row = list(g, x + 6, top, w, end);
        String now = pick.getString("land");
        ListTag lands = st.getList("lands", Tag.TAG_COMPOUND);
        for (Tag t : lands) {
            CompoundTag c = (CompoundTag) t;
            row = landRow(g, x + 6, row, w, c.getString("name"), c.getString("note"), now.equals(c.getString("key")), c.getBoolean("ok"), "Yours", GOOD, mx, my, () -> land(c.getString("key"), null));
        }
        CompoundTag h = st.getCompound("here");
        String no = h.getString("no");
        boolean ownedSpot = h.getBoolean("owned");
        boolean spotSel = now.equals("here") || now.equals("spot");
        String titleHere = spotSel
                ? (ownedSpot ? "Your land at " : "New land at ") + mid(h, 0) + ", " + mid(h, 1)
                : (ownedSpot ? "Build on your land here" : "Buy land where you stand");
        String rightHere = no.isEmpty() ? (ownedSpot ? "Yours ($0)" : money(h.getLong("price"))) : "";
        row = landRow(g, x + 6, row, w, titleHere, no.isEmpty() ? "192 x 192 — click map to move" : no,
                spotSel, no.isEmpty(), rightHere, ownedSpot ? GOOD : WARN, mx, my, () -> {
                    if (minecraft.player != null) {
                        pick.remove("first");
                        pick.putString("land", "spot");
                        pick.putInt("lx", minecraft.player.getBlockX());
                        pick.putInt("lz", minecraft.player.getBlockZ());
                        ask("refresh");
                    }
                });
        if (lands.isEmpty()) row += text(g, font, "Click anywhere on the green map (right-drag or use arrows to pan) to pick a 192 x 192 spot on your own land ($0) or open land.", x + 8, row + 3, w - 8, 4, DIM) + 4;
        listEnd(g, row, x + 6 + w + 1, top, end);
        if (!st.getString("hidden").isEmpty()) text(g, font, "Not shown: " + st.getString("hidden") + ".", x + 8, end + 3, w, 2, DIM);
        map(g, x + 258, top, 156, BOTTOM - TOP - 18, h, mx, my);
    }
    private int landRow(GuiGraphics g, int x, int y, int w, String name, String note, boolean on, boolean ok, String right, int color, int mx, int my, Runnable run) {
        // a reason is never cut off: the row grows with it
        int lines = ok ? 1 : Math.max(1, Math.min(4, wrap(font, note, w - 12).size())), h = 17 + 9 * lines;
        ui.button(g, font, x, y, w, h - 2, "", ok, TXT, mx, my, run);
        if (on) { g.fill(x, y, x + 2, y + h - 2, ACC); g.renderOutline(x, y, w, h - 2, ACC); }
        int rw = font.width(right);
        g.drawString(font, cut(font, name, w - 16 - rw), x + 6, y + 3, ok ? TXT : DIM, false);
        g.drawString(font, right, x + w - 5 - rw, y + 3, color, false);
        text(g, font, note, x + 6, y + 13, w - 12, lines, ok ? DIM : WARN);
        return y + h;
    }
    private static int mid(CompoundTag here, int axis) { int[] b = here.getIntArray("box"); return b.length < 4 ? 0 : (b[axis] + b[axis + 2]) / 2; }
    /** Interactive pannable/zoomable minimap: left-click picks a 192x192 launch spot (on your own land for $0 or unowned land), right-drag or arrows pan. */
    private void map(GuiGraphics g, int x, int y, int w, int h, CompoundTag here, int mx, int my) {
        mapX = x; mapY = y; mapW = w; mapH = h;
        g.fill(x, y, x + w, y + h, 0xFF15221A);
        var me = minecraft.player;
        if (me == null) return;
        double camX = me.getX() + mapOffX, camZ = me.getZ() + mapOffZ;
        double k = Math.min(w, h) / 2.0 / mapReach;
        int cx = x + w / 2, cy = y + h / 2;
        mapCx = camX; mapCz = camZ; mapK = k;
        String now = pick.getString("land");
        int[] chosen = null;
        ListTag boxes = st.getList("boxes", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < boxes.size(); i++) { int[] b = boxes.getIntArray(i); if (now.equals("own:" + b[5])) chosen = b; }
        boolean spotMode = now.equals("here") || now.equals("spot");
        if (spotMode) chosen = here.getIntArray("box");
        clip(g, x, y, x + w, y + h);
        // Owned plots: clear olive-green so you can see all your own land
        for (int i = 0; i < boxes.size(); i++) {
            int[] b = boxes.getIntArray(i);
            boolean selPlot = b == chosen;
            box(g, b, camX, camZ, cx, cy, k, selPlot ? 0x8838BDF8 : b[4] == 1 ? 0x664ADE80 : 0x553B7A57, selPlot ? ACC : b[4] == 1 ? GOOD : 0xFF66A87A);
        }
        // Existing buildings / sites in dark red so you know what to avoid
        ListTag sites = st.getList("sites", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < sites.size(); i++) {
            int[] sb = sites.getIntArray(i);
            if (sb.length >= 4) box(g, sb, camX, camZ, cx, cy, k, 0x88B91C1C, 0xFFEF4444);
        }
        // Selected 192x192 launch footprint preview (bright blue if clear, amber-red if blocked)
        int[] preview = here.getIntArray("box");
        if (preview.length >= 4) {
            boolean ok = here.getString("no").isEmpty();
            box(g, preview, camX, camZ, cx, cy, k, ok ? (spotMode ? 0x8838BDF8 : 0x4438BDF8) : 0x55EF4444, ok ? ACC : WARN);
        }
        // Player crosshair (+)
        int px = cx + (int) ((me.getX() - camX) * k), py = cy + (int) ((me.getZ() - camZ) * k);
        g.fill(px - 3, py, px + 4, py + 1, 0xFFFFFFFF); g.fill(px, py - 3, px + 1, py + 4, 0xFFFFFFFF);
        g.disableScissor();
        g.renderOutline(x, y, w, h, EDGE);
        g.drawString(font, "N", cx - 2, y + 2, DIM, false);
        g.drawString(font, "Click: place", x + 3, y + h - 10, TXT, false);
        // Pan & zoom controls right beneath the map
        int by = y + h + 2;
        double step = Math.max(40, mapReach * 0.35);
        ui.button(g, font, x,      by, 18, 13, "<", true, TXT, mx, my, () -> mapOffX -= step);
        ui.button(g, font, x + 20, by, 18, 13, "^", true, TXT, mx, my, () -> mapOffZ -= step);
        ui.button(g, font, x + 40, by, 18, 13, "v", true, TXT, mx, my, () -> mapOffZ += step);
        ui.button(g, font, x + 60, by, 18, 13, ">", true, TXT, mx, my, () -> mapOffX += step);
        ui.button(g, font, x + 82, by, 18, 13, "+", true, TXT, mx, my, () -> mapReach = Math.max(120, mapReach * 0.72));
        ui.button(g, font, x + 102, by, 18, 13, "-", true, TXT, mx, my, () -> mapReach = Math.min(1200, mapReach * 1.4));
        ui.button(g, font, x + 122, by, 34, 13, "Me", true, ACC, mx, my, () -> { mapOffX = 0; mapOffZ = 0; mapReach = 280; });
    }
    private void box(GuiGraphics g, int[] b, double px, double pz, int cx, int cy, double k, int fill, int edge) {
        int x0 = cx + (int) ((b[0] - px) * k), y0 = cy + (int) ((b[1] - pz) * k), x1 = Math.max(x0 + 3, cx + (int) ((b[2] + 1 - px) * k)), y1 = Math.max(y0 + 3, cy + (int) ((b[3] + 1 - pz) * k));
        g.fill(x0, y0, x1, y1, fill);
        g.renderOutline(x0, y0, x1 - x0, y1 - y0, edge);
    }

    private void style(GuiGraphics g, int x, int y, int mx, int my) {
        ListTag looks = st.getList("looks", Tag.TAG_COMPOUND);
        for (int i = 0; i < looks.size() && i < 4; i++) {
            CompoundTag l = looks.getCompound(i);
            int at = i, bx = x + 6 + (i % 2) * 142, by = y + TOP + (i / 2) * 78;
            boolean on = i == st.getInt("look");
            ui.button(g, font, bx, by, 138, 76, "", true, TXT, mx, my, () -> { pick.putInt("look", at); ask("refresh"); });
            g.blit(Reg.id(l.getString("pic")), bx + 4, by + 2, 130, 62, 0, 0, 200, 100, 200, 100);
            g.drawString(font, cut(font, l.getString("name"), 120), bx + 6, by + 66, on ? ACC : TXT, false);
            if (on) g.renderOutline(bx, by, 138, 76, ACC);
        }
        int rx = x + 296;
        g.drawString(font, "The gate faces", rx, y + TOP + 4, TXT, false);
        for (int i = 0; i < 4; i++) {
            int at = i;
            ui.button(g, font, rx, y + TOP + 18 + i * 19, 116, 16, FRONTS[i], true, st.getInt("front") == i ? ACC : DIM, mx, my, () -> { pick.putInt("front", at); ask("refresh"); });
        }
    }

    private void what(GuiGraphics g, int x, int y, int mx, int my) {
        int top = y + TOP, end = y + BOTTOM, w = W - 16;
        int row = list(g, x + 6, top, w, end);
        for (Tag t : st.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            boolean sub = r.getBoolean("sub"), on = r.getBoolean("on");
            int ix = x + 6 + (sub ? 16 : 0), h = sub ? 13 : 17;
            if (!sub) row += 2;
            ui.button(g, font, ix, row, w - (sub ? 16 : 0), h - 1, "", true, TXT, mx, my, () -> flip(r.getString("key")));
            int by = row + (h - 9) / 2;
            g.renderOutline(ix + 4, by, 8, 8, on ? GOOD : DIM);
            if (on) g.fill(ix + 6, by + 2, ix + 10, by + 6, GOOD);
            String cost = money(r.getLong("price"));
            int cw = font.width(cost), nx = ix + 18;
            String name = r.getString("name");
            g.drawString(font, name, nx, by, on ? sub ? 0xFFC8D0DA : 0xFFFFFFFF : DIM, false);
            String note = r.getString("note");
            if (!note.isEmpty()) g.drawString(font, cut(font, note, x + w - 8 - cw - nx - font.width(name) - 10), nx + font.width(name) + 8, by, DIM, false);
            g.drawString(font, cost, x + 6 + w - 5 - cw, by, on ? GOOD : DIM, false);
            row += h;
        }
        listEnd(g, row, x + W - 6, top, end);
    }

    private int line(GuiGraphics g, int x, int y, int w, String name, String value, int color) {
        int vw = font.width(value);
        g.drawString(font, cut(font, name, w - vw - 8), x, y, color == TXT ? DIM : color, false);
        g.drawString(font, value, x + w - vw, y, color, false);
        return y + 12;
    }
    private void check(GuiGraphics g, int x, int y, int mx, int my) {
        boolean landed = st.contains("landName"), buy = st.getLong("landPrice") > 0;
        int lx = x + 8, w = W - 16, row = y + TOP + 2;
        if (!landed || !st.getString("bad").isEmpty()) {
            text(g, font, landed ? st.getString("bad") : st.contains("landNo") ? "The land you picked does not work. " + st.getString("landNo") : "Pick your land first (step 1).", lx, row, w, 4, WARN);
            return;
        }
        long land = st.getLong("landPrice"), later = st.getLong("buildings") + st.getLong("equipment");
        ListTag names = st.getList("names", Tag.TAG_STRING);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < names.size(); i++) all.append(i == 0 ? "" : ", ").append(names.getString(i));
        String look = st.getList("looks", Tag.TAG_COMPOUND).getCompound(st.getInt("look")).getString("name");
        row = line(g, lx, row, w, st.getString("landName") + (buy ? "" : " (yours)"), buy ? money(land) : "$0", TXT);
        row = line(g, lx, row, w, "Buildings and ground works, " + look + " style", "about " + money(st.getLong("buildings")), TXT);
        g.drawString(font, cut(font, all.toString(), w - 10), lx + 8, row - 1, 0xFF7A8492, false);
        row += 11;
        row = line(g, lx, row, w, "Equipment, " + st.getInt("pieces") + " pieces, installed", money(st.getLong("equipment")), TXT);
        g.drawString(font, cut(font, "Built by " + st.getString("builder") + ". The gate faces " + FRONTS[st.getInt("front") & 3].toLowerCase(java.util.Locale.ROOT) + ".", w - 10), lx + 8, row - 1, 0xFF7A8492, false);
        row += 12;
        g.fill(lx, row - 2, lx + w, row - 1, EDGE);
        row = line(g, lx, row + 2, w, "You pay now", buy ? money(land) + " for the land" : "$0", 0xFFFFFFFF);
        row = line(g, lx, row, w, "After the free survey, in one payment", "about " + money(later), 0xFFFFFFFF);
        row = line(g, lx, row, w, "Total", "about " + money(land + later), GOOD);
        if (st.contains("near") && say.isEmpty()) text(g, font, st.getString("near"), lx, row + 1, w, 2, WARN);
        else if (say.isEmpty()) text(g, font, "The builders measure the ground first. Then you see the exact price and what they clear away, and pay once.", lx, row + 1, w, 2, DIM);
        else said(g, lx, row + 1, w);
        if (buy) ui.buy(g, font, x + W - 206, y + H - 21, 200, 16, "Buy the land and start the survey", "land", land, true, mx, my, () -> { say = ""; ask("survey", land, d -> {}); });
        else ui.button(g, font, x + W - 206, y + H - 21, 200, 16, "Start the free survey", true, PAY, mx, my, () -> { say = ""; ask("survey", 0, d -> {}); });
    }

    private void mine(GuiGraphics g, int x, int y, int mx, int my) {
        ListTag mine = st.getList("mine", Tag.TAG_COMPOUND);
        if (mine.isEmpty()) {
            text(g, font, "You have no launch site yet. A launch site is one order: land, buildings and equipment.", x + 8, y + TOP, W - 16, 3, DIM);
            ui.button(g, font, x + 8, y + TOP + 26, 140, 17, "Plan a launch site", true, TXT, mx, my, () -> go("new"));
            return;
        }
        for (int i = 0; i < mine.size() && i < 6; i++) {
            CompoundTag c = mine.getCompound(i);
            int ry = y + 38 + i * 28;
            boolean on = c.getString("key").equals(sel);
            ui.button(g, font, x + 6, ry, 100, 26, "", true, TXT, mx, my, () -> { sel = c.getString("key"); scroll = 0; say = ""; ui.forget(); ask("refresh"); });
            g.drawString(font, cut(font, c.getString("at"), 90), x + 12, ry + 4, on ? 0xFFFFFFFF : DIM, false);
            g.drawString(font, cut(font, c.getString("note"), 90), x + 12, ry + 14, c.getString("note").equals("Waits for you") ? WARN : DIM, false);
            if (on) g.fill(x + 6, ry, x + 8, ry + 26, ACC);
        }
        if (mine.size() > 6) g.drawString(font, "and " + (mine.size() - 6) + " more", x + 8, y + 208, DIM, false);
        CompoundTag s = st.getCompound("site");
        int rx = x + 114, w = W - 122;
        if (s.contains("ready")) ready(g, rx, y, w, s, mx, my);
        else if (s.contains("order")) order(g, rx, y, w, s, mx, my);
    }

    private void order(GuiGraphics g, int x, int y, int w, CompoundTag s, int mx, int my) {
        int id = s.getInt("order"), row = y + 40;
        String state = s.getString("state");
        long gear = s.getLong("equipment"), cost = s.getLong("total") + gear;
        g.drawString(font, cut(font, Character.toUpperCase(s.getString("title").charAt(0)) + s.getString("title").substring(1), w), x, row, 0xFFFFD27F, false);
        row += 13;
        boolean review = state.equals("REVIEW");
        if (review) {
            row = line(g, x, row, w, s.getInt("buildings") + (s.getInt("buildings") == 1 ? " building" : " buildings") + " and ground works", money(s.getLong("total")), TXT);
            row = line(g, x, row, w, "Equipment, installed", money(gear), TXT);
            row = line(g, x, row, w, "You pay now, once", money(cost), GOOD);
            if (!s.getString("note").isEmpty()) row += text(g, font, s.getString("note"), x, row, w, 4, WARN) + 2;
            ListTag gone = s.getList("gone", Tag.TAG_STRING);
            g.drawString(font, gone.isEmpty() ? "Nothing has to be cleared away." : "The builders clear this away:", x, row + 2, DIM, false);
            row += 13;
            int end = y + BOTTOM - (s.getBoolean("tall") ? 34 : 18), at = list(g, x, row, w, end);
            for (int i = 0; i < gone.size(); i += 2) {
                g.drawString(font, cut(font, gone.getString(i), w / 2 - 6), x + 4, at, TXT, false);
                if (i + 1 < gone.size()) g.drawString(font, cut(font, gone.getString(i + 1), w / 2 - 6), x + w / 2, at, TXT, false);
                at += 10;
            }
            listEnd(g, at, x + w + 1, row, end);
            if (s.getBoolean("tall")) ui.button(g, font, x, end + 2, w, 14, (tall ? "[x]" : "[ ]") + " Also clear natural ground in the way", true, tall ? GOOD : TXT, mx, my, () -> tall = !tall);
        } else {
            row += text(g, font, s.getString("status"), x, row, w, 4, TXT) + 5;
            if (state.equals("ACTIVE")) {
                g.fill(x, row, x + w, row + 8, OFF); g.fill(x, row, x + w * s.getInt("pct") / 100, row + 8, 0xFF2F6B3A);
                g.drawCenteredString(font, s.getInt("pct") + "%", x + w / 2, row, TXT);
                row += 13;
                if (s.getInt("waiting") > 0) row += text(g, font, s.getInt("waiting") + " pieces of equipment are paid and go in when their building stands.", x, row, w, 2, DIM) + 4;
                long need = s.getLong("need");
                if (need > 0) {
                    row += text(g, font, "The buildings are not paid in full.", x, row, w - 160, 2, WARN) + 4;
                    ui.buy(g, font, x + w - 150, row - 13, 150, 16, "Pay the rest: " + money(need), "rest" + id, need, true, mx, my, () -> ask("rest", need, d -> d.putInt("order", id)));
                    row += 6;
                }
            }
            if (gear > 0 && !state.equals("SURVEY")) {
                text(g, font, "Your equipment is not paid yet.", x, row + 4, w - 160, 2, WARN);
                ui.buy(g, font, x + w - 150, row, 150, 16, "Pay: " + money(gear), "gear" + id, gear, true, mx, my, () -> ask("gear", gear, d -> d.putInt("order", id)));
            }
        }
        said(g, x, y + BOTTOM - 14, w);
        if (!state.equals("ACTIVE")) ui.button(g, font, x, y + H - 21, 90, 16, "Drop this order", true, DIM, mx, my, () -> { say = ""; ask("drop", 0, d -> d.putInt("order", id)); });
        else ui.button(g, font, x, y + H - 21, 140, 16, "Details and cancel (Sites)", true, DIM, mx, my, net.indcomplex.client.campus.CampusClient::openSites);
        if (review) ui.buy(g, font, x + w - 190, y + H - 21, 190, 16, "Build it for " + money(cost), "pay" + id, cost, true, mx, my,
                () -> { say = ""; ask("pay", cost, d -> { d.putInt("order", id); d.putBoolean("tall", tall); }); });
    }

    private void ready(GuiGraphics g, int x, int y, int w, CompoundTag s, int mx, int my) {
        ListTag rows = s.getList("ready", Tag.TAG_COMPOUND);
        int missing = 0;
        for (Tag t : rows) { CompoundTag r = (CompoundTag) t; if (!r.getBoolean("head") && !r.getBoolean("ok") && !r.getBoolean("opt")) missing++; }
        g.drawString(font, "Ready to launch?", x, y + 40, 0xFFFFD27F, false);
        String sum = missing == 0 ? "Yes, everything is there" : missing + (missing == 1 ? " thing is missing" : " things are missing");
        g.drawString(font, sum, x + w - font.width(sum), y + 40, missing == 0 ? GOOD : WARN, false);
        int top = y + 53, end = y + H - (say.isEmpty() ? 6 : 26), row = list(g, x, top, w, end);
        for (Tag t : rows) {
            CompoundTag r = (CompoundTag) t;
            if (r.getBoolean("head")) { g.drawString(font, cut(font, r.getString("text"), w), x, row + 4, DIM, false); row += 15; continue; }
            boolean ok = r.getBoolean("ok"), opt = r.getBoolean("opt");
            String act = r.getString("act"), note = r.getString("note"), name = r.getString("text");
            int bw = act.isEmpty() ? 0 : 84, tw = w - bw - 24;
            var lines = wrap(font, note, tw);
            int h = note.isEmpty() ? 17 : 14 + 9 * Math.min(3, lines.size());
            g.fill(x, row, x + w, row + h, PANEL);
            int c = ok ? GOOD : opt ? DIM : WARN;
            g.renderOutline(x + 5, row + 4, 8, 8, c);
            if (ok) g.fill(x + 7, row + 6, x + 11, row + 10, c);
            g.drawString(font, cut(font, name + (opt && !ok ? ", optional" : ""), tw), x + 18, row + 4, ok ? TXT : c, false);
            if (!note.isEmpty()) text(g, font, note, x + 18, row + 14, tw, 3, DIM);
            int bx = x + w - bw, by = row + (h - 14) / 2;
            switch (act) {
                case "fix" -> {
                    long price = r.getLong("price");
                    ui.buy(g, font, bx, by, 80, 14, "Buy " + money(price), "fix" + r.getInt("site") + r.getString("item") + opt, price, true, mx, my, () -> { say = ""; ask("fix", price,
                            d -> { d.putInt("site", r.getInt("site")); d.putString("item", r.getString("item")); d.putBoolean("opt", r.getBoolean("optional")); }); });
                }
                case "show" -> ui.button(g, font, bx, by, 80, 14, r.getString("label"), true, TXT, mx, my, () -> EquipScreen.open(r.getString("key")));
                case "add" -> ui.button(g, font, bx, by, 80, 14, r.getString("label"), true, TXT, mx, my, () -> go("add"));
                case "way" -> ui.button(g, font, bx, by, 80, 14, r.getString("label"), true, TXT, mx, my, () -> { DiploClient.setTarget("Launch Mount", r.getInt("x"), r.getInt("z")); onClose(); });
                default -> { }
            }
            row += h + 2;
        }
        listEnd(g, row, x + w + 1, top, end);
        if (!say.isEmpty()) said(g, x, y + H - 21, w);
    }

    // ------------------------------------------------------------------ the Anvil pad
    private void add(GuiGraphics g, int x, int y, int mx, int my) {
        int top = y + TOP + 14, end = y + BOTTOM, w = W - 16;
        text(g, font, "The pad with tower for the big Anvil, on a launch site that kept ground free for it.", x + 8, y + 40, w, 2, DIM);
        ListTag rows = st.getList("grounds", Tag.TAG_COMPOUND);
        if (rows.isEmpty()) {
            text(g, font, "None of your launch sites has free ground for an Anvil Pad now. In a new launch site you can tick the Anvil Pad, or keep the ground for it.", x + 8, top + 4, w, 3, WARN);
            return;
        }
        int row = list(g, x + 6, top, w, end);
        for (Tag t : rows) {
            CompoundTag r = (CompoundTag) t;
            g.fill(x + 6, row, x + 6 + w, row + 40, PANEL);
            g.drawString(font, cut(font, r.getString("name") + " (" + r.getString("note") + ")", w - 148), x + 12, row + 5, TXT, false);
            g.drawString(font, cut(font, "Pad about " + money(r.getLong("price")) + " and ground works, equipment " + money(r.getLong("equipment")), w - 12), x + 12, row + 28, GOOD, false);
            g.drawString(font, cut(font, r.getBoolean("yard") ? "With two more turbines." : "No turbines: there is no power yard.", w - 148), x + 12, row + 16, DIM, false);
            ui.button(g, font, x + w - 134, row + 6, 134, 16, "Start the free survey", true, PAY, mx, my, () -> { say = ""; ask("anvil", 0, d -> d.putInt("site", r.getInt("site"))); });
            row += 43;
        }
        listEnd(g, row, x + W - 6, top, end);
        said(g, x + 8, y + H - 22, w);
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (tab.equals("new") && step == 0 && mapW > 0 && mx >= mapX && mx <= mapX + mapW && my >= mapY && my <= mapY + mapH) {
            if (b == 1) { draggingMap = true; return true; }
            if (b == 0 && mapK > 0) {
                int wx = (int) Math.round(mapCx + (mx - (mapX + mapW / 2.0)) / mapK);
                int wz = (int) Math.round(mapCz + (my - (mapY + mapH / 2.0)) / mapK);
                pick.remove("first");
                pick.putString("land", "spot");
                pick.putInt("lx", wx);
                pick.putInt("lz", wz);
                ask("refresh");
                return true;
            }
        }
        return b == 0 && ui.click(mx, my) || super.click(mx, my, b);
    }
    @Override public boolean mouseReleased(double mx, double my, int b) { draggingMap = false; return super.mouseReleased(mx, my, b); }
    @Override protected boolean drag(double mx, double my, int b, double dx, double dy) {
        if (draggingMap && mapK > 0) { mapOffX -= dx / mapK; mapOffZ -= dy / mapK; return true; }
        return super.drag(mx, my, b, dx, dy);
    }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (tab.equals("new") && step == 0 && mapW > 0 && mx >= mapX && mx <= mapX + mapW && my >= mapY && my <= mapY + mapH) {
            mapReach = Math.max(120, Math.min(1200, mapReach * (dy > 0 ? 0.82 : 1.22)));
            return true;
        }
        scroll = Math.max(0, scroll - (int) Math.signum(dy) * 24);
        return true;
    }
}
