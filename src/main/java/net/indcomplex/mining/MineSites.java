/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.indcomplex.IndComplex;

import java.io.InputStreamReader;
import java.util.*;

public final class MineSites {
    private MineSites() {}

    /** One claim pad: world rectangle, ground level, id. */
    public record Pad(String id, int x0, int z0, int x1, int z1, int y) {}

    public static final class Site {
        public String id, kind, nation, name, mode, rock, profile, rare;
        public String climate() { return switch (nation) { case "red_mesa", "sunreach" -> "arid"; case "tarnfell" -> "snowy"; default -> "temperate"; }; }
        public int x, z, rot, y, y1, cut, depth, a, b, rim;
        /** the world's forest rocks, run together here into groups the boulder test does not know: mossy cobblestone with only land round it */
        public boolean boulders;
        public List<int[]> padUV = new ArrayList<>();   // quarry pads: u, v, y
        public boolean quarry() { return kind.equals("quarry"); }

        public int[] w(int u, int v) {   // local (u,v) -> world {x,z}
            return switch (rot & 3) { case 0 -> new int[]{x + u, z + v}; case 1 -> new int[]{x - v, z + u}; case 2 -> new int[]{x - u, z - v}; default -> new int[]{x + v, z - u}; };
        }
        public int[] local(int wx, int wz) {   // world -> local {u,v}
            return switch (rot & 3) { case 0 -> new int[]{wx - x, wz - z}; case 1 -> new int[]{wz - z, x - wx}; case 2 -> new int[]{x - wx, z - wz}; default -> new int[]{z - wz, wx - x}; };
        }
        /** Local box that holds everything of this site (plus its blend ring), world bounds {x0,z0,x1,z1}. */
        public int[] bounds() {
            int u0, u1, v0, v1;
            if (quarry()) { u0 = -a - 12; u1 = a + 52; v0 = -Math.max(a, b) - 12; v1 = Math.max(a, b) + 12; if (u1 < a + 40) u1 = a + 40; }
            else { u0 = -50; u1 = 100; v0 = -50; v1 = 50; }
            int[] p = w(u0, v0), q = w(u1, v1);
            return new int[]{Math.min(p[0], q[0]), Math.min(p[1], q[1]), Math.max(p[0], q[0]), Math.max(p[1], q[1])};
        }
        /** The claim pads in world coordinates. */
        public List<Pad> pads() {
            List<Pad> out = new ArrayList<>();
            if (quarry()) {
                int k = 0;
                for (int[] p : padUV) { int[] c = w(p[0], p[1]), d = w(p[0] + 15, p[1] + 15); out.add(new Pad(id + "_p" + (++k), Math.min(c[0], d[0]), Math.min(c[1], d[1]), Math.max(c[0], d[0]), Math.max(c[1], d[1]), p[2])); }
            } else {
                int[][] uv = {{-34, -22}, {-34, 7}, {-17, -22}};
                int k = 0;
                for (int[] p : uv) { int[] c = w(p[0], p[1]), d = w(p[0] + 15, p[1] + 15); out.add(new Pad(id + "_p" + (++k), Math.min(c[0], d[0]), Math.min(c[1], d[1]), Math.max(c[0], d[0]), Math.max(c[1], d[1]), y)); }
            }
            return out;
        }
        public boolean inBox(int wx, int wz, int pad) { int[] b = bounds(); return wx >= b[0] - pad && wx <= b[2] + pad && wz >= b[1] - pad && wz <= b[3] + pad; }
        public long claimPrice() { return quarry() ? 80000L : 45000L; }
    }

    public static final Map<String, Double> TOOLS = new HashMap<>();
    public static final Map<String, String> ORES = new LinkedHashMap<>(), RAW = new LinkedHashMap<>();
    public static final Map<String, List<Object[]>> PROFILES = new HashMap<>();   // nation -> [oreKey, weight]
    private static List<Site> SITES;

    /** the ground each mine site is built on (core/Planned) */
    public static List<int[]> plannedFootprints() {
        List<int[]> out = new ArrayList<>();
        for (Site s : all()) {
            boolean q = s.quarry();
            int u0 = q ? -s.a - 12 : -50, u1 = q ? s.a + 52 : 100, v = q ? Math.max(s.a, s.b) + 12 : 50;
            int[] p = turned(s, u0, -v), r = turned(s, u1, v);
            out.add(new int[]{Math.min(p[0], r[0]), Math.min(p[1], r[1]), Math.max(p[0], r[0]), Math.max(p[1], r[1])});
            out.add(MineShed.lot(s));
        }
        return out;
    }
    private static int[] turned(Site s, int u, int v) {
        return switch (s.rot & 3) { case 0 -> new int[]{s.x + u, s.z + v}; case 1 -> new int[]{s.x - v, s.z + u}; case 2 -> new int[]{s.x - u, s.z - v}; default -> new int[]{s.x + v, s.z - u}; };
    }

    public static synchronized List<Site> all() {
        if (SITES != null) return SITES;
        List<Site> out = new ArrayList<>();
        try (var in = MineSites.class.getResourceAsStream("/data/indcomplex/mine_sites.json")) {
            JsonObject o = new Gson().fromJson(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8), JsonObject.class);
            for (var e : o.getAsJsonObject("ores").entrySet()) ORES.put(e.getKey(), e.getValue().getAsString());
            for (var e : o.getAsJsonObject("raw").entrySet()) RAW.put(e.getKey(), e.getValue().getAsString());
            if (o.has("tools")) for (var e : o.getAsJsonObject("tools").entrySet()) TOOLS.put(e.getKey(), e.getValue().getAsDouble());
            for (var e : o.getAsJsonObject("profiles").entrySet()) {
                List<Object[]> l = new ArrayList<>();
                for (JsonElement x : e.getValue().getAsJsonArray()) { JsonArray a = x.getAsJsonArray(); l.add(new Object[]{a.get(0).getAsString(), a.get(1).getAsInt()}); }
                PROFILES.put(e.getKey(), l);
            }
            for (JsonElement el : o.getAsJsonArray("sites")) {
                JsonObject j = el.getAsJsonObject(); Site s = new Site();
                s.id = j.get("id").getAsString(); s.kind = j.get("kind").getAsString(); s.nation = j.get("nation").getAsString(); s.name = j.get("name").getAsString();
                s.x = j.get("x").getAsInt(); s.z = j.get("z").getAsInt(); s.rot = j.get("rot").getAsInt(); s.y = j.get("y").getAsInt(); s.profile = j.get("profile").getAsString();
                s.boulders = j.has("boulders") && j.get("boulders").getAsBoolean();
                if (s.quarry()) {
                    s.depth = j.get("depth").getAsInt(); s.a = j.get("a").getAsInt(); s.b = j.get("b").getAsInt(); s.rock = j.get("rock").getAsString(); s.rim = j.get("rim").getAsInt();
                    for (JsonElement pe : j.getAsJsonArray("pads")) { JsonObject p = pe.getAsJsonObject(); s.padUV.add(new int[]{p.get("u").getAsInt(), p.get("v").getAsInt(), p.get("y").getAsInt()}); }
                } else { s.mode = j.get("mode").getAsString(); s.y1 = j.get("y1").getAsInt(); s.cut = j.get("cut").getAsInt(); s.rare = j.get("rare").getAsString(); }
                out.add(s);
            }
        } catch (Exception e) { IndComplex.LOG.warn("mining: mine_sites.json failed", e); }
        SITES = out;
        return out;
    }

    public static Site byId(String id) { for (Site s : all()) if (s.id.equals(id)) return s; return null; }

    /** The site whose zone (box plus margin) holds this column, or null. */
    public static Site at(int x, int z) { for (Site s : all()) if (s.inBox(x, z, 0)) return s; return null; }
}
