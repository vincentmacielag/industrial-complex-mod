/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.map.NationMap;
import net.indcomplex.world.NoStructures;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Land that something of the map is going to be built on, long after the world was made: the plot districts, the map sites, the pharma
 * headquarters, the mines and the dry docks. Random structures are held off it (world/NoStructures), so no village or mill stands in the way when the time
 * comes. The boxes are narrow on purpose: every one costs the world some structures. The roads are not reserved (334 of them took one
 * village in eight and a third of the mills): their check before building stops them instead.
 */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class PlannedReserve {
    private PlannedReserve() {}
    /** round a pad, a district, a headquarters */
    private static final int PAD = 8;
    /** beside a district's connector */
    private static final int CONN = 4;
    private static boolean registered;

    /** before the first chunk of the overworld, whether this runs before or after the airports install the reserve */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLoad(LevelEvent.Load e) {
        if (e.getLevel().isClientSide()) return;
        if (!registered) {
            registered = true;
            net.indcomplex.core.Planned.selfCheck();
            net.indcomplex.core.KeepOut.selfCheck();
            NoStructures.reserve(PlannedReserve::townLots);
            net.indcomplex.landsale.LandLayout.selfCheck();
            NoStructures.reserve(PlannedReserve::boxes);
            NoStructures.reserve(PlannedReserve::estateBoxes);
        }
        long t = System.nanoTime();
        NoStructures.changed();
        IndComplex.LOG.info("[plannedreserve] reserved land listed in {} ms", (System.nanoTime() - t) / 1_000_000);
    }

    /** The estate grounds: land for sale. Random structures are held off it, but it is NOT in boxes(), so it can be bought. */
    private static List<int[]> estateBoxes() {
        List<int[]> out = new ArrayList<>();
        try (var in = PlannedReserve.class.getResourceAsStream("/data/indcomplex/nations_map/areas.json")) {
            var o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (o.has("estates")) for (JsonElement el : o.getAsJsonArray("estates")) box(out, el.getAsJsonObject().getAsJsonArray("rect"), PAD);
        } catch (Exception ex) {
            IndComplex.LOG.error("[plannedreserve] cannot read the estate grounds: {}", ex.toString());
        }
        return out;
    }

    /** Land for sale and the yards of the areas: the estate grounds, industrial areas, huge lands with their ports, and the causeways. */
    public static List<int[]> saleBoxes() {
        List<int[]> out = estateBoxes();
        for (var a : net.indcomplex.map.Areas.all()) { int[] p = a.pad(); box(out, p[0], p[1], p[2], p[3], 0); }
        for (var l : net.indcomplex.area.BigLand.all()) { box(out, l.pad()[0], l.pad()[1], l.pad()[2], l.pad()[3], 0); for (int[] q : l.blocks()) box(out, q[0], q[1], q[2], q[3], 0); }
        try { for (JsonElement el : read("nations_map/causeways")) box(out, el.getAsJsonArray(), 0); }
        catch (Exception ex) { IndComplex.LOG.warn("[plannedreserve] causeways not read: {}", ex.toString()); }
        return out;
    }

    private static List<int[]> townLots() {
        if (!net.indcomplex.core.KeepOut.on()) return List.of();
        return net.indcomplex.living.town.LivingTowns.places().stream().flatMap(p -> p.lots().stream()).map(net.indcomplex.living.town.LivingTowns.Lot::box).toList();
    }

    public static List<int[]> boxes() {
        List<int[]> out = new ArrayList<>();
        try {
            NationMap map = NationMap.get();
            for (var a : net.indcomplex.map.Areas.all()) { int[] p = a.pad(); box(out, p[0], p[1], p[2], p[3], PAD); }
            for (var l : net.indcomplex.area.BigLand.all()) { int[] p = l.pad(); box(out, p[0], p[1], p[2], p[3], PAD); }
            for (JsonElement el : read("nations_map/causeways")) box(out, el.getAsJsonArray(), 0);
            for (NationMap.Site s : map.sites) {
                if (s.kind().equals("area_pad")) continue;
                int h = MapSites.sizeFor(s) / 2 + PAD;
                out.add(new int[]{s.x() - h, s.z() - h, s.x() + h, s.z() + h});
            }
            for (JsonElement el : read("plot_districts")) {
                JsonObject d = el.getAsJsonObject();
                box(out, d.getAsJsonArray("area"), PAD);
                if (d.has("conns")) for (JsonElement c : d.getAsJsonArray("conns")) box(out, c.getAsJsonArray(), CONN);
                else if (d.has("conn")) box(out, d.getAsJsonArray("conn"), CONN);
            }
            for (JsonElement el : read("pharma_hqs")) {
                JsonObject h = el.getAsJsonObject();
                int x = h.get("cx").getAsInt(), z = h.get("cz").getAsInt(), w = h.get("w").getAsInt() / 2 + PAD, d = h.get("d").getAsInt() / 2 + PAD;
                out.add(new int[]{x - w, z - d, x + w, z + d});
            }
            for (var m : net.indcomplex.mining.MineSites.all()) {
                var b = m.bounds();
                box(out, b[0], b[1], b[2], b[3], PAD);
            }
            for (var d : net.indcomplex.shipyard.DockDef.list()) {
                int[] b = d.newWorldBounds();
                box(out, b[0], b[1], b[2], b[3], PAD);
            }
        } catch (Exception ex) {
            IndComplex.LOG.error("[plannedreserve] cannot list the planned land, structures are not held off it: {}", ex.toString());
        }
        return out;
    }

    private static void box(List<int[]> out, JsonArray a, int m) {
        out.add(new int[]{a.get(0).getAsInt() - m, a.get(1).getAsInt() - m, a.get(2).getAsInt() + m, a.get(3).getAsInt() + m});
    }

    private static void box(List<int[]> out, int x0, int z0, int x1, int z1, int m) {
        out.add(new int[]{x0 - m, z0 - m, x1 + m, z1 + m});
    }

    private static JsonArray read(String name) throws Exception {
        try (var in = PlannedReserve.class.getResourceAsStream("/data/indcomplex/" + name + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
        }
    }
}
