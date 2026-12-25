/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.HashMap;
import java.util.Map;

public final class Ground {
    private Ground() { }

    /** How far a site's blend reaches past its footprint: callers widen their clip, chunk gate and structure box by this. */
    public static final int MARGIN = 48;
    /** Dev switch for before/after shots: env INDC_NOBLEND=1 turns the blend off. */
    public static final boolean OFF = System.getenv("INDC_NOBLEND") != null;
    private static final int W_MIN = 6, W_MAX = 44, TIDY = 4;

    public static java.util.function.BiPredicate<WorldGenLevel, int[]> harbour = (lv, r) -> false;

    public static final class Blend {
        final WorldGenLevel lv; final BoundingBox clip; final int floor; final boolean live; final int sea;
        private boolean landOnly;
        public java.util.function.BiConsumer<net.minecraft.core.BlockPos, BlockState> sink;
        private void put(net.minecraft.core.BlockPos p, BlockState s, int f) {
            if (keep != null && keep.test(p.getX(), p.getZ())) return;
            if (sink != null) sink.accept(p.immutable(), s); else lv.setBlock(p, s, f);
        }
        private java.util.function.BiPredicate<Integer, Integer> keep;
        /** Columns (x, z) that are never written. */
        public Blend keepOff(java.util.function.BiPredicate<Integer, Integer> columns) { this.keep = columns; return this; }
        /** Ports: never touch columns that were water (no sand pad in the sea). */
        public Blend landOnly() { this.landOnly = true; return this; }
        private final Map<Long, int[]> nat = new HashMap<>();   // key -> {top solid y, wasWet, surfId} (cached before the first edit)
        private final Map<Long, BlockState[]> natBlocks = new HashMap<>();

        public Blend(WorldGenLevel lv, BoundingBox clip, int floor) {
            this.lv = lv; this.clip = clip; this.floor = floor; this.live = lv instanceof ServerLevel;
            this.sea = lv.getLevel().getChunkSource().getGenerator().getSeaLevel();
        }

        /** Terrain materials only: columns topped by anything else belong to a building / road (another site) and are never blended. */
        public static boolean natural(BlockState s) { return isNatural(s); }
        public void clearTrees(int x, int z, int a) { removeTreesIn(x, z, a); }
        private static boolean isNatural(BlockState s) {
            return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.STONE_ORE_REPLACEABLES) || s.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                    || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SNOW) || s.is(BlockTags.ICE) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK)
                    || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE)
                    || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.AMETHYST_BLOCK);
        }

        private static boolean ground(BlockState s) {
            return s.blocksMotion() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.is(BlockTags.REPLACEABLE_BY_TREES) && !s.canBeReplaced();
        }

        private int[] natural(int x, int z) {
            long k = BlockPos.asLong(x, 0, z);
            int[] r = nat.get(k);
            if (r != null) return r;
            int y = lv.getHeight(live ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
            int min = clip.minY() + 1;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
            int guard = 0;
            while (y > min && guard++ < 60 && !ground(lv.getBlockState(p.setY(y)))) y--;
            boolean wet = !lv.getBlockState(p.setY(y + 1)).getFluidState().isEmpty();
            BlockState top = lv.getBlockState(p.setY(y)), under = lv.getBlockState(p.setY(y - 1));
            r = new int[]{y, wet ? 1 : 0, isNatural(top) ? 1 : 0};
            nat.put(k, r); natBlocks.put(k, new BlockState[]{top, under});
            return r;
        }

        private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState(), DIRT = Blocks.DIRT.defaultBlockState(),
                SAND = Blocks.SAND.defaultBlockState(), SANDSTONE = Blocks.SANDSTONE.defaultBlockState(),
                RSAND = Blocks.RED_SAND.defaultBlockState(), TERRA = Blocks.TERRACOTTA.defaultBlockState(), SNOW = Blocks.SNOW_BLOCK.defaultBlockState(),
                WATER = Blocks.WATER.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState();

        /** {surface, sub} for the new top of a column. */
        private BlockState[] surface(int x, int z, int t, boolean wet, BlockState[] ob) {
            BlockState o = ob[0];
            if (wet && t < sea - 1) return new BlockState[]{o, ob[1]};   // stays under water: keep the seabed material
            boolean soft = o.is(Blocks.GRASS_BLOCK) || o.is(Blocks.PODZOL) || o.is(Blocks.MYCELIUM) || o.is(Blocks.DIRT) || o.is(Blocks.COARSE_DIRT)
                    || o.is(Blocks.ROOTED_DIRT) || o.is(Blocks.MUD) || o.is(BlockTags.SAND) || o.is(BlockTags.TERRACOTTA) || o.is(Blocks.SNOW_BLOCK) || o.is(Blocks.DIRT_PATH);
            if (!wet && soft) {
                if (o.is(Blocks.DIRT_PATH)) return new BlockState[]{GRASS, DIRT};
                if (o.is(Blocks.SAND)) return new BlockState[]{o, SANDSTONE};
                if (o.is(Blocks.RED_SAND)) return new BlockState[]{o, Blocks.RED_SANDSTONE.defaultBlockState()};
                if (o.is(BlockTags.TERRACOTTA)) return new BlockState[]{o, o};
                if (o.is(Blocks.MUD)) return new BlockState[]{o, o};
                if (o.is(Blocks.SNOW_BLOCK)) return new BlockState[]{o, DIRT};
                return new BlockState[]{o, DIRT};
            }
            String b = lv.getBiome(new BlockPos(x, t, z)).unwrapKey().map(kk -> kk.location().getPath()).orElse("");
            boolean beach = wet && t <= sea + 2;
            if (b.contains("badlands") || b.contains("mesa")) return new BlockState[]{RSAND, TERRA};
            if (b.contains("desert") || beach || b.contains("beach")) return new BlockState[]{SAND, SANDSTONE};
            if (b.contains("snow") || b.contains("frozen") || b.contains("ice") || b.contains("grove") || b.contains("jagged")) return new BlockState[]{SNOW, DIRT};
            return new BlockState[]{GRASS, DIRT};
        }

        /** Blend the land around the world rectangle [rx1..rx2] x [rz1..rz2] (the pad, inclusive) down/up to the natural ground. */
        public void ring(int rx1, int rz1, int rx2, int rz2) { ring(rx1, rz1, rx2, rz2, 0, Long.MAX_VALUE); }

        /** ring() in pieces: from step `from` until the deadline (nanoTime). Returns the next step, -1 = finished. */
        public int ring(int rx1, int rz1, int rx2, int rz2, int from, long deadline) {
            if (OFF) return -1;
            if (harbour.test(lv, new int[]{rx1, rz1, rx2, rz2})) landOnly = true;
            int minx = Math.max(clip.minX(), rx1 - MARGIN), maxx = Math.min(clip.maxX(), rx2 + MARGIN);
            int minz = Math.max(clip.minZ(), rz1 - MARGIN), maxz = Math.min(clip.maxZ(), rz2 + MARGIN);
            if (minx > maxx || minz > maxz) return -1;
            int w = maxx - minx + 1, n = w * (maxz - minz + 1);
            for (int i = from; i < n; i++) {
                if (i > from && System.nanoTime() > deadline) return i;
                int x = minx + i % w, z = minz + i / w;
                int dx = Math.max(Math.max(rx1 - x, 0), x - rx2), dz = Math.max(Math.max(rz1 - z, 0), z - rz2);
                if (dx == 0 && dz == 0) continue;
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d >= MARGIN) continue;
                column(x, z, d);
                if (d <= TIDY && natural(x, z)[2] == 1) removeTreesIn(x, z, natural(x, z)[0]);
            }
            if (from < n && System.nanoTime() > deadline) return n;
            if (live && sink == null) risers(minx, minz, maxx, maxz);
            return -1;
        }

        /** Terrace steps: a dirt stripe on the side of every step looks like a cut bank; make those faces moss (green, never decays). */
        private void risers(int minx, int minz, int maxx, int maxz) {
            int w = maxx - minx + 1, dz = maxz - minz + 1; int[] top = new int[w * dz];
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int z = minz; z <= maxz; z++) for (int x = minx; x <= maxx; x++) top[(z - minz) * w + (x - minx)] = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            for (int z = minz; z <= maxz; z++) for (int x = minx; x <= maxx; x++) {
                int ty = top[(z - minz) * w + (x - minx)], low = ty;
                for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = x + o[0], nz = z + o[1];
                    if (nx < minx || nx > maxx || nz < minz || nz > maxz) continue;
                    low = Math.min(low, top[(nz - minz) * w + (nx - minx)]);
                }
                if (low >= ty || ty - low > 6) continue;
                if (!lv.getBlockState(p.set(x, ty, z)).is(Blocks.GRASS_BLOCK) || keep != null && keep.test(x, z)) continue;
                for (int k = ty - 1; k >= Math.max(low + 1, ty - 4); k--) {
                    BlockState b = lv.getBlockState(p.set(x, k, z));
                    if (b.is(Blocks.DIRT) || b.is(Blocks.COARSE_DIRT)) lv.setBlock(p, Blocks.MOSS_BLOCK.defaultBlockState(), 2);
                }
            }
        }

        private static boolean isRoad(BlockState s) {
            return s.is(Blocks.DIRT_PATH) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.COBBLESTONE_SLAB)
                    || s.is(Blocks.STONE_BRICK_SLAB) || s.is(Blocks.SPRUCE_PLANKS) || s.is(Blocks.SPRUCE_SLAB) || s.is(Blocks.SPRUCE_FENCE) || s.is(Blocks.STRIPPED_SPRUCE_LOG)
                    || s.is(Blocks.LANTERN) || s.is(Blocks.GRAVEL) || s.is(Blocks.COARSE_DIRT);
        }

        /** True if this column holds a road or bridge (surface block, or anything road-like above the seabed / ground). Natural gravel and coarse dirt count too: the road wins. */
        private boolean roadInColumn(int x, int z, int a) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, a, z);
            BlockState top = natBlocks.get(BlockPos.asLong(x, 0, z))[0];
            if (isRoad(top) && !(top.is(Blocks.GRAVEL) || top.is(Blocks.COARSE_DIRT)) ) return true;
            int hm = lv.getHeight(live ? Heightmap.Types.WORLD_SURFACE : Heightmap.Types.WORLD_SURFACE_WG, x, z);
            int hi = Math.min(clip.maxY(), Math.max(hm, a + 1));
            // bridge decks / lamps above the ground or water, and gravel or coarse dirt only when a road-like neighbour exists on the surface
            for (int y = Math.max(a + 1, hi - 8); y <= hi; y++) {
                BlockState s = lv.getBlockState(p.setY(y));
                if (isRoad(s) && !s.is(Blocks.GRAVEL) && !s.is(Blocks.COARSE_DIRT)) return true;
            }
            if (top.is(Blocks.GRAVEL) || top.is(Blocks.COARSE_DIRT)) {
                if (!wetCol(x, z)) {
                    int roadish = 0;
                    int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for (int[] d : nb) {
                        int nx = x + d[0], nz = z + d[1];
                        if (nx < clip.minX() || nx > clip.maxX() || nz < clip.minZ() || nz > clip.maxZ()) { roadish++; continue; }
                        int ny = lv.getHeight(live ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.OCEAN_FLOOR_WG, nx, nz) - 1;
                        BlockState ns = lv.getBlockState(p.set(nx, ny, nz));
                        if (ns.is(Blocks.GRAVEL) || ns.is(Blocks.COARSE_DIRT) || isRoad(ns)) roadish++;
                    }
                    return roadish >= 3;
                }
            }
            return false;
        }
        private boolean wetCol(int x, int z) { return natural(x, z)[1] == 1; }

        /** Remove whole trees that grow in a column that is about to be cut or buried: trunk logs plus the leaves around them. */
        private void removeTreesIn(int x, int z, int a) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, 0, z);
            int hi = Math.min(clip.maxY(), lv.getHeight(live ? Heightmap.Types.MOTION_BLOCKING : Heightmap.Types.WORLD_SURFACE_WG, x, z) + 1);
            for (int y = a + 1; y <= hi; y++) {
                if (!lv.getBlockState(p.set(x, y, z)).is(BlockTags.LOGS)) continue;
                java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>();
                java.util.HashSet<BlockPos> seen = new java.util.HashSet<>();
                BlockPos s0 = new BlockPos(x, y, z); q.add(s0); seen.add(s0);
                while (!q.isEmpty() && seen.size() < 120) {
                    BlockPos c = q.poll();
                    for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                        if ((dx | dy | dz) == 0) continue;
                        BlockPos n = c.offset(dx, dy, dz);
                        if (Math.abs(n.getX() - x) > 8 || Math.abs(n.getZ() - z) > 8 || n.getY() <= a || !clip.isInside(n) || seen.contains(n)) continue;
                        if (lv.getBlockState(n).is(BlockTags.LOGS)) { seen.add(n); q.add(n); }
                    }
                }
                for (BlockPos l : seen) {
                    for (int dx = -4; dx <= 4; dx++) for (int dy = -3; dy <= 4; dy++) for (int dz = -4; dz <= 4; dz++) {
                        BlockPos n = l.offset(dx, dy, dz);
                        if (!clip.isInside(n)) continue;
                        if (lv.getBlockState(n).is(BlockTags.LEAVES)) put(n, AIR, 2);
                    }
                }
                for (BlockPos l : seen) put(l, AIR, 2);
                return;
            }
        }

        private void column(int x, int z, double d) {
            int[] n = natural(x, z);
            int a = n[0], dh = floor - a;
            double w = Math.max(W_MIN, Math.min(W_MAX, 2.5 * Math.abs(dh)));
            if (d >= w) return;
            if (n[2] == 0) return;   // not natural ground: leave it alone
            boolean wet = n[1] == 1;
            if (wet && landOnly) return;
            if (roadInColumn(x, z, a)) return;   // roads / bridges built first always win
            double s = d / w; s = 0.6 * s + 0.4 * (s * s * (3 - 2 * s));   // mostly linear: steepest slope only ~1.2x the average
            int t = a + (int) Math.round(dh * (1 - s));
            BlockState[] sf = null;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, 0, z);
            if (t != a) removeTreesIn(x, z, a);
            int top = Math.max(a, t);
            if (t > a) {
                sf = surface(x, z, t, wet, natBlocks.get(BlockPos.asLong(x, 0, z)));
                for (int y = a + 1; y <= t; y++) put(p.setY(y), y == t ? sf[0] : sf[1], 2);
            } else if (t < a) {
                sf = surface(x, z, t, wet, natBlocks.get(BlockPos.asLong(x, 0, z)));
                for (int y = t + 1; y <= a; y++) put(p.setY(y), wet && y < sea ? WATER : AIR, 2);
                put(p.setY(t), sf[0], 2);
                put(p.setY(t - 1), sf[1], 2); put(p.setY(t - 2), sf[1], 2);
            }
            // trees, tall plants and anything else standing above the new surface
            int hm = lv.getHeight(live ? Heightmap.Types.MOTION_BLOCKING : Heightmap.Types.WORLD_SURFACE_WG, x, z);
            int upTo = Math.min(clip.maxY(), Math.max(hm, top) + 1);
            for (int y = t + 1; y <= upTo; y++) {
                p.setY(y);
                BlockState cur = lv.getBlockState(p);
                if (cur.isAir()) continue;
                if (!cur.getFluidState().isEmpty() && y < sea) continue;   // keep the sea / river
                if (cur.getFluidState().isEmpty() || y >= sea) put(p, wet && y < sea ? WATER : AIR, 2);
            }
        }
    }
}
