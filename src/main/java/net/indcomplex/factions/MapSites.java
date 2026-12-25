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
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Ground;
import net.indcomplex.core.Hooks;
import net.indcomplex.map.MapState;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

public final class MapSites {
    private MapSites() {}

    /** Flags in state.built: opened or closed from the console. Without one, a road listed in nations_map/held_roads.json is held. */
    private static final String OPEN = "rd|open|", CLOSE = "rd|close|";
    private static Map<String, String> heldList;
    /** road id -> why the offline check holds it (null = the list cannot be read: then every road is held) */
    private static Map<String, String> heldList() {
        if (heldList == null) try (var in = MapSites.class.getResourceAsStream("/data/indcomplex/nations_map/held_roads.json")) {
            Map<String, String> m = new LinkedHashMap<>();
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject()
                    .getAsJsonObject("held").entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsString()));
            heldList = m;
        } catch (Exception ex) { IndComplex.LOG.error("map sites: cannot read held_roads.json, no road is built until it is opened", ex); return null; }
        return heldList;
    }
    private static boolean held(String id) {
        if (net.indcomplex.living.road.LivingRoads.replaces(id)) return true;
        if (state.built.contains(CLOSE + id)) return true;
        if (state.built.contains(OPEN + id)) return false;
        Map<String, String> m = heldList();
        return m == null || m.containsKey(id);
    }

    /** /indcmap road list | open <id> | close <id> (operators). Saved with the world, no restart. A built road stays as it is. */
    @net.neoforged.fml.common.EventBusSubscriber(modid = IndComplex.MODID, bus = net.neoforged.fml.common.EventBusSubscriber.Bus.GAME)
    public static final class RoadCommands {
        @net.neoforged.bus.api.SubscribeEvent
        public static void register(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
            e.getDispatcher().register(net.minecraft.commands.Commands.literal("indcmap").requires(s -> s.hasPermission(2))
                    .then(net.minecraft.commands.Commands.literal("road")
                            .then(net.minecraft.commands.Commands.literal("list").executes(c -> say(c.getSource(), roadList())))
                            .then(net.minecraft.commands.Commands.literal("open").then(net.minecraft.commands.Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                                    .executes(c -> say(c.getSource(), setRoad(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "id"), true)))))
                            .then(net.minecraft.commands.Commands.literal("close").then(net.minecraft.commands.Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                                    .executes(c -> say(c.getSource(), setRoad(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "id"), false)))))));
        }
        private static int say(net.minecraft.commands.CommandSourceStack src, String text) {
            src.sendSuccess(() -> net.minecraft.network.chat.Component.literal(text), false);
            return 1;
        }
    }
    private static String setRoad(String id, boolean open) {
        if (map == null || state == null) return "This world was not made with the Nations Map preset.";
        if (map.roads.stream().noneMatch(r -> r.id().equals(id))) return "No such road: " + id;
        state.built.remove(open ? CLOSE + id : OPEN + id);
        state.built.add((open ? OPEN : CLOSE) + id);
        state.setDirty();
        IndComplex.LOG.info("map sites: road {} {}", id, open ? "opened" : "closed");
        return id + (state.built.contains(id) ? " is already built and stays as it is" : open ? " opened" : " closed");
    }
    private static String roadList() {
        if (map == null || state == null) return "This world was not made with the Nations Map preset.";
        List<String> h = new ArrayList<>(), o = new ArrayList<>();
        int built = 0;
        for (NationMap.Line r : map.roads) {
            if (state.built.contains(r.id())) built++;
            else if (held(r.id())) h.add(r.id().replace("road_", ""));
            else if (state.built.contains(OPEN + r.id())) o.add(r.id().replace("road_", ""));
        }
        return built + " built, " + h.size() + " held: road_ " + String.join(" ", h) + (o.isEmpty() ? "" : " | opened by command: road_ " + String.join(" ", o));
    }
    private static final Rotation[] ROTS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
    private static NationMap map;
    private static MapState state;
    private static NationMap.Site curSite;
    private static NationMap.Line curRoad;
    private static Factions.Job roadJob;
    private static List<int[]> roadPoly;
    private static int gateSince = -1, lastBuild = -1000, lastBg = -100000;
    private static final Set<String> skipped = new HashSet<>();
    private static String note = "idle";
    private static final Map<String, String> stopped = new java.util.TreeMap<>();
    private static final Set<String> asked = new HashSet<>();
    private static final String FIX = "fix1|";
    private static final int SEG = 48, CTX = 20;
    private static final Map<String, List<int[]>> repTiles = new HashMap<>(), repRaw = new HashMap<>();
    private static final Map<String, List<Integer>> repStations = new HashMap<>();
    private static final ArrayDeque<String> forced = new ArrayDeque<>();
    /** Dev: build this site or road next, whoever is near (/indcmap build). */
    public static void force(String id) { forced.add(id); }
    /** for /indcmap status */
    public static List<String> stopped() { return stopped.entrySet().stream().map(e -> e.getKey() + " stopped: " + e.getValue()).toList(); }

    public static void start(MinecraftServer s, ServerLevel ow) {
        NationMap.mapMode = true; map = NationMap.get(); state = MapState.get(ow);
        curSite = null; curRoad = null; roadJob = null; roadPoly = null; gateSince = -1; lastBuild = -1000; lastBg = -100000; skipped.clear(); stopped.clear(); asked.clear();
        FactionData d = FactionData.get(ow); Factions.lastData = d;
        d.built = true; d.setDirty();
        try { var wb = ow.getWorldBorder(); wb.setCenter(0, 0); if (wb.getSize() > 2 * NationMap.BORDER + 1000 || Math.abs(wb.getSize() - 26000) < 1) wb.setSize(2.0 * NationMap.BORDER); } catch (Exception ignored) { }
        for (NationMap.Site st : map.sites) if (state.built.contains(st.id())) { int h = st.size() / 2 + 8; int[] at = standsAt(ow, st); Hooks.reservedAreas.add(new BoundingBox(at[0] - h, ow.getMinBuildHeight(), at[1] - h, at[0] + h, ow.getMaxBuildHeight() - 1, at[1] + h)); }
        IndComplex.LOG.info("map sites: {} of {} sites and {} of {} roads already built", state.built.stream().filter(map.byId::containsKey).count(), map.sites.size(), state.built.stream().filter(k -> k.startsWith("road_")).count(), map.roads.size());
    }

    /** Nations map: the capital's air base has a fixed pad. True when the map has one for this nation (it is queued with Mil), false = use the old search. */
    public static boolean queueMapBase(ServerLevel lv, String nation) {
        if (!NationMap.mapMode || state == null) return false;
        boolean any = false;
        for (NationMap.Site b : map.sitesOf("base")) {
            if (!NationMap.known(b.nation()).equals(nation)) continue;
            any = true;
            if (state.built.contains(b.id())) continue;
            {
                try { net.indcomplex.military.Mil.queueBase(lv, new BlockPos(b.x(), 0, b.z()), nation, Rotation.values()[Math.floorMod(b.rot(), 4)], b.y() - 1); }
                catch (Exception ex) { IndComplex.LOG.error("map sites: air base {} failed", b.id(), ex); return false; }
                state.built.add(b.id()); state.setDirty();
            }
            return true;
        }
        return any;
    }

    public static String describe() { return note; }

    /** SiteCheck for builders outside this package: what stands on the rectangle (y = top block of the ground), "block at x y z"; null = free. */
    public static String standing(ServerLevel ow, int x0, int z0, int x1, int z1, int y) {
        if (!NationMap.mapMode || map == null) return null;
        BlockPos p = SiteCheck.blocked(ow, x0, z0, x1, z1, y);
        return p == null ? null : SiteCheck.path(ow.getBlockState(p)) + " at " + p.getX() + " " + p.getY() + " " + p.getZ();
    }

    public static String standing(ServerLevel ow, int x0, int z0, int x1, int z1, int y, java.util.function.BiPredicate<net.minecraft.world.level.block.state.BlockState, BlockPos> also) {
        if (!NationMap.mapMode || map == null) return null;
        BlockPos p = SiteCheck.blocked(ow, x0, z0, x1, z1, y, java.util.Set.of(), also);
        return p == null ? null : SiteCheck.path(ow.getBlockState(p)) + " at " + p.getX() + " " + p.getY() + " " + p.getZ();
    }

    /** The same, not counting our own boards at these positions. */
    public static String standing(ServerLevel ow, int x0, int z0, int x1, int z1, int y, java.util.Set<Long> boards) {
        if (!NationMap.mapMode || map == null) return null;
        BlockPos p = SiteCheck.blocked(ow, x0, z0, x1, z1, y, boards);
        return p == null ? null : SiteCheck.path(ow.getBlockState(p)) + " at " + p.getX() + " " + p.getY() + " " + p.getZ();
    }

    /** true, and noted, when something that is neither the world's nor our own roads stands on the land of a site about to be built the first time */
    private static boolean stop(ServerLevel ow, NationMap.Site st, int x0, int z0, int x1, int z1) {
        if (asked.contains(st.id()) || state.built.contains("again|" + st.id())) return false;   // "again": fresh land, half of it still stands
        BlockPos p = SiteCheck.blocked(ow, x0, z0, x1, z1, st.y() - 1);
        if (p == null) return false;
        String at = SiteCheck.path(ow.getBlockState(p)) + " at " + p.getX() + " " + p.getY() + " " + p.getZ();
        skipped.add(st.id()); stopped.put(st.id(), at);
        IndComplex.LOG.warn("map sites: {} stopped, {} stands on its land, nothing changed (indcmap build {} builds it anyway)", st.id(), at, st.id());
        return true;
    }

    /** What kind of thing to build for a map site, and how big it is (registered site builders win; else the nearest ordinary builder). */
    private static String kindFor(NationMap.Site s) {
        return switch (s.kind()) {
            case "capital" -> "capital";
            case "estate" -> "estate";
            case "town" -> s.variant().isEmpty() ? "market" : s.variant();
            case "outpost" -> "outpost";
            default -> s.kind();
        };
    }
    /** Key in Hooks.siteBuilders / siteSizes: power plants are "plant_<type>" (energy/PlantType.site()), everything else its kind. */
    private static String key(NationMap.Site s) { return s.kind().equals("plant") ? "plant_" + s.variant() : s.kind(); }
    public static int sizeFor(NationMap.Site s) {
        Integer reg = Hooks.siteSizes.get(key(s));
        if (reg != null && Hooks.siteBuilders.containsKey(key(s))) return reg;
        return switch (s.kind()) {
            case "hamlet" -> Cities.OUT;
            case "colony" -> Towns.SIZE;
            case "dock" -> 56;
            default -> Factions.footprint(kindFor(s));
        };
    }
    private static boolean buildable(NationMap.Site s) {
        return switch (s.kind()) { case "capital", "estate", "town", "outpost", "hamlet", "colony", "dock" -> true; case "base" -> false; default -> Hooks.siteBuilders.containsKey(key(s)); };
    }

    private static double nearest(List<ServerPlayer> ps, double x, double z) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : ps) { double dx = p.getX() - x, dz = p.getZ() - z; best = Math.min(best, dx * dx + dz * dz); }
        return Math.sqrt(best);
    }
    public static void tick(MinecraftServer s, int t) {
        if (map == null || state == null) return;
        ServerLevel ow = s.overworld();
        if (roadJob != null && held(curRoad.id())) { Roads.reset(); roadJob = null; roadPoly = null; curRoad = null; note = "idle"; }   // closed while it was building
        if (roadJob != null) {
            if (t % 2 != 0) return;
            boolean done;
            try { done = Roads.advance(ow, roadJob, t); } catch (Exception ex) { IndComplex.LOG.error("map sites: road {} failed", curRoad.id(), ex); done = true; }
            if (done) {
                if (Roads.stopped != null) { note = curRoad.id() + " stopped: " + Roads.stopped; state.built.remove(OPEN + curRoad.id()); state.built.add(CLOSE + curRoad.id()); Roads.stopped = null; }   // /indcmap road open looks again
                else { state.built.add(curRoad.id()); state.built.add(FIX + curRoad.id()); note = "built " + curRoad.id(); }
                IndComplex.LOG.info("map sites: road {} {}", curRoad.id(), note.startsWith("built") ? "built" : "stopped and closed");
                state.setDirty(); roadJob = null; roadPoly = null; curRoad = null; lastBuild = t;
            }
            return;
        }
        if (t % 20 != 0 || t < 200) return;
        List<ServerPlayer> ps = s.getPlayerList().getPlayers();
        if (curSite == null && !forced.isEmpty()) {
            String id = forced.poll();
            NationMap.Site fs = map.byId.get(id);
            if (fs != null && !state.built.contains(id)) { curSite = fs; gateSince = t; asked.add(id); skipped.remove(id); stopped.remove(id); note = "building " + fs.name(); }
            else if (id.startsWith("road_") && !state.built.contains(id) && held(id)) IndComplex.LOG.info("map sites: road {} is held, not built (/indcmap road open {})", id, id);
            else if (id.startsWith("road_")) for (NationMap.Line r : map.roads) if (r.id().equals(id) && !state.built.contains(id)) {
                List<int[]> poly = polyFor(ow, r);
                if (poly != null && poly.size() > 1) { curRoad = r; roadPoly = poly; roadJob = new Factions.Job(r.nation() == null || r.nation().isEmpty() ? "neutral" : r.nation(), "road", poly.get(0)[0], poly.get(0)[1], null, "M|" + r.id() + "|" + r.a() + " to " + r.b()); note = "building road " + r.id(); return; }
            }
        }
        if (ps.isEmpty() && curSite == null) return;
        if (curSite == null) {
            if (t - lastBuild < 60) return;
            NationMap.Site best = null; double bd = 1e18;
            for (NationMap.Site st : map.sites) {
                if (state.built.contains(st.id()) || skipped.contains(st.id()) || !buildable(st)) continue;
                double d = nearest(ps, st.x(), st.z());
                double range = st.kind().equals("capital") ? 950 : st.kind().equals("colony") || st.kind().equals("town") || st.kind().equals("estate") ? 750 : 620;
                if (d < range && d < bd) { bd = d; best = st; }
            }
            if (best == null && t - lastBg > 3000 && roomToBuild()) {   // background: the capital nearest to a player
                for (NationMap.Site st : map.sites) {
                    if (!st.kind().equals("capital") || state.built.contains(st.id()) || skipped.contains(st.id())) continue;
                    double d = nearest(ps, st.x(), st.z());
                    if (d < bd) { bd = d; best = st; }
                }
                if (best != null) lastBg = t;
            }
            if (best != null) { curSite = best; gateSince = t; note = "building " + best.name(); }
            else if (!pickRoad(ow, ps, t)) return;
            if (curSite == null) return;
        }
        NationMap.Site st = curSite;
        int size = sizeFor(st), x0 = st.x() - size / 2, z0 = st.z() - size / 2, m = Ground.MARGIN + 16;
        if (ChunkGate.ready(ow, x0 - m, z0 - m, x0 + size + m, z0 + size + m) || t - gateSince > 2400) {
            curSite = null; lastBuild = t;
            long t0 = System.nanoTime();
            if (LATE.contains(st.id()) && livedOn(ow, x0, z0, size, st.y())) { skipped.add(st.id()); IndComplex.LOG.warn("map sites: {} not built, somebody has been on that land at {} {}", st.name(), st.x(), st.z()); return; }
            int[] q = {x0, z0, x0 + size - 1, z0 + size - 1};
            if (st.kind().equals("dock")) {   // only the quay's own strip
                int dir = Math.floorMod(st.rot(), 4), dx = new int[]{0, 1, 0, -1}[dir], dz = new int[]{-1, 0, 1, 0}[dir], ex = st.x() + dx * 39, ez = st.z() + dz * 39;
                q = new int[]{Math.min(st.x(), ex) - 2 * Math.abs(dz), Math.min(st.z(), ez) - 2 * Math.abs(dx), Math.max(st.x(), ex) + 2 * Math.abs(dz), Math.max(st.z(), ez) + 2 * Math.abs(dx)};
            }
            try {
                if (stop(ow, st, q[0], q[1], q[2], q[3])) { note = "stopped " + st.name(); return; }
                net.indcomplex.world.Fresh.clear(ow, q[0], q[1], q[2], q[3]);
                buildSite(ow, st);
                state.built.add(st.id()); state.setDirty();
                IndComplex.LOG.info("map sites: built {} ({}) at {} {} in {} ms", st.name(), st.kind(), st.x(), st.z(), (System.nanoTime() - t0) / 1_000_000);
            } catch (Exception ex) { IndComplex.LOG.error("map sites: failed building {}", st.name(), ex); skipped.add(st.id()); }
        }
    }

    /** Sites added to the map after worlds already existed: such a world may hold a player's work there, so the pad is only built on land nobody has used. */
    private static final Set<String> LATE = Set.of("verdant_estate_1", "ostrand_estate_1");
    private static boolean livedOn(ServerLevel ow, int x0, int z0, int size, int y) {
        for (int cx = x0 >> 4; cx <= (x0 + size - 1) >> 4; cx++) for (int cz = z0 >> 4; cz <= (z0 + size - 1) >> 4; cz++) {
            var c = ow.getChunk(cx, cz);
            if (c.getInhabitedTime() > 3600 || c.getBlockEntitiesPos().stream().anyMatch(p -> p.getY() >= y - 3)) return true;   // 3 minutes beside it, or a chest, sign, machine... at ground level
        }
        return false;
    }

    private static boolean roomToBuild() {
        Runtime r = Runtime.getRuntime();
        return r.maxMemory() - (r.totalMemory() - r.freeMemory()) > 1_500L << 20;
    }

    private static void buildSite(ServerLevel ow, NationMap.Site site) {
        NationMap.Site st = new NationMap.Site(site.id(), site.kind(), NationMap.known(site.nation()), site.variant(), site.x(), site.z(), site.y(), site.size(), site.rot(), site.name(), site.w(), site.d(), site.landmass(), site.harbour());
        int y = st.y() - 1;   // the map height is the first air block; the pad's top solid block is one lower
        switch (st.kind()) {
            case "capital", "estate", "town", "outpost" -> Factions.place(ow, st.nation(), kindFor(st), st.x(), st.z(), y, st.name());
            case "hamlet", "colony", "insurgent_city", "insurgent_village", "insurgent_camp" -> {
                Hooks.SiteBuilder b = Hooks.siteBuilders.get(st.kind());
                if (b != null) {
                    int sz = sizeFor(st), h = sz / 2 + 8;
                    Hooks.reservedAreas.add(new BoundingBox(st.x() - h, ow.getMinBuildHeight(), st.z() - h, st.x() + h, ow.getMaxBuildHeight() - 1, st.z() + h));
                    b.build(ow, new BlockPos(st.x(), y, st.z()), Rotation.NONE, st.nation(), st.name());
                } else if (st.kind().equals("hamlet")) Factions.place(ow, st.nation(), "outpost", st.x(), st.z(), y, st.name());
                else if (st.kind().equals("colony")) Factions.place(ow, st.nation(), "farming", st.x(), st.z(), y, st.name());
            }
            case "dock" -> buildDock(ow, st);
            case "plant" -> {
                Hooks.SiteBuilder b = Hooks.siteBuilders.get(key(st));
                if (b != null) {
                    int h = sizeFor(st) / 2 + 8;
                    Hooks.reservedAreas.add(new BoundingBox(st.x() - h, ow.getMinBuildHeight(), st.z() - h, st.x() + h, ow.getMaxBuildHeight() - 1, st.z() + h));
                    b.build(ow, new BlockPos(st.x(), y, st.z()), Rotation.NONE, st.nation(), st.name());
                }
            }
            default -> { }
        }
    }

    /** A plain timber quay for islands without a town harbour: deck 5 wide and 40 long running out to sea from the shore, posts down to the seabed, rails and two lamps. */
    private static void buildDock(ServerLevel ow, NationMap.Site st) {
        int dir = Math.floorMod(st.rot(), 4);   // 0 N, 1 E, 2 S, 3 W
        int dx = new int[]{0, 1, 0, -1}[dir], dz = new int[]{-1, 0, 1, 0}[dir], sx = -dz, sz = dx;
        int deck = ChunkGate.sea(ow) + 1;
        var planks = net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState();
        var log = net.minecraft.world.level.block.Blocks.SPRUCE_LOG.defaultBlockState();
        var fence = net.minecraft.world.level.block.Blocks.SPRUCE_FENCE.defaultBlockState();
        Hooks.reservedAreas.add(new BoundingBox(st.x() - 30, ow.getMinBuildHeight(), st.z() - 30, st.x() + 30, ow.getMaxBuildHeight() - 1, st.z() + 30));
        for (int i = 0; i < 40; i++) for (int w = -2; w <= 2; w++) {
            int x = st.x() + dx * i + sx * w, z = st.z() + dz * i + sz * w;
            BlockPos p = new BlockPos(x, deck, z);
            ow.setBlock(p, planks, 2);
            for (int k = 1; k < 4; k++) { BlockPos a = p.above(k); if (!ow.getBlockState(a).isAir() && !ow.getBlockState(a).canBeReplaced()) ow.setBlock(a, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2); }
            if (Math.abs(w) == 2 && i % 6 == 0) for (int y = deck - 1; y > ow.getMinBuildHeight() && ow.getBlockState(new BlockPos(x, y, z)).isAir() || ow.getBlockState(new BlockPos(x, y, z)).getFluidState().isSource(); y--) ow.setBlock(new BlockPos(x, y, z), log, 2);
            if (Math.abs(w) == 2 && i > 3) ow.setBlock(p.above(), fence, 2);
            if (Math.abs(w) == 2 && i % 12 == 6) ow.setBlock(p.above(2), net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState(), 2);
        }
    }


    private static boolean repair(ServerLevel ow, List<ServerPlayer> ps) {
        for (NationMap.Line r : map.roads) {
            if (!state.built.contains(r.id()) || state.built.contains(FIX + r.id())) continue;
            double d = 1e18;
            for (int[] p : r.pts()) d = Math.min(d, nearest(ps, p[0], p[1]));
            if (d > 220) continue;
            List<int[]> poly = polyFor(ow, r);
            if (poly == null || poly.size() < 2) { state.built.add(FIX + r.id()); state.setDirty(); continue; }
            List<int[]> raw = repRaw.computeIfAbsent(r.id(), k -> Roads.rawTiles(poly));
            List<int[]> tiles = repTiles.computeIfAbsent(r.id(), k -> Roads.plan(ow, poly));
            List<Integer> hits = repStations.computeIfAbsent(r.id(), k -> net.indcomplex.rail.Rail.stationsHit(ow, raw));
            for (int sid : hits) {
                String fk = FIX + "stn|" + sid + "|" + r.id();
                if (state.built.contains(fk)) continue;
                var box = net.indcomplex.rail.Rail.stationBoxes(ow);
                if (!net.indcomplex.rail.Rail.rebuildStation(ow, sid)) continue;   // chunks not all here yet
                for (BoundingBox b : box) for (int[] q : raw) if (q[0] >= b.minX() - 5 && q[0] <= b.maxX() + 5 && q[1] >= b.minZ() - 5 && q[1] <= b.maxZ() + 5) { Roads.eraseStub(ow, b, raw); break; }
                state.built.add(fk); state.setDirty(); note = "repaired station " + sid; return true;
            }
            int pieces = (tiles.size() + SEG - 1) / SEG, doneN = 0;
            for (int k = 0; k < pieces; k++) {
                String key = FIX + r.id() + "|" + k;
                if (state.built.contains(key)) { doneN++; continue; }
                int s0 = k * SEG, e0 = Math.min(tiles.size(), s0 + SEG), a = Math.max(0, s0 - CTX), b = Math.min(tiles.size(), e0 + CTX);
                boolean loaded = true;
                for (int i = a; i < b && loaded; i += 4) { int[] q = tiles.get(i); loaded = net.indcomplex.core.ChunkGate.around(ow, new BlockPos(q[0], 0, q[1])) && net.indcomplex.core.ChunkGate.around(ow, new BlockPos(q[0] + 6, 0, q[1] + 6)) && net.indcomplex.core.ChunkGate.around(ow, new BlockPos(q[0] - 6, 0, q[1] - 6)); }
                if (!loaded || nearest(ps, tiles.get((s0 + e0) / 2)[0], tiles.get((s0 + e0) / 2)[1]) > 180) continue;
                try { Roads.repairPiece(ow, tiles, s0, e0, CTX, r.id()); } catch (Exception ex) { IndComplex.LOG.error("map sites: repair of {} piece {} failed", r.id(), k, ex); }
                state.built.add(key); state.setDirty(); note = "repaired " + r.id() + " piece " + k; return true;
            }
            if (doneN == pieces) {
                boolean stnOk = true; for (int sid : hits) if (!state.built.contains(FIX + "stn|" + sid + "|" + r.id())) stnOk = false;
                if (stnOk) { state.built.add(FIX + r.id()); state.setDirty(); repTiles.remove(r.id()); repRaw.remove(r.id()); repStations.remove(r.id()); IndComplex.LOG.info("map sites: road {} repaired (12-21 fix)", r.id()); }
            }
        }
        return false;
    }

    private static boolean pickRoad(ServerLevel ow, List<ServerPlayer> ps, int t) {
        NationMap.Line best = null; double bd = 1e18;
        for (NationMap.Line r : map.roads) {
            if (state.built.contains(r.id()) || held(r.id())) continue;
            if (!(r.a().equals("spawn") || state.built.contains(r.a())) || !(r.b().equals("spawn") || state.built.contains(r.b()))) continue;
            double d = 1e18;
            for (int i = 0; i < r.pts().length; i++) d = Math.min(d, nearest(ps, r.pts()[i][0], r.pts()[i][1]));
            if (d < 500 && d < bd) { bd = d; best = r; }
        }
        if (best == null) { note = "idle"; return false; }
        List<int[]> poly = polyFor(ow, best);
        if (poly == null || poly.size() < 2) { state.built.add(best.id()); return false; }
        curRoad = best; roadPoly = poly;
        roadJob = new Factions.Job(best.nation() == null || best.nation().isEmpty() ? "neutral" : best.nation(), "road", poly.get(0)[0], poly.get(0)[1], null, "M|" + best.id() + "|" + best.a() + " to " + best.b());
        note = "building road " + best.id();
        return true;
    }

    /** Where the map will build (core/Planned): every site pad, the estates' exit roads, the outposts beside towns, and every road line. */
    public static List<int[]> plannedFootprints(ServerLevel ow) {
        if (map == null) map = NationMap.get();
        List<int[]> out = new ArrayList<>();
        for (NationMap.Site s : map.sites) {
            int[] at = standsAt(ow, s);
            int x = at[0], z = at[1];
            if (s.kind().equals("dock")) {   // buildDock: a quay 5 wide, 40 long
                int dir = Math.floorMod(s.rot(), 4), ex = x + new int[]{0, 1, 0, -1}[dir] * 39, ez = z + new int[]{-1, 0, 1, 0}[dir] * 39;
                out.add(new int[]{Math.min(x, ex) - 2, Math.min(z, ez) - 2, Math.max(x, ex) + 2, Math.max(z, ez) + 2});
                continue;
            }
            if (s.kind().equals("base")) { out.add(new int[]{x - s.w() / 2 - 4, z - s.d() / 2 - 4, x + s.w() / 2 + 4, z + s.d() / 2 + 4}); continue; }
            int size = sizeFor(s), x0 = x - size / 2, z0 = z - size / 2;
            out.add(new int[]{x0, z0, x0 + size - 1, z0 + size - 1});
            if (s.kind().equals("estate")) {   // factions/Estate: two 7 wide roads out of the sides
                out.add(new int[]{x0 - 81, z0 + 48, x0 - 1, z0 + 54});
                out.add(new int[]{x0 + size, z0 + 48, x0 + size + 80, z0 + 54});
            }
            boolean village = s.kind().equals("hamlet") || s.kind().equals("town") && s.variant().equals("farming");
            if (s.kind().equals("town") || s.kind().equals("hamlet") || s.kind().equals("colony"))
                out.add(net.indcomplex.military.Mil.plannedOutpost(x, z, village ? 2 : 1, s.kind().equals("colony") ? 72 : s.kind().equals("hamlet") ? 36 : 52));
        }
        for (NationMap.Line r : net.indcomplex.living.road.LivingRoads.lines()) net.indcomplex.core.Planned.line(out, List.of(r.pts()));
        for (NationMap.Line r : map.roads) {
            List<int[]> pts = polyFor(ow, r);
            if (pts != null) net.indcomplex.core.Planned.line(out, pts);
            // a capital that is not built yet has no gate recorded: keep the ground between its gate and the road's end too
            for (boolean start : new boolean[]{true, false}) {
                NationMap.Site s = map.byId.get(start ? r.a() : r.b());
                if (s == null || !s.kind().equals("capital") || r.pts().length < 2 || FactionData.get(ow).gates.containsKey(s.nation())) continue;
                int n = r.pts().length, size = sizeFor(s);
                int[] end = r.pts()[start ? 0 : n - 1], nb = r.pts()[start ? 1 : n - 2];
                int[] g = Factions.gateAt(s.x() - size / 2, s.z() - size / 2, size, Factions.rotOf(s.rot()));
                Direction dir = Direction.values()[g[2]];
                if ((nb[0] - s.x()) * dir.getStepX() + (nb[1] - s.z()) * dir.getStepZ() <= s.size() / 2 + 8) continue;
                net.indcomplex.core.Planned.line(out, List.of(end, new int[]{g[0] + dir.getStepX() * 30, g[1] + dir.getStepZ() * 30}, new int[]{g[0] + dir.getStepX() * 2, g[1] + dir.getStepZ() * 2}));
            }
        }
        return out;
    }

    /** The pads of map sites nothing has been built on yet (core/Planned.taken). */
    public static List<int[]> unbuiltFootprints(ServerLevel ow) {
        if (map == null) map = NationMap.get();
        MapState built = MapState.get(ow);
        List<int[]> out = new ArrayList<>();
        for (NationMap.Site s : map.sites) {
            if (built.built.contains(s.id())) continue;
            int[] at = standsAt(ow, s);
            int w = s.kind().equals("base") ? s.w() + 8 : s.kind().equals("dock") ? 82 : sizeFor(s), d = s.kind().equals("base") ? s.d() + 8 : s.kind().equals("dock") ? 82 : w;
            out.add(new int[]{at[0] - w / 2, at[1] - d / 2, at[0] + (w - 1) / 2, at[1] + (d - 1) / 2});
        }
        return out;
    }

    /** Every map road and living road (highways and the side roads to the warehouses), built or not. */
    public static List<int[]> roadFootprints(ServerLevel ow) {
        if (map == null) map = NationMap.get();
        List<int[]> out = new ArrayList<>();
        for (NationMap.Line r : net.indcomplex.living.road.LivingRoads.lines()) net.indcomplex.core.Planned.line(out, List.of(r.pts()));
        for (NationMap.Line r : map.roads) { List<int[]> pts = polyFor(ow, r); if (pts != null) net.indcomplex.core.Planned.line(out, pts); }
        for (List<int[]> l : CombRoad.lines(ow)) net.indcomplex.core.Planned.line(out, l);
        return out;
    }

    static List<List<int[]>> builtRoadLines(ServerLevel ow) {
        if (map == null) map = NationMap.get();
        MapState st = MapState.get(ow);
        List<List<int[]>> out = new ArrayList<>();
        for (NationMap.Line r : map.roads) if (st.built.contains(r.id())) { List<int[]> pts = polyFor(ow, r); if (pts != null && pts.size() > 1) out.add(pts); }
        return out;
    }
    static List<int[]> roadLine(ServerLevel ow, String id) {
        if (map == null) map = NationMap.get();
        for (NationMap.Line r : map.roads) if (r.id().equals(id)) return polyFor(ow, r);
        return null;
    }

    /** A town or capital of the map: its own pad as {@link #plannedFootprints} lists it, and the world boxes {x0, z0, x1, z1} of the buildings
     *  and lots its drawn plan puts there (none for a pad drawn by Java code). */
    public record Home(int[] pad, List<int[]> plan) {}

    /** The settlement whose centre is x z, or null. */
    public static Home homeAt(ServerLevel ow, int x, int z) {
        if (map == null) map = NationMap.get();
        NationMap.Site s = map.siteAt(x, z, 2);
        if (s == null || !List.of("capital", "town", "hamlet", "colony").contains(s.kind())) return null;
        int size = sizeFor(s), x0 = s.x() - size / 2, z0 = s.z() - size / 2;
        List<int[]> rects = new ArrayList<>(), out = new ArrayList<>();
        if (s.kind().equals("capital") || s.kind().equals("town")) {   // the plan Factions.place draws: same nation, seed and turn
            String n = NationMap.known(s.nation());
            long seed = (long) s.x() * 341873128712L + s.z() * 132897987541L + n.hashCode();
            var p = net.indcomplex.world.plan.PlanBuilder.find(n, s.kind(), size, seed, net.indcomplex.world.plan.PlanBuilder.mapHarbour(s.x(), s.z()));
            if (p != null) {
                for (var b : p.buildings) { int[] wd = net.indcomplex.world.plan.PlanBuilder.lotSize(n, b); rects.add(new int[]{b.x(), b.z(), b.x() + wd[0] - 1, b.z() + wd[1] - 1}); }
                for (var l : p.lots) rects.add(new int[]{l.x(), l.z(), l.x() + l.w() - 1, l.z() + l.d() - 1});
            }
        }
        Rotation rot = Factions.rotOf(s.rot());
        for (int[] r : rects) {
            int[] a = turn(r[0], r[1], size, rot), c = turn(r[2], r[3], size, rot);
            out.add(new int[]{x0 + Math.min(a[0], c[0]), z0 + Math.min(a[1], c[1]), x0 + Math.max(a[0], c[0]), z0 + Math.max(a[1], c[1])});
        }
        return new Home(new int[]{x0, z0, x0 + size - 1, z0 + size - 1}, out);
    }

    /** A plan cell on a square pad after the turn (factions/Canvas.wX, wZ). */
    private static int[] turn(int x, int z, int size, Rotation rot) {
        return switch (rot) {
            case NONE -> new int[]{x, z};
            case CLOCKWISE_90 -> new int[]{size - 1 - z, x};
            case CLOCKWISE_180 -> new int[]{size - 1 - x, size - 1 - z};
            case COUNTERCLOCKWISE_90 -> new int[]{z, size - 1 - x};
        };
    }

    /** The corridor of the shipped map, with both ends moved to the real gate / wall side of the sites as they were built. */
    static List<int[]> polyFor(ServerLevel ow, NationMap.Line r) {
        if (map == null) map = NationMap.get();
        List<int[]> out = new ArrayList<>();
        for (int[] p : r.pts()) out.add(new int[]{p[0], p[1]});
        if (out.size() < 2) return null;
        adjustEnd(ow, out, r.a(), true); adjustEnd(ow, out, r.b(), false);
        clearOfMoved(ow, out, r.a()); clearOfMoved(ow, out, r.b());
        return out;
    }
    private static int[] standsAt(ServerLevel ow, NationMap.Site s) {
        if (s.kind().equals("estate") && MapState.get(ow).built.contains(s.id())) {
            String pre = NationMap.known(s.nation()) + "_";
            for (Claim c : PropertyData.get(ow).exts) {
                if (!c.key.startsWith(pre)) continue;
                String[] p = c.key.substring(pre.length()).split("_");
                if (p.length != 3) continue;
                try {
                    int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
                    if (Math.abs(x - s.x()) <= 64 && Math.abs(z - s.z()) <= 64) return new int[]{x, z};
                } catch (NumberFormatException ignored) { }
            }
        }
        return new int[]{s.x(), s.z()};
    }
    /** An estate still at its old place: the map's points that now lie on it are left out, so the road goes to its gate and not over it. */
    private static void clearOfMoved(ServerLevel ow, List<int[]> out, String id) {
        NationMap.Site s = map.byId.get(id);
        if (s == null) return;
        int[] at = standsAt(ow, s);
        if (at[0] == s.x() && at[1] == s.z()) return;
        int h = sizeFor(s) / 2 + 2;
        for (int i = out.size() - 2; i > 0; i--) if (Math.abs(out.get(i)[0] - at[0]) < h && Math.abs(out.get(i)[1] - at[1]) < h) out.remove(i);
    }
    private static void adjustEnd(ServerLevel ow, List<int[]> out, String id, boolean start) {
        NationMap.Site s = map.byId.get(id);
        if (s == null) return;
        int idx = start ? 0 : out.size() - 1, nb = start ? 1 : out.size() - 2;
        if (s.kind().equals("capital")) {
            int[] g = FactionData.get(ow).gates.get(s.nation());
            if (g != null) {
                Direction dir = Direction.values()[g[2]];
                if ((out.get(nb)[0] - s.x()) * dir.getStepX() + (out.get(nb)[1] - s.z()) * dir.getStepZ() <= s.size() / 2 + 8) return;
                int[] e = {g[0] + dir.getStepX() * 2, g[1] + dir.getStepZ() * 2}, e2 = {g[0] + dir.getStepX() * 30, g[1] + dir.getStepZ() * 30};
                out.remove(idx);
                if (start) { out.add(0, e2); out.add(0, e); } else { out.add(e2); out.add(e); }
                return;
            }
        }
        int[] at = standsAt(ow, s);
        int hx = s.kind().equals("base") ? s.w() / 2 : sizeFor(s) / 2, hz = s.kind().equals("base") ? s.d() / 2 : hx, cx = at[0], cz = at[1];
        double dx = out.get(nb)[0] - cx, dz = out.get(nb)[1] - cz;
        int[] e = Math.abs(dx) * hz >= Math.abs(dz) * hx ? new int[]{cx + (dx >= 0 ? hx + 2 : -hx - 2), cz} : new int[]{cx, cz + (dz >= 0 ? hz + 2 : -hz - 2)};
        out.set(idx, e);
    }

    /** Roads.advance asks for the corridor of a "M|..." job here. */
    /** maptrue: the map roads that were really built, as they were laid. */
    public static List<List<int[]>> builtRoads(ServerLevel ow) {
        if (map == null) map = NationMap.get();
        MapState st = MapState.get(ow);
        List<List<int[]>> out = new ArrayList<>();
        for (NationMap.Line r : map.roads) {
            if (!st.built.contains(r.id())) continue;
            List<int[]> pts = polyFor(ow, r);
            if (pts != null && pts.size() > 1) out.add(pts);
        }
        return out;
    }
    static List<int[]> roadPolyline(String jobName) { return curRoad != null && jobName.startsWith("M|" + curRoad.id() + "|") ? roadPoly : null; }
}
