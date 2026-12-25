/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.fixtures;

import net.indcomplex.client.property.RealtyClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;

public class DirectoryScreen extends Screen {
    private static final int ROW = 26, W = 320;
    private final ListTag rows;
    private int first;

    public DirectoryScreen(CompoundTag t) { super(Component.translatable("fixtures.indcomplex.directory")); this.rows = t.getList("rows", 10); }

    private int perPage() { return Math.max(1, (height - 80) / ROW); }
    private int left() { return (width - Math.min(W, width - 10)) / 2; }
    private int wide() { return Math.min(W, width - 10); }

    @Override protected void init() {
        first = Math.max(0, Math.min(first, rows.size() - perPage()));
        int y = 34;
        for (int i = first; i < Math.min(rows.size(), first + perPage()); i++, y += ROW) {
            CompoundTag r = rows.getCompound(i);
            addRenderableWidget(Button.builder(Component.translatable("fixtures.indcomplex.directory.show"), b -> go(r)).bounds(left() + wide() - 108, y + 2, 104, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(width / 2 - 50, height - 28, 100, 20).build());
    }

    private void go(CompoundTag r) {
        String name = r.getString("name");
        RealtyClient.setWaypoint(new BlockPos(r.getInt("x"), r.getInt("y"), r.getInt("z")), name);
        onClose();
        if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.displayClientMessage(Component.translatable("fixtures.indcomplex.directory.set", name), true);
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int was = first;
        first = Math.max(0, Math.min(rows.size() - perPage(), first - (int) Math.signum(sy)));
        if (first != was) rebuildWidgets();
        return true;
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(font, title, width / 2, 16, 0xFFFFD37A);
        if (rows.isEmpty()) g.drawCenteredString(font, Component.translatable("fixtures.indcomplex.directory.none"), width / 2, 60, 0xFFB0B8C8);
        int y = 34;
        for (int i = first; i < Math.min(rows.size(), first + perPage()); i++, y += ROW) {
            CompoundTag r = rows.getCompound(i);
            g.drawString(font, r.getString("name") + "  (" + r.getInt("d") + " m)", left() + 4, y + 3, 0xFFFFFFFF);
            g.drawString(font, fit(r.getString("what"), wide() - 120), left() + 4, y + 14, 0xFF9AA8BE);
        }
        if (rows.size() > perPage()) {
            int h = perPage() * ROW, bh = Math.max(12, h * perPage() / rows.size()), by = 34 + (h - bh) * first / (rows.size() - perPage());
            g.fill(left() + wide() + 2, 34, left() + wide() + 4, 34 + h, 0xFF202836);
            g.fill(left() + wide() + 2, by, left() + wide() + 4, by + bh, 0xFF7A8CAA);
        }
    }

    private String fit(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("...")).stripTrailing() + "..."; }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        g.fill(left() - 6, 8, left() + wide() + 8, height - 34, 0xD0101826);
    }

    @Override public boolean isPauseScreen() { return false; }
}
