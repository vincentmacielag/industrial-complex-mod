/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.area;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.indcomplex.map.Areas;

import java.util.ArrayList;
import java.util.List;

public final class AreaData {
    private AreaData() {}

    public record Plot(String id, int[] r) {}
    /** pad = the flat ground; y = the map height (the ground block is one lower); park, port quay ends and launch pads may be missing (null / empty). */
    public record Zone(String id, String nation, String title, int y, int[] pad, int[] park, List<Plot> plots, int[] q0, int[] q1, int[] harbour, int dir,
                       List<int[]> launch, int[] oil) {}

    private static List<Zone> all;

    public static synchronized List<Zone> all() {
        if (all != null) return all;
        List<Zone> out = new ArrayList<>();
        for (Areas.Area a : Areas.all()) {
            JsonObject o = a.raw();
            List<Plot> plots = new ArrayList<>();
            a.plots().forEach((id, r) -> plots.add(new Plot(id, r)));
            List<int[]> launch = new ArrayList<>();
            if (has(o, "launch")) for (JsonElement p : o.getAsJsonArray("launch")) launch.add(ints(p));
            JsonObject port = has(o, "port") ? o.getAsJsonObject("port") : null;
            out.add(new Zone(a.id(), a.nation(), a.name(), a.y(), a.pad(), a.rect("park"), plots,
                    port == null ? null : ints(port.getAsJsonArray("quay").get(0)), port == null ? null : ints(port.getAsJsonArray("quay").get(1)),
                    port == null ? null : ints(port.get("harbour")), port == null ? 0 : port.get("dir").getAsInt(),
                    launch, a.rect("oil.rect")));
        }
        for (BigLand.Land l : BigLand.all())
            out.add(new Zone(l.id(), l.nation(), l.name(), l.y(), l.pad(), null, List.of(), l.q0(), l.q1(), l.harbour(), l.dir(), List.of(), null));
        return all = out;
    }

    private static boolean has(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull(); }
    private static int[] ints(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        int[] v = new int[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsInt();
        return v;
    }
}
