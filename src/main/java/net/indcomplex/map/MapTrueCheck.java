/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import net.indcomplex.core.Checks;
import net.indcomplex.living.road.LivingRoads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** maptrue: /indc check maptrue. Roads drawn against the builder's own set, places against vanilla's locate, the worst step. */
final class MapTrueCheck {
    private MapTrueCheck() {}

    static void init() {
        Checks.add("maptrue", MapTrueCheck::run);
    }

    private static void run(Checks.Report r) throws Exception {
        var sv = r.server;
        ServerLevel lv = sv.overworld();
        long r0 = System.nanoTime();
        List<int[]> roads = MapRoads.roads(sv);
        int points = 0;
        for (int[] line : roads) points += line.length / 2;
        net.indcomplex.IndComplex.LOG.info("maptrue: {} roads, {} points, made in {} ms", roads.size(), points, (System.nanoTime() - r0) / 1_000_000);
        boolean[] out = {false};
        MapPaint.roads((ax, ay, bx, by, thick, color) -> { if (Math.min(ax, bx) < -0.01 || Math.max(ax, bx) > 100.01 || Math.min(ay, by) < -0.01 || Math.max(ay, by) > 100.01) out[0] = true; },
                List.of(new int[]{MapPaint.ROAD, -500, 50, 500, 50, 50, -500}), 1, 0, 0, 0, 0, 100, 100);
        r.check("road lines are cut off at the edge of the map", !out[0], "");
        r.check("company lots read", MapPlaces.lots().size() > 10, MapPlaces.lots().size());
        r.check("rocket company sites in the launch layer", MapPlaces.lots().stream().anyMatch(MapPlaces.Lot::rockets), "");
        if (!NationMap.mapMode) { r.check("not a nations world: roads list answers", roads != null, roads.size()); r.done(); return; }
        // drawn highways against the columns the builder lays, a point every 8 blocks
        int n = 0, hit = 0;
        for (var line : LivingRoads.lines()) for (int i = 0; i + 1 < line.pts().length; i++) {
            int[] a = line.pts()[i], b = line.pts()[i + 1];
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            for (double d = 0; d < len; d += 8) { n++; if (LivingRoads.lays((int) Math.round(a[0] + (b[0] - a[0]) * d / len), (int) Math.round(a[1] + (b[1] - a[1]) * d / len))) hit++; }
        }
        net.indcomplex.IndComplex.LOG.info("maptrue: builder lays {} of {} drawn highway points", hit, n);
        r.check("drawn highway points are columns the builder lays", n > 1000 && hit >= n * 99 / 100, hit + " of " + n);
        double best = 1e9;   // plan road 452 ran through the oil plot box: its point there must not be drawn unless built
        int[] probe = {-7336, -1248};
        for (var line : NationMap.get().roads) if (line.id().equals("road_452")) for (int i = 0; i + 1 < line.pts().length; i++) {
            int[] a = line.pts()[i], b = line.pts()[i + 1];
            if (a[0] >= -7440 && a[0] <= -7233 || b[0] >= -7440 && b[0] <= -7233) probe = new int[]{(a[0] + b[0]) / 2, (a[1] + b[1]) / 2};
        }
        for (int[] line : roads) for (int i = 1; i + 3 < line.length; i += 2) best = Math.min(best, java.awt.geom.Line2D.ptSegDist(line[i], line[i + 1], line[i + 2], line[i + 3], probe[0], probe[1]));
        boolean built452 = MapState.get(lv).built.contains("road_452");
        r.check("unbuilt plan road 452 is not drawn", built452 || best > 12, "nearest drawn road " + (int) best + " from " + probe[0] + " " + probe[1]);
        MapPlaces.queueAround(sv, -7560, -1400, 2500);
        long t0 = System.currentTimeMillis();
        step(r, t0);
    }

    private static void step(Checks.Report r, long t0) {
        var sv = r.server;
        if (MapPlaces.work(sv) > 0 && System.currentTimeMillis() - t0 < 240_000) { r.after(1, () -> step(r, t0)); return; }
        ServerLevel lv = sv.overworld();
        var found = MapPlaces.Found.of(sv);
        r.check("places worked out around -7560 -1400", !found.at.isEmpty(), found.at.size() + " in " + (System.currentTimeMillis() - t0) / 1000 + " s, slowest one " + MapPlaces.worstNanos / 1_000_000 + " ms");
        r.check("working out places holds the server under 5 ms a step", MapPlaces.worstNanos < 5_000_000L, MapPlaces.worstNanos / 1_000_000.0);
        long refill = MapPlaces.refillNanos(sv, -7560, -1400);
        r.check("lining up one player's places holds the server under 5 ms", refill < 5_000_000L, refill / 1_000_000.0 + " ms");
        r.check("no hideout among them", !found.at.containsValue("fence_hideout"), "");
        StringBuilder near = new StringBuilder();
        for (var e : found.at.entrySet()) {
            var c = new net.minecraft.world.level.ChunkPos(e.getKey());
            if (Math.hypot(c.getMiddleBlockX() + 7560, c.getMiddleBlockZ() + 1400) < 900) near.append(e.getValue()).append(' ').append(c.getMiddleBlockX()).append(' ').append(c.getMiddleBlockZ()).append("; ");
        }
        net.indcomplex.IndComplex.LOG.info("maptrue: {} places in {} s, slowest server step {} ms; near the test spot: {}", found.at.size(), (System.currentTimeMillis() - t0) / 1000, MapPlaces.worstNanos / 1_000_000, near);
        // vanilla's own locate must name a spot that is on our list
        var reg = lv.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (String id : new String[]{"launch_facility", "steel_mill", "scrapyard"}) {
            var holder = reg.getHolder(ResourceKey.create(Registries.STRUCTURE, net.indcomplex.core.Reg.id(id)));
            if (holder.isEmpty()) continue;
            var at = lv.getChunkSource().getGenerator().findNearestMapStructure(lv, HolderSet.direct(holder.get()), new BlockPos(-7560, 64, -1400), 100, false);
            if (at == null) continue;
            BlockPos p = at.getFirst();
            if (Math.hypot(p.getX() + 7560, p.getZ() + 1400) > 2000) continue;
            boolean listed = found.at.containsKey(new net.minecraft.world.level.ChunkPos(p).toLong());
            r.check("locate " + id + " is on the map", listed, p.getX() + " " + p.getZ());
        }
        try {   // for tools/map/MapPicture.java
            StringBuilder b = new StringBuilder("roads\n");
            for (int[] line : MapRoads.roads(sv)) { for (int v : line) b.append(v).append(' '); b.append('\n'); }
            b.append("marks\n");
            for (var e : found.at.entrySet()) {
                var c = new net.minecraft.world.level.ChunkPos(e.getKey());
                b.append(c.getMiddleBlockX()).append(' ').append(c.getMiddleBlockZ()).append(' ').append(MapPlaces.title(e.getValue())).append('\n');
            }
            for (var s : NationMap.get().sites) if (s.kind().equals("hamlet") || s.kind().equals("plant") || s.kind().equals("base") || s.kind().equals("dock") || s.kind().equals("town"))
                b.append(s.x()).append(' ').append(s.z()).append(' ').append(s.name()).append('\n');
            Files.writeString(java.nio.file.Path.of("maptrue_map.txt"), b);
        } catch (Exception ex) { r.check("map written out", false, ex); }
        r.done();
    }
}
