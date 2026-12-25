/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.indcomplex.IndComplex;
import net.minecraft.server.level.ServerLevel;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class NationMap {
    public static final int N = 4096, CELL = 8, ORG = -16384, BORDER = 16000;
    private static final String DIR = "/data/indcomplex/nations_map/";

    public record Site(String id, String kind, String nation, String variant, int x, int z, int y, int size, int rot, String name, int w, int d, int landmass, int[] harbour) {}   // harbour = {x, z, direction 0-3 N E S W} or null
    public record Line(String id, String nation, String kind, String a, String b, int[][] pts) {}

    public final List<Site> sites = new ArrayList<>();
    public final Map<String, Site> byId = new HashMap<>();
    public final List<Line> roads = new ArrayList<>();
    public final List<Line> rails = new ArrayList<>();
    public List<Line> rails() { return rails; }

    /** Where an outside road joins a pad: side "north"/"east"/"south"/"west", at = block offset along that side from the pad's north-west corner, w = road width, (x, z) = world point. */
    public record Gate(String side, int at, int w, int x, int z) {}
    public List<Gate> gates(String siteId) {
        List<Gate> out = new ArrayList<>(); Site st = byId.get(siteId); if (st == null) return out;
        int hw = st.w() / 2, hd = st.d() / 2;
        for (Line r : roads) {
            int[] p = r.a().equals(siteId) ? r.pts()[0] : r.b().equals(siteId) ? r.pts()[r.pts().length - 1] : null;
            if (p == null) continue;
            int dx = p[0] - st.x(), dz = p[1] - st.z();
            String side; int at;
            if (Math.abs(dx) * hd >= Math.abs(dz) * hw) { side = dx >= 0 ? "east" : "west"; at = Math.max(4, Math.min(2 * hd - 4, dz + hd)); }
            else { side = dz >= 0 ? "south" : "north"; at = Math.max(4, Math.min(2 * hw - 4, dx + hw)); }
            out.add(new Gate(side, at, r.kind().equals("track") ? 5 : 9, p[0], p[1]));
        }
        return out;
    }
    public final List<String> nationIds = new ArrayList<>();   // index 1.. in the nation raster (0 = neutral)
    public int spawnX, spawnZ, spawnY = 70;
    private byte[] height, nation;

    /** Set by the server when it starts in a map world: lets common code (territory lookups) ask without a level. */
    public static volatile boolean mapMode;
    private static NationMap INSTANCE;
    public static synchronized NationMap get() {
        if (INSTANCE == null) { NationMap m = new NationMap(); m.load(); INSTANCE = m; }
        return INSTANCE;
    }

    /** True when the world is generated from the nations map (checked on the generator, so it also works on a dedicated server). */
    public static boolean active(ServerLevel lv) {
        return lv.getChunkSource().getGenerator().getBiomeSource() instanceof NationsBiomeSource;
    }
    /** The loaded map in an active world, else null. */
    public static NationMap of(ServerLevel lv) { return lv != null && active(lv) ? get() : null; }

    private void load() {
        try {
            height = readGray(DIR + "height.png"); nation = readGray(DIR + "nation.png");
            try (InputStream in = NationMap.class.getResourceAsStream(DIR + "map.json")) {
                JsonObject o = new Gson().fromJson(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8), JsonObject.class);
                if (o.has("main_landmass")) mainLand = o.get("main_landmass").getAsInt();
                JsonArray sp = o.getAsJsonArray("spawn");
                spawnX = sp.get(0).getAsInt(); spawnZ = sp.get(1).getAsInt(); spawnY = sp.get(2).getAsInt();
                for (JsonElement e : o.getAsJsonArray("nations")) nationIds.add(e.getAsString());
                for (JsonElement e : o.getAsJsonArray("sites")) {
                    JsonObject s = e.getAsJsonObject();
                    Site st = new Site(s.get("id").getAsString(), s.get("kind").getAsString(), s.get("nation").getAsString(), s.has("variant") ? s.get("variant").getAsString() : "",
                            s.get("x").getAsInt(), s.get("z").getAsInt(), s.get("y").getAsInt(), s.get("size").getAsInt(), s.has("rot") ? s.get("rot").getAsInt() : 0, s.get("name").getAsString(),
                            s.has("w") ? s.get("w").getAsInt() : s.get("size").getAsInt(), s.has("d") ? s.get("d").getAsInt() : s.get("size").getAsInt(),
                            s.has("landmass") ? s.get("landmass").getAsInt() : 0, harbourOf(s));
                    sites.add(st); byId.put(st.id(), st);
                }
                readLines(o.getAsJsonArray("roads"), roads); readLines(o.getAsJsonArray("rails"), rails);
            }
            IndComplex.LOG.info("nations map: {} sites, {} roads, {} rails", sites.size(), roads.size(), rails.size());
        } catch (Exception ex) { throw new IllegalStateException("nations map data missing or broken", ex); }
    }
    private static int[] harbourOf(JsonObject s) {
        if (!s.has("harbour") || s.get("harbour").isJsonNull()) return null;
        JsonArray h = s.getAsJsonArray("harbour");
        return new int[]{h.get(0).getAsInt(), h.get(1).getAsInt(), "NESW".indexOf(h.get(2).getAsString())};
    }
    /** True when two sites (ids) stand on the same landmass, i.e. a road can connect them without a ship. Unknown ids: false. */
    public boolean sameLand(String a, String b) {
        Site x = byId.get(a), y = byId.get(b);
        if (a != null && a.equals("spawn")) x = new Site("spawn", "spawn", null, "", 0, 0, 70, 0, 0, "spawn", 0, 0, mainLandmass(), null);
        if (b != null && b.equals("spawn")) y = new Site("spawn", "spawn", null, "", 0, 0, 70, 0, 0, "spawn", 0, 0, mainLandmass(), null);
        return x != null && y != null && roadGroup(x.landmass()) == roadGroup(y.landmass());
    }
    /** The landmass id that trucks compare: bridged islands share one (nations_map/highways.json). */
    public int roadGroup(int landmass) { return net.indcomplex.living.road.LivingRoads.group(landmass); }
    public int mainLandmass() { return mainLand; }
    /** Landmass id of a site, 0 when unknown. */
    public int landmassOf(String id) { Site s = byId.get(id); return s == null ? 0 : s.landmass(); }
    private int mainLand;
    private static void readLines(JsonArray a, List<Line> out) {
        for (JsonElement e : a) {
            JsonObject r = e.getAsJsonObject(); JsonArray p = r.getAsJsonArray("pts"); int[][] pts = new int[p.size()][2];
            for (int i = 0; i < pts.length; i++) { pts[i][0] = p.get(i).getAsJsonArray().get(0).getAsInt(); pts[i][1] = p.get(i).getAsJsonArray().get(1).getAsInt(); }
            out.add(new Line(r.get("id").getAsString(), r.get("nation").getAsString(), r.get("kind").getAsString(), r.get("a").getAsString(), r.get("b").getAsString(), pts));
        }
    }
    private static byte[] readGray(String path) throws Exception {
        try (InputStream in = NationMap.class.getClassLoader().getResourceAsStream(path.substring(1))) {
            BufferedImage img = ImageIO.read(in);
            if (img.getWidth() != N || img.getHeight() != N) throw new IllegalStateException(path + " is " + img.getWidth() + "x" + img.getHeight());
            byte[] out = new byte[N * N];
            var r = img.getRaster();
            int[] row = new int[N];
            for (int j = 0; j < N; j++) { r.getSamples(0, j, N, 1, 0, row); for (int i = 0; i < N; i++) out[j * N + i] = (byte) row[i]; }
            return out;
        }
    }

    // ------------------------------------------------------------------ queries (all pure functions of x, z)
    private static double cellF(double w) { return (w - ORG) / CELL - 0.5; }
    /** Terrain surface height (blocks, fractional) at a block column: bilinear between cell centres. Outside the map: deep ocean. */
    public double heightAt(double x, double z) {
        double fx = cellF(x), fz = cellF(z);
        int i = (int) Math.floor(fx), j = (int) Math.floor(fz);
        double tx = fx - i, tz = fz - j;
        double h00 = hc(i, j), h10 = hc(i + 1, j), h01 = hc(i, j + 1), h11 = hc(i + 1, j + 1);
        return (h00 * (1 - tx) + h10 * tx) * (1 - tz) + (h01 * (1 - tx) + h11 * tx) * tz;
    }
    private double hc(int i, int j) {
        i = Math.max(0, Math.min(N - 1, i)); j = Math.max(0, Math.min(N - 1, j));
        return (height[j * N + i] & 0xFF) - 64;
    }
    private static int cell(double w) { return Math.max(0, Math.min(N - 1, (int) Math.floor((w - ORG) / CELL))); }
    /** Nation that owns the land at a block column, or null for neutral land and sea. */
    public String nationAt(int x, int z) {
        int v = nation[cell(z) * N + cell(x)] & 0xFF;
        return v == 0 || v > nationIds.size() ? null : known(nationIds.get(v - 1));
    }
    public static String known(String id) {
        if (id == null || net.indcomplex.factions.Nation.get(id) != null) return id;
        return switch (id) { case "tarnfell" -> "ironhaven"; case "kaldera" -> "ostrand"; case "sunreach" -> "verdant"; default -> "ostrand"; };
    }
    public Site siteAt(int x, int z, int slack) {
        for (Site s : sites) if (Math.abs(s.x() - x) <= slack && Math.abs(s.z() - z) <= slack) return s;
        return null;
    }
    public List<Site> sitesOf(String kind) { List<Site> r = new ArrayList<>(); for (Site s : sites) if (s.kind().equals(kind)) r.add(s); return r; }
    public Site nearestSite(int x, int z, String kind, long maxDist) {
        Site best = null; double bd = (double) maxDist * maxDist;
        for (Site s : sites) { if (kind != null && !s.kind().equals(kind)) continue; double d = (double) (s.x() - x) * (s.x() - x) + (double) (s.z() - z) * (s.z() - z); if (d < bd) { bd = d; best = s; } }
        return best;
    }
}
