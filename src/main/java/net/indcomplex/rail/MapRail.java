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
import net.indcomplex.map.NationMap;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

final class MapRail {
    private MapRail() {}
    static List<double[]> fixedMid; static int[] fixUa, fixUb;

    private static int[] registered(RailNet n, NationMap.Site s) {
        if (s == null) return null;
        for (int i = 0; i < n.capitals.size(); i++) { int[] c = n.capitals.get(i); if (Math.abs(c[0] - s.x()) < 60 && Math.abs(c[1] - s.z()) < 60) return new int[]{i}; }
        return null;
    }
    /** index of the first point of the polyline (walking from its start or end) that is at least minD from c */
    private static int walk(int[][] p, boolean fromStart, int cx, int cz, double minD) {
        if (fromStart) { for (int i = 0; i < p.length; i++) if (Math.hypot(p[i][0] - cx, p[i][1] - cz) >= minD) return i; return p.length - 1; }
        for (int i = p.length - 1; i >= 0; i--) if (Math.hypot(p[i][0] - cx, p[i][1] - cz) >= minD) return i;
        return 0;
    }
    /** a point on the polyline exactly minD (euclid) from c, between points i and i-dir */
    private static int[] pointAt(int[][] p, int idx, int prev, int cx, int cz, double minD) {
        double d1 = Math.hypot(p[idx][0] - cx, p[idx][1] - cz), d0 = Math.hypot(p[prev][0] - cx, p[prev][1] - cz);
        double t = d1 == d0 ? 1 : Math.max(0, Math.min(1, (minD - d0) / (d1 - d0)));
        return new int[]{(int) Math.round(p[prev][0] + (p[idx][0] - p[prev][0]) * t), (int) Math.round(p[prev][1] + (p[idx][1] - p[prev][1]) * t)};
    }

    static boolean planNext(ServerLevel lv, RailNet n) {
        NationMap m = NationMap.get();
        RailNet.Station hub = Rail.hub(n);
        boolean first = true;
        for (NationMap.Line r : m.rails()) {
            boolean isFirst = first; first = false;
            if (n.linked.contains("map|" + r.id())) continue;
            boolean aSpawn = r.a().startsWith("spawn");
            NationMap.Site sb0 = m.byId.get(r.b());
            int[] rb = registered(n, sb0);
            if (rb == null || (aSpawn && hub == null)) continue;
            NationMap.Site sa0 = aSpawn ? null : m.byId.get(r.a());
            if (!aSpawn && registered(n, sa0) == null) continue;
            int[][] p = r.pts();
            int acx = aSpawn ? 0 : sa0.x(), acz = aSpawn ? 100 : sa0.z();
            boolean useHub = aSpawn && isFirst && hub.line < 0;
            double dA = aSpawn ? 330 : 230, dB = 230;
            int ia = useHub ? -1 : walk(p, true, acx, acz, dA), ib = walk(p, false, sb0.x(), sb0.z(), dB);
            if (!useHub && ia >= ib - 1) { n.linked.add("map|" + r.id()); n.setDirty(); IndComplex.LOG.warn("[rail] map line {} is too short for two terminals", r.id()); continue; }
            int[] pa = useHub ? new int[]{hub.x, hub.z} : pointAt(p, ia, Math.max(0, ia - 1), acx, acz, dA);
            int[] pb = pointAt(p, ib, Math.min(p.length - 1, ib + 1), sb0.x(), sb0.z(), dB);
            List<double[]> mid = new ArrayList<>();
            if (useHub) {   // leave the spawn hub along its own street, then follow the graded corridor past the pad
                int dir = 1; for (int[] q : p) if (Math.abs(q[0]) > 120) { dir = q[0] > 0 ? 1 : -1; break; }
                hub.ux = dir; hub.uz = 0; hub.side = -dir;
                int ex = dir > 0 ? 400 : -285;
                mid.add(new double[]{ex + 0.5, hub.z + 0.5});
                for (int i = 0; i < ib; i++) { if (dir > 0 ? p[i][0] > ex + 30 : p[i][0] < ex - 30) mid.add(new double[]{p[i][0] + 0.5, p[i][1] + 0.5}); }
            } else for (int i = ia + 1; i < ib; i++) mid.add(new double[]{p[i][0] + 0.5, p[i][1] + 0.5});
            int[] ua = useHub ? new int[]{hub.ux, 0} : axis(p, ia, Math.min(p.length - 1, ia + 2), pa), ub = axis(p, ib, Math.max(0, ib - 2), pb);
            fixedMid = mid; fixUa = useHub ? null : ua; fixUb = ub;
            n.linked.add("map|" + r.id()); n.setDirty();
            String nb = n.capitalNation.get(rb[0]);
            String nameA = useHub ? hub.name : "Spawn Town South", nationA = useHub ? "spawn" : (aSpawn ? "spawn_south" : n.capitalNation.get(registered(n, sa0)[0]));
            if (!aSpawn) nameA = Rail.stationName(lv, nationA);
            RailNet.Line l = Rail.createLine(lv, pa[0], pa[1], pb[0], pb[1], nationA, nb, nameA, Rail.stationName(lv, nb));
            IndComplex.LOG.info("[rail] map line {} -> {} planned ({} route points)", r.id(), l == null ? "?" : l.name, mid.size());
            return true;
        }
        return false;
    }
    private static int[] axis(int[][] p, int i, int j, int[] at) { return Rail.axis(p[j][0] - at[0], p[j][1] - at[1]); }

    /** Pads (as StationBuilder lays them) of the terminals the map lines get, worked out the same way planNext does, so a road laid before the line still keeps off them. */
    static List<net.minecraft.world.level.levelgen.structure.BoundingBox> plannedBoxes(ServerLevel lv) {
        List<net.minecraft.world.level.levelgen.structure.BoundingBox> out = new ArrayList<>();
        NationMap m = NationMap.get();
        boolean first = true;
        for (NationMap.Line r : m.rails()) {
            boolean isFirst = first; first = false;
            int[][] p = r.pts();
            if (p.length < 2) continue;
            NationMap.Site sb0 = m.byId.get(r.b());
            if (sb0 != null) {
                int ib = walk(p, false, sb0.x(), sb0.z(), 230);
                int[] pb = pointAt(p, ib, Math.min(p.length - 1, ib + 1), sb0.x(), sb0.z(), 230);
                out.add(box(lv, pb, axis(p, ib, Math.max(0, ib - 2), pb)));
            }
            boolean aSpawn = r.a().startsWith("spawn");
            if (aSpawn && isFirst) continue;   // the spawn town's own station is registered with the world
            NationMap.Site sa0 = aSpawn ? null : m.byId.get(r.a());
            if (!aSpawn && sa0 == null) continue;
            int acx = aSpawn ? 0 : sa0.x(), acz = aSpawn ? 100 : sa0.z();
            int ia = walk(p, true, acx, acz, aSpawn ? 330 : 230);
            int[] pa = pointAt(p, ia, Math.max(0, ia - 1), acx, acz, aSpawn ? 330 : 230);
            out.add(box(lv, pa, axis(p, ia, Math.min(p.length - 1, ia + 2), pa)));
        }
        return out;
    }
    private static net.minecraft.world.level.levelgen.structure.BoundingBox box(ServerLevel lv, int[] at, int[] u) {
        RailNet.Station s = new RailNet.Station();
        s.x = at[0]; s.z = at[1]; s.ux = u[0]; s.uz = u[1]; s.side = 1;
        return new StationBuilder(lv, s, 64).box;
    }
}
