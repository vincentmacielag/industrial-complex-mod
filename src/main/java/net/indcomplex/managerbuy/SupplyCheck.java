/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.managerbuy;

import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class SupplyCheck {
    private static final UUID ID = UUID.nameUUIDFromBytes("indc-managerbuy-check".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final String ACC = "p:" + ID, BIZ = "indc-managerbuy-check", BACC = "b:" + BIZ, ITEM = "indcomplex:lockdown_switch";
    private static final int CONTRACT = 2_000_000_100;

    private final Checks.Report r;
    private final MinecraftServer s;
    private final ServerLevel lv;
    private final BlockPos mid, bay, brake, chest, crate;
    private final Claim claim = new Claim(Claim.Kind.DEED, -79);
    private final ServerPlayer p;
    private AutomatonEntity robot;

    private SupplyCheck(Checks.Report r) {
        this.r = r;
        s = r.server;
        lv = s.overworld();
        mid = lv.getSharedSpawnPos().above(60);
        bay = mid.offset(-5, 0, 0); brake = mid.offset(7, 0, 0); chest = mid.offset(2, 0, 2); crate = mid.offset(2, 0, -2);
        p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "IndcCheckBuy"));
    }

    static void run(Checks.Report r) {
        if (!Supplies.on()) { r.check("managerbuy: switched off, nothing to check", true); r.done(); return; }
        SupplyCheck c = new SupplyCheck(r);
        c.build();
        r.after(60, () -> {
            boolean going = false;
            try { c.points(); c.trouble(); c.robotStart(); going = true; }
            finally { if (!going) c.clear(); }
            r.after(100, () -> c.robotWatch(0));
        });
    }

    private void build() {
        clear();
        // a market day on which every part is on sale, whatever day this world has
        Map<Item, Integer> parts = new LinkedHashMap<>();
        need(item(ITEM), 3, parts, 0);
        for (long day = Bank.day(s), k = 0; k < 400 && Supplies.testDay < 0; k++) {
            long on = day + k;
            if (parts.keySet().stream().allMatch(i -> net.indcomplex.economy.Catalog.suppliers().stream().anyMatch(sup -> !net.indcomplex.core.Shops.IN_PERSON_ONLY.contains(sup)
                    && net.indcomplex.economy.Catalog.unit(sup, Prices.idOf(i), on, 1) > 0))) Supplies.testDay = on;
        }
        lv.setChunkForced(mid.getX() >> 4, mid.getZ() >> 4, true);
        claim.x0 = mid.getX() - 12; claim.z0 = mid.getZ() - 10; claim.x1 = mid.getX() + 12; claim.z1 = mid.getZ() + 10;
        claim.owner = ID;
        PropertyData.get(lv).deeds.add(0, claim);
        for (int x = -12; x <= 12; x++) for (int z = -10; z <= 10; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        lv.setBlock(bay, Machines.PRODUCTION.get(MachineType.ASSEMBLY_BAY).get().defaultBlockState(), 3);
        lv.setBlock(brake, Machines.PRODUCTION.get(MachineType.PRESS_BRAKE).get().defaultBlockState(), 3);
        lv.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        lv.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(crate) instanceof ShipCrateBE c) c.owner = ID;
        robot = Automation.SHOP_ROBOT.get().create(lv);
        robot.moveTo(mid.getX() + .5, mid.getY(), mid.getZ() + .5, 0, 0);
        robot.owner = ID;
        robot.posA = chest; robot.posB = chest;
        robot.machines.add(bay);
        robot.machines.add(brake);
        lv.addFreshEntity(robot);
        robot.setMode(AutomatonEntity.Mode.TEND);
    }

    private void clear() {
        Supplies.testDay = -1;
        OrderManager om = OrderManager.get(s);
        for (Order o : new ArrayList<>(om.orders(ID))) om.cancel(o.id);
        net.indcomplex.manage.line.OrderLine.noJobsFor = null;
        if (robot != null) robot.discard();
        for (BlockPos b : new BlockPos[]{chest, crate, mid.offset(-2, 0, 6), mid.offset(1, 0, 6), mid.offset(4, 0, 6), mid.offset(7, 0, 6)}) {
            if (lv.getBlockEntity(b) instanceof Container c) c.clearContent();
            if (!b.equals(chest) && !b.equals(crate)) lv.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
        }
        for (BlockPos b : new BlockPos[]{bay, brake, chest, crate}) lv.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
        for (int x = -12; x <= 12; x++) for (int z = -10; z <= 10; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 3);
        PropertyData.get(lv).deeds.removeIf(c -> ID.equals(c.owner));
        SupplyData d = SupplyData.get(s);
        d.accounts.remove(ACC); d.accounts.remove(BACC);
        d.parcels.removeIf(x -> x.owner.equals(ID));
        d.setDirty();
        ManageData m = ManageData.get(s);
        m.accounts.remove(ACC); m.accounts.remove(BACC);
        m.contracts.values().removeIf(v -> v.equals(ACC) || v.equals(BACC));
        m.setDirty();
        ContractBoard.get(s).contracts.removeIf(c -> c.id >= CONTRACT && c.id < CONTRACT + 10);
        BizData.get(s).biz.remove(BIZ);
        EconData e = EconData.get(s);
        e.bal.remove(ID); e.known.remove(ID);
        lv.setChunkForced(mid.getX() >> 4, mid.getZ() >> 4, false);
    }

    // ---------------------------------------------------------------- crateroom
    /**
     * /indc check crateroom: the player's case. The shipping crate is the robot's own supply chest and is full of bought iron,
     * copper and redstone; the finished parts lie in a chest; other chests exist; parcels wait for the crate and for a full chest.
     */
    static void crateroom(Checks.Report r) {
        if (!Supplies.on() || !net.indcomplex.core.Lanes.on("crateroom")) { r.check("crateroom: switched off, nothing to check", true); r.done(); return; }
        SupplyCheck c = new SupplyCheck(r);
        c.build();
        for (BlockPos b : c.boxes()) c.lv.setBlock(b, Blocks.CHEST.defaultBlockState(), 3);
        c.robot.posA = c.crate; c.robot.posB = null;
        c.lv.setBlock(c.pad(), Automation.DRONE_PAD.get().defaultBlockState(), 3);   // room in it, but not for supplies
        r.after(60, () -> {
            boolean going = false;
            try { going = c.crateStart(); }
            finally { if (!going) { c.clear(); r.done(); } }
        });
    }

    private BlockPos pad() { return mid.offset(7, 0, 6); }

    private BlockPos[] boxes() { return new BlockPos[]{mid.offset(-2, 0, 6), mid.offset(1, 0, 6), mid.offset(4, 0, 6)}; }

    private Container box(BlockPos b) { return (Container) lv.getBlockEntity(b); }

    private void fill(BlockPos b, Item i) { for (int k = 0; k < box(b).getContainerSize(); k++) box(b).setItem(k, new ItemStack(i, 64)); }

    /** Everything in the crate, the chests and on the way, by item. */
    private Map<String, Integer> all() {
        Map<String, Integer> m = new java.util.TreeMap<>();
        List<BlockPos> at = new ArrayList<>(List.of(boxes()));
        at.add(chest); at.add(crate);
        for (BlockPos b : at) for (int i = 0; i < box(b).getContainerSize(); i++) if (!box(b).getItem(i).isEmpty()) m.merge(Prices.idOf(box(b).getItem(i).getItem()), box(b).getItem(i).getCount(), Integer::sum);
        onWay().forEach((i, n) -> m.merge(Prices.idOf(i), n, Integer::sum));
        for (ItemStack s2 : robot.carriedAll()) if (!s2.isEmpty()) m.merge(Prices.idOf(s2.getItem()), s2.getCount(), Integer::sum);
        return m;
    }

    private int count(BlockPos b, Item i) { return box(b).countItem(i); }

    private void parcel(BlockPos to, String id, int n) {
        SupplyData.Parcel x = new SupplyData.Parcel();
        x.account = ACC; x.owner = ID; x.item = id; x.count = n; x.arrive = Bank.now(s); x.pos = to.asLong(); x.dim = lv.dimension().location().toString();
        SupplyData.get(s).parcels.add(x);
    }

    private boolean crateStart() {
        OrderManager om = OrderManager.get(s);
        EconData e = EconData.get(s);
        for (String sup : net.indcomplex.economy.Catalog.suppliers()) e.meet(ID, sup);
        hire(ACC);
        Item iron = net.minecraft.world.item.Items.IRON_INGOT, copper = net.minecraft.world.item.Items.COPPER_INGOT, red = net.minecraft.world.item.Items.REDSTONE;
        Item dirt = net.minecraft.world.item.Items.DIRT, done = item(ITEM);
        for (Item i : new Item[]{iron, copper, red}) r.check("crateroom: the manager's kind of goods: " + Prices.idOf(i), Supplies.allowed(i));
        for (int k = 0; k < 24; k++) box(crate).setItem(k, new ItemStack(k % 3 == 0 ? iron : k % 3 == 1 ? copper : red, 64));
        ItemStack named = new ItemStack(iron, 7);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("keep"));
        box(crate).setItem(24, named);
        box(crate).setItem(25, new ItemStack(dirt, 64));
        box(crate).setItem(26, new ItemStack(done, done.getDefaultMaxStackSize()));
        int had = count(crate, done);
        fill(chest, dirt);
        box(chest).setItem(0, new ItemStack(done, 3));
        for (BlockPos b : boxes()) fill(b, dirt);
        parcel(crate, "minecraft:copper_ingot", 100);
        parcel(boxes()[0], "minecraft:iron_ingot", 200);
        Order o = order(Order.MANUAL, -1, 3);
        if (!r.check("crateroom: the order is taken", o != null)) return false;
        om.shortage(ID, onWay(), i -> false);
        r.check("crateroom: the order is blocked, the crate is full (" + o.state + " " + o.note + ")", o.state == Order.State.BLOCKED && o.note.contains("is full: make room"));
        Map<String, Integer> before = all();

        arrive();
        r.check("crateroom: no other room, so the parcels wait and the crate gets nothing", SupplyData.get(s).parcels.stream().filter(x -> x.owner.equals(ID)).mapToInt(x -> x.count).sum() == 300 && all().equals(before));
        box(boxes()[1]).clearContent(); box(boxes()[2]).clearContent();
        before = all();
        arrive();
        r.check("crateroom: the parcels for the crate and for the full chest went into other chests", onWay().isEmpty()
                && count(boxes()[1], copper) + count(boxes()[2], copper) == 100 && count(boxes()[1], iron) + count(boxes()[2], iron) == 200);
        r.check("crateroom: nothing lost, nothing doubled by the arrivals", all().equals(before));
        var sh = om.shortage(ID, Map.of(), i -> false);
        r.check("crateroom: nothing is ever bought into the crate", sh == null || !crate.equals(sh.chest()) && sh.orders().stream().noneMatch(l -> crate.equals(l.chest())));

        Supplies.round(p, ACC);
        r.check("crateroom: the material left the crate", count(crate, copper) == 0 && count(crate, red) == 0 && count(crate, iron) == 7);
        r.check("crateroom: named items, unbought items and the ordered part stayed in the crate", count(crate, dirt) == 64 && count(crate, done) == had);
        r.check("crateroom: nothing lost, nothing doubled by the clearing out", all().equals(before));
        r.check("crateroom: nothing went into the drone pad", box(pad()).isEmpty());
        om.shortage(ID, Map.of(), i -> false);
        r.check("crateroom: the next planning pass unblocks the order (" + o.state + " " + o.note + ")", o.state == Order.State.LOADING);
        Map<String, Integer> then = before;
        r.after(20, () -> crateWatch(o.id, then, had, 0));
        return true;
    }

    private void crateWatch(int order, Map<String, Integer> before, int had, int waited) {
        Order o = OrderManager.get(s).order(order);
        boolean ready = o != null && o.state == Order.State.DONE;
        if (!ready && waited < 2400) { r.after(20, () -> crateWatch(order, before, had, waited + 20)); return; }
        try {
            r.check("crateroom: the robot loaded the goods and the order is done (" + (o == null ? "gone" : o.state + " " + o.note) + ", " + (waited + 20) + " ticks)",
                    ready && count(crate, item(ITEM)) == had + 3);
            r.check("crateroom: item counts are the same before and after " + (all().equals(before) ? "" : before + " / " + all()), all().equals(before));
        } finally {
            clear();
            r.done();
        }
    }

    // ---------------------------------------------------------------- helpers
    private static Item item(String id) { return Prices.item(id); }

    /** The check's own working out, apart from the planner: bay and brake jobs are made, everything else is brought. */
    private static void need(Item i, int n, Map<Item, Integer> out, int depth) {
        Job job = null;
        for (MachineType t : new MachineType[]{MachineType.ASSEMBLY_BAY, MachineType.PRESS_BRAKE})
            if (job == null && depth <= 6) job = Jobs.forMachine(t).stream().filter(j -> j.output().get() == i).findFirst().orElse(null);
        if (job == null) { out.merge(i, n, Integer::sum); return; }
        int sets = (n + job.outCount() - 1) / job.outCount();
        for (Job.Input in : job.inputs()) need(in.ingredient().getItems()[0].getItem(), in.count() * sets, out, depth + 1);
    }

    private Map<Item, Integer> inChest() {
        Map<Item, Integer> m = new LinkedHashMap<>();
        if (lv.getBlockEntity(chest) instanceof Container c) for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) m.merge(c.getItem(i).getItem(), c.getItem(i).getCount(), Integer::sum);
        return m;
    }

    private Map<Item, Integer> onWay() {
        Map<Item, Integer> m = new HashMap<>();
        for (SupplyData.Parcel x : SupplyData.get(s).parcels) if (x.owner.equals(ID)) m.merge(item(x.item), x.count, Integer::sum);
        return m;
    }

    private long bal() { return EconData.get(s).balance(ID); }

    private Order order(int kind, int contract, int qty) { return OrderManager.get(s).create(ID, kind, contract, ITEM, qty); }

    /** Nothing open, nothing bought, an empty chest, a fresh budget. */
    private void reset() {
        OrderManager om = OrderManager.get(s);
        for (Order o : new ArrayList<>(om.orders(ID))) om.cancel(o.id);
        if (lv.getBlockEntity(chest) instanceof Container c) c.clearContent();
        SupplyData d = SupplyData.get(s);
        d.accounts.remove(ACC);
        d.parcels.removeIf(x -> x.owner.equals(ID));
    }

    private void arrive() { Supplies.arrive(s, Bank.now(s) + Supplies.LEAD + 1); }

    private void hire(String account) {
        ManageData m = ManageData.get(s);
        ManageData.Hire h = new ManageData.Hire();
        h.id = m.nextId++; h.role = StaffRole.MANAGER.name(); h.name = "Check";
        m.of(account).staff.add(h);
    }

    // ---------------------------------------------------------------- the points
    private void points() {
        EconData e = EconData.get(s);
        e.add(ID, 10_000_000, "check", Bank.day(s));
        for (String sup : net.indcomplex.economy.Catalog.suppliers()) e.meet(ID, sup);

        Map<Item, Integer> want = new LinkedHashMap<>();
        need(item(ITEM), 3, want, 0);
        long expected = 0;
        boolean sold = true, noLoop = true;
        for (var x : want.entrySet()) {
            Supplies.Offer f = Supplies.offer(p, ID, x.getKey(), x.getValue());
            net.indcomplex.IndComplex.LOG.info("CHECK managerbuy list: {}x {} from {}", x.getValue(), Prices.idOf(x.getKey()), f == null ? "NOBODY" : f.shop() + " " + f.price());
            if (f == null) { sold = false; continue; }
            expected += f.price();
            noLoop &= f.price() > Prices.topBid(Prices.idOf(x.getKey()), Supplies.marketDay(s)) * x.getValue();
        }
        r.check("managerbuy: the list has two or more steps' raw material and every item is sold", want.size() >= 3 && sold);
        r.check("managerbuy: every price is above what any buyer pays, so buying to sell loses money", noLoop);
        r.check("managerbuy: never a machine or a car", !Supplies.allowed(item("indcomplex:cnc_mill")) && !Supplies.allowed(item("indcomplex:car_sedan")));

        if (PartsNow.on()) {
            Order q = order(Order.MANUAL, -1, 3);
            long c0 = bal();
            PartsNow.Said first = PartsNow.press(p, q);
            r.check("managerbuy: Buy missing parts first only names the price", first.ok() && bal() == c0 && onWay().isEmpty(), first.text());
            PartsNow.Said second = PartsNow.press(p, q);
            r.check("managerbuy: the second press pays once and sends the parts", second.ok() && c0 - bal() == expected && onWay().equals(want), second.text() + " on the way " + onWay());
            PartsNow.press(p, q);
            PartsNow.press(p, q);
            r.check("managerbuy: more presses buy nothing twice", c0 - bal() == expected && onWay().equals(want), "paid " + (c0 - bal()));
            reset();
        }

        Order o = order(Order.MANUAL, -1, 3);
        if (!r.check("managerbuy: the order is taken", o != null)) return;
        r.check("managerbuy: no manager, nothing bought", Supplies.round(p, ACC) == 0);
        hire(ACC);
        long b0 = bal(), spent = Supplies.round(p, ACC);
        r.check("managerbuy: an empty chest gets exactly the order's material", onWay().equals(want), "on the way " + onWay() + ", wanted " + want + ", note " + o.note);
        r.check("managerbuy: paid to the dollar", spent == expected && b0 - bal() == spent, spent + " vs " + expected);
        r.check("managerbuy: a second pass buys nothing", Supplies.round(p, ACC) == 0 && b0 - bal() == spent);
        SupplyData live = SupplyData.get(s);
        SupplyData back = SupplyData.load(live.save(new CompoundTag(), s.registryAccess()), s.registryAccess());
        r.check("managerbuy: a reload keeps the goods on the way, the budget and the list", back.parcels.size() == live.parcels.size()
                && back.peek(ACC).spent == spent && back.peek(ACC).budget == SupplyData.DEFAULT_BUDGET && back.peek(ACC).bought.size() == want.size());
        live.parcels.clear(); live.parcels.addAll(back.parcels); live.accounts.clear(); live.accounts.putAll(back.accounts);
        arrive();
        arrive();
        r.check("managerbuy: it arrives in the supply chest once", inChest().equals(want) && onWay().isEmpty(), inChest() + " vs " + want);
        r.check("managerbuy: after arrival and a reload nothing is bought again", Supplies.round(p, ACC) == 0 && b0 - bal() == spent);

        List<Row> rows = new ArrayList<>();
        rows.add(new Row("office", "staff:MANAGER", "Manager  x1", "$x per game day each", "", List.of()));
        Supplies.rows(p, ACC, rows);
        for (Row x : rows) net.indcomplex.IndComplex.LOG.info("CHECK managerbuy row: {} | {} | {} | {}", x.title(), x.detail(), x.alert(), x.actions().stream().map(a -> a.label()).toList());

        reset(); hire(ACC);
        order(Order.MANUAL, -1, 3);
        SupplyData.get(s).of(ACC).budget = expected / 2;
        b0 = bal(); spent = Supplies.round(p, ACC);
        r.check("managerbuy: a small budget buys what fits and never more", spent > 0 && spent <= expected / 2 && b0 - bal() == spent, spent + " of " + expected / 2);
        r.check("managerbuy: the budget stays spent for the day", Supplies.round(p, ACC) == 0);
        SupplyData.get(s).of(ACC).budget = 0;
        r.check("managerbuy: budget 0 buys nothing", Supplies.round(p, ACC) == 0);

        reset();
        order(Order.MANUAL, -1, 3);
        long keep = bal() - expected / 3;
        SupplyData.get(s).of(ACC).reserve = keep;
        spent = Supplies.round(p, ACC);
        r.check("managerbuy: the money kept in the account is not touched", spent > 0 && bal() >= keep, "kept " + keep + ", left " + bal());

        reset();
        o = order(Order.MANUAL, -1, 3);
        OrderManager.get(s).cancel(o.id);
        r.check("managerbuy: a cancelled order gets nothing", Supplies.round(p, ACC) == 0 && onWay().isEmpty());

        reset();
        Map<Item, Integer> both = new LinkedHashMap<>();   // each order rounds its own sheets and sets up, as the robots make them
        want.forEach((i, n) -> both.put(i, 2 * n));
        Item first = want.keySet().iterator().next();
        ((Container) lv.getBlockEntity(chest)).setItem(0, new ItemStack(first, want.get(first)));
        order(Order.MANUAL, -1, 3);
        order(Order.MANUAL, -1, 3);
        Supplies.round(p, ACC);
        Map<Item, Integer> got = new HashMap<>(onWay());
        got.merge(first, want.get(first), Integer::sum);
        r.check("managerbuy: two orders share the stock, bought only what both still lack", got.equals(both), "stock + bought " + got + ", wanted " + both);

        String where = Supplies.source(s, item("indcomplex:electronics_enclosure"));
        r.check("managerbuy: for a part nobody sells he says what makes it", where.startsWith("No shop") && where.contains("CNC Press Brake"), where);

        reset();
        OrderManager.get(s).create(ID, Order.MANUAL, -1, "indcomplex:bracket", 2);
        r.check("managerbuy: an order no machine here can make gets nothing", Supplies.round(p, ACC) == 0 && onWay().isEmpty()
                && SupplyData.get(s).peek(ACC).held.values().stream().anyMatch(x -> x.contains("No machine of yours")), SupplyData.get(s).peek(ACC).held.toString());

        reset();
        ContractBoard.Contract c = contract(CONTRACT, 1);
        o = order(Order.QUICK, c.id, c.qty);
        if (r.check("managerbuy: a contract order is taken", o != null)) {
            b0 = bal();
            r.check("managerbuy: a loss-making order waits for approval", Supplies.round(p, ACC) == 0 && bal() == b0
                    && SupplyData.get(s).peek(ACC).held.getOrDefault(o.id, "").startsWith("h|"), SupplyData.get(s).peek(ACC).held.toString());
            List<Row> waits = new ArrayList<>();
            Supplies.waiting(p, ACC, waits);
            for (Row x : waits) net.indcomplex.IndComplex.LOG.info("CHECK managerbuy row: {} | {} | {} | {}", x.title(), x.detail(), x.alert(), x.actions().stream().map(q -> q.label()).toList());
            CompoundTag a = new CompoundTag();
            a.putInt("order", o.id);
            Supplies.press(p, ACC, "sup_ok", a);
            r.check("managerbuy: approved, he buys it", Supplies.round(p, ACC) == expected, "");
        }

        reset();
        BizData bd = BizData.get(s);
        BizData.Biz biz = new BizData.Biz();
        biz.id = BIZ; biz.name = "Check Supplies";
        biz.members.put(ID, BizData.OWNER);
        biz.balance = 1_000_000;
        bd.biz.put(BIZ, biz);
        hire(BACC);
        c = contract(CONTRACT + 1, 1_000_000);
        o = order(Order.QUICK, c.id, c.qty);
        if (r.check("managerbuy: a company's order is taken", o != null)) {
            ManageData.get(s).contracts.put(c.id, BACC);
            hire(ACC);
            b0 = bal();
            r.check("managerbuy: the personal account does not buy for the company", Supplies.round(p, ACC) == 0 && bal() == b0);
            spent = Supplies.round(p, BACC);
            r.check("managerbuy: the company pays, not the person", spent == expected && biz.balance == 1_000_000 - spent && bal() == b0, spent + ", balance " + biz.balance);
        }
    }

    // ---------------------------------------------------------------- what can go wrong
    private void trouble() {
        r.check("managerbuy: never a robot or a plane", !Supplies.allowed(item("indcomplex:welding_robot")) && !Supplies.allowed(item("indcomplex:civil_plane")));
        Container box = (Container) lv.getBlockEntity(chest);

        reset(); hire(ACC);
        order(Order.MANUAL, -1, 3);
        long b0 = bal(), spent = Supplies.round(p, ACC);
        Map<Item, Integer> paid = onWay();
        for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        // the page reads the real clock: make these purchases due now
        for (SupplyData.Parcel x : SupplyData.get(s).parcels) if (x.owner.equals(ID)) x.arrive = Bank.now(s);
        for (SupplyData.Bought x : SupplyData.get(s).of(ACC).bought) x.arrive = Bank.now(s);
        arrive();
        List<Row> rows = new ArrayList<>();
        Supplies.rows(p, ACC, rows);
        r.check("managerbuy: a full chest keeps the goods waiting and the page says so", onWay().equals(paid) && rows.stream().anyMatch(x -> x.detail().contains("Waiting for room")), onWay() + " vs " + paid);
        r.check("managerbuy: nothing is bought again while they wait", Supplies.round(p, ACC) == 0 && b0 - bal() == spent);
        box.clearContent();
        arrive();
        r.check("managerbuy: room again, they go in once", inChest().equals(paid) && onWay().isEmpty(), inChest() + " vs " + paid);

        reset(); hire(ACC);
        order(Order.MANUAL, -1, 3);
        b0 = bal(); spent = Supplies.round(p, ACC);
        lv.setBlock(chest, Blocks.AIR.defaultBlockState(), 3);
        arrive();
        r.check("managerbuy: the chest is gone, the goods wait and are not bought twice", onWay().equals(paid) && Supplies.round(p, ACC) == 0 && b0 - bal() == spent, onWay() + " vs " + paid);
        lv.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        arrive();
        r.check("managerbuy: a chest put back gets them", inChest().equals(paid) && onWay().isEmpty(), inChest() + " vs " + paid);

        reset(); hire(ACC);
        BizData.Biz biz = BizData.get(s).biz.get(BIZ);
        if (biz == null) { r.check("managerbuy: the check's company is there", false); return; }
        hire(BACC);
        Order o = order(Order.MANUAL, -1, 3);
        ManageData m = ManageData.get(s);
        m.made.put(BIZ + "|999999|0", o.id);   // made for a company offer that is not there any more
        long company = biz.balance;
        b0 = bal();
        r.check("managerbuy: an ended company offer's order waits for approval", Supplies.round(p, BACC) == 0 && biz.balance == company
                && SupplyData.get(s).peek(BACC).held.getOrDefault(o.id, "").startsWith("h|"), SupplyData.get(s).peek(BACC).held.toString());
        m.made.remove(BIZ + "|999999|0");
        r.check("managerbuy: crossed off the company's list, the person still does not pay for it", Supplies.round(p, ACC) == 0 && bal() == b0);
    }

    // ---------------------------------------------------------------- the robot uses what was bought
    private Order made;
    private long paidOnce, balOnce;

    private void robotStart() {
        reset(); hire(ACC);
        // the managers' own rounds run beside this check (the company's too): a quick job one takes needs plates of its own,
        // and buying those looked like buying twice
        net.indcomplex.manage.line.OrderLine.noJobsFor = ID;
        made = order(Order.MANUAL, -1, 3);
        balOnce = bal();
        paidOnce = Supplies.round(p, ACC);
        arrive();
    }

    /** A round every 5 s while the robot works, as the manager's own would be; at most 6 minutes. */
    private void robotWatch(int look) {
        boolean over = made == null || made.state.over();
        long again = Supplies.round(p, ACC);
        if (again == 0 && !over && look < 72) { r.after(100, () -> robotWatch(look + 1)); return; }
        r.check("managerbuy: while the robot works with the goods nothing is bought again", again == 0 && balOnce - bal() == paidOnce, "bought again for " + again + " at look " + look + ", " + onWay() + ", " + made.note);
        r.check("managerbuy: the robot finishes the order from what was bought", over && made.state == Order.State.DONE, made.state + " " + made.note + " chest " + inChest());
        clear();
        r.done();
    }

    private ContractBoard.Contract contract(int id, long budget) {
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = id; c.kind = ContractBoard.QUICK; c.state = ContractBoard.S_BIDDING; c.item = ITEM; c.issuer = "meridian_motors";
        c.qty = 3; c.minGrade = -1; c.budget = budget;
        c.closeAt = c.deliverBy = Bank.now(s) + 20 * ContractBoard.DAY;
        ContractBoard.get(s).contracts.add(c);
        return c;
    }
}
