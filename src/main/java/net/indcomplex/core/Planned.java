/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

/**
 * Ground the mod is going to use later: map sites, districts, roads with shoulders, airports and parks with ring and access road, rail stations,
 * drydocks, outposts beside towns, mine sites and company HQs. The in-game lot searches for heist, oil and police sites ask {@link #hits} before
 * they take a lot, so a site placed now cannot be cut by something that builds later (the footprints are those of tools/overlap_check.py).
 * Sites that already stand are never looked at again. Nations-map worlds only. Server thread only.
 */
public final class Planned {
    private Planned() {}

    private static final int CELL = 128, ROAD_HALF = 5, REFRESH = 1200;
    /** cell -> items: {x0, z0, x1, z1} a rectangle, {x0, z0, x1, z1, half} a line with a half width */
    private static final Map<Long, List<int[]>> GRID = new HashMap<>();
    /** what {@link #taken} asks: land nothing picked at run time may have, and the road lines apart */
    private static final Map<Long, List<int[]>> TAKEN = new HashMap<>(), ROADS = new HashMap<>();
    private static final Map<Long, Optional<net.indcomplex.factions.MapSites.Home>> HOMES = new HashMap<>();
    private static net.minecraft.server.MinecraftServer server;
    private static int builtAt;

    /** True when the box (x and z only) meets a planned footprint. Cheap: a few rectangle tests in the cells the box covers.
     *  {@code from} is the centre the search started at: when that is a town or capital of the map, its own pad does not count, only the
     *  plan's buildings and lots on it (roads, districts and everything else on the pad still count). */
    public static boolean hits(ServerLevel lv, BoundingBox b, net.minecraft.core.BlockPos from) {
        if (!net.indcomplex.map.NationMap.mapMode) return false;
        index(lv.getServer().overworld());
        var home = HOMES.computeIfAbsent(key(from.getX(), from.getZ()), k -> Optional.ofNullable(net.indcomplex.factions.MapSites.homeAt(lv.getServer().overworld(), from.getX(), from.getZ()))).orElse(null);
        if (home != null) for (int[] r : home.plan()) if (r[0] <= b.maxX() && r[2] >= b.minX() && r[1] <= b.maxZ() && r[3] >= b.minZ()) return true;
        for (int i = Math.floorDiv(b.minX(), CELL); i <= Math.floorDiv(b.maxX(), CELL); i++)
            for (int j = Math.floorDiv(b.minZ(), CELL); j <= Math.floorDiv(b.maxZ(), CELL); j++) {
                List<int[]> l = GRID.get(key(i, j));
                if (l == null) continue;
                for (int[] r : l) {
                    if (home != null && Arrays.equals(r, home.pad())) continue;
                    if (r.length == 4 ? r[0] <= b.maxX() && r[2] >= b.minX() && r[1] <= b.maxZ() && r[3] >= b.minZ() : near(r, b)) return true;
                }
            }
        return false;
    }

    /** The line r passes within r[4] blocks (square) of the box. */
    public static boolean near(int[] r, BoundingBox b) {
        double t0 = 0, t1 = 1, dx = r[2] - r[0], dz = r[3] - r[1];
        double[] p = {-dx, dx, -dz, dz}, q = {r[0] - (b.minX() - r[4]), b.maxX() + r[4] - r[0], r[1] - (b.minZ() - r[4]), b.maxZ() + r[4] - r[1]};
        for (int k = 0; k < 4; k++) {
            if (p[k] == 0) { if (q[k] < 0) return false; continue; }
            double t = q[k] / p[k];
            if (p[k] < 0) t0 = Math.max(t0, t); else t1 = Math.min(t1, t);
            if (t0 > t1) return false;
        }
        return true;
    }

    public static boolean taken(ServerLevel lv, BoundingBox b, boolean roads) {
        return net.indcomplex.map.NationMap.mapMode && covered(lv, b, roads);
    }
    public static boolean taken(ServerLevel lv, BoundingBox b) { return taken(lv, b, true); }

    /** The list behind {@link #taken}, whatever the world (the self-check asks it on a flat one). */
    static boolean covered(ServerLevel lv, BoundingBox b, boolean roads) {
        index(lv.getServer().overworld());
        for (int i = Math.floorDiv(b.minX(), CELL); i <= Math.floorDiv(b.maxX(), CELL); i++)
            for (int j = Math.floorDiv(b.minZ(), CELL); j <= Math.floorDiv(b.maxZ(), CELL); j++) {
                if (in(TAKEN.get(key(i, j)), b) || roads && in(ROADS.get(key(i, j)), b)) return true;
            }
        return false;
    }
    private static boolean in(List<int[]> l, BoundingBox b) {
        if (l != null) for (int[] r : l)
            if (r.length == 4 ? r[0] <= b.maxX() && r[2] >= b.minX() && r[1] <= b.maxZ() && r[3] >= b.minZ() : near(r, b)) return true;
        return false;
    }

    public static void selfCheck() {
        net.indcomplex.core.Checks.add("plannedland", r -> {
            var ow = r.server.overworld();
            // the stash house that stopped the Serenza Copper Mine stood here
            r.check("serenza mine spot is planned land", covered(ow, new BoundingBox(1300, 0, -72, 1310, 0, -62), false));
            for (var m : net.indcomplex.mining.MineSites.plannedFootprints()) r.check("mine " + m[0] + " " + m[1], covered(ow, new BoundingBox(m[0], 0, m[1], m[0], 0, m[1]), false));
            for (var d : net.indcomplex.shipyard.DockDef.list()) { int[] q = d.bounds(); r.check("shipyard " + d.id, covered(ow, new BoundingBox(q[2], 0, q[3], q[2], 0, q[3]), false)); }
            r.check("open land is not planned", !covered(ow, new BoundingBox(15900, 0, 15900, 15901, 0, 15901), false));
            r.done();
        });
    }

    private static long key(int i, int j) { return ((long) i << 32) ^ (j & 0xffffffffL); }

    /** Built on first use and again after a minute (capital gates are recorded and airports can be moved while the server runs). */
    private static void index(ServerLevel ow) {
        var s = ow.getServer();
        if (s == server && s.getTickCount() - builtAt < REFRESH) return;
        server = s; builtAt = s.getTickCount();
        GRID.clear(); HOMES.clear(); TAKEN.clear(); ROADS.clear();
        add(TAKEN, ow, "airports", net.indcomplex.aviation.Airports::plannedFootprints);
        add(TAKEN, ow, "districts", net.indcomplex.property.PlotDistricts::plannedFootprints);
        add(TAKEN, ow, "mine sites", net.indcomplex.mining.MineSites::plannedFootprints);
        add(TAKEN, ow, "company HQs", net.indcomplex.pharma.PharmaBuild::plannedFootprints);
        add(TAKEN, ow, "shipyards", () -> net.indcomplex.shipyard.DockDef.list().stream().flatMap(d -> java.util.stream.Stream.of(d.bounds(), d.newWorldBounds())).toList());
        add(TAKEN, ow, "rail stations", () -> net.indcomplex.rail.Rail.stationBoxes(ow).stream().map(x -> new int[]{x.minX(), x.minZ(), x.maxX(), x.maxZ()}).toList());
        add(TAKEN, ow, "sale land", net.indcomplex.factions.PlannedReserve::saleBoxes);
        add(TAKEN, ow, "living lots", () -> net.indcomplex.living.town.LivingTowns.places().stream().flatMap(p -> p.lots().stream()).map(net.indcomplex.living.town.LivingTowns.Lot::box).toList());
        add(TAKEN, ow, "lots and deeds", () -> {
            var pd = net.indcomplex.property.PropertyData.get(ow);
            return java.util.stream.Stream.of(pd.lots.values(), pd.exts, pd.deeds).flatMap(Collection::stream).map(c -> new int[]{c.x0, c.z0, c.x1, c.z1}).toList();
        });
        add(TAKEN, ow, "map sites not built yet", () -> net.indcomplex.factions.MapSites.unbuiltFootprints(ow));
        add(ROADS, ow, "map roads", () -> net.indcomplex.factions.MapSites.roadFootprints(ow));
        if (KeepOut.on() && net.indcomplex.map.NationMap.mapMode) add(ROADS, ow, "rail lines", () -> KeepOut.ways().stream().flatMap(w -> w.legs().stream()).filter(l -> l[4] == 3).toList());
        for (var grid : List.of(TAKEN, GRID)) {
            add(grid, ow, "built company HQs", () -> net.indcomplex.pharma.PharmaData.get(ow.getServer()).placed.stream().filter(p -> p.hasBox && "hq".equals(p.kind)).map(p -> new int[]{p.box[0], p.box[2], p.box[3], p.box[5]}).toList());
            add(grid, ow, "built outposts", () -> net.indcomplex.military.MilData.get(ow).sites.stream().filter(m -> "outpost".equals(m.kind)).map(m -> {
                int h = Math.max(m.w, m.d) / 2 + 4;
                return new int[]{m.center.getX() - h, m.center.getZ() - h, m.center.getX() + h, m.center.getZ() + h};
            }).toList());
        }
        add(GRID, ow, "map sites and roads", () -> net.indcomplex.factions.MapSites.plannedFootprints(ow));
        add(GRID, ow, "districts", net.indcomplex.property.PlotDistricts::plannedFootprints);
        add(GRID, ow, "airports", net.indcomplex.aviation.Airports::plannedFootprints);
        add(GRID, ow, "rail stations", () -> net.indcomplex.rail.Rail.stationBoxes(ow).stream().map(x -> new int[]{x.minX(), x.minZ(), x.maxX(), x.maxZ()}).toList());
        add(GRID, ow, "drydocks", () -> net.indcomplex.shipyard.DockDef.list().stream().map(net.indcomplex.shipyard.DockDef::bounds).toList());
        add(GRID, ow, "mine sites", net.indcomplex.mining.MineSites::plannedFootprints);
        add(GRID, ow, "company HQs", net.indcomplex.pharma.PharmaBuild::plannedFootprints);
    }

    private static void add(Map<Long, List<int[]>> grid, ServerLevel ow, String what, java.util.function.Supplier<List<int[]>> source) {
        try {
            for (int[] r : source.get()) {
                int h = r.length == 4 ? 0 : r[4];
                for (int i = Math.floorDiv(Math.min(r[0], r[2]) - h, CELL); i <= Math.floorDiv(Math.max(r[0], r[2]) + h, CELL); i++)
                    for (int j = Math.floorDiv(Math.min(r[1], r[3]) - h, CELL); j <= Math.floorDiv(Math.max(r[1], r[3]) + h, CELL); j++)
                        grid.computeIfAbsent(key(i, j), k -> new ArrayList<>()).add(r);
            }
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("planned footprints: {} left out: {}", what, ex.toString()); }
    }

    // ------------------------------------------------------------------ land kept for later: map roads, rail lines and drug labs stay off it

    private static final Map<String, java.util.function.Supplier<List<int[]>>> KEPT = new LinkedHashMap<>();
    static {
        keep("airports and hangar parks", () -> net.indcomplex.aviation.Airports.all().stream().map(a -> new int[]{a.fp[0], a.fp[1], a.fp[2], a.fp[3]}).toList());
        keep("shipyards", () -> net.indcomplex.shipyard.DockDef.list().stream().map(net.indcomplex.shipyard.DockDef::bounds).toList());
    }
    public static synchronized void keep(String what, java.util.function.Supplier<List<int[]>> boxes) { KEPT.put(what, boxes); kept = null; }
    private static List<BoundingBox> kept;   // paving asks per column: worked out again after 10 s, as airports can be moved while the server runs
    private static long keptAt;

    /** Every kept box: planned airports, hangar parks and shipyards, open or not. Empty outside nations-map worlds. */
    public static synchronized List<BoundingBox> land() {
        if (!net.indcomplex.map.NationMap.mapMode) return List.of();
        if (kept != null && System.nanoTime() - keptAt < 10_000_000_000L) return kept;
        List<BoundingBox> out = new ArrayList<>();
        KEPT.forEach((what, boxes) -> {
            try { for (int[] r : boxes.get()) out.add(new BoundingBox(r[0], -64, r[1], r[2], 320, r[3])); }
            catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("kept land: {} left out: {}", what, ex.toString()); }
        });
        kept = out; keptAt = System.nanoTime();
        return out;
    }

    public static boolean onLand(BoundingBox box) {
        for (BoundingBox b : land()) if (b.minX() <= box.maxX() && b.maxX() >= box.minX() && b.minZ() <= box.maxZ() && b.maxZ() >= box.minZ()) return true;
        return false;
    }

    /** Column (x, z) is on kept land that does not also hold (fromX, fromZ): a site's own road may leave the site. */
    public static boolean onLand(int x, int z, int fromX, int fromZ) {
        for (BoundingBox b : land())
            if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ() && !(fromX >= b.minX() && fromX <= b.maxX() && fromZ >= b.minZ() && fromZ <= b.maxZ())) return true;
        return false;
    }

    /** A road line as items: one {x0, z0, x1, z1, half} per leg. */
    public static void line(List<int[]> out, List<int[]> pts) {
        for (int i = 1; i < pts.size(); i++) out.add(new int[]{pts.get(i - 1)[0], pts.get(i - 1)[1], pts.get(i)[0], pts.get(i)[1], ROAD_HALF});
    }
}
