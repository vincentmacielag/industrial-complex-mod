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
import net.indcomplex.chips.Chips;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.manage.AwayChunks;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * "/indc check fabline": the hired crew makes 64 logic chips from raw supplies on a whole line in empty air far from spawn, through a
 * restart of the crew, a power cut and a broken machine, with every item counted; then the Manager's part in time away.
 */
final class FabLineCheck {
    private final Checks.Report r;
    private final ServerLevel ow;
    private final BlockPos o, supply, crate;
    private final ServerPlayer p;
    private final Claim c, c2;
    private final Map<BlockPos, MachineType> machines = new LinkedHashMap<>();
    private final Map<Item, Integer> raw = new LinkedHashMap<>();
    private final Map<Item, Integer> batch = new LinkedHashMap<>();
    private long had;
    private int faults;
    private Order order;
    private boolean power;

    private static final int RX = 34, RZ = 20;

    /** Nothing in the chest: one press of Buy missing parts has to bring all of it, silicon as quartz and coal for the arc furnace. */
    private final boolean buys;
    private int again;

    /** 0421: the crew makes the fab supplies itself, so plain material is bought; false = as in a fab that cannot: the finished supplies are. */
    private final boolean site;
    private final String family;
    private final int qty;
    private boolean onWay;
    /** Notes after the one purchase that still ask for a press. */
    private String asks = "";

    private FabLineCheck(Checks.Report r, ServerLevel ow, boolean buys, String family, int qty, boolean site) {
        this.site = site;
        this.r = r; this.ow = ow; this.buys = buys; this.family = family; this.qty = qty;
        if (buys) faults = 7;
        BlockPos s = ow.getSharedSpawnPos();
        o = new BlockPos(s.getX() + 3000, 200, s.getZ() + 3000);   // away from spawn: town power would keep the line alive through the cut
        supply = o.offset(-3, 0, 0); crate = o.offset(3, 0, 0);
        p = FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes("fabline".getBytes()), "fabline"));
        c = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
        c2 = new Claim(Claim.Kind.DEED, PropertyData.get(ow).nextDeed++);
    }

    static void start(Checks.Report r) { start(r, false, "logic", 64, true); }
    static void start(Checks.Report r, String family, int qty, boolean site) { start(r, true, family, qty, site); }
    private boolean logic() { return family.equals("logic"); }

    private static void start(Checks.Report r, boolean buys, String family, int qty, boolean site) {
        if (!Floor.on() || !net.indcomplex.core.Lanes.on("robots") || !net.indcomplex.core.Lanes.on("chips")) { r.check("switched off on this server, not run", true); r.done(); return; }
        FabLineCheck f = new FabLineCheck(r, r.server.overworld(), buys, family, qty, site);
        r.limit(site && buys ? 84_000 : 44_000);
        f.chunks(true);
        f.step(100, f::build);
    }

    private void chunks(boolean on) {
        for (int x = (o.getX() - RX) >> 4; x <= (o.getX() + RX) >> 4; x++)
            for (int z = (o.getZ() - RZ) >> 4; z <= (o.getZ() + RZ) >> 4; z++) ow.setChunkForced(x, z, on);
    }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> {
            try { next.run(); }
            catch (RuntimeException ex) { end(); throw ex; }
        });
    }

    private void build() {
        if (!r.check("line: the air over spawn is empty", BlockPos.betweenClosedStream(o.offset(-RX, -1, -RZ), o.offset(RX, 7, RZ)).allMatch(ow::isEmptyBlock))) { chunks(false); r.done(); return; }
        net.indcomplex.chips.FabSite.offForCheck = !site;
        power = Chips.powerForCheck(true);
        had = Bank.balance(p);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, -1, -RZ), o.offset(RX, -1, RZ))) ow.setBlock(b, Blocks.STONE_BRICKS.defaultBlockState(), 2);
        c.x0 = o.getX() - RX; c.z0 = o.getZ() - RZ; c.x1 = o.getX() + RX; c.z1 = o.getZ() + RZ;
        c.owner = p.getUUID(); c.ownerName = "fabline";
        // two claims side by side, the machines over both: one crew has to run them all
        c2.x0 = o.getX() + 1; c2.z0 = c.z0; c2.x1 = c.x1; c2.z1 = c.z1; c2.owner = c.owner; c2.ownerName = c.ownerName; c.x1 = o.getX();
        PropertyData.get(ow).deeds.add(0, c);
        PropertyData.get(ow).deeds.add(1, c2);
        MachineType[] types = {MachineType.HEAT_OVEN, MachineType.CNC_LATHE, MachineType.PRESS_BRAKE, MachineType.CRYSTAL_PULLER, MachineType.WAFER_SAW,
                MachineType.WAFER_LINE, MachineType.LITHOGRAPHY_CELL, MachineType.PROCESS_CLUSTER, MachineType.QUALITY_LAB, MachineType.ASSEMBLY_TEST_LINE};
        for (int i = 0; i < types.length; i++) {
            BlockPos at = o.offset(-24 + 12 * (i % 5), 0, i < 5 ? -10 : 10);
            machines.put(at, types[i]);
            place(at, types[i]);
        }
        ow.setBlock(supply, Blocks.CHEST.defaultBlockState(), 3);
        ow.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        if (ow.getBlockEntity(crate) instanceof ShipCrateBE sc) sc.owner = p.getUUID();
        // the raw supplies of 64 logic chips, from the recipes themselves: what no job here makes is bought
        Map<String, Integer> runs = new LinkedHashMap<>();
        for (String id : List.of("quartz_crucible", "silicon_ingot", "sawn_wafer", "silicon_wafer", "logic_mask_set", "logic_patterned_wafer",
                "logic_device_wafer", buys && site ? "sputter_target_fab" : "sputter_target", "logic_wafer", "logic_die_tray")) runs.put(id, 1);
        runs.put("polysilicon_rod", 2); runs.put("lead_frame", 4); runs.put("logic_chip", 4);
        Set<Item> made = new HashSet<>();
        for (String id : runs.keySet()) made.add(Jobs.get(id).output().get());
        for (var e : runs.entrySet()) for (Job.Input in : Jobs.get(e.getKey()).inputs()) {
            Item item = in.ingredient().getItems()[0].getItem();
            if (!made.contains(item)) raw.merge(item, in.count() * e.getValue(), Integer::sum);
        }
        Container chest = (Container) ow.getBlockEntity(supply);
        int slot = 0;
        if (buys && site) {   // each supply from its own on-site job, batches rounded up once
            for (boolean more = true; more; ) {
                more = false;
                for (Item i : List.copyOf(raw.keySet())) {
                    var way = Jobs.SITE.stream().map(Jobs::get).filter(j -> j.output().get().asItem() == i).findFirst().orElse(null);
                    if (way == null) continue;
                    int times = (raw.remove(i) + way.outCount() - 1) / way.outCount();
                    batch.put(i, way.outCount());
                    for (Job.Input in : way.inputs()) raw.merge(in.ingredient().getItems()[0].getItem(), in.count() * times, Integer::sum);
                    more = true;
                }
            }
        } else if (buys) {
            int mg = raw.remove(item("metallurgical_silicon"));
            raw.merge(net.minecraft.world.item.Items.QUARTZ, 4 * mg, Integer::sum);
            raw.merge(net.minecraft.world.item.Items.COAL, 2 * mg, Integer::sum);
        } else for (var e : raw.entrySet())
            for (int left = e.getValue(); left > 0; left -= e.getKey().getDefaultMaxStackSize())
                chest.setItem(slot++, new ItemStack(e.getKey(), Math.min(left, e.getKey().getDefaultMaxStackSize())));
        if (!buys) chest.setItem(slot++, new ItemStack(Machines.CARBIDE_INSERT.get(), 4));
        EconData.get(r.server).rep.put(p.getUUID(), 100000);
        Bank.deposit(p, buys ? 1_000_000 : 10_000, "check");
        step(20, this::hire);
    }

    private void place(BlockPos at, MachineType t) {
        DevCommands.place(ow, at, Direction.SOUTH, t);
        if (ow.getBlockEntity(at) instanceof ProductionMachineBlockEntity be) ShopRegistry.touchNow(be);
    }

    private Places.Place here() { return Places.find(p, "c:DEED:" + c.id); }

    private void hire() {
        CompoundTag all = new CompoundTag();
        all.putLong("shown", FabRole.Plant.CHIP.roles().stream().mapToLong(x -> x.wage).sum());
        if (!r.check("line: the crew is hired", Places.press(p, here(), "floor:all", all).ok() && Floor.crew(p, here()).size() == 5)) { end(); return; }
        step(20, () -> {
            CompoundTag make = new CompoundTag();
            make.putString("item", "indcomplex:" + family + "_chip");
            make.putInt("qty", qty);
            boolean ok = Places.press(p, here(), "floor:make", make).ok();
            order = OrderManager.get(r.server).orders(p.getUUID()).stream().filter(x -> !x.state.over()).findFirst().orElse(null);
            if (!r.check("line: " + qty + " " + family + " chips are ordered from the page", ok && order != null && order.qty == qty)) { end(); return; }
            if (buys) step(60, () -> {
                r.check("fabbuy: the order names what is missing and the button to press", order.note.contains("Missing: ") && order.note.contains("Press Buy missing parts") && !order.note.contains("No manager") && !order.note.contains("no machine makes it") && !order.note.matches(".*You need an? .* for order #.*"), order.note);
                r.check("fabbuy: the note names a machine that beats an import only where there is an import", site || !family.equals("memory") ? !order.note.contains("than the import") || !site : order.note.contains(" would make the Package Substrate cheaper than the import."), order.note);
                if (logic() && !site) furnace();
                else if (site) loaded(() -> { if (once()) go(); else end(); });
                else if (once()) go(); else end();
            });
            else { away(); go(); }
        });
    }

    /** 0421: right after the crew was loaded it has not looked at its machines yet: nothing is bought then, least of all what it makes itself. */
    private void loaded(Runnable next) {
        List<CompoundTag> saved = new ArrayList<>();
        for (IndustrialNpc n : people()) {
            CompoundTag t = new CompoundTag();
            n.saveWithoutId(t);
            saved.add(t);
            n.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        }
        step(10, () -> {
            for (CompoundTag t : saved) {
                IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(ow);
                n.load(t);
                ow.addFreshEntity(n);
            }
            step(4, () -> {
                long b0 = Bank.balance(p);
                var a = net.indcomplex.managerbuy.PartsNow.auto(p, order, 1_000_000);
                var b = net.indcomplex.managerbuy.PartsNow.press(p, order);
                r.check("fabbuy: just after loading, before the crew has looked at its machines, nothing is bought and it says why", a.paid() == 0 && Bank.balance(p) == b0 && !b.ok() && b.text().contains("just starting work"), a + " | " + b.text());
                step(60, next);
            });
        });
    }

    private void go() {
        // the line takes some 20 minutes of game time: run the ticks as fast as they go (every tick is still played), end() stops it
        r.server.tickRateManager().requestGameToSprint(1_500_000);
        step(5, () -> watch(0));
    }

    /** One press for the price, one to pay: everything the order needs is then on the way. */
    private boolean once() {
        long b0 = Bank.balance(p);
        var ask = net.indcomplex.managerbuy.PartsNow.press(p, order);
        int from = order.note.indexOf("Missing: "), to = from < 0 ? -1 : order.note.indexOf(". ", from);
        List<String> other = new ArrayList<>();
        if (to > 0) for (String x : order.note.substring(from + 9, to).split(", ")) if (!ask.text().contains(x.replaceFirst(" ", "x "))) other.add(x);
        r.check("fabbuy: the order's note names the parts the button buys", to > 0 && other.isEmpty(), other + " | " + order.note);
        boolean free = Bank.balance(p) == b0;
        var paid = net.indcomplex.managerbuy.PartsNow.press(p, order);
        net.indcomplex.IndComplex.LOG.info("fabbuy {} asked: {} | paid {}: {}", family, ask.text(), b0 - Bank.balance(p), paid.text());
        String said = ask.text();
        if (site) {
            List<String> done = new ArrayList<>();
            for (Item i : Jobs.SITE.stream().map(j -> Jobs.get(j).output().get().asItem()).distinct().toList()) if (said.contains("x " + net.indcomplex.economy.Prices.nice(net.indcomplex.economy.Prices.idOf(i)))) done.add(i.toString());
            r.check("fabbuy: the crew makes the supplies, so only their plain material is bought and nothing is imported", done.isEmpty() && !said.contains("(import)"), done + " | " + said);
            if (logic()) {
                List<String> wrong = new ArrayList<>();
                for (var e : raw.entrySet()) if (!said.contains(e.getValue() + "x " + net.indcomplex.economy.Prices.nice(net.indcomplex.economy.Prices.idOf(e.getKey())))) wrong.add(e.toString());
                r.check("fabbuy: exactly the plain material the recipes add up to", wrong.isEmpty() && said.substring(0, said.indexOf(": ")).split(", ").length == raw.size(), wrong + " | " + said);
            }
        } else r.check("fabbuy: without the on-site jobs the finished supplies are bought", said.contains("x " + net.indcomplex.economy.Prices.nice("indcomplex:photoresist")) && !said.contains("Slime"), said);
        paid(b0 - Bank.balance(p));
        return r.check("fabbuy: one purchase names and buys all of it, nothing left open", ask.ok() && free && paid.ok() && b0 > Bank.balance(p) && !paid.text().contains("Still open"), ask.text() + " | " + paid.text());
    }

    /** What the parts cost against what the best buyer pays today for the chips. */
    private void paid(long cost) {
        long day = Bank.day(r.server), pay = Math.round(net.indcomplex.economy.Prices.topAny("indcomplex:" + family + "_chip", day) * qty);
        net.indcomplex.IndComplex.LOG.info("CHIPTABLE {} {} | {} | parts {} | buyer pays {} | crew a day {}", qty, family, site ? "made on site" : "bought", cost, pay, FabRole.Plant.CHIP.roles().stream().mapToLong(x -> x.wage).sum());
        spent = cost; gets = pay;
        if (site) r.check("fabbuy: the chips sell for more than their parts cost", cost > 0 && pay > cost, cost + " / " + pay);
    }
    private long spent, gets;

    /** Parts and the crew's wages for the time this one order took: does it still earn? */
    private void wages(int ticks) {
        long wage = Math.round(FabRole.Plant.CHIP.roles().stream().mapToLong(x -> x.wage).sum() * (ticks / 24000.0));
        net.indcomplex.IndComplex.LOG.info("CHIPTABLE {} {} | {} | wages for {} ticks {} | left over {}", qty, family, "made on site", ticks, wage, gets - spent - wage);
        // 0421: what an order of this many pays at the least: the customers' and the board's lowest budget, won against the lowest a rival ever bids (72 %)
        String id = "indcomplex:" + family + "_chip";
        long now = Bank.now(r.server), board = net.indcomplex.economy.Contracts.leastBudget(id, qty, now);
        long client = net.indcomplex.clients.Clients.on() ? Math.round(net.indcomplex.clients.ClientMath.stdUnit(id, Bank.day(r.server), true) * qty) : 0;
        long won = Math.round((board == 0 ? client : client == 0 ? board : Math.min(board, client)) * 0.72);
        net.indcomplex.IndComplex.LOG.info("CHIPTABLE {} {} | order pay at least: board {}, customer {}, won at {} | parts {} | wages {} | left {}", qty, family, board, client, won, spent, wage, won - spent - wage);
        r.check("fabbuy: the lowest order of " + qty + " " + family + " chips pays its parts and the whole crew for all its time, with a tenth left", won * 0.9 >= spent + wage, won + " - " + spent + " - " + wage);
        long day = FabRole.Plant.CHIP.roles().stream().mapToLong(x -> x.wage).sum();
        // the whole crew paid for this one order alone comes out about even (the log line above); it must carry its parts and a crew day
        if (family.equals("memory")) r.check("fabbuy: 48 memory chips earn more than their parts and a crew day", gets > spent + day, gets + " - " + spent + " - " + day);
    }

    /** Without an arc furnace the silicon is an import; with one its quartz and coal are bought. */
    private void furnace() {
        var none = net.indcomplex.managerbuy.PartsNow.press(p, order);
        r.check("fabbuy: without an arc furnace the silicon itself is imported", none.text().contains("Metallurgical Silicon (import)") && !none.text().contains("Quartz to"), none.text());
        Container chest = (Container) ow.getBlockEntity(supply);
        chest.setItem(0, new ItemStack(net.minecraft.world.item.Items.QUARTZ, 64)); chest.setItem(1, new ItemStack(net.minecraft.world.item.Items.COAL, 64));
        var lies = net.indcomplex.managerbuy.PartsNow.auto(p, order, 0);   // no amount: it only names what it would buy
        chest.clearContent();
        r.check("fabbuy: the same with its quartz and coal in the chest", lies.paid() == 0 && lies.why().contains("still to buy: ") && lies.why().contains("x Metallurgical Silicon"), lies);
        var gears = OrderManager.get(r.server).create(p.getUUID(), net.indcomplex.orders.Order.MANUAL, -1, "indcomplex:spur_gear_set", 4);
        step(60, () -> {
            var no = net.indcomplex.managerbuy.PartsNow.press(p, gears);
            r.check("fabbuy: no machine for the ordered part: the note does not name the button, which buys nothing", !no.ok() && no.text().contains("Nothing was bought") && gears.note.contains("You need a") && !gears.note.contains("Press Buy"), gears.note + " | " + no.text());
            // imported gear sets are no finished gear sets
            chest.setItem(0, net.indcomplex.managerbuy.Supplies.importsForCheck(item("spur_gear_set"), 4));
            step(60, () -> {
                r.check("fabbuy: imported pieces of the ordered part do not count as made", gears.state == net.indcomplex.orders.Order.State.BLOCKED && count(item("spur_gear_set")) == 4 && ((Container) ow.getBlockEntity(crate)).isEmpty(), gears.state + ": " + gears.note);
                chest.clearContent();
                OrderManager.get(r.server).cancel(gears.id);
                arc();
            });
        });
    }

    private void arc() {
        BlockPos arc = o.offset(-14, 0, 0);
        var st = net.indcomplex.metals.Metals.ARC.get().defaultBlockState().setValue(net.indcomplex.machine.MultiblockControllerBlock.FACING, Direction.SOUTH);
        ow.setBlock(arc, st, 3);
        net.indcomplex.metals.Metals.ARC.get().setPlacedBy(ow, arc, st, null, ItemStack.EMPTY);
        step(100, () -> { if (buy()) go(); else end(); });
    }

    private static Item item(String path) { return net.indcomplex.economy.Prices.item("indcomplex:" + path); }

    private boolean buy() {
        // a second order behind the first, both without a cutting insert: each names it, the manager buys one for both
        OrderManager om = OrderManager.get(r.server);
        var second = om.create(p.getUUID(), net.indcomplex.orders.Order.MANUAL, -1, "indcomplex:logic_chip", 16);
        if (!r.check("fabbuy: a second order is taken", second != null)) return false;
        String later = net.indcomplex.managerbuy.PartsNow.press(p, second).text();
        r.check("fabbuy: the later of two orders names the cutting insert too", later.contains("1x Carbide Insert"), later);
        long before = Bank.balance(p);
        int tips = net.indcomplex.managerbuy.Supplies.insertsOfARound(p, order);
        r.check("fabbuy: the hired manager buys one cutting insert for both orders", tips == 1 && Bank.balance(p) < before, tips + " bought");
        Bank.deposit(p, before - Bank.balance(p), "check");
        var some = net.indcomplex.managerbuy.PartsNow.auto(p, second, 300);
        r.check("fabbuy: the daily purchase buys what its amount allows and names the rest", some.paid() > 0 && some.paid() <= 300 && before - Bank.balance(p) == some.paid() && some.why().contains("still to buy: "), some);
        var next = net.indcomplex.managerbuy.PartsNow.auto(p, second, 0);
        r.check("fabbuy: the next round, with nothing left of the amount, still names the rest", next.paid() == 0 && next.why().contains("still to buy: ") && next.why().contains("x "), next);
        net.indcomplex.managerbuy.Supplies.forget(r.server, p.getUUID(), "p:" + p.getUUID());
        Bank.deposit(p, before - Bank.balance(p), "check");
        long b0 = Bank.balance(p);
        var ask = net.indcomplex.managerbuy.PartsNow.press(p, order);
        net.indcomplex.IndComplex.LOG.info("fabbuy asked: {}", ask.text());
        boolean all = ask.ok() && ask.text().contains("Carbide Insert");
        for (var e : raw.entrySet()) all &= ask.text().contains(e.getValue() + "x " + net.indcomplex.economy.Prices.nice(net.indcomplex.economy.Prices.idOf(e.getKey())));
        r.check("fabbuy: the first press names every part with its number and takes no money, for an owner who met no shop", all && Bank.balance(p) == b0, ask.text());
        var paid = net.indcomplex.managerbuy.PartsNow.press(p, order);
        net.indcomplex.IndComplex.LOG.info("fabbuy paid {}: {}", b0 - Bank.balance(p), paid.text());
        paid(b0 - Bank.balance(p));
        later = net.indcomplex.managerbuy.PartsNow.press(p, second).text();
        r.check("fabbuy: with that insert on its way the later order asks for no other", !later.contains("Insert"), later);
        om.cancel(second.id);
        return r.check("fabbuy: the second press pays the price that was named", paid.ok() && b0 > Bank.balance(p) && ask.text().contains(net.indcomplex.economy.Money.fmt(b0 - Bank.balance(p)) + "."), paid.text());
    }

    private void away() {
        ManageData d = ManageData.get(r.server);
        String account = net.indcomplex.manage.Away.of(p.getUUID(), "");
        Long crateHad = d.crates.get(account);
        d.crates.put(account, crate.asLong());
        ChunkPos at = new ChunkPos(crate);
        r.check("away: without a manager nothing of the fab is kept loaded", !AwayChunks.planForCheck(r.server).contains(at));
        ManageData.Account a = d.of(account);
        ManageData.Hire h = new ManageData.Hire();
        h.id = d.nextId++; h.role = StaffRole.MANAGER.name(); h.name = "Check"; h.lastDay = net.indcomplex.core.Days.of(ow);
        a.staff.add(h);
        a.auto = false;
        Set<ChunkPos> held = AwayChunks.planForCheck(r.server);
        long in = machines.keySet().stream().filter(b -> held.contains(new ChunkPos(b))).count();
        r.check("away: with a manager the crate and " + in + " of " + machines.size() + " machines are kept loaded", held.contains(at) && in > 0, held.size() + " chunks");
        d.accounts.remove(account);
        if (crateHad == null) d.crates.remove(account); else d.crates.put(account, crateHad);
        d.setDirty();
    }

    private AABB box() { return new AABB(o).inflate(RX + 2, 12, RZ + 2); }

    private List<IndustrialNpc> people() { return ow.getEntitiesOfClass(IndustrialNpc.class, box(), Entity::isAlive); }

    private int count(Item i) {
        int n = ow.getEntitiesOfClass(ItemEntity.class, box(), e -> e.isAlive() && e.getItem().is(i)).stream().mapToInt(e -> e.getItem().getCount()).sum();
        for (BlockPos b : new BlockPos[]{supply, crate})
            if (ow.getBlockEntity(b) instanceof Container k) for (int s = 0; s < k.getContainerSize(); s++) if (k.getItem(s).is(i)) n += k.getItem(s).getCount();
        for (BlockPos b : machines.keySet()) {
            if (!(ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m)) continue;
            for (int s = 0; s < m.inv.getSlots(); s++) if (m.inv.getStackInSlot(s).is(i)) n += m.inv.getStackInSlot(s).getCount();
            for (ItemStack s : m.waitingParts()) if (s.is(i)) n += s.getCount();
            if (m.inspecting().is(i)) n += m.inspecting().getCount();
        }
        for (IndustrialNpc w : people()) if (w.getMainHandItem().is(i)) n += w.getMainHandItem().getCount();
        return n;
    }

    private BlockPos running(MachineType t) {
        for (var e : machines.entrySet())
            if (e.getValue() == t && ow.getBlockEntity(e.getKey()) instanceof ProductionMachineBlockEntity m && m.status() == ProductionMachineBlockEntity.Status.WORKING && m.progressTicks() > 0) return e.getKey();
        return null;
    }

    private String where() {
        StringBuilder b = new StringBuilder("order " + order.state + ": " + order.note + " | chips " + count(chip()) + " | left:");
        for (Item i : raw.keySet()) { int n = count(i); if (n != 0) b.append(' ').append(n).append(' ').append(i); }
        for (IndustrialNpc n : people()) b.append(" | ").append(n.role()).append(": ").append(net.indcomplex.chips.FabCrew.status(n));
        return b.toString();
    }

    private Item chip() { return item(family + "_chip"); }

    private void watch(int ticks) {
        onWay |= order.note.contains("On the way: ");
        if (buys && ticks > 0 && asks.isEmpty() && order.note.contains("Press Buy missing parts")) asks = ticks + ": " + order.note;
        if (order.state.over() && count(chip()) >= qty) { net.indcomplex.IndComplex.LOG.info("fabline: order finished after {} game ticks", ticks); if (site && buys) wages(ticks); finish(); return; }
        if (ticks >= (site && buys ? 80_000 : 40_000)) { r.check("line: the crew finishes the order", false, where()); finish(); return; }
        if ((faults & 1) == 0 && running(MachineType.CRYSTAL_PULLER) != null) { faults |= 1; restart(ticks); return; }
        if ((faults & 2) == 0 && running(MachineType.LITHOGRAPHY_CELL) != null) { faults |= 2; cut(ticks); return; }
        if ((faults & 4) == 0 && running(MachineType.PROCESS_CLUSTER) != null) { faults |= 4; broke(ticks); return; }
        if (buys && ticks % 100 == 0) {   // on the way, in the chest, in the furnace: never bought twice
            var a = net.indcomplex.managerbuy.PartsNow.auto(p, order, 1_000_000);
            if (a.paid() > 0) { again++; net.indcomplex.IndComplex.LOG.info("fabbuy bought again at {}: {} {}", ticks, a, where()); }
            if (ticks % 1000 == 0) net.indcomplex.IndComplex.LOG.info("fabbuy button at {}: {}", ticks, a.why());
        }
        if (ticks % 1000 == 0) net.indcomplex.IndComplex.LOG.info("fabline at {} ticks, {}", ticks, where());
        step(5, () -> watch(ticks + 5));
    }

    /** As over a server restart: the five are saved, unloaded and read back. */
    private void restart(int ticks) {
        List<CompoundTag> saved = new ArrayList<>();
        for (IndustrialNpc n : people()) {
            CompoundTag t = new CompoundTag();
            n.saveWithoutId(t);
            t.putLong("LastPay", t.getLong("LastPay") - 10);
            saved.add(t);
            n.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        }
        int owed = saved.stream().mapToInt(t -> t.getInt("Owed")).max().orElse(0);   // the boss is away: a midnight before this left a day open
        step(10, () -> {
            for (CompoundTag t : saved) {
                IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(ow);
                n.load(t);
                ow.addFreshEntity(n);
            }
            step(50, () -> {
                List<IndustrialNpc> back = people();
                r.check("line: the crew is back after a restart", back.size() == 5 && Floor.crew(p, here()).size() == 5, back.size());
                r.check("line: ten days out of the world cost one day's wage, not ten", back.stream().allMatch(n -> {
                    CompoundTag t = new CompoundTag(); n.saveWithoutId(t); return t.getInt("Owed") <= owed + 1; }), "owed before: " + owed);
                watch(ticks + 60);
            });
        });
    }

    private void cut(int ticks) {
        Chips.powerForCheck(false);
        List<Runnable> back = new ArrayList<>();
        for (BlockPos b : machines.keySet()) back.add(0, net.indcomplex.power.TownPower.cutForCheck(ow, b));   // restored in reverse
        step(200, () -> {
            r.check("line: without power nothing is made and the order says why", !order.state.over() && count(chip()) == 0
                    && (order.note + where()).toLowerCase(Locale.ROOT).contains("power"), where());
            back.forEach(Runnable::run);
            Chips.powerForCheck(true);
            watch(ticks + 200);
        });
    }

    private void broke(int ticks) {
        BlockPos at = running(MachineType.PROCESS_CLUSTER);
        ow.destroyBlock(at, false);
        step(200, () -> {
            r.check("line: a broken machine stops the order, which says why", !order.state.over() && !order.note.isEmpty(), where());
            Container chest = (Container) ow.getBlockEntity(supply);
            for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, box(), Entity::isAlive)) {
                ItemStack rest = e.getItem().copy();
                for (int i = 0; i < chest.getContainerSize() && !rest.isEmpty(); i++)
                    if (chest.getItem(i).isEmpty()) { chest.setItem(i, rest); rest = ItemStack.EMPTY; }
                if (rest.isEmpty()) e.discard();
            }
            place(at, MachineType.PROCESS_CLUSTER);
            watch(ticks + 200);
        });
    }

    private void finish() {
        if (buys) r.check("fabbuy: nothing was bought a second time", again == 0, again);
        if (buys) r.check("fabbuy: after that purchase the order never asks for another press", asks.isEmpty(), asks);
        if (buys) r.check("fabbuy: the order said what was on the way", onWay);
        else r.check("line: restart, power cut and broken machine all happened on the way", faults == 7, faults);
        if (!logic()) {
            r.check("line: from an empty chest and one purchase to " + qty + " " + family + " chips by the crew alone", order.state.over() && count(chip()) == qty, where());
            end();
            return;
        }
        StringBuilder left = new StringBuilder();
        boolean none = true;
        for (Item i : raw.keySet()) { int n = count(i); if (n != 0) { none = false; left.append(' ').append(n).append(' ').append(i); } }
        int chips = count(chip()), wafers = count(Jobs.get("silicon_wafer").output().get()), targets = count(Jobs.get("sputter_target").output().get());
        List<String> over = new ArrayList<>();
        batch.forEach((i, n) -> { if (count(i) >= n) over.add(count(i) + " " + i); });
        r.check("line: of no supply made on site is a whole batch left over", over.isEmpty(), over);
        r.check("line: from raw supplies to 64 chips by the crew alone", order.state.over() && chips == 64, where());
        r.check("line: every item counted once (64 chips, 4 spare wafers, 1 spare target, no raw left)", chips == 64 && wafers == 4 && targets == 1 && none,
                "chips " + chips + ", wafers " + wafers + ", targets " + targets + ", left:" + left);
        end();
    }

    private void end() {
        net.indcomplex.chips.FabSite.offForCheck = false;
        if (buys) net.indcomplex.managerbuy.Supplies.forget(r.server, p.getUUID(), "p:" + p.getUUID());
        r.server.tickRateManager().stopSprinting();
        if (order != null && !order.state.over()) OrderManager.get(r.server).cancel(order.id);
        for (IndustrialNpc n : people()) n.discard();
        for (BlockPos b : new BlockPos[]{supply, crate}) if (ow.getBlockEntity(b) instanceof Container k) k.clearContent();
        ShopRegistry reg = ShopRegistry.get(r.server);
        for (BlockPos b : machines.keySet()) if (ow.getBlockEntity(b) instanceof ProductionMachineBlockEntity m) for (int s = 0; s < m.inv.getSlots(); s++) m.inv.setStackInSlot(s, ItemStack.EMPTY);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, 0, -RZ), o.offset(RX, 7, RZ))) if (!ow.isEmptyBlock(b)) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RX, -1, -RZ), o.offset(RX, -1, RZ))) ow.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        for (ItemEntity e : ow.getEntitiesOfClass(ItemEntity.class, box(), Entity::isAlive)) e.discard();
        for (BlockPos b : machines.keySet()) reg.recs.remove(ow.dimension().location() + "|" + b.asLong());
        reg.setDirty();
        if (PropertyData.get(ow).deeds.remove(c) | PropertyData.get(ow).deeds.remove(c2)) PropertyData.get(ow).setDirty();
        long now = Bank.balance(p);
        if (now > had) Bank.charge(p, now - had, "check"); else if (now < had) Bank.deposit(p, had - now, "check");
        Chips.powerForCheck(power);
        chunks(false);
        r.done();
    }
}
