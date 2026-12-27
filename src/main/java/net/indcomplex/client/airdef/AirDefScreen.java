/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.airdef;

import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirMap;
import net.indcomplex.airdef.AirSpots;
import net.indcomplex.airdef.AirTypes;
import net.indcomplex.airdef.AirTypes.Contact;
import net.indcomplex.airdef.AirTypes.Mode;
import net.indcomplex.airdef.AirTypes.Side;
import net.indcomplex.airdef.AirTypes.State;
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.airdef.AirTypes.View;
import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.economy.Money;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

final class AirDefScreen extends FitScreen {
    private static final int W = 380, H = 236, SX = 6, SY = 20, SW = 172, SH = 138, PX = 184, PW = 190, PH = 172;
    private static final int[] COLOR = {0xFF4ADE80, 0xFFE5E7EB, 0xFFFACC15, 0xFFF87171, 0xFFFF3B3B};
    private static final String[] SIGN = {"^", "o", "?", "x", "!"}, SIDE = {"friend", "civil", "not known", "enemy", "missile"};
    private static final int[] RANGES = {100, 200, 400, 700, 1000, 2000};

    private final BlockPos station;
    private final BuyUi ui = new BuyUi();
    private CompoundTag st = new CompoundTag();
    private List<View> units = List.of();
    private List<Contact> contacts = List.of();
    private int tick, range = 2, scroll, target = Integer.MIN_VALUE, rounds = 1;
    private long launcher, turning;
    /** the box over the page: "", reload, friends */
    private String box = "", hint = "";
    private int hintUntil;
    private EditBox name;

    AirDefScreen(BlockPos station) { super(Component.literal("Air defense")); this.station = station; }

    void apply(CompoundTag t) {
        String said = t.getString("say");
        if (!said.isEmpty()) { hint = ""; hintUntil = 0; }
        else if (tick < sayUntil) t.putString("say", st.getString("say"));   // the next look a second later must not wipe an answer away
        if (!said.isEmpty()) sayUntil = tick + 120;
        st = t;
        List<View> u = new ArrayList<>(); List<Contact> c = new ArrayList<>();
        for (Tag x : t.getList("units", Tag.TAG_COMPOUND)) u.add(View.load((CompoundTag) x));
        for (Tag x : t.getList("contacts", Tag.TAG_COMPOUND)) c.add(Contact.load((CompoundTag) x));
        units = u; contacts = c;
        ui.answered();
    }
    private int sayUntil;

    private void send(String action, Object... kv) {
        CompoundTag t = new CompoundTag();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            String k = (String) kv[i];
            if (kv[i + 1] instanceof Long l) t.putLong(k, l);
            else if (kv[i + 1] instanceof Integer n) t.putInt(k, n);
            else if (kv[i + 1] instanceof Float f) t.putFloat(k, f);
            else if (kv[i + 1] instanceof Boolean b) t.putBoolean(k, b);
            else t.putString(k, String.valueOf(kv[i + 1]));
        }
        AirDefClient.send(station, action, t);
    }
    private void hint(String s) { hint = s; hintUntil = tick + 100; }

    @Override protected void init() {
        fit(W, H);
        name = new EditBox(font, 0, 0, 120, 14, Component.literal("Player name"));
        name.setMaxLength(16);
        name.setHint(Component.literal("Player name"));
        addWidget(name);
        name.visible = false;
    }
    @Override public void tick() { if (++tick % 20 == 0) send("look"); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { if (box.isEmpty() && turning == 0) super.onClose(); else { shut(); turning = 0; } }
    private void shut() { box = ""; if (name != null) { name.visible = false; name.setFocused(false); } }

    private View unit(long pos) { for (View v : units) if (v.pos() == pos) return v; return null; }
    private Contact target() { for (Contact c : contacts) if (c.entity() == target) return c; return null; }
    private BlockPos me() { CompoundTag m = st.getCompound("me"); return m.contains("x") ? new BlockPos((int) m.getDouble("x"), 0, (int) m.getDouble("z")) : station; }
    private boolean old(Contact c) { return st.getLong("now") - c.seen() > 2 * AirDef.SWEEP_TICKS; }
    private long each(View v) { CompoundTag r = st.getCompound("reloadEach"); return r.getLong(v.unit().name()); }

    /** The picked launcher, or the nearest one that could reach the target. */
    private View shooter() {
        View v = unit(launcher);
        if (v != null) return v;
        Contact c = target();
        View best = null;
        double score = Double.MAX_VALUE;
        for (View u : units) if (!u.unit().radar()) {
            double d = (c == null ? 0 : dist(u, c)) + (u.state() == State.READY ? 0 : 100000);
            if (d < score) { score = d; best = u; }
        }
        return best;
    }
    private static double dist(View u, Contact c) { BlockPos p = BlockPos.of(u.pos()); return Math.hypot(p.getX() - c.x(), p.getZ() - c.z()); }

    private String cannot(Contact c, View v) {
        if (v == null) return "You have no launcher yet. Press Buy spots to get one.";
        if (c == null) return "Click something on the radar picture first.";
        String n = AirSpots.label(units, v);
        if (c.side() == Side.FRIEND) return "That is a friend. Friends can never be fired at.";
        if (c.side() == Side.CIVIL) return "That is a civil aircraft. It can never be fired at.";
        if (old(c)) return "No radar sees it right now. This is only where it was last.";
        switch (v.state()) {
            case ASLEEP -> { return n + " is asleep: nobody is near it. Somebody has to be there."; }
            case OFF -> { return n + " is switched off."; }
            case NO_POWER -> { return n + " has no power."; }
            case NO_RADAR -> { return n + (v.unit() == Unit.STOLB ? " has no working Stolb radar within " + AirDef.STOLB_LINK + " blocks." : " has no working radar. It needs an Array Radar within " + AirDef.BATTERY_LINK + " blocks or a Radar Station within " + net.indcomplex.airdef.RadarStation.LINK + "."); }
            case EMPTY -> { return n + " is empty. Press Reload first."; }
            case COOLING -> { return n + " needs a moment before the next round."; }
            default -> { if (v.rounds() == 0) return n + " is empty. Press Reload first."; }
        }
        double d = dist(v, c);
        int far = AirMap.reach(v), near = v.unit() == Unit.STOLB ? AirDef.STOLB_MIN : v.unit() == Unit.BATTERY ? AirDef.BATTERY_MIN : AirDef.SAM_MIN;
        if (d > far) return "Too far for " + n + ": " + (int) d + " blocks. It reaches " + far + ".";
        if (d < near) return "Too close for " + n + ". It needs " + near + " blocks.";
        View r = unit(v.radar());
        if (r != null && !Float.isNaN(r.half()) && r.state() == State.READY && !(v.unit() == Unit.SAM && d <= AirDef.SAM_RANGE)) {
            BlockPos at = BlockPos.of(r.pos());
            int half = r.unit() == Unit.STOLB_RADAR ? AirDef.STOLB_HALF_SECTOR : AirDef.ARRAY_HALF_SECTOR;
            double to = Math.toDegrees(Math.atan2(at.getX() - c.x(), c.z() - at.getZ()));
            if (Math.abs(net.minecraft.util.Mth.wrapDegrees(to - r.facing())) > r.half() + 2) return "It is outside the sector " + AirSpots.label(units, r) + (r.unit().arrayLike() ? " looks at. Press Turn there and click toward it." : " looks at. A radar station cannot be turned.");
        }
        return "";
    }

    // ------------------------------------------------------------------ drawing
    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        int x = (width - W) / 2, y = (height - H) / 2;
        boolean ask = ask(), over = !box.isEmpty() || ask;
        int ax = over ? -1000 : mx, ay = over ? -1000 : my;   // nothing under a box lights up
        ui.frame();
        g.fill(x, y, x + W, y + H, BuyUi.BG); g.renderOutline(x, y, W, H, BuyUi.EDGE);
        String title = st.getString("name");
        g.drawString(font, BuyUi.cut(font, "AIR DEFENSE  " + title, 119), x + 6, y + 6, BuyUi.ACC, false);
        boolean alarm = st.getBoolean("alarm"), boss = st.getBoolean("boss");
        boolean base = !st.getString("site").isEmpty();
        ui.button(g, font, x + 127, y + 3, 32, 14, "Base", true, base ? BuyUi.TXT : BuyUi.DIM, ax, ay, () -> { if (base) net.indcomplex.client.milbase.BaseClient.open(st.getString("site")); else hint("There is no base page for this land."); });
        ui.button(g, font, x + 161, y + 3, 60, 14, "Automation", true, base ? BuyUi.TXT : BuyUi.DIM, ax, ay, () -> { if (base) net.indcomplex.client.milbase.BaseClient.openAuto(st.getString("site")); else hint("There is no base page for this land."); });
        ui.button(g, font, x + 223, y + 3, 56, 14, alarm ? "Alarm: on" : "Alarm: off", true, alarm ? BuyUi.GOOD : BuyUi.DIM, ax, ay, () -> send("alarm", "on", !alarm));
        ui.button(g, font, x + 281, y + 3, 74, 14, "Buy spots", true, BuyUi.TXT, ax, ay, () -> { if (boss) AirDefClient.openSpotsAt(station); else hint("Only the land's owner or a company partner may buy air defense."); });
        ui.button(g, font, x + W - 22, y + 3, 16, 14, "x", true, BuyUi.TXT, ax, ay, () -> { shut(); turning = 0; onClose(); });
        scope(g, x + SX, y + SY);
        under(g, x + SX, y + SY + SH + 3, ax, ay);
        list(g, x + PX, y + SY, ax, ay);
        fire(g, x, y + 195, ax, ay);
        if (over) {
            ui.frame();   // the page under the box cannot be pressed
            g.pose().pushPose(); g.pose().translate(0, 0, 200);
            g.fill(x, y, x + W, y + H, 0xA0000000);
            if (ask) askBox(g, x + 70, y + 70, mx, my);
            else switch (box) {
                case "reload" -> reloadBox(g, x + 70, y + 54, mx, my);
                case "friends" -> friendsBox(g, x + 70, y + 40, mx, my, pt);
                default -> {}
            }
            g.pose().popPose();
        }
    }

    private int px, py;           // middle of the radar picture
    private double scale;
    private void scope(GuiGraphics g, int x, int y) {
        px = x + SW / 2; py = y + SH / 2;
        int r = RANGES[range];
        scale = (SH / 2.0 - 4) / r;
        g.fill(x, y, x + SW, y + SH, 0xFF05100C); g.renderOutline(x, y, SW, SH, BuyUi.EDGE);
        clip(g, x + 1, y + 1, x + SW - 1, y + SH - 1);
        BlockPos me = me();
        for (int i = 1; i <= 2; i++) ring(g, px, py, r * i / 2.0 * scale, 0, Float.NaN, 0xFF14422E);
        g.fill(px, y, px + 1, y + SH, 0xFF0E2C1F); g.fill(x, py, x + SW, py + 1, 0xFF0E2C1F);
        for (View v : units) {
            BlockPos p = BlockPos.of(v.pos());
            double vx = px + (p.getX() - me.getX()) * scale, vz = py + (p.getZ() - me.getZ()) * scale;
            boolean on = v.state() == State.READY || v.state() == State.RELOADING || v.state() == State.COOLING;
            if (v.unit().radar()) ring(g, vx, vz, AirMap.reach(v) * scale, v.facing(), v.half(), on ? 0xFF2A8F63 : 0xFF39443F);
            else if (v.pos() == launcher) ring(g, vx, vz, AirMap.reach(v) * scale, 0, Float.NaN, 0xFF8A5A24);
            int col = !on ? 0xFF6B7280 : v.unit().radar() ? 0xFF38BDF8 : 0xFFFB923C;
            g.fill((int) vx - 2, (int) vz - 2, (int) vx + 2, (int) vz + 2, col);
        }
        for (Contact c : contacts) {
            int cx = (int) (px + (c.x() - me.getX()) * scale), cz = (int) (py + (c.z() - me.getZ()) * scale), s = c.side().ordinal();
            boolean gone = old(c);
            if (c.side() == Side.MISSILE && !gone && System.currentTimeMillis() / 300 % 2 == 0) continue;
            int col = gone ? COLOR[s] & 0x00FFFFFF | 0x80000000 : COLOR[s];
            if (gone) g.renderOutline(cx - 4, cz - 4, 9, 9, col);
            g.drawString(font, SIGN[s], cx - font.width(SIGN[s]) / 2, cz - 4, col, false);
            if (c.entity() == target) g.renderOutline(cx - 6, cz - 6, 13, 13, 0xFFFFFFFF);
        }
        g.drawString(font, "N", px - 2, y + 3, 0xFF6FA58A, false);
        g.disableScissor();
        if (turning != 0) BuyUi.text(g, font, "Click where the radar should look.", x + 4, y + SH - 22, SW - 8, 2, BuyUi.WARN);
    }
    /** A circle of dots, or for a radar that looks one way its slice. */
    private static void ring(GuiGraphics g, double x, double y, double r, float yaw, float half, int color) {
        boolean all = Float.isNaN(half) || Float.isNaN(yaw);
        double from = all ? 0 : yaw - half, span = all ? 360 : 2 * half;
        int n = (int) Math.max(12, Math.min(240, r * Math.toRadians(span) / 2));
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(from + span * i / n);
            dot(g, x - Math.sin(a) * r, y + Math.cos(a) * r, color);
        }
        if (all) return;
        for (int e = 0; e < 2; e++) {
            double a = Math.toRadians(from + span * e);
            for (double d = 0; d < Math.min(r, 400); d += 2) dot(g, x - Math.sin(a) * d, y + Math.cos(a) * d, color);
        }
    }
    private static void dot(GuiGraphics g, double x, double y, int color) { int a = (int) Math.floor(x), b = (int) Math.floor(y); g.fill(a, b, a + 1, b + 1, color); }

    private void under(GuiGraphics g, int x, int y, int mx, int my) {
        ui.button(g, font, x, y, 16, 13, "-", range < RANGES.length - 1, BuyUi.TXT, mx, my, () -> range++);
        ui.button(g, font, x + 18, y, 16, 13, "+", range > 0, BuyUi.TXT, mx, my, () -> range--);
        g.drawString(font, RANGES[range] + " blocks", x + 39, y + 3, BuyUi.DIM, false);
        ui.button(g, font, x + SW - 60, y, 60, 13, "Friends", true, BuyUi.TXT, mx, my, () -> box = "friends");
        int at = x;
        for (int i = 0; i < 5; i++) {
            if (i == 3) { at = x; y += 10; }
            g.drawString(font, SIGN[i] + " " + SIDE[i], at, y + 16, COLOR[i], false);
            at += font.width(SIGN[i] + " " + SIDE[i]) + 10;
        }
        g.drawString(font, "box = lost", at, y + 16, BuyUi.DIM, false);
    }

    private static int tint(State s) { return switch (s) { case READY -> BuyUi.GOOD; case RELOADING, COOLING -> BuyUi.WARN; case OFF, ASLEEP -> BuyUi.DIM; default -> BuyUi.BAD; }; }
    private String word(View v) {
        if (v.state() == State.ASLEEP) return "Asleep, seen " + Math.max(0, (st.getLong("now") - v.checked()) / 1200) + " min ago";
        if (v.state() == State.COOLING) return "Next round soon";
        return v.unit().radar() && v.state() == State.READY ? "Working" : AirMap.word(v.state());
    }

    private void list(GuiGraphics g, int x, int y, int mx, int my) {
        g.fill(x, y, x + PW, y + PH, BuyUi.PANEL);
        if (units.isEmpty()) {
            g.drawString(font, "You have no radar yet", x + 6, y + 6, BuyUi.TXT, false);
            int h = BuyUi.text(g, font, "1. Buy a radar. It finds aircraft and missiles.", x + 6, y + 22, PW - 12, 2, BuyUi.DIM);
            h += BuyUi.text(g, font, "2. Buy a launcher. It can shoot at what a radar sees.", x + 6, y + 26 + h, PW - 12, 2, BuyUi.DIM);
            BuyUi.text(g, font, "3. Come back here to load it and to choose when it fires.", x + 6, y + 30 + h, PW - 12, 2, BuyUi.DIM);
            boolean boss = st.getBoolean("boss");
            ui.button(g, font, x + 6, y + 100, PW - 12, 18, "Buy spots", boss, BuyUi.TXT, mx, my, () -> AirDefClient.openSpotsAt(station));
            if (!boss) BuyUi.text(g, font, "Only the land's owner or a company partner may buy.", x + 6, y + 122, PW - 12, 2, BuyUi.DIM);
            return;
        }
        int total = 24 + units.size() * 27;
        scroll = Math.max(0, Math.min(scroll, total - PH));
        ui.clip(y, y + PH);
        clip(g, x, y, x + PW, y + PH);
        int at = y - scroll + 2;
        for (int kind = 0; kind < 2; kind++) {
            boolean radars = kind == 0;
            long n = units.stream().filter(v -> v.unit().radar() == radars).count();
            g.drawString(font, radars ? "RADARS" : "LAUNCHERS", x + 4, at + 1, BuyUi.ACC, false);
            if (n == 0) g.drawString(font, "none yet", x + 70, at + 1, BuyUi.DIM, false);
            at += 11;
            for (View v : units) if (v.unit().radar() == radars) { row(g, v, x, at, mx, my); at += 27; }
        }
        g.disableScissor();
        ui.unclip();
        if (total > PH) { int bar = PH * PH / total, by = y + (PH - bar) * scroll / (total - PH); g.fill(x + PW - 2, by, x + PW, by + bar, BuyUi.EDGE); }
    }

    private void row(GuiGraphics g, View v, int x, int y, int mx, int my) {
        boolean radar = v.unit().radar(), mine = v.pos() == launcher;
        if (!radar) ui.button(g, font, x + 1, y - 1, PW - 4, 12, "", true, BuyUi.TXT, -1000, -1000, () -> launcher = mine ? 0 : v.pos());   // the name line picks the launcher; painted over below
        g.fill(x + 1, y - 1, x + PW - 3, y + 25, mine ? 0xFF23303F : BuyUi.PANEL);
        String state = word(v);
        g.drawString(font, state, x + PW - 6 - font.width(state), y + 1, tint(v.state()), false);
        g.drawString(font, BuyUi.cut(font, AirSpots.label(units, v) + (radar ? "" : "  " + v.rounds() + "/" + v.max()), PW - 14 - font.width(state)), x + 4, y + 1, BuyUi.TXT, false);
        int b = y + 11;
        if (radar) {
            boolean off = v.state() == State.OFF;
            ui.button(g, font, x + 4, b, 60, 12, off ? "Switch on" : "Switch off", true, BuyUi.TXT, mx, my, () -> send("off", "p", v.pos(), "off", !off));
            if (v.unit().arrayLike()) ui.button(g, font, x + 67, b, 40, 12, turning == v.pos() ? "Stop" : "Turn", true, BuyUi.TXT, mx, my, () -> turning = turning == v.pos() ? 0 : v.pos());
            return;
        }
        int[] w = {28, 40, 54};
        String[] say = {"Hold", "Ask me", "Automatic"};
        int at = x + 4;
        for (Mode m : Mode.values()) {
            boolean now = v.mode() == m, boss = m != Mode.AUTO || st.getBoolean("boss"), may = boss && (m != Mode.AUTO || now || st.getBoolean("crew"));
            int tone = m == Mode.AUTO && !st.getBoolean("crew") ? BuyUi.WARN : BuyUi.GOOD;   // chosen, but it only asks: the crew is not at work
            ui.button(g, font, at, b, w[m.ordinal()], 12, say[m.ordinal()], true, now ? tone : may ? BuyUi.TXT : BuyUi.DIM, mx, my,
                    () -> { launcher = v.pos(); if (may) send("mode", "p", v.pos(), "m", m.ordinal()); else hint(boss ? "Automatic needs a hired crew at work here. " + st.getString("crewWhy") + " Press Automation to hire one." : "Only the land's owner or a company partner may choose Automatic."); });
            if (now) g.fill(at, b + 11, at + w[m.ordinal()], b + 12, tone);
            at += w[m.ordinal()] + 2;
        }
        ui.button(g, font, at, b, 46, 12, v.queued() > 0 ? "+" + v.queued() + "..." : "Reload", true, BuyUi.TXT, mx, my, () -> { launcher = v.pos(); rounds = 1; box = "reload"; });
    }

    private String warn() {
        Tag w = st.get("warn");
        if (w == null) return "";
        CompoundTag q = (CompoundTag) w;
        View v = unit(q.getLong("p"));
        return (v == null ? "A launcher" : AirSpots.label(units, v)) + " fires in " + Math.max(0, (q.getLong("until") - st.getLong("now") + 19) / 20) + " s if " + (q.getString("pilot").isEmpty() ? "the pilot" : q.getString("pilot")) + " does not turn away. Press Hold to call it off.";
    }

    private void fire(GuiGraphics g, int x, int y, int mx, int my) {
        Contact c = target();
        View v = shooter();
        String no = cannot(c, v);
        BlockPos me = me();
        String what = c == null ? "Click something on the radar picture to pick it." : c.name() + ", " + SIDE[c.side().ordinal()] + ", " + (int) Math.hypot(c.x() - me.getX(), c.z() - me.getZ()) + " blocks, height " + (int) c.y();
        g.drawString(font, BuyUi.cut(font, what, 252), x + 6, y + 4, c == null ? BuyUi.DIM : COLOR[c.side().ordinal()], false);
        ui.button(g, font, x + W - 116, y, 110, 16, v == null ? "FIRE" : "FIRE " + AirSpots.label(units, v), true, no.isEmpty() ? 0xFFFF6B5E : 0xFF6C7480, mx, my, () -> {
            if (!no.isEmpty()) hint(no);
            else send("fire", "p", v.pos(), "e", c.entity(), "sure", false);
        });
        String say = tick < hintUntil ? hint : st.getString("say"), warn = warn();
        if (!say.isEmpty()) BuyUi.text(g, font, say, x + 6, y + 20, W - 12, 2, tick < hintUntil ? BuyUi.WARN : BuyUi.TXT);
        else if (!warn.isEmpty()) BuyUi.text(g, font, warn, x + 6, y + 20, W - 12, 2, BuyUi.BAD);
        else BuyUi.text(g, font, c != null && !no.isEmpty() ? no : "Hold: fires only when you press FIRE. Ask me: asks before each shot. Automatic: fires at enemies and missiles by itself, needs a hired crew.", x + 6, y + 20, W - 12, 2, BuyUi.DIM);
    }

    // ------------------------------------------------------------------ boxes
    private void panel(GuiGraphics g, int x, int y, int h, String title) {
        g.fill(x, y, x + 240, y + h, BuyUi.PANEL); g.renderOutline(x, y, 240, h, BuyUi.ACC);
        g.drawString(font, BuyUi.cut(font, title, 210), x + 8, y + 7, BuyUi.TXT, false);
    }
    private long answered;
    private boolean ask() {
        CompoundTag a = st.getCompound("ask");
        return a.contains("p") && a.getLong("until") > st.getLong("now") && answered != a.getLong("until");
    }
    private void askBox(GuiGraphics g, int x, int y, int mx, int my) {
        CompoundTag a = st.getCompound("ask");
        long p = a.getLong("p"), until = a.getLong("until");
        int e = a.getInt("e");
        View v = unit(p);
        Contact c = null;
        for (Contact o : contacts) if (o.entity() == e) c = o;
        if (a.getBoolean("sure")) {
            String pilot = a.getString("pilot");
            panel(g, x, y, 92, "Fire at " + (c == null ? "it" : c.name()) + "?");
            BuyUi.text(g, font, pilot.isEmpty() ? "It is not known as an enemy. Nobody is aboard." : pilot + " is flying it and is not your enemy. Firing at people is a crime. The pilot is warned and has 10 seconds to turn away.", x + 8, y + 20, 224, 4, BuyUi.WARN);
            ui.button(g, font, x + 8, y + 70, 108, 16, "Yes, fire", true, 0xFFFF6B5E, mx, my, () -> { answered = until; send("fire", "p", p, "e", e, "sure", true); });
            ui.button(g, font, x + 124, y + 70, 108, 16, "No", true, BuyUi.TXT, mx, my, () -> { answered = until; send("answer", "p", p, "e", e, "yes", false); });
            return;
        }
        panel(g, x, y, 78, (v == null ? "A launcher" : AirSpots.label(units, v)) + " asks: fire?");
        String what = c == null ? "The target is not on the radar any more." : c.name() + ", " + SIDE[c.side().ordinal()] + (v == null ? "" : ", " + (int) dist(v, c) + " blocks away");
        BuyUi.text(g, font, what, x + 8, y + 22, 224, 2, BuyUi.WARN);
        g.drawString(font, "No answer in " + Math.max(0, (until - st.getLong("now")) / 20) + " s = no shot", x + 8, y + 42, BuyUi.DIM, false);
        ui.button(g, font, x + 8, y + 56, 108, 16, "Yes, fire", true, 0xFFFF6B5E, mx, my, () -> { answered = until; send("answer", "p", p, "e", e, "yes", true); });
        ui.button(g, font, x + 124, y + 56, 108, 16, "No", true, BuyUi.TXT, mx, my, () -> { answered = until; send("answer", "p", p, "e", e, "yes", false); });
    }
    private void reloadBox(GuiGraphics g, int x, int y, int mx, int my) {
        View v = unit(launcher);
        if (v == null || v.unit().radar()) { shut(); return; }
        panel(g, x, y, 128, "Reload " + AirSpots.label(units, v) + ": " + v.rounds() + " of " + v.max() + " loaded");
        ui.button(g, font, x + 220, y + 4, 14, 13, "x", true, BuyUi.TXT, mx, my, this::shut);
        String round = v.unit().longRange() ? "Interceptor Missile" : "small missile (shoulder-fired kind)";
        int room = Math.max(0, v.max() - v.rounds() - v.queued());
        BuyUi.text(g, font, "Takes the " + round + ". One goes in every 10 seconds.", x + 8, y + 20, 224, 2, BuyUi.DIM);
        rounds = Math.max(1, Math.min(rounds, Math.max(1, room)));
        ui.button(g, font, x + 8, y + 42, 16, 14, "-", rounds > 1, BuyUi.TXT, mx, my, () -> { rounds--; ui.forget(); });
        ui.button(g, font, x + 48, y + 42, 16, 14, "+", rounds < room, BuyUi.TXT, mx, my, () -> { rounds++; ui.forget(); });
        String n = String.valueOf(rounds);
        g.drawString(font, n, x + 36 - font.width(n) / 2, y + 45, BuyUi.TXT, false);
        long each = each(v), cost = each * rounds;
        ui.buy(g, font, x + 70, y + 42, 162, 14, room == 0 ? "It is full" : each <= 0 ? "Not for sale" : "Buy for " + Money.fmt(cost), "reload" + v.pos() + "x" + rounds, cost, room > 0 && each > 0, mx, my,
                () -> { send("reload", "p", v.pos(), "n", rounds, "own", false); shut(); });
        ui.button(g, font, x + 8, y + 60, 224, 14, "Use " + rounds + " from my inventory", room > 0, BuyUi.TXT, mx, my, () -> { send("reload", "p", v.pos(), "n", rounds, "own", true); shut(); });
        ui.button(g, font, x + 8, y + 78, 224, 14, v.queued() > 0 ? "Stop: " + v.queued() + " still to come, money back" : "Nothing is being loaded", v.queued() > 0, BuyUi.TXT, mx, my, () -> { send("stop", "p", v.pos()); shut(); });
        // which radar it listens to: 0 = it picks one itself
        List<Long> radars = new ArrayList<>(List.of(0L));
        for (View u : units) {
            boolean ok = (v.unit() == Unit.STOLB && u.unit() == Unit.STOLB_RADAR)
                    || (v.unit() == Unit.BATTERY && (u.unit() == Unit.ARRAY || u.unit() == Unit.STATION))
                    || (v.unit() == Unit.SAM && u.unit().radar());
            if (ok) radars.add(u.pos());
        }
        View r = unit(v.radar());
        ui.button(g, font, x + 8, y + 104, 224, 14, "Radar: " + (r == null ? "none" : AirSpots.label(units, r)) + (radars.size() > 1 ? " (press for the next)" : ""), radars.size() > 1, BuyUi.TXT, mx, my,
                () -> send("link", "p", v.pos(), "r", radars.get((radars.indexOf(v.radar()) + 1) % radars.size())));
    }
    private void friendsBox(GuiGraphics g, int x, int y, int mx, int my, float pt) {
        boolean boss = st.getBoolean("boss");
        panel(g, x, y, 150, "Friends");
        ui.button(g, font, x + 220, y + 4, 14, 13, "x", true, BuyUi.TXT, mx, my, this::shut);
        BuyUi.text(g, font, "Never fired at. Company members and people who share the land are friends already.", x + 8, y + 20, 224, 2, BuyUi.DIM);
        ListTag l = st.getList("friends", Tag.TAG_STRING);
        for (int i = 0; i < Math.min(8, l.size()); i++) {
            String n = l.getString(i);
            int bx = x + 8 + i % 2 * 114, by = y + 44 + i / 2 * 17;
            g.drawString(font, BuyUi.cut(font, n, 82), bx, by + 3, BuyUi.TXT, false);
            ui.button(g, font, bx + 86, by, 20, 13, "x", boss, BuyUi.BAD, mx, my, () -> send("friend", "name", n, "add", false));
        }
        if (l.isEmpty()) g.drawString(font, "Nobody added by hand.", x + 8, y + 47, BuyUi.DIM, false);
        if (l.size() > 8) g.drawString(font, "and " + (l.size() - 8) + " more", x + 8, y + 113, BuyUi.DIM, false);
        name.visible = boss;
        if (!boss) { g.drawString(font, "Only the owner or a company partner may change it.", x + 8, y + 130, BuyUi.DIM, false); return; }
        name.setX(x + 8); name.setY(y + 128);
        name.render(g, mx, my, pt);
        ui.button(g, font, x + 134, y + 128, 98, 14, "Add as a friend", !name.getValue().isBlank(), BuyUi.TXT, mx, my, () -> { send("friend", "name", name.getValue().trim(), "add", true); name.setValue(""); });
    }

    // ------------------------------------------------------------------ input
    @Override protected boolean click(double mx, double my, int b) {
        int x = (width - W) / 2 + SX, y = (height - H) / 2 + SY;
        if (box.isEmpty() && !ask() && mx >= x && mx < x + SW && my >= y && my < y + SH) {
            BlockPos me = me();
            double wx = me.getX() + (mx - px) / scale, wz = me.getZ() + (my - py) / scale;
            View turn = unit(turning);
            if (turn != null) {
                BlockPos p = BlockPos.of(turn.pos());
                send("turn", "p", turn.pos(), "f", (float) Math.toDegrees(Math.atan2(-(wx - p.getX()), wz - p.getZ())));
                turning = 0;
                return true;
            }
            double best = 8;
            target = Integer.MIN_VALUE;
            for (Contact c : contacts) {
                double d = Math.hypot((c.x() - wx) * scale, (c.z() - wz) * scale);
                if (d < best) { best = d; target = c.entity(); }
            }
            hintUntil = 0;
            return true;
        }
        return ui.click(mx, my) || super.click(mx, my, b);
    }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (!box.isEmpty()) return true;
        if (mx < width / 2.0 - W / 2.0 + PX) range = Math.max(0, Math.min(RANGES.length - 1, range - (int) Math.signum(dy)));
        else scroll -= (int) (dy * 18);
        return true;
    }
}
