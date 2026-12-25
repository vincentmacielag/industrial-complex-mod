/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.world.Natural;
import net.indcomplex.world.Blend;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

final class RoadCheck {
    private RoadCheck() {}

    private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet RAIL = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    /** Read before a road is looked at: on fresh land the columns within 3 blocks of a railway line are the railway's. The road writes into nothing there that is not ground (Roads.built). */
    static void rails(ServerLevel lv) {
        RAIL.clear();
        if (!net.indcomplex.world.FreshLand.any()) return;
        for (var l : net.indcomplex.rail.RailNet.get(lv).lines.values()) if (l.track != null && l.planned)
            for (int i = 0; i < l.track.n; i++) {
                int x = net.minecraft.util.Mth.floor(l.track.x[i]), z = net.minecraft.util.Mth.floor(l.track.z[i]);
                if (net.indcomplex.world.FreshLand.isFresh(x, z)) for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) RAIL.add(BlockPos.asLong(x + a, 0, z + b));
            }
    }

    /** null = clear, else "block at x y z" */
    static String column(ServerLevel lv, int x, int z) {
        if (RAIL.contains(BlockPos.asLong(x, 0, z))) return null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, floor = Math.max(lv.getMinBuildHeight(), lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 12);
        int cover = 0, paved = 0;                  // cover: natural solid blocks above the one being read
        boolean lantern = false, post = false;
        for (int y = top; y >= floor && cover < 3; y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (s.isAir()) continue;
            if (!Natural.natural(s) && net.indcomplex.world.Fresh.generated(lv, m, s)) continue;   // a generated building on fresh land: cleared before the road is laid
            if (s.hasBlockEntity() && !s.is(Blocks.BEE_NEST) && !id(s).contains(":sculk")) {
                BlockEntity be = lv.getBlockEntity(m);
                // the world's own dungeon and mineshaft things under the ground
                if (cover > 0 && (s.is(Blocks.SPAWNER) || be instanceof RandomizableContainer r && r.getLootTable() != null)) continue;
                return at(s, x, y, z);
            }
            if (Natural.natural(s)) { if (s.canOcclude() && !s.is(BlockTags.LOGS)) cover++; continue; }
            if (s.is(Blocks.LANTERN) || id(s).endsWith("lantern") || id(s).endsWith("_lamp") || id(s).equals("indcomplex:street_light")) { lantern = true; continue; }
            if (s.is(BlockTags.FENCES) || s.is(Blocks.CHAIN)) {
                if (lantern) { post = true; continue; }                                                    // a lamp post
                if (s.is(Blocks.SPRUCE_FENCE) && deck(lv.getBlockState(m.set(x, y - 1, z)))) continue;      // the railing of a road bridge
                return at(s, x, y, z);
            }
            if (s.is(BlockTags.RAILS)) continue;                                                           // the road steps over rails
            if (s.is(Blocks.STRIPPED_SPRUCE_LOG)) { BlockState up = lv.getBlockState(m.set(x, y + 1, z)); if (deck(up) || up.is(Blocks.STRIPPED_SPRUCE_LOG)) continue; return at(s, x, y, z); }
            if (paving(s)) {
                BlockState below = lv.getBlockState(m.set(x, y - 1, z));
                if (s.getBlock() instanceof SlabBlock && paving(below)) continue;                           // a ramp slab on a road
                if (Natural.rock(s) && Natural.boulder(lv, new BlockPos(x, y, z))) continue;
                if (++paved > 1 || below.isAir() && !deck(s)) return at(s, x, y, z);                        // a wall is stacked, a roof or floor hangs
                continue;
            }
            return at(s, x, y, z);
        }
        return lantern && !post && paved == 0 ? "a lantern at " + x + " " + top + " " + z : null;
    }

    private static String id(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }
    private static String at(BlockState s, int x, int y, int z) { return id(s) + " at " + x + " " + y + " " + z; }
    private static boolean deck(BlockState s) { return s.is(Blocks.SPRUCE_PLANKS) || s.is(Blocks.SPRUCE_SLAB); }
    /** what roads and streets are surfaced with */
    private static boolean paving(BlockState s) {
        return Roads.roadish(s) && !s.is(Blocks.GRAVEL) && !s.is(Blocks.COARSE_DIRT) || s.is(Blocks.POLISHED_ANDESITE) || s.is(Blocks.GRAY_CONCRETE)
                || s.is(Blocks.BLACK_CONCRETE) || s.is(Blocks.WHITE_CONCRETE) || s.is(Blocks.YELLOW_CONCRETE) || s.is(Blocks.LIGHT_GRAY_CONCRETE)
                || id(s).matches("indcomplex:(sidewalk|asphalt|curb|crosswalk|road_white|road_yellow|paving_slab).*");        // the mod's own streets
    }

}
