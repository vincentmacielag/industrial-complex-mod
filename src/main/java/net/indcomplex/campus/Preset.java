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
                     List<Part> pieces, List<int[]> roads, List<int[]> parking, List<int[]> power,
                     // 042 milsite: below (all optional in the file)
                     int w, int d, boolean military, int look, List<Wall> walls, List<int[]> pads) {
    public record Part(String piece, int x, int z, int rot, boolean decoration, int tier) {}
    /** A straight wall run {"wall":"twall","tier":1,"x1":..,"z1":..,"x2":..,"z2":..,"gate":[x,z]}; gate null = none. */
    public record Wall(String wall, int tier, int x1, int z1, int x2, int z2, int[] gate) {}
    /** Walls, towers or bunkers in it: only a firm that builds those can take it. */
    public boolean fort() {
        return !walls.isEmpty() || pieces.stream().map(p -> net.indcomplex.construct.Catalogue.piece(p.piece())).anyMatch(p -> p != null && p.fort());
    }

    static Preset read(String id, JsonObject o) {
        List<Part> parts = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("pieces")) {
            JsonObject p = e.getAsJsonObject();
            parts.add(new Part(p.get("piece").getAsString(), p.get("x").getAsInt(), p.get("z").getAsInt(),
                    p.has("rot") ? p.get("rot").getAsInt() : 0, p.has("decoration") && p.get("decoration").getAsBoolean(),
                    p.has("tier") ? p.get("tier").getAsInt() : 0));
        }
        List<Wall> walls = new ArrayList<>();
        if (o.has("walls")) for (JsonElement e : o.getAsJsonArray("walls")) {
            JsonObject p = e.getAsJsonObject();
            var g = p.has("gate") ? p.getAsJsonArray("gate") : null;
            walls.add(new Wall(p.get("wall").getAsString(), p.get("tier").getAsInt(), p.get("x1").getAsInt(), p.get("z1").getAsInt(), p.get("x2").getAsInt(), p.get("z2").getAsInt(),
                    g == null ? null : new int[]{g.get(0).getAsInt(), g.get(1).getAsInt()}));
        }
        List<int[]> pads = new ArrayList<>();
        if (o.has("pads")) for (JsonElement e : o.getAsJsonArray("pads")) pads.add(new int[]{e.getAsJsonArray().get(0).getAsInt(), e.getAsJsonArray().get(1).getAsInt()});
        int side = LandSize.valueOf(o.get("parcel").getAsString()).side;
        return new Preset(id, o.get("label").getAsString(), LandSize.valueOf(o.get("parcel").getAsString()),
                o.has("water") && o.get("water").getAsBoolean(), !o.has("fence") || o.get("fence").getAsBoolean(),
                o.has("gate") ? o.get("gate").getAsString() : "south", parts, rects(o, "roads"), rects(o, "parking"), rects(o, "power"),
                o.has("w") ? o.get("w").getAsInt() : side, o.has("d") ? o.get("d").getAsInt() : side, o.has("military") && o.get("military").getAsBoolean(),
                o.has("look") ? net.indcomplex.construct.Looks.number(o.get("look").getAsString()) : 0, walls, pads);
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
