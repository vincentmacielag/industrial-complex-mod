/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import com.google.gson.Gson;
import net.indcomplex.IndComplex;
import net.indcomplex.property.PropertyData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The aerospace park on its own (type "park", id <nation>_park): half an international airport's park, without runway, terminal or flight stop.
 * It sells the lots hangar1, aero1 and test1 of <nation>_intl under their old names. Opening a park moves those three lots to it ("took:<id>"
 * in AirData) and the airport then leaves them out. Closing it before anything is built gives them back. Parks come from airparks.json or from a
 * file through /indc air place.
 */
final class AirPark {
    private AirPark() {}
    /** ids of the parks that hold their town's three lots */
    private static final Set<String> TOOK = new HashSet<>();

    static void clear() { TOOK.clear(); }
    static void load(AirData d) {
        TOOK.clear();
        for (String s : d.done) if (s.startsWith("took:")) TOOK.add(s.substring(5));
    }
    private static String home(String park) { return park.substring(0, park.length() - "_park".length()) + "_intl"; }
    static Set<String> keys(Ap p) {
        Set<String> out = new HashSet<>();
        for (AirLots.Spec s : AirLots.HALF) out.add(p.nation + "_intl_" + s.id());
        return out;
    }
    /** the park that holds this lot, or null */
    static String parkOf(String key) {
        for (String id : TOOK) for (AirLots.Spec s : AirLots.HALF) if (key.equals(home(id) + "_" + s.id())) return id;
        return null;
    }
    static boolean holds(Ap p) { return TOOK.contains(p.id); }

    /** the airports of the jar plus the parks: airparks.json, and parks that only a placed entry in the save knows (d may be null) */
    static List<Ap> with(List<Ap> airports, AirData d) {
        List<Ap> out = new ArrayList<>(airports);
        out.addAll(Airports.read("airparks.json"));
        if (d != null) d.placed.forEach((id, json) -> {
            if (id.endsWith("_park") && out.stream().noneMatch(a -> a.id.equals(id))) out.add(new Gson().fromJson(json, Ap.class));
        });
        return out;
    }
    /** what a park that is not in the jar must agree with (/indc air place), or null if the id cannot be a park */
    static Ap stub(String id) {
        if (!id.endsWith("_park")) return null;
        Ap h = Airports.byId(home(id));
        if (h == null || !h.park) return null;
        Ap p = new Ap();
        p.id = id; p.nation = h.nation; p.town = h.town; p.type = "park"; p.park = true;
        return p;
    }

    private static boolean owned(MinecraftServer sv, Ap p) {
        Set<String> k = keys(p);
        return PropertyData.get(sv.overworld()).exts.stream().anyMatch(c -> c.owner != null && k.contains(c.key));
    }
    private static boolean built(AirData d, Ap a) {
        var chunks = d.built.get(a.id);
        return chunks != null && !chunks.isEmpty();
    }
    /** true when a chunk of the airport has been built where its layout puts one of these three lots (not for a park that holds them) */
    private static boolean builtOver(AirData d, Ap home, Ap park) {
        if (!built(d, home)) return false;
        var chunks = d.built.get(home.id);
        Set<String> k = keys(park);
        for (AirLayout.Lot t : Airports.lay(home).lots) {
            if (!k.contains(t.key())) continue;
            int xa = home.wx(t.u0(), t.v0()), xb = home.wx(t.u1(), t.v1()), za = home.wz(t.u0(), t.v0()), zb = home.wz(t.u1(), t.v1());
            for (int cx = Math.min(xa, xb) >> 4; cx <= Math.max(xa, xb) >> 4; cx++)
                for (int cz = Math.min(za, zb) >> 4; cz <= Math.max(za, zb) >> 4; cz++) if (chunks.contains(ChunkPos.asLong(cx, cz))) return true;
        }
        return false;
    }

    /** opening a park: the three lots move to it. null = done, else why the park is not opened */
    static String take(MinecraftServer sv, Ap p) {
        if (holds(p)) return null;
        AirData d = AirData.get(sv);
        Ap h = Airports.byId(home(p.id));
        if (h == null || !h.park) return "there is no airport with these lots for " + p.id;
        if (owned(sv, p)) return "a hangar, aerospace or test lot of " + h.id + " is owned: it stays where it is and " + p.id + " is not opened";
        if (builtOver(d, h, p)) return h.id + " is already built with these lots: it keeps them, " + p.id + " is not opened";
        d.done.add("took:" + p.id); d.setDirty(); TOOK.add(p.id);
        Airports.forget(h); Airports.forget(p);
        Airports.sync(sv.overworld(), p);
        IndComplex.LOG.info("[air] {} holds the hangar1, aero1 and test1 lots of {}", p.id, h.id);
        return null;
    }
    /** closing a park of which nothing is built or sold: the lots go back to the airport (not to one that has since been built without them) */
    static void giveBack(MinecraftServer sv, Ap p) {
        if (!holds(p)) return;
        AirData d = AirData.get(sv);
        if (built(d, p) || owned(sv, p)) return;
        Ap h = Airports.byId(home(p.id));
        if (h == null) return;
        TOOK.remove(p.id); Airports.forget(h);
        if (builtOver(d, h, p)) {
            TOOK.add(p.id); Airports.forget(h);
            IndComplex.LOG.info("[air] the lots stay with {}: {} has been built without them", p.id, h.id);
            return;
        }
        d.done.remove("took:" + p.id); d.setDirty();
        Airports.forget(p);
        Airports.back(sv.overworld(), h);
        IndComplex.LOG.info("[air] the hangar1, aero1 and test1 lots are back at {}", h.id);
    }
}
