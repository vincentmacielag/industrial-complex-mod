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
    private Button toggle;

    public GenScreen(CompoundTag t) { super(Component.literal(t.getString("name"))); this.t = t; }
    public void apply(CompoundTag n) { t = n; label(); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        x = (width - w) / 2; y = (height - h) / 2;
        toggle = addRenderableWidget(Button.builder(Component.literal(""), b -> send("gen_toggle")).bounds(x + 10, y + h - 30, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Show range"), b -> RangeOverlay.show(net.minecraft.core.BlockPos.of(t.getLong("pos")), t.getInt("range"), t.getBoolean("on"))).bounds(x + 116, y + h - 30, 62, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(x + 182, y + h - 30, 38, 20).build());
        label();
    }
    private void label() { if (toggle != null) { toggle.setMessage(Component.literal(t.getBoolean("enabled") ? "Switch OFF" : "Switch ON")); net.indcomplex.client.MenuUi.why(toggle, t.getBoolean("mine"), "Only its owner can switch it."); } }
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
            if (tier == 4) {
                int wt = t.getInt("water");
                g.drawString(font, "Water left: " + PowerNet.timeText(wt), x + 10, yy, 0xFFE6EAF0, false); yy += 10;
                bar(g, x + 10, yy, w - 20, wt / (float) cap, 0xFF3B82F6); yy += 11;
            }
            g.drawString(font, "Refill: right-click it holding", x + 10, yy, 0xFF8794A8, false); yy += 10;
            g.drawString(font, font.plainSubstrByWidth(t.getString("fuelText"), w - 20), x + 10, yy, 0xFF8794A8, false);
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
