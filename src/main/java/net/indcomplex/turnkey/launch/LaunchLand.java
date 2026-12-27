/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.indcomplex.campus.Campus;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.fort.FortOrders;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.Busy;
import net.indcomplex.landsale.ChunkLook;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.oil.site.OilLand;
import net.indcomplex.oil.site.OilPlots;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.heli.PadBuy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** 043: which of a player's plots may be offered for a launch site. Never an oil plot, never land with something on it. */
final class LaunchLand {
    private LaunchLand() {}

    static final String OIL = "oil plot", SMALL = "too small", BUILT = "built on", BUSY = "in use";
    static final String WAIT = "wait";

    /** "" = may be offered, else one of the reasons above. Does not look at blocks (see things). */
    static String why(ServerLevel ow, Claim c) {
        Area a = Area.of(c);
        if (OilLand.isOilPlot(c)) return OIL;
        for (OilPlots.Plot p : OilPlots.all()) if (a.intersects(OilLand.area(p))) return OIL;
        if (c.x1 - c.x0 + 1 < LandSize.M.side || c.z1 - c.z0 + 1 < LandSize.M.side) return SMALL;
        for (ConstructData.Site s : ConstructData.get(ow).sites.values())
            if (s.x1b >= c.x0 && s.x0b <= c.x1 && s.z1b >= c.z0 && s.z0b <= c.z1) return BUILT;
        if (PadBuy.overlaps(ow.getServer(), c.x0, c.z0, c.x1, c.z1)) return BUILT;
        if (Campus.spotTaken(ow, c.x0, c.z0, c.x1, c.z1) != null || Campus.orderOn(ow.getServer(), c.kind, c.id) != null
                || !FortOrders.pending(ow, c.x0, c.z0, c.x1, c.z1).isEmpty() || Busy.why(c) != null) return BUSY;
        return "";
    }

    /** the square in the middle of the plot the site goes on: the same as campus/SiteLand.place */
    static Area square(Claim c) {
        int side = LandSize.M.side, x = c.x0 + (c.x1 - c.x0 + 1 - side) / 2, z = c.z0 + (c.z1 - c.z0 + 1 - side) / 2;
        return new Area(x, z, x + side - 1, z + side - 1);
    }

    /** 192x192 launch site footprint centered on (cx, cz). */
    static Area spotAt(int cx, int cz) {
        int side = LandSize.M.side, x0 = cx - side / 2, z0 = cz - side / 2;
        return new Area(x0, z0, x0 + side - 1, z0 + side - 1);
    }

    /** Returns the player's claim at center if ALL of Area a lies inside the player's owned claims, else null. */
    static Claim ownerCovering(ServerPlayer p, Area a) {
        ServerLevel ow = p.server.overworld();
        List<Claim> mine = new ArrayList<>();
        for (Claim c : PropertyData.get(ow).deeds) if (c.isMember(p.getUUID())) mine.add(c);
        if (mine.isEmpty()) return null;
        for (int ix = 0; ix <= 4; ix++) {
            int x = a.x0() + (a.x1() - a.x0()) * ix / 4;
            for (int iz = 0; iz <= 4; iz++) {
                int z = a.z0() + (a.z1() - a.z0()) * iz / 4;
                boolean in = false;
                for (Claim c : mine) if (c.contains(x, z)) { in = true; break; }
                if (!in) return null;
            }
        }
        int cx = a.cx(), cz = a.cz();
        for (Claim c : mine) if (c.contains(cx, cz)) return c;
        return mine.get(0);
    }

    /** Checks ONLY the chosen 192x192 Area a (not the entire surrounding claim) for oil, existing buildings, pads, or active orders. */
    static String whySpot(ServerLevel ow, Area a) {
        for (OilPlots.Plot p : OilPlots.all()) if (a.intersects(OilLand.area(p))) return "Overlaps an oil plot.";
        for (ConstructData.Site s : ConstructData.get(ow).sites.values())
            if (s.x1b >= a.x0() && s.x0b <= a.x1() && s.z1b >= a.z0() && s.z0b <= a.z1()) return "Overlaps an existing building.";
        if (PadBuy.overlaps(ow.getServer(), a.x0(), a.z0(), a.x1(), a.z1())) return "Overlaps an existing launch pad.";
        String taken = Campus.spotTaken(ow, a.x0(), a.z0(), a.x1(), a.z1());
        if (taken != null) return taken;
        if (!FortOrders.pending(ow, a.x0(), a.z0(), a.x1(), a.z1()).isEmpty()) return "A builder order is already working here.";
        return "";
    }

    /** brief = the same in a few words, for the list */
    private record Seen(long at, String why, String brief) {}
    private static final Map<Area, Seen> SEEN = new HashMap<>();
    private static final long KEEP = 1200;
    static void forget() { SEEN.clear(); }

    /** True if block position q is a property deed boundary/sale sign belonging to any claim. */
    static boolean isClaimSign(ServerLevel ow, BlockPos q) {
        long key = q.asLong();
        for (Claim c : PropertyData.get(ow).deeds) if (c.signs.contains(key) || c.signPos == key) return true;
        return false;
    }

    static String things(ServerLevel ow, Claim c, boolean fresh) {
        return things(ow, square(c), q -> c.signs.contains(q.asLong()) || c.signPos == q.asLong() || isClaimSign(ow, q), fresh);
    }
    /** Machines, chests, signs and anything built there, also where nothing is loaded. "" = none, WAIT = still being read. fresh = look again now. */
    static String things(ServerLevel ow, Area a, Predicate<BlockPos> skip, boolean fresh) {
        long now = ow.getGameTime();
        Seen s = SEEN.get(a);
        if (!fresh && s != null && now >= s.at && now - s.at < KEEP) return s.why;
        if (SEEN.size() > 200) SEEN.clear();
        ChunkLook.Look look = ChunkLook.forSale(ow, a, skip, false);
        if (!look.hits().isEmpty()) {
            BlockPos q = look.hits().get(0);
            int n = look.hits().size();
            return seen(a, now, n + (n == 1 ? " machine, chest or sign" : " machines, chests or signs"), "the first at " + q.getX() + ", " + q.getY() + ", " + q.getZ(), q);
        }
        LaunchLook.Look built = LaunchLook.built(ow, a, skip);
        if (!built.hits().isEmpty()) {
            LaunchLook.Hit h = built.hits().get(0);
            int n = built.hits().size();
            return seen(a, now, n == 1 ? "1 block" : (n >= LaunchLook.MOST ? "over " : "") + n + " blocks", "the first is " + h.block().getName().getString() + " at " + h.at().toShortString(), h.at());
        }
        if (look.waiting() || built.waiting()) return WAIT;
        SEEN.put(a, new Seen(now, "", ""));
        return "";
    }
    private static String seen(Area a, long now, String what, String first, BlockPos at) {
        String why = "Something stands on this land: " + what + ", " + first + ".";
        SEEN.put(a, new Seen(now, why, what + ", first at " + at.getX() + ", " + at.getZ()));
        return why;
    }
    static String underHim(ServerPlayer p, Choice ch) {
        for (Claim c : ch.all) {
            if (!c.contains(p.getBlockX(), p.getBlockZ()) || ch.ok.contains(c) || ch.checking.contains(c) || !why(p.server.overworld(), c).isEmpty()) continue;
            Seen s = SEEN.get(square(c));
            if (s != null) return s.brief;
        }
        return "";
    }

    /** ok = may be chosen; checking = its chunks are still being read; hidden = why the others are not shown, each with a count */
    record Choice(List<Claim> ok, List<Claim> checking, Map<String, Integer> hidden, List<Claim> all) {}

    static Choice choice(ServerPlayer p) {
        ServerLevel ow = p.server.overworld();
        List<Claim> ok = new ArrayList<>(), checking = new ArrayList<>(), all = new ArrayList<>();
        Map<String, Integer> hidden = new java.util.LinkedHashMap<>();
        for (Claim c : PropertyData.get(ow).deeds) if (c.isMember(p.getUUID())) all.add(c);
        all.sort(Comparator.comparingDouble(c -> far(p, c)));
        for (Claim c : all) {
            String why = why(ow, c);
            // one plot is read at a time, the nearest first
            if (why.isEmpty()) why = checking.isEmpty() || SEEN.containsKey(square(c)) ? things(ow, c, false) : WAIT;
            if (why.isEmpty()) ok.add(c);
            else if (why.equals(WAIT)) checking.add(c);
            else hidden.merge(why.startsWith("Something") ? BUILT : why, 1, Integer::sum);
        }
        return new Choice(ok, checking, hidden, all);
    }

    static double far(ServerPlayer p, Claim c) {
        double dx = Math.max(0, Math.max(c.x0 - p.getX(), p.getX() - c.x1)), dz = Math.max(0, Math.max(c.z0 - p.getZ(), p.getZ() - c.z1));
        return Math.hypot(dx, dz);
    }
    static String name(Claim c) { return "Land at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2; }
    static String where(ServerPlayer p, Claim c) {
        String size = (c.x1 - c.x0 + 1) + " x " + (c.z1 - c.z0 + 1);
        double far = far(p, c);
        if (far < 1) return size + ", you stand on it";
        double dx = (c.x0 + c.x1) / 2.0 - p.getX(), dz = (c.z0 + c.z1) / 2.0 - p.getZ();
        String ns = dz < 0 ? "north" : "south", ew = dx < 0 ? "west" : "east";
        String dir = Math.abs(dx) > 2 * Math.abs(dz) ? ew : Math.abs(dz) > 2 * Math.abs(dx) ? ns : ns + "-" + ew;
        return size + ", " + String.format("%,d", Math.round(far)) + " blocks " + dir;
    }
    static Claim standing(ServerPlayer p, Choice ch) {
        for (Claim c : ch.ok) if (c.contains(p.getBlockX(), p.getBlockZ())) return c;
        return null;
    }
    static Claim byId(ServerPlayer p, int id) {
        for (Claim c : PropertyData.get(p.server.overworld()).deeds) if (c.id == id && c.isMember(p.getUUID())) return c;
        return null;
    }
}
