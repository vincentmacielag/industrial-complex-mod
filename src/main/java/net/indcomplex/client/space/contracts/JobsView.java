/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.contracts;

import net.indcomplex.client.space.ConsoleViews;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/** The console's "Jobs" tab: this hour's pay, the accepted job with Give up, and the offers of one rocket at a time with Accept. */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class JobsView implements ConsoleViews.View {
    private static final int GREY = 0xFF9FB0C0, WHITE = 0xFFFFFFFF, BLUE = 0xFFBFE6FF, GOLD = 0xFFFFD873;
    private static final int RED = 0xFFFF9060, DIM = 0xFF6C7884, ROW = 34;
    private static final String[][] GROUPS = {{"heron", "Heron"}, {"big", "Anvil + Argosy"}, {"cargo", "Moon cargo"}};
    /** The rocket whose jobs are shown, "" = the one of this console's pad. */
    private String group = "";
    private int first, most;

    /** Queued, so it comes after the plain tabs are registered and takes the place of the plain "contracts" one. */
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) { e.enqueueWork(() -> ConsoleViews.register("contracts", new JobsView())); }

    private static String kind(CompoundTag o) { return net.indcomplex.moon2.Kinds.words(o.getString("kind")); }
    private static String money(long n) { return String.format(Locale.US, "$%,d", n); }

    private static void text(GuiGraphics g, Font font, String s, int x, int y, int w, int color) {
        if (font.width(s) > w) s = font.plainSubstrByWidth(s, Math.max(0, w - font.width("..."))) + "...";
        g.drawString(font, s, x, y, color, false);
    }
    /** "Pay, cost, keep" of an offer or job, in the longest form that fits. Also used by the mount screen. */
    public static String sums(Font font, CompoundTag o, int w) {
        String pay = money(o.getLong("pay")), cost = money(o.getLong("cost")), keep = (o.getLong("keep") < 0 ? "-" : "") + money(Math.abs(o.getLong("keep")));
        String s = "Pay " + pay + "   your cost " + cost + (o.getLong("staff") > 0 ? " with staff" : "") + "   you keep " + keep;
        if (font.width(s) > w) s = "Pay " + pay + "  cost " + cost + "  keep " + keep;
        return font.width(s) > w ? pay + " - " + cost + " = " + keep : s;
    }
    private static boolean over(double mx, double my, int x, int y) { return mx >= x && mx < x + 48 && my >= y && my < y + 14; }
    private static void button(GuiGraphics g, Font font, int x, int y, String label, int mx, int my) {
        g.fill(x, y, x + 48, y + 14, over(mx, my, x, y) ? 0xFF3A6EA5 : 0xFF2A4A70);
        g.drawCenteredString(font, Component.literal(label), x + 24, y + 3, WHITE);
    }

    @Override public String title() { return "Jobs"; }

    @Override public void draw(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, int h, int mx, int my) {
        CompoundTag q = s.getCompound("quote"), a = s.getCompound("accepted");
        long cap = q.getLong("cap"), used = q.getLong("used");
        if (cap > 0) {
            text(g, font, "This hour: " + money(used) + " of " + money(cap) + ", waiting: " + money(q.getLong("held")), x + 2, y + 2, w - 4, BLUE);
            g.fill(x + 2, y + 12, x + w - 2, y + 15, 0xFF20303F);
            g.fill(x + 2, y + 12, x + 2 + (int) ((w - 4) * Math.min(1.0, used / (double) cap)), y + 15, 0xFF4FBF6B);
        }
        boolean own = a.getString("kind").equals("own");
        if (a.isEmpty()) text(g, font, "No job accepted. You hold one at a time.", x + 2, y + 19, w - 4, GREY);
        else {
            text(g, font, own ? "Next launch: your own " + sat(a) : "Accepted: " + a.getString("customer") + ", " + kind(a), x + 2, y + 18, w - 56, GOLD);
            text(g, font, sums(font, a, w - 56), x + 2, y + 28, w - 56, WHITE);
            text(g, font, a.getString("supply"), x + 2, y + 38, w - 4, GREY);
            button(g, font, x + w - 50, y + 20, "Give up", mx, my);
        }
        // the rockets
        List<CompoundTag> offers = of(s);
        int gy = y + groups(a), gx = x + 2;
        for (String[] k : GROUPS) {
            if (!has(s, k[0])) continue;
            int gw = font.width(k[1]) + 14;
            boolean on = k[0].equals(group(s));
            g.fill(gx, gy, gx + gw, gy + 13, on ? 0xFF2A7AB8 : in(mx, my, gx, gy, gw) ? 0xFF3A6EA5 : 0xFF20303F);
            g.drawString(font, k[1], gx + 7, gy + 3, WHITE, false);
            gx += gw + 4;
        }
        String sats = "Satellites: " + s.getList("satellites", Tag.TAG_COMPOUND).size();
        if (gx + font.width(sats) < x + w - 4) g.drawString(font, sats, x + w - 4 - font.width(sats), gy + 3, GREY, false);
        int top = groups(a) + 18;
        if (offers.isEmpty()) {
            text(g, font, s.getList("offers", Tag.TAG_COMPOUND).isEmpty() ? "No offers: rockets may be off, or no nation deals with you."
                    : "No job for this rocket is left today: new ones come tomorrow.", x + 2, y + top, w - 4, GREY);
            return;
        }
        int shown = Math.max(1, (h - top) / ROW);
        most = Math.max(0, offers.size() - shown);
        first = Math.max(0, Math.min(first, most));
        for (int i = first; i < offers.size() && i < first + shown; i++) {
            CompoundTag o = offers.get(i);
            int ry = y + top + (i - first) * ROW;
            boolean grey = o.contains("no");
            text(g, font, o.getString("kind").equals("own") ? "Your own " + sat(o) : o.getString("customer") + ": " + kind(o), x + 2, ry + 1, w - 62, grey ? DIM : WHITE);
            text(g, font, sums(font, o, w - 62), x + 2, ry + 11, w - 62, grey ? DIM : GOLD);
            text(g, font, grey ? o.getString("no") : o.getString("supply"), x + 2, ry + 21, w - 10, grey ? RED : GREY);
            if (grey) {
                g.fill(x + w - 56, ry + 2, x + w - 8, ry + 16, 0xFF1A222C);
                g.drawCenteredString(font, Component.literal("Accept"), x + w - 32, ry + 5, DIM);
            } else if (a.isEmpty()) button(g, font, x + w - 56, ry + 2, "Accept", mx, my);
        }
        if (most > 0) {
            int bh = shown * ROW - 2, th = Math.max(8, bh * shown / offers.size());
            g.fill(x + w - 4, y + top, x + w - 1, y + top + bh, 0xFF20303F);
            g.fill(x + w - 4, y + top + (bh - th) * first / most, x + w - 1, y + top + (bh - th) * first / most + th, 0xFF5F8FB5);
        }
    }

    private static String sat(CompoundTag o) {
        String id = o.getString("sat");
        return id.contains("comms") ? "Comms Satellite" : id.contains("recon") ? "Recon Satellite" : id.contains("gps") ? "GPS Satellite" : "satellite";
    }
    /** Where the row of rockets starts: lower while a job is accepted. */
    private static int groups(CompoundTag accepted) { return accepted.isEmpty() ? 31 : 50; }
    private static boolean in(double mx, double my, int x, int y, int w) { return mx >= x && mx < x + w && my >= y && my < y + 13; }
    private String group(CompoundTag s) { return !group.isEmpty() ? group : s.getString("group").isEmpty() ? "heron" : s.getString("group"); }
    /** Heron and the big rocket always have their page, cargo only while a pod waits. */
    private static boolean has(CompoundTag s, String group) {
        if (!group.equals("cargo")) return true;
        for (Tag t : s.getList("offers", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getString("group").equals(group)) return true;
        return false;
    }
    /** The offers of the rocket that is shown. */
    private List<CompoundTag> of(CompoundTag s) {
        List<CompoundTag> l = new ArrayList<>();
        if (!has(s, group(s))) group = "";
        for (Tag t : s.getList("offers", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getString("group").equals(group(s))) l.add((CompoundTag) t);
        return l;
    }

    @Override public void opened() { group = ""; first = 0; }

    @Override public boolean click(CompoundTag s, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) {
        CompoundTag a = s.getCompound("accepted");
        Font font = net.minecraft.client.Minecraft.getInstance().font;
        int gy = y + groups(a), gx = x + 2;
        for (String[] k : GROUPS) {
            if (!has(s, k[0])) continue;
            int gw = font.width(k[1]) + 14;
            if (in(mx, my, gx, gy, gw)) { group = k[0]; first = 0; return true; }
            gx += gw + 4;
        }
        if (!a.isEmpty()) {
            if (!over(mx, my, x + w - 50, y + 20)) return false;
            send.accept("drop", new CompoundTag());
            return true;
        }
        List<CompoundTag> offers = of(s);
        int top = groups(a) + 18, shown = Math.max(1, (h - top) / ROW);
        for (int i = first; i < offers.size() && i < first + shown; i++) {
            if (offers.get(i).contains("no") || !over(mx, my, x + w - 56, y + top + (i - first) * ROW + 2)) continue;
            CompoundTag d = new CompoundTag();
            d.putInt("id", offers.get(i).getInt("id"));
            send.accept("accept", d);
            return true;
        }
        return false;
    }

    @Override public boolean scroll(double delta) {
        first = Math.max(0, Math.min(most, first - (int) Math.signum(delta)));
        return true;
    }
}
