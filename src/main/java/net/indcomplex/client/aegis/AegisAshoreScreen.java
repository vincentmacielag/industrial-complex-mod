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
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Turnkey Aegis Ashore Coastal Defense Station Builder & Station Manager GUI ($4,800,000).
 */
public class AegisAshoreScreen extends Screen {
    private CompoundTag state = new CompoundTag();

    public AegisAshoreScreen(CompoundTag initial) {
        super(Component.literal("Aegis Ashore Coastal Defense"));
        this.state = initial == null ? new CompoundTag() : initial;
    }

    public void apply(CompoundTag d) {
        this.state = d == null ? new CompoundTag() : d;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = Math.max(20, (width - 400) / 2);
        int y = 56;

        // Existing Aegis Ashore stations
        ListTag stations = state.getList("stations", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(4, stations.size()); i++) {
            CompoundTag st = stations.getCompound(i);
            String sid = st.getString("id");
            addRenderableWidget(Button.builder(Component.literal("OPEN CIC"), b -> send("scope", "station", sid))
                    .bounds(left + 250, y, 70, 18).build());
            addRenderableWidget(Button.builder(Component.literal("RELOAD"), b -> send("reload", "station", sid))
                    .bounds(left + 324, y, 70, 18).build());
            y += 24;
        }

        // Owned coastal land deeds
        y = Math.max(y + 24, 150);
        ListTag claims = state.getList("claims", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(5, claims.size()); i++) {
            CompoundTag cl = claims.getCompound(i);
            int cid = cl.getInt("id");
            boolean canBuild = cl.getBoolean("coastal") && !cl.getBoolean("built") && cl.getInt("w") >= 42 && cl.getInt("d") >= 42;
            Button b = addRenderableWidget(Button.builder(
                    Component.literal(cl.getBoolean("built") ? "BUILT" : "BUILD ($4.8M)"),
                    btn -> {
                        CompoundTag req = new CompoundTag();
                        req.putInt("claim", cid);
                        PacketDistributor.sendToServer(new AegisAshoreNet.Req("build", req));
                    }).bounds(left + 290, y, 104, 18).build());
            b.active = canBuild;
            y += 22;
        }

        addRenderableWidget(Button.builder(Component.literal("CLOSE"), b -> onClose())
                .bounds(left + 150, height - 28, 100, 18).build());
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
        int left = Math.max(20, (width - 400) / 2);
        g.fill(left - 8, 12, left + 408, height - 8, 0xFF0D1D2B);
        g.renderOutline(left - 8, 12, 416, height - 20, 0xFF1E3A5F);

        g.drawString(font, "AEGIS ASHORE COASTAL DEFENSE STATION", left, 20, 0xFF67E8F9);
        g.drawString(font, "Cost: " + Money.fmt(state.getLong("cost")) + "  |  Balance: " + Money.fmt(state.getLong("balance")), left, 34, 0xFFE2E8F0);
        g.drawString(font, "SPY-6 1150m Radar + Mk 41 VLS (SM-6) + LRASM/JASSM Pads + Ground Defense", left, 44, 0xFF94A3B8);

        int y = 58;
        ListTag stations = state.getList("stations", Tag.TAG_COMPOUND);
        if (stations.isEmpty()) {
            g.drawString(font, "No Aegis Ashore stations built yet.", left, y + 4, 0xFF94A3B8);
        } else {
            for (int i = 0; i < Math.min(4, stations.size()); i++) {
                CompoundTag st = stations.getCompound(i);
                g.drawString(font, st.getString("name") + " (" + st.getInt("x") + "," + st.getInt("z") + ")", left, y, 0xFF38BDF8);
                g.drawString(font, "SM-6:" + st.getInt("sm6") + " LRASM:" + st.getInt("lrasm") + " JASSM:" + st.getInt("jassm"), left, y + 10, 0xFFCBD5E1);
                y += 24;
            }
        }

        int cy = Math.max(y + 12, 138);
        g.drawString(font, "OWNED LAND DEEDS (Need 42x42+ Coastal Land):", left, cy, 0xFF67E8F9);
        cy += 14;
        ListTag claims = state.getList("claims", Tag.TAG_COMPOUND);
        if (claims.isEmpty()) {
            g.drawString(font, "Buy coastal land first (Land Market), then build Aegis Ashore here.", left, cy, 0xFF94A3B8);
        } else {
            for (int i = 0; i < Math.min(5, claims.size()); i++) {
                CompoundTag cl = claims.getCompound(i);
                String tag = cl.getBoolean("coastal") ? "COASTAL OK" : "INLAND";
                int col = cl.getBoolean("coastal") ? 0xFF4ADE80 : 0xFFF59E0B;
                g.drawString(font, cl.getString("name") + " " + cl.getInt("w") + "x" + cl.getInt("d") + " [" + tag + "]", left, cy + 4, col);
                cy += 22;
            }
        }

        String say = state.getString("say");
        if (!say.isEmpty()) {
            g.drawString(font, say, left, height - 44, 0xFFFEF08A);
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
