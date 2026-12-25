/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.progress;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** Text rows that wrap instead of being cut: heights, how far a list scrolls, and drawing. */
public final class Rows {
    private Rows() {}

    public static List<FormattedCharSequence> wrap(Font font, String text, int room) {
        return text.isEmpty() ? List.of() : font.split(Component.literal(text), Math.max(20, room));
    }

    /** How many rows starting at from fit in space (at least one). */
    public static int fit(int[] heights, int from, int space) {
        int n = 0;
        for (int i = from, used = 0; i < heights.length && used + heights[i] <= space; i++, n++) used += heights[i];
        return from < heights.length ? Math.max(1, n) : 0;
    }

    /** The first row from which the whole rest of the list fits. */
    public static int maxScroll(int[] heights, int space) {
        int i = heights.length;
        for (int used = 0; i > 0 && used + heights[i - 1] <= space; i--) used += heights[i - 1];
        return Math.max(0, Math.min(i, heights.length - 1));
    }

    public static int draw(GuiGraphics g, Font font, List<FormattedCharSequence> lines, int x, int y, int color) {
        for (var l : lines) { g.drawString(font, l, x, y, color, false); y += 10; }
        return y;
    }
}
