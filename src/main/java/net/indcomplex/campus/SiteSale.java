/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.estate.Estate;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyNet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 042 milsite: a plot under one half of a building is not sold or handed on alone. It goes together with the plot under the other half. */
public final class SiteSale {
    private SiteSale() {}
    private record Asked(List<Integer> ids, long total, long until, int inside) {}
    /** What the confirm page shows for plots that go together. ready = every plot was looked through, so the next press may sell. */
    public record Joint(String say, long total, boolean ready, List<BlockPos> inside) {}
    private static final Map<UUID, Asked> ASKED = new HashMap<>();
    private static boolean together;
    public static boolean together() { return together; }
    static void forget() { ASKED.clear(); together = false; }

    private static String named(SiteLand.Tie t) {
        Catalogue.Piece p = Catalogue.piece(t.site().what);
        return (p == null ? "building" : p.label()) + " at " + t.site().cx + ", " + t.site().cz;
    }
    /** c and everything bound to it by such buildings, through each other. */
    static List<Claim> bound(ServerLevel lv, Claim c, List<SiteLand.Tie> ties) {
        List<Claim> out = new ArrayList<>(List.of(c));
        for (int i = 0; i < out.size(); i++) for (SiteLand.Tie t : ties) if (t.land().contains(out.get(i)))
            for (Claim o : t.land()) if (!out.contains(o)) out.add(o);
        return out;
    }

    private static String refusal(ServerPlayer p, ServerLevel ow, List<Claim> all) {
        for (Claim o : all) {
            if (!p.getUUID().equals(o.owner)) return "A building stands across the border to land that is not yours.";
            String no = net.indcomplex.datacenter.DataCenter.handover(p.server, o);
            if (no == null) no = net.indcomplex.landsale.Busy.why(o);
            var site = Estate.siteOf(ow, o);
            if (no == null && (site == null || !all.containsAll(Estate.claims(ow, site)))) no = Estate.sellRefusal(ow, o);
            if (no != null) return no;
        }
        return null;
    }
    private static long total(PropertyData d, List<Claim> all) { return all.stream().mapToLong(d::sellBack).sum(); }
    private static List<Integer> ids(List<Claim> all) { return all.stream().map(o -> o.id).sorted().toList(); }

    /** For the confirm page: null = c is sold alone. Else which building binds which plots, the sum and what is still inside on all of them; the next sale within a minute then sells them. */
    public static Joint look(ServerPlayer p, ServerLevel ow, PropertyData d, Claim c) {
        if (!SiteLand.on() || c.kind != Claim.Kind.DEED) return null;
        List<SiteLand.Tie> ties = SiteLand.ties(ow, SiteLand.group(ow, c));
        List<Claim> all = bound(ow, c, ties);
        return all.size() < 2 ? null : look(p, ow, d, c, ties, all);
    }
    private static Joint look(ServerPlayer p, ServerLevel ow, PropertyData d, Claim c, List<SiteLand.Tie> ties, List<Claim> all) {
        ASKED.remove(p.getUUID());
        long total = total(d, all);
        String no = refusal(p, ow, all);
        if (no != null) return new Joint(no, total, true, List.of());
        List<BlockPos> inside = new ArrayList<>();
        boolean ready = true;
        for (Claim o : all) {
            var seen = net.indcomplex.landsale.ChunkLook.stocked(ow, net.indcomplex.landsale.Area.of(o));
            if (seen.waiting()) ready = false; else inside.addAll(seen.hits());
        }
        if (ready) ASKED.put(p.getUUID(), new Asked(ids(all), total, ow.getServer().getTickCount() + 1200, inside.size()));
        SiteLand.Tie t = ties.stream().filter(x -> x.land().contains(c)).findFirst().orElse(ties.get(0));
        String others = String.join(" and ", all.stream().filter(o -> o != c).map(o -> (o.x0 + o.x1) / 2 + ", " + (o.z0 + o.z1) / 2).toList());
        return new Joint("The " + named(t) + " stands across the border. This plot and the one at " + others + " are sold together for " + Stepper.money(total) + ". Or take the building down first.", total, ready, inside);
    }

    public static String sell(ServerPlayer p, ServerLevel ow, PropertyData d, Claim c) {
        if (together || !SiteLand.on() || c.kind != Claim.Kind.DEED) return null;
        List<SiteLand.Tie> ties = SiteLand.ties(ow, SiteLand.group(ow, c));
        List<Claim> all = bound(ow, c, ties);
        if (all.size() < 2) return null;
        String no = refusal(p, ow, all);
        if (no != null) return no;
        long total = total(d, all);
        Asked a = ASKED.remove(p.getUUID());
        if (a == null || a.until < ow.getServer().getTickCount() || !a.ids.equals(ids(all)) || a.total != total) {
            Joint q = look(p, ow, d, c, ties, all);
            if (!q.ready) return "Not sold: the plots that go together are still being looked through for items. Press Sell again in a moment.";
            int n = q.inside.size();
            return "Not sold yet. " + q.say + (n == 0 ? "" : " Still inside: " + boxes(n) + ", one at " + q.inside.get(0).toShortString() + ".") + " Sell again within a minute sells them.";
        }
        together = true;
        try { for (Claim o : all) PropertyNet.sell(p, ow, d, o); }
        finally { together = false; }
        return "Sold " + all.size() + " plots together for " + Stepper.money(total) + "." + (a.inside == 0 ? "" : " Left on the land: " + boxes(a.inside) + ".");
    }
    private static String boxes(int n) { return n + (n == 1 ? " container with items" : " containers with items"); }

    /** Handing plots to a company or back: null when no building is cut by it. */
    public static String cut(ServerLevel ow, Collection<Claim> moving) {
        if (!SiteLand.on()) return null;
        for (Claim c : moving) if (c.kind == Claim.Kind.DEED) for (SiteLand.Tie t : SiteLand.ties(ow, SiteLand.group(ow, c)))
            if (t.land().contains(c) && !moving.containsAll(t.land()))
                return "The " + named(t) + " stands across the border to your next plot. Join the two first (Buy land > Your site), then both move together.";
        return null;
    }
}
