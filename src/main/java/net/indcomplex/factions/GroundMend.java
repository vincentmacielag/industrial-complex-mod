/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Ground;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.map.NationMap;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;

import java.io.File;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class GroundMend {
    private GroundMend() { }

    private static final long BUDGET_NS = 8_000_000L;
    private static final int M = Ground.MARGIN, REACH = 26, FLAGS = 2 | 16;
    private static final int[][] NEVER = {{95, -34, 128, -5}, {356, -475, 388, -446}, {401, -246, 444, -203}, {-7440, -1424, -7233, -1073}};
    private static final TicketType<ChunkPos> TICKET = TicketType.create("indc_ground", Comparator.comparingLong(ChunkPos::toLong), 100);
    /** A world-gen site: pad rectangle, its floor (grass layer) and the bottom of its box (where the old cut stopped: a deep piece reaches below the floor). */
    record Site(String id, int x0, int z0, int x1, int z1, int floor, int low) {
        double dist(int x, int z) { int dx = Math.max(Math.max(x0 - x, 0), x - x1), dz = Math.max(Math.max(z0 - z, 0), z - z1); return Math.sqrt(dx * dx + dz * dz); }
    }

    // ------------------------------------------------------------------------------------------------ saved state
    static final class Data extends SavedData {
        final List<Site> sites = new ArrayList<>();
        final Set<String> done = new TreeSet<>();
        final Map<String, Set<Long>> chunks = new HashMap<>();
        /** Chunks whose terrain had been made when the repair first looked: only those can hold the old cut. A half-made one (past "noise",
         *  not yet "full") does too, so it is loaded and repaired; land made later comes out right by itself and is never touched. */
        final Set<Long> old = new HashSet<>();
        boolean listed, scanned, run;
        static Data get(ServerLevel ow) { return ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, (t, p) -> load(t)), "indc_ground"); }
        @Override public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider p) {
            ListTag l = new ListTag();
            for (Site s : sites) { CompoundTag c = new CompoundTag(); c.putString("id", s.id); c.putIntArray("r", new int[]{s.x0, s.z0, s.x1, s.z1, s.floor, s.low}); l.add(c); }
            t.put("sites", l); t.putBoolean("listed", listed); t.putBoolean("run", run); t.putBoolean("scanned", scanned);
            t.putLongArray("old", old.stream().mapToLong(Long::longValue).toArray());
            t.putString("done", String.join(";", done));
            CompoundTag c = new CompoundTag();
            chunks.forEach((k, v) -> c.putLongArray(k, v.stream().mapToLong(Long::longValue).toArray()));
            t.put("chunks", c);
            return t;
        }
        static Data load(CompoundTag t) {
            Data d = new Data();
            for (var e : t.getList("sites", 10)) { CompoundTag c = (CompoundTag) e; int[] r = c.getIntArray("r"); d.sites.add(new Site(c.getString("id"), r[0], r[1], r[2], r[3], r[4], r.length > 5 ? r[5] : r[4])); }
            d.listed = t.getBoolean("listed"); d.run = t.getBoolean("run"); d.scanned = t.getBoolean("scanned");
            for (long v : t.getLongArray("old")) d.old.add(v);
            for (String s : t.getString("done").split(";")) if (!s.isEmpty()) d.done.add(s);
            CompoundTag c = t.getCompound("chunks");
            for (String k : c.getAllKeys()) { Set<Long> set = new HashSet<>(); for (long v : c.getLongArray(k)) set.add(v); d.chunks.put(k, set); }
            return d;
        }
    }

    // ------------------------------------------------------------------------------------------------ run state (not saved)
    private static final class Work {
        final Site s; final int cx, cz; final int[] orig = new int[256]; CompletableFuture<int[]> at;
        boolean[] built; PlayerThings things; boolean claimed; int col = -1;
        final List<int[]> fresh = new ArrayList<>(), roads = new ArrayList<>(), mines = new ArrayList<>();
        final ArrayDeque<Object[]> plant = new ArrayDeque<>(); boolean planned;
        Work(Site s, ChunkPos c) { this.s = s; this.cx = c.x; this.cz = c.z; }
    }
    private static Work work;
    private static Deque<ChunkPos> candidates;
    private static CompletableFuture<Optional<CompoundTag>> reading;
    private static Deque<long[]> queue;      // {site index, chunk} of the site in hand
    private static String queueId;
    private static List<int[]> roads, mines;
    private static Deque<ChunkPos> looking;
    private static final Map<ChunkPos, CompletableFuture<Optional<CompoundTag>>> looks = new HashMap<>();
    private static final Set<String> BARE_PROTO = Set.of("empty", "structure_starts", "structure_references", "biomes");
    private static String phase = "";
    private static int slow, waitTick, waited, changedCols, blocks, trees, tidied, chunksDone;
    private static long worstNs;

    public static void init() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> reset());
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("indc").then(Commands.literal("ground")
                .requires(c -> c.hasPermission(2))
                .then(Commands.literal("run").executes(c -> { Data d = Data.get(c.getSource().getServer().overworld()); d.run = true; d.setDirty(); c.getSource().sendSuccess(() -> Component.literal("ground repair: running, loads its own chunks"), true); return 1; }))
                .then(Commands.literal("stop").executes(c -> { Data d = Data.get(c.getSource().getServer().overworld()); d.run = false; d.setDirty(); c.getSource().sendSuccess(() -> Component.literal("ground repair: only where chunks are loaded"), true); return 1; }))
                .then(Commands.literal("again").executes(c -> { Data d = Data.get(c.getSource().getServer().overworld()); reset(); d.done.clear(); d.chunks.clear(); d.run = true; d.setDirty(); c.getSource().sendSuccess(() -> Component.literal("ground repair: looking at every site again"), true); return 1; }))
                .then(Commands.literal("status").executes(c -> { String s = status(c.getSource().getServer().overworld()); c.getSource().sendSuccess(() -> Component.literal(s), false); return 1; })))));
    }
    private static void reset() { work = null; candidates = null; reading = null; queue = null; roads = null; mines = null; looking = null; looks.clear(); changedCols = blocks = trees = tidied = chunksDone = 0; worstNs = 0; }

    static String status(ServerLevel ow) {
        Data d = Data.get(ow);
        return "ground repair: " + (d.scanned ? d.done.size() + "/" + d.sites.size() + " sites done" : d.listed ? "looking over old land, " + (looking == null ? 0 : looking.size()) + " chunks left" : "listing sites, " + (candidates == null ? 0 : candidates.size()) + " places left")
                + ", chunks " + chunksDone + ", columns changed " + changedCols + ", blocks " + blocks + ", trees " + trees + ", plants cleared " + tidied
                + ", worst tick " + worstNs / 1_000_000 + " ms" + (d.scanned && d.done.size() >= d.sites.size() ? ", COMPLETE" : "");
    }

    private static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (!Lanes.on("ground") || !NationMap.mapMode || System.getenv("INDC_NOGROUND") != null) { work = null; return; }
        if (server.getTickCount() < 200 || BuildSlices.busy() || net.indcomplex.desert.Desert.building()) return;
        long t0 = System.nanoTime();
        try {
            Data d = Data.get(ow);
            long end = t0 + (d.run ? 3 : 1) * BUDGET_NS / 2;
            // as many chunks as fit the budget; stops at the first thing that has to wait for a chunk or a read
            while (step(ow, d, end) && System.nanoTime() < end - BUDGET_NS / 4) { }
        }
        catch (Exception ex) { IndComplex.LOG.error("ground: repair failed", ex); work = null; }
        long took = System.nanoTime() - t0;
        worstNs = Math.max(worstNs, took);
        if (took > 25_000_000L && slow++ < 40) IndComplex.LOG.info("ground: slow step {} ms ({})", took / 1_000_000, phase);
    }

    /** true = something got done and there may be more to do at once. */
    private static boolean step(ServerLevel ow, Data d, long end) {
        if (!d.listed) { phase = "list"; list(ow, d, end); return false; }
        if (!d.scanned) { phase = "old land"; look(ow, d, end); return false; }
        if (d.done.size() >= d.sites.size()) { if (d.run) { d.run = false; d.setDirty(); IndComplex.LOG.info(status(ow)); } return false; }
        if (work == null) { phase = "pick"; return pick(ow, d); }
        if (work.col >= 0 && !around(ow, work.cx, work.cz)) { if (d.run) { ChunkPos a = new ChunkPos(work.cx, work.cz); ow.getChunkSource().addRegionTicket(TICKET, a, 1, a); } return false; }
        phase = "heights " + work.s.id + " " + work.cx + "," + work.cz;
        ChunkPos c = new ChunkPos(work.cx, work.cz);
        if (d.run) ow.getChunkSource().addRegionTicket(TICKET, c, 1, c);
        if (!around(ow, c.x, c.z)) { if (ow.getServer().getTickCount() != waitTick) { waitTick = ow.getServer().getTickCount(); if (++waited > (d.run ? 600 : 1)) { queue.addLast(new long[]{c.toLong()}); work = null; } } return false; }
        var gen = ow.getChunkSource().getGenerator();
        var random = ow.getChunkSource().randomState();
        // the generator's own ground every 4 blocks (terrain is made in cells that size), the columns between are read off them
        // off the server thread: the first look into a new area can cost a fifth of a second (the structure finder asks from worker threads too)
        if (work.at == null) {
            int x0 = c.x << 4, z0 = c.z << 4;
            work.at = CompletableFuture.supplyAsync(() -> {
                int[] h = new int[25];
                for (int i = 0; i < 25; i++) h[i] = gen.getBaseHeight(x0 + 4 * (i % 5), z0 + 4 * (i / 5), Heightmap.Types.OCEAN_FLOOR_WG, ow, random) - 1;
                return h;
            }, net.minecraft.Util.backgroundExecutor());
        }
        if (!work.at.isDone()) return false;
        int[] at = work.at.join();
        for (int i = 0; i < 256; i++) {
            int x = i & 15, z = i >> 4, a = x / 4 + 5 * (z / 4);
            double u = x % 4 / 4.0, v = z % 4 / 4.0;
            double h = (at[a] * (1 - u) + at[a + 1] * u) * (1 - v) + (at[a + 5] * (1 - u) + at[a + 6] * u) * v;
            work.orig[i] = nearest(d, (c.x << 4) + x, (c.z << 4) + z) == null ? Integer.MIN_VALUE : (int) Math.round(h);
        }
        if (System.nanoTime() > end - BUDGET_NS / 2) return false;
        phase = "columns " + work.s.id + " " + work.cx + "," + work.cz;
        if (!apply(ow, d, work, end)) return false;
        d.chunks.computeIfAbsent(work.s.id, k -> new HashSet<>()).add(c.toLong());
        d.setDirty(); chunksDone++; work = null;
        return true;
    }

    private static boolean around(ServerLevel ow, int cx, int cz) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (ow.getChunkSource().getChunkNow(cx + a, cz + b) == null) return false;
        return true;
    }

    // ------------------------------------------------------------------------------------------------ the list of sites, from the chunks that start them
    private static void list(ServerLevel ow, Data d, long end) {
        if (candidates == null) candidates = candidates(ow);
        while (System.nanoTime() < end) {
            if (reading == null) {
                ChunkPos p = candidates.pollFirst();
                if (p == null) { d.listed = true; d.setDirty(); candidates = null; IndComplex.LOG.info("ground: {} world-gen sites in the world", d.sites.size()); return; }
                reading = ow.getChunkSource().chunkMap.read(p);
            }
            if (!reading.isDone()) return;
            Optional<CompoundTag> tag = reading.join(); reading = null;
            if (tag.isEmpty()) continue;
            CompoundTag starts = tag.get().getCompound("structures").getCompound("starts");
            for (String k : starts.getAllKeys()) {
                if (!k.startsWith("indcomplex:") || k.endsWith(":port")) continue;
                ListTag kids = starts.getCompound(k).getList("Children", 10);
                if (kids.isEmpty()) continue;
                CompoundTag piece = kids.getCompound(0);
                int[] bb = piece.getIntArray("BB");
                if (bb.length != 6 || !piece.contains("BY") || bb[3] - bb[0] <= 2 * M) continue;
                String id = k.substring(11) + "@" + bb[0] + "," + bb[2];
                if (d.sites.stream().noneMatch(s -> s.id.equals(id))) d.sites.add(new Site(id, bb[0] + M, bb[2] + M, bb[3] - M, bb[5] - M, piece.getInt("BY"), bb[1]));
            }
        }
    }
    private static Deque<ChunkPos> candidates(ServerLevel ow) {
        List<int[]> regions = new ArrayList<>();
        File[] files = ow.getServer().getWorldPath(LevelResource.ROOT).resolve("region").toFile().listFiles();
        if (files != null) for (File f : files) { String[] n = f.getName().split("\\."); if (n.length == 4 && n[3].equals("mca")) regions.add(new int[]{Integer.parseInt(n[1]), Integer.parseInt(n[2])}); }
        Set<Long> have = new HashSet<>();
        for (int[] r : regions) have.add(ChunkPos.asLong(r[0], r[1]));
        LinkedHashSet<ChunkPos> out = new LinkedHashSet<>();
        ow.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).holders().forEach(h -> {
            if (!h.key().location().getNamespace().equals("indcomplex") || !(h.value().placement() instanceof RandomSpreadStructurePlacement p)) return;
            int sp = p.spacing();
            for (int[] r : regions) for (int gx = Math.floorDiv(r[0] * 32, sp); gx <= Math.floorDiv(r[0] * 32 + 31, sp); gx++)
                for (int gz = Math.floorDiv(r[1] * 32, sp); gz <= Math.floorDiv(r[1] * 32 + 31, sp); gz++) {
                    ChunkPos c = p.getPotentialStructureChunk(ow.getSeed(), gx * sp, gz * sp);
                    if (have.contains(ChunkPos.asLong(c.x >> 5, c.z >> 5))) out.add(c);
                }
        });
        return new ArrayDeque<>(out);
    }

    /** Which chunks round the sites already had their terrain: read from disk, many at once, nothing loaded. */
    private static void look(ServerLevel ow, Data d, long end) {
        if (looking == null) {
            LinkedHashSet<ChunkPos> all = new LinkedHashSet<>();
            for (Site s : d.sites) for (int cx = (s.x0 - M - REACH) >> 4; cx <= (s.x1 + M + REACH) >> 4; cx++)
                for (int cz = (s.z0 - M - REACH) >> 4; cz <= (s.z1 + M + REACH) >> 4; cz++) all.add(new ChunkPos(cx, cz));
            looking = new ArrayDeque<>(all);
        }
        while (System.nanoTime() < end) {
            while (looks.size() < 64 && !looking.isEmpty()) { ChunkPos c = looking.pollFirst(); looks.put(c, ow.getChunkSource().chunkMap.read(c)); }
            boolean any = false;
            for (var it = looks.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (!e.getValue().isDone()) continue;
                Optional<CompoundTag> t = e.getValue().join(); it.remove(); any = true;
                if (t.isEmpty()) continue;
                String at = t.get().getString("Status");
                at = at.substring(at.indexOf(':') + 1);
                if (!at.isEmpty() && !BARE_PROTO.contains(at)) d.old.add(e.getKey().toLong());
            }
            if (looks.isEmpty() && looking.isEmpty()) { d.scanned = true; d.setDirty(); looking = null; IndComplex.LOG.info("ground: {} chunks of old land to look at", d.old.size()); return; }
            if (!any) return;
        }
    }

    // ------------------------------------------------------------------------------------------------ site by site, only old land
    private static boolean pick(ServerLevel ow, Data d) {
        if (queue != null && !queue.isEmpty()) {
            long first = queue.peekFirst()[0];
            ChunkPos c = new ChunkPos(first);
            if (!d.run && !around(ow, c.x, c.z)) { queue = null; return false; }
            int n = 0;
            if (d.run) for (long[] q : queue) { ChunkPos a = new ChunkPos(q[0]); ow.getChunkSource().addRegionTicket(TICKET, a, 1, a); if (++n >= 3) break; }
            queue.pollFirst();
            Site s = d.sites.stream().filter(v -> v.id.equals(queueId)).findFirst().orElse(null);
            if (s != null) { work = new Work(s, c); waited = 0; }
            return true;
        }
        // the next site: with players only one near loaded land, when running by itself the first unfinished one
        if (!d.run && ow.getServer().getTickCount() % 40 != 13) return false;
        queue = null;
        for (Site s : d.sites) {
            if (d.done.contains(s.id)) continue;
            Set<Long> done = d.chunks.getOrDefault(s.id, Set.of());
            Deque<long[]> q = new ArrayDeque<>(); int left = 0;
            for (int cx = (s.x0 - M - REACH) >> 4; cx <= (s.x1 + M + REACH) >> 4; cx++) for (int cz = (s.z0 - M - REACH) >> 4; cz <= (s.z1 + M + REACH) >> 4; cz++) {
                long k = ChunkPos.asLong(cx, cz);
                if (done.contains(k) || !d.old.contains(k)) continue;
                left++;
                if (d.run || around(ow, cx, cz)) q.add(new long[]{k});
            }
            if (left == 0) { d.done.add(s.id); d.setDirty(); IndComplex.LOG.info("ground: {} done ({})", s.id, status(ow)); continue; }
            if (q.isEmpty()) continue;
            queue = q; queueId = s.id;
            return false;
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ one chunk
    /** The nearest site whose box (margin and reach) holds the column; null outside every box. */
    private static Site nearest(Data d, int x, int z) {
        Site best = null; double bd = M + REACH;
        for (Site s : d.sites) {
            if (x < s.x0 - M - REACH || x > s.x1 + M + REACH || z < s.z0 - M - REACH || z > s.z1 + M + REACH) continue;
            double v = s.dist(x, z);
            if (v <= bd) { bd = v; best = s; }
        }
        return best;
    }

    private static final int AIR_ = 0, SOIL = 1, WATER = 2, PLANT = 3, BUILT = 4;
    private static int kind(BlockState s) {
        if (s.isAir()) return AIR_;
        if (s.is(Blocks.LIGHT)) return BUILT;   // somebody's hidden lamp
        if (s.getBlock() instanceof LeavesBlock) return s.getValue(LeavesBlock.PERSISTENT) ? BUILT : PLANT;
        if (s.is(Blocks.WATER) || s.is(Blocks.LAVA) || s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT)) return WATER;
        if (Ground.Blend.natural(s) || s.is(Blocks.RED_SAND) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)) return SOIL;
        if (tree(s) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.FLOWERS) || s.is(Blocks.VINE) || s.is(Blocks.BAMBOO) || s.is(Blocks.BAMBOO_SAPLING) || s.is(Blocks.SUGAR_CANE)
                || s.is(Blocks.CACTUS) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN) || s.is(Blocks.COCOA) || s.is(Blocks.BROWN_MUSHROOM_BLOCK)
                || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM) || (s.canBeReplaced() && s.getFluidState().isEmpty())) return PLANT;
        return BUILT;
    }
    private static boolean tree(BlockState s) { return s.is(BlockTags.OVERWORLD_NATURAL_LOGS) || s.is(Blocks.MANGROVE_ROOTS); }
    private static boolean bareStone(BlockState s) {
        return s.is(Blocks.STONE) || s.is(Blocks.GRANITE) || s.is(Blocks.DIORITE) || s.is(Blocks.TUFF) || s.is(Blocks.DEEPSLATE) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES);
    }

    private static boolean in(List<int[]> l, int x, int z) {
        for (int[] r : l) if (x >= r[0] && x <= r[2] && z >= r[1] && z <= r[3]) return true;
        return false;
    }

    private static boolean onRoad(List<int[]> legs, int x, int z) {
        BoundingBox at = new BoundingBox(x, 0, z, x, 0, z);
        for (int[] r : legs) if (net.indcomplex.core.Planned.near(r, at)) return true;
        return false;
    }

    private static boolean apply(ServerLevel ow, Data d, Work w, long end) {
        if (mines == null) mines = net.indcomplex.mining.MineSites.plannedFootprints();
        if (roads == null) roads = MapSites.roadFootprints(ow);
        int x0 = w.cx << 4, z0 = w.cz << 4, lo = ow.getMinBuildHeight(), hi = ow.getMaxBuildHeight() - 1, sea = ow.getChunkSource().getGenerator().getSeaLevel();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        if (w.col < 0) {
        // a road is one {x0, z0, x1, z1, half} per leg (Planned.line): a line with a width, not a rectangle
        for (int[] r : roads) if (net.indcomplex.core.Planned.near(r, new BoundingBox(x0, lo, z0, x0 + 15, hi, z0 + 15))) w.roads.add(r);
        for (int[] r : mines) if (r[2] >= x0 && r[0] <= x0 + 15 && r[3] >= z0 && r[1] <= z0 + 15) w.mines.add(r);
        w.things = PlayerThings.find(ow, new BoundingBox(x0 - 4, lo, z0 - 4, x0 + 19, hi, z0 + 19));
        // built things in and round the chunk: the ground next to them stays as it is
        boolean[] built = new boolean[22 * 22];
        for (int a = 0; a < 22; a++) for (int b = 0; b < 22; b++) {
            int x = x0 - 3 + a, z = z0 - 3 + b;
            for (int y = ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > lo; y--) {
                int k = kind(ow.getBlockState(p.set(x, y, z)));
                if (k == BUILT) { built[a * 22 + b] = true; break; }
                if (k == SOIL || k == WATER) break;
            }
        }
        w.claimed = Hooks.claimed.test(new BoundingBox(x0, lo, z0, x0 + 15, hi, z0 + 15));
        w.built = built; w.col = 0;
        }
        boolean[] built = w.built; PlayerThings things = w.things; boolean claimed = w.claimed;
        List<int[]> fresh = w.fresh;   // columns that got new ground: {x, y, z, distance}
        while (w.col < 256) {
            if (System.nanoTime() > end) return false;
            int i = w.col++;
            int x = x0 + (i & 15), z = z0 + (i >> 4), orig = w.orig[i];
            Site s = orig == Integer.MIN_VALUE ? null : nearest(d, x, z);
            if (s == null || in(NEVER_LIST, x, z) || in(w.mines, x, z)) continue;
            double dist = s.dist(x, z);
            int top = ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            if (things.keeps(p.set(x, s.floor, z)) || things.keeps(p.set(x, top, z)) || claimed && Hooks.claimed.test(new BoundingBox(x, lo, z, x, hi, z))) continue;
            // inside a pad or right beside it: only plants that do not belong there
            if (dist <= 5) { tidied += tidy(ow, x, z, top, s.floor, dist > 0); }
            if (dist <= 0) continue;
            int cur = top;
            while (cur > lo) { int k = kind(ow.getBlockState(p.set(x, cur, z))); if (k == SOIL || k == WATER || k == BUILT) break; cur--; }
            BlockState surf = ow.getBlockState(p.set(x, cur, z));
            if (kind(surf) == BUILT || onRoad(w.roads, x, z) || nearBuilt(built, (i & 15) + 3, (i >> 4) + 3, 2)) continue;
            double sum = 0, off = 0;
            List<Site> near = new ArrayList<>(2);
            for (Site o : d.sites) {
                if (x < o.x0 - M - REACH || x > o.x1 + M + REACH || z < o.z0 - M - REACH || z > o.z1 + M + REACH) continue;
                near.add(o);
                int dh = o.floor - orig;
                double width = Math.max(6, Math.min(44, 2.5 * Math.abs(dh))), v = o.dist(x, z) / width;
                if (v >= 1) continue;
                double k = 1 - (0.6 * v + 0.4 * (v * v * (3 - 2 * v))), heavy = k * k * k * k;
                sum += heavy; off += heavy * dh * k;
            }
            int f = s.floor, t = orig + (sum > 0 ? (int) Math.round(off / sum) : 0);
            boolean wet = surf.getFluidState().is(net.minecraft.tags.FluidTags.WATER);
            var biomeKey = ow.getBiome(p.set(x, t, z)).unwrapKey();
            String biome = biomeKey.map(k -> k.location().getPath()).orElse("");
            boolean stony = biome.contains("stony") || biome.contains("windswept") || biome.contains("peaks") || biome.contains("slopes") || biome.contains("ocean") || biome.contains("river");
            boolean natSea = orig < sea - 1;
            int bed = cur;
            if (wet) while (bed > lo && kind(ow.getBlockState(p.set(x, bed, z))) != SOIL) bed--;
            boolean perched = wet && !natSea && cur != sea - 1 && orig >= sea - 1;
            boolean cutAway = false, filled = false;
            for (Site o : near) {
                cutAway |= orig > o.low + 1 && cur >= o.low - 2 && cur < t - 1;
                filled |= orig < o.floor - 2 && cur > t + 1 && cur <= o.floor + 1 && !wet;
            }
            boolean bare = !stony && !wet && !natSea && (bareStone(surf) || ((surf.is(Blocks.ANDESITE) || surf.is(Blocks.GRAVEL)) && cur >= f - 2 && cur <= f));
            boolean hollow = false;
            for (Site o : near) if (orig > o.low + 2 && cur > o.low + 1) {
                for (int y = cur - 1; y >= Math.max(o.low, cur - 14) && !hollow; y--) hollow = ow.getBlockState(p.set(x, y, z)).isAir();
                if (hollow) f = o.floor;
            }
            if (!(perched || cutAway || filled || bare || hollow)) continue;
            if (bare && !cutAway && !filled && Math.abs(cur - t) <= 1) t = cur;
            // everything this column would change must be natural
            int from = Math.min(Math.min(t, bed), hollow ? f : t) - 3, to = Math.min(hi, Math.max(Math.max(t, top), cur) + 1);
            boolean ok = true;
            for (int y = from; y <= to && ok; y++) ok = kind(ow.getBlockState(p.set(x, y, z))) != BUILT && ow.getBlockEntity(p) == null;
            if (!ok) continue;
            for (int y = t + 1; y <= to; y++) if (tree(ow.getBlockState(p.set(x, y, z)))) { fell(ow, p.immutable()); }
            to = Math.min(hi, Math.max(to, ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z)));
            BlockState[] soil = soil(biome, t, sea, x, z);
            for (int y = to; y > t; y--) {
                BlockState to_ = natSea && y < sea ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                BlockState now = ow.getBlockState(p.set(x, y, z));
                if (now != to_ && !(to_.isAir() && now.isAir())) { ow.setBlock(p, to_, FLAGS); blocks++; if (to_.isAir()) loosen(ow, p); }
            }
            // fill from the old ground (or through the hollow under an overhang) up to the new one
            for (int y = t; y > lo; y--) {
                BlockState now = ow.getBlockState(p.set(x, y, z));
                int k = kind(now);
                if (k == BUILT || ow.getBlockEntity(p) != null) break;   // a tunnel or a buried room: stop above it
                BlockState want = y == t ? soil[0] : y >= t - 3 ? soil[1] : Blocks.STONE.defaultBlockState();
                boolean change = y == t ? now != want : (k != SOIL || (y >= t - 2 && now.is(Blocks.STONE) && !stony));
                if (change) { ow.setBlock(p, want, FLAGS); blocks++; }
                else if (y < t - 3 && (!hollow || y < f - 1)) break;
            }
            changedCols++;
            if (!natSea && t >= sea - 1) {
                if (cold(ow, p.set(x, t + 1, z)) && soil[0].is(Blocks.GRASS_BLOCK)) ow.setBlock(p, Blocks.SNOW.defaultBlockState(), FLAGS);
                fresh.add(new int[]{x, t + 1, z, (int) dist});
            }
        }
        phase = "plants " + w.s.id + " " + w.cx + "," + w.cz;
        if (!w.planned) { plan(ow, w, x0, z0, w.cx * 341873128712L + w.cz * 132897987541L); w.planned = true; }
        // one tree at a time: a big one costs a few milliseconds
        while (!w.plant.isEmpty()) {
            if (System.nanoTime() > end) return false;
            Object[] n = w.plant.pollFirst();
            BlockPos at = (BlockPos) n[0];
            if (n[1] instanceof Block plant) { if (ow.getBlockState(at).isAir() && ow.getBlockState(at.below()).is(Blocks.GRASS_BLOCK)) ow.setBlock(at, plant.defaultBlockState(), FLAGS); }
            else if (((ConfiguredFeature<?, ?>) n[1]).place(ow, ow.getChunkSource().getGenerator(), RandomSource.create(at.asLong()), at)) trees++;
        }
        return true;
    }
    private static final List<int[]> NEVER_LIST = Arrays.asList(NEVER);

    private static boolean nearNever(int x, int z) {
        for (int[] b : NEVER) if (x >= b[0] - 8 && x <= b[2] + 8 && z >= b[1] - 8 && z <= b[3] + 8) return true;
        return false;
    }
    private static boolean cold(ServerLevel ow, BlockPos p) { return ow.getBiome(p).value().coldEnoughToSnow(p); }
    private static boolean nearBuilt(boolean[] built, int a, int b, int r) {
        for (int i = Math.max(0, a - r); i <= Math.min(21, a + r); i++) for (int j = Math.max(0, b - r); j <= Math.min(21, b + r); j++) if (built[i * 22 + j]) return true;
        return false;
    }
    private static BlockState[] soil(String b, int t, int sea, int x, int z) {
        if (b.contains("badlands")) return new BlockState[]{Blocks.RED_SAND.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState()};
        if (b.contains("desert") || b.contains("beach") || t < sea - 1) return new BlockState[]{Blocks.SAND.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState()};
        if (b.startsWith("old_growth") && Harbor.noise(x, z, 7) > 0.55) return new BlockState[]{Blocks.PODZOL.defaultBlockState(), Blocks.DIRT.defaultBlockState()};
        return new BlockState[]{Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT.defaultBlockState()};
    }

    /** Plants that grew into a site: vines, bamboo, and whole wild trees (rooted in soil). beside = the margin round the pad. */
    private static int tidy(ServerLevel ow, int x, int z, int top, int floor, boolean beside) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int n = 0;
        for (int y = floor + 1; y <= top; y++) {
            BlockState s = ow.getBlockState(p.set(x, y, z));
            if (s.is(Blocks.VINE) || s.is(Blocks.BAMBOO) || s.is(Blocks.BAMBOO_SAPLING) || s.is(Blocks.COCOA)) { ow.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS); n++; loosen(ow, p); }
            else if (tree(s) && (beside || rooted(ow, p.immutable()))) n += fell(ow, p.immutable());
            else if (beside && s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT)) { ow.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS); n++; loosen(ow, p); }
            else if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.DISTANCE) >= 2) { ow.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS); n++; loosen(ow, p); }
        }
        return n;
    }
    private static boolean rooted(ServerLevel ow, BlockPos q) {
        BlockPos.MutableBlockPos p = q.mutable();
        while (tree(ow.getBlockState(p))) p.move(0, -1, 0);
        BlockState s = ow.getBlockState(p);
        return s.is(BlockTags.DIRT);
    }
    /** A whole wild tree: its connected logs, then the loose leaves hanging on them. */
    private static int fell(ServerLevel ow, BlockPos start) {
        ArrayDeque<BlockPos> q = new ArrayDeque<>(); Set<BlockPos> logs = new LinkedHashSet<>();
        q.add(start); logs.add(start);
        boolean leafy = false;
        while (!q.isEmpty() && logs.size() < 300) {
            BlockPos c = q.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = c.offset(dx, dy, dz);
                if (ow.getChunkSource().getChunkNow(n.getX() >> 4, n.getZ() >> 4) == null) continue;
                BlockState s = ow.getBlockState(n);
                if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT)) leafy = true;
                else if (tree(s) && logs.add(n)) q.add(n);
            }
        }
        if (!leafy) return 0;   // logs with no leaves of their own are somebody's timber
        int ax = start.getX(), az = start.getZ(), bx = ax, bz = az, ay = start.getY(), by = ay;
        for (BlockPos l : logs) {
            if (in(NEVER_LIST, l.getX(), l.getZ())) return 0;
            ax = Math.min(ax, l.getX()); bx = Math.max(bx, l.getX()); ay = Math.min(ay, l.getY()); by = Math.max(by, l.getY()); az = Math.min(az, l.getZ()); bz = Math.max(bz, l.getZ());
        }
        if (Hooks.claimed.test(new BoundingBox(ax - 3, ay, az - 3, bx + 3, by + 3, bz + 3))) return 0;
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos l : logs) ow.setBlock(l, air, FLAGS);
        for (BlockPos l : logs) loosen(ow, l);
        List<BlockPos> ring = new ArrayList<>(logs);
        int n = logs.size();
        for (int step = 0; step < 7 && !ring.isEmpty(); step++) {
            List<BlockPos> next = new ArrayList<>();
            for (BlockPos c : ring) for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
                BlockPos o = c.relative(dir);
                if (in(NEVER_LIST, o.getX(), o.getZ()) || ow.getChunkSource().getChunkNow(o.getX() >> 4, o.getZ() >> 4) == null) continue;
                BlockState s = ow.getBlockState(o);
                if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.DISTANCE) > step) {
                    ow.setBlock(o, air, FLAGS); next.add(o); n++; loosen(ow, o);
                    for (BlockPos v = o.below(); ow.getBlockState(v).is(Blocks.VINE) && !in(NEVER_LIST, v.getX(), v.getZ()); v = v.below()) ow.setBlock(v, air, FLAGS);
                } else if (s.is(Blocks.VINE)) { ow.setBlock(o, air, FLAGS); n++; loosen(ow, o); }
            }
            ring = next;
        }
        return n;
    }

    /** After a block is taken away without neighbour updates: vines with nothing left to hold them go (and the strands under them), and loose
     *  leaves beside it get a tick, so they learn their distance to a log again and can decay. */
    private static void loosen(ServerLevel ow, BlockPos gone) {
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            BlockPos o = gone.relative(dir);
            if (in(NEVER_LIST, o.getX(), o.getZ()) || ow.getChunkSource().getChunkNow(o.getX() >> 4, o.getZ() >> 4) == null) continue;
            BlockState s = ow.getBlockState(o);
            if (s.getBlock() instanceof LeavesBlock) { if (!s.getValue(LeavesBlock.PERSISTENT)) ow.scheduleTick(o, s.getBlock(), 1); }
            else if (s.is(Blocks.VINE) && !s.canSurvive(ow, o)) { ow.setBlock(o, Blocks.AIR.defaultBlockState(), FLAGS); loosen(ow, o); }
        }
    }

    /** Plants and trees of the biome on the new ground. */
    private static void plan(ServerLevel ow, Work w, int x0, int z0, long seed) {
        List<int[]> fresh = w.fresh; boolean[] built = w.built;
        RandomSource r = RandomSource.create(seed);
        var features = ow.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        Set<Integer> cells = new HashSet<>();
        Collections.shuffle(fresh, new Random(seed));
        for (int[] c : fresh) {
            BlockPos at = new BlockPos(c[0], c[1], c[2]);
            if (c[3] < 11 || !ow.getBlockState(at).isAir() || !ow.getBlockState(at.below()).is(BlockTags.DIRT)) continue;
            String b = ow.getBiome(at).unwrapKey().map(k -> k.location().getPath()).orElse("");
            boolean jungle = b.contains("jungle"), woods = jungle || b.contains("forest") || b.contains("taiga") || b.contains("grove") || b.contains("swamp");
            int cell = jungle ? 4 : woods ? 5 : 8;
            if (nearBuilt(built, c[0] - x0 + 3, c[2] - z0 + 3, 3) || !cells.add(Math.floorDiv(c[0], cell) * 4096 + Math.floorDiv(c[2], cell))) continue;
            double chance = woods ? 0.75 : b.contains("savanna") ? 0.3 : b.contains("plains") || b.contains("meadow") ? 0.04 : 0;
            if (r.nextDouble() >= chance) continue;
            ResourceKey<ConfiguredFeature<?, ?>> k = jungle ? (r.nextInt(10) < 4 ? TreeFeatures.JUNGLE_BUSH : r.nextBoolean() ? TreeFeatures.JUNGLE_TREE : TreeFeatures.FANCY_OAK)
                    : b.contains("cherry") ? TreeFeatures.CHERRY : b.contains("birch") ? TreeFeatures.BIRCH : b.contains("dark_forest") ? TreeFeatures.DARK_OAK
                    : b.contains("taiga") || b.contains("grove") || b.contains("snowy") ? TreeFeatures.SPRUCE : b.contains("swamp") ? TreeFeatures.SWAMP_OAK
                    : b.contains("savanna") ? TreeFeatures.ACACIA : r.nextInt(4) == 0 ? TreeFeatures.BIRCH : TreeFeatures.OAK;
            if (!nearNever(at.getX(), at.getZ())) w.plant.add(new Object[]{at, features.getOrThrow(k)});
        }
        for (int[] c : fresh) {
            BlockPos at = new BlockPos(c[0], c[1], c[2]);
            if (!ow.getBlockState(at).isAir() || !ow.getBlockState(at.below()).is(Blocks.GRASS_BLOCK)) continue;
            double q = r.nextDouble();
            Block plant = q < 0.22 ? Blocks.SHORT_GRASS : q < 0.25 ? Blocks.FERN : q < 0.262 ? (r.nextBoolean() ? Blocks.DANDELION : Blocks.POPPY) : null;
            if (plant != null) w.plant.add(new Object[]{at, plant});
        }
    }
}
