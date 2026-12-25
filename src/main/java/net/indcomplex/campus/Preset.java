/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.indcomplex.landsale.LandSize;

import java.util.ArrayList;
import java.util.List;

public record Preset(String id, String label, LandSize parcel, boolean water, boolean fence, String gate,
                     List<Part> pieces, List<int[]> roads, List<int[]> parking, List<int[]> power) {
    public record Part(String piece, int x, int z, int rot, boolean decoration) {}

    static Preset read(String id, JsonObject o) {
        List<Part> parts = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("pieces")) {
            JsonObject p = e.getAsJsonObject();
            parts.add(new Part(p.get("piece").getAsString(), p.get("x").getAsInt(), p.get("z").getAsInt(),
                    p.has("rot") ? p.get("rot").getAsInt() : 0, p.has("decoration") && p.get("decoration").getAsBoolean()));
        }
        return new Preset(id, o.get("label").getAsString(), LandSize.valueOf(o.get("parcel").getAsString()),
                o.has("water") && o.get("water").getAsBoolean(), !o.has("fence") || o.get("fence").getAsBoolean(),
                o.has("gate") ? o.get("gate").getAsString() : "south", parts, rects(o, "roads"), rects(o, "parking"), rects(o, "power"));
    }
    private static List<int[]> rects(JsonObject o, String key) {
        List<int[]> out = new ArrayList<>();
        if (o.has(key)) for (JsonElement e : o.getAsJsonArray(key)) {
            var a = e.getAsJsonArray();
            out.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()});
        }
        return out;
    }
}
