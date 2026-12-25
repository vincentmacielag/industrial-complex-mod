/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Config;
import net.indcomplex.factions.Canvas;
import net.indcomplex.factions.Soldier;
import net.indcomplex.routines.Switcher;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.SpawnRoads;
import net.indcomplex.world.arch.Tpl;
import net.indcomplex.world.plan.Plan;
import net.indcomplex.world.plan.PlanBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

final class GroundDig {
    private GroundDig() {}
    private static final int PLAYER_TICKS = 1200, DEEP = 4, TALL = 40, MARGIN = 4;
    private static final String[] FOLDERS = {null, "arch_old030", "arch_old030r"};

    private record Town(Plan plan, long seed, int x0, int y, int z0, int size, Rotation rot) {}

    /** What the town puts in the world, as far as it has been drawn: state per cell, and every block that may stand in a cell. */
    private static final class Design {
        final Map<BlockPos, BlockState> at = new HashMap<>();
        final Map<BlockPos, Set<Block>> any = new HashMap<>();
        boolean has(BlockPos p, Block b) { Set<Block> s = any.get(p); return s != null && s.contains(Switcher.plain(b)); }
        void add(BlockPos p, BlockState s) {
            at.putIfAbsent(p, s);
            any.computeIfAbsent(p, k -> new HashSet<>(2)).add(Switcher.plain(s.getBlock()));
        }
    }

    /** One template set of the town, drawn into memory only, inside clip (whose chunks must be loaded: a deferred canvas reads the level). */
    private static void draw(ServerLevel lv, Town t, BoundingBox clip, int set, Design out) {
        Canvas cv = new Canvas(lv, clip, t.x0, t.y, t.z0, t.size, t.size, t.rot, lv.getSeed()).defer();
        cv.skin = t.plan.nation;
        Tpl.oldFolder = FOLDERS[set];
        try { PlanBuilder.record(cv, t.plan, t.seed); }
        finally { Tpl.oldFolder = null; }
        cv.read((p, s) -> { if (!s.isAir()) out.add(p.immutable(), s); });
        if (set > 0) return;
        // the plan's own free blocks: what stood where the new market stalls are drawn over them
        Plan pl = t.plan;
        for (int i = 0; i + 3 < pl.cells.length; i += 4) raw(t, clip, out, pl.cells[i], pl.cells[i + 1], pl.cells[i + 2], pl.bpal[pl.cells[i + 3]]);
        for (int i = 0; i + 6 < pl.fills.length; i += 7)
            for (int x = pl.fills[i]; x <= pl.fills[i + 3]; x++) for (int y = pl.fills[i + 1]; y <= pl.fills[i + 4]; y++) for (int z = pl.fills[i + 2]; z <= pl.fills[i + 5]; z++)
                raw(t, clip, out, x, y, z, pl.bpal[pl.fills[i + 6]]);
    }

    private static void raw(Town t, BoundingBox clip, Design out, int x, int y, int z, String name) {
        BlockPos p = CityLots.pos(t.x0, t.y, t.z0, t.size, t.rot, x, y, z);
        if (!clip.isInside(p)) return;
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(name.split("\\[")[0]));
        if (b != Blocks.AIR) out.add(p, b.defaultBlockState());
    }

    static void site(ServerLevel ow, Plan plan, long seed, int cx, int y, int cz, int size, Rotation rot) {
        Town t = new Town(plan, seed, cx - size / 2, y, cz - size / 2, size, rot);
        freePeople(ow, t);
        if (!Config.digOldStreets()) return;
        List<ChunkPos> todo = new ArrayList<>();
        for (int x = t.x0 >> 4; x <= (t.x0 + size - 1) >> 4; x++) for (int z = t.z0 >> 4; z <= (t.z0 + size - 1) >> 4; z++) {
            ChunkPos c = new ChunkPos(x, z);
            if (SafeSwap.version(ow, key(t, c)) < 1) todo.add(c);
        }
        if (todo.isEmpty()) return;
        Design[] design = {null};
        ChunkPos[] at = {null};
        int[] drawn = {0}, tick = {0}, count = {0, 0, 0, 0, 0, 0, 0};   // removed, chunks left for a player, visited, columns dug, deepest, no town under, too deep
        long[] longest = {0};
        SpawnRoads.poll(() -> {
            if (!ow.getServer().isRunning()) return true;
            if (ow.getScoreboard().getObjective("indc_debris_hold") != null) return false;
            tick[0]++;
            ChunkPos next = at[0];
            if (next != null && !around(ow, next)) next = null;
            if (next == null && tick[0] % 2 == 0) for (ChunkPos c : todo) if (around(ow, c)) { next = c; break; }
            if (next == null) return false;
            if (!next.equals(at[0])) { at[0] = next; design[0] = new Design(); drawn[0] = 0; }
            long t0 = System.nanoTime();
            try {
                boolean visited = ow.getChunk(next.x, next.z).getInhabitedTime() > PLAYER_TICKS;
                if (!visited && drawn[0] < FOLDERS.length) {   // one template set per tick
                    draw(ow, t, new BoundingBox(next.getMinBlockX() - MARGIN, y, next.getMinBlockZ() - MARGIN,
                            next.getMaxBlockX() + MARGIN, y + TALL, next.getMaxBlockZ() + MARGIN), drawn[0]++, design[0]);
                } else {
                    if (visited) count[2]++;
                    else {
                        String sign = playerSign(ow, design[0], t, next);
                        if (sign != null) {
                            if (++count[1] <= 5) IndComplex.LOG.info("ground dig: chunk {} left as it is, something a player may have built at {}", next, sign);
                        } else dig(ow, design[0], t, next, count);
                    }
                    SafeSwap.done(ow, key(t, next), 1);
                    todo.remove(next);
                    at[0] = null;
                }
            } catch (Exception ex) { IndComplex.LOG.error("ground dig: site {} {} failed, tried again at the next start", cx, cz, ex); return true; }
            longest[0] = Math.max(longest[0], System.nanoTime() - t0);
            if (todo.isEmpty() || tick[0] % 400 == 0)
                IndComplex.LOG.info("ground dig: site {} {}: {} columns dug, {} blocks removed, deepest column {}, columns skipped: {} nothing of the town under them, {} deeper than {}; "
                        + "{} chunks left for a possible player build, {} visited, {} chunks still to load, longest tick {} ms",
                        cx, cz, count[3], count[0], count[4], count[5], count[6], DEEP, count[1], count[2], todo.size(), longest[0] / 1_000_000);
            return todo.isEmpty();
        });
    }

    /** With or without the setting: a soldier or seller of the town who stands in soil gets a small space dug free, once each. */
    private static void freePeople(ServerLevel ow, Town t) {
        AABB town = new AABB(t.x0, t.y + 1, t.z0, t.x0 + t.size, t.y + 4, t.z0 + t.size);
        int[] tick = {0};
        SpawnRoads.poll(() -> {
            if (!ow.getServer().isRunning()) return true;
            if (++tick[0] % 40 != 0) return false;
            for (Soldier s : ow.getEntitiesOfClass(Soldier.class, town)) {
                BlockPos at = s.blockPosition();
                String key = "unbury031:" + s.getUUID();
                if (SafeSwap.version(ow, key) >= 1 || !ground(ow.getBlockState(at)) && !ground(ow.getBlockState(at.above()))) continue;
                BoundingBox box = new BoundingBox(at.getX() - 1, at.getY(), at.getZ() - 1, at.getX() + 1, at.getY() + 2, at.getZ() + 1);
                if (!ow.hasChunksAt(box.minX() - 1, box.minZ() - 1, box.maxX() + 1, box.maxZ() + 1)) continue;
                try { unbury(ow, t, box); }
                catch (Exception ex) { IndComplex.LOG.error("ground dig: nothing freed at {}", at.toShortString(), ex); }
                SafeSwap.done(ow, key, 1);
            }
            return false;
        });
    }

    private static String key(Town t, ChunkPos c) { return "ground031:" + t.x0 + "_" + t.z0 + ":" + c.x + "_" + c.z; }

    /** The chunk and its eight neighbours are there (the check looks over the border). */
    private static boolean around(ServerLevel lv, ChunkPos c) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (lv.getChunkSource().getChunkNow(c.x + dx, c.z + dz) == null) return false;
        return lv.areEntitiesLoaded(c.toLong());
    }

    /** null = only nature and the town in this chunk (and 4 blocks round it); else where and what is not. */
    private static String playerSign(ServerLevel lv, Design d, Town t, ChunkPos c) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(), q = new BlockPos.MutableBlockPos();
        for (int x = c.getMinBlockX() - MARGIN; x <= c.getMaxBlockX() + MARGIN; x++)
            for (int z = c.getMinBlockZ() - MARGIN; z <= c.getMaxBlockZ() + MARGIN; z++)
                for (int y = t.y + 1; y <= t.y + TALL; y++) {
                    p.set(x, y, z);
                    BlockState s = lv.getBlockState(p);
                    if (s.isAir()) continue;
                    if (lv.getBlockEntity(p) != null) {
                        if (d.has(p, s.getBlock())) continue;
                        return p.toShortString() + " (container or block entity " + BuiltInRegistries.BLOCK.getKey(s.getBlock()) + ")";
                    }
                    if (d.has(p, s.getBlock()) || lamp(s)) continue;
                    boolean log = s.is(BlockTags.OVERWORLD_NATURAL_LOGS);
                    if (!log && !ground(s) && !nature(s)) return p.toShortString() + " (" + BuiltInRegistries.BLOCK.getKey(s.getBlock()) + ")";
                    q.set(x, y - 1, z);
                    boolean hollow = lv.getBlockState(q).isAir() && !d.any.containsKey(q) && !d.any.containsKey(p);
                    if (log) {
                        boolean lying = s.hasProperty(RotatedPillarBlock.AXIS) && s.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y;
                        if ((lying || hollow) && BlockPos.betweenClosedStream(p.offset(-3, -3, -3), p.offset(3, 3, 3)).noneMatch(n -> wildLeaf(lv.getBlockState(n))))
                            return p.toShortString() + " (logs without a crown)";
                    } else if (hollow && roofing(s)) return p.toShortString() + " (" + BuiltInRegistries.BLOCK.getKey(s.getBlock()) + " with air under it)";
                }
        return null;
    }

    /** Only a column with the town's own pavement, floor or lawn directly under the soil, and at most DEEP of it: hills and banks stay. */
    private static void dig(ServerLevel lv, Design d, Town t, ChunkPos c, int[] count) {
        List<Claim> claims = LotTrees.claims(PropertyData.get(lv));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = Math.max(c.getMinBlockX(), t.x0); x <= Math.min(c.getMaxBlockX(), t.x0 + t.size - 1); x++)
            for (int z = Math.max(c.getMinBlockZ(), t.z0); z <= Math.min(c.getMaxBlockZ(), t.z0 + t.size - 1); z++) {
                int deep = 0;   // how far up the ground goes
                while (deep <= DEEP) {
                    p.set(x, t.y + deep + 1, z);
                    BlockState s = lv.getBlockState(p);
                    if (s.isAir() || d.any.containsKey(p) || !ground(s) || s.is(BlockTags.LEAVES)) break;
                    deep++;
                }
                if (deep == 0) continue;
                p.set(x, t.y, z);
                if (!townGround(d, p, lv.getBlockState(p))) { count[5]++; continue; }
                if (deep > DEEP) { count[6]++; continue; }
                int gone = 0;
                boolean trunk = false;
                for (int k = 1; k <= (trunk ? TALL : DEEP + 1); k++) {
                    p.set(x, t.y + k, z);
                    BlockState s = lv.getBlockState(p);
                    if (s.isAir() || LotTrees.sold(claims, p)) break;
                    if (d.any.containsKey(p)) continue;
                    boolean log = s.is(BlockTags.OVERWORLD_NATURAL_LOGS);
                    if (!log && !ground(s) || foreign(lv, d, p)) break;
                    if (log) { trunk = true; lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS); }   // its leaves decay
                    else LotTrees.remove(lv, p.immutable(), Blocks.AIR.defaultBlockState(), claims);
                    gone++;
                }
                if (gone > 0) { count[0] += gone; count[3]++; count[4] = Math.max(count[4], deep); }
            }
    }

    /** The block at ground level is what the town put there (a lawn under soil has turned to dirt). */
    private static boolean townGround(Design d, BlockPos p, BlockState s) {
        if (s.isAir()) return false;
        if (d.has(p, s.getBlock())) return true;
        return s.is(Blocks.DIRT) && d.has(p, Blocks.GRASS_BLOCK);
    }

    /** What the dig takes away. */
    private static boolean ground(BlockState s) {
        return roofing(s) || s.is(Blocks.SNOW) || s.is(BlockTags.FLOWERS) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN)
                || s.is(Blocks.LARGE_FERN) || s.is(Blocks.DEAD_BUSH) || s.is(Blocks.VINE) || wildLeaf(s);
    }

    /** Solid ground: hanging over air it is somebody's roof unless the town explains it. */
    private static boolean roofing(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW_BLOCK);
    }

    /** Also natural, but never removed. */
    private static boolean nature(BlockState s) {
        return s.is(Blocks.WATER) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.BROWN_MUSHROOM)
                || s.is(Blocks.RED_MUSHROOM) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.BEE_NEST) || s.is(Blocks.ICE);
    }

    private static boolean wildLeaf(BlockState s) {
        return s.is(BlockTags.LEAVES) && s.hasProperty(BlockStateProperties.PERSISTENT) && !s.getValue(BlockStateProperties.PERSISTENT);
    }

    /** The mod's own lamps: the builder adds them by itself. */
    private static boolean lamp(BlockState s) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return id.getNamespace().equals(IndComplex.MODID) && id.getPath().startsWith("light_");
    }

    /** A block entity here or beside it that the town did not put there. */
    private static boolean foreign(ServerLevel lv, Design d, BlockPos p) {
        if (lv.getBlockEntity(p) != null) return true;
        for (Direction side : Direction.values()) {
            BlockPos q = p.relative(side);
            if (lv.getBlockEntity(q) != null && !d.has(q, lv.getBlockState(q).getBlock())) return true;
        }
        return false;
    }

    /** The stall swap, under its own key so towns that already drew it draw again: natural ground inside its own box goes first. */
    static void addStall(ServerLevel ow, Plan plan, long seed, String key, int version, BoundingBox box, SafeSwap.Plan stall) {
        SafeSwap.add(ow, key + ":dug", version, box, new SafeSwap.Plan() {
            public void draw(net.indcomplex.world.Canvas c) {
                SafeSwap.Frame f = stall.frame(box);
                unbury(ow, new Town(plan, seed, f.x(), f.y(), f.z(), f.sx(), f.rot()), box);
                stall.draw(c);
            }
            @Override public List<SafeSwap.Plan> old() { return stall.old(); }
            @Override public boolean ours(BlockPos p, Block plain) { return stall.ours(p, plain); }
            @Override public void after(ServerLevel lv) { stall.after(lv); }
            @Override public SafeSwap.Frame frame(BoundingBox b) { return stall.frame(b); }
            @Override public String would() { return stall.would(); }
        });
    }

    private static void unbury(ServerLevel lv, Town t, BoundingBox box) {
        BoundingBox clip = new BoundingBox(box.minX() - 1, t.y + 1, box.minZ() - 1, box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
        Design d = new Design();
        for (int i = 0; i < FOLDERS.length; i++) draw(lv, t, clip, i, d);
        List<Claim> claims = LotTrees.claims(PropertyData.get(lv));
        int gone = 0;
        for (int y = Math.max(box.minY(), t.y + 1); y <= box.maxY(); y++)
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), y, box.minZ(), box.maxX(), y, box.maxZ())) {
                BlockState s = lv.getBlockState(p);
                if (s.isAir() || !ground(s) || s.is(BlockTags.LEAVES) || d.any.containsKey(p) || LotTrees.sold(claims, p)
                        || lv.getChunkAt(p).getInhabitedTime() > PLAYER_TICKS || foreign(lv, d, p)) continue;
                LotTrees.remove(lv, p.immutable(), Blocks.AIR.defaultBlockState(), claims);
                gone++;
            }
        if (gone > 0) IndComplex.LOG.info("ground dig: {} {} {} freed of {} blocks", box.minX(), box.minY(), box.minZ(), gone);
    }
}
