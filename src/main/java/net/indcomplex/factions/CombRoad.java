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
import net.indcomplex.military.MilData;
import net.indcomplex.pharma.PharmaBuild;
import net.indcomplex.pharma.PharmaData;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.*;
import java.util.function.Predicate;

public final class CombRoad {
    private CombRoad() {}

    static final long BUDGET_NS = 8_000_000L;
    private static final int[][] NEVER = {{95, -34, 128, -5}, {356, -475, 388, -446}, {401, -246, 444, -203}};
    /** The two bare cut lawns that get planted {x0, z0, x1, z1}: Valemont Works and the district beside Valemont International. */
    private static final int[][] LAWNS = {{346, -345, 444, -78}, {1278, -1650, 1670, -1280}};
    /** Broken stretches of map roads {road, x0, z0, x1, z1}. */
    private static final Object[][] CROSSINGS = {
            {"road_10", 289, -452, 213, -536}, {"road_40", 1668, 2046, 1704, 2084}, {"road_39", 1872, 565, 1890, 572},
            {"road_2", 219, 1148, 219, 1166}, {"road_36", 1899, 1366, 1897, 1342}, {"road_40", 1616, 1986, 1634, 2002}};

    private static List<int[]> plots;

    /** Every plot of the plot districts and every deed, lot and extension, sold or not, {x0, z0, x1, z1} with a margin: no drive or tree on them. */
    static List<int[]> lots(ServerLevel ow, int margin) {
        if (plots == null) {
            List<int[]> l = new ArrayList<>();
            try (var in = CombRoad.class.getResourceAsStream("/data/indcomplex/plot_districts.json")) {
                for (var d : com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray())
                    for (var p : d.getAsJsonObject().getAsJsonArray("plots")) {
                        var r = p.getAsJsonObject().getAsJsonArray("r");
                        l.add(new int[]{r.get(0).getAsInt(), r.get(1).getAsInt(), r.get(2).getAsInt(), r.get(3).getAsInt()});
                    }
            } catch (Exception ex) { IndComplex.LOG.error("combroad: the plot list could not be read", ex); }
            plots = l;
        }
        List<int[]> out = new ArrayList<>();
        for (int[] r : plots) out.add(new int[]{r[0] - margin, r[1] - margin, r[2] + margin, r[3] + margin});
        var pd = net.indcomplex.property.PropertyData.get(ow);
        for (var all : List.of(pd.lots.values(), pd.deeds, pd.exts)) for (var c : all) out.add(new int[]{c.x0 - margin, c.z0 - margin, c.x1 + margin, c.z1 + margin});
        return out;
    }

    private static boolean in(List<int[]> boxes, int x, int z) {
        for (int[] a : boxes) if (x >= a[0] && x <= a[2] && z >= a[1] && z <= a[3]) return true;
        return false;
    }

    /** A road to lay. to == null: to the nearest laid map road. crossing: along the map road's own line. via: along these points. */
    record Want(String id, int sx, int sz, int[] to, List<int[]> avoid, String crossing, List<int[]> via) {
        Want(String id, int sx, int sz, int[] to, List<int[]> avoid, String crossing) { this(id, sx, sz, to, avoid, crossing, null); }
    }
    /** Ways round that the search cannot find, each checked block by block before it is laid: {id, needs built, x, z, x, z ...}. */
    private static final Object[][] ROUND = {
            {"round:capitol", "valemont_capital_1", new int[]{456, -400, 430, -386, 430, -340, 436, -326, 436, -294, 448, -282, 486, -282, 492, -281}},
            {"round:works_s", "valemont_capital_1", new int[]{394, -74, 381, -66, 381, -12, 390, -1}}};
    /** Built roads that a railway runs along: the ballast under the road's own three blocks is paved over (the track stays on top). */
    private static final String[] PAVE = {"road_2"};
    private static final int PIECE = 48;

    static final class Data extends SavedData {
        final Set<String> done = new TreeSet<>();
        final LongOpenHashSet tidied = new LongOpenHashSet();
        final Map<String, int[]> roads = new TreeMap<>();   // id -> x z x z ... of the laid line

        static Data get(ServerLevel ow) {
            return ow.getDataStorage().computeIfAbsent(new Factory<>(Data::new, (t, p) -> {
                Data d = new Data();
                d.done.addAll(t.getCompound("done").getAllKeys());
                d.tidied.addAll(new LongOpenHashSet(t.getLongArray("tidied")));
                CompoundTag r = t.getCompound("roads");
                for (String id : r.getAllKeys()) d.roads.put(id, r.getIntArray(id));
                return d;
            }, null), "indc_combroad");
        }

        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            CompoundTag d = new CompoundTag(), r = new CompoundTag();
            done.forEach(id -> d.putBoolean(id, true));
            roads.forEach(r::putIntArray);
            t.put("done", d); t.put("roads", r); t.putLongArray("tidied", tidied.toLongArray());
            return t;
        }
    }

    static List<List<int[]>> lines(ServerLevel ow) {
        List<List<int[]>> out = new ArrayList<>();
        for (int[] a : Data.get(ow).roads.values()) {
            List<int[]> l = new ArrayList<>();
            for (int i = 0; i + 1 < a.length; i += 2) l.add(new int[]{a[i], a[i + 1]});
            if (l.size() > 1) out.add(l);
        }
        return out;
    }

    // ---------------------------------------------------------------- ticking

    private static Want want;
    private static Search search;
    private static Lay lay;
    private static final Map<String, Integer> waiting = new HashMap<>();
    private static final Set<String> failed = new HashSet<>(), forced = new HashSet<>();
    private static List<List<int[]>> built;
    private static int builtAt = -10000;
    private static long worstNs;

    public static void init() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> tick(e.getServer()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> {
            want = null; search = null; lay = null; built = null; builtAt = -10000; phase = 0; base = null; paveTiles.clear(); failed.clear(); forced.clear(); waiting.clear(); notOurs.clear(); });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(
                Commands.literal("indc").then(Commands.literal("combroad").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("status").executes(c -> say(c.getSource(), status(c.getSource().getServer().overworld()))))
                        .then(Commands.literal("run").then(Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> {
                            String id = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "id");
                            forced.add(id); failed.remove(id);
                            return say(c.getSource(), "combroad: " + id + " asked for");
                        })))
                        .then(Commands.literal("tidy").then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
                                .then(Commands.argument("z", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).executes(c -> {
                                    ServerLevel ow = c.getSource().getServer().overworld();
                                    int cx = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "x") >> 4, cz = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "z") >> 4;
                                    int n = 0;
                                    long worst = 0;
                                    for (int a = -4; a <= 4; a++) for (int b = -4; b <= 4; b++) { ow.getChunk(cx + a, cz + b); }
                                    for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
                                        long t0 = System.nanoTime();
                                        n += tidy(ow, cx + a, cz + b, lawn(cx + a, cz + b), roadsNow(ow));
                                        worst = Math.max(worst, System.nanoTime() - t0);
                                    }
                                    IndComplex.LOG.info("combroad: tidied 7x7 chunks at {} {}, {} blocks, slowest chunk {} ms", cx << 4, cz << 4, n, worst / 1_000_000);
                                    return say(c.getSource(), "combroad: tidied 7x7 chunks, " + n + " blocks");
                                })))))));
        CombRoadCheck.init();
    }

    private static int say(net.minecraft.commands.CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static String status(ServerLevel ow) {
        Data d = Data.get(ow);
        return "combroad: done " + d.done + ", " + d.tidied.size() + " chunks tidied, working on " + (want == null ? "nothing" : want.id()) + ", waiting " + waiting.keySet() + ", failed this run " + failed + ", worst tick " + worstNs / 1_000_000 + " ms";
    }

    private static List<List<int[]>> roadsNow(ServerLevel ow) {
        int t = ow.getServer().getTickCount();
        if (built == null || t - builtAt > 600) { built = NationMap.mapMode ? MapSites.builtRoadLines(ow) : List.of(); builtAt = t; }
        return built;
    }

    static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        int t = server.getTickCount();
        if (!Lanes.on("combroad") || !NationMap.mapMode) { want = null; search = null; lay = null; return; }
        if (t < 300 || BuildSlices.busy() || net.indcomplex.townlife.Builder.pending() > 0) return;
        long t0 = System.nanoTime(), end = t0 + BUDGET_NS;
        String doing = want != null ? want.id() + (lay != null ? " laying" : " searching") : t % 100 == 13 || !forced.isEmpty() && t % 10 == 0 ? "choosing" : "tidying";
        try {
            if (want != null) work(ow, end);
            else if (phase != 0 || t % 100 == 13 || !forced.isEmpty() && t % 10 == 0) choose(ow);
            else if (t % 4 == 1) tidyOne(ow, end);
        } catch (Exception ex) {
            IndComplex.LOG.error("combroad: failed on {}", want == null ? "tidy" : want.id(), ex);
            if (want != null) failed.add(want.id());
            want = null; search = null; lay = null;
        }
        long took = System.nanoTime() - t0;
        if (took > 3 * BUDGET_NS) IndComplex.LOG.info("combroad: slow tick, {} ms {}", took / 1_000_000, doing);
        worstNs = Math.max(worstNs, took);
    }


    static List<Want> wants(ServerLevel ow) {
        List<Want> out = new ArrayList<>();
        MapState state = MapState.get(ow);
        PharmaData pd = PharmaData.get(ow.getServer());
        for (PharmaData.Placed p : pd.placed) {
            if (!p.kind.equals("hq") || !p.hasBox) continue;
            PharmaBuild.HqSite h = PharmaBuild.hqSite(p.company);
            if (h == null) continue;
            int[] b = p.box;
            String f = h.front() == null || h.front().isEmpty() ? "S" : h.front().substring(0, 1).toUpperCase(Locale.ROOT);
            int mx = (b[0] + b[3]) / 2, mz = (b[2] + b[5]) / 2;
            int[] s = switch (f) { case "N" -> new int[]{mx, b[2] - 5}; case "E" -> new int[]{b[3] + 5, mz}; case "W" -> new int[]{b[0] - 5, mz}; default -> new int[]{mx, b[5] + 5}; };
            out.add(new Want("hq:" + p.company, s[0], s[1], null, List.of(new int[]{b[0] + 1, b[2] + 1, b[3] - 1, b[5] - 1}), null));
        }
        NationMap map = NationMap.get();
        for (NationMap.Site s : map.sites) {
            if (!s.kind().equals("estate") || !state.built.contains(s.id())) continue;
            int size = MapSites.sizeFor(s), x0 = s.x() - size / 2, z0 = s.z() - size / 2;
            if (!s.id().equals("valemont_estate_1"))   // its west side already meets road_9 at 302 -442, a sinkhole takes the rest of the stub
                out.add(new Want("estate:" + s.id() + ":w", x0 - 82, z0 + 51, null, List.of(new int[]{x0, z0, x0 + size - 1, z0 + size - 1}), null));
            out.add(new Want("estate:" + s.id() + ":e", x0 + size + 81, z0 + 51, null, List.of(new int[]{x0, z0, x0 + size - 1, z0 + size - 1}), null));
        }
        if (state.built.contains("valemont_capital_1")) out.add(new Want("works:n", 394, -347, null, List.of(), null));
        for (Object[] r : ROUND) {
            if (!state.built.contains((String) r[1])) continue;
            int[] a = (int[]) r[2];
            List<int[]> via = new ArrayList<>();
            for (int i = 0; i < a.length; i += 2) via.add(new int[]{a[i], a[i + 1]});
            out.add(new Want((String) r[0], a[0], a[1], via.get(via.size() - 1), List.of(), null, via));
        }
        for (int i = 0; i < CROSSINGS.length; i++) {
            Object[] c = CROSSINGS[i];
            if (state.built.contains((String) c[0])) out.add(new Want("cross:" + c[0] + ":" + i, (int) c[1], (int) c[2], new int[]{(int) c[3], (int) c[4]}, List.of(), (String) c[0]));
        }
        return out;
    }

    private static int phase;

    /** One part of the choosing each tick (the roads' lines, a company HQ, an air base, paving, the drives): together they made 100 ms ticks. */
    private static void choose(ServerLevel ow) {
        Data d = Data.get(ow);
        int now = phase;
        phase = (phase + 1) % 5;
        if (now == 0) { roadsNow(ow); return; }
        if (now == 1) { if (buildHq(ow)) phase = 0; return; }
        if (now == 2) { if (airBase(ow, d)) phase = base == null ? 0 : 2; return; }
        if (now == 3) { if (pave(ow, d)) phase = 0; return; }
        for (Want w : wants(ow)) {
            boolean asked = forced.contains(w.id());
            if (!asked && (d.done.contains(w.id()) || failed.contains(w.id()))) continue;
            boolean near = asked;
            for (ServerPlayer p : ow.players()) if (Math.abs(p.getX() - w.sx()) < 220 && Math.abs(p.getZ() - w.sz()) < 220) near = true;
            if (!near) continue;
            int[] to = w.to() != null ? w.to() : nearest(roadsNow(ow), w.sx(), w.sz());
            if (to == null) continue;
            if (Math.abs(to[0] - w.sx()) > 320 || Math.abs(to[1] - w.sz()) > 320) { failed.add(w.id()); forced.remove(w.id()); IndComplex.LOG.info("combroad: {} left alone, the nearest laid road is at {} {}, too far", w.id(), to[0], to[1]); continue; }
            int m = w.crossing() != null ? 24 : w.via() != null ? 12 : 72;
            int x0 = Math.min(w.sx(), to[0]), z0 = Math.min(w.sz(), to[1]), x1 = Math.max(w.sx(), to[0]), z1 = Math.max(w.sz(), to[1]);
            if (w.via() != null) for (int[] p : w.via()) { x0 = Math.min(x0, p[0]); z0 = Math.min(z0, p[1]); x1 = Math.max(x1, p[0]); z1 = Math.max(z1, p[1]); }
            if (!ChunkGate.ready(ow, x0 - m, z0 - m, x1 + m, z1 + m)) { waiting.merge(w.id(), 1, Integer::sum); return; }
            waiting.remove(w.id());
            want = w; search = null; lay = null;
            return;
        }
    }

    private static void finish(ServerLevel ow, String result, boolean done) {
        IndComplex.LOG.info("combroad: {} {}", want.id(), result);
        if (done) { Data d = Data.get(ow); d.done.add(want.id()); d.setDirty(); } else failed.add(want.id());
        forced.remove(want.id());
        want = null; search = null; lay = null;
    }

    private static void work(ServerLevel ow, long end) {
        Want w = want;
        if (lay == null) {
            List<int[]> line;
            if (w.via() != null) line = dense(w.via());
            else if (w.crossing() != null) {
                List<int[]> road = MapSites.roadLine(ow, w.crossing());
                if (road == null) { finish(ow, "no line for " + w.crossing(), false); return; }
                line = slice(road, w.sx(), w.sz(), w.to()[0], w.to()[1]);
                if (line.size() < 4) { finish(ow, "the road does not pass there", false); return; }
            } else {
                if (search == null) {
                    List<int[]> avoid = new ArrayList<>(w.avoid());
                    for (int[] a : lots(ow, 2)) if (!in(List.of(a), w.sx(), w.sz())) avoid.add(a);   // a drive may start on its own lot
                    search = new Search(ow, w.sx(), w.sz(), w.to(), roadsNow(ow), avoid);
                }
                if (!search.step(end)) return;
                if (search.result == null) { finish(ow, "no way through (" + search.why + ")", false); return; }
                line = dense(search.result);
            }
            lay = new Lay(ow, line, w.crossing() != null, roadsNow(ow));
            return;
        }
        if (!lay.step(end)) return;
        if (lay.fail != null) { finish(ow, "not laid: " + lay.fail, false); return; }
        if (w.crossing() == null) {
            int[] a = new int[((lay.line.size() + 7) / 8 + 1) * 2];
            int n = 0;
            for (int i = 0; i < lay.line.size(); i += 8) { a[n++] = lay.line.get(i)[0]; a[n++] = lay.line.get(i)[1]; }
            int[] last = lay.line.get(lay.line.size() - 1);
            a[n++] = last[0]; a[n++] = last[1];
            Data d = Data.get(ow); d.roads.put(w.id(), Arrays.copyOf(a, n)); d.setDirty();
        }
        int[] z = lay.line.get(lay.line.size() - 1);
        finish(ow, "laid from " + lay.line.get(0)[0] + " " + lay.line.get(0)[1] + " to " + z[0] + " " + z[1] + ", " + lay.line.size() + " long, " + lay.changed + " blocks", true);
    }

    /** "/indc combroad run hq:company" for an HQ that is not up yet: built now, without waiting for a player to come near. */
    private static boolean buildHq(ServerLevel ow) {
        PharmaData pd = PharmaData.get(ow.getServer());
        for (String id : forced) {
            if (!id.startsWith("hq:")) continue;
            PharmaBuild.HqSite h = PharmaBuild.hqSite(id.substring(3));
            if (h == null || pd.hqOf(h.company()) != null || pd.hqBuilt.contains(h.company())) continue;
            boolean turned = h.front().startsWith("E") || h.front().startsWith("W");
            int w = turned ? PharmaBuild.HQ_D : PharmaBuild.HQ_W, dp = turned ? PharmaBuild.HQ_W : PharmaBuild.HQ_D, ox = h.cx() - w / 2, oz = h.cz() - dp / 2;
            if (!ChunkGate.ready(ow, ox - 48, oz - 48, ox + w + 48, oz + dp + 48)) return true;
            Integer y = PharmaBuild.hqGround(ow, ox, oz, w, dp);
            if (y == null) continue;
            var front = net.minecraft.core.Direction.byName(switch (h.front().substring(0, 1).toUpperCase(Locale.ROOT)) { case "N" -> "north"; case "E" -> "east"; case "W" -> "west"; default -> "south"; });
            PharmaBuild.hq(ow, h.company(), h.name(), ox, y, oz, front);
            return true;   // the drive follows once the builder is done
        }
        return false;
    }

    private static boolean pave(ServerLevel ow, Data d) {
        MapState state = MapState.get(ow);
        for (String road : PAVE) {
            boolean asked = forced.contains("pave:" + road);
            if (!state.built.contains(road) || d.done.contains("pave:" + road) && !asked) continue;
            List<int[]> line = MapSites.roadLine(ow, road);
            if (line == null) continue;
            List<int[]> tiles = paveTiles.computeIfAbsent(road, k -> Roads.plan(ow, line));
            boolean all = true;
            for (int s = 0; s < tiles.size(); s += PIECE) {
                String key = "pave:" + road + ":" + s;
                if (d.done.contains(key)) continue;
                all = false;
                int[] a = tiles.get(s), b = tiles.get(Math.min(tiles.size(), s + PIECE) - 1);
                boolean near = asked;
                for (ServerPlayer p : ow.players()) if (Math.abs(p.getX() - a[0]) < 200 && Math.abs(p.getZ() - a[1]) < 200) near = true;
                if (!near || !ChunkGate.ready(ow, Math.min(a[0], b[0]) - 4, Math.min(a[1], b[1]) - 4, Math.max(a[0], b[0]) + 4, Math.max(a[1], b[1]) + 4)) continue;
                int n = paveTiles(ow, tiles.subList(s, Math.min(tiles.size(), s + PIECE)));
                d.done.add(key); d.setDirty();
                if (n > 0) IndComplex.LOG.info("combroad: {} paved over the ballast, {} blocks from {} {}", road, n, a[0], a[1]);
                return true;
            }
            if (all) { d.done.add("pave:" + road); d.setDirty(); forced.remove("pave:" + road); }
        }
        return false;
    }

    static int paveTiles(ServerLevel ow, List<int[]> tiles) {
        Map<Long, Predicate<BlockPos>> keeps = new HashMap<>();
        Block ballast = net.indcomplex.rail.RailBlocks.BALLAST.get();
        int n = 0;
        for (int[] t : tiles) for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            int x = t[0] + a, z = t[1] + b;
            if (ow.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            BlockPos p = new BlockPos(x, ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
            if (!ow.getBlockState(p).is(ballast)) continue;
            if (keeps.computeIfAbsent(ChunkPos.asLong(p), k -> keeper(ow, p.getX() >> 4, p.getZ() >> 4)).test(p)) continue;
            ow.setBlock(p, Roads.surface(x, z), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            n++;
        }
        return n;
    }

    private static final Map<String, List<int[]>> paveTiles = new HashMap<>();
    private static String base;          // the air base being looked over
    private static int baseAt;           // the next strip of it

    /** An air base the map noted as built with no military record: queued once more, only onto land nothing stands on. */
    private static boolean airBase(ServerLevel ow, Data d) {
        MapState state = MapState.get(ow);
        for (NationMap.Site b : NationMap.get().sitesOf("base")) {
            String id = "base:" + b.id();
            if (!state.built.contains(b.id()) || d.done.contains(id) && !forced.contains(id)) continue;
            boolean near = forced.contains(id);
            for (ServerPlayer p : ow.players()) if (Math.abs(p.getX() - b.x()) < 400 && Math.abs(p.getZ() - b.z()) < 400) near = true;
            if (!near) continue;
            boolean have = false;
            for (MilData.Site s : MilData.get(ow).sites) if (s.kind.equals("base") && Math.abs(s.center.getX() - b.x()) < 120 && Math.abs(s.center.getZ() - b.z()) < 120) have = true;
            if (have && net.indcomplex.military.Mil.unfinished(b.x(), b.z())) continue;   // marked done only once it stands
            if (!have) {
                int hw = b.w() / 2, hd = b.d() / 2;
                if (!ChunkGate.ready(ow, b.x() - hw - 16, b.z() - hd - 16, b.x() + hw + 16, b.z() + hd + 16)) { base = null; return true; }
                if (!id.equals(base)) { base = id; baseAt = b.x() - hw - 12; }
                String at = null;
                if (baseAt <= b.x() + hw + 12) {   // one strip of 16 a tick
                    int to = Math.min(b.x() + hw + 12, baseAt + 15);
                    if (baseAt <= b.x() + hw && to >= b.x() - hw) at = MapSites.standing(ow, Math.max(baseAt, b.x() - hw), b.z() - hd, Math.min(to, b.x() + hw), b.z() + hd, b.y() - 1);
                    BoundingBox land = new BoundingBox(baseAt, ow.getMinBuildHeight(), b.z() - hd - 12, to, ow.getMaxBuildHeight() - 1, b.z() + hd + 12);
                    if (at == null && (Hooks.claimed.test(land) || PlayerThings.find(ow, land).land())) at = "a land claim";
                    baseAt = to + 1;
                    if (at == null) return true;
                }
                base = null;
                if (at != null) IndComplex.LOG.warn("combroad: {} not built again, {} stands on its land", b.id(), at);
                else {
                    net.indcomplex.military.Mil.queueBase(ow, new BlockPos(b.x(), 0, b.z()), NationMap.known(b.nation()), Rotation.values()[Math.floorMod(b.rot(), 4)], b.y() - 1);
                    IndComplex.LOG.info("combroad: {} was noted as built but never was, queued again", b.id());
                    forced.remove(id);
                    return true;
                }
            }
            d.done.add(id); d.setDirty(); forced.remove(id);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- reading the ground

    static final int NONE = 0, PLANT = 1, SOIL = 2, WATER = 3, PAVED = 4, BUILT = 5;

    static int kind(BlockState s) {
        if (s.isAir()) return NONE;
        if (s.is(Blocks.WATER)) return WATER;
        if (s.getBlock() instanceof LeavesBlock) return s.getValue(BlockStateProperties.PERSISTENT) ? BUILT : PLANT;
        if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS) && !s.is(Blocks.MANGROVE_ROOTS)) return PLANT;   // only counted as a tree when leaves are over it, see top()
        if (s.canBeReplaced() || s.getBlock() instanceof VineBlock || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.CACTUS) || s.is(Blocks.BAMBOO) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.BEE_NEST)) return PLANT;
        if (s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM)) return PLANT;
        if (Ground.Blend.natural(s) || s.is(Blocks.RED_SAND) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().equals("red_bauxite")) return SOIL;
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        if (id.endsWith("gray_concrete") || id.equals("black_concrete") || id.equals("yellow_concrete") || id.equals("dirt_path") || id.contains("asphalt")) return PAVED;
        return BUILT;
    }

    /** Blocks our own map roads are made of; they count as road only near a road's line. */
    private static boolean roadBlock(BlockState s) {
        return s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.COBBLESTONE_SLAB) || s.is(Blocks.STONE_BRICK_SLAB);
    }

    /** The road's own blocks, and on a crossing also the ballast a railway laid over it. */
    private static boolean mine(BlockState s, boolean crossing) { return roadBlock(s) || crossing && s.is(net.indcomplex.rail.RailBlocks.BALLAST.get()); }

    private static boolean lampPart(BlockState s) { return s.is(Blocks.SPRUCE_FENCE) || s.is(Blocks.LANTERN); }

    static double distance(int x, int z, List<List<int[]>> lines) {
        double best = 1e18;
        for (List<int[]> l : lines) for (int i = 0; i + 1 < l.size(); i++) {
            int[] a = l.get(i), b = l.get(i + 1);
            double dx = b[0] - a[0], dz = b[1] - a[1], len = dx * dx + dz * dz;
            double k = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / len));
            best = Math.min(best, Math.hypot(x - a[0] - dx * k, z - a[1] - dz * k));
        }
        return best;
    }

    private static int[] nearest(List<List<int[]>> lines, int x, int z) {
        int[] best = null; double bd = 1e18;
        for (List<int[]> l : lines) for (int i = 0; i + 1 < l.size(); i++) {
            int[] a = l.get(i), b = l.get(i + 1);
            double dx = b[0] - a[0], dz = b[1] - a[1], len = dx * dx + dz * dz;
            double k = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / len));
            double px = a[0] + dx * k, pz = a[1] + dz * k, d = Math.hypot(x - px, z - pz);
            if (d < bd) { bd = d; best = new int[]{(int) Math.round(px), (int) Math.round(pz)}; }
        }
        return best;
    }

    /** Points one block apart along a line. */
    static List<int[]> dense(List<int[]> l) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i + 1 < l.size(); i++) {
            int[] a = l.get(i), b = l.get(i + 1);
            int n = Math.max(1, Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])));
            for (int k = 0; k < n; k++) out.add(new int[]{a[0] + Math.round((b[0] - a[0]) * k / (float) n), a[1] + Math.round((b[1] - a[1]) * k / (float) n)});
        }
        if (!l.isEmpty()) out.add(l.get(l.size() - 1));
        return out;
    }

    private static List<int[]> slice(List<int[]> road, int ax, int az, int bx, int bz) {
        List<int[]> d = dense(road);
        int i = 0, j = 0; double di = 1e18, dj = 1e18;
        for (int k = 0; k < d.size(); k++) {
            double a = Math.hypot(d.get(k)[0] - ax, d.get(k)[1] - az), b = Math.hypot(d.get(k)[0] - bx, d.get(k)[1] - bz);
            if (a < di) { di = a; i = k; }
            if (b < dj) { dj = b; j = k; }
        }
        if (di > 40 || dj > 40) return List.of();
        return new ArrayList<>(d.subList(Math.min(i, j), Math.max(i, j) + 1));
    }

    /** y of the ground under air, plants and trees; MIN_VALUE when the chunk is not loaded. */
    static int top(ServerLevel lv, int x, int z) {
        if (lv.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return Integer.MIN_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, 0, z);
        boolean leaves = false;
        for (int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > lv.getMinBuildHeight(); y--) {
            BlockState b = lv.getBlockState(p.setY(y));
            int k = kind(b);
            if (b.getBlock() instanceof LeavesBlock && k == PLANT) leaves = true;
            if (k == NONE || k == PLANT && (leaves || !b.is(BlockTags.OVERWORLD_NATURAL_LOGS))) continue;
            return y;
        }
        return lv.getMinBuildHeight();
    }

    // ---------------------------------------------------------------- the way (A*, a few milliseconds at a time)

    static final class Search {
        static final int S = 3, MAX = 40000;
        final ServerLevel lv;
        final int[] to;
        final List<List<int[]>> roads;
        final List<int[]> avoid;
        final Map<Long, int[]> cell = new HashMap<>();   // {ok, y}
        final Map<Long, Double> cost = new HashMap<>();
        final Map<Long, Long> from = new HashMap<>();
        final PriorityQueue<double[]> open = new PriorityQueue<>(Comparator.comparingDouble(a -> a[0]));
        final int sx, sz;
        List<int[]> result;
        String why = "walled in";
        int looked, baseY = Integer.MIN_VALUE;

        Search(ServerLevel lv, int sx, int sz, int[] to, List<List<int[]>> roads, List<int[]> avoid) {
            this.lv = lv; this.sx = sx; this.sz = sz; this.to = to; this.roads = roads; this.avoid = avoid;
            cost.put(key(0, 0), 0.0);
            open.add(new double[]{0, 0, 0, 0});
        }

        private static long key(int i, int j) { return ((long) i << 32) | (j & 0xffffffffL); }

        private int[] cell(int i, int j) {
            return cell.computeIfAbsent(key(i, j), k -> {
                int x = sx + i * S, z = sz + j * S, y = 0;
                for (int n = 0; n < 25; n++) {   // the whole 5 wide strip, the middle last so y is its height
                    int q0 = (n + 13) % 25, ax = x + q0 % 5 - 2, az = z + q0 / 5 - 2;
                    for (int[] a : avoid) if (ax >= a[0] && ax <= a[2] && az >= a[1] && az <= a[3]) return new int[]{0, 0};
                    y = top(lv, ax, az);
                    if (y == Integer.MIN_VALUE) { why = "part of the way is not loaded"; return new int[]{0, 0}; }
                    int q = kind(lv.getBlockState(new BlockPos(ax, y, az)));
                    if (q != SOIL && q != PAVED && !(q == BUILT && roadBlock(lv.getBlockState(new BlockPos(ax, y, az))) && distance(ax, az, roads) <= 4)) return new int[]{0, 0};
                }
                if (Hooks.claimed.test(new BoundingBox(x - 3, lv.getMinBuildHeight(), z - 3, x + 3, lv.getMaxBuildHeight() - 1, z + 3))) return new int[]{0, 0};
                for (int[] n : NEVER) if (x >= n[0] - 3 && x <= n[2] + 3 && z >= n[1] - 3 && z <= n[3] + 3) return new int[]{0, 0};
                return new int[]{1, y};
            });
        }

        boolean step(long end) {
            while (!open.isEmpty()) {
                double[] c = open.poll();
                int i = (int) c[1], j = (int) c[2];
                double g = c[3];
                if (g > cost.getOrDefault(key(i, j), 1e18)) continue;
                int x = sx + i * S, z = sz + j * S;
                boolean goal = to != null ? Math.hypot(x - to[0], z - to[1]) <= S : (i != 0 || j != 0) && distance(x, z, roads) <= 2.5;
                if (goal) {
                    LinkedList<int[]> path = new LinkedList<>();
                    for (Long k = key(i, j); k != null; k = from.get(k)) path.addFirst(new int[]{sx + (int) (k >> 32) * S, sz + (int) (long) k * S});
                    result = path;
                    return true;
                }
                if (++looked > MAX) { why = "too far round"; return true; }
                int y = i == 0 && j == 0 ? Integer.MIN_VALUE : cell(i, j)[1];
                for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                    if (a == 0 && b == 0) continue;
                    int ni = i + a, nj = j + b, nx = sx + ni * S, nz = sz + nj * S;
                    if (Math.abs(ni) > 130 || Math.abs(nj) > 130) continue;
                    int[] n = cell(ni, nj);
                    if (n[0] == 0 || y != Integer.MIN_VALUE && Math.abs(n[1] - y) > 4) continue;
                    if (baseY == Integer.MIN_VALUE) baseY = n[1];
                    if (Math.abs(n[1] - baseY) > 14) continue;   // never down into a ravine or a cave
                    double ng = g + Math.hypot(a, b) * S + (y == Integer.MIN_VALUE ? 0 : 4 * Math.abs(n[1] - y));
                    if (ng >= cost.getOrDefault(key(ni, nj), 1e18)) continue;
                    cost.put(key(ni, nj), ng); from.put(key(ni, nj), key(i, j));
                    double h = to != null ? Math.hypot(nx - to[0], nz - to[1]) : 0;
                    open.add(new double[]{ng + h, ni, nj, ng});
                }
                if (System.nanoTime() > end) return false;
            }
            return true;
        }
    }

    // ---------------------------------------------------------------- laying: all of it is planned and checked first, then written

    static final class Lay {
        final ServerLevel lv;
        final List<int[]> line;
        final boolean crossing;
        final List<List<int[]>> roads;
        final Map<BlockPos, BlockState> set = new LinkedHashMap<>();
        private final List<long[]> cols = new ArrayList<>();   // {x, z, index on the line, how far out}
        private final int[] level;
        private final Map<Long, Predicate<BlockPos>> keeps = new HashMap<>();
        private Iterator<Map.Entry<BlockPos, BlockState>> writing;
        private int i;
        int changed;
        String fail;

        Lay(ServerLevel lv, List<int[]> line, boolean crossing, List<List<int[]>> roads) {
            this.lv = lv; this.line = line; this.crossing = crossing; this.roads = roads;
            int n = line.size();
            level = new int[n];
            for (int k = 0; k < n; k++) {
                level[k] = top(lv, line.get(k)[0], line.get(k)[1]);
                if (level[k] == Integer.MIN_VALUE) { fail = "not loaded"; return; }
            }
            if (crossing) {   // a straight grade between the two sound ends
                int a = level[0], b = level[n - 1];
                for (int k = 0; k < n; k++) level[k] = a + (int) Math.round((b - a) * (double) k / Math.max(1, n - 1));
            } else {
                for (int k = 1; k < n; k++) level[k] = Math.max(level[k - 1] - 1, Math.min(level[k - 1] + 1, level[k]));
                for (int k = n - 2; k >= 0; k--) level[k] = Math.max(level[k + 1] - 1, Math.min(level[k + 1] + 1, level[k]));
            }
            Map<Long, long[]> m = new LinkedHashMap<>();
            for (int k = 0; k < n; k++) for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
                double d = Math.hypot(a, b);
                if (d > 2.6) continue;
                int x = line.get(k)[0] + a, z = line.get(k)[1] + b;
                long key = BlockPos.asLong(x, 0, z);
                long[] c = m.get(key);
                if (c == null || d * 10 < c[3]) m.put(key, new long[]{x, z, k, (long) (d * 10)});
            }
            cols.addAll(m.values());
        }

        private boolean kept(BlockPos p) {
            return keeps.computeIfAbsent(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4), k -> keeper(lv, p.getX() >> 4, p.getZ() >> 4)).test(p);
        }

        /** true when finished, one way or the other. */
        boolean step(long end) {
            if (fail != null) return true;
            while (writing == null) {
                if (i >= cols.size()) {
                    if (!crossing) lamps();
                    keeps.clear();   // claims and containers are read again right before the writes
                    writing = set.entrySet().iterator();
                    return false;
                }
                column(cols.get(i++));
                if (fail != null) return true;
                if (System.nanoTime() > end) return false;
            }
            keeps.clear();
            for (BlockPos p : set.keySet()) if (lv.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) { lv.getChunk(p.getX() >> 4, p.getZ() >> 4); return false; }
            while (writing.hasNext()) {
                var e = writing.next();
                BlockPos p = e.getKey();
                if (kept(p)) continue;
                BlockState now = lv.getBlockState(p);
                if (now != e.getValue() && (kind(now) != BUILT || crossing && (mine(now, true) || lampPart(now)))) { lv.setBlock(p, e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); changed++; }
                if (System.nanoTime() > end) return false;
            }
            return true;
        }

        private void put(BlockPos p, BlockState s) {
            if (lv.getBlockState(p) == s) return;
            if (kept(p)) fail = "claimed land or a player's thing at " + p.toShortString();
            set.put(p.immutable(), s);
        }

        private void column(long[] c) {
            int x = (int) c[0], z = (int) c[1], k = (int) c[2], y = level[k];
            boolean centre = c[3] <= 20;
            int t = top(lv, x, z);
            if (t == Integer.MIN_VALUE) { fail = "not loaded at " + x + " " + z; return; }
            BlockState was = lv.getBlockState(new BlockPos(x, t, z));
            int q = kind(was);
            if (q == PAVED) {   // a street: left as it is
                if (centre && Math.abs(t - y) > 1) fail = "a street at another height at " + x + " " + t + " " + z;
                return;
            }
            boolean ours = q == BUILT && (mine(was, crossing) || crossing && lampPart(was)) && distance(x, z, roads) <= (crossing ? 8 : 5);
            if (q == BUILT && !ours) {
                if (centre) fail = "something built at " + x + " " + t + " " + z + " (" + BuiltInRegistries.BLOCK.getKey(was.getBlock()).getPath() + ")";
                return;   // the edge of the road simply gives way
            }
            if (q == WATER && !crossing) { fail = "water at " + x + " " + z; return; }
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, 0, z);
            int high = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            for (int yy = y + 1; yy < high; yy++) {
                BlockState b = lv.getBlockState(p.setY(yy));
                int kk = kind(b);
                if (kk == SOIL || kk == PLANT || kk == WATER || ours && mine(b, crossing)) put(p, kk == WATER ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState());
                else if (crossing && (lampPart(b) || mine(b, true) && distance(x, z, roads) <= 8)) put(p, Blocks.AIR.defaultBlockState());
                else if (kk == BUILT && yy <= y + 4) { fail = "something built at " + x + " " + yy + " " + z; return; }
            }
            BlockState surface = Roads.surface(x, z);
            put(p.setY(y), surface);
            int gap = 0;
            while (gap < 48) { int kk = kind(lv.getBlockState(p.setY(y - 1 - gap))); if (kk == SOIL || kk == PAVED || kk == BUILT) break; gap++; }
            if (gap > 12 && !crossing) {
                if (centre) fail = "a drop at " + x + " " + z;
                set.remove(new BlockPos(x, y, z));   // the edge of the road simply gives way
                return;
            }
            boolean bridge = crossing && gap > 5;
            if (bridge) {
                if (c[3] >= 22 && kind(lv.getBlockState(p.setY(y + 1))) != BUILT) put(p, Blocks.COBBLESTONE_WALL.defaultBlockState());
                if (k % 7 == 3 && c[3] <= 10) for (int yy = y - 1; yy >= y - gap; yy--) put(p.setY(yy), Blocks.COBBLESTONE.defaultBlockState());
            } else for (int yy = y - 1; yy >= y - gap; yy--) put(p.setY(yy), Blocks.COBBLESTONE.defaultBlockState());
        }

        private void lamps() {
            for (int k = 14; k < line.size() - 6; k += 24) {
                int[] a = line.get(k - 3), b = line.get(k + 3), m = line.get(k);
                double dx = b[0] - a[0], dz = b[1] - a[1], l = Math.max(1, Math.hypot(dx, dz));
                int x = m[0] + (int) Math.round(-dz / l * 4), z = m[1] + (int) Math.round(dx / l * 4), y = top(lv, x, z);
                if (y == Integer.MIN_VALUE || kind(lv.getBlockState(new BlockPos(x, y, z))) != SOIL || Math.abs(y - level[k]) > 1) continue;
                String before = fail;
                put(new BlockPos(x, y + 1, z), Blocks.SPRUCE_FENCE.defaultBlockState());
                put(new BlockPos(x, y + 2, z), Blocks.SPRUCE_FENCE.defaultBlockState());
                put(new BlockPos(x, y + 3, z), Blocks.LANTERN.defaultBlockState());
                if (fail != before) { fail = before; for (int up = 1; up <= 3; up++) set.remove(new BlockPos(x, y + up, z)); }
            }
        }
    }

    /** Claimed land (to bedrock), containers and hung things, anything parked or placed that is not alive, and the named lots. */
    static Predicate<BlockPos> keeper(ServerLevel ow, int cx, int cz) {
        int x = cx << 4, z = cz << 4, lo = ow.getMinBuildHeight(), hi = ow.getMaxBuildHeight() - 1;
        PlayerThings things = PlayerThings.find(ow, new BoundingBox(x, lo, z, x + 15, hi, z + 15));
        List<AABB> parked = new ArrayList<>();
        for (Entity e : ow.getEntities((Entity) null, new AABB(x - 4, lo, z - 4, x + 20, hi, z + 20),
                e -> !(e instanceof Mob || e instanceof Player || e instanceof ItemEntity || e instanceof ExperienceOrb))) parked.add(e.getBoundingBox().inflate(1));
        boolean claimed = Hooks.claimed.test(new BoundingBox(x, lo, z, x + 15, hi, z + 15));
        return p -> {
            if (things.keeps(p)) return true;
            if (claimed && Hooks.claimed.test(new BoundingBox(p.getX(), lo, p.getZ(), p.getX(), hi, p.getZ()))) return true;
            for (int[] n : NEVER) if (p.getX() >= n[0] && p.getX() <= n[2] && p.getZ() >= n[1] && p.getZ() <= n[3]) return true;
            for (AABB b : parked) if (b.intersects(new AABB(p))) return true;
            return false;
        };
    }

    // ---------------------------------------------------------------- tidying, one chunk at a time

    private static int[] tidyAt;
    private static final Set<Long> notOurs = new HashSet<>();

    static boolean lawn(int cx, int cz) {
        for (int[] l : LAWNS) if ((cx << 4) <= l[2] && (cx << 4) + 15 >= l[0] && (cz << 4) <= l[3] && (cz << 4) + 15 >= l[1]) return true;
        return false;
    }

    /** Is this chunk beside something the mod built: a map site, a company HQ, a laid road or a planted lawn? */
    private static boolean ours(ServerLevel ow, int cx, int cz) {
        int x = (cx << 4) + 8, z = (cz << 4) + 8;
        if (lawn(cx, cz)) return true;
        MapState state = MapState.get(ow);
        for (NationMap.Site s : NationMap.get().sites) {
            if (!state.built.contains(s.id())) continue;
            int hw = (s.w() > 0 ? s.w() : MapSites.sizeFor(s)) / 2 + 32, hd = (s.d() > 0 ? s.d() : MapSites.sizeFor(s)) / 2 + 32;
            if (Math.abs(x - s.x()) <= hw && Math.abs(z - s.z()) <= hd) return true;
        }
        return distance(x, z, roadsNow(ow)) <= 14;
    }

    private static void tidyOne(ServerLevel ow, long end) {
        Data d = Data.get(ow);
        if (tidyAt == null) {
            int looked = 0;
            for (ServerPlayer p : ow.players()) {
                ChunkPos at = p.chunkPosition();
                for (int a = -6; a <= 6 && tidyAt == null; a++) for (int b = -6; b <= 6 && tidyAt == null; b++) {
                    int cx = at.x + a, cz = at.z + b;
                    long key = ChunkPos.asLong(cx, cz);
                    if (d.tidied.contains(key) || notOurs.contains(key) || !around(ow, cx, cz)) continue;
                    if (ours(ow, cx, cz)) tidyAt = new int[]{cx, cz};
                    else notOurs.add(key);   // not saved: something may be built there later
                    if (++looked > 8) return;
                }
            }
            if (tidyAt == null) return;
        }
        int cx = tidyAt[0], cz = tidyAt[1];
        tidyAt = null;
        if (!around(ow, cx, cz)) return;
        tidy(ow, cx, cz, lawn(cx, cz), roadsNow(ow));
        d.tidied.add(ChunkPos.asLong(cx, cz)); d.setDirty();
    }

    private static boolean around(ServerLevel ow, int cx, int cz) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (ow.getChunkSource().getChunkNow(cx + a, cz + b) == null) return false;
        return true;
    }

    private static final Set<String> LAMPS = Set.of("street_lamp", "street_light", "light_flood");

    /** One chunk's loose ends. Returns the blocks changed. */
    static int tidy(ServerLevel lv, int cx, int cz, boolean lawn, List<List<int[]>> roads) {
        Predicate<BlockPos> keep = keeper(lv, cx, cz);
        roads = near(roads, (cx << 4) + 8, (cz << 4) + 8);   // only the stretches beside this chunk, not every road 256 times
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        List<int[]> sold = lawn ? lots(lv, 3) : List.of();   // lots for sale stay bare (3: the reach of a tree)
        int n = 0, flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            int high = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            boolean road = distance(x, z, roads) <= 3.5;
            for (int y = high; y > Math.max(lv.getMinBuildHeight() + 1, high - 48); y--) {
                BlockState b = lv.getBlockState(p.set(x, y, z));
                if (b.isAir()) continue;
                if (b.getBlock() instanceof LeavesBlock) {   // our own placing skipped the neighbour updates: ask the leaf to count again, a loose one then decays
                    if (!b.getValue(BlockStateProperties.PERSISTENT)) lv.scheduleTick(p.immutable(), b.getBlock(), 1);
                    continue;
                }
                boolean loose = (b.getBlock() instanceof VineBlock || b.is(Blocks.SHORT_GRASS) || b.is(Blocks.TALL_GRASS) || b.is(Blocks.FERN) || b.is(Blocks.LARGE_FERN) || b.is(BlockTags.FLOWERS)) && !b.canSurvive(lv, p);
                boolean snow = road && (b.is(Blocks.POWDER_SNOW) || b.is(Blocks.SNOW) || b.is(Blocks.SNOW_BLOCK)) && onRoad(lv, p);
                if ((loose || snow) && !keep.test(p)) { lv.setBlock(p.set(x, y, z), Blocks.AIR.defaultBlockState(), flags); n++; continue; }
                if (LAMPS.contains(BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath())) n += prop(lv, p.immutable(), keep);
            }
            if (lawn && !in(sold, x, z)) n += plant(lv, x, z, keep);
        }
        return n;
    }

    private static List<List<int[]>> near(List<List<int[]>> lines, int x, int z) {
        List<List<int[]>> out = new ArrayList<>();
        for (List<int[]> l : lines) for (int i = 0; i + 1 < l.size(); i++) {
            List<int[]> seg = l.subList(i, i + 2);
            if (distance(x, z, List.of(seg)) <= 24) out.add(seg);
        }
        return out;
    }

    private static boolean onRoad(ServerLevel lv, BlockPos at) {
        BlockPos.MutableBlockPos q = at.mutable();
        for (int k = 0; k < 5; k++) {
            BlockState b = lv.getBlockState(q.move(0, -1, 0));
            if (b.is(Blocks.POWDER_SNOW) || b.is(Blocks.SNOW) || b.is(Blocks.SNOW_BLOCK) || b.isAir()) continue;
            return roadBlock(b) || b.is(Blocks.GRAVEL) || b.is(Blocks.COARSE_DIRT) || kind(b) == PAVED;
        }
        return false;
    }

    /** A lamp with nothing on any side gets the post under it back, if ground is within six blocks. */
    private static int prop(ServerLevel lv, BlockPos at, Predicate<BlockPos> keep) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) if (!lv.getBlockState(at.relative(d)).canBeReplaced()) return 0;
        int down = 1;
        while (down <= 7 && lv.getBlockState(at.below(down)).canBeReplaced()) down++;
        if (down > 7) return 0;
        for (int k = 1; k < down; k++) if (keep.test(at.below(k))) return 0;
        for (int k = 1; k < down; k++) lv.setBlock(at.below(k), Blocks.STONE_BRICK_WALL.defaultBlockState(), Block.UPDATE_CLIENTS);
        return down - 1;
    }

    /** Small trees, tufts and flowers on the bare lawns; a tree only where there is nothing but grass and air round it. Fills the pit south of the works street. */
    private static int plant(ServerLevel lv, int x, int z, Predicate<BlockPos> keep) {
        boolean in = false;
        for (int[] l : LAWNS) if (x >= l[0] && x <= l[2] && z >= l[1] && z <= l[3]) in = true;
        if (!in) return 0;
        int y = top(lv, x, z), n = 0, flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        if (y == Integer.MIN_VALUE) return 0;
        BlockPos at = new BlockPos(x, y, z);
        BlockState g = lv.getBlockState(at);
        if (x >= 398 && x <= 412 && z >= -77 && z <= -63 && y < 71 && y > 62 && (kind(g) == SOIL || kind(g) == WATER)) {
            for (int yy = y + 1; yy <= 71; yy++) if (keep.test(new BlockPos(x, yy, z))) return 0;
            for (int yy = y + 1; yy <= 71; yy++, n++) lv.setBlock(new BlockPos(x, yy, z), (yy == 71 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), flags);
            return n;
        }
        if (!g.is(Blocks.GRASS_BLOCK) || !lv.getBlockState(at.above()).isAir() || keep.test(at.above())) return 0;
        long h = (x * 341873128712L + z * 132897987541L) >>> 3;
        h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L >>> 40;
        long c = Math.floorDiv(x, 9) * 73856093L ^ Math.floorDiv(z, 9) * 19349663L;   // one spot in each 9 x 9, not in rows
        if (Math.floorMod(x, 9) == 2 + Math.floorMod(c >>> 3, 5) && Math.floorMod(z, 9) == 2 + Math.floorMod(c >>> 11, 5) && Math.floorMod(c >>> 17, 3) != 0) {
            for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
                if (!lv.getBlockState(at.offset(a, 0, b)).is(Blocks.GRASS_BLOCK)) return 0;
                for (int up = 1; up <= 8; up++) { int k = kind(lv.getBlockState(at.offset(a, up, b))); if (k != NONE && k != PLANT) return 0; }
            }
            int tall = 4 + (int) (h % 2);
            BlockState leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
            for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) for (int up = tall - 2; up <= tall + 1; up++) {
                int r = up >= tall ? 1 : 2;
                if (Math.abs(a) > r || Math.abs(b) > r || Math.abs(a) == r && Math.abs(b) == r) continue;
                BlockPos q = at.offset(a, up, b);
                if (lv.getBlockState(q).isAir() && !keep.test(q)) { lv.setBlock(q, leaf, flags); n++; }
            }
            for (int up = 1; up <= tall; up++, n++) lv.setBlock(at.above(up), Blocks.OAK_LOG.defaultBlockState(), flags);
        } else if (h % 17 < 3) {
            lv.setBlock(at.above(), (h % 17 == 0 ? (h % 2 == 0 ? Blocks.DANDELION : Blocks.OXEYE_DAISY) : Blocks.SHORT_GRASS).defaultBlockState(), flags);
            n++;
        }
        return n;
    }
}
