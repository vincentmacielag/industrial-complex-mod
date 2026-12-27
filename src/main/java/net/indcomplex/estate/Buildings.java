/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.estate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.indcomplex.campus.Builds;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.campus.Slot;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Checks;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.Land;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class Buildings {
    private Buildings() {}

    public static final String[] LOOKS = {"Brick Mill", "Concrete Tilt-Up", "White High-Bay", "Corrugated Steel"};
    private static final String[] LOOKED = {"estate_warehouse_", "estate_jet_", "estate_aircraft_"};

    public static boolean off(String piece) { return piece.startsWith("estate_") && !Estate.on(); }

    /** The catalogue lists them under their own heading. */
    public static void group(Map<String, Catalogue.Piece> pieces) {
        pieces.replaceAll((id, p) -> !id.startsWith("estate_") ? p : new Catalogue.Piece(p.id(), p.label(), "Site buildings", p.fort(), p.tier(),
                p.tpl(), p.styles(), p.sizes(), p.base(), p.tierNames()));
    }

    // ------------------------------------------------------------------ lot rank

    public static int rankOf(String piece) {
        if ("hangar".equals(piece)) return 6;
        if ("aerospace_works".equals(piece)) return 7;
        if ("launch_test".equals(piece)) return 5;
        Facility f = Facility.ofPiece(piece);
        if (f == null) return 0;
        return switch (f) {
            case AIRCRAFT_PLANT -> 6;
            case ENGINE_TEST_SITE -> 5;
            case JET_PLANT, ROCKET_FACTORY, COMPLEX, ARMOR_PLANT, WEAPONS_PLANT -> 4;
            default -> 0;
        };
    }

    public static boolean jetPlant(ServerLevel lv, BlockPos pos) { return inside(lv, pos, what -> Facility.ofPiece(what) == Facility.JET_PLANT); }

    /** AeroGate: true when pos is inside a finished building (or its lot/deed) that stands in for a lot of this rank. */
    public static boolean plant(ServerLevel lv, BlockPos pos, int needRank) { return inside(lv, pos, what -> rankOf(what) >= needRank); }

    private static boolean inside(ServerLevel lv, BlockPos pos, java.util.function.Predicate<String> which) {
        if (!Estate.on()) return false;
        ServerLevel ow = lv.getServer().overworld();
        if (lv != ow) return false;
        Claim at = PropertyData.get(ow).claimAt(pos.getX(), pos.getZ());
        Claim deed = at != null && at.kind == Claim.Kind.DEED && at.owner != null ? at : null;
        for (ConstructData.Site s : ConstructData.get(ow).sites.values()) {
            if (s.wall || !s.done || !which.test(s.what)) continue;
            Area a = Estate.lot(s);
            if (pos.getX() >= a.x0() && pos.getX() <= a.x1() && pos.getZ() >= a.z0() && pos.getZ() <= a.z1()
                    && pos.getY() >= s.floorY && pos.getY() <= s.floorY + 30) return true;
            if (deed != null && deed.contains((s.x0b + s.x1b) / 2, (s.z0b + s.z1b) / 2)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the free spot

    /** Building, apron, roads and the ground-works box of one order. note = a sentence for the player, or "". */
    public record Proposal(BuildPlan.Spot spot, List<Area> roads, List<Area> parking, Area box, String note) {}

    private static Claim deed(ServerLevel ow, int claimId) {
        for (Claim c : PropertyData.get(ow).deeds) if (c.id == claimId) return c;
        return null;
    }

    /** Buildings on the site and those still on order: footprint and front. */
    private static List<BuildPlan.Spot> standing(ServerLevel ow, EstateData.Site site) {
        List<BuildPlan.Spot> out = new ArrayList<>();
        for (ConstructData.Site b : Estate.buildings(ow, site)) out.add(new BuildPlan.Spot(Estate.lot(b), Estate.footprint(b), b.rot));
        for (Order o : CampusData.get(ow.getServer()).orders.values()) {
            if (!o.open() || site.claims.stream().noneMatch(id -> o.on(Claim.Kind.DEED, id))) continue;
            for (Slot s : o.slots) {
                if (!s.kind.equals("building") || s.state == Slot.State.DONE || s.state == Slot.State.SKIPPED) continue;
                ConstructData.Site b = new ConstructData.Site();
                b.x0b = s.x0; b.z0b = s.z0; b.x1b = s.x1; b.z1b = s.z1; b.rot = s.rot;
                out.add(new BuildPlan.Spot(Estate.lot(b), Estate.footprint(b), s.rot));
            }
        }
        return out;
    }

    /** The proposal for a w x d building after skipping that many free spots. null = no room. */
    static Proposal propose(List<Area> land, List<BuildPlan.Spot> have, int w, int d, int skip) { return propose(land, have, List.of(), w, d, skip); }

    static Proposal propose(List<Area> land, List<BuildPlan.Spot> have, List<Area> avoid, int w, int d, int skip) {
        List<Area> taken = new ArrayList<>(avoid), solid = new ArrayList<>(), roads = new ArrayList<>();
        for (BuildPlan.Spot s : have) { taken.add(s.lot()); solid.add(s.building()); roads.add(BuildPlan.strip(s.lot(), s.rot())); }
        Area lot = Fit.spot(land, taken, w, d);
        for (int i = 0; i < skip && lot != null; i++) { taken.add(lot); lot = Fit.spot(land, taken, w, d); }
        if (lot == null) return null;
        BuildPlan.Spot spot = BuildPlan.spot(lot, w, d);
        Area strip = BuildPlan.strip(lot, spot.rot());
        solid.add(spot.building());
        List<Area> pave = new ArrayList<>(List.of(strip));
        String note = "";
        Area box = lot;
        if (!roads.isEmpty()) {
            List<Area> way = BuildPlan.join(land, solid, strip, roads);
            Area with = way == null ? null : BuildPlan.bounds(lot, way);
            if (with != null && BuildPlan.inside(land, with)) { pave.addAll(way); box = with; }
            else note = "No road can be laid from here to your other buildings: join it by hand.";
        }
        return new Proposal(spot, pave, List.of(BuildPlan.apron(spot.building(), spot.rot())), box, note);
    }

    private static Proposal propose(ServerLevel ow, EstateData.Site site, Catalogue.Piece piece, int skip) {
        int w = 0, d = 0;
        for (int[] s : piece.sizes()) { w = Math.max(w, s[0]); d = Math.max(d, s[1]); }
        List<Area> land = Estate.areas(ow, site);
        List<BuildPlan.Spot> have = standing(ow, site);
        boolean pad = piece.id().equals(Facility.LAUNCH_PAD.piece);
        for (List<Area> avoid : List.of(net.indcomplex.land.PlotRoads.driveAreas(ow.getServer(), site.claims), List.<Area>of()))
            for (int k = skip; k < skip + (pad ? 60 : 1); k++) {
                Proposal p = propose(land, have, avoid, w, d, k);
                if (p == null) break;
                if (!pad || Land.launchRefusal(ow, p.spot().lot()) == null) return p;
            }
        return null;
    }

    // ------------------------------------------------------------------ the order

    /** Orders one facility on a suggested spot. No money and no block changes until the player confirms the survey. */
    public static Outcome order(ServerPlayer p, int claimId, String pieceId, String firm, int skip, int look) {
        if (!Estate.on()) return Outcome.no("Shared sites are switched off on this server.");
        ServerLevel ow = p.server.overworld();
        Claim c = deed(ow, claimId);
        if (c == null || !c.isMember(p.getUUID())) return Outcome.no("That is not your land.");
        EstateData.Site site = Estate.siteOf(ow, c);
        Catalogue.Piece piece = Catalogue.piece(pieceId);
        if (site == null || piece == null || Facility.ofPiece(pieceId) == null) return Outcome.no("That cannot be built on this land.");
        Proposal pr = propose(ow, site, piece, skip);
        if (pr == null) return Outcome.no("There is no free spot for it on this site. Add land or pick something smaller.");
        Area b = pr.spot().building();
        // the order belongs to the plot under the building
        Claim under = c;
        for (Claim x : Estate.claims(ow, site))
            if (x.isMember(p.getUUID()) && b.cx() >= x.x0 && b.cx() <= x.x1 && b.cz() >= x.z0 && b.cz() <= x.z1) under = x;
        return Campus.surveyLot(p, under.id, pieceId, firm, b.cx(), b.cz(), pr.spot().rot(), pr.box(), pr.roads(), pr.parking(), pr.note(), look);
    }

    // ------------------------------------------------------------------ the screen's data

    private static CompoundTag area(Area a) { return a.toTag(); }

    /** Everything the build screen shows. claimId below 0 = the land under the player. */
    public static CompoundTag view(ServerPlayer p, int claimId, String pieceId, String firm, int skip) {
        CompoundTag t = new CompoundTag();
        ServerLevel ow = p.server.overworld();
        Claim c = claimId >= 0 ? deed(ow, claimId) : p.level() == ow ? PropertyData.get(ow).claimAt(p.getBlockX(), p.getBlockZ()) : null;
        EstateData.Site site = c == null || !c.isMember(p.getUUID()) ? null : Estate.siteOf(ow, c);
        if (!Estate.on() || site == null) {
            t.putString("say", !Estate.on() ? "Shared sites are switched off on this server." : "Stand on your own parcel (bought at the land office) and open this again.");
            return t;
        }
        t.putInt("claim", c.id);
        Catalogue.Firm f = Catalogue.firm(firm);
        ListTag firms = new ListTag();
        for (Catalogue.Firm x : Campus.firms()) {
            if (f == null || !f.facilities()) f = x;
            CompoundTag o = new CompoundTag(); o.putString("id", x.id()); o.putString("name", x.name()); firms.add(o);
        }
        t.put("firms", firms);
        if (f == null) { t.putString("say", "There is no builder firm on this server."); return t; }
        t.putString("firm", f.id());
        ListTag list = new ListTag();
        Catalogue.Piece chosen = null;
        for (Facility fac : Facility.values()) {
            Catalogue.Piece piece = Catalogue.piece(fac.piece);
            if (piece == null || !Catalogue.offered(fac.piece)) continue;
            String base = fac.piece;
            int looks = 1;
            for (String l : LOOKED) if (base.startsWith(l)) looks = 4;
            CompoundTag o = new CompoundTag();
            o.putString("piece", base); o.putString("label", fac.label); o.putInt("looks", looks);
            int[] s = fac.footprint();
            o.putString("size", s[0] + " x " + s[1]); o.putLong("price", Catalogue.price(f, piece, 0));
            list.add(o);
            boolean mine = looks == 1 ? base.equals(pieceId) : pieceId.startsWith(base.substring(0, base.length() - 1));
            if (mine) chosen = Catalogue.piece(pieceId);
        }
        t.put("list", list);
        ListTag no = new ListTag();
        for (NotHere.Entry e : NotHere.ALL) no.add(StringTag.valueOf(e.what() + ": " + e.why()));
        t.put("no", no);
        ListTag layouts = new ListTag();
        for (Preset pre : Presets.all()) {
            if (!pre.id().startsWith("estate_") || pre.parcel().side > Math.min(c.x1 - c.x0, c.z1 - c.z0) + 1) continue;
            CompoundTag o = new CompoundTag(); o.putString("id", pre.id()); o.putString("label", pre.label()); layouts.add(o);
        }
        t.put("layouts", layouts);
        ListTag land = new ListTag(), built = new ListTag();
        for (Area a : Estate.areas(ow, site)) land.add(area(a));
        for (BuildPlan.Spot s : standing(ow, site)) built.add(area(s.building()));
        t.put("land", land); t.put("built", built);
        ListTag lots = new ListTag();
        for (BuildPlan.Spot s : standing(ow, site)) lots.add(area(s.lot()));
        t.put("lots", lots);
        t.putInt("px", p.getBlockX()); t.putInt("pz", p.getBlockZ());
        if (chosen != null) {
            t.putString("piece", chosen.id()); t.putInt("skip", skip);
            Proposal pr = propose(ow, site, chosen, skip);
            if (pr == null) t.putString("spot", skip > 0 ? "No other free spot. Press First spot." : "No room: the shaded ground stays clear for truck yards and roads. Add land or go smaller.");
            else {
                Area b = pr.spot().building();
                int dx = b.cx() - p.getBlockX(), dz = b.cz() - p.getBlockZ();
                t.put("at", area(b));
                ListTag roads = new ListTag();
                for (Area a : pr.roads()) roads.add(area(a));
                t.put("roads", roads);
                t.putString("spot", "Free spot at " + b.cx() + ", " + b.cz() + " (" + (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz))
                        + " blocks from you), front " + (pr.spot().rot() == 0 ? "south" : "east") + ". " + pr.note());
            }
        }
        return t;
    }

    // ------------------------------------------------------------------ check

    static void check(Checks.Report r) {
        String[] all = {"estate_yard", "estate_chip_factory", "estate_rocket_factory"};
        List<String> ids = new ArrayList<>(List.of(all));
        for (String l : LOOKED) for (char k = 'a'; k <= 'd'; k++) ids.add(l + k);
        int missing = 0;
        String first = "";
        for (String id : ids) if (Catalogue.piece(id) == null && missing++ == 0) first = id;
        r.check("all 15 site buildings are on the builders' price list", missing == 0, missing + " missing, first " + first);
        for (String l : LOOKED) {
            boolean same = true;
            Catalogue.Piece a = Catalogue.piece(l + "a");
            for (char k = 'b'; a != null && k <= 'd'; k++) {
                Catalogue.Piece b = Catalogue.piece(l + k);
                same &= b != null && b.base()[0] == a.base()[0] && b.size(0)[0] == a.size(0)[0] && b.size(0)[1] == a.size(0)[1];
            }
            r.check(l + "looks are the same size and price", a != null && same);
        }
        r.check("aircraft plant stands in for rank 6, jet and rocket plants for 4", rankOf("estate_aircraft_c") == 6 && rankOf("estate_jet_d") == 4
                && rankOf("estate_rocket_factory") == 4 && rankOf("estate_warehouse_a") == 0);
        r.check("hangar 6, aerospace plant 7, engine test ground 5", rankOf("hangar") == 6 && rankOf("aerospace_works") == 7 && rankOf("launch_test") == 5);
        // a whole L site filled one order at a time: nothing overlaps and every road joins
        List<Area> land = List.of(new Area(0, 0, 303, 303));
        List<BuildPlan.Spot> have = new ArrayList<>();
        int[][] sizes = {{97, 65}, {65, 49}, {49, 33}, {48, 36}, {64, 48}, {33, 25}, {49, 33}};
        int clash = 0, cut = 0, placed = 0;
        for (int[] s : sizes) {
            Proposal pr = propose(land, have, s[0], s[1], 0);
            if (pr == null) continue;
            for (BuildPlan.Spot o : have) {
                if (o.building().intersects(pr.spot().building())) clash++;
                for (Area road : pr.roads()) if (o.building().intersects(road)) clash++;
            }
            if (!pr.note().isEmpty()) cut++;
            have.add(pr.spot());
            placed++;
        }
        r.check("seven facilities fit on an L site one after another", placed == sizes.length, placed);
        r.check("no building or road runs into another building", clash == 0, clash);
        r.check("every road joins the ones already there", cut == 0, cut + " not joined");
    }
}
