/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.news;

import net.minecraft.client.gui.GuiGraphics;

/** Where one list is scrolled to, plus the Tablet's scrollbar. Units are whatever the caller counts in (rows or pixels). */
public final class Scroll {
    public int off;
    private int total, visible;

    /** Call every frame before drawing the list: keeps the position inside the list. Returns the position. */
    public int set(int total, int visible) {
        this.total = total; this.visible = Math.max(1, visible);
        return off = Math.max(0, Math.min(off, total - this.visible));
    }
    /** Wheel notch: dy is what mouseScrolled got. */
    public void wheel(double dy, int step) { off = Math.max(0, Math.min(off - (int) Math.signum(dy) * step, total - visible)); }
    public boolean more() { return total > visible; }
    /** 3 px bar from y to y+h, only when there is something to scroll. */
    public void bar(GuiGraphics g, int x, int y, int h) {
        if (!more()) return;
        g.fill(x, y, x + 3, y + h, 0x33FFFFFF);
        int th = Math.max(10, h * visible / total), ty = y + (h - th) * off / Math.max(1, total - visible);
        g.fill(x, ty, x + 3, ty + th, 0xFF8FA3C0);
    }
}
