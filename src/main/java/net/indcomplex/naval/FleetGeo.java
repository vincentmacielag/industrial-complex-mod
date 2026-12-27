/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class FleetGeo {
    /** One moving part. {@code door}/{@code stage} = opens as that step of that door, {@code lid} = number of the cell, {@code role} = what aims it. */
    public static final class Elem {
        public String id, part;
        public int parent = -1, after = -1, door = -1, stage, lid = -1;
        public float[] at, axis;
        public float yaw, lo, hi, rest, open, closed, spin;
        public float[][] keys;
        public boolean level;
        public Role role = Role.NONE;
    }
    public enum Role { NONE, GUN, GUN_UP, SMALL, SMALL_UP, LAUNCHER, LAUNCHER_UP }
    /** A door or bay: how many steps it opens in, the box somebody clicks, and whether it closes the way. */
    public record Door(String name, int stages, float[] box, boolean wall) {}

    public final String mesh, hash;
    public final float length, beam, water, deck, height, rackY;
    public final float[] funnel, exit;
    public final float[][] seats, guns;
    public final ShipMissiles.Rack[] racks;
    public final List<Elem> rig = new ArrayList<>();
    public final List<Door> doors = new ArrayList<>();
    /** Cells with a lid, and a box around each field of them. */
    public final int lids;
    public final float[][] lidBox;
    /** Places of the two digits of the ship's number: {digit, right xyz, up xyz, out xyz, foot xyz}. */
    public final float[][] number;
    private final JsonObject json;
    private final java.util.Map<Integer, ShipGeo> geos = new java.util.HashMap<>();

    static FleetGeo load(String mesh) {
        try (var in = FleetGeo.class.getResourceAsStream("/assets/indcomplex/navy/" + mesh + ".json")) {
            if (in == null) throw new IllegalStateException("missing navy/" + mesh + ".json");
            return new FleetGeo(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (java.io.IOException e) { throw new IllegalStateException(mesh, e); }
    }

    private FleetGeo(JsonObject j) {
        json = j;
        mesh = j.get("mesh").getAsString(); hash = j.get("hash").getAsString();
        length = f(j, "length"); water = f(j, "water"); deck = f(j, "deck"); height = f(j, "height"); rackY = f(j, "rackY");
        float b = 0;
        for (float h : row(j.get("half"))) b = Math.max(b, h);
        beam = b * 2;
        funnel = row(j.get("funnel")); exit = row(j.get("exit")); seats = rows(j.get("seats")); guns = rows(j.get("guns")); lids = Math.min(64, j.get("lids").getAsInt());
        JsonArray lb = j.getAsJsonArray("lidBox");
        lidBox = lb == null || lb.isEmpty() ? new float[0][] : lb.get(0).isJsonArray() ? rows(lb) : new float[][]{row(lb)};
        racks = java.util.Arrays.stream(rows(j.get("racks"))).map(r -> new ShipMissiles.Rack(r[0] * 16, r[1] * 16, r[2], (int) r[3], 1)).toArray(ShipMissiles.Rack[]::new);
        List<List<String>> stages = new ArrayList<>();
        for (JsonElement e : j.getAsJsonArray("doors")) {
            JsonObject o = e.getAsJsonObject();
            List<String> l = new ArrayList<>();
            for (JsonElement s : o.getAsJsonArray("stages")) l.add(s.getAsString());
            stages.add(l);
            doors.add(new Door(o.get("name").getAsString(), l.size(), row(o.get("box")), o.get("wall").getAsInt() == 1));
        }
        List<JsonObject> raw = new ArrayList<>();
        for (JsonElement e : j.getAsJsonArray("rig")) raw.add(e.getAsJsonObject());
        List<String> ids = raw.stream().map(o -> o.get("id").getAsString()).toList(), groups = raw.stream().map(o -> o.has("group") ? o.get("group").getAsString() : o.get("id").getAsString()).toList();
        int lid = 0;
        for (int i = 0; i < raw.size(); i++) {
            JsonObject o = raw.get(i);
            Elem e = new Elem();
            e.id = ids.get(i); e.part = o.get("part").getAsString(); e.at = row(o.get("at")); e.axis = row(o.get("axis"));
            e.yaw = f(o, "yaw"); e.lo = f(o, "lo"); e.hi = f(o, "hi"); e.rest = f(o, "rest"); e.open = f(o, "open"); e.closed = f(o, "closed"); e.spin = f(o, "spin");
            e.level = o.has("level") && o.get("level").getAsBoolean();
            if (o.has("keys")) e.keys = rows(o.get("keys"));
            if (o.has("parent")) e.parent = ids.indexOf(o.get("parent").getAsString());
            if (o.has("after")) for (String a : o.getAsJsonObject("after").keySet()) e.after = groups.indexOf(a);
            if (e.part.contains("lid")) e.lid = lid++;
            else if (o.has("open")) for (int d = 0; d < stages.size(); d++) if (stages.get(d).contains(groups.get(i))) { e.door = d; e.stage = stages.get(d).indexOf(groups.get(i)); }
            e.role = switch (e.id) {
                case "gun", "gun2" -> Role.GUN;
                case "gun_barrel", "gun2_barrel" -> Role.GUN_UP;
                case "launcher", "launcher2", "ciws", "ciws_left", "ciws_right", "pantsir", "laser" -> Role.LAUNCHER;
                case "launcher_box", "launcher2_box", "ciws_gun", "ciws_left_gun", "ciws_right_gun", "pantsir_weapons", "laser_head" -> Role.LAUNCHER_UP;
                default -> (e.id.startsWith("deckgun") || e.id.startsWith("gun30") || e.id.startsWith("sidegun"))
                        ? (e.id.endsWith("_barrel") ? Role.SMALL_UP : Role.SMALL) : Role.NONE;
            };
            rig.add(e);
        }
        number = new float[j.getAsJsonArray("number").size()][];
        for (int i = 0; i < number.length; i++) {
            JsonObject o = j.getAsJsonArray("number").get(i).getAsJsonObject();
            float[] n = new float[13];
            n[0] = o.get("digit").getAsInt();
            int k = 1;
            for (String s : new String[]{"right", "up", "out", "at"}) for (float v : row(o.get(s))) n[k++] = v;
            number[i] = n;
        }
    }

    private static float f(JsonObject o, String k) { return o.has(k) ? o.get(k).getAsFloat() : 0; }
    private static float[] row(JsonElement e) { JsonArray a = e.getAsJsonArray(); float[] r = new float[a.size()]; for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsFloat(); return r; }
    private static float[][] rows(JsonElement e) { JsonArray a = e.getAsJsonArray(); float[][] r = new float[a.size()][]; for (int i = 0; i < r.length; i++) r[i] = row(a.get(i)); return r; }

    WarClass.Mount[] mounts() {
        WarClass.Mount[] m = new WarClass.Mount[Math.min(8, guns.length)];
        for (int i = 0; i < m.length; i++) m[i] = new WarClass.Mount((int) guns[i][0], guns[i][1], guns[i][2] - (guns[i][0] == 0 ? 0.9f : 0.5f), guns[i][3]);
        return m;
    }
    /** From the joint of the barrel to the muzzle. */
    public float barrel(int type) { for (float[] g : guns) if ((int) g[0] == type) return g[4]; return 1; }

    /** What can be walked on; open = bit per door that is open. */
    public ShipGeo geo(int open) { var in = net.indcomplex.naval.inside.InsideSolids.of(this); return in == null ? shell(open) : in.geo(open); }
    public synchronized ShipGeo shell(int open) {
        int key = 0;
        for (int i = 0; i < doors.size(); i++) if (doors.get(i).wall && (open >> i & 1) != 0) key |= 1 << i;
        ShipGeo g = geos.get(key);
        if (g != null) return g;
        g = new ShipGeo();
        float[] half = row(json.get("half")), top = row(json.get("top"));
        g.halfLen = length / 2; g.maxY = height; g.half = z -> at(half, z); g.top = z -> at(top, z);
        for (float t : top) g.railTop = Math.max(g.railTop, t + ShipGeo.RAIL_H);
        for (float[] b : rows(json.get("solids"))) g.solids.add(b);
        for (float[] b : rows(json.get("hits"))) g.hits.add(b);
        for (int i = 0; i < doors.size(); i++) { float[] b = doors.get(i).box; if (doors.get(i).wall && (key >> i & 1) == 0) g.solids.add(new float[]{b[0], b[1], b[2] - 0.1f, b[3], b[4], b[5] + 0.1f, 0}); }
        g.ladders = rows(json.get("ladders")); g.ladderZ = row(json.get("hullLadders"));
        geos.put(key, g);
        return g;
    }
    private float at(float[] v, float z) {
        float t = Math.max(0, Math.min(v.length - 1.001f, z + length / 2));
        int i = (int) t;
        return v[i] + (v[i + 1] - v[i]) * (t - i);
    }
}
