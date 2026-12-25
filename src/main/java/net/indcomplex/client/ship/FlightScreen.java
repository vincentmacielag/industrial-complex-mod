/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.ship;

import net.indcomplex.client.news.FitScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class FlightScreen extends FitScreen {
    private static final int W = 420, H = 250, TOP = 20, BOTTOM = 28, TW = W - 24;
    private record Zone(int x, int y, int w, int h, CompoundTag b, String key) {}

    private CompoundTag st = new CompoundTag();
    private final List<Zone> zones = new ArrayList<>();
    private int scroll, tall, ticks;
    private String sure = "", say = "";
    private boolean good;

    FlightScreen() { super(Component.literal("Flights")); }

    void apply(CompoundTag t) {
        boolean quiet = t.getBoolean("quiet");
        if (quiet && !sure.isEmpty()) return;   // never move a button under a "Press again"
        st = t; sure = "";
        if (!quiet) { say = t.getString("say"); good = t.getBoolean("ok"); }
    }

    @Override public void tick() {
        if (!st.getBoolean("busy") || !sure.isEmpty() || ++ticks % 40 != 0) return;
        CompoundTag d = new CompoundTag();
        d.putBoolean("quiet", true);
        d.put("ctx", st.getCompound("ctx").copy());
        FlightClient.send("open", d);
    }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }

    @Override protected void init() { fit(W, H); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        int x = left(), y = top();
        g.fill(x, y, x + W, y + H, 0xF0111827);
        g.drawString(font, st.getString("title"), x + 8, y + 7, 0xFFFFFFFF, false);
        g.drawString(font, "X Close", x + W - 46, y + 7, 0xFF94A3B8, false);
        zones.clear();
        int view = H - TOP - BOTTOM;
        clip(g, x, y + TOP, x + W, y + H - BOTTOM);
        int cy = y + TOP - scroll;
        String tip = "";
        ListTag rows = st.getList("rows", Tag.TAG_COMPOUND);
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag r = rows.getCompound(i);
            if (r.getBoolean("head")) {
                cy += 4;
                g.drawString(font, r.getString("t"), x + 8, cy, 0xFFFBBF24, false);
                g.fill(x + 8, cy + 10, x + W - 8, cy + 11, 0xFF374151);
                cy += 15;
                if (r.getString("t").equals("Helipad") && st.contains("map")) cy = map(g, x + 8, cy);
                continue;
            }
            for (FormattedCharSequence l : font.split(Component.literal(r.getString("t")), TW)) { g.drawString(font, l, x + 12, cy, 0xFFE5E7EB, false); cy += 10; }
            for (FormattedCharSequence l : font.split(Component.literal(r.getString("s")), TW)) { if (!r.getString("s").isEmpty()) { g.drawString(font, l, x + 12, cy, 0xFF94A3B8, false); cy += 10; } }
            ListTag bs = r.getList("b", Tag.TAG_COMPOUND);
            int bx = x + 12;
            Set<String> whys = new LinkedHashSet<>();
            for (int k = 0; k < bs.size(); k++) {
                CompoundTag b = bs.getCompound(k);
                String key = i + "." + k;
                String label = sure.equals(key) ? "Press again: " + b.getString("l") : b.getString("l");
                int w = font.width(label) + 12;
                if (bx + w > x + W - 10) { bx = x + 12; cy += 17; }
                boolean on = b.getBoolean("on");
                boolean over = mx >= bx && mx < bx + w && my >= cy + 1 && my < cy + 15 && my >= y + TOP && my < y + H - BOTTOM;
                g.fill(bx, cy + 1, bx + w, cy + 15, !on ? 0xFF262B36 : sure.equals(key) ? 0xFFB45309 : over ? 0xFF3B82F6 : 0xFF1D4ED8);
                g.drawString(font, label, bx + 6, cy + 4, on ? 0xFFFFFFFF : 0xFF6B7280, false);
                if (!on) { whys.add(b.getString("why")); if (over) tip = b.getString("why"); }
                zones.add(new Zone(bx, cy + 1, w, 14, b, key));
                bx += w + 4;
            }
            if (!bs.isEmpty()) cy += 18;
            if (!whys.isEmpty()) for (FormattedCharSequence l : font.split(Component.literal("Greyed: " + String.join(" ", whys)), TW)) { g.drawString(font, l, x + 12, cy, 0xFFD6A35C, false); cy += 10; }
            cy += 4;
        }
        tall = cy + scroll - (y + TOP);
        g.disableScissor();
        g.fill(x + 4, y + TOP - 1, x + W - 4, y + TOP, 0xFF374151);
        g.fill(x + 4, y + H - BOTTOM, x + W - 4, y + H - BOTTOM + 1, 0xFF374151);
        if (tall > view) {
            int bar = Math.max(16, view * view / tall);
            g.fill(x + W - 5, y + TOP + (view - bar) * scroll / Math.max(1, tall - view), x + W - 3, y + TOP + (view - bar) * scroll / Math.max(1, tall - view) + bar, 0xFF6B7280);
        }
        if (!say.isEmpty()) {
            int sy = y + H - BOTTOM + 5;
            for (FormattedCharSequence l : font.split(Component.literal(say), TW)) { g.drawString(font, l, x + 8, sy, good ? 0xFF4ADE80 : 0xFFF87171, false); sy += 10; if (sy > y + H - 9) break; }
        }
        if (!tip.isEmpty()) g.renderTooltip(font, font.split(Component.literal(tip), 200), mx, my);
    }

    /** the plot, the offered pad and where you stand; north is up */
    private int map(GuiGraphics g, int x, int y) {
        CompoundTag m = st.getCompound("map");
        int[] plots = m.getIntArray("plots"), pads = m.getIntArray("pads"), pad = m.getIntArray("pad"), you = m.getIntArray("you");
        int[] plot = {plots[0], plots[1], plots[2], plots[3]};
        for (int i = 4; i + 3 < plots.length; i += 4) {
            plot[0] = Math.min(plot[0], plots[i]); plot[1] = Math.min(plot[1], plots[i + 1]);
            plot[2] = Math.max(plot[2], plots[i + 2]); plot[3] = Math.max(plot[3], plots[i + 3]);
        }
        double sc = 86.0 / Math.max(plot[2] - plot[0] + 1, plot[3] - plot[1] + 1);
        int w = (int) ((plot[2] - plot[0] + 1) * sc), h = (int) ((plot[3] - plot[1] + 1) * sc), ps = Math.max(5, (int) (13 * sc));
        for (int i = 0; i + 3 < plots.length; i += 4) {
            int ax = x + 4 + (int) ((plots[i] - plot[0]) * sc), az = y + (int) ((plots[i + 1] - plot[1]) * sc);
            int aw = (int) ((plots[i + 2] - plots[i] + 1) * sc), ah = (int) ((plots[i + 3] - plots[i + 1] + 1) * sc);
            g.fill(ax, az, ax + aw, az + ah, 0xFF2F5D3A);
            g.renderOutline(ax, az, aw, ah, 0xFF4ADE80);
        }
        for (int i = 0; i + 1 < pads.length; i += 2) {
            int ax = x + 4 + (int) ((pads[i] - plot[0]) * sc), az = y + (int) ((pads[i + 1] - plot[1]) * sc);
            g.fill(ax, az, ax + ps, az + ps, 0xFF9CA3AF);
        }
        int px = x + 4 + (int) ((pad[0] - plot[0]) * sc), pz = y + (int) ((pad[1] - plot[1]) * sc);
        g.fill(px, pz, px + ps, pz + ps, 0xFFFBBF24);
        if (you[0] >= plot[0] && you[0] <= plot[2] && you[1] >= plot[1] && you[1] <= plot[3]) {
            int ux = x + 4 + (int) ((you[0] - plot[0]) * sc), uz = y + (int) ((you[1] - plot[1]) * sc);
            g.fill(ux - 1, uz - 1, ux + 2, uz + 2, 0xFFFFFFFF);
        }
        int tx = x + 4 + w + 10;
        g.drawString(font, "Green: your land (north up)", tx, y + 4, 0xFF94A3B8, false);
        g.drawString(font, "Yellow: where the pad goes", tx, y + 15, 0xFFFBBF24, false);
        g.drawString(font, "White: you", tx, y + 26, 0xFFE5E7EB, false);
        if (pads.length > 0) g.drawString(font, "Grey: pads already there", tx, y + 37, 0xFF9CA3AF, false);
        return y + h + 6;
    }

    @Override protected boolean click(double mx, double my, int button) {
        int x = left(), y = top();
        if (mx >= x + W - 50 && mx < x + W && my >= y && my < y + TOP) { onClose(); return true; }
        if (my < y + TOP || my >= y + H - BOTTOM) return false;
        for (Zone z : zones) {
            if (mx < z.x() || mx >= z.x() + z.w() || my < z.y() || my >= z.y() + z.h() || !z.b().getBoolean("on")) continue;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
            if (z.b().getBoolean("c") && !sure.equals(z.key())) { sure = z.key(); return true; }
            sure = "";
            CompoundTag d = z.b().getCompound("d").copy();
            d.put("ctx", st.getCompound("ctx").copy());
            String a = z.b().getString("a");
            FlightClient.send(a, d);
            if (a.equals("outline")) onClose();
            return true;
        }
        sure = "";
        return true;
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        scroll = (int) Math.max(0, Math.min(Math.max(0, tall - (H - TOP - BOTTOM)), scroll - dy * 40));
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
}
