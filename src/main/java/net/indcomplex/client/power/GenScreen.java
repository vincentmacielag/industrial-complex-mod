/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.power;

import net.indcomplex.power.PowerNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Generator panel: ON/OFF, fuel time left, range, how many lights it powers. Right-click the generator with fuel to refill. */
public class GenScreen extends Screen {
    private CompoundTag t;
    private int w = 230, h = 168, x, y, tick;
    private Button toggle, one, all;
    private String say = "";
    private boolean sayOk;
    private int sayTill;
    /** Pump buttons take no press before this tick: they move after a purchase, and a double click must not land on the next one. */
    private int hold;
    private boolean oneShown() { return t.getBoolean("pumpSale") && !t.getBoolean("pump"); }
    /** Turbines on this land without a pump, when another one than this is among them. */
    private boolean allShown() { return t.getBoolean("pumpSale") && t.getInt("pumpN") > (t.getBoolean("pump") ? 0 : 1); }

    public GenScreen(CompoundTag t) { super(Component.literal(t.getString("name"))); this.t = t; }
    public void apply(CompoundTag n) {
        t = n;
        if (n.contains("pumpSay")) { say = n.getString("pumpSay"); sayOk = n.getBoolean("pumpOk"); sayTill = tick + 100; hold = tick + 20; }
        if (oneShown() != (one != null) || allShown() != (all != null)) { hold = tick + 20; rebuildWidgets(); } else label();
    }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        h = 168 + (oneShown() ? 22 : 0) + (allShown() ? 22 : 0);
        x = (width - w) / 2; y = (height - h) / 2;
        int by = y + 134;
        one = !oneShown() ? null : addRenderableWidget(Button.builder(Component.literal(""), b -> { if (tick >= hold) buy("pump_one", t.getLong("pumpPrice")); }).bounds(x + 10, by, w - 20, 20).build());
        if (one != null) by += 22;
        all = !allShown() ? null : addRenderableWidget(Button.builder(Component.literal(""), b -> askAll()).bounds(x + 10, by, w - 20, 20).build());
        toggle = addRenderableWidget(Button.builder(Component.literal(""), b -> send("gen_toggle")).bounds(x + 10, y + h - 30, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Show range"), b -> RangeOverlay.show(net.minecraft.core.BlockPos.of(t.getLong("pos")), t.getInt("range"), t.getBoolean("on"))).bounds(x + 116, y + h - 30, 62, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(x + 182, y + h - 30, 38, 20).build());
        label();
    }
    private void buy(String a, long shown) { hold = tick + 20; CompoundTag c = new CompoundTag(); c.putLong("pos", t.getLong("pos")); c.putLong("shown", shown); PacketDistributor.sendToServer(new PowerNet.Act(a, c)); }
    /** Many pumps at once is a lot of money that never comes back: ask first. */
    private void askAll() {
        if (tick < hold) return;
        int n = t.getInt("pumpN");
        long price = t.getLong("pumpAll");
        var ask = new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            hold = tick + 20;
            if (yes) buy("pump_all", price);
        }, Component.literal("Install " + n + (n == 1 ? " water pump" : " water pumps") + " for " + net.indcomplex.economy.Money.fmt(price) + "?"),
            Component.literal(t.getString("pumpPayer") + " You cannot get this money back."), Component.literal("Install"), Component.literal("Cancel"));
        minecraft.setScreen(ask);
        ask.setDelay(20);   // after setScreen: the buttons must exist
    }
    private void pumpButton(Button b, String text, String why) {
        if (b == null) return;
        b.setMessage(Component.literal(text));
        b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(why.isEmpty() ? "Keeps the boiler full for good: no water buckets. " + t.getString("pumpPayer") : why)));
        b.active = why.isEmpty();
    }
    private void label() {
        pumpButton(one, "Install water pump " + net.indcomplex.economy.Money.fmt(t.getLong("pumpPrice")), t.getString("pumpWhy"));
        pumpButton(all, (t.getBoolean("pump") ? "Install on " + t.getInt("pumpN") + " more here " : "Install on all " + t.getInt("pumpN") + " turbines here ") + net.indcomplex.economy.Money.fmt(t.getLong("pumpAll")), t.getString("pumpAllWhy"));
        if (toggle != null) { toggle.setMessage(Component.literal(t.getBoolean("enabled") ? "Switch OFF" : "Switch ON")); net.indcomplex.client.MenuUi.why(toggle, t.getBoolean("mine"), "Only its owner can switch it."); }
    }
    private void send(String a) { CompoundTag c = new CompoundTag(); c.putLong("pos", t.getLong("pos")); PacketDistributor.sendToServer(new PowerNet.Act(a, c)); }
    @Override public void tick() { if (++tick % 15 == 0) send("gen_refresh"); }

    private void bar(GuiGraphics g, int bx, int by, int bw, float f, int col) {
        g.fill(bx, by, bx + bw, by + 7, 0xFF0A0E16);
        g.fill(bx + 1, by + 1, bx + 1 + Math.round((bw - 2) * Math.max(0, Math.min(1, f))), by + 6, col);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }   // no blur over the panel
    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x66000000);
        g.fillGradient(x, y, x + w, y + h, 0xFF16263F, 0xFF0B1220);
        g.fill(x, y, x + w, y + 14, 0xFF0C1016);
        g.drawString(font, title, x + 6, y + 3, 0xFFFFFFFF, false);
        boolean on = t.getBoolean("on"), enabled = t.getBoolean("enabled");
        String why = t.getString("why");
        int col = on ? 0xFF4ADE80 : enabled ? 0xFFFBBF24 : 0xFF9AA4B0;
        g.fill(x + 10, y + 22, x + 18, y + 30, col);
        g.drawString(font, on ? "RUNNING" : !enabled ? "SWITCHED OFF" : why.isEmpty() ? "STOPPED" : why, x + 24, y + 22, col, false);
        int yy = y + 38;
        int n = t.getInt("lights");
        boolean site = !t.getString("site").isEmpty();
        if (site) {
            boolean all = t.getBoolean("covered");
            g.drawString(font, all ? "Powers the whole site, no range" : "Not enough for the whole site yet", x + 10, yy, all ? 0xFF4ADE80 : 0xFFFBBF24, false); yy += 12;
            g.drawString(font, font.plainSubstrByWidth(t.getString("site").replaceAll(",.*", "") + " on this site", w - 20), x + 10, yy, 0xFFE6EAF0, false); yy += 12;
        } else {
            g.drawString(font, "Range: " + t.getInt("range") + " blocks (all directions)", x + 10, yy, 0xFFE6EAF0, false); yy += 12;
            g.drawString(font, "Powering " + n + " light" + (n == 1 ? "" : "s") + " now", x + 10, yy, 0xFFE6EAF0, false); yy += 12;
        }
        boolean free = t.getBoolean("free");
        int tier = t.getInt("tier");
        if (!free) {
            int fuel = t.getInt("fuel"), cap = Math.max(1, t.getInt("cap"));
            g.drawString(font, "Fuel left: " + PowerNet.timeText(fuel), x + 10, yy, 0xFFE6EAF0, false); yy += 10;
            bar(g, x + 10, yy, w - 20, fuel / (float) cap, 0xFFE8A020); yy += 11;
            if (tier == 4 && t.getBoolean("pump")) { g.drawString(font, "Water: pump installed", x + 10, yy, 0xFF4ADE80, false); yy += 12; }
            else if (tier == 4) {
                int wt = t.getInt("water");
                g.drawString(font, "Water left: " + PowerNet.timeText(wt), x + 10, yy, 0xFFE6EAF0, false); yy += 10;
                bar(g, x + 10, yy, w - 20, wt / (float) cap, 0xFF3B82F6); yy += 11;
            }
            if (tick < sayTill) {
                for (var part : font.split(Component.literal(say), w - 20)) { g.drawString(font, part, x + 10, yy, sayOk ? 0xFF4ADE80 : 0xFFFBBF24, false); yy += 10; }
            } else {
                g.drawString(font, "Refill: right-click it holding", x + 10, yy, 0xFF8794A8, false); yy += 10;
                g.drawString(font, font.plainSubstrByWidth(t.getString("fuelText"), w - 20), x + 10, yy, 0xFF8794A8, false);
            }
        } else if (tier == 2) {
            int bat = t.getInt("bat"), charge = t.getInt("charge"), cap = t.getInt("cap");
            g.drawString(font, bat == 0 ? "No Battery Bank: runs in daylight only" : "Battery: " + bat + " bank" + (bat > 1 ? "s" : "") + ", " + PowerNet.timeText(charge) + " stored", x + 10, yy, 0xFFE6EAF0, false); yy += 10;
            bar(g, x + 10, yy, w - 20, cap == 0 ? 0 : charge / (float) cap, 0xFF4ADE80); yy += 11;
            g.drawString(font, "Put Battery Banks touching the array", x + 10, yy, 0xFF8794A8, false);
        } else {
            g.drawString(font, "Needs no fuel. Open sky above it,", x + 10, yy, 0xFF8794A8, false); yy += 10;
            g.drawString(font, "and it stops in thunderstorms.", x + 10, yy, 0xFF8794A8, false);
        }
        super.render(g, mx, my, pt);
    }
}
