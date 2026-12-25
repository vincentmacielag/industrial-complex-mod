/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class OilShapes {
    private OilShapes() {}

    private static final Map<UnitKind, List<int[]>> CACHE = new EnumMap<>(UnitKind.class);

    public static synchronized List<int[]> cells(UnitKind k) {
        return CACHE.computeIfAbsent(k, OilShapes::build);
    }

    private static List<int[]> build(UnitKind k) {
        Set<List<Integer>> s = new LinkedHashSet<>();
        switch (k) {
            case CRUDE_UNIT -> {
                round(s, 3.5, 4, 1.7, 0, 21);
                round(s, 8, 3.5, 1.2, 0, 15);
                box(s, 10, 0, 7, 13, 5, 10);
                box(s, 11, 6, 8, 12, 17, 9);
                box(s, 1, 0, 9, 6, 2, 10);
            }
            case CRACKER -> {
                round(s, 3.5, 4.5, 2.3, 0, 11);
                round(s, 9, 3.5, 1.4, 0, 17);
                box(s, 8, 0, 7, 11, 2, 9);
            }
            case HYDRO -> {
                round(s, 2.8, 3.2, 1.5, 0, 11);
                round(s, 7, 3.2, 1.5, 0, 13);
                box(s, 8, 0, 6, 11, 3, 9);
                box(s, 1, 0, 8, 5, 2, 9);
            }
            case JET_UNIT -> {
                round(s, 3, 3, 1.4, 0, 14);
                round(s, 7.5, 3.5, 1.8, 0, 6);
                box(s, 2, 0, 7, 8, 2, 8);
            }
            case FILLER -> {
                box(s, 0, 0, 1, 0, 3, 1);
                box(s, 6, 0, 1, 6, 3, 1);
                box(s, 0, 0, 2, 6, 0, 3);
            }
            case TANK -> {
                for (int x = 0; x < 15; x++) for (int z = 0; z < 15; z++) {
                    double r = Math.hypot(x + 0.5 - 7.5, z + 0.5 - 7.5);
                    if (r <= 6.9) for (int y = 0; y <= 10; y++) if (r > 5.7 || y == 10) s.add(List.of(x, y, z));
                }
            }
        }
        List<int[]> l = new ArrayList<>();
        for (List<Integer> c : s) l.add(new int[]{c.get(0), c.get(1), c.get(2)});
        return List.copyOf(l);
    }

    private static void box(Set<List<Integer>> s, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) s.add(List.of(x, y, z));
    }

    /** a standing vessel with its centre at (cx, cz) in blocks from the spot corner */
    private static void round(Set<List<Integer>> s, double cx, double cz, double r, int y0, int y1) {
        for (int x = (int) (cx - r - 1); x <= cx + r + 1; x++)
            for (int z = (int) (cz - r - 1); z <= cz + r + 1; z++)
                if (x >= 0 && z >= 0 && Math.hypot(x + 0.5 - cx, z + 0.5 - cz) <= r + 0.15) for (int y = y0; y <= y1; y++) s.add(List.of(x, y, z));
    }
}
