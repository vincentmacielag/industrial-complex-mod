/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.living.town;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.PlayerThings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;
import java.util.function.Predicate;

public final class Wild {
    private Wild() {}

    public static final String LANE = "townwild";
    private static final long BUDGET_NS = 8_000_000L;
    private static final int FLAGS = 2 | 16, DEEP = 48, BIG = 800;

    private static final class Job {
        ServerLevel lv; String what; int x0, z0, x1, z1, pass, i, logs, plants;
        Predicate<BlockPos> skip; Runnable done; PlayerThings keep;
        final Set<BlockPos> left = new HashSet<>();
    }

    private static Job job;

    static void init() { NeoForge.EVENT_BUS.addListener(Wild::tick); }

    public static boolean busy(ServerLevel lv) {
        if (job != null && job.lv != lv) job = null;       // another world was opened
        return job != null && Lanes.on(LANE);
    }

    /** skip = blocks that must not be touched. done runs when the whole box has been gone over. */
    public static void start(ServerLevel lv, String what, int x0, int z0, int x1, int z1, Predicate<BlockPos> skip, Runnable done) {
        if (busy(lv) || !Lanes.on(LANE)) return;
        Job j = new Job();
        j.lv = lv; j.what = what; j.x0 = x0; j.z0 = z0; j.x1 = x1; j.z1 = z1; j.skip = skip; j.done = done;
        job = j;
    }

    static void cancel(String prefix) { if (job != null && job.what.startsWith(prefix)) job = null; }

    private static void tick(ServerTickEvent.Post e) {
        Job j = job;
        if (j == null || j.lv.getServer() != e.getServer() || !Lanes.on(LANE)) return;
        if (!ChunkGate.ready(j.lv, j.x0 - 16, j.z0 - 16, j.x1 + 16, j.z1 + 16)) return;
        long t0 = System.nanoTime();
        if (j.keep == null) j.keep = PlayerThings.find(j.lv, new BoundingBox(j.x0, j.lv.getMinBuildHeight(), j.z0, j.x1, j.lv.getMaxBuildHeight() - 1, j.z1));
        owned = ownedLand(j.lv);
        long end = System.nanoTime() + BUDGET_NS;
        int w = j.x1 - j.x0 + 1, n = w * (j.z1 - j.z0 + 1);
        while (System.nanoTime() < end) {
            if (j.i >= n) {
                if (++j.pass < 3) { j.i = 0; continue; }   // the third pass: vines whose leaves in the next column went after them
                IndComplex.LOG.info("townwild: {} cleared, {} logs and {} plants removed", j.what, j.logs, j.plants);
                job = null;
                TownFix.leaves(j.x0 - 8, j.z0 - 8, j.x1 + 8, j.z1 + 8);
                j.done.run();
                return;
            }
            column(j, j.x0 + j.i % w, j.z0 + j.i / w);
            j.i++;
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (ms > 25) IndComplex.LOG.info("townwild: slow step, {} ms in {}", ms, j.what);
    }

    /** Everything somebody owns: lots, deeds and extensions. Read again every step, so a lot bought meanwhile counts too. */
    private static List<net.indcomplex.property.Claim> owned = List.of();
    static void refresh(ServerLevel lv) { owned = ownedLand(lv); }

    private static List<net.indcomplex.property.Claim> ownedLand(ServerLevel lv) {
        var d = net.indcomplex.property.PropertyData.get(lv.getServer().overworld());
        List<net.indcomplex.property.Claim> out = new java.util.ArrayList<>();
        for (var c : d.lots.values()) if (c.owner != null) out.add(c);
        for (var c : d.deeds) if (c.owner != null) out.add(c);
        for (var c : d.exts) if (c.owner != null) out.add(c);
        return out;
    }

    /** On owned land or right beside it. */
    static boolean theirs(ServerLevel lv, int x, int z) {
        for (var c : owned) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (c.contains(x + dx, z + dz)) return true;
        return Hooks.claimed.test(new BoundingBox(x, lv.getMinBuildHeight(), z, x, lv.getMaxBuildHeight() - 1, z));
    }

    private static void column(Job j, int x, int z) {
        ServerLevel lv = j.lv;
        if (theirs(lv, x, z)) return;
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = top; y > Math.max(lv.getMinBuildHeight() + 1, top - DEEP); y--) {
            BlockState s = lv.getBlockState(p.set(x, y, z));
            if (s.isAir()) continue;
            if (s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD)) return;
            if (j.skip.test(p) || j.keep.keeps(p)) continue;
            if (j.pass == 0) { if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS) && !j.left.contains(p)) fell(j, p.immutable()); }
            else if (wildLeaf(s) || s.is(Blocks.BAMBOO) || s.is(Blocks.BAMBOO_SAPLING)
                    || (s.is(Blocks.VINE) || s.is(Blocks.COCOA)) && !s.canSurvive(lv, p)) {
                lv.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
                j.plants++;
            }
        }
    }

    private static boolean wildLeaf(BlockState s) {
        return s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT);
    }

    /** What only a building (or a town's own tree) has beside a trunk. */
    private static boolean built(BlockState s) {
        Block b = s.getBlock();
        return s.is(BlockTags.PLANKS) || s.is(BlockTags.STAIRS) || s.is(BlockTags.SLABS) || s.is(BlockTags.FENCES) || s.is(BlockTags.FENCE_GATES)
                || s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.WALLS) || b instanceof TransparentBlock || b instanceof IronBarsBlock
                || b instanceof LanternBlock || b instanceof TorchBlock || s.hasBlockEntity() && !s.is(Blocks.BEE_NEST)
                || b instanceof LeavesBlock && s.getValue(LeavesBlock.PERSISTENT);
    }

    /** One whole wild tree: connected logs with natural leaves of their own and nothing built against them. */
    private static void fell(Job j, BlockPos start) {
        ServerLevel lv = j.lv;
        ArrayDeque<BlockPos> q = new ArrayDeque<>(List.of(start));
        Set<BlockPos> logs = new LinkedHashSet<>(q);
        boolean leafy = false, stays = false;
        int against = 0;   // built faces: a great jungle tree brushing a fence has one or two, a log wall or a town's own tree has many
        while (!q.isEmpty() && logs.size() < BIG) {
            BlockPos c = q.poll();
            if (j.skip.test(c) || j.keep.keeps(c) || theirs(lv, c.getX(), c.getZ())) stays = true;   // one log on owned land keeps the whole tree
            for (Direction d : Direction.values()) {
                BlockPos o = c.relative(d);
                if (lv.getChunkSource().getChunkNow(o.getX() >> 4, o.getZ() >> 4) == null) continue;
                BlockState s = lv.getBlockState(o);
                if (wildLeaf(s)) leafy = true;
                else if (built(s)) against++;
            }
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos o = c.offset(dx, dy, dz);
                if (logs.contains(o) || lv.getChunkSource().getChunkNow(o.getX() >> 4, o.getZ() >> 4) == null) continue;
                if (lv.getBlockState(o).is(BlockTags.OVERWORLD_NATURAL_LOGS)) { logs.add(o); q.add(o); }
            }
        }
        if (!leafy || stays || against > Math.min(4, logs.size() / 10)) { j.left.addAll(logs); return; }
        for (BlockPos l : logs) { lv.setBlock(l, Blocks.AIR.defaultBlockState(), FLAGS); j.logs++; }
    }
}
