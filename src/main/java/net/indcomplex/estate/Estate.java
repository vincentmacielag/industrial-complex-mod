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
import java.util.UUID;
import net.indcomplex.business.Business;
import net.indcomplex.business.BizData;
import net.indcomplex.company.CompanyData;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Lanes;
import net.indcomplex.group.GroupOps;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.LandData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class Estate {
    private Estate() {}

    /** Blocks of edge two claims must share to be one site. */
    public static final int JOIN = 16;

    public static boolean on() { return Lanes.on("estate"); }

    // ------------------------------------------------------------------ the site record

    /** The site of a parcel (or of a deed already in one); a parcel without a record gets one. null = not site land. */
    public static EstateData.Site siteOf(ServerLevel ow, Claim c) {
        if (c == null || c.kind != Claim.Kind.DEED) return null;
        EstateData d = EstateData.get(ow.getServer());
        EstateData.Site s = holding(ow, c);
        if (s != null || !LandData.get(ow.getServer()).isParcel(c.id)) return s;
        s = d.create("");
        s.claims.add(c.id);
        return s;
    }

    /** The recorded site of a claim. A piece that changed owner or company since it was added drops out here. */
    static EstateData.Site holding(ServerLevel ow, Claim c) {
        EstateData d = EstateData.get(ow.getServer());
        EstateData.Site s = d.holding(c.id);
        if (s == null || claims(ow, s).stream().anyMatch(o -> o.id == c.id)) return s;
        s.claims.remove(c.id);
        d.setDirty();
        return null;
    }

    /** The recorded site whose land is at pos, or null. Makes nothing. */
    public static EstateData.Site siteAt(ServerLevel ow, BlockPos pos) {
        Claim c = PropertyData.get(ow).claimAt(pos.getX(), pos.getZ());
        return c == null || c.kind != Claim.Kind.DEED ? null : holding(ow, c);
    }

    /** True when two claims belong to the same owner side (same active company, or same personal owner). */
    public static boolean sameHolder(Claim a, Claim b) {
        if (a == null || b == null) return false;
        if (a.company() && b.company()) return a.biz.equals(b.biz);
        return !a.company() && !b.company() && java.util.Objects.equals(a.owner, b.owner);
    }

    /** The site's deed claims, in the order they joined; only those with the same owner or company as the first. */
    public static List<Claim> claims(ServerLevel ow, EstateData.Site s) {
        List<Claim> out = new ArrayList<>();
        PropertyData d = PropertyData.get(ow);
        for (int id : s.claims) for (Claim c : d.deeds) if (c.id == id) {
            if (out.isEmpty() || sameHolder(c, out.get(0))) out.add(c);
            break;
        }
        return out;
    }

    public static List<Area> areas(ServerLevel ow, EstateData.Site s) {
        List<Area> out = new ArrayList<>();
        for (Claim c : claims(ow, s)) out.add(Area.of(c));
        return out;
    }

    /** The buildings standing or being built on the site (walls are not facilities). */
    public static List<ConstructData.Site> buildings(ServerLevel ow, EstateData.Site s) {
        List<Area> land = areas(ow, s);
        List<ConstructData.Site> out = new ArrayList<>();
        for (ConstructData.Site b : ConstructData.get(ow).sites.values()) {
            if (b.wall) continue;
            int x = (b.x0b + b.x1b) / 2, z = (b.z0b + b.z1b) / 2;
            for (Area a : land) if (x >= a.x0() && x <= a.x1() && z >= a.z0() && z <= a.z1()) { out.add(b); break; }
        }
        return out;
    }

    public static Area footprint(ConstructData.Site b) {
        return new Area(Math.min(b.x0b, b.x1b), Math.min(b.z0b, b.z1b), Math.max(b.x0b, b.x1b), Math.max(b.z0b, b.z1b));
    }

    /** The ground a building uses as Fit counts it: sides, apron in front (front = south turned by rot), gap behind. */
    public static Area lot(ConstructData.Site b) {
        Area f = footprint(b);
        Direction front = Direction.SOUTH;
        for (int i = 0; i < (b.rot & 3); i++) front = front.getClockWise();
        int w = Fit.SIDE, e = Fit.SIDE, n = Fit.SIDE, s = Fit.SIDE;
        switch (front) {
            case SOUTH -> { s = Fit.FRONT; n = Fit.BACK; }
            case NORTH -> { n = Fit.FRONT; s = Fit.BACK; }
            case WEST -> { w = Fit.FRONT; e = Fit.BACK; }
            default -> { e = Fit.FRONT; w = Fit.BACK; }
        }
        return new Area(f.x0() - w, f.z0() - n, f.x1() + e, f.z1() + s);
    }

    public static List<Area> taken(ServerLevel ow, EstateData.Site s) {
        List<Area> out = new ArrayList<>();
        for (ConstructData.Site b : buildings(ow, s)) out.add(lot(b));
        return out;
    }

    /** Do two pieces of land touch along at least JOIN blocks (or lie one in the other)? */
    public static boolean attached(Area a, Area b) {
        int x = Math.min(a.x1(), b.x1()) - Math.max(a.x0(), b.x0()) + 1, z = Math.min(a.z1(), b.z1()) - Math.max(a.z0(), b.z0()) + 1;
        return x > 0 && z > 0 || x == 0 && z >= JOIN || z == 0 && x >= JOIN;
    }

    /** Is every piece reachable from the first through attached ones? */
    public static boolean connected(List<Area> land) {
        if (land.size() < 2) return true;
        List<Area> left = new ArrayList<>(land), reach = new ArrayList<>();
        reach.add(left.remove(0));
        for (int i = 0; i < reach.size(); i++) {
            Area a = reach.get(i);
            left.removeIf(b -> { if (!attached(a, b)) return false; reach.add(b); return true; });
        }
        return left.isEmpty();
    }

    // ------------------------------------------------------------------ companies

    public static boolean companyAllowed(MinecraftServer server, Claim land, String bizId) {
        BizData bd = BizData.get(server);
        BizData.Biz b = bd.biz.get(bizId);
        if (b == null || land.owner == null) return false;
        if (b.role(land.owner) == BizData.OWNER) return true;
        BizData.Biz holder = land.biz.isEmpty() ? null : bd.biz.get(land.biz);
        if (holder == null) return false;
        CompanyData cd = CompanyData.get(server);
        BizData.Biz mine = holder.holding ? holder : GroupOps.parentOf(bd, cd, holder.id);
        BizData.Biz theirs = GroupOps.parentOf(bd, cd, b.id);
        return mine != null && (theirs == mine || b == mine);
    }

    /** What a building is called on screen. */
    public static String buildingName(ConstructData.Site b) {
        Facility f = Facility.ofPiece(b.what);
        net.indcomplex.construct.Catalogue.Piece piece = net.indcomplex.construct.Catalogue.piece(b.what);
        return f != null ? f.label : piece != null ? piece.label() : b.what;
    }

    /**
     * "Who may use this building" settings that a sale, a close or a move would leave behind: on this land, or given to company biz
     * (null = none). Returns the buildings' names; clear also takes the settings away, so the land's own rules apply again.
     */
    public static List<String> staleRunBy(MinecraftServer s, java.util.Collection<Claim> land, String biz, boolean clear) {
        List<String> out = new java.util.ArrayList<>();
        EstateData d = EstateData.get(s);
        ConstructData data = ConstructData.get(s.overworld());
        PropertyData claims = PropertyData.get(s.overworld());
        for (EstateData.Site site : d.sites.values()) {
            for (var it = site.company.entrySet().iterator(); it.hasNext();) {
                var e = it.next();
                ConstructData.Site b = data.sites.get(e.getKey());
                Claim on = b == null ? null : claims.claimAt((b.x0b + b.x1b) / 2, (b.z0b + b.z1b) / 2);
                if (!e.getValue().equals(biz) && (on == null || land.stream().noneMatch(c -> c.kind == on.kind && c.id == on.id))) continue;
                if (b != null) out.add(buildingName(b));
                if (clear) { it.remove(); d.setDirty(); }
            }
        }
        return out;
    }

    /** A company was sold or closed: nothing stays shared with it, or shared by someone else on its land. */
    public static void companyGone(MinecraftServer s, String bizId) {
        PropertyData d = PropertyData.get(s.overworld());
        List<Claim> held = new java.util.ArrayList<>(d.lots.values());
        held.addAll(d.deeds);
        held.addAll(d.exts);
        held.removeIf(c -> !bizId.equals(c.biz));
        staleRunBy(s, held, bizId, true);
    }

    /** 043: the company whose building stands at pos on a shared site, or "". */
    public static String companyAt(ServerLevel ow, BlockPos pos) {
        EstateData.Site s = on() ? siteAt(ow, pos) : null;
        return s == null ? "" : companyAt(ow, s, pos.getX(), pos.getZ());
    }

    /** The company of the building at pos on this claim's site, or "" when it has none. */
    static String companyAt(ServerLevel ow, EstateData.Site s, int x, int z) {
        if (s.company.isEmpty()) return "";
        ConstructData data = ConstructData.get(ow);
        for (var e : s.company.entrySet()) {
            ConstructData.Site b = data.sites.get(e.getKey());
            if (b == null) continue;
            Area f = footprint(b);
            if (x >= f.x0() && x <= f.x1() && z >= f.z0() && z <= f.z1()) return Business.nameOf(e.getValue()) == null ? "" : e.getValue();
        }
        return "";
    }

    /** Protection: TRUE may, FALSE may not, null = the claim rule as before (also outside a company's building). */
    public static Boolean access(Player p, BlockPos pos) {
        if (!on() || p.level().isClientSide || p.level().dimension() != Level.OVERWORLD) return null;
        ServerLevel ow = (ServerLevel) p.level();
        Claim c = PropertyData.get(ow).claimAt(pos.getX(), pos.getZ());
        if (c == null || c.kind != Claim.Kind.DEED) return null;
        EstateData.Site s = holding(ow, c);
        if (s == null) return null;
        String biz = companyAt(ow, s, pos.getX(), pos.getZ());
        if (biz.isEmpty()) return null;
        UUID u = p.getUUID();
        return u.equals(c.owner) || Business.isMember(biz, u);
    }

    // ------------------------------------------------------------------ land limit and selling

    /** Land.held: true for an attached piece, which does not count as another parcel. */
    public static boolean extraPiece(int claimId) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (!on() || server == null) return false;
        EstateData.Site s = EstateData.get(server).holding(claimId);
        if (s == null) return false;
        LandData land = LandData.get(server);
        List<Claim> mine = claims(server.overworld(), s);
        if (mine.stream().noneMatch(c -> c.id == claimId)) return false;
        for (Claim c : mine) if (land.isParcel(c.id)) return c.id != claimId;
        return false;
    }

    /** Realty sell: null = may be sold, else why not (a building on it, or the site would fall apart). One plot alone sells as before. */
    public static String sellRefusal(ServerLevel ow, Claim c) {
        if (!on() || c.kind != Claim.Kind.DEED) return null;
        EstateData.Site s = holding(ow, c);
        if (s == null || claims(ow, s).size() < 2) return null;
        Sorters.prune(ow, s);
        Area piece = Area.of(c);
        for (ConstructData.Site b : ConstructData.get(ow).sites.values())
            if (!b.wall && footprint(b).intersects(piece))
                return "A building stands on this piece of your site. Sell the other pieces first, or take the building down.";
        for (var set : List.of(s.keep, s.ship))
            for (long at : set) {
                BlockPos q = BlockPos.of(at);
                if (q.getX() >= piece.x0() && q.getX() <= piece.x1() && q.getZ() >= piece.z0() && q.getZ() <= piece.z1())
                    return "A marked chest stands on this piece at " + q.getX() + ", " + q.getZ() + ". Unmark or move it first.";
            }
        List<Area> rest = new ArrayList<>();
        for (Claim o : claims(ow, s)) if (o.id != c.id) rest.add(Area.of(o));
        return connected(rest) ? null : "Selling this piece would cut your site in two. Sell an outer piece first.";
    }

    /** Realty sell, after the claim is gone. */
    public static void sold(ServerLevel ow, Claim c) {
        if (c.kind != Claim.Kind.DEED) return;
        EstateData d = EstateData.get(ow.getServer());
        net.indcomplex.land.PlotRoads.sold(ow.getServer(), c);
        EstateData.Site s = d.holding(c.id);
        if (s == null) return;
        s.claims.remove(c.id);
        if (s.claims.isEmpty()) {
            for (UUID id : new ArrayList<>(s.sorters)) { Entity e = ow.getEntity(id); if (e != null) e.discard(); }
            d.sites.remove(s.id);
        } else {
            ConstructData data = ConstructData.get(ow);
            List<Area> land = areas(ow, s);
            s.company.keySet().removeIf(k -> {
                ConstructData.Site b = data.sites.get(k);
                return b == null || land.stream().noneMatch(a -> a.intersects(footprint(b)));
            });
        }
        d.setDirty();
    }
}
