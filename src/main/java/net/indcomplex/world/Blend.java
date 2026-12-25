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
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;
import java.util.function.BiPredicate;

public final class Blend {
    private Blend() {}

    /** dev switch (/indcblend off): the wired builders then use their old behaviour, for before/after pictures */
    public static volatile boolean enabled = true;
    public enum Edge { NONE, HEDGE, FENCE }
    public enum Status { WAITING, WORKING, DONE, NONE }

    // ------------------------------------------------------------------------------------------------ spec
    public static final class Spec {
        public final String id;
        public final int x0, z0, x1, z1;   // the flat pad, inclusive block rectangle (the ring starts at its outside)
        public final int y;                // the pad's surface block (top block of the pad)
        public int minW = 6, maxW = 56;    // ring width limits in blocks
        public double flatness = 1.0;      // width multiplier on top of PI * dy (1 = slope at most 1:2)
        public Edge edge = Edge.NONE;
        public boolean plants = true, trees = true;
        public long seed = 7;
        /** columns that are never touched (claims, a link road that has its own grading, ...) */
        public BiPredicate<Integer, Integer> skip = (x, z) -> false;
        public Spec(String id, int x0, int z0, int x1, int z1, int y) { this.id = id; this.x0 = x0; this.z0 = z0; this.x1 = x1; this.z1 = z1; this.y = y; }
        public Spec width(int min, int max) { minW = min; maxW = max; return this; }
        public Spec edge(Edge e) { edge = e; return this; }
        public Spec skip(BiPredicate<Integer, Integer> s) { skip = s; return this; }
        public Spec seed(long s) { seed = s; return this; }
        int bx0() { return x0 - maxW - 2; } int bz0() { return z0 - maxW - 2; } int bx1() { return x1 + maxW + 2; } int bz1() { return z1 + maxW + 2; }
    }

    // ------------------------------------------------------------------------------------------------ persistence
    static final class Data extends SavedData {
        final Map<String, Set<Long>> pass1 = new HashMap<>(), pass2 = new HashMap<>();
        final Map<String, Map<Long, int[]>> cand = new HashMap<>();   // chunk -> planting candidates (lx | lz << 4 | f% << 8 | dy << 16 ...)
        final Set<String> complete = new HashSet<>();
        final Map<String, int[]> pendS = new HashMap<>(), pendR = new HashMap<>();   // queued by Blend.queue / queueRoad: {x0,z0,x1,z1,y,minW,maxW,edge,seed lo} / {sx,sy,sz,radius,width}
        final Map<String, int[]> roads = new HashMap<>();              // road id -> {tx, ty, tz} found, or {Integer.MIN_VALUE} for none
        static Data get(ServerLevel lv) { return lv.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_blend"); }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            ListTag c = new ListTag(); for (String s : complete) c.add(StringTag.valueOf(s)); t.put("complete", c);
            CompoundTag a = new CompoundTag(), b = new CompoundTag(), cd = new CompoundTag(), r = new CompoundTag();
            for (var e : pass1.entrySet()) a.put(e.getKey(), new LongArrayTag(e.getValue().stream().mapToLong(Long::longValue).toArray()));
            for (var e : pass2.entrySet()) b.put(e.getKey(), new LongArrayTag(e.getValue().stream().mapToLong(Long::longValue).toArray()));
            for (var e : cand.entrySet()) { CompoundTag m = new CompoundTag(); for (var q : e.getValue().entrySet()) m.put(Long.toString(q.getKey()), new IntArrayTag(q.getValue())); cd.put(e.getKey(), m); }
            for (var e : roads.entrySet()) r.put(e.getKey(), new IntArrayTag(e.getValue()));
            CompoundTag ps = new CompoundTag(), pr = new CompoundTag();
            for (var e : pendS.entrySet()) ps.put(e.getKey(), new IntArrayTag(e.getValue()));
            for (var e : pendR.entrySet()) pr.put(e.getKey(), new IntArrayTag(e.getValue()));
            t.put("pendS", ps); t.put("pendR", pr);
            t.put("p1", a); t.put("p2", b); t.put("cand", cd); t.put("roads", r);
            return t;
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data d = new Data();
            for (Tag s : t.getList("complete", Tag.TAG_STRING)) d.complete.add(s.getAsString());
            CompoundTag a = t.getCompound("p1"), b = t.getCompound("p2"), cd = t.getCompound("cand"), r = t.getCompound("roads");
            for (String k : a.getAllKeys()) { Set<Long> s = new HashSet<>(); for (long l : a.getLongArray(k)) s.add(l); d.pass1.put(k, s); }
            for (String k : b.getAllKeys()) { Set<Long> s = new HashSet<>(); for (long l : b.getLongArray(k)) s.add(l); d.pass2.put(k, s); }
            for (String k : cd.getAllKeys()) { Map<Long, int[]> m = new HashMap<>(); CompoundTag q = cd.getCompound(k); for (String c : q.getAllKeys()) m.put(Long.parseLong(c), q.getIntArray(c)); d.cand.put(k, m); }
            for (String k : r.getAllKeys()) d.roads.put(k, r.getIntArray(k));
            CompoundTag ps = t.getCompound("pendS"), pr = t.getCompound("pendR");
            for (String k : ps.getAllKeys()) d.pendS.put(k, ps.getIntArray(k));
            for (String k : pr.getAllKeys()) d.pendR.put(k, pr.getIntArray(k));
            return d;
        }
    }

    // ------------------------------------------------------------------------------------------------ fire-and-forget API for builders
    private static final Map<String, Spec> QS = new HashMap<>();
    private static final Map<String, Road> QR = new HashMap<>();
    /** ONE-LINE HOOK: grade the ring round a site that was just built. Survives a restart (the spec is saved; a skip predicate is not). Safe to call twice. */
    public static void queue(ServerLevel lv, Spec s) {
        if (!enabled) return;
        Data d = Data.get(lv);
        if (d.complete.contains(s.id) || d.pendS.containsKey(s.id)) return;
        QS.put(s.id, s);
        d.pendS.put(s.id, new int[]{s.x0, s.z0, s.x1, s.z1, s.y, s.minW, s.maxW, s.edge.ordinal(), (int) s.seed, s.plants ? 1 : 0, s.trees ? 1 : 0});
        d.setDirty();
    }
    /** ONE-LINE HOOK: pave a street from a site entrance to the nearest road (logs a warning when there is none). */
    public static void queueRoad(ServerLevel lv, Road r) {
        if (!enabled) return;
        Data d = Data.get(lv);
        if (d.roads.containsKey("road:" + r.id) && (d.roads.get("road:" + r.id).length == 1 || d.roads.get("road:" + r.id)[3] == 1) || d.pendR.containsKey(r.id)) return;
        QR.put(r.id, r);
        d.pendR.put(r.id, r.pad == null ? new int[]{r.sx, r.sy, r.sz, r.radius, r.width} : new int[]{r.sx, r.sy, r.sz, r.radius, r.width, r.pad[0], r.pad[1], r.pad[2]});
        d.setDirty();
    }
    /** called every tick by BlendCmd; only works on sites with a player within 250 blocks (never drags chunks in for far sites) */
    static void pump(ServerLevel lv, long tc) {
        Data d = Data.get(lv);
        if (d.pendS.isEmpty() && d.pendR.isEmpty()) return;
        for (var it = new ArrayList<>(d.pendS.entrySet()).iterator(); it.hasNext(); ) {
            var e = it.next(); int[] v = e.getValue();
            if (!nearPlayer(lv, (v[0] + v[2]) / 2, (v[1] + v[3]) / 2, 250 + (v[2] - v[0] + v[3] - v[1]) / 2)) continue;
            Spec s = QS.computeIfAbsent(e.getKey(), k -> { Spec n = new Spec(k, v[0], v[1], v[2], v[3], v[4]).width(v[5], v[6]).edge(Edge.values()[v[7]]).seed(v[8]); n.plants = v[9] == 1; n.trees = v[10] == 1; return n; });
            if (tc % 20 == 0) request(lv, s);
            if (tick(lv, s, 2_000_000L)) { d.pendS.remove(e.getKey()); QS.remove(e.getKey()); d.setDirty(); }
        }
        for (var e : new ArrayList<>(d.pendR.entrySet())) {
            int[] v = e.getValue();
            if (!nearPlayer(lv, v[0], v[2], 250)) continue;
            Road r = QR.computeIfAbsent(e.getKey(), k -> { Road n = new Road(k, v[0], v[1], v[2], v[3]).width(v[4]); return v.length == 8 ? n.careful(v[5], v[6], v[7]) : n; });
            Status st = tie(lv, r, 2_000_000L);
            if (st == Status.DONE || st == Status.NONE) { d.pendR.remove(e.getKey()); QR.remove(e.getKey()); d.setDirty(); }
        }
    }
    private static boolean nearPlayer(ServerLevel lv, int x, int z, int r) {
        for (var p : lv.players()) { double dx = p.getX() - x, dz = p.getZ() - z; if (dx * dx + dz * dz < (double) r * r) return true; }
        return false;
    }

    /** Op test hook: forget a site so it is graded again. */
    public static void reset(ServerLevel lv, String id) {
        CHUNKS.remove(id); QS.remove(id);
        Data d = Data.get(lv); d.complete.remove(id); d.pass1.remove(id); d.pass2.remove(id); d.cand.remove(id); d.roads.remove("road:" + id); d.setDirty();
    }
    public static boolean complete(ServerLevel lv, Spec s) { return Data.get(lv).complete.contains(s.id); }

    // ------------------------------------------------------------------------------------------------ chunk driver
    private static final Map<String, List<Long>> CHUNKS = new HashMap<>();
    private static List<Long> chunks(Spec s) {
        return CHUNKS.computeIfAbsent(s.id, k -> {
            // nearest to the pad first
            List<Long> l = new ArrayList<>();
            for (int cx = s.bx0() >> 4; cx <= s.bx1() >> 4; cx++) for (int cz = s.bz0() >> 4; cz <= s.bz1() >> 4; cz++) l.add(ChunkPos.asLong(cx, cz));
            return l;
        });
    }

    /** Asks the chunk system for every chunk of the ring (tickets last 60 s). True when all are loaded. Use only when nothing else keeps them loaded. */
    public static boolean request(ServerLevel lv, Spec s) { return ChunkGate.ready(lv, s.bx0() - 16, s.bz0() - 16, s.bx1() + 16, s.bz1() + 16); }

    /** Works on the ring for at most about nanos ns. Returns true once the whole ring (both passes) is finished. Cheap when finished. */
    public static boolean tick(ServerLevel lv, Spec s, long nanos) {
        Data d = Data.get(lv);
        if (d.complete.contains(s.id)) return true;
        long t0 = System.nanoTime();
        Set<Long> p1 = d.pass1.computeIfAbsent(s.id, k -> new HashSet<>()), p2 = d.pass2.computeIfAbsent(s.id, k -> new HashSet<>());
        List<Long> all = chunks(s);
        boolean work = false;
        for (long c : all) {
            int cx = ChunkPos.getX(c), cz = ChunkPos.getZ(c);
            if (!p1.contains(c)) {
                if (!around(lv, cx, cz)) { work = true; continue; }
                grade(lv, s, d, cx, cz);
                p1.add(c); d.setDirty(); work = true;
                if (System.nanoTime() - t0 > nanos) return false;
            }
        }
        for (long c : all) {
            if (p2.contains(c)) continue;
            int cx = ChunkPos.getX(c), cz = ChunkPos.getZ(c);
            boolean ready = around(lv, cx, cz);
            for (int dx = -1; dx <= 1 && ready; dx++) for (int dz = -1; dz <= 1; dz++) {
                long n = ChunkPos.asLong(cx + dx, cz + dz);
                if (!p1.contains(n) && inBox(s, cx + dx, cz + dz)) { ready = false; break; }
            }
            if (!ready) { work = true; continue; }
            decorate(lv, s, d, cx, cz);
            p2.add(c); d.setDirty();
            if (System.nanoTime() - t0 > nanos) return false;
        }
        if (!work && p1.size() >= all.size() && p2.size() >= all.size()) {
            d.complete.add(s.id); d.pass1.remove(s.id); d.pass2.remove(s.id); d.cand.remove(s.id); d.setDirty();
            IndComplex.LOG.info("[blend] {} finished", s.id);
            return true;
        }
        return false;
    }
    /** One-shot, never loads anything: grades + decorates the ring part of ONE chunk. For builders that already walk their chunks themselves
     *  (property/PlotDistricts). Returns false (do nothing, retry later) while the chunk or one of its 8 neighbours is not loaded. */
    public static boolean chunk(ServerLevel lv, Spec s, int cx, int cz) {
        if (!enabled || !around(lv, cx, cz)) return !enabled;
        Data d = Data.get(lv);
        grade(lv, s, d, cx, cz);
        decorate(lv, s, d, cx, cz);
        return true;
    }
    public static boolean loaded3x3(ServerLevel lv, int cx, int cz) { return around(lv, cx, cz); }
    private static boolean inBox(Spec s, int cx, int cz) { return cx >= s.bx0() >> 4 && cx <= s.bx1() >> 4 && cz >= s.bz0() >> 4 && cz <= s.bz1() >> 4; }
    private static boolean around(ServerLevel lv, int cx, int cz) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!ChunkGate.hasChunk(lv, cx + dx, cz + dz)) return false;
        return true;
    }

    // ------------------------------------------------------------------------------------------------ ground reading
    /** Natural ground: soil, sand, stone, gravel, clay, terracotta, snow, ice. Anything else in the ground was built. */
    public static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.ICE)
                || s.is(BlockTags.SNOW) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.PACKED_ICE)
                || s.is(Blocks.DIRT_PATH) || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.TUFF) || s.is(Blocks.BASALT);
    }
    private static boolean isTree(BlockState s) { return s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES); }
    /** things that stand on the ground and may be cleared: air, plants, snow layers, trees */
    private static boolean above(BlockState s) {
        if (s.isAir() || s.canBeReplaced() || isTree(s) || s.is(Blocks.SNOW)) return true;
        Block b = s.getBlock();
        return b instanceof BushBlock || b instanceof VineBlock || b instanceof CactusBlock || b instanceof SugarCaneBlock || b instanceof BambooStalkBlock
                || b instanceof BambooSaplingBlock || b instanceof SweetBerryBushBlock || s.is(BlockTags.FLOWERS) || s.is(BlockTags.CROPS) || b instanceof MushroomBlock
                || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.COCOA) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM);
    }
    private static boolean wetAt(ServerLevel lv, BlockPos.MutableBlockPos m, int x, int y, int z) { return !lv.getBlockState(m.set(x, y, z)).getFluidState().isEmpty(); }

    /** y of the natural ground block of a column, or MIN_VALUE when the column is water / built / not loadable. out[0] = number of tree or plant blocks found above. */
    private static int ground(ServerLevel lv, int x, int z, BlockPos.MutableBlockPos m, boolean[] snowTop) {
        int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        int minY = lv.getMinBuildHeight();
        snowTop[0] = false;
        while (y > minY + 2) {
            BlockState st = lv.getBlockState(m.set(x, y, z));
            if (!st.getFluidState().isEmpty()) return Integer.MIN_VALUE;   // water: natural water stays
            if (!above(st)) break;
            if (st.is(Blocks.SNOW)) snowTop[0] = true;
            y--;
        }
        return natural(lv.getBlockState(m.set(x, y, z))) ? y : Integer.MIN_VALUE;
    }

    /** the ground family of a ground block: {top, under} */
    private static BlockState[] family(BlockState gs, boolean snowy) {
        Block b = gs.getBlock();
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        if (b == Blocks.GRASS_BLOCK || b == Blocks.PODZOL || b == Blocks.MYCELIUM || b == Blocks.MOSS_BLOCK || b == Blocks.ROOTED_DIRT)
            return new BlockState[]{b == Blocks.GRASS_BLOCK ? Blocks.GRASS_BLOCK.defaultBlockState() : gs, dirt};
        if (b == Blocks.SAND) return new BlockState[]{gs, Blocks.SANDSTONE.defaultBlockState()};
        if (b == Blocks.RED_SAND) return new BlockState[]{gs, Blocks.RED_SANDSTONE.defaultBlockState()};
        if (b == Blocks.SNOW_BLOCK || b == Blocks.POWDER_SNOW) return new BlockState[]{Blocks.SNOW_BLOCK.defaultBlockState(), dirt};
        if (b == Blocks.COARSE_DIRT || b == Blocks.DIRT || b == Blocks.DIRT_PATH || b == Blocks.GRAVEL || b == Blocks.CLAY) return new BlockState[]{b == Blocks.DIRT_PATH ? dirt : gs, dirt};
        if (gs.is(BlockTags.TERRACOTTA)) return new BlockState[]{gs, gs};
        if (b == Blocks.SANDSTONE || b == Blocks.RED_SANDSTONE) return new BlockState[]{gs, gs};
        if (gs.is(BlockTags.ICE)) return new BlockState[]{gs, Blocks.PACKED_ICE.defaultBlockState()};
        BlockState st = Blocks.STONE.defaultBlockState();
        return new BlockState[]{gs.is(BlockTags.BASE_STONE_OVERWORLD) ? gs : st, st};
    }

    /** Ring width for a natural height difference. */
    static int width(Spec s, int dy) { return Math.max(s.minW, Math.min(s.maxW, (int) Math.ceil(Math.PI * dy * s.flatness))); }
    static double dist(Spec s, int x, int z) {
        int dx = Math.max(Math.max(s.x0 - x, x - s.x1), 0), dz = Math.max(Math.max(s.z0 - z, z - s.z1), 0);
        return Math.hypot(dx, dz);
    }
    private static double h(long seed, int x, int z, int salt) {
        long v = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + z * 0x165667B19E3779F9L + salt * 0x27D4EB2F165667C5L;
        v ^= v >>> 33; v *= 0xFF51AFD7ED558CCDL; v ^= v >>> 33; v *= 0xC4CEB9FE1A85EC53L; v ^= v >>> 33;
        return (v >>> 11) * (1.0 / (1L << 53));
    }

    // ------------------------------------------------------------------------------------------------ pass 1: grade
    private static void grade(ServerLevel lv, Spec s, Data data, int cx, int cz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int sea = ChunkGate.sea(lv);
        boolean[] snow = new boolean[1];
        Map<Long, int[]> cand = data.cand.computeIfAbsent(s.id, k -> new HashMap<>());
        List<Integer> cl = new ArrayList<>();
        int minY = lv.getMinBuildHeight(), maxY = lv.getMaxBuildHeight() - 6;
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            double d = dist(s, x, z);
            if (d <= 0 || d >= s.maxW) continue;
            if (s.skip.test(x, z)) continue;
            int g = ground(lv, x, z, m, snow);
            if (g == Integer.MIN_VALUE) continue;
            int dy = Math.abs(g - s.y);
            int W = width(s, dy);
            double f = d / W;
            int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            int t = g;
            if (f < 1) t = (int) Math.round(s.y + (g - s.y) * (0.5 - 0.5 * Math.cos(Math.PI * f)));
            // never dig below the sea; keep a soft shore: next to water the bank is not higher than a beach
            if (t < sea + 1 && g >= sea + 1) t = sea + 1;
            boolean shore = false;
            for (Direction dir : Direction.Plane.HORIZONTAL) if (wetAt(lv, m, x + dir.getStepX(), g + 1, z + dir.getStepZ())) shore = true;
            if (shore && t > g) t = Math.min(t, Math.max(g, sea + 1));
            t = Math.max(minY + 4, Math.min(maxY, t));
            BlockState gs = lv.getBlockState(m.set(x, g, z));
            if (t == g) {
                // untouched ground; only a record for the plant pass when the ring is still steep here
                continue;
            }
            // trees touching this column go whole
            for (int y = g + 1; y <= top; y++) { if (isTree(lv.getBlockState(m.set(x, y, z)))) removeTree(lv, m.immutable()); }
            for (int y = g + 1; y <= top; y++) { if (!lv.getBlockState(m.set(x, y, z)).isAir()) lv.setBlock(m, Blocks.AIR.defaultBlockState(), 18); }
            BlockState[] fam = family(gs, snow[0]);
            boolean stonyTop = fam[0].is(BlockTags.BASE_STONE_OVERWORLD);
            if (t > g) {
                for (int y = g; y < t; y++) lv.setBlock(m.set(x, y, z), y < t - 4 && !stonyTop ? Blocks.STONE.defaultBlockState() : fam[1], 18);
                lv.setBlock(m.set(x, t, z), fam[0], 18);
            } else {
                for (int y = g; y > t; y--) lv.setBlock(m.set(x, y, z), Blocks.AIR.defaultBlockState(), 18);
                BlockState keep = lv.getBlockState(m.set(x, t, z));
                // the cut face shows what lay under the surface: put the surface family back on top, keep stone on stony ground
                if (keep.is(BlockTags.BASE_STONE_OVERWORLD) && stonyTop) lv.setBlock(m, fam[0], 18); else lv.setBlock(m, fam[0], 18);
                for (int y = t - 1; y >= t - 2; y--) { BlockState k = lv.getBlockState(m.set(x, y, z)); if (!k.isAir() && !k.is(BlockTags.BASE_STONE_OVERWORLD) && !k.is(Blocks.STONE)) lv.setBlock(m, fam[1], 18); }
            }
            if (snow[0] && (fam[0].is(Blocks.GRASS_BLOCK) || fam[0].is(Blocks.PODZOL) || fam[0].is(Blocks.SNOW_BLOCK) || fam[0].is(Blocks.DIRT)))
                if (lv.getBlockState(m.set(x, t + 1, z)).isAir()) lv.setBlock(m, Blocks.SNOW.defaultBlockState(), 18);
            cl.add(((x & 15) | ((z & 15) << 4)) | (Math.min(99, (int) (f * 100)) << 8) | ((t - g + 128) << 16) | ((fam[0].is(Blocks.SNOW_BLOCK) || snow[0] ? 1 : 0) << 25));
        }
        if (!cl.isEmpty()) cand.put(ChunkPos.asLong(cx, cz), cl.stream().mapToInt(Integer::intValue).toArray());
    }

    /** removes a whole tree: connected logs and leaves (26-neighbourhood), only inside loaded chunks, at most 900 blocks */
    private static void removeTree(ServerLevel lv, BlockPos start) {
        ArrayDeque<BlockPos> q = new ArrayDeque<>(); Set<BlockPos> seen = new HashSet<>();
        q.add(start); seen.add(start);
        BlockState air = Blocks.AIR.defaultBlockState();
        int n = 0;
        while (!q.isEmpty() && n < 900) {
            BlockPos p = q.poll();
            BlockState st = lv.getBlockState(p);
            if (!isTree(st)) continue;
            lv.setBlock(p, air, 18); n++;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                BlockPos nb = p.offset(dx, dy, dz);
                if (!seen.add(nb) || !ChunkGate.hasBlock(lv, nb.getX(), nb.getZ())) continue;
                if (isTree(lv.getBlockState(nb))) q.add(nb);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ pass 2: plants, trees, edge
    private static void decorate(ServerLevel lv, Spec s, Data data, int cx, int cz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Map<Long, int[]> cand = data.cand.get(s.id);
        int[] cl = cand == null ? null : cand.remove(ChunkPos.asLong(cx, cz));
        if (cl != null && (s.plants || s.trees)) for (int e : cl) {
            int x = (cx << 4) + (e & 15), z = (cz << 4) + ((e >> 4) & 15), f = (e >> 8) & 127, snowy = (e >> 25) & 1;
            if (f < 50) continue;
            int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            BlockState gs = lv.getBlockState(m.set(x, y, z));
            if (!lv.getBlockState(m.set(x, y + 1, z)).isAir()) continue;
            double r = h(s.seed, x, z, 1);
            if (s.trees && r < 0.012 && f >= 62 && (gs.is(Blocks.GRASS_BLOCK) || gs.is(Blocks.PODZOL)) && snowy == 0) { tree(lv, x, y + 1, z, gs.is(Blocks.PODZOL), h(s.seed, x, z, 2)); continue; }
            if (!s.plants) continue;
            double q = h(s.seed, x, z, 3);
            BlockState plant = null;
            if (gs.is(Blocks.GRASS_BLOCK)) plant = q < 0.20 ? Blocks.SHORT_GRASS.defaultBlockState() : q < 0.215 ? Blocks.FERN.defaultBlockState() : q < 0.23 ? (h(s.seed, x, z, 4) < .5 ? Blocks.DANDELION : Blocks.CORNFLOWER).defaultBlockState() : null;
            else if (gs.is(Blocks.PODZOL)) plant = q < 0.12 ? Blocks.FERN.defaultBlockState() : q < 0.2 ? Blocks.SHORT_GRASS.defaultBlockState() : null;
            else if (gs.is(Blocks.SAND) || gs.is(Blocks.RED_SAND)) plant = q < 0.012 ? Blocks.DEAD_BUSH.defaultBlockState() : null;
            if (plant != null) lv.setBlock(m.set(x, y + 1, z), plant, 18);
        }
        if (s.edge != Edge.NONE) {
            for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
                double d = dist(s, x, z);
                if (d < 1 || d >= 2 || s.skip.test(x, z)) continue;
                int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                if (lv.getBlockState(m.set(x, y, z)).is(Blocks.SNOW)) y--;
                BlockState gs = lv.getBlockState(m.set(x, y, z));
                if (!natural(gs) || !(lv.getBlockState(m.set(x, y + 1, z)).isAir() || lv.getBlockState(m).is(Blocks.SNOW)) || nearRoad(lv, s, m, x, y, z)) continue;
                if (s.edge == Edge.HEDGE) {
                    BlockState leaf = Blocks.AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                    lv.setBlock(m.set(x, y + 1, z), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), 18);
                    if (h(s.seed, x, z, 5) < 0.6) lv.setBlock(m.set(x, y + 2, z), leaf == null ? Blocks.AIR.defaultBlockState() : Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), 18);
                } else {
                    lv.setBlock(m.set(x, y + 1, z), Blocks.SPRUCE_FENCE.defaultBlockState(), 18);
                }
            }
        }
    }
    private static boolean nearRoad(ServerLevel lv, Spec s, BlockPos.MutableBlockPos m, int x, int y, int z) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (x + dx >= s.x0 && x + dx <= s.x1 && z + dz >= s.z0 && z + dz <= s.z1) continue;   // the pad itself is no road
            int yy = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz) - 1;
            if (isRoad(lv.getBlockState(m.set(x + dx, yy, z + dz)))) return true;
        }
        return false;
    }

    /** a small round tree (oak / birch) or a spruce; leaves persistent so nothing decays */
    private static void tree(ServerLevel lv, int x, int y, int z, boolean spruce, double r) {
        Block log = spruce ? Blocks.SPRUCE_LOG : r < 0.25 ? Blocks.BIRCH_LOG : Blocks.OAK_LOG;
        Block leaf = spruce ? Blocks.SPRUCE_LEAVES : r < 0.25 ? Blocks.BIRCH_LEAVES : Blocks.OAK_LEAVES;
        BlockState L = leaf.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int h = 4 + (int) (r * 3) % 3;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (!ChunkGate.hasBlock(lv, x + dx, z + dz)) return;
        for (int i = 0; i < h; i++) lv.setBlock(m.set(x, y + i, z), log.defaultBlockState(), 18);
        if (spruce) {
            for (int i = 0; i < h; i++) { int rad = (i % 2 == 0 ? 2 : 1); if (i < 2) continue; leaves(lv, m, x, y + i, z, Math.min(2, (h - i + 1) / 2 + (i == 2 ? 1 : 0)), L); }
            lv.setBlock(m.set(x, y + h, z), L, 18);
        } else {
            leaves(lv, m, x, y + h - 2, z, 2, L); leaves(lv, m, x, y + h - 1, z, 2, L); leaves(lv, m, x, y + h, z, 1, L);
            lv.setBlock(m.set(x, y + h + 1, z), L, 18);
            lv.setBlock(m.set(x, y + h - 1, z), log.defaultBlockState(), 18); lv.setBlock(m.set(x, y + h, z), log.defaultBlockState(), 18);
        }
    }
    private static void leaves(ServerLevel lv, BlockPos.MutableBlockPos m, int cx, int y, int cz, int rad, BlockState L) {
        for (int dx = -rad; dx <= rad; dx++) for (int dz = -rad; dz <= rad; dz++) {
            if (Math.abs(dx) == rad && Math.abs(dz) == rad && rad > 1) continue;
            if (lv.getBlockState(m.set(cx + dx, y, cz + dz)).isAir()) lv.setBlock(m, L, 18);
        }
    }

    // ------------------------------------------------------------------------------------------------ road tie-in
    public static final BlockState ASPHALT = Blocks.GRAY_CONCRETE.defaultBlockState(), LINE = Blocks.WHITE_CONCRETE.defaultBlockState(),
            WALK = Blocks.SMOOTH_STONE.defaultBlockState(), POST = Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState(), LAMP = Blocks.LANTERN.defaultBlockState();
    public static boolean isRoad(BlockState s) { return s.is(Blocks.GRAY_CONCRETE) || s.is(Blocks.BLACK_CONCRETE); }

    /** A street from the site entrance to the nearest existing road block. */
    public static final class Road {
        public final String id; public final int sx, sy, sz, radius; public int width = 7; public boolean lamps = true;
        BiPredicate<Integer, Integer> avoid = (x, z) -> false;   // columns of the site itself: the search ignores road blocks there
        public Road(String id, int sx, int sy, int sz, int radius) { this.id = id; this.sx = sx; this.sy = sy; this.sz = sz; this.radius = radius; }
        public Road width(int w) { width = w; return this; }
        public Road avoid(BiPredicate<Integer, Integer> a) { avoid = a; return this; }
        List<int[]> path;   // {x, y, z}
        Map<Long, List<int[]>> chunkCols;
        int[] pad;          // careful street (old world): {centre x, centre z, half} of the site it leaves; null = a new town
        final Set<Long> trees = new HashSet<>();   // careful: tree blocks already found to be a real tree
        /** For a street laid into a world people live in: no claim box, and in chunks a player has spent time in only wild ground. */
        public Road careful(int cx, int cz, int half) { pad = new int[]{cx, cz, half}; return avoid((x, z) -> Math.abs(x - cx) <= half && Math.abs(z - cz) <= half); }
    }

    // ------------------------------------------------------------------------------------------------ careful streets
    private static boolean claimed(ServerLevel lv, int x, int z) {
        var d = net.indcomplex.property.PropertyData.get(lv);
        for (var list : List.of(d.lots.values(), d.deeds, d.exts)) for (var c : list)
            if (x >= c.x0 - 2 && x <= c.x1 + 2 && z >= c.z0 - 2 && z <= c.z1 + 2) return true;
        return false;
    }
    private static boolean wildPlant(BlockState s) {
        return s.isAir() || s.canBeReplaced() || s.is(Blocks.SNOW) || s.is(BlockTags.FLOWERS) || s.getBlock() instanceof MushroomBlock;
    }
    /** May this column of a careful street be graded? The site's own pad always. */
    private static boolean blocked(ServerLevel lv, Road r, int x, int z) {
        if (net.indcomplex.core.Planned.onLand(x, z, r.sx, r.sz)) return true;   // another site's planned land: the road stops short
        if (r.pad == null || r.avoid.test(x, z)) return false;
        if (claimed(lv, x, z)) return true;
        var chunk = lv.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return true;
        if (chunk.getInhabitedTime() <= 1200) return false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > lv.getMinBuildHeight() + 2; y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (!s.getFluidState().isEmpty()) return false;
            if (isTree(s)) { if (!realTree(lv, r, m.immutable())) return true; continue; }
            if (wildPlant(s)) continue;
            if (isRoad(s)) return false;
            if (s.is(WALK.getBlock()) || s.is(LINE.getBlock()) || s.is(POST.getBlock()) || s.is(LAMP.getBlock())) {   // the kerb or a lamp of a street that is there
                for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++)
                    if (isRoad(lv.getBlockState(new BlockPos(x + dx, lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz) - 1, z + dz)))) return false;
                return true;
            }
            return !natural(s) || s.is(Blocks.DIRT_PATH);
        }
        return false;
    }
    /** Logs and leaves that hang together, with leaves, nothing built against the wood and no part in a claim. */
    private static boolean realTree(ServerLevel lv, Road r, BlockPos start) {
        if (r.trees.contains(start.asLong())) return true;
        ArrayDeque<BlockPos> q = new ArrayDeque<>(); Set<BlockPos> seen = new HashSet<>();
        q.add(start); seen.add(start);
        boolean log = false, leaf = false, wild = false;
        List<Long> all = new ArrayList<>();
        while (!q.isEmpty() && all.size() < 900) {
            BlockPos p = q.poll();
            BlockState st = lv.getBlockState(p);
            if (claimed(lv, p.getX(), p.getZ())) return false;
            all.add(p.asLong());
            if (st.is(BlockTags.LOGS)) {
                log = true;
                for (Direction dir : Direction.values()) {
                    BlockState n = lv.getBlockState(p.relative(dir));
                    if (!isTree(n) && !wildPlant(n) && !(natural(n) && !n.is(Blocks.DIRT_PATH)) && !n.is(Blocks.BEE_NEST) && !n.is(Blocks.COCOA)) return false;
                }
            } else {
                leaf = true;
                if (st.hasProperty(LeavesBlock.PERSISTENT) && !st.getValue(LeavesBlock.PERSISTENT)) wild = true;
            }
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos nb = p.offset(dx, dy, dz);
                if (!seen.add(nb) || !ChunkGate.hasBlock(lv, nb.getX(), nb.getZ())) continue;
                if (isTree(lv.getBlockState(nb))) q.add(nb);
            }
        }
        if (!leaf || !(log || wild)) return false;
        r.trees.addAll(all);
        return true;
    }
    /** How many points of a careful street can be built: it ends before the first one whose street or kerb is blocked. */
    private static int clearRun(ServerLevel lv, Road r) {
        int hw = r.width / 2;
        for (int i = 0; i < r.path.size(); i++) {
            int[] p = r.path.get(i);
            for (int dx = -hw; dx <= hw; dx++) for (int dz = -hw; dz <= hw; dz++) if (blocked(lv, r, p[0] + dx, p[2] + dz)) return i;
        }
        return r.path.size();
    }

    /** One call per server tick (cheap when finished). NONE = there is no road within the radius (nothing was built). */
    public static Status tie(ServerLevel lv, Road r, long nanos) {
        Data d = Data.get(lv);
        String key = "road:" + r.id;
        int[] found = d.roads.get(key);
        if (found != null && found.length == 1) return Status.NONE;
        if (found != null && found.length >= 4 && found[3] == 1) return Status.DONE;
        int m = r.radius + (r.pad == null ? 0 : 10);
        if (!ChunkGate.ready(lv, r.sx - m, r.sz - m, r.sx + m, r.sz + m)) return Status.WAITING;
        if (found == null) {
            int[] t = findRoad(lv, r);
            if (t == null) { d.roads.put(key, new int[]{Integer.MIN_VALUE}); d.setDirty(); IndComplex.LOG.warn("[blend] no road within {} blocks of {} ({},{})", r.radius, r.id, r.sx, r.sz); return Status.NONE; }
            found = new int[]{t[0], t[1], t[2], 0}; d.roads.put(key, found); d.setDirty();
        }
        if (r.path == null) r.path = plan(lv, r, found[0], found[1], found[2]);
        if (r.pad != null) {   // worked out once, before the first block, and kept across restarts
            if (found.length == 4) {
                found = new int[]{found[0], found[1], found[2], 0, clearRun(lv, r)}; d.roads.put(key, found); d.setDirty();
                if (found[4] < r.path.size()) IndComplex.LOG.info("[blend] road {} stops after {} of {} blocks: a claim or a build is in the way", r.id, found[4], r.path.size());
            }
            if (found[4] < r.path.size()) r.path = new ArrayList<>(r.path.subList(0, found[4]));
        }
        Set<Long> done = d.pass1.computeIfAbsent(key, k -> new HashSet<>());
        if (r.chunkCols == null) r.chunkCols = byChunk(r);
        Map<Long, List<int[]>> byChunk = r.chunkCols;
        long t0 = System.nanoTime();
        for (var e : byChunk.entrySet()) {
            long c = e.getKey();
            if (done.contains(c)) continue;
            if (!around(lv, ChunkPos.getX(c), ChunkPos.getZ(c))) continue;
            paveChunk(lv, r, e.getValue(), found);
            done.add(c); d.setDirty();
            if (System.nanoTime() - t0 > nanos) return Status.WORKING;
        }
        if (done.size() >= byChunk.size()) { found[3] = 1; d.pass1.remove(key); d.setDirty(); IndComplex.LOG.info("[blend] road {} paved to {},{}", r.id, found[0], found[2]); return Status.DONE; }
        return Status.WORKING;
    }

    private static int[] findRoad(ServerLevel lv, Road r) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int best = Integer.MAX_VALUE; int[] res = null;
        for (int dx = -r.radius; dx <= r.radius; dx++) for (int dz = -r.radius; dz <= r.radius; dz++) {
            int dd = dx * dx + dz * dz;
            if (dd >= best || dd > r.radius * r.radius) continue;
            int x = r.sx + dx, z = r.sz + dz;
            if (r.avoid.test(x, z)) continue;
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            if (isRoad(lv.getBlockState(m.set(x, y, z)))) { best = dd; res = new int[]{x, y, z}; }
        }
        return res;
    }

    /** The centre line: an L of two straight legs (longer axis first). Height: follows the smoothed ground, at most 1 block of change per 4 blocks of street, from the entrance level to the road level. */
    private static List<int[]> plan(ServerLevel lv, Road r, int tx, int ty, int tz) {
        int x = r.sx, z = r.sz;
        boolean xFirst = Math.abs(tx - x) >= Math.abs(tz - z);
        List<int[]> xz = new ArrayList<>();
        xz.add(new int[]{x, z});
        while (x != tx || z != tz) {
            boolean stepX = xFirst ? x != tx : z == tz;
            if (stepX) x += Integer.signum(tx - x); else z += Integer.signum(tz - z);
            xz.add(new int[]{x, z});
        }
        int n = xz.size();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(); boolean[] sn = new boolean[1];
        double[] gp = new double[n], y = new double[n];
        for (int i = 0; i < n; i++) { int g = ground(lv, xz.get(i)[0], xz.get(i)[1], m, sn); gp[i] = g == Integer.MIN_VALUE ? (i > 0 ? gp[i - 1] : r.sy) : g; }
        double[] sm = new double[n];
        for (int i = 0; i < n; i++) { double a = 0; int c = 0; for (int k = -6; k <= 6; k++) if (i + k >= 0 && i + k < n) { a += gp[i + k]; c++; } sm[i] = a / c; }
        y[0] = r.sy; y[n - 1] = ty;
        for (int i = 1; i < n; i++) y[i] = y[i - 1] + Math.max(-0.25, Math.min(0.25, sm[i] - y[i - 1]));
        y[n - 1] = ty;
        for (int i = n - 2; i >= 0; i--) { y[i] = Math.max(y[i + 1] - 0.25, Math.min(y[i + 1] + 0.25, y[i])); }
        y[0] = r.sy;
        for (int i = 1; i < n; i++) y[i] = Math.max(y[i - 1] - 0.25, Math.min(y[i - 1] + 0.25, y[i]));
        List<int[]> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) pts.add(new int[]{xz.get(i)[0], (int) Math.round(y[i]), xz.get(i)[1]});
        return pts;
    }

    private static Map<Long, List<int[]>> byChunk(Road r) {
        // every stamped column: {x, z, y, kind (0 road, 1 sidewalk, 2 shoulder), shoulderT*100}
        Map<Long, int[]> cols = new HashMap<>();
        int hw = r.width / 2, sh = 5;
        for (int i = 0; i < r.path.size(); i++) {
            int[] p = r.path.get(i);
            for (int dx = -(hw + sh); dx <= hw + sh; dx++) for (int dz = -(hw + sh); dz <= hw + sh; dz++) {
                double dd = Math.max(Math.abs(dx), Math.abs(dz));   // square stamp: straight streets, no rounded kerbs
                if (dd > hw + sh) continue;
                int x = p[0] + dx, z = p[2] + dz;
                long k = BlockPos.asLong(x, 0, z);
                int[] old = cols.get(k);
                if (old == null || dd < old[3]) cols.put(k, new int[]{x, z, p[1], (int) dd, i});
            }
        }
        Map<Long, List<int[]>> out = new LinkedHashMap<>();
        for (int[] c : cols.values()) out.computeIfAbsent(ChunkPos.asLong(c[0] >> 4, c[1] >> 4), k -> new ArrayList<>()).add(c);
        return out;
    }

    private static void paveChunk(ServerLevel lv, Road r, List<int[]> cols, int[] target) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int sea = ChunkGate.sea(lv), hw = r.width / 2, sh = 5;
        boolean[] snow = new boolean[1];
        for (int[] c : cols) {
            int x = c[0], z = c[1], y = c[2], dd = c[3], idx = c[4];
            if (blocked(lv, r, x, z)) continue;
            int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            int g = ground(lv, x, z, m, snow);
            BlockState surf0 = lv.getBlockState(m.set(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z));
            boolean wet = false;
            if (g == Integer.MIN_VALUE) {
                int ty = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
                if (!lv.getBlockState(m.set(x, top, z)).getFluidState().isEmpty() && dd <= hw && natural(lv.getBlockState(m.set(x, ty, z)))) { wet = true; g = ty; }
                else continue;                        // man-made or water beside the street: leave
            }
            if (isRoad(surf0) && dd <= hw) continue;  // already a road
            BlockState gs = lv.getBlockState(m.set(x, g, z));
            BlockState[] fam = family(gs, false);
            int t;
            if (dd <= hw) t = Math.max(y, wet ? sea + 1 : y);
            else { double f = (dd - hw) / (double) (sh + 1); t = (int) Math.round(y + (g - y) * (0.5 - 0.5 * Math.cos(Math.PI * f))); }
            if (wet) {
                lv.setBlock(m.set(x, t, z), dd == hw ? WALK : ASPHALT, 18);
                if (idx % 6 == 0 && dd >= hw - 1) for (int yy = g + 1; yy < t; yy++) lv.setBlock(m.set(x, yy, z), Blocks.STONE_BRICKS.defaultBlockState(), 18);
                if (dd == hw) { lv.setBlock(m.set(x, t + 1, z), Blocks.STONE_BRICK_WALL.defaultBlockState(), 18); }
                continue;
            }
            if (t == g && dd > hw) continue;
            for (int yy = g + 1; yy <= top; yy++) { if (isTree(lv.getBlockState(m.set(x, yy, z))) && (r.pad == null || realTree(lv, r, m.immutable()))) removeTree(lv, m.immutable()); }
            for (int yy = g + 1; yy <= top; yy++) { if (!lv.getBlockState(m.set(x, yy, z)).isAir()) lv.setBlock(m, Blocks.AIR.defaultBlockState(), 18); }
            if (t > g) for (int yy = g; yy < t; yy++) lv.setBlock(m.set(x, yy, z), yy < t - 3 ? Blocks.STONE.defaultBlockState() : fam[1], 18);
            else if (t < g) for (int yy = g; yy > t; yy--) lv.setBlock(m.set(x, yy, z), Blocks.AIR.defaultBlockState(), 18);
            BlockState surf;
            if (dd <= hw) surf = dd >= hw ? WALK : (dd == 0 && Math.floorMod(idx, 8) < 4 ? LINE : ASPHALT);
            else surf = fam[0];
            lv.setBlock(m.set(x, t, z), surf, 18);
            if (dd <= hw) for (int yy = t + 1; yy <= t + 5; yy++) if (!lv.getBlockState(m.set(x, yy, z)).isAir()) lv.setBlock(m, Blocks.AIR.defaultBlockState(), 18);
            if (r.lamps && dd == hw && Math.floorMod(idx, 20) == 10) {
                for (int k = 1; k <= 3; k++) lv.setBlock(m.set(x, t + k, z), POST, 18);
                lv.setBlock(m.set(x, t + 4, z), LAMP, 18);
            }
        }
    }
}
