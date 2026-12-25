/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Small flat buttons shared by the console and the video. */
final class Ui {
    private Ui() {}
    static final int H = 13;

    static boolean over(double mx, double my, int x, int y, int w) { return mx >= x && mx < x + w && my >= y && my < y + H; }

    static void button(GuiGraphics g, Font font, int x, int y, int w, String label, boolean on, int mx, int my) {
        g.fill(x, y, x + w, y + H, on ? 0xFF2A7AB8 : over(mx, my, x, y, w) ? 0xE0405870 : 0xC0203040);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + 3, 0xFFFFFFFF, false);
    }

    static void line(GuiGraphics g, Font font, String s, int x, int y, int w, int colour) {
        g.drawString(font, font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - 8) + "...", x, y, colour, false);
    }
}
