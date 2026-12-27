/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.aegis;

import net.indcomplex.economy.Money;
import net.indcomplex.turnkey.aegis.AegisAshoreNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Turnkey Aegis Ashore Coastal Defense Station Builder & Station Manager GUI ($4,800,000).
 * Supports mouse-wheel & button scrolling and displays plot name, country, and coordinates.
 */
public class AegisAshoreScreen extends Screen {
    private CompoundTag state = new CompoundTag();
    private int stationScroll = 0;
    private int claimScroll = 0;

    public AegisAshoreScreen(CompoundTag initial) {
        super(Component.literal("Aegis Ashore Coastal Defense"));
        this.state = initial == null ? new CompoundTag() : initial;
    }

    public void apply(CompoundTag d) {
        this.state = d == null ? new CompoundTag() : d;
        rebuildWidgets();
    }

    private int maxStations() { return Math.max(1, Math.min(3, (height - 190) / 26)); }
    private int claimsTop() {
        ListTag stations = state.getList("stations", Tag.TAG_COMPOUND);
        int stRows = Math.max(1, Math.min(maxStations(), stations.size()));
        return 62 + stRows * 24 + 10;
    }
    private int maxClaims() {
        int avail = (height - 46) - (claimsTop() + 16);
        return Math.max(1, avail / 24);
    }

    @Override
    protected void init() {
        clearWidgets();
        int panelW = Math.min(440, width - 24);
        int left = (width - panelW) / 2;

        // Existing Aegis Ashore stations (scrollable)
        ListTag stations = state.getList("stations", Tag.TAG_COMPOUND);
        int stMax = maxStations();
        stationScroll = Mth.clamp(stationScroll, 0, Math.max(0, stations.size() - stMax));
        int y = 58;
        for (int i = 0; i < Math.min(stMax, stations.size() - stationScroll); i++) {
            CompoundTag st = stations.getCompound(i + stationScroll);
            String sid = st.getString("id");
            addRenderableWidget(Button.builder(Component.literal("OPEN CIC"), b -> send("scope", "station", sid))
                    .bounds(left + panelW - 144, y, 70, 18).build());
            addRenderableWidget(Button.builder(Component.literal("RELOAD"), b -> send("reload", "station", sid))
                    .bounds(left + panelW - 70, y, 70, 18).build());
            y += 24;
        }
        if (stations.size() > stMax) {
            Button su = addRenderableWidget(Button.builder(Component.literal("^"), b -> { stationScroll = Math.max(0, stationScroll - 1); rebuildWidgets(); })
                    .bounds(left + panelW - 38, 38, 17, 16).build());
            Button sd = addRenderableWidget(Button.builder(Component.literal("v"), b -> { stationScroll = Math.min(stations.size() - stMax, stationScroll + 1); rebuildWidgets(); })
                    .bounds(left + panelW - 19, 38, 17, 16).build());
            su.active = stationScroll > 0;
            sd.active = stationScroll + stMax < stations.size();
        }

        // Owned land deeds (scrollable)
        int cy = claimsTop();
        ListTag claims = state.getList("claims", Tag.TAG_COMPOUND);
        int clMax = maxClaims();
        claimScroll = Mth.clamp(claimScroll, 0, Math.max(0, claims.size() - clMax));
        if (claims.size() > clMax) {
            Button cu = addRenderableWidget(Button.builder(Component.literal("^"), b -> { claimScroll = Math.max(0, claimScroll - 1); rebuildWidgets(); })
                    .bounds(left + panelW - 38, cy - 2, 17, 15).build());
            Button cd = addRenderableWidget(Button.builder(Component.literal("v"), b -> { claimScroll = Math.min(claims.size() - clMax, claimScroll + 1); rebuildWidgets(); })
                    .bounds(left + panelW - 19, cy - 2, 17, 15).build());
            cu.active = claimScroll > 0;
            cd.active = claimScroll + clMax < claims.size();
        }
        int rowY = cy + 16;
        for (int i = 0; i < Math.min(clMax, claims.size() - claimScroll); i++) {
            CompoundTag cl = claims.getCompound(i + claimScroll);
            int cid = cl.getInt("id");
            boolean canBuild = cl.getBoolean("coastal") && !cl.getBoolean("built") && cl.getInt("w") >= 42 && cl.getInt("d") >= 42;
            Button b = addRenderableWidget(Button.builder(
                    Component.literal(cl.getBoolean("built") ? "BUILT" : "BUILD ($4.8M)"),
                    btn -> {
                        CompoundTag req = new CompoundTag();
                        req.putInt("claim", cid);
                        PacketDistributor.sendToServer(new AegisAshoreNet.Req("build", req));
                    }).bounds(left + panelW - 102, rowY + 2, 102, 18).build());
            b.active = canBuild;
            rowY += 24;
        }

        addRenderableWidget(Button.builder(Component.literal("CLOSE"), b -> onClose())
                .bounds(left + (panelW - 100) / 2, height - 26, 100, 18).build());
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int dir = sy > 0 ? -1 : sy < 0 ? 1 : 0;
        if (dir == 0) return false;
        if (my < claimsTop()) {
            ListTag stations = state.getList("stations", Tag.TAG_COMPOUND);
            int next = Mth.clamp(stationScroll + dir, 0, Math.max(0, stations.size() - maxStations()));
            if (next != stationScroll) { stationScroll = next; rebuildWidgets(); return true; }
        } else {
            ListTag claims = state.getList("claims", Tag.TAG_COMPOUND);
            int next = Mth.clamp(claimScroll + dir, 0, Math.max(0, claims.size() - maxClaims()));
            if (next != claimScroll) { claimScroll = next; rebuildWidgets(); return true; }
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    private void send(String action, String key, String val) {
        CompoundTag req = new CompoundTag();
        req.putString(key, val);
        PacketDistributor.sendToServer(new AegisAshoreNet.Req(action, req));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0xFF07111A);
        int panelW = Math.min(440, width - 24);
        int left = (width - panelW) / 2;
        g.fill(left - 8, 10, left + panelW + 8, height - 6, 0xFF0D1D2B);
        g.renderOutline(left - 8, 10, panelW + 16, height - 16, 0xFF1E3A5F);

        g.drawString(font, "AEGIS ASHORE COASTAL DEFENSE STATION", left, 18, 0xFF67E8F9);
        g.drawString(font, "Cost: " + Money.fmt(state.getLong("cost")) + "  |  Balance: " + Money.fmt(state.getLong("balance")), left, 31, 0xFFE2E8F0);
        g.drawString(font, "SPY-6 1150m Radar + Mk 41 VLS (SM-6) + LRASM/JASSM Pads + Ground Defense", left, 42, 0xFF94A3B8);

        int y = 58;
        ListTag stations = state.getList("stations", Tag.TAG_COMPOUND);
        int stMax = maxStations();
        if (stations.isEmpty()) {
            g.drawString(font, "No Aegis Ashore stations built yet.", left, y + 4, 0xFF94A3B8);
        } else {
            for (int i = 0; i < Math.min(stMax, stations.size() - stationScroll); i++) {
                CompoundTag st = stations.getCompound(i + stationScroll);
                g.drawString(font, st.getString("name") + " (" + st.getInt("x") + ", " + st.getInt("z") + ")", left, y, 0xFF38BDF8);
                g.drawString(font, "SM-6:" + st.getInt("sm6") + "  LRASM:" + st.getInt("lrasm") + "  JASSM:" + st.getInt("jassm"), left, y + 10, 0xFFCBD5E1);
                y += 24;
            }
        }

        int cy = claimsTop();
        ListTag claims = state.getList("claims", Tag.TAG_COMPOUND);
        int clMax = maxClaims();
        String hdr = "OWNED LAND PLOTS (Need 42x42+ Coastal)";
        if (claims.size() > clMax) hdr += " [" + (claimScroll + 1) + "-" + Math.min(claims.size(), claimScroll + clMax) + " of " + claims.size() + "]";
        g.drawString(font, hdr + ":", left, cy, 0xFF67E8F9);

        int rowY = cy + 16;
        if (claims.isEmpty()) {
            g.drawString(font, "Buy coastal land first (Land Market), then build Aegis Ashore here.", left, rowY + 4, 0xFF94A3B8);
        } else {
            int maxTextW = panelW - 110;
            for (int i = 0; i < Math.min(clMax, claims.size() - claimScroll); i++) {
                CompoundTag cl = claims.getCompound(i + claimScroll);
                String tag = cl.getBoolean("built") ? "BUILT" : cl.getBoolean("coastal") ? "COASTAL OK" : "INLAND";
                int col = cl.getBoolean("built") ? 0xFF38BDF8 : cl.getBoolean("coastal") ? 0xFF4ADE80 : 0xFFF59E0B;
                String line1 = font.plainSubstrByWidth(cl.getString("name"), maxTextW);
                String line2 = cl.getInt("w") + "x" + cl.getInt("d") + " at (" + cl.getInt("x") + ", " + cl.getInt("z") + ")  [" + tag + "]";
                g.drawString(font, line1, left, rowY + 1, col);
                g.drawString(font, font.plainSubstrByWidth(line2, maxTextW), left, rowY + 11, 0xFF94A3B8);
                rowY += 24;
            }
        }

        String say = state.getString("say");
        if (!say.isEmpty()) {
            g.drawString(font, font.plainSubstrByWidth(say, panelW), left, height - 42, 0xFFFEF08A);
        }

        super.render(g, mx, my, partial);
    }

    @Override public boolean isPauseScreen() { return false; }

    public static void openOrUpdate(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AegisAshoreScreen s) {
            s.apply(d);
        } else if (d.getBoolean("open")) {
            mc.setScreen(new AegisAshoreScreen(d));
        }
    }
}
