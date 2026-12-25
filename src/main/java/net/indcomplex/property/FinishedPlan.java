/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Direction;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Which finished buildings the cities sell (data/indcomplex/finished_lots.json) and where each one stands on its lot. No game, no registries:
 * NationFactory builds from it and dev/LotCheck checks the same numbers.
 */
public final class FinishedPlan {
    private FinishedPlan() {}

    public record Copy(boolean mirror, String sign, Map<String, String> swap) {}
    /** lots = plot indices of the district, best first; w x d = the building; keep = {sides, back, front} blocks of the template outside its box. */
    public record Site(String nation, String kind, String folder, String art, String district, int[] lots, int count, int w, int d, int[] keep, List<Copy> copies) {
        public String lot(int i) { return district + "_p" + i; }
    }
    public record Rect(int x0, int z0, int x1, int z1) {
        public boolean meets(Rect o) { return x0 <= o.x1 && x1 >= o.x0 && z0 <= o.z1 && z1 >= o.z0; }
        public boolean contains(int x, int z) { return x >= x0 && x <= x1 && z >= z0 && z <= z1; }
        public Rect grown(int m) { return new Rect(x0 - m, z0 - m, x1 + m, z1 + m); }
        public Rect union(Rect o) { return new Rect(Math.min(x0, o.x0), Math.min(z0, o.z0), Math.max(x1, o.x1), Math.max(z1, o.z1)); }
    }
    /** ox, oz = lowest world corner of the template box; window = the cells that are drawn; claim = the lot, grown to hold the window. */
    public record Fit(int ox, int oz, Rect window, Rect claim) {}

    private static List<Site> all;

    public static synchronized List<Site> sites() {
        if (all != null) return all;
        List<Site> out = new ArrayList<>();
        JsonObject root = json("data/indcomplex/finished_lots.json").getAsJsonObject();
        JsonObject kinds = root.getAsJsonObject("kinds");
        for (JsonElement e : root.getAsJsonArray("sites")) {
            JsonObject s = e.getAsJsonObject(), k = kinds.getAsJsonObject(s.get("kind").getAsString());
            List<Copy> copies = new ArrayList<>();
            if (s.has("copies")) for (JsonElement c : s.getAsJsonArray("copies")) copies.add(copy(c.getAsJsonObject()));
            out.add(new Site(s.get("nation").getAsString(), s.get("kind").getAsString(), k.get("folder").getAsString(), s.get("art").getAsString(), s.get("district").getAsString(),
                    ints((s.has("lots") ? s : k).getAsJsonArray("lots")), k.get("count").getAsInt(), s.get("w").getAsInt(), s.get("d").getAsInt(), ints((s.has("keep") ? s : k).getAsJsonArray("keep")), copies));
        }
        return all = List.copyOf(out);
    }

    /** The site a lot id belongs to, or null. */
    public static Site of(String lot) {
        for (Site s : sites()) for (int i : s.lots()) if (s.lot(i).equals(lot)) return s;
        return null;
    }

    /** Look of the i-th building of a city: the list's, else the first as drawn and any other as the template's "second" look, at least mirrored. */
    public static Copy look(Site s, int i) {
        if (i < s.copies().size()) return s.copies().get(i);
        if (i == 0) return new Copy(false, null, Map.of());
        return SECOND.computeIfAbsent(s.folder() + "/" + s.art(), k -> second(s));
    }
    private static final Map<String, Copy> SECOND = new java.util.concurrent.ConcurrentHashMap<>();
    private static Copy second(Site s) {
        JsonElement index = json("data/indcomplex/arch/" + s.folder() + ".json");
        for (JsonElement e : index.getAsJsonArray()) {
            JsonObject t = e.getAsJsonObject();
            if (t.get("name").getAsString().equals(s.art()) && t.has("second")) return copy(t.getAsJsonObject("second"));
        }
        return new Copy(true, null, Map.of());
    }

    private static Copy copy(JsonObject c) {
        Map<String, String> swap = new LinkedHashMap<>();
        if (c.has("swap")) for (var e : c.getAsJsonObject("swap").entrySet()) swap.put(e.getKey(), e.getValue().getAsString());
        return new Copy(c.has("mirror") && c.get("mirror").getAsBoolean(), c.has("sign") ? c.get("sign").getAsString() : null, swap);
    }

    private static JsonElement json(String path) {
        try (InputStream in = FinishedPlan.class.getClassLoader().getResourceAsStream(path)) {
            return JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in, path), StandardCharsets.UTF_8));
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }
    private static int[] ints(JsonArray a) { int[] o = new int[a.size()]; for (int i = 0; i < o.length; i++) o[i] = a.get(i).getAsInt(); return o; }

    /** The side of the lot the street is on: where the sale board stands. */
    public static Direction front(Rect lot, int signX, int signZ) {
        return signX < lot.x0() ? Direction.WEST : signX > lot.x1() ? Direction.EAST : signZ < lot.z0() ? Direction.NORTH : Direction.SOUTH;
    }

    /** World cells of template cells (lx0..lx1, lz0..lz1) when the tw x td template box has its lowest corner at 0,0 and its front (+z) faces front. */
    public static Rect world(int tw, int td, Direction front, int lx0, int lz0, int lx1, int lz1) {
        return switch (front) {
            case NORTH -> new Rect(tw - 1 - lx1, td - 1 - lz1, tw - 1 - lx0, td - 1 - lz0);
            case WEST -> new Rect(td - 1 - lz1, lx0, td - 1 - lz0, lx1);
            case EAST -> new Rect(lz0, tw - 1 - lx1, lz1, tw - 1 - lx0);
            default -> new Rect(lx0, lz0, lx1, lz1);
        };
    }

    /**
     * Puts a tw x td template on a lot, front to the street: the drawn window starts at the lot's street edge and is centred along the street. A
     * window wider than the lot grows the claim, to one side more than the other where a neighbour needs it: a grown claim keeps one free block to
     * every other claim and stays off road, walk and entry ("never"). null = it cannot stand here.
     */
    public static Fit fit(Rect lot, Direction front, int tw, int td, int[] keep, Collection<Rect> claims, Collection<Rect> never) {
        Rect local = world(tw, td, front, -keep[0], -keep[1], tw - 1 + keep[0], td - 1 + keep[2]);
        boolean ew = front.getAxis() == Direction.Axis.X;
        int w = ew ? local.z1() - local.z0() + 1 : local.x1() - local.x0() + 1, deep = ew ? local.x1() - local.x0() + 1 : local.z1() - local.z0() + 1;
        int along = ew ? lot.z1() - lot.z0() + 1 : lot.x1() - lot.x0() + 1, extra = w - along;
        List<Integer> before = new ArrayList<>();   // how far the window starts before the lot, centred first
        if (extra <= 0) before.add(-extra / 2);
        if (extra <= 0) before.set(0, extra / 2);
        else {
            for (int a = 0; a <= extra; a++) before.add(a);
            before.sort(Comparator.comparingInt(a -> Math.abs(2 * a - extra)));
        }
        for (int shift : before) {
            int a = (ew ? lot.z0() : lot.x0()) - shift;
            Rect win = switch (front) {
                case WEST -> new Rect(lot.x0(), a, lot.x0() + deep - 1, a + w - 1);
                case EAST -> new Rect(lot.x1() - deep + 1, a, lot.x1(), a + w - 1);
                case NORTH -> new Rect(a, lot.z0(), a + w - 1, lot.z0() + deep - 1);
                default -> new Rect(a, lot.z1() - deep + 1, a + w - 1, lot.z1());
            };
            Rect claim = lot.union(win);
            if (!claim.equals(lot) && (claims.stream().anyMatch(claim.grown(1)::meets) || never.stream().anyMatch(claim::meets))) continue;
            return new Fit(win.x0() - local.x0(), win.z0() - local.z0(), win, claim);
        }
        return null;
    }
}
