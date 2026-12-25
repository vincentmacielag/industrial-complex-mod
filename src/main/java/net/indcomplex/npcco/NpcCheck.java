/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npcco;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Companies;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Prices;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class NpcCheck {
    private NpcCheck() {}

    static void init() {
        Checks.add("world", r -> {
            areas(r);
            companies(r);
            r.done();
        });
    }

    private static int[] rect(JsonElement e) {
        var a = e.getAsJsonArray();
        return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()};
    }

    private static Set<String> airportIds() {
        Set<String> out = new HashSet<>();
        try (var in = NpcCheck.class.getClassLoader().getResourceAsStream("data/indcomplex/airports.json")) {
            if (in == null) return out;
            collect(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)), out);
        } catch (Exception e) { return out; }
        return out;
    }
    private static void collect(JsonElement e, Set<String> out) {
        if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) collect(x, out);
        else if (e.isJsonObject()) for (var x : e.getAsJsonObject().entrySet()) {
            if (x.getKey().equals("id") && x.getValue().isJsonPrimitive()) out.add(x.getValue().getAsString());
            else { out.add(x.getKey()); collect(x.getValue(), out); }
        }
    }

    private static void areas(Checks.Report r) {
        JsonObject o = NpcCompanies.areas();
        if (!r.check("areas.json is there", o != null)) return;
        ServerLevel lv = r.server.overworld();
        boolean map = net.indcomplex.map.NationMap.mapMode;
        Set<String> airports = airportIds();
        var list = o.getAsJsonArray("areas");
        r.check("13 areas", list.size() == 13, list.size());
        int plots = 0;
        for (JsonElement e : list) {
            JsonObject a = e.getAsJsonObject();
            String id = a.get("id").getAsString();
            int[] pad = rect(a.get("pad"));
            int y = a.get("y").getAsInt();
            String air = a.getAsJsonObject("airport").get("id").getAsString();
            r.check(id + " airport is in airports.json", airports.contains(air), air);
            r.check(id + " has a port", a.has("port") && a.getAsJsonObject("port").has("harbour"));
            Map<String, int[]> rects = new LinkedHashMap<>();
            if (a.has("plots")) for (JsonElement p : a.getAsJsonArray("plots")) {
                rects.put(p.getAsJsonObject().get("id").getAsString(), rect(p.getAsJsonObject().get("rect")));
                plots++;
            }
            for (String k : new String[]{"lots", "hq"}) if (a.has(k)) for (var x : a.getAsJsonObject(k).entrySet()) rects.put(k + " " + x.getKey(), rect(x.getValue()));
            var names = new ArrayList<>(rects.keySet());
            List<String> bad = new ArrayList<>(), rough = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                int[] q = rects.get(names.get(i));
                if (q[0] < pad[0] || q[1] < pad[1] || q[2] > pad[2] || q[3] > pad[3]) bad.add(names.get(i) + " off the pad");
                for (int j = i + 1; j < names.size(); j++) {
                    int[] s = rects.get(names.get(j));
                    if (q[0] < s[2] && s[0] < q[2] && q[1] < s[3] && s[1] < q[3]) bad.add(names.get(i) + " over " + names.get(j));
                }
                if (map) {
                    var cs = lv.getChunkSource();
                    int top = cs.getGenerator().getBaseHeight((q[0] + q[2]) / 2, (q[1] + q[3]) / 2, net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, lv, cs.randomState()) - 1;
                    if (Math.abs(top - y) > 1) rough.add(names.get(i) + " at y " + top);
                }
            }
            r.check(id + " plots and lots are on the pad and apart", bad.isEmpty(), bad.isEmpty() ? rects.size() : bad.get(0));
            if (map) r.check(id + " land is at its height " + y, rough.isEmpty(), rough.isEmpty() ? "" : rough.size() + " off, first " + rough.get(0));
        }
        r.check("60 park plots", plots == 60, plots);
    }

    private static void companies(Checks.Report r) {
        r.check("10 companies", NpcCompanies.ALL.size() == 10, NpcCompanies.ALL.size());
        var places = NpcCompanies.places();
        r.check("30 facilities (10 head offices, 20 branches)", places.size() == 30, places.size());
        long day = Bank.day(r.server);
        for (NpcCompanies.Co c : NpcCompanies.ALL.values()) {
            r.check(c.id() + " has one head office", places.stream().filter(p -> p.co() == c && p.hq()).count() == 1);
            r.check(c.id() + " is registered", Companies.get(c.id()) != null);
            if (NpcCompanies.on()) r.check(c.id() + " has orders under its name", NpcCompanies.COPIED.getOrDefault(c.id(), 0) > 0, NpcCompanies.COPIED.getOrDefault(c.id(), 0));
            int stocked = 0;
            for (String g : c.goods()) {
                String id = Prices.ind(g);
                if (!r.check(c.id() + " sells an item that exists: " + g, Prices.exists(id))) continue;
                long ask = NpcCounter.ask(id, day), pay = NpcCounter.pay(id, day, ItemStack.EMPTY);
                if (ask > 0) stocked++;
                if (ask > 0) r.check(c.id() + " " + g + " costs more than in any shop and more than we pay", ask > NpcCounter.dearest(id, day) && ask > pay, ask + " / " + pay);
                if (pay > 0) r.check(c.id() + " " + g + " pays under the best buyer", pay < Prices.bids(id, day, ItemStack.EMPTY, "").get(0).exact(), pay);
            }
            r.check(c.id() + " has something in stock", stocked > 0, stocked);
        }
        for (NpcCompanies.Place p : places) {
            NpcBuildings.Plan plan = NpcBuildings.plan(p, p.y());
            if (!r.check(p.key() + " has a building", plan != null)) continue;
            r.check(p.key() + " building fits its lot", plan.box.minX() >= p.rect()[0] && plan.box.minZ() >= p.rect()[1]
                    && plan.box.maxX() < p.rect()[2] && plan.box.maxZ() < p.rect()[3], plan.blocks.size() + " blocks");
        }
    }
}
