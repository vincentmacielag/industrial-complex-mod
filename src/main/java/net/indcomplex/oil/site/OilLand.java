/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.oil.site;

import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.ChunkLook;
import net.indcomplex.landsale.LandData;
import net.indcomplex.landsale.LandNumbers;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.landsale.Overlap;
import net.indcomplex.landsale.Parcel;
import net.indcomplex.landsale.Refusal;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.OilField;
import net.indcomplex.oil.PumpjackBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.NoStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class OilLand {
    private OilLand() {}

    public static final double RICHNESS = 0.8;

    public static Area area(OilPlots.Plot p) { return new Area(p.box().x0(), p.box().z0(), p.box().x1(), p.box().z1()); }

    /** The deed claim of a sold plot, or null. */
    public static Claim claim(ServerLevel ow, OilPlots.Plot p) {
        for (Claim c : PropertyData.get(ow).deeds)
            if (c.x0 == p.box().x0() && c.z0 == p.box().z0() && c.x1 == p.box().x1() && c.z1 == p.box().z1()) return c;
        return null;
    }

    /** Why this player cannot have the plot, or null. Does not look for containers (that needs the saved chunks) and does not check money. */
    static String refusal(ServerLevel ow, OilPlots.Plot plot, UUID buyer) {
        if (OilSites.get(ow.getServer()).sites.containsKey(plot.id())) return "This oil plot is already sold.";
        Area a = area(plot);
        PropertyData d = PropertyData.get(ow);
        LandData land = LandData.get(ow.getServer());
        for (Claim c : d.deeds) if (buyer != null && buyer.equals(c.owner) && land.isParcel(c.id) && a.intersects(Area.of(c)))
            return "Your own parcel at " + c.x0 + ", " + c.z0 + " lies on this plot; sell it first.";
        List<Refusal> no = Overlap.hard(ow, a, buyer);
        return no.isEmpty() ? null : no.get(0).say();
    }

    public static String buy(ServerPlayer p, String plotId) {
        if (!Lanes.on("oil")) return "Oil plots are switched off on this server.";
        OilPlots.Plot plot = OilPlots.plot(plotId);
        if (plot == null) return "There is no such oil plot.";
        ServerLevel ow = p.server.overworld();
        String no = refusal(ow, plot, p.getUUID());
        if (no != null) return no;
        if (Hooks.standing.get(p, plot.country()) < 0)
            return net.indcomplex.factions.Nation.shortName(plot.country()) + " will not sell to you: your standing there must be 0 or better.";
        PropertyData d = PropertyData.get(ow);
        LandData land = LandData.get(p.server);
        String payer = Business.payerOf(p);
        int held = 0;
        for (Claim c : d.deeds) {
            if (!land.isParcel(c.id) || net.indcomplex.estate.Estate.extraPiece(c.id) || c.key.startsWith("park_")) continue;
            if (payer.isEmpty() ? p.getUUID().equals(c.owner) && !c.company() : c.company() && payer.equals(c.biz)) held++;
        }
        if (held >= LandNumbers.MAX_PARCELS) return (payer.isEmpty() ? "You already hold " : "The company already holds ") + held + " parcels, the most there can be; sell one first.";
        List<Area> mine = new ArrayList<>();
        for (Claim c : d.deeds) if (c.isMember(p.getUUID())) mine.add(Area.of(c));
        java.util.function.Predicate<BlockPos> own = q -> mine.stream().anyMatch(m -> q.getX() >= m.x0() && q.getX() <= m.x1() && q.getZ() >= m.z0() && q.getZ() <= m.z1());
        // a refinery already standing: the builders' own signs and unit blocks are part of the land, unless something is in them
        java.util.Set<Long> builders = Facility.builders(p.server, plot);
        var look = ChunkLook.forSale(ow, area(plot), own.or(q -> builders.contains(q.asLong())), false);
        List<BlockPos> hits = new ArrayList<>(look.hits());
        if (!builders.isEmpty()) {
            var full = ChunkLook.stocked(ow, area(plot));
            for (BlockPos q : full.hits()) if (!own.test(q)) hits.add(q);
            if (full.waiting()) return "Still looking at the ground. Press Buy again in a few seconds.";
        }
        if (!hits.isEmpty()) {
            BlockPos q = hits.get(0);
            return "Somebody's containers, machines or signs stand on this plot at " + q.getX() + ", " + q.getZ() + ".";
        }
        if (look.waiting()) return "Still looking at the ground. Press Buy again in a few seconds.";
        long price = OilPlots.price();
        if (!Hooks.charge.charge(p, price, "Oil plot")) return "This oil plot costs " + money(price) + " and " + Business.payerName(p) + " cannot pay it.";
        Claim c = new Claim(Claim.Kind.DEED, d.nextDeed++);
        c.x0 = plot.box().x0(); c.z0 = plot.box().z0(); c.x1 = plot.box().x1(); c.z1 = plot.box().z1();
        c.owner = p.getUUID(); c.ownerName = p.getGameProfile().getName(); c.paid = price; c.business = ""; c.biz = Business.takePaid(p);
        d.deeds.add(c); d.setDirty();
        land.put(new Parcel(c.id, plot.country(), LandSize.L, false, ow.getGameTime()));
        OilSites sites = OilSites.get(p.server);
        RefinerySite site = new RefinerySite(plot.id(), c.owner, c.biz);
        Facility.restore(p.server, site);   // a refinery that already stands on the land comes with it
        sites.sites.put(plot.id(), site);
        sites.setDirty();
        NoStructures.changed();
        net.indcomplex.landsale.Land.edges(p, area(plot));
        OilPlots.Rect f = plot.field();
        net.indcomplex.landsale.Land.edges(p, new Area(f.x0(), f.z0(), f.x1(), f.z1()));
        return null;
    }

    /** Unsold plots are kept free of other land claims, except where there is natural oil: a find of your own can be claimed as before. */
    public static boolean reserved(ServerLevel ow, Area a) {
        if (!Lanes.on("oil")) return false;
        for (OilPlots.Plot p : OilPlots.all()) {
            Area box = area(p);
            if (!a.intersects(box) || a.equals(box) || OilSites.get(ow.getServer()).sites.containsKey(p.id())) continue;
            return !naturalOil(ow, a);
        }
        return false;
    }

    private static boolean naturalOil(ServerLevel ow, Area a) {
        if (a.width() > 256 || a.depth() > 256) return false;
        for (int x = a.x0(); x <= a.x1(); x += 5)
            for (int z = a.z0(); z <= a.z1(); z += 5)
                if (OilField.richnessAt(ow, x, z) >= 0.2) return true;
        return false;
    }

    /** RICHNESS inside the field of a SOLD plot, else 0. OilField.richnessAt takes the larger of this and the natural value. */
    public static double richness(ServerLevel lv, int x, int z) {
        if (lv.dimension() != Level.OVERWORLD) return 0;
        OilPlots.Plot p = OilPlots.at(x, z);
        return p != null && p.field().has(x, z) && OilSites.get(lv.getServer()).sites.containsKey(p.id()) ? RICHNESS : 0;
    }

    private static RefinerySite siteAt(ServerLevel lv, BlockPos pos) {
        if (lv.dimension() != Level.OVERWORLD) return null;
        OilPlots.Plot p = OilPlots.at(pos.getX(), pos.getZ());
        return p != null && p.field().has(pos.getX(), pos.getZ()) ? OilSites.get(lv.getServer()).sites.get(p.id()) : null;
    }

    /** A pumpjack stands on a sold plot: put it in the site list. True = the site collects its oil, the pumpjack must buffer none itself. */
    public static boolean feeds(ServerLevel lv, BlockPos pumpjack) {
        if (!Lanes.on("oil")) return false;
        RefinerySite s = siteAt(lv, pumpjack);
        if (s == null) return false;
        if (s.pumpjacks.add(pumpjack.asLong())) OilSites.get(lv.getServer()).setDirty();
        return true;
    }

    /** A pumpjack first moves what it still held into the site (whole barrels that fit). True = the site has room for more crude. */
    public static boolean room(ServerLevel lv, PumpjackBlockEntity pump) {
        RefinerySite s = siteAt(lv, pump.getBlockPos());
        if (s == null) return false;
        int n = (int) Math.min(pump.buf, (s.capacity(Product.CRUDE) - s.amount(Product.CRUDE)) / RefinerySite.MB);
        if (n > 0) {
            s.add(Product.CRUDE, n * RefinerySite.MB);
            pump.buf -= n;
            OilSites.get(lv.getServer()).setDirty();
        }
        return s.amount(Product.CRUDE) < s.capacity(Product.CRUDE);
    }

    /** True on the refinery half of a plot: no sure oil there, and a pumpjack left on it holds up the building order. */
    public static boolean refineryGround(ServerLevel lv, BlockPos pos) {
        if (!Lanes.on("oil") || lv.dimension() != Level.OVERWORLD) return false;
        OilPlots.Plot p = OilPlots.at(pos.getX(), pos.getZ());
        return p != null && p.pad().has(pos.getX(), pos.getZ());
    }

    public static void removed(ServerLevel lv, BlockPos pumpjack) {
        PumpMove.removed(lv, pumpjack);
        RefinerySite s = siteAt(lv, pumpjack);
        if (s != null && s.pumpjacks.remove(pumpjack.asLong())) OilSites.get(lv.getServer()).setDirty();
    }

    /** a pumpjack on a sold oil plot gives this many times the crude of one elsewhere */
    public static final int SITE_PUMP = 4;

    /** Crude from the listed pumpjacks for this many ticks; called by the site tick only. */
    public static void pump(RefinerySite s, int ticks) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        ServerLevel ow = server.overworld();
        long mb = 0, extra = 0;
        int n = 0;   // the first 8 feed the refinery; only what the others make may go to the pipeline
        for (var it = s.pumpjacks.iterator(); it.hasNext(); ) {
            BlockPos pos = BlockPos.of(it.next());
            var chunk = ow.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null && !chunk.getBlockState(pos).is(Oil.PUMPJACK.get())) { it.remove(); continue; }
            double r = OilField.richnessAt(ow, pos.getX(), pos.getZ());
            if (r < 0.2) continue;
            long made = SITE_PUMP * ticks * RefinerySite.MB / PumpjackBlockEntity.ticksPerBarrel(r);
            mb += made;
            if (n++ >= OilStaff.PIPE_AFTER) extra += made;
        }
        s.pumpedLast = mb;
        long lost = mb - s.add(Product.CRUDE, mb);   // no room in the tanks: the units have all they need
        if (net.indcomplex.core.Lanes.on("pumps")) s.pipeMb += Math.min(lost, extra);
    }

    // ------------------------------------------------------------------ selling and moving (Realty desk)

    /** True for the deed of an oil plot: the headquarters builders do not build there. */
    public static boolean isOilPlot(Claim c) { return plotOf(c) != null; }

    /** Claim -> the sold plot it is, or null. */
    private static OilPlots.Plot plotOf(Claim c) {
        if (c.kind != Claim.Kind.DEED) return null;
        for (OilPlots.Plot p : OilPlots.all())
            if (c.x0 == p.box().x0() && c.z0 == p.box().z0() && c.x1 == p.box().x1() && c.z1 == p.box().z1()) return p;
        return null;
    }

    private static final Map<Integer, Long> WARNED = new HashMap<>();

    /** What must happen before the claim may be sold or moved. */
    static String held(RefinerySite s, int claimId, long now) {
        if (!s.units.isEmpty()) return "Take the refinery units off their spots first: sneak and use the lamp of each one.";
        int barrels = 0;
        for (Product q : Product.values()) barrels += s.atFiller[q.ordinal()] + s.depot[q.ordinal()];
        if (barrels > 0) return "There are still " + barrels + " barrels at the filler and in the depot. Sell them or carry them off first.";
        long inTanks = 0;
        for (Product q : Product.values()) inTanks += s.amount(q) / RefinerySite.MB;
        var server = s.plot.equals("check") ? null : ServerLifecycleHooks.getCurrentServer();
        boolean building = s.facility || server != null
                && (Facility.started(server, s.plot) || !Lanes.on("oil") && Facility.ordered(server, s.plot));
        if (inTanks > 0 || building) {
            Long at = WARNED.get(claimId);
            if (at == null || now - at > 1200 || now < at) {
                WARNED.put(claimId, now);
                String lost = inTanks > 0 ? "The tanks still hold " + inTanks + " barrels, which are lost if the plot changes hands. " : "";
                if (building) lost += "The refinery building and its tanks stay with the land and are not paid back. ";
                return lost + "Press again within a minute to go on.";
            }
        }
        return null;
    }

    /** For Busy: null = free. */
    public static String busy(Claim c) {
        OilPlots.Plot plot = plotOf(c);
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (plot == null || server == null) return null;
        RefinerySite s = OilSites.get(server).sites.get(plot.id());
        if (s == null) return null;
        if (Lanes.on("oil") && !s.facility && Facility.ordered(server, s.plot)) return "The builders are still at work on this plot. Stay near it until they finish.";
        return held(s, c.id, server.overworld().getGameTime());
    }

    public static String busyMove(Claim c) {
        OilPlots.Plot plot = plotOf(c);
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (plot == null || server == null) return null;
        RefinerySite s = OilSites.get(server).sites.get(plot.id());
        return s != null && Lanes.on("oil") && !s.facility && Facility.ordered(server, s.plot) ? "The builders are still at work on this plot. Stay near it until they finish." : null;
    }

    /** A company that still holds an oil plot is not closed: nobody could run or empty the site afterwards. Null = free. */
    public static String closeBlock(MinecraftServer server, String biz) {
        for (var e : OilSites.get(server).sites.entrySet()) {
            OilPlots.Plot plot = OilPlots.plot(e.getKey());
            Claim c = plot == null ? null : claim(server.overworld(), plot);
            if (biz.equals(c != null ? c.biz : e.getValue().biz))
                return "The company still holds an oil plot. Sell it, or move it back to yourself, at the Realty desk first.";
        }
        return null;
    }

    /** The Realty desk took the claim back: the site record goes; pumpjacks left behind work on their own again. */
    public static void sold(ServerLevel ow, Claim c) {
        OilPlots.Plot plot = plotOf(c);
        if (plot == null) return;
        OilSites d = OilSites.get(ow.getServer());
        RefinerySite s = d.sites.remove(plot.id());
        if (s != null) {
            OilStaff.settle(ow.getServer(), s);   // not yet told: at least into the money history
            OilInstall.refundAll(ow.getServer(), s);   // paid equipment that never went up goes back to who paid
            // what stands on the land stays with it; pay roll and machine settings end with this owner
            Facility.keep(ow.getServer(), s);
            int floor = OilPlantData.get(ow.getServer()).plant(plot.id()).floor;
            if (floor != OilPlantData.NONE) OilPlant.drums(ow, plot, floor, new int[Product.values().length]);
            StaffData.get(ow.getServer()).forget(plot.id());
            OilPlantData.get(ow.getServer()).forget(plot.id());
            StaffCrew.clear(plot.id());
            d.setDirty();
        }
        WARNED.remove(c.id);
    }

    /** The record with another owner side; everything else as it was. */
    static RefinerySite moved(RefinerySite s, UUID owner, String biz) {
        CompoundTag t = s.save();
        t.putUUID("owner", owner);
        t.putString("biz", biz);
        return RefinerySite.load(t);
    }

    /** A claim moved to or from a company takes its site with it. */
    static void sync(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (server.getTickCount() % 200 != 100) return;
        follow(server);
    }

    public static void follow(MinecraftServer server) {
        OilSites d = OilSites.get(server);
        for (var entry : d.sites.entrySet()) {
            OilPlots.Plot plot = OilPlots.plot(entry.getKey());
            Claim c = plot == null ? null : claim(server.overworld(), plot);
            RefinerySite s = entry.getValue();
            if (c == null || c.owner == null || c.owner.equals(s.owner) && c.biz.equals(s.biz)) continue;
            entry.setValue(moved(s, c.owner, c.biz));
            d.setDirty();
        }
    }

    public static String money(long v) { return "$" + String.format(java.util.Locale.US, "%,d", v); }
}
