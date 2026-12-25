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
import com.google.gson.JsonParser;
import net.indcomplex.aviation.Airports;
import net.indcomplex.cargo.Places;
import net.indcomplex.cargo.SeaLanes;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.map.MapLayers;
import net.indcomplex.map.NationMap;
import net.indcomplex.world.NoStructures;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class BigLand {
    private BigLand() {}

    public static final String LANE = "bigland";
    public static final int BLOCK = 1216;
    private static final java.util.Set<String> MAINLAND = java.util.Set.of("valemont", "ostrand", "red_mesa");

    /** Rectangles are x0, z0, x1, z1 (x1, z1 not included). pad = the port yard; air = the airfield footprint. */
    public record Land(String id, String nation, String name, int y, int[] bounds, List<int[]> blocks, int[] pad, int[] air,
                       int[] q0, int[] q1, int[] harbour, int dir) {}

    private static List<Land> all;

    public static synchronized List<Land> all() {
        if (all != null) return all;
        List<Land> out = new ArrayList<>();
        try (var in = BigLand.class.getResourceAsStream("/data/indcomplex/nations_map/bigland.json")) {
            for (JsonElement el : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("lands")) {
                JsonObject a = el.getAsJsonObject(), port = a.getAsJsonObject("port");
                List<int[]> blocks = new ArrayList<>();
                for (JsonElement b : a.getAsJsonArray("blocks")) blocks.add(ints(b));
                out.add(new Land(a.get("id").getAsString(), a.get("nation").getAsString(), a.get("name").getAsString(), a.get("y").getAsInt(),
                        ints(a.get("bounds")), blocks, ints(a.get("pad")), ints(a.getAsJsonObject("airport").get("fp")),
                        ints(port.getAsJsonArray("quay").get(0)), ints(port.getAsJsonArray("quay").get(1)), ints(port.get("harbour")), port.get("dir").getAsInt()));
            }
        } catch (Exception e) { throw new IllegalStateException("nations map bigland.json missing or broken", e); }
        return all = List.copyOf(out);
    }

    public static boolean on() { return Lanes.on(LANE); }

    /** May land be bought here although it lies beyond the old edge of the map? */
    public static boolean allows(net.indcomplex.landsale.Area a) {
        if (!on()) return false;
        for (Land l : all()) {
            int[] b = l.bounds();
            if (a.x0() >= b[0] && a.z0() >= b[1] && a.x1() < b[2] && a.z1() < b[3]) return true;
        }
        return false;
    }

    /** Parcels per owner or company inside the huge-land blocks: a whole block in 304 parcels. They do not count toward the 6 outside. */
    public static final int MAX_IN_BLOCKS = 16;

    /** Does the parcel lie wholly inside one of the forty blocks? (Also with the switch off: it is only about counting.) */
    public static boolean inBlock(net.indcomplex.landsale.Area a) {
        for (Land l : all()) for (int[] b : l.blocks()) if (a.x0() >= b[0] && a.z0() >= b[1] && a.x1() < b[2] && a.z1() < b[3]) return true;
        return false;
    }

    /** The first square of this size on this land that the parcel rules still allow (all four blocks, on a grid of its own side), or null. */
    public static net.indcomplex.landsale.Area freeSpot(net.minecraft.server.level.ServerLevel ow, Land l, LandSize size, java.util.UUID buyer) {
        for (int[] b : l.blocks())
            for (int z = b[1]; z + size.side <= b[3]; z += size.side)
                for (int x = b[0]; x + size.side <= b[2]; x += size.side) {
                    var a = size.at(x + size.side / 2, z + size.side / 2);
                    if (net.indcomplex.landsale.Overlap.firstRefusal(ow, size, a, buyer) == null) return a;
                }
        return null;
    }

    /** One free square of this size on every land, the nearest to (x, z) first. The names of lands with none go into full. */
    public static List<net.indcomplex.landsale.Area> spots(net.minecraft.server.level.ServerLevel ow, LandSize size, java.util.UUID buyer, int x, int z, List<String> full) {
        List<net.indcomplex.landsale.Area> out = new ArrayList<>();
        for (Land l : all()) {
            var a = freeSpot(ow, l, size, buyer);
            if (a == null) full.add(l.name()); else out.add(a);
        }
        out.sort(Comparator.comparingDouble(a -> Math.hypot(a.cx() - x, a.cz() - z)));
        return out;
    }

    public static void init() {
        // no villages or mills where players will build (this does not stop a sale: Overlap asks Hooks.planned, not this)
        NoStructures.reserve(() -> {
            List<int[]> out = new ArrayList<>();
            for (Land l : all()) for (int[] b : l.blocks()) out.add(new int[]{b[0] - 96, b[1] - 96, b[2] + 96, b[3] + 96});
            return out;
        });
        MapLayers.layer(new MapLayers.Layer(LANE, "Huge land for sale", MapLayers.Icon.LAND_SALE, 0xFFFACC15, true));
        MapLayers.add(LANE, (p, out) -> {
            if (!on()) return;
            for (Land l : all()) {
                int[] b = l.bounds();
                out.accept(MapLayers.Mark.at(l.id(), "Huge land for sale: " + l.name(), (b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
                        .text("Flat building ground in " + l.blocks().size() + " pieces among the hills, with an airfield and a port.\nBuy it in the Buy land app; fly there from a main airport."));
            }
        });
        MapLayers.add(MapLayers.LAND_SALE, (p, out) -> {
            if (!on()) return;
            for (Land l : all()) for (int i = 0; i < l.blocks().size(); i++) {
                int[] r = l.blocks().get(i);
                out.accept(MapLayers.Mark.at(l.id() + "_block" + i, l.name() + " block " + (i + 1), (r[0] + r[2]) / 2, (r[1] + r[3]) / 2)
                        .text("Huge land: level within 2 blocks, any parcel size").area(r[2] - r[0], r[3] - r[1]));
            }
        });
        check();
    }

    private static void check() {
        Checks.add(LANE, r -> {
            var ow = r.server.overworld();
            NationMap map = NationMap.get();
            r.check("ten lands, one per country", all().size() == 10 && all().stream().map(Land::nation).distinct().count() == 10, all().size());
            var buyer = java.util.UUID.randomUUID();
            if (on()) oneBuyerFillsABlock(r, ow);
            for (Land l : all()) {
                boolean shape = true, flat = true;
                int sites = 0;
                String refused = "";
                for (int[] b : l.blocks()) {
                    shape &= (b[2] - b[0]) % 608 == 0 && (b[3] - b[1]) % 608 == 0 && b[0] % 16 == 0 && b[1] % 16 == 0;
                    sites += (b[2] - b[0]) / 608 * ((b[3] - b[1]) / 608);
                    for (int x = b[0] + 8; x < b[2]; x += 64) for (int z = b[1] + 8; z < b[3]; z += 64) flat &= Math.abs(map.heightAt(x, z) - l.y()) <= 2;
                    // the 608 x 608 sites of the piece, and every parcel size inside each
                    for (int x = b[0]; x < b[2]; x += 608) for (int z = b[1]; z < b[3]; z += 608) {
                        String no = net.indcomplex.landsale.Overlap.firstRefusal(ow, LandSize.L, new net.indcomplex.landsale.Area(x, z, x + 607, z + 607), buyer);
                        for (LandSize s : LandSize.values())
                            if (no == null) no = net.indcomplex.landsale.Overlap.firstRefusal(ow, s, s.at(x + 304, z + 304), buyer);
                        if (no != null) refused = no;
                    }
                }
                r.check(l.id() + ": whole sites of 608 on the chunk grid", shape && sites >= (MAINLAND.contains(l.nation()) ? 13 : 16), sites);
                r.check(l.id() + ": blocks are level within 2 blocks", flat);
                r.check(l.id() + ": every site may be bought", !on() || refused.isEmpty(), refused);
                r.check(l.id() + ": airfield is listed", Airports.byId(l.id() + "_air") != null);
                String port = "port:" + l.id() + "_works";
                r.check(l.id() + ": port with a sea lane", Places.all().containsKey(port) && SeaLanes.has("port:valemont", port));
                r.check(l.id() + ": map site", map.byId.containsKey("area_" + l.id()));
            }
            r.done();
        });
    }

    private static void oneBuyerFillsABlock(Checks.Report r, net.minecraft.server.level.ServerLevel ow) {
        var d = net.indcomplex.property.PropertyData.get(ow);
        var data = net.indcomplex.landsale.LandData.get(ow.getServer());
        var one = java.util.UUID.randomUUID();
        var made = new ArrayList<net.indcomplex.property.Claim>();
        Land l = all().get(0);
        String no = null;
        try {
            for (int i = 0; i < MAX_IN_BLOCKS && no == null; i++) {
                var a = freeSpot(ow, l, LandSize.L, one);
                if (a == null) { no = "no free square after " + i; break; }
                no = net.indcomplex.landsale.Land.limitRefusal(ow, one, "", a);
                var c = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, d.nextDeed++);
                c.x0 = a.x0(); c.z0 = a.z0(); c.x1 = a.x1(); c.z1 = a.z1(); c.owner = one; c.ownerName = "bigland check"; c.biz = "";
                d.deeds.add(c); made.add(c);
                data.put(new net.indcomplex.landsale.Parcel(c.id, l.nation(), LandSize.L, false, 0));
            }
            boolean inside = made.stream().allMatch(c -> l.blocks().stream().anyMatch(b -> c.x0 >= b[0] && c.z0 >= b[1] && c.x1 < b[2] && c.z1 < b[3]));
            r.check("one buyer can take his full share of the sale ground", no == null && made.size() == MAX_IN_BLOCKS && inside, made.size() + " bought, " + no);
        } finally {
            for (var c : made) { d.deeds.remove(c); data.remove(c.id); }
            d.setDirty();
        }
    }

    private static int[] ints(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        int[] v = new int[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsInt();
        return v;
    }
}
