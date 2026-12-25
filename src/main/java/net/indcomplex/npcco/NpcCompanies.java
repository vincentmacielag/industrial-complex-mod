/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npcco;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Contracts;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class NpcCompanies {
    private NpcCompanies() {}

    record Hire(String label, String item, int qty, int ticks) {}
    record Co(String id, String name, String trade, String skin, String color, String build, List<String> looks, String fallback,
              List<String> goods, List<String> contracts, Hire hire) {}
    /** One facility: key is stable (saved), rect = the lot {x0, z0, x1, z1}, sea = the side the front faces. */
    record Place(String key, Co co, String area, String lot, boolean hq, int[] rect, String sea, int y, int index) {
        int cx() { return (rect[0] + rect[2]) / 2; }
        int cz() { return (rect[1] + rect[3]) / 2; }
        BoundingBox box(int low, int high) { return new BoundingBox(rect[0], low, rect[1], rect[2] - 1, high, rect[3] - 1); }
    }

    static final Map<String, Co> ALL = new LinkedHashMap<>();
    private static List<Place> places;
    /** orders copied into the pool per company (self check) */
    static final Map<String, Integer> COPIED = new LinkedHashMap<>();
    private static boolean pooled;

    static boolean on() { return Lanes.on("world"); }

    public static void init(IEventBus modBus) {
        load();
        for (Co c : ALL.values()) {
            Companies.register(c.id(), c.name(), Companies.Kind.ISSUER, c.skin(), c.trade());
            Companies.register(c.id() + "_rival", c.name(), Companies.Kind.RIVAL, c.skin(), "");
            Hooks.services.put(c.id(), p -> NpcCounter.open(p, c.id()));
        }
        // the config is loaded by now: a switched-off server gets no bidders and no orders of theirs
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent e) -> {
            for (Co c : ALL.values()) {
                if (on()) Companies.register(c.id() + "_rival", c.name(), Companies.Kind.RIVAL, c.skin(), "");
                else Companies.ALL.remove(c.id() + "_rival");
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> { pool(); NpcBuildings.started(e.getServer()); });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> NpcBuildings.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> NpcCounter.commands(e.getDispatcher()));
        NeoForge.EVENT_BUS.register(NpcBuildings.Guard.class);
        NpcBuildings.mapLayer();
        NpcCheck.init();
    }

    private static void pool() {
        if (pooled || !on()) return;
        pooled = true;
        for (Co c : ALL.values()) for (String item : c.contracts()) if (Contracts.copyPool(item, c.id())) COPIED.merge(c.id(), 1, Integer::sum);
    }

    private static JsonObject read(String path) {
        try (var in = NpcCompanies.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) { IndComplex.LOG.error("npc companies: {} failed to load", path, e); return null; }
    }

    private static List<String> strings(JsonObject o, String k) {
        List<String> out = new ArrayList<>();
        if (o.has(k)) for (JsonElement e : o.getAsJsonArray(k)) out.add(e.getAsString());
        return out;
    }

    private static void load() {
        JsonObject o = read("data/indcomplex/npc_companies.json");
        if (o == null) return;
        for (JsonElement e : o.getAsJsonArray("companies")) {
            JsonObject j = e.getAsJsonObject();
            Hire h = null;
            if (j.has("hire")) {
                JsonObject x = j.getAsJsonObject("hire");
                h = new Hire(x.get("label").getAsString(), x.get("item").getAsString(), x.get("qty").getAsInt(), x.get("ticks").getAsInt());
            }
            Co c = new Co(j.get("id").getAsString(), j.get("name").getAsString(), j.get("trade").getAsString(), j.get("skin").getAsString(),
                    j.get("color").getAsString(), j.get("build").getAsString(), strings(j, "looks"), j.get("fallback").getAsString(),
                    strings(j, "goods"), strings(j, "contracts"), h);
            ALL.put(c.id(), c);
        }
    }

    private static int[] rect(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()};
    }

    /** The areas file, or null when this build has none. */
    static JsonObject areas() { return read("data/indcomplex/nations_map/areas.json"); }

    /** Every facility, from areas.json (hq and branches by company id). Empty without the file. */
    static synchronized List<Place> places() {
        if (places != null) return places;
        List<Place> out = new ArrayList<>();
        JsonObject o = areas();
        if (o != null) {
            Map<String, Integer> count = new HashMap<>();
            for (JsonElement e : o.getAsJsonArray("areas")) {
                JsonObject a = e.getAsJsonObject();
                String area = a.get("id").getAsString(), sea = a.get("sea").getAsString();
                int y = a.get("y").getAsInt();
                if (a.has("hq")) for (var h : a.getAsJsonObject("hq").entrySet()) {
                    Co c = ALL.get(h.getKey());
                    if (c != null) out.add(new Place(area + "/hq/" + c.id(), c, area, "hq", true, rect(h.getValue()), sea, y, 0));
                }
                if (a.has("branches")) for (var b : a.getAsJsonObject("branches").entrySet()) {
                    Co c = ALL.get(b.getValue().getAsString());
                    if (c == null) continue;
                    int k = count.merge(c.id(), 1, Integer::sum);
                    out.add(new Place(area + "/" + b.getKey() + "/" + c.id(), c, area, b.getKey(), false, rect(a.getAsJsonObject("lots").get(b.getKey())), sea, y, k));
                }
            }
        }
        places = out;
        return out;
    }

    static String areaName(String id) {
        StringBuilder sb = new StringBuilder();
        for (String w : id.split("_")) sb.append(sb.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return switch (id) { case "freeport" -> "the free port"; case "spacecoast" -> "the space coast"; case "quarryland" -> "the quarry land"; default -> sb.toString(); };
    }
}
