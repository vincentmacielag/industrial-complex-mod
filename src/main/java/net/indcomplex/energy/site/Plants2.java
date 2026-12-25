/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.site;

import net.indcomplex.world.Lamps;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Hydro, wind and solar plants. */
final class Plants2 {
    private Plants2() {}

    static Block damStone(Gx g, int x, int z) { int k = Math.floorMod(x * 7 + z * 3, 5); return g.snowy ? (k < 2 ? Blocks.STONE_BRICKS : k < 4 ? Blocks.ANDESITE : Blocks.POLISHED_ANDESITE) : (k < 3 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.STONE_BRICKS); }

    static void hydro(Gx g, String name) {
        int c = g.c(); Gx.Pal pal = g.pal;
        int[] hz = Kit.thermalFront(g, name, 10, 80, new Object[][]{{8, 3.0, Blocks.CYAN_TERRACOTTA}, {8, 3.0, Blocks.CYAN_TERRACOTTA}, {8, 3.0, Blocks.CYAN_TERRACOTTA}}, true);
        int x1 = 8, x2 = g.S - 9;
        // reservoir basin behind the dam: solid floor, shallow lake, rock rim
        g.fill(x1, 1, 5, x2, 20, 21, Blocks.STONE);
        g.fill(x1 + 4, 21, 6, x2 - 4, 27, 21, Blocks.WATER);
        for (int x = x1; x <= x2; x++) for (int z = 5; z <= 21; z++) {
            boolean rim = x < x1 + 4 || x > x2 - 4 || z < 6;
            if (rim) for (int y = 21; y <= 27; y++) g.set(x, y, z, (x + z + y) % 3 == 0 ? Blocks.ANDESITE : Blocks.STONE);
            if (rim) g.set(x, 28, z, g.snowy ? Blocks.SNOW_BLOCK : Blocks.GRASS_BLOCK);
        }
        // the dam: crest road on top, stepped downstream face
        for (int z = 22; z <= 36; z++) {
            int h = z <= 25 ? 28 : Math.max(8, 28 - (z - 25) * 2);
            for (int x = x1; x <= x2; x++) g.fill(x, 1, z, x, h, z, damStone(g, x, z));
            if (z <= 25) for (int x = x1; x <= x2; x++) { g.set(x, 28, z, z == 24 ? Blocks.BLACK_CONCRETE : Blocks.POLISHED_ANDESITE); }
        }
        for (int x = x1; x <= x2; x++) { g.set(x, 29, 22, Blocks.IRON_BARS); g.set(x, 29, 25, Blocks.IRON_BARS); if (x % 8 == 0) { g.fill(x, 29, 22, x, 31, 22, Blocks.POLISHED_ANDESITE); g.set(x, 32, 22, pal.roofSlab()); } }
        for (int x = x1 + 6; x <= x2 - 6; x += 12) g.streetLight(x, 26, Direction.SOUTH);
        for (int x = x1 + 3; x <= x2 - 3; x += 9) g.set(x, 29, 23, Lamps.flood(Direction.SOUTH));
        // spillway: three gates on the crest, water steps down inside walls
        int sx1 = c + 22, sx2 = c + 30;
        for (int z = 22; z <= 36; z++) { int h = z <= 25 ? 28 : Math.max(8, 28 - (z - 25) * 2); g.fill(sx1, h + 1, z, sx1, h + 4, z, Blocks.POLISHED_ANDESITE); g.fill(sx2, h + 1, z, sx2, h + 4, z, Blocks.POLISHED_ANDESITE); }
        for (int z = 26; z <= 36; z++) { int h = Math.max(8, 28 - (z - 25) * 2), hp = z == 26 ? 28 : Math.max(8, 28 - (z - 26) * 2); g.fill(sx1 + 1, h + 1, z, sx2 - 1, hp + 1, z, Blocks.WATER); }
        for (int x = sx1 + 1; x < sx2; x += 3) { g.fill(x, 29, 23, x, 34, 23, Blocks.IRON_BLOCK); g.fill(x, 29, 24, x, 33, 24, Blocks.LIGHT_GRAY_CONCRETE); }
        g.fill(sx1 - 1, 29, 22, sx2 + 1, 29, 25, Blocks.POLISHED_ANDESITE); g.fill(sx1 - 1, 35, 22, sx2 + 1, 35, 25, pal.roof());
        g.steam.add(new int[]{c + 26, 9, 38, 3}); g.steam.add(new int[]{c + 26, 9, 36, 3});
        // stilling basin and tailrace
        g.fill(sx1 - 2, 0, 37, sx2 + 2, 0, 44, pal.base()); g.walls(sx1 - 2, 1, 37, sx2 + 2, 2, 44, pal.base()); g.water(sx1 - 1, 1, 38, sx2 + 1, 2, 43);
        g.fill(18, 0, 39, 76, 0, 44, Blocks.GRAVEL); g.water(20, 1, 40, 74, 2, 43); g.walls(19, 1, 39, 75, 2, 44, Blocks.COBBLESTONE);
        // penstocks down the dam face to the powerhouse
        for (int px : new int[]{c - 26, c - 12, c + 2}) {
            for (int z = 26; z <= 57; z += 3) { double cy = Math.max(4.5, 24 - (z - 26) * 0.62); Plants1.pipeZ(g, px, z, Math.min(57, z + 2), cy, 1.9, z % 9 == 8 ? Blocks.IRON_BLOCK : Blocks.GRAY_CONCRETE); }
            g.fill(px - 3, 1, 56, px + 3, 4, 57, pal.base());
        }
        // gate house on the crest with the plant name side
        g.room(c - 8, 15, c + 4, 21, 28, 8, pal.wall(), pal.roof(), Blocks.SMOOTH_STONE);
        g.sign(c - 3, 30, 21, Direction.SOUTH, "DAM", "no swimming", "keep clear");
    }

    // ------------------------------------------------------------------ wind
    static void wind(Gx g, String name) {
        int c = g.c(); Gx.Pal pal = g.pal;
        int[] hz = Kit.thermalFront(g, name, 14, 80, new Object[][]{{8, 2.5, Blocks.LIGHT_GRAY_CONCRETE}, {10, 3.0, Blocks.CYAN_TERRACOTTA}, {4, 2.0, Blocks.GRAY_CONCRETE}}, true);
        // access road for the turbines
        g.fill(10, 0, 38, 117, 0, 40, Blocks.GRAVEL); g.fill(c - 1, 0, 41, c + 1, 0, 95, Blocks.GRAVEL);
        int[][] t = {{20, 24}, {50, 24}, {80, 24}, {110, 24}, {35, 54}, {65, 54}, {95, 54}};
        for (int[] p : t) {
            int sp = p[1] < 40 ? p[1] + 5 : 41;
            if (p[1] < 40) g.fill(p[0] - 1, 0, p[1] + 5, p[0] + 1, 0, 37, Blocks.GRAVEL); else g.fill(p[0] - 1, 0, p[1] - 5, p[0] + 1, 0, 40, Blocks.GRAVEL);
            Kit.windTurbine(g, p[0], p[1], 38, 15);
        }
        Common.substation(g, 102, 70, 122, 92);
    }

    // ------------------------------------------------------------------ solar
    static void solar(Gx g, String name) {
        int c = g.c(); Gx.Pal pal = g.pal;
        Kit.thermalFront(g, name, 6, 62, new Object[][]{{8, 2.5, Blocks.LIGHT_GRAY_CONCRETE}, {4, 2.0, Blocks.GRAY_CONCRETE}}, true);
        for (int x = 10; x <= 50; x += 4) { g.fill(x, 1, 44, x + 2, 3, 45, Blocks.LIGHT_GRAY_CONCRETE); g.set(x + 1, 3, 46, Lamps.wall(Direction.SOUTH)); }
        for (int arr = 0; arr < 2; arr++) {
            int ax1 = arr == 0 ? 8 : 54, ax2 = ax1 + 34;
            g.fill(ax1 - 1, 0, 6, ax2 + 1, 0, 38, Blocks.GRAVEL);
            for (int z = 8; z <= 32; z += 6) {
                for (int x = ax1; x <= ax2; x++) {
                    g.set(x, 4, z, Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
                    g.set(x, 3, z + 1, Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
                    g.set(x, 2, z + 2, Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
                }
                for (int x = ax1; x <= ax2; x += 5) { g.fill(x, 1, z, x, 3, z, Blocks.IRON_BARS); g.fill(x, 1, z + 2, x, 1, z + 2, Blocks.IRON_BARS); }
            }
            g.streetLight(ax1 + 17, 5, Direction.SOUTH); g.streetLight(ax1 + 17, 39, Direction.SOUTH);
            g.flood(ax1, 5, 6, Direction.SOUTH); g.flood(ax2, 5, 6, Direction.SOUTH);
        }
        Common.substation(g, 66, 44, 89, 60);
    }
}
