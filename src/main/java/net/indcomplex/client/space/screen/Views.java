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
            if (rows.isEmpty()) {
                Ui.line(g, font, "No rockets yet.", x + 2, y + 4, w, WHITE);
                Ui.line(g, font, "Right-click a Launch Mount on your land to build one.", x + 2, y + 16, w, GREY);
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
        @Override public void draw(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, int h, int mx, int my) {
            btns.clear();
            ListTag mounts = s.getList("mounts", Tag.TAG_COMPOUND);
            if (mounts.isEmpty()) {
                Ui.line(g, font, "No Launch Mount on this land.", x + 2, y + 4, w, WHITE);
                Ui.line(g, font, "Place one (Hartmann sells it) on the same deed as this console.", x + 2, y + 16, w, GREY);
                return;
            }
            // one mount per page; the wheel turns pages
            int i = from(mounts.size(), 1);
            CompoundTag m = mounts.getCompound(i);
            String head = (m.getString("vehicle").isEmpty() ? "Empty mount" : m.getString("vehicle"))
                    + (mounts.size() > 1 ? "  (mount " + (i + 1) + " of " + mounts.size() + ", scroll for more)" : "");
            Ui.line(g, font, head, x + 2, y + 2, w, WHITE);
            ListTag lines = m.getList("lines", Tag.TAG_STRING);
            int ly = y + 15;
            for (int k = 0; k < lines.size() && ly < y + h - 26; k++)
                for (var part : font.split(net.minecraft.network.chat.Component.literal(lines.getString(k)), w - 4)) {
                    if (ly >= y + h - 26) break;
                    g.drawString(font, part, x + 2, ly, BLUE, false);
                    ly += 10;
                }
            String[][] names = m.hasUUID("flight") ? new String[][] {{"Watch live", "watch"}, {"Abort", "abort"}}
                    : new String[][] {{"Poll stations", "poll"}, {"Launch", "go"}};
            int bx = x + 2;
            for (String[] n : names) {
                int bw = font.width(n[0]) + 14;
                btns.add(new Btn(bx, y + h - 16, bw, n[0], n[1], m));
                Ui.button(g, font, bx, y + h - 16, bw, n[0], false, mx, my);
                bx += bw + 6;
            }
        }
        @Override public boolean click(CompoundTag s, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) {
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
