/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

public final class Rail {
    /** Is this a guard of a train that is out there now? */
    public static boolean guards(java.util.UUID id) { for (var l : Ambush.GUARDS.values()) if (l.contains(id)) return true; return false; }
    private Rail() {}

    public static final DeferredHolder<EntityType<?>, EntityType<TrainEntity>> TRAIN = Reg.ENTITIES.register("train",
            () -> EntityType.Builder.<TrainEntity>of(TrainEntity::new, MobCategory.MISC).sized(1.0f, 1.0f).clientTrackingRange(12).updateInterval(1).fireImmune().build("train"));
    public static final DeferredHolder<EntityType<?>, EntityType<RailBandit>> BANDIT = Reg.ENTITIES.register("rail_bandit",
            () -> EntityType.Builder.<RailBandit>of(RailBandit::new, MobCategory.MONSTER).sized(0.6f, 1.8f).clientTrackingRange(10).build("rail_bandit"));
    public static final DeferredItem<Item> TICKET = Reg.item("rail_ticket", p -> new Item(p), new Item.Properties().stacksTo(16), Tab.ECONOMY);
    public static final DeferredHolder<SoundEvent, SoundEvent> HORN = Reg.sound("rail_horn");
    public static final DeferredHolder<SoundEvent, SoundEvent> BELL = Reg.sound("rail_bell");
    public static final DeferredHolder<SoundEvent, SoundEvent> BRAKE = Reg.sound("rail_brake");
    public static final DeferredHolder<SoundEvent, SoundEvent> CLACK = Reg.sound("rail_clack");
    public static final DeferredHolder<SoundEvent, SoundEvent> ENGINE = Reg.sound("rail_engine_loop");

    static final List<LineJob> JOBS = new ArrayList<>();
    static long autoAt = -1;
    static boolean autoEnabled = true;

    public static void init(IEventBus modBus) {
        RailBlocks.items();
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(BANDIT.get(), RailBandit.attributes().build()));
        modBus.addListener(RailPayloads::register);
        NeoForge.EVENT_BUS.addListener(Rail::onTick);
        NeoForge.EVENT_BUS.addListener(Rail::onLogin);
        NeoForge.EVENT_BUS.addListener(Rail::commands);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> {   // mapjoin: a half-built line carries on after a restart
            ServerLevel ow = e.getServer().overworld();
            if (RailNet.get(ow).lines.values().stream().anyMatch(l -> l.planned && !l.built && l.track != null)) autoAt = ow.getGameTime() + 200;
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { JOBS.clear(); TrainManager.cachedNet = null; TrainManager.forcing.clear(); Ambush.AMB.clear(); Ambush.GUARDS.clear(); autoAt = -1; });
        Hooks.settlementBuilt.add(Rail::onSettlement);
    }

    // ------------------------------------------------------------------ events
    static void onTick(ServerTickEvent.Post e) {
        var srv = e.getServer();
        ServerLevel lv = srv.overworld();
        if (lv == null) return;
        long t0 = System.nanoTime();
        TrainManager.tick(srv);
        long t1 = System.nanoTime();
        if (!JOBS.isEmpty()) {
            LineJob j = JOBS.get(0);
            if (j.tick()) JOBS.remove(0);
        } else if (autoEnabled && autoAt > 0 && lv.getGameTime() >= autoAt) {
            autoAt = lv.getGameTime() + 200;
            if (!planNext(lv)) autoAt = -1;
        }
        long t2 = System.nanoTime();
        if (t2 - t0 > 40_000_000L) IndComplex.LOG.warn("[rail] slow tick: trains {} ms, jobs {} ms", (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000);
    }

    static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        RailNet n = RailNet.get(sp.serverLevel().getServer().overworld());
        for (RailNet.Line l : n.lines.values()) if (l.track != null && l.planned) PacketDistributor.sendToPlayer(sp, lineMsg(l));
    }

    static void onSettlement(ServerLevel lv, BlockPos center, String nation, String kind, int radius) {
        if (!kind.equals("capital")) return;
        RailNet n = RailNet.get(lv.getServer().overworld());
        for (int[] c : n.capitals) if (Math.abs(c[0] - center.getX()) < 40 && Math.abs(c[1] - center.getZ()) < 40) return;
        n.capitals.add(new int[]{center.getX(), center.getZ()}); n.capitalNation.add(nation); n.setDirty();
        autoAt = lv.getGameTime() + 1200;
        IndComplex.LOG.info("[rail] capital {} registered at {} {}, network planning in 60 s", nation, center.getX(), center.getZ());
    }

    // ------------------------------------------------------------------ sync
    static RailPayloads.LineSync lineMsg(RailNet.Line l) { return new RailPayloads.LineSync(l.id, l.builtTo, l.track.x, l.track.y, l.track.z, l.track.type); }
    static void syncLine(ServerLevel lv, RailNet.Line l) { PacketDistributor.sendToAllPlayers(lineMsg(l)); }
    static void syncProgress(ServerLevel lv, RailNet.Line l) { PacketDistributor.sendToAllPlayers(new RailPayloads.Progress(l.id, l.builtTo)); }

    // ------------------------------------------------------------------ creating lines
    static int[] axis(int dx, int dz) { return Math.abs(dx) >= Math.abs(dz) ? new int[]{Integer.signum(dx), 0} : new int[]{0, Integer.signum(dz)}; }

    /** The spawn town's own station, south of the main avenue, platform and office on the town side. Built with the world, long before the first line. */
    public static void buildHub(ServerLevel lv, BlockPos at) {
        RailNet n = RailNet.get(lv.getServer().overworld());
        if (hub(n) != null) return;
        RailNet.Station s = new RailNet.Station();
        s.id = n.newId(); s.line = -1; s.hub = true; s.name = "Spawn Town"; s.nation = "spawn";
        s.x = at.getX(); s.z = at.getZ(); s.y = at.getY() + 1; s.ux = -1; s.uz = 0; s.side = 1;      // office toward -z
        StationBuilder b = new StationBuilder(lv, s, s.y);
        int m = net.indcomplex.core.Ground.MARGIN + 2;
        final int[] count = {0};
        net.indcomplex.world.SpawnRoads.poll(() -> {
            if (!net.indcomplex.core.ChunkGate.ready(lv, b.box.minX() - m, b.box.minZ() - m, b.box.maxX() + m, b.box.maxZ() + m)) return false;
            long end = System.nanoTime() + 8_000_000L;
            while (count[0] < 4000 && !b.step()) { count[0]++; if ((count[0] & 15) == 0 && System.nanoTime() > end) return false; }
            n.stations.put(s.id, s); n.setDirty();
            IndComplex.LOG.info("[rail] spawn station built at {} {} {} (finished: {})", s.x, s.y, s.z, b.done);
            return true;
        });
    }
    public static RailNet.Station hub(RailNet n) { for (RailNet.Station s : n.stations.values()) if (s.hub) return s; return null; }

    /** The spawn station's first line, before anything else: nearest capital first, leaving west or east, until one of them has a usable route. */
    private static boolean planHub(ServerLevel lv, RailNet n, RailNet.Station h) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n.capitals.size(); i++) order.add(i);
        order.sort(java.util.Comparator.comparingDouble(i -> Math.hypot(n.capitals.get(i)[0] - h.x, n.capitals.get(i)[1] - h.z)));
        for (int i : order) {
            int[] c = n.capitals.get(i); String nation = n.capitalNation.get(i);
            int first = Math.abs(c[0] - h.x) < 200 ? -1 : Integer.signum(c[0] - h.x);
            for (int dir : new int[]{first, -first}) {
                if (!n.linked.add("hub|" + nation + "|" + dir)) continue;
                n.setDirty();
                h.ux = dir; h.uz = 0; h.side = -dir;                                                 // the office stays on the town side
                int[] u = axis(h.x + dir * 300 - c[0], h.z - c[1]), sp = stationSpot(n, c, u);
                createLine(lv, h.x, h.z, sp[0], sp[1], "spawn", nation, h.name, stationName(lv, nation));
                return true;
            }
        }
        return false;
    }

    /** Terminals at (ax,az) and (bx,bz) (their platform centres); returns the new line or null. */
    static RailNet.Line createLine(ServerLevel lv, int ax, int az, int bx, int bz, String nationA, String nationB, String nameA, String nameB) {
        RailNet n = RailNet.get(lv.getServer().overworld());
        RailNet.Line line = new RailNet.Line();
        line.id = n.newId(); line.name = nameA + " - " + nameB; line.nationA = nationA; line.nationB = nationB;
        RailNet.Station hub = nationA.equals("spawn") ? hub(n) : null;
        RailNet.Station sa = hub != null ? hub : new RailNet.Station(), sb = new RailNet.Station();
        if (hub == null) sa.id = n.newId();
        sb.id = n.newId(); sa.line = sb.line = line.id; sb.endB = true;
        sa.name = nameA; sb.name = nameB; sa.nation = nationA; sb.nation = nationB;
        if (hub == null) { sa.x = ax; sa.z = az; }
        sb.x = bx; sb.z = bz;
        int[] ua = MapRail.fixUa != null ? MapRail.fixUa : axis(bx - ax, bz - az), ub = MapRail.fixUb != null ? MapRail.fixUb : axis(ax - bx, az - bz);
        if (hub == null) { sa.ux = ua[0]; sa.uz = ua[1]; }
        sb.ux = ub[0]; sb.uz = ub[1];
        line.stA = sa.id; line.stB = sb.id;
        n.lines.put(line.id, line); n.stations.put(sa.id, sa); n.stations.put(sb.id, sb); n.setDirty();
        JOBS.add(new LineJob(lv, n, line, sa, sb));
        return line;
    }

    /** minimum spanning tree over the capitals (plus the spawn town): plan the next missing link */
    static boolean planNext(ServerLevel lv) {
        RailNet n = RailNet.get(lv.getServer().overworld());
        if (!JOBS.isEmpty()) return true;
        for (RailNet.Line l : n.lines.values()) if (l.planned && !l.built && l.track != null && n.stations.get(l.stA) != null && n.stations.get(l.stB) != null) {
            JOBS.add(LineJob.resume(lv, n, l, n.stations.get(l.stA), n.stations.get(l.stB)));
            return true;
        }
        if (net.indcomplex.map.NationMap.mapMode) return MapRail.planNext(lv, n);
        RailNet.Station h = hub(n);
        if (h != null && h.line < 0 && planHub(lv, n, h)) return true;
        List<int[]> pts = new ArrayList<>(n.capitals); List<String> names = new ArrayList<>(n.capitalNation);
        BlockPos town = Hooks.townCenter.get(lv);
        if (h == null && town != null && !names.contains("spawn") && (Math.abs(town.getX()) + Math.abs(town.getZ())) < 20000) { pts.add(new int[]{town.getX(), town.getZ()}); names.add("spawn"); }
        int m = pts.size();
        if (m < 2) return false;
        int[] comp = new int[m]; for (int i = 0; i < m; i++) comp[i] = i;
        for (RailNet.Line l : n.lines.values()) {
            int a = names.indexOf(l.nationA), b = names.indexOf(l.nationB);
            if (a >= 0 && b >= 0 && comp[a] != comp[b]) { int old = comp[b], nw = comp[a]; for (int i = 0; i < m; i++) if (comp[i] == old) comp[i] = nw; }
        }
        double best = 1e18; int ba = -1, bb = -1;
        for (int i = 0; i < m; i++) for (int j = i + 1; j < m; j++) {
            if (comp[i] == comp[j]) continue;
            if (n.linked.contains(names.get(i) + "|" + names.get(j)) || n.linked.contains(names.get(j) + "|" + names.get(i))) continue;
            double d = Math.hypot(pts.get(i)[0] - pts.get(j)[0], pts.get(i)[1] - pts.get(j)[1]);
            if (d < best) { best = d; ba = i; bb = j; }
        }
        if (ba < 0) return false;
        n.linked.add(names.get(ba) + "|" + names.get(bb)); n.setDirty();
        int[] a = pts.get(ba), b = pts.get(bb);
        int[] ua = axis(b[0] - a[0], b[1] - a[1]), ub = axis(a[0] - b[0], a[1] - b[1]);
        int[] sa = stationSpot(n, a, ua), sb = stationSpot(n, b, ub);
        createLine(lv, sa[0], sa[1], sb[0], sb[1], names.get(ba), names.get(bb), stationName(lv, names.get(ba)), stationName(lv, names.get(bb)));
        return true;
    }

    static int[] stationSpot(RailNet n, int[] c, int[] u) {
        int lat = 0;
        for (RailNet.Station s : n.stations.values()) if (Math.hypot(s.x - c[0], s.z - c[1]) < 320) lat++;
        int off = new int[]{0, 56, -56, 112, -112}[Math.min(4, lat)];
        int dist = 190;
        return new int[]{c[0] + u[0] * dist + (-u[1]) * off, c[1] + u[1] * dist + u[0] * off};
    }

    static String stationName(ServerLevel lv, String nation) {
        if (nation.equals("spawn")) return "Spawn Town";
        if (nation.equals("spawn_south")) return "Spawn Town South";
        var nn = net.indcomplex.factions.Nation.ALL.get(nation);
        var site = net.indcomplex.factions.FactionData.get(lv.getServer().overworld()).capital(nation);
        String base = nn != null ? nn.name().split(" ")[0] : site != null && site.name() != null ? site.name().split(" ")[0] : nation;
        return base + " Terminal";
    }

    // ------------------------------------------------------------------ dev commands
    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("rail")
                .then(Commands.literal("line")
                        .then(Commands.argument("x1", IntegerArgumentType.integer()).then(Commands.argument("z1", IntegerArgumentType.integer())
                                .then(Commands.argument("x2", IntegerArgumentType.integer()).then(Commands.argument("z2", IntegerArgumentType.integer())
                                        .executes(c -> {
                                            ServerLevel lv = c.getSource().getServer().overworld();
                                            var l = createLine(lv, IntegerArgumentType.getInteger(c, "x1"), IntegerArgumentType.getInteger(c, "z1"), IntegerArgumentType.getInteger(c, "x2"), IntegerArgumentType.getInteger(c, "z2"), "test", "test", "Test West", "Test East");
                                            c.getSource().sendSuccess(() -> Component.literal("Line " + l.id + " queued"), false); return 1; }))))))
                .then(Commands.literal("auto").executes(c -> { autoEnabled = true; autoAt = c.getSource().getServer().overworld().getGameTime() + 20; c.getSource().sendSuccess(() -> Component.literal("network planning on"), false); return 1; }))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("tp").then(Commands.argument("line", IntegerArgumentType.integer(0)).then(Commands.argument("frac", DoubleArgumentType.doubleArg(0, 1)).executes(c -> tp(c.getSource(), IntegerArgumentType.getInteger(c, "line"), DoubleArgumentType.getDouble(c, "frac"), 0))
                        .then(Commands.argument("side", DoubleArgumentType.doubleArg(-60, 60)).executes(c -> tp(c.getSource(), IntegerArgumentType.getInteger(c, "line"), DoubleArgumentType.getDouble(c, "frac"), DoubleArgumentType.getDouble(c, "side")))))))
                .then(Commands.literal("train").then(Commands.argument("line", IntegerArgumentType.integer(0)).then(Commands.argument("frac", DoubleArgumentType.doubleArg(0, 1)).then(Commands.argument("speed", DoubleArgumentType.doubleArg(0, 40))
                        .executes(c -> setTrain(c.getSource(), IntegerArgumentType.getInteger(c, "line"), DoubleArgumentType.getDouble(c, "frac"), DoubleArgumentType.getDouble(c, "speed")))))))
                .then(Commands.literal("depart").executes(c -> { var n = RailNet.get(c.getSource().getServer().overworld()); for (var t : n.trains.values()) if (t.state == RailNet.DWELL) t.timer = 0; return 1; }))
                .then(Commands.literal("speed").then(Commands.argument("v", DoubleArgumentType.doubleArg(5, 40)).executes(c -> { var n = RailNet.get(c.getSource().getServer().overworld()); double v = DoubleArgumentType.getDouble(c, "v"); for (var l : n.lines.values()) l.vmax = v; return 1; })))
                .then(Commands.literal("ambush").executes(c -> ambush(c.getSource())))
                .then(Commands.literal("horn").executes(c -> { var n = RailNet.get(c.getSource().getServer().overworld()); for (var t : n.trains.values()) { var l = n.lines.get(t.line); if (l != null && l.track != null) TrainManager.sound(c.getSource().getServer().overworld(), l.track, t, HORN.get(), 4f, 1f); } return 1; }))
                .then(Commands.literal("clear").executes(c -> { var lv = c.getSource().getServer().overworld(); var n = RailNet.get(lv); n.lines.clear(); n.stations.clear(); n.trains.clear(); n.contracts.clear(); n.linked.clear(); n.setDirty(); JOBS.clear(); return 1; }))));
    }

    static int status(CommandSourceStack src) {
        ServerLevel lv = src.getServer().overworld(); RailNet n = RailNet.get(lv);
        src.sendSystemMessage(Component.literal("capitals " + n.capitals.size() + ", lines " + n.lines.size() + ", trains " + n.trains.size() + ", jobs " + JOBS.size() + (JOBS.isEmpty() ? "" : " (phase " + JOBS.get(0).phase + ")")));
        for (RailNet.Line l : n.lines.values()) {
            RailNet.Station a = n.stations.get(l.stA), b = n.stations.get(l.stB);
            src.sendSystemMessage(Component.literal(" line " + l.id + " '" + l.name + "' " + (l.track == null ? "no track" : (int) l.track.length() + " m, min R " + (int) l.track.minRadius() + ", built " + l.builtTo + "/" + l.track.n + (l.built ? " DONE" : "")) + " A(" + (a == null ? "?" : a.x + "," + a.z) + ") B(" + (b == null ? "?" : b.x + "," + b.z) + ") crossings " + l.crossings.size()));
        }
        for (RailNet.TrainRec t : n.trains.values()) src.sendSystemMessage(Component.literal(" train " + t.id + " line " + t.line + " state " + t.state + " s=" + (int) t.sc + " v=" + String.format("%.1f", t.v) + " dir " + t.dir + " timer " + (int) t.timer + " looted " + Integer.toBinaryString(t.looted)));
        return 1;
    }

    static int tp(CommandSourceStack src, int lineId, double frac, double side) {
        try {
            ServerPlayer p = src.getPlayerOrException();
            RailNet n = RailNet.get(src.getServer().overworld()); var l = n.lines.get(lineId);
            if (l == null && lineId <= 0) for (var x : n.lines.values()) if (x.track != null) { l = x; break; }
            if (l == null || l.track == null) { src.sendFailure(Component.literal("no such line")); return 0; }
            double[] o = new double[5]; l.track.at(frac * (l.track.n - 2), o);
            double yaw = Math.toRadians(o[3]), nx = Math.cos(yaw), nz = Math.sin(yaw);
            net.indcomplex.core.CalmTeleport.teleport(p, src.getServer().overworld(), o[0] + nx * side, o[1] + 1, o[2] + nz * side, (float) o[3], 0);
        } catch (Exception ex) { return 0; }
        return 1;
    }

    static int setTrain(CommandSourceStack src, int lineId, double frac, double speed) {
        RailNet n = RailNet.get(src.getServer().overworld()); var l = n.lines.get(lineId);
        if (l == null && lineId <= 0) for (var x : n.lines.values()) if (x.track != null) { l = x; break; }
        if (l == null || l.track == null) return 0;
        final int lid = l.id;
        for (RailNet.TrainRec t : n.trains.values()) if (t.line == lid) {
            t.sc = frac * (l.track.n - 1); t.v = speed; t.state = speed > 0 ? RailNet.RUN : RailNet.DWELL; t.timer = 60;
            if (speed > 0) { var a = n.stations.get(l.stA); var b = n.stations.get(l.stB); t.dir = t.dir == 0 ? 1 : t.dir; }
        }
        return 1;
    }

    static int ambush(CommandSourceStack src) {
        ServerLevel lv = src.getServer().overworld(); RailNet n = RailNet.get(lv);
        for (RailNet.TrainRec t : n.trains.values()) { if (t.state == RailNet.RUN || t.state == RailNet.DWELL) { Ambush.force(lv, n, t, null); src.sendSystemMessage(Component.literal("ambush ahead of train " + t.id)); return 1; } }
        return 0;
    }

    /** Footprints (the whole pad) of every station: the registered ones (built or not) and the terminals the nations map will get. Roads route around them. */
    public static java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> stationBoxes(ServerLevel lv) {
        java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> out = new ArrayList<>();
        try { for (RailNet.Station s : RailNet.get(lv.getServer().overworld()).stations.values()) out.add(new StationBuilder(lv, s, s.y).box); } catch (Exception ignored) { }
        try { out.addAll(MapRail.plannedBoxes(lv)); } catch (Exception ex) { IndComplex.LOG.warn("[rail] planned station boxes failed: {}", ex.toString()); }
        return out;
    }
    /** Ids of the built stations whose pad meets one of the tiles {x,z} (what a road laid over them wrote over). */
    public static java.util.List<Integer> stationsHit(ServerLevel lv, java.util.List<int[]> tiles) {
        java.util.List<Integer> r = new ArrayList<>();
        for (RailNet.Station s : RailNet.get(lv.getServer().overworld()).stations.values()) {
            if (!s.built) continue;
            var b = new StationBuilder(lv, s, s.y).box;
            for (int[] t : tiles) if (t[0] >= b.minX() - 2 && t[0] <= b.maxX() + 2 && t[1] >= b.minZ() - 2 && t[1] <= b.maxZ() + 2) { r.add(s.id); break; }
        }
        return r;
    }
    /** Builds a built station again (pad, platform, canopy, office) where a road cut through it. false = its chunks are not all loaded yet (nothing was touched, never force-loads). */
    public static boolean rebuildStation(ServerLevel lv, int id) {
        RailNet.Station s = RailNet.get(lv.getServer().overworld()).stations.get(id);
        if (s == null) return true;
        StationBuilder b = new StationBuilder(lv, s, s.y);
        for (int cx = (b.box.minX() - 4) >> 4; cx <= (b.box.maxX() + 4) >> 4; cx++) for (int cz = (b.box.minZ() - 4) >> 4; cz <= (b.box.maxZ() + 4) >> 4; cz++)
            if (!net.indcomplex.core.ChunkGate.hasChunk(lv, cx, cz)) return false;
        StationBuilder.repair = true;
        try { int guard = 0; while (!b.step() && guard++ < 200) { } } finally { StationBuilder.repair = false; }
        IndComplex.LOG.info("[rail] station '{}' at {} {} rebuilt over a road (finished: {})", s.name, s.x, s.z, b.done);
        return b.done;
    }
}
