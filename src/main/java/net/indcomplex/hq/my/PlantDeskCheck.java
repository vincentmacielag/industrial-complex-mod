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
import net.indcomplex.business.BizData;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Outcome;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** "/indc check plantdesk": a plate mill in empty air: what is in the way, the stock seen, kept products, sales, pause, rights, save and load. */
final class PlantDeskCheck {
    private PlantDeskCheck() {}

    static void register() {
        Checks.add("crew_mill", r -> CrewLineCheck.start(r, FabRole.Plant.MILL, "steel_plate"));
        Checks.add("plantdesk", r -> {
            if (!PlantDesk.on()) { r.check("switched off on this server, not run", true); r.done(); return; }
            ServerLevel ow = r.server.overworld();
            BlockPos s = ow.getSharedSpawnPos(), o = new BlockPos(s.getX() - 2000, 200, s.getZ() - 2000);
            for (int x = (o.getX() - 24) >> 4; x <= (o.getX() + 24) >> 4; x++) for (int z = (o.getZ() - 24) >> 4; z <= (o.getZ() + 24) >> 4; z++) ow.setChunkForced(x, z, true);
            r.after(100, () -> {
                try { run(r, ow, o); }
                finally {
                    for (int x = (o.getX() - 24) >> 4; x <= (o.getX() + 24) >> 4; x++) for (int z = (o.getZ() - 24) >> 4; z <= (o.getZ() + 24) >> 4; z++) ow.setChunkForced(x, z, false);
                    r.done();
                }
            });
        });
    }

    private static ServerPlayer fake(ServerLevel lv, String name) {
        return FakePlayerFactory.get(lv, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
    }

    private static void money(ServerPlayer p, long to) {
        long now = Bank.balance(p);
        if (now > to) Bank.charge(p, now - to, "check"); else if (now < to) Bank.deposit(p, to - now, "check");
    }

    private static CompoundTag tag(String k, String v) { CompoundTag t = new CompoundTag(); t.putString(k, v); return t; }

    private static int plates(Container c, Item i) { int n = 0; for (int k = 0; k < c.getContainerSize(); k++) if (c.getItem(k).is(i)) n += c.getItem(k).getCount(); return n; }

    /** A dock with a ship on the slip: what is in the way, and all parts of a stage paid once. */
    private static void dock(Checks.Report r, ServerLevel ow, ServerPlayer p) {
        var data = net.indcomplex.shipyard.DockData.get(ow);
        var free = net.indcomplex.shipyard.DockDef.list().stream().filter(x -> !data.docks.containsKey(x.id)).findFirst().orElse(null);
        Line line = Lines.all().stream().filter(x -> x.id().equals("shipyard")).findFirst().orElse(null);
        if (free == null || line == null) { r.check("no free dock, not checked", true); return; }
        try {
            var st = data.st(free.id);
            st.owner = p.getUUID().toString();
            // a stage that takes at least two kinds of parts the shops sell
            for (var x : net.indcomplex.shipyard.ShipTypes.ALL.values()) for (int i = 0; i < x.stages().size() && st.ship.isEmpty(); i++)
                if (x.stages().get(i).need().keySet().stream().filter(k -> Prices.base(k.indexOf(':') < 0 ? "indcomplex:" + k : k) > 0).count() > 1) { st.ship = x.id(); st.stage = i; }
            String account = "p:" + p.getUUID();
            var all = line.rows(p, account, Line.Page.NEEDS).stream().flatMap(x -> x.actions().stream()).filter(x -> x.id().equals("buyall")).findFirst().orElse(null);
            if (!r.check("a dock offers all parts of the stage at once", all != null)) return;
            long price = all.args().getLong("shown");
            money(p, price - 1);
            r.check("one dollar short: no part and no money moves", !line.act(p, account, "buyall", all.args()).ok() && Bank.balance(p) == price - 1 && st.delivered.isEmpty());
            money(p, price + 5);
            r.check("all parts are paid once", line.act(p, account, "buyall", all.args()).ok() && Bank.balance(p) == 5 && !st.delivered.isEmpty());
            r.check("pressed again it takes nothing", !line.act(p, account, "buyall", all.args()).ok() && Bank.balance(p) == 5);
        } finally {
            data.docks.remove(free.id);
            data.setDirty();
        }
    }

    private static boolean strangersOrder(Checks.Report r, OrderManager om, ServerPlayer stranger, BlockPos crate, Item plate) {
        Order mine = om.openOrders().stream().filter(x -> Prices.item(x.item) == plate).findFirst().orElseThrow();
        UUID owner = mine.owner;
        int skip = mine.skip;
        mine.owner = stranger.getUUID();
        mine.skip = -1;
        try { return om.crateOf(stranger.getUUID()) == null && om.loose(crate, plate, 8) == 8; }
        finally { mine.owner = owner; mine.skip = skip; }
    }

    private static List<BlockPos> crates(ServerLevel ow, BlockPos o) {
        return BlockPos.betweenClosedStream(o.offset(-20, -2, -20), o.offset(20, 8, 20)).filter(b -> ow.getBlockEntity(b) instanceof ShipCrateBE).map(BlockPos::immutable).toList();
    }

    private static long blocks(ServerLevel ow, BlockPos o) { return BlockPos.betweenClosedStream(o.offset(-12, -1, -12), o.offset(12, 8, 12)).filter(b -> !ow.isEmptyBlock(b)).count(); }

    /** 040 leadfix: the button that sets up a Shipping Crate beside the machines. */
    private static void crate(Checks.Report r, ServerLevel ow, BlockPos o, ServerPlayer p, ServerPlayer stranger, Places.Place q, Claim c) {
        long price = DeskCrate.price(), had = Bank.balance(p), all = blocks(ow, o);
        CompoundTag a = new CompoundTag();
        a.putLong("shown", price);
        String page = Places.state(p, q, "MAKE", "", true).toString();
        r.check("the page offers to set up a crate for the shop price", price == Prices.base("indcomplex:ship_crate") && price > 0 && page.contains("desk:crate"), price);
        r.check("a stranger sets up no crate", !PlantDesk.press(stranger, q, "desk:crate", a).ok() && crates(ow, o).isEmpty());
        money(p, price - 1);
        Outcome poor = Places.press(p, q, "desk:crate", a);
        r.check("a dollar short: no crate, nothing paid", !poor.ok() && crates(ow, o).isEmpty() && Bank.balance(p) == price - 1 && blocks(ow, o) == all, poor.say());
        money(p, 100_000);
        Outcome old = Places.press(p, q, "desk:crate", new CompoundTag());
        r.check("a price he was not shown is not taken", !old.ok() && crates(ow, o).isEmpty() && Bank.balance(p) == 100_000, old.say());
        List<BlockPos> glass = new java.util.ArrayList<>();
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-12, 0, -12), o.offset(12, 8, 12))) if (ow.isEmptyBlock(b)) { glass.add(b.immutable()); ow.setBlock(b, Blocks.GLASS.defaultBlockState(), 2 | 16); }
        Outcome full = Places.press(p, q, "desk:crate", a);
        r.check("no free ground: a reason, no crate, nothing replaced or paid", !full.ok() && full.say().contains("No free ground") && crates(ow, o).isEmpty() && Bank.balance(p) == 100_000
                && glass.stream().allMatch(b -> ow.getBlockState(b).is(Blocks.GLASS)), full.say());
        for (BlockPos b : glass) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        UUID his = c.owner;
        c.owner = stranger.getUUID();
        Outcome sold = Places.press(p, q, "desk:crate", a);
        r.check("on land that is not his any more nothing is set up", !sold.ok() && crates(ow, o).isEmpty() && Bank.balance(p) == 100_000, sold.say());
        c.owner = his;
        Outcome yes = Places.press(p, q, "desk:crate", a);
        List<BlockPos> now = crates(ow, o);
        r.check("one press sets up one crate, paid once, nothing else changed", yes.ok() && now.size() == 1 && Bank.balance(p) == 100_000 - price && blocks(ow, o) == all + 1, yes.say() + " " + now);
        if (now.isEmpty()) return;
        BlockPos at = now.get(0);
        r.check("it is his, on his land, by the machine", ow.getBlockEntity(at) instanceof ShipCrateBE b && p.getUUID().equals(b.owner) && PropertyData.get(ow).claimAt(at.getX(), at.getZ()) == c && at.closerThan(o, 32), at);
        r.check("one can stand beside it", net.minecraft.core.Direction.Plane.HORIZONTAL.stream().anyMatch(x -> ow.isEmptyBlock(at.relative(x)) && ow.isEmptyBlock(at.relative(x).above()) && !ow.isEmptyBlock(at.relative(x).below())));
        Outcome two = Places.press(p, q, "desk:crate", a);
        r.check("pressed again: no second one, nothing paid", !two.ok() && crates(ow, o).size() == 1 && Bank.balance(p) == 100_000 - price, two.say());
        // company land: the company pays, an employee may not
        ow.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
        net.indcomplex.orders.Sites.put(ow, at, null);
        var bd = BizData.get(r.server);
        var co = new BizData.Biz();
        co.id = "chk_crate"; co.name = "Check Crate Works"; co.balance = 1000;
        co.members.put(p.getUUID(), BizData.OWNER);
        ServerPlayer worker = fake(ow, "desk_partner");
        co.members.put(worker.getUUID(), BizData.EMPLOYEE);
        bd.biz.put(co.id, co);
        c.biz = co.id;
        try {
            Places.Place cq = Places.find(p, "c:DEED:" + c.id), wq = Places.find(worker, "c:DEED:" + c.id);
            long mine = Bank.balance(p), workers = Bank.balance(worker);
            r.check("an employee sets up no crate", wq == null || !Places.press(worker, wq, "desk:crate", a).ok() && crates(ow, o).isEmpty() && Bank.balance(worker) == workers && co.balance == 1000);
            Outcome firm = Places.press(p, cq, "desk:crate", a);
            r.check("on company land the company pays for it", firm.ok() && crates(ow, o).size() == 1 && co.balance == 1000 - price && Bank.balance(p) == mine, firm.say() + " " + co.balance);
        } finally {
            c.biz = "";
            bd.biz.remove(co.id);
            for (BlockPos b : crates(ow, o)) { ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2); net.indcomplex.orders.Sites.put(ow, b, null); }
            DeskData.get(r.server).desks.removeIf(d -> p.getUUID().equals(d.owner) || stranger.getUUID().equals(d.owner));   // the press on sold land above opened one
            money(p, had);
        }
    }

    private static void run(Checks.Report r, ServerLevel ow, BlockPos o) {
        ServerPlayer p = fake(ow, "desk_owner"), partner = fake(ow, "desk_partner"), stranger = fake(ow, "desk_stranger");
        PropertyData pd = PropertyData.get(ow);
        ShopRegistry reg = ShopRegistry.get(r.server);
        OrderManager om = OrderManager.get(r.server);
        Item plate = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "steel_plate"));
        String id = Prices.idOf(plate);
        Claim c = new Claim(Claim.Kind.DEED, pd.nextDeed++);
        c.x0 = o.getX() - 20; c.z0 = o.getZ() - 20; c.x1 = o.getX() + 20; c.z1 = o.getZ() + 20;
        c.owner = p.getUUID(); c.ownerName = "desk_owner";
        long had = Bank.balance(p), hadQ = Bank.balance(partner);
        BlockPos crateAt = o.offset(8, 0, 0), chestAt = o.offset(8, 0, 3);
        var bd = BizData.get(r.server);
        var co = new BizData.Biz();
        co.id = "chk_desk"; co.name = "Check Plate Works";
        co.members.put(p.getUUID(), BizData.OWNER);
        co.members.put(partner.getUUID(), BizData.EMPLOYEE);
        try {
            if (!r.check("the air is empty", BlockPos.betweenClosedStream(o.offset(-12, -1, -12), o.offset(12, 8, 12)).allMatch(ow::isEmptyBlock))) return;
            for (BlockPos b : BlockPos.betweenClosed(o.offset(-12, -1, -12), o.offset(12, -1, 12))) ow.setBlock(b, Blocks.STONE_BRICKS.defaultBlockState(), 2);
            pd.deeds.add(0, c);
            String key = "c:DEED:" + c.id;
            r.check("bare land says nothing is built here", Places.state(p, Places.find(p, key), "JOBS", "", true).toString().contains("Nothing is built here yet"));
            r.check("placed the mill", DevCommands.place(ow, o, Direction.SOUTH, MachineType.PLATE_MILL));
            if (ow.getBlockEntity(o) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
            Places.Place q = Places.find(p, key);
            r.check("the place is called a Plate Mill", q.name.startsWith("Plate Mill"), q.name);
            String over = Places.state(p, q, "JOBS", "", true).toString();
            r.check("with a machine it no longer says nothing is built, but that nobody works here", !over.contains("Nothing is built here yet") && over.contains("Nobody works here"));
            money(p, 100_000);
            long wages = 0;
            for (FabRole x : FabRole.Plant.MILL.roles()) wages += x.wage;
            CompoundTag all = tag("plant", "MILL");
            all.putLong("shown", wages);
            Outcome hire = Places.press(p, q, "floor:all", all);
            r.check("the mill crew is hired, one day paid", hire.ok() && Floor.team(p, q, FabRole.Plant.MILL).size() == 2 && Bank.balance(p) == 100_000 - wages, hire.say());
            r.check("now it says there is nothing to make", PlantDesk.status(p, q).text().equals("The crew has nothing to make"), PlantDesk.status(p, q).text());
            crate(r, ow, o, p, stranger, q, c);

            var block = BuiltInRegistries.BLOCK.stream().filter(b -> b instanceof net.minecraft.world.level.block.EntityBlock e && e.newBlockEntity(crateAt, b.defaultBlockState()) instanceof ShipCrateBE).findFirst().orElseThrow();
            ow.setBlock(crateAt, block.defaultBlockState(), 3);
            ow.setBlock(chestAt, Blocks.CHEST.defaultBlockState(), 3);
            ShipCrateBE crate = (ShipCrateBE) ow.getBlockEntity(crateAt);
            crate.owner = p.getUUID();
            crate.setItem(0, new ItemStack(plate, 40));
            crate.setItem(1, new ItemStack(Items.DIRT, 5));
            ((Container) ow.getBlockEntity(chestAt)).setItem(0, new ItemStack(Items.COAL, 7));
            var d = PlantDesk.open(p, q);
            r.check("the page sees the crate and the chest", d.goods().equals(java.util.Map.of(id, 40)) && d.stock().containsValue(7), d.goods() + " " + d.stock());
            r.check("stock page lists both", Places.state(p, q, "NEEDS", "", true).toString().contains("40 x Steel Plate"));

            long day = Bank.day(r.server), before = Bank.balance(p), worth = EconNet.worth(new ItemStack(plate), 40, day);
            r.check("a stranger sells nothing", !PlantDesk.press(stranger, q, "desk:sellall", new CompoundTag()).ok() && plates(crate, plate) == 40);
            r.check("steel plate has a buyer", worth > 0, worth);
            Outcome sold = PlantDesk.press(p, q, "desk:sellall", new CompoundTag());
            r.check("sell everything pays the market price once and leaves the rest", sold.ok() && plates(crate, plate) == 0 && crate.getItem(1).getCount() == 5 && Bank.balance(p) == before + worth, sold.say() + " " + (Bank.balance(p) - before) + "/" + worth);
            r.check("pressed again it pays nothing", !PlantDesk.press(p, q, "desk:sellall", new CompoundTag()).ok() && Bank.balance(p) == before + worth);
            r.check("earned today shows it", PlantDesk.today(r.server, q) == worth && Places.today(p, q) == worth);

            Outcome keep = PlantDesk.press(p, q, "desk:keep", tag("item", id));
            var k = d.keep.get(id);
            Order first = k == null ? null : om.order(k.order);
            r.check("keep making starts one order", keep.ok() && first != null && first.item.equals(id) && om.orders(p.getUUID()).stream().filter(x -> !x.state.over()).count() == 1, keep.say() + " " + d.why);
            if (first == null) return;
            r.check("its parts are paid by the facility", ("p:" + p.getUUID()).equals(PlantDesk.accountOf(r.server, first)));
            r.check("its goods go into the facility's own crate, not one far away", crateAt.equals(PlantDesk.crateOf(r.server, first, o.offset(500, 0, 0)))
                    && PlantDesk.crateOf(r.server, first, crateAt) == null && PlantDesk.crateOf(r.server, first, null) != null);
            PlantDesk.again(r.server, d, om);
            r.check("no second one while it is open", om.orders(p.getUUID()).stream().filter(x -> !x.state.over()).count() == 1);
            crate.setItem(0, new ItemStack(plate, 20));
            first.skip = 12;
            first.skipAt = crateAt.asLong(); 
            Outcome part = PlantDesk.press(p, q, "desk:sellall", new CompoundTag());
            r.check("only what the open order does not count is sold", part.ok() && plates(crate, plate) == 8 && first.skip == 0, part.say() + " left " + plates(crate, plate) + " skip " + first.skip);
            r.check("the order's own pieces stay", !PlantDesk.press(p, q, "desk:sellall", new CompoundTag()).ok() && plates(crate, plate) == 8);

            r.check("pause stops the order", PlantDesk.press(p, q, "desk:pause", new CompoundTag()).ok() && first.paused && PlantDesk.status(p, q).text().equals("Paused"));
            r.check("paused: no new order by hand", !Places.press(p, q, "floor:make", tag("plant", "MILL")).ok());
            CompoundTag saved = DeskData.get(r.server).save(new CompoundTag(), r.server.registryAccess());
            r.check("saved and loaded it is the same", DeskData.load(saved, r.server.registryAccess()).save(new CompoundTag(), r.server.registryAccess()).equals(saved));
            r.check("start again", PlantDesk.press(p, q, "desk:pause", new CompoundTag()).ok() && !first.paused);
            PlantDesk.press(p, q, "desk:stop", tag("item", id));
            PlantDesk.press(p, q, "desk:keep", tag("item", id));
            r.check("off and on again: still the one open order", d.keep.get(id).order == first.id && om.orders(p.getUUID()).stream().filter(x -> !x.state.over()).count() == 1);
            r.check("a stranger's order for the same thing holds nothing back", strangersOrder(r, om, stranger, crateAt, plate));
            om.cancel(first.id);
            PlantDesk.again(r.server, d, om);
            r.check("cancelled: it is not made again", d.keep.isEmpty() && om.orders(p.getUUID()).stream().allMatch(x -> x.state.over()));

            // company land: the company earns, an employee cannot sell
            bd.biz.put(co.id, co);
            c.biz = co.id;
            Places.Place cq = Places.find(p, key), eq = Places.find(partner, key);
            long mine = Bank.balance(p);
            r.check("an employee sells nothing", eq == null || !PlantDesk.press(partner, eq, "desk:sellall", new CompoundTag()).ok());
            r.check("on company land the company is paid, not he", PlantDesk.press(p, cq, "desk:sellall", new CompoundTag()).ok() && co.balance > 0 && Bank.balance(p) == mine, co.balance);
            crate.setItem(0, new ItemStack(plate, 10));
            long bal = co.balance;
            r.check("the clerk's round sells only ticked goods", PlantDesk.sell(r.server, d, Set.of(), false).n() == 0 && plates(crate, plate) == 10 && co.balance == bal);
            // a batch made for a company order waits to be handed in
            var offers = net.indcomplex.company.CompanyData.get(r.server).orders;
            var offer = new net.indcomplex.company.CompanyOrders.Offer();
            offer.day = Bank.day(r.server); offer.n = 0; offer.item = id; offer.qty = 10; offer.pay = 1;
            offers.put(co.id, new java.util.ArrayList<>(List.of(offer)));
            String made = co.id + "|" + offer.day + "|" + offer.n;
            var desk = net.indcomplex.manage.ManageData.get(r.server).made;
            desk.put(made, -5);
            int batch = PlantDesk.sell(r.server, d, Set.of(id), false).n();
            r.check("a batch for a company order is not sold", batch == 0 && plates(crate, plate) == 10 && co.balance == bal, batch);
            desk.remove(made);
            offers.remove(co.id);
            c.biz = "";
            d.tick.add(id);
            long own = Bank.balance(p);
            PlantDesk.Sale round = PlantDesk.sell(r.server, d, d.tick, false);
            r.check("the clerk sells what is ticked once", round.n() == 10 && plates(crate, plate) == 0 && Bank.balance(p) == own + round.money(), round);
            r.check("no Manager and nobody online: the clerk waits", net.indcomplex.hq.my.Roster.api.boss(r.server, "p:" + p.getUUID()) != null || !net.indcomplex.manage.Away.onShift(r.server, "p:" + p.getUUID()));
            crate.setItem(0, new ItemStack(plate, 10));
            c.owner = stranger.getUUID();
            c.biz = "";
            r.check("sold land: the old page can do nothing", PlantDesk.sell(r.server, d, null, true).n() == 0 && plates(crate, plate) == 10 && PlantDesk.peek(r.server, Places.find(stranger, key)) == null);
            c.owner = p.getUUID();

            dock(r, ow, p);
            r.check("money and stock pages build", !Places.state(p, Places.find(p, key), "MONEY", "", true).toString().isEmpty() && Places.state(p, Places.find(p, key), "MAKE", "", true).toString().contains("What to make"));
        } finally {
            Places.Place q = Places.find(p, "c:DEED:" + c.id);
            if (q != null) for (var n : List.copyOf(Floor.team(p, q, FabRole.Plant.MILL).values())) reg.crews.values().removeIf(t -> t.getUUID("own").equals(p.getUUID()));
            for (var n : ow.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, new net.minecraft.world.phys.AABB(o).inflate(24, 10, 24))) n.discard();
            for (Order x : List.copyOf(om.orders(p.getUUID()))) if (!x.state.over()) om.cancel(x.id);
            DeskData.get(r.server).desks.removeIf(d -> p.getUUID().equals(d.owner));
            ow.removeBlockEntity(crateAt);
            ow.removeBlockEntity(chestAt);
            for (BlockPos b : BlockPos.betweenClosed(o.offset(-12, -1, -12), o.offset(12, 8, 12))) if (!ow.isEmptyBlock(b)) { ow.removeBlockEntity(b); ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2); }
            reg.recs.values().removeIf(x -> x.pos.closerThan(o, 24));
            pd.deeds.remove(c);
            pd.setDirty();
            reg.setDirty();
            bd.biz.remove(co.id);
            money(p, had);
            money(partner, hadQ);
        }
    }
}
