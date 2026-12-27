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
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Slot;
import net.indcomplex.campus.Works;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.estate.BuildPlan;
import net.indcomplex.estate.Estate;
import net.indcomplex.estate.EstateData;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.landsale.Area;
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
    static final int DRIVE_HALF = 3;
    private static final int FAR = 1200;
    private static final long BUDGET = 2_000_000L;
    static final int BUILDING = 1, DONE = 2, NONE = 3, LIFT = 4;   // LIFT: a route that was moved (DriveMove), its paving is being taken up
    private static final String NO_WAY = "there is no way round";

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
        int half = HALF;
        int[] claims = {};
        /** why there is no way (state NONE) */
        String why = "";
        int sig;
        /** not saved: the ground cover beside a drive */
        net.minecraft.world.level.block.state.BlockState cover;
        /** not saved: a column was left out; cut = one on the middle of the road */
        boolean stopped, cut;
    }

    static final class Data extends SavedData {
        final Map<String, Road> roads = new LinkedHashMap<>();
        boolean seeded;
        final Set<Integer> old = new HashSet<>();
        final Set<java.util.UUID> told = new HashSet<>();
        final List<int[]> yards = new ArrayList<>();
        static Data get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_plot_roads");
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data d = new Data();
            CompoundTag meta = t.getCompound("_drives");
            d.seeded = meta.getBoolean("seeded");
            boolean again = !t.isEmpty() && !meta.getBoolean("again042");   // 042 ground: drives refused before all plots of an owner counted are looked for once more
            for (int id : meta.getIntArray("old")) d.old.add(id);
            for (Tag x : meta.getList("yards", Tag.TAG_INT_ARRAY)) d.yards.add(((net.minecraft.nbt.IntArrayTag) x).getAsIntArray());
            for (String u : meta.getCompound("told").getAllKeys()) d.told.add(java.util.UUID.fromString(u));
            for (String key : t.getAllKeys()) {
                if (key.equals("_drives") || key.equals("data") || key.equals("DataVersion")) continue;
                CompoundTag c = t.getCompound(key);
                Road r = new Road();
                r.state = c.getInt("state");
                for (Tag x : c.getList("pts", Tag.TAG_INT_ARRAY)) r.pts.add(((net.minecraft.nbt.IntArrayTag) x).getAsIntArray());
                for (long k : c.getLongArray("done")) r.done.add(k);
                if (c.contains("half")) r.half = c.getInt("half");
                r.claims = c.getIntArray("claims");
                r.why = c.getString("why");
                r.sig = c.getInt("sig");
                if (again && key.startsWith("drive:") && r.state == NONE && r.why.startsWith(NO_WAY)) { d.setDirty(); continue; }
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
                c.putInt("half", r.half);
                c.putIntArray("claims", r.claims.clone());
                if (!r.why.isEmpty()) c.putString("why", r.why);
                if (r.sig != 0) c.putInt("sig", r.sig);
                t.put(key, c);
            });
            CompoundTag meta = new CompoundTag(), who = new CompoundTag();
            meta.putBoolean("seeded", seeded);
            meta.putBoolean("again042", true);
            meta.putIntArray("old", old.stream().mapToInt(Integer::intValue).toArray());
            told.forEach(u -> who.putBoolean(u.toString(), true));
            meta.put("told", who);
            ListTag y = new ListTag();
            for (int[] a : yards) y.add(new net.minecraft.nbt.IntArrayTag(a.clone()));
            meta.put("yards", y);
            t.put("_drives", meta);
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
            if (r.state == NONE || r.state == LIFT) return;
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
    private static final Set<String> far = new HashSet<>();

    @EventBusSubscriber(modid = IndComplex.MODID)
    static final class Events {
        @SubscribeEvent static void stopped(ServerStoppedEvent e) { plan = null; curKeep = null; wanted = List.of(); later.clear(); far.clear(); shown = Map.of(); loadedOnce = false; DriveMove.forget(); }

        @SubscribeEvent static void login(PlayerEvent.PlayerLoggedInEvent e) {
            if (e.getEntity() instanceof ServerPlayer p) PacketDistributor.sendToPlayer(p, new Routes(write(Data.get(p.server))));
            if (e.getEntity() instanceof ServerPlayer p) offer(p);
        }

        @SubscribeEvent static void tick(ServerTickEvent.Post e) {
            MinecraftServer s = e.getServer();
            ServerLevel lv = s.overworld();
            boolean plots = Lanes.on("landall"), drives = Lanes.on("siteworks");
            if (!plots && !drives || lv.players().isEmpty()) return;
            try {
                if (!loadedOnce) { loadedOnce = true; publish(s); }
                long deadline = System.nanoTime() + BUDGET;
                if (DriveMove.tick(deadline)) return;
                if (plan != null) { if (plan.step(lv, deadline)) { finishPlan(s, plan); plan = null; } return; }
                if (s.getTickCount() % 100 == 33) { if (plots) start(lv); if (plan == null && drives) startDrive(lv); }
                else if (s.getTickCount() % 2 == 0) build(lv, deadline);
            } catch (Exception ex) {
                IndComplex.LOG.warn("plot roads: step failed", ex);
                // left until a restart, so one bad plot does not hold up the others
                if (plan != null) later.add(plan.key());
                if (curKeep != null) later.add(curKey + "@" + curChunk);
                plan = null; curKeep = null;
            }
        }
    }

    /** Every plot that should have a road: empty land, and the oil plots. */
    static List<Claim> plots(MinecraftServer s) {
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
        if (!d.seeded) seed(lv, d);
        for (Claim c : wanted) {
            if (d.roads.containsKey("claim:" + c.id) || later.contains("claim:" + c.id)) continue;
            if (!ChunkGate.hasChunk(lv, (c.x0 + c.x1) >> 5, (c.z0 + c.z1) >> 5) && lv.players().stream()
                    .noneMatch(q -> q.getX() >= c.x0 - 64 && q.getX() <= c.x1 + 64 && q.getZ() >= c.z0 - 64 && q.getZ() <= c.z1 + 64)) continue;
            try { plan = plan(lv, c); } catch (Exception ex) { later.add("claim:" + c.id); throw ex; }
            if (plan.failed) { finishPlan(lv.getServer(), plan); plan = null; }
            return;
        }
    }

    /** Looks along the middle of a planned route for a column the crew would leave out: a road is never laid with a gap. */
    static void verify(ServerLevel lv, Plan p) {
        Set<Long> seen = new HashSet<>();   // each column once: the generator is slow to ask
        // a plot road's first piece is the stub into the plot: a pad against that edge costs the stub, not the road
        for (int i = p.drive ? 0 : 1; !p.failed && i + 1 < p.route.size(); i++) {
            int[] a = p.route.get(i), b = p.route.get(i + 1);
            int n = Math.max(1, Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])));
            for (int k = 0; !p.failed && k <= n; k++) {
                int cx = a[0] + (b[0] - a[0]) * k / n, cz = a[1] + (b[1] - a[1]) * k / n, lev = a[2] + (b[2] - a[2]) * k / n;
                for (int x = cx - 1; !p.failed && x <= cx + 1; x++)
                    for (int z = cz - 1; !p.failed && z <= cz + 1; z++) {
                        if (!seen.add(Plan.cell(x, z))) continue;
                        String what = null;
                        if (net.indcomplex.ship.heli.PadBuy.keep(lv.getServer(), x, z)) what = "a helipad or flight terminal";
                        else if (p.drive && !PlotLand.never(x, z) && !LivingRoads.covers(x, z) && ChunkGate.hasChunk(lv, x >> 4, z >> 4)) {
                            var top = lv.getBlockState(new BlockPos(x, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z));
                            // as the crew does: the walls and lamps of a road it joins are not in its way
                            if (!paving(top) && !laidBlock(top) && (PlayerThings.natural(top) || !onOther(lv, null, x, z))
                                    && owners(lv, p.siteClaims, x, z)) what = "something built or placed there";
                        }
                        if (what != null) p.fail(what + " is in the way at " + x + ", " + z + ".");
                    }
            }
        }
    }

    private static void finishPlan(MinecraftServer s, Plan p) {
        verify(s.overworld(), p);
        Data d = Data.get(s);
        Road r = new Road();
        r.state = p.failed ? NONE : BUILDING;
        r.pts.addAll(p.route);
        if (p.failed) { r.why = p.why; r.sig = p.sig; }
        Road was = d.roads.get(p.key());
        boolean same = p.failed && was != null && was.state == NONE && was.why.equals(p.why);
        if (p.drive) { r.half = DRIVE_HALF; r.claims = p.siteClaims; }
        d.roads.put(p.key(), r);
        d.setDirty();
        curKeep = null;
        if (!p.drive && !p.failed) for (String key : List.copyOf(d.roads.keySet()))
            if (key.startsWith("drive:") && java.util.Arrays.stream(d.roads.get(key).claims).anyMatch(id -> id == p.claim.id)) aside(d, key);
        if (p.drive) {
            if (!same) tell(s, p.claim, p.failed ? "[Land] No drive could be run to your " + (p.yard.isEmpty() ? "building" : "parking yard") + " at " + p.at + ": " + p.why + " Nothing was changed. It is looked for again when a building or road here changes. Or clear the way, open Buy land > Your site > Site works and press Try the road again."
                    : "[Land] A drive is being laid to your " + (p.yard.isEmpty() ? "building" : "parking yard") + " at " + p.at + ".");
            IndComplex.LOG.info("plot roads: {} {}", p.key(), p.failed ? "no route: " + p.why : "route of " + p.route.size() + " points");
            if (!p.failed) publish(s);
            return;
        }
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
        private final List<Area> shut = new ArrayList<>();
        private final List<int[]> pads = new ArrayList<>(); // helipads and terminals with a margin: no column of the road may touch one
        private boolean padHit;
        boolean drive;
        private int half = HALF, building;
        int[] siteClaims = {};
        private String at = "";
        private final List<Area> land = new ArrayList<>(), paved = new ArrayList<>(), feet = new ArrayList<>();
        private final Map<Long, Boolean> his = new HashMap<>();
        int sig;
        private String yard = "";   // the key of a parking yard's drive
        String key() { return !yard.isEmpty() ? yard : drive ? "drive:" + building : "claim:" + claim.id; }
        private final Map<Long, int[]> goals = new HashMap<>();   // cell -> {x, z, lev} of a built road
        private int[] entrance, target;
        private int minI, minJ, maxI, maxJ, reach = REACH;
        // 042 ground: the refused spot nearest to the road, to say what is in the way
        private int[] stuck;
        private double stuckAt = Double.MAX_VALUE;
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
            if (net.indcomplex.ship.heli.PadBuy.keep(lv.getServer(), x, z)) return true;
            if (!ChunkGate.hasChunk(lv, x >> 4, z >> 4) || LivingRoads.covers(x, z)) return false;
            var s = lv.getBlockState(new BlockPos(x, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z));
            // an earlier drive's own paving is not in the way
            if (drive && laidBlock(s) && onOther(lv, null, x, z)) return false;
            if (!s.isAir() && !PlayerThings.natural(s)) return true;
            return drive && his.computeIfAbsent(cell(x, z), k -> owners(lv, siteClaims, x, z));
        }

        private void keepPads(MinecraftServer s) {
            int m = half + 2;
            for (int[] a : net.indcomplex.ship.heli.PadBuy.groundAreas(s)) pads.add(new int[]{a[0] - m, a[1] - m, a[2] + m, a[3] + m});
        }

        /** No pad under or beside the straight piece from a to b. */
        private boolean clear(int ax, int az, int bx, int bz) {
            int n = Math.max(1, Math.max(Math.abs(bx - ax), Math.abs(bz - az)));
            for (int i = 0; i <= n; i++) {
                int x = ax + Math.floorDiv((bx - ax) * i, n), z = az + Math.floorDiv((bz - az) * i, n);
                for (int[] q : pads) if (x >= q[0] && x <= q[2] && z >= q[1] && z <= q[3]) { padHit = true; return false; }
                for (Area a : shut) if (Math.hypot(Math.max(0, Math.max(a.x0() - x, x - a.x1())), Math.max(0, Math.max(a.z0() - z, z - a.z1()))) <= half + 0.4) return false;
            }
            return true;
        }

        /** What stops a drive at this spot, in words. */
        private String obstacle(ServerLevel lv, int[] at) {
            int x = at[0], z = at[1];
            String where = " at " + x + ", " + z + ".";
            for (ConstructData.Site b : ConstructData.get(lv).sites.values())
                if (!b.wall && Estate.footprint(b).grow(half + 1).intersects(new Area(x, z, x, z))) return "one of your buildings leaves no room for a road beside it" + where;
            if (at[2] > 0) return "the ground rises or drops " + at[2] + " blocks in one place" + where;
            if (!in(land, x, z)) return "the way would leave your land" + where;
            for (int[] q : blocked) if (x >= q[0] && x <= q[2] && z >= q[1] && z <= q[3]) return "land that is not yours or is kept free is in the way" + where;
            for (int dx = -half; dx <= half; dx++) for (int dz = -half; dz <= half; dz++) {
                if (in(paved, x + dx, z + dz) || !built(lv, x + dx, z + dz)) continue;
                var s = lv.getBlockState(new BlockPos(x + dx, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x + dx, z + dz) - 1, z + dz));
                return (PlayerThings.natural(s) || s.isAir() ? "something you placed on your land" : "something built or placed there (" + s.getBlock().getName().getString() + ")") + " is in the way at " + (x + dx) + ", " + (z + dz) + ".";
            }
            return "the land and buildings leave no room" + where;
        }

        private boolean free(ServerLevel lv, int x, int z) {
            for (int[] q : blocked) if (x >= q[0] && x <= q[2] && z >= q[1] && z <= q[3]) return false;
            if (drive && !in(land, x, z)) return false;
            if (goals.containsKey(cell(Math.floorDiv(x, STEP), Math.floorDiv(z, STEP)))) return true;
            int gap = drive ? 1 : half;
            for (int dx = -half; dx <= half; dx += gap)
                for (int dz = -half; dz <= half; dz += gap) if (!in(paved, x + dx, z + dz) && built(lv, x + dx, z + dz)) return false;
            return true;
        }

        private double open(int x, int z) {
            double near = 24;
            for (Area a : land) if (x >= a.x0() && x <= a.x1() && z >= a.z0() && z <= a.z1())
                near = Math.min(near, Math.min(Math.min(x - a.x0(), a.x1() - x), Math.min(z - a.z0(), a.z1() - z)) - half - 3);
            for (Area a : feet) near = Math.min(near, Math.max(Math.max(a.x0() - x, x - a.x1()), Math.max(a.z0() - z, z - a.z1())) - half - 3);
            return Math.max(0, near) / 30;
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
                boolean start = from.get(here) == null;
                if (goal != null && (!drive || !start || clear(entrance[0], entrance[1], goal[0], goal[1]))) { trace(lv, here, goal); return true; }
                int h = height(lv, n.i * STEP + 2, n.j * STEP + 2);
                for (int di = -1; di <= 1; di++)
                    for (int dj = -1; dj <= 1; dj++) {
                        int i = n.i + di, j = n.j + dj;
                        if (di == 0 && dj == 0 || i < minI || i > maxI || j < minJ || j > maxJ) continue;
                        int x = i * STEP + 2, z = j * STEP + 2, k = height(lv, x, z);
                        if (k == Integer.MIN_VALUE || h == Integer.MIN_VALUE) continue;
                        int rise = Math.abs(k - h);
                        double len = STEP * (di != 0 && dj != 0 ? 1.414 : 1);
                        double g = n.g + len + rise * 6 + (NationMap.active(lv) && k <= lv.getSeaLevel() ? len * 4 : 0) + (drive ? len * open(x, z) : 0);
                        long next = cell(i, j);
                        Double old = best.get(next);
                        if (old != null && old <= g) continue;
                        if (rise > 6 || g > reach * 4 || !free(lv, x, z)) {
                            double far = Math.hypot(x - target[0], z - target[1]);
                            if (drive && far < stuckAt) { stuckAt = far; stuck = new int[]{x, z, rise > 6 ? rise : 0}; }
                            continue;
                        }
                        int[] to = goals.get(next);
                        if (!clear(drive && start ? entrance[0] : n.i * STEP + 2, drive && start ? entrance[1] : n.j * STEP + 2,
                                to != null ? to[0] : x, to != null ? to[1] : z)) continue;
                        best.put(next, g);
                        from.put(next, here);
                        open.add(new Node(i, j, g, g + Math.hypot(x - target[0], z - target[1])));
                    }
            }
            fail(padHit ? "a helipad or flight terminal is in the way and there is no way round it (a pad is taken up with Remove pad)."
                    : drive && stuck != null ? NO_WAY + ": " + obstacle(lv, stuck) : "there is no way round the land and buildings in between.");
            return true;
        }

        private void trace(ServerLevel lv, long end, int[] goal) {
            List<int[]> cells = new ArrayList<>();
            for (Long k = end; k != null; k = from.get(k)) cells.add(new int[]{(int) (k >> 32) * STEP + 2, (int) (long) k * STEP + 2});
            Collections.reverse(cells);
            List<int[]> line = new ArrayList<>();
            // the entrance reaches 3 blocks into the plot
            if (drive) line.add(entrance);
            else {
            int inX = Integer.signum((claim.x0 + claim.x1) / 2 - entrance[0]), inZ = Integer.signum((claim.z0 + claim.z1) / 2 - entrance[1]);
            boolean side = entrance[0] == claim.x0 || entrance[0] == claim.x1;
            line.add(new int[]{entrance[0] + (side ? inX * 3 : 0), entrance[1] + (side ? 0 : inZ * 3)});
            line.add(entrance);
            }
            if (cells.size() > 2) line.addAll(cells.subList(drive ? 1 : 0, cells.size() - 1));
            line.add(new int[]{goal[0], goal[1]});
            int n = line.size();
            int[] lev = new int[n];
            for (int i = 0; i < n; i++) lev[i] = 2 * height(lv, line.get(i)[0], line.get(i)[1]);
            lev[n - 1] = goal[2];
            if (!drive) lev[0] = lev[1];
            if (drive && !pinned(line, lev, 2) && !pinned(line, lev, 1)) { fail("the ground between is too steep for a car."); return; }
            // gentle: at most half a block of rise for every 2 blocks of road
            for (int pass = 0; !drive && pass < 2; pass++) {
                for (int i = n - 2; i >= 0; i--) lev[i] = limit(lev[i], lev[i + 1], line.get(i), line.get(i + 1));
                if (pass == 0) for (int i = 1; i < n - 1; i++) lev[i] = limit(lev[i], lev[i - 1], line.get(i), line.get(i - 1));
            }
            for (int i = 0; i < n; i++) route.add(new int[]{line.get(i)[0], line.get(i)[1], lev[i]});
        }

        private static boolean pinned(List<int[]> line, int[] lev, int per) {
            int n = lev.length;
            int[] room = new int[n];
            for (int i = 1; i < n; i++) room[i] = room[i - 1] + Math.max(1, (int) (Math.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[1] - line.get(i - 1)[1]) / per));
            if (Math.abs(lev[n - 1] - lev[0]) > room[n - 1]) return false;
            for (int i = 1; i < n - 1; i++) {
                int step = room[i] - room[i - 1], left = room[n - 1] - room[i];
                int v = Math.max(Math.max(lev[0] - room[i], lev[n - 1] - left), Math.min(Math.min(lev[0] + room[i], lev[n - 1] + left), lev[i]));
                lev[i] = Math.max(lev[i - 1] - step, Math.min(lev[i - 1] + step, v));
            }
            return true;
        }

        private static int limit(int mine, int next, int[] a, int[] b) {
            int room = Math.max(1, (int) (Math.hypot(a[0] - b[0], a[1] - b[1]) / 2));
            return Math.max(next - room, Math.min(next + room, mine));
        }
    }

    /** The search set up: the built roads in reach, the entrance, and everything the road goes round. */
    static Plan plan(ServerLevel lv, Claim c) { return plan(lv, c, List.of(), List.of(), Set.of(), List.of()); }

    /** avoid: what the entrance keeps off; closed: new outlines the road goes round; skip: roads that are about to go; fresh: new ones that are not laid yet. */
    static Plan plan(ServerLevel lv, Claim c, List<Area> avoid, List<Area> closed, Set<String> skip, List<Road> fresh) {
        Plan p = new Plan();
        p.claim = c;
        p.reach = far.contains("claim:" + c.id) ? FAR : REACH;
        int reach = p.reach;
        int mx = (c.x0 + c.x1) / 2, mz = (c.z0 + c.z1) / 2;
        BoundingBox own = new BoundingBox(c.x0, 0, c.z0, c.x1, 0, c.z1);
        if (PlotLand.never(own)) { p.fail("this land is left exactly as it is."); return p; }
        double[] bestD = {Double.MAX_VALUE};
        java.util.function.BiConsumer<double[], Integer> road = (q, lev) -> {
            int x = (int) Math.floor(q[0]), z = (int) Math.floor(q[1]);
            double d = Math.hypot(x - Math.max(c.x0, Math.min(c.x1, x)), z - Math.max(c.z0, Math.min(c.z1, z)));
            if (d > reach || lev == 0 || PlotLand.never(x, z)) return;
            p.goals.put(Plan.cell(Math.floorDiv(x, STEP), Math.floorDiv(z, STEP)), new int[]{x, z, lev});
            if (d < bestD[0]) { bestD[0] = d; p.target = new int[]{x, z}; }
        };
        for (NationMap.Line l : NationMap.active(lv) ? LivingRoads.lines() : List.<NationMap.Line>of()) {
            int[][] a = l.pts();
            for (int i = 0; i + 1 < a.length; i++) {
                if (Math.max(a[i][0], a[i + 1][0]) < c.x0 - reach || Math.min(a[i][0], a[i + 1][0]) > c.x1 + reach
                        || Math.max(a[i][1], a[i + 1][1]) < c.z0 - reach || Math.min(a[i][1], a[i + 1][1]) > c.z1 + reach) continue;
                int n = Math.max(1, (int) (Math.hypot(a[i + 1][0] - a[i][0], a[i + 1][1] - a[i][1]) / STEP));
                for (int k = 0; k <= n; k++) {
                    double x = a[i][0] + (a[i + 1][0] - a[i][0]) * (double) k / n, z = a[i][1] + (a[i + 1][1] - a[i][1]) * (double) k / n;
                    road.accept(new double[]{x, z}, LivingRoads.levelAt((int) x, (int) z));
                }
            }
        }
        for (RoadNet.Road r : RoadNet.get(lv).roads) {
            if (r.kind == RoadNet.TEST || skip.contains(r.label) || r.maxX < c.x0 - reach || r.minX > c.x1 + reach || r.maxZ < c.z0 - reach || r.minZ > c.z1 + reach) continue;
            for (int i = 0; i < r.x.length; i++) road.accept(new double[]{r.x[i], r.z[i]}, (int) Math.round(r.y[i] * 2));
        }
        for (Road r : fresh) for (int i = 0; i + 1 < r.pts.size(); i++) {
            int[] a = r.pts.get(i), b = r.pts.get(i + 1);
            int n = Math.max(1, (int) (Math.hypot(b[0] - a[0], b[1] - a[1]) / STEP));
            for (int k = 0; k <= n; k++) road.accept(new double[]{a[0] + (b[0] - a[0]) * (double) k / n, a[1] + (b[1] - a[1]) * (double) k / n}, a[2] + (b[2] - a[2]) * k / n);
        }
        if (p.target == null) { p.fail("no built road lies within " + reach + " blocks."); return p; }
        int tx = p.target[0], tz = p.target[1];
        // the entrance: the edge point facing the road, away from the corners
        int ex = Math.max(c.x0 + 6, Math.min(c.x1 - 6, tx)), ez = Math.max(c.z0 + 6, Math.min(c.z1 - 6, tz));
        int outX = tx < c.x0 ? c.x0 - tx : tx - c.x1, outZ = tz < c.z0 ? c.z0 - tz : tz - c.z1;
        if (outX >= outZ) ex = tx < mx ? c.x0 : c.x1;
        else ez = tz < mz ? c.z0 : c.z1;
        if (!avoid.isEmpty() && !clear(avoid, c, ex, ez)) {
            double best = Double.MAX_VALUE;
            int fx = ex, fz = ez;
            for (int k = 6; k <= Math.max(c.x1 - c.x0, c.z1 - c.z0) - 6; k++) for (int side = 0; side < 4; side++) {
                int x = side == 0 ? c.x0 : side == 1 ? c.x1 : c.x0 + k, z = side == 2 ? c.z0 : side == 3 ? c.z1 : c.z0 + k;
                if (x > c.x1 || z > c.z1 || side < 2 && z > c.z1 - 6 || side > 1 && x > c.x1 - 6 || !clear(avoid, c, x, z)) continue;
                double far = Math.hypot(x - fx, z - fz);
                if (far < best) { best = far; ex = x; ez = z; }
            }
            if (best == Double.MAX_VALUE) { p.fail("no side of the plot is left for a way in."); return p; }
        }
        p.entrance = new int[]{ex, ez};
        p.shut.addAll(closed);
        for (Area a : closed) p.blocked.add(new int[]{a.x0() - p.half - 1, a.z0() - p.half - 1, a.x1() + p.half + 1, a.z1() + p.half + 1});
        // round: the plot itself, every other lot and deed, oil plots, mines, airports
        p.blocked.add(new int[]{c.x0, c.z0, c.x1, c.z1});
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (var list : List.of(pd.lots.values(), pd.deeds, pd.exts))
            for (Claim o : list) if (o.id != c.id || o.kind != c.kind) keepOff(p, c, o.x0, o.z0, o.x1, o.z1);
        keepOffPlaces(p, c);
        p.keepPads(lv.getServer());
        p.minI = Math.floorDiv(Math.min(ex, tx) - MARGIN, STEP); p.maxI = Math.floorDiv(Math.max(ex, tx) + MARGIN, STEP);
        p.minJ = Math.floorDiv(Math.min(ez, tz) - MARGIN, STEP); p.maxJ = Math.floorDiv(Math.max(ez, tz) + MARGIN, STEP);
        // first step out of the plot
        int sx = ex + (ex == c.x0 ? -STEP : ex == c.x1 ? STEP : 0), sz = ez + (ez == c.z0 ? -STEP : ez == c.z1 ? STEP : 0);
        int i = Math.floorDiv(sx, STEP), j = Math.floorDiv(sz, STEP);
        p.best.put(Plan.cell(i, j), 0.0);
        p.open.add(new Plan.Node(i, j, 0, 0));
        return p;
    }

    private static boolean clear(List<Area> avoid, Claim c, int x, int z) {
        int ix = x == c.x0 ? x + 3 : x == c.x1 ? x - 3 : x, iz = z == c.z0 ? z + 3 : z == c.z1 ? z - 3 : z;
        Area at = new Area(Math.min(x, ix), Math.min(z, iz), Math.max(x, ix), Math.max(z, iz)).grow(HALF + 1);
        return avoid.stream().noneMatch(at::intersects);
    }

    /** Oil plots, mines, planned and reserved ground, and the three places nothing ever touches. */
    private static void keepOffPlaces(Plan p, Claim c) {
        for (var o : net.indcomplex.oil.site.OilPlots.all()) keepOff(p, c, o.box().x0(), o.box().z0(), o.box().x1(), o.box().z1());
        for (int[] o : net.indcomplex.mining.MineSites.plannedFootprints()) keepOff(p, c, o[0], o[1], o[2], o[3]);
        for (BoundingBox o : net.indcomplex.core.Planned.land()) keepOff(p, c, o.minX(), o.minZ(), o.maxX(), o.maxZ());
        for (BoundingBox o : Hooks.reservedAreas) keepOff(p, c, o.minX(), o.minZ(), o.maxX(), o.maxZ());
        p.blocked.add(new int[]{95 - p.half, -34 - p.half, 128 + p.half, -5 + p.half});
        p.blocked.add(new int[]{356 - p.half, -475 - p.half, 388 + p.half, -446 + p.half});
        p.blocked.add(new int[]{401 - p.half, -246 - p.half, 444 + p.half, -203 + p.half});
    }

    /** A box the road keeps off by its own half width; one that holds the plot itself (an estate, a park) does not count. */
    private static void keepOff(Plan p, Claim own, int x0, int z0, int x1, int z1) {
        if (x0 <= own.x0 && z0 <= own.z0 && x1 >= own.x1 && z1 >= own.z1) return;
        p.blocked.add(new int[]{x0 - p.half - 1, z0 - p.half - 1, x1 + p.half + 1, z1 + p.half + 1});
    }

    // ------------------------------------------------------------------ laying
    static Set<Long> chunks(Road r) {
        Set<Long> out = new LinkedHashSet<>();
        int wide = r.half + (r.claims.length > 0 ? SHOULDER : 0);
        for (int i = 0; i + 1 < r.pts.size(); i++) {
            int[] a = r.pts.get(i), b = r.pts.get(i + 1);
            for (int cx = (Math.min(a[0], b[0]) - wide) >> 4; cx <= (Math.max(a[0], b[0]) + wide) >> 4; cx++)
                for (int cz = (Math.min(a[1], b[1]) - wide) >> 4; cz <= (Math.max(a[1], b[1]) + wide) >> 4; cz++) out.add(ChunkPos.asLong(cx, cz));
        }
        return out;
    }

    static void build(ServerLevel lv, long deadline) {
        Data d = Data.get(lv.getServer());
        if (curKeep != null) {
            Road r = d.roads.get(curKey);
            if (r != null && ChunkGate.hasChunk(lv, ChunkPos.getX(curChunk), ChunkPos.getZ(curChunk))) columns(lv, d, r, deadline);
            else curKeep = null;
            return;
        }
        if (DriveMove.liftNext(lv, d)) return;
        for (var e : d.roads.entrySet()) {
            Road r = e.getValue();
            if (r.state != BUILDING || !Lanes.on(e.getKey().startsWith("drive:") ? "siteworks" : "landall")) continue;
            for (long k : chunks(r)) {
                int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
                if (r.done.contains(k) || later.contains(e.getKey() + "@" + k) || !ChunkGate.hasChunk(lv, cx, cz) || DriveMove.lifting(d, k)) continue;
                curKey = e.getKey(); curChunk = k; curCol = curLeft = 0;
                curKeep = PlayerThings.find(lv, new BoundingBox(cx << 4, lv.getMinBuildHeight(), cz << 4, (cx << 4) + 15, lv.getMaxBuildHeight() - 1, (cz << 4) + 15));
                if (curKey.startsWith("claim:")) curKeep.allow(Integer.parseInt(curKey.substring(6)));
                for (int id : r.claims) curKeep.allow(id);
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
        double near = r.half + 0.5, along = 0, run = 0;
        int lev = 0;
        for (int i = 0; i + 1 < r.pts.size(); i++) {
            int[] a = r.pts.get(i), b = r.pts.get(i + 1);
            double vx = b[0] - a[0], vz = b[1] - a[1], len = Math.hypot(vx, vz);
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * vx + (z - a[1]) * vz) / (len * len)));
            double dist = Math.hypot(x - a[0] - vx * t, z - a[1] - vz * t);
            if (dist < near) { near = dist; along = run + len * t; lev = (int) Math.round(a[2] + (b[2] - a[2]) * t); }
            run += len;
        }
        boolean drive = r.claims.length > 0;
        if (PlotLand.never(x, z) || LivingRoads.covers(x, z) || net.indcomplex.ship.heli.PadBuy.keep(lv.getServer(), x, z)) return null;
        if (near > r.half + 0.4) {
            if (drive && near <= r.half + 0.4 + SHOULDER) shoulder(lv, r, r.claims, x, z, (lev & 1) != 0 ? (lev - 1) / 2 : lev / 2 - 1, (int) Math.ceil(near - r.half - 0.4));
            return null;
        }
        if (drive) {
            int surface = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, road = (lev & 1) != 0 ? (lev - 1) / 2 : lev / 2 - 1;
            var top = lv.getBlockState(new BlockPos(x, surface, z));
            // a builders' strip that sank away from the door (older buildings) is brought up under the drive
            if (paving(top) && surface < road && road - surface <= 3 && frontage(lv, x, z)) {
                if (occupied(lv, x, surface, road + 2, z)) return false;   // a car parked there, an animal
                for (int y = surface + 1; y <= road; y++) lv.setBlock(new BlockPos(x, y, z), top, 2 | 16);
                return null;
            }
            if (paving(top) || !PlayerThings.natural(top) && onOther(lv, r, x, z)) return null;
            BlockPos at = new BlockPos(x, (lev & 1) != 0 ? (lev - 1) / 2 : lev / 2 - 1, z);
            var over = lv.getBlockState(at.above());
            boolean laid = laidBlock(lv.getBlockState(at)) && (over.isAir() || over.is(net.minecraft.world.level.block.Blocks.STONE_BRICK_WALL));
            if (!laid && owners(lv, r.claims, x, z)) return false;
        }
        int y = (lev & 1) != 0 ? (lev - 1) / 2 : lev / 2 - 1;
        if (net.indcomplex.campus.Works.shoo(lv, new net.minecraft.world.phys.AABB(x, Math.min(y, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1), z, x + 1, y + 4, z + 1))
                instanceof net.minecraft.world.entity.animal.Animal) return false;
        // at the far end the road it joins is already there
        return LivingRoads.lay(lv, keep, Math.min(r.half, (int) Math.floor(near + 0.5)), along, x, z, lev) || along >= run - 10;
    }

    private static final int SHOULDER = 4;

    private static void shoulder(ServerLevel lv, Road self, int[] claims, int x, int z, int edge, int dist) {
        Claim on = null;
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (Claim c : pd.deeds) if (java.util.Arrays.stream(claims).anyMatch(id -> id == c.id) && c.contains(x, z)) on = c;
        if (on == null) return;
        if (!ChunkGate.hasChunk(lv, x >> 4, z >> 4) || PlotLand.never(x, z) || LivingRoads.covers(x, z) || paved(lv, x, z) || onRoad(lv, x, z)
                || net.indcomplex.ship.heli.PadBuy.keep(lv.getServer(), x, z)) return;
        if (self != null && covers(self, x, z, self.half + 0.4)) return;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, y = top;
        for (; y > lv.getMinBuildHeight(); y--) {
            var s = lv.getBlockState(q.set(x, y, z));
            if (!s.getFluidState().isEmpty() || s.hasBlockEntity() || s.is(net.minecraft.tags.BlockTags.LOGS)) return;
            if (!(s.isAir() || s.canBeReplaced() || s.is(net.minecraft.tags.BlockTags.FLOWERS) || s.is(net.minecraft.tags.BlockTags.LEAVES))) break;
        }
        int to = Math.max(edge - (dist - 1), Math.min(edge + dist - 1, y));
        var was = lv.getBlockState(q.set(x, y, z));
        if (Math.abs(to - y) > 6 || !PlayerThings.natural(was)) return;
        // nothing to do: leave before asking whose the column is (that asks the generator)
        if (to == y && !(was.is(net.minecraft.world.level.block.Blocks.DIRT) || was.is(net.minecraft.world.level.block.Blocks.GRAVEL)
                || was.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD))) return;
        // nobody and nothing is buried or dropped
        if (to != y && occupied(lv, x, Math.min(y, to), Math.max(y, to) + 2, z) || owners(lv, claims, x, z)) return;
        for (int at = Math.min(y, to); at <= Math.max(y, to); at++) {
            var s = lv.getBlockState(q.set(x, at, z));
            if (s.hasBlockEntity() || !PlayerThings.natural(s)) return;
        }
        if (self != null && self.cover == null) for (Claim c : pd.deeds) if (c.id == claims[0]) self.cover = net.indcomplex.campus.Works.cover(lv, c.x0, c.z0, c.x1, c.z1);
        var like = self != null && self.cover != null ? self.cover : net.indcomplex.campus.Works.cover(lv, on.x0, on.z0, on.x1, on.z1);
        for (int at = top; at > to; at--) if (!lv.getBlockState(q.set(x, at, z)).isAir()) lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        for (int at = y + 1; at < to; at++) lv.setBlock(q.set(x, at, z), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2 | 16);
        lv.setBlock(q.set(x, to, z), like, 2 | 16);
    }

    private static boolean occupied(ServerLevel lv, int x, int y0, int y1, int z) {
        return !lv.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(x, y0, z, x + 1, y1, z + 1), net.minecraft.world.entity.Entity::isAlive).isEmpty();
    }

    /** The ring round a parking yard. */
    public static void yardEdge(ServerLevel lv, int claim, Area a, int floorY) {
        for (int d = 1; d <= SHOULDER; d++)
            for (int x = a.x0() - d; x <= a.x1() + d; x++)
                for (int z = a.z0() - d; z <= a.z1() + d; z += x == a.x0() - d || x == a.x1() + d ? 1 : a.z1() - a.z0() + 2 * d)
                    shoulder(lv, null, new int[]{claim}, x, z, floorY, d);
    }

    /** The shoulders of this claim's laid drives again, after the ground beside them changed. */
    public static void tidy(ServerLevel lv, int claim) {
        for (Road r : Data.get(lv.getServer()).roads.values()) {
            if (r.state == NONE || r.state == LIFT || java.util.Arrays.stream(r.claims).noneMatch(id -> id == claim)) continue;
            for (long k : chunks(r)) {
                if (!ChunkGate.hasChunk(lv, ChunkPos.getX(k), ChunkPos.getZ(k))) continue;
                for (int i = 0; i < 256; i++) {
                    int x = (ChunkPos.getX(k) << 4) + (i >> 4), z = (ChunkPos.getZ(k) << 4) + (i & 15);
                    double[] at = nearest(r, x, z);
                    int lev = (int) at[2];
                    if (at[0] > r.half + 0.4 && at[0] <= r.half + 0.4 + SHOULDER)
                        shoulder(lv, r, r.claims, x, z, (lev & 1) != 0 ? (lev - 1) / 2 : lev / 2 - 1, (int) Math.ceil(at[0] - r.half - 0.4));
                }
            }
        }
    }

    /** {distance to the middle line, blocks along it, level in half blocks there}. */
    static double[] nearest(Road r, int x, int z) {
        double near = 1e9, along = 0, run = 0, lev = 0;
        for (int i = 0; i + 1 < r.pts.size(); i++) {
            int[] a = r.pts.get(i), b = r.pts.get(i + 1);
            double vx = b[0] - a[0], vz = b[1] - a[1], len = Math.hypot(vx, vz);
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * vx + (z - a[1]) * vz) / (len * len)));
            double dist = Math.hypot(x - a[0] - vx * t, z - a[1] - vz * t);
            if (dist < near) { near = dist; along = run + len * t; lev = Math.round(a[2] + (b[2] - a[2]) * t); }
            run += len;
        }
        return new double[]{near, along, lev};
    }

    /** "" or why this piece or one of its buildings has no road, with what to do about it. For the Site works page. */
    public static String status(MinecraftServer s, Claim on, List<ConstructData.Site> buildings) {
        Data d = Data.get(s);
        Road r = d.roads.get("claim:" + on.id);
        if (Lanes.on("landall")) {
            if (r == null) return PlotLand.never(new BoundingBox(on.x0, 0, on.z0, on.x1, 0, on.z1)) ? "No road: this land is left exactly as it is."
                    : "No plot road yet: go to this piece and it is planned in a moment.";
            if (r.state == NONE) return "No road: " + r.why + (r.why.startsWith("no built road") ? " Press Try the road again, or after a road is built nearer."
                    : " Clear the way, then press Try the road again.");
        }
        for (ConstructData.Site b : buildings) {
            Road q = d.roads.get("drive:" + b.id);
            if (q != null && q.state == NONE) return "No drive: " + q.why + " Change that, then press Try the road again.";
            if (q != null && q.stopped) return "A drive stops short: move what stands in its way, then press Try the road again.";
        }
        return "";
    }

    /** In the strip or apron of a finished building. */
    private static boolean frontage(ServerLevel lv, int x, int z) {
        for (ConstructData.Site b : ConstructData.get(lv).sites.values()) {
            if (!b.done || b.wall) continue;
            if (in(List.of(BuildPlan.strip(Estate.lot(b), b.rot), BuildPlan.apron(Estate.footprint(b), b.rot)), x, z)) return true;
        }
        return false;
    }

    private static void columns(ServerLevel lv, Data d, Road r, long deadline) {
        int cx = ChunkPos.getX(curChunk), cz = ChunkPos.getZ(curChunk);
        while (curCol < 256) {
            if (System.nanoTime() >= deadline) return;
            int x = (cx << 4) + (curCol >> 4), z = (cz << 4) + (curCol & 15);
            curCol++;
            if (Boolean.FALSE.equals(column(lv, curKeep, r, x, z))) { curLeft++; if (covers(r, x, z, 1.5)) r.cut = true; }
        }
        curKeep = null;
        if (curLeft > 0) {
            r.stopped = true;
            if (curKey.startsWith("drive:") && r.claims.length > 0) for (Claim c : wanted) if (c.id == r.claims[0])
                tell(lv.getServer(), c, "[Land] The drive stops short near " + ((cx << 4) + 8) + ", " + ((cz << 4) + 8) + ": something of yours stands there. Move it, then press Try the road again in Site works.");
            later.add(curKey + "@" + curChunk); IndComplex.LOG.info("plot roads: chunk {} {}: {} columns left, something built stands there", cx, cz, curLeft);
        }
        else r.done.add(curChunk);
        d.setDirty();
        String key = curKey;
        if (r.done.containsAll(chunks(r))) done(lv, d, key, r);
        else if (key.startsWith("drive:") && !r.cut && chunks(r).stream().allMatch(k -> r.done.contains(k) || later.contains(key + "@" + k))) join(RoadNet.get(lv), key, r);
    }

    private static void done(ServerLevel lv, Data d, String key, Road r) {
        r.state = DONE;
        d.setDirty();
        join(RoadNet.get(lv), key, r);
        IndComplex.LOG.info("plot roads: {} finished", key);
    }

    /** Trucks may use it. */
    static RoadNet.Road join(RoadNet net, String key, Road r) {
        List<double[]> l = new ArrayList<>();
        for (int[] p : r.pts) l.add(new double[]{p[0] + 0.5, p[2] / 2.0, p[1] + 0.5, 0});
        return net.put(RoadNet.STREET, "plot road " + key, r.half * 2 + 1, l);
    }

    /** /indc check siteworks: lays a planned drive at once, keeping what a real one keeps. */
    static Road trialDrive(ServerLevel lv, Plan p) {
        Road r = new Road();
        r.half = DRIVE_HALF; r.claims = p.siteClaims;
        r.pts.addAll(p.route);
        for (long k : chunks(r)) {
            int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
            PlayerThings keep = PlayerThings.find(lv, new BoundingBox(cx << 4, lv.getMinBuildHeight(), cz << 4, (cx << 4) + 15, lv.getMaxBuildHeight() - 1, (cz << 4) + 15));
            for (int id : r.claims) keep.allow(id);
            for (int i = 0; i < 256; i++) column(lv, keep, r, (cx << 4) + (i >> 4), (cz << 4) + (i & 15));
        }
        return r;
    }

    private static boolean in(List<Area> list, int x, int z) {
        for (Area a : list) if (x >= a.x0() && x <= a.x1() && z >= a.z0() && z <= a.z1()) return true;
        return false;
    }

    private static boolean paving(net.minecraft.world.level.block.state.BlockState s) {
        var b = s.getBlock();
        return b == net.minecraft.world.level.block.Blocks.GRAY_CONCRETE || b == net.minecraft.world.level.block.Blocks.LIGHT_GRAY_CONCRETE
                || b == net.minecraft.world.level.block.Blocks.WHITE_CONCRETE || b == net.minecraft.world.level.block.Blocks.YELLOW_CONCRETE;
    }

    /** Is this column paved with the builders' concrete? */
    public static boolean paved(ServerLevel lv, int x, int z) {
        return ChunkGate.hasChunk(lv, x >> 4, z >> 4) && paving(lv.getBlockState(new BlockPos(x, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z)));
    }

    /** What a plot road or drive is made of (living/road/LivingRoads). */
    public static boolean laidBlock(net.minecraft.world.level.block.state.BlockState s) {
        var b = s.getBlock();
        return b == net.minecraft.world.level.block.Blocks.ANDESITE || b == net.minecraft.world.level.block.Blocks.ANDESITE_SLAB
                || b == net.minecraft.world.level.block.Blocks.DIORITE || b == net.minecraft.world.level.block.Blocks.DIORITE_SLAB
                || b == net.minecraft.world.level.block.Blocks.SMOOTH_STONE || b == net.minecraft.world.level.block.Blocks.SMOOTH_STONE_SLAB
                || b == net.minecraft.world.level.block.Blocks.STONE_BRICKS || b == net.minecraft.world.level.block.Blocks.STONE_BRICK_SLAB;
    }

    private static int generated(ServerLevel lv, int x, int z) {
        return net.indcomplex.construct.GroundWork.gen(lv, x, z);   // 042 ground: the same, remembered
    }

    private static boolean owners(ServerLevel lv, int[] claims, int x, int z) {
        return Works.his(lv, x, z, Works.made(lv, claims, x, z, generated(lv, x, z)));
    }

    /** True where a plot road or a drive runs (a fence leaves a gateway there). */
    public static boolean onRoad(ServerLevel lv, int x, int z) {
        return onOther(lv, null, x, z);
    }

    static boolean covers(Road r, int x, int z, double width) {
        for (int i = 0; i + 1 < r.pts.size(); i++) {
            int[] a = r.pts.get(i), b = r.pts.get(i + 1);
            double vx = b[0] - a[0], vz = b[1] - a[1], len = Math.hypot(vx, vz);
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * vx + (z - a[1]) * vz) / (len * len)));
            if (Math.hypot(x - a[0] - vx * t, z - a[1] - vz * t) <= width) return true;
        }
        return false;
    }

    private static boolean onOther(ServerLevel lv, Road self, int x, int z) {
        for (Road r : Data.get(lv.getServer()).roads.values()) if (r != self && r.state != NONE && covers(r, x, z, r.half + 0.4)) return true;
        return false;
    }

    private static List<Claim> siteClaims(ServerLevel lv, Claim c) {
        EstateData.Site s = Estate.siteOf(lv, c);
        return s == null ? List.of() : Estate.claims(lv, s);
    }

    /** 042 ground: the site with every plot of the same owner (and company) that touches it, joined to it or not: a drive may use them all. */
    static List<Claim> group(ServerLevel lv, Claim c, List<Claim> owned) {
        List<Claim> out = new ArrayList<>(siteClaims(lv, c));
        if (out.isEmpty()) return out;
        for (int i = 0; i < out.size(); i++) {
            Claim a = out.get(i);
            for (Claim o : owned) if (o.kind == Claim.Kind.DEED && o.id != a.id && out.stream().noneMatch(q -> q.id == o.id) && java.util.Objects.equals(o.owner, a.owner)
                    && java.util.Objects.equals(o.biz, a.biz) && Area.of(a).grow(1).intersects(Area.of(o))) out.add(o);
        }
        return out;
    }

    static List<ConstructData.Site> finished(ServerLevel lv, List<Claim> land) {
        Map<Integer, ConstructData.Site> out = new LinkedHashMap<>();
        for (Claim c : land) for (ConstructData.Site b : finished(lv, c)) out.put(b.id, b);
        return new ArrayList<>(out.values());
    }

    /** 042 ground: the ground at this building was cleaned up: a drive that found no way is looked for once more. */
    public static void again(MinecraftServer s, int building) {
        Data d = Data.get(s);
        Road r = d.roads.get("drive:" + building);
        if (r == null || r.state != NONE) return;
        d.roads.remove("drive:" + building);
        forgetLater("drive:" + building);
        d.setDirty();
    }

    private static List<ConstructData.Site> finished(ServerLevel lv, Claim c) {
        EstateData.Site s = Estate.siteOf(lv, c);
        if (s == null) return List.of();
        List<ConstructData.Site> out = new ArrayList<>(Estate.buildings(lv, s));
        out.removeIf(b -> !b.done);
        return out;
    }

    /** First run: what already stands gets no drive until the owner asks. */
    private static void seed(ServerLevel lv, Data d) {
        for (ConstructData.Site b : ConstructData.get(lv).sites.values()) if (b.done && !b.wall) d.old.add(b.id);
        d.seeded = true;
        d.setDirty();
    }

    /** One message, once, to an owner whose buildings stood before drives did. */
    private static void offer(ServerPlayer p) {
        if (!Lanes.on("siteworks")) return;
        ServerLevel ow = p.server.overworld();
        Data d = Data.get(p.server);
        if (!d.seeded) seed(ow, d);
        if (d.told.contains(p.getUUID())) return;
        for (Claim c : PlotLand.owned(p.server)) {
            if (c.kind != Claim.Kind.DEED || !p.getUUID().equals(c.owner) || waiting(p.server, finished(ow, c)) == 0) continue;
            p.sendSystemMessage(Component.literal("[Land] Drives can now be laid from your plot road to your buildings, free. Open Buy land > Your site > Site works and press Lay drives."));
            d.told.add(p.getUUID());
            d.setDirty();
            return;
        }
    }

    /** How many of these buildings still wait for the owner to ask for a drive. */
    public static int waiting(MinecraftServer s, List<ConstructData.Site> buildings) {
        Data d = Data.get(s);
        return (int) buildings.stream().filter(b -> b.done && !b.wall && d.old.contains(b.id) && !d.roads.containsKey("drive:" + b.id)).count();
    }

    /** "Lay drives": the old buildings of one site get theirs now. */
    public static void lay(MinecraftServer s, List<ConstructData.Site> buildings) {
        Data d = Data.get(s);
        for (ConstructData.Site b : buildings) { d.old.remove(b.id); forgetLater("drive:" + b.id); }
        d.setDirty();
    }

    /** Did a road or drive of this site find no way? */
    public static boolean failed(MinecraftServer s, List<Claim> claims, List<ConstructData.Site> buildings) {
        Data d = Data.get(s);
        for (Claim c : claims) { Road r = d.roads.get("claim:" + c.id); if (r != null && r.state == NONE) return true; }
        for (ConstructData.Site b : buildings) { Road r = d.roads.get("drive:" + b.id); if (r != null && (r.state == NONE || r.stopped && r.state == BUILDING)) return true; }
        for (int[] y : d.yards) {
            Road r = claims.stream().anyMatch(c -> c.id == y[0]) ? d.roads.get(yardKey(y)) : null;
            if (r != null && (r.state == NONE || r.stopped && r.state == BUILDING)) return true;
        }
        return false;
    }

    /** "Try the road again": the failed searches are forgotten, and the plot road now looks further. */
    public static void retry(MinecraftServer s, List<Claim> claims, List<ConstructData.Site> buildings) {
        Data d = Data.get(s);
        List<String> keys = new ArrayList<>();
        for (Claim c : claims) keys.add("claim:" + c.id);
        for (ConstructData.Site b : buildings) keys.add("drive:" + b.id);
        for (int[] y : d.yards) if (claims.stream().anyMatch(c -> c.id == y[0])) keys.add(yardKey(y));
        for (String key : keys) {
            Road r = d.roads.get(key);
            if (r != null && r.state == NONE) { d.roads.remove(key); far.add(key); }
            else if (r != null && r.stopped && key.startsWith("drive:")) aside(d, key);
            forgetLater(key);
        }
        d.setDirty();
    }

    /** The plot road and drives of a site, for the plan in Your site: each a list of {x, z}. */
    public static List<int[]> route(MinecraftServer s, String key) {
        Road r = Data.get(s).roads.get(key);
        return r == null || r.state == NONE ? List.of() : r.pts;
    }

    /** The ground the drives of these claims take, so a later building is placed beside them. */
    public static List<Area> driveAreas(MinecraftServer s, java.util.Collection<Integer> claims) {
        List<Area> out = new ArrayList<>();
        for (Road r : Data.get(s).roads.values()) {
            if (r.state == NONE || r.state == LIFT || java.util.Arrays.stream(r.claims).noneMatch(claims::contains)) continue;
            for (int i = 0; i + 1 < r.pts.size(); i++) {
                int[] a = r.pts.get(i), b = r.pts.get(i + 1);
                out.add(new Area(Math.min(a[0], b[0]) - r.half, Math.min(a[1], b[1]) - r.half, Math.max(a[0], b[0]) + r.half, Math.max(a[1], b[1]) + r.half));
            }
        }
        return out;
    }

    static void changed(MinecraftServer s) {
        plan = null; curKeep = null;
        publish(s);
    }

    /** The finished buildings and the roads of this land: when they change, a drive that found no way is looked for again. */
    private static int sig(Data d, List<Claim> land, List<ConstructData.Site> all) {
        int h = 1;
        for (ConstructData.Site b : all) h += b.id * 7919 + (b.x0b * 31 + b.z0b) * 17;
        for (var e : d.roads.entrySet()) {
            Road r = e.getValue();
            if (r.state == NONE || r.state == LIFT) continue;
            if (land.stream().anyMatch(c -> e.getKey().equals("claim:" + c.id) || java.util.Arrays.stream(r.claims).anyMatch(id -> id == c.id))) h += e.getKey().hashCode() * 31 + r.pts.size();
        }
        return h == 0 ? 1 : h;
    }

    static void forgetLater(String key) { later.removeIf(k -> k.equals(key) || k.startsWith(key + "@")); }

    /** A drive that is to be planned again: its paving stays on the map, and its building is free for a new one. */
    private static void aside(Data d, String key) {
        Road r = d.roads.remove(key);
        forgetLater(key);
        if (r == null || r.state == NONE) return;
        r.state = DONE;
        r.stopped = false;
        d.roads.put("was:" + key.substring(6) + ":" + r.pts.hashCode(), r);
        d.setDirty();
    }

    /** A piece of a site was sold: drives that touch it are forgotten (the paving stays with the buyer) and planned again for the rest. */
    public static void sold(MinecraftServer s, Claim piece) {
        Data d = Data.get(s);
        if (plan != null && plan.drive && java.util.Arrays.stream(plan.siteClaims).anyMatch(id -> id == piece.id)) plan = null;
        if (curKey != null && !curKey.startsWith("claim:")) curKeep = null;
        boolean any = false;
        for (String key : List.copyOf(d.roads.keySet())) {
            if (key.startsWith("claim:")) continue;
            Road r = d.roads.get(key);
            boolean touches = chunks(r).stream().anyMatch(k -> piece.x1 >= ChunkPos.getX(k) << 4 && piece.x0 <= (ChunkPos.getX(k) << 4) + 15
                    && piece.z1 >= ChunkPos.getZ(k) << 4 && piece.z0 <= (ChunkPos.getZ(k) << 4) + 15)
                    && r.pts.stream().anyMatch(p -> p[0] >= piece.x0 - r.half && p[0] <= piece.x1 + r.half && p[1] >= piece.z0 - r.half && p[1] <= piece.z1 + r.half);
            if (touches) {
                d.roads.remove(key);
                forgetLater(key);
                RoadNet.get(s.overworld()).forget("plot road " + key);
                any = true;
            } else r.claims = java.util.Arrays.stream(r.claims).filter(id -> id != piece.id).toArray();
        }
        d.setDirty();
        if (any) publish(s);
    }

    /** 042 final: finished walls on all four sides (a military base): no drive can get in, the base has its own roads and gate. Not planned, not reported. */
    private static boolean walledIn(ServerLevel lv, int x0, int z0, int x1, int z1) {
        int sides = 0;
        for (ConstructData.Site w : ConstructData.get(lv).sites.values()) {
            if (!w.wall || !w.done || w.what.equals("campus_fence") || w.x0b > x1 + 400 || w.x1b < x0 - 400 || w.z0b > z1 + 400 || w.z1b < z0 - 400) continue;
            boolean overX = w.x0b <= x1 && w.x1b >= x0, overZ = w.z0b <= z1 && w.z1b >= z0;
            if (overX && w.z1b < z0) sides |= 1; else if (overX && w.z0b > z1) sides |= 2;
            else if (overZ && w.x1b < x0) sides |= 4; else if (overZ && w.x0b > x1) sides |= 8;
        }
        return sides == 15;
    }

    /** Plans the drive of the first finished building that has none. */
    private static void startDrive(ServerLevel lv) {
        MinecraftServer s = lv.getServer();
        Data d = Data.get(s);
        if (!d.seeded) seed(lv, d);
        Set<Integer> seen = new HashSet<>();
        List<Claim> owned = plots(s);
        next:
        for (Claim c : owned) {
            if (c.kind != Claim.Kind.DEED || seen.contains(c.id)) continue;
            List<Claim> land = group(lv, c, owned);
            if (land.isEmpty()) continue;
            for (Claim x : land) seen.add(x.id);
            // not while the builders are at work on this land; the plot road comes first
            for (Claim x : land) {
                if (Campus.orderOn(s, x.kind, x.id) != null) continue next;
                if (Lanes.on("landall") && !d.roads.containsKey("claim:" + x.id) && !later.contains("claim:" + x.id)) continue next;
            }
            for (ConstructData.Site b : ConstructData.get(lv).sites.values())
                if ((!b.done || b.cleaning != 0) && !b.wall && land.stream().anyMatch(x -> b.x1b >= x.x0 && b.x0b <= x.x1 && b.z1b >= x.z0 && b.z0b <= x.z1)) continue next;
            List<ConstructData.Site> all = finished(lv, land);
            int sig = sig(d, land, all);
            for (ConstructData.Site b : all) {
                String key = "drive:" + b.id;
                if (d.old.contains(b.id) || !wanted(d, key, sig) || later.contains(key)) continue;
                if (walledIn(lv, b.x0b, b.z0b, b.x1b, b.z1b)) continue;
                if (!ChunkGate.hasChunk(lv, (b.x0b + b.x1b) >> 5, (b.z0b + b.z1b) >> 5)) continue;
                try { plan = drivePlan(lv, land, all, b); } catch (Exception ex) { later.add(key); throw ex; }
                plan.sig = sig;
                if (plan.failed) { finishPlan(s, plan); plan = null; }
                return;
            }
            for (int[] y : d.yards) {
                if (land.stream().noneMatch(x -> x.id == y[0])) continue;
                String key = yardKey(y);
                Area a = new Area(y[1], y[2], y[3], y[4]);
                if (!wanted(d, key, sig) || later.contains(key) || touches(s, land, all, a) || walledIn(lv, a.x0(), a.z0(), a.x1(), a.z1())) continue;
                if (!ChunkGate.hasChunk(lv, (a.x0() + a.x1()) >> 5, (a.z0() + a.z1()) >> 5)) continue;
                try { plan = yardPlan(lv, land, all, a, key); } catch (Exception ex) { later.add(key); throw ex; }
                plan.sig = sig;
                if (plan.failed) { finishPlan(s, plan); plan = null; }
                return;
            }
        }
    }

    private static boolean wanted(Data d, String key, int sig) {
        Road r = d.roads.get(key);
        return r == null || r.state == NONE && r.sig != sig;
    }

    static String yardKey(int[] y) { return "drive:yard" + y[0] + ":" + y[1] + ":" + y[2]; }

    private static boolean touches(MinecraftServer s, List<Claim> land, List<ConstructData.Site> all, Area yard) {
        Area a = yard.grow(2);
        if (driveAreas(s, land.stream().map(c -> c.id).toList()).stream().anyMatch(a::intersects)) return true;
        return all.stream().anyMatch(b -> BuildPlan.strip(Estate.lot(b), b.rot).intersects(a) || BuildPlan.apron(Estate.footprint(b), b.rot).intersects(a));
    }

    /** A new parking yard: remembered, so it gets a drive after the buildings have theirs. */
    public static void yardBuilt(MinecraftServer s, int claim, Area a) {
        Data d = Data.get(s);
        int[] y = {claim, a.x0(), a.z0(), a.x1(), a.z1()};
        d.yards.removeIf(q -> java.util.Arrays.equals(q, y));
        d.yards.add(y);
        d.roads.remove(yardKey(y));
        later.remove(yardKey(y));
        d.setDirty();
    }

    /** Where the drive leaves a plot with no road: {x, z}. */
    public static int[] gate(ServerLevel lv, Claim c) { return edge(lv, c); }

    /** The middle of the side facing the town, 6 in from it, and that side as a fence gate counts them (0 south, then clockwise). */
    private static int[] edge(ServerLevel lv, Claim c) {
        BlockPos town = lv.getSharedSpawnPos();
        int[] gaps = {town.getX() - c.x0, c.x1 - town.getX(), town.getZ() - c.z0, c.z1 - town.getZ()};
        int side = town.getX() < c.x0 ? 0 : town.getX() > c.x1 ? 1 : town.getZ() < c.z0 ? 2 : town.getZ() > c.z1 ? 3 : -1;
        if (side < 0) { side = 0; for (int i = 1; i < 4; i++) if (gaps[i] < gaps[side]) side = i; }
        int mx = (c.x0 + c.x1) / 2, mz = (c.z0 + c.z1) / 2;
        return switch (side) {
            case 0 -> new int[]{c.x0 + 6, mz, 1};
            case 1 -> new int[]{c.x1 - 6, mz, 3};
            case 2 -> new int[]{mx, c.z0 + 6, 2};
            default -> new int[]{mx, c.z1 - 6, 0};
        };
    }

    public static int gateSide(ServerLevel lv, Claim c) { return edge(lv, c)[2]; }

    /** From the front of the building to the plot road or a drive already planned, on the site's own land only. */
    static Plan drivePlan(ServerLevel lv, List<Claim> claims, List<ConstructData.Site> buildings, ConstructData.Site b) {
        return drivePlan(lv, claims, buildings, b, null, "", Data.get(lv.getServer()).roads, List.of());
    }

    /** The same way for a parking yard: from its side nearest to a drive or road. */
    static Plan yardPlan(ServerLevel lv, List<Claim> claims, List<ConstructData.Site> buildings, Area yard, String key) {
        ConstructData.Site at = new ConstructData.Site();
        at.x0b = yard.x0(); at.z0b = yard.z0(); at.x1b = yard.x1(); at.z1b = yard.z1();
        return drivePlan(lv, claims, buildings, at, yard, key, Data.get(lv.getServer()).roads, List.of());
    }

    /** roads: what is there to join; closed: new outlines it goes round. */
    static Plan drivePlan(ServerLevel lv, List<Claim> claims, List<ConstructData.Site> buildings, ConstructData.Site b, Area yard, String yardName, Map<String, Road> roads, List<Area> closed) {
        Plan p = new Plan();
        p.drive = true;
        p.half = DRIVE_HALF;
        p.building = b.id;
        p.yard = yardName;
        p.siteClaims = claims.stream().mapToInt(c -> c.id).toArray();
        p.at = (b.x0b + b.x1b) / 2 + ", " + (b.z0b + b.z1b) / 2;
        for (Claim c : claims) p.land.add(Area.of(c));
        // the middle of the strip in front of the building, kept on the site
        Area strip = BuildPlan.strip(Estate.lot(b), b.rot);
        int sx = (strip.x0() + strip.x1()) / 2, sz = (strip.z0() + strip.z1()) / 2;
        if (yard == null && !paving(lv.getBlockState(new BlockPos(sx, lv.getHeight(Heightmap.Types.WORLD_SURFACE, sx, sz) - 1, sz)))) {
            Area door = BuildPlan.apron(Estate.footprint(b), b.rot), f = Estate.footprint(b);
            sx = Math.max(f.x0() - DRIVE_HALF - 1, Math.min(f.x1() + DRIVE_HALF + 1, (door.x0() + door.x1()) / 2));
            sz = Math.max(f.z0() - DRIVE_HALF - 1, Math.min(f.z1() + DRIVE_HALF + 1, (door.z0() + door.z1()) / 2));
        }
        // 042 ground: at the truck doors, where the building has them in its front
        if (yard == null) {
            int side = b.rot & 3, n = 0;
            long sum = 0;
            for (int i = 0; i < b.pos.size(); i++) {
                BlockPos q = b.pos.get(i);
                if (q.getY() != b.floorY + 1 || !net.indcomplex.construct.GroundWork.truckDoor(b.state.get(i))) continue;
                int deep = side == 0 ? b.z1b - q.getZ() : side == 1 ? q.getX() - b.x0b : side == 2 ? q.getZ() - b.z0b : b.x1b - q.getX();
                if (deep > 18) continue;
                n++; sum += side == 0 || side == 2 ? q.getX() : q.getZ();
            }
            if (n > 0) { if (side == 0 || side == 2) sx = (int) (sum / n); else sz = (int) (sum / n); }
        }
        Claim home = claims.get(0);
        for (Claim c : claims) if (c.contains((b.x0b + b.x1b) / 2, (b.z0b + b.z1b) / 2)) home = c;
        p.claim = home;
        if (!in(p.land, sx, sz)) {
            sx = Math.max(home.x0 + 4, Math.min(home.x1 - 4, sx));
            sz = Math.max(home.z0 + 4, Math.min(home.z1 - 4, sz));
        }
        for (ConstructData.Site o : buildings) {
            p.paved.add(BuildPlan.strip(Estate.lot(o), o.rot));
            p.paved.add(BuildPlan.apron(Estate.footprint(o), o.rot));
        }
        for (Order o : CampusData.get(lv.getServer()).orders.values()) {
            if (claims.stream().noneMatch(o::on)) continue;
            for (Slot s : o.slots) if (s.kind.equals("road") || s.kind.equals("parking")) p.paved.add(new Area(s.x0, s.z0, s.x1, s.z1));
        }
        if (yard != null) p.paved.add(yard);
        // goals: the plot roads inside the site and the drives already there
        List<int[]> goals = new ArrayList<>();
        roads.forEach((key, r) -> {
            boolean mine = key.startsWith("claim:") ? claims.stream().anyMatch(c -> key.equals("claim:" + c.id))
                    : java.util.Arrays.stream(r.claims).anyMatch(id -> claims.stream().anyMatch(c -> c.id == id));
            if (!mine || r.state == NONE || key.equals(p.key()) || key.startsWith("was:") || key.startsWith("lift:")) return;
            for (int i = 0; i + 1 < r.pts.size(); i++) {
                int[] a = r.pts.get(i), z = r.pts.get(i + 1);
                // the road it joins is not a thing to go round
                p.paved.add(new Area(Math.min(a[0], z[0]) - r.half - 1, Math.min(a[1], z[1]) - r.half - 1, Math.max(a[0], z[0]) + r.half + 1, Math.max(a[1], z[1]) + r.half + 1));
                int n = Math.max(1, (int) (Math.hypot(z[0] - a[0], z[1] - a[1]) / STEP));
                for (int k = 0; k <= n; k++) {
                    int x = a[0] + (z[0] - a[0]) * k / n, zz = a[1] + (z[1] - a[1]) * k / n;
                    if (in(p.land, x, zz)) goals.add(new int[]{x, zz, a[2] + (z[2] - a[2]) * k / n});
                }
            }
        });
        if (goals.isEmpty()) {
            // no public road: to the edge of the plot that faces the town, where a fence has its gate
            int[] e = edge(lv, home);
            int ex = e[0], ez = e[1];
            int h = p.height(lv, ex, ez);
            if (h != Integer.MIN_VALUE) goals.add(new int[]{ex, ez, 2 * h});
        }
        if (yard != null) {
            double best = Double.MAX_VALUE;
            for (int[] g : goals) {
                int x = Math.max(yard.x0(), Math.min(yard.x1(), g[0])), z = Math.max(yard.z0(), Math.min(yard.z1(), g[1]));
                double far = Math.hypot(g[0] - x, g[1] - z);
                if (far < best) { best = far; sx = x; sz = z; }
            }
        }
        double nearest = Double.MAX_VALUE;
        for (int[] g : goals) {
            p.goals.put(Plan.cell(Math.floorDiv(g[0], STEP), Math.floorDiv(g[1], STEP)), g);
            double dist = Math.hypot(g[0] - sx, g[1] - sz);
            if (dist < nearest) { nearest = dist; p.target = new int[]{g[0], g[1]}; }
        }
        if (p.target == null) { p.fail("the ground there is not known yet."); return p; }
        p.entrance = new int[]{sx, sz};
        for (ConstructData.Site o : buildings) {
            Area f = Estate.footprint(o);
            p.feet.add(f);
            p.blocked.add(new int[]{f.x0() - p.half, f.z0() - p.half, f.x1() + p.half, f.z1() + p.half});
        }
        p.shut.addAll(closed);
        for (Area f : closed) { p.feet.add(f); p.blocked.add(new int[]{f.x0() - p.half - 1, f.z0() - p.half - 1, f.x1() + p.half + 1, f.z1() + p.half + 1}); }
        // other people's land that lies inside ours stays theirs
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (var list : List.of(pd.lots.values(), pd.deeds, pd.exts))
            for (Claim o : list) if (claims.stream().noneMatch(c -> c.id == o.id && c.kind == o.kind)) keepOff(p, home, o.x0, o.z0, o.x1, o.z1);
        keepOffPlaces(p, home);
        p.keepPads(lv.getServer());
        p.minI = p.minJ = Integer.MAX_VALUE;
        p.maxI = p.maxJ = Integer.MIN_VALUE;
        for (Area a : p.land) {
            p.minI = Math.min(p.minI, Math.floorDiv(a.x0(), STEP)); p.maxI = Math.max(p.maxI, Math.floorDiv(a.x1(), STEP));
            p.minJ = Math.min(p.minJ, Math.floorDiv(a.z0(), STEP)); p.maxJ = Math.max(p.maxJ, Math.floorDiv(a.z1(), STEP));
        }
        int i = Math.floorDiv(sx, STEP), j = Math.floorDiv(sz, STEP);
        p.best.put(Plan.cell(i, j), 0.0);
        p.open.add(new Plan.Node(i, j, 0, 0));
        return p;
    }
}
