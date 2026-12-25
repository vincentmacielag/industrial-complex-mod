/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.indcomplex.core.Hooks;
import net.indcomplex.naval.NavalData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;

import java.util.ArrayList;
import java.util.List;

public final class Reach {
    private Reach() {}
    public interface SameLand { boolean test(ServerLevel lv, BlockPos a, BlockPos b); }
    public interface Harbour { BlockPos near(ServerLevel lv, BlockPos p); }
    /** where market purchases come from for this player's position (null = Spawn Town) */
    public interface Market { Place near(ServerLevel lv, BlockPos p); }
    public record Place(BlockPos pos, String name) {}

    public static SameLand SAME_LAND = Reach::byBiomes;
    public static Harbour HARBOUR = null;
    public static Market MARKET = null;

    public static final int HELI_RANGE = 3000, DRONE_RANGE = 800, HARBOUR_NEAR = 400, HARBOUR_NEAR_CONTRACT = 800;

    public static boolean sameLand(ServerLevel lv, BlockPos a, BlockPos b) { return SAME_LAND.test(lv, a, b); }
    public static double dist(BlockPos a, BlockPos b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }

    /** every harbour we know: registered stops of kind "harbour" and the naval module's ports */
    public static List<Place> harbours(MinecraftServer sv) {
        List<Place> out = new ArrayList<>();
        for (ShipData.Stop s : ShipData.get(sv).stops) if (s.kind.equals("harbour")) out.add(new Place(s.at(), s.name));
        try {
            for (NavalData.Port p : NavalData.get(sv.overworld()).ports.values())
                if (out.stream().noneMatch(o -> dist(o.pos(), p.pos) < 120)) out.add(new Place(p.pos, p.name));
        } catch (Throwable ignored) { }
        return out;
    }

    /** nearest harbour within maxDist of pos (horizontal), or null */
    public static Place harbourNear(ServerLevel lv, BlockPos pos, double maxDist) {
        if (HARBOUR != null) { BlockPos h = HARBOUR.near(lv, pos); if (h != null && dist(h, pos) <= maxDist) return new Place(h, "the harbour"); }
        Place best = null; double bd = maxDist;
        for (Place h : harbours(lv.getServer())) { double d = dist(h.pos(), pos); if (d <= bd) { bd = d; best = h; } }
        return best;
    }
    /** For contract goods only: the harbours above and the ports of the nations map (they are built into the coast, no stop or naval entry). */
    public static Place contractHarbour(ServerLevel lv, BlockPos pos, double maxDist) {
        Place best = harbourNear(lv, pos, maxDist);
        var map = net.indcomplex.map.NationMap.of(lv);
        if (map == null) return best;
        return mapHarbour(map, lv.getSeaLevel(), pos, maxDist, best);
    }

    /** The nearest of best and the map's ports. Valemont's outport on the ocean inlet counts too (cargo ships call there). */
    static Place mapHarbour(net.indcomplex.map.NationMap map, int sea, BlockPos pos, double maxDist, Place best) {
        double bd = best == null ? maxDist : dist(best.pos(), pos);
        for (var s : map.sites) {
            int[] h = s.harbour();
            if (h == null) continue;
            BlockPos at = new BlockPos(h[0], sea, h[1]);
            double d = dist(at, pos);
            if (d <= bd) { bd = d; best = new Place(at, s.name()); }
        }
        BlockPos out = new BlockPos(net.indcomplex.cargo.Places.VALEMONT_PORT_X, sea, net.indcomplex.cargo.Places.VALEMONT_PORT_Z);
        if (dist(out, pos) <= bd) best = new Place(out, "Port of Valemont");
        return best;
    }
    /** nearest harbour at any distance */
    public static Place harbourAny(ServerLevel lv, BlockPos pos) { return harbourNear(lv, pos, 1e9); }

    /** where a market purchase starts: the nearest registered market town on the buyer's landmass, else Spawn Town */
    public static Place market(ServerLevel lv, BlockPos from) {
        if (MARKET != null) { Place m = MARKET.near(lv, from); if (m != null) return m; }
        Place best = null; double bd = Double.MAX_VALUE;
        for (ShipData.Stop s : ShipData.get(lv.getServer()).stops) {
            if (!s.kind.equals("market")) continue;
            double d = dist(s.at(), from);
            if (d < bd && sameLand(lv, from, s.at())) { bd = d; best = new Place(s.at(), s.name); }
        }
        if (best != null) return best;
        BlockPos c;
        try { var v = net.indcomplex.travel.Travel.plazaSpot(lv.getServer().overworld()); c = BlockPos.containing(v.x, v.y, v.z); }
        catch (Throwable t) { c = BlockPos.ZERO; }
        return new Place(c, "Spawn Town");
    }

    public interface SiteFinder { Place of(ServerLevel lv, String company, BlockPos from); }
    public static SiteFinder SITE_OF = null;

    /** the nation a company belongs to: a nation id inside the company id, else a stable pick by the id (companies carry no nation yet). null = unknown issuer */
    static String nationOfCompany(String company) {
        if (company == null || company.isEmpty() || net.indcomplex.core.Companies.get(company) == null) return null;
        var all = net.indcomplex.factions.Nation.list();
        if (all.isEmpty()) return null;
        var dc = net.indcomplex.arms.DefCo.ALL.get(company); if (dc != null) return dc.nation();   // r6 link: the defense companies know their country
        for (var n : all) if (company.contains(n.id())) return n.id();
        return all.get(Math.abs(company.hashCode()) % all.size()).id();
    }

    /** Where a contract customer is: its nation's capital (else that nation's nearest site); an unknown issuer = the nearest town or registered stop. */
    public static Place siteOf(ServerLevel lv, String company, BlockPos from) {
        if (SITE_OF != null) { Place h = SITE_OF.of(lv, company, from); if (h != null) return h; }
        var co = company == null ? null : net.indcomplex.core.Companies.get(company);
        String nm = co == null ? "the customer" : co.name();
        try {
            var fd = net.indcomplex.factions.FactionData.get(lv.getServer().overworld());
            String nat = nationOfCompany(company);
            if (nat != null) {
                var cap = fd.capital(nat);
                if (cap != null) return new Place(new BlockPos(cap.x(), cap.y(), cap.z()), nm + " (" + cap.name() + ")");
                net.indcomplex.factions.FactionData.Site best = null; double bd = Double.MAX_VALUE;
                for (var st : fd.sites) if (st.nation().equals(nat)) { double d = dist(new BlockPos(st.x(), st.y(), st.z()), from); if (d < bd) { bd = d; best = st; } }
                if (best != null) return new Place(new BlockPos(best.x(), best.y(), best.z()), nm + " (" + best.name() + ")");
            }
        } catch (Throwable ignored) { }
        Place best = null; double bd = Double.MAX_VALUE;
        for (ShipData.Stop s : ShipData.get(lv.getServer()).stops) { double d = dist(s.at(), from); if (d < bd) { bd = d; best = new Place(s.at(), nm + " (" + s.name + ")"); } }
        if (best != null) return best;
        BlockPos t = Hooks_townCenter(lv);
        return new Place(t, nm + " (Spawn Town)");
    }
    private static BlockPos Hooks_townCenter(ServerLevel lv) {
        try { return net.indcomplex.core.Hooks.townCenter.get(lv.getServer().overworld()); } catch (Throwable t) { return lv.getSharedSpawnPos(); }
    }

    private static boolean byBiomes(ServerLevel lv, BlockPos a, BlockPos b) {
        try {
            var gen = lv.getChunkSource().getGenerator();
            var sampler = lv.getChunkSource().randomState().sampler();
            double dx = b.getX() - a.getX(), dz = b.getZ() - a.getZ(), len = Math.hypot(dx, dz);
            int n = (int) Math.min(200, Math.ceil(len / 48));
            for (int i = 1; i < n; i++) {
                int x = (int) (a.getX() + dx * i / n), z = (int) (a.getZ() + dz * i / n);
                var biome = gen.getBiomeSource().getNoiseBiome(x >> 2, lv.getSeaLevel() >> 2, z >> 2, sampler);
                if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN)) return false;
            }
        } catch (Throwable t) { return true; }
        return true;
    }
}
