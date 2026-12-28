/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import net.indcomplex.core.Lanes;
import net.indcomplex.naval.FleetGeo;
import net.indcomplex.naval.ShipGeo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class InsideSolids {
    public static final String LANE = "shiprooms";
    private static final float WALL = 0.1f;
    static final double STEP = 0.65;

    public final InsidePlan plan;
    /** Walls, floors, furniture: everything that never moves. */
    private final List<float[]> fixed = new ArrayList<>();
    /** The inner walls of each room, only for drawing a ship whose room mesh is missing. */
    public final List<List<float[]>> walls = new ArrayList<>();
    private final Map<Integer, ShipGeo> geos = new ConcurrentHashMap<>();
    private final FleetGeo fleet;

    private static final Map<FleetGeo, InsideSolids> ALL = new ConcurrentHashMap<>();
    public static InsideSolids of(FleetGeo g) {
        if (!Lanes.on(LANE)) return null;
        InsideSolids s = ALL.get(g);
        if (s == null) { InsidePlan p = InsidePlan.of(g.mesh); if (p == null) return null; synchronized (ALL) { s = ALL.computeIfAbsent(g, x -> new InsideSolids(x, p)); } }
        return s;
    }

    /** Builds a walkable ShipGeo with rooms cut out of an arbitrary shell (used by DCS civilian ships). */
    public static ShipGeo applyToShell(String mesh, ShipGeo shell) {
        if (!Lanes.on(LANE) || shell == null) return shell;
        InsidePlan p = InsidePlan.of(mesh);
        if (p == null) return shell;
        InsideSolids sol = new InsideSolids(shell, p);
        ShipGeo g = new ShipGeo();
        g.halfLen = shell.halfLen; g.maxY = shell.maxY; g.railTop = shell.railTop;
        g.half = shell.half; g.top = shell.top; g.ladders = shell.ladders; g.ladderZ = shell.ladderZ; g.gangZ = shell.gangZ;
        g.hits.addAll(shell.hits);
        g.solids.addAll(sol.fixed);
        g.inside = sol;
        return g;
    }

    private InsideSolids(ShipGeo shell, InsidePlan p) {
        fleet = null; plan = p;
        buildFrom(shell.solids, p);
    }

    private InsideSolids(FleetGeo f, InsidePlan p) {
        fleet = f; plan = p;
        int all = (1 << f.doors.size()) - 1;
        buildFrom(f.shell(all).solids, p);
    }

    private void buildFrom(List<float[]> shellSolids, InsidePlan p) {
        List<float[]> holes = new ArrayList<>();
        for (InsidePlan.Room r : p.rooms) holes.addAll(r.cells);
        for (InsidePlan.Door d : p.doors) if (!d.type().equals("hatch")) holes.add(d.b() < 0 ? out(p, d) : inner(p, d));
        for (InsidePlan.Ladder l : p.ladders) if (l.well().length == 4) {
            holes.add(new float[]{l.well()[0], p.rooms.get(l.a()).box[4] - 0.01f, l.well()[1], l.well()[2], l.y1() + (l.hatch() ? 1.85f : 0.01f), l.well()[3]});
            if (l.hatch()) holes.add(new float[]{l.well()[0] - 0.30f, l.y1() - 0.01f, l.well()[1] - 0.30f, l.well()[2] + 0.30f, l.y1() + 1.85f, l.well()[3] + 0.30f});
        }
        List<float[]> outer = new ArrayList<>();
        for (float[] b : shellSolids) cut(b, holes, outer);
        fixed.addAll(outer);
        for (InsidePlan.Room r : p.rooms) {
            List<float[]> mine = new ArrayList<>();
            walls.add(mine);
            for (float[] c : r.cells) {
                List<float[]> w = new ArrayList<>();
                cut(new float[]{c[0] - WALL, c[1] - WALL, c[2] - WALL, c[3] + WALL, c[4] + WALL, c[5] + WALL, 0}, holes, w);
                mine.addAll(w);
                for (float[] b : w) if (outer.stream().noneMatch(o -> holds(o, b))) fixed.add(b);
            }
            for (float[] b : r.platforms) fixed.add(flag(b));
            for (InsidePlan.Fit t : r.fits) if (stands(t)) fixed.add(flag(t.box()));
        }
        // the space under a steep ladder is closed where nobody can stand, and split-level step rooms get a solid upper landing to the doorway
        for (InsidePlan.Ladder l : p.ladders) if (!l.hatch()) {
            for (int i = 0; i < 8; i++) {
                float za = l.z0() + (l.z1() - l.z0()) * i / 8, zb = l.z0() + (l.z1() - l.z0()) * (i + 1) / 8, top = l.at(za) - 0.75f;
                if (top > l.y0() + 0.05f && l.at(za) - l.y0() < 2) fixed.add(new float[]{l.x() - l.w() / 2, l.y0(), Math.min(za, zb), l.x() + l.w() / 2, top, Math.max(za, zb), 0});
            }
            if (l.a() != l.b() && l.well().length == 0) {
                float[] rb = p.rooms.get(l.a()).box;
                float lz0 = l.dir() > 0 ? l.z1() : rb[2], lz1 = l.dir() > 0 ? rb[5] : l.z1();
                if (lz1 - lz0 > 0.05f) fixed.add(new float[]{rb[0], l.y1() - 0.12f, lz0, rb[3], l.y1(), lz1, 0});
            }
        }
        coalesce(fixed);
    }
    private static void coalesce(List<float[]> list) {
        final float EPS = 1e-4f;
        for (int axis : new int[]{0, 2, 1}) {
            int o1 = axis == 0 ? 1 : 0, o2 = axis == 2 ? 1 : 2;
            list.sort((a, b) -> {
                int c = Float.compare(a[6], b[6]); if (c != 0) return c;
                c = Integer.compare(Math.round(a[o1] * 200), Math.round(b[o1] * 200)); if (c != 0) return c;
                c = Integer.compare(Math.round(a[o1 + 3] * 200), Math.round(b[o1 + 3] * 200)); if (c != 0) return c;
                c = Integer.compare(Math.round(a[o2] * 200), Math.round(b[o2] * 200)); if (c != 0) return c;
                c = Integer.compare(Math.round(a[o2 + 3] * 200), Math.round(b[o2 + 3] * 200)); if (c != 0) return c;
                return Float.compare(a[axis], b[axis]);
            });
            int w = 0;
            for (int i = 0; i < list.size(); i++) {
                float[] cur = list.get(i);
                if (w > 0) {
                    float[] prev = list.get(w - 1);
                    if (prev[6] == cur[6]
                            && Math.abs(prev[o1] - cur[o1]) < EPS && Math.abs(prev[o1 + 3] - cur[o1 + 3]) < EPS
                            && Math.abs(prev[o2] - cur[o2]) < EPS && Math.abs(prev[o2 + 3] - cur[o2 + 3]) < EPS
                            && cur[axis] <= prev[axis + 3] + EPS) {
                        prev[axis + 3] = Math.max(prev[axis + 3], cur[axis + 3]);
                        continue;
                    }
                }
                list.set(w++, cur.clone());
            }
            if (w < list.size()) list.subList(w, list.size()).clear();
        }
    }
    /** The place for the helicopter and the boat is only kept free; what stands there has its own body. */
    private static boolean stands(InsidePlan.Fit t) { return !t.name().equals("helicopter") && !t.name().equals("boat"); }
    private static float[] flag(float[] b) { return new float[]{b[0], b[1], b[2], b[3], b[4], b[5], 0}; }
    private static boolean holds(float[] o, float[] b) { return o[0] <= b[0] && o[1] <= b[1] && o[2] <= b[2] && o[3] >= b[3] && o[4] >= b[4] && o[5] >= b[5]; }
    /** A door to the open deck is cut 0.85m outward (clearing sloped stealth alcoves), 0.20m inward into its room, and up to the room ceiling so raised weather decks never block a 1.8m player. */
    private static float[] out(InsidePlan p, InsidePlan.Door d) {
        float[] h = d.hole().clone();
        int outIdx = (d.alongX() ? 0 : 2) + (d.side() > 0 ? 3 : 0);
        int inIdx = (d.alongX() ? 0 : 2) + (d.side() > 0 ? 0 : 3);
        h[outIdx] += d.side() * 0.85f;
        h[inIdx] -= d.side() * 0.20f;
        if (!d.type().equals("big")) {
            float[] room = p.rooms.get(d.a()).box;
            h[4] = Math.max(h[4], Math.min(room[4], h[4] + 0.30f));
        }
        return h;
    }
    /** Interior doors keep their exact width and sill (so closed leaves seal cleanly); tapered rooms get a small 0.08m slice-seam clearance, and ceilings below 1.88m are lifted. */
    private static float[] inner(InsidePlan p, InsidePlan.Door d) {
        float[] h = d.hole().clone();
        InsidePlan.Room ra = p.rooms.get(d.a()), rb = p.rooms.get(d.b());
        if (ra.cells.size() > 1 || rb.cells.size() > 1) {
            int axis = d.alongX() ? 0 : 2;
            h[axis] -= 0.08f;
            h[axis + 3] += 0.08f;
        }
        if (h[4] - h[1] < 1.88f) {
            float[] a = ra.box, b = rb.box;
            float ceil = Math.min(a[4], b[4]);
            if (ceil > h[1] + 1.85f) h[4] = Math.max(h[4], Math.min(ceil, h[1] + 2.0f));
        }
        return h;
    }
    /** box minus all holes. */
    static void cut(float[] box, List<float[]> holes, List<float[]> to) {
        List<float[]> now = new ArrayList<>(List.of(box));
        for (float[] h : holes) {
            if (box[0] >= h[3] || box[3] <= h[0] || box[1] >= h[4] || box[4] <= h[1] || box[2] >= h[5] || box[5] <= h[2]) continue;
            List<float[]> next = new ArrayList<>();
            for (float[] b : now) {
                if (b[0] >= h[3] || b[3] <= h[0] || b[1] >= h[4] || b[4] <= h[1] || b[2] >= h[5] || b[5] <= h[2]) { next.add(b); continue; }
                float[] c = b.clone();
                for (int k : new int[]{1, 0, 2}) {
                    if (c[k] < h[k]) { float[] q = c.clone(); q[k + 3] = h[k]; next.add(q); c[k] = h[k]; }
                    if (c[k + 3] > h[k + 3]) { float[] q = c.clone(); q[k] = h[k + 3]; next.add(q); c[k + 3] = h[k + 3]; }
                }
            }
            now = next;
        }
        for (float[] b : now) if (b[3] - b[0] > 0.004f && b[4] - b[1] > 0.004f && b[5] - b[2] > 0.004f) to.add(b);
    }

    /** The walkable shape with the rooms; open = bit per roller door or bay that is open. */
    public ShipGeo geo(int open) {
        ShipGeo g = geos.get(open);
        if (g != null) return g;
        synchronized (this) {
            g = geos.get(open);
            if (g != null) return g;
            ShipGeo s = fleet.shell(open);
            g = new ShipGeo();
            g.halfLen = s.halfLen; g.maxY = s.maxY; g.railTop = s.railTop; g.half = s.half; g.top = s.top; g.ladders = s.ladders; g.ladderZ = s.ladderZ;
            g.hits.addAll(s.hits);
            g.solids.addAll(fixed);
            for (int i = 0; i < fleet.doors.size(); i++) if ((open >> i & 1) == 0) {
                FleetGeo.Door d = fleet.doors.get(i);
                float[] b = d.box();
                if (d.wall()) g.solids.add(new float[]{b[0], b[1], b[2] - 0.1f, b[3], b[4], b[5] + 0.1f, 0});
                else for (InsidePlan.Door q : plan.doors) if (q.type().equals("big") && meets(q.hole(), b)) { g.solids.add(flag(q.hole())); break; }
            }
            g.inside = this;
            geos.put(open, g);
            return g;
        }
    }
    static boolean meets(float[] a, float[] b) { return a[0] < b[3] && a[3] > b[0] && a[1] < b[4] && a[4] > b[1] && a[2] < b[5] && a[5] > b[2]; }

    /** In a room, a doorway or a ladder well? p = feet. */
    public boolean indoors(double[] p) { return plan.roomAt(p[0], p[1] + 0.05, p[2]) >= 0; }

    // ---------------------------------------------------------------- a body in the ship frame
    private static final double E = 1e-5;
    static boolean hits(float[] b, double x, double y, double z, double hw, double h) {
        return x + hw > b[0] + E && x - hw < b[3] - E && z + hw > b[2] + E && z - hw < b[5] - E && y + h > b[1] + E && y < b[4] - E;
    }
    static boolean free(float[][] boxes, double x, double y, double z, double hw, double h) { for (float[] b : boxes) if (hits(b, x, y, z, hw, h)) return false; return true; }

    /** How far of d it can go along the axis (0 x, 1 y, 2 z). A box it already stands in does not count. */
    private static double go(float[][] boxes, double[] p, double hw, double h, int axis, double d) {
        if (d == 0) return 0;
        for (float[] b : boxes) {
            if (axis != 0 && (p[0] + hw <= b[0] + E || p[0] - hw >= b[3] - E) || axis != 1 && (p[1] + h <= b[1] + E || p[1] >= b[4] - E) || axis != 2 && (p[2] + hw <= b[2] + E || p[2] - hw >= b[5] - E)) continue;
            double lo = axis == 1 ? p[1] : p[axis] - hw, hi = axis == 1 ? p[1] + h : p[axis] + hw;
            if (d > 0) { double g = b[axis] - hi; if (g >= -E && g < d) d = Math.max(0, g); }
            else { double g = b[axis + 3] - lo; if (g <= E && g > d) d = Math.min(0, g); }
        }
        return d;
    }

    /** Result of {@link #move}: STAND, and BUMP = the head met something. */
    static final int STAND = 1, BUMP = 2;
    /**
     * Moves a body from its last place (or null: just come) to p; p is changed to where it really ends.
     * boxes = near fixed boxes with the doors that are shut at the end; doorFrom = index of the first of those.
     */
    int move(float[][] boxes, int doorFrom, double[] p, double[] last, boolean ground, double hw, double h, double vy) {
        double[] q = last;
        if (q == null || Math.abs(p[0] - q[0]) + Math.abs(p[2] - q[2]) > 3 || Math.abs(p[1] - q[1]) > 5) { settle(boxes, doorFrom, p, hw, h); q = p.clone(); }
        else { q = new double[]{q[0], q[1], q[2]}; if (!clear(boxes, doorFrom, q, hw, h)) settle(boxes, doorFrom, q, hw, h); }
        double dx = p[0] - q[0], dy = p[1] - q[1], dz = p[2] - q[2];
        int out = 0;
        double y = go(boxes, q, hw, h, 1, dy);
        if (dy < 0 && y > dy + 1e-7) out |= STAND;
        if (dy > 0 && y < dy - 1e-7) out |= BUMP;
        q[1] += y;
        if (vy <= 0.1 && (out & STAND) == 0 && go(boxes, q, hw, h, 1, -0.03) > -0.03) out |= STAND;
        double[] a = q.clone();
        slide(boxes, a, hw, h, dx, dz);
        if ((Math.abs(a[0] - q[0] - dx) > 1e-7 || Math.abs(a[2] - q[2] - dz) > 1e-7) && (ground || (out & STAND) != 0) && dy <= 0.01) {
            double best = far(a, q);
            for (double lift : new double[]{0.16, 0.24, 0.32, 0.40, 0.48, 0.56, STEP}) {
                double[] s = q.clone();
                double up = go(boxes, s, hw, h, 1, lift);
                s[1] += up;
                slide(boxes, s, hw, h, dx, dz);
                s[1] += go(boxes, s, hw, h, 1, -up);
                double f = far(s, q);
                if (f > best + 1e-6) { a = s; best = f; out |= STAND; }
            }
        }
        for (InsidePlan.Ladder l : plan.ladders) if (!l.hatch() && l.over(a[0], a[1], a[2])) {
            double ry = l.at(a[2]), d = ry - a[1];
            if (d > 0.76 || d < -0.65 || d < 0 && (!(ground || (out & STAND) != 0) || vy > 0.1)) continue;
            double m = go(boxes, a, hw, h, 1, d);
            if (d > 0 && m < d - 0.02) { a[0] = q[0]; a[2] = q[2]; a[1] += Math.min(0, m); out |= STAND; }   // no room for the head: stay
            else { a[1] += m; out |= STAND; }
        }
        p[0] = a[0]; p[1] = a[1]; p[2] = a[2];
        return out;
    }
    private static double far(double[] a, double[] q) { double x = a[0] - q[0], z = a[2] - q[2]; return x * x + z * z; }
    private static void slide(float[][] boxes, double[] a, double hw, double h, double dx, double dz) {
        boolean zFirst = Math.abs(dz) > Math.abs(dx);
        if (zFirst) a[2] += go(boxes, a, hw, h, 2, dz);
        a[0] += go(boxes, a, hw, h, 0, dx);
        if (!zFirst) a[2] += go(boxes, a, hw, h, 2, dz);
    }
    private static boolean clear(float[][] boxes, int n, double[] p, double hw, double h) { for (int i = 0; i < n; i++) if (hits(boxes[i], p[0], p[1], p[2], hw, h)) return false; return true; }
    /** Somebody who appears inside a box is put beside it, the shortest way; onto it when it is low. */
    static void settle(float[][] boxes, int n, double[] p, double hw, double h) {
        for (int pass = 0; pass < 4; pass++) {
            double top = -1e9;
            for (int i = 0; i < n; i++) {
                float[] b = boxes[i];
                if (hits(b, p[0], p[1], p[2], hw, h) && b[4] - p[1] <= STEP) top = Math.max(top, b[4]);
            }
            if (top > p[1] && free(boxes, p[0], top, p[2], hw, h)) { p[1] = top; return; }
            boolean any = false;
            for (int i = 0; i < n; i++) {
                float[] b = boxes[i];
                if (!hits(b, p[0], p[1], p[2], hw, h)) continue;
                any = true;
                if (b[4] - p[1] <= STEP && free(boxes, p[0], b[4], p[2], hw, h)) { p[1] = b[4]; continue; }
                double a0 = p[0] + hw - b[0], a1 = b[3] - p[0] + hw, c0 = p[2] + hw - b[2], c1 = b[5] - p[2] + hw, m = Math.min(Math.min(a0, a1), Math.min(c0, c1));
                if (m == a0) p[0] -= a0; else if (m == a1) p[0] += a1; else if (m == c0) p[2] -= c0; else p[2] += c1;
            }
            if (!any) return;
        }
    }

    /** The free place to stand in this room nearest to x, z. */
    double[] clearest(InsidePlan.Room r, double x, double y, double z) {
        float[][] all = fixed.toArray(float[][]::new);
        for (double d = 0; d < 5; d += 0.15) for (int i = 0; i < 16; i++) {
            double px = x + Math.sin(i * Math.PI / 8) * d, pz = z + Math.cos(i * Math.PI / 8) * d;
            if (plan.roomAt(px, y + 0.1, pz) == r.index && free(all, px, y, pz, 0.3, 1.8)) return new double[]{px, y, pz};
        }
        return new double[]{x, y, z};
    }
    private final Map<String, float[]> places = new ConcurrentHashMap<>();
    public float[] crewPlace(String use, int who) {
        float[] f = places.computeIfAbsent(use + who, k -> {
            float[][] all = fixed.toArray(float[][]::new);
            if ("pilot".equals(use)) return pilotSpot(all);
            if ("flightops".equals(use)) {
                List<InsidePlan.Station> hs = new ArrayList<>();
                for (InsidePlan.Station q : plan.stations) if (q.use().equals("hangar") && q.room() >= 0) hs.add(q);
                // On twin-hangar ships place Air Boss in the 2nd hangar bay (or at the hangar control station)
                for (int idx = hs.size() - 1; idx >= 0; idx--) {
                    float[] spot = stationSpot(all, hs.get(idx), 0);
                    if (spot != null) return spot;
                }
                for (String fb : new String[]{"map", "damage"}) {
                    float[] spot = findUse(all, fb, 0);
                    if (spot != null) return spot;
                }
                return new float[0];
            }
            float[] spot = findUse(all, use, 0);
            if (spot != null) return spot;
            if ("radar".equals(use)) {
                spot = findUse(all, "radio", 0);
                if (spot != null) return spot;
                spot = findUse(all, "combat", 1);
                if (spot != null) return spot;
            }
            return new float[0];
        });
        return f.length == 0 ? null : f;
    }
    /** Stands the Naval Aviator right beside the stowed helicopter inside the hangar bay (or at the hangar bench). */
    private float[] pilotSpot(float[][] all) {
        for (InsidePlan.Room r : plan.rooms) {
            if (!r.kind.equals("hangar")) continue;
            for (InsidePlan.Fit fit : r.fits) {
                if (!fit.name().equals("helicopter")) continue;
                float[] b = fit.box();
                float y = r.box[1];
                double cx = (b[0] + b[3]) / 2.0, cz = (b[2] + b[5]) / 2.0;
                double[][] tries = {
                        {b[3] + 0.55, cz + 0.8}, {b[0] - 0.55, cz + 0.8},
                        {b[3] + 0.55, cz - 0.8}, {b[0] - 0.55, cz - 0.8},
                        {cx, b[5] + 0.65}, {cx + 0.9, b[5] + 0.65}, {cx - 0.9, b[5] + 0.65},
                        {cx, b[2] - 0.65}
                };
                for (double[] t : tries) {
                    if (plan.roomAt(t[0], y + 0.1, t[1]) != r.index) continue;
                    if (!free(all, t[0], y + 0.01, t[1], 0.28, 1.8) || free(all, t[0], y - 0.05, t[1], 0.05, 0.05)) continue;
                    float yaw = (float) Math.toDegrees(Math.atan2(t[0] - cx, cz - t[1]));
                    return new float[]{(float) t[0], y, (float) t[1], yaw, r.index};
                }
            }
        }
        return findUse(all, "hangar", 0) != null ? findUse(all, "hangar", 0) : new float[0];
    }
    private float[] findUse(float[][] all, String use, int skip) {
        int seen = 0;
        for (InsidePlan.Station q : plan.stations) if (q.use().equals(use) && q.room() >= 0) {
            if (seen++ < skip) continue;
            float[] spot = stationSpot(all, q, skip);
            if (spot != null) return spot;
        }
        return null;
    }
    private float[] stationSpot(float[][] all, InsidePlan.Station q, int angleOffset) {
        InsidePlan.Room r = plan.rooms.get(q.room());
        for (float y : r.platforms.isEmpty() ? new float[]{r.box[1]} : new float[]{r.platforms.get(0)[4], r.box[1]})
            for (float d = 0.55f; d < 1.5f; d += 0.15f)
                for (int k = 0; k < 16; k++) {
                    int i = (k + angleOffset * 4) & 15;
                    double a = i * Math.PI / 8, x = q.x() + Math.sin(a) * d, z = q.z() - Math.cos(a) * d;
                    if (plan.roomAt(x, y + 0.1, z) != r.index || !free(all, x, y + 0.01, z, 0.28, 1.8) || free(all, x, y - 0.05, z, 0.05, 0.05)) continue;
                    if (ray(all, new double[]{x, y + 1.6, z}, new double[]{q.x(), q.y(), q.z()}) < 0.6) continue;
                    return new float[]{(float) x, y, (float) z, (float) Math.toDegrees(Math.atan2(x - q.x(), q.z() - z)), r.index};
                }
        return null;
    }

    /** How far a look from a to b (0..1) gets before it meets one of the boxes. */
    static double ray(float[][] boxes, double[] a, double[] b) {
        double best = 1;
        for (float[] x : boxes) { double t = ray(x, a, b); if (t >= 0 && t < best) best = t; }
        return best;
    }
    /** -1 = missed; 0 = starts inside. */
    static double ray(float[] x, double[] a, double[] b) {
        double t0 = 0, t1 = 1;
        for (int k = 0; k < 3; k++) {
            double d = b[k] - a[k];
            if (Math.abs(d) < 1e-9) { if (a[k] < x[k] || a[k] > x[k + 3]) return -1; continue; }
            double u = (x[k] - a[k]) / d, v = (x[k + 3] - a[k]) / d;
            t0 = Math.max(t0, Math.min(u, v)); t1 = Math.min(t1, Math.max(u, v));
        }
        return t0 <= t1 ? t0 : -1;
    }
}
