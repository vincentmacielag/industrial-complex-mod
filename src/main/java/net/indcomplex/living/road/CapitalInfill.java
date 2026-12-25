/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.living.road;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Lanes;
import net.indcomplex.map.NationMap;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.factions.PlayerThings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Puerto Esmeral's bigger island: the chunks of the city and its gas station are never made anew, so where the map now has land
 * and such a chunk still has water, the column is filled up to the map's height. Once per chunk; nothing built is touched.
 */
public final class CapitalInfill {
    private CapitalInfill() {}

    /** The city pad and its basin: the basin is water although the map is flat there. */
    private static final int[] CITY = {-6055, -1452, -5838, -1244};
    /** The chunks tools/map/drop_chunks.py never deletes: {cx0, cz0, cx1, cz1}. */
    private static final int[][] KEPT = {{-379, -91, -365, -78}, {-380, -90, -379, -89}};
    private static final int FLAGS = 2 | 16;

    static final class Filled extends SavedData {
        final LongOpenHashSet chunks = new LongOpenHashSet();
        static Filled of(ServerLevel lv) {
            return lv.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Filled::new, Filled::load), "indc_capital_infill");
        }
        static Filled load(CompoundTag t, HolderLookup.Provider r) {
            Filled f = new Filled();
            for (long k : t.getLongArray("chunks")) f.chunks.add(k);
            return f;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            t.putLongArray("chunks", chunks.toLongArray());
            return t;
        }
    }

    static void init() {
        NeoForge.EVENT_BUS.addListener(CapitalInfill::tick);
    }

    /** One loaded chunk every few ticks. */
    private static void tick(ServerTickEvent.Post e) {
        int tc = e.getServer().getTickCount();
        if (!NationMap.mapMode || tc < 200 || tc % 4 != 0 || !Lanes.on("living")) return;
        ServerLevel lv = e.getServer().overworld();
        Filled done = Filled.of(lv);
        for (int[] q : KEPT)
            for (int cx = q[0]; cx <= q[2]; cx++)
                for (int cz = q[1]; cz <= q[3]; cz++)
                    if (!done.chunks.contains(ChunkPos.asLong(cx, cz)) && ChunkGate.hasChunk(lv, cx, cz)) { fill(lv, cx, cz); return; }
    }

    private static boolean kept(int cx, int cz) {
        for (int[] q : KEPT) if (cx >= q[0] && cx <= q[2] && cz >= q[1] && cz <= q[3]) return true;
        return false;
    }

    /** The road builder calls this first, so that no road is laid as a bridge over water that is about to be land. */
    static void fill(ServerLevel lv, int cx, int cz) {
        if (!NationMap.mapMode || !kept(cx, cz)) return;
        Filled done = Filled.of(lv);
        long key = ChunkPos.asLong(cx, cz);
        if (done.chunks.contains(key)) return;
        PlayerThings keep = PlayerThings.find(lv, new BoundingBox(cx << 4, lv.getMinBuildHeight(), cz << 4, (cx << 4) + 15, lv.getMaxBuildHeight() - 1, (cz << 4) + 15));
        int filled = 0;
        for (int i = 0; i < 256; i++) {
            int x = (cx << 4) + (i >> 4), z = (cz << 4) + (i & 15);
            if (x >= CITY[0] && x <= CITY[2] && z >= CITY[1] && z <= CITY[3]) continue;
            if (column(lv, keep, x, z)) filled++;
        }
        done.chunks.add(key);
        done.setDirty();
        if (filled > 0) IndComplex.LOG.info("[living] capital island: {} water columns filled in chunk {} {}", filled, cx, cz);
    }

    private static boolean column(ServerLevel lv, PlayerThings keep, int x, int z) {
        int land = (int) Math.ceil(NationMap.get().heightAt(x, z)) - 1;   // the block worldgen would put on top
        if (land < lv.getSeaLevel() - 1) return false;                    // still sea on the new map
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        if (!lv.getBlockState(m.set(x, top, z)).getFluidState().is(FluidTags.WATER)) return false;
        int ground = top;
        for (; ground > lv.getMinBuildHeight() + 1; ground--) {
            BlockState s = lv.getBlockState(m.set(x, ground, z));
            if (keep.keeps(m) || !PlayerThings.natural(s)) return false;
            if (s.getFluidState().isEmpty() && !s.isAir() && !s.canBeReplaced()) break;
        }
        for (int y = ground + 1; y <= Math.max(land, top); y++) {
            BlockState s = y > land ? Blocks.AIR.defaultBlockState()
                    : (land <= lv.getSeaLevel() ? Blocks.SAND : y == land ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState();
            lv.setBlock(m.set(x, y, z), s, FLAGS);
        }
        return true;
    }
}
