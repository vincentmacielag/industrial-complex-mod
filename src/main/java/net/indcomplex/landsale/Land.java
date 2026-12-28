/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.landsale;

import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.hq.HqConfig;
import net.indcomplex.hq.Outcome;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.Claim;
import net.indcomplex.property.LandDeedItem;
import net.indcomplex.property.LotPrice;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.NoStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class Land {
    private Land() {}
    /** Parcels per owner or company; they do not count against the deed cap. */
    public static final int MAX_PARCELS = LandNumbers.MAX_PARCELS;
    /** Longest a search for free land may hold the server, in nanoseconds. */
    private static final long SEARCH = 20_000_000L;

    public static boolean on() { return HqConfig.land() && net.indcomplex.core.Lanes.on("hq"); }

    public static LandQuote quote(ServerLevel ow, UUID buyer, LandSize size, int x, int z) {
        return quote(ow, buyer, size, x, z, ow.getServer().getPlayerList().getPlayer(buyer), false);
    }

    static LandQuote quote(ServerLevel ow, UUID buyer, LandSize size, int x, int z, ServerPlayer p, boolean wait) {
        return quote(ow, buyer, size, size.at(x, z), p, wait, true);
    }

    public static LandQuote piece(ServerPlayer p, LandSize size, Area a) {
        return quote(p.server.overworld(), p.getUUID(), size, a, p, false, false);
    }

    private static LandQuote quote(ServerLevel ow, UUID buyer, LandSize size, Area a, ServerPlayer p, boolean wait, boolean whole) {
        NationMap map = NationMap.of(ow);
        String nation = map == null ? null : map.nationAt(a.cx(), a.cz());
        nation = nation == null ? "" : nation;
        boolean coast = map != null && Overlap.water(ow, map, a.grow(16)) > 0;
        int standing = p == null || nation.isEmpty() ? 0 : Hooks.standing.get(p, nation);
        PropertyData d = PropertyData.get(ow);
        int chunks = 0;
        for (int cx = a.x0() >> 4; cx <= a.x1() >> 4; cx++)
            for (int cz = a.z0() >> 4; cz <= a.z1() >> 4; cz++) {
                boolean mine = false;
                for (Claim c : d.deeds) if ((buyer.equals(c.owner) || c.isMember(buyer)) && c.contains(cx * 16, cz * 16)) { mine = true; break; }
                if (!mine) chunks++;
            }
        BlockPos town = Hooks.townCenter.get(ow);
        long perChunk = LandDeedItem.landPrice(Math.hypot(a.cx() - town.getX(), a.cz() - town.getZ()));
        long price = LandNumbers.price(chunks, perChunk, size.factor, LotPrice.nation(nation), coast, standing);
        List<Refusal> no = new ArrayList<>();
        if (!on()) no.add(new Refusal("off", HqConfig.OFF, a.cx(), a.cz()));
        if (size.ordinal() > LandSize.L.ordinal() && !net.indcomplex.estate.Estate.on()) no.add(new Refusal("off", "Parcels this big are switched off on this server.", a.cx(), a.cz()));
        if (p != null) {
            String full = whole ? limitRefusal(ow, buyer, Business.payerOf(p), a) : null;
            if (full != null) no.add(new Refusal("limit", full, a.cx(), a.cz()));
            if (standing < 0) no.add(new Refusal("standing", net.indcomplex.factions.Nation.shortName(nation) + " will not sell to you at " + a.cx() + ", " + a.cz() + ": your standing is " + standing + " and it needs 0 or better.", a.cx(), a.cz()));
        }
        no.addAll(Overlap.parcel(ow, size, a, buyer, wait));
        if (p != null && whole) {
            long bal = Business.balance(p) >= 0 ? Business.balance(p) : Hooks.balance.balance(p);
            if (bal < price) no.add(new Refusal("money", "This parcel at " + a.cx() + ", " + a.cz() + " costs " + money(price) + " and " + Business.payerName(p) + " has " + money(bal) + ".", a.cx(), a.cz()));
        }
        return new LandQuote(a, size, nation, coast, price, Math.round(price * 0.85), ParcelPower.empty(a), no);
    }

    public static LandQuote quote(ServerPlayer p, LandSize size, int x, int z) {
        return quote(p.server.overworld(), p.getUUID(), size, x, z, p, false);
    }

    /** Quotes again and only then charges, adds the deed claim and the parcel facts, all in this tick. */
    public static Outcome buy(ServerPlayer p, LandSize size, int x, int z) { return buy(p, size, x, z, 0, false); }

    static Outcome buy(ServerPlayer p, LandSize size, int x, int z, long shown, boolean wait) {
        if (!on()) return Outcome.no(HqConfig.OFF);
        ServerLevel ow = p.server.overworld();
        LandQuote q = quote(ow, p.getUUID(), size, x, z, p, wait);
        if (!q.ok()) return Outcome.no(q.refusals().get(0).say());
        if (shown > 0 && shown != q.price()) return Outcome.no("The price here is now " + money(q.price()) + ". Press Buy again.");
        if (!Hooks.charge.charge(p, q.price(), "Land parcel")) return Outcome.no("This parcel costs " + money(q.price()) + " and it could not be paid.");
        PropertyData d = PropertyData.get(ow);
        Claim c = new Claim(Claim.Kind.DEED, d.nextDeed++);
        Area a = q.area();
        c.x0 = a.x0(); c.z0 = a.z0(); c.x1 = a.x1(); c.z1 = a.z1();
        c.owner = p.getUUID(); c.ownerName = p.getGameProfile().getName(); c.paid = q.price(); c.business = ""; c.biz = Business.takePaid(p);
        d.deeds.add(c); d.setDirty();
        LandData.get(p.server).put(new Parcel(c.id, q.nation(), size, q.coast(), ow.getGameTime()));
        NoStructures.changed();
        LandEdges.show(p, a);
        return Outcome.yes("You bought a " + size.side + " x " + size.side + " parcel at " + a.cx() + ", " + a.cz() + " for " + money(q.price()) + ". Its edges are marked while you are there. To build on it, open Sites on your tablet.");
    }

    public static void edges(ServerPlayer p, Area a) { LandEdges.show(p, a); }

    /** The Realty desk took a deed claim back: forget its parcel facts. */
    public static void sold(ServerLevel ow, Claim c) {
        net.indcomplex.oil.site.OilLand.sold(ow, c);
        LandData data = LandData.get(ow.getServer());
        if (c.kind != Claim.Kind.DEED || !data.isParcel(c.id)) return;
        data.remove(c.id);
        NoStructures.changed();
    }

    /** What a search gives back. spots pass everything the price check looks at (only the money may be short: poor).
     *  waiting = saved land is still being read, ask again. unseen = part of a spot was never generated. why = a refusal that hid squares. */
    public record Found(List<Area> spots, boolean waiting, boolean unseen, boolean poor, String why) {}

    private static final class Search {
        final ServerPlayer p; final LandSize size;
        final List<Area> found = new ArrayList<>(), pending = new ArrayList<>();
        boolean unseen, poor, read;   // read = wait for the saved chunks (self-check only)
        String why;
        Search(ServerPlayer p, LandSize size) { this.p = p; this.size = size; }
        int taken() { return found.size() + pending.size(); }
        Found done() { return new Found(found, !pending.isEmpty(), unseen, poor, why); }
    }

    public static Found nextToDock(ServerPlayer p, LandSize size) {
        ServerLevel ow = p.server.overworld();
        Search s = new Search(p, size);
        long end = System.nanoTime() + SEARCH;
        for (Claim c : PropertyData.get(ow).exts) {
            if (!"drydock".equals(c.lotKind) || c.owner == null || !c.isMember(p.getUUID())) continue;
            int mx = (c.x0 + c.x1) / 2, mz = (c.z0 + c.z1) / 2, half = size.side / 2;
            gaps:
            for (int gap = 16; gap <= 160 && s.taken() < 5; gap += 16)
                for (int slide = 0; slide <= 128; slide = slide <= 0 ? 32 - slide : -slide) {
                    int[][] tries = {{c.x1 + gap + half, mz + slide}, {c.x0 - gap - half, mz + slide}, {mx + slide, c.z1 + gap + half}, {mx + slide, c.z0 - gap - half}};
                    for (int[] t : tries) {
                        if (System.nanoTime() > end || s.taken() >= 5) break gaps;
                        consider(s, size.at(t[0], t[1]));
                    }
                }
        }
        return s.done();
    }

    // 042 milsite: below
    public static Found nextToLand(ServerPlayer p, LandSize size) {
        ServerLevel ow = p.server.overworld();
        Search s = new Search(p, size);
        String biz = Business.payerOf(p);
        long end = System.nanoTime() + SEARCH;
        List<Claim> mine = new ArrayList<>(PropertyData.get(ow).deeds);
        mine.removeIf(c -> biz.isEmpty() ? !p.getUUID().equals(c.owner) || c.company() : !c.company() || !biz.equals(c.biz));
        mine.sort(Comparator.comparingLong(c -> Math.abs((long) (c.x0 + c.x1) / 2 - p.getBlockX()) + Math.abs((long) (c.z0 + c.z1) / 2 - p.getBlockZ())));
        int side = size.side, half = side / 2;
        for (Claim c : mine) {
            int[] xs = {c.x0, c.x1 + 1 - side, (c.x0 + c.x1 + 1 - side) / 2}, zs = {c.z0, c.z1 + 1 - side, (c.z0 + c.z1 + 1 - side) / 2};
            for (int i = 0; i < 3; i++) for (int[] t : new int[][]{{c.x1 + 1, zs[i]}, {c.x0 - side, zs[i]}, {xs[i], c.z1 + 1}, {xs[i], c.z0 - side}}) {
                if (System.nanoTime() > end || s.taken() >= 5) return s.done();
                Area a = size.at(t[0] + half, t[1] + half);
                Area b = Area.of(c);
                if (a.x0() <= b.x1() + 1 && b.x0() <= a.x1() + 1 && a.z0() <= b.z1() + 1 && b.z0() <= a.z1() + 1 && !a.intersects(b)) consider(s, a);
            }
        }
        return s.done();
    }

    /** "Find free land": the nearest few parcels that pass, around near. */
    public static Found findFree(ServerPlayer p, LandSize size, BlockPos near) { return findFree(p, size, near, false); }

    static Found findFree(ServerPlayer p, LandSize size, BlockPos near, boolean read) {
        Search s = new Search(p, size);
        s.read = read;
        long end = System.nanoTime() + SEARCH;
        int step = 64;
        List<int[]> ring = new ArrayList<>();
        for (int r = 0; r <= 64 && s.taken() < 5 && System.nanoTime() < end; r++) {
            ring.clear();
            for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) if (Math.max(Math.abs(i), Math.abs(j)) == r) ring.add(new int[]{i * step, j * step});
            ring.sort(Comparator.comparingInt(v -> v[0] * v[0] + v[1] * v[1]));
            for (int[] v : ring) {
                if (s.taken() >= 5 || System.nanoTime() > end) break;
                consider(s, size.at(near.getX() + v[0], near.getZ() + v[1]));
            }
        }
        return s.done();
    }

    /** The cheap rules first, then the same quote the price check makes (containers, limit, standing), without loading a chunk. */
    private static void consider(Search s, Area a) {
        ServerLevel ow = s.p.server.overworld();
        for (Area f : s.found) if (f.intersects(a)) return;
        for (Area f : s.pending) if (f.intersects(a)) return;
        if (!Overlap.rules(ow, s.size, a, s.p.getUUID(), true).isEmpty()) return;
        boolean wait = false, poor = false;
        for (Refusal r : quote(ow, s.p.getUUID(), s.size, a, s.p, s.read, true).refusals()) {
            if (r.code().equals("wait")) wait = true;
            else if (r.code().equals("money")) poor = true;
            else { if (!r.code().equals("things")) s.why = r.say(); return; }
        }
        if (wait) { s.pending.add(a); return; }
        s.found.add(a);
        s.poor |= poor;
        s.unseen |= ChunkLook.unseen(ow, a);
    }

    public static String launchRefusal(ServerLevel ow, Area a) {
        BlockPos spawn = Hooks.townCenter.get(ow);
        NationMap map = NationMap.of(ow);
        if (Overlap.distance(a, spawn.getX(), spawn.getZ()) < LandNumbers.LAUNCH)
            return "No launch pad here: the town at " + spawn.getX() + ", " + spawn.getZ() + " is closer than " + LandNumbers.LAUNCH + " blocks.";
        if (map != null) for (NationMap.Site s : map.sites)
            if ((s.kind().equals("town") || s.kind().equals("capital") || s.kind().equals("city")) && Overlap.distance(a, s.x(), s.z()) - s.size() / 2.0 < LandNumbers.LAUNCH)
                return "No launch pad here: " + s.name() + " at " + s.x() + ", " + s.z() + " is closer than " + LandNumbers.LAUNCH + " blocks.";
        return null;
    }

    public static boolean isParcel(ServerLevel ow, Claim c) {
        return c != null && c.kind == Claim.Kind.DEED && LandData.get(ow.getServer()).isParcel(c.id);
    }
    public static List<Claim> parcelsOf(ServerPlayer p) {
        List<Claim> out = new ArrayList<>();
        ServerLevel ow = p.server.overworld();
        for (Claim c : PropertyData.get(ow).deeds) if (isParcel(ow, c) && c.isMember(p.getUUID())) out.add(c);
        return out;
    }

    /** Parcels held by the account that would pay: a company (biz) or the player's own name. */
    static int held(ServerLevel ow, UUID player, String biz) {
        return held(ow, player, biz, false);
    }

    /** Parcels inside the huge-land blocks and all others are counted apart. */
    static int held(ServerLevel ow, UUID player, String biz, boolean big) {
        int n = 0;
        for (Claim c : PropertyData.get(ow).deeds) {
            if (!isParcel(ow, c) || net.indcomplex.estate.Estate.extraPiece(c.id)) continue;
            if (c.key.startsWith("park_")) continue;
            if (net.indcomplex.area.BigLand.inBlock(Area.of(c)) != big) continue;
            if (biz.isEmpty() ? player.equals(c.owner) && !c.company() : biz.equals(c.biz)) n++;
        }
        return n;
    }

    public static int most(Area a) { return net.indcomplex.area.BigLand.inBlock(a) ? net.indcomplex.area.BigLand.MAX_IN_BLOCKS : MAX_PARCELS; }

    public static String limitRefusal(ServerLevel ow, UUID buyer, String biz, Area a) {
        boolean big = net.indcomplex.area.BigLand.inBlock(a);
        int held = held(ow, buyer, biz, big);
        if (held < most(a)) return null;
        return (biz.isEmpty() ? "You already hold " : "The company already holds ") + held + (big ? " parcels on the huge lands" : " parcels") + ", the most there can be; sell one first.";
    }

    static String money(long v) { return String.format("$%,d", v); }
}
