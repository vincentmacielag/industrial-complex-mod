/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.indcomplex.aviation.Ap;
import net.indcomplex.aviation.Airports;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Slot;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.MapSites;
import net.indcomplex.living.road.LivingRoads;
import net.indcomplex.traffic.RoadNet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

public final class MapRoads {
    private MapRoads() {}

    /** Each road is {kind (MapPaint.HIGHWAY/ROAD/STREET), x, z, x, z, ...}. */
    public interface Source { void roads(MinecraftServer server, Consumer<int[]> out); }

    private static final List<Source> SOURCES = new ArrayList<>();
    public static void add(Source s) { SOURCES.add(s); }

    private static List<int[]> cache;
    private static MinecraftServer of;
    private static int version, at;

    public static synchronized List<int[]> roads(MinecraftServer sv) {
        if (cache != null && of == sv && sv.getTickCount() - at < 200) return cache;
        List<int[]> out = new ArrayList<>();
        try { if (Lanes.on("maptrue")) built(sv, out); else plan(out); }
        catch (Exception ex) { net.indcomplex.IndComplex.LOG.error("map roads", ex); }
        int h = 1;
        for (int[] r : out) h = 31 * h + Arrays.hashCode(r);
        version = h == 0 ? 1 : h; cache = out; of = sv; at = sv.getTickCount();
        return out;
    }

    private static void plan(List<int[]> out) {
        for (NationMap.Line l : NationMap.get().roads) out.add(line(MapPaint.ROAD, Arrays.asList(l.pts())));
    }

    private static void built(MinecraftServer sv, List<int[]> out) {
        var ow = sv.overworld();
        if (NationMap.mapMode) for (NationMap.Line l : LivingRoads.lines())
            out.add(line(LivingRoads.highway(l.id()) ? MapPaint.HIGHWAY : MapPaint.ROAD, Arrays.asList(l.pts())));
        RoadNet net = RoadNet.get(ow);
        for (RoadNet.Road r : net.roads) {
            if (r.kind == RoadNet.TEST) continue;
            List<int[]> pts = new ArrayList<>(r.x.length);
            for (int i = 0; i < r.x.length; i++) pts.add(new int[]{(int) r.x[i], (int) r.z[i]});
            out.add(line(r.kind == RoadNet.STREET ? MapPaint.STREET : MapPaint.ROAD, thin(pts, 5)));
        }
        // built before the road net recorded them
        if (NationMap.mapMode) for (List<int[]> pts : MapSites.builtRoads(ow)) {
            if (!recorded(net, pts)) out.add(line(MapPaint.ROAD, pts));
        }
        for (Ap a : Airports.all()) {
            if (a.link == null || a.link.length < 2 || !Airports.complete(sv, a)) continue;
            List<int[]> pts = new ArrayList<>();
            for (int[] p : a.link) pts.add(new int[]{p[0], p[1]});
            out.add(line(MapPaint.STREET, thin(pts, 5)));
        }
        for (Order o : CampusData.get(sv).orders.values()) for (Slot s : o.slots) {
            if (!s.kind.equals("road") || s.state != Slot.State.DONE) continue;
            boolean wide = s.x1 - s.x0 >= s.z1 - s.z0;
            int cx = (s.x0 + s.x1) / 2, cz = (s.z0 + s.z1) / 2;
            out.add(new int[]{MapPaint.STREET, wide ? s.x0 : cx, wide ? cz : s.z0, wide ? s.x1 : cx, wide ? cz : s.z1});
        }
        for (Source s : SOURCES) s.roads(sv, out::add);
    }

    /** Does the road net hold the whole of this road? One that only crosses or meets another road is still drawn. */
    private static boolean recorded(RoadNet net, List<int[]> pts) {
        for (int i = 0; i + 1 < pts.size(); i++) {
            int[] a = pts.get(i), b = pts.get(i + 1);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            for (double d = 0; d <= len; d += 32) {
                double t = len == 0 ? 0 : d / len;
                if (net.nearest((int) (a[0] + (b[0] - a[0]) * t), (int) (a[1] + (b[1] - a[1]) * t), 24) == null) return false;
            }
        }
        return true;
    }

    private static int[] line(int kind, List<int[]> pts) {
        int[] r = new int[1 + pts.size() * 2];
        r[0] = kind;
        for (int i = 0; i < pts.size(); i++) { r[1 + i * 2] = pts.get(i)[0]; r[2 + i * 2] = pts.get(i)[1]; }
        return r;
    }

    /** Drops points that lie within tol blocks of the straight line past them. */
    private static List<int[]> thin(List<int[]> p, double tol) {
        if (p.size() < 3) return p;
        int[] a = p.get(0), b = p.get(p.size() - 1);
        double vx = b[0] - a[0], vz = b[1] - a[1], len = vx * vx + vz * vz, worst = 0;
        int k = 0;
        for (int i = 1; i < p.size() - 1; i++) {
            int[] q = p.get(i);
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((q[0] - a[0]) * vx + (q[1] - a[1]) * vz) / len));
            double d = Math.hypot(a[0] + t * vx - q[0], a[1] + t * vz - q[1]);
            if (d > worst) { worst = d; k = i; }
        }
        if (worst <= tol) return List.of(a, b);
        List<int[]> out = new ArrayList<>(thin(p.subList(0, k + 1), tol));
        out.remove(out.size() - 1);
        out.addAll(thin(p.subList(k, p.size()), tol));
        return out;
    }

    /** Adds the roads to an answer when the player's copy (version "have") is old. */
    static void write(MinecraftServer sv, int have, CompoundTag out) {
        List<int[]> roads = roads(sv);
        if (have == version) return;
        ListTag l = new ListTag();
        for (int[] r : roads) l.add(new IntArrayTag(r));
        out.put("roads", l);
        out.putInt("rv", version);
    }
}
