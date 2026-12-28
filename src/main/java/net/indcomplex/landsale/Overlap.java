/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.landsale;

import net.indcomplex.core.Hooks;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.Claim;
import net.indcomplex.property.ParkLayout;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class Overlap {
    private Overlap() {}
    private static final Set<String> TOWNS = Set.of("town", "capital", "city", "colony", "village", "insurgent_city", "insurgent_village");
    private static List<int[]> planned;

    static void clear() { planned = null; }
    private static List<int[]> plannedBoxes() {
        if (planned == null) planned = net.indcomplex.factions.PlannedReserve.boxes();
        return planned;
    }

    /** The hard test, also for normal new deeds and grants: every lot, ext, deed and dock claim (sold or not) except the buyer's own deeds, and planned land. */
    public static List<Refusal> hard(ServerLevel ow, Area a, UUID buyer) {
        List<Refusal> out = new ArrayList<>();
        hard(out, ow, a, buyer, false);
        return out;
    }

    /** For a new deed or land grant chunk: null = free of other land and planned sites, else one sentence. */
    public static String deed(ServerLevel ow, int cx, int cz, UUID buyer) {
        if (!Land.on()) return null;   // switched off: deeds and grants as before
        List<Refusal> out = new ArrayList<>();
        hard(out, ow, new Area(cx * 16, cz * 16, cx * 16 + 15, cz * 16 + 15), buyer, true);
        return out.isEmpty() ? null : out.get(0).say();
    }

    private static boolean hard(List<Refusal> out, ServerLevel ow, Area a, UUID buyer, boolean first) {
        PropertyData d = PropertyData.get(ow);
        for (Claim c : d.lots.values()) if (claim(out, a, c) && first) return true;
        for (Claim c : d.exts) if (claim(out, a, c) && first) return true;
        for (Claim c : d.deeds) if ((buyer == null || !c.isMember(buyer)) && claim(out, a, c) && first) return true;
        for (int[] b : plannedBoxes()) if (a.intersects(new Area(b[0], b[1], b[2], b[3]))) { add(out, "planned", "Something of the world map is going to be built", b[0], b[1]); if (first) return true; break; }
        if (Hooks.planned(a.box())) { add(out, "planned", "A site is already set aside for a building", a.cx(), a.cz()); if (first) return true; }
        if (net.indcomplex.oil.site.OilLand.reserved(ow, a)) { add(out, "oilplot", "An oil plot for sale lies here (/oilplots)", a.cx(), a.cz()); if (first) return true; }
        return saved(out, ow, a, first);
    }

    /** Sites the game has already built or ordered and saved: camps, military, oil, rail. */
    private static boolean saved(List<Refusal> out, ServerLevel ow, Area a, boolean first) {
        var s = ow.getServer();
        for (var c : net.indcomplex.crime.CrimeData.get(s).camps) {
            BlockPos p = BlockPos.of(c.centre);
            if (near(a, p.getX(), p.getZ(), 40)) { add(out, "camp", "An armed camp stands", p.getX(), p.getZ()); if (first) return true; break; }
        }
        for (var m : net.indcomplex.military.MilData.get(ow).sites)
            if (near(a, m.center.getX(), m.center.getZ(), Math.max(m.w, m.d) / 2 + 16)) { add(out, "military", "A military site stands", m.center.getX(), m.center.getZ()); if (first) return true; break; }
        for (var o : net.indcomplex.oil.OilData.get(s).sites) if (box(a, o.box(), 4)) { add(out, "oil", "An oil or fuel site stands", o.x(), o.z()); if (first) return true; break; }
        Area wide = a.grow(LandNumbers.ROAD + 2);
        rail:
        for (var line : net.indcomplex.rail.RailNet.get(ow).lines.values()) {
            var t = line.track;
            if (t == null) continue;
            for (int i = 0; i < t.n; i += 4)
                if (near(wide, (int) t.x[i], (int) t.z[i], 0)) { add(out, "rail", "A railway line runs", (int) t.x[i], (int) t.z[i]); if (first) return true; break rail; }
        }
        return false;
    }

    /** For a self-check: null when the parcel rules allow this square, else the first reason. */
    public static String firstRefusal(ServerLevel ow, LandSize size, Area a, UUID buyer) {
        List<Refusal> no = rules(ow, size, a, buyer, true);
        return no.isEmpty() ? null : no.get(0).say();
    }

    /** hard() plus the rules only parcels have, without the look for containers and machines. first = stop at the first refusal. */
    static List<Refusal> rules(ServerLevel ow, LandSize size, Area a, UUID buyer, boolean first) {
        List<Refusal> out = new ArrayList<>();
        NationMap map = NationMap.of(ow);
        if (map != null) {
            int e = LandNumbers.EDGE;
            if ((a.x0() < -e || a.z0() < -e || a.x1() >= e || a.z1() >= e) && !net.indcomplex.area.BigLand.allows(a)) add(out, "edge", "The land ends at the edge of the map, " + e + " blocks out; this square goes past it", a.cx(), a.cz());
        } else {
            var b = ow.getWorldBorder();
            if (a.x0() < b.getMinX() || a.z0() < b.getMinZ() || a.x1() >= b.getMaxX() || a.z1() >= b.getMaxZ()) add(out, "edge", "This square goes past the edge of the world", a.cx(), a.cz());
        }
        if (first && !out.isEmpty()) return out;
        BlockPos town = net.indcomplex.core.Hooks.townCenter.get(ow);
        if (distance(a, town.getX(), town.getZ()) < LandNumbers.SPAWN) { add(out, "spawn", "Too close to the Industrial Exchange town", town.getX(), town.getZ()); if (first) return out; }
        PropertyData d = PropertyData.get(ow);
        if (d.parkState != PropertyData.STATE_NONE && a.intersects(new Area(d.ox + ParkLayout.X_MIN - 16, d.oz + ParkLayout.Z_MIN - 16, d.ox + ParkLayout.X_MAX + 16, d.oz + ParkLayout.Z_MAX + 16))) {
            add(out, "park", "That land belongs to the Industrial Park", d.ox, d.oz); if (first) return out;
        }
        Area wide = a.grow(LandNumbers.NEIGHBOUR);
        List<Claim> all = new ArrayList<>(d.lots.values()); all.addAll(d.exts); all.addAll(d.deeds);
        for (Claim c : all) {
            if (c.owner == null || c.isMember(buyer) || a.intersects(Area.of(c)) || !wide.intersects(Area.of(c))) continue;
            add(out, "neighbour", "Another owner's land is closer than " + LandNumbers.NEIGHBOUR + " blocks", c.x0, c.z0); if (first) return out; break;
        }
        LandData land = LandData.get(ow.getServer());
        for (Claim c : d.deeds) if (buyer != null && c.isMember(buyer) && land.isParcel(c.id) && a.intersects(Area.of(c))) {
            add(out, "own", "Your own parcel already covers part of this", c.x0, c.z0); if (first) return out; break;
        }
        for (var s : net.indcomplex.construct.ConstructData.get(ow).sites.values()) {
            boolean ours = buyer != null && (s.owner.equals(buyer) || net.indcomplex.business.Business.canUse(buyer, s.owner)
                    || (s.payer != null && !s.payer.isEmpty() && net.indcomplex.business.Business.isMember(s.payer, buyer)));
            if (ours || !a.grow(4).intersects(new Area(Math.min(s.x0b, s.x1b), Math.min(s.z0b, s.z1b), Math.max(s.x0b, s.x1b), Math.max(s.z0b, s.z1b)))) continue;
            add(out, "building", "Another player's building stands", s.x0b, s.z0b); if (first) return out; break;
        }
        // gang sites, desert towns and pharma houses count against parcels only: one of them may be a player's own
        var server = ow.getServer();
        for (var h : net.indcomplex.heists.HeistData.get(server).sites) if (box(a, h.box(), 4)) { add(out, "site", "Another company's site stands", h.pos().getX(), h.pos().getZ()); if (first) return out; break; }
        for (var q : net.indcomplex.desert.DesertData.get(server).sites) if (near(a, q.pos.getX(), q.pos.getZ(), q.radius() + 16)) { add(out, "site", "A desert settlement stands", q.pos.getX(), q.pos.getZ()); if (first) return out; break; }
        for (var q : net.indcomplex.pharma.PharmaData.get(server).placed) if (q.hasBox && box(a, q.box(), 4)) { add(out, "site", "A pharmacy or laboratory stands", q.box().minX(), q.box().minZ()); if (first) return out; break; }
        if (map != null) {
            for (NationMap.Site s : map.sites) {
                if (!TOWNS.contains(s.kind()) || !near(a, s.x(), s.z(), s.size() / 2 + LandNumbers.TOWN)) continue;
                add(out, "town", "Too close to " + s.name(), s.x(), s.z()); if (first) return out; break;
            }
            int[] at = line(map.roads, a.grow(LandNumbers.ROAD));
            if (at != null) { add(out, "road", "A road runs through this", at[0], at[1]); if (first) return out; }
            at = line(net.indcomplex.living.road.LivingRoads.lines(), a.grow(LandNumbers.ROAD));
            if (at != null) { add(out, "road", "A road runs through this", at[0], at[1]); if (first) return out; }
            at = line(map.rails, a.grow(LandNumbers.ROAD));
            if (at != null) { add(out, "rail", "A railway line runs through this", at[0], at[1]); if (first) return out; }
        }
        if (hard(out, ow, a, buyer, first) && first) return out;
        if (map != null) {
            double wet = water(ow, map, a), most = size == LandSize.S ? LandNumbers.WATER_S : LandNumbers.WATER_BIG;
            if (wet > most) add(out, "water", "Too much water: " + Math.round(wet * 100) + "% of it, and at most " + Math.round(most * 100) + "% is allowed for this size", a.cx(), a.cz());
        }
        return out;
    }

    /** Every parcel rule including containers and machines on land that is not the buyer's. */
    public static List<Refusal> parcel(ServerLevel ow, Area a, UUID buyer) {
        return parcel(ow, sizeOf(a), a, buyer, false);
    }
    static List<Refusal> parcel(ServerLevel ow, LandSize size, Area a, UUID buyer, boolean wait) {
        List<Refusal> out = rules(ow, size, a, buyer, false);
        if (!out.isEmpty()) return out;   // the look through the ground costs more: only for a square that is otherwise free
        PropertyData d = PropertyData.get(ow);
        List<Area> mine = new ArrayList<>();
        for (Claim c : d.deeds) if (c.isMember(buyer)) mine.add(Area.of(c));
        var look = ChunkLook.forSale(ow, a, q -> mine.stream().anyMatch(m -> q.getX() >= m.x0() && q.getX() <= m.x1() && q.getZ() >= m.z0() && q.getZ() <= m.z1()), wait);
        if (!look.hits().isEmpty()) {
            BlockPos q = look.hits().get(0);
            add(out, "things", "Somebody's containers, machines or signs stand on this land", q.getX(), q.getZ());
        } else if (look.waiting()) add(out, "wait", "Still looking at the ground, one moment", a.cx(), a.cz());
        return out;
    }

    private static LandSize sizeOf(Area a) {
        for (LandSize s : LandSize.values()) if (a.width() <= s.side) return s;
        return LandSize.L;
    }

    /** Share of the square that is under the sea, from the map's own heights (no chunk). */
    static double water(ServerLevel ow, NationMap map, Area a) {
        int sea = net.indcomplex.core.ChunkGate.sea(ow), wet = 0, n = 0;
        for (int x = a.x0() + 4; x <= a.x1(); x += 8)
            for (int z = a.z0() + 4; z <= a.z1(); z += 8) { n++; if (map.heightAt(x, z) < sea - 0.5) wet++; }
        return n == 0 ? 0 : wet / (double) n;
    }

    private static int[] line(List<NationMap.Line> lines, Area a) {
        var r = new Rectangle2D.Double(a.x0(), a.z0(), a.width(), a.depth());
        for (var l : lines) {
            int[][] p = l.pts();
            for (int i = 1; i < p.length; i++)
                if (r.intersectsLine(p[i - 1][0], p[i - 1][1], p[i][0], p[i][1])) return new int[]{Math.max(a.x0(), Math.min(a.x1(), p[i][0])), Math.max(a.z0(), Math.min(a.z1(), p[i][1]))};
        }
        return null;
    }

    static double distance(Area a, int x, int z) {
        double dx = Math.max(0, Math.max(a.x0() - x, x - a.x1())), dz = Math.max(0, Math.max(a.z0() - z, z - a.z1()));
        return Math.sqrt(dx * dx + dz * dz);
    }
    private static boolean near(Area a, int x, int z, int half) { return a.intersects(new Area(x - half, z - half, x + half, z + half)); }
    private static boolean box(Area a, BoundingBox b, int m) { return a.intersects(new Area(b.minX() - m, b.minZ() - m, b.maxX() + m, b.maxZ() + m)); }

    private static void add(List<Refusal> out, String code, String what, int x, int z) {
        out.add(new Refusal(code, what + " at " + x + ", " + z + ".", x, z));
    }
    private static boolean claim(List<Refusal> out, Area a, Claim c) {
        if (!a.intersects(Area.of(c))) return false;
        add(out, "claim", c.owner == null ? "A lot that is for sale lies in the way" : "Land that is already owned lies in the way", c.x0, c.z0);
        return true;
    }
}
