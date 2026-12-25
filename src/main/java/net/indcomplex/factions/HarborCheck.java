/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.core.Checks;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** "/indc check harbor": a small port with the old bank round it, built far from everything, put through the shore pass twice. */
final class HarborCheck {
    private HarborCheck() {}

    private static final int X = 30000, Z = 30000, W = 48, REACH = 48, WATER = 100, BED = 90, DECK = 103, ZQ = 34;

    static void init() { Checks.add("harbor", HarborCheck::run); }

    private static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        var s = new Harbor.Site("check", X, Z, W, DECK, WATER, 'S', ZQ, false,
                net.indcomplex.townlife.Style.forNation("verdant", "jungle"));
        int lo = -REACH, hi = W + REACH;
        for (int cx = (X + lo - 16) >> 4; cx <= (X + hi + 16) >> 4; cx++) for (int cz = (Z + lo - 16) >> 4; cz <= (Z + hi + 16) >> 4; cz++) lv.getChunk(cx, cz);
        try {
            // natural sea everywhere, the city pad with its basin, and the bank the old blend made round it
            for (int u = lo; u < hi; u++) for (int v = lo; v < hi; v++) {
                double d = Math.hypot(Math.max(Math.max(-u, u - (W - 1)), 0), Math.max(Math.max(-v, v - (W - 1)), 0));
                boolean in = d == 0;
                int top = in ? (v >= ZQ ? WATER - 1 : DECK) : d < 30 ? (int) Math.round(DECK - (DECK - BED) * d / 30) : BED;
                for (int y = BED - 2; y <= DECK + 2; y++) set(lv, u, y, v, y <= BED ? Blocks.STONE : y <= top ? (y == top ? Blocks.GRASS_BLOCK : Blocks.DIRT)
                        : y <= (in && v >= ZQ ? WATER + 2 : WATER) && y > top && (!in || v >= ZQ) ? Blocks.WATER : Blocks.AIR);
            }
            for (int v = ZQ; v < ZQ + 8; v++) set(lv, 10, DECK, v, Blocks.JUNGLE_PLANKS);
            set(lv, 10, WATER + 2, ZQ + 6, Blocks.OAK_FENCE); set(lv, 10, WATER + 1, ZQ + 6, Blocks.OAK_FENCE); set(lv, 10, WATER, ZQ + 6, Blocks.OAK_FENCE);
            set(lv, 30, WATER + 1, ZQ + 4, Blocks.GRAVEL);   // a basin floor above the sea, as on a high deck
            set(lv, -6, DECK - 1, 20, Blocks.CHEST);
            for (int y = BED + 1; y <= DECK + 2; y++) set(lv, W + 6, y, ZQ + 10, y <= WATER ? Blocks.WATER : Blocks.AIR);   // sea that never had a bank
            set(lv, 16, WATER - 6, ZQ + 3, Blocks.AIR); set(lv, 16, WATER - 5, ZQ + 3, Blocks.AIR);   // a tunnel under the basin floor
            set(lv, 20, WATER - 3, ZQ - 1, Blocks.AIR);   // a cellar under the quay, below the old basin floor
            BlockState bankBefore = state(lv, 24, WATER, -2);
            // a town district's street that ran out over the sea, with one lamp, and one column somebody built on
            net.indcomplex.townlife.Style.init();
            for (int v = W / 2 + 52; v <= W / 2 + 62; v++) for (int u = W / 2 - 2; u <= W / 2 + 2; u++)
                set(lv, u, WATER, v, Math.abs(u - W / 2) == 2 ? Blocks.JUNGLE_PLANKS : Blocks.MOSSY_COBBLESTONE);
            for (int y = 1; y <= 3; y++) set(lv, W / 2 + 2, WATER + y, W / 2 + 55, Blocks.JUNGLE_FENCE);
            set(lv, W / 2 + 2, WATER + 4, W / 2 + 55, Blocks.LANTERN);
            set(lv, W / 2, WATER + 1, W / 2 + 58, Blocks.HAY_BLOCK);
            for (int u : new int[]{W / 2 - 2, W / 2}) {
                for (int y = WATER - 3; y <= WATER; y++) set(lv, u, y, W / 2 + 65, Blocks.SANDSTONE);
                set(lv, u, WATER + 1, W / 2 + 65, u == W / 2 ? Blocks.MOSSY_COBBLESTONE : Blocks.JUNGLE_PLANKS);
            }
            for (int y = 3; y <= 6; y++) set(lv, W / 2 - 2, WATER + y, W / 2 + 65, net.indcomplex.routines.Routines.LAMP.get());
            BlockPos mine = new BlockPos(X + W + 4, WATER, Z + ZQ + 5);
            java.util.function.Predicate<BlockPos> keep = q -> q.getX() == mine.getX() && q.getZ() == mine.getZ();
            Harbor.Tally first = pass(lv, s, keep);
            r.check("columns changed", first.changed > 500);
            r.check("no bank on the sea side", state(lv, 24, WATER, W + 5).is(Blocks.WATER));
            r.check("no bank beside the basin", state(lv, -5, WATER, ZQ + 5).is(Blocks.WATER) && state(lv, W + 5, WATER, ZQ + 5).is(Blocks.WATER));
            r.check("basin is at sea level", state(lv, 24, WATER, ZQ + 3).is(Blocks.WATER) && state(lv, 24, WATER + 1, ZQ + 3).isAir() && state(lv, 24, WATER - 3, ZQ + 3).is(Blocks.WATER));
            r.check("no floor left above the sea", state(lv, 30, WATER + 1, ZQ + 4).isAir() && state(lv, 30, WATER, ZQ + 4).is(Blocks.WATER));
            r.check("pier deck stays and its post reaches the floor", state(lv, 10, DECK, ZQ + 6).is(Blocks.JUNGLE_PLANKS) && state(lv, 10, WATER - 3, ZQ + 6).is(Blocks.OAK_FENCE));
            r.check("quay face is stone", state(lv, 24, WATER, ZQ - 1).is(Blocks.STONE_BRICKS));
            r.check("city ground stays", state(lv, 24, DECK, 10).is(Blocks.GRASS_BLOCK));
            r.check("inland corner is rounded", !state(lv, 0, DECK, 0).is(Blocks.GRASS_BLOCK) && state(lv, 24, DECK, 0).is(Blocks.GRASS_BLOCK));
            r.check("a chest's column is left and listed", state(lv, -6, DECK - 1, 20).is(Blocks.CHEST) && first.list.stream().anyMatch(l -> l.startsWith("container")));
            r.check("a kept block's column is left", state(lv, W + 4, WATER, ZQ + 5).is(Blocks.DIRT) && first.skipped.containsKey("player's or another compound's"));
            r.check("land meets water with a beach", !state(lv, 24, DECK - 1, -3).isAir() && bankBefore != null);
            r.check("a street over the sea goes, lamp and all", state(lv, W / 2, WATER, W / 2 + 54).is(Blocks.WATER) && state(lv, W / 2 - 2, WATER, W / 2 + 60).is(Blocks.WATER)
                    && state(lv, W / 2 + 2, WATER, W / 2 + 55).is(Blocks.WATER) && state(lv, W / 2 + 2, WATER + 4, W / 2 + 55).isAir());
            r.check("the street's end on a sliver of bank goes, lamp and sand", state(lv, W / 2, WATER + 1, W / 2 + 65).isAir() && state(lv, W / 2, WATER, W / 2 + 65).is(Blocks.WATER)
                    && state(lv, W / 2 - 2, WATER + 5, W / 2 + 65).isAir() && state(lv, W / 2 - 2, WATER - 3, W / 2 + 65).is(Blocks.WATER));
            r.check("a street column with something built on it stays", state(lv, W / 2, WATER, W / 2 + 58).is(Blocks.MOSSY_COBBLESTONE) && state(lv, W / 2, WATER + 1, W / 2 + 58).is(Blocks.HAY_BLOCK));
            r.check("open sea is not filled in", state(lv, W + 6, BED + 1, ZQ + 10).is(Blocks.WATER));
            r.check("a tunnel under the basin stays dry", state(lv, 16, WATER - 6, ZQ + 3).isAir() && state(lv, 16, WATER - 5, ZQ + 3).isAir() && !state(lv, 16, WATER - 4, ZQ + 3).isAir());
            r.check("a cellar is not flooded", state(lv, 20, WATER - 3, ZQ - 1).isAir() && !state(lv, 20, WATER - 3, ZQ).is(Blocks.WATER) && first.skipped.containsKey("would flood a room or tunnel"));
            int walls = 0, loose = 0;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int u = lo + 1; u < hi - 1; u++) for (int v = lo + 1; v < hi - 1; v++) {
                if (Math.abs(u - (W + 4)) < 2 && Math.abs(v - ZQ - 5) < 2 || Math.abs(u + 6) < 2 && Math.abs(v - 20) < 2
                        || Math.abs(u - 20) < 2 && Math.abs(v - ZQ) < 2) continue;
                for (int y = BED; y <= DECK + 2; y++) {
                    BlockState b = state(lv, u, y, v);
                    if (b.is(Blocks.WATER)) {
                        if (!b.getFluidState().isSource() || y > WATER) loose++;
                        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (state(lv, u + o[0], y, v + o[1]).isAir()) walls++;
                    }
                }
            }
            r.check("no water walls (" + walls + ")", walls == 0);
            r.check("no flowing or raised water (" + loose + ")", loose == 0);
            Harbor.Tally again = pass(lv, s, keep);
            r.check("a second pass changes nothing (" + again.blocks + " blocks)", again.blocks == 0);
        } finally {
            for (int u = lo; u < hi; u++) for (int v = lo; v < hi; v++) for (int y = BED - 2; y <= DECK + 2; y++) set(lv, u, y, v, Blocks.AIR);
        }
        r.done();
    }

    private static Harbor.Tally pass(ServerLevel lv, Harbor.Site s, java.util.function.Predicate<BlockPos> keep) {
        Harbor.Tally t = new Harbor.Tally();
        for (int x = X - REACH; x < X + W + REACH; x++) for (int z = Z - REACH; z < Z + W + REACH; z++) Harbor.column(lv, s, x, z, (a, b) -> BED, keep, List.of(), t);
        return t;
    }

    private static void set(ServerLevel lv, int u, int y, int v, Block b) { lv.setBlock(new BlockPos(X + u, y, Z + v), b.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }
    private static BlockState state(ServerLevel lv, int u, int y, int v) { return lv.getBlockState(new BlockPos(X + u, y, Z + v)); }
}
