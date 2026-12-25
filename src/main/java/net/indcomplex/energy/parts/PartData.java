/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStreamReader;
import java.util.*;

/** The part table written by tools/energy_parts.py (indcomplex_energy_parts.json): families, sizes, inputs, routes, who buys what. */
public final class PartData {
    private PartData() {}
    public record Ref(String ref, int n) {}
    public record Size(String id, String family, int size, double secs, List<Ref> inputs, String kind, int tier, String newKind, int newTier, long base) {}
    public record Family(String id, String title, String material, String desc, String icon, boolean set, List<Size> sizes, String group) {}
    public record Display(String id, String title, String family, int w, int d, int h, List<Ref> inputs, double secs) {}

    public static final List<Family> FAMILIES = new ArrayList<>();
    public static final Map<String, Family> FAMILY = new LinkedHashMap<>();
    public static final Map<String, Size> SIZE = new LinkedHashMap<>();     // item id -> size row
    public static final List<Display> DISPLAYS = new ArrayList<>();
    public static final Map<String, Set<String>> PLANTS = new LinkedHashMap<>();   // plant type id -> family ids it buys
    public static final Map<String, Double> PRICE_FACTOR = new HashMap<>();
    public static double kPay = 1.0, paySlope = 0.25, dropFrac = 0.06, floor = 0.5, halfLifeDays = 1.5;
    public static double[] fit = {1.0, 0.9, 0.75};
    public static final Set<String> CERT = new HashSet<>();
    public static final Map<String, Set<String>> MORE = new LinkedHashMap<>();
    public static final List<String> COIL_ALSO = new ArrayList<>();
    public static final String[] SIZE_NAME = {"S", "M", "L"};

    static {
        try (var in = PartData.class.getResourceAsStream("/indcomplex_energy_parts.json")) {
            JsonObject o = com.google.gson.JsonParser.parseReader(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            kPay = o.get("k_pay").getAsDouble();
            JsonArray f = o.getAsJsonArray("fit"); for (int i = 0; i < 3; i++) fit[i] = f.get(i).getAsDouble();
            dropFrac = o.get("drop_frac").getAsDouble(); floor = o.get("floor").getAsDouble(); halfLifeDays = o.get("half_life_days").getAsDouble();
            if (o.has("pay_slope")) paySlope = o.get("pay_slope").getAsDouble();
            for (var e : o.getAsJsonObject("price_factor").entrySet()) PRICE_FACTOR.put(e.getKey(), e.getValue().getAsDouble());
            for (var e : o.getAsJsonObject("plants").entrySet()) { Set<String> s = new LinkedHashSet<>(); for (JsonElement x : e.getValue().getAsJsonArray()) s.add(x.getAsString()); PLANTS.put(e.getKey(), s); }
            Set<String> sets = new HashSet<>(); for (JsonElement x : o.getAsJsonArray("sets")) sets.add(x.getAsString());
            for (JsonElement x : o.getAsJsonArray("cert")) CERT.add(x.getAsString());
            families(o.getAsJsonArray("families"), sets);
            displays(o);
        } catch (Exception ex) { throw new IllegalStateException("indcomplex_energy_parts.json", ex); }
        try (var in = PartData.class.getResourceAsStream("/indcomplex_power_parts.json")) {
            JsonObject o = com.google.gson.JsonParser.parseReader(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for (var e : o.getAsJsonObject("plants").entrySet()) { Set<String> s = new LinkedHashSet<>(); for (JsonElement x : e.getValue().getAsJsonArray()) s.add(x.getAsString()); MORE.put(e.getKey(), s); }
            Set<String> sets = new HashSet<>(); for (JsonElement x : o.getAsJsonArray("sets")) sets.add(x.getAsString());
            for (JsonElement x : o.getAsJsonArray("coil_also")) COIL_ALSO.add(x.getAsString());
            families(o.getAsJsonArray("families"), sets);
            displays(o);
        } catch (Exception ex) { throw new IllegalStateException("indcomplex_power_parts.json", ex); }
    }
    private static void displays(JsonObject o) {
        for (JsonElement de : o.getAsJsonArray("display")) {
            JsonObject d = de.getAsJsonObject();
            DISPLAYS.add(new Display(d.get("id").getAsString(), d.get("title").getAsString(), d.get("family").getAsString(), d.get("w").getAsInt(), d.get("d").getAsInt(),
                    d.get("h").getAsInt(), refs(d.getAsJsonArray("inputs")), d.get("secs").getAsDouble()));
        }
    }
    private static void families(JsonArray all, Set<String> sets) {
        for (JsonElement fe : all) {
            JsonObject fo = fe.getAsJsonObject();
            List<Size> sizes = new ArrayList<>();
            for (JsonElement se : fo.getAsJsonArray("sizes")) {
                JsonObject so = se.getAsJsonObject();
                String nk = null; int nt = 0;
                if (so.has("new") && !so.get("new").isJsonNull()) { JsonArray na = so.getAsJsonArray("new"); nk = na.get(0).getAsString(); nt = na.get(1).getAsInt(); }
                Size s = new Size(so.get("id").getAsString(), so.get("family").getAsString(), so.get("size").getAsInt(), so.get("secs").getAsDouble(),
                        refs(so.getAsJsonArray("inputs")), so.get("kind").getAsString(), so.get("tier").getAsInt(), nk, nt, so.get("base").getAsLong());
                sizes.add(s); SIZE.put(s.id(), s);
            }
            String id = fo.get("id").getAsString();
            boolean set = sets.contains(id);
            Family fam = new Family(id, fo.get("title").getAsString(), fo.get("material").getAsString(), fo.get("desc").getAsString(),
                    fo.get("icon").getAsString(), set, List.copyOf(sizes), fo.has("group") ? fo.get("group").getAsString() : set ? "sets" : "major");
            FAMILIES.add(fam); FAMILY.put(id, fam);
        }
    }
    private static List<Ref> refs(JsonArray a) {
        List<Ref> l = new ArrayList<>();
        for (JsonElement e : a) { JsonArray p = e.getAsJsonArray(); l.add(new Ref(p.get(0).getAsString(), p.get(1).getAsInt())); }
        return List.copyOf(l);
    }
}
