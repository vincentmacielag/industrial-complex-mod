/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.groundpatrol;

import net.indcomplex.economy.Money;
import net.indcomplex.groundpatrol.PatrolData;
import net.indcomplex.groundpatrol.PatrolNet;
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
 * Facility Ground Patrol Vehicle Manager GUI.
 * Lets players buy OR assign built armored vehicles to any owned facility, military base, shipyard,
 * or Aegis Ashore station, control Posture & ROE per vehicle or per facility, and manage daily crew wages.
 */
public class PatrolScreen extends Screen {
    private CompoundTag state = new CompoundTag();
    private int selFacIdx = 0;
    private int selTypeIdx = 0;

    public PatrolScreen(CompoundTag initial) {
        super(Component.literal("Facility Ground Patrol"));
        this.state = initial == null ? new CompoundTag() : initial;
    }

    public void apply(CompoundTag d) {
        this.state = d == null ? new CompoundTag() : d;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = Math.max(16, (width - 430) / 2);

        ListTag facs = state.getList("facilities", Tag.TAG_COMPOUND);
        if (selFacIdx >= facs.size()) selFacIdx = 0;
        String facId = facs.isEmpty() ? "" : facs.getCompound(selFacIdx).getString("id");
        String facLabel = facs.isEmpty() ? "No Owned Facilities" : facs.getCompound(selFacIdx).getString("name");

        PatrolData.VehicleSpec spec = PatrolData.CATALOG.get(selTypeIdx % PatrolData.CATALOG.size());

        // Top controls: select facility, select vehicle type, buy or assign built
        addRenderableWidget(Button.builder(Component.literal("Site: " + facLabel), b -> {
            if (!facs.isEmpty()) { selFacIdx = (selFacIdx + 1) % facs.size(); rebuildWidgets(); }
        }).bounds(left, 44, 155, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Unit: " + spec.label()), b -> {
            selTypeIdx = (selTypeIdx + 1) % PatrolData.CATALOG.size();
            rebuildWidgets();
        }).bounds(left + 159, 44, 145, 18).build());

        Button buyBtn = addRenderableWidget(Button.builder(Component.literal("BUY " + Money.fmt(spec.buyCost())), b -> {
            CompoundTag req = new CompoundTag();
            req.putString("fac", facId);
            req.putString("type", spec.id());
            PacketDistributor.sendToServer(new PatrolNet.Req("buy", req));
        }).bounds(left + 308, 44, 122, 18).build());
        buyBtn.active = !facId.isEmpty();

        Button assignBtn = addRenderableWidget(Button.builder(Component.literal("STATION BUILT (INV)"), b -> {
            CompoundTag req = new CompoundTag();
            req.putString("fac", facId);
            req.putString("type", spec.id());
            PacketDistributor.sendToServer(new PatrolNet.Req("assign_built", req));
        }).bounds(left, 66, 140, 16).build());
        assignBtn.active = !facId.isEmpty();

        // Per-facility bulk controls
        addRenderableWidget(Button.builder(Component.literal("ALL: PATROL"), b -> sendFac("fac_posture", facId, "PERIMETER_PATROL"))
                .bounds(left + 146, 66, 86, 16).build()).active = !facId.isEmpty();
        addRenderableWidget(Button.builder(Component.literal("ALL: DEFEND"), b -> sendFac("fac_roe", facId, "DEFEND_ONLY"))
                .bounds(left + 236, 66, 92, 16).build()).active = !facId.isEmpty();
        addRenderableWidget(Button.builder(Component.literal("ALL: HOLD FIRE"), b -> sendFac("fac_roe", facId, "HOLD_FIRE"))
                .bounds(left + 332, 66, 98, 16).build()).active = !facId.isEmpty();

        // Stationed vehicle list (up to 6 visible rows)
        ListTag vehs = state.getList("vehicles", Tag.TAG_COMPOUND);
        int y = 98;
        for (int i = 0; i < Math.min(6, vehs.size()); i++) {
            CompoundTag v = vehs.getCompound(i);
            String vid = v.getString("id");
            boolean paused = v.getBoolean("paused");
            addRenderableWidget(Button.builder(Component.literal(v.getString("posture")), b -> sendId("posture", vid))
                    .bounds(left + 195, y, 86, 16).build());
            addRenderableWidget(Button.builder(Component.literal(v.getString("roe")), b -> sendId("roe", vid))
                    .bounds(left + 284, y, 74, 16).build());
            if (paused) {
                addRenderableWidget(Button.builder(Component.literal("PAY"), b -> sendId("pay", vid))
                        .bounds(left + 362, y, 32, 16).build());
            }
            addRenderableWidget(Button.builder(Component.literal("X"), b -> sendId("recall", vid))
                    .bounds(left + 398, y, 22, 16).build());
            y += 22;
        }

        addRenderableWidget(Button.builder(Component.literal("CLOSE"), b -> onClose())
                .bounds(left + 165, height - 24, 100, 16).build());
    }

    private void sendId(String action, String id) {
        CompoundTag req = new CompoundTag();
        req.putString("id", id);
        PacketDistributor.sendToServer(new PatrolNet.Req(action, req));
    }

    private void sendFac(String action, String facId, String val) {
        CompoundTag req = new CompoundTag();
        req.putString("fac", facId);
        req.putString("val", val);
        PacketDistributor.sendToServer(new PatrolNet.Req(action, req));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0xFF0A120E);
        int left = Math.max(16, (width - 430) / 2);
        g.fill(left - 8, 10, left + 438, height - 6, 0xFF121F18);
        g.renderOutline(left - 8, 10, 446, height - 16, 0xFF2D4F3C);

        PatrolData.VehicleSpec spec = PatrolData.CATALOG.get(selTypeIdx % PatrolData.CATALOG.size());
        g.drawString(font, "FACILITY GROUND PATROL & ARMORED SECURITY", left, 16, 0xFF86EFAC);
        g.drawString(font, "Balance: " + Money.fmt(state.getLong("balance"))
                + "  |  Daily Wages: " + Money.fmt(state.getLong("totalWage")) + "/day"
                + "  |  Unit Wage: " + Money.fmt(spec.dailyWage()) + "/day", left, 29, 0xFFD1FAE5);

        g.drawString(font, "STATIONED VEHICLES (Never shoots friends/neutrals/company; pauses safely if unpaid):", left, 86, 0xFF94A3B8);

        ListTag vehs = state.getList("vehicles", Tag.TAG_COMPOUND);
        int y = 98;
        if (vehs.isEmpty()) {
            g.drawString(font, "No vehicles stationed yet. Select a site & Buy or Station Built from inventory.", left, y + 4, 0xFF94A3B8);
        } else {
            for (int i = 0; i < Math.min(6, vehs.size()); i++) {
                CompoundTag v = vehs.getCompound(i);
                boolean paused = v.getBoolean("paused");
                int col = paused ? 0xFFF59E0B : 0xFFE2E8F0;
                g.drawString(font, v.getString("label") + " @ " + v.getString("facName"), left, y + 1, col);
                String sub = paused ? "PAUSED: " + v.getString("reason") : Money.fmt(v.getLong("wage")) + "/day";
                g.drawString(font, sub, left, y + 10, paused ? 0xFFFBBF24 : 0xFF6EE7B7);
                y += 22;
            }
        }

        String say = state.getString("say");
        if (!say.isEmpty()) {
            g.drawString(font, say, left, height - 38, 0xFFFEF08A);
        }

        super.render(g, mx, my, partial);
    }

    @Override public boolean isPauseScreen() { return false; }

    public static void openOrUpdate(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PatrolScreen s) {
            s.apply(d);
        } else if (d.getBoolean("open")) {
            mc.setScreen(new PatrolScreen(d));
        }
    }
}
