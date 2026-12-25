/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Areas {
    private Areas() {}

    /** sea = the side the quay faces, N E S W; raw = the whole entry (airport, port, park, plots, lots, branches, hq, oil, quarry, launch, pits). */
    public record Area(String id, String nation, String name, int landmass, String sea, int y, int[] centre, int[] pad, JsonObject raw) {
        /** A rectangle under a key of the entry: "pad", "park", or "parent.child" such as "lots.L1", "hq.quillon", "oil.rect", "airport.fp", "quarry.plateau". Null when absent. */
        public int[] rect(String key) {
            JsonElement e = raw;
            for (String k : key.split("\\.")) {
                if (e == null || !e.isJsonObject()) return null;
                e = e.getAsJsonObject().get(k);
            }
            return e != null && e.isJsonArray() && e.getAsJsonArray().size() == 4 ? ints(e.getAsJsonArray()) : null;
        }
        /** The park plots for sale: plot id to rectangle. Empty for the special areas. */
        public Map<String, int[]> plots() {
            Map<String, int[]> out = new LinkedHashMap<>();
            if (raw.has("plots")) for (JsonElement p : raw.getAsJsonArray("plots"))
                out.put(p.getAsJsonObject().get("id").getAsString(), ints(p.getAsJsonObject().getAsJsonArray("rect")));
            return out;
        }
        public boolean contains(int x, int z) { return x >= pad[0] && x < pad[2] && z >= pad[1] && z < pad[3]; }
    }

    private static List<Area> all;

    public static synchronized List<Area> all() {
        if (all == null) {
            List<Area> out = new ArrayList<>();
            try (var in = Areas.class.getResourceAsStream("/data/indcomplex/nations_map/areas.json")) {
                for (JsonElement el : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("areas")) {
                    JsonObject a = el.getAsJsonObject();
                    out.add(new Area(a.get("id").getAsString(), a.get("nation").getAsString(), a.get("name").getAsString(), a.get("landmass").getAsInt(),
                            a.get("sea").getAsString(), a.get("y").getAsInt(), ints(a.getAsJsonArray("centre")), ints(a.getAsJsonArray("pad")), a));
                }
            } catch (Exception e) { throw new IllegalStateException("nations map areas.json missing or broken", e); }
            all = List.copyOf(out);
        }
        return all;
    }
    public static Area byId(String id) {
        for (Area a : all()) if (a.id().equals(id)) return a;
        return null;
    }
    /** The area whose flat pad holds this column, else null. */
    public static Area at(int x, int z) {
        for (Area a : all()) if (a.contains(x, z)) return a;
        return null;
    }

    private static int[] ints(JsonArray a) {
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsInt();
        return out;
    }
}
