/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.world.Arch;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

final class Square6 {
    private Square6() {}
    private static final int[] W = {11, 13, 9, 15, 12, 10, 14, 9, 13, 11, 12, 15};

    private static void house(Canvas c, String nation, String use, int x, int z, int w, int d, int floors, Direction front, long seed) {
        Arch.house((px, py, pz, st) -> c.set(px, py, pz, st), nation, use, x, 0, z, w, d, floors, front, seed);
    }
    private static void prop(Canvas c, String nation, String kind, int x, int z, Direction front, long seed) {
        Arch.prop((px, py, pz, st) -> c.set(px, py, pz, st), nation, kind, x, 0, z, front, seed);
    }
    /** Houses side by side along a street: lots from `from` to `to` (along the street axis), varied widths, front toward the street. */
    private static void row(Canvas c, String nation, boolean alongZ, int fixed, int from, int to, int depth, Direction front, long seed, int shopsUntil) {
        int p = from, i = 0;
        while (true) {
            int w = W[(int) Math.floorMod(seed + i * 5L, (long) W.length)];
            if (p + w > to + 1) { if (to + 1 - p >= 9) w = to + 1 - p; else break; }
            String use = p < shopsUntil && i % 3 != 1 ? "shop" : (i % 7 == 4 ? "inn" : "home");
            long s = seed * 31 + i;
            if (alongZ) house(c, nation, use, fixed, p, depth, w, 3, front, s); else house(c, nation, use, p, fixed, w, depth, 3, front, s);
            p += w; i++;
        }
    }

    static void core(Canvas parent, String nation) {
        Canvas c = parent.sub(0, 0, 144, 144, Rotation.CLOCKWISE_180);
        long seed = parent.seed ^ nation.hashCode();
        BlockState road = B.CG, walk = B.AND_P, ring1 = B.AND_P, ring2 = B.STONE_BR, edge = B.CLG;
        // streets (all asphalt, one block)
        c.fill(0, 0, 44, 48, 0, 47, road); c.fill(94, 0, 44, 143, 0, 47, road);            // H1 beside the square
        c.fill(0, 0, 90, 143, 0, 93, road);                                                // H2 south of the square
        for (int[] v : new int[][]{{12, 15}, {44, 47}, {95, 98}, {128, 131}}) c.fill(v[0], 0, 44, v[1], 0, 143, road);
        c.fill(68, 0, 88, 75, 0, 143, road);                                               // main road
        // square 49..93 x 44..88, pattern: rings, a light border, corner checker
        for (int x = 49; x <= 93; x++) for (int z = 44; z <= 88; z++) {
            double dx = x - 71, dz = z - 66, r = Math.sqrt(dx * dx + dz * dz);
            BlockState s;
            if (Math.abs(dx) >= 21 || Math.abs(dz) >= 21) s = edge;
            else if (r > 17.5) s = (((x + z) & 1) == 0) ? ring1 : ring2;
            else s = ((int) (r / 3) % 2 == 0) ? ring1 : ring2;
            if (x >= 68 && x <= 75 && z >= 85) s = road;
            c.set(x, 0, z, s);
        }
        // landmark hall at the head, looking south onto the square
        house(c, nation, "capital_hall", 56, 14, 31, 29, 4, Direction.SOUTH, seed);   // landmark by name; the shared kit falls back to its own hall
        // square furniture: fountain in the middle, stalls on both flanks, cafes at the foot, benches, trees away from the hall's axis
        prop(c, nation, "fountain", 65, 60, Direction.SOUTH, seed);
        for (int z : new int[]{50, 56, 76, 82}) { prop(c, nation, "stall", 52, z, Direction.EAST, seed + z); prop(c, nation, "stall", 88, z, Direction.WEST, seed + z + 9); }
        prop(c, nation, "cafe", 53, 80, Direction.NORTH, seed + 3); prop(c, nation, "cafe", 84, 80, Direction.NORTH, seed + 4);
        prop(c, nation, "bench", 60, 59, Direction.NORTH, seed); prop(c, nation, "bench", 82, 59, Direction.NORTH, seed);
        prop(c, nation, "bench", 60, 74, Direction.SOUTH, seed); prop(c, nation, "bench", 82, 74, Direction.SOUTH, seed);
        for (int z : new int[]{60, 66, 72}) { prop(c, nation, "planter_tree", 49, z, Direction.EAST, seed + z); prop(c, nation, "planter_tree", 91, z, Direction.WEST, seed + z); }
        for (int x : new int[]{56, 62, 80, 86}) prop(c, nation, "planter_tree", x, 85, Direction.NORTH, seed + x);
        // house rows: north of the cross street (hall flanks), both sides of the four street columns, along the main road
        row(c, nation, false, 30, 0, 48, 14, Direction.SOUTH, seed + 1, 0);
        row(c, nation, false, 30, 94, 143, 14, Direction.SOUTH, seed + 2, 0);
        row(c, nation, true, 30, 50, 89, 14, Direction.EAST, seed + 3, 130);      // west of column 2, facing east
        row(c, nation, true, 30, 96, 139, 14, Direction.EAST, seed + 4, 130);
        row(c, nation, true, 99, 50, 89, 14, Direction.WEST, seed + 5, 130);
        row(c, nation, true, 99, 96, 139, 14, Direction.WEST, seed + 6, 130);
        row(c, nation, true, 16, 50, 139, 14, Direction.WEST, seed + 7, 0);
        row(c, nation, true, 114, 50, 139, 14, Direction.EAST, seed + 8, 0);
        row(c, nation, true, 54, 96, 139, 13, Direction.EAST, seed + 9, 130);     // along the main road
        row(c, nation, true, 77, 96, 139, 13, Direction.WEST, seed + 10, 130);
        // street lights: 7 high, on the side without doors, alternating
        for (int z = 52; z <= 140; z += 11) { Sites6.lamp(c, 48, z); Sites6.lamp(c, 94, z + 5); Sites6.lamp(c, 76 - 1, z); }
        for (int x = 4; x <= 140; x += 11) { if (x < 46 || x > 96) { Sites6.lamp(c, x, 48); Sites6.lamp(c, x + 5, 94); } }
        for (int z = 56; z <= 136; z += 11) { Sites6.lamp(c, 11, z); Sites6.lamp(c, 132, z + 5); }
        c.finish(); c.merge();
    }

    /** Streets from the core to the ring road, in canvas (world-turned) coordinates: local (lx,lz) -> (32+143-lx, 32+143-lz). */
    static void links(Canvas c) {
        BlockState road = B.CG;
        for (int[] v : new int[][]{{12, 15}, {44, 47}, {95, 98}, {128, 131}}) c.fill(175 - v[1], 0, 26, 175 - v[0], 0, 31, road);   // streets end at the north ring road
        for (int[] z : new int[][]{{44, 47}, {90, 93}}) { c.fill(176, 0, 175 - z[1], 181, 0, 175 - z[0], road); c.fill(26, 0, 175 - z[1], 31, 0, 175 - z[0], road); }
    }
}
