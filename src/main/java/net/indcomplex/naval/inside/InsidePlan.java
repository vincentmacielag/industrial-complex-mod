/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The rooms of one big ship: assets/indcomplex/navy/inside_&lt;mesh&gt;.json, made by tools/mesh/navy_inside_plan.py (change rooms only there).
 * Ship frame in blocks: x = left, y = up from the keel, z = bow. Read on both sides, never changed.
 */
public final class InsidePlan {
    public record Fit(String name, float[] box) {}
    /** Something to use: what it does and the point somebody looks at. room -1 = on the open deck. */
    public record Station(String use, float x, float y, float z, int room, int index) {}
    public static final class Room {
        public String id, kind, name;
        public int section, index;
        public float[] box;
        /** The clear space cut into slices where the room follows the hull. */
        public final List<float[]> cells = new ArrayList<>();
        public final List<Fit> fits = new ArrayList<>();
        /** Walkways over a pit (boxes). */
        public final List<float[]> platforms = new ArrayList<>();
        public final List<float[]> lamps = new ArrayList<>();
    }
    /** type wt, joiner, open, big or hatch. a, b, swing = rooms (-1 outside, swing -1 = none). bit = its place in the ship's door state, -1 = never closes. side = the way out of room a along the axis. */
    public record Door(String id, String type, int a, int b, boolean alongX, float[] at, float w, float[] hole, int swing, int hinge, int side, int bit) {
        public boolean closes() { return bit >= 0; }
        public boolean watertight() { return type.equals("wt") || type.equals("hatch"); }
    }
    /** From z0 at y0 up to z1 at y1. hatch = straight up. */
    public record Ladder(String id, boolean hatch, int a, int b, float x, float w, float z0, float y0, float z1, float y1, int dir, float[] well) {
        public float at(double z) { return (float) (y0 + (y1 - y0) * Math.max(0, Math.min(1, (z - z0) / (z1 - z0)))); }
        public boolean over(double px, double pz) { return over(px, y0, pz); }
        public boolean over(double px, double py, double pz) {
            return Math.abs(px - x) <= w / 2 + 0.12 && pz >= Math.min(z0, z1) - 0.06 && pz <= Math.max(z0, z1) + 0.06;
        }
    }

    public final String ship, mesh;
    public final List<Room> rooms = new ArrayList<>();
    public final List<Door> doors = new ArrayList<>();
    public final List<Ladder> ladders = new ArrayList<>();
    public final List<Station> stations = new ArrayList<>();
    /** Holes in inner walls behind the glass, with their room. */
    public final List<float[]> windows = new ArrayList<>();
    public final List<Integer> windowRoom = new ArrayList<>();
    /** Doors with a bit, in the order of the bits; the hatches come last. */
    public final Door[] closing;

    private static final Map<String, Optional<InsidePlan>> ALL = new ConcurrentHashMap<>();
    public static InsidePlan of(String mesh) { return ALL.computeIfAbsent(mesh, InsidePlan::load).orElse(null); }

    private static Optional<InsidePlan> load(String mesh) {
        try (var in = InsidePlan.class.getResourceAsStream("/assets/indcomplex/navy/inside_" + mesh + ".json")) {
            return in == null ? Optional.empty() : Optional.of(new InsidePlan(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject()));
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.error("rooms of {}", mesh, e); return Optional.empty(); }
    }

    private InsidePlan(JsonObject j) {
        ship = j.get("ship").getAsString(); mesh = j.get("mesh").getAsString();
        for (JsonElement e : j.getAsJsonArray("rooms")) {
            JsonObject o = e.getAsJsonObject();
            Room r = new Room();
            r.index = rooms.size(); r.id = str(o, "id"); r.kind = str(o, "kind"); r.name = str(o, "name"); r.section = o.get("section").getAsInt(); r.box = row(o.get("box"));
            slices(r, o.has("half") ? rows(o.get("half")) : null);
            if (o.has("fit")) for (JsonElement f : o.getAsJsonArray("fit")) { JsonArray a = f.getAsJsonArray(); float[] b = new float[6]; for (int i = 0; i < 6; i++) b[i] = a.get(i + 1).getAsFloat(); r.fits.add(new Fit(a.get(0).getAsString(), b)); }
            rooms.add(r);
            if (o.has("stations")) for (JsonElement s : o.getAsJsonArray("stations")) station(s.getAsJsonObject(), r.index);
        }
        if (j.has("outside")) for (JsonElement s : j.getAsJsonArray("outside")) station(s.getAsJsonObject(), -1);
        int bit = 0;
        for (JsonElement e : j.getAsJsonArray("doors")) {
            JsonObject o = e.getAsJsonObject();
            String type = str(o, "type");
            float[] hole = row(o.get("hole"));
            int a = room(str(o, "a"));
            boolean x = str(o, "axis").equals("x");
            float[] box = rooms.get(a).box;
            float mid = x ? (hole[0] + hole[3]) / 2 : (hole[2] + hole[5]) / 2, rm = x ? (box[0] + box[3]) / 2 : (box[2] + box[5]) / 2;
            boolean closes = !type.equals("open") && !type.equals("big");
            doors.add(new Door(str(o, "id"), type, a, room(str(o, "b")), x, row(o.get("at")), o.get("w").getAsFloat(), hole, closes ? room(str(o, "swing")) : -1,
                    o.has("hinge") && !o.get("hinge").isJsonNull() ? o.get("hinge").getAsInt() : -1, mid > rm ? 1 : -1, closes ? bit++ : -1));
        }
        for (JsonElement e : j.getAsJsonArray("ladders")) {
            JsonObject o = e.getAsJsonObject();
            float[] w = row(o.get("well"));
            Ladder l = new Ladder(str(o, "id"), str(o, "type").equals("hatch"), room(str(o, "a")), room(str(o, "b")), o.get("x").getAsFloat(), o.get("w").getAsFloat(), o.get("z0").getAsFloat(), o.get("y0").getAsFloat(),
                    o.get("z1").getAsFloat(), o.get("y1").getAsFloat(), o.get("dir").getAsInt(), w);
            ladders.add(l);
            if (l.hatch) doors.add(new Door(l.id, "hatch", l.a, l.b, false, new float[]{l.x, l.y1, (w[1] + w[3]) / 2}, w[2] - w[0], new float[]{w[0], l.y1 - 0.12f, w[1], w[2], l.y1, w[3]}, -1, l.dir < 0 ? 1 : -1, 1, bit++));
            else if (l.a == l.b) for (JsonElement q : j.getAsJsonArray("rooms")) if (str(q.getAsJsonObject(), "id").equals(rooms.get(l.a).id) && q.getAsJsonObject().has("platforms"))
                for (float[] p : rows(q.getAsJsonObject().get("platforms"))) rooms.get(l.a).platforms.add(new float[]{p[0], l.y1 - 0.1f, p[1], p[2], l.y1, p[3]});
        }
        closing = doors.stream().filter(Door::closes).toArray(Door[]::new);
        if (bit > CREW) throw new IllegalStateException("too many doors");
        for (JsonElement e : j.getAsJsonArray("windows")) window(e.getAsJsonObject());
        for (JsonElement e : j.getAsJsonArray("lamps")) { JsonObject o = e.getAsJsonObject(); int r = room(str(o, "room")); if (r >= 0) rooms.get(r).lamps.add(row(o.get("at"))); }
    }
    /** First of the four bits after the doors that say which crew is hired. */
    public static final int CREW = 56;

    private void station(JsonObject o, int room) { float[] p = row(o.get("at")); stations.add(new Station(str(o, "use"), p[0], p[1], p[2], room, stations.size())); }
    private void window(JsonObject o) {
        int r = room(str(o, "room"));
        if (r < 0) return;
        float[] b = rooms.get(r).box;
        String f = str(o, "face");
        float y0 = o.get("y0").getAsFloat(), y1 = o.get("y1").getAsFloat();
        float[] w = switch (f) {
            case "front" -> new float[]{o.get("x0").getAsFloat(), y0, b[5] - 0.02f, o.get("x1").getAsFloat(), y1, b[5] + 0.3f};
            case "left" -> new float[]{b[3] - 0.02f, y0, o.get("z0").getAsFloat(), b[3] + 0.3f, y1, o.get("z1").getAsFloat()};
            case "right" -> new float[]{b[0] - 0.3f, y0, o.get("z0").getAsFloat(), b[0] + 0.02f, y1, o.get("z1").getAsFloat()};
            default -> null;
        };
        if (w == null) {   // a slanting front corner: one hole for each slice
            float x0 = o.get("x0").getAsFloat(), z0 = o.get("z0").getAsFloat(), x1 = o.get("x1").getAsFloat(), z1 = o.get("z1").getAsFloat();
            for (int i = 0; i < 6; i++) {
                float xa = x0 + (x1 - x0) * i / 6, xb = x0 + (x1 - x0) * (i + 1) / 6, za = z0 + (z1 - z0) * i / 6, zb = z0 + (z1 - z0) * (i + 1) / 6;
                windows.add(new float[]{Math.min(xa, xb) - 0.3f, y0, Math.min(za, zb), Math.max(xa, xb) + 0.3f, y1, Math.max(za, zb) + 0.02f}); windowRoom.add(r);
            }
            return;
        }
        windows.add(w); windowRoom.add(r);
    }
    private static void slices(Room r, float[][] half) {
        float[] b = r.box;
        if (half == null) { r.cells.add(b); return; }
        int n = Math.max(1, Math.round((b[5] - b[2]) / 0.5f));
        for (int i = 0; i < n; i++) {
            float z0 = b[2] + (b[5] - b[2]) * i / n, z1 = b[2] + (b[5] - b[2]) * (i + 1) / n, h = Math.min(at(half, z0), at(half, z1));
            for (float[] k : half) if (k[0] > z0 && k[0] < z1) h = Math.min(h, k[1]);
            float x0 = Math.max(b[0], -h), x1 = Math.min(b[3], h);
            if (x1 > x0) r.cells.add(new float[]{x0, b[1], z0, x1, b[4], z1});
        }
    }
    private static float at(float[][] h, float z) {
        if (z <= h[0][0]) return h[0][1];
        for (int i = 1; i < h.length; i++) if (z <= h[i][0]) { float t = (z - h[i - 1][0]) / (h[i][0] - h[i - 1][0]); return h[i - 1][1] + (h[i][1] - h[i - 1][1]) * t; }
        return h[h.length - 1][1];
    }

    public int room(String id) { for (Room r : rooms) if (r.id.equals(id)) return r.index; return -1; }
    /** The room around this point (feet or eye), -1 = none: open deck, sea, or inside a wall. */
    public int roomAt(double x, double y, double z) {
        for (Room r : rooms) if (in(r.box, x, y, z)) for (float[] c : r.cells) if (in(c, x, y, z)) return r.index;
        for (Door d : doors) if (!d.type.equals("hatch") && in(d.hole, x, y, z)) return d.a;
        for (Ladder l : ladders) if (l.well.length == 4 && x > l.well[0] && x < l.well[2] && z > l.well[1] && z < l.well[3] && y >= rooms.get(l.a).box[4] - 0.01 && y < l.y1) return l.a;
        return -1;
    }
    /** True if the point lies inside any room cell, doorway, or ladder shaft/well (each inflated by margin). */
    public boolean inInterior(double x, double y, double z, double margin) {
        for (Room r : rooms) if (inInflated(r.box, x, y, z, margin)) for (float[] c : r.cells) if (inInflated(c, x, y, z, margin)) return true;
        for (Door d : doors) if (!d.type.equals("hatch") && inInflated(d.hole, x, y, z, margin)) return true;
        for (Ladder l : ladders) {
            if (l.well.length == 4) {
                double yLo = Math.min(l.y0, rooms.get(l.a).box[4] - 0.01) - margin;
                double yHi = l.b < 0 ? l.y1 - 0.01 : l.y1 + margin;
                if (x >= l.well[0] - margin && x <= l.well[2] + margin && z >= l.well[1] - margin && z <= l.well[3] + margin && y >= yLo && y <= yHi) return true;
            }
            if (!l.hatch) {
                double zLo = Math.min(l.z0, l.z1) - margin, zHi = Math.max(l.z0, l.z1) + margin;
                if (x >= l.x - l.w / 2 - margin && x <= l.x + l.w / 2 + margin && z >= zLo && z <= zHi && y >= l.y0 - margin && y <= l.y1 + margin) return true;
            }
        }
        return false;
    }
    static boolean in(float[] b, double x, double y, double z) { return x > b[0] && x < b[3] && y >= b[1] && y < b[4] && z > b[2] && z < b[5]; }
    private static boolean inInflated(float[] b, double x, double y, double z, double m) { return x >= b[0] - m && x <= b[3] + m && y >= b[1] - m && y <= b[4] + m && z >= b[2] - m && z <= b[5] + m; }

    private static String str(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : ""; }
    private static float[] row(JsonElement e) { JsonArray a = e.getAsJsonArray(); float[] r = new float[a.size()]; for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsFloat(); return r; }
    private static float[][] rows(JsonElement e) { JsonArray a = e.getAsJsonArray(); float[][] r = new float[a.size()][]; for (int i = 0; i < r.length; i++) r[i] = row(a.get(i)); return r; }
}
