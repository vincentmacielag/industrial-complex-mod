/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.hq.my;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.property.RealtyClient;
import net.indcomplex.computer.ComputerServer;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.Job;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Row;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MyScreen extends FitScreen {
    private static final int W = 420, H = 232, FOOT = 26;
    private static final int BG = 0xF0151A20, PANEL = 0xFF1E252D, OVER = 0xFF2A333D, EDGE = 0xFF3A4652, BAR = 0xFF0E1216, GOLD = 0xFFE8A428,
            TXT = 0xFFF2F6FA, DIM = 0xFFB8C4D0, GREEN = 0xFF5CD07A, RED = 0xFFE5604F, GREY = 0xFF7A8694;
    private static final int[] LIGHT = {RED, GOLD, GREEN, GREY};
    private static final String[][] PAGES = {{"NEEDS", "Stock"}, {"STAFF", "Staff"}, {"JOBS", "Orders"}, {"MONEY", "Money"}};
    private static final String[][] PLACE_PAGES = {{"JOBS", "Overview"}, {"NEEDS", "Stock"}, {"STAFF", "Staff"}, {"MONEY", "Money"},
            {"DELIVER", "Deliveries"}, {"MACHINES", "Machines"}};
    private String place = "";
    /** The company page a facility page was opened from, "" = the first list. */
    private String from = "";
    private static final String[] EMPTY = {"Nothing is stored or missing. Open a facility to see its stock.", "Nobody is hired yet. Open a facility, then its Staff tab, to hire.",
            "No orders yet. In a factory open its Staff tab and choose what the crew makes, or take a contract in Market.", "No money to show yet. Sales from your facilities are listed here."};

    private final CompoundTag where = new CompoundTag();
    private CompoundTag data = new CompoundTag();
    private String account = "", page = "JOBS", say = "";
    private boolean sayOk = true, loaded;
    private final Scroll scroll = new Scroll();
    private int ticks;
    private Row askRow;
    private Action ask;
    private Row typeRow;
    private String typeDo, typed = "";
    private boolean picking;
    private String filter = "", pick = "";
    private int qty = 1;
    private final List<String[]> items = new ArrayList<>();

    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<Hit> hits = new ArrayList<>();

    MyScreen(CompoundTag start) {
        super(Component.literal("My Company"));
        for (String k : new String[]{"desk", "computer"}) if (start.contains(k)) where.putLong(k, start.getLong(k));
        account = start.getString("account");
        if (!account.isEmpty()) page = "FACILITIES";
    }

    void apply(CompoundTag d) {
        if (d.contains("no")) { say = d.getString("no"); sayOk = false; return; }
        String got = d.getString("account");
        if (d.contains("askedPlace") && !d.getString("askedPlace").equals(place)) return;
        if (d.contains("asked") && place.isEmpty() && (!d.getString("asked").equals(account) || !account.isEmpty() && !d.getString("askedPage").equals(page)))
            return;
        if (!place.isEmpty() && !d.getString("place").isEmpty() && !d.getString("page").equals(page)) return;
        if (!got.equals(account) || !d.getString("page").equals(got.isEmpty() ? "" : page)) scroll.off = 0;
        data = d;
        place = d.getString("place");
        loaded = true;
        account = got;
        if (!got.isEmpty()) page = d.getString("page");
        if (!d.getString("say").isEmpty()) { say = d.getString("say"); sayOk = d.getBoolean("ok"); }
    }

    void ask() { send(account.isEmpty() && place.isEmpty() ? "list" : "open", null); }

    private void send(String action, CompoundTag extra) {
        CompoundTag t = where.copy();
        t.putString("account", account);
        t.putString("page", page);
        t.putString("place", place);
        if (extra != null) t.merge(extra);
        MyClient.send(action, t);
    }

    private void goPlace(String key, String toAccount, String toPage) {
        if (place.isEmpty()) from = account;
        place = key;
        show(toAccount, toPage);
    }

    private void go(String toAccount, String toPage) {
        place = "";
        show(toAccount, toPage);
    }

    /** Back and Esc: one step up, not always to the first list. */
    private void back() {
        if (!place.isEmpty() && !from.isEmpty()) go(from, "FACILITIES");
        else if (place.isEmpty() && page.equals("ADD")) go(account, "FACILITIES");
        else go("", "JOBS");
    }

    private void show(String toAccount, String toPage) {
        account = toAccount; page = toPage; scroll.off = 0; say = ""; loaded = false; data = new CompoundTag(); ask = null; typeRow = null; picking = false;
        ask();
    }

    @Override protected void init() { fit(W, H); }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (++ticks % 100 == 0 && ask == null && typeRow == null && !picking) ask();
    }

    private void press(Row row, Action a) {
        if (a.id().equals("client:open")) { go(a.args().getString("account"), "FACILITIES"); return; }
        if (a.id().equals("client:rename")) { typeRow = row; typeDo = "rename"; typed = ""; return; }
        if (a.id().equals("client:place")) { goPlace(a.args().getString("key"), account, page); return; }
        if (a.id().equals("client:mine")) { net.indcomplex.client.minemgmt.MineClient.open(a.args().getString("pad"), where); return; }
        if (a.id().equals("client:site")) { net.indcomplex.client.estate.SiteClient.open(a.args().getInt("claim")); return; }
        if (a.id().equals("client:app")) {
            var app = TabletApps.get(a.args().getString("app"));
            if (app != null) app.open().run();
            if (app != null && a.args().contains("cid")) {
                CompoundTag c = new CompoundTag();
                c.putString("id", a.args().getString("cid"));
                net.indcomplex.client.business.BizClient.send("select", c);
            }
            return;
        }
        if (a.id().equals("client:heli")) { net.indcomplex.client.ship.FlightClient.openAt(a.args().getInt("x"), a.args().getInt("z")); return; }
        if (a.id().equals("client:build")) { net.indcomplex.client.estate.BuildClient.open(a.args().getInt("claim")); return; }
        if (a.id().equals("client:paywith")) { send("paywith", a.args().copy()); return; }
        if (a.id().equals("client:sites")) { net.indcomplex.client.campus.CampusClient.openSites(); return; }
        if (a.id().equals("client:equip")) { net.indcomplex.client.turnkey.install.EquipScreen.open(a.args().getString("key")); return; }
        if (a.id().equals("client:why")) { say = a.args().getString("why"); sayOk = false; return; }
        if (a.id().equals("client:page")) { goPlace(place, account, a.args().getString("page")); return; }
        if (a.id().equals("client:staff")) { goPlace(place, account, "STAFF"); return; }
        if (a.id().equals("client:type")) { typeRow = row; typeDo = a.args().getString("do"); typed = ""; return; }
        if (a.id().equals("client:parent")) { MyClient.back = where.copy(); send("parent", null); return; }
        if (a.id().equals("showme") && a.args().contains("x")) {
            CompoundTag p = a.args();
            BlockPos at = new BlockPos(p.getInt("x"), p.getInt("y"), p.getInt("z"));
            RealtyClient.setWaypoint(at, row.title());
            say = "Go to " + at.getX() + ", " + at.getY() + ", " + at.getZ() + ": follow the arrow at the top of the screen.";
            sayOk = true;
            return;
        }
        if (a.confirm() || a.id().equals("fire") || a.id().equals("cancel")) { askRow = row; ask = a; return; }
        act(row, a);
    }

    private void act(Row row, Action a) {
        say = "";
        if (a.id().equals("move")) { send("move", a.args().copy()); return; }
        CompoundTag t = new CompoundTag();
        t.putString("line", row.provider());
        t.putString("do", a.id());
        t.put("args", a.args());
        send("act", t);
    }

    private List<FormattedCharSequence> wrap(String s, int w) { return font.split(FormattedText.of(s), w); }

    private int text(GuiGraphics g, String s, int x, int y, int w, int colour) {
        for (FormattedCharSequence line : wrap(s, w)) { g.drawString(font, line, x, y, colour, false); y += 10; }
        return y;
    }

    /** A button. Clickable only when it is wholly between top and bottom. */
    private void button(GuiGraphics g, int x, int y, int w, String label, int tint, int mx, int my, int top, int bottom, Runnable run) {
        int lo = Math.max(y, top), hi = Math.min(y + 14, bottom);
        boolean seen = hi - lo >= 9, over = seen && mx >= x && mx < x + w && my >= lo && my < hi;
        g.fill(x, y, x + w, y + 14, over ? TXT : tint);
        g.fill(x + 1, y + 1, x + w - 1, y + 13, over ? EDGE : OVER);
        String s = font.plainSubstrByWidth(label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 3, TXT, false);
        if (seen && run != null) hits.add(new Hit(x, lo, w, hi - lo, run));
    }

    private int top(GuiGraphics g, int x, int y, String label, int mx, int my, Runnable run) {
        int w = font.width(label) + 12;
        button(g, x - w, y, w, label, EDGE, mx, my, 0, height, run);
        return x - w - 4;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);
        boolean list = account.isEmpty() && place.isEmpty(), cards = !list && place.isEmpty() && page.equals("FACILITIES");
        int head = list ? 22 : 40;
        g.fill(x, y, x + W, y + head, BAR);
        g.fill(x, y + head - 1, x + W, y + head, GOLD);

        int right = top(g, x + W - 4, y + 3, "Close", mx, my, this::onClose);
        if (where.isEmpty()) right = top(g, right, y + 3, "Home", mx, my, TabletApps::home);
        if (list) {
            g.drawString(font, "MY COMPANY", x + 7, y + 7, GOLD, false);
            if (where.contains("desk")) top(g, right, y + 3, "Headquarters", mx, my, () -> send("hq", null));
        } else {
            button(g, x + 4, y + 3, 40, "Back", EDGE, mx, my, 0, height, this::back);
            String name = data.getString("name"), bal = loaded ? "Balance " + Money.fmt(data.getLong("bal")) : "";
            int room = right - x - 52 - font.width(bal) - 10;
            g.drawString(font, font.width(name) <= room ? name : font.plainSubstrByWidth(name, room - font.width("...")) + "...", x + 50, y + 7, GOLD, false);
            g.drawString(font, bal, right - 4 - font.width(bal), y + 7, TXT, false);
            int px = x + 4;
            List<String[]> tabs = new ArrayList<>(Arrays.asList(place.isEmpty() ? PAGES : PLACE_PAGES));
            if (place.isEmpty() && data.getBoolean("facilities")) tabs.add(0, new String[]{"FACILITIES", "Facilities"});
            boolean make = !place.isEmpty() && data.getBoolean("make");   // 040 parity: a factory's own page, with narrower tabs
            if (make) { tabs.add(1, new String[]{"MAKE", "Make and sell"}); tabs.set(tabs.size() - 1, new String[]{"MACHINES", "Machines"}); }
            String on = page.equals("ADD") ? "FACILITIES" : page;
            for (String[] p : tabs) {
                int bw = make ? font.width(p[1]) + 9 : Math.max(52, font.width(p[1]) + 14);
                String to = p[0];
                button(g, px, y + 22, bw, p[1], to.equals(on) ? GOLD : EDGE, mx, my, 0, height,
                        () -> { if (place.isEmpty()) go(account, to); else goPlace(place, account, to); });
                if (to.equals(on)) g.fill(px, y + 36, px + bw, y + 38, GOLD);
                px += bw + 4;
            }
        }

        boolean order = !list && place.isEmpty() && data.getBoolean("order") && !picking;
        int said = say.isEmpty() ? 1 : Math.min(6, wrap(say, W - 14).size()), footer = Math.max(FOOT, said * 11 + 6);
        String foot1 = list && loaded ? "New company" : cards && loaded && data.getBoolean("owner") ? "Add a facility" : null;
        int ly = y + head + 3, lh = H - head - footer - 5 - (order || foot1 != null ? 17 : 0), lx = x + 5, lw = W - 14;
        if (!loaded) g.drawString(font, "Loading...", lx + 4, ly + 6, DIM, false);
        else if (picking) picker(g, lx, ly, lw, lh, mx, my);
        else if (list || cards) listPage(g, lx, ly, lw, lh, mx, my);
        else companyPage(g, lx, ly, lw, lh, mx, my);
        if (order) button(g, lx, y + H - footer - 17, 76, "New order", EDGE, mx, my, 0, height, () -> { picking = true; filter = ""; pick = ""; qty = 1; scroll.off = 0; });

        if (foot1 != null && !picking) button(g, lx, y + H - footer - 17, 96, foot1, GREEN, mx, my, 0, height,
                list ? () -> MyClient.newCompany(where) : () -> go(account, "ADD"));
        g.fill(x, y + H - footer, x + W, y + H, BAR);
        String foot = say;
        int colour = sayOk ? GREEN : RED;
        if (foot.isEmpty()) {
            foot = list ? "Click a line to open it. Red needs you, amber waits, green runs, grey is idle." : "";
            colour = DIM;
        }
        List<FormattedCharSequence> lines = wrap(foot, W - 14);
        for (int i = 0; i < Math.min(6, lines.size()); i++)
            g.drawString(font, lines.get(i), x + 7, y + H - footer + (lines.size() == 1 ? 9 : 4) + i * 11, colour, false);

        if (ask != null) confirm(g, x, y, mx, my);
        if (typeRow != null) amount(g, x, y, mx, my);
    }

    private void amount(GuiGraphics g, int x, int y, int mx, int my) {
        hits.clear();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        int bw = 260, bx = x + (W - bw) / 2, bh = 78, by = y + (H - bh) / 2;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, GOLD);
        g.fill(bx, by, bx + bw, by + bh, BG);
        boolean name = typeDo.equals("rename");
        g.drawString(font, name ? "Type the new name, then Enter. Empty = automatic." : typeDo.equals("money") ? font.plainSubstrByWidth(typeRow.title() + ": type dollars, Enter.", bw - 20) : "Type the amount in dollars, then Enter.", bx + 10, by + 10, TXT, false);
        g.fill(bx + 10, by + 24, bx + bw - 10, by + 40, OVER);
        g.drawString(font, (name ? "" : "$") + typed + "_", bx + 14, by + 28, TXT, false);
        button(g, bx + 30, by + 54, 90, "Set", GREEN, mx, my, 0, height, this::setAmount);
        button(g, bx + bw - 120, by + 54, 90, "Cancel", EDGE, mx, my, 0, height, () -> typeRow = null);
        g.pose().popPose();
    }

    private void setAmount() {
        if (typeRow != null && typeDo.equals("rename")) {
            CompoundTag n = new CompoundTag();
            n.putString("key", place);
            n.putString("to", typed);
            typeRow = null;
            send("rename", n);
            return;
        }
        if (typeRow == null || typed.isEmpty()) return;
        if (typeDo.equals("money")) {
            CompoundTag m = new CompoundTag();
            m.putString("to", typeRow.key().substring(3));
            m.putLong("n", Long.parseLong(typed));
            typeRow = null;
            send("money", m);
            return;
        }
        CompoundTag t = new CompoundTag();
        t.putLong("value", Long.parseLong(typed));
        Row row = typeRow;
        typeRow = null;
        act(row, new Action(typeDo, "", t, false));
    }

    /** One card of the first page or of a company's facilities; indent shows what is under what. */
    private record Entry(int indent, CompoundTag tag, boolean isPlace) {}

    private List<Entry> tree() {
        List<Entry> out = new ArrayList<>();
        ListTag places = data.getList("places", Tag.TAG_COMPOUND), list = data.getList("list", Tag.TAG_COMPOUND);
        if (!account.isEmpty()) {
            for (Tag t : places) out.add(new Entry(0, (CompoundTag) t, true));
            return out;
        }
        Set<String> done = new HashSet<>();
        for (Tag t : list) {
            CompoundTag c = (CompoundTag) t;
            if (!c.getString("tag").equals("Parent company")) continue;
            company(out, done, c, 0, places);
            for (Tag u : list) if (((CompoundTag) u).getString("tag").equals("Part of " + c.getString("name"))) company(out, done, (CompoundTag) u, 10, places);
        }
        for (Tag t : list) if (!((CompoundTag) t).getString("account").startsWith("p:")) company(out, done, (CompoundTag) t, 0, places);
        for (Tag t : list) if (((CompoundTag) t).getString("account").startsWith("p:")) company(out, done, (CompoundTag) t, 0, places);
        for (Tag t : places) {
            String a = ((CompoundTag) t).getString("account");
            if (!a.startsWith("p:") && !done.contains(a)) out.add(new Entry(10, (CompoundTag) t, true));
        }
        return out;
    }

    private static void company(List<Entry> out, Set<String> done, CompoundTag c, int indent, ListTag places) {
        String account = c.getString("account");
        if (!done.add(account)) return;
        out.add(new Entry(indent, c, false));
        for (Tag t : places) {
            String a = ((CompoundTag) t).getString("account");
            if (account.startsWith("p:") ? a.startsWith("p:") : a.equals(account)) out.add(new Entry(indent + 10, (CompoundTag) t, true));
        }
    }

    private void listPage(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        List<Entry> all = tree();
        if (all.isEmpty()) {
            text(g, "No facility here yet. Press \"Add a facility\" to add land or mines you own, or to buy land and build.", x + 4, y + 6, w - 8, DIM);
            return;
        }
        int[] heights = new int[all.size()];
        int total = 0;
        for (int i = 0; i < all.size(); i++) {
            Entry e = all.get(i);
            int in = e.indent();
            heights[i] = 8 + wrap(e.tag().getString("name"), w - in - 110).size() * 10 + wrap(two(e.tag().getString("line"), w - in - 30), w - in - 30).size() * 10
                    + (sub(e).isEmpty() ? 0 : wrap(sub(e), w - in - 30).size() * 10) + 3;
            total += heights[i];
        }
        int cy = y - scroll.set(total, h);
        clip(g, x, y, x + w + 8, y + h);
        for (int i = 0; i < all.size(); i++) {
            Entry e = all.get(i);
            CompoundTag c = e.tag();
            int left = x + e.indent();
            int rh = heights[i] - 3, light = Math.max(0, Math.min(3, c.getInt("light")));
            if (cy + rh > y && cy < y + h) {
                boolean over = ask == null && mx >= left && mx < x + w && my >= Math.max(y, cy) && my < Math.min(y + h, cy + rh);
                g.fill(left, cy, x + w, cy + rh, over ? OVER : PANEL);
                g.fill(left, cy, left + 3, cy + rh, LIGHT[light]);
                g.fill(left + 8, cy + 6, left + 15, cy + 13, LIGHT[light]);
                int in = left + 21, iw = w - e.indent() - 30, ty = cy + 5;
                ty = text(g, c.getString("name"), in, ty, w - e.indent() - 110, e.isPlace() ? TXT : GOLD);
                if (c.contains("today")) {
                    String money = "Today +" + Money.fmt(c.getLong("today"));
                    g.drawString(font, money, x + w - 16 - font.width(money), cy + 5, c.getLong("today") > 0 ? GREEN : DIM, false);
                }
                if (!sub(e).isEmpty()) ty = text(g, sub(e), in, ty, iw, DIM);
                text(g, two(c.getString("line"), iw), in, ty, iw, light == GREY_LIGHT ? DIM : LIGHT[light]);
                g.drawString(font, ">", x + w - 8, cy + rh / 2 - 4, DIM, false);
                int hy = Math.max(y, cy), hh = Math.min(y + h, cy + rh) - hy;
                if (hh > 0) {
                    boolean isPlace = e.isPlace();
                    String key = c.getString("key"), to = c.getString("account");
                    hits.add(new Hit(left, hy, x + w - left, hh, () -> {
                        // the server says whose it is, so the account of a place is not known until it answers
                        if (isPlace) goPlace(key, "p:" + minecraft.player.getUUID(), "JOBS"); else go(to, "FACILITIES");
                    }));
                }
            }
            cy += heights[i];
        }
        g.disableScissor();
        scroll.bar(g, x + w + 3, y, h);
    }

    private String two(String s, int w) {
        if (wrap(s, w).size() <= 2) return s;
        int n = s.length();
        while (n > 0 && wrap(s.substring(0, n) + "...", w).size() > 2) n = Math.max(0, s.lastIndexOf(' ', n - 1));
        return s.substring(0, n) + "...";
    }

    /** The small line under a name. */
    private static String sub(Entry e) {
        CompoundTag c = e.tag();
        if (!e.isPlace()) return c.getString("tag");
        if (c.getBoolean("auto") || c.getString("name").startsWith(c.getString("kind") + " at ")) return c.getString("owner");   // the name already says it
        return c.getString("kind") + (c.getString("where").isEmpty() ? "" : " at " + c.getString("where")) + "  -  " + c.getString("owner");
    }

    private static final int GREY_LIGHT = 3;

    private static boolean isAuto(Row r) { return !r.actions().isEmpty() && r.actions().get(0).id().equals("auto"); }

    /** Heading lines (row == null) and rows, the Automatic switches first. */
    private record Item(String heading, Row row) {}

    private List<Item> content() {
        List<Item> autos = new ArrayList<>();
        Map<String, List<Row>> groups = new LinkedHashMap<>();
        for (Tag t : data.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Row r = Row.fromTag(c);
            if (isAuto(r) && place.isEmpty()) autos.add(new Item("", r));
            else groups.computeIfAbsent(c.getString("line"), k -> new ArrayList<>()).add(r);
        }
        groups.forEach((label, rows) -> {
            autos.add(new Item(label, null));
            for (Row r : rows) autos.add(new Item("", r));
        });
        return autos;
    }

    private String placeEmpty() {
        return switch (page) {
            case "STAFF" -> "Hired people who work at this facility are listed here. Buy its machines first (last tab); then a crew can be hired here.";
            case "MAKE" -> "Choose here what is made and how it is sold, once a machine stands on this land. See the last tab.";
            case "NEEDS" -> "What this facility holds and what it is missing are listed here. See the Overview tab.";
            default -> "The work, money and deliveries of this facility are listed here. See the Overview tab.";
        };
    }

    private void companyPage(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        List<Item> all = content();
        if (all.isEmpty()) {
            int at = 0;
            for (int i = 0; i < PAGES.length; i++) if (PAGES[i][0].equals(page)) at = i;
            text(g, page.equals("ADD") ? "Nothing to show. Press Back." : place.isEmpty() ? EMPTY[at] : placeEmpty(), x + 4, y + 6, w - 8, DIM);
            return;
        }
        int[] heights = new int[all.size()];
        int total = 0, more = data.getInt("more");
        for (int i = 0; i < all.size(); i++) total += heights[i] = all.get(i).row() == null ? wrap(all.get(i).heading(), w - 4).size() * 10 + 5 : height(all.get(i).row(), w) + 3;
        if (more > 0) total += 14;
        int cy = y - scroll.set(total, h);
        clip(g, x, y, x + w + 8, y + h);
        for (int i = 0; i < all.size(); i++) {
            if (cy + heights[i] > y && cy < y + h) {
                Item it = all.get(i);
                if (it.row() == null) text(g, it.heading(), x + 2, cy + 3, w - 4, GOLD);
                else card(g, it.row(), x, cy, w, heights[i] - 3, mx, my, y, y + h);
            }
            cy += heights[i];
        }
        if (more > 0) g.drawString(font, more + " more lines are not shown.", x + 6, cy + 3, DIM, false);
        g.disableScissor();
        scroll.bar(g, x + w + 3, y, h);
    }

    /** The red line, unless the title or the line under it says the same already. */
    private String warning(Row r) { return r.title().contains(r.alert()) || r.detail().contains(r.alert()) ? "" : r.alert(); }

    private int height(Row r, int w) {
        int iw = w - 12;
        int h = 6 + wrap(r.title(), iw).size() * 10 + (r.detail().isEmpty() ? 0 : wrap(r.detail(), iw).size() * 10);
        if (!warning(r).isEmpty()) h += wrap(warning(r), iw).size() * 10;
        if (!r.actions().isEmpty()) {
            int lines = 1, used = 0;
            for (Action a : r.actions()) {
                int bw = buttonWidth(a, iw);
                if (used > 0 && used + bw > iw) { lines++; used = 0; }
                used += bw + 4;
            }
            h += lines * 16 + 2;
        }
        return h + 2;
    }

    private int buttonWidth(Action a, int max) { return Math.min(max, Math.max(44, font.width(a.label()) + 12)); }

    /** green = accept, red = fire and cancel, amber = who does it, grey = off. */
    private static int tint(Row r, Action a) {
        String id = a.id(), label = a.label().toLowerCase(java.util.Locale.ROOT);
        if (id.equals("client:why")) return GREY;
        if (id.equals("floor:fire") || id.equals("floor:cancel")) return RED;
        if (id.equals("fire") || id.equals("cancel")) return RED;
        if (id.equals("auto")) return r.title().toLowerCase(java.util.Locale.ROOT).contains(": off") ? GREY : GREEN;
        if (id.equals("accept") || label.startsWith("accept") || label.startsWith("buy") || label.startsWith("hire")) return GREEN;
        if (id.equals("staff") || id.equals("robots") || id.equals("myself")) return GOLD;
        return EDGE;
    }

    private void card(GuiGraphics g, Row r, int x, int y, int w, int h, int mx, int my, int top, int bottom) {
        boolean idle = !r.detail().contains(" quick sale")
                && r.actions().stream().anyMatch(a -> a.id().equals("staff") || a.id().equals("robots") || a.id().equals("myself"));
        g.fill(x, y, x + w, y + h, PANEL);
        g.fill(x, y, x + 2, y + h, !r.alert().isEmpty() ? RED : idle ? GOLD : EDGE);
        int in = x + 7, iw = w - 12, cy = y + 4;
        cy = text(g, r.title(), in, cy, iw, TXT);
        if (!r.detail().isEmpty()) cy = text(g, r.detail(), in, cy, iw, DIM);
        if (!warning(r).isEmpty()) cy = text(g, warning(r), in, cy, iw, RED);
        cy += 2;
        int bx = in;
        for (Action a : r.actions()) {
            int bw = buttonWidth(a, iw);
            if (bx > in && bx + bw > in + iw) { bx = in; cy += 16; }
            button(g, bx, cy, bw, a.label(), tint(r, a), mx, my, top, bottom, ask == null ? () -> press(r, a) : null);
            bx += bw + 4;
        }
    }

    private void confirm(GuiGraphics g, int x, int y, int mx, int my) {
        hits.clear();                       // only the two answers can be clicked
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x, y, x + W, y + H, 0xC0000000);
        int bw = 260, bx = x + (W - bw) / 2;
        List<FormattedCharSequence> lines = wrap(ask.args().contains("ask") ? ask.args().getString("ask") : ask.label() + ": " + askRow.title().trim() + "?" + (ask.id().equals("hire") && net.indcomplex.core.Lanes.on("menus") ? " " + askRow.detail() + (askRow.detail().endsWith(".") ? "" : ".") : ""), bw - 20);
        int bh = 46 + lines.size() * 11, by = y + (H - bh) / 2;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, GOLD);
        g.fill(bx, by, bx + bw, by + bh, BG);
        int cy = by + 10;
        for (FormattedCharSequence line : lines) { g.drawString(font, line, bx + 10, cy, TXT, false); cy += 11; }
        cy += 10;
        Row row = askRow;
        Action a = ask;
        button(g, bx + 30, cy, 90, "Yes, do it", RED, mx, my, 0, height, () -> { ask = null; act(row, a); });
        button(g, bx + bw - 120, cy, 90, "No", EDGE, mx, my, 0, height, () -> ask = null);
        g.pose().popPose();
    }

    private List<String[]> items() {
        if (items.isEmpty()) {
            Map<String, String> m = new LinkedHashMap<>();
            for (Job j : Jobs.all()) {
                String id = BuiltInRegistries.ITEM.getKey(j.output().get()).toString();
                if (!m.containsKey(id) && ComputerServer.orderable(id))
                    m.put(id, BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription().getString());
            }
            m.forEach((id, name) -> items.add(new String[]{id, name}));
            items.sort((a, b) -> a[1].compareToIgnoreCase(b[1]));
        }
        return items;
    }

    private void picker(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        g.drawString(font, filter.isEmpty() ? "New order for your robots: click a part, type to search." : "Search: " + filter + "_", x + 2, y + 2, TXT, false);
        List<String[]> shown = items().stream().filter(i -> i[1].toLowerCase(java.util.Locale.ROOT).contains(filter.toLowerCase(java.util.Locale.ROOT))).toList();
        int lt = y + 14, rows = Math.max(1, (h - 32) / 12), off = scroll.set(shown.size(), rows);
        scroll.bar(g, x + w + 3, lt, rows * 12);
        for (int i = 0; i < rows && off + i < shown.size(); i++) {
            String[] it = shown.get(off + i);
            int ry = lt + i * 12;
            boolean on = it[0].equals(pick), over = mx >= x && mx < x + w && my >= ry && my < ry + 12;
            g.fill(x, ry, x + w, ry + 11, on ? EDGE : over ? OVER : PANEL);
            g.drawString(font, font.plainSubstrByWidth(it[1], w - 8), x + 4, ry + 2, TXT, false);
            hits.add(new Hit(x, ry, w, 12, () -> pick = it[0]));
        }
        int by = y + h - 15, bx = x;
        for (int step : new int[]{-10, -1}) { button(g, bx, by, 26, String.valueOf(step), EDGE, mx, my, 0, height, () -> qty = Math.max(1, qty + step)); bx += 29; }
        g.drawString(font, qty + "x", bx + 4, by + 3, TXT, false);
        bx += 34;
        for (int step : new int[]{1, 10}) { button(g, bx, by, 26, "+" + step, EDGE, mx, my, 0, height, () -> qty = Math.min(ComputerServer.MAX_QTY, qty + step)); bx += 29; }
        bx += 8;
        if (!pick.isEmpty()) {
            button(g, bx, by, 56, "Order", GREEN, mx, my, 0, height, () -> {
                CompoundTag t = new CompoundTag();
                t.putString("item", pick);
                t.putInt("qty", qty);
                picking = false;
                send("order", t);
            });
            bx += 60;
        }
        button(g, bx, by, 56, "Cancel", EDGE, mx, my, 0, height, () -> { picking = false; scroll.off = 0; });
    }

    // ------------------------------------------------------------------ input
    @Override protected boolean click(double mx, double my, int b) {
        if (b == 0) for (Hit h : List.copyOf(hits)) if (h.in(mx, my)) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            h.run().run();
            return true;
        }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (ask == null && typeRow == null) scroll.wheel(dy, picking ? 3 : 24);
        return true;
    }

    @Override public boolean charTyped(char c, int mods) {
        if (typeRow != null) { if (typeDo.equals("rename") ? c >= ' ' && typed.length() < 28 : c >= '0' && c <= '9' && typed.length() < 9) typed += c; return true; }
        if (!picking || filter.length() >= 24) return false;
        filter += c;
        scroll.off = 0;
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (typeRow != null) {
            if (key == 256) typeRow = null;
            else if (key == 257 || key == 335) setAmount();
            else if (key == 259 && !typed.isEmpty()) typed = typed.substring(0, typed.length() - 1);
            return true;
        }
        if (picking && key == 259) { if (!filter.isEmpty()) filter = filter.substring(0, filter.length() - 1); return true; }   // backspace
        if (key == 256 && picking) { picking = false; scroll.off = 0; return true; }
        if (key == 256 && ask != null) { ask = null; return true; }
        if (key == 256 && (!account.isEmpty() || !place.isEmpty())) { back(); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
