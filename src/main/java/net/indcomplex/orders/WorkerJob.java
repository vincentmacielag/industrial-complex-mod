/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.Links;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.storage.ExportDockBE;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One hired worker on the open orders. A machinist (welder, technician) runs the claimed task on their machine; a loader or
 * hauler without a route brings material to those machines and finished parts to the crate or dock, one stack at a time.
 * The task is in the same claim list as the robots' tasks, so nothing is made twice. Saved with the worker: only which part
 * an order made the machine run and which part to put back.
 */
public final class WorkerJob {
    private static final int FEED_SETS = 16;       // larger batch stocking so crews keep machines continuously fed
    private static final int STUCK = 40;           // 2s (> 20-tick carry() interval) without getting closer before stepping cleanly along the verified route
    private static final int HAND_OVER = 50;       // 043 crew: ticks before goods change hands where no way on foot leads
    private final IndustrialNpc npc;
    private String ran = "";                        // the part this worker started for an order, "" = none
    private String prev;                            // the part picked before, to put back; null = nothing to put back
    private String status = "";
    private long coolUntil, hungrySince;
    private int fed;   // crew: what had been brought to the machine when it was last looked at
    private BlockPos walk, goal;
    private int goalKind;                           // 1 = collect, 2 = bring, 3 = ship
    private double nearest;
    private long gainAt, forceAt;
    private int sides;                              // sides of the goal tried without getting there
    private Route route;
    private BlockPos stand;
    private boolean force;                          // 043 crew: nothing else left to do: also places without a way on foot
    private boolean full;   // 043 crew: holds goods and finds no room for them
    private String brief = "";
    private String activeReserve = "";
    private final Map<BlockPos, Long> outOfReach = new HashMap<>();

    /** True when this machine station has been waiting on missing material with no delivery arriving for >= 12s. */
    boolean isHungry(long now) { return hungrySince > 0 && now - hungrySince >= 240; }

    public boolean busy() { return walk != null || goal != null || !npc.getMainHandItem().isEmpty(); }

    public WorkerJob(IndustrialNpc npc) { this(npc, null, null); }
    public WorkerJob(IndustrialNpc npc, BlockPos station, Set<String> only) { this.npc = npc; this.station = station; this.only = only; }
    private final BlockPos station;
    private final Set<String> only;
    public Set<String> only() { return only == null ? null : Share.widen(only, npc); }

    /** What the worker is doing for which order, or why they stand still. "" = nothing to do with orders. */
    public String status() { return status; }
    public BlockPos walk() { return walk; }
    public String brief() { return brief; }
    private void waits(String status, String brief) { this.status = status; this.brief = brief; }
    /** The first sentence of an order's note, short enough to hang over somebody's head. */
    private static String first(String note) {
        int cut = note.indexOf(". ");
        String s = cut < 0 ? note : note.substring(0, cut);
        if (s.length() > 90) { int c = s.lastIndexOf(", ", 86); s = s.substring(0, c > 20 ? c : 86) + " .."; }
        return s;
    }

    public void save(CompoundTag t) {
        if (!ran.isEmpty()) t.putString("OrderRan", ran);
        if (!status.isEmpty()) t.putString("OrderStatus", status);   // for /data and tests; not read back
        if (prev != null) t.putString("OrderPrev", prev);
    }
    public void load(CompoundTag t) {
        ran = t.getString("OrderRan");
        prev = t.contains("OrderPrev") ? t.getString("OrderPrev") : null;
    }

    private UUID id() { return station == null ? npc.getUUID() : net.indcomplex.chips.FabCrew.stationId(npc.getUUID(), station); }

    /** Fired, quit, died, paused, moved or given a route: the run stops and the task goes back. What is carried stays with the worker's own rules. */
    public void gone() {
        walk = null; goal = null; goalKind = 0; drop(); status = ""; brief = ""; activeReserve = "";
        if (!(npc.level() instanceof ServerLevel sl)) return;
        OrderManager om = OrderManager.get(sl.getServer());
        om.unreserve(id());
        full = false;
        Task t = om.taskOf(id());
        ProductionMachineBlockEntity mine = machine(sl, station != null ? station : npc.machinePos());
        if (mine != null) mine.crewNote("");
        if (t == null && ran.isEmpty() && prev == null) return;
        ProductionMachineBlockEntity pm = machine(sl, t != null ? t.machine() : station != null ? station : npc.machinePos());
        if (pm != null) {
            stop(pm);
            putBack(pm);
            pm.crewNote("");
        }
        if (t != null) om.release(id());
    }

    private static ProductionMachineBlockEntity machine(ServerLevel sl, BlockPos p) {
        return p != null && net.indcomplex.core.ChunkGate.has(sl, p) && sl.getBlockEntity(p) instanceof ProductionMachineBlockEntity pm ? pm : null;
    }

    /** Ends a run this worker started after the part in work (never one a player took over). */
    private void stop(ProductionMachineBlockEntity pm) {
        if (!ran.isEmpty() && pm.jobId().equals(ran) && pm.running() && !pm.playersRun(true)) pm.endAfterCycle();
        pm.unhold();
    }

    /** The part picked before the order comes back, unless a player picked something else meanwhile. */
    private void putBack(ProductionMachineBlockEntity pm) {
        if (prev == null) return;
        if (ran.isEmpty() || !pm.jobId().equals(ran) || pm.playersRun(true)) { prev = null; ran = ""; return; }
        if (pm.restorePick(prev)) { prev = null; ran = ""; }
    }

    // ---------------------------------------------------------------- the machinist
    /** Every 2 s, before the machinist's own loop (which keeps its hands off while the machine is held). */
    public void operate(ServerLevel sl, ProductionMachineBlockEntity pm) {
        brief = "";
        run(sl, pm);
        pm.crewNote(brief.isEmpty() ? HandRuns.taken(OrderManager.get(sl.getServer()), pm) : brief);
    }

    private void run(ServerLevel sl, ProductionMachineBlockEntity pm) {
        OrderManager om = OrderManager.get(sl.getServer());
        Task had = om.taskOf(id());
        if (had != null && !had.machine().equals(pm.getBlockPos())) { gone(); had = null; }
        long now = sl.getGameTime();
        if (pm.offForOrders()) {
            if (had != null) om.release(id());
            putBack(pm);
            prev = null; ran = "";
            waits(ProductionMachineBlockEntity.STOPPED_TEXT, "You stopped this machine. Resume it to go on");
            return;
        }
        if (had != null && pm.playersRun(true)) {   // a player took the machine over: their run is left alone
            om.release(id()); ran = ""; prev = null; status = ""; coolUntil = now + 600;
            return;
        }
        Task t = had == null && now < coolUntil ? null
                : om.claim(id(), npc.owner(), sl, npc.blockPosition(), Set.of(pm.getBlockPos()), true, x -> (only == null || only().contains(x.jobId())) && feedable(sl, pm, x));
        if (t == null) {
            if (had != null) { stop(pm); om.release(id()); }
            if (prev != null) {
                if (pm.inProcess() && pm.running()) { pm.hold(); pm.endAfterCycle(); status = "Finishing the part in the machine"; return; }
                putBack(pm);
                prev = null; ran = "";   // switched off with a part half done: left as it is
            }
            idle(sl, om, pm);
            return;
        }
        Order o = om.order(t.order());
        Job job = Jobs.get(t.jobId());
        if (o == null || job == null) { om.release(id()); return; }
        pm.hold();
        String what = Planner.name(job.result().getItem()) + " for order #" + o.id;
        if (ran.isEmpty() || had == null || !had.key().equals(t.key())) {
            // a run of the machinist's own loop is finished first
            if (pm.inProcess() && !pm.jobId().equals(job.id())) {
                if (pm.running()) pm.endAfterCycle(); else pm.remoteRun(pm.jobId(), 1);
                status = "Finishing the part in the machine, then " + what;
                outputs(sl, om, pm);
                return;
            }
            if (pm.running() && !pm.inProcess()) pm.endAfterCycle();
            if (prev == null) prev = pm.jobId();
            if (!pm.remoteRun(job.id(), pm.isLab() ? -1 : t.sets())) { fail(om, o, pm, "A machine cannot make " + job.result().getHoverName().getString(), now); return; }
            ran = job.id(); hungrySince = 0;
            om.rebase(id(), pm.partsMade);
        } else if (!pm.jobId().equals(job.id())) {
            om.note(o, "Somebody changed the part on a machine of this order");
            om.release(id()); ran = ""; prev = null; status = ""; coolUntil = now + 600;
            return;
        }
        int out = Math.max(1, job.outCount()), done = (pm.partsMade - om.base(id())) / out;
        outputs(sl, om, pm);
        if (done >= t.sets()) {
            pm.endAfterCycle(); om.release(id());   // held: the own loop starts nothing before the pick is back
            status = "Finished " + what;
            return;
        }
        if (!pm.running() && !pm.inProcess()) { fail(om, o, pm, "A machine of this order was switched off", now); return; }
        int left = t.sets() - done - pm.batchNow();
        feed(sl, pm, job, left);
        status = "Making " + what + " (" + done * out + " of " + t.sets() * out + ")";
        if (!pm.inProcess() && left > 0 && !loaded(pm, job)) {
            waits("Waiting for material for " + what + missing(pm, job, left), "Needs" + missing(pm, job, left).replaceFirst("^: needs", "") + (helped(sl, pm.getBlockPos()) ? ", on the way" : ": put it in a chest here"));
            int has = 0;
            for (int slot : ProductionMachineBlockEntity.STOCK) has += pm.inv.getStackInSlot(slot).getCount();
            if (hungrySince == 0 || station != null && has > fed) hungrySince = now;
            fed = has;
            if (now - hungrySince > (station != null ? 6000 : 1200)) fail(om, o, pm, "Waiting for material at a machine", now);   // give it back, look again later
            return;
        }
        hungrySince = 0;
        String why = net.indcomplex.shop.ShopRegistry.problem(pm);
        boolean dead = pm.status() == ProductionMachineBlockEntity.Status.NO_POWER
                || net.indcomplex.chips.Chips.held(sl, pm.getBlockPos(), pm.machineType()) == ProductionMachineBlockEntity.Status.NO_POWER;
        if (dead) waits("Waiting on order #" + o.id + ": No power at the machine" + (pm.inProcess() ? ", it only finishes the part in it" : ""), "No power at the " + pm.machineType().display);
        else if (!pm.inProcess() && !why.isEmpty()) waits("Waiting on order #" + o.id + ": " + why, first(why));
    }

    private void fail(OrderManager om, Order o, ProductionMachineBlockEntity pm, String why, long now) {
        om.note(o, why);
        stop(pm); om.release(id()); putBack(pm);
        waits(why + " (order #" + o.id + ")", first(why));
        coolUntil = now + 600; hungrySince = 0;
    }

    // ---------------------------------------------------------------- 043 crew: who carries, and from where
    private boolean walks(ServerLevel sl, BlockPos p) { return Yards.walk(sl, npc.owner(), npc.blockPosition(), p); }

    /** Is a carrier at work on this land (for this building, or a general hauler)? */
    private boolean carrier(ServerLevel sl, BlockPos at) {
        net.indcomplex.chips.FabRole myRole = net.indcomplex.chips.FabRole.of(npc.role());
        for (IndustrialNpc n : Triggers.workersOf(sl.getServer(), npc.owner())) {
            if (!n.carriesForOrders() || n.order.full || n.level() != sl || !n.stuck().isEmpty() || !Yards.walk(sl, npc.owner(), n.blockPosition(), at)) continue;
            net.indcomplex.chips.FabRole cr = net.indcomplex.chips.FabRole.of(n.role());
            if (myRole != null && cr != null && cr.plant != myRole.plant) continue;
            return true;
        }
        return false;
    }
    /** A crew without its carrier (or whose own machine has been waiting >12s for material) fetches and puts away itself. */
    public boolean fetches(ServerLevel sl) {
        if (!Yards.on() || !net.indcomplex.chips.FabCrew.station(npc) || !npc.takesOrders()) return false;
        if (!carrier(sl, npc.blockPosition())) return true;
        long now = sl.getGameTime();
        for (WorkerJob w : npc.fab.values()) if (w.isHungry(now)) return true;
        return false;
    }
    private boolean helped(ServerLevel sl, BlockPos at) { return station != null && Yards.on() || carrier(sl, at); }

    /** Sets of a task whose goods are in the machine, beside it or (somebody carries) anywhere on this land. lacks = the first input that is short. */
    private boolean feedable(ServerLevel sl, ProductionMachineBlockEntity pm, Task t) { return lacks(sl, pm, t) == null; }
    private String lacks(ServerLevel sl, ProductionMachineBlockEntity pm, Task t) {
        Job job = Jobs.get(t.jobId());
        if (job == null) return "";
        List<BlockPos> near = beside(sl, pm);
        boolean helped = helped(sl, pm.getBlockPos());
        OrderManager om = OrderManager.get(sl.getServer());
        List<ItemStack> all = new ArrayList<>();
        for (BlockPos p : near) {
            IItemHandler h = Links.handler(sl, p);
            for (int i = 0; h != null && i < h.getSlots(); i++) if (!h.getStackInSlot(i).isEmpty()) all.add(h.getStackInSlot(i));
        }
        if (helped) {
            for (Yards.Lot l : Yards.lots(om, sl, npc.owner()))
                if (!l.crate() && !near.contains(l.at()) && Yards.walk(sl, npc.owner(), pm.getBlockPos(), l.at())) all.add(l.stack());
            for (var h : Yards.hands(sl, npc.owner())) if (Yards.walk(sl, npc.owner(), pm.getBlockPos(), h.at())) all.add(h.stack());
        }
        for (Job.Input in : job.inputs()) {
            int have = pm.count(in);
            for (ItemStack s : all) if (in.ingredient().test(s)) have += s.getCount();
            if (have >= in.count()) continue;
            String name = in.ingredient().getItems().length == 0 ? "material" : Planner.name(in.ingredient().getItems()[0].getItem()), far = Yards.elsewhere(om, sl, npc.owner(), pm.getBlockPos(), in);
            return in.count() - have + " " + name + (far.isEmpty() ? helped ? ": put it in a chest here" : ": put it in a chest touching this machine" : ": it is at " + far + (Share.drives(sl.getServer(), om.order(t.order())) ? ", the Manager sends a truck for it" : ", bring it here"));
        }
        if (pm.cuts(job)) return null;
        for (ItemStack s : all) if (s.getItem() instanceof MachineItems.InsertItem ins && ins.level >= insert(pm, job)) return null;
        return insertWord(job) + ": put it in a chest here";
    }

    /** Open orders this worker may serve: its employer's first, then co-op business teammates'. */
    private List<Order> orders(OrderManager om) {
        List<Order> own = new ArrayList<>(), mates = new ArrayList<>();
        UUID boss = npc.owner();
        if (boss == null) return own;
        for (Order o : om.openOrders()) {
            if (o.owner.equals(boss)) own.add(o);
            else if (net.indcomplex.business.Business.canUse(boss, o.owner)) mates.add(o);
        }
        own.addAll(mates);
        return own;
    }

    private List<Task> openTasks(OrderManager om) {
        UUID boss = npc.owner();
        if (boss == null) return List.of();
        List<Task> out = new ArrayList<>(om.openTasks(boss));
        Set<UUID> seen = new HashSet<>();
        seen.add(boss);
        for (Order o : orders(om)) if (seen.add(o.owner)) out.addAll(om.openTasks(o.owner));
        return out;
    }

    /** Why a machinist has no order task. */
    private void idle(ServerLevel sl, OrderManager om, ProductionMachineBlockEntity pm) {
        Order blocked = null, open = null;
        boolean any = false;
        for (Order o : orders(om)) {
            if (o.state.over() || o.paused) continue;
            any = true;
            if (!om.concerns(o, pm, only())) continue;
            if (open == null) open = o;
            if (blocked == null && o.state == Order.State.BLOCKED) blocked = o;
        }
        if (!any) { waits("", "No open order"); return; }
        if (pm.playersRun(true)) { waits("Running your job (" + net.indcomplex.shop.ShopRegistry.jobName(pm.job()) + "). Stop it to let the open orders use this machine.", "Your own run is on this machine" + (HandRuns.still(pm) ? ": " + first(HandRuns.why(pm)) : "")); return; }
        if (open == null) { waits("No open order needs this machine", "No open order needs this machine"); return; }
        String old = om.oldText(npc.owner());
        for (Task t : openTasks(om)) if (t.machine().equals(pm.getBlockPos()) && (only == null || only().contains(t.jobId()))) {
            String lacks = lacks(sl, pm, t);
            if (lacks == null) { waits("Waiting: starts order #" + t.order() + " in a moment", ""); return; }
            waits("Waiting: order #" + t.order() + " needs " + lacks + "." + (helped(sl, pm.getBlockPos()) ? "" : " Or hire a hauler.") + (old.isEmpty() ? "" : " " + old), "Needs " + lacks);
            return;
        }
        if (blocked != null) {
            String far = Yards.words(blocked, "");
            waits("Waiting on order #" + blocked.id + ": " + blocked.note + (old.isEmpty() || blocked.note.contains(old) ? "" : " " + old),
                    !old.isEmpty() ? "Look at your old chests here and type /robots mine" : !far.isEmpty() ? first(far) : first(blocked.note));
            return;
        }
        waits("Nothing to do until the other steps of order #" + open.id + " are done", "Waits for the other steps of order #" + open.id);
    }

    /** The containers next to the machine (the crate and docks are never a source). */
    private List<BlockPos> beside(ServerLevel sl, ProductionMachineBlockEntity pm) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos n : Multiblock.neighbors(pm.getBlockPos(), pm.facing(), pm.machineType())) {
            if (!net.indcomplex.core.ChunkGate.has(sl, n) || n.equals(pm.getBlockPos())) continue;
            var be = sl.getBlockEntity(n);
            if (be instanceof MachinePartBlockEntity || be instanceof ExportDockBE || be instanceof ShipCrateBE || be instanceof ProductionMachineBlockEntity) continue;
            BlockPos unit = OrderManager.unit(sl, n);   // 043 crew: a rack is one container, however many of its cells touch the machine
            if (!out.contains(unit) && Links.handler(sl, unit) != null && Sites.mayUse(sl, npc.owner(), unit)) out.add(unit);
        }
        return out;
    }

    /** 043 crew: the Quality Lab cuts nothing. Without a carrier its worker waited for a cutting insert for ever. */
    private static int insert(ProductionMachineBlockEntity pm, Job job) { return pm.isLab() ? 0 : job.insertLevel(); }

    private static boolean loaded(ProductionMachineBlockEntity pm, Job job) {
        for (Job.Input in : job.inputs()) if (pm.count(in) < in.count()) return false;
        return pm.cuts(job);
    }

    private static String insertWord(Job job) { int l = job.insertLevel(); return l <= 1 ? "a carbide insert" : l == 2 ? "a ceramic insert" : "a CBN insert"; }

    private static String missing(ProductionMachineBlockEntity pm, Job job, int left) {
        for (Job.Input in : job.inputs()) if (pm.count(in) < in.count() && in.ingredient().getItems().length > 0)
            return ": needs " + (in.count() * left - pm.count(in)) + " " + Planner.name(in.ingredient().getItems()[0].getItem());
        return ": needs " + insertWord(job);
    }

    /** Stock of another part out, then only what this task is still short of, from the containers next to the machine. */
    private void feed(ServerLevel sl, ProductionMachineBlockEntity pm, Job job, int left) {
        List<BlockPos> near = beside(sl, pm);
        for (int slot : ProductionMachineBlockEntity.STOCK) {
            ItemStack s = pm.inv.getStackInSlot(slot);
            if (s.isEmpty() || pm.wantsStock(s)) continue;
            for (BlockPos p : near) {
                IItemHandler h = Links.handler(sl, p);
                if (h == null || s.isEmpty()) continue;
                s = ItemHandlerHelper.insertItemStacked(h, s.copy(), false);
                pm.inv.setStackInSlot(slot, s);
            }
        }
        if (left <= 0) return;
        for (BlockPos p : near) {
            IItemHandler h = Links.handler(sl, p);
            if (h == null) continue;
            pm.stockFrom(job, h, Math.min(left, FEED_SETS));
            pm.freshInsert(job, h);
        }
    }

    /** Finished parts: into the order's crate or dock when it stands next to the machine, else a container next to it. */
    private void outputs(ServerLevel sl, OrderManager om, ProductionMachineBlockEntity pm) {
        Set<BlockPos> round = Multiblock.neighbors(pm.getBlockPos(), pm.facing(), pm.machineType()).stream().map(BlockPos::immutable).collect(java.util.stream.Collectors.toSet());
        List<BlockPos> near = beside(sl, pm);
        for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
            ItemStack s = pm.inv.getStackInSlot(i);
            if (s.isEmpty()) continue;
            for (Order o : orders(om)) {
                BlockPos to = om.target(o);
                if (s.isEmpty() || to == null || !round.contains(to)) continue;
                int n = Math.min(s.getCount(), om.wants(sl, o, s, id()));
                if (n <= 0) continue;
                ItemStack rest = ItemHandlerHelper.insertItemStacked(Links.handler(sl, to), s.copyWithCount(n), false);
                s = s.copyWithCount(s.getCount() - n + rest.getCount());
                pm.inv.setStackInSlot(i, s);
            }
            for (BlockPos p : near) {
                IItemHandler h = Links.handler(sl, p);
                if (h == null || s.isEmpty()) continue;
                s = ItemHandlerHelper.insertItemStacked(h, s.copy(), false);
                pm.inv.setStackInSlot(i, s);
            }
        }
    }

    public void rest() {
        if (walk == null && goal == null && status.isEmpty()) return;
        walk = null; goal = null; goalKind = 0; drop(); status = ""; brief = ""; activeReserve = "";
        if (npc.level() instanceof ServerLevel sl) OrderManager.get(sl.getServer()).unreserve(id());
    }

    // ---------------------------------------------------------------- the loader or hauler
    private int load() { return npc.role().equals("loader") || !npc.carriesForOrders() ? 32 : 64; }

    /** One step: walk to a place, and there move one stack. Items only move within reach. */
    public void carry(ServerLevel sl) {
        var range = npc.getAttribute(Attributes.FOLLOW_RANGE);
        if (range != null && range.getBaseValue() < 96) range.setBaseValue(96);
        if (npc.getNavigation() instanceof GroundPathNavigation g) g.setCanOpenDoors(true);
        OrderManager om = OrderManager.get(sl.getServer());
        long now = sl.getGameTime();
        outOfReach.values().removeIf(until -> until < now);
        walk = null; brief = "";
        force = !npc.getMainHandItem().isEmpty();
        if (force) { deliver(sl, om); return; }
        full = false;
        boolean open = false;
        for (Order o : orders(om)) open |= !o.state.over() && !o.paused;
        if (!open) { om.unreserve(id()); activeReserve = ""; waits("", "No open order"); goal = null; goalKind = 0; drop(); return; }
        boolean hungryOwn = false;
        if (net.indcomplex.chips.FabCrew.station(npc)) {
            for (WorkerJob w : npc.fab.values()) if (w.isHungry(now)) { hungryOwn = true; break; }
        }
        String prevReserve = activeReserve;
        activeReserve = "";
        if (runCarry(sl, om, hungryOwn)) {
            if (!prevReserve.isEmpty() && !prevReserve.equals(activeReserve)) om.unreserveKey(prevReserve, id());
            return;
        }
        if (!outOfReach.isEmpty()) {   // 043 crew: only places without a way on foot are left: the goods get over all the same
            force = true;
            if (runCarry(sl, om, hungryOwn)) {
                if (!prevReserve.isEmpty() && !prevReserve.equals(activeReserve)) om.unreserveKey(prevReserve, id());
                return;
            }
        }
        om.unreserve(id());
        goal = null; goalKind = 0; drop();
        if (npc.homePos() != null && !inOwnPlant(npc.blockPosition()) && inOwnPlant(npc.homePos()) && sl.isLoaded(npc.homePos())) {
            BlockPos hp = npc.homePos();
            npc.teleportTo(hp.getX() + 0.5, hp.getY(), hp.getZ() + 0.5);
            npc.getNavigation().stop();
        }
        waits("Nothing to carry for the open orders right now", "");
        for (Order o : orders(om)) if (o.state == Order.State.BLOCKED && !o.paused && !Yards.strange(sl, o, om.target(o), npc.blockPosition())) { waits("Waiting on order #" + o.id + ": " + o.note, first(Yards.words(o, "").isEmpty() ? o.note : Yards.words(o, ""))); break; }
    }

    private boolean runCarry(ServerLevel sl, OrderManager om, boolean hungryOwn) {
        if (goal != null && !shut(goal) && (stand != null || (route != null && !route.done()))) {
            if (goalKind == 1 && collect(sl, om, goal)) return true;
            if (goalKind == 2 && bring(sl, om, goal)) return true;
            if (goalKind == 3 && ship(sl, om, goal)) return true;
        }
        if (hungryOwn) {
            if (bring(sl, om, null)) { goalKind = 2; return true; }
            if (collect(sl, om, null)) { goalKind = 1; return true; }
            if (ship(sl, om, null)) { goalKind = 3; return true; }
        } else {
            if (collect(sl, om, null)) { goalKind = 1; return true; }
            if (bring(sl, om, null)) { goalKind = 2; return true; }
            if (ship(sl, om, null)) { goalKind = 3; return true; }
        }
        return false;
    }

    private boolean reserve(OrderManager om, String key) {
        if (!om.reserve(key, id())) return false;
        activeReserve = key;
        return true;
    }

    private static String place(ServerLevel sl, BlockPos p) {
        return "the " + sl.getBlockState(p).getBlock().getName().getString() + " at " + p.getX() + " " + p.getY() + " " + p.getZ();
    }

    private boolean shut(BlockPos p) { return !force && outOfReach.containsKey(p); }

    private static boolean isDoorBlock(net.minecraft.world.level.block.Block b) {
        return b instanceof net.minecraft.world.level.block.DoorBlock
                || b instanceof net.minecraft.world.level.block.FenceGateBlock
                || b instanceof net.indcomplex.doors.DoorPanelBlock;
    }

    private static boolean nearDoor(ServerLevel sl, BlockPos p) {
        if (isDoorBlock(sl.getBlockState(p).getBlock())) return true;
        for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (isDoorBlock(sl.getBlockState(p.relative(dir)).getBlock())) return true;
        }
        return false;
    }

    private static boolean closedDoor(ServerLevel sl, BlockPos p) {
        var s = sl.getBlockState(p);
        if (s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return !s.getValue(net.minecraft.world.level.block.DoorBlock.OPEN);
        if (s.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock) return !s.getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN);
        if (s.getBlock() instanceof net.indcomplex.doors.DoorPanelBlock) return s.getValue(net.indcomplex.doors.DoorPanelBlock.LIFT) < 4;
        return false;
    }

    private boolean openDoorAt(ServerLevel sl, BlockPos p) {
        var s = sl.getBlockState(p);
        if (!net.indcomplex.automation.RobotPathing.opens(sl, p, s, npc.owner())) return false;
        if (s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock d) {
            BlockPos low = s.getValue(net.minecraft.world.level.block.DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER ? p.below() : p;
            d.setOpen(npc, sl, sl.getBlockState(low), low, true);
            return true;
        } else if (s.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock) {
            sl.setBlock(p, s.setValue(net.minecraft.world.level.block.FenceGateBlock.OPEN, true), 10);
            return true;
        } else if (s.getBlock() instanceof net.indcomplex.doors.DoorPanelBlock) {
            var door = net.indcomplex.doors.Door.find(sl, p);
            if (door != null) { net.indcomplex.doors.DoorControl.passage(sl, door); return true; }
        }
        return false;
    }

    private BlockPos bestStand(ServerLevel sl, List<BlockPos> stands) {
        boolean hasSite = npc.getPersistentData().getIntArray("FabSite").length == 4;
        BlockPos anchor = npc.homePos() != null && !npc.homePos().equals(BlockPos.ZERO) ? npc.homePos() : npc.blockPosition();
        BlockPos best = null;
        boolean bestSite = false;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos s : stands) {
            if (!sl.isLoaded(s) || closedDoor(sl, s)) continue;
            var box = npc.getBoundingBox().move(s.getX() + 0.5 - npc.getX(), s.getY() - npc.getY(), s.getZ() + 0.5 - npc.getZ()).deflate(0.05);
            if (!sl.noCollision(npc, box)) continue;
            boolean site = !hasSite || inOwnPlant(s);
            double dist = s.distSqr(anchor);
            if (best == null || (site && !bestSite) || (site == bestSite && dist < bestDist)) {
                best = s;
                bestSite = site;
                bestDist = dist;
            }
        }
        return best;
    }

    /** True = close enough to move goods. Else walks to a side of it that a path leads to; without one it counts as shut, and when there is no other work the goods change hands after a short wait. */
    private boolean reach(ServerLevel sl, BlockPos p, List<BlockPos> stands) {
        long now = sl.getGameTime();
        for (BlockPos s : stands) if (Math.abs(npc.getY() - s.getY()) <= 2 && npc.distanceToSqr(s.getX() + 0.5, s.getY(), s.getZ() + 0.5) <= 2.3) { goal = null; goalKind = 0; drop(); return true; }
        if (!p.equals(goal)) { drop(); goal = p; sides = 0; forceAt = now; gainAt = now; nearest = 1e9; }
        if (outOfReach.containsKey(p)) {
            if (now - forceAt < HAND_OVER) { brief = "No way on foot to " + place(sl, p); return false; }
            if (!stands.isEmpty()) {
                BlockPos dest = bestStand(sl, stands);
                if (dest != null && sl.isLoaded(dest)) {
                    npc.teleportTo(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5);
                    npc.getNavigation().stop();
                }
            }
            goal = null; goalKind = 0;
            return true;
        }
        if (route == null) {
            if (!npc.onGround()) return false;
            route = Route.ask(sl, npc.owner(), npc.blockPosition(), stands);
        }
        if (!route.done()) { gainAt = now; return false; }
        if (route.legs() != null) {
            var legs = route.legs();
            boolean next = stand == null;
            while (legs.size() > 1) {
                BlockPos cur = legs.peek();
                if (Math.abs(npc.getY() - cur.getY()) <= 1.2 && npc.distanceToSqr(cur.getX() + 0.5, cur.getY(), cur.getZ() + 0.5) < 2.25) {
                    legs.poll();
                    next = true;
                } else break;
            }
            stand = legs.peek();
            if (next) {
                nearest = 1e9;
                gainAt = now;
                var legPath = npc.getNavigation().createPath(stand, 0);
                if (legPath != null && legPath.canReach()) npc.getNavigation().moveTo(legPath, 1.35);
                else gainAt = now - STUCK;
            }
            double d = Math.sqrt(npc.distanceToSqr(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5));
            if (d < nearest - 0.5) { nearest = d; gainAt = now; }
            if (now - gainAt < STUCK) { walk = stand; return false; }
            // Stalled on a doorway/pillar/corner: step cleanly onto the verified route cell so carriers never bounce forever
            if (stand != null && sl.isLoaded(stand)) {
                if (closedDoor(sl, stand)) {
                    if (openDoorAt(sl, stand)) {
                        gainAt = now;
                        walk = stand;
                        return false;
                    }
                } else {
                    npc.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
                    npc.getNavigation().stop();
                    legs.poll();
                    nearest = 1e9;
                    gainAt = now;
                    if (legs.isEmpty()) { stand = null; goal = null; goalKind = 0; drop(); return true; }
                    stand = legs.peek();
                    walk = stand;
                    var nextPath = npc.getNavigation().createPath(stand, 0);
                    if (nextPath != null && nextPath.canReach()) npc.getNavigation().moveTo(nextPath, 1.35);
                    return false;
                }
            }
            drop();
            if (++sides < 2) { gainAt = now; return false; }
        }
        drop();
        outOfReach.put(p, now + 2400);
        forceAt = now;
        return false;
    }
    private void drop() {
        if (route != null) route.drop();
        route = null;
        if (stand != null) npc.getNavigation().stop();
        stand = null;
    }
    private boolean reach(ServerLevel sl, BlockPos box) { return reach(sl, box, standsAt(sl, box)); }
    private static BlockPos front(ProductionMachineBlockEntity pm) { return Multiblock.cell(pm.getBlockPos(), pm.facing(), pm.machineType().w / 2, 0, -1); }
    private boolean reach(ServerLevel sl, ProductionMachineBlockEntity pm) {
        List<BlockPos> at = new ArrayList<>(standsAt(sl, pm.getBlockPos()));
        return reach(sl, front(pm), at);
    }

    /** True when pos lies inside this FabCrew worker's own facility box. */
    private boolean inOwnPlant(BlockPos pos) {
        int[] s = npc.getPersistentData().getIntArray("FabSite");
        return s.length == 4 && pos.getX() >= s[0] && pos.getX() <= s[2] && pos.getZ() >= s[1] && pos.getZ() <= s[3];
    }

    /** True when task belongs to this crew member's plant (its machine or its job chain). */
    private static boolean samePlant(ServerLevel sl, net.indcomplex.chips.FabRole.Plant myPlant, Task task) {
        if (myPlant == null) return false;
        ProductionMachineBlockEntity pm = machine(sl, task.machine());
        if (pm != null && myPlant.has(pm.machineType())) return true;
        if (myPlant == net.indcomplex.chips.FabRole.Plant.CHIP && task.jobId().startsWith(Jobs.INSPECT)) return true;
        return net.indcomplex.chips.FabCrew.chain(myPlant).contains(task.jobId());
    }

    /** True when this order's item is made by this plant. */
    private static boolean makesOrder(net.indcomplex.chips.FabRole.Plant plant, Order o) {
        if (plant == null) return false;
        String path = net.indcomplex.economy.Prices.path(o.item);
        if (plant.products.contains(path)) return true;
        if (plant == net.indcomplex.chips.FabRole.Plant.CHIP && (path.equals("silicon_wafer") || path.equals("accelerator_card")
                || net.indcomplex.chips.ChipJobs.FAMILIES.stream().anyMatch(f -> path.equals(net.indcomplex.chips.ChipJobs.chipId(f.id())))
                || net.indcomplex.clients.avionics.Avionics.CHIPS.contains(path))) return true;
        Item it = net.indcomplex.economy.Prices.item(o.item);
        if (it != null) {
            Set<String> ch = net.indcomplex.chips.FabCrew.chain(plant);
            for (Job j : Planner.jobsFor(it)) if (ch.contains(j.id())) return true;
        }
        return false;
    }

    private List<Map.Entry<UUID, OrderData.Held>> tasks(ServerLevel sl, OrderManager om) {
        List<Map.Entry<UUID, OrderData.Held>> out = new ArrayList<>(om.crewTasks(npc.owner()));
        out.removeIf(e -> !walks(sl, e.getValue().task().machine()));
        List<UUID> own = npc.stationIds();
        net.indcomplex.chips.FabRole myRole = net.indcomplex.chips.FabRole.of(npc.role());
        net.indcomplex.chips.FabRole.Plant myPlant = myRole == null ? null : myRole.plant;
        out.sort(java.util.Comparator.<Map.Entry<UUID, OrderData.Held>, Boolean>comparing(e -> !own.contains(e.getKey()))
                .thenComparing(e -> !samePlant(sl, myPlant, e.getValue().task()))
                .thenComparing(e -> !inOwnPlant(e.getValue().task().machine())));
        return out;
    }
    private List<BlockPos> nearest(ServerLevel sl, java.util.Collection<BlockPos> all) {
        List<BlockPos> out = new ArrayList<>(all);
        out.removeIf(p -> !walks(sl, p));
        BlockPos anchor = npc.homePos() != null ? npc.homePos() : npc.blockPosition();
        out.sort(java.util.Comparator.<BlockPos, Boolean>comparing(p -> !inOwnPlant(p))
                .thenComparingDouble(p -> p.distSqr(anchor)));
        return out;
    }

    private static boolean samePlantMachine(ServerLevel sl, net.indcomplex.chips.FabRole.Plant myPlant, BlockPos at) {
        if (myPlant == null) return false;
        ProductionMachineBlockEntity pm = machine(sl, at);
        return pm != null && myPlant.has(pm.machineType());
    }

    private boolean collect(ServerLevel sl, OrderManager om, BlockPos onlyGoal) {
        Set<BlockPos> crew = new HashSet<>();
        for (IndustrialNpc n : Triggers.workersOf(sl.getServer(), npc.owner())) crew.addAll(n.stations());
        Set<BlockPos> working = new HashSet<>();
        Map<BlockPos, Item> later = new HashMap<>();   // 0421: an on-site supply still being made: all of it in one walk, not piece by piece
        for (var e : om.crewTasks(npc.owner())) {
            Task t = e.getValue().task();
            working.add(t.machine());
            if (Jobs.SITE.contains(t.jobId()) && unfinished(machine(sl, t.machine()), t, e.getValue().base())) later.put(t.machine(), Jobs.get(t.jobId()).output().get());
        }
        Set<BlockPos> all = new LinkedHashSet<>(crew);
        all.addAll(om.outputs(npc.owner()));
        for (Order o : orders(om)) all.addAll(om.outputs(o.owner));
        List<BlockPos> sorted = new ArrayList<>(all);
        sorted.removeIf(p -> !walks(sl, p));
        List<BlockPos> ownStations = npc.stations();
        net.indcomplex.chips.FabRole myRole = net.indcomplex.chips.FabRole.of(npc.role());
        net.indcomplex.chips.FabRole.Plant myPlant = myRole == null ? null : myRole.plant;
        BlockPos anchor = npc.homePos() != null ? npc.homePos() : npc.blockPosition();
        sorted.sort(java.util.Comparator.<BlockPos, Boolean>comparing(at -> !ownStations.contains(at))
                .thenComparing(at -> !samePlantMachine(sl, myPlant, at))
                .thenComparing(at -> !inOwnPlant(at))
                .thenComparingDouble(at -> at.distSqr(anchor)));
        for (BlockPos at : sorted) {
            ProductionMachineBlockEntity pm = machine(sl, at);
            boolean attended = crew.contains(at);
            if (pm == null || shut(front(pm)) || (onlyGoal != null && !onlyGoal.equals(front(pm))) || pm.playersRun(attended) || !attended && (pm.held() || pm.running())) continue;
            for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
                ItemStack s = pm.inv.getStackInSlot(i);
                if (s.isEmpty() || later.get(at) == s.getItem() || attended && roomBeside(sl, pm, s) || !working.contains(at) && !ordered(sl, om, s) || store(sl, om, s) == null
                        || !reserve(om, "out:" + at.asLong())) continue;
                status = "Taking " + Planner.name(s.getItem()) + " from the machine";
                if (reach(sl, pm)) take(sl, om, pm, i);
                return true;
            }
            // 043 crew: goods of another part left in the stock slots make room for this order
            if (working.contains(at) && attended && !pm.inProcess()) {
                for (int slot : ProductionMachineBlockEntity.STOCK) {
                    ItemStack s = pm.inv.getStackInSlot(slot);
                    if (s.isEmpty() || pm.wantsStock(s) || !crewsOwn(om, pm) || store(sl, om, s) == null || !reserve(om, "out:" + at.asLong())) continue;
                    status = "Clearing " + Planner.name(s.getItem()) + " out of the machine";
                    if (reach(sl, pm)) take(sl, om, pm, slot);
                    return true;
                }
                // All 12 STOCK slots filled by one input while another required input is missing: clear 1 excess stack back to storage
                if (crewsOwn(om, pm) && pm.job() != null) {
                    boolean allFull = true;
                    for (int slot : ProductionMachineBlockEntity.STOCK) if (pm.inv.getStackInSlot(slot).isEmpty()) { allFull = false; break; }
                    boolean missingIn = allFull && pm.job().inputs().stream().anyMatch(in -> pm.count(in) < in.count());
                    if (missingIn) {
                        for (int slot : ProductionMachineBlockEntity.STOCK) {
                            ItemStack s = pm.inv.getStackInSlot(slot);
                            if (s.isEmpty() || store(sl, om, s) == null) continue;
                            boolean surplus = false;
                            for (Job.Input in : pm.job().inputs()) {
                                if (in.ingredient().test(s) && pm.count(in) - s.getCount() >= in.count()) { surplus = true; break; }
                            }
                            if (!surplus || !reserve(om, "out:" + at.asLong())) continue;
                            status = "Making room in the machine";
                            if (reach(sl, pm)) take(sl, om, pm, slot);
                            return true;
                        }
                    }
                }
            }
            // Idle attended machine holding stranded stock needed by another task (not needed on this machine)
            if (!working.contains(at) && attended && !pm.running() && !pm.inProcess() && !pm.playersRun(true)) {
                List<Task> open = openTasks(om);
                List<Map.Entry<UUID, OrderData.Held>> held = om.crewTasks(npc.owner());
                for (int slot : ProductionMachineBlockEntity.STOCK) {
                    ItemStack s = pm.inv.getStackInSlot(slot);
                    if (s.isEmpty() || store(sl, om, s) == null) continue;
                    boolean forHere = false, forOther = false;
                    for (Task ot : open) {
                        Job oj = Jobs.get(ot.jobId());
                        if (oj == null || oj.inputs().stream().noneMatch(in -> in.ingredient().test(s))) continue;
                        if (ot.machine().equals(at)) { forHere = true; break; }
                        forOther = true;
                    }
                    if (!forHere && !forOther) {
                        for (var he : held) {
                            Task ht = he.getValue().task();
                            if (ht.machine().equals(at)) continue;
                            Job hj = Jobs.get(ht.jobId());
                            if (hj != null && hj.inputs().stream().anyMatch(in -> in.ingredient().test(s))) { forOther = true; break; }
                        }
                    }
                    if (forHere || !forOther || !reserve(om, "out:" + at.asLong())) continue;
                    status = "Clearing " + Planner.name(s.getItem()) + " out of the machine";
                    if (reach(sl, pm)) take(sl, om, pm, slot);
                    return true;
                }
            }
        }
        return false;
    }
    /** Its machine has sets to go and two free places for what comes out. */
    private static boolean unfinished(ProductionMachineBlockEntity pm, Task t, int base) {
        Job job = Jobs.get(t.jobId());
        if (pm == null || job == null || !pm.jobId().equals(job.id()) || (pm.partsMade - base) / Math.max(1, job.outCount()) >= t.sets()) return false;
        int free = 0;
        for (int i = 0; i < ProductionMachineBlockEntity.OUT_N; i++) if (pm.inv.getStackInSlot(ProductionMachineBlockEntity.OUT0 + i).isEmpty()) free++;
        return free >= 2;
    }
    private void take(ServerLevel sl, OrderManager om, ProductionMachineBlockEntity pm, int slot) {
        ItemStack s = pm.inv.getStackInSlot(slot);
        BlockPos to = store(sl, om, s);
        IItemHandler h = to == null ? null : Links.handler(sl, to);
        int n = h == null ? 0 : Math.min(Math.min(load(), s.getCount()), AutomatonEntity.fits(h, s));
        if (n > 0) npc.orderCarry(pm.inv.extractItem(slot, n, false), to);
    }
    /** Does the machine have the part of its order picked? */
    private boolean crewsOwn(OrderManager om, ProductionMachineBlockEntity pm) {
        return om.crewTasks(npc.owner()).stream().anyMatch(e -> e.getValue().task().machine().equals(pm.getBlockPos()) && e.getValue().task().jobId().equals(pm.jobId()));
    }
    private boolean ordered(ServerLevel sl, OrderManager om, ItemStack s) {
        for (Order o : orders(om)) if (om.wants(sl, o, s, id()) > 0) return true;
        return false;
    }
    private boolean roomBeside(ServerLevel sl, ProductionMachineBlockEntity pm, ItemStack s) {
        for (BlockPos p : beside(sl, pm)) {
            IItemHandler h = Links.handler(sl, p);
            if (h != null && AutomatonEntity.fits(h, s) > 0) return true;
        }
        return false;
    }

    /** How many of this stack the machine's task is still short of, counting what is next to it (the machinist takes that). */
    private int shortOf(ServerLevel sl, ProductionMachineBlockEntity pm, Task t, int base, ItemStack s) {
        Job job = Jobs.get(t.jobId());
        if (job == null || !pm.jobId().equals(job.id())) return 0;
        if (s.getItem() instanceof MachineItems.InsertItem it)
            return insert(pm, job) > 0 && it.level >= insert(pm, job) && !pm.cuts(job) && (!pm.inProcess() || pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty()) ? 1 : 0;
        int left = t.sets() - (pm.partsMade - base) / Math.max(1, job.outCount()) - pm.batchNow();
        if (left <= 0) return 0;
        for (Job.Input in : job.inputs()) {
            if (!in.ingredient().test(s)) continue;
            int n = in.count() * Math.min(left, FEED_SETS) - pm.count(in);
            for (BlockPos p : beside(sl, pm)) {
                IItemHandler h = Links.handler(sl, p);
                for (int i = 0; h != null && i < h.getSlots(); i++) if (in.ingredient().test(h.getStackInSlot(i))) n -= h.getStackInSlot(i).getCount();
            }
            return Math.max(0, n);
        }
        return 0;
    }

    /** Material from storage to a machine that is short of it. */
    private boolean bring(ServerLevel sl, OrderManager om, BlockPos onlyGoal) {
        for (var e : tasks(sl, om)) {
            Task t = e.getValue().task();
            ProductionMachineBlockEntity pm = machine(sl, t.machine());
            Job job = Jobs.get(t.jobId());
            Order o = om.order(t.order());
            if (pm == null || job == null || o == null || shut(front(pm))) continue;
            List<Item> items = new ArrayList<>();
            for (Job.Input in : job.inputs()) {
                for (ItemStack s : t.inputs()) if (in.ingredient().test(s)) items.add(s.getItem());
                for (ItemStack s : in.ingredient().getItems()) items.add(s.getItem());
            }
            if (insert(pm, job) > 0) items.addAll(List.of(Machines.CARBIDE_INSERT.get(), Machines.CERAMIC_INSERT.get(), Machines.CBN_INSERT.get()));
            List<BlockPos> near = beside(sl, pm);
            for (Item item : items) {
                ItemStack like = ItemStack.EMPTY;   // the stack "want" was worked out for: inspected and other wafers are the same item
                int want = 0;
                for (BlockPos p : nearest(sl, om.sources(o, item))) {
                    if (near.contains(p) || p.equals(t.machine()) || shut(p) || (onlyGoal != null && !onlyGoal.equals(p))) continue;
                    IItemHandler h = Links.handler(sl, p);
                    if (h == null) continue;
                    for (int i = 0; i < h.getSlots(); i++) {
                        ItemStack s = h.getStackInSlot(i);
                        if (!s.is(item)) continue;
                        if (like.isEmpty() || !ItemStack.isSameItemSameComponents(like, s)) { like = s.copy(); want = shortOf(sl, pm, t, e.getValue().base(), s); }
                        if (want <= 0) continue;
                        int n = Math.min(Math.min(want, load()), Math.min(s.getCount(), s.getMaxStackSize()));
                        if (!(s.getItem() instanceof MachineItems.InsertItem)) n -= ItemHandlerHelper.insertItem(pm.automationHandler(), s.copyWithCount(n), true).getCount();
                        if (n <= 0) continue;
                        if (h.extractItem(i, n, true).isEmpty() || !reserve(om, "feed:" + t.key())) continue;
                        status = "Bringing " + Planner.name(item) + " for order #" + o.id;
                        if (reach(sl, p)) npc.orderCarry(h.extractItem(i, n, false), p);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Parts in storage (or left in a machine) to the order's crate or dock. */
    private boolean ship(ServerLevel sl, OrderManager om, BlockPos onlyGoal) {
        net.indcomplex.chips.FabRole myRole = net.indcomplex.chips.FabRole.of(npc.role());
        net.indcomplex.chips.FabRole.Plant myPlant = myRole == null ? null : myRole.plant;
        List<Order> orders = new ArrayList<>(orders(om));
        orders.sort(java.util.Comparator.comparing(o -> !makesOrder(myPlant, o)));
        for (Order o : orders) {
            if (o.state.over() || o.state == Order.State.SHIPPING || o.paused) continue;
            BlockPos to = om.target(o);
            if (to == null || shut(to) || !walks(sl, to)) continue;
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(o.item));
            for (BlockPos p : nearest(sl, om.sources(o, item))) {
                if (p.equals(to) || shut(p) || machine(sl, p) != null || (onlyGoal != null && !onlyGoal.equals(p))) continue;
                IItemHandler h = Links.handler(sl, p);
                for (int i = 0; h != null && i < h.getSlots(); i++) {
                    ItemStack s = h.extractItem(i, load(), true);
                    if (s.isEmpty()) continue;
                    int n = Math.min(s.getCount(), om.wants(sl, o, s, id()));
                    if (n <= 0 || !reserve(om, "crate:" + o.id)) continue;
                    status = "Taking " + Planner.name(item) + " to the " + (o.kind == Order.EXPORT ? "dock" : "crate") + " for order #" + o.id;
                    if (reach(sl, p)) npc.orderCarry(h.extractItem(i, n, false), p);
                    return true;
                }
            }
        }
        return false;
    }

    /** A container with room: where it came from first, then containers nearest home/own building. Never a crate or dock. */
    private BlockPos store(ServerLevel sl, OrderManager om, ItemStack s) {
        BlockPos from = npc.carriedFrom();
        BlockPos home = npc.homePos() != null ? npc.homePos() : npc.blockPosition();
        List<BlockPos> all = new ArrayList<>();
        if (from != null && walks(sl, from)) all.add(from);
        Set<BlockPos> known = new LinkedHashSet<>(om.containers(npc.owner()));
        for (Order o : orders(om)) known.addAll(om.containers(o.owner));
        List<BlockPos> rest = new ArrayList<>(known);
        rest.removeIf(p -> !walks(sl, p) || p.equals(from));
        rest.sort(java.util.Comparator.<BlockPos, Boolean>comparing(outOfReach::containsKey)
                .thenComparing(p -> !inOwnPlant(p))
                .thenComparingDouble(p -> p.distSqr(home)));
        all.addAll(rest);
        all.sort(java.util.Comparator.comparing(outOfReach::containsKey));   // one without a way on foot only when there is no other
        for (BlockPos p : all) {
            if (!net.indcomplex.core.ChunkGate.has(sl, p)) continue;
            var be = sl.getBlockEntity(p);
            if (be == null || !OrderManager.keepsSupplies(be)) continue;
            IItemHandler h = Links.handler(sl, p);
            if (h != null && AutomatonEntity.fits(h, s) > 0) return p;
        }
        return null;
    }

    /** The stack in the hand: to a machine short of it, else an order's crate or dock, else back into storage. */
    private void deliver(ServerLevel sl, OrderManager om) {
        ItemStack hand = npc.getMainHandItem();
        String name = Planner.name(hand.getItem());
        String prevReserve = activeReserve;
        activeReserve = "";
        for (var e : tasks(sl, om)) {
            Task t = e.getValue().task();
            ProductionMachineBlockEntity pm = machine(sl, t.machine());
            if (pm == null) continue;
            int want = Math.min(hand.getCount(), shortOf(sl, pm, t, e.getValue().base(), hand));
            IItemHandler mh = pm.automationHandler();
            ItemStack weak = pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT);
            if (want > 0 && hand.getCount() == 1 && hand.getItem() instanceof MachineItems.InsertItem && !weak.isEmpty()) {
                if (!this.reserve(om, "feed:" + t.key())) continue;
                if (!prevReserve.isEmpty() && !prevReserve.equals(activeReserve)) om.unreserveKey(prevReserve, id());
                status = "Changing the cutting insert for order #" + t.order();
                if (reach(sl, pm)) {
                    ItemStack old = weak.copy();
                    pm.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, hand.copy());
                    npc.orderCarry(old, null);
                    om.unreserveKey(activeReserve, id());
                    activeReserve = "";
                }
                return;
            }
            if (want <= 0 || ItemHandlerHelper.insertItem(mh, hand.copyWithCount(want), true).getCount() >= want) continue;
            if (!this.reserve(om, "feed:" + t.key())) continue;
            if (!prevReserve.isEmpty() && !prevReserve.equals(activeReserve)) om.unreserveKey(prevReserve, id());
            status = "Bringing " + name + " for order #" + t.order();
            if (reach(sl, pm)) {
                ItemStack rest = ItemHandlerHelper.insertItem(mh, hand.copyWithCount(want), false);
                npc.orderCarry(hand.copyWithCount(hand.getCount() - want + rest.getCount()), null);
                om.unreserveKey(activeReserve, id());
                activeReserve = "";
            }
            return;
        }
        net.indcomplex.chips.FabRole myRole = net.indcomplex.chips.FabRole.of(npc.role());
        net.indcomplex.chips.FabRole.Plant myPlant = myRole == null ? null : myRole.plant;
        List<Order> orders = new ArrayList<>(orders(om));
        orders.sort(java.util.Comparator.comparing(o -> !makesOrder(myPlant, o)));
        for (Order o : orders) {
            BlockPos to = om.target(o);
            if (to == null || !walks(sl, to)) continue;
            int n = Math.min(hand.getCount(), om.wants(sl, o, hand, id()));
            if (n <= 0) continue;
            this.reserve(om, "crate:" + o.id);
            if (!prevReserve.isEmpty() && !prevReserve.equals(activeReserve)) om.unreserveKey(prevReserve, id());
            status = "Taking " + name + " to the " + (o.kind == Order.EXPORT ? "dock" : "crate") + " for order #" + o.id;
            IItemHandler h = Links.handler(sl, to);
            if (h != null && reach(sl, to)) {
                ItemStack rest = ItemHandlerHelper.insertItemStacked(h, hand.copyWithCount(n), false);
                npc.orderCarry(hand.copyWithCount(hand.getCount() - n + rest.getCount()), null);
                if (!activeReserve.isEmpty()) { om.unreserveKey(activeReserve, id()); activeReserve = ""; }
            }
            return;
        }
        if (!prevReserve.isEmpty()) om.unreserveKey(prevReserve, id());
        BlockPos back = store(sl, om, hand);
        if (back == null) {
            // the orders are gone from view (finished or cancelled): the worker's own pickup spot
            BlockPos from = npc.carriedFrom();
            if (from != null && Links.handler(sl, from) != null && AutomatonEntity.fits(Links.handler(sl, from), hand) > 0) back = from;
        }
        full = back == null;
        if (back == null) { waits("Waiting: no room to put the " + name + " down, still holding it", "No room for the " + name + ": put down a chest"); return; }
        status = "Putting " + name + " back";
        if (reach(sl, back)) {
            IItemHandler bh = Links.handler(sl, back);
            if (bh != null) npc.orderCarry(ItemHandlerHelper.insertItemStacked(bh, hand.copy(), false), null);
        }
    }

    /** Every place on the floor to stand at this container. */
    static List<BlockPos> standsAt(ServerLevel sl, BlockPos p) { return net.indcomplex.automation.Walker.stands(sl, p); }
    /** Is there a way on foot to one of them? */
    static boolean wayTo(IndustrialNpc n, BlockPos p) { return Route.now((ServerLevel) n.level(), n.owner(), n.blockPosition(), standsAt((ServerLevel) n.level(), p)).legs() != null; }
}
