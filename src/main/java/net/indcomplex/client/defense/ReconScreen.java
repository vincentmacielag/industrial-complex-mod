/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.defense;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Satellite console: scrolling list of structures the recon satellite can see. */
public class ReconScreen extends Screen {
    private final List<String> lines;
    private int scroll;

    public ReconScreen(List<String> lines) { super(Component.literal("Satellite Console")); this.lines = lines; }

    @Override protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(width / 2 - 30, height - 28, 60, 18).build());
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Math.max(0, Math.min(Math.max(0, lines.size() - 14), scroll - (int) Math.signum(sy)));
        return true;
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int w = 280, x = (width - w) / 2, y = 24, h = height - 60;
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF0A1A12);
        g.fill(x, y, x + w, y + h, 0xE0102018);
        g.drawCenteredString(font, "SATELLITE RECON UPLINK", width / 2, y + 6, 0xFF38C06A);
        g.drawCenteredString(font, lines.size() + " structures detected", width / 2, y + 17, 0xFF88A090);
        int ly = y + 32;
        if (lines.isEmpty()) g.drawCenteredString(font, "Nothing in range.", width / 2, ly, 0xFFCCCCCC);
        for (int i = scroll; i < lines.size() && ly < y + h - 10; i++, ly += 11) g.drawString(font, lines.get(i), x + 10, ly, 0xFFE8F0E8, false);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
    }
}
