/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.land;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.landsale.Area;
import net.indcomplex.estate.Estate;
import net.indcomplex.living.road.LivingRoads;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.traffic.RoadNet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class DriveMove {
    private DriveMove() {}

    /** The waiting and worked-out moves, one for each player and spot. */
    private static final Map<List<Object>, Move> MOVES = new LinkedHashMap<>();
    private static final int BELOW = 16;
    /** the check only: as before this was there */
    static boolean off;

    static void forget() { MOVES.clear(); }

    /** The move these outlines need, or null when no road of the mod lies on them. Not worked out yet unless {@link Move#ready}. */
    public static Move find(ServerLevel lv, UUID who, List<Area> boxes) {
        if (off || boxes.isEmpty() || !Lanes.on("landall") && !Lanes.on("siteworks")) return null;
        List<Object> spot = List.of(who, List.copyOf(boxes));
        Move was = MOVES.get(spot);
        if (was != null && was.lv == lv && was.fresh()) return was;
        Area b = boxes.get(0);
        Claim c = PropertyData.get(lv).claimAt((b.x0() + b.x1()) / 2, (b.z0() + b.z1()) / 2);
        if (c == null || c.owner == null) return null;
        Move m = new Move(lv, who, c, boxes);
        if (m.hit.isEmpty()) return null;
        // an order that waits for its route is never dropped for another one
        MOVES.values().removeIf(o -> o.then == null && !o.fresh());
        if (was != null) m.then = was.then;
        MOVES.put(spot, m);
        return m;
    }

    /** A little work on the moves somebody waits for. True while there is some. */
    static boolean tick(long deadline) {
        for (Move m : List.copyOf(MOVES.values())) {
            if (m.then == null) continue;
            // the ground changed since (another building went in): the order looks again by itself
            if (!m.fresh() || m.step(deadline)) { Runnable go = m.then; m.then = null; go.run(); }
            return true;
        }
        return false;
    }

    public static final class Move {
        private final ServerLevel lv;
        private final UUID who;
        private final List<Area> boxes;
        private final List<Claim> land;
        private final List<ConstructData.Site> all;
        private final Map<String, PlotRoads.Road> hit = new LinkedHashMap<>(), old = new LinkedHashMap<>(), now = new LinkedHashMap<>();
        private final Map<String, String> lost = new LinkedHashMap<>();
        private final Map<String, PlotRoads.Road> loose = new LinkedHashMap<>();   // other roads that end on a piece that goes, or on one of these
        private final List<Area> shut = new ArrayList<>();   // the outlines, and buildings that are still being built
        private final int stood;
        private final Set<String> stub = new HashSet<>();   // plot roads of which only the piece inside the plot is in the way
        private List<String> queue = new ArrayList<>(), again = new ArrayList<>();
        private int laid = -1;
        private String key;
        private PlotRoads.Plan plan;
        private final long made = System.currentTimeMillis();
        /** what goes on when the routes are known */
        public Runnable then;
        public boolean ready;
        public boolean told;
        /** "" or why the order cannot go on */
        public String no = "";

        private Move(ServerLevel lv, UUID who, Claim c, List<Area> boxes) {
            this.lv = lv; this.who = who; this.boxes = List.copyOf(boxes);
            Map<Integer, Claim> own = new LinkedHashMap<>();
            for (Claim o : PlotRoads.plots(lv.getServer())) own.put(o.id, o);
            Set<Integer> served = new HashSet<>();
            PlotRoads.Data.get(lv.getServer()).roads.forEach((k, r) -> {
                if (k.startsWith("claim:")) served.add(Integer.parseInt(k.substring(6)));
                for (int id : r.claims) served.add(id);
            });
            for (Claim o : PropertyData.get(lv).deeds) if (served.contains(o.id)) own.putIfAbsent(o.id, o);
            List<Claim> g = PlotRoads.group(lv, c, List.copyOf(own.values()));
            land = g.isEmpty() ? List.of(c) : g;
            all = PlotRoads.finished(lv, land);
            shut.addAll(boxes);
            for (ConstructData.Site b : ConstructData.get(lv).sites.values()) if (!b.done && !b.wall && here(b) && boxes.stream().noneMatch(Estate.footprint(b)::intersects)) shut.add(Estate.footprint(b));
            stood = standing();
            PlotRoads.Data d = PlotRoads.Data.get(lv.getServer());
            d.roads.forEach((k, r) -> { if (r.state != PlotRoads.NONE && r.state != PlotRoads.LIFT && his(k, r) && in(r, 0)) hit.put(k, r); });
            for (String k : hit.keySet()) if (!k.startsWith("was:")) {
                old.put(k, hit.get(k));
                if (k.startsWith("claim:") && !in(hit.get(k), 1)) stub.add(k);
            }
            for (boolean more = true; more; ) {
                more = false;
                for (var e : d.roads.entrySet()) {
                    PlotRoads.Road r = e.getValue();
                    if (old.containsKey(e.getKey()) || r.state == PlotRoads.NONE || r.state == PlotRoads.LIFT || !his(e.getKey(), r)) continue;
                    if (e.getKey().startsWith("drive:") ? elsewhere(e.getKey()) || !ends(r, old) : !e.getKey().startsWith("claim:") || !cut(r)) continue;
                    old.put(e.getKey(), r);
                    more = true;
                }
            }
            for (boolean more = true; more; ) {
                more = false;
                for (var e : d.roads.entrySet()) {
                    PlotRoads.Road r = e.getValue();
                    if (old.containsKey(e.getKey()) || loose.containsKey(e.getKey()) || r.state == PlotRoads.NONE || r.state == PlotRoads.LIFT || !cut(r) && !ends(r, loose)) continue;
                    loose.put(e.getKey(), r);
                    more = true;
                }
            }
            for (String k : old.keySet()) if (k.startsWith("claim:")) queue.add(k);
            for (String k : old.keySet()) if (!k.startsWith("claim:")) queue.add(k);
        }

        private boolean here(ConstructData.Site b) { return land.stream().anyMatch(c -> Estate.footprint(b).intersects(Area.of(c))); }
        /** The buildings on this land now: a new one can lie on a route that was worked out before it. */
        private int standing() {
            int h = 1;
            for (ConstructData.Site b : ConstructData.get(lv).sites.values()) if (!b.wall && here(b)) h += b.id * 7919;
            return h;
        }
        /** The drive of a building that stands, but not on the land these routes are looked for on. */
        private boolean elsewhere(String k) {
            return all.stream().noneMatch(b -> k.equals("drive:" + b.id)) && ConstructData.get(lv).sites.values().stream().anyMatch(b -> k.equals("drive:" + b.id));
        }
        /** Does it end on a piece that goes? What stays outside of a plot road goes on carrying it. */
        private boolean cut(PlotRoads.Road r) {
            if (r.pts.isEmpty()) return false;
            int[] e = r.pts.get(r.pts.size() - 1);
            for (var o : old.entrySet()) {
                PlotRoads.Road t = o.getValue();
                if (t == r || t.state == PlotRoads.NONE || !PlotRoads.covers(t, e[0], e[1], t.half + 1.5)) continue;
                int[] end = t.pts.get(t.pts.size() - 1);
                if (PlotRoads.covers(r, end[0], end[1], r.half + 1.5)) continue;   // that one ends on this road, not the other way round
                if (!stub.contains(o.getKey()) || !PlotRoads.covers(tail(t), e[0], e[1], t.half + 1.5)) return true;
            }
            return false;
        }

        private boolean fresh() {
            PlotRoads.Data d = PlotRoads.Data.get(lv.getServer());
            return stood == standing() && System.currentTimeMillis() - made < 300_000 && hit.entrySet().stream().allMatch(e -> d.roads.get(e.getKey()) == e.getValue());
        }

        /** Laid for a plot of the same owner (and company) as this land. */
        private boolean his(String k, PlotRoads.Road r) {
            int[] ids = r.claims;
            if (k.startsWith("claim:")) ids = new int[]{Integer.parseInt(k.substring(6))};
            else if (k.startsWith("was:plot")) ids = new int[]{Integer.parseInt(k.substring(8, k.indexOf(':', 8)))};
            Claim c = land.get(0);
            for (int id : ids) {
                for (Claim o : land) if (o.id == id) return true;
                for (Claim o : PropertyData.get(lv).deeds) if (o.id == id && Objects.equals(o.owner, c.owner) && Objects.equals(o.biz, c.biz)) return true;
            }
            return false;
        }

        /** Does the road, from this point on, run over an outline? */
        private boolean in(PlotRoads.Road r, int from) {
            for (Area b : boxes) for (int i = from; i + 1 < r.pts.size(); i++) {
                int[] p = r.pts.get(i), q = r.pts.get(i + 1);
                int n = Math.max(1, Math.max(Math.abs(q[0] - p[0]), Math.abs(q[1] - p[1])));
                for (int k = 0; k <= n; k++) {
                    int x = p[0] + (q[0] - p[0]) * k / n, z = p[1] + (q[1] - p[1]) * k / n;
                    if (Math.hypot(Math.max(0, Math.max(b.x0() - x, x - b.x1())), Math.max(0, Math.max(b.z0() - z, z - b.z1()))) <= r.half + 0.4) return true;
                }
            }
            return false;
        }

        private static boolean ends(PlotRoads.Road r, Map<String, PlotRoads.Road> on) {
            if (r.pts.isEmpty()) return false;
            int[] e = r.pts.get(r.pts.size() - 1);
            return on.values().stream().anyMatch(o -> o != r && o.state != PlotRoads.NONE && PlotRoads.covers(o, e[0], e[1], o.half + 1.5));
        }

        private Map<String, PlotRoads.Road> view() {
            Map<String, PlotRoads.Road> m = new LinkedHashMap<>(PlotRoads.Data.get(lv.getServer()).roads);
            m.keySet().removeAll(old.keySet());
            m.putAll(now);
            return m;
        }

        private PlotRoads.Plan start(String k) {
            if (k.startsWith("claim:")) {
                int id = Integer.parseInt(k.substring(6));
                Claim c = PropertyData.get(lv).deeds.stream().filter(o -> o.id == id).findFirst().orElse(null);
                if (c == null) return null;
                List<Area> avoid = new ArrayList<>(shut);
                for (ConstructData.Site b : all) avoid.add(Estate.footprint(b));
                if (land.stream().noneMatch(o -> o.id == id)) for (ConstructData.Site b : PlotRoads.finished(lv, List.of(c))) avoid.add(Estate.footprint(b));
                Set<String> skip = new HashSet<>();
                for (String o : old.keySet()) if (!stub.contains(o)) skip.add("plot road " + o);
                // a road that has lost its own end leads nowhere
                for (String o : loose.keySet()) skip.add("plot road " + o);
                List<PlotRoads.Road> fresh = new ArrayList<>();
                now.forEach((o, r) -> { if (o.startsWith("claim:")) fresh.add(r); });
                return PlotRoads.plan(lv, c, avoid, shut, skip, fresh);
            }
            for (ConstructData.Site b : all) if (k.equals("drive:" + b.id)) return PlotRoads.drivePlan(lv, land, all, b, null, "", view(), shut);
            for (int[] y : PlotRoads.Data.get(lv.getServer()).yards) {
                Area a = new Area(y[1], y[2], y[3], y[4]);
                if (k.equals(PlotRoads.yardKey(y)) && boxes.stream().noneMatch(a::intersects)) return PlotRoads.drivePlan(lv, land, all, yard(a), a, k, view(), shut);
            }
            return null;   // its building or yard is gone
        }

        private static ConstructData.Site yard(Area a) {
            ConstructData.Site s = new ConstructData.Site();
            s.x0b = a.x0(); s.z0b = a.z0(); s.x1b = a.x1(); s.z1b = a.z1();
            return s;
        }

        /** Works until the deadline. True when all routes are known. */
        public boolean step(long deadline) {
            while (!ready) {
                if (plan == null) {
                    if (queue.isEmpty()) {
                        // one that found no way may join a route found after it
                        if (again.isEmpty() || now.size() == laid) { neighbours(); ready = true; return true; }
                        laid = now.size();
                        queue = again; again = new ArrayList<>();
                        continue;
                    }
                    if (System.nanoTime() >= deadline) return false;
                    key = queue.remove(0);
                    plan = start(key);
                    // its building still stands, but not on land that belongs together with this
                    if (plan == null && key.startsWith("drive:") && ConstructData.get(lv).sites.values().stream().anyMatch(b -> key.equals("drive:" + b.id))) lost.put(key, "It stands on another plot.");
                    if (plan == null) continue;
                }
                if (!plan.step(lv, deadline)) return false;
                PlotRoads.verify(lv, plan);
                if (plan.failed) { again.add(key); lost.put(key, plan.why); }
                else {
                    PlotRoads.Road r = new PlotRoads.Road();
                    r.state = PlotRoads.BUILDING;
                    r.pts.addAll(plan.route);
                    if (plan.drive) { r.half = PlotRoads.DRIVE_HALF; r.claims = plan.siteClaims; }
                    now.put(key, r);
                    lost.remove(key);
                }
                plan = null;
            }
            return true;
        }

        private void neighbours() {
            for (boolean more = true; more; ) {
                more = false;
                Map<String, PlotRoads.Road> left = view();
                left.keySet().removeIf(k -> k.startsWith("was:"));
                for (var e : loose.entrySet()) {
                    if (old.containsKey(e.getKey()) || e.getKey().startsWith("was:") || !his(e.getKey(), e.getValue()) || !cut(e.getValue()) || ends(e.getValue(), left)) continue;
                    old.put(e.getKey(), e.getValue());
                    lost.put(e.getKey(), "The road it joins is moved away.");
                    more = true;
                    break;
                }
            }
            Map<String, PlotRoads.Road> left = view();
            left.keySet().removeIf(k -> k.startsWith("was:"));
            for (var e : PlotRoads.Data.get(lv.getServer()).roads.entrySet()) {
                PlotRoads.Road r = e.getValue();
                if (r.state == PlotRoads.NONE || r.state == PlotRoads.LIFT || his(e.getKey(), r) || !ends(r, old)) continue;
                boolean kept = stub.stream().anyMatch(k -> { PlotRoads.Road t = tail(old.get(k)); int[] p = r.pts.get(r.pts.size() - 1); return PlotRoads.covers(t, p[0], p[1], t.half + 1.5); });
                if (!kept && !ends(r, left)) {
                    int[] p = r.pts.get(r.pts.size() - 1);
                    no = "A neighbour's road joins your drive at " + p[0] + ", " + p[1] + " and would have no way out. Pick a spot beside the drive.";
                }
            }
        }

        boolean now(String k) { return now.containsKey(k); }

        /** "" or which building would have no drive any more. */
        public String lost() {
            List<String> l = new ArrayList<>();
            String why = "";
            for (var e : lost.entrySet()) {
                if (why.isEmpty()) why = e.getValue();
                if (e.getKey().startsWith("claim:")) { Claim c = PropertyData.get(lv).deeds.stream().filter(o -> e.getKey().equals("claim:" + o.id)).findFirst().orElse(null);
                    l.add(c == null || Area.of(c).intersects(boxes.get(0)) ? "your plot (its road)" : "your other plot at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2 + " (its road)");
                    continue;
                }
                String n = "your parking yard";
                for (ConstructData.Site b : ConstructData.get(lv).sites.values()) if (e.getKey().equals("drive:" + b.id)) n = Estate.buildingName(b) + " at " + (b.x0b + b.x1b) / 2 + ", " + (b.z0b + b.z1b) / 2;
                l.add(n);
            }
            return l.isEmpty() ? "" : "A drive lies here and there is no new way for it. Without a drive would be: " + String.join(", ", l) + ". " + why;
        }

        /** Laid by the mod for one of these roads, so it is no thing in the way. */
        public boolean paving(BlockPos q, BlockState s) {
            if (!PlotRoads.laidBlock(s) && !s.is(Blocks.STONE_BRICK_WALL)) return false;
            for (PlotRoads.Road r : hit.values()) if (part(lv, r, q, s)) return true;
            return false;
        }

        /** The order has started: the way under the outlines is free now, and the new routes are laid from here on. */
        public void apply() {
            MOVES.values().remove(this);
            PlotRoads.Data d = PlotRoads.Data.get(lv.getServer());
            RoadNet net = RoadNet.get(lv);
            for (Area b : boxes) for (int x = b.x0(); x <= b.x1(); x++) for (int z = b.z0(); z <= b.z1(); z++)
                for (PlotRoads.Road r : hit.values()) lift(lv, r, x, z, true);
            int[] ids = land.stream().mapToInt(c -> c.id).toArray();
            old.forEach((k, r) -> {
                d.roads.remove(k);
                PlotRoads.forgetLater(k);
                if (stub.contains(k)) {   // outside the plot it stays, and the new entrance joins it
                    PlotRoads.Road t = tail(r);
                    String name = "was:plot" + k.substring(6) + ":" + r.pts.hashCode();
                    d.roads.put(name, t);
                    if (t.state == PlotRoads.DONE) PlotRoads.join(net, name, t);
                }
                net.forget("plot road " + k);
                PlotRoads.Road up = new PlotRoads.Road();
                up.state = PlotRoads.LIFT;
                up.pts.addAll(stub.contains(k) ? r.pts.subList(0, Math.min(2, r.pts.size())) : r.pts);
                up.half = r.half;
                up.claims = java.util.stream.IntStream.concat(Arrays.stream(ids), k.startsWith("claim:") ? java.util.stream.IntStream.of(Integer.parseInt(k.substring(6))) : Arrays.stream(r.claims)).distinct().toArray();
                d.roads.put("lift:" + k + ":" + System.nanoTime(), up);
            });
            d.roads.putAll(now);
            lost.forEach((k, why) -> {
                PlotRoads.Road r = new PlotRoads.Road();
                r.state = PlotRoads.NONE;
                r.why = why;
                if (k.startsWith("drive:")) { r.half = PlotRoads.DRIVE_HALF; r.claims = elsewhere(k) ? old.get(k).claims : ids; }
                d.roads.put(k, r);
            });
            d.yards.removeIf(y -> { Area a = new Area(y[1], y[2], y[3], y[4]); return boxes.stream().anyMatch(a::intersects); });
            d.setDirty();
            PlotRoads.changed(lv.getServer());
        }
    }

    private static PlotRoads.Road tail(PlotRoads.Road r) {
        PlotRoads.Road t = new PlotRoads.Road();
        t.state = r.state; t.half = r.half; t.claims = r.claims;
        t.pts.addAll(r.pts.subList(Math.min(1, r.pts.size()), r.pts.size()));
        t.done.addAll(r.done);
        return t;
    }

    private static int surface(double[] at) { int lev = (int) at[2]; return (lev & 1) != 0 ? (lev - 1) / 2 : lev / 2 - 1; }

    private static boolean part(ServerLevel lv, PlotRoads.Road r, BlockPos q, BlockState s) {
        double[] at = PlotRoads.nearest(r, q.getX(), q.getZ());
        if (at[0] > r.half + 0.4 || r.state != PlotRoads.DONE && !r.stopped && !r.done.contains(ChunkPos.asLong(q.getX() >> 4, q.getZ() >> 4))) return false;
        int y = surface(at), dy = q.getY() - y;
        if (dy == 0) return PlotRoads.laidBlock(s);
        if (dy == 1) return s.is(Blocks.STONE_BRICK_WALL) && PlotRoads.laidBlock(lv.getBlockState(q.below()));
        if (dy > 1 || dy < -BELOW || !PlotRoads.laidBlock(lv.getBlockState(q.atY(y))) || !lv.getBlockState(q.atY(y - 1)).is(Blocks.SMOOTH_STONE)) return false;
        if (dy == -1) return true;
        for (int k = y - 2; k >= q.getY(); k--) if (!lv.getBlockState(q.atY(k)).is(Blocks.STONE_BRICKS)) return false;
        return true;
    }

    /** Takes one column of a road up and puts the ground back. fill = a building comes here: no hollow is left where a bridge was. */
    static void lift(ServerLevel lv, PlotRoads.Road r, int x, int z, boolean fill) {
        double[] at = PlotRoads.nearest(r, x, z);
        if (at[0] > r.half + 0.4 || PlotLand.never(x, z) || LivingRoads.covers(x, z) || net.indcomplex.ship.heli.PadBuy.keep(lv.getServer(), x, z)) return;
        BlockPos q = new BlockPos(x, surface(at), z);
        BlockState s = lv.getBlockState(q), over = lv.getBlockState(q.above());
        boolean wall = over.is(Blocks.STONE_BRICK_WALL);
        // somebody put a thing on it since: the column stays
        if (!PlotRoads.laidBlock(s) || !wall && !over.isAir() && !over.canBeReplaced()) return;
        BlockState air = Blocks.AIR.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState();
        if (r.cover == null) r.cover = net.indcomplex.campus.Works.cover(lv, x - 8, z - 8, x + 8, z + 8);
        if (wall) lv.setBlock(q.above(), air, 2 | 16);
        if (lv.getBlockState(q.below()).is(Blocks.SMOOTH_STONE)) {
            boolean wet = false;
            for (Direction d : Direction.Plane.HORIZONTAL) wet |= lv.getFluidState(q.below(2).relative(d)).is(FluidTags.WATER);
            for (int k = 0; k <= BELOW; k++) {
                BlockPos v = q.below(k);
                BlockState b = lv.getBlockState(v);
                boolean ours = k == 0 || k == 1 || b.is(Blocks.STONE_BRICKS);
                if (!ours && !(fill && b.canBeReplaced())) break;
                lv.setBlock(v, fill ? k == 0 ? r.cover : dirt : wet && k > 1 && v.getY() <= ChunkGate.sea(lv) ? Blocks.WATER.defaultBlockState() : air, 2 | 16);
            }
            return;
        }
        boolean half = s.getBlock() instanceof SlabBlock;
        if (half && lv.getBlockState(q.below()).is(net.minecraft.tags.BlockTags.DIRT)) {
            lv.setBlock(q, air, 2 | 16);
            lv.setBlock(q.below(), r.cover, 2 | 16);
        } else lv.setBlock(q, r.cover, 2 | 16);
    }

    /** The rest of an old route, one loaded chunk a call. True when it did something. */
    static boolean liftNext(ServerLevel lv, PlotRoads.Data d) {
        for (var e : d.roads.entrySet()) {
            PlotRoads.Road r = e.getValue();
            if (r.state != PlotRoads.LIFT) continue;
            Set<Long> all = PlotRoads.chunks(r);
            if (r.done.containsAll(all)) { d.roads.remove(e.getKey()); d.setDirty(); return true; }
            for (long k : all) {
                int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
                if (r.done.contains(k) || !ChunkGate.hasChunk(lv, cx, cz)) continue;
                List<PlotRoads.Road> stay = new ArrayList<>();
                for (PlotRoads.Road o : d.roads.values()) if (o.state == PlotRoads.DONE || o.state == PlotRoads.BUILDING && o.done.contains(k)) stay.add(o);
                PropertyData pd = PropertyData.get(lv);
                for (int i = 0; i < 256; i++) {
                    int x = (cx << 4) + (i >> 4), z = (cz << 4) + (i & 15);
                    if (!PlotRoads.covers(r, x, z, r.half + 0.4) || stay.stream().anyMatch(o -> PlotRoads.covers(o, x, z, o.half + 0.4))) continue;
                    Claim c = pd.claimAt(x, z);
                    if (c != null && Arrays.stream(r.claims).anyMatch(id -> id == c.id)) lift(lv, r, x, z, false);
                }
                r.done.add(k);
                d.setDirty();
                return true;
            }
        }
        return false;
    }

    /** An old route in this chunk is still to be taken up: the new one waits for that. */
    static boolean lifting(PlotRoads.Data d, long chunk) {
        for (PlotRoads.Road r : d.roads.values()) if (r.state == PlotRoads.LIFT && !r.done.contains(chunk) && PlotRoads.chunks(r).contains(chunk)) return true;
        return false;
    }
}
