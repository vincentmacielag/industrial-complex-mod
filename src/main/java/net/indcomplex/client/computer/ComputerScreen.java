/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.computer;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.computer.ComputerNet;
import net.indcomplex.computer.ComputerServer;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.ship.Method;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Shop computer: orders, robots, settings, delivery. Every page is one column that wraps its text and scrolls. */
public class ComputerScreen extends FitScreen {
    private static final int BG = 0xF2141922, HEAD = 0xFF0C1016, LINE = 0xFF2A3342, ROW = 0xFF1B222D, SEL = 0xFF263B52,
            TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24, BLUE = 0xFF60A5FA, BTN = 0xFF2C3A4E;
    private static final int W = 400, H = 232;
    private static final String[] TABS = {"Orders", "Robots", "Settings", "Delivery"};

    private record Zone(int x, int y, int w, int h, Runnable run) {}

    private final BlockPos pos;
    private CompoundTag st = new CompoundTag();
    private int tab, tick, qty = 1;
    private boolean picking;
    private String pick = "", filter = "";
    private int openRobot = -1;
    private final Scroll bar = new Scroll();
    private final Map<String, Integer> scroll = new LinkedHashMap<>();
    private final List<Zone> zones = new ArrayList<>();
    private final Map<String, Runnable> named = new LinkedHashMap<>();   // for AutoTest
    private final List<String[]> items = new ArrayList<>();             // id, name
    private int px, py, clipT, clipB, mx, my, y;
    private String msg = "";

    ComputerScreen(BlockPos pos) {
        super(Component.literal("Shop computer"));
        this.pos = pos;
    }
    boolean at(BlockPos p) { return pos.equals(p); }
    void apply(CompoundTag t) {
        st = t;
        if (!t.getString("msg").isEmpty()) msg = t.getString("msg");
    }

    private void send(String action, CompoundTag d) {
        var c = minecraft.getConnection();
        if (c != null && c.hasChannel(ComputerNet.Req.TYPE)) PacketDistributor.sendToServer(new ComputerNet.Req(pos, action, d));
    }
    private void send(String action, int id) { CompoundTag d = new CompoundTag(); d.putInt("id", id); send(action, d); }
    private void set(String what) { CompoundTag d = new CompoundTag(); d.putString("what", what); send("set", d); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if (++tick % 40 == 0) send("refresh", new CompoundTag()); }
    @Override public void renderBackground(GuiGraphics g, int x, int yy, float pt) { }

    /** For AutoTest: press the first button whose label starts with this ('_' = space). */
    public boolean press(String label) {
        String want = label.replace('_', ' ');
        Runnable r = named.get(want);
        if (r == null) for (var e : named.entrySet()) if (e.getKey().startsWith(want)) { r = e.getValue(); break; }
        if (r != null) r.run();
        return r != null;
    }

    // ------------------------------------------------------------------ drawing
    @Override protected void draw(GuiGraphics g, int mouseX, int mouseY, float pt) {
        fit(W, H);
        mx = mouseX; my = mouseY;
        px = (width - W) / 2; py = (height - H) / 2;
        zones.clear(); named.clear();
        clipT = 0; clipB = height;
        g.fill(0, 0, width, height, 0x90000000);
        g.fill(px, py, px + W, py + H, BG);
        g.fill(px, py, px + W, py + 17, HEAD);
        g.drawString(font, "Shop computer", px + 6, py + 5, TEXT, false);
        int x = px + 90;
        for (int i = 0; i < TABS.length; i++) {
            final int n = i;
            x += button(g, x, py + 2, TABS[i], tab == i && !picking, () -> { tab = n; picking = false; }) + 3;
        }
        if (net.indcomplex.core.Lanes.on("millserv")) button(g, x, py + 2, "Mill", false, () -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new net.indcomplex.mill.MillNet.Req("open", new net.minecraft.nbt.CompoundTag())));
        button(g, px + W - 40, py + 2, "Close", false, this::onClose);

        int top = py + 20, bot = py + H - 14;
        if (picking) { drawPicker(g, top, bot); }
        else {
            String key = TABS[tab];
            int off = scroll.getOrDefault(key, 0);
            clipT = top; clipB = bot;
            clip(g, px, top, px + W, bot);
            y = top - off;
            switch (tab) {
                case 0 -> orders(g);
                case 1 -> robots(g);
                case 2 -> settings(g);
                default -> shipping(g);
            }
            g.disableScissor();
            bar.off = off; scroll.put(key, bar.set(y + off - top, bot - top)); bar.bar(g, px + W - 5, top, bot - top);
        }
        g.fill(px, py + H - 13, px + W, py + H - 12, LINE);
        boolean mine = net.indcomplex.core.Lanes.on("manage");
        g.drawString(font, font.plainSubstrByWidth(msg, mine ? W - 100 : W - 12), px + 6, py + H - 10, AMBER, false);
        if (mine) { clipT = 0; clipB = height; button(g, px + W - 84, py + H - 13, "My Company", false, () -> net.indcomplex.client.hq.my.MyClient.fromComputer(pos)); }
    }

    /** A wrapped line (or several) across the page from {@code left}. */
    private void text(GuiGraphics g, String s, int left, int w, int col) {
        for (var line : font.split(Component.literal(s), w)) {
            g.drawString(font, line, left, y, col, false);
            y += 10;
        }
    }
    private void line(GuiGraphics g, String s, int col) { text(g, s, px + 8, W - 20, col); }

    private int button(GuiGraphics g, int x, int yy, String label, boolean on, Runnable run) {
        int w = font.width(label) + 8;
        boolean in = mx >= x && mx < x + w && my >= yy && my < yy + 13 && my >= clipT && my < clipB;
        g.fill(x, yy, x + w, yy + 13, on ? SEL : BTN);
        if (in) g.fill(x, yy, x + w, yy + 13, 0x30FFFFFF);
        g.drawString(font, label, x + 4, yy + 3, TEXT, false);
        if (yy + 13 > clipT && yy < clipB) {
            zones.add(new Zone(x, Math.max(yy, clipT), w, Math.min(yy + 13, clipB) - Math.max(yy, clipT), run));
            named.putIfAbsent(label, run);
        }
        return w;
    }

    /** Buttons side by side, onto the next row when the page is full. */
    private final class Row {
        private final GuiGraphics g;
        private int x = px + 8;
        private boolean any;
        Row(GuiGraphics g) { this.g = g; }
        void add(String label, boolean on, Runnable run) {
            if (x + font.width(label) + 8 > px + W - 10) { x = px + 8; y += 15; }
            x += button(g, x, y, label, on, run) + 4;
            any = true;
        }
        void end() { if (any) y += 16; }
    }

    private void rule(GuiGraphics g) { y += 2; g.fill(px + 6, y, px + W - 8, y + 1, LINE); y += 5; }

    private static List<CompoundTag> list(CompoundTag t, String key) {
        ListTag l = t.getList(key, Tag.TAG_COMPOUND);
        List<CompoundTag> out = new ArrayList<>(l.size());
        for (int i = 0; i < l.size(); i++) out.add(l.getCompound(i));
        return out;
    }

    private static String itemName(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? id : BuiltInRegistries.ITEM.get(rl).getDefaultInstance().getHoverName().getString();
    }

    private static String method(String id) {
        Method m = Method.of(id);
        return m == null ? "Cheapest insured that arrives in time" : m.label;
    }

    private void ways(GuiGraphics g, String now, java.util.function.Consumer<String> pick) {
        Row r = new Row(g);
        for (String id : new String[]{"", "drone", "truck", "train", "heli", "ship"})
            r.add(id.isEmpty() ? "Cheapest in time" : method(id), now.equals(id), () -> pick.accept(id));
        r.end();
    }

    private static String time(int s) { return s >= 3600 ? s / 3600 + " h " + s % 3600 / 60 + " min" : s >= 60 ? s / 60 + " min" : s + " s"; }

    private void orders(GuiGraphics g) {
        Row top = new Row(g);
        top.add("New order", false, () -> { picking = true; pick = ""; filter = ""; qty = 1; });
        if (st.getBoolean("pause")) top.add("All paused: resume", true, () -> set("pause"));
        top.end();
        if (st.getBoolean("noauto")) {   // robotsany
            Row auto = new Row(g);
            auto.add("Put my robots on Auto and start", true, () -> send("allauto", new CompoundTag()));
            auto.end();
        }
        List<CompoundTag> orders = list(st, "orders");
        if (orders.isEmpty()) line(g, "No orders. Win a bid, take a quick job (Contracts app: Have robots make it) or press New order.", DIM);
        for (CompoundTag o : orders) {
            int id = o.getInt("id");
            String state = o.getString("state");
            boolean over = state.equals("DONE") || state.equals("CANCELLED"), paused = o.getBoolean("paused");
            String kind = switch (o.getInt("kind")) { case 0 -> "Won bid"; case 1 -> "Quick job"; case 2 -> "Export"; default -> "Own order"; };
            line(g, "#" + id + "  " + o.getInt("qty") + "x " + itemName(o.getString("item")), TEXT);
            int col = state.equals("BLOCKED") ? RED : state.equals("DONE") ? GREEN : over ? DIM : BLUE;
            int left = o.getInt("left");
            line(g, kind + " - " + (paused ? "paused" : o.getString("note").startsWith(net.indcomplex.orders.Order.WAITING) ? "waiting for a delivery" : state.toLowerCase()) + (left >= 0 && !over ? " - " + time(left) + " left" : ""), paused ? AMBER : col);
            for (CompoundTag s : list(o, "steps")) line(g, "  " + s.getString("text"), DIM);
            if (!o.getString("note").isEmpty()) line(g, o.getString("note"), AMBER);
            if (!over) {
                Row r = new Row(g);
                r.add(paused ? "Resume " + id : "Pause " + id, false, () -> send("pause", id));
                r.add("Cancel " + id, false, () -> send("cancel", id));
                r.end();
                if (o.getInt("kind") != 2) {
                    line(g, "Deliver by", DIM);
                    ways(g, o.getString("ship"), way -> { CompoundTag d = new CompoundTag(); d.putInt("id", id); d.putString("to", way); send("ship", d); });
                }
            }
            rule(g);
        }
    }

    private void robots(GuiGraphics g) {
        List<CompoundTag> robots = list(st, "robots"), machines = list(st, "machines");
        if (robots.isEmpty()) line(g, "No robots here. Buy one at Skyfield Robotics and place it here.", DIM);
        for (CompoundTag r : robots) {
            if (r.contains("far")) {   // robotsany: not loaded: what was last saved, and Auto from here
                line(g, r.getString("name"), TEXT);
                line(g, r.getString("status"), DIM);
                if (r.getInt("max") > 0) {
                    boolean auto = r.getBoolean("auto");
                    Row f = new Row(g);
                    f.add((auto ? "Switch off Auto: " : "Put on Auto: ") + r.getString("name"), auto, () -> { CompoundTag d = new CompoundTag(); d.putString("robot", r.getString("far")); send("farauto", d); });
                    f.end();
                }
                continue;
            }
            int id = r.getInt("id"), max = r.getInt("max");
            long[] linked = r.getLongArray("machines");
            line(g, r.getString("name"), TEXT);
            line(g, r.getString("status"), DIM);
            line(g, linked.length == 0 ? "Helps wherever it is needed" : "Works " + linked.length + " of " + max + " assigned machines", BLUE);
            Row b = new Row(g);
            b.add(openRobot == id ? "Hide machines " + id : "Pick machines " + id, openRobot == id, () -> openRobot = openRobot == id ? -1 : id);
            b.add("Help anywhere " + id, linked.length == 0, () -> send("anywhere", id));
            boolean works = r.getBoolean("orders");
            b.add(works ? "Works on orders " + id : "Keeps chosen part " + id, works, () -> send("orders", id));
            b.end();
            if (openRobot == id) {
                if (machines.isEmpty()) line(g, "No machines of yours here. Buy them in Machines.", DIM);
                for (CompoundTag m : machines) {
                    long at = m.getLong("at");
                    boolean on = false;
                    for (long l : linked) on |= l == at;
                    BlockPos p = BlockPos.of(at);
                    Row row = new Row(g);
                    row.add((on ? "[x] " : "[ ] ") + m.getString("name") + " (" + p.getX() + " " + p.getZ() + ")", on, () -> { CompoundTag d = new CompoundTag(); d.putInt("id", id); d.putLong("at", at); send("link", d); });
                    row.end();
                }
            }
            rule(g);
        }
    }

    private void settings(GuiGraphics g) {
        line(g, "Deliver by", TEXT);
        ways(g, st.getString("ship"), way -> { CompoundTag d = new CompoundTag(); d.putString("what", "ship"); d.putString("to", way); send("set", d); });
        line(g, "Delivery is booked for you and the fee is taken from your bank account.", DIM);
        rule(g);
        line(g, "All orders", TEXT);
        Row c = new Row(g); c.add(st.getBoolean("pause") ? "Resume all" : "Pause all", st.getBoolean("pause"), () -> set("pause")); c.end();
    }

    private void shipping(GuiGraphics g) {
        places(g, "Shipping crates", "crates", false, "No Shipping Crate on this property. Orders that ship need one.");
        places(g, "Export docks", "docks", true, "No Export Dock on this property.");
        line(g, "Last bookings", TEXT);
        List<CompoundTag> bl = list(st, "bookings");
        if (bl.isEmpty()) line(g, "Nothing booked yet.", DIM);
        for (CompoundTag b : bl) {
            line(g, b.getString("title"), TEXT);
            line(g, b.getString("how") + " - " + b.getString("state"), DIM);
        }
    }

    private void places(GuiGraphics g, String title, String key, boolean dock, String none) {
        line(g, title, TEXT);
        List<CompoundTag> found = list(st, key);
        if (found.isEmpty()) line(g, none, DIM);
        else {
            boolean chosen = found.stream().anyMatch(c -> c.getBoolean("used"));
            Row auto = new Row(g);
            auto.add(dock ? "Pick dock for me" : "Pick crate for me", !chosen, () -> { CompoundTag d = new CompoundTag(); d.putBoolean("dock", dock); send("use", d); });
            auto.end();
            for (CompoundTag c : found) {
                BlockPos p = BlockPos.of(c.getLong("at"));
                Row r = new Row(g);
                r.add((c.getBoolean("used") ? "Used: " : "Use ") + (dock ? "dock " : "crate ") + p.getX() + " " + p.getY() + " " + p.getZ(), c.getBoolean("used"),
                        () -> { CompoundTag d = new CompoundTag(); d.putBoolean("dock", dock); d.putLong("at", c.getLong("at")); send("use", d); });
                r.end();
            }
        }
        rule(g);
    }

    // ------------------------------------------------------------------ new order
    private List<String[]> items() {
        if (items.isEmpty()) {
            Map<String, String> m = new LinkedHashMap<>();
            for (Job j : Jobs.all()) {
                String id = BuiltInRegistries.ITEM.getKey(j.output().get()).toString();
                if (!m.containsKey(id) && ComputerServer.orderable(id)) m.put(id, itemName(id));
            }
            m.forEach((id, name) -> items.add(new String[]{id, name}));
            items.sort((a, b) -> a[1].compareToIgnoreCase(b[1]));
        }
        return items;
    }

    private void drawPicker(GuiGraphics g, int top, int bot) {
        g.drawString(font, filter.isEmpty() ? "New order: click a part (type to search)" : "Search: " + filter + "_", px + 8, top + 2, filter.isEmpty() ? DIM : TEXT, false);
        List<String[]> shown = items().stream().filter(i -> i[1].toLowerCase().contains(filter.toLowerCase())).toList();
        int lt = top + 14, lb = bot - 18, rows = (lb - lt) / 12;
        int off = scroll.getOrDefault("pick", 0);
        bar.off = off; off = bar.set(shown.size(), rows); scroll.put("pick", off); bar.bar(g, px + W - 5, lt, lb - lt);
        for (int i = 0; i < rows && off + i < shown.size(); i++) {
            String[] it = shown.get(off + i);
            int yy = lt + i * 12;
            boolean on = it[0].equals(pick), in = mx >= px + 6 && mx < px + W - 8 && my >= yy && my < yy + 12;
            g.fill(px + 6, yy, px + W - 8, yy + 11, on ? SEL : in ? BTN : ROW);
            g.drawString(font, it[1], px + 10, yy + 2, TEXT, false);
            Runnable r = () -> pick = it[0];
            zones.add(new Zone(px + 6, yy, W - 14, 12, r));
            named.put(it[1], r);
        }
        int yy = bot - 15, x = px + 8;
        for (int step : new int[]{-10, -1}) x += button(g, x, yy, String.valueOf(step), false, () -> qty = Math.max(1, qty + step)) + 3;
        g.drawString(font, qty + "x", x + 4, yy + 3, TEXT, false);
        x += 30;
        for (int step : new int[]{1, 10}) x += button(g, x, yy, "+" + step, false, () -> qty = Math.min(ComputerServer.MAX_QTY, qty + step)) + 3;
        x += 8;
        if (!pick.isEmpty()) x += button(g, x, yy, "Order", true, () -> {
            CompoundTag d = new CompoundTag(); d.putString("item", pick); d.putInt("qty", qty); send("create", d); picking = false;
        }) + 3;
        button(g, x, yy, "Back", false, () -> picking = false);
    }

    // ------------------------------------------------------------------ input
    @Override protected boolean click(double x, double yy, int b) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (b == 0 && x >= z.x && x < z.x + z.w && yy >= z.y && yy < z.y + z.h) { z.run.run(); return true; }
        }
        return false;
    }
    @Override protected boolean wheel(double x, double yy, double dx, double dy) {
        String key = picking ? "pick" : TABS[tab];
        scroll.put(key, Math.max(0, scroll.getOrDefault(key, 0) - (int) Math.signum(dy) * (picking ? 3 : 20)));   // clamped when drawn
        return true;
    }
    @Override public boolean charTyped(char c, int mods) {
        if (!picking || filter.length() >= 24) return false;
        filter += c;
        scroll.put("pick", 0);
        return true;
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (picking && key == 259) { if (!filter.isEmpty()) filter = filter.substring(0, filter.length() - 1); return true; }   // backspace
        if (picking && key == 256) { picking = false; return true; }   // escape
        return super.keyPressed(key, scan, mods);
    }
}
