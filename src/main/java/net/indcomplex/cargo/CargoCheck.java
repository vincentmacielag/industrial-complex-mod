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
import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/**
 * "/indc check cargo": the real engine on a private copy of the saved data, with its own clock and wallet. Nothing in the
 * world, in anybody's money or in the real shipping data is touched, so there is nothing to clean up.
 */
public final class CargoCheck {
    private CargoCheck() {}
    static void init() { Checks.add("cargo", CargoCheck::run); Checks.add("minehaul", CargoCheck::mines); }

    /** Money and members that only exist in the check. */
    static final class Sheet {
        long clock = 1000;
        final Map<UUID, Long> wallet = new HashMap<>();
        final Map<String, BizData.Biz> biz = new HashMap<>();
        final Set<UUID> online = new HashSet<>();
        final List<String> notes = new ArrayList<>();
        final Map<String, Set<String>> mines = new HashMap<>();   // account to mine sites with access
    }

    private static final class Fake extends Env {
        final Sheet s;
        Fake(MinecraftServer server, CargoData data, Sheet s) { super(server, data); this.s = s; }
        @Override public long now() { return s.clock; }
        @Override public boolean online(UUID u) { return s.online.contains(u); }
        @Override public boolean on() { return true; }
        @Override public boolean minesOn() { return true; }
        @Override public List<String> mineSites(String account) { return new ArrayList<>(s.mines.getOrDefault(account, Set.of())); }
        @Override public boolean airOpen(String id) { return true; }
        @Override public VehicleType dockShip(String dock) { return dock.equals("checkdock") ? VehicleType.COASTER : null; }
        @Override public String launchDock(String account, UUID actor, String dock) { return null; }
        @Override public BizData.Biz biz(String account) { return s.biz.get(bizId(account)); }
        @Override public long balance(String account) {
            if (!bizId(account).isEmpty()) return biz(account) == null ? 0 : biz(account).balance;
            return s.wallet.getOrDefault(UUID.fromString(account), 0L);
        }
        @Override protected String spend(BizData.Biz b, UUID actor, long amount, String why) {
            if (b.balance < amount) return "not enough";
            b.balance -= amount;
            return null;
        }
        @Override protected String take(UUID u, long amount, String why) {
            if (s.wallet.getOrDefault(u, 0L) < amount) return "not enough";
            s.wallet.merge(u, -amount, Long::sum);
            return null;
        }
        @Override protected void income(BizData.Biz b, long amount, String why) { b.balance += amount; }
        @Override protected void pay(UUID u, long amount, String why) { s.wallet.merge(u, amount, Long::sum); }
        @Override public void tell(String account, String msg) {}
        @Override public void note(String account, String msg) { s.notes.add(account + " " + msg); }
    }

    static final class World {
        final MinecraftServer server;
        final Sheet s = new Sheet();
        CargoData data = new CargoData();
        CargoEngine g;
        final UUID boss = new UUID(11, 22);
        final String me = boss.toString();
        /** every trip seen since the last mark(), to add up pay and costs */
        final Map<CargoData.Job, Boolean> seen = new IdentityHashMap<>();
        long money;

        World(MinecraftServer server) {
            this.server = server;
            s.online.add(boss);
            s.wallet.put(boss, 50_000_000L);
            g = new CargoEngine(data, new Fake(server, data, s), new Random(7));
        }

        void mark() { seen.clear(); money = s.wallet.get(boss); }
        void note() { for (CargoData.Job j : data.jobs.values()) seen.put(j, true); }
        /** what the trips since mark() should have changed the wallet by */
        long expected() {
            long n = 0;
            for (CargoData.Job j : seen.keySet()) n += (j.late ? j.pay * 85 / 100 : j.pay) - j.cost;
            return n;
        }
        long changed() { return s.wallet.get(boss) - money; }
        boolean capKept = true;

        void step(long ticks) {
            note();
            s.clock += ticks;
            g.tick();
            note();
            for (long used : data.ledger.getOrDefault(boss, Map.of()).values()) if (used > g.capFor(boss)) capKept = false;
        }

        /** Until every trip that can end has ended and all held pay is out. */
        void settle() {
            for (int i = 0; i < 3000; i++) {
                step(400);
                if (data.held.isEmpty() && data.jobs.values().stream().allMatch(j -> j.step == Step.WAIT)) return;
            }
        }

        void reload() {
            CompoundTag t = data.save(new CompoundTag(), server.registryAccess());
            data = CargoData.load(t, server.registryAccess());
            g = new CargoEngine(data, new Fake(server, data, s), new Random(8));
            seen.clear();   // the records are new objects; the caller reads them again
            note();
        }

        int items(Item item) {
            int n = 0;
            for (var a : data.stores.values()) for (var l : a.values()) for (ItemStack x : l) if (x.is(item)) n += x.getCount();
            for (CargoData.Job j : data.jobs.values()) for (ItemStack x : j.aboard) if (x.is(item)) n += x.getCount();
            return n;
        }

        CargoData.Vehicle vehicle(VehicleType t) {
            for (CargoData.Vehicle v : data.vehicles.values()) if (v.type == t && v.account.equals(me)) return v;
            return null;
        }
    }

    private static ItemStack item(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))); }

    private static void run(Checks.Report r) {
        World w = new World(r.server);
        Place home = Places.get("port:valemont");
        if (!r.check("the home port is on the map", home != null)) { r.done(); return; }
        BlockPos bayPos = new BlockPos(home.x(), 70, home.z());
        w.data.bays.computeIfAbsent(w.me, k -> new HashSet<>()).add(bayPos.asLong());
        String bay = Places.bayId(bayPos);
        CargoEngine g = w.g;
        for (String role : new String[]{"driver", "driver", "driver", "loader", "loader", "captain", "captain", "pilot", "pilot"})
            g.hire(w.me, w.boss, role);
        boolean bought = true;
        for (String t : new String[]{"semi", "freighter", "coaster", "turboprop", "jet"}) bought &= g.buy(w.me, w.boss, t, home.x(), home.z()).ok();
        ItemStack truck = item("indcomplex:car_box_truck");
        long before = w.s.wallet.get(w.boss);
        Result reg = g.register(w.me, w.boss, truck, home.x(), home.z());
        r.check("handing in a box truck takes one item and only the fit-out price",
                reg.ok() && truck.isEmpty() && before - w.s.wallet.get(w.boss) == CargoPrices.BOX_TRUCK.fitOut(), reg.message());
        r.check("every vehicle can be bought", bought && w.data.vehicles.size() == 6, w.data.vehicles.size());
        for (CargoData.Vehicle v : w.data.vehicles.values()) v.autoRepair = false;   // repairs would be a second kind of bill in the sums below
        VehicleType box = VehicleType.BOX_TRUCK;

        // ---- loss and doubling first
        ItemStack iron = new ItemStack(Items.IRON_INGOT, 64);
        for (int i = 0; i < 30; i++) g.put(w.me, w.boss, CargoData.BAY, iron.copy());
        int all = w.items(Items.IRON_INGOT);
        r.check("goods go into the Loading Bay", all == 30 * 64, all);

        w.mark();
        Result a = g.bring(w.me, w.boss, w.vehicle(box).id, "port:valemont", false);
        w.settle();
        r.check("bay to port by truck: every item arrives, none doubled", a.ok() && w.items(Items.IRON_INGOT) == all && w.data.used(w.me, "port:valemont") == 30,
                a.message() + " " + w.items(Items.IRON_INGOT));
        r.check("that trip cost exactly its trip costs", w.changed() == w.expected(), w.changed() + " / " + w.expected());

        w.mark();
        Result t = g.transfer(w.me, w.boss, w.vehicle(VehicleType.FREIGHTER).id, "port:valemont", "port:verdant");
        w.step(600);
        w.reload();
        g = w.g;
        r.check("save and reload in the middle of a trip keeps the goods and the trip", t.ok() && w.items(Items.IRON_INGOT) == all && w.data.jobs.size() == 1, t.message());
        w.settle();
        r.check("own ship to a port abroad: every item arrives after the reload", w.data.used(w.me, "port:verdant") == 30 && w.items(Items.IRON_INGOT) == all,
                w.data.used(w.me, "port:verdant"));

        w.mark();
        Result line = g.ship(w.me, w.boss, "port:verdant", "port:brinehold", "line", 0);
        w.settle();
        r.check("NPC shipping line: every item arrives, fee paid once", line.ok() && w.data.used(w.me, "port:brinehold") == 30 && w.items(Items.IRON_INGOT) == all
                && w.changed() == w.expected(), line.message() + " " + w.changed() + "/" + w.expected());

        // back into the bay, then on by air with the NPC firm and with an own plane
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < 30; i++) g.take(w.me, w.boss, "port:brinehold", i, out);
        for (ItemStack x : out) g.put(w.me, w.boss, CargoData.BAY, x);
        w.mark();
        Result air = g.ship(w.me, w.boss, "bay", "air:ostrand_intl", "airfirm", w.vehicle(box).id);
        w.settle();
        r.check("truck to the air firm and on abroad: every item arrives, money adds up", air.ok() && w.data.used(w.me, "air:ostrand_intl") == 30
                && w.items(Items.IRON_INGOT) == all && w.changed() == w.expected(), air.message() + " " + w.data.used(w.me, "air:ostrand_intl") + " " + w.changed() + "/" + w.expected());
        w.mark();
        CargoData.Vehicle plane = w.vehicle(VehicleType.TURBOPROP);
        Result fly = g.transfer(w.me, w.boss, plane.id, "air:ostrand_intl", "air:kaldera_intl");
        w.settle();
        r.check("own plane between airports: every item arrives", fly.ok() && w.data.used(w.me, "air:kaldera_intl") == 30 && w.items(Items.IRON_INGOT) == all, fly.message());

        // ---- full warehouse
        for (int i = 0; i < 30; i++) g.put(w.me, w.boss, CargoData.BAY, iron.copy());
        all = w.items(Items.IRON_INGOT);
        for (int i = 0; i < CargoEngine.RENTED_STACKS; i++) g.put(w.me, w.boss, "port:saltmarsh", new ItemStack(Items.COBBLESTONE, 64));
        for (int i = 0; i < CargoEngine.RENTED_STACKS; i++) g.put(w.me, w.boss, "port:valemont", new ItemStack(Items.COBBLESTONE, 64));
        int stone = w.items(Items.COBBLESTONE);
        Result full = g.bring(w.me, w.boss, w.vehicle(box).id, "port:valemont", false);
        w.settle();
        CargoData.Job waiting = w.data.jobs.values().stream().findFirst().orElse(null);
        r.check("a full warehouse makes the trip wait with its goods", full.ok() && waiting != null && waiting.step == Step.WAIT
                && w.items(Items.IRON_INGOT) == all && w.items(Items.COBBLESTONE) == stone, full.message());
        w.reload();
        g = w.g;
        List<ItemStack> freed = new ArrayList<>();
        for (int i = 0; i < CargoEngine.RENTED_STACKS; i++) g.take(w.me, w.boss, "port:valemont", i, freed);
        w.settle();
        r.check("once there is room it unloads by itself, every item counted", w.data.jobs.isEmpty() && w.items(Items.IRON_INGOT) == all, w.items(Items.IRON_INGOT));

        // ---- turn back
        for (int i = 0; i < 5; i++) g.put(w.me, w.boss, CargoData.BAY, new ItemStack(Items.GOLD_INGOT, 64));
        w.mark();
        Result go = g.bring(w.me, w.boss, w.vehicle(box).id, "port:valemont", false);
        CargoData.Job back = g.jobOf(w.vehicle(box).id);
        w.step(600);
        Result turn = back == null ? Result.no("not sent") : g.turnBack(w.me, w.boss, back.id);
        if (back != null) {   // turned back before it had fetched its goods: the text names the place it stands at
            CargoData.Vehicle tv = w.vehicle(box);
            String stood = tv.place;
            Step was = back.step;
            tv.place = "port:valemont"; back.step = Step.RETURN;
            String say = g.sentence(back);
            tv.place = stood; back.step = was;
            r.check("turn back: the text names where the vehicle really goes", !back.aboard.isEmpty() && say.startsWith("Turning back to " + Places.name("port:valemont")), say);
        }
        w.settle();
        r.check("turn back: the goods are in the bay again, unused costs refunded", go.ok() && turn.ok() && w.items(Items.GOLD_INGOT) == 320
                && w.data.used(w.me, CargoData.BAY) >= 5 && w.changed() == w.expected() && w.changed() <= 0,
                turn.message() + " " + w.changed() + "/" + w.expected());

        // ---- company cargo of each kind, the limit and the crew
        w.mark();
        boolean booked = true;
        int[] kinds = new int[3];
        VehicleType[] each = {VehicleType.SEMI, VehicleType.COASTER, VehicleType.JET, VehicleType.FREIGHTER, VehicleType.TURBOPROP, box};
        for (int round = 0; round < 3; round++) {
            for (VehicleType vt : each) {
                CargoData.Vehicle v = w.vehicle(vt);
                var offers = DeskServer.offers(g, v, 5);
                if (offers.isEmpty()) { booked = false; continue; }
                Result b = g.book(w.me, w.boss, v.id, offers.get(0).id(), false);
                if (b.ok()) kinds[vt.mode.ordinal()]++;
                else if (!b.message().startsWith("Needs a")) booked = false;
            }
            w.settle();
        }
        r.check("company cargo runs by truck, ship and plane", booked && kinds[0] > 0 && kinds[1] > 0 && kinds[2] > 0, Arrays.toString(kinds));
        r.check("all of it is paid, not one dollar more or less", w.data.held.isEmpty() && w.changed() == w.expected(), w.changed() + " / " + w.expected());
        r.check("no hour ever counted more than the limit", w.capKept, g.capFor(w.boss));

        // ---- nobody online, and a driver on a trip
        CargoData.Vehicle semi = w.vehicle(VehicleType.SEMI);
        var offers = DeskServer.offers(g, semi, 1);
        w.mark();
        Result b = offers.isEmpty() ? Result.no("no offer") : g.book(w.me, w.boss, semi.id, offers.get(0).id(), false);
        CargoData.Job on = g.jobOf(semi.id);
        r.check("a driver on a trip cannot be let go", on != null && !g.fire(w.me, w.boss, on.crew).ok(), b.message());
        w.s.online.clear();
        for (int i = 0; i < 200; i++) w.step(400);
        long offline = w.changed();
        r.check("the trip ends with nobody online and only the costs come back", w.data.jobs.isEmpty() && on != null && offline <= 0, offline);
        w.s.online.add(w.boss);
        w.settle();
        w.step(CargoEngine.HOUR);
        r.check("the profit is paid when somebody is online again", w.changed() == w.expected(), w.changed() + " / " + w.expected());

        // ---- keep hauling
        w.mark();
        g.hauling(w.me, w.boss, semi.id, true);
        for (int i = 0; i < 400; i++) w.step(200);
        int trips = w.seen.size();
        g.hauling(w.me, w.boss, semi.id, false);
        w.settle();
        r.check("keep hauling takes load after load by itself", trips >= 2, trips + " trips, " + semi.status);

        // ---- closed company
        UUID other = new UUID(33, 44);
        BizData.Biz firm = new BizData.Biz();
        firm.id = "checkfirm"; firm.name = "Check Firm";
        firm.members.put(other, BizData.OWNER);
        firm.balance = 1_000_000;
        w.s.biz.put(firm.id, firm);
        w.s.online.add(other);
        w.s.wallet.put(other, 0L);
        String acc = "biz:checkfirm";
        w.data.bays.computeIfAbsent(acc, k -> new HashSet<>()).add(bayPos.above().asLong());
        g.hire(acc, other, "driver");
        g.hire(acc, other, "loader");
        g.buy(acc, other, "semi", home.x(), home.z());
        g.put(acc, other, CargoData.BAY, new ItemStack(Items.DIAMOND, 40));
        CargoData.Vehicle firmTruck = w.data.vehicles.values().stream().filter(v -> v.account.equals(acc)).findFirst().orElse(null);
        Result fb = firmTruck == null ? Result.no("no truck") : g.bring(acc, other, firmTruck.id, "port:valemont", false);
        w.step(100);
        w.s.biz.remove(firm.id);
        w.settle();
        r.check("a closed company hands goods, truck and crew to its owner", fb.ok() && firmTruck != null && firmTruck.account.equals(other.toString())
                && w.items(Items.DIAMOND) == 40 && w.data.stores.get(acc) == null, fb.message() + " " + w.items(Items.DIAMOND));

        BizData.Biz late = new BizData.Biz();
        late.id = "checklate"; late.name = "Check Late";
        late.members.put(other, BizData.OWNER);
        late.balance = 1_000_000;
        w.s.biz.put(late.id, late);
        String lateAcc = "biz:checklate";
        Result dk = g.fromDock(lateAcc, other, "checkdock");
        w.s.biz.remove(late.id);
        w.step(100);
        CargoData.Vehicle ship = g.launched(lateAcc, VehicleType.COASTER, home.x(), home.z(), ItemStack.EMPTY);
        r.check("a ship launched after its company closed goes to the owner", dk.ok() && ship.account.equals(other.toString()), dk.message() + " " + ship.account);

        // ---- buy and hand in can never make money
        long m0 = w.s.wallet.get(w.boss);
        g.buy(w.me, w.boss, "semi", home.x(), home.z());
        CargoData.Vehicle extra = null;
        for (CargoData.Vehicle v : w.data.vehicles.values()) if (v.type == VehicleType.SEMI && v.account.equals(w.me)) extra = v;
        List<ItemStack> got = new ArrayList<>();
        Result sold = g.withdraw(w.me, w.boss, extra.id, got);
        r.check("buying and selling loses money and gives no item", sold.ok() && got.isEmpty() && w.s.wallet.get(w.boss) < m0, sold.message());
        long m1 = w.s.wallet.get(w.boss);
        ItemStack jet = item("indcomplex:airliner");
        g.register(w.me, w.boss, jet, home.x(), home.z());
        long first = m1 - w.s.wallet.get(w.boss);
        CargoData.Vehicle mine = null;
        for (CargoData.Vehicle v : w.data.vehicles.values()) if (v.type == VehicleType.JET && !v.item.isEmpty()) mine = v;
        List<ItemStack> ret = new ArrayList<>();
        if (mine != null) g.withdraw(w.me, w.boss, mine.id, ret);
        long m2 = w.s.wallet.get(w.boss);
        int count = ret.size() == 1 ? ret.get(0).getCount() : 0;
        ItemStack again = ret.isEmpty() ? ItemStack.EMPTY : ret.get(0);
        boolean re = g.register(w.me, w.boss, again, home.x(), home.z()).ok();
        r.check("an own plane comes back as one item, the conversion is paid once", first == CargoPrices.JET.fitOut() && count == 1 && m2 == w.s.wallet.get(w.boss) && re,
                first + " " + count + " " + (m2 - w.s.wallet.get(w.boss)));

        String wrong = "";
        for (Place y : Places.of(Place.Type.YARD)) {
            World n = new World(r.server);
            n.g.buy(n.me, n.boss, "semi", y.x(), y.z());
            CargoData.Vehicle nv = n.vehicle(VehicleType.SEMI);
            if (nv == null || Places.get(nv.place).landmass() != y.landmass()) wrong += y.id() + " ";
        }
        r.check("a truck bought without a Loading Bay stands on the same land mass", wrong.isEmpty(), wrong);

        World many = new World(r.server);
        for (int i = 0; i < 3; i++) { many.g.buy(many.me, many.boss, "semi", home.x(), home.z()); many.g.buy(many.me, many.boss, "coaster", home.x(), home.z()); }
        long limit = CargoPrices.CAP_BASE + 2 * CargoPrices.SEMI.capAdd() + CargoPrices.COASTER.capAdd();
        r.check("only 2 of each truck and 1 of each ship raise the hourly limit", many.g.capFor(many.boss) == limit, many.g.capFor(many.boss) + " / " + limit);

        portCalls(r, home);

        r.check("31 ports, 33 airports and 70 yards are on the map", Places.of(Place.Type.PORT).size() >= 31 && Places.of(Place.Type.AIRPORT).size() == 33
                && Places.of(Place.Type.YARD).size() == 70,
                Places.of(Place.Type.PORT).size() + " " + Places.of(Place.Type.AIRPORT).size() + " " + Places.of(Place.Type.YARD).size());
        List<Place> ports = Places.of(Place.Type.PORT);
        StringBuilder none = new StringBuilder();
        for (Place p : ports) for (Place q : ports)
            if (p != q && p.id().compareTo(q.id()) < 0 && Places.ownerOf(p.id()).isEmpty() && Places.ownerOf(q.id()).isEmpty() && !SeaLanes.has(p.id(), q.id()))
                none.append(p.id()).append('-').append(q.id()).append(' ');
        r.check("a sea lane joins every pair of country ports", none.length() == 0, none);
        r.check("Dispatch Desk and Loading Bay are sold with a price",
                net.indcomplex.economy.Prices.priced("indcomplex:dispatch_desk") && net.indcomplex.economy.Prices.priced("indcomplex:loading_bay"));
        net.indcomplex.cargo.show.ShowCheck.run(r);
        PlaneShowCheck.run(r);
        net.indcomplex.cargo.port.PortCheck.run(r);   // ends the report
    }

    public static String mineHaul(net.minecraft.server.MinecraftServer server, String siteId) {
        String mine = net.indcomplex.mining.OreApi.key(siteId);
        Place m = Places.get(mine);
        if (m == null) return "the warehouse is not a place for trucks";
        String last = "no port or airport on its land";
        for (Place p : Places.all().values()) {
            if (p.landmass() != m.landmass() || p.type() != Place.Type.PORT && p.type() != Place.Type.AIRPORT) continue;
            World w = new World(server);
            w.s.mines.computeIfAbsent(w.me, k -> new HashSet<>()).add(siteId);
            w.data.berths.computeIfAbsent(w.me, k -> new HashSet<>()).add(p.id());
            w.data.insert(w.me, mine, new ItemStack(Items.RAW_IRON, 64), 270);
            Result res = w.g.ship(w.me, w.boss, mine, p.id(), "haulier", 0);
            if (res.ok()) return null;
            last = res.message();
        }
        return last;
    }

    private static void mines(Checks.Report r) {
        net.indcomplex.mining.MineSites.Site site = null;
        Place port = null;
        for (var s : net.indcomplex.mining.MineSites.all()) {
            Place m = Places.get(net.indcomplex.mining.OreApi.key(s.id));
            for (Place p : Places.of(Place.Type.PORT)) if (port == null && m != null && p.landmass() == m.landmass()) { port = p; site = s; }
        }
        if (!r.check("a mine shares its land with a port", site != null)) { r.done(); return; }
        String mine = net.indcomplex.mining.OreApi.key(site.id);
        World w = new World(r.server);
        BlockPos bayPos = new BlockPos(port.x(), 70, port.z());
        w.data.bays.computeIfAbsent(w.me, k -> new HashSet<>()).add(bayPos.asLong());
        CargoEngine g = w.g;
        g.hire(w.me, w.boss, "driver");
        g.hire(w.me, w.boss, "loader");
        g.buy(w.me, w.boss, "semi", port.x(), port.z());
        CargoData.Vehicle truck = w.vehicle(VehicleType.SEMI);
        r.check("a mine section holds what the site says", g.capacity(w.me, mine) == net.indcomplex.mining.OreApi.capacity(mine), g.capacity(w.me, mine));
        for (int i = 0; i < 150; i++) w.data.insert(w.me, mine, new ItemStack(Items.RAW_IRON, 64), g.capacity(w.me, mine));
        int all = w.items(Items.RAW_IRON);
        Result no = g.ship(w.me, w.boss, mine, port.id(), "haulier", 0);
        r.check("without site access nothing is fetched", !no.ok() && w.items(Items.RAW_IRON) == all && w.data.jobs.isEmpty(), no.message());
        w.s.mines.computeIfAbsent(w.me, k -> new HashSet<>()).add(site.id);
        w.data.berths.computeIfAbsent(w.me, k -> new HashSet<>()).add(port.id());
        w.mark();
        Result haul = g.ship(w.me, w.boss, mine, port.id(), "haulier", 0);
        w.step(300);
        w.reload();
        g = w.g;
        w.settle();
        r.check("haulage firm to the port: one 18-wheeler load arrives, fee paid once", haul.ok() && w.data.used(w.me, port.id()) == VehicleType.SEMI.stacks
                && w.items(Items.RAW_IRON) == all && w.changed() == w.expected(), haul.message() + " " + w.data.used(w.me, port.id()) + " " + w.changed() + "/" + w.expected());
        w.vehicle(VehicleType.SEMI).autoRepair = false;   // wear is repaired on the spot, on top of the trip costs
        w.mark();
        Result own = g.fromMine(w.me, w.boss, w.vehicle(VehicleType.SEMI).id, mine, CargoData.BAY);
        w.settle();
        r.check("own truck from the mine to the Loading Bay", own.ok() && w.data.used(w.me, CargoData.BAY) == 150 - VehicleType.SEMI.stacks
                && w.items(Items.RAW_IRON) == all && w.changed() == w.expected(), own.message() + " " + w.data.used(w.me, CargoData.BAY) + " money " + w.changed() + "/" + w.expected() + " ore " + w.items(Items.RAW_IRON) + "/" + all);
        BayStore bay = new BayStore(w.data, w.me, Places.bayId(bayPos));
        int before = w.items(Items.RAW_IRON);
        ItemStack out = bay.extractItem(0, 16, false), sim = bay.extractItem(0, 16, true);
        ItemStack rest = bay.insertItem(0, out.copy(), false);
        r.check("a worker takes from the Loading Bay and puts back: the same goods", out.getCount() == 16 && sim.getCount() == 16 && rest.isEmpty()
                && w.items(Items.RAW_IRON) == before, out.getCount() + " " + rest.getCount() + " " + w.items(Items.RAW_IRON));
        islands(r, w, bayPos);
        // the truck's way on the road, on a made-up straight road 200 blocks long
        net.indcomplex.traffic.RoadNet roads = new net.indcomplex.traffic.RoadNet();
        roads.add(net.indcomplex.traffic.RoadNet.TEST, "", "check", 3f, new ArrayList<>(List.of(new double[]{0, 70, 0, 0}, new double[]{200, 70, 0, 0})));
        var mid = net.indcomplex.cargo.show.TruckPath.build(roads, 100, 4, null, 8);
        r.check("truck way: appears 32 blocks before the stop and leaves 32 past it", mid != null && mid.in().get(0).getX() <= 69
                && mid.out().get(mid.out().size() - 1).getX() >= 131 && !mid.outBack(), mid);
        var end = net.indcomplex.cargo.show.TruckPath.build(roads, 199, 3, null, 8);
        r.check("truck way: at the end of a road it leaves the way it came", end != null && end.outBack(), end);
        var dock = net.indcomplex.cargo.show.TruckPath.build(roads, 100, 20, new BlockPos(100, 70, 20), 8);
        r.check("truck way: backs up to a Loading Bay off the road and stops short of it", dock != null && dock.rev() > 0
                && dock.in().get(dock.in().size() - 1).getZ() >= 11 && dock.in().get(dock.in().size() - 1).getZ() <= 15 && dock.out().get(0).equals(dock.in().get(dock.in().size() - 1)), dock);
        r.check("truck way: no road, no way", net.indcomplex.cargo.show.TruckPath.build(roads, 100, 500, null, 8) == null);
        r.done();
    }

    /** Loading Bay stores are per island; a shared store of an old save moves to the first bay's island, whole. */
    private static void islands(Checks.Report r, World w, BlockPos here) {
        Place home = Places.bay(here);
        BlockPos near = here.offset(3, 0, 0), far = null;
        for (Place p : Places.of(Place.Type.PORT)) if (p.landmass() != home.landmass()) { far = new BlockPos(p.x(), 70, p.z()); break; }
        if (!r.check("a second island for a Loading Bay", far != null && Places.bay(far).landmass() != home.landmass())) return;
        CargoData d = new CargoData();
        String a = "islandcheck", one = Places.bayId(here), two = Places.bayId(far);
        d.stores.computeIfAbsent(a, k -> new java.util.LinkedHashMap<>()).put(CargoData.BAY, new ArrayList<>(List.of(new ItemStack(Items.DIAMOND, 30))));
        d.adopt(a);
        r.check("old shared bay goods wait while there is no bay", d.used(a, CargoData.BAY) == 1 && d.stores.get(a).containsKey(CargoData.BAY));
        d.bays.put(a, new HashSet<>(Set.of(here.asLong())));
        int moved = d.store(a, one).stream().mapToInt(ItemStack::getCount).sum();
        r.check("old shared bay goods go to the first bay's island, once", moved == 30 && !d.stores.get(a).containsKey(CargoData.BAY) && d.stores.get(a).size() == 1, moved);
        d.bays.get(a).add(near.asLong());
        d.bays.get(a).add(far.asLong());
        r.check("bays on one island share the goods", d.used(a, Places.bayId(near)) == 1 && d.key(a, one).equals(d.key(a, Places.bayId(near))));
        r.check("a bay across the sea has its own store", d.used(a, two) == 0 && new BayStore(d, a, two).getStackInSlot(0).isEmpty()
                && new BayStore(d, a, one).getStackInSlot(0).getCount() == 30, d.key(a, two));
        d.insert(a, two, new ItemStack(Items.EMERALD, 5), CargoEngine.BAY_STACKS);
        CargoData back = CargoData.load(d.save(new net.minecraft.nbt.CompoundTag(), w.server.registryAccess()), w.server.registryAccess());
        r.check("island stores are the same after a restart", back.used(a, one) == 1 && back.used(a, two) == 1
                && back.store(a, one).get(0).getCount() == 30 && back.store(a, two).get(0).getCount() == 5);
    }

    /** Waiting goods sent on to and from an own port again and again: the port call fee is paid once. */
    private static void portCalls(Checks.Report r, Place home) {
        World w = new World(r.server);
        Place mine = new Place("port:callcheck", Place.Type.PORT, "check port", home.nation(), home.x() + 3000, home.z(), home.landmass(), "");
        Places.register(mine, w.me);
        try {
            CargoEngine g = w.g;
            g.put(w.me, w.boss, "port:valemont", new ItemStack(Items.IRON_INGOT, 64));
            for (int i = 0; i < CargoEngine.RENTED_STACKS; i++) g.put(w.me, w.boss, "port:verdant", new ItemStack(Items.COBBLESTONE, 64));
            for (int i = 0; i < CargoEngine.OWN_STACKS; i++) g.put(w.me, w.boss, mine.id(), new ItemStack(Items.COBBLESTONE, 64));
            w.mark();
            Result sent = g.ship(w.me, w.boss, "port:valemont", mine.id(), "line", 0);
            CargoData.Job j = w.data.jobs.values().stream().findFirst().orElse(null);
            long share = j == null ? 0 : j.cost * CargoPrices.CALL_SHARE_PERCENT / 100;
            w.settle();
            boolean moved = j != null;
            for (String to : new String[]{"port:verdant", mine.id(), "port:verdant", mine.id()}) {
                moved &= g.redirect(w.me, w.boss, j == null ? 0 : j.id, to).ok();
                w.settle();
            }
            r.check("sending waiting goods on again pays the port call fee only once", sent.ok() && moved && w.changed() == share - j.cost
                    && w.items(Items.IRON_INGOT) == 64, sent.message() + " " + w.changed() + " / " + (j == null ? 0 : share - j.cost));
            // a firm trip that waited on the way to a last truck: once sent on, the old stop is forgotten
            for (int i = 0; i < CargoEngine.RENTED_STACKS; i++) g.put(w.me, w.boss, "port:saltmarsh", new ItemStack(Items.COBBLESTONE, 64));
            g.put(w.me, w.boss, "port:valemont", new ItemStack(Items.GOLD_INGOT, 64));
            boolean off = g.ship(w.me, w.boss, "port:valemont", "port:verdant", "line", 0).ok();
            CargoData.Job k = w.data.jobs.values().stream().filter(x -> x.to.equals("port:verdant") && x != j).reduce((x, y) -> y).orElse(null);
            w.settle();
            if (k != null) { k.via = "port:valemont"; k.doorFee = 500; }
            boolean on = k != null && g.redirect(w.me, w.boss, k.id, "port:saltmarsh").ok();
            w.settle();
            r.check("goods sent on wait at the new full store, not back at the old port", off && on && k.via.isEmpty() && k.step == Step.WAIT
                    && k.to.equals("port:saltmarsh") && k.aboard.stream().mapToInt(ItemStack::getCount).sum() == 64,
                    off + " " + on + (k == null ? " no job" : " " + k.to + " " + k.step + " via " + k.via));
        } finally {
            Places.unregister(mine.id());
        }
    }
}
