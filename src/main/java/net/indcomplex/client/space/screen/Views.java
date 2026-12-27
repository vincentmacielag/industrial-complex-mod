/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.screen;

import net.indcomplex.client.space.ConsoleViews;
import net.indcomplex.client.space.scene.MapArt;
import net.indcomplex.space.Flight;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.SpaceNet;
import net.indcomplex.space.console.Orbits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/** The five plain tabs of the console. */
final class Views {
    private Views() {}

    static void register() {
        put("fleet", new Fleet());
        put("contracts", new Contracts());
        put("countdown", new Countdown());
        put("map", new Map());
        put("reports", new Reports());
    }
    private static void put(String id, ConsoleViews.View v) {
        if (!ConsoleViews.all().containsKey(id)) ConsoleViews.register(id, v);
    }

    private static final int GREY = 0xFF9FB0C0, WHITE = 0xFFFFFFFF, BLUE = 0xFFBFE6FF, GOLD = 0xFFFFD873;

    private static String words(String enumName) { return enumName.toLowerCase(Locale.ROOT).replace('_', ' '); }
    private static String money(long n) { return String.format(Locale.US, "$%,d", n); }
    private static String flightName(String profile) {
        if (profile.equals(net.indcomplex.space.Big.ASCENT)) return "Anvil launch";
        if (profile.equals(net.indcomplex.space.Big.RETURN)) return "Argosy return";
        return profile.equals(Profiles.HOP) ? "Cricket hop" : profile.equals(Profiles.ORBIT) ? "Heron launch"
                : profile.equals(Profiles.STATIC_FIRE) ? "Static fire" : "Flight";
    }

    /** A list that scrolls by whole rows. */
    private abstract static class Rows implements ConsoleViews.View {
        int first;
        private int most;
        int from(int count, int shown) {
            most = Math.max(0, count - shown);
            first = Math.max(0, Math.min(first, most));
            return first;
        }
        @Override public boolean scroll(double delta) {
            first = Math.max(0, Math.min(most, first - (int) Math.signum(delta)));
            return true;
        }
    }

    private static final class Fleet extends Rows {
        @Override public String title() { return "Fleet"; }
        @Override public void draw(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, int h, int mx, int my) {
            ListTag rows = s.getList("rows", Tag.TAG_COMPOUND);
            Ui.button(g, font, x + 2, y + h - 16, 110, "Build a rocket", false, mx, my);
            Ui.line(g, font, "on your nearest empty Launch Mount", x + 118, y + h - 13, w - 120, GREY);
            h -= 20;
            if (rows.isEmpty()) {
                Ui.line(g, font, "No rockets yet.", x + 2, y + 4, w, WHITE);
                return;
            }
            int shown = Math.max(1, h / 24);
            int i0 = from(rows.size(), shown);
            for (int i = i0; i < rows.size() && i < i0 + shown; i++) {
                CompoundTag r = rows.getCompound(i);
                int ry = y + 2 + (i - i0) * 24;
                Ui.line(g, font, r.getString("name") + "  -  " + words(r.getString("state")), x + 2, ry, w, WHITE);
                Ui.line(g, font, r.getInt("flights") + " flights, " + r.getInt("landings") + " good landings, stands at " + r.getString("at"), x + 2, ry + 11, w, GREY);
            }
        }
        @Override public boolean click(CompoundTag s, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) {
            if (!Ui.over(mx, my, x + 2, y + h - 16, 110)) return false;
            send.accept("build", new CompoundTag());
            return true;
        }
    }

    private static final class Contracts extends Rows {
        @Override public String title() { return "Jobs"; }
        private static int listTop(int y) { return y + 36; }
        @Override public void draw(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, int h, int mx, int my) {
            CompoundTag q = s.getCompound("quote"), a = s.getCompound("accepted");
            if (q.contains("cap"))
                Ui.line(g, font, "Space pay this hour: " + money(q.getLong("used")) + " of " + money(q.getLong("cap")) + ", waiting: " + money(q.getLong("held")), x + 2, y + 2, w, BLUE);
            Ui.line(g, font, a.isEmpty() ? "No job accepted." : "Accepted: " + a.getString("customer") + " " + a.getString("kind") + ", pays " + money(a.getLong("pay"))
                    + (a.getString("supply").isEmpty() ? "" : ". " + a.getString("supply")), x + 2, y + 14, w, a.isEmpty() ? GREY : GOLD);
            ListTag offers = s.getList("offers", Tag.TAG_COMPOUND);
            if (offers.isEmpty()) {
                Ui.line(g, font, "No offers right now.", x + 2, listTop(y), w, GREY);
                return;
            }
            int shown = Math.max(1, (h - 36) / 24);
            int i0 = from(offers.size(), shown);
            for (int i = i0; i < offers.size() && i < i0 + shown; i++) {
                CompoundTag o = offers.getCompound(i);
                int ry = listTop(y) + (i - i0) * 24;
                Ui.line(g, font, o.getString("customer") + ": " + o.getString("kind") + " on " + o.getString("vehicle") + "  " + money(o.getLong("pay")), x + 2, ry, w - 56, WHITE);
                Ui.line(g, font, o.getString("supply"), x + 2, ry + 11, w - 56, GREY);
                if (a.isEmpty()) Ui.button(g, font, x + w - 50, ry + 3, 48, "Accept", false, mx, my);
            }
        }
        @Override public boolean click(CompoundTag s, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) {
            if (!s.getCompound("accepted").isEmpty()) return false;
            ListTag offers = s.getList("offers", Tag.TAG_COMPOUND);
            int shown = Math.max(1, (h - 36) / 24);
            for (int i = first; i < offers.size() && i < first + shown; i++) {
                if (!Ui.over(mx, my, x + w - 50, listTop(y) + (i - first) * 24 + 3, 48)) continue;
                CompoundTag d = new CompoundTag();
                d.putInt("id", offers.getCompound(i).getInt("id"));
                send.accept("accept", d);
                return true;
            }
            return false;
        }
    }

    private static final class Countdown extends Rows {
        @Override public String title() { return "Launch"; }
        private record Btn(int x, int y, int w, String label, String act, CompoundTag mount) {}
        private final List<Btn> btns = new ArrayList<>();
        private record Row(int x, int y, int w, long mount) {}
        private final List<Row> rows = new ArrayList<>();
        private long picked = Long.MIN_VALUE;
        @Override public void draw(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, int h, int mx, int my) {
            btns.clear();
            rows.clear();
            ListTag mounts = s.getList("mounts", Tag.TAG_COMPOUND);
            if (mounts.isEmpty()) {
                Ui.line(g, font, "No Launch Mount on this land.", x + 2, y + 4, w, WHITE);
                Ui.line(g, font, "Place one (Hartmann sells it) on the same deed as this console.", x + 2, y + 16, w, GREY);
                return;
            }
            int lw = Math.min(150, w * 2 / 5), shown = Math.max(1, (h - 12) / 26), i0 = from(mounts.size(), shown);
            int at = 0;
            for (int i = 0; i < mounts.size(); i++) if (mounts.getCompound(i).getLong("mount") == picked) at = i;
            for (int i = i0; i < mounts.size() && i < i0 + shown; i++) {
                CompoundTag m = mounts.getCompound(i);
                int ry = y + (i - i0) * 26;
                g.fill(x, ry, x + lw, ry + 24, i == at ? 0xFF2A5F8C : mx >= x && mx < x + lw && my >= ry && my < ry + 24 ? 0xE0364C62 : 0xC01B2A3A);
                Ui.line(g, font, m.getString("name"), x + 4, ry + 3, lw - 8, WHITE);
                Ui.line(g, font, m.getString("vehicle").isEmpty() ? "empty, " + m.getInt("away") + " blocks away" : m.getString("vehicle"), x + 4, ry + 13, lw - 8, GREY);
                rows.add(new Row(x, ry, lw, m.getLong("mount")));
            }
            if (mounts.size() > shown) Ui.line(g, font, (i0 + 1) + " to " + Math.min(mounts.size(), i0 + shown) + " of " + mounts.size() + " (wheel)", x + 4, y + h - 10, lw - 8, GOLD);
            CompoundTag m = mounts.getCompound(at);
            int px = x + lw + 8, pw = w - lw - 10;
            boolean empty = m.getString("vehicle").isEmpty(), flying = m.hasUUID("flight");
            String why = m.getString("why");
            Ui.line(g, font, m.getString("name") + " at " + net.minecraft.core.BlockPos.of(m.getLong("mount")).toShortString(), px, y + 2, pw, WHITE);
            List<String> say = new ArrayList<>();
            say.add(empty ? "No rocket here yet." : m.getString("vehicle") + (flying ? ": launch running." : why.isEmpty() ? ": ready to launch." : ": not ready."));
            CompoundTag step = m.getCompound("step");
            boolean dry = !step.getString("text").isEmpty();      // then that line says it all, with what you carry
            if (dry && why.startsWith("Not fuelled")) why = step.getString("text");
            if (!empty && !flying && !why.isEmpty()) say.add(why);
            if (dry && !say.contains(step.getString("text"))) say.add(step.getString("text"));
            String warn = m.getString("warn"), label = flying ? "" : step.getString("label");
            if (!flying && !warn.isEmpty()) say.add(warn);
            int room = label.isEmpty() ? 36 : 54;       // the next step has its own row above the other buttons
            for (Tag t : m.getList("lines", Tag.TAG_STRING)) if (!say.contains(t.getAsString()) && !(dry && t.getAsString().startsWith("Not fuelled"))) say.add(t.getAsString());
            int ly = y + 15;
            for (int k = 0; k < say.size(); k++)
                for (var part : font.split(net.minecraft.network.chat.Component.literal(say.get(k)), pw)) {
                    if (ly >= y + h - room) { if (ly < y + h - room + 10) { Ui.line(g, font, "Open the mount for the rest.", px, ly, pw, GREY); ly = y + h; } break; }
                    g.drawString(font, part, px, ly, k == 0 ? empty || !why.isEmpty() && !flying ? GOLD : BLUE : !flying && (k == 1 && !why.isEmpty() || say.get(k).equals(warn)) ? GOLD : BLUE, false);
                    ly += 10;
                }
            String[][] names = flying ? new String[][] {{"Watch live", "watch"}, {"Abort", "abort"}, {"Open this mount", "open"}}
                    : new String[][] {{empty ? "Build a rocket" : "Open this mount", "open"}, {"Launch", why.isEmpty() ? "go" : ""}};
            int bx = px;
            if (!label.isEmpty()) names = new String[][] {{label, step.getString("act")}, names[0], names[1]};
            for (int k = 0; k < names.length; k++) {
                String[] n = names[k];
                boolean own = !label.isEmpty() && k == 0;
                int bw = font.width(n[0]) + 14, by = y + h - (own ? 34 : 16);
                if (n[1].isEmpty()) {
                    g.fill(bx, by, bx + bw, by + Ui.H, 0xFF20262E);
                    g.drawString(font, n[0], bx + 7, by + 3, 0xFF6A7480, false);
                } else {
                    btns.add(new Btn(bx, by, bw, n[0], n[1], m));
                    Ui.button(g, font, bx, by, bw, n[0], false, mx, my);
                }
                if (!own) bx += bw + 6;
            }
        }
        @Override public boolean click(CompoundTag s, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) {
            for (Row r : rows) if (mx >= r.x && mx < r.x + r.w && my >= r.y && my < r.y + 24) { picked = r.mount; return true; }
            for (Btn b : btns) {
                if (!Ui.over(mx, my, b.x, b.y, b.w)) continue;
                if (b.act.equals("watch")) PacketDistributor.sendToServer(new SpaceNet.ReplayReq(b.mount.getUUID("flight")));
                else {
                    CompoundTag d = new CompoundTag();
                    d.putLong("mount", b.mount.getLong("mount"));
                    send.accept(b.act, d);
                }
                return true;
            }
            return false;
        }
    }

    private static final class Map implements ConsoleViews.View {
        @Override public String title() { return "Map"; }
        @Override public void draw(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, int h, int mx, int my) {
            List<Flight> flights = new ArrayList<>();
            for (Tag t : s.getList("flights", Tag.TAG_COMPOUND)) flights.add(Flight.fromPublic((CompoundTag) t));
            long now = Minecraft.getInstance().level == null ? s.getLong("now") : Minecraft.getInstance().level.getGameTime();
            int mh = Math.min(h - 14, w / 2), mw = mh * 2;
            MapArt.draw((x0, y0, x1, y1, c) -> g.fill(Math.round(x0), Math.round(y0), Math.max(Math.round(x0) + 1, Math.round(x1)),
                    Math.max(Math.round(y0) + 1, Math.round(y1)), c), x + (w - mw) / 2, y, mw, mh, flights, now);
            String text = flights.isEmpty() ? "No flights yet; your pads show up here." : "Pads and ground tracks of your flights.";
            for (Flight f : flights) {
                if (!f.profile.equals(Profiles.ORBIT) && !f.profile.equals(net.indcomplex.space.Big.ASCENT)) continue;
                Orbits.Orbit o = Orbits.of(f.payload);
                text = o.name() + ": " + o.altKm() + " km, " + o.incl() + " deg, one turn " + o.periodMin() + " min (shown faster)";
                break;
            }
            Ui.line(g, font, text, x + 2, y + mh + 4, w, GREY);
        }
    }

    private static final class Reports extends Rows {
        @Override public String title() { return "Reports"; }
        @Override public void draw(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, int h, int mx, int my) {
            ListTag rows = s.getList("rows", Tag.TAG_COMPOUND);
            if (rows.isEmpty()) {
                Ui.line(g, font, "No flights yet.", x + 2, y + 4, w, WHITE);
                return;
            }
            int shown = Math.max(1, h / 24);
            int i0 = from(rows.size(), shown);
            String tip = "";
            for (int i = i0; i < rows.size() && i < i0 + shown; i++) {
                CompoundTag r = rows.getCompound(i);
                int ry = y + 2 + (i - i0) * 24;
                if (mx >= x && mx < x + w - 56 && my >= ry && my < ry + 22) tip = r.getString("report");
                boolean running = r.getString("state").equals("COUNTDOWN") || r.getString("state").equals("FLYING");
                Ui.line(g, font, "Day " + r.getLong("day") + ": " + flightName(r.getString("profile")) + " - " + words(r.getString("state")), x + 2, ry, w - 56, WHITE);
                Ui.line(g, font, r.getString("report"), x + 2, ry + 11, w - 56, GREY);
                Ui.button(g, font, x + w - 50, ry + 3, 48, running ? "Watch" : "Replay", false, mx, my);
            }
            if (!tip.isEmpty()) g.renderTooltip(font, font.split(net.minecraft.network.chat.Component.literal(tip), 240), mx, my);     // the whole report
        }
        @Override public boolean click(CompoundTag s, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) {
            ListTag rows = s.getList("rows", Tag.TAG_COMPOUND);
            int shown = Math.max(1, h / 24);
            for (int i = first; i < rows.size() && i < first + shown; i++) {
                if (!Ui.over(mx, my, x + w - 50, y + 2 + (i - first) * 24 + 3, 48)) continue;
                PacketDistributor.sendToServer(new SpaceNet.ReplayReq(rows.getCompound(i).getUUID("id")));
                return true;
            }
            return false;
        }
    }
}
