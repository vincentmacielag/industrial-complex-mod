/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Random;

import static net.indcomplex.desert.Pen.*;

/** The two places: insurgent_city (176) and insurgent_village (64). Pure functions of a seed: a tile build replays the whole program with a clip. */
final class Layout {
    private Layout() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    static final String[] FIRST = {"Rasco", "Mama Dree", "Old Hollis", "Kessa", "Brother Dov", "Wick", "Sana", "Big Teo", "Aunt Marra", "Jory", "Nadir", "Pell", "Ysolde", "Captain Bram"};

    static final int CITY = 176, VILLAGE = 64;

    // ------------------------------------------------------------------ ground helpers
    static void ground(Pen p, int x1, int z1, int x2, int z2, BlockState... mix) { p.pick(x1, 0, z1, x2, 0, z2, mix); }

    static void stall(Pen p, int x, int z, int w, Direction front, String company, String name, int salt, boolean trader) {
        // footprint w x 4 (depth 4). front = side the customers stand on (S or N).
        int zb = front == S ? z : z + 3, zf = front == S ? z + 3 : z, stepZ = front == S ? 1 : -1;
        BlockState a = WOOLS[Math.floorMod(salt, WOOLS.length)], b = WOOL_WHITE;
        p.fill(x, 0, z, x + w - 1, 0, z + 3, PATH);
        // back wall + roof
        p.fill(x, 1, zb, x + w - 1, 3, zb, salt % 2 == 0 ? SPRUCE_PL : ACACIA_PL);
        for (int i = 0; i < w; i++) for (int j = 0; j < 4; j++) p.set(x + i, 4, z + j, ((i + j) & 1) == 0 ? a : b);
        for (int px : new int[]{x, x + w - 1}) { p.fill(px, 1, zf, px, 3, zf, DARK_FENCE); }
        // counter + goods
        for (int i = 1; i < w - 1; i++) {
            p.set(x + i, 1, zf, i % 3 == 1 ? SPRUCE_PL : DARK_PL);
            p.set(x + i, 2, zf, i % 2 == 0 ? BARREL : st(Blocks.CHEST).setValue(net.minecraft.world.level.block.ChestBlock.FACING, front.getOpposite()));
        }
        p.set(x + 1, 1, zb + stepZ, CRAFT); p.crates(x + w - 3, front == S ? zb + 1 : zb - 2, 3);
        p.set(x + w / 2, 3, zb + stepZ * 0, front == S ? SPRUCE_PL : SPRUCE_PL);
        p.sign(x + w / 2, 3, zb + stepZ, front, name, "", "");
        p.set(x + 1, 3, zf + stepZ * 0 + 0, p.ceilLamp());
        p.set(x + w - 2, 3, zf, p.ceilLamp());
        if (w >= 6) p.set(x + w / 2, 3, zf, p.ceilLamp());
        if (trader) p.spot("trader", company, name, x + w / 2, 1, zb + stepZ, front == S ? 0f : 180f);
    }

    static final String[] FOLKN = {"Amir", "Soraya", "Yusuf", "Dalia", "Rashid", "Mina", "Tarek", "Huda", "Zahir", "Leila", "Omar", "Farida"};
    static void well(Pen p, int cx, int cz) {
        int h = Math.abs(p.hash(cx, 9, cz));
        p.spot("folk", "dust_folk", FOLKN[h % FOLKN.length], cx + 4, 1, cz, 90f);
        p.spot("folk", "dust_folk", FOLKN[(h / 7 + 5) % FOLKN.length], cx, 1, cz + 4, 180f);
        p.cyl(cx, cz, 2.2, 0, 0, COBBLE);
        p.cyl(cx, cz, 2.2, 1, 1, COBBLE); p.cyl(cx, cz, 1.0, 1, 1, AIR); p.set(cx, 0, cz, WATER); p.set(cx - 1, 0, cz, WATER); p.set(cx + 1, 0, cz, WATER); p.set(cx, 0, cz + 1, WATER); p.set(cx, 0, cz - 1, WATER);
        for (int dx : new int[]{-2, 2}) { p.fill(cx + dx, 2, cz, cx + dx, 3, cz, DARK_FENCE); }
        p.fill(cx - 2, 4, cz, cx + 2, 4, cz, SPRUCE_PL); p.set(cx, 3, cz, p.ceilLamp());
    }

    static void barricade(Pen p, int x, int z, boolean alongX, int len, int salt) {
        for (int i = 0; i < len; i++) {
            int xx = alongX ? x + i : x, zz = alongX ? z : z + i;
            int h = 1 + ((i + salt) % 3 == 0 ? 1 : 0);
            p.fill(xx, 1, zz, xx, h, zz, ((i + salt) & 1) == 0 ? SANDBAG_A : SANDBAG_B);
            if (alongX) p.fill(xx, 1, zz + 1, xx, 1, zz + 1, i % 2 == 0 ? SANDBAG_B : SANDBAG_A);
            else p.fill(xx + 1, 1, zz, xx + 1, 1, zz, i % 2 == 0 ? SANDBAG_B : SANDBAG_A);
        }
        // a pair of concrete blocks and a gap in the middle is left for the road to pass
    }

    static void lookout(Pen p, int x, int y0, int z, boolean fighter) {   // sandbag corner on a roof, x/z = inside corner
        Pen q = p.up(y0 - 1);
        q.sandbags(x, z, x + 2, z, 1); q.sandbags(x, z, x, z + 2, 1);
        q.set(x + 1, 2, z, SANDBAG_A);
        if (fighter) q.spot("fighter", "raider", "Lookout", x + 1, 1, z + 1, 0f);
    }

    // ------------------------------------------------------------------ CITY
    static void city(Pen p, long seed, boolean night) {
        p.electric = true;
        Random r = new Random(seed);
        final int S_ = CITY;
        p.clear(0, 1, 0, S_ - 1, 26, S_ - 1);       // old trees and leaves above the site
        // 1. whole footprint: dusty earth, mixed
        ground(p, 0, 0, S_ - 1, S_ - 1, SAND, SAND, SAND, SAND, SAND, SAND, SAND, SAND, SAND, SAND, SAND, GRAVEL);
        // outer ragged edge: rubble line
        for (int i = 0; i < S_; i += 3) {
            int h = p.hash(i, 1, 1) % 4;
            if (h == 0) { p.fill(i, 1, 2, i + 1, 1, 3, COBBLE); p.fill(i, 1, S_ - 4, i + 1, 1, S_ - 3, COBBLE); p.fill(2, 1, i, 3, 1, i + 1, COBBLE); p.fill(S_ - 4, 1, i, S_ - 3, 1, i + 1, COBBLE); }
        }
        p.pick(0, 0, 80, S_ - 1, 0, 90, GRAVEL, ANDESITE, GRAVEL, STONE, COBBLE);
        p.fill(0, 0, 85, S_ - 1, 0, 85, st(Blocks.GRAY_CONCRETE_POWDER));   // faded centre line
        for (int x = 4; x < S_; x += 8) p.set(x, 0, 85, LGRAY_C);
        for (int x : new int[]{47, 108}) p.pick(x, 0, 0, x + 4, 0, 79, GRAVEL, COBBLE, ANDESITE, COARSE);
        for (int x : new int[]{47, 108}) p.pick(x, 0, 91, x + 4, 0, S_ - 1, GRAVEL, COBBLE, ANDESITE, COARSE);
        // 3. souk plaza north of the road
        p.pick(52, 0, 56, 107, 0, 79, SMOOTH_SS, CUT_SS, SAND, SMOOTH_SS, COARSE);
        // 4. blocks
        block(p, r, 8, 8, 46, 78, 0, seed, "w");
        block(p, r, 52, 8, 106, 50, 1, seed, "m");
        block(p, r, 8, 92, 46, 168, 2, seed, "w");
        block(p, r, 52, 92, 106, 168, 3, seed, "m");
        block(p, r, 113, 92, 168, 168, 0, seed, "e");
        // 5. the ruined grand building and the souk
        hq(p, seed);
        soukStalls(p, seed);
        monument(p);
        // 6. road life
        int[] cars = {16, 33, 61, 99, 128, 151};
        for (int i = 0; i < cars.length; i++) p.burntCar(cars[i], i % 2 == 0 ? 81 : 88, true, i);
        barricade(p, 36, 82, false, 5, 1); barricade(p, 36, 88, false, 3, 2);     // west checkpoint
        barricade(p, 140, 81, false, 4, 3); barricade(p, 140, 88, false, 3, 4);
        barricade(p, 104, 56, true, 4, 1);
        for (int x = 6; x + 5 < S_ - 2; x += 11) { p.lamp(x, 79, 4); p.lamp(x + 5, 91, 4); }
        p.strung(52, 80, 107, 80, 5); p.strung(52, 90, 107, 90, 5);
        p.strung(52, 58, 107, 58, 5);
        for (int gx : new int[]{3, S_ - 4}) {
            int dirx = gx < 10 ? 1 : -1;
            // sandbag nests either side of the road, striped barrier bar, guard hut with the town name
            for (int zz : new int[]{77, 93}) { p.sandbags(gx - 1, zz - 1, gx + 2, zz + 1, 2); }
            p.fill(gx, 1, 79, gx, 3, 79, DARK_FENCE); p.fill(gx, 1, 91, gx, 1, 91, DARK_FENCE);
            for (int zz = 80; zz <= 85; zz++) p.set(gx, 3, zz, (zz & 1) == 0 ? WOOL_RED : WOOL_WHITE);
            p.fill(gx + dirx * 2, 1, 93, gx + dirx * 5, 4, 96, SANDSTONE); p.fill(gx + dirx * 2, 5, 93, gx + dirx * 5, 5, 96, SMOOTH_SS);
            p.clear(gx + dirx * 3, 1, 94, gx + dirx * 4, 3, 95);
            p.set(gx + dirx * 3, 1, 93, AIR); p.set(gx + dirx * 3, 2, 93, AIR); p.set(gx + dirx * 3, 4, 93, WOOL_BLUE);
            p.set(gx + dirx * 3, 4, 94, p.ceilLamp());
            p.fill(gx + dirx * 2, 6, 93, gx + dirx * 5, 9, 93, DARK_PL);
            p.label(gx + dirx * 3, 7, 93, N, 2.6f, "KHARAD PORT");
            p.label(gx + dirx * 3, 4, 92, gx < 10 ? E : W, 1.2f, "CHECKPOINT");
            p.spot("fighter", "raider", "Checkpoint", gx + dirx, 1, 86, 0f);
        }
        outskirts(p, r);
        // pickup trucks (entities) with gunners
        p.spot("vehicle", "pickup_truck", "Technical", 96, 1, 83, 90f); p.spot("vehicle", "pickup_truck", "Technical", 22, 1, 87, 270f); p.spot("vehicle", "pickup_truck", "Technical", 150, 1, 84, 270f);
        p.spot("fighter", "raider", "Gunner", 38, 1, 85, 0f); p.spot("fighter", "raider", "Gunner", 38, 1, 86, 0f);
        p.spot("fighter", "raider", "Checkpoint", 142, 1, 85, 0f);
        // generators near the souk
        p.generator(48, 54, S); p.generator(110, 54, S);
        // palms and dead trees along the road
        for (int x = 14; x < S_ - 8; x += 29) { p.palm(x, 92, 5); p.deadTree(x + 11, 78, 4); }
        // civilians: a few traders/beggars outside the souk
        p.spot("animal", "goat", "", 70, 1, 70, 0f);
        p.spot("animal", "chicken", "", 60, 1, 66, 0f);
        p.spot("elder", "trader", "Elder Maro", 104, 1, 81, 90f);
        // city name sign at the road ends (wall-less: standing sign)
        p.c.standingSign(3, 1, 83, 4, Blocks.OAK_SIGN, "~ KHARAD PORT ~", "Dust Reckoning", "territory", "");
    }

    /** The edges of the city: shacks, a football pitch, a car yard, broken walls and palms. */
    static void outskirts(Pen p, Random r) {
        final int S_ = CITY;
        // football pitch north of the HQ
        p.fill(114, 0, 5, 166, 0, 20, st(Blocks.MOSS_BLOCK)); p.fill(114, 1, 5, 166, 6, 20, AIR);
        for (int x = 114; x <= 166; x++) { p.set(x, 0, 5, st(Blocks.WHITE_CONCRETE_POWDER)); p.set(x, 0, 20, st(Blocks.WHITE_CONCRETE_POWDER)); }
        for (int z = 5; z <= 20; z++) { p.set(114, 0, z, st(Blocks.WHITE_CONCRETE_POWDER)); p.set(166, 0, z, st(Blocks.WHITE_CONCRETE_POWDER)); p.set(140, 0, z, st(Blocks.WHITE_CONCRETE_POWDER)); }
        for (int gxx : new int[]{114, 166}) for (int z = 10; z <= 15; z += 5) { p.fill(gxx, 1, z, gxx, 3, z, st(Blocks.IRON_BARS)); }
        for (int gxx : new int[]{114, 166}) p.fill(gxx, 3, 10, gxx, 3, 15, st(Blocks.IRON_BARS));
        // car yard between the north block and the souk
        for (int i = 0; i < 6; i++) p.burntCar(54 + i * 9, 52 + (i % 2) * 2, i % 3 != 0, 20 + i);
        p.fill(52, 1, 50, 106, 2, 50, AIR);
        // shack rows along the south edge and the east edge
        for (int x = 10; x < S_ - 12; x += 9) shack(p, x, 169 + (x / 9 % 2), r.nextInt(3));
        for (int z = 96; z < 166; z += 10) shack(p, 170, z, r.nextInt(3));
        // broken wall pieces and palms on the north strip
        for (int x = 12; x < 106; x += 13) { int h = 1 + r.nextInt(3); p.fill(x, 1, 3, x + 5, h, 3, SANDSTONE); p.set(x + 6, 1, 3, COBBLE); p.palm(x + 8, 5, 5); }
        for (int z = 100; z < 166; z += 17) p.palm(173, z, 5);
    }
    static void shack(Pen p, int x, int z, int k) {
        BlockState wall = k == 0 ? st(Blocks.SPRUCE_PLANKS) : k == 1 ? st(Blocks.WHITE_TERRACOTTA) : st(Blocks.CUT_SANDSTONE);
        p.fill(x, 0, z, x + 4, 0, z + 3, SANDSTONE);
        p.fill(x, 1, z, x + 4, 3, z + 3, wall); p.clear(x + 1, 1, z + 1, x + 3, 2, z + 2);
        p.fill(x, 4, z, x + 4, 4, z + 3, st(Blocks.IRON_BLOCK)); p.fill(x, 4, z + 1, x + 4, 4, z + 1, st(Blocks.WAXED_OXIDIZED_COPPER));
        p.set(x + 2, 1, z + 3, AIR); p.set(x + 2, 2, z + 3, AIR); p.set(x + 3, 2, z + 3, st(Blocks.IRON_BARS));
        p.set(x + 1, 3, z + 1, p.ceilLamp());
    }

    /** A block of buildings in rows of depth 9 along X with 3-wide alleys; houses face the alley. */
    static void block(Pen p, Random r0, int x1, int z1, int x2, int z2, int style, long seed, String zone) {
        Random r = new Random(seed * 31 + x1 * 7 + z1 * 13);
        int z = z1;
        Bld.Style st = Bld.STYLES[style];
        boolean first = true;
        while (z + 3 + 18 <= z2 + 1) {
            // alley z..z+2, then pair: row A depth 9 door S... door faces the alley above for row A (N), row B faces alley below (S)
            p.pick(x1 - 1, 0, z, x2 + 1, 0, z + 2, GRAVEL, COBBLE, COARSE, ANDESITE);
            int zA = z + 3, zB = zA + 9;
            row(p, r, x1, x2, zA, 9, N, st, style, first);
            row(p, r, x1, x2, zB, 9, S, st, style, false);
            z = zB + 9;
            first = false;
        }
        // trailing alley lit by lamps
        if (z <= z2) p.pick(x1 - 1, 0, z, x2 + 1, 0, Math.min(z + 2, z2), GRAVEL, COBBLE, COARSE);
        for (int x = x1 + 3; x < x2; x += 10) { int zz = z1 + 1; while (zz < z2 - 2) { p.lamp(x, zz, 4); zz += 21; } }
    }

    static void row(Pen p, Random r, int x1, int x2, int z, int d, Direction door, Bld.Style base, int style, boolean first) {
        int x = x1;
        while (x + 7 <= x2 + 1) {
            int w = 7 + r.nextInt(7);
            if (x + w > x2 + 1) w = x2 + 1 - x;
            if (w < 7) break;
            int floors = 1 + r.nextInt(3);
            if (r.nextInt(10) == 0) floors = 4;
            if (r.nextInt(9) == 0) floors = 1;
            int salt = r.nextInt(1000), k = r.nextInt(12);
            Bld.Style s = r.nextInt(4) == 0 ? Bld.STYLES[r.nextInt(Bld.STYLES.length)] : base;
            int kind = k < 5 ? 0 : k < 7 ? 1 : k < 8 ? 2 : k < 9 ? 3 : k < 11 ? 4 : 5;
            boolean damage = r.nextInt(5) == 0 && floors >= 2;
            Bld.house(p, s, x, z, w, d, floors, door, kind, damage, salt);
            // living things: a householder in some enterable homes, a lookout on some roofs
            if (r.nextInt(6) == 0) p.spot("fighter", "raider", "Guard", x + w / 2, 4 * floors + 1, z + d / 2, 0f);
            if (r.nextInt(5) == 0 && kind == 5) p.spot("fighter", "raider", "Fighter", x + 3, 1, z + 4, 0f);
            if (floors >= 2 && r.nextInt(8) == 0) lookout(p, x + w - 4, 4 * floors + 1, z + (door == N ? 2 : 4), true);
            x += w + (r.nextInt(3) == 0 ? 1 : 0) + 0;
        }
    }

    static void soukStalls(Pen p, long seed) {
        String[][] set = {
            {"dust_arms", "Rasco Guns & Rounds"}, {"dust_heavy", "Hollis Heavy Goods"}, {"dust_fence", "Kessa's Pawn - No Questions"},
            {"dust_papers", "Wick Papers"}, {"dust_garage", "Brother Dov Garage"}, {"dust_tea", "Mama Dree Tea & Bread"},
            {"dust_arms", "Jory Surplus"}, {"dust_fence", "Pell Buys Anything"}, {"dust_garage", "Big Teo Fuel"}, {"", "Cloth & Rugs"}, {"", "Dried Fish"}, {"", "Scrap & Wire"}};
        int[] xs = {54, 62, 70, 78, 86, 94, 54, 62, 70, 78, 86, 94};
        for (int i = 0; i < set.length; i++) {
            boolean back = i >= 6;
            int z = back ? 68 : 58;
            Direction front = back ? N : S;
            // two rows of stalls facing a central walkway z 63..67
            boolean t = !set[i][0].isEmpty();
            stall(p, xs[i], z, 7, front, set[i][0], set[i][1], i * 3 + 1, t);
            // stalls without a trader sell by crate: fruit, cloth
            if (!t) { p.set(xs[i] + 2, 1, z + (back ? 0 : 3) + (back ? -1 : 1), WOOL_RED); }
        }
        // walkway: rugs and string lights
        p.pick(54, 0, 63, 100, 0, 67, WOOL_RED, WOOL_BLACK, WOOL_BROWN, SMOOTH_SS, SMOOTH_SS);
        for (int x = 54; x <= 98; x += 8) p.strung(x, 62, x + 8, 62, 5);
        p.spot("fighter", "raider", "Market guard", 53, 1, 62, 90f); p.spot("fighter", "raider", "Market guard", 101, 1, 62, 270f); p.spot("fighter", "raider", "Market guard", 78, 1, 66, 0f);
        // entrance arch over the road side
        p.fill(76, 1, 79, 76, 5, 79, DARK_LOG); p.fill(80, 1, 79, 80, 5, 79, DARK_LOG); p.fill(76, 6, 79, 80, 6, 79, DARK_PL);
        p.sign(78, 5, 79, S, "OPEN MARKET", "guns - goods - papers");
        p.fill(73, 7, 79, 83, 10, 79, DARK_PL); p.fill(73, 11, 79, 83, 11, 79, DARK_LOG);
        p.label(78, 8, 79, S, 3.6f, "OPEN MARKET");
        p.set(77, 5, 79, p.ceilLamp()); p.set(79, 5, 79, p.ceilLamp());
    }

    static void monument(Pen p) {
        // central roundabout statue base (ruined): cylinder with a toppled column
        int cx = 88, cz = 85;
        p.cyl(cx, cz, 3.2, 1, 1, CRACKED); p.cyl(cx, cz, 2.2, 2, 2, STONE_BR);
        p.fill(cx, 3, cz, cx, 5, cz, QUARTZ_PIL); p.set(cx + 1, 1, cz + 1, QUARTZ_PIL); p.set(cx + 2, 1, cz + 1, QUARTZ_PIL);
        p.sign(cx, 2, cz + 3, S, "Liberty Square");
    }

    /** The ruined grand building: a walled compound ~ [114..166]x[22..76] with a courtyard, a gutted main hall, and the Dust Reckoning's HQ banner. */
    static void hq(Pen p, long seed) {
        int x1 = 114, z1 = 24, x2 = 166, z2 = 76;
        // courtyard floor
        p.pick(x1, 0, z1, x2, 0, z2, SMOOTH_SS, CUT_SS, SANDSTONE, SMOOTH_SS, SAND, GRAVEL);
        // wall ring (3 high, broken)
        p.shape(x1, 1, z1, x2, 4, z2, (x, y, z) -> {
            if (x != x1 && x != x2 && z != z1 && z != z2) return null;
            if (z == z2 && x >= 136 && x <= 144) return null;                        // main gate south
            int h = p.hash(x, y, z);
            if (y > 2 && h % 3 == 0) return null;
            if (y > 3 && h % 2 == 0) return null;
            return h % 5 == 0 ? CRACKED : STONE_BR;
        });
        // gate posts + banner
        for (int gx : new int[]{135, 145}) { p.fill(gx, 1, z2, gx, 6, z2, QUARTZ_PIL); p.set(gx, 7, z2, p.topLamp()); }
        p.fill(135, 6, z2 - 1, 145, 6, z2 - 1, AIR);
        for (int x = 136; x <= 144; x++) p.set(x, 6, z2, (x % 2 == 0) ? WOOL_BLACK : WOOL_RED);
        p.sign(140, 5, z2, N, "HEADQUARTERS", "Dust Reckoning");   // facing north, inside; harmless
        // main hall: 3 floors, damaged
        Bld.Style hs = Bld.STYLES[1];
        Bld.house(p, hs, 124, 28, 34, 22, 3, S, 5, true, 777);
        // columns across the front, partly fallen
        for (int x = 126; x <= 154; x += 4) { int h = (x % 3 == 0) ? 7 : 11; p.fill(x, 1, 52, x, h, 52, QUARTZ_PIL); p.set(x, h + 1, 52, st(Blocks.CHISELED_QUARTZ_BLOCK)); }
        p.fill(126, 12, 52, 154, 12, 52, AIR);
        // side wings: two storehouses, one blown open
        Bld.house(p, hs, 116, 30, 8, 18, 2, E, 4, true, 91);
        Bld.house(p, hs, 160, 30, 8, 18, 2, W, 5, false, 92);
        // wrecked APC / vehicle bay in the courtyard (blocks): burnt cars
        p.burntCar(122, 60, true, 11); p.burntCar(150, 62, false, 12);
        barricade(p, 134, 70, true, 12, 5);
        // fires + fighters
        p.set(130, 1, 58, CAMPFIRE); p.set(150, 1, 58, CAMPFIRE);
        for (int i = 0; i < 6; i++) p.spot("fighter", "raider", "HQ guard", 126 + i * 6, 1, 56 + (i % 2) * 4, 0f);
        p.spot("fighter", "raider", "Commander", 141, 1, 41, 0f);
        p.spot("elder", "trader", "", 141, 5, 41, 0f);
        // roof lookouts on the hall
        lookout(p, 128, 13, 30, true); lookout(p, 153, 13, 30, true);
        // tall radio mast
        p.fill(160, 1, 62, 160, 14, 62, IRON_BARS); p.set(160, 15, 62, p.topLamp());
        // a flag
        p.fill(122, 13, 48, 122, 20, 48, DARK_FENCE);
        for (int y = 0; y < 3; y++) for (int x = 0; x < 4; x++) p.set(123 + x, 18 + y, 48, (x + y) % 2 == 0 ? WOOL_BLACK : WOOL_RED);
    }

    // ------------------------------------------------------------------ VILLAGE
    static void village(Pen p, long seed, boolean marketHere) {
        Random r = new Random(seed);
        int look = (int) Math.floorMod(seed >> 3, 3L);
        final int S_ = VILLAGE;
        p.clear(0, 1, 0, S_ - 1, 22, S_ - 1);
        ground(p, 0, 0, S_ - 1, S_ - 1, SAND, SAND, SAND, SAND, SAND, SAND, SAND, SAND, SAND, SAND, SAND, GRAVEL);
        switch (look) {
            case 0 -> terraced(p, r, seed, marketHere);
            case 1 -> compound(p, r, seed, marketHere);
            default -> roadside(p, r, seed, marketHere);
        }
        p.palm(62, 26, 4); p.deadTree(1, 60, 4);
        // small water channel along the south edge with almond/mulberry trees
        for (int x = 2; x < S_ - 2; x++) { p.set(x, 0, 1, WATER); p.set(x, 0, 0, COARSE); p.clear(x, 1, 1, x, 3, 1); }
        for (int x = 8; x < S_ - 6; x += 11) tree(p, x, 3, 4 + (x % 3));

    }

    static void tree(Pen p, int x, int z, int h) {
        BlockState lg = st(Blocks.OAK_LOG), lf = st(Blocks.OAK_LEAVES).setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        p.fill(x, 1, z, x, h, z, lg);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = h - 1; dy <= h + 1; dy++) {
            if (Math.abs(dx) + Math.abs(dz) + Math.abs(dy - h) <= 3 && !(dx == 0 && dz == 0 && dy < h)) p.set(x + dx, dy, z + dz, lf);
        }
    }
    static void field(Pen p, int x, int z, int w, int d, long seed) {
        p.fill(x - 1, 1, z - 1, x + w, 1, z + d, AIR);
        p.fill(x - 1, 0, z - 1, x + w, 0, z + d, COARSE);
        for (int j = 0; j < d; j++) for (int i = 0; i < w; i++) {
            if (j == d / 2) p.set(x + i, 0, z + j, WATER);
            else { p.set(x + i, 0, z + j, FARMLAND); p.set(x + i, 1, z + j, ((i + j) % 5 == 0) ? AIR : WHEAT); }
        }
        // low wall around
        p.shape(x - 1, 1, z - 1, x + w, 1, z + d, (xx, y, zz) -> (xx == x - 1 || xx == x + w || zz == z - 1 || zz == z + d) && (xx + zz) % 4 != 0 ? MUD_WALL : null);
    }
    static void pen(Pen p, int x, int z, long seed) {
        p.fill(x, 1, z, x + 7, 1, z + 5, AIR);
        p.shape(x, 1, z, x + 7, 2, z + 5, (xx, y, zz) -> (xx == x || xx == x + 7 || zz == z || zz == z + 5) ? ((xx == x + 3 && zz == z + 5) ? null : OAK_FENCE) : null);
        p.fill(x + 1, 1, z + 1, x + 2, 1, z + 1, HAY);
        p.spot("animal", "sheep", "", x + 3, 1, z + 2, 0f); p.spot("animal", "sheep", "", x + 5, 1, z + 3, 0f); p.spot("animal", "goat", "", x + 4, 1, z + 1, 0f);
    }

    /** Courtyard house: building with a walled yard in front. */
    static void courtyardHouse(Pen p, Bld.Style st, int x, int z, int w, int d, Direction door, int floors, int kind, int salt, boolean damage) {
        Bld.house(p, st, x, z, w, d, floors, door, kind, damage, salt);
        int yd = 5;
        int yx1 = x, yx2 = x + w - 1, yz1, yz2;
        if (door == S) { yz1 = z + d; yz2 = z + d + yd - 1; } else { yz1 = z - yd; yz2 = z - 1; }
        p.fill(yx1, 1, Math.min(yz1, yz2), yx2, 2, Math.max(yz1, yz2), AIR);
        int gate = x + w / 2;
        int farZ = door == S ? yz2 : yz1;
        p.shape(yx1, 1, Math.min(yz1, yz2), yx2, 2, Math.max(yz1, yz2), (xx, y, zz) -> {
            boolean edge = xx == yx1 || xx == yx2 || zz == farZ;
            if (!edge) return null;
            if (zz == farZ && Math.abs(xx - gate) <= 0) return null;       // gap = gate
            return MUD_BR;
        });
        p.set(gate - 1, 1, farZ, DARK_FENCE); p.set(gate + 1, 1, farZ, DARK_FENCE); p.set(gate, 2, farZ, AIR);
        // rounder wall: far corners and gate shoulders get a slab top instead of a square block
        BlockState rs = st(Blocks.MUD_BRICK_SLAB);
        p.set(yx1, 2, farZ, rs); p.set(yx2, 2, farZ, rs); p.set(gate - 2, 2, farZ, rs); p.set(gate + 2, 2, farZ, rs);
        p.set(yx1, 2, farZ + (door == S ? -1 : 1), rs); p.set(yx2, 2, farZ + (door == S ? -1 : 1), rs);
        // second small court: low dividing wall with an opening and a bush
        if (w >= 9) {
            int xm = x + w / 2 + 2, zA = Math.min(yz1, yz2), zB = Math.max(yz1, yz2);
            for (int zz = zA; zz <= zB; zz++) if (zz != (zA + zB) / 2) p.set(xm, 1, zz, MUD_BR);
            int bz = door == S ? zB - 1 : zA + 1;
            p.set(xm + 2 <= yx2 - 1 ? xm + 2 : xm - 1, 1, bz, st(Blocks.OAK_LOG)); p.set(xm + 2 <= yx2 - 1 ? xm + 2 : xm - 1, 2, bz, st(Blocks.OAK_LEAVES).setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        }
        p.pick(yx1 + 1, 0, Math.min(yz1, yz2), yx2 - 1, 0, Math.max(yz1, yz2), PATH, COARSE, SAND);
        p.set(yx1 + 1, 1, door == S ? yz1 + 1 : yz2 - 1, BARREL);
        if (salt % 3 == 0) p.set(yx2 - 1, 1, door == S ? yz2 - 1 : yz1 + 1, CAULDRON);
    }

    static void teaHouse(Pen p, int x, int z, int w, int d, Direction door, int salt, boolean market) {
        Bld.house(p, Bld.STYLES[3], x, z, w, d, 1, door, 2, false, salt);
        // rugs + cushions inside
        p.carpet(x + 2, 1, z + 2, x + w - 3, z + d - 3, Blocks.RED_CARPET);
        // sign above the door
        int dx = x + w / 2, dz = door == S ? z + d - 1 : z;
        p.sign(dx, 3, dz + (door == S ? 1 : -1), door, "TEA HOUSE", "bread - tea - news");
        p.spot("trader", "dust_tea", "Mama Dree", x + w / 2, 1, z + d / 2 - (door == S ? 1 : -1), door == S ? 0f : 180f);
        p.spot("elder", "trader", "Elder", x + 2, 1, z + 2, 0f);
    }

    static void watch(Pen p, int x, int z) {
        p.fill(x, 0, z, x + 2, 0, z + 2, COBBLE);
        for (int dx : new int[]{0, 2}) for (int dz : new int[]{0, 2}) p.fill(x + dx, 1, z + dz, x + dx, 7, z + dz, DARK_LOG);
        p.fill(x + 1, 1, z, x + 1, 7, z, DARK_PL);
        p.fill(x, 8, z, x + 2, 8, z + 2, DARK_PL);
        p.shape(x, 9, z, x + 2, 9, z + 2, (xx, y, zz) -> (xx == x || xx == x + 2 || zz == z || zz == z + 2) ? SANDBAG_A : null);
        p.set(x + 1, 9, z + 2, AIR); p.set(x, 10, z, p.topLamp());
        p.fill(x + 1, 1, z + 1, x + 1, 9, z + 1, AIR);
        p.set(x + 1, 8, z + 1, AIR);
        p.ladder(x + 1, 1, 9, z + 1, S);
        p.spot("fighter", "raider", "Watch", x + 1, 9, z + 2, 0f);
    }

    private static void villageMarket(Pen p, int x, int z, long seed, boolean here) {
        if (!here) return;
        String[][] m = {{"dust_arms", "Jory Rifles"}, {"dust_fence", "Pell Buys Anything"}, {"dust_tea", "Tea & Bread"}, {"dust_garage", "Big Teo Fuel"}};
        int n = 2 + (int) Math.floorMod(seed >> 5, 3L);
        for (int i = 0; i < n; i++) stall(p, x + i * 8, z, 7, S, m[i][0], m[i][1], i * 5 + (int) (seed & 7), true);
        p.pick(x - 1, 0, z + 4, x + n * 8, 0, z + 6, SMOOTH_SS, PATH, SMOOTH_SS);
        p.strung(x, z + 4, x + n * 8 - 2, z + 4, 5);
        p.sign(x + 3, 4, z + 4, S, "FREE MARKET");
    }

    static void terraced(Pen p, Random r, long seed, boolean market) {
        // terraces: z 41..63 (y 0), z 22..37 (y+3), z 4..20 (y+6); steps at x 32..34
        well(p, 32, 48);
        teaHouse(p, 36, 41, 11, 7, S, 3, market);
        courtyardHouse(p, Bld.STYLES[2], 6, 41, 9, 7, S, 1, 0, 11, false);
        courtyardHouse(p, Bld.STYLES[2], 18, 41, 9, 7, S, 1, 1, 12, false);
        pen(p, 50, 41, seed);
        field(p, 42, 55, 17, 5, seed);
        villageMarket(p, 6, 56, seed, market);
        terr(p, 2, 22, 62, 37, 3);
        Pen t2 = p.up(3);
        courtyardHouse(t2, Bld.STYLES[2], 8, 25, 9, 7, S, 1, 0, 21, false);
        courtyardHouse(t2, Bld.STYLES[2], 22, 25, 9, 7, S, 1, 4, 22, false);
        courtyardHouse(t2, Bld.STYLES[0], 36, 25, 9, 7, S, 2, 0, 23, true);
        courtyardHouse(t2, Bld.STYLES[2], 50, 25, 9, 7, S, 1, 0, 24, false);
        terr(p, 2, 4, 62, 20, 6);
        Pen t3 = p.up(6);
        courtyardHouse(t3, Bld.STYLES[2], 10, 7, 10, 7, S, 1, 0, 31, false);
        courtyardHouse(t3, Bld.STYLES[1], 26, 7, 10, 7, S, 1, 1, 32, false);
        courtyardHouse(t3, Bld.STYLES[2], 42, 7, 10, 7, S, 2, 0, 33, true);
        watch(t3, 56, 8);
        stairsUp(p, 32, 3, 40, 0, 3); stairsUp(p, 32, 3, 23, 3, 3);
        p.lamp(31, 44, 4); p.lamp(6, 52, 4); p.lamp(56, 52, 4);
        t2.lamp(33, 28, 4); t3.lamp(33, 12, 4);
        p.spot("fighter", "raider", "Guard", 33, 1, 52, 0f); p.spot("fighter", "raider", "Guard", 14, 1, 53, 0f);
        p.spot("vehicle", "pickup_truck", "Technical", 46, 1, 62, 0f);
    }
    /** Retaining terrace: earth up to dy above 0, between z1..z2, with a mud-brick front wall at z2. */
    private static void terr(Pen p, int x1, int z1, int x2, int z2, int dy) {
        p.fill(x1, 0, z1, x2, dy - 1, z2, COARSE);
        p.pick(x1, dy, z1, x2, dy, z2, SAND, COARSE, COARSE, SAND);
        p.fill(x1, 0, z2, x2, dy, z2, MUD_BR);
    }
    /** Steps going up to the north: nearest step at zNear (one block above the floor at baseY), n steps. */
    private static void stairsUp(Pen p, int x, int w, int zNear, int baseY, int n) {
        for (int k = 0; k < n; k++) p.fill(x, baseY + 1, zNear - k, x + w - 1, baseY + 1 + k, zNear - k, SMOOTH_SS);
    }

    static void compound(Pen p, Random r, long seed, boolean market) {
        // outer wall with two corner towers and a south gate
        p.shape(6, 1, 6, 57, 5, 57, (x, y, z) -> {
            if (x != 6 && x != 57 && z != 6 && z != 57) return null;
            if (z == 57 && x >= 30 && x <= 33) return null;
            if (y == 5) return ((x + z) & 1) == 0 ? MUD_BR : null;
            return (p.hash(x, y, z) % 11 == 0) ? CRACKED : MUD_BR;
        });
        for (int[] c : new int[][]{{6, 6}, {57, 6}, {6, 57}, {57, 57}}) {
            p.fill(c[0] - 1, 1, c[1] - 1, c[0] + 1, 7, c[1] + 1, PMUD);
            p.fill(c[0] - 1, 8, c[1] - 1, c[0] + 1, 8, c[1] + 1, DARK_PL);
            p.set(c[0], 9, c[1], p.topLamp());
            p.spot("fighter", "raider", "Tower", c[0], 9, c[1] + (c[1] > 30 ? -1 : 1), 0f);
        }
        p.sign(31, 5, 57, S, "AL-DUNE", "no weapons inside");
        p.fill(30, 5, 57, 33, 5, 57, DARK_PL); p.set(30, 3, 57, p.ceilLamp());
        well(p, 50, 28);
        field(p, 42, 20, 12, 4, seed);
        pen(p, 42, 32, seed);
        teaHouse(p, 22, 38, 11, 7, S, 7, market);
        for (int i = 0; i < 3; i++) courtyardHouse(p, i == 1 ? Bld.STYLES[0] : Bld.STYLES[2], 10 + i * 15, 10, 10, 7, S, i == 2 ? 2 : 1, i, 41 + i, i == 2);
        for (int i = 0; i < 2; i++) courtyardHouse(p, Bld.STYLES[2], 10 + i * 30, 44, 9, 7, N, 1, i == 0 ? 0 : 4, 51 + i, false);
        watch(p, 52, 40);
        villageMarket(p, 8, 25, seed, market);
        p.spot("fighter", "raider", "Gate guard", 31, 1, 55, 0f); p.spot("fighter", "raider", "Gate guard", 33, 1, 55, 0f);
        p.lamp(29, 54, 4); p.lamp(34, 54, 4); p.lamp(20, 32, 4); p.lamp(40, 32, 4);
        p.pick(30, 0, 8, 33, 0, 57, COARSE, GRAVEL);
    }

    static void roadside(Pen p, Random r, long seed, boolean market) {
        // E-W dirt road z 30..35, houses both sides, tea house + watch at the east end
        p.pick(0, 0, 30, 63, 0, 35, GRAVEL, COARSE, COBBLE, COARSE);
        well(p, 28, 33);
        for (int i = 0; i < 4; i++) courtyardHouse(p, Bld.STYLES[i % 2 == 0 ? 2 : 1], 3 + i * 14, 17, 10, 7, S, i == 3 ? 2 : 1, i % 3, 61 + i, i == 1);
        for (int i = 0; i < 3; i++) courtyardHouse(p, Bld.STYLES[2], 3 + i * 14, 42, 10, 7, N, 1, (i + 1) % 3, 71 + i, false);
        teaHouse(p, 44, 42, 12, 7, N, 4, market);
        field(p, 4, 53, 14, 6, seed); field(p, 30, 55, 14, 6, seed + 1); pen(p, 52, 52, seed);
        watch(p, 58, 22);
        villageMarket(p, 3, 4, seed, market);
        barricade(p, 60, 29, true, 3, 3); barricade(p, 60, 36, true, 3, 4);
        p.burntCar(12, 31, true, 5);
        p.spot("vehicle", "pickup_truck", "Technical", 50, 1, 32, 90f);
        p.spot("fighter", "raider", "Checkpoint", 61, 1, 33, 0f); p.spot("fighter", "raider", "Checkpoint", 61, 1, 32, 0f);
        p.lamp(15, 29, 4); p.lamp(40, 36, 4); p.lamp(55, 29, 4);
    }
}
