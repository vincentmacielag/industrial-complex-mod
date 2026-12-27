/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.indcomplex.campus.Builds;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Slot;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Plans;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.land.PlotRoads;
import net.indcomplex.landsale.Area;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.SpawnerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * 043: blocks somebody built with (planks, bricks, concrete, beds, doors ...) on land for a launch site. ChunkLook only knows machines, chests
 * and signs, so a plain house was offered, paid for and then stood in the way. Loads no chunk for the look: others are read from the save.
 */
final class LaunchLook {
    private LaunchLook() {}

    private static final com.mojang.serialization.Codec<PalettedContainer<BlockState>> STATES = PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, BlockState.CODEC,
            PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());   // as ChunkSerializer has it

    record Hit(BlockPos at, Block block) {}
    /** hits stops at MOST */
    record Look(boolean waiting, List<Hit> hits) {}
    static final int MOST = 500;
    /** how far below the surface is looked: the survey reads about as deep */
    private static final int DEEP = 5;
    /** the builders start with up to this many blocks in the way of a building (campus/CrewRates.LEFT_LIMIT) */
    private static final int LIMIT = 24;

    private record Read(CompletableFuture<List<Hit>> file, long at) {}
    private static final Map<Long, Read> READS = new HashMap<>();
    static void forget() { READS.clear(); }

    /** what nature puts there and PlayerThings.natural does not name */
    private static final Set<Block> WILD = Set.of(Blocks.BEDROCK, Blocks.SEA_PICKLE, Blocks.AZALEA, Blocks.FLOWERING_AZALEA, Blocks.COCOA, Blocks.MAGMA_BLOCK, Blocks.MOSSY_COBBLESTONE,
            Blocks.MANGROVE_ROOTS, Blocks.TUFF, Blocks.BIG_DRIPLEAF, Blocks.BIG_DRIPLEAF_STEM, Blocks.SMALL_DRIPLEAF);
    /** the paint and paving the crew takes up itself (campus/Ground.OURS) */
    private static final Set<Block> OURS = Set.of(Blocks.GRAY_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.YELLOW_CONCRETE, Blocks.SMOOTH_STONE);

    private static boolean wild(BlockState s) {
        return PlayerThings.natural(s) || WILD.contains(s.getBlock()) || s.is(BlockTags.CORAL_BLOCKS) || s.is(BlockTags.CORALS) || s.is(BlockTags.WALL_CORALS);
    }
    /** wild, but not ground: looked through */
    private static boolean thin(BlockState s) {
        return s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || !s.blocksMotion();
    }

    /** One chunk, from the top down to DEEP blocks of ground in every column. sections.apply(section y) = null where there is only air. */
    private static List<Hit> scan(int cx, int cz, int lowest, int highest, IntFunction<PalettedContainer<BlockState>> sections) {
        List<Hit> out = new ArrayList<>();
        int[] soil = new int[256];
        int open = 256;
        for (int sy = highest; sy >= lowest && open > 0; sy--) {
            PalettedContainer<BlockState> c = sections.apply(sy);
            if (c == null) continue;
            for (int y = 15; y >= 0 && open > 0; y--) for (int i = 0; i < 256; i++) {
                if (soil[i] >= DEEP) continue;
                BlockState s = c.get(i & 15, y, i >> 4);
                if (s.isAir()) continue;
                if (wild(s)) { if (!thin(s) && ++soil[i] == DEEP) open--; continue; }
                // chests and the like are ChunkLook's: it knows which ones the world put there
                Block b = s.getBlock();
                if (b instanceof ChestBlock || b instanceof SpawnerBlock || b instanceof BrushableBlock) continue;
                if (out.size() < MOST) out.add(new Hit(new BlockPos((cx << 4) + (i & 15), (sy << 4) + y, (cz << 4) + (i >> 4)), b));
            }
        }
        return out;
    }
    static List<Hit> loaded(ChunkAccess ch) {
        int low = ch.getMinSection();
        return scan(ch.getPos().x, ch.getPos().z, low, ch.getMaxSection() - 1, sy -> ch.getSection(sy - low).hasOnlyAir() ? null : ch.getSection(sy - low).getStates());
    }
    /** a chunk as it lies in the save file; one that was never finished holds nothing of anybody */
    static List<Hit> saved(CompoundTag chunk) {
        if (!chunk.getString("Status").endsWith("full")) return List.of();
        Map<Integer, CompoundTag> at = new HashMap<>();
        ListTag l = chunk.getList("sections", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).contains("block_states")) at.put((int) l.getCompound(i).getByte("Y"), l.getCompound(i).getCompound("block_states"));
        if (at.isEmpty()) return List.of();
        return scan(chunk.getInt("xPos"), chunk.getInt("zPos"), java.util.Collections.min(at.keySet()), java.util.Collections.max(at.keySet()),
                sy -> at.containsKey(sy) ? STATES.parse(NbtOps.INSTANCE, at.get(sy)).result().orElse(null) : null);
    }

    static Look built(ServerLevel ow, Area a, Predicate<BlockPos> skip) {
        List<Hit> hits = new ArrayList<>();
        boolean waiting = false;
        long now = ow.getGameTime();
        READS.values().removeIf(r -> now - r.at > 400 || now < r.at);
        for (int cx = a.x0() >> 4; cx <= a.x1() >> 4 && hits.size() < MOST; cx++) for (int cz = a.z0() >> 4; cz <= a.z1() >> 4; cz++) {
            var ch = ow.getChunkSource().getChunkNow(cx, cz);
            List<Hit> found;
            if (ch != null) found = loaded(ch);
            else {
                int x = cx, z = cz;
                Read r = READS.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> new Read(ow.getChunkSource().chunkMap.read(new ChunkPos(x, z))
                        .thenApplyAsync(t -> t.map(LaunchLook::saved).orElse(List.of()), Util.backgroundExecutor()), now));
                if (!r.file.isDone()) { waiting = true; continue; }
                if (r.file.isCompletedExceptionally()) { READS.remove(ChunkPos.asLong(cx, cz)); waiting = true; continue; }
                found = r.file.join();
            }
            for (Hit h : found) {
                int x = h.at.getX(), z = h.at.getZ();
                if (x < a.x0() || x > a.x1() || z < a.z0() || z > a.z1() || hits.size() >= MOST || skip.test(h.at) || PlotRoads.onRoad(ow, x, z)) continue;
                hits.add(h);
            }
        }
        return new Look(waiting, hits);
    }

    static String inTheWay(ServerLevel lv, Order o) {
        Set<Long> logs = new java.util.HashSet<>();
        for (long l : o.logs) logs.add(l);
        Map<Long, Block> ground = new HashMap<>();   // the ground reserved for an add-on is the builders' own
        ConstructData.Site g = o.over > 0 ? ConstructData.get(lv).sites.get(o.over) : null;
        if (g != null) for (int k = 0; k < g.pos.size(); k++) ground.put(g.pos.get(k).asLong(), g.state.get(k).getBlock());
        int w = o.x1 - o.x0 + 1;
        for (Slot s : o.slots) {
            if (!s.kind.equals("building") || s.state == Slot.State.SKIPPED || s.state == Slot.State.DONE) continue;
            Plans.Plan plan = Builds.piece(lv, s.piece, s.tier, s.style, s.rot, s.cx, s.cz, s.floorY);
            if (plan == null) continue;
            int[] n = new int[2];
            BlockPos first = null;
            boolean thing = false;
            for (var e : plan.blocks.entrySet()) {
                BlockPos q = e.getKey();
                boolean low = q.getY() <= plan.floorY;
                if (low && e.getValue().isAir()) continue;
                BlockState now = lv.getBlockState(q);
                if (now.getBlock() == e.getValue().getBlock() || ground.get(q.asLong()) == now.getBlock()) continue;
                if (now.hasBlockEntity()) thing = true;
                else {
                    if (PlayerThings.natural(now) && thin(now) && !now.is(BlockTags.LOGS)) continue;
                    if (now.is(BlockTags.LOGS)) { if (logs.contains(q.asLong())) continue; }
                    else {
                        boolean in = q.getX() >= o.x0 && q.getX() <= o.x1 && q.getZ() >= o.z0 && q.getZ() <= o.z1;
                        boolean hard = !in || o.hard.get((q.getZ() - o.z0) * w + q.getX() - o.x0);
                        if (!hard && (PlayerThings.natural(now) || now.is(Blocks.BEDROCK) || low && OURS.contains(now.getBlock()))) continue;
                    }
                }
                if (first == null) first = q;
                n[low ? 0 : 1]++;
            }
            if (!thing && n[0] <= LIMIT && n[1] <= LIMIT) continue;
            var piece = Catalogue.piece(s.piece);
            return "Where the " + (piece == null ? "building" : piece.label()) + " goes " + (n[0] + n[1] == 1 ? "1 block is" : (n[0] + n[1]) + " blocks are") + " in the way, the first at " + first.toShortString()
                    + ". Take away what stands there, drop this order and start again: measuring is free.";
        }
        return "";
    }
}
