/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.living.hub;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.area.AreaData;
import net.indcomplex.core.Lanes;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * A wooden pier beside every quay of the areas and huge lands, where a player's own ship ties up. Built one chunk per tick near a player,
 * only into air and water, so nothing anybody placed is ever touched.
 */
public final class Piers {
    private Piers() {}

    private static final int LENGTH = 32, HALF = 2, ALONG = 40, NEAR = 160;

    public static void init() { NeoForge.EVENT_BUS.addListener(Piers::tick); }

    private static final class Done extends SavedData {
        final LongOpenHashSet chunks = new LongOpenHashSet();
        static Done load(CompoundTag t, HolderLookup.Provider r) {
            Done d = new Done();
            for (long k : t.getLongArray("chunks")) d.chunks.add(k);
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            t.putLongArray("chunks", chunks.toLongArray());
            return t;
        }
    }

    /** Deck columns of one quay's pier: {x, z, steps out from the quay, 1 on the two edges}. */
    public static List<int[]> columns(AreaData.Zone a) {
        List<int[]> out = new ArrayList<>();
        if (a.harbour() == null || a.q0() == null) return out;
        int ox = a.dir() == 1 ? 1 : a.dir() == 3 ? -1 : 0, oz = a.dir() == 0 ? -1 : a.dir() == 2 ? 1 : 0;
        int ax = ox == 0 ? 1 : 0, az = 1 - ax;
        int lo = ax * Math.min(a.q0()[0], a.q1()[0]) + az * Math.min(a.q0()[1], a.q1()[1]);
        int hi = ax * Math.max(a.q0()[0], a.q1()[0]) + az * Math.max(a.q0()[1], a.q1()[1]);
        int mid = ax * a.harbour()[0] + az * a.harbour()[1];
        int at = Math.max(lo + HALF, Math.min(hi - HALF, mid + ALONG));
        int bx = ax * at + az * a.harbour()[0], bz = az * at + ax * a.harbour()[1];
        for (int s = 1; s <= LENGTH; s++) for (int w = -HALF; w <= HALF; w++)
            out.add(new int[]{bx + ox * s + ax * w, bz + oz * s + az * w, s, Math.abs(w) == HALF ? 1 : 0});
        return out;
    }

    private static boolean open(BlockState s) { return s.isAir() || s.is(Blocks.WATER) || s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT); }

    private static void build(ServerLevel lv, AreaData.Zone a, List<int[]> cols, int cx, int cz) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int[] c : cols) {
            if (c[0] >> 4 != cx || c[1] >> 4 != cz || claimed(lv, c[0], c[1])) continue;
            int y = Math.max(lv.getSeaLevel(), a.y() - 1 - c[2]);   // steps down from the quay to just above the water
            if (open(lv.getBlockState(p.set(c[0], y, c[1])))) lv.setBlock(p, Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            if (c[3] == 1 && c[2] % 6 == 0) for (int d = 1; d <= 20 && open(lv.getBlockState(p.set(c[0], y - d, c[1]))); d++)
                lv.setBlock(p, Blocks.SPRUCE_LOG.defaultBlockState(), 2);
        }
    }

    private static boolean claimed(ServerLevel lv, int x, int z) {
        for (var c : net.indcomplex.property.PropertyData.get(lv).deeds) if (c.contains(x, z)) return true;
        return false;
    }

    private static void tick(ServerTickEvent.Post e) {
        int tc = e.getServer().getTickCount();
        if (!NationMap.mapMode || tc < 240 || tc % 4 != 3 || !Lanes.on("living")) return;
        ServerLevel lv = e.getServer().overworld();
        try {
            Done done = lv.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Done::new, Done::load), "indc_living_piers");
            for (ServerPlayer pl : lv.players()) for (AreaData.Zone a : AreaData.all()) {
                if (a.harbour() == null || Math.abs(a.harbour()[0] - pl.getBlockX()) > NEAR + ALONG || Math.abs(a.harbour()[1] - pl.getBlockZ()) > NEAR + ALONG) continue;
                List<int[]> cols = columns(a);
                for (int[] c : cols) {
                    int cx = c[0] >> 4, cz = c[1] >> 4;
                    long key = ChunkPos.asLong(cx, cz);
                    if (done.chunks.contains(key) || !lv.hasChunk(cx, cz)) continue;
                    build(lv, a, cols, cx, cz);
                    done.chunks.add(key);
                    done.setDirty();
                    return;
                }
            }
        } catch (Exception ex) { IndComplex.LOG.error("[living] pier step failed", ex); }
    }
}
