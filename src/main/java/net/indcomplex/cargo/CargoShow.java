/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;
import java.util.function.BiPredicate;

/** What the visuals are told. Server code may call {@link #near} itself; clients get the Show packet. */
public final class CargoShow {
    private CargoShow() {}
    public static final int MAX = 8, RANGE = 96;
    /** How long an arrival or a departure is shown. */
    private static final long MOVE = 200;
    /** Set by the visuals: is there a driveway at this Loading Bay? Default yes; "no" makes the desk say the truck is not shown. */
    public static volatile BiPredicate<net.minecraft.server.level.ServerLevel, net.minecraft.core.BlockPos> driveway = (lv, p) -> true;

    private static final Set<UUID> HAD = new HashSet<>();

    static void clear() { HAD.clear(); PARTING.clear(); PlaneShow.clear(); }
    static int colour(String account) { return 0xFF000000 | (account.hashCode() & 0x7F7F7F) + 0x404040; }

    private record Parting(String vehicle, String place, String other, long end, String crew, String account, int loads) {}
    private static final Map<Integer, Parting> PARTING = new HashMap<>();

    static void send(MinecraftServer s) {
        long time = s.overworld().getGameTime();
        PARTING.values().removeIf(x -> time - x.end >= MOVE);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            List<ShowSnapshot.Scene> l = near(p);
            boolean tell = l.isEmpty() ? HAD.remove(p.getUUID()) : true;
            if (!l.isEmpty()) HAD.add(p.getUUID());
            if (tell)
                PacketDistributor.sendToPlayer(p, new CargoNet.Show(new ShowSnapshot(s.overworld().getGameTime(), l)));
        }
    }

    public static List<ShowSnapshot.Scene> near(ServerPlayer p) {
        List<ShowSnapshot.Scene> out = new ArrayList<>();
        if (p.level() != p.server.overworld() || !net.indcomplex.core.Lanes.on("cargo")) return out;
        CargoEngine g = Cargo.engine(p.server);
        long now = g.env.now();
        Set<String> spots = new HashSet<>();
        PlaneShow.near(g, p, out);   // planes: every one at its own stand
        for (CargoData.Job j : g.data.jobs.values()) {
            if (out.size() >= MAX) break;
            String place, other, doing;
            long from = j.stepStart, till = j.stepEnd;
            CargoData.Vehicle v = g.data.vehicles.get(j.vehicle);
            if (v != null ? v.type.mode == Mode.AIR : Carrier.AIRFIRM.id.equals(j.carrier) && j.kind == JobKind.CARRIED) continue;
            boolean truck = v != null ? v.type.mode == Mode.TRUCK : Carrier.HAULIER.id.equals(j.carrier);
            switch (j.step) {
                case POSITION -> { if (j.stepEnd - now > MOVE) continue; place = j.from; other = j.to; doing = "arrive"; }
                case LOAD -> {
                    place = j.from; other = j.to; doing = "load";
                    if (truck && net.indcomplex.mining.OreApi.on() && j.ticks[Step.POSITION.ordinal()] <= 0 && now - j.stepStart < MOVE) {
                        doing = "arrive"; till = j.stepStart + MOVE;
                    }
                }
                case TRAVEL -> {
                    if (now - j.stepStart < MOVE) { place = j.from; other = j.to; doing = "leave"; }
                    else if (j.stepEnd - now < MOVE) { place = j.to; other = j.from; doing = "arrive"; }
                    else continue;
                }
                case UNLOAD, WAIT -> {
                    place = j.turned ? j.from : j.to; other = j.turned ? j.to : j.from;
                    doing = j.step == Step.WAIT ? "wait" : "unload";
                }
                default -> { continue; }
            }
            CargoData.Crew c = g.data.crew.get(j.crew);
            String what = v != null ? v.type.id : j.carrier;
            add(g, p, out, spots, j.id, what, j.step.name(), doing, place, other, from, till,
                    c == null ? "" : c.name, j.account, v != null ? v.type.loads : 8);
            if (truck && j.step == Step.UNLOAD && net.indcomplex.mining.OreApi.on())
                PARTING.put(j.id, new Parting(what, place, other, j.stepEnd, c == null ? "" : c.name, j.account, v != null ? v.type.loads : 8));
        }
        for (var e : PARTING.entrySet()) {
            if (out.size() >= MAX) break;
            Parting x = e.getValue();
            CargoData.Job j = g.data.jobs.get(e.getKey());
            if (now < x.end || now - x.end >= MOVE || (j != null && (j.step == Step.UNLOAD || j.step == Step.WAIT))) continue;
            add(g, p, out, spots, e.getKey(), x.vehicle, Step.SETTLE.name(), "leave", x.place, x.other, x.end, x.end + MOVE, x.crew, x.account, x.loads);
        }
        for (CargoData.Vehicle v : g.data.vehicles.values()) {
            if (out.size() >= MAX) break;
            if (v.type.mode == Mode.SEA && g.jobOf(v.id) == null)
                add(g, p, out, spots, 0, v.type.id, Step.WAIT.name(), "berth", v.place, "", now, now + 1200, "", v.account, 0);
        }
        return out;
    }

    private static void add(CargoEngine g, ServerPlayer p, List<ShowSnapshot.Scene> out, Set<String> spots, int job, String vehicle, String step, String doing,
                            String place, String other, long start, long end, String crew, String account, int loads) {
        Place q = Places.get(place);
        if (q == null) return;
        // a truck at an airport stands on its road side, where the airport really is in this world
        net.indcomplex.aviation.Ap field = PlaneShow.airport(place);
        BlockPos gate = field == null ? new BlockPos(q.x(), 0, q.z()) : net.indcomplex.aviation.CargoStands.roadSide(field);
        if (Math.hypot(p.getX() - gate.getX(), p.getZ() - gate.getZ()) > RANGE) return;
        Mode mode = VehicleType.of(vehicle) != null ? VehicleType.of(vehicle).mode : Carrier.of(vehicle) != null ? Carrier.of(vehicle).mode : Mode.TRUCK;
        if (!spots.add(place + "|" + mode)) return;
        BlockPos pos = q.type() == Place.Type.BAY ? Places.bayPos(place) : gate;
        int colour = colour(account);
        net.indcomplex.cargo.show.TruckPath.Path way = null;
        if (mode == Mode.TRUCK && net.indcomplex.mining.OreApi.on())
            way = net.indcomplex.cargo.show.TruckPath.build(net.indcomplex.traffic.RoadNet.get(p.server.overworld()), gate.getX(), gate.getZ(),
                    q.type() == Place.Type.BAY ? pos : null, net.indcomplex.traffic.Kinds.LEN[VehicleType.BOX_TRUCK.id.equals(vehicle)
                    ? net.indcomplex.traffic.Kinds.BOX : net.indcomplex.traffic.Kinds.SEMI]);
        out.add(way == null ? new ShowSnapshot.Scene(job, vehicle, step, doing, place, pos, other, start, end, crew, g.env.name(account), colour, loads)
                : new ShowSnapshot.Scene(job, vehicle, step, doing, place, pos, other, start, end, crew, g.env.name(account), colour, loads,
                way.in(), way.out(), way.rev(), way.outBack()));
    }
}
