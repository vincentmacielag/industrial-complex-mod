/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import com.mojang.authlib.GameProfile;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.datacenter.DataCenter;
import net.indcomplex.datacenter.DcBE;
import net.indcomplex.datacenter.DcData;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.metals.Furnaces;
import net.indcomplex.metals.Metals;
import net.indcomplex.metals.SmelterBlockEntity;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.power.Gen;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.Power;
import net.indcomplex.power.PowerBiz;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.shipyard.ShipTypes;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.UUID;

/** "/indc check parity2": metals are always for sale and never at a profit; ingot mill, power station, data center, dock and mine from a new owner's first page to money. */
final class Parity2Check {
    private Parity2Check() {}

    private static final int R = 14;

    static void register() {
        Checks.add("parity2", r -> {
            if (!PlantDesk.on() || !Ingots.on() || !PowerBiz.on()) { r.check("switched off on this server, not run", true); r.done(); return; }
            ServerLevel ow = r.server.overworld();
            BlockPos s = ow.getSharedSpawnPos(), o = new BlockPos(s.getX() - 2600, 200, s.getZ() - 2000);
            force(ow, o, true);
            r.after(100, () -> {
                try { run(r, ow, o); }
                finally { force(ow, o, false); r.done(); }
            });
        });
    }

    private static void force(ServerLevel ow, BlockPos o, boolean on) {
        for (int x = (o.getX() - 24) >> 4; x <= (o.getX() + 24) >> 4; x++) for (int z = (o.getZ() - 24) >> 4; z <= (o.getZ() + 24) >> 4; z++) ow.setChunkForced(x, z, on);
    }

    private static void money(ServerPlayer p, long to) {
        long now = Bank.balance(p);
        if (now > to) Bank.charge(p, now - to, "check"); else if (now < to) Bank.deposit(p, to - now, "check");
    }

    private static CompoundTag tag(String k, String v) { CompoundTag t = new CompoundTag(); t.putString(k, v); return t; }

    private static int count(Container c, Item i) { int n = 0; for (int k = 0; k < c.getContainerSize(); k++) if (c.getItem(k).is(i)) n += c.getItem(k).getCount(); return n; }

    /** First line of a page, as the player reads it: title, then its buttons. */
    private static String first(ServerPlayer p, String key) {
        CompoundTag t = Places.state(p, Places.find(p, key), "JOBS", "", true).getList("rows", Tag.TAG_COMPOUND).getCompound(0);
        StringBuilder b = new StringBuilder(t.getString("t"));
        for (Tag a : t.getList("x", Tag.TAG_COMPOUND)) b.append(" [").append(((CompoundTag) a).getString("label")).append(']');
        return b.toString();
    }

    private static Action find(ServerPlayer p, Line line, String acc, Line.Page page, String id, String label) {
        for (Row x : line.rows(p, acc, page)) for (Action a : x.actions()) if (a.id().equals(id) && a.label().startsWith(label)) return a;
        return null;
    }

    private static Line line(String id) { return Lines.all().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(); }

    private static void metals(Checks.Report r, ServerPlayer p) {
        long day = Bank.day(r.server);
        StringBuilder bad = new StringBuilder(), none = new StringBuilder();
        List<Item> all = BuiltInRegistries.ITEM.stream().filter(i -> Supplies.wholesale(Prices.idOf(i), day) > 0).toList();
        for (Item i : all) {
            String id = Prices.idOf(i);
            for (long d = day; d < day + 60; d++) {
                double w = Supplies.wholesale(id, d);
                if (w <= Prices.topAny(id, d) * 1.1) bad.append(' ').append(id).append(" day ").append(d);
            }
            Supplies.Quote q = Supplies.quote(p, p.getUUID(), i, 16);
            if (q == null || q.price() < 1) none.append(' ').append(id);
        }
        r.check("the wholesaler has the base metals", all.size() >= 12, all.size());
        r.check("over 60 days nobody pays more for one than it costs there", bad.isEmpty(), bad);
        r.check("a new owner can buy every one of them today", none.isEmpty(), none);
        r.check("a finished part still comes only from shops or machines", Supplies.wholesale("indcomplex:bracket", day) == 0 && Supplies.wholesale("minecraft:diamond", day) == 0);
    }

    private static ShipCrateBE crate(ServerLevel ow, BlockPos at, ServerPlayer p) {
        var block = BuiltInRegistries.BLOCK.stream().filter(b -> b instanceof net.minecraft.world.level.block.EntityBlock e && e.newBlockEntity(at, b.defaultBlockState()) instanceof ShipCrateBE).findFirst().orElseThrow();
        ow.setBlock(at, block.defaultBlockState(), 3);
        ShipCrateBE c = (ShipCrateBE) ow.getBlockEntity(at);
        c.owner = p.getUUID();
        return c;
    }

    private static void clear(ServerLevel ow, BlockPos o) {
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-R, 0, -R), o.offset(R, 11, R))) if (!ow.isEmptyBlock(b)) {
            if (ow.getBlockEntity(b) instanceof Container k) k.clearContent();
            ow.removeBlockEntity(b);
            ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static void run(Checks.Report r, ServerLevel ow, BlockPos o) {
        ServerPlayer p = FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes("parity_owner".getBytes()), "parity_owner"));
        PropertyData pd = PropertyData.get(ow);
        String acc = "p:" + p.getUUID();
        long had = Bank.balance(p);
        Claim c = new Claim(Claim.Kind.EXT, pd.nextDeed++);
        c.x0 = o.getX() - R; c.z0 = o.getZ() - R; c.x1 = o.getX() + R; c.z1 = o.getZ() + R;
        c.owner = p.getUUID(); c.ownerName = "parity_owner";
        c.lotKind = "workshop";
        String key = "c:EXT:" + c.id;
        PowerBiz.forCheck = p;
        try {
            metals(r, p);
            if (!r.check("the air is empty", BlockPos.betweenClosedStream(o.offset(-R, -1, -R), o.offset(R, 11, R)).allMatch(ow::isEmptyBlock))) return;
            for (BlockPos b : BlockPos.betweenClosed(o.offset(-R, -1, -R), o.offset(R, -1, R))) ow.setBlock(b, Blocks.STONE_BRICKS.defaultBlockState(), 2);
            pd.exts.add(0, c);
            r.check("bought land says what to do", first(p, key).contains("[Machines]") && first(p, key).contains("[Services]"), first(p, key));
            money(p, 1_000_000);
            DevCommands.place(ow, o, Direction.SOUTH, MachineType.CNC_LATHE);
            if (ow.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
            r.check("a machine shop says who is missing, with a button", first(p, key).equals("Nobody runs the machines [Hire a machinist]"), first(p, key));
            clean(r, ow, o, p);
            ingots(r, ow, o, p, key, c);
            clean(r, ow, o, p);
            data(r, ow, o, p, key, c, acc);
            clear(ow, o);
            power(r, ow, o, p, key, c, acc);
            clear(ow, o);
            dock(r, ow, p, acc);
            mine(r, p, acc);
        } finally {
            PowerBiz.forCheck = null;
            clean(r, ow, o, p);
            DcData.get(r.server).deals.remove(p.getUUID());
            DcData.get(r.server).due.remove(p.getUUID());
            PowerBiz.forget(r.server, c);
            net.indcomplex.manage.ManageData.get(r.server).accounts.remove(acc);
            for (BlockPos b : BlockPos.betweenClosed(o.offset(-R, -1, -R), o.offset(R, -1, R))) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
            pd.exts.remove(c);
            pd.setDirty();
            Supplies.forget(r.server, p.getUUID(), acc);
            money(p, had);
        }
    }

    private static void clean(Checks.Report r, ServerLevel ow, BlockPos o, ServerPlayer p) {
        ShopRegistry reg = ShopRegistry.get(r.server);
        OrderManager om = OrderManager.get(r.server);
        for (Order x : List.copyOf(om.orders(p.getUUID()))) if (!x.state.over()) om.cancel(x.id);
        reg.crews.values().removeIf(t -> t.hasUUID("own") && t.getUUID("own").equals(p.getUUID()));
        for (var n : ow.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, new net.minecraft.world.phys.AABB(o).inflate(24, 12, 24))) n.discard();
        DeskData.get(r.server).desks.removeIf(d -> p.getUUID().equals(d.owner));
        clear(ow, o);
        reg.recs.values().removeIf(x -> x.pos.closerThan(o, 24));
        reg.setDirty();
    }

    // ------------------------------------------------------------------ ingot mill, and the pause that knows contracts
    private static void ingots(Checks.Report r, ServerLevel ow, BlockPos o, ServerPlayer p, String key, Claim c) {
        Item steel = Prices.item("indcomplex:steel_ingot");
        String id = "indcomplex:steel_ingot";
        ow.setBlock(o, Metals.CRUCIBLE.get().defaultBlockState(), 2);
        SmelterBlockEntity f = (SmelterBlockEntity) ow.getBlockEntity(o);
        Furnaces.note(ow, o, f);
        Places.Place q = Places.find(p, key);
        r.check("a furnace makes the place an Ingot Mill", q.name.startsWith("Ingot Mill"), q.name + " / " + q.label);
        r.check("ingot mill: first the crew", first(p, key).equals("Nobody works here [Hire the crew]"), first(p, key));
        long wages = 0;
        for (FabRole x : FabRole.Plant.INGOT.roles()) wages += x.wage;
        CompoundTag all = tag("plant", "INGOT");
        all.putLong("shown", wages);
        long before = Bank.balance(p);
        Outcome hire = Places.press(p, q, "floor:all", all);
        r.check("three people by role, one day paid", hire.ok() && Floor.team(p, q, FabRole.Plant.INGOT).size() == 3 && Bank.balance(p) == before - wages, hire.say());
        r.check("then what to make", first(p, key).equals("The crew has nothing to make [Pick products]"), first(p, key));
        String make = Places.state(p, q, "MAKE", "", true).toString();
        r.check("Make and sell offers steel ingots", make.contains("Keep making") && make.contains(id), make.length());
        r.check("steel is picked", Places.press(p, q, "desk:keep", tag("item", id)).ok());
        var d = PlantDesk.peek(r.server, q);
        Ingots.work(r.server, d, c, true);
        r.check("no chest: the first line says so with a button", first(p, key).startsWith("Put a chest within") && first(p, key).contains("["), first(p, key));
        BlockPos chestAt = o.offset(4, 0, 0), crateAt = o.offset(8, 0, 0);
        ow.setBlock(chestAt, Blocks.CHEST.defaultBlockState(), 3);
        Container chest = (Container) ow.getBlockEntity(chestAt);
        ShipCrateBE crate = crate(ow, crateAt, p);
        q = Places.find(p, key);
        Ingots.work(r.server, d, c, true);
        r.check("no ore: the first line says what is missing", first(p, key).startsWith("Put ") && first(p, key).contains("in a chest"), first(p, key));
        before = Bank.balance(p);
        Ingots.Buy b = Ingots.ask(p, d, c, id);
        r.check("ore and coal can be bought", b != null && b.why().isEmpty() && b.price() > 0, b);
        if (b == null || !b.why().isEmpty()) return;
        CompoundTag buy = tag("item", id);
        buy.putLong("shown", b.price() - 1);
        r.check("a changed price is asked again, nothing paid", !Places.press(p, q, "desk:ore", buy).ok() && Bank.balance(p) == before);
        buy.putLong("shown", b.price());
        Outcome paid = Places.press(p, q, "desk:ore", buy);
        r.check("bought once and in the chest", paid.ok() && Bank.balance(p) == before - b.price() && b.items().entrySet().stream().allMatch(e -> count(chest, e.getKey()) == e.getValue()), paid.say());
        Places.press(p, q, "desk:budget", tag("to", "25000"));
        before = Bank.balance(p);
        for (int i = 0; i < 40; i++) {
            Ingots.work(r.server, d, c, true);
            for (int t = 0; t < 1300; t++) SmelterBlockEntity.serverTick(ow, o, ow.getBlockState(o), f);
        }
        Ingots.work(r.server, d, c, true);
        int made = count(crate, steel);
        r.check("it melts until the stock is full and stops there", made == 32 && d.melt.equals("Stock is full"), made + " steel, " + d.melt + ", " + d.why);
        r.check("what was bought is what was paid", before - Bank.balance(p) == d.spent && d.spent <= 25_000, before - Bank.balance(p) + " / " + d.spent);
        r.check("the ingots are finished goods here", d.goods().getOrDefault(id, 0) == 32, d.goods());
        before = Bank.balance(p);
        Outcome sold = PlantDesk.press(p, q, "desk:sellall", new CompoundTag());
        r.check("sold once at the market price", sold.ok() && count(crate, steel) == 0 && Bank.balance(p) > before && PlantDesk.today(r.server, q) == Bank.balance(p) - before, sold.say());
        Item other = net.indcomplex.economy.Prices.item("indcomplex:aluminum_ingot");
        f.items.setStackInSlot(SmelterBlockEntity.OUT, new ItemStack(other, 5));   // picked before, not any more
        Ingots.work(r.server, d, c, false);
        r.check("an ingot no longer picked does not block the furnace, none lost", !f.items.getStackInSlot(SmelterBlockEntity.OUT).is(other) && count(crate, other) + count(chest, other) == 5);
        r.check("the furnace works for nobody when paused", PlantDesk.press(p, q, "desk:pause", new CompoundTag()).ok() && d.paused && first(p, key).equals("Paused [Start again]"), first(p, key));
        PlantDesk.press(p, q, "desk:pause", new CompoundTag());

        // a plate mill on the same land, with a contract that has a deadline
        DevCommands.place(ow, o.offset(-8, 0, -6), Direction.SOUTH, MachineType.PLATE_MILL);
        if (ow.getBlockEntity(o.offset(-8, 0, -6)) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
        q = Places.find(p, key);
        all = tag("plant", "MILL");
        all.putLong("shown", 10_000);
        r.check("a plate mill on the same land has its own crew", Places.press(p, q, "floor:all", all).ok() && PlantDesk.plants(p, q).size() == 2);
        OrderManager om = OrderManager.get(r.server);
        ContractBoard board = ContractBoard.get(r.server);
        ContractBoard.Contract k = new ContractBoard.Contract();
        k.id = 990_040; k.kind = ContractBoard.BID; k.state = ContractBoard.S_AWARDED; k.item = "indcomplex:steel_plate"; k.issuer = "meridian_motors"; k.qty = 24; k.winner = p.getUUID();
        k.budget = k.winBid = 5_000; k.closeAt = Bank.now(r.server); k.deliverBy = Bank.now(r.server) + 24_000;
        board.contracts.add(k);
        try {
            Order hot = om.create(p.getUUID(), Order.BID, k.id, k.item, 24), own = om.create(p.getUUID(), Order.MANUAL, -1, k.item, 8);
            if (!r.check("a contract order and one for stock", hot != null && own != null)) return;
            Outcome no = PlantDesk.press(p, q, "desk:pause", new CompoundTag());
            r.check("a pause that would stop a contract asks first", !no.ok() && no.say().contains("min left") && !d.paused && !hot.paused, no.say());
            Outcome keep = PlantDesk.press(p, q, "desk:pause", tag("how", "keep"));
            r.check("contracts go on, the rest stops", keep.ok() && d.paused && d.contracts && !hot.paused && own.paused, keep.say());
            CompoundTag saved = DeskData.get(r.server).save(new CompoundTag(), r.server.registryAccess());
            r.check("saved and loaded it is the same", DeskData.load(saved, r.server.registryAccess()).save(new CompoundTag(), r.server.registryAccess()).equals(saved));
            PlantDesk.press(p, q, "desk:pause", new CompoundTag());
            PlantDesk.press(p, q, "desk:pause", tag("how", "all"));
            r.check("everything paused: the first line warns and offers to go on", hot.paused && first(p, key).startsWith("Paused: a contract stands still [Let contracts go on]"), first(p, key));
            r.check("and that button lets only the contract go on", PlantDesk.press(p, q, "desk:contracts", new CompoundTag()).ok() && !hot.paused && own.paused && d.paused);
            PlantDesk.press(p, q, "desk:pause", new CompoundTag());
            r.check("start again starts all", !hot.paused && !own.paused && !d.paused);
        } finally { board.contracts.remove(k); }
    }

    // ------------------------------------------------------------------ data center
    private static void data(Checks.Report r, ServerLevel ow, BlockPos o, ServerPlayer p, String key, Claim c, String acc) {
        if (!net.indcomplex.core.Lanes.on("data")) return;
        Line line = line("data");
        DcData d = DcData.get(r.server);
        BlockPos rack = o, desk = o.offset(3, 0, 0);
        ow.setBlock(rack, DataCenter.RACK.get().defaultBlockState(), 3);
        if (ow.getBlockEntity(rack) instanceof DcBE be) be.onLoad();
        Places.Place q = Places.find(p, key);
        r.check("one rack: the place is a data center", q.kind.equals("Data center"), q.kind);
        r.check("no console: said with a button", first(p, key).contains("has no console") && first(p, key).contains("[Open Machines]"), first(p, key));
        ow.setBlock(desk, DataCenter.CONSOLE.get().defaultBlockState(), 3);
        if (ow.getBlockEntity(desk) instanceof DcBE be) be.onLoad();
        for (String[] step : new String[][]{{"fit", "Fit 8 "}, {"fit", "Add 1 Compute"}, {"fit", "Fit 1 "}}) {
            Action a = find(p, line, acc, Line.Page.NEEDS, step[0], step[1]);
            if (!r.check("offered: " + step[1], a != null, line.rows(p, acc, Line.Page.NEEDS).stream().map(x -> x.title() + " " + x.actions().stream().map(Action::label).toList()).toList())) return;
            long price = a.args().getLong("shown"), before = Bank.balance(p);
            money(p, price - 1);
            r.check("a dollar short: nothing fitted", !line.act(p, acc, "fit", a.args()).ok() && Bank.balance(p) == price - 1);
            money(p, before);
            Outcome done = line.act(p, acc, "fit", a.args());
            String full = "indcomplex:" + a.args().getString("item");
            r.check("it costs more than anybody pays for it", price > Prices.topAny(full, Bank.day(r.server)) * a.args().getInt("n"), price + " for " + a.args().getInt("n") + " " + full);
            r.check("fitted and paid once: " + a.label(), done.ok() && Bank.balance(p) == before - price, done.say());
        }
        r.check("the rack holds the server and the switch", ow.getBlockEntity(rack) instanceof DcBE be && be.count("compute_server") == 1 && be.count("network_switch") == 1);
        Action pause = find(p, line, acc, Line.Page.JOBS, "pause", "Pause this data center");
        if (!r.check("a data center can be paused", pause != null)) return;
        r.check("paused: servers off, no pay and no bill", line.act(p, acc, "pause", pause.args()).ok() && net.indcomplex.datacenter.Hosting.sites(r.server).get(p.getUUID()).get(0).load == 0
                && find(p, line, acc, Line.Page.JOBS, "pause", "Start again") != null);
        CompoundTag saved = d.save(new CompoundTag(), r.server.registryAccess());
        r.check("the pause is saved", saved.getCompound("paused").getInt(Long.toString(desk.asLong())) == 1);
        line.act(p, acc, "pause", find(p, line, acc, Line.Page.JOBS, "pause", "Start again").args());
        d.deals.computeIfAbsent(p.getUUID(), x -> new java.util.ArrayList<>()).add(new net.indcomplex.datacenter.Deals.Deal(net.indcomplex.datacenter.Deals.OFFERS.get(0)));
        r.check("with a deal it offers to keep the deal going", find(p, line, acc, Line.Page.JOBS, "pause", "Pause, deals go on") != null && !line.act(p, acc, "pause", pause.args()).ok());
        r.check("its page has its deals and its technician", Places.state(p, Places.find(p, key), "JOBS", "", true).toString().contains("Hosting deal") && Places.state(p, Places.find(p, key), "STAFF", "", true).toString().contains("staff:TECHNICIAN"));
        d.deals.remove(p.getUUID());
        r.check("a stranger's account has no buttons here", !line.act(p, "p:" + UUID.randomUUID(), "pause", pause.args()).ok());
    }

    // ------------------------------------------------------------------ power station
    private static void power(Checks.Report r, ServerLevel ow, BlockPos o, ServerPlayer p, String key, Claim c, String acc) {
        Line line = line("power");
        ow.setBlock(o, Power.GENS.get(Gen.STEAM).get().defaultBlockState(), 2);
        GeneratorBE be = (GeneratorBE) ow.getBlockEntity(o);
        PowerBiz.seen(r.server, be);
        Places.Place q = Places.find(p, key);
        r.check("a generator makes the land a Power station", q.kind.equals("Power station"), q.kind);
        Action fuel = find(p, line, acc, Line.Page.JOBS, "fuel", "Refuel");
        r.check("an empty generator offers fuel", fuel != null, line.rows(p, acc, Line.Page.JOBS).stream().map(x -> x.title() + ": " + x.detail()).toList());
        if (fuel == null) return;
        long before = Bank.balance(p);
        r.check("refuelled and paid once", line.act(p, acc, "fuel", fuel.args()).ok() && be.fuel > 0 && be.fuel <= be.gen.cap && Bank.balance(p) == before - fuel.args().getLong("shown"), be.fuel);
        for (int i = 0; i < 3; i++) GeneratorBE.serverTick(ow, o, ow.getBlockState(o), be);
        r.check("it runs", be.running);
        PowerBiz.sellNow(r.server, c);
        r.check("nobody hired: nothing is sold", PowerBiz.get(r.server).of(c).kw == 0 && PowerBiz.get(r.server).of(c).sold == 0);
        String say = first(p, key);
        r.check("the page says so with a Hire button, or first orders town power", say.contains("Nobody sells the power [Hire") || say.contains("town power"), say);
        r.check("operator hired", line.act(p, acc, "hire", tag("role", "POWER_OPERATOR")).ok() && line.act(p, acc, "hire", tag("role", "FUEL_BUYER")).ok());
        before = Bank.balance(p);
        for (int i = 0; i < 60; i++) PowerBiz.sellNow(r.server, c);
        long hour = Bank.balance(p) - before;
        r.check("an hour of a 60 kW turbine", hour > 0 && hour <= 60L * PowerBiz.PAY && hour == PowerBiz.get(r.server).of(c).sold, hour + " for " + PowerBiz.get(r.server).of(c).kw + " kW " + PowerBiz.get(r.server).of(c).why);
        r.check("earned today shows it", Places.today(p, Places.find(p, key)) == hour, Places.today(p, Places.find(p, key)));
        line.act(p, acc, "selloff", find(p, line, acc, Line.Page.JOBS, "selloff", "Pause").args());
        PowerBiz.sellNow(r.server, c);
        r.check("paused: nothing is sold", PowerBiz.get(r.server).of(c).sold == hour);
        line.act(p, acc, "sellon", find(p, line, acc, Line.Page.JOBS, "sellon", "Start").args());
        be.fuel = 0;
        CompoundTag most = find(p, line, acc, Line.Page.JOBS, "fuelmax", "Up to $1,000").args();
        r.check("an amount for fuel", line.act(p, acc, "fuelmax", most).ok() && PowerBiz.get(r.server).of(c).budget == 1000);
        before = Bank.balance(p);
        PowerBiz.refuelNow(r.server, c);
        long cost = before - Bank.balance(p);
        r.check("the buyer fills it within the amount", be.fuel > 0 && cost > 0 && cost <= 1000 && cost == PowerBiz.get(r.server).of(c).spent, cost + " " + be.fuel);
        be.fuel = 0;
        ow.setBlock(o.offset(6, 0, 0), Blocks.CHEST.defaultBlockState(), 3);
        ow.setBlock(o.offset(0, 0, 5), Blocks.CHEST.defaultBlockState(), 3);
        Container near = (Container) ow.getBlockEntity(o.offset(0, 0, 5));
        near.setItem(0, new ItemStack(Items.COAL, 64));
        near.setItem(1, new ItemStack(Items.WOODEN_AXE));
        PowerBiz.refuelNow(r.server, c);
        int used = 64 - count(near, Items.COAL);
        r.check("the operator burns the chest's coal, never tools, nothing lost", used > 0 && be.fuel == used * be.gen.burnTicks(new ItemStack(Items.COAL)) && count(near, Items.WOODEN_AXE) == 1, used + " " + be.fuel);
        r.check("switched off by its button", line.act(p, acc, "genoff", find(p, line, acc, Line.Page.JOBS, "genoff", "Switch off").args()).ok() && !be.enabled && !be.running);
        CompoundTag saved = PowerBiz.get(r.server).save(new CompoundTag(), r.server.registryAccess());
        r.check("saved and loaded it is the same", PowerBiz.load(saved, r.server.registryAccess()).save(new CompoundTag(), r.server.registryAccess()).equals(saved));
        String was = c.biz;
        c.biz = "parity_other";
        r.check("sold land: the new owner starts with no fuel buying", PowerBiz.get(r.server).of(c).budget == 0);
        c.biz = was;
        r.check("its page has its people", Places.state(p, Places.find(p, key), "STAFF", "", true).toString().contains("staff:POWER_OPERATOR"));
    }

    // ------------------------------------------------------------------ dock and mine
    private static void dock(Checks.Report r, ServerLevel ow, ServerPlayer p, String acc) {
        DockData data = DockData.get(ow);
        DockDef free = DockDef.list().stream().filter(x -> !data.docks.containsKey(x.id)).findFirst().orElse(null);
        if (free == null) { r.check("no free dock, not checked", true); return; }
        Line line = line("shipyard");
        ContractBoard board = ContractBoard.get(r.server);
        ContractBoard.Contract k = new ContractBoard.Contract();
        try {
            DockData.State st = data.st(free.id);
            st.owner = p.getUUID().toString();
            ShipTypes.Type t = ShipTypes.ALL.values().stream().filter(x -> ShipTypes.fits(x, free)).findFirst().orElseThrow();
            k.id = 990_041; k.kind = ContractBoard.BID; k.state = ContractBoard.S_AWARDED; k.item = "indcomplex:" + t.id(); k.issuer = "meridian_motors"; k.qty = 1; k.winner = p.getUUID(); k.launchOnly = true;
            k.budget = k.winBid = 5_000; k.closeAt = Bank.now(r.server); k.deliverBy = Bank.now(r.server) + 24_000;
            board.contracts.add(k);
            r.check("a won ship order has a button that starts it", find(p, line, acc, Line.Page.JOBS, "build", "Start building") != null);
            st.ship = t.id();
            Action all = find(p, line, acc, Line.Page.JOBS, "pause", "Pause everything");
            if (!r.check("a dock with a won order asks before it pauses", all != null && all.confirm() && all.args().getString("ask").contains("min left"))) return;
            CompoundTag old = all.args().copy();
            old.remove("ask");
            r.check("an old page cannot stop the order", !line.act(p, acc, "pause", old).ok() && st.pause == 0);
            r.check("paused", line.act(p, acc, "pause", all.args()).ok() && st.pause == 1);
            r.check("the page warns", line.rows(p, acc, Line.Page.JOBS).stream().anyMatch(x -> x.alert().contains("stands still")));
            CompoundTag saved = data.save(new CompoundTag(), r.server.registryAccess());
            r.check("the pause is saved", saved.toString().contains("pause:1"));
            r.check("the ship order goes on", line.act(p, acc, "pause", find(p, line, acc, Line.Page.JOBS, "pause", "Let the ship order").args()).ok() && st.pause == 2);
            r.check("start again", line.act(p, acc, "pause", find(p, line, acc, Line.Page.JOBS, "pause", "Start again").args()).ok() && st.pause == 0);
        } finally {
            board.contracts.remove(k);
            data.docks.remove(free.id);
            data.setDirty();
        }
    }

    private static void mine(Checks.Report r, ServerPlayer p, String acc) {
        Line line = Lines.all().stream().filter(x -> x.id().equals("mines")).findFirst().orElse(null);
        if (line == null || MineSites.all().isEmpty()) return;
        OreData d = OreData.get(r.server);
        OreData.Plot x = new OreData.Plot();
        x.pad = "parity_check"; x.site = MineSites.all().get(0).id; x.account = p.getUUID().toString(); x.payer = p.getUUID();
        d.plots.put(x.pad, x);
        try {
            Action a = find(p, line, acc, Line.Page.JOBS, "pause", "Pause");
            r.check("a mine can be paused and started", a != null && line.act(p, acc, "pause", a.args()).ok() && x.pause != 0
                    && line.act(p, acc, "pause", find(p, line, acc, Line.Page.JOBS, "pause", "Start again").args()).ok() && x.pause == 0);
        } finally { d.plots.remove(x.pad); d.setDirty(); }
    }
}
