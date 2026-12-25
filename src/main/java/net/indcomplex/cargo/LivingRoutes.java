/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Money;

import java.util.*;

public final class LivingRoutes {
    private LivingRoutes() {}

    public static boolean on() { return Lanes.on("living") && Lanes.on("cargo"); }

    /** why = "" when there is a way. doorFee = the part of the fee for the truck at the far end. */
    public record Route(String why, String way, long fee, long doorFee, long travel, String hubB) {
        public double minutes() { return why.isEmpty() ? (2 * CargoEngine.LOAD_TICKS + travel) / 1200.0 : 0; }
    }

    private static Route no(String why) { return new Route(why, "", 0, 0, 0, ""); }

    private static boolean usable(String account, Place p) {
        String owner = Places.ownerOf(p.id());
        return owner.isEmpty() || owner.equals(account);
    }

    /** x itself when it is such a place, else the nearest open public port (ship) or airport (plane) on its landmass. null = none. */
    static Place hub(CargoEngine g, Place x, Carrier by) {
        Place.Type type = by == Carrier.LINE ? Place.Type.PORT : Place.Type.AIRPORT;
        if (x.type() == type) return x;
        Place best = null;
        for (Place p : Places.of(type)) {
            if (p.landmass() != x.landmass() || !Places.ownerOf(p.id()).isEmpty() || Places.isClosed(p.id())) continue;
            if (type == Place.Type.AIRPORT && !g.env.airOpen(p.id())) continue;
            if (best == null || Math.hypot(p.x() - x.x(), p.z() - x.z()) < Math.hypot(best.x() - x.x(), best.z() - x.z())) best = p;
        }
        return best;
    }

    /** {cost, ticks} of driving from a to b, with the trip formula of the trucks: wage, running cost, loader at a Loading Bay. */
    private static long[] drive(VehicleType t, Place a, Place b, int stacks) {
        if (a.id().equals(b.id())) return new long[]{0, 0};
        double d = Math.hypot(a.x() - b.x(), a.z() - b.z());
        long ticks = Math.max(20, Math.round(d / t.speed * 20)), trips = Math.max(1, (stacks + t.stacks - 1) / t.stacks);
        long cost = trips * (t.wageBase + Math.round(t.wageMin * ticks / 1200.0) + Math.round(t.run * d / 1000.0));
        if (CargoEngine.isBay(a.id())) cost += CargoPrices.LOADER_WAGE;
        if (CargoEngine.isBay(b.id())) cost += CargoPrices.LOADER_WAGE;
        return new long[]{cost, ticks};
    }

    /** The way from a store (port, airport or Loading Bay) to a port, airport or Loading Bay. */
    public static Route plan(CargoEngine g, String account, String from, String to, Carrier by, int stacks) {
        Place a = Places.get(from.equals(CargoData.BAY) ? g.bayWith(account, to) : from), b = Places.get(to);
        if (a == null) return no("Place a Loading Bay first.");
        if (b == null || b.type() == Place.Type.YARD || !usable(account, b) || !usable(account, a)) return no("Goods can go to a port, an airport or your Loading Bay.");
        if (a.id().equals(b.id())) return no("They are there already.");
        if (Places.isClosed(b.id())) return no(b.name() + " is closed: nothing can be sent there.");
        if (b.type() == Place.Type.AIRPORT && !g.env.airOpen(b.id())) return no(b.name() + " is not open yet.");
        boolean door = CargoEngine.isBay(a.id()) || CargoEngine.isBay(b.id());
        Place h = a, k = b;
        if (!(door && a.landmass() == b.landmass())) {
            h = hub(g, a, by);
            k = hub(g, b, by);
            String kind = by == Carrier.LINE ? "port" : "open airport";
            if (h == null) return no("No route: there is no " + kind + " on the island of " + a.name() + ".");
            if (k == null) return no("No route: there is no " + kind + " on the island of " + b.name() + ".");
        }
        if (door && (a.landmass() == b.landmass() || h.id().equals(k.id()))) {
            long[] road = drive(VehicleType.BOX_TRUCK, a, b, stacks);
            return new Route("", "By truck, door to door.", road[0], road[0], road[1], CargoEngine.isBay(a.id()) ? "" : a.id());   // bay gone or full: back where they were
        }
        long[] first = drive(VehicleType.BOX_TRUCK, a, h, stacks), main = g.carrierPlan(by, h.id(), k.id(), stacks), last = drive(VehicleType.BOX_TRUCK, k, b, stacks);
        String way = (first[0] > 0 ? "Truck to " + h.name() + ", " : "") + (by == Carrier.LINE ? "ship" : "plane") + " to " + k.name()
                + (last[0] > 0 ? ", truck to the door." : ".");
        return new Route("", way, first[0] + main[0] + last[0], last[0], first[1] + main[2] + last[1], k.id());
    }

    /** Pay the one price and put the goods aboard. */
    static Result send(CargoEngine g, String account, UUID actor, String from, String to, Carrier by) {
        if (!on()) return Result.no("Shipping to the door is switched off on this server.");
        Result r = g.mayDispatch(account, actor);
        if (r != null) return r;
        if (from.equals(CargoData.BAY)) from = g.bayWith(account, to);
        if (from.equals(CargoData.BAY)) return Result.no("Place a Loading Bay first.");
        for (String x : new String[]{from, to})
            if (CargoEngine.isBay(x) && !g.data.bayList(account).contains(Places.bayPos(x))) return Result.no("That is not a Loading Bay of yours.");
        if (CargoEngine.isBay(from) && CargoEngine.isBay(to) && g.data.key(account, from).equals(g.data.key(account, to)))
            return Result.no("Those Loading Bays are on one island and share one store.");
        String key = g.storeKey(account, from);
        if (Places.get(from) == null || g.data.used(account, key) == 0) return Result.no("Nothing is stored there.");
        int stacks = Math.min(g.data.used(account, key), CargoEngine.OWN_STACKS * 2);
        Route w = plan(g, account, from, to, by, stacks);
        if (!w.why().isEmpty()) return Result.no(w.why());
        CargoData.Job j = new CargoData.Job();
        j.id = g.data.nextId++; j.kind = JobKind.CARRIED; j.account = account; j.from = from; j.to = to; j.carrier = by.id; j.cargo = "your goods";
        j.dispatcher = actor; j.boss = g.env.person(account, actor);
        j.via = w.hubB(); j.doorFee = w.doorFee();
        j.cost = w.fee();
        long now = g.env.now(), load = CargoEngine.LOAD_TICKS;
        j.ticks[Step.LOAD.ordinal()] = load; j.ticks[Step.TRAVEL.ordinal()] = w.travel(); j.ticks[Step.UNLOAD.ordinal()] = load;
        j.costs[Step.LOAD.ordinal()] = j.cost / 4; j.costs[Step.TRAVEL.ordinal()] = j.cost - j.cost / 4;
        j.step = Step.LOAD;
        j.sentAt = j.stepStart = now;
        j.stepEnd = now + load;
        j.arrives = now + load + w.travel();
        j.due = now + (2 * load + w.travel()) * 135 / 100;
        String why = g.env.debit(account, actor, j.cost, "Shipping to " + Places.name(to));
        if (why != null) return Result.no(why);
        j.escrow = j.cost;
        g.loadGoods(j, key, CargoEngine.OWN_STACKS * 2);
        g.start(j);
        return Result.ok("Sent " + j.aboard.size() + " stacks for " + Money.fmt(j.cost) + ". " + w.way());
    }

    /** Goods about to be unloaded somewhere that is gone (bay broken, own port removed) are held at a port instead. */
    static void divertIfLost(CargoEngine g, CargoData.Job j) {
        if (j.aboard.isEmpty()) return;
        String dest = j.turned ? j.from : j.to;
        boolean lost;
        if (CargoEngine.isBay(dest)) {
            List<net.minecraft.core.BlockPos> bays = g.data.bayList(j.account);
            lost = j.via.isEmpty() ? bays.stream().noneMatch(b -> g.data.key(j.account, Places.bayId(b)).equals(g.data.key(j.account, dest)))
                    : !bays.contains(Places.bayPos(dest));
        } else lost = !dest.equals(CargoData.BAY) && Places.get(dest) == null;
        if (!lost) return;
        String at = !j.turned && !j.via.isEmpty() && Places.get(j.via) != null ? j.via : null;
        Place there = Places.get(dest);
        if (at == null && there != null) { Place h = hub(g, there, Carrier.LINE); if (h != null) at = h.id(); }
        String other = j.turned ? j.to : j.from;
        if (at == null && other.startsWith("port:") && Places.get(other) != null) at = other;
        Place from = Places.get(other);   // the sender's own island before the mainland port
        if (at == null && from != null) { Place h = hub(g, from, Carrier.LINE); if (h != null) at = h.id(); }
        hold(g, j, at == null ? "port:valemont" : at, "it cannot be reached any more", 1.0);
    }

    /** part = the share of the load that did not get there; only that share of the last truck is refunded. */
    static void hold(CargoEngine g, CargoData.Job j, String at, String why, double part) {
        for (var s : j.aboard) g.data.insert(j.account, at, s, Integer.MAX_VALUE);   // may stand over capacity: nothing is dropped
        j.aboard.removeIf(net.minecraft.world.item.ItemStack::isEmpty);
        String back = "";
        long refund = j.turned ? 0 : Math.round(j.doorFee * Math.max(0, Math.min(1, part)));
        if (refund > 0) {
            g.env.credit(j.account, refund, "Truck fee back");
            back = " " + Money.fmt(refund) + " for the last truck is refunded.";
            j.cost -= refund;
        }
        j.doorFee = 0;
        g.env.note(j.account, "Not delivered: " + why + ". Your goods are held at " + Places.name(at) + ": pick them up there or send them again." + back);
        if (j.turned) j.from = at;
        else j.to = at;
        j.via = "";
        g.data.setDirty();
    }

    /** An empty truck whose destination was removed while it travelled ends up at the home port. */
    static void vehicleDest(CargoEngine g, CargoData.Job j) {
        if (j.loads == 0 && j.from.equals(j.to) && Places.get(j.from) == null) j.from = j.to = "port:valemont";
    }

    // ------------------------------------------------------------------ empty trucks between islands
    /** An empty truck to any port, airport, depot or Loading Bay: driven on one landmass, else through two ports on the line's ship. */
    public static Route planMove(CargoEngine g, CargoData.Vehicle v, String to) {
        Place a = Places.get(v.place), b = Places.get(to);
        if (b == null || !usable(v.account, b) || Places.isClosed(to)) return no("Nothing can go there now.");
        if (to.equals(v.place)) return no("It stands there already.");
        if (a == null) a = Places.get("port:valemont");
        if (a.landmass() == b.landmass()) {
            long[] road = drive(v.type, a, b, 1);
            return new Route("", "Driven there.", road[0], 0, road[1], "");
        }
        Place h = hub(g, a, Carrier.LINE), k = hub(g, b, Carrier.LINE);
        if (h == null || k == null) return no("No route: there is no port on the island of " + (h == null ? a : b).name() + ".");
        long[] first = drive(v.type, a, h, 1), sea = g.carrierPlan(Carrier.LINE, h.id(), k.id(), v.type.stacks), last = drive(v.type, k, b, 1);
        return new Route("", "Ship from " + h.name() + " to " + k.name() + ".", first[0] + sea[0] + last[0], 0,
                first[1] + sea[2] + last[1] + 2 * CargoEngine.LOAD_TICKS, k.id());
    }

    static Result move(CargoEngine g, String account, UUID actor, int vehicle, String to) {
        if (!on()) return Result.no("Sending trucks across is switched off on this server.");
        Result r = g.mayDispatch(account, actor);
        if (r != null) return r;
        if (CargoEngine.isBay(to) && !g.data.bayList(account).contains(Places.bayPos(to))) return Result.no("That is not a Loading Bay of yours.");
        CargoData.Vehicle v = g.mine(account, vehicle);
        if (v == null || v.type.mode != Mode.TRUCK) return Result.no("Pick one of your trucks.");
        if (g.jobOf(vehicle) != null) return Result.no("That vehicle is already on a trip.");
        if (v.condition <= 0) return Result.no("It is worn out. Repair it first.");
        Route w = planMove(g, v, to);
        if (!w.why().isEmpty()) return Result.no(w.why());
        CargoData.Job j = new CargoData.Job();
        j.id = g.data.nextId++; j.vehicle = v.id; j.kind = JobKind.TRANSFER; j.account = account; j.from = to; j.to = to; j.cargo = "empty";
        j.dispatcher = actor; j.boss = g.env.person(account, actor);
        j.cost = w.fee();
        long now = g.env.now(), ticks = Math.max(20, w.travel());
        j.ticks[Step.POSITION.ordinal()] = ticks;
        j.costs[Step.POSITION.ordinal()] = j.cost;
        j.step = Step.POSITION;
        j.sentAt = j.stepStart = now;
        j.stepEnd = j.arrives = j.due = now + ticks;
        String why = g.env.debit(account, actor, j.cost, "Truck to " + Places.name(to));
        if (why != null) return Result.no(why);
        j.escrow = j.cost;
        g.start(j);
        return Result.ok("The truck sets out for " + Places.name(to) + ": " + Money.fmt(j.cost) + ". " + w.way());
    }

    // ------------------------------------------------------------------ the desk
    static void rows(CargoEngine g, String account, CargoData.Vehicle sel, Set<String> keys, List<DeskSnapshot.CarrierRow> out) {
        for (String from : keys) {
            if (from.equals(CargoData.BAY) || Places.get(from) == null) continue;
            int stacks = g.data.used(account, from);
            if (stacks == 0) continue;
            for (var bay : g.data.bayList(account)) for (Carrier c : Carrier.values()) {
                if (c == Carrier.HAULIER) continue;   // its mine rows are built by the desk
                if (CargoEngine.isBay(from) && g.data.key(account, from).equals(g.data.key(account, Places.bayId(bay)))) continue;
                Route w = plan(g, account, from, Places.bayId(bay), c, stacks);
                out.add(new DeskSnapshot.CarrierRow(c.id, from, Places.bayId(bay), stacks, w.fee(), w.minutes(), w.why(), w.way()));
            }
        }
        if (sel == null || sel.type.mode != Mode.TRUCK || g.jobOf(sel.id) != null) return;
        List<String> to = new ArrayList<>();
        for (var bay : g.data.bayList(account)) to.add(Places.bayId(bay));
        for (Place p : Places.of(Place.Type.PORT)) if (usable(account, p) && !Places.isClosed(p.id())) to.add(p.id());
        for (String t : to) {
            if (t.equals(sel.place)) continue;
            Route w = planMove(g, sel, t);
            out.add(new DeskSnapshot.CarrierRow("move", sel.place, t, 0, w.fee(), w.minutes(), w.why(), w.way()));
        }
    }
}
