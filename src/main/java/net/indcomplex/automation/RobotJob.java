/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.automation;

import net.indcomplex.economy.Contracts;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.Task;
import net.indcomplex.ship.AutoShip;
import net.indcomplex.ship.ShipCrateBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * One robot's work on its owner's orders: one errand at a time, worked out from what is really in the chests, the machine and its grippers.
 * Saved with the robot: only which task it started and the machine's part count at that moment.
 */
final class RobotJob {
    private static final int TRIP_CYCLES = 4;
    private final AutomatonEntity e;
    private CompoundTag cur;            // key, order, job, pos, sets, base, started; null = no task in hand
    private Task task;
    private BooleanSupplier action;
    private long stuckSince, shipAfter;
    String status = "";
    // walking to the shop computer to book a pickup (not saved: after a restart the walk simply starts again)
    private int pcOrder = -1, pcSkip = -1;
    private long pcSince;

    boolean isBookingComputer() { return pcOrder >= 0; }

    RobotJob(AutomatonEntity e) { this.e = e; }

    private final java.util.List<CompoundTag> aside = new java.util.ArrayList<>();
    private static final int LONG_CYCLE = 600;   // ticks

    CompoundTag save() {
        if (aside.isEmpty()) return cur;
        CompoundTag t = cur == null ? new CompoundTag() : cur.copy();
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        aside.forEach(a -> l.add(a.copy()));
        t.put("aside", l);
        return t;
    }
    void load(CompoundTag t) {
        aside.clear();
        if (t != null && t.contains("aside")) {
            for (var x : t.getList("aside", 10)) aside.add((CompoundTag) x);
            t = t.copy();
            t.remove("aside");
        }
        cur = t == null || t.isEmpty() ? null : t; task = null; action = null;
    }

    private java.util.UUID key(CompoundTag t) { return java.util.UUID.nameUUIDFromBytes((e.getUUID() + "@" + t.getLong("pos")).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
    boolean holdsAside(java.util.UUID k) { return aside.stream().anyMatch(t -> key(t).equals(k)); }

    private void resume(CompoundTag t) {
        aside.remove(t);
        om().resume(key(t), e.getUUID());
        cur = t; task = null; stuckSince = 0;
    }

    /** A left machine is finished (or its order is): take it up again. */
    private void comeBack() {
        for (CompoundTag t : new java.util.ArrayList<>(aside)) {
            ProductionMachineBlockEntity pm = e.machine(BlockPos.of(t.getLong("pos")));
            Order o = om().order(t.getInt("order"));
            if (o == null || o.state.over()) { leave(t); continue; }
            if (pm != null && (!pm.running() || !pm.inProcess())) { resume(t); return; }
        }
    }

    private void leave(CompoundTag t) {
        ProductionMachineBlockEntity pm = e.machine(BlockPos.of(t.getLong("pos")));
        if (pm != null) stop(pm, t);
        if (e.getServer() != null) om().dropHeld(key(t));
        aside.remove(t);
    }

    void dropOrder(int order) {
        for (CompoundTag t : new java.util.ArrayList<>(aside)) if (t.getInt("order") == order) leave(t);
        if (cur != null && cur.getInt("order") == order) drop0();
    }

    /** Open orders this robot may serve: its owner's first, then co-op business teammates'. */
    private List<Order> orders() {
        List<Order> own = new ArrayList<>(), mates = new ArrayList<>();
        for (Order o : om().openOrders()) {
            if (o.owner.equals(e.owner)) own.add(o);
            else if (net.indcomplex.business.Business.canUse(e.owner, o.owner)) mates.add(o);
        }
        own.addAll(mates);
        return own;
    }

    /** The owner (or a co-op company teammate) has an order to work on. Without one the robot keeps the chosen parts running as before. */
    boolean hasOrders() {
        if (e.owner == null || e.getServer() == null) return false;
        for (Order o : orders()) if (!o.state.over() && !o.paused) return true;
        return false;
    }

    private OrderManager om() { return OrderManager.get(e.getServer()); }
    private long now() { return e.level().getGameTime(); }

    /** The controller block of each linked machine. */
    private Set<BlockPos> linked() {
        Set<BlockPos> out = new HashSet<>();
        for (BlockPos p : e.machines) { ProductionMachineBlockEntity pm = e.machine(p); out.add(pm == null ? p : pm.getBlockPos()); }
        return out;
    }

    /** Every tick while tending: the machine of the task stays the robot's. */
    void keep() {
        if (pcOrder >= 0 && pcOrder != pcSkip && now() - pcSince > 600) { pcSkip = pcOrder; e.dropErrand(); }   // 30 s and not there: book without it
        if (cur == null && aside.isEmpty()) return;
        if (!e.onOrders()) { drop(); return; }   // switched to "keep a part running"
        for (CompoundTag t : aside) { ProductionMachineBlockEntity left = e.machine(BlockPos.of(t.getLong("pos"))); if (left != null) left.hold(); }
        if (cur == null) return;
        ProductionMachineBlockEntity pm = e.machine(BlockPos.of(cur.getLong("pos")));
        if (pm != null) pm.hold();
    }

    /** The robot stops tending, is picked up or destroyed: the machine finishes the part in work, then stops, and the task goes back. */
    void drop() {
        for (CompoundTag t : new java.util.ArrayList<>(aside)) leave(t);
        drop0();
    }

    private void drop0() {
        pcOrder = -1;
        if (cur != null) {
            ProductionMachineBlockEntity pm = e.machine(BlockPos.of(cur.getLong("pos")));
            if (pm != null) stop(pm, cur);
        }
        finish();
    }

    private void stop(ProductionMachineBlockEntity pm) { stop(pm, cur); }
    private void stop(ProductionMachineBlockEntity pm, CompoundTag cur) {
        if (!pm.playersRun(true) && cur.getBoolean("started") && pm.jobId().equals(cur.getString("job")) && pm.running()) pm.endAfterCycle();   // never a frozen part
        pm.unhold();
    }

    private void finish() {
        if (e.getServer() != null) om().release(e);
        cur = null; task = null; stuckSince = 0;
    }

    /** Places this robot found no way to, left alone until the time given. */
    private final java.util.Map<BlockPos, Long> noWay = new java.util.HashMap<>();
    static final int SKIP_TICKS = 6000;   // 5 minutes

    boolean skipped(BlockPos p) {
        Long until = noWay.get(p);
        if (until != null && now() >= until) { noWay.remove(p); return false; }
        return until != null;
    }

    /** The walker gave up on this spot: the job is given free, the spot is left out for a while, and the order says which. */
    void cannotReach(BlockPos at, String why) {
        if (pcOrder >= 0) { pcSkip = pcOrder; pcOrder = -1; return; }
        if (at == null) return;
        noWay.put(at.immutable(), now() + SKIP_TICKS);
        int id = cur != null ? cur.getInt("order") : -1;
        for (Order o : orders()) if (!o.state.over() && (id < 0 || o.id == id)) {
            om().note(o, why != null ? why : "Can't walk to the " + e.level().getBlockState(at).getBlock().getName().getString() + " at " + at.getX() + " " + at.getY() + " " + at.getZ() + ": clear a path to it.");
            break;
        }
        drop();
    }

    /** Runs the planned errand at the place the robot walked to. False = blocked, plan again in a moment. */
    boolean run() {
        BooleanSupplier a = action;
        action = null;
        return a == null || a.getAsBoolean();
    }

    private boolean errand(BlockPos at, BooleanSupplier a) {
        action = a;
        e.errand(at);
        return true;
    }

    /** True = there is order work (or the robot is holding items it cannot put down yet). False = the machines can be tidied or the robot rests. */
    boolean plan() {
        action = null; status = "";
        if (e.owner == null || e.getServer() == null) return false;
        if (e.carryCount() > 0) return deliver();
        List<Order> orders = orders();
        if (now() >= shipAfter && planShip(orders)) return true;
        if (cur == null && !aside.isEmpty()) comeBack();
        Task t = om().claim(e, linked(), x -> !skipped(x.machine()));
        if (t == null && cur == null && !aside.isEmpty()) { resume(aside.get(0)); t = om().claim(e, linked(), x -> !skipped(x.machine())); }
        if (cur != null && (t == null || !t.key().equals(cur.getString("key")))) {
            if (t == null) om().release(e);   // paused or taken back: given up, so the planner counts that machine as free again
            if (abandon()) return true;
            t = om().claim(e, linked(), x -> !skipped(x.machine()));
        }
        if (t != null && planTask(t)) return true;
        return planLoad(orders);
    }

    // ---------------------------------------------------------------- the task
    /** The task was taken away (order cancelled, paused...): stop after the part in work and bring the unused stock back. */
    private boolean abandon() {
        ProductionMachineBlockEntity pm = e.machine(BlockPos.of(cur.getLong("pos")));
        if (pm != null) {
            stop(pm);
            Job job = Jobs.get(cur.getString("job"));
            IItemHandler back = null;
            if (cur.getBoolean("started") && job != null && !pm.inProcess() && pm.jobId().equals(job.id())) for (BlockPos p : backs()) {
                IItemHandler h = Links.handler(e.level(), p);
                if (h != null && unload(pm, job, h, true)) { back = h; break; }
            }
            if (back != null) {
                IItemHandler to = back;
                status = "Bringing unused stock back";
                return errand(pm.getBlockPos(), () -> {
                    e.carryStock = true;
                    unload(pm, job, to, false);
                    cur = null;
                    return true;
                });
            }
        }
        cur = null; stuckSince = 0;
        return false;
    }

    private boolean unload(ProductionMachineBlockEntity pm, Job job, IItemHandler back, boolean sim) {
        boolean any = false;
        for (int sl : ProductionMachineBlockEntity.STOCK) {
            ItemStack s = pm.inv.getStackInSlot(sl);
            if (s.isEmpty() || !pm.wantsStock(s)) continue;
            int n = Math.min(AutomatonEntity.fits(back, s), e.room(s));
            if (n <= 0) continue;
            if (sim) return true;
            e.addCarry(pm.inv.extractItem(sl, n, false));
            any = true;
        }
        return any;
    }

    private boolean planTask(Task t) {
        Order o = om().order(t.order());
        ProductionMachineBlockEntity pm = e.machine(t.machine());
        Job job = Jobs.get(t.jobId());
        if (o == null || o.state.over() || o.paused || !o.noWay.isEmpty() || job == null) { if (cur != null) return abandon(); om().release(e); return false; }
        if (pm == null) {
            if (net.indcomplex.core.ChunkGate.has(e.level(), t.machine())) { om().note(o, "A machine for this order is gone"); finish(); }
            return false;   // not loaded: the task waits
        }
        if (cur == null || !cur.getString("key").equals(t.key())) {
            cur = new CompoundTag();
            cur.putString("key", t.key()); cur.putInt("order", t.order()); cur.putString("job", t.jobId()); cur.putLong("pos", pm.getBlockPos().asLong());
            cur.putInt("base", pm.partsMade);
            stuckSince = 0;
        }
        if (e.level() instanceof net.minecraft.server.level.ServerLevel sl && net.indcomplex.war.ThreatHooks.damaged.at(sl, pm.getBlockPos())) {
            om().note(o, net.indcomplex.war.ThreatHooks.SKIP_DAMAGED);
            pm.unhold(); finish(); shipAfter = now() + 100;
            return false;
        }
        if (pm.playersRun(true)) { om().note(o, "A player is using this machine"); pm.unhold(); finish(); shipAfter = now() + 100; return false; }
        task = t;
        pm.hold();
        int out = Math.max(1, job.outCount()), done = (pm.partsMade - cur.getInt("base")) / out;
        String step = pm.isLab() ? "inspecting" : pm.machineType().kind.name().toLowerCase(java.util.Locale.ROOT);   // "milling", "turning"...
        status = tag(o, step);
        boolean outputs = hasOutput(pm);
        if (done >= t.sets()) {
            stop(pm);
            if (outputs && takeOutputs(pm, true)) return errand(pm.getBlockPos(), () -> { takeOutputs(pm, false); return true; });
            if (outputs) { e.waitReason = "Waiting: no room to take the parts"; return true; }
            finish();
            return false;
        }
        boolean started = cur.getBoolean("started");
        if (started && !pm.jobId().equals(job.id())) { om().note(o, "Somebody changed the part on a machine of this order"); finish(); return false; }
        if (pm.offForOrders()) { om().note(o, ProductionMachineBlockEntity.STOPPED_TEXT); pm.unhold(); finish(); return false; }
        if (started && !pm.running() && !pm.inProcess()) { om().note(o, "A machine of this order was switched off"); pm.unhold(); finish(); shipAfter = now() + 100; return false; }
        if (!started) {
            if (!pm.remoteRun(job.id(), pm.isLab() ? -1 : t.sets())) {
                if (pm.inProcess()) return wait(pm, "finishing another part first");
                om().note(o, "A machine cannot make " + job.result().getHoverName().getString()); finish(); return false;
            }
            cur.putBoolean("started", true);
        }
        // finished parts out first, then junk that blocks the stock, then what is still missing
        if (outputs && takeOutputs(pm, true)) { status = tag(o, "collecting"); return errand(pm.getBlockPos(), () -> { takeOutputs(pm, false); return true; }); }
        for (BlockPos p : backs()) {
            IItemHandler back = Links.handler(e.level(), p);
            if (back != null && e.takeWrong(pm, back, true)) return errand(pm.getBlockPos(), () -> { e.carryStock = true; e.takeWrong(pm, back, false); return true; });
        }
        int left = t.sets() - done - pm.batchNow();
        BlockPos src = source(o, pm, job, left);
        if (src != null) {
            stuckSince = 0;
            status = tag(o, "fetching material");
            return errand(src, () -> {
                IItemHandler h = om().supply(e.level(), src);
                if (h == null) return false;
                e.carryStock = true;
                fetch(h, pm, job, left, false);
                return true;
            });
        }
        var st = pm.status();
        boolean short1 = left > 0 && !loaded(pm, job);
        if (short1) status = tag(o, "waiting for material");
        if (pm.inProcess() || !short1 && (st == ProductionMachineBlockEntity.Status.WORKING || st == ProductionMachineBlockEntity.Status.IDLE)) {
            stuckSince = 0;
            if (e.isAuto() && !short1 && pm.running() && pm.inProcess() && job.ticks() >= LONG_CYCLE && e.carryCount() == 0 && om().otherWork(e, x -> !skipped(x.machine()))) {
                om().setAside(e.getUUID(), key(cur));
                aside.add(cur);
                cur = null; task = null;
                return false;
            }
            return wait(pm, "");
        }
        String why = net.indcomplex.shop.ShopRegistry.problem(pm);
        if (why.isEmpty()) why = st.text();
        if (stuckSince == 0) stuckSince = now();
        else if (now() - stuckSince > 600) {   // 30 s without progress: give the machine back and let the planner look again
            om().note(o, why);
            stop(pm); finish(); shipAfter = now() + 100;
            return false;
        }
        return wait(pm, why);
    }

    /** Name tag text: "Order: 4 Steel Plate, milling". */
    private static String tag(Order o, String step) { return "Order: " + o.qty + " " + net.indcomplex.economy.Prices.nice(o.item) + ", " + step; }

    private boolean wait(ProductionMachineBlockEntity pm, String why) {
        if (!why.isEmpty()) status += " (" + why + ")";
        return errand(pm.getBlockPos(), () -> true);
    }

    /** At least one set of everything is in the machine and its cutting insert is strong enough. */
    private boolean loaded(ProductionMachineBlockEntity pm, Job job) {
        for (Job.Input in : job.inputs()) if (pm.count(in) < in.count()) return false;
        return pm.cuts(job);
    }

    /** The first container that holds something the machine is still short of, or null. */
    private BlockPos source(Order o, ProductionMachineBlockEntity pm, Job job, int left) {
        if (left <= 0) return null;
        List<Item> items = new ArrayList<>();
        for (Job.Input in : job.inputs()) {
            if (pm.count(in) >= in.count() * Math.min(left, TRIP_CYCLES * pm.setsPerCycle())) continue;
            for (ItemStack s : task.inputs()) if (in.ingredient().test(s)) items.add(s.getItem());
            for (ItemStack s : in.ingredient().getItems()) items.add(s.getItem());
        }
        if (!pm.cuts(job) && (!pm.inProcess() || pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty()))
            for (Item ins : new Item[]{Machines.CARBIDE_INSERT.get(), Machines.CERAMIC_INSERT.get(), Machines.CBN_INSERT.get()}) items.add(ins);
        for (Item item : items) for (BlockPos p : om().sources(o, item)) {
            if (p.equals(pm.getBlockPos()) || !here(pm.getBlockPos(), p)) continue;
            IItemHandler h = om().supply(e.level(), p);
            if (h != null && fetch(h, pm, job, left, true)) return p;
        }
        return null;
    }

    /** Takes from h only what the run is still short of (a few cycles per trip) and a strong enough insert if needed. */
    private boolean fetch(IItemHandler h, ProductionMachineBlockEntity pm, Job job, int left, boolean sim) {
        IItemHandler mh = pm.automationHandler();
        int sets = Math.min(left, TRIP_CYCLES * pm.setsPerCycle());
        boolean insert = !pm.cuts(job) && (!pm.inProcess() || pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty());
        for (ItemStack c : e.carry) if (c.getItem() instanceof MachineItems.InsertItem) insert = false;
        boolean any = false;
        for (int sl = 0; sl < h.getSlots(); sl++) {
            ItemStack have = h.getStackInSlot(sl);
            if (have.isEmpty()) continue;
            int n = 0;
            if (have.getItem() instanceof MachineItems.InsertItem it) n = insert && it.level >= job.insertLevel() ? 1 : 0;
            else for (Job.Input in : job.inputs()) {
                if (!in.ingredient().test(have)) continue;
                n = in.count() * sets - pm.count(in);
                for (ItemStack c : e.carry) if (in.ingredient().test(c)) n -= c.getCount();
                break;
            }
            n = Math.min(Math.min(n, have.getCount()), Math.min(e.room(have), have.getMaxStackSize()));
            if (n <= 0) continue;
            if (!(have.getItem() instanceof MachineItems.InsertItem))
                n -= ItemHandlerHelper.insertItem(mh, have.copyWithCount(n), true).getCount();
            if (n <= 0 || h.extractItem(sl, n, true).isEmpty()) continue;
            if (sim) return true;
            ItemStack got = h.extractItem(sl, n, false);
            if (got.getItem() instanceof MachineItems.InsertItem) insert = false;
            e.addCarry(got);
            any = true;
        }
        return any;
    }

    private static boolean hasOutput(ProductionMachineBlockEntity pm) {
        for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) if (!pm.inv.getStackInSlot(i).isEmpty()) return true;
        return false;
    }

    private boolean takeOutputs(ProductionMachineBlockEntity pm, boolean sim) {
        boolean any = false;
        e.carryStock = false;   // grippers are empty here; what comes out of a machine is finished goods
        for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
            ItemStack s = pm.inv.getStackInSlot(i);
            if (s.isEmpty() || e.room(s) <= 0 || destination(s) == null) continue;
            if (sim) return true;
            e.addCarry(pm.inv.extractItem(i, Math.min(s.getCount(), e.room(s)), false));
            any = true;
        }
        return any;
    }

    // ---------------------------------------------------------------- putting things down
    /** Where material goes back to: the robot's own chest, else any of the owner's on this site. */
    private List<BlockPos> backs() {
        List<BlockPos> out = new ArrayList<>();
        if (e.posA != null) out.add(e.posA);
        if (e.posB != null) out.add(e.posB);
        out.addAll(spares());
        return out;
    }

    private List<BlockPos> spares() {
        if (!(e.level() instanceof net.minecraft.server.level.ServerLevel lv)) return List.of();
        Set<BlockPos> targets = new HashSet<>();   // an order's crate or dock only takes what it ordered
        for (Order o : orders()) { BlockPos t = om().target(o); if (t != null) targets.add(t); }
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : om().spare(e.owner, lv, e.blockPosition())) {
            if (targets.contains(p) || !net.indcomplex.core.ChunkGate.has(lv, p) || !here(e.blockPosition(), p)) continue;
            if (lv.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.HopperBlockEntity || !net.indcomplex.orders.Sites.mayUse(lv, e.owner, p)) continue;
            out.add(p);
        }
        return out;
    }

    private static boolean holds(IItemHandler h, ItemStack s) {
        for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).is(s.getItem())) return true;
        return false;
    }

    /** Matching goods already in a shipping crate (an Export Dock keeps its own count: it takes only what it needs). */
    private static int inCrate(ShipCrateBE crate, Order o) {
        int n = 0;
        for (int i = 0; i < crate.getContainerSize(); i++) if (Contracts.matches(crate.getItem(i), o.item, o.minGrade)) n += crate.getItem(i).getCount();
        return n;
    }

    /** How many more of this stack the order's crate or dock should get. */
    private int wanted(Order o, BlockPos target, ItemStack s) {
        if (o.state.over() || o.state == Order.State.SHIPPING || o.paused || !o.noWay.isEmpty() || !Contracts.matches(s, o.item, o.minGrade)) return 0;
        IItemHandler h = Links.handler(e.level(), target);
        if (h == null) return 0;
        int n = AutomatonEntity.fits(h, s);
        if (n <= 0 && e.level() instanceof net.minecraft.server.level.ServerLevel sl && sl.getBlockEntity(target) instanceof ShipCrateBE) {
            OrderManager.clearCrateSpace(sl, e.owner, target, s.getItem(), orders(), new java.util.LinkedHashSet<>(spares()));
            n = AutomatonEntity.fits(h, s);
        }
        if (e.level().getBlockEntity(target) instanceof ShipCrateBE crate) n = Math.min(n, o.qty + Math.max(0, o.skip) - inCrate(crate, o) - om().inbound(o, null));   // the planner does not count what was there before
        return Math.max(0, n);
    }

    /** Where this carried or collected stack goes now: an order's crate or dock, else a chest with room. Null = nowhere. */
    private BlockPos destination(ItemStack s) {
        List<Order> allOrders = orders();
        if (!e.carryStock) for (Order o : allOrders) {
            BlockPos t = om().target(o);
            if (t != null && !skipped(t) && here(e.blockPosition(), t) && wanted(o, t, s) > 0) return t;
        }
        BlockPos[] chests = {e.carryStock || e.posB == null ? e.posA : e.posB, e.posA, e.posB};
        for (BlockPos p : chests) {
            IItemHandler h = p == null ? null : Links.handler(e.level(), p);
            if (h != null && !skipped(p) && AutomatonEntity.fits(h, s) > 0) return p;
        }
        // no chest of its own, or it is full or gone: one of the owner's, best one that has this item already
        BlockPos spare = null;
        for (BlockPos p : spares()) {
            IItemHandler h = skipped(p) ? null : Links.handler(e.level(), p);
            if (h == null || AutomatonEntity.fits(h, s) <= 0) continue;
            if (holds(h, s)) return p;
            if (spare == null) spare = p;
        }
        if (spare != null) return spare;
        // nothing else: only overflow non-order parts into a shipping crate if it still has plenty of empty slots (never clog it)
        for (Order o : allOrders) {
            BlockPos t = o.state.over() ? null : om().target(o);
            IItemHandler h = t == null || skipped(t) || !here(e.blockPosition(), t) ? null : Links.handler(e.level(), t);
            if (h == null || AutomatonEntity.fits(h, s) <= 0) continue;
            if (e.level().getBlockEntity(t) instanceof ShipCrateBE) {
                int empty = 0;
                for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).isEmpty()) empty++;
                if (empty < 6) continue;
            }
            return t;
        }
        return null;
    }

    private boolean deliver() {
        status = "Carrying parts";
        if (cur != null && e.carryStock) {
            ProductionMachineBlockEntity pm = e.machine(BlockPos.of(cur.getLong("pos")));
            Job job = Jobs.get(cur.getString("job"));
            Order o = om().order(cur.getInt("order"));
            if (pm != null && job != null && o != null && !o.state.over() && !o.paused && pm.running() && pm.jobId().equals(job.id())) {
                status = tag(o, "loading the machine");
                IItemHandler mh = pm.automationHandler();
                ItemStack weak = pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT);
                boolean canSwap = !pm.cuts(job) && !pm.inProcess() && !weak.isEmpty();
                boolean fitsMachine = false;
                for (ItemStack c : e.carry) {
                    if (c.isEmpty()) continue;
                    if (canSwap && c.getItem() instanceof MachineItems.InsertItem ins && ins.level >= job.insertLevel()) { fitsMachine = true; break; }
                    if (ItemHandlerHelper.insertItem(mh, c.copy(), true).getCount() < c.getCount()) { fitsMachine = true; break; }
                }
                if (fitsMachine)
                    return errand(pm.getBlockPos(), () -> {
                        for (int i = 0; i < e.carry.size(); i++) {
                            ItemStack c = e.carry.get(i);
                            if (c.isEmpty()) continue;
                            ItemStack curIns = pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT);
                            if (!pm.cuts(job) && !pm.inProcess() && !curIns.isEmpty() && c.getItem() instanceof MachineItems.InsertItem ins && ins.level >= job.insertLevel()) {
                                ItemStack old = curIns.copy();
                                pm.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, c.copyWithCount(1));
                                c.shrink(1);
                                if (c.isEmpty()) e.carry.set(i, old);
                                else e.addCarry(old);
                                continue;
                            }
                            e.carry.set(i, ItemHandlerHelper.insertItem(mh, c, false));
                        }
                        return true;
                    });
            }
        }
        for (ItemStack c : e.carry) {
            if (c.isEmpty()) continue;
            BlockPos to = destination(c);
            if (to != null) return errand(to, () -> put(to));
        }
        e.waitReason = "Waiting: no room to put the items down";
        return true;
    }

    private boolean put(BlockPos to) {
        IItemHandler h = Links.handler(e.level(), to);
        if (h == null) return false;
        boolean any = false;
        for (int i = 0; i < e.carry.size(); i++) {
            ItemStack c = e.carry.get(i);
            if (c.isEmpty() || !to.equals(destination(c))) continue;
            if (AutomatonEntity.fits(h, c) <= 0 && e.level() instanceof net.minecraft.server.level.ServerLevel sl && sl.getBlockEntity(to) instanceof ShipCrateBE)
                OrderManager.clearCrateSpace(sl, e.owner, to, c.getItem(), orders(), new java.util.LinkedHashSet<>(spares()));
            ItemStack rest = ItemHandlerHelper.insertItemStacked(h, c, false);
            any |= rest.getCount() < c.getCount();
            e.carry.set(i, rest);
        }
        return any;
    }

    // ---------------------------------------------------------------- the crate or the dock
    /** Parts already in stock go to the crate or dock. */
    /** Stock is only fetched from the site it is used on. */
    private boolean here(BlockPos at, BlockPos from) {
        return !skipped(from) && !skipped(at) && here0(at, from);
    }

    private boolean here0(BlockPos at, BlockPos from) {
        if (Math.abs(at.getY() - from.getY()) > 16) return false;
        return !(e.level() instanceof net.minecraft.server.level.ServerLevel lv) || net.indcomplex.orders.Sites.same(lv, at, from);
    }

    private boolean planLoad(List<Order> orders) {
        for (Order o : orders) {
            if (o.state.over() || o.state == Order.State.SHIPPING || o.paused || !om().mayWork(e, o)) continue;
            BlockPos target = om().target(o);
            if (target == null || !here(e.blockPosition(), target)) continue;
            Item item = BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(o.item));
            for (BlockPos p : om().sources(o, item)) {
                if (p.equals(target) || !here(e.blockPosition(), p) || !here(target, p)) continue;
                IItemHandler h = om().supply(e.level(), p);
                if (h == null || !take(o, h, target, true)) continue;
                if (net.indcomplex.shop.Crew.on() && !om().robotReserve("crate:" + o.id, e)) break;
                om().take(e, o);
                status = tag(o, "loading");
                return errand(p, () -> {
                    IItemHandler from = om().supply(e.level(), p);
                    if (from == null) return false;
                    e.carryStock = false;
                    take(o, from, target, false);
                    return true;
                });
            }
        }
        return false;
    }

    private boolean take(Order o, IItemHandler from, BlockPos target, boolean sim) {
        int taken = 0;
        for (int sl = 0; sl < from.getSlots(); sl++) {
            ItemStack s = from.extractItem(sl, 64, true);
            if (s.isEmpty()) continue;
            int n = Math.min(Math.min(s.getCount(), e.room(s)), wanted(o, target, s) - taken);
            if (n <= 0) continue;
            if (sim) return true;
            ItemStack got = from.extractItem(sl, n, false);
            taken += got.getCount();
            e.addCarry(got);
        }
        return taken > 0;
    }

    /** The shop computer the pickup is booked at: the owner's or business's, on the crate's property, in the robot's range. Null = none. */
    private BlockPos computer(Order o, BlockPos crate) {
        if (o.id == pcSkip || !(e.level() instanceof net.minecraft.server.level.ServerLevel lv)) return null;
        BlockPos pc = net.indcomplex.computer.Computers.nearest(lv, crate, o.owner);
        return pc != null && e.blockPosition().closerThan(pc, OrderManager.RANGE) ? pc : null;
    }

    private boolean planShip(List<Order> orders) {
        long bankNow = net.indcomplex.economy.Bank.now(e.getServer());
        for (Order o : orders) {
            if (o.contractId < 0 || o.state.over() || o.state == Order.State.SHIPPING || o.paused || !o.noWay.isEmpty() || bankNow < o.shipWait || !om().mayWork(e, o)) continue;
            BlockPos target = om().target(o);
            if (target == null || skipped(target) || !here(e.blockPosition(), target) || !net.indcomplex.core.ChunkGate.has(e.level(), target) || !(e.level().getBlockEntity(target) instanceof ShipCrateBE crate) || inCrate(crate, o) < o.qty) continue;
            BlockPos pc = computer(o, target);
            if (pc != null && pcOrder != o.id) { pcOrder = o.id; pcSince = now(); }
            status = pc != null ? "Booking the pickup" : tag(o, "shipping");
            return errand(pc != null ? pc : target, () -> {
                pcOrder = -1;
                if (o.state.over() || o.state == Order.State.SHIPPING || o.paused || !(e.level().getBlockEntity(target) instanceof ShipCrateBE c)) return false;
                String why = AutoShip.book(e.getServer(), o, c);
                if (why == null) { pcSkip = -1; om().booked(o); }
                else { om().shipProblem(o, why); o.shipWait = net.indcomplex.economy.Bank.now(e.getServer()) + 200; }
                return true;
            });
        }
        return false;
    }
}
