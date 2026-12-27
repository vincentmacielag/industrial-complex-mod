/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo;

import net.indcomplex.business.BizData;
import net.indcomplex.economy.Bank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/** Server side of the desk packets; the same actions serve the /cargo command. */
public final class DeskServer {
    private DeskServer() {}

    private static final class Open {
        BlockPos desk;
        String message = "";
        boolean ok = true;
    }
    private static final Map<UUID, Open> OPEN = new HashMap<>();
    private static final Map<UUID, String> ACCOUNT = new HashMap<>();
    private static final Map<UUID, Integer> VEHICLE = new HashMap<>();
    private static final int NEAR = 48;

    static void clear() { OPEN.clear(); ACCOUNT.clear(); VEHICLE.clear(); }

    static String selected(UUID u) { return ACCOUNT.getOrDefault(u, u.toString()); }

    static List<String> accounts(CargoEngine g, UUID u, boolean dispatchOnly) {
        List<String> l = new ArrayList<>();
        l.add(u.toString());
        for (BizData.Biz b : BizData.get(g.env.server).biz.values()) {
            int role = b.role(u);
            if (role >= (dispatchOnly ? BizData.PARTNER : BizData.EMPLOYEE)) l.add("biz:" + b.id);
        }
        return l;
    }

    private static boolean atDesk(ServerPlayer p, BlockPos desk) {
        if (desk.equals(CargoNet.TABLET)) return true;
        return p.level().isLoaded(desk) && p.level().getBlockState(desk).is(CargoBlocks.DESK.get()) && p.blockPosition().closerThan(desk, 10);
    }

    static void open(ServerPlayer p, BlockPos desk) {
        Open o = new Open();
        o.desk = desk;
        OPEN.put(p.getUUID(), o);
        send(Cargo.engine(p.server), p, o, true);
    }

    static void handle(ServerPlayer p, BlockPos desk, String action, CompoundTag data) {
        if (action.equals("close")) { OPEN.remove(p.getUUID()); return; }
        if (!atDesk(p, desk)) { OPEN.remove(p.getUUID()); return; }
        Open o = OPEN.computeIfAbsent(p.getUUID(), u -> new Open());
        o.desk = desk;
        CargoEngine g = Cargo.engine(p.server);
        if (!action.equals("open") && !action.equals("refresh")) {
            Result r = act(g, p, p.getUUID(), selected(p.getUUID()), action, data);
            o.message = r.message();
            o.ok = r.ok();
        }
        send(g, p, o, action.equals("open"));
    }

    static void refresh(MinecraftServer s) {
        if (s.getTickCount() % 40 != 0 || OPEN.isEmpty()) return;
        CargoEngine g = Cargo.engine(s);
        OPEN.entrySet().removeIf(e -> {
            ServerPlayer p = s.getPlayerList().getPlayer(e.getKey());
            if (p == null || !atDesk(p, e.getValue().desk)) return true;
            send(g, p, e.getValue(), false);
            return false;
        });
    }

    private static void send(CargoEngine g, ServerPlayer p, Open o, boolean first) {
        PacketDistributor.sendToPlayer(p, new CargoNet.Desk(snapshot(g, p, o.desk, first, o.message, o.ok)));
    }

    private static boolean near(ServerPlayer p, int x, int z) {
        return p != null && p.level() == p.server.overworld() && Math.hypot(p.getX() - x, p.getZ() - z) <= NEAR;
    }

    private static String bayName(String key, boolean where) {
        if (!where || !key.startsWith("bay@")) return "Loading Bay";
        String[] a = key.substring(4).split(",");
        var s = net.indcomplex.map.NationMap.get().nearestSite(Integer.parseInt(a[0]), Integer.parseInt(a[1]), null, 100_000);
        return s == null ? "Loading Bay at " + a[0] + " " + a[1] : "Loading Bay near " + s.name();
    }

    private static boolean atStore(CargoEngine g, ServerPlayer p, String account, String place) {
        if (CargoData.isBayKey(place)) {
            for (BlockPos b : g.data.bayList(account))
                if (near(p, b.getX(), b.getZ()) && g.data.key(account, Places.bayId(b)).equals(place)) return true;
            return false;
        }
        Place q = Places.get(place);
        return q != null && near(p, q.x(), q.z());
    }

    private static boolean storePlace(String place) {
        Place q = Places.get(place);
        return CargoData.isBayKey(place) || (q != null && (q.type() == Place.Type.PORT || q.type() == Place.Type.AIRPORT || q.type() == Place.Type.MINE));
    }

    static Result act(CargoEngine g, ServerPlayer p, UUID actor, String account, String action, CompoundTag d) {
        if (action.equals("account")) {
            String a = d.getString("account").equals("me") ? actor.toString() : d.getString("account");
            if (g.env.role(a, actor) < 0) return Result.no("That is not your account.");
            ACCOUNT.put(actor, a);
            VEHICLE.remove(actor);
            return Result.ok("Now showing " + g.env.name(a) + ".");
        }
        if (g.env.role(account, actor) < 0) return Result.no("That is not your account.");
        int x = p == null ? 0 : p.getBlockX(), z = p == null ? 0 : p.getBlockZ();
        int v = d.getInt("vehicle");
        switch (action) {
            case "select" -> { VEHICLE.put(actor, v); return Result.ok("Selected."); }
            case "hire" -> { return g.hire(account, actor, d.getString("role")); }
            case "fire" -> { return g.fire(account, actor, d.getInt("crew")); }
            case "buy" -> { return g.buy(account, actor, d.getString("type"), x, z); }
            case "register" -> {
                if (p == null) return Result.no("The player must be online to hand in an item.");
                VehicleType t = VehicleType.of(d.getString("type"));
                if (t == null) return Result.no("Say which: type=box_truck, turboprop, jet or freighter.");
                for (ItemStack s : p.getInventory().items) if (CargoEngine.typeOfItem(s) == t) return g.register(account, actor, s, x, z);
                return Result.no("You are not carrying that: " + t.label.toLowerCase(Locale.ROOT) + ".");
            }
            case "fromdock" -> { return g.fromDock(account, actor, d.getString("dock")); }
            case "withdraw" -> {
                CargoData.Vehicle veh = g.data.vehicles.get(v);
                if (veh != null && !veh.item.isEmpty() && p == null) return Result.no("The player must be online to get the item back.");
                List<ItemStack> out = new ArrayList<>();
                Result r = g.withdraw(account, actor, v, out);
                if (p != null) for (ItemStack s : out) Bank.give(p, s);
                return r;
            }
            case "repair" -> { return g.repair(account, actor, v); }
            case "autorepair" -> { return g.autoRepair(account, actor, v, d.getBoolean("on")); }
            case "book" -> { return g.book(account, actor, v, d.getString("offer"), d.getBoolean("once")); }
            case "move" -> { return LivingRoutes.move(g, account, actor, v, d.getString("place")); }
            case "bring" -> { return g.bring(account, actor, v, d.getString("place"), d.getBoolean("back")); }
            case "minerun" -> { return g.fromMine(account, actor, v, d.getString("from"), d.getString("to")); }
            case "transfer" -> { return g.transfer(account, actor, v, d.getString("from"), d.getString("to")); }
            case "send" -> { return g.ship(account, actor, d.getString("from"), d.getString("to"), d.getString("by"), v); }
            case "turnback" -> { return g.turnBack(account, actor, d.getInt("job")); }
            case "redirect" -> { return g.redirect(account, actor, d.getInt("job"), d.getString("place")); }
            case "hauling" -> { return g.hauling(account, actor, v, d.getBoolean("on")); }
            case "route" -> { return g.route(account, actor, v, List.of(d.getString("places").split(",")), !d.contains("empty") || d.getBoolean("empty")); }
            case "routeoff" -> { return g.routeOff(account, actor, v); }
            case "own" -> { return g.ownBerth(account, actor, d.getString("place")); }
            case "put", "putall", "take" -> {
                String place = d.getString("place");
                if (!storePlace(place)) return Result.no("Pick a port, an airport, a mine warehouse or the Loading Bay.");
                if (!action.equals("take") && net.indcomplex.mining.OreApi.isKey(place) && !g.env.mineSites(account).contains(net.indcomplex.mining.OreApi.siteOf(place)))
                    return Result.no("You have no warehouse section there: buy site access first.");
                String key = g.data.key(account, place);
                if (p == null || !atStore(g, p, account, key))
                    return Result.no("Go there to move goods by hand (within " + NEAR + " blocks of " + (CargoData.isBayKey(key) ? "your Loading Bay on that island" : Places.name(key)) + ").");
                if (action.equals("put")) return g.put(account, actor, key, p.getMainHandItem());
                if (action.equals("take")) {
                    List<ItemStack> out = new ArrayList<>();
                    Result r = g.take(account, actor, key, d.getInt("slot"), out);
                    for (ItemStack s : out) Bank.give(p, s);
                    return r;
                }
                int moved = 0;
                for (int i = 9; i < p.getInventory().items.size(); i++) {
                    ItemStack s = p.getInventory().items.get(i);
                    if (s.isEmpty()) continue;
                    int before = s.getCount();
                    g.put(account, actor, key, s);
                    moved += before - s.getCount();
                }
                return moved > 0 ? Result.ok("Stored " + moved + " items.") : Result.no("Nothing to store: everything outside your hotbar is empty, or it is full there.");
            }
            default -> { return Result.no("Unknown action."); }
        }
    }

    /** The loads on the board for one vehicle, best first. */
    static List<DeskSnapshot.Offer> offers(CargoEngine g, CargoData.Vehicle v, int max) {
        List<DeskSnapshot.Offer> out = new ArrayList<>();
        Place at = Places.get(v.place);
        String problem = "";
        if (g.data.jobs.values().stream().anyMatch(j -> j.vehicle == v.id)) problem = "That vehicle is already on a trip.";
        else if (v.condition <= 0) problem = "Waiting: it is worn out. Repair it first.";
        else if (g.data.crew.values().stream().noneMatch(c -> c.account.equals(v.account) && c.role.equals(v.type.mode.crewRole()) && g.jobOfCrew(c.id) == 0))
            problem = "Needs a " + v.type.mode.crewRole() + ". Hire one at the desk.";
        for (CargoEngine.Load o : g.board(v.type.mode, v.account)) {
            Place from = Places.get(o.from());
            if (v.type.mode == Mode.TRUCK && (at == null || from.landmass() != at.landmass())) continue;
            CargoEngine.Plan q = g.plan(v, o.from(), o.to(), true, false);
            out.add(new DeskSnapshot.Offer(o.id(), o.kind().name(), o.from(), o.to(), o.cargo(), o.issuer(), v.type.loads, q.pay(), q.cost(), q.km(), q.emptyKm(), q.minutes(), problem));
        }
        out.sort(Comparator.comparingDouble((DeskSnapshot.Offer o) -> -(o.pay() - o.cost()) / Math.max(0.1, o.minutes())));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    static DeskSnapshot snapshot(CargoEngine g, ServerPlayer p, BlockPos desk, boolean open, String message, boolean ok) {
        UUID u = p.getUUID();
        String account = selected(u);
        if (g.env.role(account, u) < 0) { ACCOUNT.remove(u); account = u.toString(); }
        final String acc = account;
        CargoData data = g.data;
        long now = g.env.now();

        List<CargoData.Vehicle> mine = data.vehicles.values().stream().filter(v -> v.account.equals(acc)).toList();
        CargoData.Vehicle sel = data.vehicles.get(VEHICLE.getOrDefault(u, 0));
        if (sel == null || !sel.account.equals(acc)) sel = mine.isEmpty() ? null : mine.get(0);

        List<BlockPos> bays = data.bayList(acc);
        String note = "";
        if (!g.env.on()) note = "Shipping is switched off on this server right now. Your vehicles, goods and money are safe.";
        else if (!bays.isEmpty() && p.server.overworld().isLoaded(bays.get(0)) && !CargoShow.driveway.test(p.server.overworld(), bays.get(0))
                && !(net.indcomplex.mining.OreApi.on() && net.indcomplex.traffic.RoadNet.get(p.server.overworld())
                .nearest(bays.get(0).getX(), bays.get(0).getZ(), net.indcomplex.cargo.show.TruckPath.NEAR) != null))
            note = "No driveway at your Loading Bay, so the truck is not shown there. Trips still run.";

        UUID boss = g.env.person(acc, u);
        long per = g.capFor(boss), used = g.used(boss), later = g.waiting(boss);
        DeskSnapshot.Cap cap = new DeskSnapshot.Cap(per, used, Math.max(0, per - used), later,
                later > 0 ? "Over this hour's limit: the rest is paid in the coming hours." : "");

        List<DeskSnapshot.Account> accounts = new ArrayList<>();
        for (String a : accounts(g, u, false)) {
            int role = g.env.role(a, u);
            accounts.add(new DeskSnapshot.Account(a, g.env.name(a), role == BizData.OWNER ? "Owner" : role == BizData.PARTNER ? "Partner" : "Employee",
                    g.env.balance(a), role >= BizData.PARTNER));
        }

        List<Place> all = new ArrayList<>(Places.of(Place.Type.PORT));
        all.addAll(Places.of(Place.Type.AIRPORT));
        for (BlockPos b : bays) all.add(Places.bay(b));
        all.addAll(Places.of(Place.Type.YARD));
        List<String> myMines = g.env.mineSites(acc);
        for (Place q : Places.of(Place.Type.MINE))
            if (myMines.contains(net.indcomplex.mining.OreApi.siteOf(q.id())) || data.used(acc, q.id()) > 0) all.add(q);
        List<DeskSnapshot.PlaceRow> places = new ArrayList<>();
        Set<Integer> mine_ = new HashSet<>();
        for (BlockPos b : bays) mine_.add(Places.bay(b).landmass());
        all.removeIf(q -> Places.landing(q.id()) && !mine_.contains(q.landmass()) && data.used(acc, q.id()) == 0
                && data.vehicles.values().stream().noneMatch(v -> v.account.equals(acc) && v.place.equals(q.id())));
        for (Place q : all) {
            boolean air = q.type() == Place.Type.AIRPORT, isOpen = !g.shut(acc, q.id()) && (!air || g.env.airOpen(q.id()));
            boolean store = q.type() != Place.Type.YARD, isBay = q.type() == Place.Type.BAY;
            String key = q.id();
            boolean own = !isBay && g.owns(acc, q.id());
            long price = own || !isOpen || !(q.type() == Place.Type.PORT || air) || !Places.ownerOf(q.id()).isEmpty() ? 0 : air ? CargoPrices.AIR_STAND : CargoPrices.PORT_BERTH;
            places.add(new DeskSnapshot.PlaceRow(q.id(), q.type().name(), q.name(), q.nation(), q.x(), q.z(), q.landmass(), isOpen,
                    isOpen ? "" : g.shut(acc, q.id()) && !Places.isClosed(q.id()) ? "Closed to you: this nation takes no new cargo from someone who arms the other side. See Nations, Sides." : Places.isClosed(q.id()) ? "Closed: nothing new goes there. What lies there can still be taken out." : "This airport is not open on this server yet, so planes cannot use it.", store ? data.used(acc, key) : 0, store ? g.capacity(acc, key) : 0, own, price,
                    near(p, q.x(), q.z())));
        }

        List<DeskSnapshot.VehicleRow> vehicles = new ArrayList<>();
        for (CargoData.Vehicle v : mine) {
            CargoData.Job j = g.jobOf(v.id);
            String status = j != null ? g.sentence(j) : !v.status.isEmpty() ? v.status
                    : "Waiting at " + Places.name(v.place) + ": pick a load" + (v.type.mode == Mode.TRUCK ? " or switch on keep hauling." : " or set a route.");
            vehicles.add(new DeskSnapshot.VehicleRow(v.id, v.type.id, v.type.label + " " + v.id, v.place, v.condition, j == null ? 0 : j.id, g.sellPrice(v),
                    v.autoRepair, v.hauling, List.copyOf(v.route), v.sailEmpty, status));
        }

        List<DeskSnapshot.CrewRow> crew = new ArrayList<>();
        for (CargoData.Crew c : data.crew.values()) if (c.account.equals(acc)) crew.add(new DeskSnapshot.CrewRow(c.id, c.role, c.name, g.jobOfCrew(c.id)));

        List<DeskSnapshot.JobRow> jobs = new ArrayList<>();
        for (CargoData.Job j : data.jobs.values()) {
            if (!j.account.equals(acc)) continue;
            CargoData.Vehicle v = data.vehicles.get(j.vehicle);
            CargoData.Crew c = data.crew.get(j.crew);
            jobs.add(new DeskSnapshot.JobRow(j.id, j.kind.name(), j.vehicle, v != null ? v.type.id : j.carrier, c == null ? "" : c.name, j.step.name(),
                    j.stepStart, j.stepEnd, j.from, j.to, j.cargo, j.loads, j.aboard.size(), j.pay, j.cost, j.arrives, j.due, g.sentence(j), g.canTurnBack(j)));
        }

        List<DeskSnapshot.Store> stores = new ArrayList<>();
        Set<String> keys = new LinkedHashSet<>();
        // one store per island with a bay, listed under the first bay there
        Set<String> isles = new LinkedHashSet<>();
        for (BlockPos b : bays) if (isles.add(data.key(acc, Places.bayId(b)))) keys.add(Places.bayId(b));
        for (String k : data.stores.getOrDefault(acc, Map.of()).keySet())
            if (!CargoData.isBayKey(k) || !isles.contains(k) && data.stores.get(acc).get(k).stream().anyMatch(s -> !s.isEmpty())) keys.add(k);
        for (Place q : all) if (q.type() != Place.Type.YARD && q.type() != Place.Type.BAY && near(p, q.x(), q.z())) keys.add(q.id());
        for (String k : keys) {
            List<ItemStack> items = new ArrayList<>();
            for (ItemStack s : data.store(acc, k)) items.add(s.copy());
            stores.add(new DeskSnapshot.Store(k, CargoData.isBayKey(k) ? bayName(data.key(acc, k), isles.size() > 1 || bays.isEmpty()) : Places.name(k), g.capacity(acc, k), items));
        }

        List<DeskSnapshot.ShopRow> shop = new ArrayList<>();
        boolean may = g.env.role(acc, u) >= BizData.PARTNER && g.env.on();
        for (VehicleType t : VehicleType.values()) {
            String warn = g.capWarning(boss, t);
            String what = t.loads + " loads, " + t.stacks + " stacks";
            if (t.buy > 0) shop.add(new DeskSnapshot.ShopRow("buy", t.id, "Buy " + t.label.toLowerCase(Locale.ROOT), t.buy, warn.isEmpty() ? what : warn, may && g.env.balance(acc) >= t.buy));
            if (t.item.isEmpty()) continue;
            ItemStack have = ItemStack.EMPTY;
            for (ItemStack s : p.getInventory().items) if (CargoEngine.typeOfItem(s) == t) { have = s; break; }
            long fit = have.isEmpty() ? t.fitOut : CargoEngine.fitOut(have);
            shop.add(new DeskSnapshot.ShopRow("register", t.id, "Hand in your " + BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(t.item)).getDescription().getString(),
                    fit, have.isEmpty() ? "Carry it with you to hand it in." : !warn.isEmpty() ? warn : what + (fit > 0 ? ", the price is the cargo fit-out" : ""),
                    may && !have.isEmpty() && g.env.balance(acc) >= fit));
        }
        var docks = net.indcomplex.shipyard.DockData.get(p.server.overworld());
        for (var e : docks.docks.entrySet()) {
            var st = e.getValue();
            if (!(st.ship.equals("coaster") || st.ship.equals("cargo_freighter")) || st.stage < net.indcomplex.shipyard.ShipTypes.STAGES || st.phase != 0) continue;
            UUID owner;
            try { owner = UUID.fromString(st.owner); } catch (IllegalArgumentException x) { continue; }
            if (!owner.equals(u) || g.env.role(acc, owner) < BizData.PARTNER) continue;
            var def = net.indcomplex.shipyard.DockDef.get(e.getKey());
            shop.add(new DeskSnapshot.ShopRow("fromdock", e.getKey(), "Take the " + (st.ship.equals("coaster") ? "coaster" : "freighter") + " from " + (def == null ? e.getKey() : def.name),
                    st.ship.equals("coaster") ? CargoPrices.COASTER.fitOut() : CargoPrices.FREIGHTER.fitOut(), "Launches her into your shipping fleet. The price is the cargo registration.", may));
        }

        List<DeskSnapshot.CarrierRow> carriers = new ArrayList<>();
        // the haulage firm: from each mine warehouse with goods to the Loading Bay, ports and airports on the same land
        for (Place f : all) {
            if (f.type() != Place.Type.MINE || !g.env.minesOn() || data.used(acc, f.id()) == 0) continue;
            int stacks = Math.min(data.used(acc, f.id()), VehicleType.SEMI.stacks);
            String bay = bays.isEmpty() ? null : g.bayFor(acc, f.id());
            for (Place q : all) {
                boolean hisBay = q.id().equals(bay), hub = q.type() == Place.Type.PORT || (q.type() == Place.Type.AIRPORT && g.env.airOpen(q.id()));
                if ((!hisBay && !hub) || q.landmass() != f.landmass() || g.shut(acc, q.id())) continue;
                if (!Places.ownerOf(q.id()).isEmpty() && !Places.ownerOf(q.id()).equals(acc)) continue;
                long[] plan = g.carrierPlan(Carrier.HAULIER, f.id(), q.id(), stacks);
                carriers.add(new DeskSnapshot.CarrierRow(Carrier.HAULIER.id, f.id(), q.id(), stacks, plan[0], (2 * plan[1] + plan[2]) / 1200.0, "", ""));
                if (carriers.size() >= 40) break;
            }
        }
        for (Carrier c : Carrier.values()) {
            if (c == Carrier.HAULIER) continue;
            List<String> from = new ArrayList<>();
            for (String k : keys) if (CargoEngine.isBay(k) && data.used(acc, k) > 0) from.add(k);
            Place.Type type = c == Carrier.LINE ? Place.Type.PORT : Place.Type.AIRPORT;
            for (String k : keys) { Place q = Places.get(k); if (q != null && q.type() == type && data.used(acc, k) > 0) from.add(k); }
            for (String f : from) for (Place q : Places.of(type)) {
                boolean bay = CargoEngine.isBay(f);
                if (q.id().equals(f) || (type == Place.Type.AIRPORT && !g.env.airOpen(q.id()))) continue;
                if (Places.landing(q.id()) && data.used(acc, q.id()) == 0) continue;
                if (g.shut(acc, q.id()) || (!Places.ownerOf(q.id()).isEmpty() && !Places.ownerOf(q.id()).equals(acc))) continue;
                int stacks = data.used(acc, f);
                String problem = "";
                Place hub = bay ? g.hub(f, c, q.id()) : Places.get(f);
                if (hub == null) problem = c == Carrier.LINE ? "No port to drive to from your Loading Bay." : "No open airport on your Loading Bay's land mass.";
                else if (bay && (sel == null || sel.type.mode != Mode.TRUCK) && !LivingRoutes.on()) problem = "Select one of your trucks to take the goods there.";
                if (bay && (sel == null || sel.type.mode != Mode.TRUCK) && LivingRoutes.on()) {
                    LivingRoutes.Route w = LivingRoutes.plan(g, acc, f, q.id(), c, stacks);
                    carriers.add(new DeskSnapshot.CarrierRow(c.id, f, q.id(), stacks, w.fee(), w.minutes(), w.why(), w.way()));
                    if (carriers.size() >= 60) break;
                    continue;
                }
                if (bay && sel != null && sel.type.mode == Mode.TRUCK) stacks = Math.min(stacks, sel.type.stacks);
                if (hub == null) carriers.add(new DeskSnapshot.CarrierRow(c.id, f, q.id(), stacks, 0, 0, problem, ""));
                else {
                    long[] plan = g.carrierPlan(c, hub.id(), q.id(), stacks);
                    carriers.add(new DeskSnapshot.CarrierRow(c.id, f, q.id(), stacks, plan[0], (2 * plan[1] + plan[2]) / 1200.0, problem, ""));
                }
                if (carriers.size() >= 60) break;
            }
        }

        if (LivingRoutes.on()) LivingRoutes.rows(g, acc, sel, keys, carriers);

        return new DeskSnapshot(desk, open, now, note, message, ok, acc, sel == null ? 0 : sel.id, cap, accounts, places,
                sel == null ? new ArrayList<>() : offers(g, sel, 40), vehicles, crew, jobs, stores, shop, carriers);
    }
}
