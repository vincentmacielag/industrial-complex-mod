/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.land;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.living.road.LivingRoads;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.traffic.RoadNet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * A road from every bought plot of empty land (and oil plot) to the nearest road that is really built: the highways of
 * highways.json and the streets of the road graph. The route is planned a little per tick and laid chunk by chunk where the land is
 * loaded. It goes round claims, buildings and anything somebody placed; with no way through, nothing is changed.
 */
public final class PlotRoads {
    private PlotRoads() {}

    private static final int STEP = 4, HALF = 4, REACH = 600, MARGIN = 128;
    private static final long BUDGET = 2_000_000L;
    static final int BUILDING = 1, DONE = 2, NONE = 3;

    // ------------------------------------------------------------------ what others read (both sides)
    private static volatile Map<String, List<int[]>> shown = Map.of();

    /** Every plot road as {x, z} points from the plot's entrance to the road it joins, by plot key ("claim:ID"). */
    public static Map<String, List<int[]>> all() { return shown; }

    public static List<int[]> points(String plot) { return shown.getOrDefault(plot, List.of()); }

    // ------------------------------------------------------------------ saved
    static final class Road {
        int state;
        final List<int[]> pts = new ArrayList<>();   // {x, z, surface in half blocks}
        final Set<Long> done = new LinkedHashSet<>();
    }

    static final class Data extends SavedData {
        final Map<String, Road> roads = new LinkedHashMap<>();
        static Data get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_plot_roads");
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data d = new Data();
            for (String key : t.getAllKeys()) {
                CompoundTag c = t.getCompound(key);
                Road r = new Road();
                r.state = c.getInt("state");
                for (Tag x : c.getList("pts", Tag.TAG_INT_ARRAY)) r.pts.add(((net.minecraft.nbt.IntArrayTag) x).getAsIntArray());
                for (long k : c.getLongArray("done")) r.done.add(k);
                d.roads.put(key, r);
            }
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            roads.forEach((key, r) -> {
                CompoundTag c = new CompoundTag();
                c.putInt("state", r.state);
                ListTag l = new ListTag();
                for (int[] p : r.pts) l.add(new net.minecraft.nbt.IntArrayTag(p));
                c.put("pts", l);
                c.putLongArray("done", r.done.stream().mapToLong(Long::longValue).toArray());
                t.put(key, c);
            });
            return t;
        }
    }

    // ------------------------------------------------------------------ net
    public record Routes(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Routes> TYPE = new Type<>(Reg.id("plot_roads"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Routes> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Routes::tag, Routes::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static Map<String, List<int[]>> read(CompoundTag t) {
        Map<String, List<int[]>> m = new HashMap<>();
        for (String key : t.getAllKeys()) {
            int[] a = t.getIntArray(key);
            List<int[]> l = new ArrayList<>();
            for (int i = 0; i + 1 < a.length; i += 2) l.add(new int[]{a[i], a[i + 1]});
            m.put(key, l);
        }
        return m;
    }

    private static CompoundTag write(Data d) {
        CompoundTag t = new CompoundTag();
        d.roads.forEach((key, r) -> {
            if (r.state == NONE) return;
            int[] a = new int[r.pts.size() * 2];
            for (int i = 0; i < r.pts.size(); i++) { a[i * 2] = r.pts.get(i)[0]; a[i * 2 + 1] = r.pts.get(i)[1]; }
            t.putIntArray(key, a);
        });
        return t;
    }

    private static void publish(MinecraftServer s) {
        CompoundTag t = write(Data.get(s));
        shown = read(t);
        PacketDistributor.sendToAllPlayers(new Routes(t));
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD)
    static final class Net {
        @SubscribeEvent static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").playToClient(Routes.TYPE, Routes.CODEC, (p, ctx) -> ctx.enqueueWork(() -> shown = read(p.tag())));
        }
    }

    // ------------------------------------------------------------------ ticking
    private static Plan plan;
    private static List<Claim> wanted = List.of();
    /** chunks with a column left out: tried again after a restart */
    private static final Set<String> later = new HashSet<>();
    private static String curKey;
    private static long curChunk;
    private static int curCol, curLeft;
    private static PlayerThings curKeep;
    private static boolean loadedOnce;

    @EventBusSubscriber(modid = IndComplex.MODID)
    static final class Events {
        @SubscribeEvent static void stopped(ServerStoppedEvent e) { plan = null; curKeep = null; wanted = List.of(); later.clear(); shown = Map.of(); loadedOnce = false; }

        @SubscribeEvent static void login(PlayerEvent.PlayerLoggedInEvent e) {
            if (e.getEntity() instanceof ServerPlayer p) PacketDistributor.sendToPlayer(p, new Routes(write(Data.get(p.server))));
        }

        @SubscribeEvent static void tick(ServerTickEvent.Post e) {
            MinecraftServer s = e.getServer();
            ServerLevel lv = s.overworld();
            if (!Lanes.on("landall") || lv.players().isEmpty()) return;
            try {
                if (!loadedOnce) { loadedOnce = true; publish(s); }
                long deadline = System.nanoTime() + BUDGET;
                if (plan != null) { if (plan.step(lv, deadline)) { finishPlan(s, plan); plan = null; } return; }
                if (s.getTickCount() % 100 == 33) start(lv);
                else if (s.getTickCount() % 2 == 0) build(lv, deadline);
            } catch (Exception ex) {
                IndComplex.LOG.warn("plot roads: step failed", ex);
                // left until a restart, so one bad plot does not hold up the others
                if (plan != null) later.add("claim:" + plan.claim.id);
                if (curKeep != null) later.add(curKey + curChunk);
                plan = null; curKeep = null;
            }
        }
    }

    /** Every plot that should have a road: empty land, and the oil plots. */
    private static List<Claim> plots(MinecraftServer s) {
        List<Claim> out = new ArrayList<>(PlotLand.owned(s));
        ServerLevel ow = s.overworld();
        for (var p : net.indcomplex.oil.site.OilPlots.all()) {
            Claim c = net.indcomplex.oil.site.OilLand.claim(ow, p);
            if (c != null && c.owner != null) out.add(c);
        }
        return out;
    }

    /** Plans the first plot without a road whose middle is loaded. */
    private static void start(ServerLevel lv) {
        Data d = Data.get(lv.getServer());
        wanted = plots(lv.getServer());
        for (Claim c : wanted) {
            if (d.roads.containsKey("claim:" + c.id) || later.contains("claim:" + c.id)) continue;
            if (!ChunkGate.hasChunk(lv, (c.x0 + c.x1) >> 5, (c.z0 + c.z1) >> 5)) continue;
            try { plan = plan(lv, c); } catch (Exception ex) { later.add("claim:" + c.id); throw ex; }
            if (plan.failed) { finishPlan(lv.getServer(), plan); plan = null; }
            return;
        }
    }

    private static void finishPlan(MinecraftServer s, Plan p) {
        Data d = Data.get(s);
        Road r = new Road();
        r.state = p.failed ? NONE : BUILDING;
        r.pts.addAll(p.route);
        d.roads.put("claim:" + p.claim.id, r);
        d.setDirty();
        String where = "at " + (p.claim.x0 + p.claim.x1) / 2 + ", " + (p.claim.z0 + p.claim.z1) / 2;
        tell(s, p.claim, p.failed ? "[Land] No road could be run to your plot " + where + ": " + p.why + " Nothing was changed."
                : "[Land] A road is being laid from your plot " + where + " to the nearest road.");
        IndComplex.LOG.info("plot roads: claim {} {}", p.claim.id, p.failed ? "no route: " + p.why : "route of " + p.route.size() + " points");
        if (!p.failed) publish(s);
    }

    private static void tell(MinecraftServer s, Claim c, String text) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (c.isMember(p.getUUID())) p.sendSystemMessage(Component.literal(text));
    }

    // ------------------------------------------------------------------ planning
    static final class Plan {
        Claim claim;
        boolean failed;
        String why = "";
        final List<int[]> route = new ArrayList<>();
        private final List<int[]> blocked = new ArrayList<>();   // {x0, z0, x1, z1}
        private final Map<Long, int[]> goals = new HashMap<>();   // cell -> {x, z, lev} of a built road
        private int[] entrance, target;
        private int minI, minJ, maxI, maxJ;
        private record Node(int i, int j, double g, double f) {}
        private final PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        private final Map<Long, Double> best = new HashMap<>();
        private final Map<Long, Long> from = new HashMap<>();
        private final Map<Long, Integer> height = new HashMap<>();

        private static long cell(int i, int j) { return ((long) i << 32) ^ (j & 0xffffffffL); }

        private void fail(String text) { failed = true; why = text; }

        /** Surface of the ground in blocks: what stands there when loaded, else the map's height; MIN_VALUE = not known. */
        private int height(ServerLevel lv, int x, int z) {
            return height.computeIfAbsent(cell(x, z), k -> {
                if (ChunkGate.hasChunk(lv, x >> 4, z >> 4)) {
                    BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
                    for (int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1; y > lv.getMinBuildHeight(); y--)
                        if (!lv.getBlockState(m.set(x, y, z)).is(net.minecraft.tags.BlockTags.LOGS)) return y + 1;
                }
                return NationMap.active(lv) ? (int) Math.round(NationMap.get().heightAt(x, z)) + 1 : Integer.MIN_VALUE;
            });
        }

        /** Loaded land: something that nature did not put on top of this column (a building, a player's block). */
        private boolean built(ServerLevel lv, int x, int z) {
            if (!ChunkGate.hasChunk(lv, x >> 4, z >> 4) || LivingRoads.covers(x, z)) return false;
            var s = lv.getBlockState(new BlockPos(x, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z));
            return !s.isAir() && !PlayerThings.natural(s);
        }

        private boolean free(ServerLevel lv, int x, int z) {
            for (int[] q : blocked) if (x >= q[0] && x <= q[2] && z >= q[1] && z <= q[3]) return false;
            if (goals.containsKey(cell(Math.floorDiv(x, STEP), Math.floorDiv(z, STEP)))) return true;
            for (int dx = -HALF; dx <= HALF; dx += HALF)
                for (int dz = -HALF; dz <= HALF; dz += HALF) if (built(lv, x + dx, z + dz)) return false;
            return true;
        }

        /** Works until the deadline. True when there is a route or there can be none. */
        boolean step(ServerLevel lv, long deadline) {
            if (failed) return true;
            while (!open.isEmpty()) {
                if (System.nanoTime() >= deadline) return false;
                Node n = open.poll();
                long here = cell(n.i, n.j);
                if (n.g > best.get(here)) continue;
                int[] goal = goals.get(here);
                if (goal != null) { trace(lv, here, goal); return true; }
                int h = height(lv, n.i * STEP + 2, n.j * STEP + 2);
                for (int di = -1; di <= 1; di++)
                    for (int dj = -1; dj <= 1; dj++) {
                        int i = n.i + di, j = n.j + dj;
                        if (di == 0 && dj == 0 || i < minI || i > maxI || j < minJ || j > maxJ) continue;
                        int x = i * STEP + 2, z = j * STEP + 2, k = height(lv, x, z);
                        if (k == Integer.MIN_VALUE || h == Integer.MIN_VALUE) continue;
                        int rise = Math.abs(k - h);
                        double len = STEP * (di != 0 && dj != 0 ? 1.414 : 1);
                        double g = n.g + len + rise * 6 + (NationMap.active(lv) && k <= lv.getSeaLevel() ? len * 4 : 0);
                        long next = cell(i, j);
                        Double old = best.get(next);
                        if (old != null && old <= g || rise > 6 || g > REACH * 4 || !free(lv, x, z)) continue;
                        best.put(next, g);
                        from.put(next, here);
                        open.add(new Node(i, j, g, g + Math.hypot(x - target[0], z - target[1])));
                    }
            }
            fail("there is no way round the land and buildings in between.");
            return true;
        }

        private void trace(ServerLevel lv, long end, int[] goal) {
            List<int[]> cells = new ArrayList<>();
            for (Long k = end; k != null; k = from.get(k)) cells.add(new int[]{(int) (k >> 32) * STEP + 2, (int) (long) k * STEP + 2});
            Collections.reverse(cells);
            List<int[]> line = new ArrayList<>();
            // the entrance reaches 3 blocks into the plot
            int inX = Integer.signum((claim.x0 + claim.x1) / 2 - entrance[0]), inZ = Integer.signum((claim.z0 + claim.z1) / 2 - entrance[1]);
            boolean side = entrance[0] == claim.x0 || entrance[0] == claim.x1;
            line.add(new int[]{entrance[0] + (side ? inX * 3 : 0), entrance[1] + (side ? 0 : inZ * 3)});
            line.add(entrance);
            if (cells.size() > 2) line.addAll(cells.subList(0, cells.size() - 1));
            line.add(new int[]{goal[0], goal[1]});
            int n = line.size();
            int[] lev = new int[n];
            for (int i = 0; i < n; i++) lev[i] = 2 * height(lv, line.get(i)[0], line.get(i)[1]);
            lev[n - 1] = goal[2];
            lev[0] = lev[1];
            // gentle: at most half a block of rise for every 2 blocks of road
            for (int pass = 0; pass < 2; pass++) {
                for (int i = n - 2; i >= 0; i--) lev[i] = limit(lev[i], lev[i + 1], line.get(i), line.get(i + 1));
                if (pass == 0) for (int i = 1; i < n - 1; i++) lev[i] = limit(lev[i], lev[i - 1], line.get(i), line.get(i - 1));
            }
            for (int i = 0; i < n; i++) route.add(new int[]{line.get(i)[0], line.get(i)[1], lev[i]});
        }

        private static int limit(int mine, int next, int[] a, int[] b) {
            int room = Math.max(1, (int) (Math.hypot(a[0] - b[0], a[1] - b[1]) / 2));
            return Math.max(next - room, Math.min(next + room, mine));
        }
    }

    /** The search set up: the built roads in reach, the entrance, and everything the road goes round. */
    static Plan plan(ServerLevel lv, Claim c) {
        Plan p = new Plan();
        p.claim = c;
        int mx = (c.x0 + c.x1) / 2, mz = (c.z0 + c.z1) / 2;
        BoundingBox own = new BoundingBox(c.x0, 0, c.z0, c.x1, 0, c.z1);
        if (PlotLand.never(own)) { p.fail("this land is left exactly as it is."); return p; }
        double[] bestD = {Double.MAX_VALUE};
        java.util.function.BiConsumer<double[], Integer> road = (q, lev) -> {
            int x = (int) Math.floor(q[0]), z = (int) Math.floor(q[1]);
            double d = Math.hypot(x - Math.max(c.x0, Math.min(c.x1, x)), z - Math.max(c.z0, Math.min(c.z1, z)));
            if (d > REACH || lev == 0 || PlotLand.never(x, z)) return;
            p.goals.put(Plan.cell(Math.floorDiv(x, STEP), Math.floorDiv(z, STEP)), new int[]{x, z, lev});
            if (d < bestD[0]) { bestD[0] = d; p.target = new int[]{x, z}; }
        };
        for (NationMap.Line l : NationMap.active(lv) ? LivingRoads.lines() : List.<NationMap.Line>of()) {
            int[][] a = l.pts();
            for (int i = 0; i + 1 < a.length; i++) {
                if (Math.max(a[i][0], a[i + 1][0]) < c.x0 - REACH || Math.min(a[i][0], a[i + 1][0]) > c.x1 + REACH
                        || Math.max(a[i][1], a[i + 1][1]) < c.z0 - REACH || Math.min(a[i][1], a[i + 1][1]) > c.z1 + REACH) continue;
                int n = Math.max(1, (int) (Math.hypot(a[i + 1][0] - a[i][0], a[i + 1][1] - a[i][1]) / STEP));
                for (int k = 0; k <= n; k++) {
                    double x = a[i][0] + (a[i + 1][0] - a[i][0]) * (double) k / n, z = a[i][1] + (a[i + 1][1] - a[i][1]) * (double) k / n;
                    road.accept(new double[]{x, z}, LivingRoads.levelAt((int) x, (int) z));
                }
            }
        }
        for (RoadNet.Road r : RoadNet.get(lv).roads) {
            if (r.kind == RoadNet.TEST || r.maxX < c.x0 - REACH || r.minX > c.x1 + REACH || r.maxZ < c.z0 - REACH || r.minZ > c.z1 + REACH) continue;
            for (int i = 0; i < r.x.length; i++) road.accept(new double[]{r.x[i], r.z[i]}, (int) Math.round(r.y[i] * 2));
        }
        if (p.target == null) { p.fail("no built road lies within " + REACH + " blocks."); return p; }
        int tx = p.target[0], tz = p.target[1];
        // the entrance: the edge point facing the road, away from the corners
        int ex = Math.max(c.x0 + 6, Math.min(c.x1 - 6, tx)), ez = Math.max(c.z0 + 6, Math.min(c.z1 - 6, tz));
        int outX = tx < c.x0 ? c.x0 - tx : tx - c.x1, outZ = tz < c.z0 ? c.z0 - tz : tz - c.z1;
        if (outX >= outZ) ex = tx < mx ? c.x0 : c.x1;
        else ez = tz < mz ? c.z0 : c.z1;
        p.entrance = new int[]{ex, ez};
        // round: the plot itself, every other lot and deed, oil plots, mines, airports
        p.blocked.add(new int[]{c.x0, c.z0, c.x1, c.z1});
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (var list : List.of(pd.lots.values(), pd.deeds, pd.exts))
            for (Claim o : list) if (o.id != c.id || o.kind != c.kind) keepOff(p, c, o.x0, o.z0, o.x1, o.z1);
        for (var o : net.indcomplex.oil.site.OilPlots.all()) keepOff(p, c, o.box().x0(), o.box().z0(), o.box().x1(), o.box().z1());
        for (int[] o : net.indcomplex.mining.MineSites.plannedFootprints()) keepOff(p, c, o[0], o[1], o[2], o[3]);
        for (BoundingBox o : net.indcomplex.core.Planned.land()) keepOff(p, c, o.minX(), o.minZ(), o.maxX(), o.maxZ());
        for (BoundingBox o : Hooks.reservedAreas) keepOff(p, c, o.minX(), o.minZ(), o.maxX(), o.maxZ());
        p.blocked.add(new int[]{95 - HALF, -34 - HALF, 128 + HALF, -5 + HALF});
        p.blocked.add(new int[]{356 - HALF, -475 - HALF, 388 + HALF, -446 + HALF});
        p.blocked.add(new int[]{401 - HALF, -246 - HALF, 444 + HALF, -203 + HALF});
        p.minI = Math.floorDiv(Math.min(ex, tx) - MARGIN, STEP); p.maxI = Math.floorDiv(Math.max(ex, tx) + MARGIN, STEP);
        p.minJ = Math.floorDiv(Math.min(ez, tz) - MARGIN, STEP); p.maxJ = Math.floorDiv(Math.max(ez, tz) + MARGIN, STEP);
        // first step out of the plot
        int sx = ex + (ex == c.x0 ? -STEP : ex == c.x1 ? STEP : 0), sz = ez + (ez == c.z0 ? -STEP : ez == c.z1 ? STEP : 0);
        int i = Math.floorDiv(sx, STEP), j = Math.floorDiv(sz, STEP);
        p.best.put(Plan.cell(i, j), 0.0);
        p.open.add(new Plan.Node(i, j, 0, 0));
        return p;
    }

    /** A box the road keeps off by its own half width; one that holds the plot itself (an estate, a park) does not count. */
    private static void keepOff(Plan p, Claim own, int x0, int z0, int x1, int z1) {
        if (x0 <= own.x0 && z0 <= own.z0 && x1 >= own.x1 && z1 >= own.z1) return;
        p.blocked.add(new int[]{x0 - HALF - 1, z0 - HALF - 1, x1 + HALF + 1, z1 + HALF + 1});
    }

    // ------------------------------------------------------------------ laying
    private static Set<Long> chunks(Road r) {
        Set<Long> out = new LinkedHashSet<>();
        for (int i = 0; i + 1 < r.pts.size(); i++) {
            int[] a = r.pts.get(i), b = r.pts.get(i + 1);
            for (int cx = (Math.min(a[0], b[0]) - HALF) >> 4; cx <= (Math.max(a[0], b[0]) + HALF) >> 4; cx++)
                for (int cz = (Math.min(a[1], b[1]) - HALF) >> 4; cz <= (Math.max(a[1], b[1]) + HALF) >> 4; cz++) out.add(ChunkPos.asLong(cx, cz));
        }
        return out;
    }

    private static void build(ServerLevel lv, long deadline) {
        Data d = Data.get(lv.getServer());
        if (curKeep != null) {
            Road r = d.roads.get(curKey);
            if (r != null && ChunkGate.hasChunk(lv, ChunkPos.getX(curChunk), ChunkPos.getZ(curChunk))) columns(lv, d, r, deadline);
            else curKeep = null;
            return;
        }
        for (var e : d.roads.entrySet()) {
            Road r = e.getValue();
            if (r.state != BUILDING) continue;
            for (long k : chunks(r)) {
                int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
                if (r.done.contains(k) || later.contains(e.getKey() + k) || !ChunkGate.hasChunk(lv, cx, cz)) continue;
                curKey = e.getKey(); curChunk = k; curCol = curLeft = 0;
                curKeep = PlayerThings.find(lv, new BoundingBox(cx << 4, lv.getMinBuildHeight(), cz << 4, (cx << 4) + 15, lv.getMaxBuildHeight() - 1, (cz << 4) + 15));
                if (curKey.startsWith("claim:")) curKeep.allow(Integer.parseInt(curKey.substring(6)));
                columns(lv, d, r, deadline);
                return;
            }
        }
    }

    /** /indc check landall: lays a planned road at once (chunks loaded), keeping nothing. {paved, left}. */
    static int[] trialBuild(ServerLevel lv, Plan p) {
        Road r = new Road();
        r.pts.addAll(p.route);
        int[] n = new int[2];
        for (long k : chunks(r)) {
            int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
            PlayerThings keep = PlayerThings.find(lv, new BoundingBox(cx << 4, lv.getMinBuildHeight(), cz << 4, (cx << 4) + 15, lv.getMaxBuildHeight() - 1, (cz << 4) + 15));
            for (int i = 0; i < 256; i++) { Boolean laid = column(lv, keep, r, (cx << 4) + (i >> 4), (cz << 4) + (i & 15)); if (laid != null) n[laid ? 0 : 1]++; }
        }
        return n;
    }

    /** One column of a route: null = not on the road, false = something built stands there. */
    private static Boolean column(ServerLevel lv, PlayerThings keep, Road r, int x, int z) {
        double near = HALF + 0.5, along = 0, run = 0;
        int lev = 0;
        for (int i = 0; i + 1 < r.pts.size(); i++) {
            int[] a = r.pts.get(i), b = r.pts.get(i + 1);
            double vx = b[0] - a[0], vz = b[1] - a[1], len = Math.hypot(vx, vz);
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * vx + (z - a[1]) * vz) / (len * len)));
            double dist = Math.hypot(x - a[0] - vx * t, z - a[1] - vz * t);
            if (dist < near) { near = dist; along = run + len * t; lev = (int) Math.round(a[2] + (b[2] - a[2]) * t); }
            run += len;
        }
        // the highway keeps its own columns, so it can still be laid after this road
        if (near > HALF + 0.4 || PlotLand.never(x, z) || LivingRoads.covers(x, z)) return null;
        // at the far end the road it joins is already there
        return LivingRoads.lay(lv, keep, Math.min(HALF, (int) Math.floor(near + 0.5)), along, x, z, lev) || along >= run - 10;
    }

    private static void columns(ServerLevel lv, Data d, Road r, long deadline) {
        int cx = ChunkPos.getX(curChunk), cz = ChunkPos.getZ(curChunk);
        while (curCol < 256) {
            if (System.nanoTime() >= deadline) return;
            int x = (cx << 4) + (curCol >> 4), z = (cz << 4) + (curCol & 15);
            curCol++;
            if (Boolean.FALSE.equals(column(lv, curKeep, r, x, z))) curLeft++;
        }
        curKeep = null;
        if (curLeft > 0) { later.add(curKey + curChunk); IndComplex.LOG.info("plot roads: chunk {} {}: {} columns left, something built stands there", cx, cz, curLeft); }
        else r.done.add(curChunk);
        d.setDirty();
        if (r.done.containsAll(chunks(r))) done(lv, d, curKey, r);
    }

    private static void done(ServerLevel lv, Data d, String key, Road r) {
        r.state = DONE;
        d.setDirty();
        List<double[]> l = new ArrayList<>();
        for (int[] p : r.pts) l.add(new double[]{p[0] + 0.5, p[2] / 2.0, p[1] + 0.5, 0});
        RoadNet.get(lv).add(RoadNet.STREET, "", "plot road " + key, 9, l);   // trucks may use it
        IndComplex.LOG.info("plot roads: {} finished", key);
    }
}
