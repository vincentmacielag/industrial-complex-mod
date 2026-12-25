/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Ground;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.map.MapState;
import net.indcomplex.map.NationMap;
import net.indcomplex.world.plan.Plan;
import net.indcomplex.world.plan.PlanBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;

public final class Harbor {
    private Harbor() {}

    public static final long BUDGET_NS = 6_000_000L;
    private static final int REACH = Ground.MARGIN, R = 18, MAX_LIFT = 8;
    /** Never touched, whatever the claim data says: {x0, z0, x1, z1}. */
    private static final int[][] NEVER = {{95, -34, 128, -5}, {356, -475, 388, -446}, {401, -246, 444, -203}};

    public record Site(String id, int x0, int z0, int w, int deck, int water, char dir, int zq, boolean desert, net.indcomplex.townlife.Style.Set style) {
        int u(int x, int z) { return dir == 'E' || dir == 'W' ? z - z0 : x - x0; }
        int v(int x, int z) { return switch (dir) { case 'E' -> x - x0; case 'W' -> x0 + w - 1 - x; case 'S' -> z - z0; default -> z0 + w - 1 - z; }; }
        int bed() { return water - 4; }
    }

    /** What one pass over a site did. */
    public static final class Tally {
        public int columns, changed, blocks, streets;
        public final Map<String, Integer> skipped = new LinkedHashMap<>();
        public final List<String> list = new ArrayList<>();
        void skip(String why, int x, int y, int z) {
            skipped.merge(why, 1, Integer::sum);
            if (list.size() < 60 && !why.equals("built")) list.add(why + " at " + x + " " + y + " " + z);
        }
    }

    // ---------------------------------------------------------------- which sites

    /** A harbour city low enough above the sea to meet it; a site perched higher is left alone (and listed in the log once). */
    static Site of(ServerLevel ow, NationMap.Site s) {
        if (s.harbour() == null) return null;
        boolean desert = s.kind().equals("insurgent_city");
        if (!desert && !s.kind().equals("capital") && !(s.kind().equals("town") && s.variant().equals("port"))) return null;
        int water = ChunkGate.sea(ow) - 1, deck = s.y() - 1;
        if (deck - water < 1 || deck - water > MAX_LIFT) return null;
        int w = s.w(), dir = "NESW".indexOf("NESW".charAt(s.harbour()[2]));
        net.indcomplex.townlife.Style.init();
        return new Site(s.id(), s.x() - w / 2, s.z() - w / 2, w, deck, water, "NESW".charAt(dir), basinRow(s, w), desert,
                net.indcomplex.townlife.Style.forNation(NationMap.known(s.nation()), "temperate"));
    }

    /** First local row of the city's own water: the trailing rows of the plan that are all air. w = no basin. */
    private static int basinRow(NationMap.Site s, int w) {
        if (s.kind().equals("insurgent_city")) return w;
        Plan p = PlanBuilder.find(NationMap.known(s.nation()), s.kind(), w, 0, true);
        if (p == null) return w;
        int z = p.d;
        while (z > 0) {
            int air = 0, x = 0;
            for (String run : p.grows[z - 1].split(",")) {
                run = run.trim(); if (run.isEmpty()) continue;
                int star = run.indexOf('*'), idx = Integer.parseInt(star < 0 ? run : run.substring(0, star)), n = star < 0 ? 1 : Integer.parseInt(run.substring(star + 1));
                if (p.gpal[idx].endsWith("air")) air += n;
                x += n;
            }
            if (x == 0 || air < x * 8 / 10) break;
            z--;
        }
        return z >= p.d ? w : z;
    }

    private static Site at(ServerLevel ow, int cx, int cz) {
        if (!Lanes.on("harbor") || !NationMap.mapMode || ow.dimension() != net.minecraft.world.level.Level.OVERWORLD) return null;
        NationMap.Site s = NationMap.get().siteAt(cx, cz, 2);
        return s == null ? null : of(ow, s);
    }

    public static void init() {
        // new builds: the blend never raises land out of the water beside a port
        Ground.harbour = (lv, r) -> at(lv.getLevel(), (r[0] + r[2] + 1) / 2, (r[1] + r[3] + 1) / 2) != null;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> tick(e.getServer()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { cur = null; RUNS.clear(); });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> {
            if (Lanes.on("harbor") && NationMap.mapMode) MapSites.roadFootprints(e.getServer().overworld());
        });
        HarborCheck.init();
    }

    /** A city being drawn new: its basin water is never placed above the sea (placed water would run out over it). */
    static void prepare(ServerLevel ow, BuildSlices.Buf buf, int cx, int cz) {
        Site s = at(ow, cx, cz);
        if (s == null || buf == null) return;
        for (var e : buf.map.long2ObjectEntrySet()) {
            long k = e.getLongKey();
            int x = BlockPos.getX(k), y = BlockPos.getY(k), z = BlockPos.getZ(k), u = s.u(x, z), v = s.v(x, z);
            if (y <= s.water || y > s.deck || u < 0 || u >= s.w || v < s.zq || v >= s.w) continue;
            BlockState st = e.getValue();
            if (st.is(Blocks.WATER)) e.setValue(Blocks.AIR.defaultBlockState());
            else if (st.hasProperty(BlockStateProperties.WATERLOGGED)) e.setValue(st.setValue(BlockStateProperties.WATERLOGGED, false));
        }
    }

    // ---------------------------------------------------------------- the job

    /** Saved: the sites that are done, and of the one under way the chunks that are done. */
    static final class Data extends SavedData {
        final java.util.Set<String> done = new java.util.TreeSet<>();
        final Map<String, LongOpenHashSet> chunks = new HashMap<>();

        static Data get(ServerLevel ow) {
            return ow.getDataStorage().computeIfAbsent(new Factory<>(Data::new, (t, p) -> {
                Data d = new Data();
                for (String id : t.getCompound("done").getAllKeys()) d.done.add(id);
                CompoundTag c = t.getCompound("chunks");
                for (String id : c.getAllKeys()) d.chunks.put(id, new LongOpenHashSet(c.getLongArray(id)));
                return d;
            }, null), "indc_harbor");
        }

        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            CompoundTag d = new CompoundTag(), c = new CompoundTag();
            for (String id : done) d.putBoolean(id, true);
            chunks.forEach((id, set) -> c.putLongArray(id, set.toLongArray()));
            t.put("done", d); t.put("chunks", c);
            return t;
        }
    }

    private static final class Run {
        Site s;
        final Tally t = new Tally();
        List<int[]> roads;
        IntBinaryOperator floor;
        int[] chunk;
        int i;
    }

    private static Run cur;
    /** Sites looked at since the server started: kept so counts add up and the road lines are read once. */
    private static final Map<String, Run> RUNS = new HashMap<>();
    private static long worstNs;

    static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (!Lanes.on("harbor") || !NationMap.mapMode) { cur = null; return; }
        if (server.getTickCount() < 200 || BuildSlices.busy() || net.indcomplex.desert.Desert.building()) return;
        if (cur == null && server.getTickCount() % 40 != 7) return;
        long t0 = System.nanoTime();
        String at = cur == null ? "picking a site" : cur.roads == null ? "reading the roads" : cur.chunk == null ? "finding a chunk" : "columns";
        try { step(ow, t0 + BUDGET_NS); }
        catch (Exception ex) { IndComplex.LOG.error("harbor: the shore pass failed", ex); cur = null; }
        long ns = System.nanoTime() - t0;
        if (cur != null) worstNs = Math.max(worstNs, ns);
        if (ns > 25_000_000L) IndComplex.LOG.info("harbor: slow tick, {} ms, {}", ns / 1_000_000, at);
    }

    private static void step(ServerLevel ow, long end) {
        Data d = Data.get(ow);
        if (cur == null) { cur = pick(ow, d); if (cur == null) jetties(ow, d); return; }   // reading the roads takes a tick of its own
        Site s = cur.s;
        // one heavy thing a tick: the road lines, then the living roads file (first use parses it)
        if (cur.roads == null) { cur.roads = MapSites.roadFootprints(ow); return; }
        if (cur.floor == null) { net.indcomplex.living.road.LivingRoads.lines(); cur.floor = generator(ow); return; }
        LongOpenHashSet done = d.chunks.computeIfAbsent(s.id, k -> new LongOpenHashSet());
        if (cur.chunk == null) {
            cur.chunk = next(ow, s, done); cur.i = 0;
            if (cur.chunk == null) {
                if (remaining(s, done) == 0) {
                    d.done.add(s.id); d.chunks.remove(s.id); d.setDirty();
                    IndComplex.LOG.info("harbor: {} done: {} of {} columns changed, {} blocks ({} street columns over the sea), left alone {}, worst tick {} ms", s.id, cur.t.changed, cur.t.columns, cur.t.blocks, cur.t.streets, cur.t.skipped, worstNs / 1_000_000);
                    for (String l : cur.t.list) IndComplex.LOG.info("harbor: {} skipped {}", s.id, l);
                    worstNs = 0;
                }
                cur = null;   // the rest of it is not loaded: looked at again in a moment
                return;
            }
        }
        int cx = cur.chunk[0], cz = cur.chunk[1];
        if (!around(ow, cx, cz)) { cur.chunk = null; return; }
        Predicate<BlockPos> keep = keeper(ow, s, cx, cz);   // claims and containers read fresh, right before the edits
        while (cur.i < 256) {
            column(ow, s, (cx << 4) + (cur.i & 15), (cz << 4) + (cur.i >> 4), cur.floor, keep, cur.roads, cur.t);
            cur.i++;
            if (System.nanoTime() > end) return;
        }
        done.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz)); d.setDirty(); cur.chunk = null;
    }

    // ---------------------------------------------------------------- streets left in the sea

    /**
     * One-time repair for harbours whose shore pass was saved as done before it knew every district street over the sea (Serenza's
     * east avenue, x 737..770): the four avenues outside the city square are looked at once more, one loaded chunk a call.
     */
    private static void jetties(ServerLevel ow, Data d) {
        for (NationMap.Site m : NationMap.get().sites) {
            String key = "jetty:" + m.id();
            if (d.done.contains(key) || !d.done.contains(m.id())) continue;
            Site s = of(ow, m);
            if (s == null) { d.done.add(key); d.setDirty(); continue; }
            Map<Long, List<int[]>> cells = new LinkedHashMap<>();
            int cx0 = s.x0 + s.w / 2, cz0 = s.z0 + s.w / 2;
            for (int along = s.w / 2; along <= 150; along++)
                for (int off = -2; off <= 2; off++)
                    for (int[] c : new int[][]{{cx0 + along, cz0 + off}, {cx0 - along, cz0 + off}, {cx0 + off, cz0 + along}, {cx0 + off, cz0 - along}}) {
                        int u = s.u(c[0], c[1]), v = s.v(c[0], c[1]);
                        if (u >= 0 && u < s.w && v >= 0 && v < s.w) continue;
                        cells.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(c[0] >> 4, c[1] >> 4), k -> new ArrayList<>()).add(c);
                    }
            LongOpenHashSet done = d.chunks.computeIfAbsent(key, k -> new LongOpenHashSet());
            for (var e : cells.entrySet()) {
                long at = e.getKey();
                int cx = net.minecraft.world.level.ChunkPos.getX(at), cz = net.minecraft.world.level.ChunkPos.getZ(at);
                if (done.contains(at) || !around(ow, cx, cz)) continue;
                Predicate<BlockPos> keep = keeper(ow, s, cx, cz);
                Tally t = new Tally();
                for (int[] c : e.getValue()) if (overSea(ow, s, c[0], c[1])) street(ow, s, c[0], c[1], keep, t);
                done.add(at); d.setDirty();
                if (t.streets > 0) IndComplex.LOG.info("harbor: {} street left in the sea: {} columns taken away in chunk {} {}", s.id, t.streets, cx, cz);
                if (done.size() >= cells.size()) break;
                return;
            }
            if (done.size() >= cells.size()) {
                d.done.add(key); d.chunks.remove(key); d.setDirty();
                IndComplex.LOG.info("harbor: {} avenues checked for streets left in the sea", s.id);
            }
        }
    }

    /** The street block here has the sea under it, or stands on a sliver of bank with the sea on both sides of the avenue. */
    private static boolean overSea(ServerLevel lv, Site s, int x, int z) {
        if (lv.getBlockState(new BlockPos(x, s.water - 1, z)).is(Blocks.WATER)) return true;
        boolean alongX = Math.abs(x - (s.x0 + s.w / 2)) > Math.abs(z - (s.z0 + s.w / 2));
        int ax = alongX ? x : s.x0 + s.w / 2, az = alongX ? s.z0 + s.w / 2 : z, ox = alongX ? 0 : 5, oz = alongX ? 5 : 0;
        return lv.getBlockState(new BlockPos(ax + ox, s.water, az + oz)).is(Blocks.WATER) && lv.getBlockState(new BlockPos(ax - ox, s.water, az - oz)).is(Blocks.WATER);
    }

    /** The next built harbour that still has a loaded chunk to do. */
    private static Run pick(ServerLevel ow, Data d) {
        var built = MapState.get(ow).built;
        for (NationMap.Site m : NationMap.get().sites) {
            if (m.harbour() == null || d.done.contains(m.id()) || !built.contains(m.id())) continue;
            Run r = RUNS.get(m.id());
            Site s = r != null ? r.s : of(ow, m);
            if (s == null || next(ow, s, d.chunks.getOrDefault(s.id, new LongOpenHashSet())) == null) continue;
            if (r == null) {
                r = new Run();
                r.s = s;
                RUNS.put(s.id, r);
                IndComplex.LOG.info("harbor: shore pass on {} (city {} {}, basin from row {})", s.id, s.x0, s.z0, s.zq);
            }
            return r;
        }
        return null;
    }

    /** Top solid block of the land as the world generator made it, before anything was built. */
    static IntBinaryOperator generator(ServerLevel ow) {
        var cs = ow.getChunkSource();
        return (x, z) -> cs.getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ow, cs.randomState()) - 1;
    }

    private static boolean around(ServerLevel ow, int cx, int cz) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (ow.getChunkSource().getChunkNow(cx + a, cz + b) == null) return false;
        return true;
    }

    private static int[] next(ServerLevel ow, Site s, LongOpenHashSet done) {
        for (int cx = (s.x0 - REACH) >> 4; cx <= (s.x0 + s.w + REACH) >> 4; cx++)
            for (int cz = (s.z0 - REACH) >> 4; cz <= (s.z0 + s.w + REACH) >> 4; cz++)
                if (!done.contains(net.minecraft.world.level.ChunkPos.asLong(cx, cz)) && around(ow, cx, cz)) return new int[]{cx, cz};
        return null;
    }

    private static int remaining(Site s, LongOpenHashSet done) {
        int n = (((s.x0 + s.w + REACH) >> 4) - ((s.x0 - REACH) >> 4) + 1) * (((s.z0 + s.w + REACH) >> 4) - ((s.z0 - REACH) >> 4) + 1);
        return n - done.size();
    }

    /** Claimed land (to bedrock), containers and hung things, anything parked or placed that is not alive, and the named lots. */
    private static Predicate<BlockPos> keeper(ServerLevel ow, Site own, int cx, int cz) {
        int x = cx << 4, z = cz << 4, lo = ow.getMinBuildHeight(), hi = ow.getMaxBuildHeight() - 1;
        List<int[]> others = others(ow, own);
        PlayerThings things = PlayerThings.find(ow, new BoundingBox(x, lo, z, x + 15, hi, z + 15));
        List<AABB> parked = new ArrayList<>();
        for (Entity e : ow.getEntities((Entity) null, new AABB(x - 4, lo, z - 4, x + 20, hi, z + 20),
                e -> !(e instanceof Mob || e instanceof Player || e instanceof ItemEntity || e instanceof ExperienceOrb))) parked.add(e.getBoundingBox().inflate(1));
        boolean claimed = Hooks.claimed.test(new BoundingBox(x, lo, z, x + 15, hi, z + 15));
        return p -> {
            if (things.keeps(p)) return true;
            if (claimed && Hooks.claimed.test(new BoundingBox(p.getX(), p.getY(), p.getZ(), p.getX(), p.getY(), p.getZ()))) return true;
            for (int[] n : others) if (p.getX() >= n[0] && p.getX() <= n[2] && p.getZ() >= n[1] && p.getZ() <= n[3]) return true;
            for (int[] n : NEVER) if (p.getX() >= n[0] && p.getX() <= n[2] && p.getZ() >= n[1] && p.getZ() <= n[3]) return true;
            for (AABB b : parked) if (b.intersects(new AABB(p))) return true;
            return false;
        };
    }

    /** The ground of every other compound: a fort or base can stand in the sea next to a port, floored in the same dirt and sand as the bank. */
    private static List<int[]> others(ServerLevel ow, Site own) {
        List<int[]> l = new ArrayList<>();
        for (var m : net.indcomplex.military.MilData.get(ow).sites)
            l.add(new int[]{m.center.getX() - m.w / 2 - 4, m.center.getZ() - m.d / 2 - 4, m.center.getX() + (m.w + 1) / 2 + 4, m.center.getZ() + (m.d + 1) / 2 + 4});
        for (NationMap.Site m : NationMap.get().sites)
            if (!m.id().equals(own.id)) l.add(new int[]{m.x() - m.w() / 2 - 4, m.z() - m.w() / 2 - 4, m.x() + (m.w() + 1) / 2 + 4, m.z() + (m.w() + 1) / 2 + 4});
        return l;
    }

    // ---------------------------------------------------------------- one column

    private static final int OPEN = 0, WET = 1, PLANT = 2, SOIL = 3, BUILT = 4;

    private static int kind(BlockState s) {
        if (s.isAir()) return OPEN;
        if (s.is(Blocks.WATER) || s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT)) return WET;
        if (s.getBlock() instanceof LeavesBlock) return s.getValue(BlockStateProperties.PERSISTENT) ? BUILT : PLANT;
        if (s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.CACTUS) || s.is(Blocks.BAMBOO) || s.is(Blocks.MOSS_CARPET)) return PLANT;
        if (Ground.Blend.natural(s) || s.is(Blocks.RED_SAND)) return SOIL;
        return BUILT;
    }

    /** Smooth value noise 0..1, the same every time for the same place. */
    static double noise(int x, int z, int cell) {
        int gx = Math.floorDiv(x, cell), gz = Math.floorDiv(z, cell);
        double fx = (x - (double) gx * cell) / cell, fz = (z - (double) gz * cell) / cell;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double a = lattice(gx, gz, cell) * (1 - fx) + lattice(gx + 1, gz, cell) * fx, b = lattice(gx, gz + 1, cell) * (1 - fx) + lattice(gx + 1, gz + 1, cell) * fx;
        return a * (1 - fz) + b * fz;
    }
    private static double lattice(int x, int z, int salt) {
        long h = x * 341873128712L + z * 132897987541L + salt * 42317861L;
        h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L;
        return ((h ^ (h >>> 32)) >>> 40) / (double) (1 << 24);
    }

    /** Distance outside the city's land with its two inland corners rounded; <= 0 = keep. */
    private static double outside(Site s, int u, int v) {
        double du = Math.max(R - u, u - (s.w - 1 - R)), dv = R - v;
        return (du > 0 && dv > 0 ? Math.hypot(du, dv) : Math.max(du, dv)) - R;
    }

    /** Within a cap_* road's deck and verge: the shore cut would take the fill or the bridge deck out from under it. */
    private static boolean capitalRoad(int x, int z, List<int[]> roads) {
        for (var r : net.indcomplex.living.road.LivingRoads.lines()) {
            if (!r.id().startsWith("cap_")) continue;
            int[][] p = r.pts();
            for (int i = 0; i + 1 < p.length; i++) if (segment(x, z, new int[]{p[i][0], p[i][1], p[i + 1][0], p[i + 1][1]}) <= 9) return true;
        }
        return false;
    }

    /** Changes one column, or nothing. */
    static void column(ServerLevel lv, Site s, int x, int z, IntBinaryOperator floor, Predicate<BlockPos> keep, List<int[]> roads, Tally t) {
        int u = s.u(x, z), v = s.v(x, z);
        boolean in = u >= 0 && u < s.w && v >= 0 && v < s.w;
        if (!in && Math.hypot(Math.max(Math.max(-u, u - (s.w - 1)), 0), Math.max(Math.max(-v, v - (s.w - 1)), 0)) > REACH) return;
        street(lv, s, x, z, keep, t);
        Map<Integer, BlockState> set = new LinkedHashMap<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, 0, z);
        if (in && v >= s.zq) basin(lv, s, p, set, roads, t);
        else if (in && v == s.zq - 1) quay(lv, s, p, set);
        else {
            double d = outside(s, u, v);
            if (in && d <= 0) return;
            int n = floor.applyAsInt(x, z);
            if (n >= s.water) return;   // natural land: left as it is
            if (in && builtNear(lv, s, x, z)) return;
            if (capitalRoad(x, z, roads)) return;   // Puerto Esmeral's own roads cross this water on fill and bridges
            shore(lv, s, p, n, u, v, d, in, set, roads, t);
        }
        t.columns++;
        if (set.isEmpty()) return;
        if (Hooks.claimed.test(new BoundingBox(x, lv.getMinBuildHeight(), z, x, lv.getMaxBuildHeight() - 1, z))) { t.skip("claim", x, s.deck, z); return; }
        for (int y : set.keySet()) if (keep.test(p.setY(y))) { t.skip("player's or another compound's", x, y, z); return; }
        // water that would reach a roofed pocket of air (a cellar, a tunnel, a cave): the column is left from there down, and cut above
        int dry = Integer.MIN_VALUE;
        for (var e : set.entrySet()) if (e.getKey() > dry && e.getValue().is(Blocks.WATER) && floods(lv, s, x, e.getKey(), z)) dry = e.getKey();
        if (dry != Integer.MIN_VALUE) {
            t.skip("would flood a room or tunnel", x, dry, z);
            int limit = dry;
            set.keySet().removeIf(y -> y <= limit);
            if (set.isEmpty()) return;
        }
        for (var e : set.entrySet()) lv.setBlock(p.setY(e.getKey()), e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);   // no neighbour updates: nothing flows or falls
        t.changed++; t.blocks += set.size();
    }

    static boolean street(ServerLevel lv, Site s, int x, int z, Predicate<BlockPos> keep, Tally t) {
        int dx = Math.abs(x - (s.x0 + s.w / 2)), dz = Math.abs(z - (s.z0 + s.w / 2)), off = Math.min(dx, dz), along = Math.max(dx, dz);
        if (off > 2 || along < 48 || along > 150 || s.style == null) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, s.water, z);
        Block lane = off <= 1 ? s.style.road() : s.style.walk();
        int top = s.water;   // the deck: flush with the water, or one up on the sliver of bank it was laid from
        if (!lv.getBlockState(p).is(lane)) {
            BlockState under = lv.getBlockState(p);
            if (!under.is(Blocks.SAND) && !under.is(Blocks.SANDSTONE)) return false;
            if (!lv.getBlockState(p.setY(++top)).is(lane)) return false;
        }
        int lamp = 0;   // the highest block of the street's own lamp over the deck
        for (int y = top + 1; y <= top + 7; y++) {
            BlockState b = lv.getBlockState(p.setY(y));
            if (b.isAir()) continue;
            boolean own = off == 2 && (b.is(Blocks.LANTERN) || b.is(s.style.lampPost()) || b.is(net.indcomplex.routines.Routines.LAMP.get()));
            if (!own) return false;
            lamp = y - top;
        }
        // under a raised deck only the bank's own sand goes, down to the sea it stands in
        int bottom = top;
        if (top > s.water) {
            bottom = s.water + 1;
            while (bottom > s.water - 6) { BlockState b = lv.getBlockState(p.setY(bottom - 1)); if (!b.is(Blocks.SAND) && !b.is(Blocks.SANDSTONE)) break; bottom--; }
        }
        for (int y = bottom; y <= top + lamp; y++) if (keep.test(p.setY(y))) return false;
        for (int y = top + lamp; y >= bottom; y--)
            lv.setBlock(p.setY(y), (y <= s.water ? Blocks.WATER : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        t.changed++; t.blocks += top + lamp - bottom + 1; t.streets++;
        return true;
    }

    /** Water here would reach air that has a roof over it: a basement, a tunnel, a cave. */
    private static boolean floods(ServerLevel lv, Site s, int x, int y, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            if (lv.getBlockState(q.set(x + o[0], y, z + o[1])).isAir() && roofed(lv, x + o[0], y, z + o[1], s.deck + 4)) return true;
        return false;
    }

    private static boolean roofed(ServerLevel lv, int x, int y, int z, int to) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int a = y + 1; a <= to; a++) if (kind(lv.getBlockState(q.set(x, a, z))) >= SOIL) return true;
        return false;
    }

    private static boolean road(List<int[]> roads, int x, int z) {
        for (int[] r : roads) if (segment(x, z, r) <= r[4] + 2) return true;
        return false;
    }

    private static void put(ServerLevel lv, BlockPos.MutableBlockPos p, int y, BlockState b, Map<Integer, BlockState> set) {
        if (lv.getBlockState(p.setY(y)) != b) set.put(y, b); else set.remove(y);
    }

    private static boolean builtNear(ServerLevel lv, Site s, int x, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
            int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x + a, z + b);
            for (int y = s.deck; y < top; y++) {
                int k = kind(lv.getBlockState(q.set(x + a, y, z + b)));
                if (k == BUILT || k == SOIL && y > s.deck) return true;
            }
        }
        return false;
    }

    /** Land that stands in water the generator made: cut back to the shore, or to the seabed beside the basin. */
    private static void shore(ServerLevel lv, Site s, BlockPos.MutableBlockPos p, int n, int u, int v, double d, boolean in, Map<Integer, BlockState> set, List<int[]> roads, Tally t) {
        int x = p.getX(), z = p.getZ();
        boolean sea = v >= s.zq;
        double h;
        if (sea) {   // beside and beyond the basin: a seabed that falls away from the basin floor
            double dist = Math.hypot(Math.max(Math.max(-u, u - (s.w - 1)), 0), Math.max(v - (s.w - 1), 0));
            h = s.bed() - dist * 0.45 + (noise(x, z, 7) - 0.5) * 2;
        } else {
            double width = (5 + 12 * noise(x, z, 17)) * Math.max(0.2, Math.min(1, (s.zq - v) / 18.0));
            double k = d / width;
            h = k <= 1 ? s.deck - (s.deck - (s.water - 1)) * (k * k * (3 - 2 * k)) : s.water - 1 - (d - width) * 0.5;
            h += (noise(x, z, 5) - 0.5) * 1.8;
        }
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        int target = (int) Math.round(Math.min(h, s.deck));
        boolean rock = !sea && target >= s.water - 1 && target <= s.water + 1 && noise(x, z, 3) > 0.66;
        if (rock) target++;
        target = Math.max(target, n);

        boolean road = road(roads, x, z), leaves = false, solid = false;
        int land = n;   // the highest earth standing on the generator's floor
        for (int y = top; y > n; y--) {
            BlockState b = lv.getBlockState(p.setY(y));
            int k = kind(b);
            if (b.getBlock() instanceof LeavesBlock && k == PLANT) leaves = true;
            if (k == BUILT && leaves && b.is(BlockTags.OVERWORLD_NATURAL_LOGS)) k = PLANT;   // a tree, not a wall
            if (road && (b.is(Blocks.GRAVEL) || b.is(Blocks.COARSE_DIRT))) k = BUILT;
            if (k == SOIL && y > s.deck + 3) k = BUILT;   // the bank stood no higher than this; earth further up is something else
            if (k == BUILT) { t.skip(b.hasBlockEntity() ? "container, sign or machine" : "built", x, y, z); return; }
            if (k == SOIL) { if (!solid) land = y; solid = true; }
            else if (solid && k == OPEN) { t.skip("hollow below", x, y, z); return; }
        }
        if (land == n) return;   // nothing was put here: the sea and its floor stay as they are
        target = Math.min(target, land);   // only ever cut, never raise
        BlockState surface;
        if (rock) surface = (noise(x, z, 2) > 0.5 ? Blocks.ANDESITE : Blocks.STONE).defaultBlockState();
        else if (s.desert || target <= s.water + 1) surface = (target < s.water && noise(x, z, 6) > 0.62 ? Blocks.GRAVEL : Blocks.SAND).defaultBlockState();
        else surface = Blocks.GRASS_BLOCK.defaultBlockState();

        BlockState water = Blocks.WATER.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        // what is above the new ground becomes water or air
        for (int y = Math.max(top, s.water); y > target; y--) {
            BlockState b = lv.getBlockState(p.setY(y));
            int k = kind(b);
            if (y > s.water) { if (k != OPEN) put(lv, p, y, air, set); }
            else if (k != WET) put(lv, p, y, water, set);
            else if (!b.is(Blocks.WATER) && target < top && kind(lv.getBlockState(p.setY(target))) != SOIL) put(lv, p, y, water, set);   // weed left without ground
        }
        // and the new ground; below the generator's floor nothing is touched
        if (target > n && target < land) put(lv, p, target, surface, set);
    }

    /** The city's own water: down to sea level, over a floor four blocks under it. Piers and lamps stay; their posts reach the new floor. */
    private static void basin(ServerLevel lv, Site s, BlockPos.MutableBlockPos p, Map<Integer, BlockState> set, List<int[]> roads, Tally t) {
        int bed = s.bed();
        for (int y = bed; y <= s.deck; y++) if (lv.getBlockState(p.setY(y)).hasBlockEntity()) { t.skip("container, sign or machine", p.getX(), y, p.getZ()); return; }
        BlockState water = Blocks.WATER.defaultBlockState(), air = Blocks.AIR.defaultBlockState(), post = null;
        boolean road = road(roads, p.getX(), p.getZ());
        for (int y = s.deck; y > bed; y--) {
            BlockState b = lv.getBlockState(p.setY(y));
            int k = kind(b);
            if (road && (b.is(Blocks.GRAVEL) || b.is(Blocks.COARSE_DIRT))) k = BUILT;
            if (b.is(BlockTags.LOGS) || b.is(BlockTags.FENCES) || b.is(BlockTags.WALLS)) post = b;
            else if (post != null && (k == SOIL || k == WET || k == OPEN || k == PLANT)) {
                put(lv, p, y, post.hasProperty(BlockStateProperties.WATERLOGGED) ? post.setValue(BlockStateProperties.WATERLOGGED, y <= s.water) : post, set);
                continue;
            }
            if (k == OPEN && y <= s.water && roofed(lv, p.getX(), y, p.getZ(), s.deck - 1)) { t.skip("hollow below", p.getX(), y, p.getZ()); set.clear(); return; }
            if (k == BUILT) {
                if (y > s.water && b.hasProperty(BlockStateProperties.WATERLOGGED) && b.getValue(BlockStateProperties.WATERLOGGED)) put(lv, p, y, b.setValue(BlockStateProperties.WATERLOGGED, false), set);
            } else if (y > s.water) { if (k != OPEN) put(lv, p, y, air, set); }   // the floor of the plan too: on a high deck its gravel sat above the sea
            else if (k != WET) put(lv, p, y, water, set);
        }
        // a hollow under the floor (a tunnel, a cellar) is left hollow, and gets a floor that cannot fall into it
        boolean hollow = kind(lv.getBlockState(p.setY(bed - 1))) == OPEN;
        if (kind(lv.getBlockState(p.setY(bed))) != BUILT) put(lv, p, bed, post != null ? post : hollow ? Blocks.SANDSTONE.defaultBlockState()
                : (noise(p.getX(), p.getZ(), 6) > 0.55 ? Blocks.GRAVEL : Blocks.SAND).defaultBlockState(), set);
        for (int y = bed - 1; y > bed - 6; y--) {
            int k = kind(lv.getBlockState(p.setY(y)));
            if (k != WET && k != PLANT) break;
            put(lv, p, y, Blocks.SANDSTONE.defaultBlockState(), set);
        }
    }

    /** The quay's face: what the water uncovers is stone, not the dirt under the city. */
    private static void quay(ServerLevel lv, Site s, BlockPos.MutableBlockPos p, Map<Integer, BlockState> set) {
        for (int y = s.bed(); y < s.deck; y++) if (kind(lv.getBlockState(p.setY(y))) == SOIL) set.put(y, Blocks.STONE_BRICKS.defaultBlockState());
    }

    private static double segment(int x, int z, int[] r) {
        double ax = r[0], az = r[1], dx = r[2] - ax, dz = r[3] - az, l = dx * dx + dz * dz;
        double k = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / l));
        return Math.hypot(x - ax - dx * k, z - az - dz * k);
    }
}
