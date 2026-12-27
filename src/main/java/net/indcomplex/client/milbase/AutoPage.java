/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.milbase;

import net.indcomplex.client.airdef.AirDefClient;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.property.RealtyClient;
import net.indcomplex.economy.Money;
import net.indcomplex.milbase.Supply;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** 043, page "Automation" of the base screen: one line that says whether the launchers run by themselves, what is missing with its button, every launcher, the store. */
final class AutoPage {
    private static final String[] TABS = {"Checklist", "Launchers", "Store and restock"};
    private static final int ROW = 13, LABEL = 96;
    private final BaseScreen s;
    private final Scroll list = new Scroll();
    String tab = TABS[0];

    private record Btn(String label, boolean on, Runnable run) {}
    /** dot 0 = none; indent = starts under the text of the row above */
    private record Slot(int dot, String label, String text, int colour, List<Btn> buttons) {}
    private final List<Slot> slots = new ArrayList<>();

    AutoPage(BaseScreen s) { this.s = s; }

    private void open(String t) { tab = t; list.off = 0; s.armed = ""; s.say = ""; }

    void draw(GuiGraphics g, Font font, CompoundTag a, int x, int y, int w, int bottom, int mx, int my) {
        boolean ok = a.getBoolean("ok");
        List<String> truth = s.wrap(a.getString("truth"), w - 90);
        int h = truth.size() * 10 + 6;
        g.fill(x, y, x + w, y + h, ok ? 0xFF1C4A2B : 0xFF4A2320);
        g.renderOutline(x, y, w, h, ok ? BaseScreen.GREEN : BaseScreen.RED);
        for (int i = 0; i < truth.size(); i++) g.drawString(font, truth.get(i), x + 6, y + 4 + i * 10, BaseScreen.TXT, false);
        s.button(g, x + w - 76, y + 2, 72, "Back to map", true, mx, my, () -> { s.auto = false; s.armed = ""; s.say = ""; });
        y += h + 4;
        int bx = x;
        for (String t : TABS) {
            int tw = font.width(t) + 12;
            boolean on = t.equals(tab);
            s.button(g, bx, y, tw, t, true, mx, my, () -> open(t));
            if (on) g.fill(bx, y + 11, bx + tw, y + 12, BaseScreen.GOLD);
            bx += tw + 3;
        }
        y += 17;
        slots.clear();
        if (tab.equals(TABS[1])) guns(a, w); else if (tab.equals(TABS[2])) supply(a.getCompound("supply"), w); else check(a, w);
        int rows = Math.max(1, (bottom - y) / ROW), from = list.set(slots.size(), rows);
        for (int i = from; i < Math.min(slots.size(), from + rows); i++) {
            Slot q = slots.get(i);
            int ry = y + (i - from) * ROW, right = x + w - 6;
            if (q.dot != 0) g.fill(x + 2, ry + 3, x + 8, ry + 9, q.dot);
            if (!q.label.isEmpty()) g.drawString(font, q.label, x + 12, ry + 2, BaseScreen.TXT, false);
            g.drawString(font, q.text, x + 12 + LABEL, ry + 2, q.colour, false);
            for (int k = q.buttons.size() - 1; k >= 0; k--) {
                Btn b = q.buttons.get(k);
                int bw = font.width(b.label) + 10;
                right -= bw;
                s.button(g, right, ry, bw, b.label, true, mx, my, b.run);
                if (!b.on) g.fill(right + 1, ry + 1, right + bw - 1, ry + 11, 0x90151A20);
                right -= 3;
            }
        }
        list.bar(g, x + w - 3, y, rows * ROW);
    }
    void wheel(double dy) { list.wheel(dy, 2); }

    private void no(String why) { s.say = why; s.sayOk = false; }
    /** A row, on more lines where the text is longer than the space beside its buttons. */
    private void add(int dot, String label, String text, int colour, int w, Btn... b) {
        int bw = 0;
        for (Btn q : b) bw += s.width(q.label) + 13;
        List<String> t = s.wrap(text, w - 12 - LABEL - 10 - bw);
        for (int i = 0; i < Math.max(1, t.size()); i++) slots.add(new Slot(i == 0 ? dot : 0, i == 0 ? label : "", t.isEmpty() ? "" : t.get(i), colour, i == 0 ? List.of(b) : List.of()));
    }
    /** Acts on the second press, with the price on the button. */
    private Btn pay(String verb, String key, long price, Runnable run) {
        String full = "auto" + key + price;
        if (s.money() < price) return new Btn("Needs " + Money.fmt(price), false, () -> no("Not enough money: it costs " + Money.fmt(price) + " and you have " + Money.fmt(s.money()) + "."));
        boolean again = s.armed.equals(full);
        return new Btn((again ? "Press again: " : verb + " ") + Money.fmt(price), true, () -> { if (!s.armed.equals(full)) { s.armed = full; return; } s.armed = ""; run.run(); });
    }

    // ------------------------------------------------------------------ checklist
    private void check(CompoundTag a, int w) {
        for (Tag t : a.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            boolean ok = r.getBoolean("ok");
            String act = r.getString("act"), fix = r.getString("fix");
            long price = r.getLong("price");
            Btn b = fix.isEmpty() ? null : price > 0 ? pay(fix, act, price, () -> go(a, act, price)) : new Btn(fix, true, () -> go(a, act, 0));
            int c = ok ? BaseScreen.GREEN : BaseScreen.RED;
            if (b == null) add(c, r.getString("label"), r.getString("text"), BaseScreen.DIM, w); else add(c, r.getString("label"), r.getString("text"), BaseScreen.TXT, w, b);
        }
    }
    private static void app(String id) { TabletApps.App a = TabletApps.get(id); if (a != null) a.open().run(); }
    private void go(CompoundTag a, String act, long price) {
        CompoundTag d = s.data();
        switch (act) {
            case "go.build" -> app("builders");
            case "go.power" -> app("power");
            case "go.spots" -> AirDefClient.openSpots(s.claim());
            case "go.way" -> { RealtyClient.setWaypoint(BlockPos.of(a.getLong("way")), "Launcher"); s.say = "The arrow at the top of your screen points to the launcher. It wakes up when you are near."; s.sayOk = true; }
            case "go.crew" -> { s.auto = false; s.page("Crew"); }
            case "go.supply" -> open(TABS[2]);
            case "auto.store" -> { d.putLong("price", price); s.send("auto.store", d); }
            default -> {
                if (act.startsWith("hire.")) { d.putString("role", act.substring(5)); s.send("crew.hire", d); }
                else s.send(act, d);
            }
        }
    }

    // ------------------------------------------------------------------ launchers
    private void guns(CompoundTag a, int w) {
        for (Tag t : a.getList("guns", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            boolean ok = r.getBoolean("ok");
            add(ok ? BaseScreen.GREEN : BaseScreen.RED, r.getString("name"), "Loaded " + r.getInt("rounds") + " / " + r.getInt("max") + " " + r.getString("item") + "s, in store " + r.getInt("store"), BaseScreen.TXT, w);
            add(0, "", r.getString("who"), ok ? BaseScreen.DIM : BaseScreen.RED, w);
        }
        if (slots.isEmpty()) add(0, "", "No launcher on this site.", BaseScreen.DIM, w, new Btn("Buy", true, () -> go(a, "go.spots", 0)));
    }

    // ------------------------------------------------------------------ store and restock
    private void set(CompoundTag sup, String action, java.util.function.Consumer<CompoundTag> with) {
        if (!sup.getString("no").isEmpty() && !action.equals("auto.pay") && !(action.equals("auto.on") && sup.getBoolean("on"))) { no(sup.getString("no")); return; }
        CompoundTag d = s.data();
        with.accept(d);
        s.send(action, d);
    }
    private Btn step(CompoundTag sup, String sign, boolean on, String why, String action, java.util.function.Consumer<CompoundTag> with) {
        return new Btn(sign, on, () -> { if (on) set(sup, action, with); else no(why); });
    }
    private void supply(CompoundTag sup, int w) {
        boolean on = sup.getBoolean("on");
        String note = sup.getString("note");
        long first = sup.getLong("first");
        String full = "autoon" + first;
        boolean again = !on && s.armed.equals(full);
        add(on && note.isEmpty() ? BaseScreen.GREEN : BaseScreen.RED, "Restock", on ? note.isEmpty() ? "On" : note : "Off: the store is not refilled", on && !note.isEmpty() ? BaseScreen.RED : BaseScreen.TXT, w,
                new Btn(on ? "Switch off" : again ? "Press again: " + (first > 0 ? "up to " + Money.fmt(first) + " now" : "switch on") : "Switch on", true, () -> {
                    if (!on && !again && sup.getString("no").isEmpty()) { s.armed = full; return; }
                    s.armed = "";
                    set(sup, "auto.on", d -> d.putBoolean("on", !on));
                }));
        if (!on) add(0, "", (first > 0 ? "Switched on it orders for up to " + Money.fmt(first) + " at once, less what you have elsewhere. " : "Nothing has to be ordered now. ") + "Later at most the daily limit.", BaseScreen.DIM, w);
        int k = 0;
        for (Tag t : sup.getList("kinds", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) t;
            int keep = x.getInt("keep"), kind = k++, way = x.getInt("way");
            add(0, "Keep in store", keep + " " + x.getString("name") + (keep == 1 ? "" : "s"), BaseScreen.TXT, w,
                    step(sup, "-", keep > 0, "None are kept already.", "auto.keep", d -> { d.putInt("kind", kind); d.putInt("n", keep - 1); }),
                    step(sup, "+", keep < Supply.MAX_KEEP, Supply.MAX_KEEP + " is the most.", "auto.keep", d -> { d.putInt("kind", kind); d.putInt("n", keep + 1); }));
            add(0, "", (x.getString("feeds").isEmpty() ? "No launcher here uses them. " : "For " + x.getString("feeds") + ". ") + x.getInt("have") + " there now" + (way > 0 ? x.getBoolean("full") ? ", " + way + " wait: no room in the store" : ", " + way + " arrive in " + x.getInt("in") + " s" : "") + (x.getLong("each") > 0 ? ", " + Money.fmt(x.getLong("each")) + " each to buy" : ", not for sale"), BaseScreen.DIM, w);
        }
        var acc = sup.getList("accounts", Tag.TAG_COMPOUND);
        int at = -1;
        for (int i = 0; i < acc.size(); i++) if (acc.getCompound(i).getString("biz").equals(sup.getString("biz"))) at = i;
        String next = acc.isEmpty() ? "" : acc.getCompound((at + 1) % acc.size()).getString("biz");
        boolean more = acc.size() > 1 || sup.getBoolean("other");
        add(0, "Pays with", sup.getString("account") + (sup.contains("money") ? ", has " + Money.fmt(sup.getLong("money")) : ""), BaseScreen.TXT, w,
                new Btn("Change", more, () -> { if (more) set(sup, "auto.pay", d -> d.putString("biz", next)); else no("You have no other account. A company of yours would show here."); }));
        long limit = sup.getLong("limit");
        long up = limit, down = limit;
        for (long l : Supply.LIMITS) { if (l < limit) down = l; if (l > limit) { up = l; break; } }
        long less = down, higher = up;
        add(0, "Daily limit", Money.fmt(limit) + ", spent today " + Money.fmt(sup.getLong("spent")), BaseScreen.TXT, w,
                step(sup, "-", less < limit, "That is the lowest limit.", "auto.limit", d -> d.putLong("n", less)),
                step(sup, "+", higher > limit, "That is the highest limit.", "auto.limit", d -> d.putLong("n", higher)));
        add(0, "How it works", "First your own missiles, from your loaded machines, racks and warehouses. Then it buys the rest. All arrive at the store after 40 seconds.", BaseScreen.DIM, w);
        add(0, "When you leave", "Loaders work as long as somebody is near the launchers. Buying and wages wait until you are online.", BaseScreen.DIM, w);
    }
}
