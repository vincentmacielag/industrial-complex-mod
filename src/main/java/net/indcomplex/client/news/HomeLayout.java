/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.news;

/**
 * Where everything on the Tablet's home screen goes. Plain numbers only (no Minecraft classes), so tools/tablet_check.py can run
 * main() below for every window size: each app must be reachable and nothing may lie under the buttons or the ticker.
 * From top to bottom: status bar, scrolling page (news card + app tiles), button row (Spawn, Back), stock ticker.
 */
public record HomeLayout(int px, int py, int pw, int ph, int vx, int vy, int vw, int vh, int cols, int cell, int dockY, int tickY, int contentH,
                         int[] colOf, int[] yOf, int[] headY) {
    public static final int STATUS = 13, TICKER = 14, DOCK = 18, CARD_Y = 6, CARD_H = 62, TILE = 38, ROW = TILE + 20, LABEL = 12, BAR = 4;
    public static final int HEAD = 11;

    /** groups = how many apps each group has; every group starts a row of its own under its name. */
    public static HomeLayout of(int width, int height, int[] groups, int widestLabel) {
        int pw = Math.min(width - 14, 430), ph = Math.min(height - 14, 262), px = (width - pw) / 2, py = (height - ph) / 2;
        int tickY = py + ph - TICKER, dockY = tickY - DOCK, vy = py + STATUS;
        int vx = px + 8, vw = pw - 16 - BAR - 2;
        int apps = 0;
        for (int n : groups) apps += n;
        int cols = Math.max(1, Math.min(Math.min(apps, 7), vw / Math.max(TILE + 14, widestLabel + 2)));
        int[] colOf = new int[apps], yOf = new int[apps], headY = new int[groups.length];
        int y = CARD_Y + CARD_H + 5, i = 0;
        for (int g = 0; g < groups.length; g++) {
            headY[g] = y;
            int top = y + (groups.length > 1 ? HEAD : 0) + 6;
            for (int k = 0; k < groups[g]; k++, i++) { colOf[i] = k % cols; yOf[i] = top + (k / cols) * ROW; }
            y = top + ((groups[g] + cols - 1) / cols) * ROW - 6;
        }
        return new HomeLayout(px, py, pw, ph, vx, vy, vw, dockY - vy, cols, vw / cols, dockY, tickY, y + 6, colOf, yOf, headY);
    }

    public int maxScroll() { return Math.max(0, contentH - vh); }
    public int clamp(int scroll) { return Math.max(0, Math.min(maxScroll(), scroll)); }
    public int tileX(int i) { return vx + (vw - cols * cell) / 2 + colOf[i] * cell + (cell - TILE) / 2; }
    /** Screen y of tile i at this scroll. */
    public int tileY(int i, int scroll) { return vy - scroll + yOf[i]; }
    public boolean inView(int y, int h) { return y + h > vy && y < vy + vh; }
    public int barX() { return px + pw - 4 - BAR; }
    public int thumbH() { return Math.max(14, vh * vh / Math.max(1, contentH)); }
    public int thumbY(int scroll) { return vy + (vh - thumbH()) * scroll / Math.max(1, maxScroll()); }
    /** Scroll for a mouse at y holding the scrollbar. */
    public int scrollAt(double y) { return clamp((int) Math.round((y - vy - thumbH() / 2.0) * maxScroll() / Math.max(1, vh - thumbH()))); }

    /** Self-check: args = widest label in px, number of apps today. Prints the problems; exit code 1 if there are any. */
    public static void main(String[] a) {
        int widest = Integer.parseInt(a[0]), today = Integer.parseInt(a[1]), bad = 0, sizes = 0;
        for (int w = 320; w <= 1300; w += w < 480 ? 1 : 37) for (int h = 240; h <= 760; h += h < 300 ? 1 : 23) for (int n : new int[]{5, today, today + 1, today + 9, 60}) {
            int[] groups = new int[6];
            for (int i = 0; i < n; i++) groups[i % 6]++;
            HomeLayout l = of(w, h, groups, widest); sizes++;
            String at = w + "x" + h + " with " + n + " apps: ";
            if (l.px < 6 || l.py < 6) { bad++; System.out.println("FLAG TABLET " + at + "the case runs off the screen"); }
            if (l.vy + l.vh > l.dockY || l.dockY + DOCK > l.tickY || l.tickY + TICKER > l.py + l.ph) { bad++; System.out.println("FLAG TABLET " + at + "page, buttons and ticker overlap"); }
            if (l.vh < ROW) { bad++; System.out.println("FLAG TABLET " + at + "no room for one row of apps"); }
            if (l.cols > 1 && l.cell < widest) { bad++; System.out.println("FLAG TABLET " + at + "labels run into each other"); }
            if (l.vx + l.vw > l.barX()) { bad++; System.out.println("FLAG TABLET " + at + "scrollbar on top of the apps"); }
            for (int i = 0; i < n; i++) {
                int s = l.clamp(l.yOf[i] - 6);   // scrolled so this row is at the top, or as far as it goes
                int y = l.tileY(i, s), x = l.tileX(i);
                if (y - 5 < l.vy || y + TILE + LABEL > l.vy + l.vh || x < l.vx || x + TILE > l.vx + l.vw) { bad++; System.out.println("FLAG TABLET " + at + "app " + (i + 1) + " cannot be scrolled into view"); break; }
            }
        }
        System.out.println("tablet home: " + sizes + " layouts, " + bad + " problems");
        if (bad > 0) System.exit(1);
    }
}
