/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.core.Companies;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The fixed places of the nations map (common code, the client may use it for the map). */
public final class Places {
    private Places() {}

    /** The harbour site of each country's port. Ostrand and Red Mesa have none. */
    private static final String[][] PORTS = {
            {"valemont", "valemont_capital_1"}, {"verdant", "verdant_capital_1"}, {"ironhaven", "ironhaven_capital_1"}, {"brinehold", "brinehold_capital_1"},
            {"saltmarsh", "saltmarsh_capital_1"}, {"tarnfell", "tarnfell_town_5"}, {"kaldera", "kaldera_capital_1"}, {"sunreach", "sunreach_capital_1"}};
    /** One airport per country, by id in airports.json. Only those the server has opened can be used. */
    private static final String[] AIRPORTS = {"ostrand_intl", "valemont_intl", "ironhaven_intl", "kaldera_intl", "sunreach_intl", "tarnfell_intl",
            "red_mesa_strip", "brinehold_strip", "saltmarsh_strip", "verdant_verdant_town_1_strip"};
    /** Pickup yards: a town site and the company that hands out its loads. Trucks only serve ports on the same landmass. */
    private static final String[][] YARDS = {
            {"valemont_town_2", "meridian_motors"}, {"valemont_town_3", "bluewater_shipping"}, {"ostrand_town_1", "atlas_aerospace"},
            {"ostrand_town_2", "meridian_motors"}, {"ostrand_plant_coal", "port_authority"}, {"red_mesa_town_1", "helix_propulsion"},
            {"tarnfell_town_1", "atlas_aerospace"}, {"tarnfell_town_2", "meridian_motors"}, {"tarnfell_town_3", "port_authority"},
            {"ironhaven_town_1", "port_authority"}, {"ironhaven_town_2", "meridian_motors"}, {"ironhaven_town_3", "atlas_aerospace"},
            {"brinehold_town_1", "bluewater_shipping"}, {"brinehold_town_2", "meridian_motors"}, {"brinehold_town_3", "orbital_launch_services"},
            {"saltmarsh_town_1", "bluewater_shipping"}, {"saltmarsh_town_2", "meridian_motors"}, {"saltmarsh_town_3", "helix_propulsion"},
            {"kaldera_town_1", "helix_propulsion"}, {"kaldera_town_2", "port_authority"}, {"kaldera_town_4", "atlas_aerospace"},
            {"sunreach_town_1", "orbital_launch_services"}, {"sunreach_town_2", "meridian_motors"}, {"sunreach_town_3", "bluewater_shipping"}};

    /** Valemont's site harbour lies on a closed lake, so its port is an outport on the ocean inlet. map.json keeps the old harbour
     *  (ship contracts and map sites use it). The same point is in tools/cargo_lanes.py and map/MapSources. */
    public static final int VALEMONT_PORT_X = 1468, VALEMONT_PORT_Z = -1052;

    private static Map<String, Place> all;
    /** Own ports, added by the port part: place id to place, and to the account that owns it. */
    private static final Map<String, Place> added = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, String> owners = new java.util.concurrent.ConcurrentHashMap<>();

    /** An own port (type PORT, id "port:own..."): from now on trucks, ships and lines can go there. Call again after every server start. */
    public static void register(Place p, String ownerAccount) {
        added.put(p.id(), grouped(p));
        owners.put(p.id(), ownerAccount);
    }
    public static void unregister(String id) {
        added.remove(id);
        owners.remove(id);
        closed.remove(id);
        SeaLanes.remove(id);
    }
    /** A closed own port (block broken or land sold): nothing new goes there, what lies there can still be taken out. */
    private static final java.util.Set<String> closed = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static void setClosed(String id, boolean on) { if (on) closed.add(id); else closed.remove(id); }
    public static boolean isClosed(String id) { return closed.contains(id) || ((living(id) || landing(id)) && !net.indcomplex.core.Lanes.on("living")); }
    /** An airfield or truck depot of one of the areas and huge lands. Switched off it stays a place (goods there can be taken out) but is closed. */
    public static boolean living(String id) {
        return (id.startsWith("yard:") && (id.endsWith("_air") || id.endsWith("_port"))) || (id.startsWith("air:") && id.endsWith("_air"));
    }

    /** true when "to" is among the 4 ports and airports nearest "from" on the same landmass (keeps the load boards small). */
    public static boolean near4(Place from, Place to) {
        return NEAR4.computeIfAbsent(from.id() + ">" + to.id(), k -> nearest4(from, to));
    }
    private static final Map<String, Boolean> NEAR4 = new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean nearest4(Place from, Place to) {
        double d = Math.hypot(to.x() - from.x(), to.z() - from.z());
        int closer = 0;
        for (Place.Type t : new Place.Type[]{Place.Type.PORT, Place.Type.AIRPORT})
            for (Place p : all().values()) if (p.type() == t && p.landmass() == from.landmass() && !p.id().equals(from.id()) && !landing(p.id())
                    && Math.hypot(p.x() - from.x(), p.z() - from.z()) < d) closer++;
        return closer < 4;
    }

    /** Depot points of nations_map/living.json by depot id; empty when that file has not been written yet. */
    private static Map<String, int[]> depots() {
        Map<String, int[]> out = new java.util.HashMap<>();
        var in = Places.class.getResourceAsStream("/data/indcomplex/nations_map/living.json");
        if (in == null) return out;
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (JsonElement p : JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("places"))
                for (JsonElement e : p.getAsJsonObject().getAsJsonArray("depots")) {
                    JsonArray at = e.getAsJsonObject().getAsJsonArray("at");
                    out.put(e.getAsJsonObject().get("id").getAsString(), new int[]{at.get(0).getAsInt(), at.get(1).getAsInt()});
                }
        } catch (Exception ex) { throw new IllegalStateException("living.json", ex); }
        return out;
    }

    /** Airfields and two truck depots of every area and huge land, for cargo planes and trucks. */
    private static void livingPlaces(Map<String, Place> m, NationMap map) {
        Map<String, int[]> depots = depots();
        var issuer = Companies.get("port_authority");
        String by = issuer == null ? "port_authority" : issuer.name();
        for (var a : net.indcomplex.area.AreaData.all()) {
            NationMap.Site s = map.byId.get("area_" + a.id());
            JsonObject ap = airport(a.id() + "_air");
            if (s == null) continue;
            if (ap != null) {
                JsonArray fp = ap.getAsJsonArray("fp");
                int x = (fp.get(0).getAsInt() + fp.get(2).getAsInt()) / 2, z = (fp.get(1).getAsInt() + fp.get(3).getAsInt()) / 2;
                put(m, new Place("air:" + a.id() + "_air", Place.Type.AIRPORT, ap.get("name").getAsString(), a.nation(), x, z, s.landmass(), ""));
                int[] d = depots.getOrDefault("yard:" + a.id() + "_air", new int[]{x, z});
                put(m, new Place("yard:" + a.id() + "_air", Place.Type.YARD, a.title() + " airport depot", a.nation(), d[0], d[1], s.landmass(), by));
            }
            if (a.harbour() != null) {
                int[] d = depots.getOrDefault("yard:" + a.id() + "_port",
                        new int[]{a.harbour()[0] + (a.dir() == 1 ? -8 : a.dir() == 3 ? 8 : 0), a.harbour()[1] + (a.dir() == 0 ? 8 : a.dir() == 2 ? -8 : 0)});
                put(m, new Place("yard:" + a.id() + "_port", Place.Type.YARD, a.title() + " port depot", a.nation(), d[0], d[1], s.landmass(), by));
            }
        }
    }
    /** Forget all own ports (another world is being loaded). */
    public static void clearAdded() {
        added.clear();
        owners.clear();
        closed.clear();
        SeaLanes.clearAdded();
        NEAR4.clear();
    }
    /** The account that owns this own port, or "". */
    public static String ownerOf(String id) { return owners.getOrDefault(id, ""); }

    public static synchronized Map<String, Place> all() {
        if (all != null) return all;
        Map<String, Place> m = new LinkedHashMap<>();
        NationMap map = NationMap.get();
        for (String[] p : PORTS) {
            NationMap.Site s = map.byId.get(p[1]);
            if (s == null || s.harbour() == null) continue;
            boolean outport = p[0].equals("valemont");
            put(m, new Place("port:" + p[0], Place.Type.PORT, p[0].equals("tarnfell") ? s.name() : s.name() + " port", p[0],
                    outport ? VALEMONT_PORT_X : s.harbour()[0], outport ? VALEMONT_PORT_Z : s.harbour()[1], s.landmass(), ""));
        }
        for (String[] y : YARDS) {
            NationMap.Site s = map.byId.get(y[0]);
            if (s == null) continue;
            var c = Companies.get(y[1]);
            put(m, new Place("yard:" + s.id(), Place.Type.YARD, s.name() + " yard", s.nation(), s.x(), s.z(), s.landmass(), c == null ? y[1] : c.name()));
        }
        for (String id : AIRPORTS) {
            JsonObject a = airport(id);
            if (a == null) continue;
            JsonArray fp = a.getAsJsonArray("fp");
            NationMap.Site s = map.byId.get(a.get("site").getAsString());
            put(m, new Place("air:" + id, Place.Type.AIRPORT, a.get("name").getAsString(), a.get("nation").getAsString(),
                    (fp.get(0).getAsInt() + fp.get(2).getAsInt()) / 2, (fp.get(1).getAsInt() + fp.get(3).getAsInt()) / 2, s == null ? 0 : s.landmass(), ""));
        }
        for (net.indcomplex.mining.MineSites.Site s : net.indcomplex.mining.MineSites.all()) {
            int[] w = net.indcomplex.mining.OreApi.warehouse(s);
            NationMap.Site near = map.nearestSite(w[0], w[1], null, 100_000);
            int land = near == null ? map.mainLandmass() : near.landmass();
            if (net.indcomplex.core.Lanes.on("living")) {
                int island = net.indcomplex.living.road.Islands.near(w[0], w[1]);
                if (island > 0) land = net.indcomplex.living.road.Islands.roadGroup(island, w[0], w[1]);
            }
            put(m, new Place(net.indcomplex.mining.OreApi.key(s.id), Place.Type.MINE, s.name + " warehouse", s.nation, w[0], w[1], land, ""));
        }
        for (var a : net.indcomplex.area.AreaData.all()) {
            NationMap.Site s = map.byId.get("area_" + a.id());
            if (s == null || a.harbour() == null) continue;
            put(m, new Place("port:" + a.id() + "_works", Place.Type.PORT, a.title() + " port", a.nation(), a.harbour()[0], a.harbour()[1], s.landmass(), ""));
        }
        livingPlaces(m, map);
        landingPlaces(m, map);
        return all = m;
    }
    private static void put(Map<String, Place> m, Place p) { m.put(p.id(), grouped(p)); }
    private static final Map<String, String> landings = new java.util.concurrent.ConcurrentHashMap<>();
    public static boolean landing(String id) { all(); return landings.containsKey(id); }
    static String landingHub(String id) { all(); return landings.get(id); }
    private static void landingPlaces(Map<String, Place> m, NationMap map) {
        var in = Places.class.getResourceAsStream("/data/indcomplex/nations_map/landings.json");
        if (in == null) return;
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (JsonElement e : JsonParser.parseReader(r).getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                NationMap.Site s = map.byId.get(o.get("site").getAsString());
                if (s == null || s.harbour() == null) continue;
                String id = "port:" + s.id();
                put(m, new Place(id, Place.Type.PORT, s.name() + " landing", s.nation(), s.harbour()[0], s.harbour()[1], s.landmass(), ""));
                landings.put(id, o.get("hub").getAsString());
            }
        } catch (Exception ex) { throw new IllegalStateException("landings.json", ex); }
    }
    private static Place grouped(Place p) {
        int g = net.indcomplex.living.road.LivingRoads.group(p.landmass());
        return g == p.landmass() ? p : new Place(p.id(), p.type(), p.name(), p.nation(), p.x(), p.z(), g, p.issuer());
    }

    private static JsonObject airport(String id) {
        try (Reader r = new InputStreamReader(Places.class.getResourceAsStream("/data/indcomplex/airports.json"), StandardCharsets.UTF_8)) {
            for (JsonElement e : JsonParser.parseReader(r).getAsJsonArray()) if (e.getAsJsonObject().get("id").getAsString().equals(id)) return e.getAsJsonObject();
        } catch (Exception ex) { throw new IllegalStateException("airports.json", ex); }
        return null;
    }

    /** A place of the table or a Loading Bay id ("bay:x,y,z"). null when unknown. */
    public static Place get(String id) {
        if (id == null) return null;
        if (id.startsWith("bay:")) {
            BlockPos p = bayPos(id);
            return p == null ? null : bay(p);
        }
        Place p = all().get(id);
        return p != null ? p : added.get(id);
    }

    public static List<Place> of(Place.Type t) {
        List<Place> l = new ArrayList<>();
        for (Place p : all().values()) if (p.type() == t) l.add(p);
        for (Place p : added.values()) if (p.type() == t) l.add(p);
        return l;
    }

    public static String bayId(BlockPos p) { return "bay:" + p.getX() + "," + p.getY() + "," + p.getZ(); }

    public static BlockPos bayPos(String id) {
        String[] a = id.substring(4).split(",");
        try { return new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])); }
        catch (RuntimeException e) { return null; }
    }

    /** A Loading Bay as a place. Its landmass is that of the island it stands on (nations_map/island.png). */
    public static Place bay(BlockPos p) {
        NationMap.Site s = NationMap.get().nearestSite(p.getX(), p.getZ(), null, 100_000);
        int land = NationMap.get().roadGroup(s == null ? NationMap.get().mainLandmass() : s.landmass());
        double near = s == null ? Double.MAX_VALUE : Math.hypot(s.x() - p.getX(), s.z() - p.getZ());
        for (Place q : all().values()) {
            double d = Math.hypot(q.x() - p.getX(), q.z() - p.getZ());
            if (d < near) { near = d; land = q.landmass(); }   // already grouped
        }
        if (net.indcomplex.core.Lanes.on("living")) {
            int island = net.indcomplex.living.road.Islands.near(p.getX(), p.getZ());
            if (island > 0) land = net.indcomplex.living.road.Islands.roadGroup(island, p.getX(), p.getZ());
        }
        return new Place(bayId(p), Place.Type.BAY, "your Loading Bay", s == null ? "" : s.nation(), p.getX(), p.getZ(),
                land, "");
    }

    public static String name(String id) {
        Place p = get(id);
        return p == null ? id : p.name();
    }
}
