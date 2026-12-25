/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.core.ChunkGate;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** What the world generator lays or grows by itself: the one test the road check and the airport check share before they call something built. */
public final class Natural {
    private Natural() {}

    /** what the world generator lays or grows by itself. A dirt path is a road, not ground. */
    public static boolean natural(BlockState s) {
        if (s.is(Blocks.DIRT_PATH)) return false;
        // lakes, caves, seas and swamps: what vanilla's noise generator and biome features leave that the tags below miss
        if (s.is(Blocks.COBWEB) || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.MUDDY_MANGROVE_ROOTS) || s.is(Blocks.SUSPICIOUS_SAND) || s.is(Blocks.SUSPICIOUS_GRAVEL)
                || s.getBlock() instanceof MultifaceBlock || BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().endsWith("_coral_block")) return true;
        if (s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.CORAL_BLOCKS)) return true;
        if (s.is(BlockTags.TERRACOTTA)) return s.is(Blocks.TERRACOTTA) || s.is(Blocks.WHITE_TERRACOTTA) || s.is(Blocks.ORANGE_TERRACOTTA) || s.is(Blocks.YELLOW_TERRACOTTA)
                || s.is(Blocks.BROWN_TERRACOTTA) || s.is(Blocks.RED_TERRACOTTA) || s.is(Blocks.LIGHT_GRAY_TERRACOTTA);
        Block b = s.getBlock();
        if (b instanceof BushBlock || b instanceof VineBlock || b instanceof CactusBlock || b instanceof SugarCaneBlock || b instanceof BambooStalkBlock
                || b instanceof BambooSaplingBlock || b instanceof GrowingPlantBlock || b instanceof BigDripleafBlock || b instanceof BigDripleafStemBlock
                || b instanceof SporeBlossomBlock || b instanceof TurtleEggBlock || b instanceof MushroomBlock || b instanceof HugeMushroomBlock || b instanceof BaseCoralPlantTypeBlock) return true;
        String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
        if (s.is(BlockTags.LOGS)) return !id.startsWith("stripped_");
        if (Blend.natural(s) || s.is(Blocks.BEDROCK) || s.is(Blocks.MUD) || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.COCOA) || s.is(Blocks.MOSS_CARPET)
                || s.is(Blocks.BEE_NEST) || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.AMETHYST_BLOCK) || s.is(Blocks.BUDDING_AMETHYST) || s.is(Blocks.AMETHYST_CLUSTER)) return true;
        return id.endsWith("_ore") || id.equals("red_bauxite") || id.endsWith("amethyst_bud") || id.startsWith("sculk") || id.startsWith("raw_") || id.startsWith("infested_");
    }

    public static boolean rock(BlockState s) { return s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.COBBLESTONE); }

    /**
     * One of the world's own boulders (a forest rock): the whole connected group is mossy_cobblestone or cobblestone, at most
     * {@value #BOULDER} blocks, it sits on natural ground, nothing crafted (no block, container, torch, door or bed that the
     * generator does not lay) stands within 2 blocks of it, and it has the shape the generator stamps. Anything in doubt is no boulder.
     */
    public static boolean boulder(ServerLevel lv, BlockPos start) { return boulder(lv, start, (s, p) -> false); }

    /** as above; blocks {@code beside} knows do not count as something crafted standing next to it */
    public static boolean boulder(ServerLevel lv, BlockPos start, java.util.function.BiPredicate<BlockState, BlockPos> beside) {
        LongOpenHashSet seen = new LongOpenHashSet();
        List<BlockPos> cells = new ArrayList<>();
        seen.add(start.asLong()); cells.add(start);
        for (int i = 0; i < cells.size(); i++) {
            BlockPos p = cells.get(i);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = p.offset(dx, dy, dz);
                if (!ChunkGate.has(lv, n)) return false;
                if (!rock(lv.getBlockState(n)) || !seen.add(n.asLong())) continue;
                if (cells.size() >= BOULDER) return false;
                cells.add(n);
            }
        }
        boolean ground = false;
        for (BlockPos p : cells) {
            BlockState u = lv.getBlockState(p.below());
            if (!rock(u) && u.canOcclude() && !u.is(BlockTags.LOGS) && natural(u)) ground = true;
            for (BlockPos n : BlockPos.betweenClosed(p.offset(-2, -2, -2), p.offset(2, 2, 2))) {
                if (!ChunkGate.has(lv, n)) return false;
                BlockState s = lv.getBlockState(n);
                if (!s.isAir() && !rock(s) && !natural(s) && !beside.test(s, n)) return false;
            }
        }
        return ground && boulderShape(cells);
    }

    private static final int BOULDER = 60;

    /**
     * The generator's forest rock is three stamps (a single block, a 5-block plus or a 3x3x3 without its corners), each centre
     * 0 or 1 block down the axes from the one before. A group is that shape when one such chain is all of it, or when two or
     * three chains (rocks run together) cover it and leave 15% of its box empty. Walls, huts and floors do not come apart into these.
     */
    private static boolean boulderShape(List<BlockPos> cells) {
        List<BlockPos> order = new ArrayList<>(cells);
        order.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ));
        Long2IntOpenHashMap at = new Long2IntOpenHashMap();
        at.defaultReturnValue(-1);
        for (int i = 0; i < order.size(); i++) at.put(order.get(i).asLong(), i);
        int n = order.size();
        long[][] stamps = new long[n][];
        for (int i = 0; i < n; i++) {
            LongLinkedOpenHashSet m = new LongLinkedOpenHashSet();
            for (int axes = 0; axes < 8; axes++) {
                int a = axes & 1, b = axes >> 1 & 1, c = axes >> 2 & 1;
                double r = (a + b + c) * 0.333 + 0.5;
                long mask = 0;
                boolean fits = true;
                for (int dx = -a; dx <= a; dx++) for (int dy = -b; dy <= b; dy++) for (int dz = -c; dz <= c; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) continue;
                    int k = at.get(order.get(i).offset(dx, dy, dz).asLong());
                    if (k < 0) fits = false; else mask |= 1L << k;
                }
                if (fits) m.add(mask);
            }
            stamps[i] = m.toLongArray();
        }
        LongOpenHashSet[] two = new LongOpenHashSet[n];   // the last two stamps of a chain, by the middle centre
        for (int i = 0; i < n; i++) {
            two[i] = new LongOpenHashSet();
            for (int d = 0; d < 8; d++) {
                int j = at.get(order.get(i).offset(-(d & 1), -(d >> 1 & 1), -(d >> 2 & 1)).asLong());
                if (j < 0) continue;
                for (long a : stamps[i]) for (long b : stamps[j]) two[i].add(a | b);
            }
        }
        long full = (1L << n) - 1;
        LongOpenHashSet chains = new LongOpenHashSet();
        for (int i = 0; i < n; i++) for (int d = 0; d < 8; d++) {
            int j = at.get(order.get(i).offset(-(d & 1), -(d >> 1 & 1), -(d >> 2 & 1)).asLong());
            if (j < 0) continue;
            for (long a : stamps[i]) for (LongIterator it = two[j].iterator(); it.hasNext(); ) chains.add(a | it.nextLong());
        }
        if (chains.contains(full)) return true;
        int x0 = order.get(0).getX(), x1 = order.get(n - 1).getX(), y0 = order.get(0).getY(), y1 = y0, z0 = order.get(0).getZ(), z1 = z0;
        for (BlockPos p : order) { y0 = Math.min(y0, p.getY()); y1 = Math.max(y1, p.getY()); z0 = Math.min(z0, p.getZ()); z1 = Math.max(z1, p.getZ()); }
        if (n > 0.85 * (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1)) return false;
        long covered = 0;
        for (int rocks = 0; rocks < 3 && covered != full; rocks++) {
            long best = 0;
            int gain = 0;
            for (LongIterator it = chains.iterator(); it.hasNext(); ) {
                long c = it.nextLong();
                int g = Long.bitCount(c & ~covered);
                if (g > gain || g == gain && g > 0 && c < best) { best = c; gain = g; }
            }
            covered |= best;
        }
        return covered == full;
    }
}
