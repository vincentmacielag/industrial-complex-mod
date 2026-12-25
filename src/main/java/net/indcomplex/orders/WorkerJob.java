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
    private static final int FEED_SETS = 8;        // stock put in ahead, like a machinist's own loop
    private static final int STUCK_STEPS = 30;     // steps without getting closer before a place counts as out of reach
    private final IndustrialNpc npc;
    private String ran = "";                        // the part this worker started for an order, "" = none
    private String prev;                            // the part picked before, to put back; null = nothing to put back
    private String status = "";
    private long coolUntil, hungrySince;
    private int fed;   // crew: what had been brought to the machine when it was last looked at
    private BlockPos walk, goal;
    private double nearest;
    private int noGain;
    private final Map<BlockPos, Long> outOfReach = new HashMap<>();

    public WorkerJob(IndustrialNpc npc) { this(npc, null, null); }
    public WorkerJob(IndustrialNpc npc, BlockPos station, Set<String> only) { this.npc = npc; this.station = station; this.only = only; }
    private final BlockPos station;
    private final Set<String> only;
    public Set<String> only() { return only; }

    /** What the worker is doing for which order, or why they stand still. "" = nothing to do with orders. */
    public String status() { return status; }
    public BlockPos walk() { return walk; }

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
        walk = null; goal = null; status = "";
        if (!(npc.level() instanceof ServerLevel sl)) return;
        OrderManager om = OrderManager.get(sl.getServer());
        om.unreserve(id());
        Task t = om.taskOf(id());
        if (t == null && ran.isEmpty() && prev == null) return;
        ProductionMachineBlockEntity pm = machine(sl, t != null ? t.machine() : station != null ? station : npc.machinePos());
        if (pm != null) {
            stop(pm);
            putBack(pm);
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
        OrderManager om = OrderManager.get(sl.getServer());
        Task had = om.taskOf(id());
        if (had != null && !had.machine().equals(pm.getBlockPos())) { gone(); had = null; }
        long now = sl.getGameTime();
        if (pm.offForOrders()) {
            if (had != null) om.release(id());
            putBack(pm);
            prev = null; ran = "";
            status = ProductionMachineBlockEntity.STOPPED_TEXT;
            return;
        }
        if (had != null && pm.playersRun(true)) {   // a player took the machine over: their run is left alone
            om.release(id()); ran = ""; prev = null; status = ""; coolUntil = now + 600;
            return;
        }
        Task t = had == null && now < coolUntil ? null
                : om.claim(id(), npc.owner(), sl, npc.blockPosition(), Set.of(pm.getBlockPos()), true, x -> (only == null || only.contains(x.jobId())) && feedable(sl, pm, x));
        if (t == null) {
            if (had != null) { stop(pm); om.release(id()); }
            if (prev != null) {
                if (pm.inProcess() && pm.running()) { pm.hold(); pm.endAfterCycle(); status = "Finishing the part in the machine"; return; }
                putBack(pm);
                prev = null; ran = "";   // switched off with a part half done: left as it is
            }
            status = idle(sl, om, pm);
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
            status = "Waiting for material for " + what + missing(pm, job, left);
            int has = 0;
            for (int slot : ProductionMachineBlockEntity.STOCK) has += pm.inv.getStackInSlot(slot).getCount();
            if (hungrySince == 0 || station != null && has > fed) hungrySince = now;
            fed = has;
            if (now - hungrySince > (station != null ? 6000 : 1200)) fail(om, o, pm, "Waiting for material at a machine", now);   // give it back, look again later
            return;
        }
        hungrySince = 0;
        String why = net.indcomplex.shop.ShopRegistry.problem(pm);
        boolean dead = pm.status() == ProductionMachineBlockEntity.Status.NO_POWER;
        if (dead) status = "Waiting on order #" + o.id + ": No power at the machine";
        else if (!pm.inProcess() && !why.isEmpty()) status = "Waiting on order #" + o.id + ": " + why;
    }

    private void fail(OrderManager om, Order o, ProductionMachineBlockEntity pm, String why, long now) {
        om.note(o, why);
        stop(pm); om.release(id()); putBack(pm);
        status = why + " (order #" + o.id + ")";
        coolUntil = now + 600; hungrySince = 0;
    }

    /** Who should bring it: a factory crew has its own carrier. */
    private String carrier(ServerLevel sl) {
        if (station == null) return "Put it there or hire a hauler.";
        return Triggers.hired(sl.getServer()).stream().anyMatch(h -> npc.owner().equals(h.owner()) && net.indcomplex.chips.FabRole.porter(h.role()))
                ? "The carrier of the crew has not brought it yet." : "Put it there or hire the crew's stores carrier.";
    }

    /** Why a machinist has no order task. */
    private String idle(ServerLevel sl, OrderManager om, ProductionMachineBlockEntity pm) {
        Order blocked = null;
        boolean open = false;
        for (Order o : om.orders(npc.owner())) {
            if (o.state.over() || o.paused) continue;
            open = true;
            if (blocked == null && o.state == Order.State.BLOCKED) blocked = o;
        }
        if (!open) return "";
        if (pm.playersRun(true)) return "Running your job (" + net.indcomplex.shop.ShopRegistry.jobName(pm.job()) + "). Stop it to let the open orders use this machine.";
        for (Task t : om.openTasks(npc.owner())) if (t.machine().equals(pm.getBlockPos()))
            return "Waiting: order #" + t.order() + " can be made here, but the material is not next to this machine. " + carrier(sl) + " " + om.oldText(npc.owner());
        if (blocked != null) return "Waiting on order #" + blocked.id + ": " + blocked.note;
        return "No open order needs this machine";
    }

    /** The containers next to the machine (the crate and docks are never a source). */
    private List<BlockPos> beside(ServerLevel sl, ProductionMachineBlockEntity pm) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos n : Multiblock.neighbors(pm.getBlockPos(), pm.facing(), pm.machineType())) {
            if (!net.indcomplex.core.ChunkGate.has(sl, n) || n.equals(pm.getBlockPos())) continue;
            var be = sl.getBlockEntity(n);
            if (be instanceof MachinePartBlockEntity || be instanceof ExportDockBE || be instanceof ShipCrateBE || be instanceof ProductionMachineBlockEntity) continue;
            if (Links.handler(sl, n) != null && Sites.mayUse(sl, npc.owner(), n)) out.add(n.immutable());
        }
        return out;
    }

    /** At least one set is at hand, or somebody can bring it. */
    private boolean feedable(ServerLevel sl, ProductionMachineBlockEntity pm, Task t) {
        Job job = Jobs.get(t.jobId());
        if (job == null) return false;
        for (IndustrialNpc n : Triggers.workersOf(sl.getServer(), npc.owner())) if (n.carriesForOrders() && n.level() == sl) return true;
        List<BlockPos> near = beside(sl, pm);
        for (Job.Input in : job.inputs()) {
            int have = pm.count(in);
            for (BlockPos p : near) {
                IItemHandler h = Links.handler(sl, p);
                for (int i = 0; h != null && i < h.getSlots(); i++) if (in.ingredient().test(h.getStackInSlot(i))) have += h.getStackInSlot(i).getCount();
            }
            if (have < in.count()) return false;
        }
        if (job.insertLevel() == 0 || !pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty()) return true;
        for (BlockPos p : near) {
            IItemHandler h = Links.handler(sl, p);
            for (int i = 0; h != null && i < h.getSlots(); i++)
                if (h.getStackInSlot(i).getItem() instanceof MachineItems.InsertItem ins && ins.level >= job.insertLevel()) return true;
        }
        return false;
    }

    private static boolean loaded(ProductionMachineBlockEntity pm, Job job) {
        for (Job.Input in : job.inputs()) if (pm.count(in) < in.count()) return false;
        return job.insertLevel() == 0 || !pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty();
    }

    private static String missing(ProductionMachineBlockEntity pm, Job job, int left) {
        for (Job.Input in : job.inputs()) if (pm.count(in) < in.count() && in.ingredient().getItems().length > 0)
            return ": needs " + (in.count() * left - pm.count(in)) + " " + Planner.name(in.ingredient().getItems()[0].getItem());
        return ": needs a cutting insert";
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
            if (job.insertLevel() > 0 && pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty()) {
                for (int s = 0; s < h.getSlots(); s++) {
                    if (!(h.getStackInSlot(s).getItem() instanceof MachineItems.InsertItem it) || it.level < job.insertLevel()) continue;
                    ItemStack got = h.extractItem(s, 1, false);
                    if (!got.isEmpty()) { pm.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, got); break; }
                }
            }
        }
    }

    /** Finished parts: into the order's crate or dock when it stands next to the machine, else a container next to it. */
    private void outputs(ServerLevel sl, OrderManager om, ProductionMachineBlockEntity pm) {
        Set<BlockPos> round = Multiblock.neighbors(pm.getBlockPos(), pm.facing(), pm.machineType()).stream().map(BlockPos::immutable).collect(java.util.stream.Collectors.toSet());
        List<BlockPos> near = beside(sl, pm);
        for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
            ItemStack s = pm.inv.getStackInSlot(i);
            if (s.isEmpty()) continue;
            for (Order o : om.orders(npc.owner())) {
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

    // ---------------------------------------------------------------- the loader or hauler
    private int load() { return npc.role().equals("loader") ? 16 : 64; }

    /** One step: walk to a place, and there move one stack. Items only move within reach. */
    public void carry(ServerLevel sl) {
        var range = npc.getAttribute(Attributes.FOLLOW_RANGE);
        if (range != null && range.getBaseValue() < 96) range.setBaseValue(96);
        if (npc.getNavigation() instanceof GroundPathNavigation g) g.setCanOpenDoors(true);
        OrderManager om = OrderManager.get(sl.getServer());
        long now = sl.getGameTime();
        outOfReach.values().removeIf(until -> until < now);
        walk = null;
        if (!npc.getMainHandItem().isEmpty()) { deliver(sl, om); return; }
        om.unreserve(id());
        boolean open = false;
        for (Order o : om.orders(npc.owner())) open |= !o.state.over() && !o.paused;
        if (!open) { status = ""; goal = null; return; }
        if (collect(sl, om) || bring(sl, om) || ship(sl, om)) return;
        goal = null;
        String why = "";
        for (Order o : om.orders(npc.owner())) if (!o.state.over() && o.state == Order.State.BLOCKED) { why = "Waiting on order #" + o.id + ": " + o.note; break; }
        if (!outOfReach.isEmpty()) { BlockPos p = outOfReach.keySet().iterator().next(); why = "Can't walk to " + place(sl, p); }
        status = why.isEmpty() ? "Nothing to carry for the open orders right now" : why;
    }

    private static String place(ServerLevel sl, BlockPos p) {
        return "the " + sl.getBlockState(p).getBlock().getName().getString() + " at " + p.getX() + " " + p.getY() + " " + p.getZ();
    }

    /** True = standing at it. Else walks there; a place that stays out of reach is left alone for a minute. */
    private boolean reach(ServerLevel sl, BlockPos p, BlockPos stand) {
        boolean floor = Math.abs(npc.getY() - stand.getY()) <= 2;   // never through a floor or ceiling
        double d = Math.sqrt(npc.distanceToSqr(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5));
        if (floor && (d <= 2.2 || npc.distanceToSqr(p.getX() + 0.5, p.getY(), p.getZ() + 0.5) <= 9)) { goal = null; return true; }
        if (!p.equals(goal)) { goal = p; nearest = d; noGain = 0; }
        else if (d < nearest - 0.5) { nearest = d; noGain = 0; }
        else if (++noGain > STUCK_STEPS) {
            outOfReach.put(p, sl.getGameTime() + 1200);
            status = "Can't walk to " + place(sl, p);
            goal = null; npc.getNavigation().stop();
            return false;
        }
        walk = p;
        return false;
    }
    private boolean reach(ServerLevel sl, BlockPos box) { return reach(sl, box, npc.standNear(box)); }
    private static BlockPos front(ProductionMachineBlockEntity pm) { return Multiblock.cell(pm.getBlockPos(), pm.facing(), pm.machineType().w / 2, 0, -1); }
    private boolean reach(ServerLevel sl, ProductionMachineBlockEntity pm) { return reach(sl, front(pm), front(pm)); }

    private boolean collect(ServerLevel sl, OrderManager om) {
        Set<BlockPos> crew = new HashSet<>();
        for (IndustrialNpc n : Triggers.workersOf(sl.getServer(), npc.owner())) crew.addAll(n.stations());
        Set<BlockPos> working = new HashSet<>();
        for (var e : om.crewTasks(npc.owner())) working.add(e.getValue().task().machine());
        Set<BlockPos> all = new LinkedHashSet<>(crew);
        all.addAll(om.outputs(npc.owner()));
        for (BlockPos at : all) {
            ProductionMachineBlockEntity pm = machine(sl, at);
            boolean attended = crew.contains(at);
            if (pm == null || outOfReach.containsKey(front(pm)) || pm.playersRun(attended) || !attended && (pm.held() || pm.running())) continue;
            for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
                ItemStack s = pm.inv.getStackInSlot(i);
                if (s.isEmpty() || attended && roomBeside(sl, pm, s) || !working.contains(at) && !ordered(sl, om, s) || store(sl, om, s) == null
                        || !om.reserve("out:" + at.asLong(), id())) continue;
                status = "Taking " + Planner.name(s.getItem()) + " from the machine";
                if (reach(sl, pm)) npc.orderCarry(pm.inv.extractItem(i, Math.min(load(), s.getCount()), false), store(sl, om, s));
                return true;
            }
        }
        return false;
    }
    private boolean ordered(ServerLevel sl, OrderManager om, ItemStack s) {
        for (Order o : om.orders(npc.owner())) if (om.wants(sl, o, s, id()) > 0) return true;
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
            return job.insertLevel() > 0 && it.level >= job.insertLevel() && pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty() ? 1 : 0;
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
    private boolean bring(ServerLevel sl, OrderManager om) {
        for (var e : om.crewTasks(npc.owner())) {
            Task t = e.getValue().task();
            ProductionMachineBlockEntity pm = machine(sl, t.machine());
            Job job = Jobs.get(t.jobId());
            Order o = om.order(t.order());
            if (pm == null || job == null || o == null || outOfReach.containsKey(front(pm))) continue;
            List<Item> items = new ArrayList<>();
            for (Job.Input in : job.inputs()) {
                for (ItemStack s : t.inputs()) if (in.ingredient().test(s)) items.add(s.getItem());
                for (ItemStack s : in.ingredient().getItems()) items.add(s.getItem());
            }
            if (job.insertLevel() > 0) items.addAll(List.of(Machines.CARBIDE_INSERT.get(), Machines.CERAMIC_INSERT.get(), Machines.CBN_INSERT.get()));
            List<BlockPos> near = beside(sl, pm);
            for (Item item : items) {
                ItemStack like = ItemStack.EMPTY;   // the stack "want" was worked out for: inspected and other wafers are the same item
                int want = 0;
                for (BlockPos p : om.sources(o, item)) {
                    if (near.contains(p) || p.equals(t.machine()) || outOfReach.containsKey(p)) continue;
                    IItemHandler h = Links.handler(sl, p);
                    if (h == null) continue;
                    for (int i = 0; i < h.getSlots(); i++) {
                        ItemStack s = h.getStackInSlot(i);
                        if (!s.is(item)) continue;
                        if (like.isEmpty() || !ItemStack.isSameItemSameComponents(like, s)) { like = s.copy(); want = shortOf(sl, pm, t, e.getValue().base(), s); }
                        if (want <= 0) continue;
                        int n = Math.min(Math.min(want, load()), Math.min(s.getCount(), s.getMaxStackSize()));
                        if (h.extractItem(i, n, true).isEmpty() || !om.reserve("feed:" + t.key(), id())) continue;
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
    private boolean ship(ServerLevel sl, OrderManager om) {
        for (Order o : om.orders(npc.owner())) {
            if (o.state.over() || o.state == Order.State.SHIPPING || o.paused) continue;
            BlockPos to = om.target(o);
            if (to == null || outOfReach.containsKey(to)) continue;
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(o.item));
            for (BlockPos p : om.sources(o, item)) {
                if (p.equals(to) || outOfReach.containsKey(p) || machine(sl, p) != null) continue;
                IItemHandler h = Links.handler(sl, p);
                for (int i = 0; h != null && i < h.getSlots(); i++) {
                    ItemStack s = h.extractItem(i, load(), true);
                    if (s.isEmpty()) continue;
                    int n = Math.min(s.getCount(), om.wants(sl, o, s, id()));
                    if (n <= 0 || !om.reserve("crate:" + o.id, id())) continue;
                    status = "Taking " + Planner.name(item) + " to the " + (o.kind == Order.EXPORT ? "dock" : "crate") + " for order #" + o.id;
                    if (reach(sl, p)) npc.orderCarry(h.extractItem(i, n, false), p);
                    return true;
                }
            }
        }
        return false;
    }

    /** A container with room: where it came from first. Never a crate or dock. */
    private BlockPos store(ServerLevel sl, OrderManager om, ItemStack s) {
        List<BlockPos> all = new ArrayList<>();
        if (npc.carriedFrom() != null) all.add(npc.carriedFrom());
        all.addAll(om.containers(npc.owner()));
        for (BlockPos p : all) {
            if (outOfReach.containsKey(p) || !net.indcomplex.core.ChunkGate.has(sl, p)) continue;
            var be = sl.getBlockEntity(p);
            if (be == null || !OrderManager.storage(be) || be instanceof ShipCrateBE) continue;
            IItemHandler h = Links.handler(sl, p);
            if (h != null && AutomatonEntity.fits(h, s) > 0) return p;
        }
        return null;
    }

    /** The stack in the hand: to a machine short of it, else an order's crate or dock, else back into storage. */
    private void deliver(ServerLevel sl, OrderManager om) {
        ItemStack hand = npc.getMainHandItem();
        String name = Planner.name(hand.getItem());
        for (var e : om.crewTasks(npc.owner())) {
            Task t = e.getValue().task();
            ProductionMachineBlockEntity pm = machine(sl, t.machine());
            if (pm == null || outOfReach.containsKey(front(pm))) continue;
            int want = Math.min(hand.getCount(), shortOf(sl, pm, t, e.getValue().base(), hand));
            IItemHandler mh = pm.automationHandler();
            if (want <= 0 || ItemHandlerHelper.insertItem(mh, hand.copyWithCount(want), true).getCount() >= want) continue;
            status = "Bringing " + name + " for order #" + t.order();
            om.reserve("feed:" + t.key(), id());
            if (reach(sl, pm)) {
                ItemStack rest = ItemHandlerHelper.insertItem(mh, hand.copyWithCount(want), false);
                npc.orderCarry(hand.copyWithCount(hand.getCount() - want + rest.getCount()), null);
            }
            return;
        }
        for (Order o : om.orders(npc.owner())) {
            BlockPos to = om.target(o);
            if (to == null || outOfReach.containsKey(to)) continue;
            int n = Math.min(hand.getCount(), om.wants(sl, o, hand, id()));
            if (n <= 0) continue;
            status = "Taking " + name + " to the " + (o.kind == Order.EXPORT ? "dock" : "crate") + " for order #" + o.id;
            om.reserve("crate:" + o.id, id());
            IItemHandler h = Links.handler(sl, to);
            if (h != null && reach(sl, to)) {
                ItemStack rest = ItemHandlerHelper.insertItemStacked(h, hand.copyWithCount(n), false);
                npc.orderCarry(hand.copyWithCount(hand.getCount() - n + rest.getCount()), null);
            }
            return;
        }
        BlockPos back = store(sl, om, hand);
        if (back == null) {
            // the orders are gone from view (finished or cancelled): the worker's own pickup spot
            BlockPos from = npc.carriedFrom();
            if (from != null && Links.handler(sl, from) != null && AutomatonEntity.fits(Links.handler(sl, from), hand) > 0 && !outOfReach.containsKey(from)) back = from;
        }
        if (back == null) { status = "Waiting: no room to put the " + name + " down, still holding it"; return; }
        status = "Putting " + name + " back";
        if (reach(sl, back)) npc.orderCarry(ItemHandlerHelper.insertItemStacked(Links.handler(sl, back), hand.copy(), false), null);
    }
}
