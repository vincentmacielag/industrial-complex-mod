/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class SeaLanes {
    private SeaLanes() {}

    private record Lane(List<int[]> pts, double len) {}
    private static final Map<String, Lane> fixed = new ConcurrentHashMap<>();
    private static final Map<String, Lane> added = new ConcurrentHashMap<>();
    private static volatile boolean loaded;

    private static synchronized void load() {
        if (loaded) return;
        try (Reader r = new InputStreamReader(SeaLanes.class.getResourceAsStream("/data/indcomplex/nations_map/lanes.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(r).getAsJsonObject().entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                List<int[]> pts = new ArrayList<>();
                for (JsonElement p : o.getAsJsonArray("pts")) { JsonArray a = p.getAsJsonArray(); pts.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt()}); }
                fixed.put(e.getKey(), new Lane(pts, o.get("len").getAsInt()));
            }
        } catch (Exception ex) { throw new IllegalStateException("lanes.json", ex); }
        loaded = true;
    }

    private static String key(String a, String b) {
        String x = a.substring(a.indexOf(':') + 1), y = b.substring(b.indexOf(':') + 1);
        return x.compareTo(y) < 0 ? x + "|" + y : y + "|" + x;
    }

    private static double sum(List<int[]> pts) {
        double t = 0;
        for (int i = 1; i < pts.size(); i++) t += Math.hypot(pts.get(i)[0] - pts.get(i - 1)[0], pts.get(i)[1] - pts.get(i - 1)[1]);
        return t;
    }

    public static void add(String a, String b, List<int[]> pts) { added.put(key(a, b), new Lane(List.copyOf(pts), sum(pts))); }
    public static void remove(String id) {
        String x = id.substring(id.indexOf(':') + 1);
        added.keySet().removeIf(k -> k.startsWith(x + "|") || k.endsWith("|" + x));
    }
    public static void clearAdded() { added.clear(); }

    public static double distance(double x, double z) {
        load();
        double best = Double.MAX_VALUE;
        for (Map<String, Lane> m : List.of(fixed, added)) for (Lane l : m.values()) for (int i = 1; i < l.pts().size(); i++) {
            int[] a = l.pts().get(i - 1), b = l.pts().get(i);
            double dx = b[0] - a[0], dz = b[1] - a[1], len = dx * dx + dz * dz;
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / len));
            best = Math.min(best, Math.hypot(x - a[0] - t * dx, z - a[1] - t * dz));
        }
        return best;
    }

    private static Lane lane(String a, String b) {
        load();
        Lane l = added.get(key(a, b));
        if (l == null) l = fixed.get(key(a, b));
        return l != null ? l : viaHub(a, b);
    }

    private static Lane viaHub(String a, String b) {
        String x = a.startsWith("port:") ? Places.landingHub(a) : null, y = b.startsWith("port:") ? Places.landingHub(b) : null;
        String hub = x != null && !x.equals(b) ? x : y != null && !y.equals(a) ? y : null;
        if (hub == null) return null;
        Lane first = lane(a, hub), second = lane(hub, b);
        Place h = Places.get(hub);
        if (first == null || second == null || h == null) return null;
        List<int[]> pts = toward(first.pts(), h, true);
        pts.addAll(toward(second.pts(), h, false));
        return new Lane(pts, first.len() + second.len());
    }

    /** A copy of the points that ends (atEnd) or starts at the hub. */
    private static List<int[]> toward(List<int[]> pts, Place hub, boolean atEnd) {
        int[] s = pts.get(0), e = pts.get(pts.size() - 1);
        List<int[]> l = new ArrayList<>(pts);
        boolean startsThere = Math.hypot(s[0] - hub.x(), s[1] - hub.z()) < Math.hypot(e[0] - hub.x(), e[1] - hub.z());
        if (startsThere == atEnd) Collections.reverse(l);
        return l;
    }

    public static boolean has(String a, String b) { return lane(a, b) != null; }

    /** Points {x, z} from a to b. */
    public static List<int[]> path(String a, String b) {
        Place p = Places.get(a), q = Places.get(b);
        if (p == null || q == null) return List.of();
        if (p.type() == Place.Type.PORT && q.type() == Place.Type.PORT) {
            Lane lane = lane(a, b);
            if (lane != null) {
                List<int[]> l = new ArrayList<>(lane.pts());
                if (Math.hypot(l.get(0)[0] - p.x(), l.get(0)[1] - p.z()) > Math.hypot(l.get(0)[0] - q.x(), l.get(0)[1] - q.z())) Collections.reverse(l);
                return l;
            }
        }
        return List.of(new int[]{p.x(), p.z()}, new int[]{q.x(), q.z()});
    }

    /** Length in blocks. */
    public static double length(String a, String b) {
        Place p = Places.get(a), q = Places.get(b);
        if (p == null || q == null || a.equals(b)) return 0;
        if (p.type() == Place.Type.PORT && q.type() == Place.Type.PORT) {
            Lane l = lane(a, b);
            if (l != null) return l.len();
        }
        return Math.hypot(p.x() - q.x(), p.z() - q.z());
    }

    /** The point {x, z} at fraction f (0..1) of the way, for the dot on the map. */
    public static double[] point(List<int[]> pts, double f) {
        if (pts.isEmpty()) return new double[]{0, 0};
        double left = Math.max(0, Math.min(1, f)) * sum(pts);
        for (int i = 1; i < pts.size(); i++) {
            int[] a = pts.get(i - 1), b = pts.get(i);
            double d = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (left <= d && d > 0) return new double[]{a[0] + (b[0] - a[0]) * left / d, a[1] + (b[1] - a[1]) * left / d};
            left -= d;
        }
        return new double[]{pts.get(pts.size() - 1)[0], pts.get(pts.size() - 1)[1]};
    }
}
