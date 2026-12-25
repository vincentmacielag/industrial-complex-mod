/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.prog3;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The three project sites, as blocks relative to the site's low corner; y 0 is the ground course. Stage 0 is the marked
 * pad. A later stage never changes a block of an earlier one, so building a stage again only fills what is missing.
 */
public final class Designs {
    private Designs() {}

    static final class Plan {
        final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        void set(int x, int y, int z, Block b) { blocks.put(new BlockPos(x, y, z), b.defaultBlockState()); }
        void box(int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
            for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) set(x, y, z, b);
        }
        /** Walls only. */
        void walls(int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
            box(x0, y0, z0, x1, y1, z0, b); box(x0, y0, z1, x1, y1, z1, b); box(x0, y0, z0, x0, y1, z1, b); box(x1, y0, z0, x1, y1, z1, b);
        }
        void disc(int cx, int y, int cz, double r, double inner, Block b) {
            int n = (int) Math.ceil(r);
            for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= r + 0.3 && d > inner) set(cx + x, y, cz + z, b);
            }
        }
        /** A house with corner piers, a window band, a doorway on the front (low z) side and a stepped flat roof with a rim. */
        void house(int x0, int z0, int x1, int z1, int high, Block wall, Block pier, Block glass, Block roof) {
            walls(x0, 1, z0, x1, high, z1, wall);
            for (int x = x0 + 2; x <= x1 - 2; x++) { if (x % 3 != x0 % 3) { box(x, 2, z0, x, 3, z0, glass); box(x, 2, z1, x, 3, z1, glass); } }
            for (int z = z0 + 2; z <= z1 - 2; z++) if (z % 3 != z0 % 3) { box(x0, 2, z, x0, 3, z, glass); box(x1, 2, z, x1, 3, z, glass); }
            for (int x : new int[] {x0, x1}) for (int z : new int[] {z0, z1}) box(x, 1, z, x, high + 1, z, pier);
            int door = (x0 + x1) / 2;
            box(door, 1, z0, door + 1, 3, z0, Blocks.AIR);
            box(door - 1, 4, z0 - 1, door + 2, 4, z0 - 1, Blocks.SMOOTH_STONE_SLAB);
            box(x0, high + 1, z0, x1, high + 1, z1, roof);
            walls(x0, high + 2, z0, x1, high + 2, z1, Blocks.STONE_BRICK_WALL);
            for (int x = x0 + 3; x <= x1 - 3; x += 4) for (int z = z0 + 3; z <= z1 - 3; z += 4) set(x, high, z, Blocks.SEA_LANTERN);
        }
        void lamp(int x, int z) { box(x, 1, z, x, 4, z, Blocks.IRON_BARS); set(x, 5, z, Blocks.SEA_LANTERN); set(x, 6, z, Blocks.SMOOTH_STONE_SLAB); }
    }

    static final int[][] SIZE = {{48, 32}, {48, 48}, {48, 48}};

    /** Everything that stands when `stage` stages (0..4) are done. */
    static Plan plan(int type, int stage) {
        Plan p = new Plan();
        int w = SIZE[type][0], d = SIZE[type][1];
        Block ground = type == 0 ? Blocks.GRAVEL : type == 1 ? Blocks.SMOOTH_STONE : Blocks.LIGHT_GRAY_CONCRETE;
        p.box(0, 0, 0, w - 1, 0, d - 1, ground);
        p.walls(0, 0, 0, w - 1, 0, d - 1, Blocks.POLISHED_ANDESITE);
        for (int x : new int[] {0, w - 1}) for (int z : new int[] {0, d - 1}) p.box(x, 1, z, x, 2, z, Blocks.YELLOW_CONCRETE);
        p.box(w / 2 - 2, 0, 0, w / 2 + 2, 0, d / 2, Blocks.GRAY_CONCRETE);   // the drive in
        if (type == 0) powerGrid(p, stage); else if (type == 1) station(p, stage); else moonBase(p, stage);
        return p;
    }

    private static void fence(Plan p, int w, int d) {
        for (int x = 1; x < w - 1; x++) { if (Math.abs(x - w / 2) > 2) p.box(x, 1, 1, x, 2, 1, Blocks.IRON_BARS); p.box(x, 1, d - 2, x, 2, d - 2, Blocks.IRON_BARS); }
        for (int z = 1; z < d - 1; z++) { p.box(1, 1, z, 1, 2, z, Blocks.IRON_BARS); p.box(w - 2, 1, z, w - 2, 2, z, Blocks.IRON_BARS); }
    }

    private static void powerGrid(Plan p, int stage) {
        if (stage >= 1) {   // the control house and the fence
            fence(p, 48, 32);
            p.house(4, 4, 15, 12, 5, Blocks.BRICKS, Blocks.STONE_BRICKS, Blocks.LIGHT_BLUE_STAINED_GLASS, Blocks.GRAY_CONCRETE);
            p.box(6, 1, 11, 13, 2, 11, Blocks.OBSERVER);
        }
        if (stage >= 2) {   // two lattice towers and the line between them
            for (int cx : new int[] {10, 37}) {
                int cz = 24;
                for (int y = 1; y <= 18; y++) {
                    int r = y < 7 ? 3 : y < 13 ? 2 : 1;
                    for (int sx : new int[] {-r, r}) for (int sz : new int[] {-r, r}) p.set(cx + sx, y, cz + sz, Blocks.IRON_BLOCK);
                    if (y % 6 == 0) { p.walls(cx - r, y, cz - r, cx + r, y, cz + r, Blocks.IRON_BLOCK); p.walls(cx - r + 1, y, cz - r + 1, cx + r - 1, y, cz + r - 1, Blocks.IRON_BLOCK); }   // the legs step in on a deck
                    else for (int o = -r + 1; o < r; o++) if (y % 3 == 0) { p.set(cx + o, y, cz - r, Blocks.IRON_BARS); p.set(cx + o, y, cz + r, Blocks.IRON_BARS); p.set(cx - r, y, cz + o, Blocks.IRON_BARS); p.set(cx + r, y, cz + o, Blocks.IRON_BARS); }
                }
                p.box(cx - 1, 19, cz - 1, cx + 1, 19, cz + 1, Blocks.IRON_BLOCK);
                p.box(cx, 20, cz - 5, cx, 20, cz + 5, Blocks.IRON_BLOCK);
                for (int z : new int[] {-5, -3, 3, 5}) p.set(cx, 19, cz + z, Blocks.END_ROD);
                p.set(cx, 21, cz, Blocks.LIGHTNING_ROD);
            }
            for (int x = 11; x <= 36; x++) for (int z : new int[] {19, 29}) p.set(x, 20, z, Blocks.CHAIN);
        }
        if (stage >= 3) {   // the transformer yard
            for (int i = 0; i < 4; i++) {
                int x = 20 + i * 7;
                p.box(x - 1, 1, 6, x + 3, 1, 11, Blocks.SMOOTH_STONE);
                p.box(x, 2, 7, x + 2, 4, 10, Blocks.CYAN_TERRACOTTA);
                p.box(x - 1, 2, 7, x - 1, 3, 10, Blocks.IRON_BARS);
                p.box(x + 3, 2, 7, x + 3, 3, 10, Blocks.IRON_BARS);
                p.box(x, 5, 7, x + 2, 5, 10, Blocks.SMOOTH_STONE_SLAB);
                for (int z : new int[] {8, 9}) for (int bx : new int[] {x, x + 2}) p.box(bx, 6, z, bx, 7, z, Blocks.END_ROD);
            }
            for (int x = 20; x <= 43; x++) p.set(x, 8, 15, Blocks.IRON_BARS);
            for (int x = 20; x <= 43; x += 7) p.box(x, 1, 15, x, 7, 15, Blocks.STONE_BRICK_WALL);
        }
        if (stage >= 4) for (int[] l : new int[][] {{19, 3}, {28, 3}, {45, 3}, {4, 18}, {24, 24}, {45, 29}}) p.lamp(l[0], l[1]);
    }

    private static void dish(Plan p, int cx, int cz, int high) {
        p.box(cx - 1, 1, cz - 1, cx + 1, high - 3, cz + 1, Blocks.LIGHT_GRAY_CONCRETE);
        p.disc(cx, high - 2, cz, 2, -1, Blocks.IRON_BLOCK);
        p.disc(cx, high - 1, cz, 4, 1.8, Blocks.SMOOTH_QUARTZ);
        p.disc(cx, high, cz, 6, 4, Blocks.SMOOTH_QUARTZ);
        p.disc(cx, high + 1, cz, 7, 6, Blocks.SMOOTH_QUARTZ);
        p.box(cx, high - 1, cz, cx, high + 2, cz, Blocks.IRON_BARS);
        p.set(cx, high + 3, cz, Blocks.REDSTONE_BLOCK);
    }

    private static void tank(Plan p, int cx, int cz, int high) {
        for (int y = 1; y <= high; y++) p.disc(cx, y, cz, 3, 1.9, y == 3 || y == high - 2 ? Blocks.ORANGE_CONCRETE : Blocks.WHITE_CONCRETE);
        p.disc(cx, high + 1, cz, 2.5, -1, Blocks.WHITE_CONCRETE);
        p.disc(cx, high + 2, cz, 1, -1, Blocks.IRON_BLOCK);
        p.set(cx, high + 3, cz, Blocks.LIGHTNING_ROD);
    }

    private static void station(Plan p, int stage) {
        if (stage >= 1) {
            fence(p, 48, 48);
            p.house(4, 4, 18, 14, 5, Blocks.WHITE_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.BLUE_STAINED_GLASS, Blocks.LIGHT_GRAY_CONCRETE);
            for (int x = 6; x <= 16; x += 2) p.set(x, 1, 12, Blocks.OBSERVER);
        }
        if (stage >= 2) { dish(p, 12, 32, 10); dish(p, 35, 34, 12); }
        if (stage >= 3) {
            for (int x : new int[] {29, 37}) tank(p, x, 10, 9);
            p.box(29, 1, 14, 37, 1, 14, Blocks.IRON_BLOCK);
            for (int y = 1; y <= 26; y++) p.set(24, y, 42, Blocks.IRON_BARS);
            for (int y = 8; y <= 24; y += 8) p.walls(23, y, 41, 25, y, 43, Blocks.IRON_BARS);
            p.set(24, 27, 42, Blocks.REDSTONE_BLOCK);
        }
        if (stage >= 4) for (int[] l : new int[][] {{20, 3}, {28, 3}, {4, 22}, {43, 20}, {22, 26}, {44, 44}, {3, 44}}) p.lamp(l[0], l[1]);
    }

    private static void moonBase(Plan p, int stage) {
        if (stage >= 1) {   // program center with a glass front
            p.house(4, 4, 20, 15, 6, Blocks.SMOOTH_QUARTZ, Blocks.BLUE_CONCRETE, Blocks.LIGHT_BLUE_STAINED_GLASS, Blocks.GRAY_CONCRETE);
            p.box(6, 1, 4, 9, 5, 4, Blocks.LIGHT_BLUE_STAINED_GLASS);
            p.box(15, 1, 4, 18, 5, 4, Blocks.LIGHT_BLUE_STAINED_GLASS);
            for (int x = 7; x <= 17; x += 2) p.set(x, 1, 13, Blocks.OBSERVER);
        }
        if (stage >= 2) {   // cargo yard: containers and a gantry
            Block[] c = {Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.GREEN_CONCRETE};
            for (int i = 0; i < 4; i++) {
                int z = 5 + i * 5;
                p.box(30, 1, z, 37, 3, z + 2, c[i]);
                p.box(30, 1, z, 30, 3, z + 2, Blocks.IRON_BLOCK);
                if (i % 2 == 0) p.box(31, 4, z, 38, 6, z + 2, c[(i + 2) % 4]);
            }
            for (int x : new int[] {27, 42}) for (int z : new int[] {3, 24}) p.box(x, 1, z, x, 10, z, Blocks.YELLOW_CONCRETE);
            for (int x : new int[] {27, 42}) p.box(x, 11, 3, x, 11, 24, Blocks.YELLOW_CONCRETE);
            p.box(28, 11, 14, 41, 11, 14, Blocks.YELLOW_CONCRETE);
            p.box(35, 9, 14, 35, 10, 14, Blocks.CHAIN);
        }
        if (stage >= 3) {   // habitat hall: a dome
            int cx = 13, cz = 33;
            for (int y = 1; y <= 9; y++) {
                double r = Math.sqrt(100 - y * y * 1.15), up = Math.sqrt(Math.max(0, 100 - (y + 1) * (y + 1) * 1.15));
                p.disc(cx, y, cz, r, y == 9 ? -1 : Math.min(r - 1.2, up - 0.7), y == 3 || y == 4 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.WHITE_CONCRETE);
            }
            p.box(cx - 1, 1, cz - 10, cx + 1, 3, cz - 8, Blocks.AIR);
            p.set(cx, 1, cz, Blocks.SEA_LANTERN);
            p.set(cx, 10, cz, Blocks.LIGHTNING_ROD);
        }
        if (stage >= 4) {   // the monument rocket and the lamps
            int cx = 36, cz = 36;
            p.disc(cx, 1, cz, 4, -1, Blocks.POLISHED_ANDESITE);
            for (int y = 2; y <= 17; y++) p.disc(cx, y, cz, 2, -1, y == 6 || y == 13 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE);
            for (int y = 18; y <= 20; y++) p.disc(cx, y, cz, 1, -1, Blocks.WHITE_CONCRETE);
            p.box(cx, 21, cz, cx, 22, cz, Blocks.RED_CONCRETE);
            p.set(cx, 23, cz, Blocks.LIGHTNING_ROD);
            for (int y = 2; y <= 5; y++) for (int o = 3; o <= 7 - y; o++) for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) p.set(cx + s[0] * o, y, cz + s[1] * o, Blocks.RED_CONCRETE);
            for (int y = 8; y <= 10; y++) p.set(cx, y, cz - 2, Blocks.LIGHT_BLUE_STAINED_GLASS);
            for (int[] l : new int[][] {{22, 3}, {25, 22}, {44, 28}, {28, 44}, {3, 22}, {44, 44}}) p.lamp(l[0], l[1]);
        }
    }
}
