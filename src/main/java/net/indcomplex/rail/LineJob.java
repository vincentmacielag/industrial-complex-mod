/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Planned;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/** The whole life of one new line: route search, profile, stations, permanent way, then the train. All time-sliced. */
final class LineJob {
    static final double R = 80;
    final ServerLevel lv; final RailNet net; final RailNet.Line line;
    final RailNet.Station sa, sb;
    int phase;                      // 0 plan, 1 stations+profile, 2 build, 3 done
    Planner planner; Track track; int[] gt; LineBuilder builder; StationBuilder bA, bB;
    long t0 = System.nanoTime(); long tick; int stuck;
    String failure;
    final int[] ctrlA, ctrlB;
    double wetFrac, wetRun;

    /** mapjoin: a planned line that is not (or no longer) built carries on from builtTo along the track it already has */
    static LineJob resume(ServerLevel lv, RailNet net, RailNet.Line line, RailNet.Station sa, RailNet.Station sb) {
        LineJob j = new LineJob(lv, net, line, sa, sb, true);
        if (!sa.hub && !sa.built) j.bA = new StationBuilder(lv, sa, sa.y);
        if (!sb.hub && !sb.built) j.bB = new StationBuilder(lv, sb, sb.y);
        return j;
    }
    private LineJob(ServerLevel lv, RailNet net, RailNet.Line line, RailNet.Station sa, RailNet.Station sb, boolean resume) {
        this.lv = lv; this.net = net; this.line = line; this.sa = sa; this.sb = sb; ctrlA = ctrlB = null; track = line.track; phase = 1;
    }

    LineJob(ServerLevel lv, RailNet net, RailNet.Line line, RailNet.Station sa, RailNet.Station sb) {
        this.lv = lv; this.net = net; this.line = line; this.sa = sa; this.sb = sb;
        ctrlA = new int[]{sa.x + sa.ux * 90, sa.z + sa.uz * 90}; ctrlB = new int[]{sb.x + sb.ux * 90, sb.z + sb.uz * 90};
        List<BoundingBox> avoid = new ArrayList<>(Hooks.reservedAreas);
        avoid.addAll(Planned.land());   // planned airports, hangar parks and shipyards, open or not
        for (int[] c : net.capitals) avoid.add(new BoundingBox(c[0] - 84, -64, c[1] - 84, c[0] + 84, 320, c[1] + 84));
        for (RailNet.Station s : net.stations.values()) if (s != sa && s != sb) avoid.add(new BoundingBox(s.x - 100, -64, s.z - 100, s.x + 100, 320, s.z + 100));
        // the spawn station stands already: its own pad must not block its own line
        for (RailNet.Station s : List.of(sa, sb)) if (s.hub) { BoundingBox own = new StationBuilder(lv, s, s.y).box; avoid.removeIf(b -> b.minX() == own.minX() && b.maxX() == own.maxX() && b.minZ() == own.minZ() || b.minX() - 2 <= own.minX() && b.maxX() + 2 >= own.maxX() && b.minZ() == own.minZ() && b.maxZ() == own.maxZ()); }
        List<int[]> others = new ArrayList<>();
        for (RailNet.Line l : net.lines.values()) if (l != line && l.track != null) for (int i = 0; i < l.track.n; i += 8) others.add(new int[]{(int) l.track.x[i], (int) l.track.z[i]});
        planner = new Planner(lv, ctrlA[0], ctrlA[1], ctrlB[0], ctrlB[1], avoid, others);
        if (MapRail.fixedMid != null) {
            List<double[]> r = new ArrayList<>(); r.add(new double[]{ctrlA[0], ctrlA[1]}); r.addAll(MapRail.fixedMid); r.add(new double[]{ctrlB[0], ctrlB[1]});
            planner.result = r; planner.done = true; planner.reached = true; MapRail.fixedMid = null; MapRail.fixUa = MapRail.fixUb = null;
            // there is no search to steer round kept land, so a map route that crosses it is not built
            List<double[]> way = new ArrayList<>(r); way.add(0, new double[]{sa.x, sa.z}); way.add(new double[]{sb.x, sb.z});
            for (int i = 0; i + 1 < way.size() && failure == null; i++) {
                double[] p = way.get(i), q = way.get(i + 1);
                int steps = 1 + (int) (Math.hypot(q[0] - p[0], q[1] - p[1]) / 4);
                for (int k = 0; k <= steps && failure == null; k++) {
                    int x = (int) Math.floor(p[0] + (q[0] - p[0]) * k / steps), z = (int) Math.floor(p[1] + (q[1] - p[1]) * k / steps);
                    if (Planned.onLand(new BoundingBox(x - 6, -64, z - 6, x + 6, 320, z + 6))) failure = "its map route crosses planned airport or shipyard land at " + x + "," + z + ", not built";
                }
            }
        }
    }

    /** returns true when finished (success or failure) */
    boolean tick() {
        tick++;
        if (tick % 200 == 0) IndComplex.LOG.info("[rail] line {} phase {} built {}/{} tick {}", line.id, phase, line.builtTo, track == null ? 0 : track.n, tick);
        if (phase == 0 && failure != null) return fail();
        try {
            if (phase == 0) {
                if (!planner.step(System.nanoTime() + 3_000_000L)) return false;   // the search itself has its own slices and must not be cut off mid-node
                boolean[] ok = {false};
                if (!ChunkGate.within(System.nanoTime() + 15_000_000L, () -> ok[0] = plan())) return false;
                if (!ok[0]) return failure != null && fail();
                IndComplex.LOG.info("[rail] line {} planned: {} m, min radius {}", line.id, track.n, (int) track.minRadius());
                line.track = track; line.vmax = 26; line.planned = true; line.builtTo = 0;
                sa.s = 90; sb.s = track.length() - 90;
                int ia = (int) sa.s, ib = (int) sb.s;
                if (!sa.hub) { sa.y = (int) Math.floor(track.y[ia]); bA = new StationBuilder(lv, sa, sa.y); }
                if (!sb.hub) { sb.y = (int) Math.floor(track.y[ib]); bB = new StationBuilder(lv, sb, sb.y); }
                net.setDirty();
                Rail.syncLine(lv, line);
                phase = 1;
            } else if (phase == 1) {
                boolean a = bA == null || bA.step(), b = a && (bB == null || bB.step());
                if (b && gt == null && !ChunkGate.within(System.nanoTime() + 15_000_000L, () -> gt = Profile.compute(lv, track, sa.hub ? sa.y : Integer.MIN_VALUE, sb.hub ? sb.y : Integer.MIN_VALUE))) return false;
                if (b) { builder = new LineBuilder(lv, track, line, gt, line.builtTo); phase = 2; }
            } else if (phase == 2) {
                int blocks = 0, loops = 0;
                while (!builder.finished() && blocks < 2200 && loops++ < 3) { int n = builder.step(); if (n == 0 && !builder.finished()) { stuck++; break; } blocks += n; stuck = 0; }
                if (tick % 20 == 0) Rail.syncProgress(lv, line);
                if (builder.finished()) { finish(); return true; }
            }
        } catch (Throwable e) {
            IndComplex.LOG.error("[rail] line job failed", e);
            failure = "exception " + e; return fail();
        }
        return false;
    }

    private List<double[]> poly; private boolean measured;
    /** Phase 0. True = the plan is complete; false = not yet, or (failure set) no usable route. */
    private boolean plan() {
        if (!planner.done) planner.finish();
        if (planner.failed) { failure = "no route"; return false; }
        if (poly == null) {
            List<double[]> q = new ArrayList<>();
            q.add(new double[]{sa.x + 0.5 - sa.ux * 90, sa.z + 0.5 - sa.uz * 90});
            q.add(new double[]{sa.x + 0.5, sa.z + 0.5});
            q.add(new double[]{sa.x + 0.5 + sa.ux * 90, sa.z + 0.5 + sa.uz * 90});
            List<double[]> mid = planner.result;
            for (int i = 1; i < mid.size() - 1; i++) q.add(mid.get(i));
            q.add(new double[]{sb.x + 0.5 + sb.ux * 90, sb.z + 0.5 + sb.uz * 90});
            q.add(new double[]{sb.x + 0.5, sb.z + 0.5});
            q.add(new double[]{sb.x + 0.5 - sb.ux * 90, sb.z + 0.5 - sb.uz * 90});
            poly = relax(q);
        }
        if (!measured) { planner.measure(poly); measured = true; }
        wetFrac = planner.wetFrac; wetRun = planner.wetRun;
        if (wetRun > 260 || wetFrac > 0.35) { failure = "water crossing too long (" + (int) wetRun + " m, " + (int) (wetFrac * 100) + "%)"; return false; }
        if (track == null) track = Track.fromPolyline(poly, R);
        if (gt == null) gt = Profile.compute(lv, track, sa.hub ? sa.y : Integer.MIN_VALUE, sb.hub ? sb.y : Integer.MIN_VALUE);
        return true;
    }

    /** drop corners that cannot take a gentle curve (short legs) so every curve is at least ~50 m radius */
    static List<double[]> relax(List<double[]> in) {
        List<double[]> p = new ArrayList<>(in);
        for (int guard = 0; guard < 80; guard++) {
            int m = p.size(); int worst = -1; double wr = 1e9;
            for (int k = 2; k <= m - 3; k++) {
                double[] a = p.get(k - 1), b = p.get(k), c = p.get(k + 1);
                double l0 = Math.hypot(b[0] - a[0], b[1] - a[1]), l1 = Math.hypot(c[0] - b[0], c[1] - b[1]);
                double dot = ((b[0] - a[0]) * (c[0] - b[0]) + (b[1] - a[1]) * (c[1] - b[1])) / Math.max(1e-9, l0 * l1);
                double th = Math.acos(Math.max(-1, Math.min(1, dot)));
                if (th < Math.toRadians(0.4)) continue;
                double tmax = Math.min(l0 * 0.5, l1 * 0.5);
                double r = Math.min(80, tmax / Math.tan(th / 2));
                if (r < wr) { wr = r; worst = k; }
            }
            if (worst < 0 || wr >= 50) break;
            int rem = worst;
            if (rem < 3) rem = 3;
            if (rem > m - 4) rem = m - 4;
            if (rem < 3 || rem > m - 4) break;
            p.remove(rem);
        }
        return p;
    }

    private boolean fail() {
        IndComplex.LOG.warn("[rail] line {} failed: {}", line.name, failure);
        line.planned = false; line.track = null; net.lines.remove(line.id); for (RailNet.Station s : List.of(sa, sb)) if (s.hub) s.line = -1; else net.stations.remove(s.id);
        net.setDirty();
        return true;
    }

    private void finish() {
        line.built = true; line.builtTo = track.n;
        net.setDirty();
        Rail.syncProgress(lv, line);
        if (net.trains.values().stream().noneMatch(r -> r.line == line.id)) TrainManager.createTrain(lv, net, line);
        long secs = (System.nanoTime() - t0) / 1_000_000_000L;
        IndComplex.LOG.info("[rail] line '{}' built: {} m, min radius {} m, wet {}%, {} crossings, {} s wall, {} ticks", line.name, track.n, (int) track.minRadius(), (int) (wetFrac * 100), line.crossings.size(), secs, tick);
        for (RailNet.Station s : List.of(sa, sb)) if (s.hub) {
            RailNet.Station far = s == sa ? sb : sa;
            lv.getServer().getPlayerList().broadcastSystemMessage(Component.literal("The first train runs: Spawn Town - " + far.name + ". The station is at the south end of the main street. Buy a ticket at the desk inside.").withStyle(ChatFormatting.GOLD), false);
        }
        Hooks.postNews.post(lv, "rail", Component.literal("New rail link opens: " + line.name + " (" + track.n / 1000.0 + " km)"), new BlockPos(sa.x, sa.y, sa.z));
    }
}
