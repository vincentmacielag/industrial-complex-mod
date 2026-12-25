/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.power;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.power.PowerNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Tablet app "Power": how electricity works, and town power for each property you own. */
public class PowerScreen extends net.indcomplex.client.news.FitScreen {
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24;
    private record Zone(int x, int y, int w, int h, Runnable r) {}
    private final List<Zone> zones = new ArrayList<>();
    private CompoundTag st = new CompoundTag();
    private int scroll;
    private final net.indcomplex.client.news.Scroll bar = new net.indcomplex.client.news.Scroll();

    public PowerScreen() { super(Component.literal("Power")); }
    public void apply(CompoundTag t) { st = t; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override public void onClose() { TabletApps.home(); }

    @Override protected boolean click(double mx, double my, int b) {
        for (Zone z : zones) if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; }
        return super.click(mx, my, b);
    }
    @Override protected boolean wheel(double mx, double my, double sx, double sy) { scroll = Math.max(0, scroll - (int) Math.signum(sy) * 12); return true; }

    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean go, Runnable r) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, go ? (hov ? 0xFF27A064 : 0xFF1E7B4C) : (hov ? 0xFF3D5270 : 0xFF2C3A4E));
        g.fill(x, y, x + w, y + 1, 0x22FFFFFF);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, 0xFFFFFFFF, false);
        zones.add(new Zone(x, y, w, h, r));
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        fit(400, 232);
        zones.clear();
        g.fill(0, 0, width, height, 0xAA000000);
        int pw = Math.min(width - 14, 430), ph = Math.min(height - 14, 262), px = (width - pw) / 2, py = (height - ph) / 2;
        g.fillGradient(px, py, px + pw, py + ph, 0xFF16263F, 0xFF0B1220);
        g.fill(px, py, px + pw, py + 14, 0xFF0C1016);
        g.drawString(font, "Town power", px + 6, py + 3, 0xFFFFFFFF, false);
        String bal = st.contains("bal") ? String.format("Bank: $%,d", st.getLong("bal")) : "";
        g.drawString(font, bal, px + pw - 6 - font.width(bal), py + 3, GREEN, false);
        button(g, mx, my, px + pw - 52, py + ph - 18, 46, 13, "Home", false, TabletApps::home);
        int y = py + 20;
        // short rules, each with a coloured icon square
        String[][] how = {
            {"G", "A running generator powers lights + machines in its range."},
            {"P", "No wires. Right-click a generator to switch it ON / OFF."},
            {"$", "Own property? Order town power: small fee a day, no generator."},
            {"+", "Powered machines run 10% faster. Switches: lights within 12."}};
        int[] ic = {AMBER, GREEN, 0xFF60A5FA, 0xFFC084FC};
        for (int i = 0; i < how.length; i++) {
            g.fill(px + 10, y - 1, px + 20, y + 9, 0xFF000000 | ic[i]);
            g.drawString(font, how[i][0], px + 12 + (how[i][0].equals("+") ? 0 : 1), y, 0xFF101820, false);
            g.drawString(font, font.plainSubstrByWidth(how[i][1], pw - 40), px + 25, y, TEXT, false);
            y += 12;
        }
        y += 3;
        // generator table
        g.fill(px + 8, y, px + pw - 8, y + 11, 0x55000000);
        int cName = px + 30, cRange = px + 142, cFuel = px + 200, cPrice = px + pw - 56;
        g.drawString(font, "Generator", cName, y + 2, DIM, false);
        g.drawString(font, "Range", cRange, y + 2, DIM, false);
        g.drawString(font, "Fuel", cFuel, y + 2, DIM, false);
        g.drawString(font, "Price", cPrice, y + 2, DIM, false);
        y += 12;
        String[] fuels = {"coal, wood, jerrycan", "gasoline barrel, jerrycan", "sun + battery bank", "wind, no fuel", "water + coal or wood", "fuel or jet barrel"};
        net.indcomplex.power.Gen[] gens = {net.indcomplex.power.Gen.PORTABLE, net.indcomplex.power.Gen.DIESEL, net.indcomplex.power.Gen.SOLAR,
                net.indcomplex.power.Gen.WIND, net.indcomplex.power.Gen.STEAM, net.indcomplex.power.Gen.GAS};
        for (int i = 0; i < gens.length; i++) {
            var gen = gens[i];
            if (i % 2 == 0) g.fill(px + 8, y - 1, px + pw - 8, y + 10, 0x18FFFFFF);
            var holder = net.indcomplex.power.Power.GENS.get(gen);
            if (holder != null) g.renderFakeItem(new net.minecraft.world.item.ItemStack(holder.get()), px + 11, y - 3);
            g.drawString(font, font.plainSubstrByWidth(gen.type.display, cRange - cName - 4), cName, y, TEXT, false);
            g.drawString(font, gen.range + " blocks", cRange, y, GREEN, false);
            g.drawString(font, font.plainSubstrByWidth(fuels[i], cPrice - cFuel - 4), cFuel, y, DIM, false);
            g.drawString(font, "$" + String.format("%,d", gen.type.price), cPrice, y, AMBER, false);
            y += 12;
        }
        y += 4;
        g.drawString(font, "Your properties", px + 10, y, TEXT, false); y += 12;
        ListTag props = st.getList("props", Tag.TAG_COMPOUND);
        if (!st.contains("props")) g.drawString(font, "Loading...", px + 10, y, DIM, false);
        else if (props.isEmpty()) {
            for (var l : font.split(Component.literal("None yet. Buy a lot or deed at Realty: 3 free days of town power."), pw - 20)) { g.drawString(font, l, px + 10, y, AMBER, false); y += 10; }
        }
        int top = y, bottom = py + ph - 24;
        clip(g, px + 4, top, px + pw - 4, bottom);
        int yy = top - scroll;
        for (int i = 0; i < props.size(); i++) {
            CompoundTag p = props.getCompound(i);
            boolean on = p.getBoolean("on"), sub = p.getBoolean("sub");
            var site = p.getString("site").isEmpty() ? List.<net.minecraft.util.FormattedCharSequence>of() : font.split(Component.literal(p.getString("site")), pw - 28);
            int rh = 34 + site.size() * 9;
            g.fill(px + 8, yy, px + pw - 8, yy + rh, 0x33FFFFFF);
            g.fill(px + 8, yy, px + 11, yy + rh, on ? 0xFF4ADE80 : 0xFFF87171);
            for (int k = 0; k < site.size(); k++) g.drawString(font, site.get(k), px + 16, yy + 33 + k * 9, AMBER, false);
            g.drawString(font, font.plainSubstrByWidth(p.getString("name"), pw - 150), px + 16, yy + 4, TEXT, false);
            String state = on ? (p.getInt("paid") > 0 ? "Power ON, paid" : "Power ON, " + p.getInt("free") + " free day" + (p.getInt("free") == 1 ? "" : "s") + " left") : "Power OFF";
            if (p.getBoolean("own")) state = "Power ON, own generators";
            g.drawString(font, state, px + 16, yy + 15, on ? GREEN : RED, false);
            g.drawString(font, p.getInt("size") + " blocks of land, $" + p.getLong("fee") + " a day", px + 16, yy + 24, DIM, false);
            String key = p.getString("key");
            if (yy + 34 > top && yy < bottom)
                button(g, mx, my, px + pw - 120, yy + 8, 104, 18, sub ? "Cancel town power" : "Order town power", !sub, () -> {
                    CompoundTag c = new CompoundTag(); c.putString("key", key); c.putBoolean("sub", !sub);
                    PacketDistributor.sendToServer(new PowerNet.Act("town_sub", c));
                });
            yy += rh + 4;
        }
        g.disableScissor();
        bar.off = scroll; scroll = bar.set(yy + scroll - top, bottom - top); bar.bar(g, px + pw - 4, top, bottom - top);
        zones.removeIf(z -> z.y() + z.h() > bottom + 20 && z.w() != 46);
        super.draw(g, mx, my, pt);
    }
}
