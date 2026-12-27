/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.graphics;

import net.indcomplex.client.news.FitScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** One short note, once: where the shader packs are. */
final class GraphicsNote extends FitScreen {
    private static final int W = 260, H = 84;
    GraphicsNote() { super(Component.literal("Better graphics")); }

    @Override protected void init() { fit(W, H); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { GraphicsClient.done(); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(x, y, x + W, y + H, 0xF0161B22);
        g.fill(x, y, x + W, y + 16, 0xFF26313F);
        g.drawString(font, "Better graphics", x + 6, y + 4, 0xFFFFFF, false);
        int ty = y + 22;
        for (var l : font.split(Component.literal("Industrial Complex looks best with a shader pack: real shadows, water and light. The Graphics page helps you pick one. You find it on the Tablet at any time."), W - 14)) { g.drawString(font, l, x + 7, ty, 0xC0C8D0, false); ty += 10; }
        GraphicsScreen.button(g, font, x + W - 180, y + H - 18, 104, "Open Graphics", true, false, mx, my);
        GraphicsScreen.button(g, font, x + W - 70, y + H - 18, 64, "Close", true, false, mx, my);
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (b != 0) return false;
        int x = (width - W) / 2, y = (height - H) / 2;
        if (my < y + H - 18 || my >= y + H - 5) return false;
        if (mx >= x + W - 180 && mx < x + W - 76) { GraphicsClient.open(); return true; }
        if (mx >= x + W - 70 && mx < x + W - 6) { onClose(); return true; }
        return false;
    }
}
