/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.plan;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class Plan {
    public record Bld(String use, String name, int x, int z, String front, long seed, String func, String shop, boolean sale, int y, Map<String, String> swap) {}
    public record Prop(String kind, int x, int z, String front) {}
    public record Lamp(int x, int y, int z, String facing) {}
    public record Lot(String kind, int x, int z, int w, int d, String front) {}
    public record Car(int x, int z, float yaw, String kind) {}
    public record Person(String kind, int x, int y, int z) {}
    public record Gate(String side, int at, int w) {}
    public record Mark(String kind, int x, int z, int r) {}

    public String nation, kind, variant, name;
    public int w, d;
    public String[] gpal = {}, grows = {}, bpal = {};
    public int[] cells = {}, fills = {};
    public final List<Bld> buildings = new ArrayList<>();
    public final List<Prop> props = new ArrayList<>();
    public final List<Lamp> lamps = new ArrayList<>();
    public final List<Lot> lots = new ArrayList<>();
    public final List<Car> cars = new ArrayList<>();
    public final List<Person> people = new ArrayList<>();
    public final List<Gate> gates = new ArrayList<>();
    public final List<Mark> marks = new ArrayList<>();

    private static final Map<String, List<Plan>> CACHE = new ConcurrentHashMap<>();

    static String dir() { String s = System.getenv("INDC_PLANS"); return s == null || s.isBlank() ? System.getProperty("indc.plans") : s; }

    /** All variants of a nation/kind (dev folder first, else the jar). Empty list = no plan. */
    public static List<Plan> variants(String nation, String kind) {
        return CACHE.computeIfAbsent(nation + "/" + kind + "/" + dir(), k -> {
            List<Plan> out = new ArrayList<>();
            for (char v = 'a'; v <= 'h'; v++) {
                String rel = nation + "/" + kind + "_" + v + ".json";
                try (Reader r = open(rel)) { if (r != null) out.add(parse(r, nation, kind, String.valueOf(v))); }
                catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("plan {} unreadable: {}", rel, e.toString()); }
            }
            return out;
        });
    }
    public static void reload() { CACHE.clear(); }

    private static Reader open(String rel) throws IOException {
        String d = dir();
        if (d != null) { Path p = Paths.get(d, rel); return Files.exists(p) ? Files.newBufferedReader(p, StandardCharsets.UTF_8) : null; }
        InputStream in = Plan.class.getClassLoader().getResourceAsStream("data/indcomplex/plans/" + rel);
        return in == null ? null : new InputStreamReader(in, StandardCharsets.UTF_8);
    }

    static String[] strs(JsonArray a) { String[] o = new String[a.size()]; for (int i = 0; i < o.length; i++) o[i] = a.get(i).getAsString(); return o; }
    static String str(JsonObject o, String k, String def) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def; }
    static int num(JsonObject o, String k, int def) { return o.has(k) && !o.get(k).isJsonNull() ? (int) Math.round(o.get(k).getAsDouble()) : def; }

    static Plan parse(Reader r, String nation, String kind, String variant) {
        JsonObject j = JsonParser.parseReader(r).getAsJsonObject();
        Plan p = new Plan();
        if (num(j, "v", 1) != 1) throw new IllegalArgumentException("plan version " + num(j, "v", 1));
        p.nation = nation; p.kind = kind; p.variant = variant; p.name = str(j, "name", nation);
        p.w = num(j, "w", 0); p.d = num(j, "d", 0);
        if (j.has("ground")) { JsonObject g = j.getAsJsonObject("ground"); p.gpal = strs(g.getAsJsonArray("pal")); p.grows = strs(g.getAsJsonArray("rows")); }
        if (j.has("blocks")) {
            JsonObject b = j.getAsJsonObject("blocks"); p.bpal = strs(b.getAsJsonArray("pal"));
            if (b.has("fills")) { p.fills = flat(b.getAsJsonArray("fills")); }
            p.cells = flat(b.getAsJsonArray("cells"));
        }
        each(j, "buildings", o -> p.buildings.add(new Bld(str(o, "use", "home"), str(o, "name", ""), num(o, "x", 0), num(o, "z", 0), str(o, "front", "south"), o.has("seed") ? o.get("seed").getAsLong() : 0, str(o, "func", ""), str(o, "shop", ""), o.has("sale") && o.get("sale").getAsBoolean(), num(o, "y", 0), swap(o))));
        each(j, "props", o -> p.props.add(new Prop(str(o, "kind", ""), num(o, "x", 0), num(o, "z", 0), str(o, "front", "south"))));
        each(j, "lamps", o -> p.lamps.add(new Lamp(num(o, "x", 0), num(o, "y", 1), num(o, "z", 0), str(o, "facing", "south"))));
        each(j, "lots", o -> p.lots.add(new Lot(str(o, "kind", ""), num(o, "x", 0), num(o, "z", 0), num(o, "w", 11), num(o, "d", 11), str(o, "front", "south"))));
        each(j, "cars", o -> p.cars.add(new Car(num(o, "x", 0), num(o, "z", 0), (float) (o.has("yaw") ? o.get("yaw").getAsDouble() : 0), str(o, "kind", "any"))));
        each(j, "people", o -> p.people.add(new Person(str(o, "kind", "civilian"), num(o, "x", 0), num(o, "y", 1), num(o, "z", 0))));
        each(j, "gates", o -> p.gates.add(new Gate(str(o, "side", "south"), num(o, "at", 0), num(o, "w", 7))));
        each(j, "marks", o -> p.marks.add(new Mark(str(o, "kind", ""), num(o, "x", 0), num(o, "z", 0), num(o, "r", 0))));
        return p;
    }
    /** flat [a,b,c,...] or nested [[a,b,c],[...]] -> flat int array */
    static int[] flat(JsonArray a) { List<Integer> o = new ArrayList<>(); for (JsonElement e : a) { if (e.isJsonArray()) for (JsonElement f : e.getAsJsonArray()) o.add(f.getAsInt()); else o.add(e.getAsInt()); } int[] r = new int[o.size()]; for (int i = 0; i < r.length; i++) r[i] = o.get(i); return r; }
    static Map<String, String> swap(JsonObject o) { Map<String, String> m = new HashMap<>(); if (o.has("swap") && o.get("swap").isJsonObject()) for (var e : o.getAsJsonObject("swap").entrySet()) m.put(e.getKey().replace("minecraft:", ""), e.getValue().getAsString().replace("minecraft:", "")); return m; }
    interface Each { void on(JsonObject o); }
    static void each(JsonObject j, String k, Each f) { if (j.has(k)) for (JsonElement e : j.getAsJsonArray(k)) f.on(e.getAsJsonObject()); }

    /** Problems that stop a plan from being used (empty = fine). */
    public String problem(int size) {
        if (w != size || d != size) return "pad is " + w + "x" + d + ", expected " + size;
        if (grows.length != d) return "ground has " + grows.length + " rows, expected " + d;
        if (gates.isEmpty()) return "no gates";
        return null;
    }
}
