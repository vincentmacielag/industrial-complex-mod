/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.automation;

import net.indcomplex.automation.AutomationNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Task tablet GUI: pick what the robot does; links are set by clicking blocks with the tablet. */
public class TaskScreen extends Screen {
    private final CompoundTag d;
    private static final String[] MODES = {"idle", "haul", "tend", "follow", "dock"};

    public TaskScreen(CompoundTag d) { super(Component.translatable("screen.indcomplex.task_tablet")); this.d = d; }

    private boolean robot() { return d.getBoolean("robot"); }

    @Override protected void init() {
        int cx = width / 2, y = height / 2 - 14;
        int cur = d.getInt("mode");
        add(cx - 100, y, "haul", 0, cur == 1);
        add(cx + 2, y, "tend", 1, cur == 2);
        add(cx - 100, y + 24, "follow", 2, cur == 3);
        add(cx + 2, y + 24, "dock", 3, cur == 4);
        add(cx - 100, y + 52, "stop", 4, cur == 0);
        add(cx + 2, y + 52, "clear", 5, false);
        boolean crew = d.getBoolean("crewfix");
        if (crew) {
            addRenderableWidget(Button.builder(Component.literal("All robots: Auto"), bt -> PacketDistributor.sendToServer(new AutomationNet.SetTask(d.getInt("id"), 10))).bounds(cx - 100, y + 104, 98, 20).build());
            addRenderableWidget(Button.builder(Component.literal("All off"), bt -> PacketDistributor.sendToServer(new AutomationNet.SetTask(d.getInt("id"), 11))).bounds(cx + 2, y + 104, 98, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal(!crew ? "Auto-assign (machine, chests, dock)" : d.getBoolean("auto") ? "Auto: ON (press to stop)" : "Auto: OFF (press to start)")
                        .withStyle(!crew || d.getBoolean("auto") ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.WHITE),
                bt -> PacketDistributor.sendToServer(new AutomationNet.SetTask(d.getInt("id"), 6))).bounds(cx - 100, y + 80, 200, 20).build());
    }

    private void add(int x, int y, String key, int action, boolean active) {
        Button b = Button.builder(Component.translatable("screen.indcomplex.task." + key).copy().withStyle(active ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.WHITE),
                bt -> PacketDistributor.sendToServer(new AutomationNet.SetTask(d.getInt("id"), action))).bounds(x, y, 98, 20).build();
        addRenderableWidget(b);
    }

    private static String pos(CompoundTag t, String k) {
        if (!t.contains(k)) return "-";
        BlockPos p = BlockPos.of(t.getLong(k));
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int cx = width / 2, top = height / 2 - 112;
        g.fill(cx - 116, top - 6, cx + 116, height / 2 + 120, 0xE0141A22);
        g.fill(cx - 116, top - 6, cx + 116, top + 14, 0xFFE0A020);
        g.drawCenteredString(font, Component.literal(d.getString("name")), cx, top + 3, 0xFF14181F);
        int bat = d.getInt("bat"), max = Math.max(1, d.getInt("batMax"));
        float f = bat / (float) max;
        g.drawString(font, Component.translatable("screen.indcomplex.task.battery"), cx - 106, top + 20, 0xFFB0C0D0, false);
        g.fill(cx - 40, top + 20, cx + 100, top + 29, 0xFF000000);
        g.fill(cx - 39, top + 21, cx - 39 + (int) (138 * f), top + 28, f < 0.25f ? 0xFFE04030 : f < 0.5f ? 0xFFE0B030 : 0xFF40D060);
        g.drawString(font, Component.translatable("screen.indcomplex.task.now", Component.translatable("screen.indcomplex.task.mode_" + MODES[Math.min(4, d.getInt("mode"))])), cx - 106, top + 34, 0xFFFFFFFF, false);
        g.drawString(font, Component.literal("A: " + pos(d, "a")), cx - 106, top + 46, 0xFF9FB4C8, false);
        g.drawString(font, Component.literal("B: " + pos(d, "b")), cx - 106, top + 56, 0xFF9FB4C8, false);
        g.drawString(font, Component.literal("Dock: " + pos(d, "dock")), cx - 106, top + 66, 0xFF9FB4C8, false);
        String line = d.getString("status").isEmpty() ? d.getString("order") : d.getString("status");
        if (!line.isEmpty()) g.drawString(font, Component.literal(font.plainSubstrByWidth(line, 212)), cx - 106, top + 86, 0xFFFBBF24, false);
        int n = d.getList("machines", Tag.TAG_LONG).size();
        g.drawString(font, Component.translatable("screen.indcomplex.task.machines", n, d.getInt("maxM")), cx - 106, top + 76, 0xFF9FB4C8, false);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
        g.drawCenteredString(font, Component.translatable("screen.indcomplex.task.help"), cx, height / 2 + 112, 0xFF7C8A98);
    }

    @Override public boolean isPauseScreen() { return false; }
}
