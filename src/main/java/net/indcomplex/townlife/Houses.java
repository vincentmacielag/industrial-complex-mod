/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Building designs. Local coords: z=0 is the street front (local NORTH side), y=0 the floor layer. */
public final class Houses {
    private Houses() {}
    static final Direction N = Plot.N, S = Plot.S, E = Plot.E, W = Plot.W;
    static final Direction.Axis AX = Direction.Axis.X, AY = Direction.Axis.Y, AZ = Direction.Axis.Z;

    public record Ctx(Style.Set set, Style.Variant v, String nation, String town) {}

    // ---------------------------------------------------------------- shared
    static void shell(Plot p, Style.Variant v, int w, int d, int n) {
        p.fill(0, 0, 0, w - 1, 0, d - 1, v.floor());
        for (int s = 1; s <= n; s++) p.fill(1, 4 * s, 1, w - 2, 4 * s, d - 2, v.planks());
        for (int y = 1; y <= 4 * n; y++)
            for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) {
                boolean ex = x == 0 || x == w - 1, ez = z == 0 || z == d - 1;
                if (!ex && !ez) continue;
                if (ex && ez) { p.log(x, y, z, v.frame(), AY); continue; }
                if (y % 4 == 0) { p.log(x, y, z, v.frame(), ez ? AX : AZ); continue; }
                p.set(x, y, z, y == 1 ? v.base() : (x % 4 == 0 || z % 4 == 0) && false ? v.wall2() : v.wall());
            }
        for (int s = 0; s < n; s++) p.clear(1, 4 * s + 1, 1, w - 2, 4 * s + 3, d - 2);
    }

    static void win(Plot p, Style.Variant v, int x, int y, int z) { p.set(x, y, z, v.pane()); p.set(x, y + 1, z, v.pane()); }

    static void windows(Plot p, Style.Variant v, int w, int d, int n, int doorX, boolean shutters) {
        for (int s = 0; s < n; s++) {
            int y = 4 * s + 2;
            for (int x = 2; x <= w - 3; x++) {
                int dd = Math.abs(x - doorX);
                if (dd % 2 != 0 || (s == 0 && dd < 2)) continue;
                win(p, v, x, y, 0); win(p, v, x, y, d - 1);
                if (shutters) for (int sx : new int[]{x - 1, x + 1}) if (sx >= 1 && sx <= w - 2 && !(s == 0 && Math.abs(sx - doorX) < 1)) {
                    p.trap(sx, y, -1, v.trap(), N, true, false); p.trap(sx, y + 1, -1, v.trap(), N, true, false);
                }
            }
            for (int z = 2; z <= d - 3; z += 3) { win(p, v, 0, y, z); win(p, v, w - 1, y, z); }
        }
    }

    static void frontDoor(Plot p, Style.Variant v, int xd, boolean canopy) {
        p.clear(xd, 1, 0, xd, 3, 0);
        p.door(xd, 1, 0, v.door(), N, false);
        p.fill(xd - 1, 1, 0, xd - 1, 3, 0, v.frame()); p.fill(xd + 1, 1, 0, xd + 1, 3, 0, v.frame());
        p.set(xd, 3, 0, v.wall2());
        if (canopy) {
            for (int x = xd - 1; x <= xd + 1; x++) { p.slab(x, 4, -1, v.roofSlab(), false); p.slab(x, 4, -2, v.roofSlab(), false); }
            for (int x : new int[]{xd - 1, xd + 1}) for (int y = 1; y <= 3; y++) p.set(x, y, -2, v.fence());
            p.lantern(xd, 3, -1, true);
        } else { p.lantern(xd - 2, 2, -1, false); p.lantern(xd + 2, 2, -1, false); }
    }

    static void roof(Plot p, Style.Variant v, int w, int d, int n, boolean ridgeAlongX) {
        if (v.flat()) { flatRoof(p, v, w, d, n); return; }
        p.gable(0, 0, w - 1, d - 1, 4 * n + 1, ridgeAlongX, v, 1);
        p.gableEnds(0, 0, w - 1, d - 1, 4 * n + 1, ridgeAlongX, v.wall(), v.frame(), true, v.pane());
    }

    static void flatRoof(Plot p, Style.Variant v, int w, int d, int n) {
        int y = 4 * n;
        p.fill(0, y, 0, w - 1, y, d - 1, v.roofFull());
        p.walls(0, y + 1, 0, w - 1, y + 1, d - 1, v.wall());
        for (int x = -1; x <= w; x++) { p.slab(x, y + 2, -1, v.roofSlab(), false); p.slab(x, y + 2, d, v.roofSlab(), false); }
        for (int z = 0; z < d; z++) { p.slab(-1, y + 2, z, v.roofSlab(), false); p.slab(w, y + 2, z, v.roofSlab(), false); }
        p.set(2, y + 1, d - 3, Blocks.BARREL); p.set(w - 3, y + 1, d - 3, Blocks.CAULDRON); p.set(w - 3, y + 1, 2, Blocks.IRON_TRAPDOOR);
    }

    static void chimney(Plot p, int w, int zc, int top) {
        for (int y = 1; y <= top; y++) p.set(w, y, zc, Blocks.BRICKS);
        p.set(w, top + 1, zc, Blocks.BRICK_WALL);
        p.set(w - 1, 1, zc, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true).setValue(CampfireBlock.FACING, W));
    }

    static Block plant(Style.Set set, int h) {
        Block[] f = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.AZURE_BLUET, Blocks.RED_TULIP, Blocks.OXEYE_DAISY, Blocks.ALLIUM, Blocks.PINK_TULIP};
        if (set == Style.DESERT || set == Style.MESA) return h % 3 == 0 ? Blocks.CACTUS : Blocks.DEAD_BUSH;
        return f[Math.floorMod(h, f.length)];
    }

    static void yardFront(Plot p, Style.Set set, Style.Variant v, int w, int xd, boolean fenced) {
        for (int z = -3; z <= -1; z++) for (int x = -1; x <= w; x++) p.set(x, 0, z, set.yard());
        for (int z = -3; z <= -1; z++) for (int x = xd - 1; x <= xd + 1; x++) p.set(x, 0, z, set.walk());
        boolean grass = set.yard() == Blocks.GRASS_BLOCK;
        for (int x = 0; x < w; x++) if (Math.abs(x - xd) > 2 && p.h(x, 3) % 3 != 0) {
            Block b = plant(set, p.h(x, 9));
            if (grass || b == Blocks.DEAD_BUSH || b == Blocks.CACTUS) p.set(x, 1, -1, b);
        }
        if (fenced) {
            for (int x = -1; x <= w; x++) if (Math.abs(x - xd) > 1) p.set(x, 1, -3, v.fence());
            for (int x : new int[]{xd - 1, xd + 1}) { p.set(x, 1, -3, v.fence()); p.set(x, 2, -3, Blocks.LANTERN); }
            for (int z = -2; z <= -1; z++) { p.set(-1, 1, z, v.fence()); p.set(w, 1, z, v.fence()); }
        }
    }

    static void backYard(Plot p, Style.Set set, Style.Variant v, int w, int d, int depth) {
        for (int z = d; z < d + depth; z++) for (int x = -1; x <= w; x++) p.set(x, 0, z, set.yard());
        for (int x = -1; x <= w; x++) p.set(x, 1, d + depth - 1, v.fence());
        for (int z = d; z < d + depth; z++) { p.set(-1, 1, z, v.fence()); p.set(w, 1, z, v.fence()); }
        if (depth >= 3) {
            p.table(2, 1, d + 1, v.fence(), Blocks.OAK_PRESSURE_PLATE);
            p.chair(2, 1, d + 2, v.stairs(), N); p.chair(1, 1, d + 1, v.stairs(), E);
            p.set(w - 2, 1, d + 1, Blocks.COMPOSTER);
        }
    }

    static void rugFill(Plot p, int x1, int z1, int x2, int z2, int y) { p.fill(x1, y, z1, x2, y, z2, Blocks.BLACK_CARPET); }
    static Block carpetOf(int h) {
        Block[] c = {Blocks.RED_CARPET, Blocks.BLUE_CARPET, Blocks.GREEN_CARPET, Blocks.YELLOW_CARPET, Blocks.BROWN_CARPET, Blocks.CYAN_CARPET, Blocks.ORANGE_CARPET, Blocks.PURPLE_CARPET};
        return c[Math.floorMod(h, c.length)];
    }
    static DyeColor color(int h) { DyeColor[] c = {DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, DyeColor.YELLOW, DyeColor.CYAN, DyeColor.ORANGE, DyeColor.PURPLE}; return c[Math.floorMod(h, c.length)]; }

    static void living(Plot p, Style.Variant v, int x1, int z1, int x2, int z2, int y) {
        int cx = (x1 + x2) / 2, sz = Math.min(z2, z1 + 3);
        p.fill(Math.max(x1, cx - 1), y, z1 + 1, Math.min(x2, cx + 1), y, Math.min(z2, z1 + 3), carpetOf(p.h(x1, z1)));
        if (x2 - x1 >= 2) {
            p.stair(cx - 1, y, sz, v.stairs(), S, false); p.set(cx, y, sz, v.planks()); p.stair(cx + 1, y, sz, v.stairs(), S, false);
            p.slab(cx, y, Math.max(z1, sz - 2), v.slab(), false);
        }
        for (int z = z1; z <= Math.min(z2, z1 + 2); z++) p.set(x1, y, z, Blocks.BOOKSHELF);
        p.set(x1, y + 1, z1, Blocks.BOOKSHELF);
        p.set(x2, y, z1, Blocks.POTTED_FERN);
        p.set(x2, y, z2, v.fence()); p.lantern(x2, y + 1, z2, false);
    }

    static void kitchen(Plot p, Style.Variant v, int x1, int x2, int zBack, int y) {
        for (int x = x1, i = 0; x <= x2; x++, i++) {
            switch (i % 5) {
                case 0 -> p.face(x, y, zBack, Blocks.FURNACE, N);
                case 1 -> p.set(x, y, zBack, v.planks());
                case 2 -> p.face(x, y, zBack, Blocks.SMOKER, N);
                case 3 -> p.set(x, y, zBack, Blocks.CRAFTING_TABLE);
                default -> p.barrel(x, y, zBack, N);
            }
            if (i % 5 == 1) p.set(x, y + 1, zBack, Blocks.POTTED_BAMBOO);
        }
        int cx = (x1 + x2) / 2;
        if (zBack - 3 >= 1) { p.table(cx, y, zBack - 2, v.fence(), Blocks.OAK_PRESSURE_PLATE); p.chair(cx, y, zBack - 3, v.stairs(), S); }
        p.lantern(cx, y + 2, zBack - 1, true);
    }

    static void bedroom(Plot p, Style.Variant v, int x1, int z1, int x2, int z2, int y) {
        int bx = Math.min(x2, x1 + 1);
        p.bed(bx, y, z2 - 1, S, color(p.h(x1, z2)));
        if (bx - 1 >= x1) p.barrel(bx - 1, y, z2, N);
        if (bx + 1 <= x2) { p.set(bx + 1, y, z2, v.fence()); p.lantern(bx + 1, y + 1, z2, false); }
        if (z2 - 3 > z1) p.fill(bx, y, z1 + 1, Math.min(x2, bx + 1), y, z2 - 3, carpetOf(p.h(z1, x2)));
        if (x2 - x1 >= 3) { p.set(x2, y, z2, Blocks.BOOKSHELF); p.set(x2, y + 1, z2, Blocks.BOOKSHELF); p.chest(x2, y, z2 - 1, W); }
    }

    static void study(Plot p, Style.Variant v, int x1, int z1, int x2, int z2, int y) {
        for (int x = x1; x <= x2; x++) { p.set(x, y, z2, Blocks.BOOKSHELF); p.set(x, y + 1, z2, Blocks.BOOKSHELF); }
        int cx = (x1 + x2) / 2, tz = Math.max(z1, z2 - 2);
        p.table(cx, y, tz, v.fence(), Blocks.OAK_PRESSURE_PLATE);
        if (cx + 1 <= x2) p.set(cx + 1, y, tz, Blocks.LECTERN);
        p.chair(cx, y, Math.max(z1, z2 - 1), v.stairs(), S);
        p.lantern(cx, y + 2, tz, true);
    }

    /** Straight stair up from floor layer fy along +z at column x. */
    static void stairUp(Plot p, Style.Variant v, int x, int z0, int fy) {
        for (int i = 0; i < 4; i++) p.stair(x, fy + 1 + i, z0 + i, v.stairs(), S, false);
        for (int i = 0; i < 3; i++) p.clear(x, fy + 4, z0 + i, x, fy + 6, z0 + i);
        p.set(x - 1, fy + 5, z0 + 1, v.fence());
    }

    static void partition(Plot p, Style.Variant v, boolean alongX, int pos, int a1, int a2, int doorAt, int y) {
        for (int a = a1; a <= a2; a++) for (int h = 0; h < 3; h++) {
            int x = alongX ? a : pos, z = alongX ? pos : a;
            if (a == doorAt && h < 2) p.clear(x, y + h, z, x, y + h, z); else p.set(x, y + h, z, v.planks());
        }
    }

    // ---------------------------------------------------------------- homes
    public static void cottage(Plot p, Ctx c) {
        Style.Variant v = c.v(); int w = 7, d = 8, xd = 3;
        shell(p, v, w, d, 1); windows(p, v, w, d, 1, xd, true); frontDoor(p, v, xd, true);
        roof(p, v, w, d, 1, false);
        partition(p, v, true, 4, 1, w - 2, 3, 1);
        living(p, v, 1, 1, w - 2, 3, 1); p.lantern(3, 3, 2, true);
        kitchen(p, v, 1, 2, d - 2, 1);
        partition(p, v, false, 3, 5, d - 2, 5, 1);
        bedroom(p, v, 4, 5, w - 2, d - 2, 1);
        chimney(p, w, 5, 6);
        yardFront(p, c.set(), v, w, xd, true); backYard(p, c.set(), v, w, d, 3);
        p.npc(2, 1, 2, "resident");
    }

    public static void house2(Plot p, Ctx c) {
        Style.Variant v = c.v(); int w = 9, d = 10, xd = 4;
        shell(p, v, w, d, 2); windows(p, v, w, d, 2, xd, true); frontDoor(p, v, xd, true);
        for (int x = xd - 1; x <= xd + 1; x++) p.set(x, 5, -2, v.fence());
        p.set(xd - 1, 5, -1, v.fence()); p.set(xd + 1, 5, -1, v.fence());
        roof(p, v, w, d, 2, true);
        partition(p, v, true, 5, 1, w - 2, 2, 1);
        living(p, v, 1, 1, 5, 4, 1);
        stairUp(p, v, w - 2, 1, 0);
        p.table(7, 1, 3, v.fence(), Blocks.OAK_PRESSURE_PLATE); p.chair(6, 1, 3, v.stairs(), E);
        kitchen(p, v, 1, 5, d - 2, 1);
        p.lantern(3, 3, 2, true);
        partition(p, v, false, 4, 1, d - 2, 5, 5);
        bedroom(p, v, 1, 1, 3, 4, 5); bedroom(p, v, 1, 6, 3, d - 2, 5);
        study(p, v, 5, 6, w - 2, d - 2, 5);
        p.lantern(6, 7, 3, true);
        chimney(p, w, 6, 10);
        yardFront(p, c.set(), v, w, xd, true); backYard(p, c.set(), v, w, d, 4);
        p.npc(3, 1, 3, "resident"); p.npc(3, 5, 3, "resident");
    }

    public static void townhouses(Plot p, Ctx c) {
        Style.Set set = c.set(); int units = 3, uw = 5, d = 10, n = 3;
        for (int u = 0; u < units; u++) {
            Style.Variant v = set.pick(u + p.h(1, 1));
            p.dx = u * uw;
            shell(p, v, uw, d, n); windows(p, v, uw, d, n, 2, false); frontDoor(p, v, 2, false);
            roof(p, v, uw, d, n, false);
            partition(p, v, true, 5, 1, uw - 2, 2, 1);
            living(p, v, 1, 1, uw - 2, 4, 1);
            stairUp(p, v, uw - 2, 6, 0);
            kitchen(p, v, 1, uw - 3, d - 2, 1);
            partition(p, v, true, 5, 1, uw - 2, 2, 5);
            bedroom(p, v, 1, 1, uw - 2, 4, 5);
            stairUp(p, v, uw - 2, 6, 4);
            bedroom(p, v, 1, 6, uw - 3, d - 2, 5);
            study(p, v, 1, 1, uw - 2, 4, 9);
            for (int z = -2; z <= -1; z++) for (int x = 0; x < uw; x++) p.set(x, 0, z, set.walk());
            p.set(0, 1, -1, Blocks.POTTED_RED_TULIP); p.set(uw - 1, 1, -1, Blocks.POTTED_CORNFLOWER);
            p.npc(2, 1, 3, "resident");
        }
        p.dx = 0;
        for (int x = 0; x < units * uw; x++) p.set(x, 0, -3, set.walk());
        for (int z = d; z < d + 3; z++) for (int x = -1; x <= units * uw; x++) p.set(x, 0, z, set.yard());
    }

    public static void apartments(Plot p, Ctx c) {
        Style.Variant v = c.v(); int w = 13, d = 12; int n = 3 + Math.floorMod(p.h(2, 2), 3);
        shell(p, v, w, d, n);
        p.clear(5, 1, 0, 7, 3, 0);
        p.door(5, 1, 0, v.door(), N, false); p.door(7, 1, 0, v.door(), N, false);
        for (int x : new int[]{4, 6, 8}) p.fill(x, 1, 0, x, 3, 0, v.frame());
        for (int x = 3; x <= 9; x++) { p.slab(x, 4, -1, v.roofSlab(), false); p.slab(x, 4, -2, v.roofSlab(), false); }
        for (int x : new int[]{3, 9}) for (int y = 1; y <= 3; y++) p.set(x, y, -2, v.frame());
        p.lantern(5, 3, -1, true); p.lantern(7, 3, -1, true);
        for (int z = -3; z <= -1; z++) for (int x = 0; x < w; x++) p.set(x, 0, z, c.set().walk());
        for (int s = 0; s < n; s++) {
            int y = 4 * s + 2;
            for (int x = 2; x <= w - 3; x += 3) {
                if (s == 0 && x >= 4 && x <= 8) continue;
                for (int dxx = 0; dxx < 2; dxx++) { win(p, v, x + dxx, y, 0); win(p, v, x + dxx, y, d - 1); }
            }
            for (int z = 2; z <= d - 3; z += 3) { win(p, v, 0, y, z); win(p, v, w - 1, y, z); }
            if (s >= 1) {
                int by = 4 * s;
                for (int x = 3; x <= 9; x++) { p.slab(x, by, -1, v.roofSlab(), false); p.set(x, by + 1, -1, v.fence()); }
                p.clear(6, by + 1, 0, 6, by + 2, 0); p.door(6, by + 1, 0, v.door(), N, false);
                p.set(5, by + 1, -1, Blocks.POTTED_RED_TULIP); p.set(8, by + 1, -1, Blocks.POTTED_BLUE_ORCHID);
            }
        }
        flatRoof(p, v, w, d, n);
        for (int s = 0; s < n; s++) {
            int fy = 4 * s;
            for (int zz : new int[]{5, 7}) for (int x = 1; x <= w - 2; x++) for (int h = 0; h < 3; h++) {
                boolean door = (x == 3 || x == 9) && h < 2;
                if (door) p.clear(x, fy + 1 + h, zz, x, fy + 1 + h, zz); else p.set(x, fy + 1 + h, zz, v.planks());
            }
            for (int x = 1; x <= w - 2; x++) { p.clear(x, fy + 1, 6, x, fy + 3, 6); p.set(x, fy + 1, 6, Blocks.RED_CARPET); }
            p.lantern(3, fy + 3, 6, true); p.lantern(9, fy + 3, 6, true);
            if (s > 0) {
                partition(p, v, false, 6, 1, 4, 99, fy + 1); partition(p, v, false, 6, 8, d - 2, 99, fy + 1);
                int[][] apt = {{1, 1, 5, 4}, {7, 1, w - 2, 4}, {1, 8, 5, d - 2}, {7, 8, w - 2, d - 2}};
                for (int[] a : apt) { if (p.h(s, a[0] * 7 + a[1]) % 3 == 0) living(p, v, a[0], a[1], a[2], a[3], fy + 1); else bedroom(p, v, a[0], a[1], a[2], a[3], fy + 1); }
            } else {
                for (int x = 1; x <= 4; x++) p.set(x, 1, 1, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, S));
                p.chair(8, 1, 1, v.stairs(), S); p.chair(9, 1, 1, v.stairs(), S);
                p.set(w - 2, 1, 3, Blocks.POTTED_FERN); p.set(1, 1, 3, Blocks.POTTED_FERN);
                p.npc(9, 1, 3, "resident");
            }
        }
        for (int s = 0; s < n - 1; s++) {
            int fy = 4 * s;
            for (int i = 0; i < 4; i++) p.stair(w - 2, fy + 1 + i, 4 + i, v.stairs(), S, false);
            for (int z = 4; z <= 6; z++) p.clear(w - 2, fy + 4, z, w - 2, fy + 7, z);
        }
        yardFront(p, c.set(), v, w, 6, false);
        p.npc(4, 5, 4, "resident"); p.npc(10, 5, 9, "resident"); if (n > 3) p.npc(3, 9, 9, "resident");
    }

    // ---------------------------------------------------------------- shops
    static Block wool(DyeColor c) { return switch (c) { case RED -> Blocks.RED_WOOL; case GREEN -> Blocks.GREEN_WOOL; case BLUE -> Blocks.BLUE_WOOL; case YELLOW -> Blocks.YELLOW_WOOL; case CYAN -> Blocks.CYAN_WOOL; case BLACK -> Blocks.BLACK_WOOL; default -> Blocks.WHITE_WOOL; }; }
    static void awning(Plot p, int x1, int x2, int y, DyeColor c1, DyeColor c2) {
        for (int x = x1; x <= x2; x++) { Block b = (x - x1) % 2 == 0 ? wool(c1) : wool(c2); p.set(x, y, -1, b); p.set(x, y - 1, -2, b); p.set(x, y, -2, b); }
    }
    static void shopFront(Plot p, Style.Variant v, int w, int xd, String l1, String l2) {
        for (int x = 1; x <= w - 2; x++) { if (Math.abs(x - xd) <= 1) continue; p.fill(x, 2, 0, x, 3, 0, Blocks.GLASS); }
        p.clear(xd, 1, 0, xd, 3, 0); p.door(xd, 1, 0, v.door(), N, false);
        p.fill(xd - 1, 1, 0, xd - 1, 3, 0, v.frame()); p.fill(xd + 1, 1, 0, xd + 1, 3, 0, v.frame());
        p.fill(1, 4, 0, w - 2, 4, 0, v.wall2());
        p.wallSign(xd, 4, -1, N, Plot.wallSignFor(v.planks()), l1, l2, "", "");
    }
    static void shopShell(Plot p, Style.Variant v, int w, int d, int xd, String l1, String l2) {
        shell(p, v, w, d, 1); shopFront(p, v, w, xd, l1, l2);
        for (int z = 2; z <= d - 3; z += 3) { win(p, v, 0, 2, z); win(p, v, w - 1, 2, z); }
        if (v.flat()) flatRoof(p, v, w, d, 1); else roof(p, v, w, d, 1, true);
    }

    public static void store(Plot p, Ctx c) {
        Style.Variant v = c.v(); int w = 9, d = 9, xd = 4;
        String[][] nm = {{"GENERAL", "STORE"}, {"CORNER", "GROCER"}, {"HARDWARE", "& TOOLS"}, {"BAKERY", "& DELI"}};
        int k = Math.floorMod(p.h(w, d), nm.length);
        shopShell(p, v, w, d, xd, nm[k][0], nm[k][1]);
        awning(p, 1, w - 2, 4, k % 2 == 0 ? DyeColor.RED : DyeColor.GREEN, DyeColor.WHITE);
        for (int x = 1; x <= w - 2; x++) { p.set(x, 1, d - 2, Blocks.BOOKSHELF); p.set(x, 2, d - 2, k == 2 ? Blocks.BARREL : Blocks.BOOKSHELF); }
        for (int x : new int[]{2, 3, 6, 7}) for (int z : new int[]{3, 5}) { p.set(x, 1, z, v.planks()); p.set(x, 2, z, p.h(x, z) % 2 == 0 ? Blocks.POTTED_FERN : Blocks.BARREL); }
        for (int x = 5; x <= 7; x++) p.set(x, 1, 1, v.planks());
        p.set(6, 2, 1, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, N));
        p.chest(1, 1, 1, E);
        p.fill(3, 1, 1, 4, 1, 2, Blocks.RED_CARPET);
        p.lantern(xd, 3, 3, true); p.lantern(xd, 3, 6, true);
        p.npcG(6, 1, 2, k % 2 == 0 ? "trader" : "buyer", "shop");
        for (int x = 0; x < w; x++) for (int z = -3; z <= -1; z++) p.set(x, 0, z, c.set().walk());
        p.set(w, 1, -1, Blocks.BARREL); p.set(w, 1, -2, Blocks.COMPOSTER);
    }

    public static void cafe(Plot p, Ctx c) {
        Style.Variant v = c.v(); int w = 11, d = 9, xd = 5;
        String[] a = {"THE RUSTY", "THE CORNER", "THE COPPER", "THE LAST", "THE BLUE"}, b = {"SPANNER", "POT", "KETTLE", "ROUND", "ANVIL"};
        int k = Math.floorMod(p.h(w, d), a.length);
        shopShell(p, v, w, d, xd, a[k], b[k]);
        awning(p, 1, w - 2, 4, DyeColor.BLUE, DyeColor.WHITE);
        for (int z = 1; z <= d - 3; z++) {
            p.set(w - 3, 1, z, v.planks()); p.slab(w - 3, 2, z, v.slab(), false); p.barrel(w - 2, 1, z, W);
            p.set(w - 2, 2, z, z % 2 == 0 ? Blocks.BREWING_STAND : Blocks.POTTED_RED_MUSHROOM);
            p.stair(w - 4, 1, z, v.stairs(), W, true);
            p.set(w - 2, 3, z, Blocks.BOOKSHELF);
        }
        p.lantern(w - 3, 3, 2, true); p.lantern(w - 3, 3, 5, true);
        for (int[] t : new int[][]{{2, 2}, {2, 5}, {6, 3}, {6, 6}}) {
            p.table(t[0], 1, t[1], v.fence(), Blocks.OAK_PRESSURE_PLATE);
            p.chair(t[0] - 1, 1, t[1], v.stairs(), E); p.chair(t[0] + 1, 1, t[1], v.stairs(), W);
            p.lantern(t[0], 3, t[1], true);
        }
        p.fill(1, 1, 1, 1, 1, d - 2, Blocks.BROWN_CARPET);
        p.chest(1, 1, d - 2, E);
        p.wallSign(w - 3, 3, d - 2, N, Plot.wallSignFor(v.planks()), "", "Menu:", "Stew 4", "Ale 6");
        for (int z = -3; z <= -1; z++) for (int x = 0; x < w; x++) p.set(x, 0, z, c.set().walk());
        for (int x = 0; x < w; x++) if (Math.abs(x - xd) > 1) p.set(x, 1, -3, v.fence());
        for (int tx : new int[]{2, w - 3}) { p.table(tx, 1, -2, v.fence(), Blocks.OAK_PRESSURE_PLATE); p.chair(tx, 1, -1, v.stairs(), N); }
        { final net.minecraft.core.BlockPos bp = p.wp(w - 4, 1, 4); p.then(() -> { if (!TownData.get(p.lv).bars.contains(bp.asLong())) TownData.get(p.lv).addBar(bp); }); }
        p.npcG(w - 5, 1, 3, "bartender", "bar"); p.npcG(3, 1, 3, "gossip", "bar"); p.npcG(7, 1, 4, "gossip", "bar");
    }

    public static void laundromat(Plot p, Ctx c) {
        Style.Variant v = c.v(); int w = 7, d = 9, xd = 3;
        shopShell(p, v, w, d, xd, "SUDS &", "BUBBLES");
        awning(p, 1, w - 2, 4, DyeColor.CYAN, DyeColor.WHITE);
        p.checker(1, 1, w - 2, d - 2, 0, Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE);
        for (int z = 2; z <= d - 3; z++) {
            p.set(1, 1, z, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, E)); p.set(1, 2, z, Blocks.QUARTZ_SLAB);
            p.set(w - 2, 1, z, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, W)); p.set(w - 2, 2, z, Blocks.QUARTZ_SLAB);
        }
        for (int z = 3; z <= 5; z++) { p.set(3, 1, z, v.fence()); p.slab(3, 2, z, Blocks.QUARTZ_SLAB, false); }
        p.set(2, 1, 7, Blocks.CAULDRON); p.set(4, 1, 7, Blocks.BARREL);
        p.chair(2, 1, 5, v.stairs(), E); p.chair(4, 1, 5, v.stairs(), W);
        p.lantern(3, 3, 3, true); p.lantern(3, 3, 6, true);
        for (int z = d; z <= d + 3; z++) for (int x = -1; x <= w; x++) p.set(x, 0, z, c.set().yard());
        for (int x : new int[]{0, w - 1}) for (int y = 1; y <= 3; y++) p.set(x, y, d + 2, v.fence());
        for (int x = 1; x <= w - 2; x++) { p.set(x, 3, d + 2, Blocks.OAK_FENCE); if (x % 2 == 1) p.set(x, 2, d + 2, new Block[]{Blocks.WHITE_WOOL, Blocks.RED_WOOL, Blocks.BLUE_WOOL, Blocks.YELLOW_WOOL}[x % 4]); }
        for (int z = -3; z <= -1; z++) for (int x = 0; x < w; x++) p.set(x, 0, z, c.set().walk());
        p.npcG(2, 1, 6, "gossip", "shop");
    }

    public static void park(Plot p, Ctx c) {
        Style.Set set = c.set(); int w = 17, d = 17, cx = 8, cz = 8;
        for (int z = 0; z < d; z++) for (int x = 0; x < w; x++) p.set(x, 0, z, set.yard());
        for (int i = 0; i < 17; i++) for (int o = -1; o <= 1; o++) { p.set(cx + o, 0, i, set.walk()); p.set(i, 0, cz + o, set.walk()); }
        for (int z = cz - 3; z <= cz + 3; z++) for (int x = cx - 3; x <= cx + 3; x++) {
            double dd = Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz));
            if (dd <= 3.2) p.set(x, 0, z, Blocks.STONE_BRICKS);
            if (dd <= 3.2 && dd > 2.2) p.set(x, 1, z, Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
            if (dd <= 2.2) p.set(x, 0, z, Blocks.WATER);
        }
        p.set(cx, 0, cz, Blocks.STONE_BRICKS); p.set(cx, 1, cz, Blocks.STONE_BRICK_WALL); p.set(cx, 2, cz, Blocks.STONE_BRICK_WALL); p.set(cx, 3, cz, Blocks.SEA_LANTERN);
        Style.Variant v = c.v();
        int[][] bs = {{cx - 4, cz - 2, 0}, {cx + 4, cz - 2, 0}, {cx - 4, cz + 2, 0}, {cx + 4, cz + 2, 0}, {cx - 2, cz - 5, 1}, {cx + 2, cz - 5, 1}, {cx - 2, cz + 5, 1}, {cx + 2, cz + 5, 1}};
        for (int[] b : bs) p.chair(b[0], 1, b[1], v.stairs(), b[2] == 0 ? (b[0] < cx ? E : W) : (b[1] < cz ? S : N));
        for (int[] l : new int[][]{{cx - 2, cz - 2}, {cx + 2, cz - 2}, {cx - 2, cz + 2}, {cx + 2, cz + 2}, {1, 1}, {w - 2, 1}, {1, d - 2}, {w - 2, d - 2}}) {
            for (int y = 1; y <= 3; y++) p.set(l[0], y, l[1], set.lampPost()); p.set(l[0], 4, l[1], Blocks.LANTERN);
        }
        for (int[] t : new int[][]{{3, 3}, {w - 4, 3}, {3, d - 4}, {w - 4, d - 4}}) tree(p, set, t[0], t[1], 4 + p.h(t[0], t[1]) % 2);
        boolean grass = set.yard() == Blocks.GRASS_BLOCK;
        for (int z = 0; z < d; z++) for (int x = 0; x < w; x++)
            if (grass && p.h(x * 3, z * 5) % 11 == 0 && Math.abs(x - cx) > 1 && Math.abs(z - cz) > 1) p.set(x, 1, z, plant(set, p.h(x, z)));
        p.npcG(cx - 4, 1, cz + 3, "gossip", "park"); p.npcG(cx + 3, 1, cz - 3, "resident", "park");
    }

    static void tree(Plot p, Style.Set set, int x, int z, int h) {
        Block log = set == Style.SNOW ? Blocks.SPRUCE_LOG : set == Style.JUNGLE ? Blocks.JUNGLE_LOG : set == Style.COAST ? Blocks.BIRCH_LOG : set == Style.DESERT || set == Style.MESA ? Blocks.ACACIA_LOG : Blocks.OAK_LOG;
        Block lv = set == Style.SNOW ? Blocks.SPRUCE_LEAVES : set == Style.JUNGLE ? Blocks.JUNGLE_LEAVES : set == Style.COAST ? Blocks.BIRCH_LEAVES : set == Style.DESERT || set == Style.MESA ? Blocks.ACACIA_LEAVES : Blocks.OAK_LEAVES;
        var leaves = lv.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int y = 1; y <= h; y++) p.set(x, y, z, log);
        for (int dy = h - 2; dy <= h + 1; dy++) {
            int r = dy >= h + 1 ? 1 : 2;
            for (int dz = -r; dz <= r; dz++) for (int dxx = -r; dxx <= r; dxx++) {
                if (Math.abs(dxx) == r && Math.abs(dz) == r && p.h(x + dxx, z + dz + dy) % 3 == 0) continue;
                if (dxx == 0 && dz == 0 && dy <= h) continue;
                p.set(x + dxx, dy, z + dz, leaves);
            }
        }
    }
}
