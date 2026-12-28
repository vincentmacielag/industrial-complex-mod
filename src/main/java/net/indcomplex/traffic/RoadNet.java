/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.traffic;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class RoadNet extends SavedData {
    public static final int HIGHWAY = 0, STREET = 1, TEST = 2;
    private static final int CELL = 16;
    static final double LINK_TOL = 12;

    public record Link(double d, int other, double otherD, double gap) {}
    public record Hit(int road, double d, double dist, double y) {}

    public static final class Road {
        public final int id, kind; public final String nation, label; public final float width;
        public final double[] x, y, z, cum; public final byte[] flags; public final double len;
        public final double minX, maxX, minZ, maxZ;
        public final List<Link> links = new ArrayList<>();
        Road(int id, int kind, String nation, String label, float width, double[] x, double[] y, double[] z, byte[] flags) {
            this.id = id; this.kind = kind; this.nation = nation; this.label = label; this.width = width;
            this.x = x; this.y = y; this.z = z; this.flags = flags;
            cum = new double[x.length];
            double l = 0, a = 1e18, b = -1e18, c = 1e18, e = -1e18;
            for (int i = 0; i < x.length; i++) {
                if (i > 0) l += Math.hypot(x[i] - x[i - 1], z[i] - z[i - 1]);
                cum[i] = l; a = Math.min(a, x[i]); b = Math.max(b, x[i]); c = Math.min(c, z[i]); e = Math.max(e, z[i]);
            }
            len = l; minX = a; maxX = b; minZ = c; maxZ = e;
        }
        int seg(double d) {
            int i = Arrays.binarySearch(cum, d);
            if (i < 0) i = -i - 2;
            return Mth.clamp(i, 0, Math.max(0, x.length - 2));
        }
        /** out = {x, y, z} at distance d along the road */
        public void at(double d, double[] out) {
            d = Mth.clamp(d, 0, len);
            int i = seg(d);
            double l = cum[i + 1] - cum[i], t = l < 1e-6 ? 0 : (d - cum[i]) / l;
            out[0] = x[i] + (x[i + 1] - x[i]) * t; out[1] = y[i] + (y[i + 1] - y[i]) * t; out[2] = z[i] + (z[i + 1] - z[i]) * t;
        }
        public float yawAt(double d) {
            double[] a = new double[3], b = new double[3];
            at(d - 3, a); at(d + 3, b);
            return (float) (Mth.atan2(-(b[0] - a[0]), b[2] - a[2]) * Mth.RAD_TO_DEG);
        }
        public boolean bridgeAt(double d) { return (flags[seg(d)] & Route.BRIDGE) != 0; }
        public boolean isDriveway() { return label != null && label.startsWith("plot road drive:"); }
    }

    public final List<Road> roads = new ArrayList<>();
    private final Map<Long, List<int[]>> index = new HashMap<>();
    private boolean linksDirty = true;
    private static final Map<ServerLevel, RoadNet> CACHE = new WeakHashMap<>();

    public static RoadNet get(ServerLevel any) {
        ServerLevel ow = any.getServer().overworld();
        return ow.getDataStorage().computeIfAbsent(new SavedData.Factory<>(RoadNet::new, RoadNet::load, null), "indcomplex_roadnet");
    }

    // ------------------------------------------------------------------ recording (called by the road builders)
    /** factions/Roads: a finished highway. tiles = {x, z} per block, lev = surface level in half blocks, wet = bridge deck. */
    public static void captureHighway(ServerLevel lv, String nation, String label, List<int[]> tiles, int[] lev, boolean[] wet) {
        try {
            int n = tiles.size();
            if (n < 4) return;
            List<double[]> pts = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (i % 4 != 0 && i != n - 1 && !(wet != null && wet[i] != wet[Math.max(0, i - 1)])) continue;
                pts.add(new double[]{tiles.get(i)[0] + 0.5, lev[i] / 2.0, tiles.get(i)[1] + 0.5, wet != null && wet[i] ? Route.BRIDGE : 0});
            }
            get(lv).add(HIGHWAY, nation, label, 3f, pts);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("roadnet: capture failed", ex); }
    }
    /** townlife/District: a town avenue (pts = {x, z, surfaceY}). */
    public static void captureStreet(ServerLevel lv, String nation, String label, List<int[]> pts, int width) {
        try {
            if (pts.size() < 3) return;
            List<double[]> l = new ArrayList<>();
            for (int i = 0; i < pts.size(); i++) if (i % 3 == 0 || i == pts.size() - 1) l.add(new double[]{pts.get(i)[0] + 0.5, pts.get(i)[2], pts.get(i)[1] + 0.5, 0});
            get(lv).add(STREET, nation, label, width, l);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("roadnet: street capture failed", ex); }
    }

    public synchronized Road put(int kind, String label, float width, List<double[]> pts) {
        for (Road o : roads) if (o.label.equals(label)) {
            List<double[]> r = resample(pts);
            if (r.size() < 2) return null;
            Road road = make(o.id, kind, "", label, width, r);
            roads.set(o.id, road);
            index.clear();
            roads.forEach(this::indexRoad);
            linksDirty = true;
            setDirty();
            return road;
        }
        return add(kind, "", label, width, pts);
    }

    /** The road of this label leads nowhere from now on: a test road far outside the world, which planners and the map skip. */
    public synchronized void forget(String label) {
        for (Road o : roads) if (o.label.equals(label)) {
            put(TEST, label, o.width, List.of(new double[]{4.0e7, 0, 4.0e7, 0}, new double[]{4.0e7 + 2, 0, 4.0e7, 0}));
            return;
        }
    }

    private static List<double[]> resample(List<double[]> pts) {
        // resample so no segment is longer than 6 blocks (smooth following and a fine spatial index)
        List<double[]> r = new ArrayList<>();
        for (int i = 0; i < pts.size(); i++) {
            double[] p = pts.get(i);
            if (i > 0) {
                double[] q = pts.get(i - 1);
                double d = Math.hypot(p[0] - q[0], p[2] - q[2]);
                int k = (int) Math.ceil(d / 6.0);
                for (int j = 1; j < k; j++) { double t = j / (double) k; r.add(new double[]{q[0] + (p[0] - q[0]) * t, q[1] + (p[1] - q[1]) * t, q[2] + (p[2] - q[2]) * t, q[3]}); }
            }
            r.add(p);
        }
        return r;
    }

    private static Road make(int id, int kind, String nation, String label, float width, List<double[]> r) {
        int n = r.size();
        double[] x = new double[n], y = new double[n], z = new double[n]; byte[] fl = new byte[n];
        for (int i = 0; i < n; i++) { x[i] = r.get(i)[0]; y[i] = r.get(i)[1]; z[i] = r.get(i)[2]; fl[i] = (byte) r.get(i)[3]; }
        return new Road(id, kind, nation == null ? "" : nation, label, width, x, y, z, fl);
    }

    public synchronized Road add(int kind, String nation, String label, float width, List<double[]> pts) {
        List<double[]> r = resample(pts);
        if (r.size() < 2) return null;
        for (Road o : roads) if (o.label.equals(label) && o.kind == kind && Math.abs(o.x[0] - r.get(0)[0]) < 2 && Math.abs(o.z[0] - r.get(0)[2]) < 2) return o;
        int n = r.size();
        Road road = make(roads.size(), kind, nation, label, width, r);
        roads.add(road);
        indexRoad(road);
        linksDirty = true;
        setDirty();
        net.indcomplex.IndComplex.LOG.info("roadnet: +{} '{}' {} pts {} m (roads={})", kind == HIGHWAY ? "highway" : kind == STREET ? "street" : "test", label, n, (int) road.len, roads.size());
        return road;
    }

    private static long key(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xffffffffL); }
    private void indexRoad(Road r) {
        for (int i = 0; i + 1 < r.x.length; i++) {
            int c0x = Mth.floor(Math.min(r.x[i], r.x[i + 1])) >> 4, c1x = Mth.floor(Math.max(r.x[i], r.x[i + 1])) >> 4;
            int c0z = Mth.floor(Math.min(r.z[i], r.z[i + 1])) >> 4, c1z = Mth.floor(Math.max(r.z[i], r.z[i + 1])) >> 4;
            for (int cx = c0x; cx <= c1x; cx++) for (int cz = c0z; cz <= c1z; cz++) index.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(new int[]{r.id, i});
        }
    }

    // ------------------------------------------------------------------ queries
    /** nearest road point within maxDist (horizontal), or null. skipRoad = road id to ignore (-1 none). */
    public Hit nearest(double px, double pz, double maxDist, int skipRoad, boolean skipTest, boolean skipDriveway) {
        int rr = (int) Math.ceil(maxDist / CELL) + 1;
        int cx0 = Mth.floor(px) >> 4, cz0 = Mth.floor(pz) >> 4;
        double best = maxDist; Hit hit = null;
        for (int cx = cx0 - rr; cx <= cx0 + rr; cx++) for (int cz = cz0 - rr; cz <= cz0 + rr; cz++) {
            List<int[]> l = index.get(key(cx, cz));
            if (l == null) continue;
            for (int[] sg : l) {
                if (sg[0] == skipRoad) continue;
                Road r = roads.get(sg[0]);
                if (skipTest && r.kind == TEST) continue;
                if (skipDriveway && r.isDriveway()) continue;
                int i = sg[1];
                double ax = r.x[i], az = r.z[i], bx = r.x[i + 1], bz = r.z[i + 1];
                double dx = bx - ax, dz = bz - az, ll = dx * dx + dz * dz;
                double t = ll < 1e-9 ? 0 : Mth.clamp(((px - ax) * dx + (pz - az) * dz) / ll, 0, 1);
                double qx = ax + dx * t, qz = az + dz * t, d = Math.hypot(px - qx, pz - qz);
                if (d < best) { best = d; hit = new Hit(r.id, r.cum[i] + Math.sqrt(ll) * t, d, r.y[i] + (r.y[i + 1] - r.y[i]) * t); }
            }
        }
        return hit;
    }
    public Hit nearest(double px, double pz, double maxDist, int skipRoad) { return nearest(px, pz, maxDist, skipRoad, false, false); }
    public Hit nearest(double px, double pz, double maxDist) { return nearest(px, pz, maxDist, -1, false, false); }

    public int totalLength() { int s = 0; for (Road r : roads) s += (int) r.len; return s; }

    // ------------------------------------------------------------------ junction links
    private void ensureLinks() {
        if (!linksDirty) return;
        linksDirty = false;
        for (Road r : roads) r.links.clear();
        Set<String> done = new HashSet<>();
        for (Road r : roads) {
            if (r.kind == TEST) continue;
            for (int e = 0; e < 2; e++) {
                double d = e == 0 ? 0 : r.len;
                double[] p = new double[3]; r.at(d, p);
                Hit h = nearest(p[0], p[2], LINK_TOL, r.id, true, false);
                if (h == null) continue;
                Road o = roads.get(h.road());
                if (o.kind == TEST) continue;
                String k = r.id < o.id
                        ? r.id + ":" + Math.round(d) + ":" + o.id + ":" + Math.round(h.d())
                        : o.id + ":" + Math.round(h.d()) + ":" + r.id + ":" + Math.round(d);
                if (!done.add(k)) continue;
                r.links.add(new Link(d, o.id, h.d(), h.dist()));
                o.links.add(new Link(h.d(), r.id, d, h.dist()));
            }
        }
        for (Road r : roads) r.links.sort(Comparator.comparingDouble(Link::d));
    }
    public List<Link> links(Road r) { ensureLinks(); return r.links; }

    // ------------------------------------------------------------------ routes
    static byte fl(Road r, double d) { return (byte) ((r.bridgeAt(d) ? Route.BRIDGE : 0) | (r.kind == STREET ? Route.STREET : 0)); }
    /** append road r from d0 to d1 (either direction) to a route */
    public static void append(Route rt, Road r, double d0, double d1) {
        double[] p = new double[3];
        double dir = d1 >= d0 ? 1 : -1;
        r.at(d0, p); rt.add(p[0], p[1], p[2], fl(r, d0));
        int i0 = r.seg(d0), i1 = r.seg(d1);
        if (dir > 0) { for (int i = i0 + 1; i <= i1; i++) if (r.cum[i] > d0 && r.cum[i] < d1) rt.add(r.x[i], r.y[i], r.z[i], (byte) ((r.flags[Math.min(i, r.flags.length - 1)] & 1) | (r.kind == STREET ? Route.STREET : 0))); }
        else { for (int i = i0; i >= i1 + 1; i--) if (r.cum[i] < d0 && r.cum[i] > d1) rt.add(r.x[i], r.y[i], r.z[i], (byte) ((r.flags[Math.min(i, r.flags.length - 1)] & 1) | (r.kind == STREET ? Route.STREET : 0))); }
        r.at(d1, p); rt.add(p[0], p[1], p[2], fl(r, d1));
    }

    /** random wandering route: start on road r at d heading dir (+1/-1), follow it, take junctions at random, U-turn at dead ends. maxLen blocks. */
    public Route wander(Road r, double d, int dir, double maxLen, Random rnd) {
        ensureLinks();
        Route rt = new Route();
        double cur = d; int curDir = dir; Road road = r; int hops = 0;
        while (rt.len < maxLen && hops++ < 14) {
            // next link ahead on this road, if any (skip TEST roads and private building driveways)
            Link next = null;
            for (Link l : road.links) {
                Road cand = roads.get(l.other());
                if (cand.kind == TEST || cand.isDriveway()) continue;
                if (curDir > 0 ? l.d() > cur + 2 : l.d() < cur - 2) {
                    if (next == null || Math.abs(l.d() - cur) < Math.abs(next.d() - cur)) next = l;
                }
            }
            double end = curDir > 0 ? road.len : 0;
            boolean atEndpoint = next != null && (curDir > 0 ? next.d() >= road.len - 1.0 : next.d() <= 1.0);
            if (next != null && (atEndpoint || rnd.nextInt(100) < 55)) {
                Road o = roads.get(next.other());
                double oCur = next.otherD();
                boolean canFwd = oCur < o.len - 3, canBack = oCur > 3;
                if (canFwd || canBack) {
                    append(rt, road, cur, next.d());
                    double[] p = new double[3]; o.at(oCur, p);
                    rt.add(p[0], p[1], p[2], fl(o, oCur));
                    cur = oCur;
                    // leave the other road in a random direction (not back where we came from if it is a T end)
                    curDir = canFwd && (!canBack || rnd.nextBoolean()) ? 1 : -1;
                    road = o;
                    continue;
                }
                if (atEndpoint) {
                    append(rt, road, cur, end);
                    cur = end; curDir = -curDir;
                    if (rt.len > 40 && hops > 6) break;
                    continue;
                }
            }
            if (next != null && !atEndpoint) {
                append(rt, road, cur, next.d());
                cur = Mth.clamp(next.d() + curDir * 0.5, 0, road.len);
                continue;
            }
            append(rt, road, cur, end);
            // dead end: turn around
            cur = end; curDir = -curDir;
            if (rt.len > 40 && hops > 6) break;
        }
        return rt;
    }

    /** shortest drivable route from (x1,z1) to (x2,z2) via road links; null if the two points are not connected. */
    public Route route(double x1, double z1, double x2, double z2, double snap) {
        ensureLinks();
        Hit a = nearest(x1, z1, snap), b = nearest(x2, z2, snap);
        if (a == null || b == null) return null;
        // nodes: every (road, link index)
        Map<Long, Integer> id = new HashMap<>();
        List<int[]> nodes = new ArrayList<>(); // {road, linkIdx}
        for (Road r : roads) for (int i = 0; i < r.links.size(); i++) { id.put(((long) r.id << 20) | i, nodes.size()); nodes.add(new int[]{r.id, i}); }
        int N = nodes.size();
        double[] dist = new double[N + 2]; int[] prev = new int[N + 2]; Arrays.fill(dist, 1e18); Arrays.fill(prev, -2);
        int S = N, T = N + 1;
        PriorityQueue<double[]> pq = new PriorityQueue<>(Comparator.comparingDouble(q -> q[0]));
        // start edges
        Road ra = roads.get(a.road());
        if (a.road() == b.road()) { dist[T] = Math.abs(a.d() - b.d()); prev[T] = S; }
        for (int i = 0; i < ra.links.size(); i++) {
            double c = Math.abs(ra.links.get(i).d() - a.d());
            int nid = id.get(((long) ra.id << 20) | i);
            if (c < dist[nid]) { dist[nid] = c; prev[nid] = S; pq.add(new double[]{c, nid}); }
        }
        Road rb = roads.get(b.road());
        while (!pq.isEmpty()) {
            double[] q = pq.poll(); int u = (int) q[1];
            if (q[0] > dist[u]) continue;
            int[] nu = nodes.get(u); Road r = roads.get(nu[0]); Link lk = r.links.get(nu[1]);
            // jump to the partner
            Road o = roads.get(lk.other());
            int bestJ = -1; double bj = 1e18;
            for (int j = 0; j < o.links.size(); j++) { double dd = Math.abs(o.links.get(j).d() - lk.otherD()); if (o.links.get(j).other() == r.id && dd < bj) { bj = dd; bestJ = j; } }
            if (bestJ >= 0) { int v = id.get(((long) o.id << 20) | bestJ); double nd = dist[u] + lk.gap(); if (nd < dist[v]) { dist[v] = nd; prev[v] = u; pq.add(new double[]{nd, v}); } }
            // walk along this road to the other links
            for (int j = 0; j < r.links.size(); j++) {
                if (j == nu[1]) continue;
                int v = id.get(((long) r.id << 20) | j);
                double nd = dist[u] + Math.abs(r.links.get(j).d() - lk.d());
                if (nd < dist[v]) { dist[v] = nd; prev[v] = u; pq.add(new double[]{nd, v}); }
            }
            // reach the target from the road it is on
            if (r.id == rb.id) { double nd = dist[u] + Math.abs(lk.d() - b.d()); if (nd < dist[T]) { dist[T] = nd; prev[T] = u; } }
            // arriving via the jump already counted; also allow arriving at a link on the target road via its own edges
        }
        if (dist[T] > 1e17) return null;
        // reconstruct node list
        List<Integer> path = new ArrayList<>();
        for (int c = prev[T]; c >= 0 && c < N; c = prev[c]) { path.add(c); if (path.size() > 400) break; }
        Collections.reverse(path);
        Route rt = new Route();
        double curRoad = a.road(), cd = a.d();
        Road road = ra;
        for (int k = 0; k < path.size(); k++) {
            int[] nu = nodes.get(path.get(k)); Road r = roads.get(nu[0]); Link lk = r.links.get(nu[1]);
            if (r.id != road.id) { // we arrived here through a jump from the previous node: continue from the partner point
                double[] p = new double[3]; r.at(cd, p); rt.add(p[0], p[1], p[2]);
                road = r;
            }
            append(rt, road, cd, lk.d());
            // the next node: same road (walk) or partner (jump)
            if (k + 1 < path.size()) {
                int[] nn = nodes.get(path.get(k + 1));
                if (nn[0] != r.id) { Road o = roads.get(nn[0]); double[] p = new double[3]; o.at(lk.otherD(), p); rt.add(p[0], p[1], p[2]); road = o; cd = lk.otherD(); }
                else cd = lk.d();
            } else cd = lk.d();
        }
        append(rt, road, cd, road.id == rb.id ? b.d() : cd);
        double[] p = new double[3]; rb.at(b.d(), p);
        if (road.id != rb.id) rt.add(p[0], p[1], p[2]);
        return rt.n >= 2 ? rt : null;
    }

    // ------------------------------------------------------------------ road ahead (Hooks.roadAhead)
    public BlockPos ahead(double px, double pz, float yawDeg, double dist) {
        Hit h = nearest(px, pz, 48);
        if (h == null) return null;
        Road r = roads.get(h.road());
        double hx = -Math.sin(yawDeg * Mth.DEG_TO_RAD), hz = Math.cos(yawDeg * Mth.DEG_TO_RAD);
        float ry = r.yawAt(h.d());
        double rx = -Math.sin(ry * Mth.DEG_TO_RAD), rz = Math.cos(ry * Mth.DEG_TO_RAD);
        int dir = hx * rx + hz * rz >= 0 ? 1 : -1;
        double d = Mth.clamp(h.d() + dir * dist, 0, r.len);
        double[] p = new double[3]; r.at(d, p);
        return BlockPos.containing(p[0], Math.ceil(p[1]), p[2]);
    }

    // ------------------------------------------------------------------ save
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Road r : roads) {
            CompoundTag c = new CompoundTag();
            c.putInt("k", r.kind); c.putString("n", r.nation); c.putString("l", r.label); c.putFloat("w", r.width);
            int n = r.x.length; int[] a = new int[n * 4];
            for (int i = 0; i < n; i++) { a[i * 4] = (int) Math.round(r.x[i] * 2); a[i * 4 + 1] = (int) Math.round(r.y[i] * 4); a[i * 4 + 2] = (int) Math.round(r.z[i] * 2); a[i * 4 + 3] = r.flags[i]; }
            c.put("p", new IntArrayTag(a));
            l.add(c);
        }
        t.put("roads", l);
        return t;
    }
    public static RoadNet load(CompoundTag t, HolderLookup.Provider reg) {
        RoadNet net = new RoadNet();
        ListTag l = t.getList("roads", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i); int[] a = c.getIntArray("p"); int n = a.length / 4;
            double[] x = new double[n], y = new double[n], z = new double[n]; byte[] fl = new byte[n];
            for (int j = 0; j < n; j++) { x[j] = a[j * 4] / 2.0; y[j] = a[j * 4 + 1] / 4.0; z[j] = a[j * 4 + 2] / 2.0; fl[j] = (byte) a[j * 4 + 3]; }
            if (n < 2) continue;
            Road r = new Road(net.roads.size(), c.getInt("k"), c.getString("n"), c.getString("l"), c.getFloat("w"), x, y, z, fl);
            net.roads.add(r); net.indexRoad(r);
        }
        return net;
    }
}
