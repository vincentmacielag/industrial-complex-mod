/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.landsale;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where the Buy land screen puts its things, in its own 440 x 256 panel. FitScreen scales the whole panel, so what does not overlap here
 * does not overlap at any window size or GUI scale. Kept out of the client package so the server self-check can read it.
 */
public final class LandLayout {
    private LandLayout() {}
    public static final int W = 440, H = 256, MX = 6, MY = 18, VIEW = 230, PX = 244, PW = 190;
    public static final int TEXT = 39, SAID = 196, BOTTOM = 252;
    public static final String TITLE = "Buy land";
    private static final Map<String, int[]> ALL = new LinkedHashMap<>();
    private static int[] at(String label, int x, int y, int w) { int[] r = {x, y, w, 16}; ALL.put(label, r); return r; }
    public static final int[] FITS = at("What fits", 126, 1, 54), SITE = at("Your site", 183, 1, 54),
            PARKS = at("Industrial parks", PX, 1, 87), HUGE = at("Huge land for sale", PX + 89, 1, 101),
            BUY = at("Buy", PX, 198, 112), FLAT = at("Make flat: yes", PX + 114, 198, 76), FIND = at("Find free land", PX, 217, 74), DOCK = at("At my dock", PX + 76, 217, 56), LAND = at("At my land", PX + 134, 217, 56),
            EDGES = at("Show edges", PX, 236, 62), WHERE = at("Where I am", PX + 64, 236, 62), CLOSE = at("Close", PX + 128, 236, 62),
            HOME = at("Home", 70, 1, 44);

    /** the game font's width, near enough (the narrow letters matter) */
    static int width(String s) {
        int n = 0;
        for (char c : s.toCharArray()) n += "i!.,:'|".indexOf(c) >= 0 ? 2 : c == 'l' ? 3 : "It ".indexOf(c) >= 0 ? 4 : "fk".indexOf(c) >= 0 ? 5 : 6;
        return n;
    }

    public static void selfCheck() {
        net.indcomplex.core.Checks.add("landscreen", r -> {
            Map<String, int[]> all = new LinkedHashMap<>(ALL);
            all.put("title", new int[]{MX, 6, width(TITLE), 9});
            all.put("map", new int[]{MX, MY, VIEW, VIEW});
            int i = 0;
            for (LandSize s : LandSize.values()) all.put(s.name(), new int[]{PX + i++ * 38, 20, 36, 16});
            var list = all.entrySet().stream().toList();
            for (int a = 0; a < list.size(); a++) {
                int[] p = list.get(a).getValue(); String name = list.get(a).getKey();
                r.check(name + " is inside the panel", p[0] >= 0 && p[1] >= 0 && p[0] + p[2] <= W && p[1] + p[3] <= H);
                if (ALL.containsKey(name)) r.check(name + " fits its button", width(name) <= p[2] - 2, width(name) + " in " + p[2]);
                for (int b = a + 1; b < list.size(); b++) {
                    int[] q = list.get(b).getValue();
                    r.check(name + " and " + list.get(b).getKey() + " do not overlap", p[0] + p[2] <= q[0] || q[0] + q[2] <= p[0] || p[1] + p[3] <= q[1] || q[1] + q[3] <= p[1]);
                }
            }
            r.done();
        });
    }
}
