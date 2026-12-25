/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class OilPlots {
    private OilPlots() {}

    /** inclusive world block rectangle */
    public record Rect(int x0, int z0, int x1, int z1) {
        public boolean has(int x, int z) { return x >= x0 && x <= x1 && z >= z0 && z <= z1; }
    }
    /** rot = quarter turns clockwise of the pad plan; 0 = gate faces south */
    public record Plot(String id, String country, int rot, Rect box, Rect pad, Rect field, String road) {
        /** plan cell (u east, v south at rot 0) to world x, z */
        public BlockPos at(int u, int v, int y) {
            return switch (rot & 3) {
                case 1 -> new BlockPos(pad.x1() - v, y, pad.z0() + u);
                case 2 -> new BlockPos(pad.x1() - u, y, pad.z1() - v);
                case 3 -> new BlockPos(pad.x0() + v, y, pad.z1() - u);
                default -> new BlockPos(pad.x0() + u, y, pad.z0() + v);
            };
        }
        public Rect rect(int u, int v, int w, int d) {
            BlockPos a = at(u, v, 0), b = at(u + w - 1, v + d - 1, 0);
            return new Rect(Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ()));
        }
    }
    /** a marked spot of the plan */
    public record Spot(String id, UnitKind kind, int u, int v, int w, int d, int h) {}

    private static List<Plot> plots;
    private static List<Spot> spots;
    private static int price;

    public static List<Plot> all() { load(); return plots; }
    public static List<Spot> spots() { load(); return spots; }
    public static int price() { load(); return price; }

    public static Plot plot(String id) {
        for (Plot p : all()) if (p.id().equals(id)) return p;
        return null;
    }

    public static Plot at(int x, int z) {
        for (Plot p : all()) if (p.box().has(x, z)) return p;
        return null;
    }

    private static JsonObject read(String path) {
        try (InputStream in = OilPlots.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("missing " + path);
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) { return JsonParser.parseReader(r).getAsJsonObject(); }
        } catch (IOException e) { throw new IllegalStateException(path, e); }
    }

    private static Rect rect(JsonArray a) { return new Rect(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()); }

    private static synchronized void load() {
        if (plots != null) return;
        JsonObject root = read("/data/indcomplex/oil_plots.json");
        price = root.get("price").getAsInt();
        List<Spot> s = new ArrayList<>();
        for (JsonElement e : read("/data/indcomplex/oil/refinery_layout.json").getAsJsonArray("spots")) {
            JsonObject o = e.getAsJsonObject();
            s.add(new Spot(o.get("id").getAsString(), UnitKind.valueOf(o.get("kind").getAsString()), o.get("u").getAsInt(), o.get("v").getAsInt(),
                    o.get("w").getAsInt(), o.get("d").getAsInt(), o.get("h").getAsInt()));
        }
        spots = List.copyOf(s);
        List<Plot> l = new ArrayList<>();
        for (JsonElement e : root.getAsJsonArray("plots")) {
            JsonObject o = e.getAsJsonObject();
            l.add(new Plot(o.get("id").getAsString(), o.get("country").getAsString(), o.get("rot").getAsInt(),
                    rect(o.getAsJsonArray("box")), rect(o.getAsJsonArray("pad")), rect(o.getAsJsonArray("field")), o.get("road").getAsString()));
        }
        plots = List.copyOf(l);
    }
}
