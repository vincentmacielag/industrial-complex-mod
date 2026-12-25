/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship;

import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * "/indc check airfreight": a customer 20000 blocks over the sea (past every harbour of the real map), no pad, no station. Robots make and ship it, the shipment is
 * saved and loaded on the way, a late one with a picked way that cannot work still arrives, and the chat says where parts are.
 * The test bot is the owner. Everything it places is taken away again.
 */
final class AirCheck {
    private final Checks.Report r;
    private final ServerLevel lv;
    private final BlockPos mid, machine, supply, crate;
    private final Claim claim = new Claim(Claim.Kind.DEED, -81);
    private final List<ChunkPos> forced = new ArrayList<>();
    private final List<ContractBoard.Contract> made = new ArrayList<>();
    private final Reach.SameLand land = Reach.SAME_LAND;
    private final Reach.SiteFinder sites = Reach.SITE_OF;
    private final int speed = Ship.speedUp;
    private ServerPlayer bot;
    private AutomatonEntity robot;
    private Job job;
    private MachineType type;
    private long more;   // the trust bonus due on the delivery being looked at

    private AirCheck(Checks.Report r) {
        this.r = r;
        lv = r.server.overworld();
        BlockPos s = lv.getSharedSpawnPos();
        mid = new BlockPos((s.getX() & ~15) + 8, lv.getMaxBuildHeight() - 40, (s.getZ() & ~15) + 8);
        machine = mid.offset(-6, 0, 0); supply = mid.offset(2, 0, 4); crate = mid.offset(6, 0, 4);
    }

    static void run(Checks.Report r) { new AirCheck(r).start(); }

    private ContractBoard board() { return ContractBoard.get(r.server); }
    private OrderManager om() { return OrderManager.get(r.server); }
    private ShipData data() { return ShipData.get(r.server); }

    private void step(int ticks, Runnable next) {
        r.after(ticks, () -> { try { next.run(); } catch (RuntimeException ex) { end(); throw ex; } });
    }

    private void start() {
        job = Jobs.get("fin_set");
        for (MachineType t : MachineType.values()) if (job != null && Jobs.forMachine(t).contains(job)) { type = t; break; }
        if (!r.check("the test part exists", type != null)) { r.done(); return; }
        ChunkPos c = new ChunkPos(mid);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (lv.setChunkForced(c.x + x, c.z + z, true)) forced.add(new ChunkPos(c.x + x, c.z + z));
        Reach.SAME_LAND = (l, a, b) -> false;
        Reach.SITE_OF = (l, company, from) -> new Reach.Place(mid.offset(20000, -100, 0), "a customer over the sea");
        bot = DevBot.start(r.server);
        Bank.deposit(bot, 100000, "air check");
        claim.x0 = mid.getX() - 15; claim.z0 = mid.getZ() - 10; claim.x1 = mid.getX() + 15; claim.z1 = mid.getZ() + 10;
        claim.owner = bot.getUUID();
        PropertyData.get(lv).deeds.add(0, claim);
        for (int x = -15; x <= 15; x++) for (int z = -10; z <= 10; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        lv.setBlock(machine, Machines.PRODUCTION.get(type).get().defaultBlockState(), 3);
        lv.setBlock(supply, Blocks.CHEST.defaultBlockState(), 3);
        lv.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
        box().owner = bot.getUUID();
        Container chest = (Container) lv.getBlockEntity(supply);
        int slot = 0;
        for (Job.Input in : job.inputs()) chest.setItem(slot++, new ItemStack(in.ingredient().getItems()[0].getItem(), in.count() * 2));
        robot();
        step(60, this::first);
    }

    private ShipCrateBE box() { return (ShipCrateBE) lv.getBlockEntity(crate); }

    private void robot() {
        robot = Automation.SHOP_ROBOT.get().create(lv);
        robot.moveTo(mid.getX() + .5, mid.getY(), mid.getZ() + 3.5, 0, 0);
        robot.owner = bot.getUUID();
        lv.addFreshEntity(robot);
        robot.setMode(AutomatonEntity.Mode.TEND);
    }

    private long regular(ContractBoard.Contract c) {
        long more = net.indcomplex.progress.Regulars.extra(r.server, c, bot.getUUID());
        r.check("a regular customer adds at most 8%", more >= 0 && more <= c.winBid * 8 / 100, more);
        return more;
    }

    private ContractBoard.Contract contract(int qty, long ticks) {
        ContractBoard b = board();
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = b.nextId++; c.kind = ContractBoard.BID; c.state = ContractBoard.S_AWARDED; c.issuer = "meridian_motors";
        c.item = BuiltInRegistries.ITEM.getKey(job.output().get()).toString(); c.qty = qty; c.budget = c.winBid = 20000;
        c.winner = bot.getUUID(); c.winnerName = "ShipBot"; c.closeAt = Bank.now(r.server); c.deliverBy = c.closeAt + ticks;
        b.contracts.add(c); b.setDirty(); made.add(c);
        return c;
    }

    private Order order(int contract) {
        for (Order o : om().orders(bot.getUUID())) if (o.contractId == contract) return o;
        return null;
    }
    private ShipData.Shipment shipment(int contract) {
        for (ShipData.Shipment s : data().list) if (s.kind == 1 && s.contractId == contract) return s;
        return null;
    }
    private int inCrate() {
        int n = 0;
        for (int i = 0; i < box().getContainerSize(); i++) if (box().getItem(i).is(job.output().get())) n += box().getItem(i).getCount();
        return n;
    }
    private boolean noticed(String part) {
        return EconData.get(r.server).inbox.getOrDefault(bot.getUUID(), List.of()).stream().anyMatch(m -> m.contains(part));
    }

    // ---- 1: robots make it and send it by air, with a save and load on the way
    private void first() {
        Ship.speedUp = 10;
        ContractBoard.Contract c = contract(2 * job.outCount(), 12000);
        more = regular(c);
        watch(c, Bank.balance(bot), null, 0);
    }

    private void watch(ContractBoard.Contract c, long money, ShipData.Shipment seen, int ticks) {
        ShipData.Shipment s = shipment(c.id);
        if (s != null && seen == null) {
            r.check("over the sea, no pad, no station: the robots make it and book air freight", s.method.equals("air"), s.method);
            r.check("the fee is dearer than the ship and at most 15% of the pay", s.fee > 500 && s.fee <= 3000 && s.fee == money - Bank.balance(bot), s.fee);
            r.check("no express bonus, and it lands before the deadline", s.bonus == 0 && s.eta < s.contractDeliverBy, s.bonus + " " + (s.contractDeliverBy - s.eta));
            CompoundTag tag = data().save(new CompoundTag(), lv.registryAccess());
            ShipData.Shipment back = ShipData.load(tag, lv.registryAccess()).find(s.id);
            r.check("saved and loaded on the way: nothing lost", back != null && back.method.equals("air") && back.count() == s.count() && back.eta == s.eta && back.pay == s.pay && back.fee == s.fee);
            if (back != null) { data().list.set(data().list.indexOf(s), back); data().setDirty(); s = back; }
            seen = s;
        }
        if (c.state != ContractBoard.S_DONE && ticks < 5000) { ShipData.Shipment k = seen; step(5, () -> watch(c, money, k, ticks + 5)); return; }
        ShipData.Shipment sent = seen;
        step(100, () -> {
            r.check("delivered and paid", c.state == ContractBoard.S_DONE && sent != null, "state " + c.state + " order " + (order(c.id) == null ? "none" : order(c.id).state + " " + order(c.id).note));
            r.check("paid once: pay less the fee", sent != null && Bank.balance(bot) - money == 20000 + more - sent.fee, Bank.balance(bot) - money + ", regular customer adds " + more + ", fee " + (sent == null ? "none" : sent.fee));
            r.check("the parts left the crate once", inCrate() == 0 && shipment(c.id) == null, inCrate() + " still there");
            late();
        });
    }

    // ---- 2: little time left, and the picked way cannot work
    private void late() {
        Ship.speedUp = 1;
        robot.discard();
        EconData.get(r.server).bal.put(bot.getUUID(), 0L);   // no money for the fee: it is booked anyway and taken from the pay
        ContractBoard.Contract c = contract(job.outCount(), 200);
        long deadline = c.deliverBy, money = Bank.balance(bot);
        more = regular(c);
        box().setItem(0, new ItemStack(job.output().get(), job.outCount()));
        box().method = "heli";   // no pad anywhere
        Order o = new Order();
        o.owner = bot.getUUID(); o.contractId = c.id; o.kind = Order.BID; o.item = c.item; o.qty = c.qty;
        r.check("10 seconds left: still not blocked", "".equals(AutoShip.noWay(r.server, o, box())));
        String err = AutoShip.book(r.server, o, box());
        ShipData.Shipment s = shipment(c.id);
        r.check("10 seconds left and a picked way that cannot work: booked by air instead", err == null && s != null && s.method.equals("air"), err + " " + (s == null ? "" : s.method));
        r.check("it lands before the first deadline", s != null && s.eta < deadline, s == null ? "" : deadline - s.eta);
        long fee = s == null ? 0 : s.fee;
        step(300, () -> {
            r.check("late one delivered and paid once", c.state == ContractBoard.S_DONE && Bank.balance(bot) - money == 20000 + more - fee, c.state + " " + (Bank.balance(bot) - money) + ", regular customer adds " + more + ", fee " + fee);
            box().method = "";
            where();
        });
    }

    // ---- 3: a stuck, then cancelled order says where its parts are, and a later order uses them
    private void where() {
        ((Container) lv.getBlockEntity(supply)).clearContent();
        box().setItem(0, new ItemStack(job.output().get(), job.outCount()));
        robot();
        ContractBoard.Contract c = contract(2 * job.outCount(), 12000), twin = contract(2 * job.outCount(), 12000);
        step(200, () -> {
            Order o = order(c.id);
            if (!r.check("an order short of material is there", o != null)) { end(); return; }
            String at = "Shipping Crate at " + crate.getX() + " " + crate.getY() + " " + crate.getZ();
            String parts = om().whereParts(o);
            r.check("where the parts are: how many, container, place", parts.contains(job.outCount() + " in the " + at), parts);
            if (net.indcomplex.core.Lanes.on("crewfix")) {   // quiet chat: the line goes to an online owner with the trouble line
                int was = om().chat(bot.getUUID());
                om().setChat(bot.getUUID(), OrderManager.CHAT_FEW);
                var heard = new net.indcomplex.orders.Notices();
                List<String> said = om().partsNews(heard, bot.getUUID());
                r.check("said in chat while blocked", o.state == Order.State.BLOCKED && said.stream().anyMatch(m -> m.contains(at)), o.state + " " + said);
                r.check("two stuck orders for one item: its parts are said once", said.size() == 1 && om().partsNews(heard, bot.getUUID()).isEmpty(), said);
                om().setChat(bot.getUUID(), OrderManager.CHAT_OFF);
                r.check("chat off: nothing about the parts", om().partsNews(new net.indcomplex.orders.Notices(), bot.getUUID()).isEmpty());
                om().setChat(bot.getUUID(), was);
            } else {
                r.check("said in chat while blocked", o.state == Order.State.BLOCKED && noticed(at), o.state + " " + o.note);
                long stuck = EconData.get(r.server).inbox.getOrDefault(bot.getUUID(), List.of()).stream().filter(m -> m.contains(" is stuck. Finished")).count();
                r.check("two stuck orders for one item: its parts are said once", stuck == 1, stuck);
            }
            String[] back = om().afterRestart(o);
            r.check("after a restart: the line is saved with the order", back[0].contains(at), back[0]);
            r.check("after a restart: found with no robot seen", back[1].contains(job.outCount() + " in the " + at), back[1]);
            om().cancel(o.id);
            r.check("said in chat when cancelled", noticed("Order #" + o.id + " cancelled. Finished"));
            Order other = order(twin.id);
            if (other != null) om().cancel(other.id);
            c.state = twin.state = ContractBoard.S_FAILED; c.endedAt = twin.endedAt = Bank.now(r.server); board().setDirty();
            Ship.speedUp = 10;
            ContractBoard.Contract next = contract(job.outCount(), 12000);
            reuse(next, 0);
        });
    }

    private void reuse(ContractBoard.Contract c, int ticks) {
        if (c.state != ContractBoard.S_DONE && ticks < 2400) { step(5, () -> reuse(c, ticks + 5)); return; }
        r.check("a later order uses the parts left over", c.state == ContractBoard.S_DONE && inCrate() == 0, c.state + ", " + inCrate() + " in the crate");
        end();
    }

    private void end() {
        Reach.SAME_LAND = land; Reach.SITE_OF = sites; Ship.speedUp = speed;
        if (bot != null) {
            for (Order o : om().orders(bot.getUUID())) om().cancel(o.id);
            data().list.removeIf(s -> s.owner.equals(bot.getUUID())); data().setDirty();
            EconData.get(r.server).inbox.remove(bot.getUUID());
        }
        board().contracts.removeAll(made); board().setDirty();
        if (robot != null) robot.discard();
        for (BlockPos p : new BlockPos[]{supply, crate}) {
            if (lv.getBlockEntity(p) instanceof Container c) c.clearContent();
            lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        lv.setBlock(machine, Blocks.AIR.defaultBlockState(), 3);
        for (int x = -15; x <= 15; x++) for (int z = -10; z <= 10; z++) lv.setBlock(mid.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 3);
        lv.getEntitiesOfClass(ItemEntity.class, new AABB(mid).inflate(16, 6, 12), x -> true).forEach(ItemEntity::discard);
        PropertyData.get(lv).deeds.remove(claim);
        for (ChunkPos c : forced) lv.setChunkForced(c.x, c.z, false);
        r.done();
    }
}
