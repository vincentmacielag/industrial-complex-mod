/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.factions.MapSites;
import net.indcomplex.map.NationMap;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class KeepOut {
    private KeepOut() {}
    private static final int CELL = 128;

    /** A planned rectangle; places of one group belong together and are never a clash with each other. */
    public record Box(String name, String group, int x0, int z0, int x1, int z1) {
        boolean meets(int a, int b, int c, int d) { return x0 <= c && x1 >= a && z0 <= d && z1 >= b; }
    }
    /** A road or rail line: its name, the sites it joins, and legs {x0, z0, x1, z1, half}. */
    public record Way(String name, String a, String b, List<int[]> legs) {}

    private static volatile List<Way> ways;
    private static volatile Map<Long, List<int[]>> grid;

    public static boolean on() { return Lanes.on("fit"); }

    /** Does a map road, highway or rail line run through this x/z box? */
    public static boolean onRoad(int x0, int z0, int x1, int z1) {
        return NationMap.mapMode && onLine(x0, z0, x1, z1);   // the lines exist only on the nations map
    }

    public static boolean onLine(int x0, int z0, int x1, int z1) {
        if (!on()) return false;
        Map<Long, List<int[]>> g = grid();
        var b = new net.minecraft.world.level.levelgen.structure.BoundingBox(x0, 0, z0, x1, 0, z1);
        for (int i = Math.floorDiv(x0, CELL); i <= Math.floorDiv(x1, CELL); i++)
            for (int j = Math.floorDiv(z0, CELL); j <= Math.floorDiv(z1, CELL); j++) {
                List<int[]> l = g.get(key(i, j));
                if (l != null) for (int[] r : l) if (Planned.near(r, b)) return true;
            }
        return false;
    }

    private static long key(int i, int j) { return ((long) i << 32) ^ (j & 0xffffffffL); }

    private static Map<Long, List<int[]>> grid() {
        Map<Long, List<int[]>> g = grid;
        if (g != null) return g;
        synchronized (KeepOut.class) {
            if (grid != null) return grid;
            Map<Long, List<int[]>> m = new HashMap<>();
            for (Way w : ways()) for (int[] r : w.legs())
                for (int i = Math.floorDiv(Math.min(r[0], r[2]) - r[4], CELL); i <= Math.floorDiv(Math.max(r[0], r[2]) + r[4], CELL); i++)
                    for (int j = Math.floorDiv(Math.min(r[1], r[3]) - r[4], CELL); j <= Math.floorDiv(Math.max(r[1], r[3]) + r[4], CELL); j++)
                        m.computeIfAbsent(key(i, j), k -> new ArrayList<>()).add(r);
            return grid = m;
        }
    }

    public static synchronized List<Way> ways() {
        if (ways != null) return ways;
        List<Way> out = new ArrayList<>();
        try {
            NationMap m = NationMap.get();
            for (var l : m.roads) out.add(way(l, 5));
            for (var l : m.rails) out.add(way(l, 3));
            for (var l : net.indcomplex.living.road.LivingRoads.lines()) out.add(way(l, l.id().startsWith("hw") ? 8 : 5));
        } catch (Exception ex) { IndComplex.LOG.error("fit: the lines could not be listed", ex); }
        return ways = List.copyOf(out);
    }

    private static Way way(NationMap.Line l, int half) {
        List<int[]> legs = new ArrayList<>();
        int[][] p = l.pts();
        for (int i = 1; i < p.length; i++) legs.add(new int[]{p[i - 1][0], p[i - 1][1], p[i][0], p[i][1], half});
        return new Way(l.id(), l.a(), l.b(), legs);
    }

    /** Every planned place with a name. Built fresh: only the check and the outpost spot ask. */
    public static List<Box> places() {
        List<Box> out = new ArrayList<>();
        try {
            for (var s : NationMap.get().sites) {
                if (s.kind().equals("area_pad")) continue;
                int w = s.kind().equals("base") ? s.w() : MapSites.sizeFor(s), d = s.kind().equals("base") ? s.d() : w;
                out.add(new Box(s.id(), s.id(), s.x() - w / 2, s.z() - d / 2, s.x() + (w - 1) / 2, s.z() + (d - 1) / 2));
            }
            var o = read("nations_map/areas").getAsJsonObject();
            for (JsonElement e : o.getAsJsonArray("estates")) rect(out, e.getAsJsonObject().get("id").getAsString(), e.getAsJsonObject(), "rect");
            for (JsonElement e : read("plot_districts").getAsJsonArray()) rect(out, "district:" + e.getAsJsonObject().get("id").getAsString(), e.getAsJsonObject(), "area");
            for (JsonElement e : read("pharma_hqs").getAsJsonArray()) {
                JsonObject h = e.getAsJsonObject();
                int x = h.get("cx").getAsInt(), z = h.get("cz").getAsInt(), w = h.get("w").getAsInt() / 2, d = h.get("d").getAsInt() / 2;
                String n = "hq:" + h.get("company").getAsString();
                out.add(new Box(n, n, x - w, z - d, x + w, z + d));
            }
            for (var m : net.indcomplex.mining.MineSites.all()) { int[] b = m.bounds(); add(out, "mine:" + m.id, b[0], b[1], b[2], b[3]); }
            for (var d : net.indcomplex.shipyard.DockDef.list()) { int[] b = d.newWorldBounds(); add(out, "drydock:" + d.id, b[0], b[1], b[2], b[3]); }
            for (var p : net.indcomplex.oil.site.OilPlots.all()) { var b = p.box(); add(out, "oilplot:" + p.id(), b.x0(), b.z0(), b.x1(), b.z1()); }
            for (var a : net.indcomplex.aviation.Airports.all()) add(out, "airport:" + a.id, a.fp[0], a.fp[1], a.fp[2], a.fp[3]);
        } catch (Exception ex) { IndComplex.LOG.error("fit: the places could not be listed", ex); }
        return out;
    }

    private static void add(List<Box> out, String name, int x0, int z0, int x1, int z1) { out.add(new Box(name, name, x0, z0, x1, z1)); }

    private static void rect(List<Box> out, String name, JsonObject o, String k) {
        var a = o.getAsJsonArray(k);
        add(out, name, a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt());
    }

    private static JsonElement read(String name) throws Exception {
        try (InputStream in = KeepOut.class.getResourceAsStream("/data/indcomplex/" + name + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    /** The outposts the map puts beside towns, hamlets and colonies (where the rule puts them now). */
    public static List<Box> outposts() {
        List<Box> out = new ArrayList<>();
        for (var s : NationMap.get().sites) {
            if (!List.of("town", "hamlet", "colony").contains(s.kind())) continue;
            boolean village = s.kind().equals("hamlet") || s.kind().equals("town") && "farming".equals(s.variant());
            int[] b = net.indcomplex.military.Mil.plannedOutpost(s.x(), s.z(), village ? 2 : 1, s.kind().equals("colony") ? 72 : s.kind().equals("hamlet") ? 36 : 52);
            out.add(new Box("outpost:" + s.id(), s.id(), b[0], b[1], b[2], b[3]));
        }
        return out;
    }

    // ---------------------------------------------------------------- the all-pairs test

    /** "A | B" for every two planned places that overlap, and every line through a place it does not serve. */
    public static List<String> clashes(List<Box> boxes, List<Way> lines) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            Box a = boxes.get(i);
            for (int j = i + 1; j < boxes.size(); j++) {
                Box b = boxes.get(j);
                if (!a.group().equals(b.group()) && a.meets(b.x0(), b.z0(), b.x1(), b.z1())) out.add(a.name() + " | " + b.name());
            }
            var box = new net.minecraft.world.level.levelgen.structure.BoundingBox(a.x0(), 0, a.z0(), a.x1(), 0, a.z1());
            for (Way w : lines) {
                if (a.group().equals(w.a()) || a.group().equals(w.b())) continue;
                for (int[] r : w.legs()) if (Planned.near(r, box)) { out.add(a.name() + " | line:" + w.name()); break; }
            }
        }
        return out;
    }

    public static void selfCheck() {
        Checks.add("fit", r -> {
            List<Box> all = new ArrayList<>(places());
            all.addAll(outposts());
            Set<String> known = new HashSet<>();
            try (InputStream in = KeepOut.class.getResourceAsStream("/data/indcomplex/fit/known.txt")) {
                if (in != null) for (String l : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) if (!l.isBlank()) known.add(l.strip());
            }
            List<String> found = clashes(all, ways()), news = found.stream().filter(s -> !known.contains(s)).toList();
            for (String s : news) IndComplex.LOG.info("fit: NEW CLASH {}", s);
            for (String s : known) if (!found.contains(s)) IndComplex.LOG.info("fit: GONE {}", s);
            r.check("places and lines are listed (" + all.size() + " places, " + ways().size() + " lines)", all.size() > 400 && ways().size() > 200);
            r.check("no new clash between planned places (" + found.size() + " found, " + known.size() + " accepted)", news.isEmpty(), news.size() + " new, first " + (news.isEmpty() ? "" : news.get(0)));
            // the test itself: two boxes over each other and a line through one
            var probe = clashes(List.of(new Box("a", "a", 0, 0, 20, 20), new Box("b", "b", 10, 10, 30, 30)), List.of(new Way("l", "x", "y", List.of(new int[]{-10, 5, 40, 5, 3}))));
            r.check("a planted clash is found", probe.equals(List.of("a | b", "a | line:l")), probe);
            r.check("lane fit is on", on());
            var l = ways().get(0).legs().get(0);
            r.check("a map road is kept clear", onLine(l[0] - 2, l[1] - 2, l[0] + 2, l[1] + 2));
            r.check("open sea is free", !onLine(15900, 15900, 15910, 15910));
            r.done();
        });
    }
}
