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
import net.indcomplex.map.NationMap;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;

public final class MapFix {
    private MapFix() {}
    private static final int VERSION = 1, PER_TICK = 40, RAMP = 10;
    /** one built map road: its tiles, the fill depth under each, the next tile to probe */
    private record Job(String id, java.util.List<int[]> t, int[] depth, int[] at) {}
    private static final ArrayDeque<Job> JOBS = new ArrayDeque<>();
    private static int wait = -1, cols, roads;

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> { JOBS.clear(); wait = 200; cols = 0; roads = 0; });
        NeoForge.EVENT_BUS.addListener(MapFix::tick);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("indcfix").requires(s -> s.hasPermission(2))
                .then(Commands.literal("ramps").executes(c -> { int n = queue(c.getSource().getServer().overworld()); c.getSource().sendSuccess(() -> Component.literal("ramp fix: checking " + n + " roads"), true); return 1; }))));
    }

    private static void tick(ServerTickEvent.Post e) {
        ServerLevel ow = e.getServer().overworld();
        if (wait > 0 && --wait == 0) {
            Flag f = Flag.get(ow);
            if (f.v < VERSION && NationMap.active(ow)) { int n = queue(ow); IndComplex.LOG.info("mapfix: checking {} built roads for ramps", n); }
            f.v = VERSION; f.setDirty();
        }
        if (++sweepT % 600 == 0 && NationMap.active(ow) && !ow.players().isEmpty()) try { sweep(ow); } catch (Exception ex) { IndComplex.LOG.warn("mapfix: sweep failed", ex); }
        Job j = JOBS.peek();
        if (j == null) return;
        try {
            for (int k = 0; k < PER_TICK && j.at()[0] < j.t().size(); k++, j.at()[0]++) { int[] p = j.t().get(j.at()[0]); j.depth()[j.at()[0]] = depth(ow, p[0], p[1]); }
            if (j.at()[0] < j.t().size()) return;
            JOBS.poll();
            fixRuns(ow, j.id(), j.t(), j.depth(), false);
        } catch (Exception ex) { IndComplex.LOG.warn("mapfix: road {} failed", j.id(), ex); JOBS.poll(); }
        if (JOBS.isEmpty()) IndComplex.LOG.info("mapfix: done, {} ramps fixed, {} columns", roads, cols);
    }

    private static int sweepT;
    private static java.util.Map<String, java.util.List<int[]>> TILES;

    /** Every 30 s: every map road (finished or not) within 160 blocks of a player, in loaded chunks only, gets the same ramp check. */
    private static void sweep(ServerLevel ow) {
        if (TILES == null) { TILES = new java.util.LinkedHashMap<>(); for (var ln : NationMap.get().roads) TILES.put(ln.id(), tiles(ln.pts())); }
        var cs = ow.getChunkSource();
        for (var pl : ow.players()) {
            int px = pl.getBlockX(), pz = pl.getBlockZ();
            for (var en : TILES.entrySet()) {
                var t = en.getValue(); int n = t.size(); int[] d = new int[n]; boolean any = false;
                for (int i = 0; i < n; i++) {
                    int[] p = t.get(i);
                    if (Math.abs(p[0] - px) > 160 || Math.abs(p[1] - pz) > 160 || !net.indcomplex.core.ChunkGate.hasChunk(ow, p[0] >> 4, p[1] >> 4)) { d[i] = -1; continue; }
                    d[i] = depth(ow, p[0], p[1]); any = true;
                }
                if (any) fixRuns(ow, en.getKey(), t, d, true);
            }
        }
    }

    private static java.util.List<int[]> tiles(int[][] q) {
        java.util.List<int[]> t = new java.util.ArrayList<>();
        for (int i = 0; i + 1 < q.length; i++) {
            int dx = q[i + 1][0] - q[i][0], dz = q[i + 1][1] - q[i][1], st = Math.max(1, Math.max(Math.abs(dx), Math.abs(dz)));
            for (int k = (i == 0 ? 0 : 1); k <= st; k++) t.add(new int[]{q[i][0] + Math.round(dx * (float) k / st), q[i][1] + Math.round(dz * (float) k / st)});
        }
        return t;
    }

    /** Ramps = runs of 2+ deep fill reaching RAMP deep; each is brought down with 2 tiles either side, columns within 3 blocks. */
    private static void fixRuns(ServerLevel ow, String id, java.util.List<int[]> t, int[] d, boolean loadedOnly) {
        int n = t.size(); var cs = ow.getChunkSource();
        for (int i = 0; i < n; ) {
            if (d[i] < 2) { i++; continue; }
            int s0 = i, mx = 0;
            while (i < n && d[i] >= 2) mx = Math.max(mx, d[i++]);
            if (mx < RAMP) continue;
            int c0 = cols;
            for (int k = Math.max(0, s0 - 2); k < Math.min(n, i + 2); k++) { int[] p = t.get(k); for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int x = p[0] + dx, z = p[1] + dz;
                if (loadedOnly && !net.indcomplex.core.ChunkGate.hasChunk(ow, x >> 4, z >> 4)) continue;
                cols += fixCol(ow, x, z); } }
            roads++;
            IndComplex.LOG.info("mapfix: road {} ramp at {} {} ({} high) brought down, {} columns", id, t.get(s0 + (i - s0) / 2)[0], t.get(s0 + (i - s0) / 2)[1], mx, cols - c0);
        }
    }

    static int queue(ServerLevel ow) {
        if (!NationMap.active(ow)) return 0;
        NationMap m = NationMap.get(); var built = net.indcomplex.map.MapState.get(ow).built; int n = 0;
        for (var ln : m.roads) {
            if (!built.contains(ln.id())) continue;
            java.util.List<int[]> t = new java.util.ArrayList<>();
            int[][] q = ln.pts();
            for (int i = 0; i + 1 < q.length; i++) {
                int dx = q[i + 1][0] - q[i][0], dz = q[i + 1][1] - q[i][1], st = Math.max(1, Math.max(Math.abs(dx), Math.abs(dz)));
                for (int k = (i == 0 ? 0 : 1); k <= st; k++) t.add(new int[]{q[i][0] + Math.round(dx * (float) k / st), q[i][1] + Math.round(dz * (float) k / st)});
            }
            JOBS.add(new Job(ln.id(), t, new int[t.size()], new int[1])); n++;
        }
        return n;
    }

    private static boolean surface(BlockState s) { return s.is(Blocks.GRAVEL) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.STONE_BRICK_SLAB) || s.is(Blocks.COBBLESTONE_SLAB)
            || s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.MOSSY_COBBLESTONE); }
    /** road fill, or the air and plants under a fill that stopped 14 blocks down */
    private static boolean pass(BlockState s) { return fill(s) || s.isAir() || s.canBeReplaced() || s.is(BlockTags.LEAVES); }
    private static boolean fill(BlockState s) { return surface(s) || s.is(Blocks.DIRT) || s.is(Blocks.STRIPPED_SPRUCE_LOG); }
    private static boolean natural(BlockState s) {
        return s.is(BlockTags.SAND) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MUD) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK);
    }

    /** Road top column: how many blocks of road fill stand on the real ground (0 if this is not a road column). */
    private static int depth(ServerLevel lv, int x, int z) {
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, y = top;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
        while (y > top - 4) { BlockState s = lv.getBlockState(m); if (s.isAir() || s.is(Blocks.SPRUCE_FENCE) || s.is(Blocks.LANTERN)) m.setY(--y); else break; }
        if (!surface(lv.getBlockState(m))) return 0;
        int g = y - 1; m.setY(g);
        while (g > lv.getMinBuildHeight() + 1 && pass(lv.getBlockState(m))) m.setY(--g);
        return y - g;
    }

    /** Takes one ramp column down to the real ground and lays the road there; 1 if changed. */
    private static int fixCol(ServerLevel lv, int x, int z) {
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, y = top;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
        while (y > top - 4) { BlockState s = lv.getBlockState(m); if (s.isAir() || s.is(Blocks.SPRUCE_FENCE) || s.is(Blocks.LANTERN)) m.setY(--y); else break; }
        BlockState road = lv.getBlockState(m);
        if (!surface(road)) return 0;
        int g = y - 1; m.setY(g);
        while (g > lv.getMinBuildHeight() + 1 && pass(lv.getBlockState(m))) m.setY(--g);
        if (y - g < 2) return 0;
        BlockState ground = lv.getBlockState(m);
        var air = Blocks.AIR.defaultBlockState();
        for (int yy = g + 1; yy <= top; yy++) { m.setY(yy); BlockState c = lv.getBlockState(m); if (fill(c) || c.is(Blocks.SPRUCE_FENCE) || c.is(Blocks.LANTERN)) lv.setBlock(m, air, 2); }
        if (natural(ground)) { m.setY(g + 1); lv.setBlock(m, road, 2); }   // the road on the real ground; on a roof or a paved yard only the ramp goes
        return 1;
    }

    static final class Flag extends SavedData {
        int v;
        static Flag get(ServerLevel ow) { return ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Flag::new, Flag::load, null), "indc_mapfix"); }
        static Flag load(CompoundTag t, HolderLookup.Provider p) { Flag f = new Flag(); f.v = t.getInt("v"); return f; }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) { t.putInt("v", v); return t; }
    }
}
