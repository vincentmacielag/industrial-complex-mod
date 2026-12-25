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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.Locale;
import java.util.function.BiConsumer;

/** The console's "Jobs" tab: this hour's pay, the accepted job with Give up, and the offers with Accept. */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class JobsView implements ConsoleViews.View {
    private static final int GREY = 0xFF9FB0C0, WHITE = 0xFFFFFFFF, BLUE = 0xFFBFE6FF, GOLD = 0xFFFFD873;
    private static final int TOP = 50, ROW = 24;
    private int first, most;

    /** Queued, so it comes after the plain tabs are registered and takes the place of the plain "contracts" one. */
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) { e.enqueueWork(() -> ConsoleViews.register("contracts", new JobsView())); }

    private static String kind(CompoundTag o) { return o.getString("kind").equals(net.indcomplex.space.Big.HEAVY) ? "heavy deploy" : o.getString("kind").replace('_', ' '); }
    private static String money(long n) { return String.format(Locale.US, "$%,d", n); }

    private static void text(GuiGraphics g, Font font, String s, int x, int y, int w, int color) {
        if (font.width(s) > w) s = font.plainSubstrByWidth(s, Math.max(0, w - font.width("..."))) + "...";
        g.drawString(font, s, x, y, color, false);
    }
    /** A name and its pay: the name is cut to fit, never the pay. */
    private static void paid(GuiGraphics g, Font font, String name, String pay, int x, int y, int w, int color) {
        if (pay.isEmpty()) { text(g, font, name, x, y, w, color); return; }
        int left = w - font.width(pay) - 6;
        text(g, font, name, x, y, left, color);
        g.drawString(font, pay, x + Math.min(left, font.width(name)) + 6, y, color, false);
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
        if (a.isEmpty()) text(g, font, "No job accepted.", x + 2, y + 20, w - 56, GREY);
        else {
            boolean own = a.getString("kind").equals("own");
            paid(g, font, own ? "Next launch: your own satellite" : "Accepted: " + a.getString("customer") + ", " + kind(a),
                    own ? "" : money(a.getLong("pay")), x + 2, y + 18, w - 56, GOLD);
            text(g, font, a.getString("supply"), x + 2, y + 28, w - 56, GREY);
            button(g, font, x + w - 50, y + 20, "Give up", mx, my);
        }
        ListTag sats = s.getList("satellites", Tag.TAG_COMPOUND);
        text(g, font, "Satellites launched: " + sats.size(), x + 2, y + 39, w - 4, GREY);
        ListTag offers = s.getList("offers", Tag.TAG_COMPOUND);
        if (offers.isEmpty()) {
            text(g, font, "No offers: rockets may be switched off, or no nation will deal with you.", x + 2, y + TOP, w - 4, GREY);
            return;
        }
        int shown = Math.max(1, (h - TOP) / ROW);
        most = Math.max(0, offers.size() - shown);
        first = Math.max(0, Math.min(first, most));
        for (int i = first; i < offers.size() && i < first + shown; i++) {
            CompoundTag o = offers.getCompound(i);
            int ry = y + TOP + (i - first) * ROW;
            boolean own = o.getString("kind").equals("own");
            paid(g, font, own ? "Your own satellite" : o.getString("customer") + ": " + kind(o), own ? "" : money(o.getLong("pay")), x + 2, ry, w - 56, WHITE);
            text(g, font, o.getString("supply"), x + 2, ry + 11, w - 56, GREY);
            if (a.isEmpty()) button(g, font, x + w - 50, ry + 3, "Accept", mx, my);
        }
    }

    @Override public boolean click(CompoundTag s, double mx, double my, int x, int y, int w, int h, BiConsumer<String, CompoundTag> send) {
        if (!s.getCompound("accepted").isEmpty()) {
            if (!over(mx, my, x + w - 50, y + 20)) return false;
            send.accept("drop", new CompoundTag());
            return true;
        }
        ListTag offers = s.getList("offers", Tag.TAG_COMPOUND);
        int shown = Math.max(1, (h - TOP) / ROW);
        for (int i = first; i < offers.size() && i < first + shown; i++) {
            if (!over(mx, my, x + w - 50, y + TOP + (i - first) * ROW + 3)) continue;
            CompoundTag d = new CompoundTag();
            d.putInt("id", offers.getCompound(i).getInt("id"));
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
