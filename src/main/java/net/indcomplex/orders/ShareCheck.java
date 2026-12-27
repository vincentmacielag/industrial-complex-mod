/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import com.mojang.authlib.GameProfile;
import net.indcomplex.IndComplex;
import net.indcomplex.business.BizData;
import net.indcomplex.chips.ChipJobs;
import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.manage.ManageData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** "/indc check share": the planner goes down to raw material and stays fast; land that touches, land far apart, the haulage firm and what it costs. */
public final class ShareCheck {
    private final Checks.Report r;
    private final ServerLevel ow;
    private final ServerPlayer p;
    private final UUID me;
    private final BlockPos a, b, c;          // factory, next door, far away
    private final List<Claim> land = new ArrayList<>();
    private final Map<Item, Integer> parts = new LinkedHashMap<>();
    private final List<BlockPos> blocks = new ArrayList<>();
    private BlockPos machine, crate, chest, next, shelf;
    private String biz = "";
    private long fee, had;

    private ShareCheck(Checks.Report r) {
        this.r = r; ow = r.server.overworld();
        BlockPos s = ow.getSharedSpawnPos();
        a = new BlockPos((s.getX() >> 4 << 4) - 3200, 200, (s.getZ() >> 4 << 4) + 3200);
        b = a.offset(48, 0, 0); c = a.offset(480, 0, 0);
        p = FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes("share_check".getBytes()), "share_check"));
        me = p.getUUID();
    }

    public static void run(Checks.Report r) {
        planner(r);
        two(r);
        ShareCheck k = new ShareCheck(r);
        k.chunks(true);
        k.step(60, k::build);
    }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> { try { next.run(); } catch (RuntimeException ex) { end(); throw ex; } });
    }

    // ------------------------------------------------------------------ the planner alone
    private static List<Planner.Spot> factories() {
        Set<String> chain = new HashSet<>();
        for (FabRole.Plant p : FabRole.Plant.values()) chain.addAll(FabCrew.chain(p));
        for (var f : ChipJobs.FAMILIES) chain.addAll(up(Prices.item("indcomplex:" + ChipJobs.chipId(f.id()))));
        List<Planner.Spot> out = new ArrayList<>();
        int n = 0;
        for (MachineType t : MachineType.values()) {
            Planner.Spot s = new Planner.Spot();
            s.pos = new BlockPos(n++, 0, 0); s.type = t; s.reachable = true; s.insert = 3; s.baseGrade = 1;
            for (Job j : Jobs.forMachine(t)) if (chain.contains(j.id())) s.jobs.add(j.id());
            if (!s.jobs.isEmpty() || t == MachineType.QUALITY_LAB) out.add(s);
        }
        return out;
    }

    private static Set<String> up(Item goal) {
        Set<String> out = new HashSet<>();
        Set<Item> seen = new HashSet<>();
        Deque<Item> todo = new ArrayDeque<>(List.of(goal));
        while (!todo.isEmpty()) {
            Item i = todo.pop();
            if (seen.add(i)) for (Job j : Planner.jobsFor(i)) {
                out.add(j.id());
                for (Job.Input in : j.inputs()) for (ItemStack s : in.ingredient().getItems()) todo.add(s.getItem());
            }
        }
        return out;
    }

    private static Planner.Ledger stock() {   // a full store of everything these products do not take
        Planner.Ledger l = new Planner.Ledger();
        for (Item i : BuiltInRegistries.ITEM) if (!Prices.idOf(i).startsWith("indcomplex:") && l.stock.size() < 900) l.stock.put(i, 640);
        for (String s : List.of("aluminum_ingot", "copper_ingot", "crude_oil_barrel", "fuel_barrel", "slime_ball")) l.stock.remove(Prices.item(s));
        return l;
    }

    private static void planner(Checks.Report r) {
        List<Planner.Spot> spots = factories();
        List<String> computers = List.of("graphics_card", "laptop", "gaming_desktop", "workstation", "loaded_server_rack");
        Set<String> all = new LinkedHashSet<>(computers);
        for (FabRole.Plant p : FabRole.Plant.values()) all.addAll(p.products);
        for (var f : ChipJobs.FAMILIES) all.add(ChipJobs.chipId(f.id()));
        Map<String, List<String>> old = new LinkedHashMap<>();
        Planner.DEEPEST = 8;
        try { for (String s : computers) old.put(s, wrong(Planner.plan(0, Prices.item("indcomplex:" + s), 4, -1, new Planner.Ledger(), spots, new HashSet<>()), spots)); }
        finally { Planner.DEEPEST = Integer.MAX_VALUE; }
        IndComplex.LOG.info("share: with the old stop at depth 8 these were called raw material: {}", old);
        r.check("proof: the old stop calls parts of the computers raw that the machines make", old.values().stream().filter(l -> !l.isEmpty()).count() >= 4, old);
        Map<String, List<String>> bad = new LinkedHashMap<>();
        StringBuilder times = new StringBuilder();
        double worst = 0;
        for (int warm = 0; warm < 40; warm++) for (String s : all) Planner.plan(0, Prices.item("indcomplex:" + s), 4, -1, stock0, spots, new HashSet<>());
        for (String s : all) {
            Item item = Prices.item("indcomplex:" + s);
            Planner.Ledger[] l = new Planner.Ledger[20];
            for (int i = 0; i < 20; i++) l[i] = stock();
            Planner.Result p = null;
            long[] took = new long[20];   // the middle one of twenty: a pause of the test computer is not the planner
            for (int i = 0; i < 20; i++) { long t0 = System.nanoTime(); p = Planner.plan(0, item, 4, -1, l[i], spots, new HashSet<>()); took[i] = System.nanoTime() - t0; }
            Arrays.sort(took);
            double ms = took[10] / 1e6;
            worst = Math.max(worst, ms);
            times.append(s).append(' ').append(String.format(Locale.ROOT, "%.2f", ms)).append("ms/").append(Planner.tries).append(' ');
            List<String> w = wrong(p, spots);
            if (!w.isEmpty() || !p.noMachine.isEmpty()) bad.put(s, w.isEmpty() ? List.of(p.noMachine.keySet().toString()) : w);
        }
        IndComplex.LOG.info("share: plan time and jobs tried per product: {}", times);
        r.check("no product of any factory calls a part missing that its machines make", bad.isEmpty(), bad);
        r.check("a plan of every product takes under 5 ms with a big stock (worst " + String.format(Locale.ROOT, "%.2f", worst) + " ms)", worst < 5, times);
        Planner.Ledger one = stock();
        long t0 = System.nanoTime();
        for (int i = 0; i < 12; i++) { one.copy(); Planner.plan(i, Prices.item("indcomplex:" + computers.get(i % 5)), 4, -1, one, spots, new HashSet<>()); }
        double ms = (System.nanoTime() - t0) / 1e6;
        r.check("twelve open computer orders are planned in one look under 25 ms (" + String.format(Locale.ROOT, "%.1f", ms) + " ms)", ms < 25, ms);
        // a try that is not taken leaves the stock as it was
        Planner.Ledger l = stock();
        Map<Item, Integer> before = new HashMap<>(l.stock);
        Planner.Result p = Planner.plan(0, Prices.item("indcomplex:laptop"), 4, -1, l, spots, new HashSet<>());
        Map<Item, Integer> took = new HashMap<>();
        before.forEach((i, n) -> { int d = n - l.stock.getOrDefault(i, 0); if (d != 0) took.put(i, d); });
        r.check("only what the chosen way takes is gone from the stock", took.equals(p.takes), took + " / " + p.takes);
    }

    /** Two yards, two lathes: which one gets a step that needs a carbide insert. */
    private static void two(Checks.Report r) {
        Job job = Jobs.get("shaft");
        Map<Item, Integer> goods = new HashMap<>(), with = new HashMap<>();
        for (Job.Input in : job.inputs()) goods.merge(in.ingredient().getItems()[0].getItem(), in.count(), Integer::sum);
        with.putAll(goods);
        Item insert = BuiltInRegistries.ITEM.stream().filter(i -> i instanceof net.indcomplex.machine.MachineItems.InsertItem x && x.level >= job.insertLevel()).findFirst().orElseThrow();
        with.put(insert, 1);
        String none = lathes(job, goods, Map.of(), 0, 0, 0, false, false), far = lathes(job, goods, Map.of(), 0, 1, 0, false, false);
        r.check("the lathe by the material has no insert, the far one has: the far one gets the step", job.insertLevel() > 0 && far.startsWith("far"), far);
        r.check("no insert anywhere: the order says so", none.startsWith("- Needs a "), none);
        String spare = lathes(job, with, Map.of(), 0, 1, 1, false, false), away = lathes(job, goods, Map.of(insert, 1), 0, 0, 1, false, false);
        r.check("a spare insert beside the near lathe: the near one gets the step", spare.startsWith("near"), spare);
        r.check("the spare insert lies by the far lathe: the far one gets the step", away.startsWith("far"), away);
        String runs = lathes(job, goods, Map.of(), 1, 1, 0, true, true), stuck = lathes(job, goods, Map.of(), 1, 1, 0, true, false);
        r.check("the near lathe works: the step waits for it and says so", runs.startsWith("- Waiting for a free "), runs);
        r.check("the near lathe is stuck in a step: the free far one gets the step", stuck.startsWith("far"), stuck);
    }
    private static String lathes(Job job, Map<Item, Integer> near, Map<Item, Integer> far, int ownNear, int ownFar, int spare, boolean busy, boolean soon) {
        List<Planner.Spot> l = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Planner.Spot s = new Planner.Spot();
            s.pos = new BlockPos(i * 500, 0, 0); s.type = MachineType.MANUAL_LATHE; s.reachable = true; s.baseGrade = 1;
            s.insert = (i == 0 ? ownNear : ownFar) * job.insertLevel(); s.around = i == 0 ? near : far; s.busy = i == 0 && busy; s.soon = i == 0 && soon;
            s.jobs.add(job.id());
            l.add(s);
        }
        Planner.Ledger k = new Planner.Ledger();
        near.forEach((i, n) -> k.stock.merge(i, n, Integer::sum)); far.forEach((i, n) -> k.stock.merge(i, n, Integer::sum));
        k.inserts[job.insertLevel()] = spare;
        Planner.Result p = Planner.plan(1, job.output().get(), 1, -1, k, l, new HashSet<>());
        return (p.tasks.size() != 1 ? "-" : p.tasks.get(0).machine().getX() == 0 ? "near" : "far") + " " + String.join(", ", p.problems) + p.waiting;
    }

    private net.indcomplex.world.IndustrialNpc carrier(BlockPos at) {
        var n = net.indcomplex.world.World.NPC.get().create(ow);
        n.setup("machinist_union", "hauler", "steelworker", "Check Carrier", at);
        n.hireWorker(me, Bank.day(r.server), at);
        n.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        n.setNoAi(true);
        ow.addFreshEntity(n);
        Share.forget();
        return n;
    }

    /** Two own plots 40 blocks apart. */
    private void served() {
        BlockPos d = a.offset(0, 0, 72), there = d.offset(20, 0, 28);
        Claim plot = claim(d, 32, "");
        String key = ow.dimension().location() + "|" + there.asLong();
        ShopRegistry.Rec rec = new ShopRegistry.Rec();
        rec.pos = there; rec.owner = me;
        Share.forget();
        boolean before = Share.walk(ow, me, machine, there);
        var one = carrier(a.offset(20, 0, 20));
        boolean empty = Share.walk(ow, me, machine, there);
        ShopRegistry.get(r.server).recs.put(key, rec);
        Share.forget();
        boolean with = Share.walk(ow, me, machine, there);
        boolean loose = Boolean.TRUE.equals(Share.more(ow, me, new HashSet<>(List.of(land.get(0)))).get(plot));
        var two = carrier(d.offset(4, 0, 4));
        boolean own = Share.walk(ow, me, machine, there), far = Share.walk(ow, me, machine, shelf);
        r.check("one carrier serves the machines of a second plot 40 blocks away that has no carrier", one.carriesForOrders() && !before && with, before + " " + with);
        r.check("a plot without machines, or with a carrier of its own, stays a place of its own", !empty && !own && !far, empty + " " + own + " " + far);
        r.check("the loose chests of a second plot still do not count by themselves", loose);
        one.discard(); two.discard();
        ShopRegistry.get(r.server).recs.remove(key);
        land.remove(plot); PropertyData.get(ow).deeds.remove(plot);
        Share.forget();
        // a machine that holds a step but stands still
        ProductionMachineBlockEntity be = (ProductionMachineBlockEntity) ow.getBlockEntity(machine);
        Share.State s = new Share.State();
        r.check("a machine that stands still in its step is waited for a minute, not longer", Share.soon(s, be, true, 100) && Share.soon(s, be, true, 99 + Share.STILL) && !Share.soon(s, be, true, 100 + Share.STILL) && !Share.soon(s, be, false, 5000) && Share.soon(s, be, true, 5001), be.status());
    }
    private static final Planner.Ledger stock0 = new Planner.Ledger();

    /** Missing parts that one of the machines makes. */
    private static List<String> wrong(Planner.Result p, List<Planner.Spot> spots) {
        return p.missing.keySet().stream().filter(i -> Planner.jobsFor(i).stream().anyMatch(j -> spots.stream().anyMatch(s -> s.jobs.contains(j.id())))).map(Prices::idOf).toList();
    }

    // ------------------------------------------------------------------ land
    private void chunks(boolean on) {
        for (BlockPos o : List.of(a, b, c)) for (int x = -1; x <= 3; x++) for (int z = -1; z <= 3; z++) ow.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, on);
    }

    private Claim claim(BlockPos at, int w, String company) {
        Claim k = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
        k.x0 = at.getX(); k.z0 = at.getZ(); k.x1 = k.x0 + w - 1; k.z1 = k.z0 + 31;
        k.owner = me; k.ownerName = "share_check"; k.biz = company;
        PropertyData.get(ow).deeds.add(0, k);
        land.add(k);
        return k;
    }

    private BlockPos set(BlockPos at, net.minecraft.world.level.block.state.BlockState s) { ow.setBlock(at, s, 3); blocks.add(at); return at; }

    private void build() {
        had = EconData.get(r.server).balance(me);
        BizData bd = BizData.get(r.server);
        BizData.Biz co = new BizData.Biz();
        co.id = biz = "share_check"; co.name = "Share Check"; co.members.put(me, BizData.OWNER);
        bd.biz.put(biz, co);
        claim(a, 48, "");
        claim(b, 32, biz);
        claim(c, 32, biz);
        for (BlockPos q : BlockPos.betweenClosed(a.offset(0, -1, 0), a.offset(79, -1, 31))) ow.setBlock(q, Blocks.STONE_BRICKS.defaultBlockState(), 2);
        machine = a.offset(12, 0, 12);
        DevCommands.place(ow, machine, Direction.SOUTH, MachineType.COMPUTER_LINE);
        if (ow.getBlockEntity(machine) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
        crate = set(a.offset(24, 0, 24), Ship.CRATE.get().defaultBlockState());
        if (ow.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = me;
        chest = set(a.offset(6, 0, 24), Blocks.CHEST.defaultBlockState());
        next = set(b.offset(28, 0, 28), Blocks.CHEST.defaultBlockState());   // over 32 blocks from the machine, no machine on that land
        ow.setBlock(c.offset(4, -1, 4), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        shelf = set(c.offset(4, 0, 4), Storage.WALL_SHELF.get().defaultBlockState());
        EconData.get(r.server).rep.put(me, 100000);
        Job job = Jobs.producing(Prices.item("indcomplex:desktop_computer")).orElseThrow();
        for (Job.Input in : job.inputs()) parts.merge(in.ingredient().getItems()[0].getItem(), in.count(), Integer::sum);
        r.check("land that touches is one yard, land far off another", Share.walk(ow, me, machine, next) && !Share.walk(ow, me, machine, shelf));
        Map<Claim, Boolean> more = Share.more(ow, me, new HashSet<>(List.of(land.get(0))));
        r.check("the store next door counts whole, the far one only its shelves", Boolean.FALSE.equals(more.get(land.get(1))) && Boolean.TRUE.equals(more.get(land.get(2))), more.size());
        r.check("a stranger's orders do not see his land", Share.more(ow, UUID.randomUUID(), new HashSet<>(List.of(land.get(0)))).isEmpty());
        UUID guest = UUID.nameUUIDFromBytes("share_guest".getBytes());
        co.members.put(guest, BizData.PARTNER - 1);
        r.check("a plain member of the company does not get its stock into his own orders", land.get(1).isMember(guest) && Share.yard(ow, guest, next) == -1 && Share.yard(ow, me, next) >= 0, land.get(1).isMember(guest));
        co.members.remove(guest);   // land with several members only gives chests on record
        mixed();
        served();
        haul();
    }

    /** A set of parts in more grades than the machine has slots still loads; nothing is lost and no grade gets better. */
    private void mixed() {
        BlockPos at = a.offset(30, 0, 12);
        DevCommands.place(ow, at, Direction.SOUTH, MachineType.BURN_IN_RACK);
        Job job = Jobs.producing(Prices.item("indcomplex:workstation")).orElseThrow();
        if (!(ow.getBlockEntity(at) instanceof ProductionMachineBlockEntity m)) { r.check("a burn-in rack stands", false); return; }
        m.hold(); m.remoteRun(job.id(), 1);
        int stacks = 0, given = 0, in = 0;
        for (Job.Input i : job.inputs()) for (int k = 0; k < i.count(); k++) {
            ItemStack s = new ItemStack(i.ingredient().getItems()[0].getItem());
            s.set(net.indcomplex.machine.Machines.GRADE.get(), k % 3);
            if (k < 3) stacks++;
            given++;
            in += 1 - net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(m.automationHandler(), s, false).getCount();
        }
        int held = 0;
        for (int s : ProductionMachineBlockEntity.STOCK) held += m.inv.getStackInSlot(s).getCount();
        r.check(stacks + " different stacks for one workstation go into " + ProductionMachineBlockEntity.STOCK.length + " slots, all " + given + " pieces", in == given && held == given && job.inputs().stream().allMatch(i -> m.count(i) == i.count()), in + " in, " + held + " held");
        for (int s = 0; s < m.inv.getSlots(); s++) m.inv.setStackInSlot(s, ItemStack.EMPTY);
        // bought and own pieces mixed: all go in, and no bought piece loses its mark
        int bought = 0, marked = 0;
        in = 0;
        for (Job.Input i : job.inputs()) for (int k = 0; k < i.count(); k++) {
            Item x = i.ingredient().getItems()[0].getItem();
            ItemStack s = k % 2 == 0 ? net.indcomplex.managerbuy.Supplies.importsForCheck(x, 1) : new ItemStack(x);
            if (net.indcomplex.managerbuy.Supplies.isImport(s)) bought++; else s.set(net.indcomplex.machine.Machines.GRADE.get(), k % 3);
            in += 1 - net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(m.automationHandler(), s, false).getCount();
        }
        for (int s : ProductionMachineBlockEntity.STOCK) if (net.indcomplex.managerbuy.Supplies.isImport(m.inv.getStackInSlot(s))) marked += m.inv.getStackInSlot(s).getCount();
        r.check("bought and own parts for one workstation go in together, none loses its import mark", in == given && marked >= bought && bought > 0, in + " of " + given + " in, " + bought + " bought, " + marked + " marked");
        for (int s = 0; s < m.inv.getSlots(); s++) m.inv.setStackInSlot(s, ItemStack.EMPTY);
    }

    private int count(Item i) {
        int n = 0;
        for (BlockPos q : List.of(crate, chest, next, shelf)) if (ow.getBlockEntity(q) instanceof Container k) n += k.countItem(i);
        for (Share.Haul h : Share.Hauls.get(r.server).list) if (h.owner.equals(me)) for (ItemStack s : h.goods) if (s.is(i)) n += s.getCount();
        if (ow.getBlockEntity(machine) instanceof ProductionMachineBlockEntity pm) for (int s = 0; s < pm.inv.getSlots(); s++) if (pm.inv.getStackInSlot(s).is(i)) n += pm.inv.getStackInSlot(s).getCount();
        return n;
    }
    private boolean whole() { return parts.entrySet().stream().allMatch(e -> count(e.getKey()) == e.getValue()); }
    private void put(BlockPos at, Map<Item, Integer> what) {
        Container k = (Container) ow.getBlockEntity(at);
        int slot = 0;
        for (var e : what.entrySet()) { while (!k.getItem(slot).isEmpty()) slot++; k.setItem(slot, new ItemStack(e.getKey(), e.getValue())); }
    }

    private Order order;
    private final Share.State st = new Share.State();
    private Task task;

    /** The truck itself, on real chests and money, with the task of an order as the planner gives it. */
    private void haul() {
        OrderManager om = OrderManager.get(r.server);
        put(shelf, parts);
        order = new Order();
        order.id = OrderData.get(r.server).nextId++; order.owner = me; order.kind = Order.MANUAL; order.item = "indcomplex:desktop_computer"; order.qty = 1;
        OrderData.get(r.server).orders.put(order.id, order);
        Job job = Jobs.producing(Prices.item(order.item)).orElseThrow();
        List<ItemStack> in = new ArrayList<>();
        parts.forEach((i, n) -> in.add(new ItemStack(i, n)));
        task = new Task(order.id + ":" + job.id() + ":" + machine.asLong(), order.id, job.id(), machine, 1, in, 0, job.result());
        om.lookFor(me, Set.of(chest, next, shelf), ow);
        List<ProductionMachineBlockEntity> ms = List.of((ProductionMachineBlockEntity) ow.getBlockEntity(machine));
        Share.name(st, ow, me, ms, List.of(chest, next, shelf), 1);
        r.check("two yards are seen", st.split);
        r.check("the step does not start while its material is far away", !Share.ready(om, ow, me, task));
        Bank.deposit(p, 50_000, "check");
        long money = Bank.balance(p);
        Share.send(om, ow, me, List.of(order), st, List.of(task));
        String wait = st.waits.getOrDefault(order.id, "");
        r.check("without a Manager nothing leaves, and the card names the fee and what to do", whole() && Bank.balance(p) == money && wait.startsWith("Too far to carry: ") && wait.contains("$") && wait.contains("hire one"), wait);
        ManageData.Hire h = new ManageData.Hire();
        h.id = 1; h.role = StaffRole.MANAGER.name(); h.name = "Check"; h.lastDay = Bank.day(r.server);
        ManageData.get(r.server).of("p:" + me).staff.add(h);
        Share.send(om, ow, me, List.of(order), st, List.of(task));
        Share.Hauls d = Share.Hauls.get(r.server);
        List<Share.Haul> mine = d.list.stream().filter(x -> x.owner.equals(me)).toList();
        fee = mine.isEmpty() ? 0 : mine.get(0).fee;
        r.check("with a Manager one truck takes all of it for the firm's fee ($" + fee + ")", mine.size() == 1 && fee > 0 && Bank.balance(p) == money - fee && whole() && ((Container) ow.getBlockEntity(shelf)).isEmpty(), mine.size() + " " + (money - Bank.balance(p)) + " " + st.waits);
        if (mine.isEmpty()) { end(); return; }
        Share.send(om, ow, me, List.of(order), st, List.of(task));
        r.check("what is on the road is not sent or paid twice", Bank.balance(p) == money - fee && d.list.stream().filter(x -> x.owner.equals(me)).count() == 1);
        // over a restart
        Share.Hauls again = Share.Hauls.load(d.save(new net.minecraft.nbt.CompoundTag(), r.server.registryAccess()), r.server.registryAccess());
        Share.Haul was = mine.get(0), now = again.list.stream().filter(x -> x.owner.equals(me)).findFirst().orElseThrow();
        r.check("a restart keeps the truck and its load", now.goods.size() == was.goods.size() && now.arrive == was.arrive && now.to.equals(was.to) && now.goods.stream().mapToInt(ItemStack::getCount).sum() == was.goods.stream().mapToInt(ItemStack::getCount).sum());
        d.list.remove(was); d.list.add(now);
        Share.arrive(om, ow);
        r.check("it is not there before its time", d.list.contains(now) && now.arrive - Bank.now(r.server) > 1200, now.arrive - Bank.now(r.server));
        om.cancel(order.id);   // cancelled while the truck is on the road
        // no room: it waits
        Container full = (Container) ow.getBlockEntity(chest), other = (Container) ow.getBlockEntity(next);
        for (int i = 0; i < full.getContainerSize(); i++) full.setItem(i, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        for (int i = 0; i < other.getContainerSize(); i++) other.setItem(i, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        now.arrive = Bank.now(r.server) - 1;
        om.lookFor(me, Set.of(chest, next, shelf), ow);
        Share.arrive(om, ow);
        r.check("with no room there it waits, nothing is dropped", d.list.contains(now) && whole());
        full.clearContent(); other.clearContent();
        Share.arrive(om, ow);
        boolean at = parts.entrySet().stream().allMatch(e -> full.countItem(e.getKey()) + other.countItem(e.getKey()) == e.getValue());
        r.check("the order was cancelled on the way: the goods still arrive, every item once", at && whole() && d.list.stream().noneMatch(x -> x.owner.equals(me)));
        r.check("now the step can start", Share.ready(om, ow, me, task));
        // the daily limit
        full.clearContent(); other.clearContent();
        put(shelf, parts);
        order.state = Order.State.PLANNING;
        money = Bank.balance(p);
        net.indcomplex.managerbuy.SupplyLink.limitForCheck(r.server, "p:" + me, 10);
        Share.send(om, ow, me, List.of(order), st, List.of(task));
        r.check("over the Manager's daily limit nothing leaves and it says so", whole() && Bank.balance(p) == money && st.waits.getOrDefault(order.id, "").contains("daily limit"), st.waits);
        // the first order's account has no Manager, the second one's has: the second sends the truck
        net.indcomplex.managerbuy.SupplyLink.limitForCheck(r.server, "p:" + me, -1);
        Order poor = new Order();
        poor.id = OrderData.get(r.server).nextId++; poor.owner = me; poor.kind = Order.MANUAL; poor.item = order.item; poor.qty = 1; poor.contractId = 1_999_999_999;
        ManageData.get(r.server).contracts.put(poor.contractId, "b:" + biz);
        OrderData.get(r.server).orders.put(poor.id, poor);
        Task poorTask = new Task(poor.id + ":" + job.id() + ":" + machine.asLong(), poor.id, job.id(), machine, 1, in, 0, job.result());
        Share.send(om, ow, me, List.of(poor, order), st, List.of(poorTask, task));
        long trucks = d.list.stream().filter(x -> x.owner.equals(me) && x.order == order.id).count();
        r.check("an order without a Manager does not hold up the truck of the next one, and says why it waits itself", trucks == 1 && whole() && Bank.balance(p) < money && st.waits.getOrDefault(poor.id, "").contains("hire one") && !st.waits.containsKey(order.id), trucks + " " + (money - Bank.balance(p)) + " " + st.waits);
        OrderData.get(r.server).orders.remove(poor.id);
        ManageData.get(r.server).contracts.remove(poor.contractId);
        end();
    }

    private void end() {
        OrderData.get(r.server).orders.remove(order == null ? -1 : order.id);
        OrderManager.get(r.server).dropFor(me);
        Share.Hauls.get(r.server).list.removeIf(x -> x.owner.equals(me));
        ManageData.get(r.server).accounts.remove("p:" + me);
        net.indcomplex.managerbuy.SupplyLink.limitForCheck(r.server, "p:" + me, -1);
        BizData.get(r.server).biz.remove(biz);
        for (BlockPos q : blocks) { if (ow.getBlockEntity(q) instanceof Container k) k.clearContent(); ow.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16); }
        for (BlockPos q : BlockPos.betweenClosed(a.offset(0, -1, 0), a.offset(79, 8, 31))) if (!ow.isEmptyBlock(q)) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
        ow.setBlock(c.offset(4, -1, 4), Blocks.AIR.defaultBlockState(), 2);
        if (machine != null) ShopRegistry.get(r.server).recs.remove(ow.dimension().location() + "|" + machine.asLong());
        PropertyData.get(ow).deeds.removeAll(land);
        EconData.get(r.server).add(me, had - EconData.get(r.server).balance(me), "check", Bank.day(r.server));
        Share.forget();
        chunks(false);
        r.done();
    }
}
