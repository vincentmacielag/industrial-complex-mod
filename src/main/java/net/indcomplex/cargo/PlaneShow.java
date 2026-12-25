/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo;

import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Ap;
import net.indcomplex.aviation.CargoStands;
import net.indcomplex.cargo.show.PlaneWay;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.*;

public final class PlaneShow {
    private PlaneShow() {}
    /** Seen from this far from the middle of the airport (its runway is 320 long). */
    static final int RANGE = 260;
    static final String FIRM = "airfirm", ARRIVE = "arrive", LEAVE = "leave", LOAD = "load", UNLOAD = "unload", WAIT = "wait";

    /** key: vehicle id, or below 0 the job a plane of the firm is there for. */
    record Want(int key, int job, String vehicle, String step, String doing, String place, String other, long start, long end, String crew, String account, int loads) {
        boolean moves() { return doing.equals(ARRIVE) || doing.equals(LEAVE); }
    }
    record Seen(Want w, CargoStands.Stand stand, ShowSnapshot.Scene scene) {}

    /** Stand holders by place (0 = free), planes whose arrival or departure is left out (runway taken), and the firm's planes about to leave. */
    private static final Map<String, int[]> HOLD = new HashMap<>();
    private static final Map<String, Boolean> GO = new HashMap<>();
    private static final Map<Integer, Want> FIRMS = new HashMap<>();
    private static List<Seen> seen = List.of();
    private static long at = -1;
    private static CargoEngine of;

    /** Planes shown by "indc planeshow" only: pictures, no cargo and no pay behind them. */
    private static final List<Want> TEST = new ArrayList<>();
    public static String test(ServerLevel lv, String airport, boolean jet, String doing) {
        String place = "air:" + airport;
        if (airport(place) == null || CargoStands.of(airport(place)).isEmpty()) return "No cargo stand at " + airport;
        long now = lv.getGameTime(), t = doing.equals(ARRIVE) || doing.equals(LEAVE) ? ticks(place, doing.equals(ARRIVE), 1 << 20) : 1800;
        TEST.removeIf(w -> w.place.equals(place) && w.vehicle.equals(VehicleType.TURBOPROP.id) != jet);
        TEST.add(new Want(jet ? 900_001 : 900_002, 900_000, jet ? VehicleType.JET.id : VehicleType.TURBOPROP.id, "TEST", doing, place, place, now, now + t, "Test Pilot", "", 4));
        return doing + " for " + t / 20 + " s, stands " + CargoStands.of(airport(place)).stream().map(s -> s.at().toShortString()).toList();
    }

    static void clear() { TEST.clear(); HOLD.clear(); GO.clear(); FIRMS.clear(); seen = List.of(); at = -1; of = null; }

    /** The scenes near this player. */
    static void near(CargoEngine g, ServerPlayer p, List<ShowSnapshot.Scene> out) {
        long now = g.env.now();
        if (g != of || now < at || now - at >= 20) { seen = update(g, p.server.overworld(), now); at = now; of = g; }
        for (Seen s : seen) {
            Ap a = airport(s.w.place);
            if (a != null && Math.hypot(p.getX() - a.cx(), p.getZ() - a.cz()) <= RANGE && out.size() < CargoShow.MAX) out.add(s.scene);
        }
    }

    /** The airport where it really stands in this world (an old save can have it elsewhere than the map file), or null. */
    static Ap airport(String place) { return place.startsWith("air:") ? Airports.byId(place.substring(4)) : null; }

    private static PlaneWay way(String place) {
        Ap a = airport(place);
        List<CargoStands.Stand> l = a == null ? List.of() : CargoStands.of(a);
        return l.isEmpty() ? null : new PlaneWay(l.get(0).points());
    }
    /** Ticks shown for coming in or going out, at most half of the step it belongs to. */
    private static long ticks(String place, boolean in, long step) {
        PlaneWay w = way(place);
        return w == null ? 0 : Math.min(in ? w.arriveTicks() : w.leaveTicks(), step / 2);
    }

    /** One flight between two airports: going out at the start, nothing while it is away, coming in at the end. null = in the air. */
    private static Want flight(CargoData.Job j, int key, String what, String from, String to, String crew, int loads, long now) {
        long step = j.stepEnd - j.stepStart, out = ticks(from, false, step), in = ticks(to, true, step);
        if (now - j.stepStart < out) return new Want(key, j.id, what, j.step.name(), LEAVE, from, to, j.stepStart, j.stepStart + out, crew, j.account, loads);
        if (j.stepEnd - now <= in) return new Want(key, j.id, what, j.step.name(), ARRIVE, to, from, j.stepEnd - in, j.stepEnd, crew, j.account, loads);
        return null;
    }
    private static Want still(CargoData.Job j, int key, String what, String doing, String place, String other, String crew, int loads) {
        return new Want(key, j.id, what, j.step.name(), doing, place, other, j.stepStart, j.stepEnd, crew, j.account, loads);
    }

    /** What every plane is doing now. firms = what the firm's planes did at the last look (changed here). */
    static List<Want> wants(CargoEngine g, long now, Map<Integer, Want> firms) {
        List<Want> l = new ArrayList<>();
        Set<Integer> flying = new HashSet<>();
        Map<Integer, Want> firm = new HashMap<>();
        for (CargoData.Job j : g.data.jobs.values()) {
            CargoData.Vehicle v = g.data.vehicles.get(j.vehicle);
            if (v != null && v.type.mode == Mode.AIR) {
                flying.add(v.id);
                CargoData.Crew c = g.data.crew.get(j.crew);
                String crew = c == null ? "" : c.name, what = v.type.id;
                int n = v.type.loads;
                Want w = switch (j.step) {
                    case POSITION -> flight(j, v.id, what, v.place, j.from, crew, n, now);
                    case LOAD -> still(j, v.id, what, LOAD, j.from, j.to, crew, n);
                    case TRAVEL -> flight(j, v.id, what, j.from, j.to, crew, n, now);
                    // a trip that turned back before it had fetched anything is at the place it started from
                    case UNLOAD -> still(j, v.id, what, j.turned && !v.place.equals(j.from) ? WAIT : UNLOAD, v.place, j.turned ? j.to : j.from, crew, n);
                    case RETURN -> !j.turned ? flight(j, v.id, what, j.to, j.home, crew, n, now)
                            : j.stepEnd - j.stepStart < 2L * ticks(v.place, true, Long.MAX_VALUE) ? still(j, v.id, what, WAIT, v.place, j.to, crew, n)
                            : j.stepEnd - now <= ticks(v.place, true, Long.MAX_VALUE) ? new Want(v.id, j.id, what, j.step.name(), ARRIVE, v.place, j.to,
                                j.stepEnd - ticks(v.place, true, Long.MAX_VALUE), j.stepEnd, crew, j.account, n) : null;
                    default -> still(j, v.id, what, WAIT, v.place, "", crew, n);
                };
                if (w != null) l.add(w);
            } else if (v == null && FIRM.equals(j.carrier) && j.kind == JobKind.CARRIED) {
                Want w = switch (j.step) {
                    case LOAD -> {
                        long in = ticks(j.from, true, j.stepEnd - j.stepStart);
                        // there already when a truck brought the goods to it
                        boolean here = firms.values().stream().anyMatch(o -> o.place.equals(j.from) && !o.doing.equals(LEAVE) && !(o.key == -j.id && o.doing.equals(ARRIVE)));
                        // the doors open when it has come to a stand, not at the start of the step
                        Want was = firms.get(-j.id);
                        long stand = was == null || !was.place.equals(j.from) ? j.stepStart : was.doing.equals(ARRIVE) ? was.end : was.doing.equals(LOAD) ? was.start : j.stepStart;
                        yield now - j.stepStart < in && !here ? new Want(-j.id, j.id, FIRM, j.step.name(), ARRIVE, j.from, j.to, j.stepStart, j.stepStart + in, "", j.account, 8)
                                : new Want(-j.id, j.id, FIRM, j.step.name(), LOAD, j.from, j.to, Math.max(stand, j.stepStart), j.stepEnd, "", j.account, 8);
                    }
                    case TRAVEL -> flight(j, -j.id, FIRM, j.from, j.to, "", 8, now);
                    case UNLOAD, WAIT -> still(j, -j.id, FIRM, j.step == Step.WAIT ? WAIT : UNLOAD, j.turned ? j.from : j.to, j.turned ? j.to : j.from, "", 8);
                    default -> null;
                };
                if (w != null) firm.put(w.key, w);
            } else if (j.to.startsWith("air:") && !j.turned && (j.kind == JobKind.HAUL || FIRM.equals(j.carrier) && !j.then.isEmpty())) {
                // a truck with freight for the firm: its plane comes in just before the truck
                Want w = switch (j.step) {
                    case TRAVEL -> { long in = ticks(j.to, true, j.stepEnd - j.stepStart);
                        yield j.stepEnd - now <= in ? new Want(-j.id, 0, FIRM, "WAIT", ARRIVE, j.to, "", j.stepEnd - in, j.stepEnd, "", "", 8) : null; }
                    case UNLOAD -> new Want(-j.id, 0, FIRM, "WAIT", LOAD, j.to, "", j.stepStart, j.stepEnd, "", "", 8);
                    default -> null;
                };
                if (w != null) firm.put(w.key, w);
            }
        }
        // a plane of the firm that is done here flies off empty, unless the next load goes aboard the same one
        for (Want o : firms.values()) {
            if (firm.containsKey(o.key)) continue;
            if (o.doing.equals(LEAVE)) { if (now < o.end) firm.put(o.key, o); continue; }
            if (o.doing.equals(ARRIVE) || firm.values().stream().anyMatch(w -> w.place.equals(o.place) && w.doing.equals(LOAD) && !firms.containsKey(w.key))) continue;
            if (g.data.jobs.containsKey(-o.key) && g.data.jobs.get(-o.key).step == Step.TRAVEL) continue;   // it is on its way
            firm.put(o.key, new Want(o.key, 0, FIRM, "WAIT", LEAVE, o.place, "", now, now + ticks(o.place, false, Long.MAX_VALUE), "", "", 8));
        }
        firms.clear();
        firms.putAll(firm);
        l.addAll(firm.values());
        for (CargoData.Vehicle v : g.data.vehicles.values())
            if (v.type.mode == Mode.AIR && !flying.contains(v.id)) l.add(new Want(v.id, 0, v.type.id, "WAIT", WAIT, v.place, "", now, now + 1200, "", v.account, 0));
        return l;
    }

    /**
     * Gives each plane a stand at its airport and keeps it there. Planes at work go before idle ones, which are then in their hangar.
     * Returns the stand number by key.
     */
    static Map<Integer, Integer> stands(List<Want> wants, Map<String, int[]> hold, java.util.function.Function<String, List<CargoStands.Stand>> at) {
        Map<Integer, Integer> out = new HashMap<>();
        Map<String, List<Want>> byPlace = new LinkedHashMap<>();
        for (Want w : wants) byPlace.computeIfAbsent(w.place, k -> new ArrayList<>()).add(w);
        hold.keySet().retainAll(byPlace.keySet());
        for (var e : byPlace.entrySet()) {
            List<CargoStands.Stand> l = at.apply(e.getKey());
            int[] h = hold.computeIfAbsent(e.getKey(), k -> new int[l.size()]);
            if (h.length != l.size()) hold.put(e.getKey(), h = new int[l.size()]);
            List<Want> ws = e.getValue();
            for (int i = 0; i < h.length; i++) {
                int key = h[i];
                if (key == 0 || ws.stream().anyMatch(w -> w.key == key)) continue;
                // the firm's plane stays when the next load goes aboard it
                Want next = key > 0 ? null : ws.stream().filter(w -> w.key < 0 && w.doing.equals(LOAD) && Arrays.stream(hold.get(e.getKey())).noneMatch(k -> k == w.key)).findFirst().orElse(null);
                h[i] = next == null ? 0 : next.key;
            }
            ws.sort(Comparator.comparing((Want w) -> w.job == 0 && w.key > 0).thenComparingInt(w -> Math.abs(w.key)));
            for (Want w : ws) {
                boolean big = !w.vehicle.equals(VehicleType.TURBOPROP.id), idle = w.job == 0 && w.key > 0;
                int mine = -1;
                for (int i = 0; i < h.length; i++) if (h[i] == w.key) mine = i;
                for (int pass = 0; pass < 2 && mine < 0; pass++)
                    for (int n = 0; n < h.length && mine < 0; n++) {
                        int i = big ? n : h.length - 1 - n;   // turboprops first take the stand no jet fits on
                        if (big && !l.get(i).big()) continue;
                        int there = h[i];
                        if (there == 0 || pass == 1 && !idle && ws.stream().anyMatch(o -> o.key == there && o.job == 0 && o.key > 0)) mine = i;
                    }
                if (mine >= 0) h[mine] = w.key;
            }
            for (int i = 0; i < h.length; i++) if (h[i] != 0) out.put(h[i], i);
        }
        return out;
    }

    /** One plane on the runway at a time, and only when nothing is in the way. go remembers the answer for the whole run. */
    static Set<Integer> hidden(List<Want> wants, Map<Integer, Integer> stand, Map<String, Boolean> go, java.util.function.Predicate<Want> clear) {
        Set<Integer> out = new HashSet<>();
        Set<String> now = new HashSet<>(), taken = new HashSet<>();
        List<Want> moving = new ArrayList<>();
        for (Want w : wants) if (w.moves() && stand.containsKey(w.key)) moving.add(w);
        moving.sort(Comparator.comparingLong(Want::start).thenComparingInt(Want::key));
        for (Want w : moving) { String id = id(w); now.add(id); if (go.getOrDefault(id, false)) taken.add(w.place); }
        go.keySet().retainAll(now);
        for (Want w : moving) if (!go.computeIfAbsent(id(w), k -> clear.test(w) && taken.add(w.place))) out.add(w.key);
        return out;
    }
    private static String id(Want w) { return w.key + w.doing + w.place + w.start; }

    private static List<Seen> update(CargoEngine g, ServerLevel lv, long now) {
        List<Want> wants = new ArrayList<>(wants(g, now, FIRMS));
        TEST.removeIf(w -> w.end < now);
        wants.addAll(TEST);
        Map<String, Boolean> open = new HashMap<>();   // only airports with somebody near
        wants.removeIf(w -> !open.computeIfAbsent(w.place, k -> {
            Ap a = airport(k);
            return a != null && lv.players().stream().anyMatch(p -> Math.hypot(p.getX() - a.cx(), p.getZ() - a.cz()) <= RANGE + 60) && Airports.complete(lv.getServer(), a);
        }));
        Map<Integer, Integer> stand = stands(wants, HOLD, p -> CargoStands.of(airport(p)));
        Set<Integer> hidden = hidden(wants, stand, GO, w -> clear(lv, CargoStands.of(airport(w.place)).get(stand.get(w.key))));
        List<Seen> out = new ArrayList<>();
        for (Want w : wants) {
            Integer i = stand.get(w.key);
            if (i == null || hidden.contains(w.key)) continue;
            CargoStands.Stand s = CargoStands.of(airport(w.place)).get(i);
            // not there yet (an airport is built when somebody comes near), or something was put on the stand
            if (lv.hasChunkAt(s.at()) && lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.at().getX(), s.at().getZ()) != s.at().getY()) continue;
            if (!lv.getEntitiesOfClass(net.indcomplex.vehicles.VehicleBase.class, new AABB(s.at()).inflate(7, 4, 7)).isEmpty()) continue;   // somebody parked there
            out.add(new Seen(w, s, new ShowSnapshot.Scene(w.job, w.vehicle, w.step, w.doing, w.place, s.at(), w.other, w.start, w.end, w.crew,
                    w.account.isEmpty() || w.key < 0 ? "" : g.env.name(w.account), w.key < 0 ? 0xFF2E6E86 : CargoShow.colour(w.account), w.loads, s.points(), List.of(), -1, false)));
        }
        return out;
    }

    /** Is the way free of blocks and of vehicles somebody left there? Ground that is not loaded nobody sees. */
    static boolean clear(ServerLevel lv, CargoStands.Stand s) {
        for (double[] p : new PlaneWay(s.points()).ground()) {
            BlockPos b = BlockPos.containing(p[0], s.at().getY(), p[1]);
            if (!lv.hasChunkAt(b)) continue;
            int h = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()) - s.at().getY();
            if (h > 0 || h < -1) return false;
        }
        AABB road = new AABB(s.corner()).minmax(new AABB(s.far())).inflate(4, 6, 4);
        return lv.getEntitiesOfClass(net.indcomplex.vehicles.VehicleBase.class, road).isEmpty();
    }
}
