/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.map;

import net.indcomplex.map.MapLayers;
import net.minecraft.client.gui.GuiGraphics;

import java.util.EnumMap;
import java.util.Map;

public final class MapIcons {
    private MapIcons() {}
    private static final Map<MapLayers.Icon, String[]> ART = new EnumMap<>(MapLayers.Icon.class);
    static {
        a(MapLayers.Icon.DOT, ".......", "..###..", ".#####.", ".#####.", ".#####.", "..###..", ".......");
        a(MapLayers.Icon.CAPITAL, "...#...", "...#...", "#######", ".#####.", "..###..", ".##.##.", ".#...#.");
        a(MapLayers.Icon.TOWN, ".......", ".#####.", ".#####.", ".#####.", ".#####.", ".#####.", ".......");
        a(MapLayers.Icon.PORT, "..###..", "..#.#..", "#######", "...#...", "#..#..#", "##.#.##", ".#####.");
        a(MapLayers.Icon.BERTH, ".......", "#.....#", "#.....#", "#..#..#", "#.###.#", "#######", ".......");
        a(MapLayers.Icon.AIRPORT, "...#...", "...#...", ".#####.", "#######", "...#...", "..###..", ".#.#.#.");
        a(MapLayers.Icon.AIRPORT_CLOSED, "#.....#", ".#...#.", "..#.#..", "...#...", "..#.#..", ".#...#.", "#.....#");
        a(MapLayers.Icon.SHOP, ".#####.", "#######", "#.#.#.#", ".#####.", ".#...#.", ".#.#.#.", ".#.#.#.");
        a(MapLayers.Icon.YARD, "#######", "#.....#", "#.###.#", "#.###.#", "#.....#", "#.#.#.#", "#######");
        a(MapLayers.Icon.SHIPYARD, "...#...", "..###..", ".#####.", "#######", ".#####.", "..###..", "...#...");
        a(MapLayers.Icon.LAND_SALE, "#######", "#..#..#", "#.###.#", "#..#..#", "#..##.#", "#.###.#", "#######");
        a(MapLayers.Icon.LAND_OWN, "...#...", "..###..", ".#####.", "#######", ".#####.", ".##.##.", ".##.##.");
        a(MapLayers.Icon.BUILDING, ".......", "#..#..#", "##.##.#", "#######", "#.#.#.#", "#######", "#######");
        a(MapLayers.Icon.HQ, "#####..", "#####..", "#......", "#..###.", "#..#.#.", "#..###.", "#..#.#.");
        a(MapLayers.Icon.LAUNCH, "...#...", "..###..", "..#.#..", "..###..", "..###..", ".#####.", "#.....#");
        a(MapLayers.Icon.ROBOT, "...#...", ".#####.", ".#.#.#.", ".#####.", "#######", "..#.#..", ".##.##.");
        a(MapLayers.Icon.TRUCK, ".......", "####...", "#######", "####.##", "#######", ".#...#.", ".......");
        a(MapLayers.Icon.SHIP, "...#...", "...##..", "...###.", "...#...", "#######", ".#####.", "..###..");
        a(MapLayers.Icon.PLANE, "...#...", "..###..", "..###..", "#######", "...#...", "...#...", "..###..");
        a(MapLayers.Icon.ROCKET, "...#...", "..###..", "..#.#..", "..###..", ".#####.", ".#.#.#.", "...#...");
        a(MapLayers.Icon.PLAYER, "..###..", "..###..", "...#...", ".#####.", "#.###.#", "..#.#..", "..#.#..");
        a(MapLayers.Icon.HIDEOUT, ".#####.", "#######", "#..#..#", "#######", ".##.##.", ".#####.", "..#.#..");
        a(MapLayers.Icon.WARNING, "...#...", "..#.#..", "..#.#..", ".#.#.#.", ".#...#.", "#..#..#", "#######");
    }
    private static void a(MapLayers.Icon i, String... rows) { ART.put(i, rows); }

    /** Centred on 0, 0 of the current pose. */
    public static void draw(GuiGraphics g, MapLayers.Icon icon, int color) {
        String[] art = ART.getOrDefault(icon, ART.get(MapLayers.Icon.DOT));
        for (int pass = 0; pass < 2; pass++) for (int y = 0; y < 7; y++) {
            String row = art[y];
            for (int x = 0; x < 7; x++) {
                if (row.charAt(x) != '#') continue;
                int e = x;
                while (e < 6 && row.charAt(e + 1) == '#') e++;
                if (pass == 0) g.fill(x - 4, y - 4, e - 1, y - 1, 0xFF000000);
                else g.fill(x - 3, y - 3, e - 2, y - 2, color | 0xFF000000);
                x = e;
            }
        }
    }
    public static void draw(GuiGraphics g, MapLayers.Icon icon, int color, int cx, int cy) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        draw(g, icon, color);
        g.pose().popPose();
    }
}
