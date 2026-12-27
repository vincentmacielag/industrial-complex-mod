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
import net.indcomplex.core.Companies;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Money;
import net.indcomplex.mining.OreApi;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.*;

/**
 * Every decision of the shipping company. A job is a record moved on by game time: nothing here reads an entity, a block or a chunk.
 * Every method that does something returns one plain sentence.
 */
public final class CargoEngine {
    public static final long HOUR = 72_000, LOAD_TICKS = 1_200, BREAKDOWN_TICKS = 3_600;
    public static final int BAY_STACKS = 54, RENTED_STACKS = 54, OWN_STACKS = 216, MAX_VEHICLES = 30, MAX_CREW = 40, TRUCK_LOADS_PER_DAY = 3, LEG_LOADS_PER_DAY = 2, AIR_LEG_LOADS_PER_DAY = 8;

    private static final String[] NAMES = {"Ada", "Bruno", "Carmen", "Dmitri", "Elena", "Femi", "Greta", "Hugo", "Ines", "Jonas", "Kaito", "Lena",
            "Marco", "Nadia", "Omar", "Petra", "Ravi", "Sofia", "Tomas", "Yara"};
    private static final String[] CARGO = {"machine parts", "grain", "timber", "textiles", "coffee", "tool crates", "pipe fittings", "bearings",
            "electric motors", "sheet metal", "bottled chemicals", "medical supplies", "furniture", "canned food"};
    private static final String[] ISSUERS = {"port_authority", "bluewater_shipping", "meridian_motors", "atlas_aerospace", "helix_propulsion", "orbital_launch_services"};

    /** A load on the board. */
    public record Load(String id, JobKind kind, String from, String to, String cargo, String issuer) {}

    /** What a trip would take. */
    public record Plan(long[] ticks, long[] costs, long pay, long cost, double km, double emptyKm) {
        public long total() { long t = 0; for (long x : ticks) t += x; return t; }
        public double minutes() { return total() / 1200.0; }
    }

    public final CargoData data;
    public final Env env;
    public final Random random;

    public CargoEngine(CargoData data, Env env, Random random) { this.data = data; this.env = env; this.random = random; }

    public long day() { return env.now() / ContractBoard.DAY; }
    public long hour() { return env.now() / HOUR; }

    // ------------------------------------------------------------------ the board
    private String company(String id) {
        var c = Companies.get(id);
        return c == null ? id : c.name();
    }

    private Load load(String id, JobKind kind, Place from, Place to) {
        int h = id.hashCode() & 0x7fffffff;
        return new Load(id, kind, from.id(), to.id(), CARGO[h % CARGO.length], from.issuer().isEmpty() ? company(ISSUERS[(h / 31) % ISSUERS.length]) : from.issuer());
    }

    /**
     * Today's loads nobody has taken, for one kind of vehicle. At least one per port pair (or yard and port) each game day.
     * Loads to or from an own port are only offered to the account that owns it.
     */
    public List<Load> board(Mode mode, String account) {
        long day = day();
        List<Load> out = new ArrayList<>();
        if (mode == Mode.TRUCK) {
            List<Place> to = new ArrayList<>(Places.of(Place.Type.PORT));
            for (Place a : Places.of(Place.Type.AIRPORT)) if (env.airOpen(a.id())) to.add(a);
            to.removeIf(p -> Places.landing(p.id()));
            for (Place y : Places.of(Place.Type.YARD)) for (Place p : to) {
                if (y.landmass() != p.landmass() || !usable(account, p.id()) || shut(account, p.id())) continue;
                if (Places.isClosed(y.id()) || ((Places.living(y.id()) || Places.living(p.id())) && (!Places.near4(y, p) || Math.hypot(p.x() - y.x(), p.z() - y.z()) < LIVING_MIN_HAUL))) continue;
                boolean sea = p.type() == Place.Type.PORT;
                for (int n = 0; n < (sea ? TRUCK_LOADS_PER_DAY : LEG_LOADS_PER_DAY); n++) {
                    Load o = load("T/" + day + "/" + y.id() + "/" + p.id() + "/" + n, JobKind.HAUL, y, p);
                    out.add(new Load(o.id(), o.kind(), o.from(), o.to(), o.cargo() + (sea ? " for the line's ship" : " for the air firm's plane"), o.issuer()));
                }
            }
        } else {
            List<Place> l = new ArrayList<>(Places.of(mode == Mode.SEA ? Place.Type.PORT : Place.Type.AIRPORT));
            if (mode == Mode.AIR) l.removeIf(p -> !env.airOpen(p.id()));
            l.removeIf(p -> Places.landing(p.id()));
            for (Place a : l) for (Place b : l)
                if (a != b && usable(account, a.id()) && usable(account, b.id()) && !Places.isClosed(a.id()) && !shut(account, b.id()) && !tooNear(a.id(), b.id())
                        && !((Places.living(a.id()) || Places.living(b.id())) && !nearAir(a, b)))
                    for (int n = 0; n < (mode == Mode.AIR ? AIR_LEG_LOADS_PER_DAY : LEG_LOADS_PER_DAY); n++)
                        out.add(load(mode.name().charAt(0) + "/" + day + "/" + a.id() + "/" + b.id() + "/" + n, mode == Mode.SEA ? JobKind.SEA : JobKind.AIR, a, b));
        }
        out.removeIf(o -> data.taken.containsKey(o.id()));
        return out;
    }

    private static final int LIVING_MIN_HAUL = 360;
    private static boolean nearAir(Place a, Place b) {
        double d = Math.hypot(b.x() - a.x(), b.z() - a.z());
        int closer = 0;
        for (Place p : Places.of(Place.Type.AIRPORT)) if (p != a && Math.hypot(p.x() - a.x(), p.z() - a.z()) < d) closer++;
        return closer < 4;
    }

    boolean shut(String account, String place) {
        if (Places.isClosed(place)) return true;
        Place p = Places.get(place);
        return p != null && p.type() == Place.Type.PORT && !Places.ownerOf(place).equals(account) && portsShut(account).contains(p.nation());
    }
    private String shutAcc = ""; private long shutAt = -1; private Set<String> shutNow = Set.of();
    Set<String> portsShut(String account) {
        if (env.server == null) return Set.of();
        long t = env.server.getTickCount() / 20;
        if (t != shutAt || !shutAcc.equals(account)) { shutNow = net.indcomplex.factions.Sides.portsShut(env.server, account); shutAt = t; shutAcc = account; }
        return shutNow;
    }
    static final String SHUT = "That port is closed to you: nothing can be sent there.";

    private boolean usable(String account, String place) {
        if (OreApi.isKey(place)) return env.mineSites(account).contains(OreApi.siteOf(place));
        String owner = Places.ownerOf(place);
        return owner.isEmpty() || owner.equals(account);
    }

    /** An own port right beside another port: no paid sea loads between the two, the way would be almost free. */
    private boolean tooNear(String a, String b) {
        return !(Places.ownerOf(a).isEmpty() && Places.ownerOf(b).isEmpty()) && SeaLanes.length(a, b) < CargoPrices.PORT_MIN_LANE;
    }

    /** What a shipping line pays for calling at an own port: counted like crew profit, over the limit it comes in a later hour. */
    public void portFee(UUID boss, String account, long amount, String why) { count(boss, account, amount, why); }

    public boolean owns(String account, String place) {
        return (Places.ownerOf(place).equals(account) && !Places.isClosed(place)) || data.berths.getOrDefault(account, Set.of()).contains(place);
    }

    public List<String> openAirports() {
        List<String> l = new ArrayList<>();
        for (Place p : Places.of(Place.Type.AIRPORT)) if (env.airOpen(p.id())) l.add(p.id());
        return l;
    }

    public Load find(Mode mode, String account, String id) {
        for (Load o : board(mode, account)) if (o.id().equals(id)) return o;
        return null;
    }

    private static long travelTicks(int speed, double blocks) { return blocks <= 0 ? 0 : Math.max(20, Math.round(blocks / speed * 20)); }

    private long perMinute(VehicleType t, long ticks) { return Math.round(t.wageMin * ticks / 1200.0); }

    private long fee(String account, VehicleType t, String place) {
        Place p = Places.get(place);
        if (p == null || t.mode == Mode.TRUCK || (p.type() != Place.Type.PORT && p.type() != Place.Type.AIRPORT)) return 0;
        return owns(account, place) ? 0 : t.berth;
    }

    public static boolean isBay(String place) { return place.startsWith("bay:"); }

    /** once = company cargo booked as one trip: the vehicle comes back empty. npc = pays. */
    public Plan plan(CargoData.Vehicle v, String from, String to, boolean npc, boolean once) {
        VehicleType t = v.type;
        long[] ticks = new long[Step.values().length], costs = new long[Step.values().length];
        double empty = SeaLanes.length(v.place, from), way = SeaLanes.length(from, to);
        ticks[Step.POSITION.ordinal()] = travelTicks(t.speed, empty);
        ticks[Step.LOAD.ordinal()] = LOAD_TICKS;
        ticks[Step.TRAVEL.ordinal()] = travelTicks(t.speed, way);
        ticks[Step.UNLOAD.ordinal()] = LOAD_TICKS;
        if (once) ticks[Step.RETURN.ordinal()] = travelTicks(t.speed, way);
        costs[Step.POSITION.ordinal()] = perMinute(t, ticks[Step.POSITION.ordinal()]) + Math.round(t.run * empty / 2000.0);
        costs[Step.LOAD.ordinal()] = t.wageBase + perMinute(t, LOAD_TICKS) + fee(v.account, t, from) + (isBay(from) ? CargoPrices.LOADER_WAGE : 0);
        costs[Step.TRAVEL.ordinal()] = perMinute(t, ticks[Step.TRAVEL.ordinal()]) + Math.round(t.run * way / 1000.0);
        costs[Step.UNLOAD.ordinal()] = perMinute(t, LOAD_TICKS) + fee(v.account, t, to) + (isBay(to) ? CargoPrices.LOADER_WAGE : 0);
        costs[Step.RETURN.ordinal()] = perMinute(t, ticks[Step.RETURN.ordinal()]);
        long cost = 0;
        for (long c : costs) cost += c;
        long pay = npc ? Math.round(t.loads * (t.payFixed + t.payKm * way / 1000.0)) : 0;
        return new Plan(ticks, costs, pay, cost, way / 1000, empty / 1000);
    }

    /** What an NPC firm charges for so many stacks, and how long it takes: {fee, loading ticks, travel ticks}. */
    public long[] carrierPlan(Carrier c, String from, String to, int stacks) {
        double way = SeaLanes.length(from, to);
        boolean sea = c != Carrier.AIRFIRM;   // the haulage firm charges like the shipping line
        long fee = (sea ? CargoPrices.LINE_BASE : CargoPrices.AIRFIRM_BASE)
                + Math.round(stacks * ((sea ? CargoPrices.LINE_STACK : CargoPrices.AIRFIRM_STACK) + (sea ? CargoPrices.LINE_STACK_KM : CargoPrices.AIRFIRM_STACK_KM) * way / 1000.0));
        return new long[]{fee, LOAD_TICKS, travelTicks(speed(c), way)};
    }

    private static int speed(Carrier c) {
        return c == Carrier.LINE ? CargoPrices.LINE_SPEED : c == Carrier.HAULIER ? VehicleType.BOX_TRUCK.speed : CargoPrices.AIRFIRM_SPEED;
    }

    // ------------------------------------------------------------------ crews and vehicles
    public CargoData.Job jobOf(int vehicle) {
        for (CargoData.Job j : data.jobs.values()) if (j.vehicle == vehicle) return j;
        return null;
    }
    private boolean busy(CargoData.Crew c) {
        for (CargoData.Job j : data.jobs.values()) if (j.crew == c.id || j.loader == c.id) return true;
        return false;
    }
    public int jobOfCrew(int crew) {
        for (CargoData.Job j : data.jobs.values()) if (j.crew == crew || j.loader == crew) return j.id;
        return 0;
    }
    private CargoData.Crew freeCrew(String account, String role) {
        for (CargoData.Crew c : data.crew.values()) if (c.account.equals(account) && c.role.equals(role) && !busy(c)) return c;
        return null;
    }

    private static final String OFF = "Shipping is switched off on this server right now.";

    Result mayDispatch(String account, UUID actor) {
        if (env.role(account, actor) < BizData.PARTNER)
            return Result.no(Env.bizId(account).isEmpty() ? "That is not your account." : "Only owners and partners can send, sell or take things out.");
        return null;
    }

    CargoData.Vehicle mine(String account, int id) {
        CargoData.Vehicle v = data.vehicles.get(id);
        return v != null && v.account.equals(account) ? v : null;
    }

    public Result hire(String account, UUID actor, String role) {
        if (!env.on()) return Result.no(OFF);
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        if (!List.of("driver", "loader", "captain", "pilot").contains(role)) return Result.no("Hire a driver, a loader, a captain or a pilot.");
        if (data.crew.values().stream().filter(c -> c.account.equals(account)).count() >= MAX_CREW) return Result.no("You have " + MAX_CREW + " crew, which is the most.");
        CargoData.Crew c = new CargoData.Crew();
        c.id = data.nextId++; c.account = account; c.role = role; c.name = NAMES[c.id % NAMES.length];
        data.crew.put(c.id, c);
        data.setDirty();
        return Result.ok("Hired " + c.name + " as " + role + ". Paid per trip out of the trip costs, nothing while waiting.");
    }

    public Result fire(String account, UUID actor, int id) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Crew c = data.crew.get(id);
        if (c == null || !c.account.equals(account)) return Result.no("No such crew member.");
        if (busy(c)) return Result.no(c.name + " is on a trip. Let go of them when it is over.");
        data.crew.remove(id);
        data.setDirty();
        return Result.ok("Let " + c.name + " go.");
    }

    public String bayFor(String account, String near) {
        Place at = Places.get(near);
        String best = null;
        double bd = Double.MAX_VALUE;
        for (net.minecraft.core.BlockPos b : data.bayList(account)) {
            Place q = Places.bay(b);
            double d = at == null ? 0 : (q.landmass() == at.landmass() ? 0 : 1e12) + Math.hypot(q.x() - at.x(), q.z() - at.z());
            if (d < bd) { bd = d; best = q.id(); }
        }
        return best;
    }

    private String truckStart(String account, int x, int z) {
        int land = Places.bay(new net.minecraft.core.BlockPos(x, 0, z)).landmass();
        List<Place> l = new ArrayList<>();
        for (net.minecraft.core.BlockPos b : data.bayList(account)) l.add(Places.bay(b));
        l.removeIf(p -> p.landmass() != land);
        if (l.isEmpty()) {
            l.addAll(Places.of(Place.Type.YARD));
            l.addAll(Places.of(Place.Type.PORT));
            for (Place p : Places.of(Place.Type.AIRPORT)) if (env.airOpen(p.id())) l.add(p);
            l.removeIf(p -> p.landmass() != land || !usable(account, p.id()) || Places.isClosed(p.id()));
        }
        String best = "";
        double bd = Double.MAX_VALUE;
        for (Place p : l) {
            double d = Math.hypot(p.x() - x, p.z() - z);
            if (d < bd) { bd = d; best = p.id(); }
        }
        return best;
    }

    /** Where a new vehicle stands: the place that fits and is nearest to the desk (x, z). */
    private String startPlace(String account, VehicleType t, int x, int z) {
        if (t.mode == Mode.TRUCK) {
            String at = truckStart(account, x, z);
            if (!at.isEmpty()) return at;
            if (!data.bayList(account).isEmpty()) return Places.bayId(data.bayList(account).get(0));
        }
        Place best = null;
        double bd = Double.MAX_VALUE;
        for (Place p : Places.of(t.mode == Mode.AIR ? Place.Type.AIRPORT : Place.Type.PORT)) {
            if (!usable(account, p.id()) || Places.isClosed(p.id()) || Places.landing(p.id()) || (t.mode == Mode.AIR && !env.airOpen(p.id()))) continue;
            double d = Math.hypot(p.x() - x, p.z() - z);
            if (d < bd) { bd = d; best = p; }
        }
        return best != null ? best.id() : t.mode == Mode.AIR ? "air:valemont_intl" : "port:valemont";
    }

    private CargoData.Vehicle add(String account, VehicleType t, int x, int z) {
        CargoData.Vehicle v = new CargoData.Vehicle();
        v.id = data.nextId++; v.account = account; v.type = t; v.place = startPlace(account, t, x, z);
        data.vehicles.put(v.id, v);
        data.setDirty();
        return v;
    }

    private boolean full(String account) { return data.vehicles.values().stream().filter(v -> v.account.equals(account)).count() >= MAX_VEHICLES; }
    private static String lower(VehicleType t) { return t.label.toLowerCase(Locale.ROOT); }

    /** "" or why one more of these would not raise what hired crews can earn. */
    public String capWarning(UUID boss, VehicleType t) {
        long have = data.vehicles.values().stream().filter(v -> v.type == t && boss.equals(env.person(v.account, v.setBy == null ? boss : v.setBy))).count();
        if (have >= capCount(t)) return "You have " + have + ": one more " + lower(t) + " does not raise your hired crews' hourly limit.";
        return capFor(boss) >= CargoPrices.CAP_MAX
                ? "Your hired crews are at the highest hourly limit already, so one more " + lower(t) + " adds no income." : "";
    }

    /** Buying at the desk: an 18-wheeler, a plane or a ship. (x, z) = where the desk is. */
    public Result buy(String account, UUID actor, String type, int x, int z) {
        if (!env.on()) return Result.no(OFF);
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        VehicleType t = VehicleType.of(type);
        if (t == null || t.buy <= 0) return Result.no("That one is not sold at the desk: hand in your own.");
        if (full(account)) return Result.no("You have " + MAX_VEHICLES + " vehicles, which is the most.");
        String noSpace = env.hangarRefusal(account, t);
        if (noSpace != null) return Result.no(noSpace);
        String why = env.debit(account, actor, t.buy, "Bought: " + lower(t));
        if (why != null) return Result.no(why);
        CargoData.Vehicle v = add(account, t, x, z);
        v.paid = t.buy;
        env.hangarPark(account, v.id, t, x, z);
        return Result.ok("Bought: " + lower(t) + " for " + Money.fmt(t.buy) + ". It stands at " + Places.name(v.place) + ".");
    }

    public static VehicleType typeOfItem(ItemStack s) {
        if (s.isEmpty()) return null;
        String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
        for (VehicleType t : VehicleType.values()) if (!t.item.isEmpty() && t.item.equals(id)) return t;
        return null;
    }

    private static CompoundTag custom(ItemStack s) { return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag(); }

    /** What handing in this item costs: the fit-out or cargo conversion, once per item. */
    public static long fitOut(ItemStack s) {
        VehicleType t = typeOfItem(s);
        return t == null || custom(s).getBoolean("cargo_fit") ? 0 : t.fitOut;
    }

    public Result register(String account, UUID actor, ItemStack held, int x, int z) {
        if (!env.on()) return Result.no(OFF);
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        VehicleType t = typeOfItem(held);
        if (t == null && BuiltInRegistries.ITEM.getKey(held.getItem()).toString().equals("indcomplex:passenger_airliner"))
            return Result.no("That is the airliner you fly. The cargo jet is converted from the Narrowbody Airliner.");
        if (t == null) return Result.no("Hand in a box truck, a transport aircraft, an airliner or a cargo freighter.");
        if (full(account)) return Result.no("You have " + MAX_VEHICLES + " vehicles, which is the most.");
        String noSpace = env.hangarRefusal(account, t);
        if (noSpace != null) return Result.no(noSpace);
        long price = fitOut(held);
        String why = env.debit(account, actor, price, "Cargo fit-out: " + lower(t));
        if (why != null) return Result.no(why);
        ItemStack one = held.split(1);
        CargoData.Vehicle v = add(account, t, x, z);
        CompoundTag tag = custom(one);
        if (tag.contains("cargo_cond")) v.condition = Math.max(0, Math.min(100, tag.getInt("cargo_cond")));
        if (t.fitOut > 0) {
            tag.putBoolean("cargo_fit", true);
            one.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        v.item = (CompoundTag) one.save(env.server.registryAccess());
        env.hangarPark(account, v.id, t, x, z);
        return Result.ok(t.label + " registered" + (price > 0 ? " (fit-out " + Money.fmt(price) + ")" : "") + ". It stands at " + Places.name(v.place) + ".");
    }

    public Result fromDock(String account, UUID actor, String dock) {
        if (!env.on()) return Result.no(OFF);
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        if (full(account)) return Result.no("You have " + MAX_VEHICLES + " vehicles, which is the most.");
        VehicleType t = env.dockShip(dock);
        if (t == null) return Result.no("There is no finished coaster or cargo freighter in that dry dock.");
        String why = env.debit(account, actor, t.fitOut, "Cargo registration: " + lower(t));
        if (why != null) return Result.no(why);
        why = env.launchDock(account, actor, dock);
        if (why != null) {
            env.credit(account, t.fitOut, "Cargo registration back");
            return Result.no(why);
        }
        if (!Env.bizId(account).isEmpty()) {
            data.owners.put(account, env.person(account, actor));
            data.setDirty();
        }
        return Result.ok("Launching (registration " + Money.fmt(t.fitOut) + "). The ship joins your fleet when it has left the dock: stay near the yard.");
    }

    /** The dry dock reports: the ship is out. A freighter comes with its item, a coaster is a record with what was paid for it. */
    public CargoData.Vehicle launched(String account, VehicleType t, int x, int z, ItemStack item) {
        if (!Env.bizId(account).isEmpty() && env.biz(account) == null) {
            UUID heir = data.closed.getOrDefault(account, data.owners.get(account));
            if (heir != null) account = heir.toString();
        }
        CargoData.Vehicle v = add(account, t, x, z);
        if (item.isEmpty()) v.paid = t.fitOut;
        else {
            CompoundTag tag = custom(item);
            tag.putBoolean("cargo_fit", true);
            item.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            v.item = (CompoundTag) item.save(env.server.registryAccess());
        }
        env.tell(account, "Your " + lower(t) + " left the dock and is at " + Places.name(v.place) + ".");
        return v;
    }

    /** What selling it pays; 0 = it is handed back as an item instead. A bought one never gets more than half of what was paid. */
    public long sellPrice(CargoData.Vehicle v) {
        if (!v.item.isEmpty()) return 0;
        long base = v.paid * CargoPrices.SELL_PERCENT / 100;
        return Math.max(0, base - (long) (100 - v.condition) * v.type.repair);
    }

    public Result withdraw(String account, UUID actor, int id, List<ItemStack> out) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, id);
        if (v == null) return Result.no("No such vehicle.");
        if (jobOf(id) != null) return Result.no("It is on a trip. Turn it back or wait for it to finish.");
        if (v.item.isEmpty()) {
            long price = sellPrice(v);
            data.vehicles.remove(id);
            data.setDirty();
            env.credit(account, price, "Sold a used " + lower(v.type));
            return Result.ok("Sold for " + Money.fmt(price) + ".");
        }
        ItemStack s = ItemStack.parse(env.server.registryAccess(), v.item).orElse(ItemStack.EMPTY);
        if (s.isEmpty()) return Result.no("The stored item cannot be read with this version of the mod, so it stays here.");
        if (v.condition < 100) {
            CompoundTag tag = custom(s);
            tag.putInt("cargo_cond", v.condition);
            s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        data.vehicles.remove(id);
        data.setDirty();
        out.add(s);
        return Result.ok("Your " + lower(v.type) + " is back with you.");
    }

    public Result repair(String account, UUID actor, int id) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, id);
        if (v == null) return Result.no("No such vehicle.");
        if (jobOf(id) != null) return Result.no("It is on a trip. Repair it when it is back.");
        long price = (long) (100 - v.condition) * v.type.repair;
        if (price == 0) return Result.ok("It needs no repair.");
        String why = env.debit(account, actor, price, "Repair " + lower(v.type));
        if (why != null) return Result.no(why);
        v.condition = 100;
        data.setDirty();
        return Result.ok("Repaired for " + Money.fmt(price) + ".");
    }

    public Result autoRepair(String account, UUID actor, int id, boolean on) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, id);
        if (v == null) return Result.no("No such vehicle.");
        v.autoRepair = on;
        data.setDirty();
        return Result.ok(on ? "It is repaired by itself after each trip." : "Automatic repair is off.");
    }

    public Result ownBerth(String account, UUID actor, String place) {
        if (!env.on()) return Result.no(OFF);
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        Place p = Places.get(place);
        if (p != null && !Places.ownerOf(p.id()).isEmpty()) return Result.no("That is a privately built port: nothing is for sale there.");
        if (p == null || (p.type() != Place.Type.PORT && p.type() != Place.Type.AIRPORT)) return Result.no("Pick a port or an airport.");
        if (p.type() == Place.Type.AIRPORT && !env.airOpen(p.id())) return Result.no("That airport is not open yet.");
        if (data.berths.getOrDefault(account, Set.of()).contains(place)) return Result.ok("You already own that.");
        long price = p.type() == Place.Type.PORT ? CargoPrices.PORT_BERTH : CargoPrices.AIR_STAND;
        String why = env.debit(account, actor, price, "Own " + (p.type() == Place.Type.PORT ? "berth" : "cargo stand") + " at " + p.name());
        if (why != null) return Result.no(why);
        data.berths.computeIfAbsent(account, k -> new HashSet<>()).add(place);
        data.setDirty();
        return Result.ok("You own a " + (p.type() == Place.Type.PORT ? "berth" : "cargo stand") + " at " + p.name() + ": " + OWN_STACKS + " stacks and no fee.");
    }

    // ------------------------------------------------------------------ stores
    public String storeKey(String account, String place) { return data.key(account, place); }

    String bayWith(String account, String near) {
        String best = bayFor(account, near);
        if (best == null) return CargoData.BAY;
        if (data.used(account, best) > 0) return best;
        for (net.minecraft.core.BlockPos b : data.bayList(account))
            if (data.used(account, Places.bayId(b)) > 0) return Places.bayId(b);
        return best;
    }

    public int capacity(String account, String key) {
        if (CargoData.isBayKey(key)) return BAY_STACKS;
        if (OreApi.isKey(key)) return OreApi.capacity(key);
        return owns(account, key) ? OWN_STACKS : RENTED_STACKS;
    }

    /** Store a stack (shrinks it by what went in). */
    public Result put(String account, UUID actor, String key, ItemStack stack) {
        if (!env.on()) return Result.no(OFF);
        if (env.role(account, actor) < 0) return Result.no("That is not your account.");
        if (stack.isEmpty()) return Result.no("Hold the goods you want to store.");
        if (!stack.getItem().canFitInsideContainerItems()) return Result.no("That cannot be stored in a warehouse.");
        int before = stack.getCount();
        data.insert(account, key, stack, capacity(account, key));
        int in = before - stack.getCount();
        return in == 0 ? Result.no("It is full there.") : Result.ok("Stored " + in + (stack.isEmpty() ? "." : ", the rest does not fit."));
    }

    public Result take(String account, UUID actor, String key, int slot, List<ItemStack> out) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        List<ItemStack> l = data.store(account, key);
        if (slot < 0 || slot >= l.size() || l.get(slot).isEmpty()) return Result.no("That slot is empty.");
        out.add(l.set(slot, ItemStack.EMPTY));
        data.setDirty();
        return Result.ok("Taken out.");
    }

    // ------------------------------------------------------------------ sending
    boolean sameLand(String a, String b) {
        Place p = Places.get(a), q = Places.get(b);
        return p != null && q != null && p.landmass() == q.landmass();
    }

    private static boolean fits(Mode mode, Place p) {
        return switch (mode) {
            case SEA -> p.type() == Place.Type.PORT;
            case AIR -> p.type() == Place.Type.AIRPORT;
            case TRUCK -> true;
        };
    }

    /** Builds the record of a trip and rolls the weather. No money and no goods move here. */
    private CargoData.Job send(CargoData.Vehicle v, CargoData.Crew c, UUID actor, JobKind kind, String from, String to, Plan p, String cargo) {
        CargoData.Job j = new CargoData.Job();
        j.id = data.nextId++; j.vehicle = v.id; j.crew = c.id; j.kind = kind; j.account = v.account; j.from = from; j.to = to; j.cargo = cargo;
        j.dispatcher = actor; j.boss = env.person(v.account, actor);
        System.arraycopy(p.ticks(), 0, j.ticks, 0, j.ticks.length);
        System.arraycopy(p.costs(), 0, j.costs, 0, j.costs.length);
        long now = env.now();
        long normal = p.ticks()[Step.POSITION.ordinal()] + p.ticks()[Step.LOAD.ordinal()] + p.ticks()[Step.TRAVEL.ordinal()] + p.ticks()[Step.UNLOAD.ordinal()];
        j.sentAt = now;
        j.due = now + normal * 135 / 100;
        int travel = Step.TRAVEL.ordinal();
        if (v.type.mode != Mode.TRUCK && random.nextInt(100) < 8) {
            j.storm = true;
            long extra = j.ticks[travel] / 4;
            j.ticks[travel] += extra;
            j.costs[travel] += perMinute(v.type, extra);
        }
        if (v.condition < 50 && random.nextInt(100) < 15) {
            j.breakdown = true;
            j.ticks[travel] += BREAKDOWN_TICKS;
            j.costs[travel] += perMinute(v.type, BREAKDOWN_TICKS);
        }
        for (long x : j.costs) j.cost += x;
        j.pay = p.pay();
        j.loads = p.pay() > 0 ? v.type.loads : 0;
        j.step = j.ticks[Step.POSITION.ordinal()] > 0 ? Step.POSITION : Step.LOAD;
        j.stepStart = now;
        j.stepEnd = now + j.ticks[j.step.ordinal()];
        j.arrives = now + normal - p.ticks()[travel] - p.ticks()[Step.UNLOAD.ordinal()] + j.ticks[travel];
        return j;
    }

    /** A trip's normal wage: the flat part and the minutes. */
    public long tripWages(VehicleType t, long[] ticks) {
        long all = 0;
        for (long x : ticks) all += x;
        return t.wageBase + perMinute(t, all);
    }

    /** Set by a refinery's pick-up while its owner is away (its Site Manager is not one of the account's staff). */
    public boolean awayTrip;

    /** Booked while the owner is away: the away speed (Away, AwayCap.rate) and twice the wage. Returns the normal wage, added once more. */
    private long slowAway(CargoData.Job j, VehicleType t) {
        long wages = tripWages(t, j.ticks), now = j.stepStart, takes = j.arrives - now, spare = j.due - now;
        double slow = 1 / Math.max(0.01, env.awayRate(j.account));   // 2 at half speed, 5 at a fifth
        for (int i = 0; i < j.ticks.length; i++) j.ticks[i] = Math.round(j.ticks[i] * slow);
        j.costs[Step.LOAD.ordinal()] += wages;
        j.cost += wages;
        j.stepEnd = now + j.ticks[j.step.ordinal()];
        j.arrives = now + Math.round(slow * takes);
        j.due = now + Math.round(slow * spare);
        return wages;
    }

    /** The trip costs (and an NPC firm's fee) leave the account and are held on the job. null = paid. */
    private String pay(CargoData.Job j, UUID actor) {
        CargoData.Vehicle v = data.vehicles.get(j.vehicle);
        long wages = v != null && (awayTrip || env.away(j.account)) ? slowAway(j, v.type) : 0;
        long total = j.cost + j.carryFee;
        String why = env.debit(j.account, actor, total, "Trip costs to " + Places.name(j.then.isEmpty() ? j.to : j.then));
        if (why == null) { j.cost = total; j.escrow = total; }
        // a refinery reports its trip costs itself
        if (why == null && wages > 0 && !awayTrip) env.wagesPaid(j.account, 2 * wages);
        return why;
    }

    void start(CargoData.Job j) {
        data.jobs.put(j.id, j);
        CargoData.Vehicle v = data.vehicles.get(j.vehicle);
        if (v != null) v.status = "";
        j.status = sentence(j);
        data.setDirty();
        if (j.storm) env.tell(j.account, "A storm on the way to " + Places.name(j.to) + " adds some time.");
        if (j.breakdown) env.tell(j.account, "A worn " + (v == null ? "vehicle" : lower(v.type)) + " will need 3 minutes of repairs on the way. Repair it above 50% to avoid this.");
    }

    /** Why this vehicle cannot set out now, or null. bay = the trip starts or ends at a Loading Bay. */
    private String cannot(CargoData.Vehicle v, boolean bay) {
        if (!env.on()) return OFF;
        if (jobOf(v.id) != null) return "That vehicle is already on a trip.";
        if (env.server != null && net.indcomplex.manage.Crew.reserved(env.server, v.id)) return "Your hired driver has this truck out on a load.";
        String grounded = env.hangarGrounded(v.id);
        if (grounded != null) return grounded;
        if (v.condition <= 0) return "Waiting: it is worn out. Repair it first.";
        if (freeCrew(v.account, v.type.mode.crewRole()) == null) return "Needs a " + v.type.mode.crewRole() + ". Hire one at the desk.";
        if (bay && freeCrew(v.account, "loader") == null) return "Needs a loader at the Loading Bay. Hire one at the desk.";
        return null;
    }

    /** Book a load off the board. once = the vehicle comes back empty afterwards. */
    public Result book(String account, UUID actor, int vehicle, String offer, boolean once) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, vehicle);
        if (v == null) return Result.no("No such vehicle.");
        String why = cannot(v, false);
        if (why != null) return Result.no(why);
        Load o = find(v.type.mode, account, offer);
        if (o == null) return Result.no("That load is gone. Pick another one.");
        if (v.type.mode == Mode.TRUCK && !sameLand(v.place, o.from())) return Result.no("The truck is on another land mass and cannot drive there.");
        Plan p = plan(v, o.from(), o.to(), true, once);
        CargoData.Job j = send(v, freeCrew(account, v.type.mode.crewRole()), actor, o.kind(), o.from(), o.to(), p, o.cargo());
        why = pay(j, actor);
        if (why != null) return Result.no(why);
        j.offer = o.id();
        if (once) j.home = o.from();
        data.taken.put(o.id(), day());
        start(j);
        String later = waiting(j.boss) > 0 || used(j.boss) >= capFor(j.boss)
                ? " You have reached this hour's " + Money.fmt(capFor(j.boss)) + " limit, so the profit is paid in a later hour." : "";
        return Result.ok("Sent. Costs " + Money.fmt(j.cost) + ", pays " + Money.fmt(j.pay) + " on arrival." + later);
    }

    /** Stacks leave a store and are aboard the job, up to what the vehicle holds. */
    void loadGoods(CargoData.Job j, String key, int max) {
        List<ItemStack> l = data.store(j.account, key);
        for (int i = 0; i < l.size() && j.aboard.size() < max; i++) {
            if (l.get(i).isEmpty()) continue;
            j.aboard.add(l.get(i));
            l.set(i, ItemStack.EMPTY);
        }
        data.setDirty();
    }

    private Result own(String account, UUID actor, CargoData.Vehicle v, JobKind kind, String from, String to, Carrier by, String then) {
        String why = cannot(v, isBay(from) || isBay(to));
        if (why != null) return Result.no(why);
        for (String x : new String[]{from, to}) {
            Place p = Places.get(x);
            if (p == null) return Result.no("Unknown place.");
            if (p.type() == Place.Type.AIRPORT && !env.airOpen(x)) return Result.no("That airport is not open yet.");
        }
        if (shut(account, to)) return Result.no(SHUT);
        int there = data.used(account, from);
        if (there == 0) return Result.no("Nothing is stored at " + Places.name(from) + ".");
        CargoData.Job j = send(v, freeCrew(account, v.type.mode.crewRole()), actor, kind, from, to, plan(v, from, to, false, false), "your goods");
        if (isBay(from) || isBay(to)) j.loader = freeCrew(account, "loader").id;
        if (by != null) {
            j.carrier = by.id;
            j.then = then;
            j.carryFee = carrierPlan(by, to, then, Math.min(there, v.type.stacks))[0];
        }
        why = pay(j, actor);
        if (why != null) return Result.no(why);
        loadGoods(j, from, v.type.stacks);
        start(j);
        return Result.ok("Sent with " + j.aboard.size() + " stacks. Costs " + Money.fmt(j.cost) + (by == null ? "." : ", the " + by.label + "'s fee included."));
    }

    /** By truck between the Loading Bay and a warehouse (port, airport, mine). back = from the warehouse to the bay. */
    public Result bring(String account, UUID actor, int vehicle, String place, boolean back) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, vehicle);
        if (v == null || v.type.mode != Mode.TRUCK) return Result.no("Pick one of your trucks.");
        if (data.bayList(account).isEmpty()) return Result.no("Place a Loading Bay first.");
        Place p = Places.get(place);
        if (p == null || (p.type() != Place.Type.PORT && p.type() != Place.Type.AIRPORT && p.type() != Place.Type.MINE) || !usable(account, place))
            return Result.no("Pick a port, an airport or one of your mine warehouses.");
        String bay = bayFor(account, place);
        if (!sameLand(bay, place) || !sameLand(v.place, back ? place : bay)) return Result.no("A truck cannot drive there: it is on another land mass.");
        return own(account, actor, v, JobKind.BRING, back ? place : bay, back ? bay : place, null, "");
    }

    public Result pickup(String account, UUID actor, net.minecraft.core.BlockPos gate, List<ItemStack> goods) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        String from = Places.bayId(gate);
        for (CargoData.Job j : data.jobs.values()) if (j.account.equals(account) && j.from.equals(from)) return Result.no("A truck is on the way.");
        Place to = hub(from, Carrier.LINE, "");
        if (to == null) to = hub(from, Carrier.AIRFIRM, "");
        if (to == null) return Result.no("No port or airport can be reached by road from here.");
        int room = capacity(account, to.id()) - data.used(account, to.id());
        if (room <= 0) return Result.no("Your warehouse at " + to.name() + " is full.");
        String why = "Waiting for a truck of your shipping company on this land mass.";
        for (CargoData.Vehicle v : data.vehicles.values()) {
            if (!v.account.equals(account) || v.type.mode != Mode.TRUCK || !sameLand(v.place, from)) continue;
            String no = cannot(v, false);
            if (no != null) { why = no; continue; }
            CargoData.Job j = send(v, freeCrew(account, v.type.mode.crewRole()), actor, JobKind.BRING, from, to.id(), plan(v, from, to.id(), false, false), "your barrels");
            String poor = pay(j, actor);
            if (poor != null) return Result.no(poor);
            int most = Math.min(v.type.stacks, room);
            while (!goods.isEmpty() && j.aboard.size() < most) j.aboard.add(goods.remove(0));
            start(j);
            return Result.ok("A truck is taking your barrels to " + to.name() + ".");
        }
        return Result.no(why);
    }

    /** May goods from this mine be driven there? null = yes, else why not. */
    private String mineRoad(String account, String mine, String to) {
        Place a = Places.get(mine), b = Places.get(to);
        if (a == null || a.type() != Place.Type.MINE || !usable(account, mine)) return "Pick one of your own mine or quarry warehouses.";
        if (b == null || (b.type() != Place.Type.BAY && b.type() != Place.Type.PORT && b.type() != Place.Type.AIRPORT) || !usable(account, to))
            return "Pick your Loading Bay, a port or an airport.";
        if (b.type() == Place.Type.BAY && !data.bayList(account).contains(Places.bayPos(to))) return "That is not your Loading Bay.";
        if (b.type() == Place.Type.AIRPORT && !env.airOpen(to)) return "That airport is not open yet.";
        if (shut(account, to)) return SHUT;
        return a.landmass() == b.landmass() ? null : "A truck cannot drive there: it is on another land mass.";
    }

    public Result fromMine(String account, UUID actor, int vehicle, String mine, String to) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, vehicle);
        if (v == null || v.type.mode != Mode.TRUCK) return Result.no("Pick one of your trucks.");
        if (to.equals(CargoData.BAY)) to = bayFor(account, mine);
        String why = mineRoad(account, mine, to);
        if (why != null) return Result.no(why);
        if (!sameLand(v.place, mine)) return Result.no("That truck is on another land mass.");
        return own(account, actor, v, JobKind.BRING, mine, to, null, "");
    }

    private Result haul(String account, UUID actor, String from, String to) {
        if (!env.minesOn()) return Result.no("The haulage firm is switched off on this server. Your goods can still be fetched by hand or by your own truck.");
        if (to.equals(CargoData.BAY)) to = bayFor(account, from);
        String why = mineRoad(account, from, to);
        if (why != null) return Result.no(why);
        int stacks = Math.min(data.used(account, from), VehicleType.SEMI.stacks);
        if (stacks == 0) return Result.no("Nothing is stored at " + Places.name(from) + ".");
        CargoData.Job j = carried(account, actor, Carrier.HAULIER, from, to, stacks, env.now());
        why = env.debit(account, actor, j.cost, "The haulage firm to " + Places.name(to));
        if (why != null) return Result.no(why);
        j.escrow = j.cost;
        loadGoods(j, from, stacks);
        start(j);
        return Result.ok("The haulage firm has " + j.aboard.size() + " stacks. Fee " + Money.fmt(j.cost) + ".");
    }

    public Result transfer(String account, UUID actor, int vehicle, String from, String to) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, vehicle);
        if (v == null || v.type.mode == Mode.TRUCK) return Result.no("Pick one of your ships or planes.");
        Place a = Places.get(from), b = Places.get(to);
        if (a == null || b == null || a.id().equals(b.id()) || !fits(v.type.mode, a) || !fits(v.type.mode, b) || !usable(account, from) || !usable(account, to))
            return Result.no(v.type.mode == Mode.SEA ? "Pick two different ports." : "Pick two different open airports.");
        return own(account, actor, v, JobKind.TRANSFER, from, to, null, "");
    }

    /** The port or open airport on the bay's land mass that the truck takes goods to. null = none. */
    public Place hub(String bay, Carrier by, String to) {
        Place b = Places.get(bay), best = null;
        if (b == null) return null;
        for (Place p : Places.of(by == Carrier.LINE ? Place.Type.PORT : Place.Type.AIRPORT)) {
            if (p.landmass() != b.landmass() || p.id().equals(to) || !Places.ownerOf(p.id()).isEmpty()) continue;
            if (p.type() == Place.Type.AIRPORT && !env.airOpen(p.id())) continue;
            if (best == null || Math.hypot(p.x() - b.x(), p.z() - b.z()) < Math.hypot(best.x() - b.x(), best.z() - b.z())) best = p;
        }
        return best;
    }

    public Result ship(String account, UUID actor, String from, String to, String carrier, int truck) {
        if (!env.on()) return Result.no(OFF);
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        Carrier by = Carrier.of(carrier);
        if (by == null) return Result.no("Pick the shipping line, the air cargo firm or the haulage firm.");
        if (by == Carrier.HAULIER) return haul(account, actor, from, to);
        CargoData.Vehicle own = mine(account, truck);
        if (from.equals(CargoData.BAY)) from = bayWith(account, own != null ? own.place : to);
        if (LivingRoutes.on() && (isBay(to) || ((from.equals(CargoData.BAY) || isBay(from)) && (own == null || own.type.mode != Mode.TRUCK))))
            return LivingRoutes.send(this, account, actor, from, to, by);
        Place dest = Places.get(to);
        if (dest != null && !Places.isClosed(to) && shut(account, to)) return Result.no(SHUT);
        if (dest == null || !fits(by.mode, dest) || !usable(account, to) || Places.isClosed(to))
            return Result.no(by == Carrier.LINE ? "The shipping line only goes to ports." : "The air firm only goes to open airports.");
        if (by == Carrier.AIRFIRM && !env.airOpen(to)) return Result.no("That airport is not open yet.");
        if (from.equals(CargoData.BAY) || isBay(from)) {
            List<net.minecraft.core.BlockPos> bays = data.bayList(account);
            if (bays.isEmpty()) return Result.no("Place a Loading Bay first.");
            CargoData.Vehicle v = mine(account, truck);
            if (v == null || v.type.mode != Mode.TRUCK) return Result.no("Pick one of your trucks to take the goods there.");
            String bay = isBay(from) && bays.contains(Places.bayPos(from)) ? from : bayFor(account, v.place);
            Place h = hub(bay, by, to);
            if (h == null) return Result.no(by == Carrier.LINE ? "No port to drive to from your Loading Bay." : "No open airport on your Loading Bay's land mass.");
            if (!sameLand(v.place, bay)) return Result.no("That truck is on another land mass.");
            return own(account, actor, v, JobKind.BRING, bay, h.id(), by, to);
        }
        Place a = Places.get(from);
        if (a == null || !fits(by.mode, a) || a.id().equals(to) || !usable(account, from)) return Result.no("Pick two different places the " + by.label + " serves.");
        if (by == Carrier.AIRFIRM && !env.airOpen(from)) return Result.no("That airport is not open yet.");
        if (data.used(account, from) == 0) return Result.no("Nothing is stored at " + Places.name(from) + ".");
        CargoData.Job j = carried(account, actor, by, from, to, Math.min(data.used(account, from), CargoEngine.OWN_STACKS * 2), env.now());
        String why = env.debit(account, actor, j.cost, "The " + by.label + " to " + Places.name(to));
        if (why != null) return Result.no(why);
        j.escrow = j.cost;
        loadGoods(j, from, OWN_STACKS * 2);
        start(j);
        return Result.ok("The " + by.label + " has " + j.aboard.size() + " stacks. Fee " + Money.fmt(j.cost) + ".");
    }

    /** The record of goods with an NPC firm (no vehicle, no crew). Cost = its fee; the caller puts the money and goods on it. */
    private CargoData.Job carried(String account, UUID actor, Carrier by, String from, String to, int stacks, long now) {
        CargoData.Job j = new CargoData.Job();
        j.id = data.nextId++; j.kind = JobKind.CARRIED; j.account = account; j.from = from; j.to = to; j.carrier = by.id; j.cargo = "your goods";
        j.dispatcher = actor; j.boss = env.person(account, actor);
        long[] p = carrierPlan(by, from, to, stacks);
        j.cost = p[0];
        j.ticks[Step.LOAD.ordinal()] = p[1]; j.ticks[Step.TRAVEL.ordinal()] = p[2]; j.ticks[Step.UNLOAD.ordinal()] = p[1];
        j.costs[Step.LOAD.ordinal()] = p[0] / 4; j.costs[Step.TRAVEL.ordinal()] = p[0] - p[0] / 4;
        j.step = Step.LOAD;
        j.sentAt = j.stepStart = now;
        j.stepEnd = now + p[1];
        j.arrives = now + p[1] + p[2];
        j.due = now + (2 * p[1] + p[2]) * 135 / 100;
        return j;
    }

    public boolean canTurnBack(CargoData.Job j) {
        return !j.turned && (j.step == Step.POSITION || j.step == Step.LOAD || j.step == Step.TRAVEL) && !(j.loads == 0 && j.from.equals(j.to));
    }

    /** The way back takes as long as the way covered; goods are unloaded where they came from and unused money comes back. */
    public Result turnBack(String account, UUID actor, int id) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Job j = data.jobs.get(id);
        if (j == null || !j.account.equals(account)) return Result.no("No such job.");
        if (!canTurnBack(j)) return Result.no("It can only turn back before it has arrived.");
        long now = env.now(), gone = Math.max(0, Math.min(now, j.stepEnd) - j.stepStart);
        int at = j.step.ordinal();
        long part = j.ticks[at] <= 0 ? j.costs[at] : j.costs[at] * gone / j.ticks[at];
        long back = j.step == Step.LOAD ? 0 : gone;
        // escrow holds only the steps not done yet: keep what this step used, and as much again for the way back
        long refund = Math.max(0, j.escrow - part * (j.step == Step.LOAD ? 1 : 2));
        j.escrow = 0;
        j.cost -= refund;
        env.credit(j.account, refund, "Unused trip costs");
        j.turned = true;
        j.doorFee = 0;
        j.pay = 0;
        j.then = "";
        j.carryFee = 0;
        data.taken.remove(j.offer);
        j.ticks[Step.RETURN.ordinal()] = back;
        step(j, Step.RETURN, now, back);
        return Result.ok("Turning back. " + Money.fmt(refund) + " of the costs is refunded.");
    }

    /** A trip that waits at a full warehouse can be sent on to another one. */
    public Result redirect(String account, UUID actor, int id, String place) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Job j = data.jobs.get(id);
        if (j == null || !j.account.equals(account) || j.step != Step.WAIT) return Result.no("Only a waiting trip can be sent on.");
        CargoData.Vehicle v = data.vehicles.get(j.vehicle);
        Carrier by = v == null ? Carrier.of(j.carrier) : null;
        Place p = Places.get(place.equals(CargoData.BAY) && !data.bayList(account).isEmpty() ? bayFor(account, j.turned ? j.from : j.to) : place);
        String here = j.turned ? j.from : j.to;
        Mode mode = v != null ? v.type.mode : by != null ? by.mode : null;
        if (mode == null || p == null || p.id().equals(here) || !usable(account, p.id()) || shut(account, p.id())
                || !(mode == Mode.TRUCK ? p.type() != Place.Type.YARD && sameLand(here, p.id()) : fits(mode, p)))
            return Result.no("That cannot take the goods there.");
        if (p.type() == Place.Type.AIRPORT && !env.airOpen(p.id())) return Result.no("That airport is not open yet.");
        if (v != null && isBay(p.id()) && j.loader == 0) {   // an NPC firm brings its own people
            CargoData.Crew l = freeCrew(account, "loader");
            if (l == null) return Result.no("Needs a loader at the Loading Bay. Hire one at the desk.");
            j.loader = l.id;
        }
        double d = SeaLanes.length(here, p.id());
        long ticks = travelTicks(v != null ? v.type.speed : speed(by), d);
        long cost = v != null ? perMinute(v.type, ticks) + Math.round(v.type.run * d / 2000.0) : carrierPlan(by, here, p.id(), j.aboard.size())[0];
        String why = env.debit(account, actor, cost, "Trip costs to " + p.name());
        if (why != null) return Result.no(why);
        j.cost += cost;
        j.escrow += cost;   // turning back on this leg refunds it like any other
        j.costs[Step.TRAVEL.ordinal()] = cost;
        j.turned = false;
        j.from = here;
        j.to = p.id();
        j.via = ""; j.doorFee = 0;   // a firm trip's last-truck stop is over: the new place is where it ends
        j.ticks[Step.TRAVEL.ordinal()] = ticks;
        j.arrives = env.now() + ticks;
        step(j, Step.TRAVEL, env.now(), ticks);
        return Result.ok("Sent on to " + p.name() + ". Costs " + Money.fmt(cost) + ".");
    }

    // ------------------------------------------------------------------ keep hauling and routes
    public Result hauling(String account, UUID actor, int vehicle, boolean on) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        if (on && !env.on()) return Result.no(OFF);
        CargoData.Vehicle v = mine(account, vehicle);
        if (v == null || v.type.mode != Mode.TRUCK) return Result.no("Keep hauling is for trucks. Ships and planes get a route.");
        v.hauling = on; v.setBy = actor; v.status = "";
        data.setDirty();
        return Result.ok(on ? "Keep hauling is on: it takes the next yard load by itself." : "Keep hauling is off.");
    }

    public Result route(String account, UUID actor, int vehicle, List<String> places, boolean sailEmpty) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, vehicle);
        if (v == null || v.type.mode == Mode.TRUCK) return Result.no("Routes are for ships and planes.");
        if (places.size() < 2 || places.size() > 4) return Result.no("A route has 2 to 4 stops.");
        for (int i = 0; i < places.size(); i++) {
            Place p = Places.get(places.get(i));
            if (p != null && !Places.isClosed(p.id()) && shut(account, p.id())) return Result.no(p.name() + " is closed to you.");
            if (p == null || !fits(v.type.mode, p) || !usable(account, p.id()) || Places.isClosed(p.id())) return Result.no(v.type.mode == Mode.SEA ? "Every stop must be a port." : "Every stop must be an airport.");
            if (p.type() == Place.Type.AIRPORT && !env.airOpen(p.id())) return Result.no(p.name() + " is not open yet.");
            if (places.get(i).equals(places.get((i + 1) % places.size()))) return Result.no("Two stops in a row are the same.");
        }
        v.route.clear(); v.route.addAll(places); v.sailEmpty = sailEmpty; v.setBy = actor; v.status = "";
        data.setDirty();
        return Result.ok("Route set. It runs while you or a company member is online.");
    }

    public Result routeOff(String account, UUID actor, int vehicle) {
        Result r = mayDispatch(account, actor);
        if (r != null) return r;
        CargoData.Vehicle v = mine(account, vehicle);
        if (v == null) return Result.no("No such vehicle.");
        v.route.clear(); v.status = "";
        data.setDirty();
        return Result.ok("Route ended. A trip under way still finishes.");
    }

    private void status(CargoData.Vehicle v, String s) {
        if (v.status.equals(s)) return;
        v.status = s;
        data.setDirty();
    }

    private void automatic(CargoData.Vehicle v) {
        if (!v.hauling && v.route.isEmpty()) return;
        UUID by = v.setBy;
        if (by == null || jobOf(v.id) != null) return;
        // away the trip itself is slowed (slowAway), so it is not held to the shifts as well: that would be the rate twice
        if (!env.anyOnline(v.account) && !(net.indcomplex.manage.AwayCap.slower() ? env.away(v.account) : env.onShift(v.account))) { status(v, "Waiting: a new trip starts when you or a company member is online."); return; }
        if (env.role(v.account, by) < BizData.PARTNER) { status(v, "Waiting: the person who set this up may no longer send it. Set it again."); return; }
        UUID boss = env.person(v.account, by);
        if (used(boss) >= capFor(boss) || waiting(boss) > 0) {
            status(v, "Waiting: your hired crews have earned the " + Money.fmt(capFor(boss)) + " for this hour. It sets out again in a later hour.");
            return;
        }
        String why = cannot(v, false);
        if (why != null) { status(v, why.startsWith("Waiting") ? why : "Waiting: " + why); return; }
        Load best = null;
        String next = null;
        if (v.route.isEmpty()) {
            double bestRate = -1e18;
            for (Load o : board(Mode.TRUCK, v.account)) {
                if (!sameLand(v.place, o.from())) continue;
                Plan p = plan(v, o.from(), o.to(), true, false);
                double rate = (p.pay() - p.cost()) / p.minutes();
                if (rate > bestRate) { bestRate = rate; best = o; }
            }
            if (best == null) { status(v, "Waiting: no yard load on this land mass today; new ones appear " + nextDay() + "."); return; }
        } else {
            int at = v.route.indexOf(v.place);
            String from = at < 0 ? v.route.get(0) : v.place;
            next = at < 0 ? v.route.get(0) : v.route.get((at + 1) % v.route.size());
            if (at >= 0) for (Load o : board(v.type.mode, v.account)) if (o.from().equals(from) && o.to().equals(next)) { best = o; break; }
            if (shut(v.account, next)) { status(v, "Waiting: " + Places.name(next) + " is closed. Set the route again."); return; }
            if (best == null) {
                if (at >= 0 && !v.sailEmpty) { status(v, "Waiting: no cargo from " + Places.name(from) + " to " + Places.name(next) + " today; new loads appear " + nextDay() + "."); return; }
                sailEmpty(v, by, next);
                return;
            }
        }
        Result r = book(v.account, by, v.id, best.id(), false);
        if (!r.ok()) status(v, "Waiting: " + r.message());
    }

    private String nextDay() { return "in " + Math.max(1, (ContractBoard.DAY - env.now() % ContractBoard.DAY) / 1200) + " min"; }

    private void sailEmpty(CargoData.Vehicle v, UUID by, String to) {
        if (to.equals(v.place)) return;
        Plan p = plan(v, to, to, false, false);
        long[] ticks = new long[Step.values().length], costs = new long[Step.values().length];
        ticks[Step.POSITION.ordinal()] = p.ticks()[Step.POSITION.ordinal()];
        costs[Step.POSITION.ordinal()] = p.costs()[Step.POSITION.ordinal()];
        CargoData.Job j = send(v, freeCrew(v.account, v.type.mode.crewRole()), by, v.type.mode == Mode.SEA ? JobKind.SEA : JobKind.AIR, to, to,
                new Plan(ticks, costs, 0, costs[Step.POSITION.ordinal()], 0, p.emptyKm()), "empty");
        String why = pay(j, by);
        if (why != null) { status(v, "Waiting: " + why); return; }
        start(j);
    }

    // ------------------------------------------------------------------ the hourly cap
    public long capFor(UUID boss) {
        long cap = CargoPrices.CAP_BASE;
        int[] counted = new int[VehicleType.values().length];
        for (CargoData.Vehicle v : data.vehicles.values()) if (boss.equals(env.person(v.account, v.setBy == null ? boss : v.setBy)) && env.role(v.account, boss) >= 0
                && counted[v.type.ordinal()]++ < capCount(v.type)) cap += v.type.capAdd;
        return Math.min(CargoPrices.CAP_MAX, cap);
    }

    /** How many of a kind raise the limit: 2 of each truck, 1 of each ship and plane. */
    public static int capCount(VehicleType t) { return t.mode == Mode.TRUCK ? 2 : 1; }

    public long used(UUID boss) { return data.ledger.getOrDefault(boss, Map.of()).getOrDefault(hour(), 0L); }

    /** Pay counted for hours still to come, or not yet settled. */
    public long waiting(UUID boss) {
        long n = 0;
        for (CargoData.Held h : data.held) if (h.boss.equals(boss)) n += h.amount;
        return n;
    }

    private void hold(UUID boss, String account, long hour, long amount, String why) {
        CargoData.Held h = new CargoData.Held();
        h.boss = boss; h.account = account; h.hour = hour; h.amount = amount; h.why = why;
        data.held.add(h);
    }

    /** Count profit into this hour, what is over into the coming ones. Never loses a cent. */
    private void count(UUID boss, String account, long profit, String why) {
        long now = hour();
        Map<Long, Long> m = data.ledger.computeIfAbsent(boss, k -> new HashMap<>());
        m.keySet().removeIf(h -> h < now);
        long cap = capFor(boss);
        for (long h = now; profit > 0; h++) {
            long take = cap <= 0 ? profit : Math.min(profit, cap - m.getOrDefault(h, 0L));
            if (take <= 0) continue;
            m.merge(h, take, Long::sum);
            profit -= take;
            if (h == now) { env.credit(account, take, why); env.earned(account, take); }
            else hold(boss, account, h, take, why);
        }
        data.setDirty();
    }

    private void settle(CargoData.Job j) {
        if (j.paid || j.pay <= 0) return;
        j.paid = true;
        long pay = j.late ? j.pay * 85 / 100 : j.pay;
        String why = "Freight to " + Places.name(j.to);
        long costs = Math.min(pay, j.cost);
        boolean room = env.anyOnline(j.account) || env.fits(j.account, pay);
        env.credit(j.account, costs, why + " (costs back)");
        if (!room || !env.anyOnline(j.account) && !env.away(j.account)) {
            if (pay > costs) hold(j.boss, j.account, -1, pay - costs, why);
            data.setDirty();
            return;
        }
        count(j.boss, j.account, pay - costs, why);
        env.tell(j.account, "Delivered to " + Places.name(j.to) + ": " + Money.fmt(pay) + (j.late ? " (late, 15% less)." : "."));
    }

    private void release() {
        if (data.held.isEmpty()) return;
        long now = hour();
        List<CargoData.Held> due = new ArrayList<>();
        for (CargoData.Held h : data.held) if (h.hour <= now && (env.anyOnline(h.account) || env.away(h.account) && env.fits(h.account, h.amount))) due.add(h);
        for (CargoData.Held h : due) {
            if (!env.anyOnline(h.account) && !env.fits(h.account, h.amount)) continue;   // the one before used the room
            data.held.remove(h);
            if (h.hour < 0) count(h.boss, h.account, h.amount, h.why);
            else { env.credit(h.account, h.amount, h.why); env.earned(h.account, h.amount); data.setDirty(); }
        }
    }

    // ------------------------------------------------------------------ the stepper
    private void step(CargoData.Job j, Step s, long start, long ticks) {
        j.step = s;
        j.stepStart = start;
        j.stepEnd = start + ticks;
        j.status = sentence(j);
        data.setDirty();
    }

    private static String minutes(long ticks) { return Math.max(1, (ticks + 1199) / 1200) + " min"; }

    /** Turned back on the empty leg, it returns to where it stood and not to the place it was to load at. */
    private String turnedTo(CargoData.Job j) {
        CargoData.Vehicle v = data.vehicles.get(j.vehicle);
        return v != null ? v.place : j.from;   // own goods are aboard from the start, so they say nothing about where it is
    }

    public String sentence(CargoData.Job j) {
        String left = minutes(Math.max(0, j.stepEnd - env.now()));
        return switch (j.step) {
            case POSITION -> "Coming empty to " + Places.name(j.from) + ", " + left + " left.";
            case LOAD -> "Loading at " + Places.name(j.from) + ", " + left + " left.";
            case TRAVEL -> "On the way to " + Places.name(j.to) + ", " + left + " left.";
            case UNLOAD -> "Unloading at " + Places.name(j.turned ? j.from : j.to) + ", " + left + " left.";
            case RETURN -> (j.turned ? "Turning back to " + Places.name(turnedTo(j)) : "Coming back empty to " + Places.name(j.home)) + ", " + left + " left.";
            case SETTLE -> "Booking the pay.";
            case WAIT -> "Waiting: the storage at " + Places.name(j.turned ? j.from : j.to) + " is full; make room and it unloads by itself.";
            case DONE -> "Finished.";
        };
    }

    /** True when the goods are all in storage. */
    private boolean unload(CargoData.Job j) {
        String key = storeKey(j.account, j.turned ? j.from : j.to);
        int cap = capacity(j.account, key);
        LivingRoutes.divertIfLost(this, j);
        key = storeKey(j.account, j.turned ? j.from : j.to);
        cap = capacity(j.account, key);
        int load = 0, over = 0;
        for (ItemStack s : j.aboard) load += s.getCount();
        String dest = j.turned ? j.from : j.to;
        net.minecraft.core.BlockPos bay = !CargoData.isBayKey(key) ? null : isBay(dest) ? Places.bayPos(dest)
                : data.bayList(j.account).isEmpty() ? null : Places.bayPos(bayFor(j.account, j.turned ? j.to : j.from));
        for (ItemStack s : j.aboard) {
            ItemStack was = s.copy();
            data.insert(j.account, key, s, cap);
            if (bay != null && s.getCount() < was.getCount()) env.landed(j.account, bay, was, was.getCount() - s.getCount());
        }
        j.aboard.removeIf(ItemStack::isEmpty);
        for (ItemStack s : j.aboard) over += s.getCount();
        if (over > 0 && !j.turned && !j.via.isEmpty() && !storeKey(j.account, j.via).equals(key))
            LivingRoutes.hold(this, j, j.via, Places.name(j.to) + " is full", over / (double) load);
        return j.aboard.isEmpty();
    }

    private void wear(CargoData.Job j) {
        CargoData.Vehicle v = data.vehicles.get(j.vehicle);
        if (v != null) v.condition = Math.max(0, v.condition - 2);
    }

    private void place(CargoData.Job j, String p) {
        CargoData.Vehicle v = data.vehicles.get(j.vehicle);
        if (v != null) v.place = p;
    }

    private void finish(CargoData.Job j) {
        data.jobs.remove(j.id);
        if (env.server != null) net.indcomplex.manage.Crew.tripOver(env.server, j.id, j.paid);
        data.setDirty();
        if (j.escrow > 0 && j.turned) env.credit(j.account, j.escrow, "Unused trip costs");
        j.escrow = 0;
        CargoData.Vehicle v = data.vehicles.get(j.vehicle);
        if (v == null || !v.autoRepair || v.condition >= 100) return;
        long price = (long) (100 - v.condition) * v.type.repair;
        if (env.debit(v.account, j.dispatcher, price, "Repair " + lower(v.type)) == null) v.condition = 100;
    }

    private void used(CargoData.Job j, Step s) { j.escrow = Math.max(0, j.escrow - j.costs[s.ordinal()]); }

    /** The truck has reached the hub: the NPC firm takes the goods on, with the fee the truck job was holding for it. */
    private void handOn(CargoData.Job j, long now) {
        Carrier by = Carrier.of(j.carrier);
        if (by == null || Places.get(j.then) == null) {   // the destination is gone: the goods stay here and the fee comes back
            env.credit(j.account, j.carryFee, "Fee back: " + Places.name(j.then) + " cannot be reached");
            j.escrow = Math.max(0, j.escrow - j.carryFee);
            j.cost -= j.carryFee;
        } else {
            CargoData.Job n = carried(j.account, j.dispatcher, by, j.to, j.then, j.aboard.size(), now);
            n.cost = n.escrow = j.carryFee;
            n.costs[Step.LOAD.ordinal()] = j.carryFee / 4;
            n.costs[Step.TRAVEL.ordinal()] = j.carryFee - j.carryFee / 4;
            n.aboard.addAll(j.aboard);
            j.aboard.clear();
            j.escrow = Math.max(0, j.escrow - j.carryFee);
            j.cost -= j.carryFee;
            start(n);
        }
        j.carryFee = 0;
        j.then = "";
    }

    /**
     * An NPC firm calling at an own port pays its owner a share of the fee the sender paid. Once per job: a waiting job can be
     * sent on again and again, and its cost adds up.
     */
    private void callFee(CargoData.Job j) {
        String owner = Places.ownerOf(j.to);
        if (owner.isEmpty()) owner = Places.ownerOf(j.from);
        if (owner.isEmpty() || j.called) return;
        j.called = true;
        env.credit(owner, j.cost * CargoPrices.CALL_SHARE_PERCENT / 100, "Port call fee at your port");
    }

    /** One move of one job; false when it has to wait for time or room. */
    private boolean advance(CargoData.Job j) {
        long now = env.now();
        if (j.step == Step.WAIT) {
            if (!unload(j)) return false;
            env.tell(j.account, "The goods are in storage at " + Places.name(j.turned ? j.from : j.to) + ".");
            step(j, Step.SETTLE, now, 0);
            return true;
        }
        if (now < j.stepEnd) return false;
        long end = j.stepEnd;
        switch (j.step) {
            case POSITION -> {
                LivingRoutes.vehicleDest(this, j);
                used(j, Step.POSITION);
                wear(j);
                place(j, j.from);
                if (j.loads == 0 && j.from.equals(j.to)) { finish(j); return false; }
                step(j, Step.LOAD, end, j.ticks[Step.LOAD.ordinal()]);
            }
            case LOAD -> {
                used(j, Step.LOAD);
                step(j, Step.TRAVEL, end, j.ticks[Step.TRAVEL.ordinal()]);
                env.tell(j.account, "Left " + Places.name(j.from) + " for " + Places.name(j.to) + ".");
            }
            case TRAVEL -> {
                used(j, Step.TRAVEL);
                wear(j);
                place(j, j.to);
                if (j.kind == JobKind.CARRIED) callFee(j);
                j.arrives = end;
                j.late = j.pay > 0 && end > j.due + j.ticks[Step.UNLOAD.ordinal()];
                step(j, Step.UNLOAD, end, j.ticks[Step.UNLOAD.ordinal()]);
                env.tell(j.account, "Arrived at " + Places.name(j.to) + ".");
            }
            case UNLOAD -> {
                used(j, Step.UNLOAD);
                if (!j.turned && !j.then.isEmpty()) {
                    handOn(j, end);
                    if (j.aboard.isEmpty()) { step(j, Step.SETTLE, end, 0); return true; }
                }
                if (unload(j)) step(j, Step.SETTLE, end, 0);
                else {
                    step(j, Step.WAIT, end, 0);
                    env.tell(j.account, j.status);
                    return false;
                }
            }
            case SETTLE -> {
                settle(j);
                if (!j.turned && !j.home.isEmpty()) step(j, Step.RETURN, end, j.ticks[Step.RETURN.ordinal()]);
                else { finish(j); return false; }
            }
            case RETURN -> {
                // a turned trip: the vehicle never left the place it is recorded at
                if (j.turned) step(j, Step.UNLOAD, end, j.aboard.isEmpty() ? 0 : LOAD_TICKS);
                else {
                    used(j, Step.RETURN);
                    wear(j);
                    place(j, j.home);
                    finish(j);
                    return false;
                }
            }
            default -> { return false; }
        }
        return true;
    }

    /** Once a second. */
    public void tick() {
        if (!env.on()) return;
        closedBusinesses();
        data.taken.values().removeIf(d -> d < day());
        for (CargoData.Job j : new ArrayList<>(data.jobs.values()))
            for (int i = 0; i < 12 && data.jobs.containsKey(j.id) && advance(j); i++) {}
        release();
        for (CargoData.Vehicle v : new ArrayList<>(data.vehicles.values())) automatic(v);
    }

    /** Remember who owns each business with goods here; if one vanished, everything goes to that owner. */
    private void closedBusinesses() {
        Set<String> accounts = new HashSet<>(data.stores.keySet());
        for (CargoData.Vehicle v : data.vehicles.values()) accounts.add(v.account);
        for (CargoData.Crew c : data.crew.values()) accounts.add(c.account);
        for (CargoData.Job j : data.jobs.values()) accounts.add(j.account);
        for (CargoData.Held h : data.held) accounts.add(h.account);
        accounts.addAll(data.berths.keySet());
        accounts.addAll(data.bays.keySet());
        for (String a : accounts) data.adopt(a);
        for (String a : accounts) {
            if (Env.bizId(a).isEmpty()) continue;
            BizData.Biz b = env.biz(a);
            if (b != null) {
                for (var e : b.members.entrySet()) if (e.getValue() == BizData.OWNER) {
                    if (!e.getKey().equals(data.owners.put(a, e.getKey()))) data.setDirty();
                    break;
                }
            } else if (data.owners.containsKey(a)) data.handOver(a, data.owners.get(a));
        }
    }
}
