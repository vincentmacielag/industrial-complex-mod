/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.map;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Ap;
import net.indcomplex.cars.CarDealer;
import net.indcomplex.cars.CivilianCar;
import net.indcomplex.naval.NavalData;
import net.indcomplex.naval.NpcShip;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.indcomplex.rail.RailNet;
import net.indcomplex.ship.ShipData;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.stores.StoreData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;

import java.util.*;
import java.util.function.Consumer;

import static net.indcomplex.map.MapLayers.*;

final class MapSources {
    private MapSources() {}

    static void init() {
        add(PORTS, MapSources::ports);
        add(AIRPORTS, MapSources::airports);
        add(SHOPS, MapSources::shops);
        add(SHIPYARDS, MapSources::yards);
        add(LAND_SALE, MapSources::landForSale);
        add(LAND_OWN, MapSources::ownLand);
        add(ROBOTS, MapSources::robots);
        add(VEHICLES, MapSources::shipments);
        add(VEHICLES, MapSources::cars);
        add(TRAFFIC, MapSources::trains);
        add(TRAFFIC, MapSources::npcShips);
        add(PLAYERS, MapSources::players);
        add(HIDEOUTS, MapSources::hideouts);
        LaneSources.init();
    }

    private static ServerLevel ow(ServerPlayer p) { return p.server.overworld(); }
    private static boolean near(List<BlockPos> seen, BlockPos at, int d) {
        for (BlockPos q : seen) if (Math.abs(q.getX() - at.getX()) < d && Math.abs(q.getZ() - at.getZ()) < d) return true;
        seen.add(at);
        return false;
    }
    private static String money(long v) { return String.format("$%,d", v); }

    private static void ports(ServerPlayer p, Consumer<Mark> out) {
        List<BlockPos> seen = new ArrayList<>();
        for (NavalData.Port q : NavalData.get(ow(p)).ports.values()) {
            if (near(seen, q.pos, 90)) continue;
            out.accept(Mark.at("port_" + q.pos.asLong(), q.name, q.pos.getX(), q.pos.getZ()).text(q.hasLayout() ? "Port with a dock. Sea freight loads here." : "Port, not built yet."));
        }
        for (ShipData.Stop st : ShipData.get(p.server).stops) {
            if (!st.kind.equals("harbour") || near(seen, st.at(), 90)) continue;
            out.accept(Mark.at("stop_" + st.pos, st.name, st.at().getX(), st.at().getZ()).text("Harbour: tickets and cargo ships."));
        }
        for (NationMap.Site s : NationMap.get().sites) {   // the country ports of the map data: there even before anything is built
            int[] h = s.harbour();
            if (h == null || !(s.kind().equals("capital") || s.id().equals("tarnfell_town_5"))) continue;   // the same 8 sites as cargo Places.PORTS
            boolean outport = s.id().equals("valemont_capital_1");   // cargo ships use the outport, see cargo Places
            int px = outport ? net.indcomplex.cargo.Places.VALEMONT_PORT_X : h[0], pz = outport ? net.indcomplex.cargo.Places.VALEMONT_PORT_Z : h[1];
            if (near(seen, new BlockPos(px, 0, pz), 90)) continue;
            out.accept(Mark.at("site_" + s.id(), s.name() + " port", px, pz).text("Country port."));
        }
    }

    private static void airports(ServerPlayer p, Consumer<Mark> out) {
        for (Ap a : Airports.all()) {
            if (a.isPark()) continue;
            boolean open = Airports.complete(p.server, a), building = !open && Airports.ready(p.server, a);
            out.accept(Mark.at("air_" + a.id, a.name, a.cx(), a.cz()).icon(open ? Icon.AIRPORT : Icon.AIRPORT_CLOSED).area(open ? a.fp[2] - a.fp[0] + 1 : 0, open ? a.fp[3] - a.fp[1] + 1 : 0)
                    .color(open ? 0xFF4ADE80 : building ? 0xFFFBBF24 : 0xFF9CA3AF)
                    .text((a.intl() ? "International airport. " : "Airstrip. ") + (open ? "Open: flights and tickets." : building ? "Being built, no flights yet." : "Closed, no flights.")));
        }
    }

    private static void shops(ServerPlayer p, Consumer<Mark> out) {
        List<BlockPos> seen = new ArrayList<>();
        for (BlockPos at : CarDealer.mapSpots(ow(p))) if (!near(seen, at, 60))
            out.accept(Mark.at("cars_" + at.asLong(), "Car dealer", at.getX(), at.getZ()).text("Buy and sell cars."));
        for (ShipData.Stop st : ShipData.get(p.server).stops) if (st.kind.equals("market") && !near(seen, st.at(), 30))
            out.accept(Mark.at("market_" + st.pos, st.name, st.at().getX(), st.at().getZ()).text("Market."));
        for (StoreData.Store s : StoreData.get(ow(p)).stores) {
            BlockPos at = BlockPos.of(s.door);
            String n = s.kind.isEmpty() ? "Store" : Character.toUpperCase(s.kind.charAt(0)) + s.kind.substring(1).replace('_', ' ');
            out.accept(Mark.at("store_" + s.door, n, at.getX(), at.getZ()).text(s.closed ? "Closed for the night." : "Open."));
        }
    }

    private static void yards(ServerPlayer p, Consumer<Mark> out) {
        DockData d = DockData.get(ow(p));
        for (DockDef y : DockData.offered(ow(p))) {
            BlockPos at = DockData.boardSpot(ow(p), y);
            String owner = d.docks.containsKey(y.id) ? d.docks.get(y.id).owner : "";
            boolean mine = owner.equals(p.getUUID().toString());
            Mark m = Mark.at("yard_" + y.id, y.name, at.getX(), at.getZ())
                    .text(y.sizeLabel() + " shipyard. " + (mine ? "Yours." : owner.isEmpty() ? money(y.price) + ", buy it at its board or in Realty." : "Taken."));
            if (mine) m.color(0xFF4ADE80);
            out.accept(m);
        }
    }

    private static Mark lot(Claim c, String name, String text) {
        return Mark.at("lot_" + c.kind + "_" + c.id, name, (c.x0 + c.x1) / 2, (c.z0 + c.z1) / 2).area(c.x1 - c.x0 + 1, c.z1 - c.z0 + 1).text(text);
    }
    private static String size(Claim c) { return (c.x1 - c.x0 + 1) + " x " + (c.z1 - c.z0 + 1) + " blocks"; }

    private static void landForSale(ServerPlayer p, Consumer<Mark> out) {
        PropertyData d = PropertyData.get(ow(p));
        List<Mark> all = new ArrayList<>();
        if (d.parkState != PropertyData.STATE_NONE) for (Claim c : d.lots.values()) if (c.owner == null)
            all.add(lot(c, "Park lot " + c.id, "For sale: " + money(d.priceOf(c)) + ".\nPlot " + size(c) + ". Buy it at its board or in Realty."));
        for (Claim c : d.exts) if (c.owner == null && c.price > 0 && !PropertyExt.waiting(ow(p), c))
            all.add(lot(c, PropertyExt.title(c), "For sale: " + money(c.price) + ".\nPlot " + size(c) + ". Buy it at its board or in Realty."));
        double x = p.getX(), z = p.getZ();   // the nearest ones when there are more than a layer holds
        all.sort(Comparator.comparingDouble(m -> (m.x - x) * (m.x - x) + (m.z - z) * (m.z - z)));
        all.forEach(out);
    }

    private static void ownLand(ServerPlayer p, Consumer<Mark> out) {
        PropertyData d = PropertyData.get(ow(p));
        List<Claim> all = new ArrayList<>(d.lots.values());
        all.addAll(d.deeds); all.addAll(d.exts);
        for (Claim c : all) {
            if (c.owner == null || !c.isMember(p.getUUID())) continue;
            String name = !c.business.isEmpty() ? c.business : c.kind == Claim.Kind.DEED ? "Your land" : c.kind == Claim.Kind.LOT ? "Park lot " + c.id : PropertyExt.title(c);
            String who = c.company() ? "Company: " + c.ownerLabel() : p.getUUID().equals(c.owner) ? "Yours." : "Owner: " + c.ownerLabel();
            Mark m = lot(c, name, who + "\nPlot " + size(c) + ".");
            if (c.company()) m.icon(Icon.HQ);
            out.accept(m);
        }
    }

    private static void robots(ServerPlayer p, Consumer<Mark> out) {
        for (AutomatonEntity r : ow(p).getEntities(EntityTypeTest.forClass(AutomatonEntity.class), r -> r.isAlive() && p.getUUID().equals(r.owner))) {
            out.accept(Mark.at("robot_" + r.getUUID(), r.getDisplayName().getString(), r.getBlockX(), r.getBlockZ()).text(r.statusText()));
        }
        for (var f : net.indcomplex.orders.RobotList.far(p.server, r -> p.getUUID().equals(r.owner) && r.dim.equals("minecraft:overworld")))   // robotsany
            out.accept(Mark.at("robot_" + f.id, f.name, f.pos.getX(), f.pos.getZ()).text(f.farText(p.server.overworld().getGameTime())));
    }

    private static void shipments(ServerPlayer p, Consumer<Mark> out) {
        long now = net.indcomplex.economy.Bank.now(p.server);
        for (ShipData.Shipment s : ShipData.get(p.server).list) {
            if (!p.getUUID().equals(s.owner) || s.stage != ShipData.TRANSIT) continue;
            BlockPos a = s.originPos(), b = s.destPos();
            if (a == null || b == null) continue;
            long start = s.depart > s.created && s.depart < s.eta ? s.depart : s.created;
            double k = s.eta > start ? Math.max(0, Math.min(1, (now - start) / (double) (s.eta - start))) : 1;
            Icon icon = switch (s.method) { case "ship" -> Icon.SHIP; case "heli", "drone" -> Icon.PLANE; default -> Icon.TRUCK; };
            net.indcomplex.ship.Method m = net.indcomplex.ship.Method.of(s.method);
            long left = Math.max(0, (s.eta - now) / 20);
            out.accept(Mark.at("parcel_" + s.id, s.title.isEmpty() ? "Your shipment" : s.title,
                            (int) Math.round(a.getX() + (b.getX() - a.getX()) * k), (int) Math.round(a.getZ() + (b.getZ() - a.getZ()) * k))
                    .icon(icon).route(a.getX(), a.getZ(), b.getX(), b.getZ())
                    .text((m == null ? "Shipment" : m.label) + (s.destName.isEmpty() ? "" : " to " + s.destName) + ".\nArrives in " + (left >= 120 ? left / 60 + " min." : left + " s.")));
        }
        NavalData.ActiveJob j = NavalData.get(ow(p)).jobs.get(p.getUUID());
        if (j != null) out.accept(Mark.at("freight", "Freight to " + j.destName, j.dest.getX(), j.dest.getZ()).icon(Icon.SHIP)
                .route(j.origin.getX(), j.origin.getZ(), j.dest.getX(), j.dest.getZ()).text("Your harbour freight job: " + j.count + " items, pays " + money(j.reward) + "."));
    }

    private static void cars(ServerPlayer p, Consumer<Mark> out) {
        for (CivilianCar c : ow(p).getEntities(EntityTypeTest.forClass(CivilianCar.class), c -> c.isAlive() && p.getUUID().equals(c.ownerId)))
            out.accept(Mark.at("car_" + c.getUUID(), c.getDisplayName().getString(), c.getBlockX(), c.getBlockZ()).icon(Icon.TRUCK).text("Your car."));
    }

    private static void trains(ServerPlayer p, Consumer<Mark> out) {
        RailNet n = RailNet.get(ow(p));
        double[] o = new double[5];
        for (RailNet.TrainRec r : n.trains.values()) {
            RailNet.Line line = n.lines.get(r.line);
            if (line == null || line.track == null || !line.built) continue;
            RailNet.Station to = n.stations.get(r.dir > 0 ? line.stB : line.stA);
            line.track.at(r.sc, o);
            Mark m = Mark.at("train_" + r.id, r.name, (int) Math.round(o[0]), (int) Math.round(o[2])).icon(Icon.TRUCK)
                    .text("Train" + (to == null ? "." : (r.state == RailNet.DWELL ? ", waiting. Next: " : " heading to ") + to.name + "."));
            if (to != null) {
                int[] way = new int[48];
                double from = r.sc, end = to.s;
                for (int i = 0; i < 24; i++) { line.track.at(from + (end - from) * i / 23.0, o); way[i * 2] = (int) Math.round(o[0]); way[i * 2 + 1] = (int) Math.round(o[2]); }
                m.route(way);
            }
            out.accept(m);
        }
    }

    private static void npcShips(ServerPlayer p, Consumer<Mark> out) {
        for (NpcShip s : ow(p).getEntities(EntityTypeTest.forClass(NpcShip.class), s -> s.isAlive()))
            out.accept(Mark.at("npcship_" + s.getUUID(), "Cargo ship", s.getBlockX(), s.getBlockZ()).icon(Icon.SHIP).text(s.isDocked() ? "In port." : "At sea."));
    }

    private static void players(ServerPlayer p, Consumer<Mark> out) {
        for (ServerPlayer q : p.server.getPlayerList().getPlayers())
            if (q != p && q.level() == p.level() && !q.isSpectator() && !q.isInvisible())
                out.accept(Mark.at("p_" + q.getUUID(), q.getGameProfile().getName(), q.getBlockX(), q.getBlockZ()).text("Friend."));
    }

    private static void hideouts(ServerPlayer p, Consumer<Mark> out) {
        if (p.level().dimension() != Level.OVERWORLD) return;
        for (var h : net.indcomplex.crime.Shops.knownPins(p.server, p))
            out.accept(Mark.at("syn_" + h.pos().asLong(), h.name(), h.pos().getX(), h.pos().getZ()).text("A hideout you know of."));
        for (var u : net.indcomplex.underworld.Underworld.pins(p.server, p.getUUID()))
            out.accept(Mark.at("uw_" + u.id(), u.name(), u.x(), u.z()).color(u.color()).text("A place you have found."));
    }
}
