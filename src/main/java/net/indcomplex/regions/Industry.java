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
import net.neoforged.bus.api.IEventBus;

import static net.indcomplex.regions.Gen.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Biome industry: lumber mill, quarry + cement works, oil field with animated pumpjacks. */
public final class Industry {
    private Industry() {}
    public static void init(IEventBus bus) {}

    // ====================================================================== LUMBER MILL (68 x 58)
    static void lumberMill(Canvas c) {
        c.flatten(0, 0, 67, 57, PODZOL.defaultBlockState(), DIRT.defaultBlockState(), 26);
        for (int x = 0; x < 68; x++) for (int z = 0; z < 58; z++) { double r = c.rnd(x, 3, z); if (r < 0.35) c.set(x, 0, z, r < 0.12 ? COARSE_DIRT : r < 0.24 ? PODZOL : OAK_PLANKS.defaultBlockState().getBlock() == null ? DIRT : DIRT); }
        for (int x = 0; x < 68; x++) for (int z = 26; z <= 30; z++) c.set(x, 0, z, c.pickB(x, 0, z, GRAVEL, COARSE_DIRT, GRAVEL));
        for (int i = 0; i < 60; i++) { int x = (int) (c.rnd(i, 1, 9) * 68), z = (int) (c.rnd(i, 2, 9) * 58); if (x > 3 && x < 64 && z > 3 && z < 54) continue; if (i % 2 == 0) Kit.spruce(c, x, 1, z, 9 + (int) (c.rnd(i, 3, 9) * 6), false); else Kit.oak(c, x, 1, z, 6 + (int) (c.rnd(i, 3, 9) * 3)); }
        // sawmill hall
        int x1 = 5, z1 = 6, x2 = 31, z2 = 24;
        c.room(x1, 0, z1, x2, 7, z2, SPRUCE_PLANKS);
        c.fillPick(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, DARK_OAK_PLANKS, SPRUCE_PLANKS, DARK_OAK_PLANKS, COARSE_DIRT);
        for (int y = 1; y <= 7; y++) for (int x = x1; x <= x2; x += 5) { c.log(x, y, z1, SPRUCE_LOG, 'y'); c.log(x, y, z2, SPRUCE_LOG, 'y'); }
        for (int y = 1; y <= 7; y++) for (int z = z1; z <= z2; z += 6) { c.log(x1, y, z, SPRUCE_LOG, 'y'); c.log(x2, y, z, SPRUCE_LOG, 'y'); }
        c.logLine(x1, 4, z1, x2, 4, z1, STRIPPED_SPRUCE_LOG, 'x'); c.logLine(x1, 4, z2, x2, 4, z2, STRIPPED_SPRUCE_LOG, 'x');
        Kit.gable(c, x1 - 1, z1 - 1, x2 + 1, z2 + 1, 8, true, DARK_OAK_STAIRS, DARK_OAK_SLAB, DARK_OAK_PLANKS);
        for (int x = x1 + 3; x <= x2 - 3; x += 5) for (int y = 2; y <= 3; y++) { c.set(x, y, z1, GLASS_PANE); c.set(x, y, z2, GLASS_PANE); }
        c.fill(x1 + 1, 1, z1 + 1, x2 - 1, 7, z2 - 1, AIR);
        for (int x = x1 + 1; x <= x2 - 1; x += 5) c.logLine(x, 7, z1 + 1, x, 7, z2 - 1, SPRUCE_LOG, 'z');
        // big double doors facing the yard (south) + roller
        int dx = 18; c.fill(dx - 2, 1, z2, dx + 2, 4, z2, AIR);
        for (int y = 1; y <= 5; y++) { c.log(dx - 3, y, z2, STRIPPED_SPRUCE_LOG, 'y'); c.log(dx + 3, y, z2, STRIPPED_SPRUCE_LOG, 'y'); }
        c.fill(dx - 3, 5, z2, dx + 3, 5, z2, STRIPPED_SPRUCE_LOG);
        // saw line: rails with log carriage, circular saw (grindstone/stonecutter), conveyor of slabs
        for (int x = x1 + 3; x <= x2 - 3; x++) { c.set(x, 1, 12, x % 2 == 0 ? DARK_OAK_PLANKS : DARK_OAK_SLAB); c.set(x, 0, 12, IRON_BLOCK); }
        c.logLine(x1 + 4, 2, 12, x1 + 12, 2, 12, SPRUCE_LOG, 'x'); c.logLine(x1 + 5, 3, 12, x1 + 11, 3, 12, STRIPPED_SPRUCE_LOG, 'x');
        c.set(x1 + 14, 1, 12, STONECUTTER); c.set(x1 + 14, 2, 12, IRON_BLOCK); c.set(x1 + 14, 3, 12, GRINDSTONE); c.set(x1 + 15, 1, 12, STONECUTTER); c.set(x1 + 16, 1, 12, STONECUTTER);
        for (int x = x1 + 17; x <= x2 - 3; x++) { c.set(x, 2, 12, x % 2 == 0 ? OAK_PLANKS : OAK_SLAB); }
        for (int x = x1 + 3; x <= x2 - 3; x += 4) { c.set(x, 1, 10, IRON_BLOCK); c.set(x, 1, 14, IRON_BLOCK); }
        for (int z = z1 + 2; z <= z2 - 2; z += 4) for (int x = x1 + 2; x <= x2 - 2; x += 8) Kit.hangingLantern(c, x, 6, z, 0);
        for (int x = x1 + 2; x <= x2 - 2; x += 3) { Kit.crateStack(c, x, 1, z2 - 2, 2, x % 2 == 0 ? SPRUCE_PLANKS : OAK_PLANKS); }
        // chimney + sawdust burner
        for (int y = 1; y <= 14; y++) c.set(x2 - 2, y, z1 + 2, y > 0 ? BRICKS : BRICKS);
        c.set(x2 - 2, 15, z1 + 2, CAMPFIRE);
        c.fill(x2 - 3, 1, z1 + 2, x2 - 3, 2, z1 + 2, IRON_BARS);
        // log pond
        for (int x = 38; x <= 62; x++) for (int z = 6; z <= 22; z++) {
            double d = Math.pow((x - 50) / 12.5, 2) + Math.pow((z - 14) / 8.5, 2); if (d > 1) continue;
            for (int y = -2; y <= 0; y++) c.set(x, y, z, WATER);
            c.set(x, -3, z, CLAY); c.set(x, 0, z, WATER);
            if (d > 0.8) c.set(x, 1, z, c.rnd(x, 1, z) < 0.3 ? SPRUCE_FENCE : AIR);
        }
        for (int i = 0; i < 14; i++) { int lx = 41 + (int) (c.rnd(i, 5, 3) * 18), lz = 9 + (int) (c.rnd(i, 6, 3) * 11); double d = Math.pow((lx - 50) / 11.0, 2) + Math.pow((lz - 14) / 7.5, 2); if (d < 1) c.logLine(lx, 0, lz, lx + 3, 0, lz, i % 2 == 0 ? OAK_LOG : SPRUCE_LOG, 'x'); }
        // bridge conveyor from pond to mill
        for (int x = 32; x <= 38; x++) { c.set(x, 1, 12, x % 2 == 0 ? OAK_PLANKS : OAK_SLAB); c.set(x, 0, 11, SPRUCE_FENCE); }
        // gantry crane over the log yard
        for (int z : new int[]{34, 50}) for (int x : new int[]{8, 34}) for (int y = 1; y <= 10; y++) c.set(x, y, z, IRON_BARS);
        c.fill(8, 11, 34, 34, 11, 34, IRON_BLOCK); c.fill(8, 11, 50, 34, 11, 50, IRON_BLOCK); c.fill(21, 12, 34, 21, 12, 50, ORANGE_TERRACOTTA); c.fill(21, 11, 34, 21, 11, 50, IRON_BLOCK);
        for (int y = 5; y <= 10; y++) c.set(21, y, 42, CHAIN); c.set(21, 4, 42, IRON_BLOCK);
        // log stacks (long stacks of spruce logs, pyramid style)
        for (int s = 0; s < 4; s++) for (int layer = 0; layer < 4 - s % 2; layer++) c.logLine(10, 1 + layer, 36 + s * 3, 30 - layer * 2, 1 + layer, 36 + s * 3, s % 2 == 0 ? SPRUCE_LOG : OAK_LOG, 'x');
        for (int s = 0; s < 3; s++) for (int layer = 0; layer < 3; layer++) c.logLine(10, 1 + layer, 48 + s * 2 + (s == 2 ? 1 : 0), 26 - layer * 2, 1 + layer, 48 + s * 2 + (s == 2 ? 1 : 0), BIRCH_LOG, 'x');
        // plank stacks + sawn timber east
        for (int i = 0; i < 4; i++) for (int j = 0; j < 3; j++) { Kit.crateStack(c, 40 + i * 4, 1, 34 + j * 5, 3, j % 2 == 0 ? OAK_PLANKS : SPRUCE_PLANKS); c.set(40 + i * 4, 4, 34 + j * 5, OAK_SLAB); }
        // office with shop counter
        Gen.hut(c, 56, 36, 66, 46, 4, Gen.SPRUCE, W, true, 1);
        for (int z = 38; z <= 44; z++) { c.set(61, 1, z, SPRUCE_PLANKS); c.slab(61, 2, z, SPRUCE_SLAB, false); }
        for (int z = 38; z <= 44; z += 2) Kit.goods(c, 61, 3, z, "wood", W);
        Kit.sign(c, 55, 3, 41, W, SPRUCE_WALL_SIGN, "PINEWOOD", "LUMBER MILL");
        Gen.truck(c, 46, 47, true, ORANGE_CONCRETE, SPRUCE_PLANKS, true);
        for (int i = 0; i < 6; i++) { c.set(4, 1 + 0, 30 + i * 4, SPRUCE_FENCE); c.set(4, 2, 30 + i * 4, i % 2 == 0 ? LANTERN : AIR); }
        c.npc(64, 1, 41, "lumber_store", "merchant");
    }

    // ====================================================================== QUARRY + CEMENT WORKS (104 x 90, pit 24 deep)
    static void quarry(Canvas c) {
        c.flatten(0, 0, 103, 89, GRAVEL.defaultBlockState(), STONE.defaultBlockState(), 54);
        for (int x = 0; x < 104; x++) for (int z = 0; z < 90; z++) { double r = c.rnd(x, 3, z); if (r < 0.3) c.set(x, 0, z, r < 0.1 ? COBBLESTONE : r < 0.2 ? ANDESITE : COARSE_DIRT); }
        int cx = 40, cz = 46;
        // terraced pit
        for (int x = 0; x < 104; x++) for (int z = 0; z < 90; z++) {
            double d = Math.sqrt(Math.pow((x - cx) / 36.0, 2) + Math.pow((z - cz) / 30.0, 2));
            if (d >= 1) continue;
            int depth = Math.min(24, 4 * (int) Math.floor((1 - d) / 0.1));
            if (depth <= 0) continue;
            for (int y = -depth + 1; y <= 0; y++) c.set(x, y, z, AIR);
            Block fl = c.rnd(x, 1, z) < 0.3 ? GRAVEL : c.rnd(x, 2, z) < 0.5 ? STONE : ANDESITE;
            c.set(x, -depth, z, fl);
            for (int y = -depth - 1; y >= -depth - 2; y--) c.set(x, y, z, STONE);
            // strata on exposed walls
            if (depth > 0) for (int y = -depth + 1; y <= 0; y++) { /* open air */ }
        }
        // wall dressing: stratified colours on terrace risers
        for (int x = 0; x < 104; x++) for (int z = 0; z < 90; z++) {
            double d = Math.sqrt(Math.pow((x - cx) / 36.0, 2) + Math.pow((z - cz) / 30.0, 2));
            if (d >= 1 || d < 0.05) continue;
            int depth = Math.min(24, 4 * (int) Math.floor((1 - d) / 0.1));
            int outer = Math.min(24, 4 * (int) Math.floor((1 - (d + 0.03)) / 0.1));
            if (depth > outer && depth > 0) for (int y = -depth; y <= -outer; y++) c.set(x, y, z, y % 6 == 0 ? GRANITE : y % 4 == 0 ? DIORITE : y % 3 == 0 ? ANDESITE : STONE);
        }
        // ramp along the south-east: stair road cut into terraces from rim (x=76) down to the floor (x=52)
        for (int i = 0; i <= 24; i++) {
            int x = 76 - i, y = -i;
            for (int z = 44; z <= 49; z++) { for (int yy = y + 1; yy <= 4; yy++) c.set(x, yy, z, AIR); c.set(x, y, z, c.pickB(x, y, z, GRAVEL, COARSE_DIRT, STONE_BRICKS == null ? GRAVEL : GRAVEL)); c.set(x, y - 1, z, STONE); }
            if (i % 2 == 0) { c.set(x, y + 1, 43, COBBLESTONE_WALL); c.set(x, y + 1, 50, COBBLESTONE_WALL); }
            if (i % 6 == 0) { c.set(x, y + 2, 43, LANTERN); c.set(x, y + 2, 50, LANTERN); }
        }
        // rubble + machinery on the floor
        for (int i = 0; i < 40; i++) { int x = cx - 14 + (int) (c.rnd(i, 4, 4) * 28), z = cz - 12 + (int) (c.rnd(i, 5, 4) * 24); double d = Math.pow((x - cx) / 16.0, 2) + Math.pow((z - cz) / 14.0, 2); if (d < 1) c.set(x, -23, z, i % 3 == 0 ? COBBLESTONE : i % 3 == 1 ? ANDESITE : GRAVEL); }
        Gen.truck(c, 38, 36 - 0, true, YELLOW_CONCRETE, GRAY_CONCRETE, false); // placed at floor level below
        // dump truck helper: drawn at the pit floor y offset
        for (int x = 28; x <= 54; x += 2) for (int z = 36; z <= 56; z += 5) if (c.rnd(x, 8, z) < 0.12) { c.set(x, -22, z, IRON_ORE); c.set(x, -21, z, COAL_ORE); }
        c.set(cx, -22, cz, YELLOW_CONCRETE);
        excavator(c, 30, -23, 44);
        // rim safety: fence + warning stripes + lamp posts
        for (int a = 0; a < 360; a += 3) {
            double r = Math.toRadians(a); int x = (int) Math.round(cx + Math.cos(r) * 37.5), z = (int) Math.round(cz + Math.sin(r) * 31.5);
            if (x < 1 || x > 102 || z < 1 || z > 88) continue; if (x > 74 && x < 80 && z > 41 && z < 52) continue;
            c.set(x, 1, z, OAK_FENCE); c.set(x, 2, z, a % 12 == 0 ? OAK_FENCE : AIR); if (a % 24 == 0) { c.set(x, 2, z, OAK_FENCE); c.set(x, 3, z, LANTERN); }
        }
        // ---- cement works east: kiln, preheater tower, silos, conveyor
        for (int x = 66; x <= 96; x++) for (int z = 4; z <= 36; z++) if (c.rnd(x, 11, z) < 0.5) c.set(x, 0, z, c.pickB(x, 0, z, LIGHT_GRAY_CONCRETE, STONE, GRAY_CONCRETE == null ? STONE : STONE));
        // rotary kiln lying on piers (x 70..96, z 20)
        for (int x = 70; x <= 96; x++) { c.tube(x, 20, 2.6, 3, 3, IRON_BLOCK); }
        for (int x = 70; x <= 96; x++) { for (int dy = -2; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) if (dy * dy + dz * dz <= 5 && dy * dy + dz * dz >= 2) c.set(x, 5 + dy, 20 + dz, x % 6 < 2 ? ORANGE_TERRACOTTA : (x % 12 < 6 ? IRON_BLOCK : LIGHT_GRAY_CONCRETE)); }
        for (int x : new int[]{72, 82, 92}) { c.fill(x, 1, 17, x + 1, 2, 23, STONE_BRICKS); c.fill(x, 3, 18, x + 1, 3, 22, STONE_BRICKS); }
        for (int x = 70; x <= 96; x += 2) { c.set(x, 8, 22, x % 4 == 0 ? IRON_BARS : AIR); }
        // preheater tower (west end)
        for (int[] k : new int[][]{{64, 14}, {70, 14}, {64, 26}, {70, 26}}) for (int y = 0; y <= 26; y++) c.set(k[0], y, k[1], IRON_BARS);
        for (int y = 5; y <= 26; y += 7) c.walls(64, y, 14, 70, y, 26, IRON_BLOCK);
        for (int y = 6; y <= 24; y += 6) for (int z = 16; z <= 24; z += 4) for (int x = 65; x <= 69; x += 4) c.cyl(x + 1, z, 1.6, y, y + 3, LIGHT_GRAY_CONCRETE);
        for (int y = 27; y <= 38; y++) { c.set(67, y, 20, BRICKS); c.set(68, y, 20, BRICKS); c.set(67, y, 21, BRICKS); c.set(68, y, 21, BRICKS); }
        c.set(67, 39, 20, CAMPFIRE); c.set(68, 39, 21, CAMPFIRE);
        // silos
        for (int i = 0; i < 4; i++) { int sx = 72 + i * 7, sz = 6; c.tube(sx, sz, 3.2, 1, 22, i % 2 == 0 ? WHITE_CONCRETE : LIGHT_GRAY_CONCRETE); c.cyl(sx, sz, 3.2, 23, 23, STONE_BRICK_SLAB); c.cyl(sx, sz, 2.2, 24, 24, STONE_BRICK_SLAB); c.cyl(sx, sz, 1.2, 25, 25, STONE_BRICK_SLAB); for (int y = 4; y <= 20; y += 6) c.tube(sx, sz, 3.3, y, y, IRON_BLOCK); }
        // conveyor from pit rim (x=76,z=40) up to the preheater
        for (int i = 0; i <= 18; i++) { int x = 67 + (i * 9 / 18), z = 40 - i; int y = 2 + i / 2; c.set(x, y, z, i % 2 == 0 ? IRON_BLOCK : DARK_OAK_SLAB); c.set(x, y - 1, z, IRON_BARS); if (y > 3) for (int yy = 1; yy < y - 1; yy++) if (i % 4 == 0) c.set(x, yy, z, IRON_BARS); }
        // office + shop
        Gen.hut(c, 82, 52, 98, 64, 4, Gen.OAK, W, false, 1);
        for (int z = 54; z <= 62; z++) { c.set(92, 1, z, STONE_BRICKS); c.slab(92, 2, z, STONE_BRICK_SLAB, false); }
        for (int z = 54; z <= 62; z += 2) Kit.goods(c, 92, 3, z, "metal", W);
        Kit.sign(c, 81, 3, 58, W, OAK_WALL_SIGN, "GRANITE RIDGE", "QUARRY & CEMENT");
        // aggregate piles
        for (int i = 0; i < 6; i++) { int px = 70 + i * 4, pz = 44; for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) { int h = 3 - Math.abs(dx) - Math.abs(dz) / 1; for (int y = 1; y <= h; y++) c.set(px + dx, y, pz + dz, i % 3 == 0 ? GRAVEL : i % 3 == 1 ? SAND : COBBLESTONE); } }
        Gen.truck(c, 70, 66, true, YELLOW_CONCRETE, GRAY_CONCRETE, true); Gen.truck(c, 82, 68, true, YELLOW_CONCRETE, GRAY_CONCRETE, true);
        // headframe-like derrick crane + drill rig on the rim
        for (int y = 1; y <= 14; y++) { c.set(20, y, 20, IRON_BARS); c.set(22, y, 20, IRON_BARS); c.set(20, y, 22, IRON_BARS); c.set(22, y, 22, IRON_BARS); }
        for (int y = 4; y <= 12; y += 4) c.walls(20, y, 20, 22, y, 22, IRON_BLOCK);
        c.fill(21, 15, 21, 21, 15, 21, ORANGE_TERRACOTTA); for (int y = 1; y <= 14; y++) c.set(21, y, 21, CHAIN);
        c.npc(87, 1, 58, "quarry_store", "merchant");
    }
    static void excavator(Canvas c, int x, int y, int z) {
        // tracks, cab, boom (blocky, yellow)
        c.fill(x, y + 1, z, x + 5, y + 1, z + 1, BLACK_CONCRETE); c.fill(x, y + 1, z + 4, x + 5, y + 1, z + 5, BLACK_CONCRETE);
        c.fill(x + 1, y + 2, z + 1, x + 4, y + 3, z + 4, YELLOW_CONCRETE); c.fill(x + 2, y + 4, z + 2, x + 4, y + 4, z + 3, YELLOW_CONCRETE);
        c.set(x + 4, y + 3, z + 2, GLASS); c.set(x + 4, y + 3, z + 3, GLASS);
        c.line(x, y + 3, z + 2, x - 5, y + 5, z + 2, YELLOW_CONCRETE); c.line(x - 5, y + 5, z + 2, x - 7, y + 1, z + 2, YELLOW_CONCRETE);
        c.set(x - 7, y + 1, z + 1, IRON_BLOCK); c.set(x - 7, y + 1, z + 3, IRON_BLOCK); c.set(x - 8, y + 1, z + 2, IRON_BLOCK);
    }

    // ====================================================================== OIL FIELD (88 x 76)
    static void oilField(Canvas c) {
        c.flatten(0, 0, 87, 75, SAND.defaultBlockState(), SANDSTONE.defaultBlockState(), 44);
        for (int x = 0; x < 88; x++) for (int z = 0; z < 76; z++) { double r = c.rnd(x, 3, z); if (r < 0.1) c.set(x, 0, z, COARSE_DIRT); else if (r < 0.12) c.set(x, 0, z, SANDSTONE); }
        // dirt service road loop
        for (int x = 6; x <= 82; x++) for (int z : new int[]{34, 35, 36}) c.set(x, 0, z, c.pickB(x, 0, z, COARSE_DIRT, DIRT_PATH, COARSE_DIRT));
        for (int z = 6; z <= 70; z++) for (int x : new int[]{42, 43, 44}) c.set(x, 0, z, c.pickB(x, 0, z, COARSE_DIRT, DIRT_PATH, COARSE_DIRT));
        // pumpjacks: two rows
        int[][] pj = {{14, 14}, {28, 14}, {14, 52}, {28, 52}, {60, 52}, {72, 52}, {60, 14}, {74, 20}};
        for (int[] p : pj) {
            c.fill(p[0] - 3, 0, p[1] - 5, p[0] + 3, 0, p[1] + 5, c.rnd(p[0], 1, p[1]) < 2 ? COBBLESTONE : COBBLESTONE);
            c.set(p[0], 1, p[1], Pumpjack.BLOCK.get().defaultBlockState().setValue(Pumpjack.FACING, S));
            for (int dx = -4; dx <= 4; dx++) for (int dz = 6; dz <= 9; dz++) if (c.rnd(p[0] + dx, 2, p[1] + dz) < 0.5) c.set(p[0] + dx, 0, p[1] + dz, BLACK_CONCRETE);
            // wellhead fence
            for (int dx = -4; dx <= 4; dx++) { c.set(p[0] + dx, 1, p[1] + 10, IRON_BARS); }
        }
        // storage tank farm
        for (int i = 0; i < 4; i++) tank(c, 14 + i * 14, 32 + 0, i);
        // pipe racks from wells to tanks
        for (int x = 8; x <= 76; x++) { c.set(x, 2, 44, x % 5 == 0 ? IRON_BLOCK : IRON_BARS); if (x % 8 == 0) for (int y = 0; y < 2; y++) c.set(x, y, 44, IRON_BARS); c.set(x, 3, 44, x % 2 == 0 ? CHAIN.defaultBlockState().getBlock() == null ? AIR : AIR : AIR); }
        for (int x = 8; x <= 76; x++) { c.set(x, 3, 45, x % 7 == 0 ? ORANGE_TERRACOTTA : BLACK_CONCRETE); if (x % 8 == 0) for (int y = 0; y < 3; y++) c.set(x, y, 45, IRON_BARS); }
        // drilling derrick (lattice)
        derrick(c, 48, 12);
        // flare stack with fire
        for (int y = 1; y <= 22; y++) c.set(8, y, 66, y < 2 ? IRON_BLOCK : IRON_BARS);
        c.set(8, 23, 66, NETHERRACK); c.set(8, 24, 66, FIRE);
        for (int y = 1; y <= 22; y += 6) for (int[] k : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) c.set(8 + k[0], y, 66 + k[1], IRON_BARS);
        // office container block
        container(c, 56, 62, ORANGE_CONCRETE, 0); container(c, 56, 66, BLUE_CONCRETE, 0); container(c, 64, 62, LIGHT_BLUE_CONCRETE, 1);
        c.fill(55, 0, 61, 72, 0, 70, SMOOTH_STONE);
        container(c, 56, 62, ORANGE_CONCRETE, 0); container(c, 56, 66, BLUE_CONCRETE, 0); container(c, 64, 62, LIGHT_BLUE_CONCRETE, 1);
        for (int z = 62; z <= 64; z++) { c.set(60, 1, z, QUARTZ_BLOCK); c.slab(60, 2, z, QUARTZ_SLAB, false); }
        Kit.goods(c, 60, 3, 62, "metal", S); Kit.goods(c, 60, 3, 64, "ore", S);
        Kit.sign(c, 57, 3, 61, N, OAK_WALL_SIGN, "BLACK MESA", "OIL FIELD", "Fuel & crude");
        // tanker trucks + fence
        Gen.truck(c, 20, 60, true, WHITE_CONCRETE, ORANGE_CONCRETE, false);
        for (int x = 0; x < 88; x++) for (int z : new int[]{3, 72}) if (x % 2 == 0) { c.set(x, 1, z, IRON_BARS); c.set(x, 2, z, IRON_BARS); }
        for (int z = 0; z < 76; z++) for (int x : new int[]{3, 84}) if (z % 2 == 0) { c.set(x, 1, z, IRON_BARS); c.set(x, 2, z, IRON_BARS); }
        for (int x = 4; x <= 84; x += 10) { c.set(x, 3, 3, LANTERN); c.set(x, 3, 72, LANTERN); }
        for (int i = 0; i < 40; i++) { int x = (int) (c.rnd(i, 1, 10) * 88), z = (int) (c.rnd(i, 2, 10) * 76); if (x > 4 && x < 83 && z > 4 && z < 71) continue; if (i % 3 == 0) Kit.cactus(c, x, 1, z, 1 + (int) (c.rnd(i, 3, 10) * 3)); else Kit.deadBush(c, x, 1, z); }
        c.npc(60, 1, 63, "oil_store", "merchant");
    }
    static Block BLACK_CONCRETE_POWDER_OR_SOOT() { return BLACK_CONCRETE_POWDER; }
    static void tank(Canvas c, int cx, int cz, int i) {
        c.cyl(cx, cz, 5.6, 0, 0, STONE_BRICKS); c.tube(cx, cz, 5.6, 1, 1, STONE_BRICK_WALL == null ? STONE_BRICKS : STONE_BRICKS);
        c.cyl(cx, cz, 4.8, 1, 1, AIR);
        c.tube(cx, cz, 4.5, 2, 10, i % 2 == 0 ? WHITE_CONCRETE : LIGHT_GRAY_CONCRETE);
        for (int y = 3; y <= 9; y += 3) c.tube(cx, cz, 4.6, y, y, IRON_BLOCK);
        c.cyl(cx, cz, 4.5, 11, 11, IRON_BLOCK); c.cyl(cx, cz, 3.2, 12, 12, IRON_BLOCK); c.tube(cx, cz, 4.5, 12, 12, IRON_BARS);
        for (int y = 2; y <= 11; y++) c.set(cx, y, cz - 5, LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, N));
        c.fill(cx - 1, 2, cz - 6, cx + 1, 2, cz - 6, AIR);
        c.set(cx + 5, 2, cz, ORANGE_TERRACOTTA); c.set(cx + 5, 1, cz, IRON_BARS); c.set(cx + 6, 2, cz, IRON_BARS);
        c.set(cx, 13, cz, LIGHTNING_ROD);
        c.cyl(cx, cz, 4.0, 2, 10, AIR);
    }
    static void derrick(Canvas c, int x, int z) {
        for (int y = 0; y <= 24; y++) { int w = 3 - y / 9; for (int[] k : new int[][]{{-w, -w}, {w, -w}, {-w, w}, {w, w}}) c.set(x + k[0], y + (y == 0 ? 1 : 0), z + k[1], IRON_BARS); }
        for (int y = 4; y <= 24; y += 5) { int w = 3 - y / 9; c.walls(x - w, y, z - w, x + w, y, z + w, IRON_BLOCK); }
        for (int y = 1; y < 24; y++) c.set(x, y, z, y % 2 == 0 ? IRON_BARS : CHAIN);
        c.set(x, 25, z, ORANGE_TERRACOTTA); c.set(x, 26, z, LIGHTNING_ROD);
        c.fill(x - 4, 0, z - 4, x + 4, 0, z + 4, COBBLESTONE); c.fill(x - 3, 0, z - 3, x + 3, 0, z + 3, STONE_BRICKS);
        c.fill(x - 2, 1, z + 5, x + 2, 2, z + 7, ORANGE_CONCRETE); c.set(x, 3, z + 6, LANTERN);
        for (int i = 0; i < 5; i++) c.logLine(x - 6 + i * 2 - 3, 1, z - 8, x - 6 + i * 2 - 3, 1, z - 4, IRON_BLOCK, 'z');
    }
    static void container(Canvas c, int x, int z, Block color, int open) {
        c.room(x, 1, z, x + 6, 3, z + 3, color);
        c.fill(x + 1, 2, z + 3, x + 2, 2, z + 3, GLASS_PANE); c.fill(x + 4, 2, z + 3, x + 5, 2, z + 3, GLASS_PANE);
        c.set(x + 3, 1, z + 3, AIR); c.set(x + 3, 2, z + 3, AIR);
        Kit.door(c, x + 3, 1, z + 3, IRON_DOOR, S);
        for (int dx = 0; dx <= 6; dx += 2) c.set(x + dx, 3, z, IRON_BLOCK);
        c.fill(x + 1, 1, z + 1, x + 5, 1, z + 2, SPRUCE_PLANKS);
        c.set(x + 1, 2, z + 1, BARREL); c.set(x + 5, 2, z + 1, CHEST); Kit.hangingLantern(c, x + 3, 3, z + 1, 0);
    }
}
