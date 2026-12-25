/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.map.MapState;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * No pitch black streets or rooms in towns, whoever built them, and without more lantern blocks: every town chunk near a player is looked at three times
 * after it was built; a place someone can walk to that the real lamps do not reach gets one invisible light block above head height.
 * Pavement and rooms: at least about 5. Grass, sand and roofs: only enough that no monsters appear.
 */
public final class TownGlow {
    private TownGlow() {}
    private static final int PASSES = 3, GAP = 400;
    private static final LongArrayFIFOQueue QUEUE = new LongArrayFIFOQueue();
    private static final LongOpenHashSet QUEUED = new LongOpenHashSet();
    private static final Long2IntOpenHashMap LAST = new Long2IntOpenHashMap();
    private static int placed, chunks;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(TownGlow::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { QUEUE.clear(); QUEUED.clear(); LAST.clear(); placed = chunks = 0; });
    }

    /** ground height of the built place at this column, or MIN_VALUE */
    private static int ground(ServerLevel lv, int x, int z) {
        WorldData w = WorldData.get(lv);
        if (w.townBuilt) {
            BlockPos t = w.townCenter;
            if (x >= t.getX() - 270 && x <= t.getX() + 385 && z >= t.getZ() - 215 && z <= t.getZ() + 155) return t.getY();
        }
        NationMap m = NationMap.of(lv);
        if (m == null) return Integer.MIN_VALUE;
        NationMap.Site s = m.nearestSite(x, z, null, 200);
        if (s == null) return Integer.MIN_VALUE;
        int h = Math.max(s.size(), Math.max(s.w(), s.d())) / 2 + 2;
        if (Math.abs(x - s.x()) > h || Math.abs(z - s.z()) > h || !MapState.get(lv).built.contains(s.id())) return Integer.MIN_VALUE;
        return s.y();
    }

    private static void tick(ServerTickEvent.Post e) {
        ServerLevel lv = e.getServer().overworld(); int now = e.getServer().getTickCount();
        if (now % 100 == 37) {
            Done d = Done.get(lv);
            for (ServerPlayer p : lv.players()) {
                ChunkPos c = p.chunkPosition();
                for (int a = -7; a <= 7; a++) for (int b = -7; b <= 7; b++) {
                    long k = ChunkPos.asLong(c.x + a, c.z + b);
                    if (QUEUED.contains(k) || d.n.get(k) >= PASSES || LAST.containsKey(k) && now - LAST.get(k) < GAP) continue;
                    if (ground(lv, (c.x + a) * 16 + 8, (c.z + b) * 16 + 8) == Integer.MIN_VALUE) continue;
                    QUEUED.add(k); QUEUE.enqueue(k);
                }
            }
        }
        if (QUEUE.isEmpty() || now % 2 != 0) return;
        long k = QUEUE.dequeueLong(); QUEUED.remove(k);
        LevelChunk ch = lv.getChunkSource().getChunkNow(ChunkPos.getX(k), ChunkPos.getZ(k));
        if (ch == null) return;
        int g = ground(lv, ch.getPos().getMiddleBlockX(), ch.getPos().getMiddleBlockZ());
        if (g == Integer.MIN_VALUE) return;
        placed += light(lv, ch, g); chunks++;
        // flowers and seeds that popped off while the town was being built
        ChunkPos cp = ch.getPos();
        for (var it : lv.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(cp.getMinBlockX(), g - 6, cp.getMinBlockZ(), cp.getMaxBlockX() + 1, g + 60, cp.getMaxBlockZ() + 1)))
            if (it.getOwner() == null && it.getItem().getItem() instanceof net.minecraft.world.item.BlockItem bi && (bi.getBlock() instanceof net.minecraft.world.level.block.BushBlock || bi.getBlock() instanceof LeavesBlock)) it.discard();
        LAST.put(k, now); Done d = Done.get(lv); d.n.addTo(k, 1); d.setDirty();
        if (QUEUE.isEmpty()) IndComplex.LOG.info("townglow: {} chunk passes, {} soft lights so far", chunks, placed);
    }

    /** Lights the walkable cells of one chunk; returns how many light blocks were placed. */
    static int light(ServerLevel lv, LevelChunk ch, int ground) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(); List<int[]> mine = new ArrayList<>(); int n = 0, x0 = ch.getPos().getMinBlockX(), z0 = ch.getPos().getMinBlockZ();
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            int top = Math.min(ground + 80, ch.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) + 1), sky = ch.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            for (int y = ground - 3; y <= top; y++) {
                if (!open(lv, m.set(x, y, z)) || !open(lv, m.set(x, y + 1, z))) continue;
                BlockState f = lv.getBlockState(m.set(x, y - 1, z));
                if (f.getBlock() instanceof LeavesBlock || !f.getFluidState().isEmpty() || f.getCollisionShape(lv, m).isEmpty()) continue;
                boolean out = y >= sky, soft = out && (y > ground + 4 || f.is(BlockTags.DIRT) || f.is(BlockTags.SAND) || f.is(BlockTags.SNOW) || f.is(BlockTags.BASE_STONE_OVERWORLD));
                int min = soft ? 1 : 5, lvl = soft ? 7 : 12, have = lv.getBrightness(LightLayer.BLOCK, m.set(x, y, z));
                for (int[] q : mine) have = Math.max(have, q[3] - Math.abs(q[0] - x) - Math.abs(q[1] - y) - Math.abs(q[2] - z));
                if (have >= min) continue;
                // two steps ahead of the dark cell reaches further than right above it
                int bx = Math.min(x0 + 15, x + 2), bz = Math.min(z0 + 15, z + 2), by = y + 2;
                if (!free(lv, m.set(bx, by, bz)) || !open(lv, m.set(bx, y, bz)) || !open(lv, m.set(x + (bx - x) / 2, by, z + (bz - z) / 2))) { bx = x; bz = z; }
                if (!free(lv, m.set(bx, by, bz)) && !free(lv, m.set(bx, --by, bz))) continue;
                lv.setBlock(m.immutable(), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lvl), 2);
                mine.add(new int[]{bx, by, bz, lvl}); n++;
            }
        }
        return n;
    }
    private static boolean free(ServerLevel lv, BlockPos p) { return lv.getBlockState(p).isAir(); }
    private static boolean open(ServerLevel lv, BlockPos p) { BlockState s = lv.getBlockState(p); return s.isAir() || s.getFluidState().isEmpty() && s.getCollisionShape(lv, p).isEmpty(); }

    static final class Done extends SavedData {
        final Long2IntOpenHashMap n = new Long2IntOpenHashMap();
        static Done get(ServerLevel lv) { return lv.getDataStorage().computeIfAbsent(new Factory<>(Done::new, Done::load), "indcomplex_glow"); }
        static Done load(CompoundTag t, HolderLookup.Provider r) {
            Done d = new Done(); long[] k = t.getLongArray("k"); byte[] v = t.getByteArray("v");
            for (int i = 0; i < k.length && i < v.length; i++) d.n.put(k[i], v[i]);
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            long[] k = n.keySet().toLongArray(); byte[] v = new byte[k.length];
            for (int i = 0; i < k.length; i++) v[i] = (byte) n.get(k[i]);
            t.putLongArray("k", k); t.putByteArray("v", v); return t;
        }
    }
}
