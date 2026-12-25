/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;

import static net.indcomplex.regions.Gen.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Frostpine, Mangrove Landing, Copperhead Gulch, Crossroads, Gull Harbor. */
public final class Outposts {
    private Outposts() {}

    static void ladder(Canvas c, int x, int y1, int y2, int z, Direction f) {
        for (int y = y1; y <= y2; y++) c.set(x, y, z, LADDER.defaultBlockState().setValue(LadderBlock.FACING, f));
    }
    static void hang(Canvas c, int x, int y, int z) { c.set(x, y, z, LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true)); }

    // ====================================================================== FROSTPINE (76 x 66, gate south)
    static void frostpine(Canvas c) {
        c.flatten(0, 0, 75, 65, SNOW_BLOCK.defaultBlockState(), DIRT.defaultBlockState(), 30);
        for (int x = 0; x < 76; x++) for (int z = 0; z < 66; z++) { double r = c.rnd(x, 3, z); if (r < 0.12) c.set(x, 0, z, r < 0.05 ? PACKED_ICE : COARSE_DIRT); }
        for (int z = 40; z < 66; z++) for (int x = 36; x <= 40; x++) c.set(x, 0, z, c.pickB(x, 0, z, GRAVEL, COARSE_DIRT, PODZOL));
        for (int x = 10; x <= 66; x++) for (int z = 34; z <= 36; z++) c.set(x, 0, z, c.pickB(x, 0, z, GRAVEL, COARSE_DIRT));
        for (int i = 0; i < 80; i++) { int x = (int) (c.rnd(i, 1, 5) * 76), z = (int) (c.rnd(i, 2, 5) * 66); if (x < 2 || x > 73 || z < 2 || z > 63) Kit.spruce(c, x, 1, z, 8 + (int) (c.rnd(i, 3, 5) * 6), true); }
        for (int x = 3; x <= 72; x++) for (int z : new int[]{3, 62}) pal(c, x, z, (x + z) % 3 == 0);
        for (int z = 3; z <= 62; z++) for (int x : new int[]{3, 72}) pal(c, x, z, (x + z) % 3 == 0);
        for (int x = 34; x <= 42; x++) for (int y = 1; y <= 7; y++) c.set(x, y, 62, AIR);
        for (int y = 1; y <= 10; y++) for (int x : new int[]{33, 43}) { c.log(x, y, 62, SPRUCE_LOG, 'y'); c.log(x, y, 61, SPRUCE_LOG, 'y'); }
        c.fill(33, 8, 61, 43, 9, 62, SPRUCE_PLANKS); for (int x = 33; x <= 43; x++) c.set(x, 10, 62, SPRUCE_FENCE);
        Kit.sign(c, 38, 8, 63, S, SPRUCE_WALL_SIGN, "FROSTPINE", "TRADING POST", "Furs - Timber - Coal");
        hang(c, 35, 7, 62); hang(c, 41, 7, 62);
        for (int[] k : new int[][]{{1, 1}, {70, 1}, {1, 60}, {70, 60}}) tower(c, k[0], k[1]);
        // central plaza with fire pit
        c.fillPick(30, 0, 27, 46, 0, 39, GRAVEL, COBBLESTONE, GRAVEL, STONE);
        c.cyl(38, 33, 3.3, 0, 0, STONE_BRICKS); c.tube(38, 33, 3.3, 1, 1, COBBLESTONE_WALL); c.cyl(38, 33, 2.2, 0, 0, NETHERRACK);
        for (int dx = -1; dx <= 1; dx++) c.set(38 + dx, 1, 33, CAMPFIRE);
        for (int k = 0; k < 4; k++) { int bx = 38 + (k < 2 ? -6 : 6), bz = 33 + (k % 2 == 0 ? -3 : 3); c.logLine(bx, 1, bz - 1, bx, 1, bz + 1, SPRUCE_LOG, 'z'); }
        // trading lodge (long hall) + porch
        Gen.hut(c, 22, 8, 54, 24, 6, SPRUCE, S, true, 1);
        c.fill(23, 1, 9, 53, 5, 23, AIR);
        for (int x = 22; x <= 54; x += 4) for (int y = 1; y <= 5; y++) c.log(x, y, 26, SPRUCE_LOG, 'y');
        c.fill(21, 0, 25, 55, 0, 27, SPRUCE_PLANKS);
        c.fill(21, 6, 25, 55, 6, 27, SPRUCE_PLANKS);
        for (int x = 24; x <= 52; x += 8) { c.set(x, 1, 26, BARREL); hang(c, x + 4, 5, 26); }
        for (int x = 26; x <= 50; x++) { c.set(x, 1, 16, SPRUCE_PLANKS); c.slab(x, 2, 16, SPRUCE_SLAB, false); }
        for (int x = 24; x <= 52; x += 2) Kit.goods(c, x, 3, 16, "wood", S);
        for (int x = 24; x <= 52; x += 3) { c.set(x, 1, 10, BARREL); c.set(x, 2, 10, x % 2 == 0 ? BARREL : CHEST); c.set(x + 1, 1, 10, SPRUCE_PLANKS); }
        for (int x = 25; x <= 51; x += 6) hang(c, x, 5, 13);
        c.fill(24, 1, 20, 52, 1, 22, RED_CARPET);
        for (int x = 25; x <= 51; x += 4) Kit.table(c, x, 1, 21, SPRUCE_FENCE, SPRUCE_PRESSURE_PLATE);
        for (int x = 24; x <= 50; x += 5) { c.set(x, 4, 25, GRAY_WOOL); c.set(x, 3, 25, GRAY_WOOL); c.set(x + 1, 3, 25, WHITE_WOOL); }
        // furrier hut + drying racks
        Gen.hut(c, 6, 10, 18, 20, 4, SPRUCE, S, false, 2);
        for (int x = 6; x <= 18; x += 3) for (int y = 1; y <= 3; y++) { c.set(x, y, 25, SPRUCE_FENCE); c.set(x, y, 29, SPRUCE_FENCE); }
        for (int x = 6; x <= 18; x++) { c.set(x, 3, 25, SPRUCE_FENCE); c.set(x, 3, 29, SPRUCE_FENCE); if (x % 3 != 0) { c.set(x, 2, 25, x % 2 == 0 ? BROWN_WOOL : WHITE_WOOL); c.set(x, 2, 29, x % 2 == 0 ? GRAY_WOOL : LIGHT_GRAY_WOOL); c.set(x, 1, 25, x % 4 == 0 ? BROWN_WOOL : AIR); } }
        // bunkhouses
        Gen.hut(c, 58, 8, 69, 16, 4, SPRUCE, W, false, 0); Gen.hut(c, 58, 20, 69, 28, 4, SPRUCE, W, false, 2);
        for (int[] k : new int[][]{{60, 11}, {63, 11}, {66, 11}, {60, 24}, {63, 24}, {66, 24}}) Kit.bed(c, k[0], 1, k[1], S, k[0] % 2 == 0 ? BLUE_BED : RED_BED);
        sawmill(c, 6, 36, 22, 54);
        mine(c, 50, 38, 71, 60);
        for (int i = 0; i < 5; i++) Kit.crateStack(c, 26 + i * 4, 1, 56, 2, SPRUCE_LOG);
        for (int k = 0; k < 4; k++) { int bx = 30 + k * 6; c.set(bx, 1, 45, BARREL); c.set(bx, 2, 45, CAMPFIRE); }
        for (int x = 4; x < 72; x++) for (int z = 4; z < 62; z++) if (c.isAirAt(x, 1, z) && c.rnd(x, 9, z) < 0.07) Kit.snowLayer(c, x, 1, z, 1 + (int) (c.rnd(x, 9, z + 3) * 40) % 2);
        c.npc(38, 1, 12, "frostpine_timber", "merchant");
        c.npc(12, 1, 27, "frostpine_furs", "merchant");
        c.npc(58, 1, 62, "frostpine_mining", "merchant");
    }
    static void pal(Canvas c, int x, int z, boolean tall) {
        for (int y = 1; y <= 5; y++) c.log(x, y, z, SPRUCE_LOG, 'y');
        if (tall) c.set(x, 6, z, SPRUCE_FENCE);
    }
    static void tower(Canvas c, int x1, int z1) {
        int x2 = x1 + 4, z2 = z1 + 4;
        for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) for (int y = 1; y <= 9; y++) c.log(k[0], y, k[1], SPRUCE_LOG, 'y');
        c.fill(x1, 8, z1, x2, 8, z2, SPRUCE_PLANKS); c.walls(x1, 9, z1, x2, 9, z2, SPRUCE_FENCE);
        ladder(c, x1 + 1, 1, 8, z1 + 1, S);
        c.set(x1 + 1, 8, z1 + 1, AIR);
        for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) for (int y = 10; y <= 11; y++) c.log(k[0], y, k[1], SPRUCE_LOG, 'y');
        Kit.hip(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, 12, DARK_OAK_STAIRS, DARK_OAK_PLANKS, DARK_OAK_SLAB);
        hang(c, x1 + 2, 11, z1 + 2);
    }
    static void sawmill(Canvas c, int x1, int z1, int x2, int z2) {
        c.fillPick(x1, 0, z1, x2, 0, z2, SPRUCE_PLANKS, DARK_OAK_PLANKS, SPRUCE_PLANKS, COARSE_DIRT);
        for (int x = x1; x <= x2; x += 4) for (int z : new int[]{z1, z2}) for (int y = 1; y <= 5; y++) c.log(x, y, z, SPRUCE_LOG, 'y');
        c.logLine(x1, 6, z1, x2, 6, z1, STRIPPED_SPRUCE_LOG, 'x'); c.logLine(x1, 6, z2, x2, 6, z2, STRIPPED_SPRUCE_LOG, 'x');
        for (int z = z1 + 2; z <= z2 - 2; z += 4) c.logLine(x1, 6, z, x2, 6, z, SPRUCE_LOG, 'x');
        Kit.gable(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, 7, false, SPRUCE_STAIRS, SPRUCE_SLAB, SPRUCE_PLANKS);
        c.logLine(x1 + 3, 1, z1 + 5, x2 - 3, 1, z1 + 5, SPRUCE_LOG, 'x');
        for (int x = x1 + 2; x <= x2 - 2; x++) c.set(x, 1, z1 + 8, x % 3 == 0 ? STONECUTTER : SPRUCE_PLANKS);
        c.set(x1 + 5, 2, z1 + 8, IRON_BLOCK); c.set(x1 + 9, 2, z1 + 8, GRINDSTONE);
        for (int z = z1 + 11; z <= z2 - 2; z += 3) { Kit.crateStack(c, x1 + 2, 1, z, 3, SPRUCE_PLANKS); Kit.crateStack(c, x2 - 3, 1, z, 3, STRIPPED_SPRUCE_LOG); }
        for (int z = z1 + 2; z <= z2 - 2; z += 6) hang(c, (x1 + x2) / 2, 5, z);
        for (int i = 0; i < 4; i++) c.logLine(x1 + 1, 1 + i / 2, z2 + 2 + (i % 2), x2 - 1, 1 + i / 2, z2 + 2 + (i % 2), SPRUCE_LOG, 'x');
    }
    static void mine(Canvas c, int x1, int z1, int x2, int z2) {
        for (int x = x1 + 6; x <= x2; x++) for (int z = z1; z <= z2; z++) {
            double d = Math.max(Math.abs(x - (x1 + 14)) / 9.0, Math.abs(z - (z1 + 10)) / 11.0);
            int h = (int) Math.round(7 * (1 - d * d));
            for (int y = 1; y <= h; y++) c.set(x, y, z, y == h ? (c.rnd(x, y, z) < 0.5 ? SNOW_BLOCK : STONE) : (c.rnd(x, y, z) < 0.12 ? COAL_ORE : c.rnd(x, y, z) < 0.2 ? IRON_ORE : STONE));
        }
        c.fill(x1 + 6, 1, z1 + 8, x2 - 4, 3, z1 + 12, AIR);
        for (int x = x1 + 6; x <= x2 - 4; x += 3) { c.set(x, 1, z1 + 7, SPRUCE_LOG); c.set(x, 2, z1 + 7, SPRUCE_LOG); c.set(x, 1, z1 + 13, SPRUCE_LOG); c.set(x, 2, z1 + 13, SPRUCE_LOG); c.fill(x, 3, z1 + 8, x, 3, z1 + 12, SPRUCE_PLANKS); hang(c, x, 2, z1 + 10); }
        for (int x = x1 - 6; x <= x2 - 4; x++) { c.set(x, 0, z1 + 10, GRAVEL); c.set(x, 1, z1 + 10, RAIL); }
        cart(c, x1 - 2, z1 + 10); cart(c, x1 + 9, z1 + 10);
        // headframe tower
        int hx = x1 + 1, hz = z1 + 10;
        for (int dz : new int[]{-3, 3}) for (int y = 1; y <= 12; y++) { c.log(hx - 1, y, hz + dz, SPRUCE_LOG, 'y'); c.log(hx + 1, y, hz + dz, SPRUCE_LOG, 'y'); }
        for (int y = 3; y <= 11; y += 4) for (int dz : new int[]{-3, 3}) c.logLine(hx - 1, y, hz + dz, hx + 1, y, hz + dz, SPRUCE_LOG, 'x');
        for (int y = 3; y <= 11; y += 4) { c.logLine(hx - 1, y, hz - 3, hx - 1, y, hz + 3, SPRUCE_LOG, 'z'); c.logLine(hx + 1, y, hz - 3, hx + 1, y, hz + 3, SPRUCE_LOG, 'z'); }
        c.logLine(hx - 1, 13, hz - 3, hx - 1, 13, hz + 3, DARK_OAK_LOG, 'z'); c.logLine(hx + 1, 13, hz - 3, hx + 1, 13, hz + 3, DARK_OAK_LOG, 'z');
        c.set(hx, 12, hz - 2, IRON_BLOCK); c.set(hx, 12, hz + 2, IRON_BLOCK); c.set(hx, 12, hz, TARGET);
        for (int y = 2; y <= 11; y++) c.set(hx, y, hz, CHAIN);
        c.set(hx, 1, hz, COAL_BLOCK);
        Gen.hut(c, x1 - 2, z1 + 14, x1 + 8, z1 + 21, 4, SPRUCE, N, true, 1);
        for (int i = 0; i < 5; i++) Kit.crateStack(c, x1 + 6 + i * 2, 1, z1 + 23, 1 + i % 2, i % 2 == 0 ? COAL_BLOCK : RAW_IRON_BLOCK);
    }
    static void cart(Canvas c, int x, int z) {
        c.set(x, 1, z, CAULDRON); c.set(x + 1, 1, z, COAL_BLOCK); c.set(x - 1, 1, z, RAW_IRON_BLOCK);
        c.set(x, 2, z, COAL_BLOCK);
    }

    // ====================================================================== MANGROVE LANDING (92 x 76)
    static void mangrove(Canvas c) {
        c.flatten(0, 0, 91, 75, MUD.defaultBlockState(), MUD.defaultBlockState(), 34);
        for (int x = 0; x < 92; x++) for (int z = 0; z < 76; z++) { double r = c.rnd(x, 4, z); c.set(x, 0, z, r < 0.22 ? MUD : r < 0.7 ? GRASS_BLOCK : r < 0.92 ? MOSS_BLOCK : PODZOL); }
        // river through z 26..36, deeper in the middle
        for (int x = 0; x < 92; x++) for (int z = 26; z <= 36; z++) {
            int d = (z <= 27 || z >= 35) ? 1 : 3;
            for (int y = -d; y <= 0; y++) c.set(x, y, z, WATER);
            c.set(x, -d - 1, z, MUD);
            if (c.rnd(x, 5, z) < 0.04) c.set(x, 1, z, LILY_PAD);
        }
        for (int i = 0; i < 90; i++) { int x = (int) (c.rnd(i, 1, 6) * 92), z = (int) (c.rnd(i, 2, 6) * 76); if (z > 20 && z < 42) continue; if (x > 6 && x < 86 && z > 5 && z < 70) continue; Kit.jungleTree(c, x, 1, z, 9 + (int) (c.rnd(i, 3, 6) * 8)); }
        deck(c, 6, 21, 86, 25, true);
        deck(c, 6, 37, 86, 41, true);
        for (int x = 14; x <= 78; x += 16) deck(c, x, 26, x + 2, 36, false);
        stilt(c, 8, 6, 21, 17, 0, true); stilt(c, 25, 6, 37, 17, 1, true); stilt(c, 41, 6, 52, 17, 2, true); stilt(c, 57, 6, 69, 17, 3, true); stilt(c, 73, 6, 85, 17, 0, true);
        stilt(c, 8, 45, 20, 56, 1, false); stilt(c, 25, 45, 37, 56, 2, false); stilt(c, 42, 45, 56, 57, 3, false); stilt(c, 62, 45, 76, 57, 0, false);
        boat(c, 26, 28); boat(c, 62, 30); boat(c, 36, 32);
        for (int i = 0; i < 12; i++) Kit.crateStack(c, 10 + i * 6, 1, 23, 2, i % 2 == 0 ? BARREL : CHEST);
        for (int x = 8; x <= 84; x += 6) { for (int y = 1; y <= 4; y++) { c.set(x, y, 21, JUNGLE_FENCE); c.set(x, y, 41, JUNGLE_FENCE); } c.set(x, 5, 21, LANTERN); c.set(x, 5, 41, LANTERN); }
        for (int x = 20; x <= 76; x += 14) c.set(x, 6, 41, RED_STAINED_GLASS);
        c.npc(46, 3, 15, "mangrove_bauxite", "merchant"); c.npc(31, 3, 14, "mangrove_rare", "merchant"); c.npc(14, 3, 53, "mangrove_arms", "dealer"); c.regBlock(18, 3, 50, "indcomplex:fence_desk", W); // heists: Smugglers' Cove fence
        Kit.sign(c, 46, 4, 20, N, JUNGLE_WALL_SIGN, "MANGROVE", "LANDING", "No questions");
    }
    static void deck(Canvas c, int x1, int z1, int x2, int z2, boolean rail) {
        c.fillPick(x1, 0, z1, x2, 0, z2, JUNGLE_PLANKS, SPRUCE_PLANKS, JUNGLE_PLANKS, DARK_OAK_PLANKS);
        for (int x = x1; x <= x2; x += 4) for (int z = z1; z <= z2; z += 4) for (int y = -4; y < 0; y++) c.log(x, y, z, MANGROVE_LOG, 'y');
        if (rail) for (int x = x1; x <= x2; x += 2) { c.set(x, 1, z1, JUNGLE_FENCE); c.set(x, 1, z2, JUNGLE_FENCE); }
    }
    static void stilt(Canvas c, int x1, int z1, int x2, int z2, int style, boolean north) {
        int fy = 2;
        for (int x = x1; x <= x2; x += 4) for (int z = z1; z <= z2; z += 4) for (int y = -3; y <= fy; y++) c.log(x, y, z, MANGROVE_LOG, 'y');
        c.fill(x1, fy, z1, x2, fy, z2, JUNGLE_PLANKS);
        int h = fy + 4;
        Block wall = style % 2 == 0 ? BAMBOO_PLANKS : JUNGLE_PLANKS;
        c.walls(x1, fy + 1, z1, x2, h, z2, wall);
        for (int y = fy + 1; y <= h; y++) for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.log(k[0], y, k[1], STRIPPED_JUNGLE_LOG, 'y');
        for (int x = x1 + 2; x <= x2 - 2; x += 3) for (int z : new int[]{z1, z2}) { c.set(x, fy + 2, z, GLASS_PANE); c.set(x, fy + 3, z, GLASS_PANE); }
        for (int z = z1 + 2; z <= z2 - 2; z += 3) for (int x : new int[]{x1, x2}) c.set(x, fy + 2, z, GLASS_PANE);
        Direction dd = north ? S : N;
        int dx = (x1 + x2) / 2, dz = north ? z2 : z1;
        c.set(dx, fy + 1, dz, AIR); c.set(dx, fy + 2, dz, AIR);
        Kit.door(c, dx, fy + 1, dz, BAMBOO_DOOR, dd);
        int pz = dz + dd.getStepZ();
        c.fill(dx - 1, fy, pz, dx + 1, fy, pz + dd.getStepZ(), JUNGLE_PLANKS);
        Kit.hangingLantern(c, dx - 1, fy + 3, pz, 0);
        Kit.hip(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, h + 1, style % 2 == 0 ? BAMBOO_STAIRS : JUNGLE_STAIRS, wall, style % 2 == 0 ? BAMBOO_SLAB : JUNGLE_SLAB);
        for (int x = x1 - 1; x <= x2 + 1; x++) { if (c.rnd(x, 5, z1) < 0.4) Kit.vine(c, x, h, z1 - 2, N); if (c.rnd(x, 6, z2) < 0.4) Kit.vine(c, x, h, z2 + 2, S); }
        int cx = (x1 + x2) / 2, cz = (z1 + z2) / 2;
        hang(c, cx, h, cz);
        Kit.bed(c, x2 - 1, fy + 1, z2 - 1, N, RED_BED); Kit.barrel(c, x1 + 1, fy + 1, z2 - 1); Kit.chest(c, x1 + 1, fy + 1, z1 + 1, E);
        c.fill(cx - 1, fy + 1, cz + 1, cx + 1, fy + 1, cz + 1, GREEN_CARPET);
        // counter + goods
        int cz2 = north ? z1 + 3 : z2 - 3;
        for (int x = x1 + 2; x <= x2 - 2; x++) { c.set(x, fy + 1, cz2, JUNGLE_PLANKS); c.slab(x, fy + 2, cz2, JUNGLE_SLAB, false); Kit.goods(c, x, fy + 3, cz2, x % 2 == 0 ? "ore" : "spice", S); }
    }
    static void boat(Canvas c, int x, int z) {
        for (int i = 0; i < 7; i++) for (int j = 0; j < 3; j++) {
            c.set(x + i, 0, z + j, DARK_OAK_PLANKS);
            if (j != 1 || i == 0 || i == 6) c.set(x + i, 1, z + j, i == 0 || i == 6 ? DARK_OAK_SLAB : DARK_OAK_PLANKS);
        }
        c.set(x + 1, 1, z + 1, BARREL); c.set(x + 2, 1, z + 1, CHEST); c.set(x + 5, 1, z + 1, LANTERN);
    }

    // ====================================================================== COPPERHEAD GULCH (92 x 76)
    static void copperhead(Canvas c) {
        c.flatten(0, 0, 91, 75, RED_SAND.defaultBlockState(), RED_TERRACOTTA.defaultBlockState(), 36);
        for (int x = 0; x < 92; x++) for (int z = 0; z < 76; z++) { double r = c.rnd(x, 7, z); c.set(x, 0, z, r < 0.5 ? RED_SAND : r < 0.65 ? TERRACOTTA : r < 0.8 ? ORANGE_TERRACOTTA : COARSE_DIRT); }
        for (int z = 0; z < 76; z++) for (int x = 38; x <= 52; x++) c.set(x, 0, z, c.pickB(x, 0, z, COARSE_DIRT, DIRT_PATH, COARSE_DIRT, PACKED_MUD));
        for (int x = 0; x < 92; x++) for (int z = 0; z < 76; z++) if ((x < 3 || x > 88 || z < 3 || z > 72) && c.rnd(x, 8, z) < 0.03) { if (c.rnd(x, 9, z) < 0.5) Kit.cactus(c, x, 1, z, 1 + (int) (c.rnd(x, 10, z) * 3)); else Kit.deadBush(c, x, 1, z); }
        for (int[] k : new int[][]{{8, 6, 6}, {82, 66, 7}, {6, 66, 5}, {84, 40, 6}}) butte(c, k[0], k[1], k[2]);
        saloon(c, 24, 8, 36, 24);
        front(c, 24, 28, 36, 38, "GENERAL STORE", ORANGE_TERRACOTTA, false);
        front(c, 24, 42, 36, 52, "ASSAY OFFICE", BROWN_TERRACOTTA, true);
        front(c, 24, 56, 36, 66, "BANK", WHITE_TERRACOTTA, false);
        front(c, 54, 8, 66, 20, "SHERIFF", RED_TERRACOTTA, false);
        front(c, 54, 24, 66, 36, "BLASTING SUPPLY", YELLOW_TERRACOTTA, true);
        front(c, 54, 40, 66, 52, "HOTEL", LIGHT_GRAY_TERRACOTTA, false);
        front(c, 54, 56, 66, 66, "SMITHY", BROWN_TERRACOTTA, true);
        mineEntrance(c, 72, 4, 90, 28);
        waterTower(c, 14, 40);
        c.fill(70, 0, 40, 86, 0, 56, COARSE_DIRT);
        Gen.hut(c, 74, 44, 82, 52, 3, Gen.WEST, W, false, 1);
        for (int x = 75; x <= 81; x += 2) { c.set(x, 1, 48, TNT); c.set(x, 2, 48, TNT); c.set(x, 1, 46, BARREL); }
        for (int z = 10; z <= 66; z += 8) for (int y = 1; y <= 2; y++) { c.set(37, y, z, DARK_OAK_FENCE); c.set(37, y, z + 2, DARK_OAK_FENCE); c.set(53, y, z + 4, DARK_OAK_FENCE); c.set(53, y, z + 6, DARK_OAK_FENCE); if (y == 2) { c.set(37, y, z + 1, DARK_OAK_FENCE); c.set(53, y, z + 5, DARK_OAK_FENCE); } }
        for (int z = 14; z <= 62; z += 16) { c.set(38, 1, z, WATER_CAULDRON); c.set(39, 1, z, BARREL); }
        for (int z = 6; z <= 70; z += 8) { c.set(39, 1, z, DARK_OAK_FENCE); c.set(39, 2, z, DARK_OAK_FENCE); c.set(39, 3, z, LANTERN); }
        wagon(c, 44, 33); wagon(c, 14, 8);
        c.npc(30, 1, 47, "copperhead_assay", "merchant"); c.npc(60, 1, 30, "copperhead_powder", "merchant"); c.npc(78, 1, 50, "copperhead_arms", "dealer");
    }
    static void butte(Canvas c, int cx, int cz, int r) {
        for (int x = cx - r - 1; x <= cx + r + 1; x++) for (int z = cz - r - 1; z <= cz + r + 1; z++) {
            double d = Canvas.dist(x - cx, z - cz); if (d > r) continue;
            int h = (int) Math.round((r - d * 0.6) * 1.8 + c.rnd(x, 2, z) * 2);
            for (int y = 1; y <= h; y++) c.set(x, y, z, y % 5 == 0 ? YELLOW_TERRACOTTA : y % 4 == 0 ? WHITE_TERRACOTTA : y % 3 == 0 ? ORANGE_TERRACOTTA : y % 2 == 0 ? RED_TERRACOTTA : TERRACOTTA);
        }
    }
    static void front(Canvas c, int x1, int z1, int x2, int z2, String name, Block trim, boolean metal) {
        boolean west = x2 < 45;
        Direction face = west ? E : W;
        Block wall = metal ? SPRUCE_PLANKS : OAK_PLANKS;
        int h = 6;
        c.room(x1, 0, z1, x2, h, z2, wall);
        for (int y = 1; y <= h; y++) for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.set(k[0], y, k[1], DARK_OAK_LOG);
        int fx = west ? x2 : x1;
        for (int z = z1; z <= z2; z++) { c.set(fx, h + 1, z, trim); c.set(fx, h + 2, z, SPRUCE_PLANKS); c.set(fx, h + 3, z, DARK_OAK_PLANKS); }
        int mz = (z1 + z2) / 2;
        Kit.sign(c, fx + face.getStepX(), h + 2, mz, face, SPRUCE_WALL_SIGN, name);
        for (int z = z1 + 2; z <= z2 - 2; z += 3) { if (Math.abs(z - mz) <= 1) continue; c.set(fx, 2, z, GLASS_PANE); c.set(fx, 3, z, GLASS_PANE); }
        c.set(fx, 1, mz, AIR); c.set(fx, 2, mz, AIR);
        Kit.door(c, fx, 1, mz, DARK_OAK_DOOR, face);
        int px1 = west ? x2 + 1 : x1 - 3, px2 = west ? x2 + 3 : x1 - 1;
        c.fill(px1, 0, z1, px2, 0, z2, SPRUCE_PLANKS);
        int post = west ? px2 : px1;
        for (int z = z1; z <= z2; z += 4) for (int y = 1; y <= 4; y++) c.set(post, y, z, DARK_OAK_FENCE);
        for (int z = z1; z <= z2; z++) for (int x = px1; x <= px2; x++) c.stair(x, 5, z, SPRUCE_STAIRS, west ? W : E, false);
        for (int z = z1 + 2; z <= z2; z += 4) hang(c, post, 4, z);
        c.set(west ? px1 : px2, 1, z1 + 1, BARREL); c.set(west ? px1 : px2, 1, z2 - 1, BARREL);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, SPRUCE_PLANKS);
        int counter = west ? x2 - 4 : x1 + 4, back = west ? x1 + 1 : x2 - 1;
        for (int z = z1 + 2; z <= z2 - 2; z++) { c.set(counter, 1, z, SPRUCE_PLANKS); c.slab(counter, 2, z, SPRUCE_SLAB, false); c.set(back, 1, z, BOOKSHELF); c.set(back, 2, z, z % 2 == 0 ? BARREL : BOOKSHELF); Kit.goods(c, back, 3, z, metal ? "metal" : "food", face); }
        Kit.hangingLantern(c, (x1 + x2) / 2, h - 1, mz - 3, 0); Kit.hangingLantern(c, (x1 + x2) / 2, h - 1, mz + 3, 0);
        Kit.gable(c, x1, z1 - 1, x2, z2 + 1, h + 1, true, SPRUCE_STAIRS, SPRUCE_SLAB, SPRUCE_PLANKS);
    }
    static void saloon(Canvas c, int x1, int z1, int x2, int z2) {
        front(c, x1, z1, x2, z2, "SALOON", RED_TERRACOTTA, false);
        int h = 6;
        c.fill(x1, h, z1, x2, h, z2, OAK_PLANKS);
        for (int y = h + 1; y <= h + 4; y++) c.walls(x1, y, z1, x2, y, z2, SPRUCE_PLANKS);
        for (int y = h + 1; y <= h + 4; y++) for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.set(k[0], y, k[1], DARK_OAK_LOG);
        c.fill(x1, h + 5, z1, x2, h + 5, z2, DARK_OAK_PLANKS);
        // balcony over the porch
        c.fill(x2 + 1, h, z1, x2 + 3, h, z2, SPRUCE_PLANKS);
        for (int z = z1; z <= z2; z++) c.set(x2 + 3, h + 1, z, DARK_OAK_FENCE);
        for (int y = h + 1; y <= h + 3; y++) { c.set(x2 + 3, y, z1, DARK_OAK_FENCE); c.set(x2 + 3, y, z2, DARK_OAK_FENCE); }
        for (int z = z1 + 3; z <= z2 - 3; z += 3) { c.set(x2, h + 2, z, GLASS_PANE); c.set(x2, h + 3, z, GLASS_PANE); }
        c.set(x2, h + 1, (z1 + z2) / 2, AIR); c.set(x2, h + 2, (z1 + z2) / 2, AIR); Kit.door(c, x2, h + 1, (z1 + z2) / 2, DARK_OAK_DOOR, E);
        for (int z = z1 + 2; z <= z2 - 2; z += 4) Kit.bed(c, x1 + 1, h + 1, z, E, z % 8 == 2 ? RED_BED : BLUE_BED);
        Kit.hangingLantern(c, (x1 + x2) / 2, h + 4, (z1 + z2) / 2, 0);
        for (int z = z1 + 3; z <= z2 - 3; z += 4) { Kit.table(c, x1 + 6, 1, z, DARK_OAK_FENCE, SPRUCE_PRESSURE_PLATE); Kit.chair(c, x1 + 5, 1, z, DARK_OAK_STAIRS, E); Kit.chair(c, x1 + 7, 1, z, DARK_OAK_STAIRS, W); }
        c.set(x1 + 1, 1, z1 + 1, NOTE_BLOCK); c.set(x1 + 1, 1, z1 + 2, JUKEBOX);
    }
    static void mineEntrance(Canvas c, int x1, int z1, int x2, int z2) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) {
            double d = Math.max(Math.abs(x - (x1 + x2) / 2.0) / 10.5, Math.abs(z - (z1 + z2) / 2.0) / 13.0);
            int h = (int) Math.round(12 * (1 - d * d) + c.rnd(x, 1, z) * 2);
            for (int y = 1; y <= h; y++) c.set(x, y, z, y % 4 == 0 ? TERRACOTTA : y % 3 == 0 ? RED_TERRACOTTA : y % 2 == 0 ? ORANGE_TERRACOTTA : RED_SANDSTONE);
        }
        int mz = (z1 + z2) / 2;
        c.fill(x1 - 8, 1, mz - 1, x1 + 12, 4, mz + 1, AIR);
        for (int y = 1; y <= 5; y++) { c.set(x1 - 1, y, mz - 2, DARK_OAK_LOG); c.set(x1 - 1, y, mz + 2, DARK_OAK_LOG); }
        c.fill(x1 - 1, 5, mz - 2, x1 - 1, 5, mz + 2, DARK_OAK_LOG);
        for (int x = x1 - 8; x <= x1 + 12; x++) { c.set(x, 0, mz, GRAVEL); c.set(x, 1, mz, RAIL); }
        for (int x = x1; x <= x1 + 12; x += 3) { c.set(x, 4, mz - 1, DARK_OAK_LOG); c.set(x, 4, mz + 1, DARK_OAK_LOG); c.set(x, 4, mz, DARK_OAK_PLANKS); hang(c, x, 3, mz); }
        cart(c, x1 - 5, mz);
        for (int i = 0; i < 20; i++) { int x = x1 + 2 + (int) (c.rnd(i, 3, 3) * (x2 - x1 - 4)), z = z1 + 2 + (int) (c.rnd(i, 4, 3) * (z2 - z1 - 4)); int y = 1 + (int) (c.rnd(i, 5, 3) * 6); c.set(x, y, z, i % 3 == 0 ? GOLD_ORE : COPPER_ORE); }
        Kit.sign(c, x1 - 2, 3, mz - 3, W, SPRUCE_WALL_SIGN, "COPPERHEAD", "MINE No.1", "Keep out");
    }
    static void waterTower(Canvas c, int x, int z) {
        for (int[] k : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) for (int y = 1; y <= 12; y++) c.log(x + k[0], y, z + k[1], DARK_OAK_LOG, 'y');
        for (int y = 3; y <= 11; y += 4) { c.logLine(x - 2, y, z - 2, x + 2, y, z - 2, DARK_OAK_LOG, 'x'); c.logLine(x - 2, y, z + 2, x + 2, y, z + 2, DARK_OAK_LOG, 'x'); c.logLine(x - 2, y, z - 2, x - 2, y, z + 2, DARK_OAK_LOG, 'z'); c.logLine(x + 2, y, z - 2, x + 2, y, z + 2, DARK_OAK_LOG, 'z'); }
        c.fill(x - 3, 13, z - 3, x + 3, 13, z + 3, DARK_OAK_PLANKS);
        c.tube(x, z, 3.3, 14, 19, SPRUCE_PLANKS); c.tube(x, z, 3.3, 15, 15, IRON_BLOCK); c.tube(x, z, 3.3, 18, 18, IRON_BLOCK);
        c.cyl(x, z, 2.8, 14, 17, WATER); c.cyl(x, z, 3.3, 20, 20, DARK_OAK_PLANKS); c.cyl(x, z, 2.2, 21, 21, DARK_OAK_PLANKS); c.set(x, 22, z, DARK_OAK_SLAB);
        ladder(c, x, 1, 13, z - 3, N);
        Kit.sign(c, x, 16, z + 4, S, SPRUCE_WALL_SIGN, "COPPERHEAD");
    }
    static void wagon(Canvas c, int x, int z) {
        c.fill(x, 2, z, x + 3, 2, z + 6, SPRUCE_PLANKS);
        for (int zz : new int[]{z, z + 6}) for (int xx : new int[]{x - 1, x + 4}) { c.set(xx, 1, zz, SPRUCE_PLANKS); c.set(xx, 2, zz, SPRUCE_PLANKS); }
        for (int i = 0; i <= 6; i++) { c.set(x, 3, z + i, SPRUCE_FENCE); c.set(x + 3, 3, z + i, SPRUCE_FENCE); }
        for (int y = 3; y <= 5; y++) for (int[] k : new int[][]{{0, 0}, {3, 0}, {0, 6}, {3, 6}}) c.set(x + k[0], y, z + k[1], SPRUCE_FENCE);
        for (int i = 0; i <= 3; i++) for (int j = 0; j <= 6; j++) c.set(x + i, 6, z + j, WHITE_WOOL);
        c.set(x + 1, 3, z + 2, BARREL); c.set(x + 2, 3, z + 4, BARREL); c.set(x + 1, 3, z + 4, CHEST); c.set(x + 1, 3, z + 3, TNT);
    }

    // ====================================================================== CROSSROADS (100 x 84)
    static void crossroads(Canvas c) {
        c.flatten(0, 0, 99, 83, GRASS_BLOCK.defaultBlockState(), DIRT.defaultBlockState(), 26);
        for (int x = 0; x < 100; x++) for (int z = 0; z < 84; z++) if (c.rnd(x, 6, z) < 0.08) c.set(x, 0, z, COARSE_DIRT);
        for (int x = 0; x < 100; x++) for (int z = 38; z <= 45; z++) road(c, x, z, z == 41 || z == 42, x % 6 < 3);
        for (int z = 0; z < 84; z++) for (int x = 46; x <= 53; x++) if (z < 38 || z > 45) road(c, x, z, x == 49 || x == 50, z % 6 < 3);
        for (int x = 46; x <= 53; x++) for (int z = 38; z <= 45; z++) c.set(x, 0, z, GRAY_CONCRETE);
        for (int x = 46; x <= 53; x++) { c.set(x, 0, 37, x % 2 == 0 ? WHITE_CONCRETE : GRAY_CONCRETE); c.set(x, 0, 46, x % 2 == 0 ? WHITE_CONCRETE : GRAY_CONCRETE); }
        c.fill(56, 0, 28, 94, 0, 36, GRAY_CONCRETE); c.fill(5, 0, 47, 44, 0, 56, GRAY_CONCRETE);
        for (int x = 58; x <= 92; x += 5) { c.set(x, 0, 28, WHITE_CONCRETE); c.set(x, 0, 29, WHITE_CONCRETE); c.set(x, 0, 35, WHITE_CONCRETE); c.set(x, 0, 36, WHITE_CONCRETE); }
        gas(c, 56, 12, 76, 24);
        diner(c, 56, 49, 74, 60);
        Gen.truck(c, 80, 28, true, BLUE_CONCRETE, ORANGE_CONCRETE, true); Gen.truck(c, 62, 28, true, RED_CONCRETE, GRAY_CONCRETE, false);
        Gen.truck(c, 10, 47, true, GREEN_CONCRETE, WHITE_CONCRETE, true);
        String[] g = {"food", "food", "fur", "wood"}; Block[][] cl = {Kit.CLOTH_GREEN, Kit.CLOTH_WARM, Kit.CLOTH_GOLD, Kit.CLOTH_BLUE};
        c.fillPick(5, 0, 62, 44, 0, 78, GRAVEL, COARSE_DIRT, GRAVEL, GRASS_BLOCK);
        for (int i = 0; i < 4; i++) Kit.stall(c, 6 + i * 9, 63, 7, S, cl[i], OAK_FENCE, OAK_PLANKS, g[i]);
        for (int i = 0; i < 4; i++) Kit.stall(c, 6 + i * 9, 71, 7, N, cl[(i + 2) % 4], OAK_FENCE, SPRUCE_PLANKS, g[(i + 1) % 4]);
        barn(c, 8, 6, 30, 26); silo(c, 36, 14); silo(c, 42, 20);
        for (int px = 0; px < 3; px++) crop(c, 58 + px * 12, 62, 68 + px * 12, 76, px);
        for (int x = 4; x <= 44; x += 2) c.set(x, 1, 30, OAK_FENCE);
        for (int i = 0; i < 40; i++) { int x = (int) (c.rnd(i, 1, 7) * 100), z = (int) (c.rnd(i, 2, 7) * 84); boolean road = (z >= 36 && z <= 47) || (x >= 44 && x <= 55); if (road || (x > 4 && x < 96 && z > 6 && z < 80)) continue; Kit.oak(c, x, 1, z, 5 + (int) (c.rnd(i, 3, 7) * 3)); }
        for (int x = 6; x <= 94; x += 12) if (x < 44 || x > 56) { for (int y = 1; y <= 5; y++) c.set(x, y, 37, IRON_BARS); c.set(x, 6, 37, LANTERN); }
        Kit.sign(c, 44, 3, 36, N, OAK_WALL_SIGN, "CROSSROADS", "Truck stop & Farm market");
        c.npc(65, 1, 56, "crossroads_parts", "merchant"); c.npc(14, 1, 65, "crossroads_farm", "merchant");
    }
    static void road(Canvas c, int x, int z, boolean line, boolean dash) {
        c.set(x, 0, z, c.rnd(x, 0, z) < 0.15 ? GRAY_CONCRETE : BLACK_CONCRETE);
        if (line && dash) c.set(x, 0, z, YELLOW_CONCRETE);
    }
    static void gas(Canvas c, int x1, int z1, int x2, int z2) {
        c.fill(x1, 0, z1, x2, 0, z2, LIGHT_GRAY_CONCRETE);
        for (int x = x1 + 1; x <= x2 - 1; x += 9) for (int z : new int[]{z1 + 1, z2 - 1}) for (int y = 1; y <= 5; y++) c.set(x, y, z, WHITE_CONCRETE);
        c.fill(x1, 6, z1, x2, 6, z2, WHITE_CONCRETE); c.walls(x1, 7, z1, x2, 7, z2, RED_CONCRETE);
        for (int x = x1 + 3; x <= x2 - 3; x += 5) { c.set(x, 5, z1 + 5, SEA_LANTERN); c.set(x, 5, z1 + 7, SEA_LANTERN); }
        for (int x = x1 + 4; x <= x2 - 4; x += 5) {
            c.set(x, 1, z1 + 6, STONE_SLAB); c.set(x - 1, 1, z1 + 6, STONE_SLAB); c.set(x + 1, 1, z1 + 6, STONE_SLAB);
            c.set(x, 2, z1 + 6, RED_CONCRETE); c.set(x, 3, z1 + 6, LIGHT_BLUE_STAINED_GLASS); c.set(x, 4, z1 + 6, RED_CONCRETE);
        }
        Kit.sign(c, (x1 + x2) / 2, 8, z1 - 1, N, OAK_WALL_SIGN, "FUEL", "Diesel - Petrol");
    }
    static void diner(Canvas c, int x1, int z1, int x2, int z2) {
        c.room(x1, 0, z1, x2, 5, z2, WHITE_CONCRETE);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, QUARTZ_BLOCK);
        c.walls(x1, 3, z1, x2, 3, z2, RED_CONCRETE);
        for (int x = x1 + 2; x <= x2 - 2; x += 3) for (int y = 1; y <= 2; y++) { c.set(x, y, z1, GLASS_PANE); c.set(x, y, z2, GLASS_PANE); }
        int dx = (x1 + x2) / 2; c.set(dx, 1, z1, AIR); c.set(dx, 2, z1, AIR); Kit.door(c, dx, 1, z1, OAK_DOOR, N);
        for (int x = x1 + 3; x <= x2 - 3; x++) { c.set(x, 1, z2 - 3, QUARTZ_BLOCK); c.set(x, 2, z2 - 3, QUARTZ_SLAB); if (x % 2 == 0) Kit.chair(c, x, 1, z2 - 4, RED_SANDSTONE_STAIRS, S); }
        for (int x = x1 + 2; x <= x2 - 2; x += 4) for (int z = z1 + 2; z <= z1 + 5; z += 3) { Kit.table(c, x, 1, z, OAK_FENCE, OAK_PRESSURE_PLATE); Kit.chair(c, x - 1, 1, z, RED_SANDSTONE_STAIRS, E); Kit.chair(c, x + 1, 1, z, RED_SANDSTONE_STAIRS, W); }
        c.set(x1 + 1, 1, z2 - 1, SMOKER); c.set(x1 + 2, 1, z2 - 1, FURNACE); c.set(x2 - 1, 1, z2 - 1, BARREL); c.set(x2 - 1, 2, z2 - 1, BARREL);
        for (int x = x1 + 2; x <= x2 - 2; x += 4) Kit.hangingLantern(c, x, 4, (z1 + z2) / 2, 0);
        for (int y = 6; y <= 11; y++) c.set(x1 + 2, y, z1 + 2, IRON_BARS);
        c.fill(x1, 11, z1 + 2, x1 + 4, 13, z1 + 2, RED_CONCRETE);
        for (int x = x1 + 1; x <= x1 + 3; x++) c.set(x, 12, z1 + 1, SEA_LANTERN);
    }
    static void barn(Canvas c, int x1, int z1, int x2, int z2) {
        c.room(x1, 0, z1, x2, 6, z2, RED_TERRACOTTA);
        c.fillPick(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, OAK_PLANKS, OAK_PLANKS, HAY_BLOCK);
        for (int y = 1; y <= 6; y++) for (int x = x1; x <= x2; x += 4) { c.set(x, y, z1, SPRUCE_PLANKS); c.set(x, y, z2, SPRUCE_PLANKS); }
        for (int z = z1; z <= z2; z += 4) for (int y = 1; y <= 6; y++) { c.set(x1, y, z, SPRUCE_PLANKS); c.set(x2, y, z, SPRUCE_PLANKS); }
        Kit.gable(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, 7, false, COBBLESTONE_STAIRS, COBBLESTONE_SLAB, DARK_OAK_PLANKS);
        int dx = (x1 + x2) / 2;
        c.fill(dx - 2, 1, z2, dx + 2, 4, z2, SPRUCE_PLANKS);
        for (int i = 0; i <= 3; i++) { c.set(dx - 2 + i, 1 + i, z2, WHITE_TERRACOTTA); c.set(dx + 2 - i, 1 + i, z2, WHITE_TERRACOTTA); }
        c.fill(dx, 1, z2, dx, 2, z2, AIR);
        c.fill(x1 + 1, 4, z1 + 1, x2 - 1, 4, z1 + 5, OAK_PLANKS);
        for (int x = x1 + 2; x <= x2 - 2; x += 2) { c.set(x, 5, z1 + 2, HAY_BLOCK); c.set(x, 5, z1 + 3, HAY_BLOCK); }
        for (int z = z1 + 8; z <= z2 - 2; z += 3) for (int y = 1; y <= 2; y++) { c.set(x1 + 3, y, z, OAK_FENCE); c.set(x2 - 3, y, z, OAK_FENCE); }
        Kit.hangingLantern(c, (x1 + x2) / 2, 5, (z1 + z2) / 2, 0);
        Kit.sign(c, dx, 5, z2 + 1, S, OAK_WALL_SIGN, "FARM", "MARKET");
    }
    static void silo(Canvas c, int cx, int cz) {
        c.tube(cx, cz, 3.2, 1, 18, STONE_BRICKS);
        for (int y = 3; y <= 17; y += 4) c.tube(cx, cz, 3.2, y, y, COBBLESTONE);
        c.cyl(cx, cz, 3.2, 19, 19, STONE_BRICK_SLAB); c.cyl(cx, cz, 2.2, 20, 20, STONE_BRICK_SLAB); c.cyl(cx, cz, 1.2, 21, 21, STONE_BRICK_SLAB); c.set(cx, 22, cz, LIGHTNING_ROD);
        ladder(c, cx, 1, 13, cz + 4, S);
    }
    static void crop(Canvas c, int x1, int z1, int x2, int z2, int kind) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) {
            if (x == x1 || x == x2 || z == z1 || z == z2) { c.set(x, 1, z, OAK_FENCE); continue; }
            boolean wet = (x - x1) % 4 == 2;
            if (wet) { c.set(x, 0, z, WATER); continue; }
            c.set(x, 0, z, FARMLAND); c.set(x, 1, z, kind == 0 ? WHEAT : kind == 1 ? CARROTS : POTATOES);
        }
    }

    // ====================================================================== GULL HARBOR (96 x 72, sea on local +z)
    static void harbor(Canvas c) {
        c.flatten(0, 0, 95, 44, SAND.defaultBlockState(), SANDSTONE.defaultBlockState(), 22);
        for (int x = 0; x < 96; x++) for (int z = 0; z < 45; z++) { double r = c.rnd(x, 6, z); if (r < 0.06) c.set(x, 0, z, GRAVEL); else if (r < 0.1) c.set(x, 0, z, COARSE_DIRT); }
        for (int x = 0; x < 96; x++) for (int z = 36; z <= 47; z++) c.set(x, 0, z, c.pickB(x, 0, z, STONE_BRICKS, COBBLESTONE, STONE_BRICKS, MOSSY_STONE_BRICKS, ANDESITE));
        for (int x = 0; x < 96; x++) { for (int y = -5; y <= 0; y++) c.set(x, y, 48, STONE_BRICKS); if (x % 6 == 0) { c.set(x, 1, 47, COBBLESTONE_WALL); c.set(x, 2, 47, OAK_FENCE); c.set(x, 3, 47, LANTERN); } }
        for (int px : new int[]{16, 46, 76}) {
            for (int x = px; x <= px + 4; x++) for (int z = 49; z <= 70; z++) c.set(x, 0, z, (x + z) % 7 == 0 ? DARK_OAK_PLANKS : SPRUCE_PLANKS);
            for (int x = px; x <= px + 4; x += 4) for (int z = 49; z <= 70; z += 4) for (int y = -6; y <= -1; y++) c.log(x, y, z, SPRUCE_LOG, 'y');
            for (int z = 50; z <= 70; z += 4) { c.set(px, 1, z, OAK_FENCE); c.set(px + 4, 1, z, OAK_FENCE); c.set(px, 2, z, LANTERN); }
        }
        for (int[] b : new int[][]{{3, 55}, {21, 60}, {34, 52}, {52, 62}, {64, 56}, {82, 64}}) ship(c, b[0], b[1], (b[0] + b[1]) % 3);
        fishMarket(c, 28, 8, 66, 26);
        Gen.hut(c, 8, 12, 20, 24, 5, Gen.OAK, S, false, 1);
        Gen.hut(c, 72, 12, 90, 24, 5, Gen.OAK, S, false, 0);
        lighthouse(c, 90, 36);
        crane(c, 36, 38);
        for (int x = 6; x < 90; x += 5) Kit.crateStack(c, x, 1, 41, 1 + (x % 3), x % 2 == 0 ? BARREL : CHEST);
        for (int x = 22; x <= 38; x += 4) for (int y = 1; y <= 3; y++) c.set(x, y, 31, OAK_FENCE);
        for (int x = 22; x <= 38; x++) { c.set(x, 4, 31, OAK_FENCE); if (x % 3 != 0) c.set(x, 3, 31, x % 2 == 0 ? COBWEB : DRIED_KELP_BLOCK); }
        for (int i = 0; i < 25; i++) { int x = (int) (c.rnd(i, 1, 8) * 96), z = (int) (c.rnd(i, 2, 8) * 8); Kit.palm(c, x, 1, z, 6 + (int) (c.rnd(i, 3, 8) * 3), i % 4); }
        c.npc(47, 1, 20, "gull_fish", "merchant"); c.npc(14, 1, 17, "gull_chandlery", "merchant");
        Kit.sign(c, 14, 4, 25, S, OAK_WALL_SIGN, "CHANDLERY");
    }
    static void ship(Canvas c, int x, int z, int kind) {
        Block hull = kind == 0 ? DARK_OAK_PLANKS : kind == 1 ? SPRUCE_PLANKS : BLUE_TERRACOTTA;
        for (int i = 0; i <= 10; i++) {
            int half = Math.min(i, 10 - i) < 2 ? Math.min(i, 10 - i) : 2;
            for (int j = 2 - half; j <= 2 + half; j++) {
                c.set(x + i, -1, z + j, hull);
                if (j == 2 - half || j == 2 + half) c.set(x + i, 0, z + j, kind == 2 ? WHITE_TERRACOTTA : DARK_OAK_PLANKS);
            }
        }
        c.fill(x + 6, 0, z + 1, x + 8, 3, z + 3, kind == 2 ? WHITE_TERRACOTTA : SPRUCE_PLANKS); c.fill(x + 7, 1, z + 2, x + 7, 2, z + 2, AIR);
        c.set(x + 6, 2, z + 2, GLASS_PANE); c.set(x + 8, 2, z + 2, GLASS_PANE);
        c.fill(x + 6, 4, z + 1, x + 8, 4, z + 3, DARK_OAK_PLANKS);
        for (int y = 0; y <= 6; y++) c.set(x + 3, y, z + 2, SPRUCE_FENCE);
        c.set(x + 3, 7, z + 2, LANTERN);
        c.set(x + 2, 0, z + 2, BARREL); c.set(x + 4, 0, z + 2, CHEST); c.set(x + 1, 0, z + 2, BARREL);
        c.line(x + 3, 6, z + 2, x, 1, z + 2, OAK_FENCE);
    }
    static void fishMarket(Canvas c, int x1, int z1, int x2, int z2) {
        c.fill(x1, 0, z1, x2, 0, z2, SMOOTH_STONE);
        for (int x = x1; x <= x2; x += 6) for (int z : new int[]{z1, z2}) for (int y = 1; y <= 5; y++) c.log(x, y, z, SPRUCE_LOG, 'y');
        c.logLine(x1, 6, z1, x2, 6, z1, SPRUCE_LOG, 'x'); c.logLine(x1, 6, z2, x2, 6, z2, SPRUCE_LOG, 'x');
        Kit.gable(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, 7, true, DARK_OAK_STAIRS, DARK_OAK_SLAB, DARK_OAK_PLANKS);
        for (int x = x1 + 2; x <= x2 - 2; x++) { c.set(x, 1, z1 + 5, QUARTZ_BLOCK); c.set(x, 2, z1 + 5, x % 3 == 0 ? BLUE_ICE : QUARTZ_SLAB); if (x % 2 == 0) Kit.goods(c, x, 3, z1 + 5, "fish", S); }
        for (int x = x1 + 2; x <= x2 - 2; x += 4) { c.set(x, 1, z1 + 2, BARREL); c.set(x, 1, z2 - 2, BARREL); }
        for (int x = x1 + 2; x <= x2 - 2; x += 5) Kit.hangingLantern(c, x, 5, (z1 + z2) / 2, 0);
        Kit.sign(c, (x1 + x2) / 2, 5, z1 - 1, N, OAK_WALL_SIGN, "FISH MARKET", "Fresh daily");
    }
    static void lighthouse(Canvas c, int cx, int cz) {
        for (int y = 1; y <= 20; y++) c.tube(cx, cz, 3.4, y, y, y % 6 < 3 ? WHITE_CONCRETE : RED_CONCRETE);
        c.cyl(cx, cz, 4.2, 21, 21, DARK_OAK_PLANKS); c.tube(cx, cz, 4.4, 22, 22, IRON_BARS); c.tube(cx, cz, 2.6, 22, 24, GLASS); c.cyl(cx, cz, 1.2, 23, 23, SEA_LANTERN);
        c.cyl(cx, cz, 3.4, 25, 25, DARK_OAK_SLAB); c.cyl(cx, cz, 2.2, 26, 26, DARK_OAK_SLAB); c.set(cx, 27, cz, LIGHTNING_ROD);
        c.set(cx, 1, cz - 3, AIR); c.set(cx, 2, cz - 3, AIR); Kit.door(c, cx, 1, cz - 3, OAK_DOOR, N);
    }
    static void crane(Canvas c, int x, int z) {
        for (int[] k : new int[][]{{0, 0}, {2, 0}, {0, 2}, {2, 2}}) for (int y = 1; y <= 12; y++) c.set(x + k[0], y, z + k[1], IRON_BARS);
        for (int y = 3; y <= 11; y += 4) c.walls(x, y, z, x + 2, y, z + 2, IRON_BLOCK);
        c.fill(x - 1, 13, z + 1, x + 14, 13, z + 1, IRON_BLOCK); c.fill(x - 1, 14, z + 1, x + 14, 14, z + 1, ORANGE_TERRACOTTA);
        for (int y = 2; y <= 12; y++) c.set(x + 13, y, z + 1, CHAIN);
        c.set(x + 13, 1, z + 1, CHEST);
    }
}
