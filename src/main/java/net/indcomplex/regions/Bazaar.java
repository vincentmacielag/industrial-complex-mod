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
import net.minecraft.world.level.block.Blocks;

import static net.minecraft.world.level.block.Blocks.*;

/** Sandreach Bazaar: a walled Middle-Eastern market town in the desert. 104 x 88, centre x=52. Main street runs N-S at x 47..57. */
public final class Bazaar {
    private Bazaar() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    static void build(Canvas c) {
        c.flatten(0, 0, 103, 87, SAND.defaultBlockState(), SANDSTONE.defaultBlockState(), 44);
        scatter(c);
        paving(c);
        walls(c);
        plaza(c);
        quarterNW(c);
        quarterNE(c);
        quarterSW(c);
        quarterSE(c);
        soukLanes(c);
        gate(c);
        streetLife(c);
        npcs(c);
    }

    // ------------------------------------------------------------------ outside scatter (desert plants outside the walls)
    static void scatter(Canvas c) {
        for (int x = 0; x < 104; x++) for (int z = 0; z < 88; z++) {
            boolean outside = x < 3 || x > 100 || z < 3 || z > 84;
            if (!outside) continue;
            double r = c.rnd(x, 7, z);
            if (r < 0.015) Kit.cactus(c, x, 1, z, 1 + (int) (c.rnd(x, 8, z) * 3));
            else if (r < 0.05) Kit.deadBush(c, x, 1, z);
        }
        // palm groves flank the south road
        int[][] palms = {{38, 86, 1}, {66, 86, 3}, {30, 1, 2}, {78, 1, 0}, {1, 40, 1}, {1, 60, 1}, {102, 30, 3}, {102, 62, 3}};
        for (int[] p : palms) Kit.palm(c, p[0], 1, p[1], 7 + (p[0] % 3), p[2]);
        // dirt track from the south gate
        for (int z = 85; z < 88; z++) for (int x = 49; x <= 55; x++) c.set(x, 0, z, c.pickB(x, 0, z, COARSE_DIRT, PACKED_MUD, SMOOTH_SANDSTONE, SANDSTONE));
    }

    // ------------------------------------------------------------------ paving
    static void paving(Canvas c) {
        // town floor inside the wall: smooth sandstone, slightly mixed
        c.fillPick(5, 0, 5, 98, 0, 82, SMOOTH_SANDSTONE, SMOOTH_SANDSTONE, SMOOTH_SANDSTONE, SMOOTH_SANDSTONE, CUT_SANDSTONE, SANDSTONE);
        // main street: border stripes of terracotta, centre line of cut sandstone
        for (int z = 5; z <= 82; z++) {
            c.set(47, 0, z, (z / 3) % 2 == 0 ? ORANGE_TERRACOTTA : WHITE_TERRACOTTA);
            c.set(57, 0, z, (z / 3) % 2 == 0 ? ORANGE_TERRACOTTA : WHITE_TERRACOTTA);
            c.set(52, 0, z, (z % 6 < 3) ? CHISELED_SANDSTONE : CUT_SANDSTONE);
            for (int x = 48; x <= 56; x++) if (x != 52 && ((x + z) & 7) == 0) c.set(x, 0, z, CUT_SANDSTONE);
        }
        for (int x = 5; x <= 98; x++) for (int z = 39; z <= 49; z++) if (x < 47 || x > 57) c.set(x, 0, z, ((x / 2 + z) % 5 == 0) ? CUT_SANDSTONE : (((x) % 4 == 0) ? SANDSTONE : SMOOTH_SANDSTONE));
    }

    // ------------------------------------------------------------------ outer wall, towers, crenellation
    static void walls(Canvas c) {
        // two layers: outer cut sandstone, inner smooth, wall top walkway at y=6
        c.walls(3, 1, 3, 100, 6, 84, CUT_SANDSTONE);
        c.walls(4, 1, 4, 99, 5, 83, SMOOTH_SANDSTONE);
        c.walls(4, 6, 4, 99, 6, 83, SMOOTH_SANDSTONE);
        c.walls(3, 7, 3, 100, 7, 84, SANDSTONE_WALL); // parapet
        for (int x = 3; x <= 100; x++) for (int z : new int[]{3, 84}) if (((x) & 1) == 0) c.set(x, 8, z, SANDSTONE_WALL);
        for (int z = 3; z <= 84; z++) for (int x : new int[]{3, 100}) if (((z) & 1) == 0) c.set(x, 8, z, SANDSTONE_WALL);
        // decorative band + arrow slits
        for (int x = 6; x <= 97; x += 4) { c.set(x, 4, 3, IRON_BARS); c.set(x, 3, 3, AIR); c.set(x, 4, 84, IRON_BARS); }
        for (int z = 6; z <= 81; z += 4) { c.set(3, 4, z, IRON_BARS); c.set(100, 4, z, IRON_BARS); }
        // corner towers 7x7 to y=13 with onion caps
        int[][] corners = {{0, 0}, {97, 0}, {0, 81}, {97, 81}};
        for (int[] cr : corners) {
            int x1 = cr[0], z1 = cr[1], x2 = x1 + 6, z2 = z1 + 6;
            c.room(x1, 0, z1, x2, 12, z2, SMOOTH_SANDSTONE);
            c.walls(x1, 4, z1, x2, 4, z2, CUT_SANDSTONE);
            c.walls(x1, 11, z1, x2, 11, z2, CUT_SANDSTONE);
            c.fill(x1 + 1, 12, z1 + 1, x2 - 1, 12, z2 - 1, SMOOTH_SANDSTONE);
            for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) if ((x == x1 || x == x2 || z == z1 || z == z2) && (x + z) % 2 == 0) c.set(x, 13, z, SANDSTONE_WALL);
            // slits + door onto the wall walkway
            int cx = x1 + 3, cz = z1 + 3;
            for (Direction d : new Direction[]{N, E, S, W}) {
                int wx = cx + d.getStepX() * 3, wz = cz + d.getStepZ() * 3;
                c.set(wx, 8, wz, IRON_BARS); c.set(wx, 9, wz, IRON_BARS);
            }
            Kit.onion(c, cx, cz, 13, Kit.ONION_3, WHITE_TERRACOTTA, GOLD_BLOCK);
            Kit.finial(c, cx, 21, cz, GOLD_BLOCK, 3);
            c.fill(cx, 1, cz, cx, 11, cz, AIR);
            c.set(cx, 1, cz, LANTERN);
        }
        // wall walkway lanterns
        for (int x = 12; x <= 92; x += 10) { c.set(x, 7, 4, LANTERN); c.set(x, 7, 83, LANTERN); }
        for (int z = 12; z <= 76; z += 10) { c.set(4, 7, z, LANTERN); c.set(99, 7, z, LANTERN); }
    }

    // ------------------------------------------------------------------ the south and north gates
    static void gate(Canvas c) {
        // gate towers beside the south gate
        for (int sx : new int[]{43, 56}) {
            int x1 = sx, x2 = sx + 4, z1 = 79, z2 = 86;
            c.room(x1, 0, z1, x2, 13, z2, SMOOTH_SANDSTONE);
            c.walls(x1, 5, z1, x2, 5, z2, CUT_SANDSTONE);
            c.walls(x1, 12, z1, x2, 12, z2, CUT_SANDSTONE);
            for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) if ((x == x1 || x == x2 || z == z1 || z == z2) && (x + z) % 2 == 0) c.set(x, 14, z, SANDSTONE_WALL);
            Kit.onion(c, (x1 + x2) / 2, 85, 14, new double[]{2.5, 2.5, 2.2, 1.6, 0.9, 0.4}, WHITE_TERRACOTTA, GOLD_BLOCK);
            for (int y = 3; y <= 11; y += 4) { c.set((x1 + x2) / 2, y, z2, IRON_BARS); c.set((x1 + x2) / 2, y + 1, z2, IRON_BARS); }
            c.set(sx + 2, 1, 82, LANTERN);
        }
        // lintel + passage between the towers
        c.fill(48, 1, 79, 55, 12, 86, SMOOTH_SANDSTONE);
        c.fill(48, 1, 79, 55, 9, 86, AIR);
        c.fill(47, 10, 79, 56, 12, 86, SMOOTH_SANDSTONE);
        c.fill(47, 13, 79, 56, 13, 86, CUT_SANDSTONE);
        for (int x = 47; x <= 56; x++) for (int z : new int[]{79, 86}) if (x % 2 == 0) c.set(x, 14, z, SANDSTONE_WALL);
        // arch openings front and back (7 wide, tall)
        for (int z : new int[]{86, 85, 79, 80}) Kit.archway(c, true, 52, z, 1, 7, 9, SMOOTH_SANDSTONE, SMOOTH_SANDSTONE_STAIRS);
        // keep the passage clear of the wall ring
        c.fill(49, 1, 83, 55, 8, 84, AIR);
        // inscription + hanging lanterns inside
        Kit.hangingLantern(c, 51, 8, 82, 1); Kit.hangingLantern(c, 53, 8, 82, 1);
        Kit.sign(c, 52, 11, 87, S, "SANDREACH", "BAZAAR", "Trade in peace");
        for (int x : new int[]{48, 56}) Kit.banner(c, x - (x < 52 ? 1 : -1) * 0 + (x < 52 ? 0 : 0), 8, 87, S, RED_WALL_BANNER);
        // north gate: small arch
        Kit.archway(c, true, 52, 4, 1, 5, 6, SMOOTH_SANDSTONE, SANDSTONE_STAIRS);
        c.fill(50, 7, 3, 54, 7, 4, CUT_SANDSTONE);
        Kit.hangingLantern(c, 52, 5, 4, 1);
    }

    // ------------------------------------------------------------------ central plaza with fountain
    static void plaza(Canvas c) {
        int cx = 52, cz = 44;
        for (int x = cx - 15; x <= cx + 15; x++) for (int z = cz - 15; z <= cz + 15; z++) {
            double d = Canvas.dist(x - cx, z - cz);
            if (d > 14.4) continue;
            int ring = (int) d;
            Block b;
            if (ring >= 13) b = ORANGE_TERRACOTTA;
            else if (ring >= 12) b = WHITE_TERRACOTTA;
            else if (ring >= 10 && ring <= 11) b = ((int) Math.floor(Math.toDegrees(Math.atan2(z - cz, x - cx)) / 22.5) & 1) == 0 ? LIGHT_BLUE_TERRACOTTA : WHITE_TERRACOTTA;
            else if (ring >= 8) b = CUT_SANDSTONE;
            else if (ring >= 6) b = ((x + z) & 1) == 0 ? YELLOW_TERRACOTTA : ORANGE_TERRACOTTA;
            else b = SMOOTH_SANDSTONE;
            c.set(x, 0, z, b);
        }
        for (int k = 0; k < 8; k++) { // spokes
            double a = Math.PI * k / 4;
            for (int r = 6; r <= 12; r++) c.set(cx + (int) Math.round(Math.cos(a) * r), 0, cz + (int) Math.round(Math.sin(a) * r), CHISELED_SANDSTONE);
        }
        // fountain: three stepped basins + water jet
        c.cyl(cx, cz, 5.4, 1, 1, SMOOTH_SANDSTONE);
        c.tube(cx, cz, 5.0, 2, 2, CUT_SANDSTONE);
        c.cyl(cx, cz, 4.0, 2, 2, WATER);
        c.cyl(cx, cz, 4.2, 1, 1, SMOOTH_SANDSTONE);
        c.tube(cx, cz, 2.2, 3, 3, CUT_SANDSTONE);
        c.cyl(cx, cz, 1.6, 3, 3, WATER);
        c.cyl(cx, cz, 2.4, 2, 2, SMOOTH_SANDSTONE);
        for (int y = 3; y <= 5; y++) c.set(cx, y, cz, y == 3 ? CHISELED_SANDSTONE : SANDSTONE_WALL);
        c.set(cx, 6, cz, CHISELED_SANDSTONE);
        c.set(cx, 7, cz, GOLD_BLOCK);
        c.set(cx, 8, cz, LANTERN);
        for (Direction d : new Direction[]{N, E, S, W}) { c.set(cx + d.getStepX(), 4, cz + d.getStepZ(), WATER); }
        // rim lanterns + benches
        for (int k = 0; k < 8; k++) {
            double a = Math.PI * (k + 0.5) / 4;
            int bx = cx + (int) Math.round(Math.cos(a) * 8), bz = cz + (int) Math.round(Math.sin(a) * 8);
            Kit.lampPost(c, bx, 1, bz, 3, SANDSTONE_WALL);
        }
        // palms around
        int[][] pp = {{-11, -11}, {11, -11}, {-11, 11}, {11, 11}};
        for (int i = 0; i < 4; i++) Kit.palm(c, cx + pp[i][0], 1, cz + pp[i][1], 8 + i % 2, i);
        for (int k = 0; k < 8; k += 2) {
            double a = Math.PI * (k + 1) / 4;
            int bx = cx + (int) Math.round(Math.cos(a) * 10), bz = cz + (int) Math.round(Math.sin(a) * 10);
            Direction f = Math.abs(Math.cos(a)) > Math.abs(Math.sin(a)) ? (Math.cos(a) > 0 ? W : E) : (Math.sin(a) > 0 ? N : S);
            Kit.bench(c, bx, 1, bz, SANDSTONE_STAIRS, f, 1);
        }
    }

    // ------------------------------------------------------------------ generic townhouse
    static final Block[] WALLS = {SMOOTH_SANDSTONE, SMOOTH_SANDSTONE, WHITE_TERRACOTTA, SMOOTH_SANDSTONE, YELLOW_TERRACOTTA, SMOOTH_SANDSTONE, LIGHT_GRAY_TERRACOTTA};
    static final Block[] TRIM = {ORANGE_TERRACOTTA, RED_TERRACOTTA, BROWN_TERRACOTTA, LIGHT_BLUE_TERRACOTTA, GREEN_TERRACOTTA};

    /** House with `floors` storeys, flat roof with parapet, arched door facing `door`, windows with shutters, furnished. */
    static void house(Canvas c, int x1, int z1, int x2, int z2, int floors, Direction door, int style) {
        int h = floors * 4;
        Block wall = WALLS[Math.floorMod(style, WALLS.length)], trim = TRIM[Math.floorMod(style / 2, TRIM.length)];
        Block corner = CUT_SANDSTONE;
        c.room(x1, 0, z1, x2, h, z2, wall);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, JUNGLE_PLANKS);
        // corner pillars + floor bands
        for (int y = 1; y <= h; y++) for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.set(k[0], y, k[1], corner);
        for (int f = 1; f <= floors; f++) c.walls(x1, f * 4, z1, x2, f * 4, z2, f == floors ? CUT_SANDSTONE : trim);
        // intermediate floors
        for (int f = 1; f < floors; f++) c.fill(x1 + 1, f * 4, z1 + 1, x2 - 1, f * 4, z2 - 1, DARK_OAK_PLANKS);
        // roof
        Kit.flatRoof(c, x1, z1, x2, z2, h, SMOOTH_SANDSTONE, SANDSTONE_WALL, true);
        c.fill(x1 + 1, h, z1 + 1, x2 - 1, h, z2 - 1, SMOOTH_SANDSTONE_SLAB.defaultBlockState().getBlock() == null ? SMOOTH_SANDSTONE : SMOOTH_SANDSTONE);
        // windows
        for (int f = 0; f < floors; f++) {
            int y0 = f * 4;
            for (Direction d : new Direction[]{N, S, E, W}) {
                boolean alongX = d.getAxis() == Direction.Axis.Z;
                int a1 = alongX ? x1 : z1, a2 = alongX ? x2 : z2;
                int wz = d == N ? z1 : d == S ? z2 : -1, wx = d == W ? x1 : d == E ? x2 : -1;
                for (int a = a1 + 2; a <= a2 - 2; a += 3) {
                    int px = alongX ? a : wx, pz = alongX ? wz : a;
                    boolean isDoor = d == door && f == 0 && Math.abs(a - (a1 + a2) / 2) <= 1;
                    if (isDoor) continue;
                    if (f == 0 && d == door) { /* keep wall near door */ }
                    c.set(px, y0 + 2, pz, GLASS_PANE); c.set(px, y0 + 3, pz, GLASS_PANE);
                    c.set(px, y0 + 1, pz, f == 0 ? trim : trim);
                    // shutters
                    int ox = alongX ? 1 : 0, oz = alongX ? 0 : 1;
                    int ex = px + d.getStepX(), ez = pz + d.getStepZ();
                    for (int sgn = -1; sgn <= 1; sgn += 2) for (int y = y0 + 2; y <= y0 + 3; y++)
                        c.trapdoor(ex + ox * sgn, y, ez + oz * sgn, JUNGLE_TRAPDOOR, d, false, true);
                }
            }
        }
        // door
        int dx = door.getAxis() == Direction.Axis.Z ? (x1 + x2) / 2 : (door == E ? x2 : x1);
        int dz = door.getAxis() == Direction.Axis.Z ? (door == S ? z2 : z1) : (z1 + z2) / 2;
        boolean alongX = door.getAxis() == Direction.Axis.Z;
        Kit.archway(c, alongX, dx, dz, 1, 3, 4, CUT_SANDSTONE, SANDSTONE_STAIRS);
        c.set(dx, 3, dz, GLASS_PANE);
        Kit.door(c, dx, 1, dz, JUNGLE_DOOR, door);
        // steps + step slab + lantern by the door
        int fx = dx + door.getStepX(), fz = dz + door.getStepZ();
        c.set(fx, 0, fz, CUT_SANDSTONE);
        c.set(dx + (alongX ? 2 : 0) + door.getStepX(), 3, dz + (alongX ? 0 : 2) + door.getStepZ(), LANTERN);
        // rooftop details
        double r = c.rnd(x1, 3, z1);
        int cx = (x1 + x2) / 2, cz = (z1 + z2) / 2;
        if (r < 0.28 && x2 - x1 >= 6 && z2 - z1 >= 6) {
            Kit.onion(c, cx, cz, h + 1, Kit.ONION_3, WHITE_TERRACOTTA, GOLD_BLOCK);
            Kit.finial(c, cx, h + 9, cz, GOLD_BLOCK, 2);
        } else if (r < 0.5) { // pergola with striped cloth
            for (int x : new int[]{x1 + 1, x2 - 1}) for (int z : new int[]{z1 + 1, z2 - 1}) for (int y = 1; y <= 3; y++) c.set(x, h + y, z, JUNGLE_FENCE);
            Kit.canopy(c, x1 + 1, z1 + 1, x2 - 1, z2 - 1, h + 4, r < 0.39 ? Kit.CLOTH_WARM : Kit.CLOTH_BLUE, true, 0);
        } else if (r < 0.7) { // water tank + laundry
            Kit.cauldron(c, x1 + 2, h + 1, z1 + 2, true);
            for (int x = x1 + 2; x <= x2 - 2; x++) c.set(x, h + 2, z2 - 1, Kit.CLOTH_WARM[x % 4]);
            c.set(x1 + 2, h + 1, z2 - 1, JUNGLE_FENCE); c.set(x2 - 2, h + 1, z2 - 1, JUNGLE_FENCE);
            c.set(x1 + 2, h + 2, z2 - 1, JUNGLE_FENCE); c.set(x2 - 2, h + 2, z2 - 1, JUNGLE_FENCE);
            for (int x = x1 + 3; x <= x2 - 3; x++) { c.set(x, h + 2, z2 - 1, x % 2 == 0 ? Kit.CLOTH_BLUE[(x + 1) % 4] : JUNGLE_FENCE); c.set(x, h + 1, z2 - 1, x % 2 == 0 ? Kit.CLOTH_GOLD[x % 4] : AIR); }
        } else { // potted plants on the parapet
            c.set(x1 + 2, h + 1, z1 + 1, POTTED_CACTUS); c.set(x2 - 2, h + 1, z2 - 1, POTTED_DEAD_BUSH);
        }
        furnish(c, x1, z1, x2, z2, floors, door, style);
    }

    static void furnish(Canvas c, int x1, int z1, int x2, int z2, int floors, Direction door, int style) {
        int ix1 = x1 + 1, iz1 = z1 + 1, ix2 = x2 - 1, iz2 = z2 - 1;
        // ground floor: carpet + table, chairs, barrels, shelves
        c.fill(ix1 + 1, 1, iz1 + 1, ix2 - 1, 1, iz2 - 1, (style & 1) == 0 ? RED_CARPET : BLUE_CARPET);
        int cx = (ix1 + ix2) / 2, cz = (iz1 + iz2) / 2;
        Kit.table(c, cx, 1, cz, JUNGLE_FENCE, JUNGLE_PRESSURE_PLATE);
        Kit.chair(c, cx - 1, 1, cz, JUNGLE_STAIRS, E); Kit.chair(c, cx + 1, 1, cz, JUNGLE_STAIRS, W);
        Kit.hangingLantern(c, cx, 3, cz, 0);
        Kit.barrel(c, ix1, 1, iz1); Kit.barrel(c, ix1, 2, iz1);
        c.set(ix2, 1, iz1, BOOKSHELF); c.set(ix2, 2, iz1, BOOKSHELF);
        Kit.chest(c, ix1, 1, iz2, E);
        c.set(ix2, 1, iz2, POTTED_CACTUS);
        if (floors > 1) { // ladder up the back wall
            Direction back = door.getOpposite();
            int lx = door.getAxis() == Direction.Axis.Z ? ix2 : (door == E ? ix1 : ix2);
            int lz = door.getAxis() == Direction.Axis.Z ? (door == S ? iz1 : iz2) : iz2;
            for (int f = 1; f < floors; f++) c.set(lx, f * 4, lz, AIR);
            int wallX = lx, wallZ = lz, lf = 0;
            Direction ldir = door.getAxis() == Direction.Axis.Z ? (door == S ? S : N) : (door == E ? E : W);
            // ladder attached to the wall behind the cell: facing = direction away from the wall
            Direction away = door.getAxis() == Direction.Axis.Z ? (door == S ? S : N).getOpposite() : (door == E ? W : E);
            // the ladder cell sits at the far wall (opposite the door); the wall is in direction 'back'
            int bx = door.getAxis() == Direction.Axis.Z ? ix2 : (door == E ? ix1 : ix2 - (ix2 - ix1));
            // simple robust version: put the ladder at the interior corner nearest the far side and face it to the room
            int fx = door.getAxis() == Direction.Axis.Z ? ix2 : (door == E ? ix1 : ix2);
            int fz = door.getAxis() == Direction.Axis.Z ? (door == S ? iz1 : iz2) : iz2;
            Direction face = door.getAxis() == Direction.Axis.Z ? (door == S ? S : N) : (door == E ? E : W);
            for (int y = 1; y < floors * 4; y++) c.set(fx, y, fz, LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, face.getOpposite() == door ? face : face));
        }
        for (int f = 1; f < floors; f++) { // upper rooms: bed + chest + lantern
            int y = f * 4 + 1;
            Kit.bed(c, ix1 + 1, y, iz1 + 1, S, (style & 1) == 0 ? RED_BED : BLUE_BED);
            Kit.chest(c, ix2, y, iz2, W);
            c.set(cx, y, cz, (style & 2) == 0 ? RED_CARPET : GREEN_CARPET);
            Kit.hangingLantern(c, cx, y + 2, cz, 0);
        }
    }

    // ------------------------------------------------------------------ north-west quarter: alley, houses, caravanserai
    static void quarterNW(Canvas c) {
        // row of houses along the alley's north side (door faces south onto the alley)
        int[][] row = {{6, 6, 15, 13, 2, 0}, {16, 6, 25, 13, 3, 3}, {26, 6, 35, 13, 2, 4}, {36, 6, 45, 13, 2, 7}};
        for (int[] r : row) house(c, r[0], r[1], r[2], r[3], r[4], S, r[5]);
        // alley floor: dark packed mud + dim lantern light
        c.fill(6, 0, 14, 45, 0, 18, PACKED_MUD);
        for (int x = 6; x <= 45; x++) for (int z = 14; z <= 18; z++) if (c.rnd(x, 1, z) < 0.25) c.set(x, 0, z, MUD_BRICKS);
        // overhead beams + dark cloth at intervals
        for (int x = 8; x <= 44; x += 4) {
            for (int z = 14; z <= 18; z++) c.set(x, 6, z, STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z));
            if ((x / 4) % 2 == 0) for (int xx = x + 1; xx <= x + 3; xx++) for (int z = 14; z <= 18; z++) c.set(xx, 6, z, (xx + z) % 3 == 0 ? BROWN_WOOL : BLACK_WOOL);
            Kit.hangingLantern(c, x + 2, 5, 16, 0);
        }
        for (int x = 7; x <= 45; x += 6) c.set(x, 1, 18, BARREL.defaultBlockState());
        // alley south side: caravanserai
        caravanserai(c, 6, 19, 30, 37);
        house(c, 33, 19, 41, 27, 3, S, 1);
        house(c, 33, 29, 41, 37, 2, S, 5);
        // arms dealer court at the alley's west end
        armsCourt(c);
    }

    static void armsCourt(Canvas c) {
        // a little walled yard x 6..16, z 14..18 widened: the alley ends in a dim court
        c.fill(6, 0, 14, 17, 0, 18, MUD_BRICKS);
        c.fillPick(6, 0, 14, 17, 0, 18, MUD_BRICKS, PACKED_MUD, COBBLESTONE, PACKED_MUD);
        // camo netting overhead
        for (int x = 6; x <= 17; x++) for (int z = 14; z <= 18; z++) if ((x * 7 + z * 3) % 4 != 0) c.set(x, 6, z, (x + z) % 3 == 0 ? GREEN_WOOL : (x + z) % 3 == 1 ? BROWN_WOOL : OLIVE_ish());
        for (int x : new int[]{6, 17}) for (int z : new int[]{14, 18}) for (int y = 1; y <= 5; y++) c.set(x, y, z, DARK_OAK_FENCE);
        // sandbag wall + crates + TNT
        for (int x = 7; x <= 10; x++) { c.set(x, 1, 14, SANDSTONE_SLAB.defaultBlockState()); c.set(x, 2, 14, SANDSTONE_SLAB.defaultBlockState()); }
        for (int x = 7; x <= 16; x++) c.slab(x, 1, 18, x % 2 == 0 ? SMOOTH_SANDSTONE_SLAB : SANDSTONE_SLAB, false);
        // dealer's table: iron-bar cage display
        for (int x = 9; x <= 14; x++) { c.set(x, 1, 16, DARK_OAK_PLANKS); }
        c.set(9, 2, 16, DISPENSER.defaultBlockState().setValue(net.minecraft.world.level.block.DispenserBlock.FACING, S));
        c.set(10, 2, 16, TARGET); c.set(11, 2, 16, IRON_BARS); c.set(12, 2, 16, IRON_BARS); c.set(13, 2, 16, TNT); c.set(14, 2, 16, COAL_BLOCK);
        c.set(12, 3, 16, CHAIN); c.set(11, 3, 16, IRON_BARS); c.set(12, 4, 16, CHAIN);
        Kit.crateStack(c, 15, 1, 15, 3, CHEST);
        c.set(16, 1, 15, TNT); c.set(16, 2, 15, TNT); c.set(16, 1, 16, TNT); c.set(8, 1, 15, BARREL.defaultBlockState()); c.set(7, 1, 16, BARREL.defaultBlockState());
        c.set(7, 1, 15, CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, E));
        Kit.hangingLantern(c, 11, 5, 15, 0); Kit.hangingLantern(c, 8, 5, 17, 0);
        c.set(13, 5, 17, REDSTONE_LAMP.defaultBlockState().setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
        Kit.sign(c, 12, 3, 17, N, "SCORPION'S DEN", "No names.", "Cash only.");
        // red light over the entrance
        c.set(18, 4, 16, REDSTONE_LAMP.defaultBlockState().setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
        c.set(18, 5, 16, RED_STAINED_GLASS);
        // the dealer stands behind the table
        c.regBlock(8, 1, 16, "indcomplex:fence_desk", E); // heists: the Scorpion's Den buys stolen goods
    }
    static Block OLIVE_ish() { return GREEN_TERRACOTTA; }

    /** Courtyard inn: ring of rooms, arcaded inner gallery, fountain, palms, hay and troughs. */
    static void caravanserai(Canvas c, int x1, int z1, int x2, int z2) {
        int h = 8;
        c.room(x1, 0, z1, x2, h, z2, SMOOTH_SANDSTONE);
        c.fill(x1 + 1, 1, z1 + 1, x2 - 1, h - 1, z2 - 1, AIR);
        // courtyard cut-out and mosaic floor
        int cx1 = x1 + 5, cx2 = x2 - 5, cz1 = z1 + 5, cz2 = z2 - 5;
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, SMOOTH_SANDSTONE);
        c.fillPick(cx1, 0, cz1, cx2, 0, cz2, CUT_SANDSTONE, SMOOTH_SANDSTONE, ORANGE_TERRACOTTA, WHITE_TERRACOTTA);
        // room floor (second storey) as a ring
        for (int x = x1 + 1; x <= x2 - 1; x++) for (int z = z1 + 1; z <= z2 - 1; z++) {
            boolean inCourt = x >= cx1 && x <= cx2 && z >= cz1 && z <= cz2;
            if (!inCourt) { c.set(x, 4, z, DARK_OAK_PLANKS); c.set(x, 8, z, SMOOTH_SANDSTONE); }
            else c.set(x, 8, z, AIR);
        }
        // arcade around the courtyard (pillars every 3 with arches), second storey railing
        for (int x = cx1 - 1; x <= cx2 + 1; x++) for (int z = cz1 - 1; z <= cz2 + 1; z++) {
            boolean edge = x == cx1 - 1 || x == cx2 + 1 || z == cz1 - 1 || z == cz2 + 1;
            if (!edge) continue;
            boolean pillar = ((x - cx1) % 3 == 0 && (z == cz1 - 1 || z == cz2 + 1)) || ((z - cz1) % 3 == 0 && (x == cx1 - 1 || x == cx2 + 1)) || (x == cx1 - 1 || x == cx2 + 1) && (z == cz1 - 1 || z == cz2 + 1);
            for (int y = 1; y <= 3; y++) c.set(x, y, z, pillar ? CUT_SANDSTONE : AIR);
            if (!pillar) { c.set(x, 3, z, Blocks.AIR); c.stair(x, 3, z, SANDSTONE_STAIRS, (z == cz1 - 1) ? S : (z == cz2 + 1) ? N : (x == cx1 - 1) ? E : W, true); }
            // second storey: balustrade
            c.set(x, 5, z, pillar ? CUT_SANDSTONE : JUNGLE_FENCE);
            if (pillar) { c.set(x, 6, z, CUT_SANDSTONE); c.set(x, 7, z, CUT_SANDSTONE); }
            c.set(x, 4, z, DARK_OAK_PLANKS);
        }
        // fountain + palms + hay
        Kit.fountain(c, (cx1 + cx2) / 2, (cz1 + cz2) / 2, 2, SMOOTH_SANDSTONE, null, CUT_SANDSTONE, WATER);
        Kit.palm(c, cx1 + 1, 1, cz1 + 1, 7, 0); Kit.palm(c, cx2 - 1, 1, cz2 - 1, 7, 2);
        for (int z = cz1 + 1; z <= cz2 - 1; z += 3) { c.set(cx2 - 1, 1, z, HAY_BLOCK); c.set(cx2 - 1, 2, z, z % 2 == 0 ? HAY_BLOCK : AIR); }
        // ring rooms: partitions with doors onto the arcade, beds
        for (int r = 0; r < 2; r++) {
            int y = r * 4 + 1;
            for (int z = z1 + 2; z <= z2 - 2; z += 4) { // west and east room dividers
                if (z < cz1 - 1 || z > cz2 + 1) continue;
                for (int dx : new int[]{x1 + 1, cx2 + 2}) { c.fill(dx, y, z, dx + 3, y + 2, z, SMOOTH_SANDSTONE); }
            }
            Kit.bed(c, x1 + 1, y, cz1 + 1, E, RED_BED); Kit.bed(c, x2 - 2, y, cz1 + 1, E, BLUE_BED);
            Kit.chest(c, x1 + 1, y, cz2 - 1, E); Kit.chest(c, x2 - 1, y, cz2 - 1, W);
            Kit.hangingLantern(c, x1 + 3, y + 2, cz1 + 2, 0); Kit.hangingLantern(c, x2 - 3, y + 2, cz1 + 2, 0);
        }
        Kit.archway(c, true, (x1 + x2) / 2, z2, 1, 5, 6, CUT_SANDSTONE, SANDSTONE_STAIRS);
        Kit.archway(c, true, (x1 + x2) / 2, z1, 1, 3, 5, CUT_SANDSTONE, SANDSTONE_STAIRS);
        Kit.hangingLantern(c, (x1 + x2) / 2, 6, z2 - 1, 0);
        Kit.flatRoof(c, x1, z1, x2, z2, 8, SMOOTH_SANDSTONE, SANDSTONE_WALL, true);
        c.fill(cx1 - 1, 8, cz1 - 1, cx2 + 1, 8, cz2 + 1, AIR);
        // clear inner roof edges inside the court
        for (int x = cx1 - 1; x <= cx2 + 1; x++) for (int z = cz1 - 1; z <= cz2 + 1; z++) { boolean e = x == cx1 - 1 || x == cx2 + 1 || z == cz1 - 1 || z == cz2 + 1; if (e) c.set(x, 8, z, SMOOTH_SANDSTONE); else c.set(x, 8, z, AIR); }
        // small domes on the roof corners
        for (int[] k : new int[][]{{x1 + 2, z1 + 2}, {x2 - 2, z1 + 2}, {x1 + 2, z2 - 2}, {x2 - 2, z2 - 2}}) { Kit.onion(c, k[0], k[1], 9, new double[]{1.9, 2.0, 1.6, 1.0, 0.4}, WHITE_TERRACOTTA, GOLD_BLOCK); }
        Kit.sign(c, (x1 + x2) / 2 + 2, 3, z2 + 1, S, "CARAVANSERAI", "Rooms & stables");
    }

    // ------------------------------------------------------------------ north-east: grand hall + minaret + houses
    static void quarterNE(Canvas c) {
        int cx = 74, cz = 20;
        // hall body
        int x1 = 63, x2 = 85, z1 = 9, z2 = 31;
        c.room(x1, 0, z1, x2, 11, z2, SMOOTH_SANDSTONE);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, SMOOTH_SANDSTONE);
        c.fillPick(x1 + 2, 0, z1 + 2, x2 - 2, 0, z2 - 2, RED_TERRACOTTA, ORANGE_TERRACOTTA, SMOOTH_SANDSTONE, SMOOTH_SANDSTONE);
        for (int y : new int[]{4, 8}) c.walls(x1, y, z1, x2, y, z2, CUT_SANDSTONE);
        c.walls(x1, 11, z1, x2, 11, z2, CUT_SANDSTONE);
        // tall arched windows with coloured glass on all sides
        for (int k = x1 + 3; k <= x2 - 3; k += 4) for (int z : new int[]{z1, z2}) { winArch(c, true, k, z); }
        for (int k = z1 + 3; k <= z2 - 3; k += 4) for (int x : new int[]{x1, x2}) { winArch(c, false, x, k); }
        // dome drum + dome
        c.cyl(cx, cz, 10.5, 12, 12, SMOOTH_SANDSTONE);
        c.tube(cx, cz, 10.0, 13, 17, WHITE_TERRACOTTA);
        for (int k = 0; k < 12; k++) { double a = Math.PI * 2 * k / 12; int wx = cx + (int) Math.round(Math.cos(a) * 10), wz = cz + (int) Math.round(Math.sin(a) * 10); c.set(wx, 14, wz, LIGHT_BLUE_STAINED_GLASS); c.set(wx, 15, wz, LIGHT_BLUE_STAINED_GLASS); }
        c.tube(cx, cz, 10.0, 18, 18, CUT_SANDSTONE);
        double[] dome = new double[16];
        for (int i = 0; i < dome.length; i++) dome[i] = Math.sqrt(Math.max(0, 10.5 * 10.5 - (i * 10.5 / 12.0) * (i * 10.5 / 12.0)));
        for (int i = 0; i < 13; i++) { double r = 10.2 * Math.sqrt(1 - Math.pow(i / 12.0, 2)); if (r < 0.4) { c.set(cx, 19 + i, cz, GOLD_BLOCK); break; } c.tube(cx, cz, r, 19 + i, 19 + i, i % 4 == 3 ? LIGHT_BLUE_TERRACOTTA : WHITE_TERRACOTTA); if (i > 0) { /* fill ring gaps */ double r2 = 10.2 * Math.sqrt(1 - Math.pow((i + 1) / 12.0, 2)); if (r2 < r - 1.0) c.cyl(cx, cz, r, 19 + i, 19 + i, i % 4 == 3 ? LIGHT_BLUE_TERRACOTTA : WHITE_TERRACOTTA); } }
        c.fill(cx - 9, 12, cz - 9, cx + 9, 12, cz + 9, AIR);
        c.cyl(cx, cz, 9.6, 12, 12, AIR);
        c.cyl(cx, cz, 9.6, 12, 12, AIR);
        Kit.finial(c, cx, 31, cz, GOLD_BLOCK, 4);
        c.fill(cx, 12, cz, cx, 30, cz, AIR);
        // gold finial properly: ball at top
        Kit.finial(c, cx, 31, cz, GOLD_BLOCK, 4);
        // small corner domes
        for (int[] k : new int[][]{{x1 + 3, z1 + 3}, {x2 - 3, z1 + 3}, {x1 + 3, z2 - 3}, {x2 - 3, z2 - 3}}) {
            Kit.onion(c, k[0], k[1], 12, Kit.ONION_3, WHITE_TERRACOTTA, GOLD_BLOCK);
            Kit.finial(c, k[0], 20, k[1], GOLD_BLOCK, 2);
        }
        // roof deck outside the drum is parapet
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) if ((x == x1 || x == x2 || z == z1 || z == z2) && (x + z) % 2 == 0) c.set(x, 12, z, SANDSTONE_WALL);
        // interior: carpet, pillars, lanterns
        c.fill(x1 + 1, 1, z1 + 1, x2 - 1, 10, z2 - 1, AIR);
        c.cyl(cx, cz, 9.8, 12, 12, AIR);
        for (int x = x1 + 3; x <= x2 - 3; x += 6) for (int z = z1 + 3; z <= z2 - 3; z += 6) { for (int y = 1; y <= 10; y++) c.set(x, y, z, y == 1 || y == 10 ? CUT_SANDSTONE : y == 9 ? CHISELED_SANDSTONE : SMOOTH_SANDSTONE); }
        for (int x = x1 + 2; x <= x2 - 2; x++) for (int z = z1 + 2; z <= z2 - 2; z++) {
            double d = Canvas.dist(x - cx, z - cz);
            if (d < 8.5) c.set(x, 1, z, ((int) d % 2 == 0) ? RED_CARPET : ((int) d % 3 == 0 ? YELLOW_CARPET : BLUE_CARPET));
        }
        c.cyl(cx, cz, 6.0, 11, 11, AIR); // open to the dome
        c.cyl(cx, cz, 9.4, 11, 11, AIR);
        for (int k = 0; k < 6; k++) { double a = Math.PI * 2 * k / 6; Kit.hangingLantern(c, cx + (int) Math.round(Math.cos(a) * 5), 12, cz + (int) Math.round(Math.sin(a) * 5), 0); }
        for (int k = 0; k < 6; k++) { double a = Math.PI * 2 * k / 6; c.set(cx + (int) Math.round(Math.cos(a) * 5), 13, cz + (int) Math.round(Math.sin(a) * 5), CHAIN); c.set(cx + (int) Math.round(Math.cos(a) * 5), 14, cz + (int) Math.round(Math.sin(a) * 5), CHAIN); }
        // entrance portico on the west side facing the main street
        for (int z = 17; z <= 23; z++) for (int y = 1; y <= 7; y++) for (int x = x1 - 4; x <= x1; x++) c.set(x, y, z, AIR);
        Kit.archway(c, false, x1, 20, 1, 7, 8, CUT_SANDSTONE, SANDSTONE_STAIRS);
        for (int z : new int[]{16, 24}) for (int y = 1; y <= 9; y++) { c.set(x1 - 4, y, z, y >= 8 ? CHISELED_SANDSTONE : SANDSTONE_WALL); }
        for (int z : new int[]{16, 24}) { c.set(x1 - 4, 10, z, CUT_SANDSTONE); c.set(x1 - 4, 11, z, GOLD_BLOCK); }
        c.fill(x1 - 4, 10, 16, x1 - 4, 10, 24, CUT_SANDSTONE);
        for (int z = 17; z <= 23; z += 2) Kit.hangingLantern(c, x1 - 2, 8, z, 1);
        c.fill(x1 - 4, 0, 16, x1, 0, 24, SMOOTH_SANDSTONE);
        for (int z = 16; z <= 24; z++) for (int x = x1 - 4; x <= x1 - 1; x++) c.set(x, 0, z, (x + z) % 2 == 0 ? RED_TERRACOTTA : WHITE_TERRACOTTA);
        Kit.sign(c, x1 - 1, 9, 19, W, "THE MERCHANTS' HALL");
        // minaret
        minaret(c, 91, 12);
        // houses east of the hall
        house(c, 88, 18, 98, 26, 3, W, 2);
        house(c, 88, 28, 98, 36, 2, W, 3);
        house(c, 63, 33, 72, 37, 2, S, 6);
        house(c, 74, 33, 85, 37, 2, S, 1);
        // courtyard between hall and houses: palms and a pool
        for (int x = 86; x <= 87; x++) for (int z = 9; z <= 36; z++) c.set(x, 0, z, CUT_SANDSTONE);
    }
    static void winArch(Canvas c, boolean alongX, int k, int w) {
        for (int y = 3; y <= 8; y++) for (int d = -1; d <= 1; d++) {
            int x = alongX ? k + d : w, z = alongX ? w : k + d;
            if (y == 8 && d != 0) { continue; }
            c.set(x, y, z, (y + d) % 2 == 0 ? LIGHT_BLUE_STAINED_GLASS : ((y % 3 == 0) ? ORANGE_STAINED_GLASS : LIGHT_BLUE_STAINED_GLASS));
        }
        for (int d : new int[]{-1, 1}) { int x = alongX ? k + d : w, z = alongX ? w : k + d; c.set(x, 8, z, SANDSTONE_STAIRS.defaultBlockState()); }
    }

    static void minaret(Canvas c, int cx, int cz) {
        // 5x5 base to 20, then 3x3 shaft to 30, two balconies, onion cap
        c.room(cx - 2, 0, cz - 2, cx + 2, 19, cz + 2, SMOOTH_SANDSTONE);
        for (int y : new int[]{4, 9, 14, 19}) c.walls(cx - 2, y, cz - 2, cx + 2, y, cz + 2, y == 19 ? CHISELED_SANDSTONE : CUT_SANDSTONE);
        for (int y = 1; y <= 19; y++) for (int[] k : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) c.set(cx + k[0], y, cz + k[1], CUT_SANDSTONE);
        // balcony ring at y=19
        c.fill(cx - 3, 20, cz - 3, cx + 3, 20, cz + 3, SMOOTH_SANDSTONE);
        c.walls(cx - 3, 21, cz - 3, cx + 3, 21, cz + 3, SANDSTONE_WALL);
        c.fill(cx - 1, 20, cz - 1, cx + 1, 20, cz + 1, AIR);
        // shaft
        for (int y = 21; y <= 30; y++) { c.walls(cx - 1, y, cz - 1, cx + 1, y, cz + 1, y % 5 == 0 ? CUT_SANDSTONE : SMOOTH_SANDSTONE); }
        for (int y : new int[]{24, 27}) for (Direction d : new Direction[]{N, E, S, W}) c.set(cx + d.getStepX(), y, cz + d.getStepZ(), IRON_BARS);
        c.fill(cx - 2, 31, cz - 2, cx + 2, 31, cz + 2, CUT_SANDSTONE);
        c.walls(cx - 2, 32, cz - 2, cx + 2, 32, cz + 2, SANDSTONE_WALL);
        c.fill(cx, 20, cz, cx, 31, cz, AIR);
        // open lookout room with pillars + cap
        for (int[] k : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) for (int y = 32; y <= 35; y++) c.set(cx + k[0], y, cz + k[1], y == 32 ? SMOOTH_SANDSTONE : SANDSTONE_WALL);
        c.fill(cx - 2, 36, cz - 2, cx + 2, 36, cz + 2, CUT_SANDSTONE);
        Kit.onion(c, cx, cz, 37, new double[]{2.6, 2.7, 2.3, 1.7, 1.0, 0.5}, WHITE_TERRACOTTA, GOLD_BLOCK);
        c.set(cx, 43, cz, GOLD_BLOCK);
        c.set(cx, 44, cz, LIGHTNING_ROD);
        c.set(cx, 33, cz, LANTERN);
        // door + ladder inside
        Kit.archway(c, true, cx, cz + 2, 1, 3, 4, CUT_SANDSTONE, SANDSTONE_STAIRS);
        Kit.door(c, cx, 1, cz + 2, JUNGLE_DOOR, S);
        c.fill(cx - 1, 1, cz - 1, cx + 1, 19, cz + 1, AIR);
        for (int y = 1; y <= 35; y++) c.set(cx, y, cz - 1, LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, S));
        c.set(cx, 20, cz - 1, AIR); c.set(cx, 31, cz - 1, AIR);
        for (int y = 20; y <= 31; y++) c.set(cx, y, cz - 1, y == 20 || y == 31 ? LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, S) : LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, S));
        for (int y = 21; y <= 30; y++) c.set(cx, y, cz, AIR);
    }

    // ------------------------------------------------------------------ south-west: dye works, bathhouse, houses
    static void quarterSW(Canvas c) {
        // dye works courtyard
        int x1 = 6, z1 = 52, x2 = 28, z2 = 72;
        c.fill(x1, 0, z1, x2, 0, z2, SMOOTH_SANDSTONE);
        c.walls(x1, 1, z1, x2, 3, z2, SMOOTH_SANDSTONE);
        c.walls(x1, 4, z1, x2, 4, z2, CUT_SANDSTONE);
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) if ((x == x1 || x == x2 || z == z1 || z == z2) && (x + z) % 2 == 0) c.set(x, 5, z, SANDSTONE_WALL);
        Kit.archway(c, false, x2, 62, 1, 5, 5, CUT_SANDSTONE, SANDSTONE_STAIRS);
        Kit.archway(c, true, 17, z1, 1, 5, 5, CUT_SANDSTONE, SANDSTONE_STAIRS);
        // vats in rows
        Block[] dye = {BLUE_TERRACOTTA, RED_TERRACOTTA, YELLOW_TERRACOTTA, GREEN_TERRACOTTA, PURPLE_TERRACOTTA, ORANGE_TERRACOTTA};
        Block[] wool = {BLUE_WOOL, RED_WOOL, YELLOW_WOOL, GREEN_WOOL, PURPLE_WOOL, ORANGE_WOOL};
        for (int r = 0; r < 3; r++) for (int k = 0; k < 6; k++) {
            int vx = x1 + 3 + k * 3, vz = z1 + 4 + r * 6;
            if (vx > x2 - 2) continue;
            c.fill(vx, 1, vz, vx + 1, 1, vz + 1, dye[(k + r) % 6]);
            c.fill(vx, 1, vz, vx + 1, 1, vz + 1, dye[(k + r) % 6]);
            Kit.cauldron(c, vx, 2, vz, true);
            c.set(vx + 1, 2, vz, dye[(k + r) % 6] == BLUE_TERRACOTTA ? BLUE_CONCRETE : wool[(k + r) % 6]);
            c.set(vx + 1, 2, vz + 1, k % 2 == 0 ? BARREL.defaultBlockState() : AIR.defaultBlockState());
        }
        // cloth lines: posts every 6, wool strips hanging at y 4..6
        for (int z = z1 + 3; z <= z2 - 3; z += 6) {
            for (int x = x1 + 2; x <= x2 - 2; x += 5) for (int y = 1; y <= 7; y++) c.set(x, y, z - 2, JUNGLE_FENCE);
            for (int x = x1 + 2; x <= x2 - 2; x++) { c.set(x, 8, z - 2, JUNGLE_FENCE.defaultBlockState().getBlock() == null ? AIR : JUNGLE_FENCE); }
            for (int x = x1 + 3; x <= x2 - 3; x++) { if ((x - x1) % 5 == 2) continue; int len = 2 + (x % 3); Block w = wool[(x / 2) % 6]; for (int y = 0; y < len; y++) c.set(x, 7 - y, z - 2, w); }
        }
        Kit.palm(c, x1 + 2, 1, z2 - 2, 6, 1);
        house(c, 6, 74, 18, 81, 2, N, 4);
        house(c, 20, 74, 28, 81, 3, N, 2);
        // bathhouse with domes
        bathhouse(c, 31, 52, 44, 72);
        house(c, 31, 74, 44, 81, 2, N, 5);
    }
    static void bathhouse(Canvas c, int x1, int z1, int x2, int z2) {
        c.room(x1, 0, z1, x2, 7, z2, WHITE_TERRACOTTA);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, LIGHT_BLUE_TERRACOTTA);
        c.walls(x1, 4, z1, x2, 4, z2, CYAN_TERRACOTTA);
        c.walls(x1, 7, z1, x2, 7, z2, CUT_SANDSTONE);
        // pool
        c.fill(x1 + 3, 0, z1 + 4, x2 - 3, 0, z2 - 4, WATER);
        c.fill(x1 + 3, -1, z1 + 4, x2 - 3, -1, z2 - 4, LIGHT_BLUE_TERRACOTTA);
        for (int x = x1 + 3; x <= x2 - 3; x++) for (int z = z1 + 4; z <= z2 - 4; z++) c.set(x, 0, z, WATER);
        for (int x = x1 + 2; x <= x2 - 2; x++) for (int z : new int[]{z1 + 3, z2 - 3}) c.set(x, 1, z, x % 3 == 0 ? CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.CANDLES, 3).setValue(net.minecraft.world.level.block.CandleBlock.LIT, true).getBlock() : AIR);
        // roof with two domes
        c.fill(x1 + 1, 8, z1 + 1, x2 - 1, 8, z2 - 1, AIR);
        c.fill(x1, 8, z1, x2, 8, z2, AIR);
        int dx1 = x1 + (x2 - x1) / 3, dx2 = x1 + 2 * (x2 - x1) / 3;
        c.fill(x1 + 1, 7, z1 + 1, x2 - 1, 7, z2 - 1, WHITE_TERRACOTTA);
        int mz = (z1 + z2) / 2;
        for (int[] k : new int[][]{{(x1 + x2) / 2, z1 + 8}, {(x1 + x2) / 2, z2 - 8}}) {
            c.cyl(k[0], k[1], 4.5, 7, 7, AIR);
            Kit.onion(c, k[0], k[1], 8, new double[]{4.6, 5.0, 4.8, 4.2, 3.4, 2.4, 1.4, 0.6}, WHITE_TERRACOTTA, GOLD_BLOCK);
            for (int i = 0; i < 8; i++) { double a = Math.PI * i / 4; c.set(k[0] + (int) Math.round(Math.cos(a) * 4.5), 9, k[1] + (int) Math.round(Math.sin(a) * 4.5), CYAN_STAINED_GLASS); }
            c.cyl(k[0], k[1], 3.5, 8, 8, AIR);
        }
        Kit.archway(c, false, x1, 62, 1, 3, 4, CUT_SANDSTONE, SANDSTONE_STAIRS);
        Kit.door(c, x1, 1, 62, JUNGLE_DOOR, W);
        Kit.sign(c, x1 - 1, 3, 62, W, "BATHHOUSE", "Hot water");
    }

    // ------------------------------------------------------------------ south-east: smithy, stables, houses
    static void quarterSE(Canvas c) {
        int x1 = 62, z1 = 52, x2 = 84, z2 = 66;
        c.fill(x1, 0, z1, x2, 0, z2, SMOOTH_STONE);
        c.fillPick(x1, 0, z1, x2, 0, z2, SMOOTH_STONE, STONE_BRICKS, POLISHED_ANDESITE, SMOOTH_STONE);
        c.walls(x1, 1, z1, x2, 8, z2, SMOOTH_SANDSTONE);
        c.fill(x1 + 1, 1, z1 + 1, x2 - 1, 7, z2 - 1, AIR);
        c.fill(x1 + 1, 8, z1 + 1, x2 - 1, 8, z2 - 1, DARK_OAK_PLANKS);
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) if ((x == x1 || x == x2 || z == z1 || z == z2)) { c.set(x, 4, z, CUT_SANDSTONE); c.set(x, 9, z, (x + z) % 2 == 0 ? SANDSTONE_WALL : AIR); }
        c.walls(x1, 8, z1, x2, 8, z2, CUT_SANDSTONE);
        // open the north side with square pillars
        for (int x = x1 + 1; x <= x2 - 1; x++) for (int y = 1; y <= 7; y++) c.set(x, y, z1, (x - x1) % 5 == 0 ? CUT_SANDSTONE : AIR);
        for (int x = x1 + 1; x <= x2 - 1; x++) { c.set(x, 6, z1, CUT_SANDSTONE); c.set(x, 7, z1, SMOOTH_SANDSTONE); if ((x - x1) % 5 != 0) c.stair(x, 5, z1, SANDSTONE_STAIRS, S, true); }
        // furnaces, anvils, grinders along the walls
        for (int x = x1 + 3; x <= x2 - 3; x += 4) {
            c.set(x, 1, z2 - 1, BLAST_FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.BlastFurnaceBlock.FACING, N));
            c.set(x, 2, z2 - 1, BLAST_FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.BlastFurnaceBlock.FACING, N));
            for (int y = 3; y <= 9; y++) c.set(x, y, z2 - 1, y < 8 ? BRICKS : AIR);
            c.set(x, 10, z2 - 1, CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.CampfireBlock.SIGNAL_FIRE, true));
            c.set(x, 1, z2 - 3, ANVIL.defaultBlockState().setValue(net.minecraft.world.level.block.AnvilBlock.FACING, E));
            c.set(x + 1, 1, z2 - 3, IRON_BLOCK);
            c.set(x + 2, 1, z2 - 3, x % 8 == 3 ? GRINDSTONE.defaultBlockState().setValue(net.minecraft.world.level.block.GrindstoneBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR) : SMITHING_TABLE.defaultBlockState());
        }
        c.set(x1 + 1, 1, z1 + 6, LAVA_CAULDRON); c.set(x1 + 1, 1, z1 + 8, WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3));
        // ingot racks
        for (int z = z1 + 3; z <= z1 + 9; z += 2) { c.set(x2 - 1, 1, z, IRON_BLOCK); c.set(x2 - 1, 2, z, COPPER_BLOCK); c.set(x2 - 1, 3, z, z % 4 == 3 ? GOLD_BLOCK : IRON_BLOCK); }
        for (int x = x1 + 2; x <= x1 + 12; x += 2) { Kit.hangingLantern(c, x, 7, z1 + 5, 0); }
        // smoke-stack chimney glow
        Kit.sign(c, (x1 + x2) / 2, 8, z1 - 1, N, "DUNE METAL TRADERS", "Iron - Copper - Gold");
        // stables
        int sx1 = 88, sz1 = 52, sx2 = 99, sz2 = 70;
        c.fill(sx1, 0, sz1, sx2, 0, sz2, COARSE_DIRT);
        c.fillPick(sx1, 0, sz1, sx2, 0, sz2, COARSE_DIRT, PACKED_MUD, HAY_BLOCK, SAND);
        for (int x = sx1; x <= sx2; x++) for (int z = sz1; z <= sz2; z++) if (x == sx1 || x == sx2 || z == sz1 || z == sz2) { for (int y = 1; y <= 2; y++) c.set(x, y, z, JUNGLE_FENCE); }
        Kit.fenceGate(c, sx1, 1, 60, JUNGLE_FENCE_GATE, E, false);
        c.fill(sx1, 1, 60, sx1, 2, 60, AIR); Kit.fenceGate(c, sx1, 1, 60, JUNGLE_FENCE_GATE, E, false);
        for (int z = sz1 + 2; z <= sz2 - 2; z += 4) { c.fill(sx2 - 3, 1, z, sx2 - 1, 1, z + 1, HAY_BLOCK); c.set(sx2 - 4, 1, z, WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3)); }
        c.fill(sx2 - 4, 4, sz1 + 1, sx2 - 1, 4, sz2 - 1, AIR);
        for (int x = sx2 - 4; x <= sx2 - 1; x++) for (int z = sz1 + 1; z <= sz2 - 1; z++) c.set(x, 5, z, (x + z) % 3 == 0 ? RED_WOOL : (x + z) % 3 == 1 ? WHITE_WOOL : ORANGE_WOOL);
        for (int x : new int[]{sx2 - 4, sx2 - 1}) for (int z = sz1 + 1; z <= sz2 - 1; z += 4) for (int y = 1; y <= 4; y++) c.set(x, y, z, JUNGLE_FENCE);
        Kit.palm(c, sx1 + 3, 1, sz1 + 3, 7, 1);
        // houses south and south-east
        house(c, 62, 70, 72, 80, 3, N, 0);
        house(c, 74, 70, 84, 80, 2, N, 4);
        house(c, 88, 72, 98, 80, 2, N, 6);
    }

    static void soukLanes(Canvas c) {
        for (int pass = 0; pass < 2; pass++) {
            int xa = pass == 0 ? 6 : 59, xb = pass == 0 ? 45 : 97;
            // stalls on the north side (z 39..41, open to the south) and south side (z 47..49, open to the north)
            Block[][] cloths = {Kit.CLOTH_WARM, Kit.CLOTH_BLUE, Kit.CLOTH_GREEN, Kit.CLOTH_GOLD, Kit.CLOTH_PURPLE};
            String[] goods = {"spice", "glass", "metal", "food", "spice", "glass", "food", "metal"};
            int k = 0;
            for (int x = xa; x + 5 <= xb; x += 7) {
                String g = goods[(k + pass * 3) % goods.length];
                Kit.stall(c, x, 39, 5, S, cloths[k % cloths.length], JUNGLE_FENCE, SMOOTH_SANDSTONE_SLAB.defaultBlockState().getBlock() == null ? JUNGLE_PLANKS : JUNGLE_PLANKS, g);
                Kit.stall(c, x + 2, 47, 5, N, cloths[(k + 2) % cloths.length], JUNGLE_FENCE, JUNGLE_PLANKS, goods[(k + 4 + pass) % goods.length]);
                k++;
            }
            // big striped aisle canopy at y=8 over the centre aisle (z 42..46) with gaps for light
            for (int x = xa - 1; x <= xb + 1; x++) for (int z = 42; z <= 46; z++) {
                if ((x - xa) % 6 == 5 && z % 2 == 0) continue;
                c.set(x, 8, z, Kit.CLOTH_WARM[((x - xa) / 2 + 400) % 4 == 0 ? 0 : 1 + ((x - xa) / 2) % 3]);
            }
            for (int x = xa; x <= xb; x += 6) { for (int y = 1; y <= 7; y++) { c.set(x, y, 42, JUNGLE_FENCE); c.set(x, y, 46, JUNGLE_FENCE); } Kit.hangingLantern(c, x + 3, 7, 44, 0); }
            // hanging carpets: coloured wool strips under the canopy
            for (int x = xa + 2; x <= xb - 2; x += 6) for (int z : new int[]{43, 45}) for (int y = 0; y < 2; y++) c.set(x, 7 - y, z, Kit.CLOTH_GOLD[(x + z) % 4]);
        }
    }

    // ------------------------------------------------------------------ street life
    static void streetLife(Canvas c) {
        // lamp posts and benches on the main street, planters, carpets for sale
        for (int z = 8; z <= 80; z += 8) { if (z > 28 && z < 62) continue; for (int x : new int[]{48, 56}) Kit.lampPost(c, x, 1, z, 3, SANDSTONE_WALL); }
        for (int z = 6; z <= 78; z += 12) { if (z > 28 && z < 62) continue; c.set(47, 1, z + 4, POTTED_CACTUS); c.set(57, 1, z + 4, POTTED_DEAD_BUSH); }
        // street stalls on the main street south of the plaza (carpet sellers + fruit)
        Kit.stall(c, 48, 62, 4, E, Kit.CLOTH_GREEN, JUNGLE_FENCE, JUNGLE_PLANKS, "food");
        Kit.stall(c, 54, 66, 4, W, Kit.CLOTH_GOLD, JUNGLE_FENCE, JUNGLE_PLANKS, "spice");
        // rugs on the ground
        for (int i = 0; i < 4; i++) { int rx = 50 + (i % 2) * 3, rz = 72 + (i / 2) * 3; c.fill(rx, 1, rz, rx + 1, 1, rz + 1, Kit.CLOTH_WARM[i] == RED_WOOL ? RED_CARPET : i == 1 ? BLUE_CARPET : i == 2 ? YELLOW_CARPET : GREEN_CARPET); }
        // hanging pennants across the main street
        for (int z = 12; z <= 76; z += 16) { if (z > 28 && z < 62) continue; for (int x = 47; x <= 57; x++) if ((x & 1) == 0) c.set(x, 9, z, Kit.CLOTH_WARM[x % 4]); }
        // wells + palms in small squares
        Kit.well(c, 36, 40 - 0, SANDSTONE, SANDSTONE_WALL, SANDSTONE_STAIRS, 1);
    }

    // ------------------------------------------------------------------ NPC traders
    static void npcs(Canvas c) {
        int[] a = Kit.stallNpc(S, 20, 39, 5);
        c.npc(a[0], 1, a[1], "sandreach_spice", "merchant");
        int[] m = Kit.stallNpc(N, 70 + 2, 47, 5);
        c.npc(m[0], 1, m[1], "sandreach_metals", "merchant");
        c.npc(12, 1, 15, "sandreach_arms", "dealer");
    }
}
