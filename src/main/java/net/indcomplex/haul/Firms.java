/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.haul;

import net.indcomplex.core.Companies;
import net.indcomplex.map.NationMap;

import java.util.*;

/** The firms that send loads, their yards (the first road gate of a town or capital) and how offers are made up. */
public final class Firms {
    private Firms() {}

    public record Goods(String name, int cls) {}
    public record Firm(String id, List<Goods> goods) {}
    /** a loading spot: where the first road enters a town or capital */
    public record Yard(String site, String name, int x, int z, int land) {}

    public static final int ZONE = HaulPay.ZONE, MIN_DISTANCE = HaulPay.MIN_DISTANCE, NEAR = HaulPay.NEAR;

    private static Goods g(String n) { return new Goods(n, HaulPay.GENERAL); }
    private static Goods h(String n) { return new Goods(n, HaulPay.HEAVY); }
    private static Goods f(String n) { return new Goods(n, HaulPay.FRAGILE); }
    private static Goods r(String n) { return new Goods(n, HaulPay.RUSH); }

    public static final List<Firm> FIRMS = List.of(
            new Firm("keystone_steel", List.of(g("Steel stock"), h("Plate stacks"))),
            new Firm("volt_wire", List.of(f("Electronics"), g("Cable drums"))),
            new Firm("bauxite_bay", List.of(g("Aluminum billets"), h("Ingot pallets"))),
            new Firm("bedrock_builders", List.of(g("Building supplies"), h("Concrete pipe"))),
            new Firm("hartmann_machine_tools", List.of(h("Machine bases"), f("Instruments"), r("Spare parts"))),
            new Firm("meridian_motors", List.of(g("Machine parts"), h("Engines"))),
            new Firm("northfield_titanium", List.of(g("Titanium bar"), h("Forging blanks"))),
            new Firm("sparrow_tooling", List.of(f("Optics"), r("Spare tooling"))),
            new Firm("redline_chemical", List.of(g("Drummed coolant"), r("Medical supplies"))),
            new Firm("great_lakes_steel", List.of(g("Steel coil"), h("Beam bundles"))),
            new Firm("atlas_aerospace", List.of(f("Avionics"), r("Spare parts"))),
            new Firm("northgate_arms", List.of(g("Sealed crates"))),
            new Firm("port_authority", List.of(g("Port freight"), h("Container gear"))),
            new Firm("apex_superalloys", List.of(g("Alloy stock"), h("Castings"))));

    public static String firmName(String id) { Companies.Company c = Companies.get(id); return c == null ? id : c.name(); }

    public static List<Yard> yards(NationMap m) {
        List<Yard> out = new ArrayList<>();
        for (NationMap.Site s : m.sites) {
            if (!s.kind().equals("capital") && !s.kind().equals("town")) continue;
            List<NationMap.Gate> g = m.gates(s.id());
            if (g.isEmpty()) continue;
            NationMap.Gate gate = g.get(0);
            out.add(new Yard(s.id(), gate.side() + " gate of " + s.name(), gate.x(), gate.z(), m.roadGroup(s.landmass())));
        }
        return out;
    }

    public static int dist(double ax, double az, double bx, double bz) { return (int) Math.hypot(bx - ax, bz - az); }

    /** the firm that works at this yard: every yard keeps the same two */
    private static Firm firmAt(List<Yard> all, Yard y, int which) {
        int i = Math.max(0, all.indexOf(y));
        return FIRMS.get((i + which * 7) % FIRMS.size());
    }

    /** true when this landmass has at least two yards far enough apart */
    public static boolean canHaul(List<Yard> all, int land) {
        for (Yard a : all) if (a.land() == land) for (Yard b : all) if (b.land() == land && dist(a.x(), a.z(), b.x(), b.z()) >= MIN_DISTANCE) return true;
        return false;
    }

    /** A new offer from this yard carrying at most maxTonnes, or null when nothing is far enough away. */
    public static HaulData.Job offer(List<Yard> all, Yard from, int tonnes, Random rnd) {
        List<Yard> to = new ArrayList<>();
        for (Yard y : all) if (y.land() == from.land() && dist(from.x(), from.z(), y.x(), y.z()) >= MIN_DISTANCE) to.add(y);
        if (to.isEmpty()) return null;
        Yard dest = to.get(rnd.nextInt(to.size()));
        List<Map.Entry<Firm, Goods>> picks = new ArrayList<>();
        for (int w = 0; w < 2; w++) {
            Firm fm = firmAt(all, from, w);
            for (Goods g : fm.goods()) if (fits(g, tonnes)) picks.add(Map.entry(fm, g));
        }
        if (picks.isEmpty()) for (Firm fm : FIRMS) for (Goods g : fm.goods()) if (fits(g, tonnes)) picks.add(Map.entry(fm, g));
        var p = picks.get(rnd.nextInt(picks.size()));
        HaulData.Job j = new HaulData.Job();
        j.firm = p.getKey().id(); j.goods = p.getValue().name(); j.cls = p.getValue().cls(); j.tonnes = tonnes; j.land = from.land();
        j.toFirm = firmAt(all, dest, 0).id();
        j.fromX = from.x(); j.fromZ = from.z(); j.fromName = from.name();
        j.toX = dest.x(); j.toZ = dest.z(); j.toName = dest.name();
        j.pay = HaulPay.list(j.distance(), j.tonnes, j.cls);
        j.deadline = HaulPay.deadline(j.distance(), j.cls);
        return j;
    }
    /** heavy goods are 4 t and up, everything else 2 t and under */
    private static boolean fits(Goods g, int tonnes) { return (g.cls() == HaulPay.HEAVY) == (tonnes >= 4); }

    private static final int[] SIZES = {1, 2, 6, 1, 2, 4, 1, 2, 6, 1, 2, 4};

    /** the tonnage the board is shortest of, measured against the mix a board of this size is filled with; on a tie the rarer one */
    static int lacking(List<HaulData.Job> board) {
        int best = SIZES[0], most = Integer.MIN_VALUE, least = 0;
        for (int t : SIZES) {
            int want = 0, have = 0;
            for (int i = 0; i <= board.size(); i++) if (SIZES[i % SIZES.length] == t) want++;
            for (HaulData.Job j : board) if (j.tonnes == t) have++;
            if (want - have > most || (want - have == most && have < least)) { most = want - have; least = have; best = t; }
        }
        return best;
    }

    public static boolean addOffer(List<Yard> all, List<HaulData.Job> board, int land, double px, double pz, Random rnd) {
        if (!canHaul(all, land)) return false;
        List<Yard> here = new ArrayList<>();
        for (Yard y : all) if (y.land() == land) here.add(y);
        here.sort(Comparator.comparingInt(y -> dist(px, pz, y.x(), y.z())));
        int near = 0;
        for (HaulData.Job j : board) if (dist(px, pz, j.fromX, j.fromZ) <= NEAR) near++;
        int pool = here.size();
        if (near < 4) {
            pool = 0;
            for (Yard y : here) if (dist(px, pz, y.x(), y.z()) <= NEAR) pool++;
            pool = Math.max(pool, Math.min(3, here.size()));
        }
        int tonnes = lacking(board);
        for (int tries = 0; tries < 20; tries++) {
            HaulData.Job j = offer(all, here.get(rnd.nextInt(Math.max(1, pool))), tonnes, rnd);
            if (j != null) { board.add(j); return true; }
        }
        return false;
    }

    /** "1,240 blocks north-east", seen from x, z */
    public static String way(double x, double z, double tx, double tz) {
        double dx = tx - x, dz = tz - z;
        String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        int i = (int) Math.round(((Math.toDegrees(Math.atan2(dz, dx)) + 360) % 360) / 45.0) % 8;
        return String.format(Locale.US, "%,d blocks %s", (int) Math.hypot(dx, dz), n[i]);
    }
}
