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
        int left = Math.max(8, (width - 460) / 2);

        ListTag facs = state.getList("facilities", Tag.TAG_COMPOUND);
        if (selFacIdx >= facs.size()) selFacIdx = 0;
        String facId = facs.isEmpty() ? "" : facs.getCompound(selFacIdx).getString("id");
        String facLabel = facs.isEmpty() ? "No Owned Facilities" : facs.getCompound(selFacIdx).getString("name");

        PatrolData.VehicleSpec spec = PatrolData.CATALOG.get(selTypeIdx % PatrolData.CATALOG.size());

        // Top controls: select building/spot/site, select vehicle type, buy or assign built
        addRenderableWidget(Button.builder(Component.literal("Target: " + trim(facLabel, 22)), b -> {
            if (!facs.isEmpty()) { selFacIdx = (selFacIdx + 1) % facs.size(); rebuildWidgets(); }
        }).bounds(left, 44, 186, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Unit: " + trim(spec.label(), 15)), b -> {
            selTypeIdx = (selTypeIdx + 1) % PatrolData.CATALOG.size();
            rebuildWidgets();
        }).bounds(left + 190, 44, 144, 18).build());

        Button buyBtn = addRenderableWidget(Button.builder(Component.literal("BUY " + Money.fmt(spec.buyCost())), b -> {
            CompoundTag req = new CompoundTag();
            req.putString("fac", facId);
            req.putString("type", spec.id());
            PacketDistributor.sendToServer(new PatrolNet.Req("buy", req));
        }).bounds(left + 338, 44, 122, 18).build());
        buyBtn.active = !facId.isEmpty();

        Button assignBtn = addRenderableWidget(Button.builder(Component.literal("STATION BUILT"), b -> {
            CompoundTag req = new CompoundTag();
            req.putString("fac", facId);
            req.putString("type", spec.id());
            PacketDistributor.sendToServer(new PatrolNet.Req("assign_built", req));
        }).bounds(left, 66, 94, 16).build());
        assignBtn.active = !facId.isEmpty();

        // Bulk positioning & posture controls
        addRenderableWidget(Button.builder(Component.literal("ALL: POST HERE"), b -> PacketDistributor.sendToServer(new PatrolNet.Req("all_post_here", new CompoundTag())))
                .bounds(left + 98, 66, 94, 16).build());
        addRenderableWidget(Button.builder(Component.literal("ALL: TO TARGET"), b -> sendFac("all_move_site", facId, ""))
                .bounds(left + 196, 66, 94, 16).build()).active = !facId.isEmpty();
        addRenderableWidget(Button.builder(Component.literal("PATROL"), b -> sendFac("fac_posture", facId, "PERIMETER_PATROL"))
                .bounds(left + 294, 66, 52, 16).build()).active = !facId.isEmpty();
        addRenderableWidget(Button.builder(Component.literal("DEFEND"), b -> sendFac("fac_roe", facId, "DEFEND_ONLY"))
                .bounds(left + 350, 66, 52, 16).build()).active = !facId.isEmpty();
        addRenderableWidget(Button.builder(Component.literal("HOLD"), b -> sendFac("fac_roe", facId, "HOLD_FIRE"))
                .bounds(left + 406, 66, 54, 16).build()).active = !facId.isEmpty();

        // Stationed vehicle list (up to 6 visible rows)
        ListTag vehs = state.getList("vehicles", Tag.TAG_COMPOUND);
        int y = 98;
        for (int i = 0; i < Math.min(6, vehs.size()); i++) {
            CompoundTag v = vehs.getCompound(i);
            String vid = v.getString("id");
            boolean paused = v.getBoolean("paused");
            addRenderableWidget(Button.builder(Component.literal("POST HERE"), b -> sendId("post_here", vid))
                    .bounds(left + 188, y, 60, 16).build());
            Button moveBtn = addRenderableWidget(Button.builder(Component.literal("TARGET"), b -> {
                CompoundTag req = new CompoundTag();
                req.putString("id", vid);
                req.putString("fac", facId);
                PacketDistributor.sendToServer(new PatrolNet.Req("move_site", req));
            }).bounds(left + 250, y, 44, 16).build());
            moveBtn.active = !facId.isEmpty();
            addRenderableWidget(Button.builder(Component.literal(shortPosture(v.getString("posture"))), b -> sendId("posture", vid))
                    .bounds(left + 296, y, 62, 16).build());
            addRenderableWidget(Button.builder(Component.literal(shortRoe(v.getString("roe"))), b -> sendId("roe", vid))
                    .bounds(left + 360, y, 56, 16).build());
            if (paused) {
                addRenderableWidget(Button.builder(Component.literal("PAY"), b -> sendId("pay", vid))
                        .bounds(left + 418, y, 24, 16).build());
            }
            addRenderableWidget(Button.builder(Component.literal("X"), b -> sendId("recall", vid))
                    .bounds(left + 444, y, 16, 16).build());
            y += 22;
        }

        addRenderableWidget(Button.builder(Component.literal("CLOSE"), b -> onClose())
                .bounds(left + 180, height - 24, 100, 16).build());
    }

    private static String trim(String s, int max) {
        return s.length() <= max ? s : s.substring(0, Math.max(1, max - 2)) + "..";
    }

    private static String shortPosture(String p) {
        if (p.startsWith("Guard")) return "Guard";
        if (p.startsWith("Perimeter")) return "Patrol";
        return "QRF";
    }

    private static String shortRoe(String r) {
        if (r.startsWith("Hold")) return "Hold";
        if (r.startsWith("Defend")) return "Defend";
        return "Free";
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
        int left = Math.max(8, (width - 460) / 2);
        g.fill(left - 8, 10, left + 468, height - 6, 0xFF121F18);
        g.renderOutline(left - 8, 10, 476, height - 16, 0xFF2D4F3C);

        PatrolData.VehicleSpec spec = PatrolData.CATALOG.get(selTypeIdx % PatrolData.CATALOG.size());
        g.drawString(font, "FACILITY GROUND PATROL & ARMORED SECURITY", left, 16, 0xFF86EFAC);
        g.drawString(font, "Balance: " + Money.fmt(state.getLong("balance"))
                + "  |  Daily Wages: " + Money.fmt(state.getLong("totalWage")) + "/day"
                + "  |  Unit Wage: " + Money.fmt(spec.dailyWage()) + "/day", left, 29, 0xFFD1FAE5);

        g.drawString(font, "STATIONED VEHICLES (POST HERE = park where you stand; TARGET = patrol selected building):", left, 86, 0xFF94A3B8);

        ListTag vehs = state.getList("vehicles", Tag.TAG_COMPOUND);
        int y = 98;
        if (vehs.isEmpty()) {
            g.drawString(font, "No vehicles stationed yet. Select a target & Buy or Station Built from inventory.", left, y + 4, 0xFF94A3B8);
        } else {
            for (int i = 0; i < Math.min(6, vehs.size()); i++) {
                CompoundTag v = vehs.getCompound(i);
                boolean paused = v.getBoolean("paused");
                int col = paused ? 0xFFF59E0B : 0xFFE2E8F0;
                g.drawString(font, trim(v.getString("label") + " @ " + v.getString("facName"), 31), left, y + 1, col);
                String loc = v.getBoolean("live")
                        ? "(" + v.getInt("ex") + ", " + v.getInt("ez") + ")"
                        : "unloaded";
                String sub = paused ? "PAUSED: " + trim(v.getString("reason"), 24) : Money.fmt(v.getLong("wage")) + "/d · " + loc;
                g.drawString(font, sub, left, y + 10, paused ? 0xFFFBBF24 : (v.getBoolean("live") ? 0xFF6EE7B7 : 0xFF94A3B8));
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
