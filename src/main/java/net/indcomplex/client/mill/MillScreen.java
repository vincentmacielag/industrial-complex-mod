/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.mill;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.mill.MillNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/** One page: what to send, which ingots, where to; the price; the running orders. Every number shown comes from the server. */
public class MillScreen extends FitScreen {
    private static final int W = 400, H = 232;
    private static final int BG = 0xF2141922, HEAD = 0xFF0C1016, BOX = 0xFF1B222D, SEL = 0xFF2F5E8C, BTN = 0xFF2A3342,
            TEXT = 0xFFE6EAF0, DIM = 0xFF8E99AB, GOLD = 0xFFE8C170, RED = 0xFFFF7B72, GREEN = 0xFF7EE787;

    private record Zone(int x, int y, int w, int h, String name, Runnable run) {}

    private CompoundTag st = new CompoundTag();
    private final Set<String> off = new LinkedHashSet<>();
    private final List<Zone> zones = new ArrayList<>();
    private final Map<String, Integer> scroll = new HashMap<>();
    private final Map<String, int[]> areas = new HashMap<>();   // scroll key -> x, y, w, h, rows hidden below
    private int step = 1, px, py, mx, my, ticks;
    private String tip = "";

    public MillScreen() { super(Component.literal("Mill")); }

    @Override public boolean isPauseScreen() { return false; }

    public void apply(CompoundTag t) { st = t; }

    private CompoundTag state() {
        CompoundTag d = new CompoundTag();
        for (String k : new String[]{"src", "dest", "choice"}) d.putString(k, st.getString(k));
        d.putBoolean("fee", st.getBoolean("fee"));
        ListTag l = new ListTag();
        off.forEach(x -> l.add(StringTag.valueOf(x)));
        d.put("off", l);
        return d;
    }

    private void send(String action, CompoundTag d) { PacketDistributor.sendToServer(new MillNet.Req(action, d)); }

    private void set(String key, String value) {
        CompoundTag d = state();
        d.putString(key, value);
        st.putString(key, value);
        if (key.equals("src")) { off.clear(); d.put("off", new ListTag()); }
        send("view", d);
    }

    @Override public void tick() { if (++ticks % 20 == 0) send("view", state()); }

    /** For the test script: presses the button or row whose text starts with this. */
    public boolean press(String label) {
        for (Zone z : zones) if (z.name.startsWith(label)) { z.run.run(); return true; }
        return false;
    }

    private String cut(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("..")) + ".."; }

    /** Draws one line; what does not fit is shown in full under the mouse. */
    private void line(GuiGraphics g, String s, int x, int y, int w, int colour) {
        g.drawString(font, cut(s, w), x, y, colour, false);
        if (font.width(s) > w && mx >= x && mx < x + w && my >= y - 2 && my < y + 11) tip = s;
    }

    private void button(GuiGraphics g, int x, int y, int w, String label, boolean on, boolean live, Runnable run) {
        boolean over = live && mx >= x && mx < x + w && my >= y && my < y + 13;
        g.fill(x, y, x + w, y + 13, on ? SEL : over ? 0xFF3A465A : BTN);
        line(g, label, x + 4, y + 3, w - 6, live ? TEXT : DIM);
        if (live) zones.add(new Zone(x, y, w, 13, label, run));
    }

    /** A list of rows with the mouse wheel. */
    private void list(GuiGraphics g, String key, int x, int y, int w, int h, ListTag rows, String selected, java.util.function.Consumer<CompoundTag> run) {
        int show = h / 14, max = Math.max(0, rows.size() - show), at = Math.min(max, scroll.getOrDefault(key, 0));
        scroll.put(key, at);
        areas.put(key, new int[]{x, y, w, h, max});
        for (int i = at; i < Math.min(rows.size(), at + show); i++) {
            CompoundTag r = rows.getCompound(i);
            boolean sel = selected == null ? r.getBoolean("on") : r.getString("k").equals(selected);
            String mark = selected == null ? (r.getBoolean("on") ? "[x] " : "[  ] ") : "";
            button(g, x, y + (i - at) * 14, w - 5, mark + r.getString("n"), sel && selected != null, true, () -> run.accept(r));
        }
        if (max > 0) {
            int bar = Math.max(8, h * show / rows.size());
            g.fill(x + w - 3, y, x + w - 1, y + h, BOX);
            g.fill(x + w - 3, y + (h - bar) * at / max, x + w - 1, y + (h - bar) * at / max + bar, DIM);
        }
    }

    private int wrapped(GuiGraphics g, String head, String body, int x, int y, int w, int lines, int colour) {
        List<FormattedCharSequence> l = font.split(Component.literal(body), w);
        g.drawString(font, head, x - 24, y, DIM, false);
        for (int i = 0; i < Math.min(lines, l.size()); i++) {
            g.drawString(font, l.get(i), x, y + i * 10, colour, false);
            if (i == lines - 1 && l.size() > lines) g.drawString(font, "..more", x + w + 2, y + i * 10, DIM, false);
        }
        return y + Math.max(1, Math.min(lines, l.size())) * 10;
    }

    @Override protected void draw(GuiGraphics g, int mouseX, int mouseY, float pt) {
        fit(W, H);
        mx = mouseX; my = mouseY;
        px = (width - W) / 2; py = (height - H) / 2;
        zones.clear(); areas.clear(); tip = "";
        g.fill(px, py, px + W, py + H, BG);
        g.fill(px, py, px + W, py + 17, HEAD);
        g.drawString(font, "Mill", px + 6, py + 5, TEXT, false);
        g.drawString(font, st.getString("money"), px + 40, py + 5, GOLD, false);
        button(g, px + W - 74, py + 2, 34, "Home", false, true, TabletApps::home);
        button(g, px + W - 37, py + 2, 34, "Close", false, true, this::onClose);

        String[] steps = {"1 Send: " + st.getString("srcName"), "2 Ingots: " + st.getString("choiceName"), "3 To: " + st.getString("destName")};
        for (int i = 0; i < 3; i++) {
            final int n = i + 1;
            button(g, px + 4 + i * 131, py + 20, 129, steps[i], step == n, true, () -> step = n);
        }

        int top = py + 36;
        if (step == 1) {
            list(g, "sources", px + 4, top, 190, 70, st.getList("sources", Tag.TAG_COMPOUND), st.getString("src"), r -> set("src", r.getString("k")));
            ListTag items = st.getList("items", Tag.TAG_COMPOUND);
            list(g, "items", px + 200, top, 196, 42, items, null, r -> {
                if (!off.remove(r.getString("k"))) off.add(r.getString("k"));
                send("view", state());
            });
            if (items.isEmpty()) g.drawString(font, "No ore or raw metal here.", px + 202, top + 3, DIM, false);
            String other = st.getString("other");
            if (!other.isEmpty()) {
                g.drawString(font, "Not metal, stays where it is:", px + 200, top + 45, DIM, false);
                line(g, other, px + 200, top + 55, 196, DIM);
            }
        } else if (step == 2) {
            ListTag l = st.getList("ingots", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag r = l.getCompound(i);
                button(g, px + 4 + (i % 4) * 98, top + (i / 4) * 14, 96, r.getString("n"), r.getString("k").equals(st.getString("choice")), true, () -> set("choice", r.getString("k")));
            }
        } else {
            list(g, "dests", px + 4, top, 392, 70, st.getList("dests", Tag.TAG_COMPOUND), st.getString("dest"), r -> set("dest", r.getString("k")));
        }

        // the price
        int y = py + 112;
        g.fill(px + 4, y - 3, px + W - 4, y - 2, BTN);
        String why = st.getString("why"), say = st.getString("say");
        if (why.isEmpty()) {
            wrapped(g, "In", st.getString("in"), px + 30, y, 326, 2, TEXT);
            wrapped(g, "Out", st.getString("out"), px + 30, y + 20, 326, 2, GREEN);
            line(g, st.getString("price"), px + 6, y + 40, 390, TEXT);
            line(g, st.getString("pay"), px + 6, y + 50, 390, GOLD);
        } else line(g, why, px + 6, y + 4, 390, RED);
        boolean fee = st.getBoolean("fee");
        button(g, px + 4, py + 173, 196, (fee ? "[x] " : "[  ] ") + "Take the fee out of the ingots", false, true, () -> {
            st.putBoolean("fee", !fee);
            send("view", state());
        });
        button(g, px + 204, py + 173, 44, "Send", why.isEmpty(), why.isEmpty() && st.contains("stamp"), () -> {
            CompoundTag d = state();
            d.putLong("stamp", st.getLong("stamp"));
            st.remove("stamp");   // one press, one order
            send("send", d);
        });
        line(g, st.getString("who"), px + 252, py + 176, 144, DIM);
        if (!say.isEmpty()) line(g, say, px + 110, py + 5, 210, GOLD);   // the header has the room

        // running orders
        g.fill(px + 4, py + 189, px + W - 4, py + 190, BTN);
        ListTag orders = st.getList("orders", Tag.TAG_COMPOUND);
        int show = 3, max = Math.max(0, orders.size() - show), at = Math.min(max, scroll.getOrDefault("orders", 0));
        scroll.put("orders", at);
        areas.put("orders", new int[]{px + 4, py + 190, W - 8, 42, max});
        if (orders.isEmpty()) g.drawString(font, "No running orders.", px + 6, py + 195, DIM, false);
        for (int i = at; i < Math.min(orders.size(), at + show); i++) {
            CompoundTag o = orders.getCompound(i);
            int ry = py + 192 + (i - at) * 13, id = o.getInt("id");
            boolean stuck = o.getBoolean("stuck");
            line(g, "#" + id + " " + o.getString("t"), px + 6, ry + 3, 196, TEXT);
            line(g, o.getString("s"), px + 208, ry + 3, 80, stuck ? RED : DIM);
            button(g, px + 292, ry, 40, "To me", false, true, () -> order("me", id));
            button(g, px + 334, ry, 62, "To box (3)", false, !st.getString("dest").equals("me"), () -> order("here", id));   // the box picked in step 3
        }
        if (!tip.isEmpty()) g.renderTooltip(font, font.split(Component.literal(tip), 220), mx, my);
    }

    /** "To box (3)" points the order at the place picked in step 3. */
    private void order(String action, int id) {
        CompoundTag d = state();
        d.putInt("order", id);
        send(action, d);
    }

    @Override protected boolean click(double x, double y, int b) {
        if (b != 0) return false;
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (x >= z.x && x < z.x + z.w && y >= z.y && y < z.y + z.h) { z.run.run(); return true; }
        }
        return false;
    }

    @Override protected boolean wheel(double x, double y, double dx, double dy) {
        for (var e : areas.entrySet()) {
            int[] a = e.getValue();
            if (x >= a[0] && x < a[0] + a[2] && y >= a[1] && y < a[1] + a[3]) {
                scroll.put(e.getKey(), Math.max(0, Math.min(a[4], scroll.getOrDefault(e.getKey(), 0) - (int) Math.signum(dy))));
                return true;
            }
        }
        return false;
    }
}
