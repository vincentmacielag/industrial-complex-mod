/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Once, after the update day reset: where the land made again still stands more than 6 blocks over or under the old land beside it,
 * the new side is graded to it. Only ground is moved: a column with anything built on either side is left alone, and so is water.
 */
public final class FreshGrade {
    private FreshGrade() {}

    private static final Deque<int[]> TODO = new ArrayDeque<>();   // {x, z} of an edge column of the old land
    private static Path mark;
    private static int moved;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(FreshGrade::started);
        NeoForge.EVENT_BUS.addListener(FreshGrade::tick);
    }

    private static void started(ServerStartedEvent e) {
        TODO.clear(); moved = 0; mark = null;
        Path world = e.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        Path seam = world.resolve(FreshLand.SEAM), done = world.resolve("indc_fresh.graded");
        if (!FreshLand.any() || !Files.exists(seam) || Files.exists(done)) return;
        try {
            for (String line : Files.readAllLines(seam)) {
                String[] p = line.trim().split(" ");
                if (p.length == 3) TODO.add(new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])});
            }
        } catch (IOException ex) { throw new IllegalStateException("fresh land: " + seam, ex); }
        mark = done;
        IndComplex.LOG.info("fresh land: grading the edge of the old land, {} points", TODO.size());
    }

    private static void tick(ServerTickEvent.Post e) {
        if (mark == null) return;
        MinecraftServer s = e.getServer();
        ServerLevel lv = s.overworld();
        long until = System.nanoTime() + 25_000_000L;
        while (!TODO.isEmpty() && System.nanoTime() < until) {
            int[] p = TODO.poll();
            int x = p[0], z = p[1];
            for (int[] d : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                if (!FreshLand.isFresh(x + d[0], z + d[1])) continue;
                // the points are 4 apart (1, 5, 9 and 13 along a chunk side): each takes its own four columns
                for (int k = -1; k <= 2; k++) strip(lv, x + Math.abs(d[1]) * k, z + Math.abs(d[0]) * k, d[0], d[1]);
            }
        }
        if (!TODO.isEmpty()) return;
        try { Files.writeString(mark, "moved " + moved + " columns\n"); } catch (IOException ex) { IndComplex.LOG.error("fresh land: {}", mark, ex); }
        IndComplex.LOG.info("fresh land: edge graded, {} columns moved", moved);
        mark = null;
    }

    private static void strip(ServerLevel lv, int x, int z, int dx, int dz) {
        if (FreshLand.isFresh(x, z) || !FreshLand.isFresh(x + dx, z + dz)) return;
        int old = ground(lv, x, z);
        if (old == Integer.MIN_VALUE) return;
        for (int d = 1; d <= 40; d++) {
            int nx = x + dx * d, nz = z + dz * d;
            if (!FreshLand.isFresh(nx, nz)) return;
            int y = ground(lv, nx, nz);
            if (y == Integer.MIN_VALUE) return;
            int to = Math.max(old - 5 - d, Math.min(old + 5 + d, y));
            if (to == y) return;
            move(lv, nx, nz, y, to);
            moved++;
        }
    }

    /** y of the top ground block, MIN when something built or water is there. */
    private static int ground(ServerLevel lv, int x, int z) {
        lv.getChunk(x >> 4, z >> 4);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > lv.getMinBuildHeight() + 1; y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (!s.getFluidState().isEmpty()) return Integer.MIN_VALUE;
            if (s.isAir() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.canBeReplaced() || !s.blocksMotion()) continue;
            return Natural.natural(s) && !s.hasBlockEntity() ? y : Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    private static void move(ServerLevel lv, int x, int z, int from, int to) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState top = lv.getBlockState(m.set(x, from, z));
        BlockState under = top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.PODZOL) || top.is(Blocks.SNOW_BLOCK) ? Blocks.DIRT.defaultBlockState() : top;
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        // plants and trees standing on this column go with the ground they stood on
        for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > Math.min(from, to); y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (!s.isAir() && (y > to || y > from)) lv.setBlock(m, Blocks.AIR.defaultBlockState(), flags);
        }
        for (int y = from; y < to; y++) lv.setBlock(m.set(x, y, z), under, flags);
        lv.setBlock(m.set(x, to, z), top, flags);
    }
}
