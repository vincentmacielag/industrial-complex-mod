/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.aero.AeroGate;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.IndComplex;
import net.indcomplex.automation.Links;
import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.JobGate;
import net.indcomplex.economy.Prices;
import net.indcomplex.licensing.Gate;
import net.indcomplex.licensing.LicData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.property.Claim;
import net.indcomplex.ship.AutoShip;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.storage.ExportDockBE;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The one way in to robot orders (server thread only).
 * Every 2 s {@link #poll} looks at the orders of owners whose tending robot is loaded: only their machines, chests, crate and dock,
 * only loaded chunks. The planner runs again only when something it looks at changed. Nothing is counted up: what is left to make is
 * always worked out from what is really there.
 */
public final class OrderManager {
    public static final int RANGE = 32;
    /** What a robot has in its hands (set by the robot side; empty until then). */
    public static Function<AutomatonEntity, List<ItemStack>> carried = r -> List.of();

    private static OrderManager instance;
    private final MinecraftServer server;
    private final Map<UUID, View> views = new HashMap<>();

    /** What the last look at one owner's shop found. */
    private static final class View {
        String print = "";
        ServerLevel level;
        final List<Task> tasks = new ArrayList<>();
        final Set<BlockPos> containers = new LinkedHashSet<>(), outputs = new LinkedHashSet<>();
        BlockPos crate, dock;
        final Map<Integer, BlockPos> own = new HashMap<>();   // 040 leadfix: orders of a facility with a Shipping Crate of its own: they go there, not to the one found first
        final Map<Integer, BlockPos> overflow = new HashMap<>();   // persistent overflow crate assignments until order ends or crate fills/invalidates
        Set<Item> reserved;              // the crate is a robot's own chest: the items that stay in it (null = everything does)
        Set<BlockPos> linked = Set.of();
        boolean lacking;                 // an order waits for a thing or a machine: look around again now and then
        List<Where.Box> others = List.of();
        long othersAt = -1000, tidyAt = -1000;
        final Map<BlockPos, UUID> operated = new HashMap<>();      // machines with a hired operator who works on orders
        Store store;
        Planner.Ledger base;
        List<Planner.Spot> spots = List.of();
        final Map<Integer, int[]> need = new LinkedHashMap<>();
        final Share.State share = new Share.State();               // 043 share: which facility holds what
        boolean unread, fabUnread;                                 // part of the site is not loaded: its stock was not counted
        final Set<Integer> unreadYards = new HashSet<>();          // specific yards with an unloaded machine or container
    }
    /** Containers (and a crate or dock) on the owner's land around the order machines. */
    private record Store(long at, Set<BlockPos> machines, Set<BlockPos> boxes, BlockPos crate, List<BlockPos> crates, BlockPos dock, List<BlockPos> old) {}
    private record Res(UUID who, long until) {}
    private final Map<String, Res> reserved = new HashMap<>();     // one carrier per task and per order's crate; not saved

    private OrderManager(MinecraftServer s) { server = s; }
    public static OrderManager get(MinecraftServer s) {
        if (instance == null || instance.server != s) instance = new OrderManager(s);
        return instance;
    }
    static void forget() { instance = null; Share.forget(); Yards.forget(); HandRuns.forget(); Route.forget(); }
    private OrderData data() { return OrderData.get(server); }

    // ------------------------------------------------------------------ reading
    /** All of the owner's orders, finished ones included until they are dropped. */
    /** crateroom: the item of every order still on the list, anybody's, finished ones too. */
    public Set<String> ordered() { Set<String> out = new HashSet<>(); for (Order o : data().orders.values()) out.add(o.item); return out; }
    List<BlockPos> claimed(UUID owner) {
        List<BlockPos> out = new ArrayList<>();
        for (OrderData.Held h : data().held.values()) { Order o = order(h.task().order()); if (o != null && !o.state.over() && !o.paused && o.owner.equals(owner)) out.add(h.task().machine()); }
        return out;
    }
    public List<Order> openOrders() { return data().orders.values().stream().filter(o -> !o.state.over()).toList(); }
    public List<Order> orders(UUID owner) { return data().orders.values().stream().filter(o -> o.owner.equals(owner)).toList(); }
    public Order order(int id) { return data().orders.get(id); }
    /** What could be worked on now and nobody holds. */
    public List<Task> tasks(UUID owner) { View v = views.get(owner); return v == null ? List.of() : List.copyOf(v.tasks); }
    /** The task this robot holds, or null. Takes nothing. */
    public Task taskOf(UUID robot) { OrderData.Held h = data().held.get(robot); return h == null ? null : h.task(); }
    /** False = this robot is set to keep its chosen part running (the old way). */
    public boolean worksOnOrders(UUID robot) { return !data().keep.contains(robot); }
    public void setWorksOnOrders(UUID robot, boolean on) {
        OrderData d = data();
        if (on ? d.keep.remove(robot) : d.keep.add(robot)) { d.held.remove(robot); d.setDirty(); stale(); }
    }

    /** A copy; change it and hand it to {@link #setSettings}. */
    public Settings settings(UUID owner) { Settings s = data().settings.get(owner); return s == null ? new Settings() : s.copy(); }
    /** Hired movers: a chosen crate or dock, and what orders counted in it, follow it to its new place. */
    public void moved(Map<BlockPos, BlockPos> to) {
        for (Settings s : data().settings.values()) {
            if (s.crate != null) s.crate = to.getOrDefault(s.crate, s.crate);
            if (s.dock != null) s.dock = to.getOrDefault(s.dock, s.dock);
        }
        for (Order o : data().orders.values()) { BlockPos p = to.get(BlockPos.of(o.skipAt)); if (p != null) o.skipAt = p.asLong(); }
        for (String key : List.copyOf(data().kept.keySet())) {
            String[] k = key.split(" ");
            BlockPos p = to.get(BlockPos.of(Long.parseLong(k[1])));
            if (p != null) data().kept.merge(k[0] + " " + p.asLong() + " " + k[2], data().kept.remove(key), Integer::sum);
        }
        Sites.moved(server.overworld(), to);
        data().setDirty();
        stale();
    }
    public void setSettings(UUID owner, Settings s) { data().settings.put(owner, s.copy()); data().setDirty(); }

    /** Containers holding this item for this order, in the order to take from them (never the order's own crate). */
    public List<BlockPos> sources(Order o, Item item) {
        View v = views.get(o.owner);
        if (v == null || v.level == null) return List.of();
        List<BlockPos> out = new ArrayList<>();
        BlockPos to = target(o);
        LinkedHashSet<BlockPos> all = new LinkedHashSet<>(v.containers);
        all.addAll(v.outputs);
        for (BlockPos p : all) {
            if ((p.equals(to) || v.own.containsKey(o.id) && p.equals(v.crate)) && (v.reserved == null || v.reserved.contains(item)) || !ChunkGate.has(v.level, p)) continue;
            IItemHandler h = supply(v.level, p);
            if (h == null) continue;
            for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).is(item)) { out.add(p); break; }
        }
        return out;
    }

    // ------------------------------------------------------------------ finished parts that stay in the crate
    private static String keptKey(Level lv, BlockPos p, Item item) { return lv.dimension().location() + " " + p.asLong() + " " + BuiltInRegistries.ITEM.getKey(item); }

    /** The container as material: finished parts of ended orders lying in it are not shown and not given out. */
    public IItemHandler supply(Level lv, BlockPos p) {
        IItemHandler h = Links.handler(lv, p);
        if (h == null || data().kept.isEmpty()) return h;
        String at = lv.dimension().location() + " " + p.asLong() + " ";
        if (data().kept.keySet().stream().noneMatch(k -> k.startsWith(at))) return h;
        return new IItemHandler() {
            private int free(int slot) {
                ItemStack s = h.getStackInSlot(slot);
                if (s.isEmpty()) return 0;
                int stays = data().kept.getOrDefault(keptKey(lv, p, s.getItem()), 0);
                for (int i = 0; i < slot; i++) if (h.getStackInSlot(i).is(s.getItem())) stays -= h.getStackInSlot(i).getCount();
                return Math.max(0, s.getCount() - Math.max(0, stays));
            }
            @Override public int getSlots() { return h.getSlots(); }
            @Override public ItemStack getStackInSlot(int slot) { int n = free(slot); return n <= 0 ? ItemStack.EMPTY : h.getStackInSlot(slot).copyWithCount(n); }
            @Override public ItemStack extractItem(int slot, int n, boolean sim) { n = Math.min(n, free(slot)); return n <= 0 ? ItemStack.EMPTY : h.extractItem(slot, n, sim); }
            @Override public ItemStack insertItem(int slot, ItemStack s, boolean sim) { return h.insertItem(slot, s, sim); }
            @Override public int getSlotLimit(int slot) { return h.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack s) { return h.isItemValid(slot, s); }
        };
    }

    /** An order ends: what it delivered into the crate stays there until somebody takes it out. */
    private void keep(Order o) {
        if (o.kind == Order.EXPORT) return;
        View v = views.get(o.owner);
        Item item = Prices.item(o.item);
        int own = o.state == Order.State.DONE ? (o.kind == Order.MANUAL ? o.qty : 0) : o.held - Math.max(0, o.skip);
        BlockPos crate = o.kind == Order.MANUAL && o.skipAt != 0 ? BlockPos.of(o.skipAt) : target(o);
        if (crate == null) crate = v != null && v.crate != null ? v.crate : settings(o.owner).crate;
        if (item == null || own <= 0 || crate == null) return;
        data().kept.merge(keptKey(v != null && v.level != null ? v.level : server.overworld(), crate, item), own, Integer::sum);
        data().setDirty();
    }

    /** What was taken out of a crate is no longer held back. Also when its owner has no order open. */
    private void sweepKept() {
        for (var it = data().kept.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            String[] k = e.getKey().split(" ");
            ServerLevel lv = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(k[0])));
            BlockPos p = BlockPos.of(Long.parseLong(k[1]));
            if (lv == null || !ChunkGate.has(lv, p)) continue;
            IItemHandler h = Links.handler(lv, p);
            int n = 0;
            if (h != null) for (int i = 0; i < h.getSlots(); i++)
                if (BuiltInRegistries.ITEM.getKey(h.getStackInSlot(i).getItem()).toString().equals(k[2])) n += h.getStackInSlot(i).getCount();
            if (n >= e.getValue()) continue;
            if (n > 0) e.setValue(n); else it.remove();
            data().setDirty();
        }
    }

    // 043 share: below
    void again(UUID owner) { View v = views.get(owner); if (v != null) v.print = ""; }
    /** Finished pieces of this order that lie loose in the stock. */
    int loose(Order o) { View v = views.get(o.owner); int[] n = v == null ? null : v.need.get(o.id); return n == null ? 0 : n[1]; }
    private boolean near(UUID order, ServerLevel lv, Task t) { View v = views.get(order); return v == null || !v.share.split || Share.ready(this, lv, order, t); }
    /** For the self-check only: an owner's containers as a look would find them, without a crew. */
    void lookFor(UUID owner, Set<BlockPos> boxes, ServerLevel lv) { View v = views.computeIfAbsent(owner, k -> new View()); v.level = lv; v.containers.clear(); v.containers.addAll(boxes); }
    void dropFor(UUID owner) { views.remove(owner); }
    private void share(Map<UUID, List<Order>> open) {
        Share.arrive(this, server.overworld());
        if (server.getTickCount() / 40 % 3 != 0) return;
        open.forEach((owner, list) -> { View v = views.get(owner); if (v != null && v.level != null && v.share.split) Share.send(this, v.level, owner, list, v.share, List.copyOf(v.tasks)); });
    }

    /** Where finished goods go: the Export Dock for exports, else the shipping crate. Null = none. */
    public BlockPos target(Order o) {
        View v = views.get(o.owner);
        return v == null ? null : o.kind == Order.EXPORT ? v.dock : v.own.getOrDefault(o.id, v.crate);
    }

    // ------------------------------------------------------------------ changing
    public void note(Order o, String note) {
        String n = note == null ? "" : note;
        if (!Objects.equals(o.note, n)) { o.note = n; data().setDirty(); }
    }
    /** The crate is full but booking failed (fee, owner away...): the order waits and says why; the owner is told once. */
    public void shipProblem(Order o, String why) { o.shipProblem = why; o.trouble = "ship"; set(o, Order.State.BLOCKED, why); }

    /** Shipping is booked (or the dock took the last piece). */
    public void booked(Order o) {
        o.state = Order.State.SHIPPING; o.note = "Shipping"; o.shipProblem = ""; data().setDirty();
        release(o.id);
    }
    private void release(int order) { if (data().held.values().removeIf(h -> h.task().order() == order)) { data().setDirty(); stale(); } }
    /** Claims changed: plan again at the next look, even if everything else reads the same. */
    private void stale() { views.values().forEach(v -> v.print = ""); }
    /** The robot is finished with its task, or gives it up. */
    public void release(AutomatonEntity robot) { release(robot.getUUID()); }
    void release(UUID who) { if (data().held.remove(who) != null) { data().setDirty(); stale(); } }

    // ------------------------------------------------------------------ hired workers
    private boolean hasUnloadedCrew(UUID owner) {
        if (!net.indcomplex.chips.FabCrew.on()) return false;
        for (var t : ShopRegistry.get(server).crews.values()) {
            if (t.getBoolean("gone") || !t.hasUUID("own") || !Business.canUse(owner, t.getUUID("own"))) continue;
            var r = net.indcomplex.chips.FabRole.of(t.getString("role"));
            if (r != null && r.plant != net.indcomplex.chips.FabRole.Plant.INGOT) return true;
        }
        return false;
    }

    /** A tending robot or a hired worker who can work on this owner's orders. */
    public static UUID handsForCheck;   // 043 chain: the self check plays the workers itself
    public boolean hasHands(UUID owner) { return owner.equals(handsForCheck) || hasRobot(owner) || !Triggers.workersOf(server, owner).isEmpty() || hasUnloadedCrew(owner); }
    int base(UUID who) { OrderData.Held h = data().held.get(who); return h == null ? 0 : h.base(); }
    /** The part count the task is counted from: the moment the worker really starts it. */
    void rebase(UUID who, int base) { OrderData.Held h = data().held.get(who); if (h != null) { data().held.put(who, new OrderData.Held(h.task(), base)); data().setDirty(); } }
    /** Tasks hired operators hold for this owner's (or co-op company mates') orders. */
    List<Map.Entry<UUID, OrderData.Held>> crewTasks(UUID owner) {
        List<Map.Entry<UUID, OrderData.Held>> out = new ArrayList<>();
        Set<UUID> crew = new HashSet<>();
        for (IndustrialNpc n : Triggers.workersOf(server, owner)) crew.addAll(n.stationIds());
        for (var e : data().held.entrySet()) {
            Order o = data().orders.get(e.getValue().task().order());
            if (crew.contains(e.getKey()) && o != null && Business.canUse(owner, o.owner) && !o.state.over() && !o.paused) out.add(e);
        }
        // 0421: the smallest delivery first: one stack of coal starts a machine, a long epoxy run (200 pieces) kept three others waiting before
        if (out.size() > 1) out.sort(java.util.Comparator.comparingInt(e -> pieces(e.getValue().task())));
        return out;
    }
    private static int pieces(Task t) {
        Job j = Jobs.get(t.jobId());
        return j == null ? 0 : t.sets() * j.inputs().stream().mapToInt(Job.Input::count).sum();
    }
    boolean reserve(String key, UUID who) {
        long now = server.getTickCount();
        Res r = reserved.get(key);
        if (r != null && !r.who().equals(who) && r.until() > now) return false;
        reserved.put(key, new Res(who, now + 200));
        return true;
    }
    void unreserve(UUID who) { reserved.values().removeIf(r -> r.who().equals(who)); }
    void unreserveKey(String key, UUID who) { Res r = reserved.get(key); if (r != null && r.who().equals(who)) reserved.remove(key); }
    /** Matching goods hired carriers have in their hands, on the way. */
    public int inbound(Order o, UUID except) {
        int n = 0;
        for (IndustrialNpc c : Triggers.workersOf(server, o.owner)) {
            if (c.getUUID().equals(except)) continue;   // 043 crew: anybody of them may carry
            ItemStack s = c.getMainHandItem();
            if (!s.isEmpty() && net.indcomplex.economy.Contracts.matches(s, o.item, o.minGrade)) n += s.getCount();
        }
        return n;
    }
    /** How many more of this stack the order's crate or dock should get. */
    int wants(ServerLevel lv, Order o, ItemStack s, UUID carrier) {
        BlockPos to = target(o);
        if (to == null || o.state.over() || o.state == Order.State.SHIPPING || o.paused || !o.noWay.isEmpty()
                || !net.indcomplex.economy.Contracts.matches(s, o.item, o.minGrade)) return 0;
        IItemHandler h = Links.handler(lv, to);
        if (h == null) return 0;
        int n = AutomatonEntity.fits(h, s);
        if (lv.getBlockEntity(to) instanceof ShipCrateBE crate) {
            int in = 0;
            for (int i = 0; i < crate.getContainerSize(); i++) if (net.indcomplex.economy.Contracts.matches(crate.getItem(i), o.item, o.minGrade)) in += crate.getItem(i).getCount();
            n = Math.min(n, o.qty + Math.max(0, o.skip) - in - inbound(o, carrier));
        }
        return Math.max(0, n);
    }
    /** Every container the orders of this owner use. */
    Set<BlockPos> outputs(UUID owner) { View v = views.get(owner); return v == null ? Set.of() : Set.copyOf(v.outputs); }
    /** The owner's containers a robot, worker, or delivery may put things down in, always including loaded storage around {@code at} and on the same claim. */
    public List<BlockPos> spare(UUID owner, ServerLevel lv, BlockPos at) {
        LinkedHashSet<BlockPos> out = new LinkedHashSet<>();
        View v = views.get(owner);
        boolean hasView = v != null && v.level == lv && !v.containers.isEmpty();
        if (hasView) out.addAll(v.containers);
        if (at != null) {
            int cx0 = (at.getX() - RANGE) >> 4, cx1 = (at.getX() + RANGE) >> 4;
            int cz0 = (at.getZ() - RANGE) >> 4, cz1 = (at.getZ() + RANGE) >> 4;
            for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
                if (!ChunkGate.hasChunk(lv, cx, cz)) continue;
                for (BlockEntity be : lv.getChunk(cx, cz).getBlockEntities().values()) {
                    BlockPos bp = be.getBlockPos();
                    if (bp.closerThan(at, RANGE) && storage(be) && Sites.mayUse(lv, owner, bp)) out.add(unit(lv, bp));
                }
            }
            if (!hasView && lv.dimension() == Level.OVERWORLD) {
                Claim c = PropertyData.get(lv).claimAt(at.getX(), at.getZ());
                if (c != null && c.owner != null && c.isMember(owner)) {
                    for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) {
                        if (!ChunkGate.hasChunk(lv, cx, cz)) continue;
                        for (BlockEntity be : lv.getChunk(cx, cz).getBlockEntities().values()) {
                            BlockPos bp = be.getBlockPos();
                            if (c.contains(bp.getX(), bp.getZ()) && storage(be) && Sites.mayUse(lv, owner, bp)) out.add(unit(lv, bp));
                        }
                    }
                }
            }
        }
        if (hasView && !out.isEmpty()) return List.copyOf(out);
        ShopRegistry reg = ShopRegistry.get(server);
        String dim = lv.dimension().location().toString();
        List<ProductionMachineBlockEntity> near = new ArrayList<>();
        for (ShopRegistry.Rec r : List.copyOf(reg.recs.values())) {   // a copy: loaded() drops records of machines that are gone
            ProductionMachineBlockEntity be = r.dim.equals(dim) && (at == null || r.pos.closerThan(at, RANGE)) && mayUse(owner, r) ? reg.loaded(server, r) : null;
            if (be != null) near.add(be);
        }
        if (!near.isEmpty()) out.addAll(store(lv, owner, new View(), near).boxes());
        return List.copyOf(out);
    }
    List<BlockPos> containers(UUID owner) { View v = views.get(owner); return v == null ? List.of() : List.copyOf(v.containers); }
    List<Task> openTasks(UUID owner) { return tasks(owner); }
    public void cancel(int id) {
        Order o = order(id);
        if (o == null || o.state.over()) return;
        String parts = whereParts(o);
        end(o, Order.State.CANCELLED, "Cancelled");
        if (!parts.isEmpty()) Bank.tell(server, o.owner, "Order #" + o.id + " cancelled. " + parts, false);
    }

    /** "" or where finished parts for this order lie now: how many, in which container, where. */
    public String whereParts(Order o) {
        Item item = Prices.item(o.item);
        if (item == null) return o.seenParts;
        View v = views.computeIfAbsent(o.owner, k -> new View());
        ServerLevel lv = v.level;
        LinkedHashSet<BlockPos> all = new LinkedHashSet<>(v.containers);
        all.addAll(v.outputs);
        boolean unseen = false;
        if (lv == null) {   // no robot or worker seen since the restart: look at what stands around the machines
            lv = server.overworld();
            all = around(o.owner, lv, v);
            unseen = true;   // only part of the picture: finding nothing here does not say the parts are gone
        }
        List<String> at = new ArrayList<>();
        int more = 0;
        for (BlockPos p : all) {
            if (!ChunkGate.has(lv, p)) { unseen = true; continue; }
            int n = 0;
            if (lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity pm) {
                for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
                    ItemStack s = pm.inv.getStackInSlot(i);
                    if (s.is(item) && Contracts.matches(s, o.item, o.minGrade)) n += s.getCount();
                }
            } else {
                IItemHandler h = Links.handler(lv, p);
                if (h == null) continue;
                for (int i = 0; i < h.getSlots(); i++) {
                    ItemStack s = h.getStackInSlot(i);
                    if (s.is(item) && Contracts.matches(s, o.item, o.minGrade)) n += s.getCount();
                }
            }
            if (n == 0) continue;
            if (at.size() < 3) at.add(n + " in the " + Where.block(lv, p) + " at " + Where.at(p));
            else more += n;
        }
        if (at.isEmpty() && unseen) return o.seenParts;   // an unloaded chest is not an empty one
        String said = at.isEmpty() ? "" : "Finished " + Prices.nice(o.item) + ": " + String.join(", ", at) + (more > 0 ? ", " + more + " more elsewhere" : "") + ".";
        if (!said.equals(o.seenParts)) { o.seenParts = said; data().setDirty(); }
        return said;
    }

    /** The owner's loaded machines, the containers around them and the shipping crate, without a robot to start from. */
    private LinkedHashSet<BlockPos> around(UUID owner, ServerLevel lv, View v) {
        ShopRegistry reg = ShopRegistry.get(server);
        String dim = lv.dimension().location().toString();
        List<ProductionMachineBlockEntity> machines = new ArrayList<>();
        for (ShopRegistry.Rec r : List.copyOf(reg.recs.values())) {   // a copy: loaded() drops records of machines that are gone
            ProductionMachineBlockEntity be = r.dim.equals(dim) && mayUse(owner, r) ? reg.loaded(server, r) : null;
            if (be != null) machines.add(be);
        }
        Store store = store(lv, owner, v, machines);
        LinkedHashSet<BlockPos> all = new LinkedHashSet<>();
        BlockPos crate = settings(owner).crate;
        if (crate == null || !ChunkGate.has(lv, crate) || !(lv.getBlockEntity(crate) instanceof ShipCrateBE c && mayUseCrate(lv, owner, c))) crate = store.crate();
        if (crate != null) all.add(crate);
        for (BlockPos p : store.boxes()) if (ChunkGate.has(lv, p)) all.add(unit(lv, p));   // a double chest or rack counts once
        for (ProductionMachineBlockEntity be : machines) all.add(be.getBlockPos());
        return all;
    }

    /** For "/indc check airfreight": this order's line as a restart leaves it, [0] from the save, [1] looked up with no robot seen. */
    public String[] afterRestart(Order o) {
        View had = views.remove(o.owner);
        Order back = Order.load(o.save());
        String saved = back.seenParts;
        back.seenParts = "";
        String found = whereParts(back);
        if (had != null) views.put(o.owner, had); else views.remove(o.owner);
        return new String[]{saved, found};
    }
    public void setPaused(int id, boolean paused) {
        Order o = order(id);
        if (o == null) return;
        o.paused = paused; data().setDirty();
        View v = views.get(o.owner);
        if (v != null && paused) v.tasks.removeIf(t -> t.order() == id);
    }
    public void setShip(int id, String method) { Order o = order(id); if (o != null) { o.shipMethod = method; o.reachAt = 0; o.shipWait = 0; o.shipProblem = ""; data().setDirty(); again(o.owner); } }
    public void setBuyMissing(int id, boolean buy) { Order o = order(id); if (o != null) { o.buyMissing = buy; data().setDirty(); again(o.owner); } }

    private void end(Order o, Order.State state, String note) {
        o.state = state; o.note = note;
        keep(o);
        release(o.id);
        View v = views.get(o.owner);
        if (v != null) { v.tasks.removeIf(t -> t.order() == o.id); v.overflow.remove(o.id); }
        // what a manual order leaves in the crate is not the next one's: it counts from there
        if (o.kind == Order.MANUAL) for (Order p : data().orders.values())
            if (p != o && p.kind == Order.MANUAL && !p.state.over() && p.skip >= 0 && p.skipAt == o.skipAt && p.owner.equals(o.owner) && p.item.equals(o.item)) p.skip += o.held;
        data().setDirty();
    }

    public boolean noneOnAuto(UUID owner) {
        List<AutomatonEntity> own = Triggers.every(server).stream().filter(a -> a.maxMachines() > 0 && owner.equals(a.owner)).toList();
        List<RobotList.Rec> far = RobotList.far(server, r -> r.max > 0 && r.owner.equals(owner));
        return RobotList.on() && net.indcomplex.shop.Crew.on() && !(own.isEmpty() && far.isEmpty())
                && own.stream().noneMatch(AutomatonEntity::isAuto) && far.stream().noneMatch(r -> r.auto || r.pending.equals("auto"));
    }

    private final Map<UUID, Long> offered = new HashMap<>();

    /** robotsany: an order was taken and nothing is on Auto: one line with the button, at most once a minute. */
    private void offerAuto(UUID owner) {
        var p = server.getPlayerList().getPlayer(owner);
        if (p == null || !noneOnAuto(owner) || server.getTickCount() < offered.getOrDefault(owner, 0L)) return;
        offered.put(owner, server.getTickCount() + 1200L);
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Robots] None of your robots is on Auto. ").append(autoButton()));
    }

    public static net.minecraft.network.chat.Component autoButton() {
        return net.minecraft.network.chat.Component.literal("[Put my robots on Auto and start]").withStyle(s -> s.withColor(net.minecraft.ChatFormatting.GREEN).withUnderlined(true)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/robots auto")));
    }

    public boolean hasRobot(UUID owner) { return !Triggers.robotsOf(server, owner).isEmpty() || RobotList.anyWorks(server, owner); }   // robotsany: loaded or not

    public BlockPos crateOf(UUID owner) { View v = views.get(owner); return v == null ? null : v.crate; }

    // 043 chain: below
    /** Where somebody who works on this owner's orders stands: hired workers (at their machine/site) and tending robots. */
    public List<BlockPos> hands(UUID owner) {
        List<BlockPos> out = new ArrayList<>();
        for (var n : Triggers.workersOf(server, owner)) {
            out.add(n.machinePos() == null || n.machinePos().equals(BlockPos.ZERO) ? n.blockPosition() : n.machinePos());
            int[] site = n.getPersistentData().getIntArray("FabSite");
            if (site.length == 4 && site[2] >= site[0] && site[3] >= site[1]) {
                out.add(new BlockPos((site[0] + site[2]) / 2, n.getBlockY(), (site[1] + site[3]) / 2));
            }
        }
        for (var e : ShopRegistry.get(server).crews.values()) {
            if (e.getBoolean("gone") || !e.hasUUID("own") || !Business.canUse(owner, e.getUUID("own"))) continue;
            int[] site = e.getIntArray("site");
            if (site.length == 4 && site[2] >= site[0] && site[3] >= site[1]) {
                out.add(new BlockPos((site[0] + site[2]) / 2, 64, (site[1] + site[3]) / 2));
            }
        }
        for (var a : Triggers.robotsOf(server, owner)) out.add(a.blockPosition());
        return out;
    }
    /** Finished pieces of this order that already lie in the stock. */
    public int found(Order o) { return loose(o); }
    public static List<Job> jobs(Item item) { return Planner.jobsFor(item); }
    /** A chest, barrel, shelf or crate that is not somebody's machine. */
    public static boolean holds(BlockEntity be) { return storage(be); }

    // 040 parity: below
    /** Of the has pieces of this item in a crate: how many no open order needs or counts as its own. */
    public int loose(BlockPos crate, Item item, int has) {
        int free = has;
        for (Order o : openOrders()) {
            if (o.kind == Order.EXPORT || Prices.item(o.item) != item) continue;
            BlockPos his = target(o);
            if (his == null) his = crateOf(o.owner);
            if (his == null) his = settings(o.owner).crate;
            if (his != null ? !his.equals(crate) : !Sites.mayUse(server.overworld(), o.owner, crate)) continue;   // a stranger's order holds nothing back here
            // a new order counts what already lies there as not its own the first time it is planned
            free = o.kind != Order.MANUAL || o.skip < 0 ? 0 : Math.min(free, o.skipAt == crate.asLong() ? o.skip : has);
        }
        return Math.max(0, free);
    }

    /** n of the loose pieces were sold out of the crate: the open orders go on counting from what is left. */
    public void took(BlockPos crate, Item item, int n) {
        for (Order o : openOrders()) {
            if (o.kind != Order.MANUAL || o.skip < 0 || o.skipAt != crate.asLong() || Prices.item(o.item) != item) continue;
            o.skip = Math.max(0, o.skip - n);
            o.seen = Math.max(0, o.seen - n);
            o.held = Math.max(0, o.held - n);
            data().setDirty();
        }
    }

    public boolean hasCrate(net.minecraft.server.level.ServerPlayer p) { return findCrate(p) != null; }

    private BlockPos findCrate(net.minecraft.server.level.ServerPlayer p) {
        ShopRegistry reg = ShopRegistry.get(server);
        for (var r : reg.mine(server, p)) {
            var be = reg.loaded(server, r);
            if (be == null) continue;
            BlockPos c0 = near((ServerLevel) be.getLevel(), be.getBlockPos(), ShipCrateBE.class, c -> mayUseCrate((ServerLevel) be.getLevel(), p.getUUID(), c));
            if (c0 != null) return c0;
        }
        BlockPos sc = settings(p.getUUID()).crate;
        return sc != null && ChunkGate.has(server.overworld(), sc) && server.overworld().getBlockEntity(sc) instanceof ShipCrateBE ? sc : null;
    }

    public boolean robotsReach(net.minecraft.server.level.ServerPlayer p) {
        BlockPos crate = findCrate(p);
        if (crate == null) return false;
        View v = views.get(p.getUUID());
        for (var robot : Triggers.robotsOf(server, p.getUUID())) {
            if (!walks(robot, crate)) continue;
            List<BlockPos> supply = new ArrayList<>();
            if (robot.posA != null) supply.add(robot.posA);
            else if (v != null && v.level == robot.level()) v.containers.stream().filter(b -> !b.equals(crate)).forEach(supply::add);
            if (settings(p.getUUID()).buyMissing || supply.isEmpty() || supply.stream().anyMatch(b -> walks(robot, b))) return true;
        }
        return false;
    }

    /** True when this player has robots or hired crew able to work orders and a reachable/known shipping crate. */
    public boolean handsReach(net.minecraft.server.level.ServerPlayer p) {
        if (robotsReach(p)) return true;
        UUID owner = p.getUUID();
        if (!hasHands(owner)) return false;
        if (findCrate(p) != null || crateOf(owner) != null || settings(owner).crate != null) return true;
        for (IndustrialNpc w : Triggers.workersOf(server, owner)) {
            if (w.level() instanceof ServerLevel sl
                    && near(sl, w.blockPosition(), ShipCrateBE.class, c -> mayUseCrate(sl, owner, c)) != null)
                return true;
        }
        ShopRegistry reg = ShopRegistry.get(server);
        ServerLevel ow = server.overworld();
        List<ProductionMachineBlockEntity> loaded = new ArrayList<>();
        for (var r : reg.mine(server, p)) {
            var be = reg.loaded(server, r);
            if (be != null && be.getLevel() == ow) loaded.add(be);
        }
        if (!loaded.isEmpty() && store(ow, owner, new View(), loaded).crate() != null) return true;
        if (net.indcomplex.hq.my.PlantDesk.on()) {
            for (Order o : orders(owner)) if (!o.state.over() && net.indcomplex.hq.my.PlantDesk.crateOf(server, o, null) != null) return true;
            for (var pl : net.indcomplex.chips.FabRole.Plant.values()) {
                String sample = pl == net.indcomplex.chips.FabRole.Plant.CHIP ? "indcomplex:logic_chip"
                        : pl.products.isEmpty() ? null : "indcomplex:" + pl.products.get(0);
                if (sample == null) continue;
                Order probe = new Order();
                probe.owner = owner; probe.kind = Order.BID; probe.item = sample;
                if (net.indcomplex.hq.my.PlantDesk.crateOf(server, probe, null) != null) return true;
            }
        }
        return false;
    }

    /** The same test the robot's walking uses: a full path to a free cell beside the block. At most four paths. */
    public static boolean walks(net.minecraft.world.entity.Mob m, BlockPos target) {
        if (net.indcomplex.automation.Walker.arrived(m, target)) return true;
        List<BlockPos> sides = new ArrayList<>(net.indcomplex.automation.Walker.stands(m.level(), target));
        sides.sort(Comparator.comparingDouble(b -> b.distSqr(m.blockPosition())));
        for (BlockPos s : sides.subList(0, Math.min(4, sides.size()))) {
            var path = m.getNavigation().createPath(s, 0);
            if (path != null && path.canReach()) return true;
        }
        return false;
    }

    /** Null if this may not be ordered (also without a tending robot). {@code contractId} -1 = manual order. */
    public Order create(UUID owner, int kind, int contractId, String item, int qty) {
        OrderData d = data();
        Item it = Prices.item(item);
        if (it == null || !Planner.makeable(it) || !hasHands(owner)) return null;
        if (net.indcomplex.machine.PlateMill.rolled(it) && !net.indcomplex.hq.my.PlantDesk.rolls(server, owner) && !net.indcomplex.economy.OrderPay.equipped(server, server.getPlayerList().getPlayer(owner), Prices.idOf(it))) return null;
        Order o = new Order();
        o.owner = owner; o.kind = kind; o.item = Prices.idOf(it); o.qty = qty;
        if (kind == Order.MANUAL) {
            if (qty < 1 || qty > 640) return null;
        } else {
            ContractBoard.Contract c = ContractBoard.get(server).find(contractId);
            if (c == null || c.launchOnly || !c.item.equals(o.item)) return null;
            var who = server.getPlayerList().getPlayer(owner);
            if (who != null && !net.indcomplex.economy.OrderSlots.need(server, who, c).isEmpty()) return null;   // locked: robots skip it too
            boolean fits = switch (kind) {
                case Order.BID -> c.kind == ContractBoard.BID && c.state == ContractBoard.S_AWARDED && (owner.equals(c.winner) || Business.canUse(owner, c.winner));
                case Order.EXPORT -> c.kind == ContractBoard.EXPORT && c.state == ContractBoard.S_AWARDED && (owner.equals(c.winner) || Business.canUse(owner, c.winner));
                case Order.QUICK -> c.kind == ContractBoard.QUICK && c.state == ContractBoard.S_BIDDING;
                default -> false;
            };
            if (!fits) return null;
            for (Order x : d.orders.values()) if (x.contractId == contractId && !x.state.over()) return null;
            d.orders.values().removeIf(x -> x.contractId == contractId && x.owner.equals(owner));
            o.contractId = contractId; o.qty = c.qty; o.minGrade = c.minGrade;
            o.deadline = kind == Order.QUICK ? c.closeAt : c.deliverBy;
        }
        if (kind != Order.MANUAL && !cannotMake(owner, ContractBoard.get(server).find(contractId)).isEmpty()) return null;   // 043 crew: an order nobody can make is not taken
        Settings s = settings(owner);
        o.shipMethod = s.shipMethod; o.buyMissing = s.buyMissing;
        o.id = d.nextId++;
        d.orders.put(o.id, o);
        d.setDirty();
        offerAuto(owner);
        return o;
    }

    /** The contract's deadline moved (its owner was away): its shop order moves with it. */
    public void deadlineMoved(int contractId, long deadline) {
        for (Order o : data().orders.values())
            if (o.contractId == contractId && o.deadline > 0 && !o.state.over() && o.deadline != deadline) { o.deadline = deadline; data().setDirty(); }
    }

    // ------------------------------------------------------------------ claims
    /**
     * The robot's own task if it has one (also after a restart), else a new one, else null.
     * {@code linked} = its machines; empty = it helps where nobody is assigned.
     */
    public Task claim(AutomatonEntity robot, Set<BlockPos> linked) { return claim(robot, linked, t -> true); }

    /** As above, leaving out tasks this robot cannot do just now (no way to the machine). */
    public Task claim(AutomatonEntity robot, Set<BlockPos> linked, Predicate<Task> ok) {
        if (robot.owner == null || !worksOnOrders(robot.getUUID()) || !(robot.level() instanceof ServerLevel lv)) return null;
        if (robot.isAuto()) return claim(robot.getUUID(), robot.owner, lv, robot.blockPosition(), Set.of(), false, ok, robot, false);
        return claim(robot.getUUID(), robot.owner, lv, robot.blockPosition(), controllers(lv, linked), false, ok, null, false);
    }

    public boolean otherWork(AutomatonEntity robot, Predicate<Task> ok) {
        if (!(robot.level() instanceof ServerLevel lv)) return false;
        OrderData d = data();
        OrderData.Held h = d.held.remove(robot.getUUID());
        if (h != null) d.held.put(UUID.randomUUID(), h);   // the machine in hand stays taken while we look
        try { return claim(robot.getUUID(), robot.owner, lv, robot.blockPosition(), Set.of(), false, ok, robot, true) != null; }
        finally {
            if (h != null) { d.held.values().removeIf(x -> x == h); d.held.put(robot.getUUID(), h); }
        }
    }

    private final Map<UUID, Integer> lastOrder = new HashMap<>();   // not saved: the order each robot worked on

    /** {@code operator} = a hired machinist at their one machine: it may still be running their own loop, never a player's run. */
    Task claim(UUID who, UUID owner, ServerLevel lv, BlockPos at, Set<BlockPos> mine, boolean operator, Predicate<Task> ok) {
        return claim(who, owner, lv, at, mine, operator, ok, null, false);
    }

    private Task claim(UUID who, UUID owner, ServerLevel lv, BlockPos at, Set<BlockPos> mine, boolean operator, Predicate<Task> ok, AutomatonEntity auto, boolean dry) {
        OrderData d = data();
        OrderData.Held h = d.held.get(who);
        if (h != null) {
            Order o = d.orders.get(h.task().order());
            boolean gone = ChunkGate.has(lv, h.task().machine()) && !(lv.getBlockEntity(h.task().machine()) instanceof ProductionMachineBlockEntity);
            if (o != null && !o.state.over() && !gone) lastOrder.put(who, o.id);
            if (o != null && !o.state.over() && !gone) return o.paused || !o.noWay.isEmpty() || settings(o.owner).pauseAll ? null : h.task();
            d.held.remove(who);
            d.setDirty();
        }
        Predicate<Task> asked = ok;   // 043 share: a step whose material still lies in another yard waits for the truck
        ok = t -> { Order o = d.orders.get(t.order()); return (o == null || near(o.owner, lv, t)) && asked.test(t); };
        List<Map.Entry<UUID, View>> mates = new ArrayList<>();
        for (var e : views.entrySet()) if (Business.canUse(owner, e.getKey())) mates.add(e);   // own orders first, then co-op business mates' orders
        mates.sort(Comparator.comparing((Map.Entry<UUID, View> e) -> !e.getKey().equals(owner)));
        if (auto == null) {
            Task t = pick(who, lv, at, mine, operator, ok, mates, mine.isEmpty());
            // nothing on its own machines: help on any other one in reach, whoever's list it is on
            if (t == null && !operator && !mine.isEmpty()) t = pick(who, lv, at, mine, false, ok, mates, true);
            return t;
        }
        boolean kept = keeps(auto, null);   // between two steps too: no second order
        for (int pass = 0; pass < 6; pass++) for (var e : mates) {
            View v = e.getValue();
            if (v.level != lv) continue;
            for (var it = v.tasks.iterator(); it.hasNext(); ) {
                Task t = it.next();
                Order ord = d.orders.get(t.order());
                if (ord == null || Yards.notYet(lv, ord, target(ord), t.machine())) continue;
                if (v.linked.contains(t.machine()) != (pass % 2 == 1) || !auto.covers(t.machine()) || !Sites.same(lv, at, t.machine())) continue;
                if (pass / 2 == 0 ? !who.equals(ord.bot) : pass / 2 == 1 ? kept || ord.bot != null : ord.bot == null || who.equals(ord.bot) || !mayHelp(ord, v)) continue;
                if (v.operated.containsKey(t.machine())) continue;
                if (d.held.values().stream().anyMatch(x -> x.task().machine().equals(t.machine()))) continue;
                if (!ChunkGate.has(lv, t.machine()) || !(lv.getBlockEntity(t.machine()) instanceof ProductionMachineBlockEntity be)) continue;
                if (be.offForOrders() || be.running() || be.inProcess()) continue;
                if (!ok.test(t)) continue;
                if (dry) return t;
                if (ord.bot == null) ord.bot = who;
                licence(lv, be, Jobs.get(t.jobId()), e.getKey());
                it.remove();
                d.held.put(who, new OrderData.Held(t, be.partsMade));
                lastOrder.put(who, t.order());
                d.setDirty();
                v.print = "";
                return t;
            }
        }
        return null;
    }

    /** {@code around} = any machine near the robot on this site, else only {@code mine}. The order it worked on last comes first, then one nobody is on. */
    private Task pick(UUID who, ServerLevel lv, BlockPos at, Set<BlockPos> mine, boolean operator, Predicate<Task> ok, List<Map.Entry<UUID, View>> mates, boolean around) {
        OrderData d = data();
        Integer last = lastOrder.get(who);
        boolean crewfix = net.indcomplex.shop.Crew.on();
        for (var e : mates) {
            View v = e.getValue();
            if (v.level != lv) continue;
            Task best = null;
            ProductionMachineBlockEntity bestBe = null;
            int bestRank = 3;
            for (Task t : v.tasks) {
                if (around ? !at.closerThan(t.machine(), RANGE) || !Sites.same(lv, at, t.machine()) : !mine.contains(t.machine())) continue;
                Order ord = d.orders.get(t.order());
                if (ord == null || Yards.notYet(lv, ord, target(ord), t.machine()) || crewfix && !operator && ord.bot != null && !ord.bot.equals(who)) continue;
                if (!operator && v.operated.containsKey(t.machine())) continue;
                if (d.held.values().stream().anyMatch(x -> x.task().machine().equals(t.machine()))) continue;
                if (!ChunkGate.has(lv, t.machine()) || !(lv.getBlockEntity(t.machine()) instanceof ProductionMachineBlockEntity be)) continue;
                if (be.offForOrders() || (operator ? be.playersRun(true) : be.running() || be.inProcess())) continue;
                if (!ok.test(t)) continue;
                int rank = operator || last != null && last == t.order() ? 0 : d.held.values().stream().noneMatch(x -> x.task().order() == t.order()) ? 1 : 2;
                if (rank >= bestRank) continue;
                best = t; bestBe = be; bestRank = rank;
                if (rank == 0) break;
            }
            if (best == null) continue;
            licence(lv, bestBe, Jobs.get(best.jobId()), e.getKey());
            v.tasks.remove(best);
            d.held.put(who, new OrderData.Held(best, bestBe.partsMade));
            lastOrder.put(who, best.order());
            d.setDirty();
            v.print = "";
            return best;
        }
        return null;
    }

    private static Set<BlockPos> controllers(ServerLevel lv, Iterable<BlockPos> linked) {
        Set<BlockPos> out = new HashSet<>();
        for (BlockPos p : linked) {
            if (ChunkGate.has(lv, p) && lv.getBlockEntity(p) instanceof MachinePartBlockEntity part && part.controller() != null) out.add(part.controller());
            else out.add(p);
        }
        return out;
    }

    // ------------------------------------------------------------------ licences
    private static String licenceKey(ServerLevel lv, BlockPos p) { return lv.dimension().location() + "|" + p.getX() + "," + p.getY() + "," + p.getZ(); }
    private String licenceProblem(ServerLevel lv, BlockPos pos, Job job, UUID owner) {
        String kind = Gate.kindOf(job), nation = kind == null ? null : Gate.nationAt(lv, pos);
        if (nation == null) return null;
        LicData l = LicData.get(server);
        UUID holder = l.holders.get(licenceKey(lv, pos));
        if (l.has(owner, kind, nation) || holder != null && Business.canUse(owner, holder) && l.has(holder, kind, nation)) return null;
        return "Need a " + Gate.licenseName(kind) + " for " + Gate.nationName(nation) + " for " + Planner.name(job.output().get());
    }
    /** The machine asks who holds the licence before each cycle; with the owner away it has to be written down. */
    private void licence(ServerLevel lv, ProductionMachineBlockEntity be, Job job, UUID owner) {
        String kind = Gate.kindOf(job), nation = kind == null ? null : Gate.nationAt(lv, be.getBlockPos());
        if (nation == null) return;
        LicData l = LicData.get(server);
        if (l.has(owner, kind, nation)) { l.holders.put(licenceKey(lv, be.getBlockPos()), owner); l.setDirty(); }
    }

    // ------------------------------------------------------------------ the 2 s look
    /** Holder not seen since when (server ticks). A lost or unloaded robot must not keep a machine for ever. */
    private final Map<UUID, Long> missing = new HashMap<>();
    static int LEASE_TICKS = 2400;

    private void lease() {
        if (!net.indcomplex.core.Lanes.on("robots")) return;
        long now = server.getTickCount();
        missing.keySet().retainAll(data().held.keySet());
        for (var it = data().held.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            boolean here = false;
            for (ServerLevel l : server.getAllLevels()) if (l.getEntity(e.getKey()) != null) { here = true; break; }
            if (!here) here = Triggers.every(server).stream().anyMatch(a -> a.holdsAside(e.getKey()));
            here |= Triggers.holdsStation(server, e.getKey());
            if (here || !ChunkGate.has(server.overworld(), e.getValue().task().machine())) { missing.remove(e.getKey()); continue; }
            if (now - missing.computeIfAbsent(e.getKey(), k -> now) < LEASE_TICKS) continue;
            missing.remove(e.getKey());
            it.remove();
            data().setDirty();
            stale();
        }
    }

    void poll() {
        lease();
        contracts();
        sweepKept();
        Map<UUID, List<Order>> open = new LinkedHashMap<>();
        for (Order o : data().orders.values()) if (!o.state.over()) open.computeIfAbsent(o.owner, k -> new ArrayList<>()).add(o);
        views.keySet().retainAll(open.keySet());
        open.forEach((owner, list) -> {
            list.sort(Comparator.comparingLong((Order o) -> o.deadline <= 0 ? Long.MAX_VALUE : o.deadline).thenComparingInt(o -> o.id));
            look(owner, list);
            places(owner, list);   // 043 crew
        });
        if (net.indcomplex.shop.Crew.on()) assign(open.keySet());
        share(open);   // 043 share
        sayLines();
        notices();
    }

    private final Map<UUID, Long> botGone = new HashMap<>();

    private static boolean waiting(Order o) { return !o.state.over() && !o.paused && o.state != Order.State.SHIPPING; }
    private static boolean busyWith(Order o) { return waiting(o) && o.state != Order.State.BLOCKED && !o.awaiting(); }
    private static Comparator<Order> urgent() {
        return Comparator.comparing((Order o) -> o.state == Order.State.BLOCKED || o.awaiting()).thenComparingLong(o -> o.deadline <= 0 ? Long.MAX_VALUE : o.deadline).thenComparingInt(o -> o.id);
    }

    /** Orders of robots that stopped are given back; free robots on Auto take the waiting ones, oldest deadline first. */
    private void assign(Set<UUID> owners) {
        Map<UUID, AutomatonEntity> bots = new LinkedHashMap<>();
        for (AutomatonEntity a : Triggers.every(server)) bots.put(a.getUUID(), a);
        long now = server.getTickCount();
        List<Order> free = new ArrayList<>();
        Map<UUID, List<Order>> has = new HashMap<>();
        for (Order o : data().orders.values()) {
            if (o.state.over()) continue;
            if (o.bot != null) {
                AutomatonEntity a = bots.get(o.bot);
                if (a == null) {
                    if (now - botGone.computeIfAbsent(o.bot, k -> now) >= LEASE_TICKS) giveBack(o);
                } else {
                    botGone.remove(o.bot);
                    if (!a.isAuto() || a.mode() != AutomatonEntity.Mode.TEND || !worksOnOrders(o.bot) || a.longCharging() || stray(a, o)) { a.dropOrder(o.id); giveBack(o); }
                }
            }
            if (o.bot != null) has.computeIfAbsent(o.bot, k -> new ArrayList<>()).add(o);
            // a task of it in a hand-set robot's grip: that robot has it for now
            else if (waiting(o) && data().held.entrySet().stream().noneMatch(e -> e.getValue().task().order() == o.id && bots.containsKey(e.getKey()) && !bots.get(e.getKey()).isAuto())) free.add(o);
        }
        List<AutomatonEntity> ready = new ArrayList<>(bots.values());
        ready.removeIf(a -> !a.isAuto() || a.mode() != AutomatonEntity.Mode.TEND || a.charging() || !worksOnOrders(a.getUUID())
                || a.carriedAll().stream().anyMatch(s -> !s.isEmpty())   // it finishes what it has in hand first
                || has.getOrDefault(a.getUUID(), List.of()).stream().anyMatch(o -> active(a, o)));
        ready.sort(Comparator.comparing((AutomatonEntity a) -> a.getUUID()));
        // an order whose robot cannot get to any of its machines goes to a free one that can
        for (List<Order> list : has.values()) for (Order o : list) {
            AutomatonEntity a = bots.get(o.bot);
            Task t = a == null ? null : taskOf(o.bot);
            if (a == null || !waiting(o) || can(a, o) || t != null && t.order() == o.id || ready.stream().noneMatch(b -> b != a && hasTask(b, o))) continue;
            giveBack(o);
            free.add(o);
        }
        if (free.isEmpty()) return;
        free.sort(urgent());
        for (AutomatonEntity a : ready) {
            boolean none = has.getOrDefault(a.getUUID(), List.of()).isEmpty();
            Order pick = null;
            // one it can start on now; with nothing else of its own, also one that waits for something
            for (int round = 0; pick == null && round < (none ? 4 : 2); round++) {
                boolean own = round % 2 == 0, start = round < 2;
                for (Order o : free) {
                    if (o.owner.equals(a.owner) != own || !own && !Business.canUse(a.owner, o.owner) || stray(a, o)) continue;
                    if (start ? o.state != Order.State.LOADING && !hasTask(a, o) : !can(a, o)) continue;
                    pick = o;
                    break;
                }
            }
            if (pick == null) continue;
            pick.bot = a.getUUID();
            stale();
            free.remove(pick);
            data().setDirty();
        }
    }

    private static boolean able(AutomatonEntity a, Task t) { return a.covers(t.machine()) && !a.skips(t.machine()); }
    private boolean hasTask(AutomatonEntity a, Order o) {
        View v = views.get(o.owner);
        return v != null && v.tasks.stream().anyMatch(t -> t.order() == o.id && able(a, t));
    }
    /** False = the order has open tasks and this robot can do none of them (out of its reach, or no way there). */
    private boolean can(AutomatonEntity a, Order o) {
        View v = views.get(o.owner);
        return v == null || hasTask(a, o) || v.tasks.stream().noneMatch(t -> t.order() == o.id);
    }
    /** The order gives this robot something to do now; a stuck or waiting one does not keep it from another. */
    boolean active(AutomatonEntity a, Order o) {
        if (!busyWith(o)) return false;
        Task t = taskOf(a.getUUID());
        return o.state == Order.State.LOADING || t != null && t.order() == o.id || hasTask(a, o);
    }

    /** The tasks of one order that one robot can use: one, two when there is a deadline (a helper), less what is in hand. */
    private List<Task> oneRobot(Order o, View v, List<Task> planned, List<AutomatonEntity> robots) {
        List<Task> all = new ArrayList<>(planned);   // first those its robot (or any on Auto) can get to
        List<AutomatonEntity> who = robots.stream().filter(r -> o.bot == null ? r.isAuto() : r.getUUID().equals(o.bot)).toList();
        Set<Task> far = all.stream().filter(t -> who.stream().noneMatch(r -> able(r, t))).collect(java.util.stream.Collectors.toSet());   // once per task
        all.sort(Comparator.comparing(far::contains));
        long room = (o.deadline > 0 ? 2 : 1) - data().held.entrySet().stream()
                .filter(e -> e.getValue().task().order() == o.id && !v.operated.containsValue(e.getKey())).count();
        List<Task> out = new ArrayList<>();
        for (Task t : all) {
            if (v.operated.containsKey(t.machine()) || o.bot == null && v.linked.contains(t.machine())) out.add(t);
            else if (room > 0) { out.add(t); room--; }
        }
        return out;
    }

    /** The order goes back to the queue; a task held for it is let go. */
    private void giveBack(Order o) {
        UUID bot = o.bot;
        o.bot = null;
        OrderData.Held h = data().held.get(bot);
        if (h != null && h.task().order() == o.id) data().held.remove(bot);
        data().setDirty();
        stale();
    }

    /** A robot is cleared, switched off Auto or gone: its orders go back to the queue. */
    public void unassign(UUID bot) {
        for (Order o : data().orders.values()) if (bot.equals(o.bot)) { o.bot = null; data().setDirty(); }
        release(bot);
    }

    /** A second robot helps only a late order, and only when no other order waits for a robot. */
    private boolean mayHelp(Order o, View v) {
        if (o.deadline <= 0) return false;
        for (Order x : data().orders.values()) if (x.bot == null && x.owner.equals(o.owner) && busyWith(x)) return false;
        long ticks = 0;
        List<Task> left = new ArrayList<>(v.tasks);
        for (OrderData.Held h : data().held.values()) left.add(h.task());
        for (Task t : left) { Job j = t.order() == o.id ? Jobs.get(t.jobId()) : null; if (j != null) ticks += (long) j.ticks() * t.sets(); }
        return Bank.now(server) + ticks > o.deadline;
    }

    /** True = this robot may carry and ship for the order. */
    public boolean mayWork(AutomatonEntity a, Order o) {
        if (stray(a, o)) return false;   // 043 crew
        if (!net.indcomplex.shop.Crew.on() || a.getUUID().equals(o.bot)) return true;
        return o.bot == null && (!a.isAuto() || !keeps(a, o));
    }
    private boolean keeps(AutomatonEntity a, Order but) {
        return data().orders.values().stream().anyMatch(x -> x != but && a.getUUID().equals(x.bot)
                && (active(a, x) || busyWith(x) && views.containsKey(x.owner) && views.get(x.owner).print.isEmpty()));
    }
    /** A robot on Auto that starts carrying for an order has it from then on. */
    public void take(AutomatonEntity a, Order o) {
        if (a.isAuto() && o.bot == null) { o.bot = a.getUUID(); data().setDirty(); }
    }

    /** A machine left running for a long cycle stays this robot's, under its own key, while it does other work. */
    public void setAside(UUID robot, UUID key) { move(robot, key); }
    public void resume(UUID key, UUID robot) { move(key, robot); }
    private void move(UUID from, UUID to) {
        OrderData.Held h = data().held.remove(from);
        if (h != null) { data().held.put(to, h); data().setDirty(); }
    }
    public void dropHeld(UUID key) { release(key); }

    /** The order line of a robot for the screens, "" if it has none. */
    public String robotOrder(AutomatonEntity a) {
        List<Order> mine = new ArrayList<>(data().orders.values().stream().filter(o -> a.getUUID().equals(o.bot) && !o.state.over()).toList());
        if (mine.isEmpty()) return "";
        Task t = taskOf(a.getUUID());
        mine.sort(urgent());
        Order now = mine.stream().filter(o -> t != null && o.id == t.order()).findFirst()
                .orElseGet(() -> mine.stream().filter(o -> active(a, o)).findFirst().orElse(mine.get(0)));
        Order stuck = mine.stream().filter(o -> o != now && o.state == Order.State.BLOCKED).findFirst().orElse(null);
        String more = stuck != null ? " (#" + stuck.id + " parked: " + reason(stuck.note) + ")" : mine.size() > 1 ? " (" + (mine.size() - 1) + " more parked)" : "";
        return "Order #" + now.id + ": " + what(now) + more;
    }

    /** What a resting robot on Auto says: why its order is stuck, once, or why it has nothing AT ITS OWN FACILITY. */
    public String restingText(AutomatonEntity a) {
        Order stuck = data().orders.values().stream().filter(o -> a.getUUID().equals(o.bot) && o.state == Order.State.BLOCKED).min(urgent()).orElse(null);
        if (stuck != null) return "Stuck #" + stuck.id + ": " + reason(stuck.note);
        boolean has = data().orders.values().stream().anyMatch(o -> a.getUUID().equals(o.bot) && !o.state.over());
        if (a.level() instanceof ServerLevel lv && a.owner != null) {
            BlockPos here = a.blockPosition();
            View v = views.get(a.owner);
            if (v != null && v.level == lv) {
                boolean anyLocalTask = false, anyStaffedLocal = false;
                for (Task t : v.tasks) {
                    if (!Sites.same(lv, here, t.machine())) continue;
                    anyLocalTask = true;
                    if (v.operated.containsKey(t.machine())) anyStaffedLocal = true;
                }
                if (!anyLocalTask) {
                    boolean anyLocalMachine = v.store != null && v.store.machines().stream().anyMatch(mp -> Sites.same(lv, here, mp));
                    boolean anyLocalOperated = v.operated.keySet().stream().anyMatch(mp -> Sites.same(lv, here, mp));
                    if (anyLocalOperated) return "Standing by here (machines at this facility are staffed by crew; ready to haul or tend free machines)";
                    if (anyLocalMachine) return has ? "Waiting for a free machine at this facility" : "Idle at this facility (no open machine tasks here right now)";
                } else if (anyStaffedLocal) {
                    return "Standing by here (machines at this facility are staffed by crew; ready to haul or tend free machines)";
                }
            }
            // Only show idleWhy if it does not refer to a distant facility on a different plot
            String why = idleWhy(a.owner);
            if (!has && why.contains("(at ")) {
                int i = why.indexOf("(at ");
                int j = why.indexOf(')', i);
                if (j > i + 4) {
                    String[] parts = why.substring(i + 4, j).trim().split("\\s+");
                    if (parts.length >= 2) {
                        try {
                            int wx = Integer.parseInt(parts[0]), wz = Integer.parseInt(parts[1]);
                            if (!Sites.same(lv, here, new BlockPos(wx, here.getY(), wz))) {
                                return "Standing by at this facility (no free unstaffed tasks here right now)";
                            }
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
            return (has ? "Waiting: " : "Idle, nothing to do: ") + why;
        }
        return (has ? "Waiting: " : "Idle, nothing to do: ") + idleWhy(a.owner);
    }

    /** For /robots check: who has this order. */
    public String whoHas(Order o) {
        if (!net.indcomplex.shop.Crew.on() || o.state.over() || o.state == Order.State.SHIPPING) return "";
        List<AutomatonEntity> own = Triggers.every(server).stream().filter(a -> a.owner != null && Business.canUse(a.owner, o.owner)).toList();
        for (AutomatonEntity a : own) if (a.getUUID().equals(o.bot)) return " (" + a.label() + " at " + a.getBlockX() + " " + a.getBlockY() + " " + a.getBlockZ() + ")";
        List<RobotList.Rec> far = RobotList.far(server, r -> Business.canUse(r.owner, o.owner));
        for (RobotList.Rec r : far) if (r.id.equals(o.bot)) return " (" + r.name + " at " + r.at() + ", far away)";
        if (o.bot != null) return " (its robot is away)";
        if (own.stream().anyMatch(AutomatonEntity::isAuto) || far.stream().anyMatch(r -> r.auto)) return " (waiting for a free robot)";
        return own.isEmpty() && far.isEmpty() ? "" : " (no robot is on Auto)";
    }

    // ------------------------------------------------------------------ one short line for trouble
    public static final int CHAT_FEW = 0, CHAT_ALL = 1, CHAT_OFF = 2;
    public int chat(UUID owner) { return data().chat.getOrDefault(owner, CHAT_FEW); }
    public void setChat(UUID owner, int mode) {
        if (mode == CHAT_FEW) data().chat.remove(owner); else data().chat.put(owner, mode);
        data().setDirty();
    }

    private final Map<UUID, Notices> heard = new HashMap<>();
    private record Walk(String text, long until) {}
    private final Map<UUID, Map<String, Walk>> walks = new HashMap<>();

    /** A robot found no way somewhere. True = the chat line is taken care of here. */
    public boolean walkTrouble(UUID owner, BlockPos at, String text) {
        walks.computeIfAbsent(owner, k -> new LinkedHashMap<>()).put("w:" + at.asLong(), new Walk(text, System.currentTimeMillis() + 360_000));
        return chat(owner) != CHAT_ALL;
    }

    /** A robot reached a spot that previously had walk trouble: clear it right away. */
    public void clearWalkTrouble(UUID owner, BlockPos at) {
        if (owner == null || at == null) return;
        Map<String, Walk> m = walks.get(owner);
        if (m != null) m.remove("w:" + at.asLong());
    }

    public List<String> walkLines(UUID owner) {
        Map<String, Walk> m = walks.getOrDefault(owner, Map.of());
        return m.values().stream().filter(w -> w.until() > System.currentTimeMillis()).map(Walk::text).distinct().toList();
    }

    /** What is stuck now: order and kind of problem, never the words or the amounts. */
    Set<String> troubles(UUID owner, long now) {
        Set<String> out = new LinkedHashSet<>();
        for (Order o : data().orders.values())
            if (o.owner.equals(owner) && o.state == Order.State.BLOCKED && !o.paused) for (String k : o.trouble.split(" ")) out.add("o:" + o.id + ":" + k);
        Map<String, Walk> m = walks.get(owner);
        if (m != null) { m.values().removeIf(w -> w.until() <= now); out.addAll(m.keySet()); }
        return out;
    }

    private void notices() {
        if (!net.indcomplex.core.Lanes.on("crewfix")) { heard.clear(); return; }
        long now = System.currentTimeMillis();
        for (var p : server.getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            if (!data().autoTold.contains(id) && Triggers.every(server).stream().anyMatch(a -> id.equals(a.owner) && !a.isAuto() && a.maxMachines() > 0 && !a.machines.isEmpty())) {
                data().autoTold.add(id);
                data().setDirty();
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Robots] Robots can now run on their own, one order each. Your robots are still Manual: press \"All robots: Auto\" in Shop floor > Crew."));
            }
            Notices n = heard.get(id);
            if (n != null && n.login != p.connection) n = null;   // a new login hears it once
            Set<String> t = troubles(id, now);
            if (n == null) {
                if (t.isEmpty()) { heard.remove(id); continue; }
                heard.put(id, n = new Notices());
                n.login = p.connection;
            }
            String say = n.step(t, now);
            if (say == null || chat(id) != CHAT_FEW) continue;
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal(say.startsWith("[") ? say : "[Robots] " + say));
            for (String where : partsNews(n, id)) p.sendSystemMessage(net.minecraft.network.chat.Component.literal(where));
        }
        heard.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
    }

    public List<String> partsNews(Notices n, UUID owner) {
        List<String> out = new ArrayList<>();
        if (chat(owner) != CHAT_FEW) return out;
        List<Order> stuck = data().orders.values().stream().filter(o -> o.owner.equals(owner) && o.state == Order.State.BLOCKED && !o.paused).toList();
        Set<Integer> ids = new HashSet<>();
        for (Order o : stuck) ids.add(o.id);
        for (Order o : stuck) {
            if (!n.partsSaid(o.item, ids)) {
                String parts = out.size() < PARTS_LINES ? whereParts(o) : "";
                if (parts.isEmpty()) continue;
                String why = o.note == null || o.note.isEmpty() ? "" : " (" + o.note + ")";
                out.add("Order #" + o.id + " is stuck. " + parts + why);
            }
            n.partsTold(o.item, o.id);
        }
        return out;
    }

    /** Why a resting robot has nothing to do: one reason, without an order number. */
    public String idleWhy(UUID owner) {
        List<Order> open = orders(owner).stream().filter(o -> !o.state.over()).toList();
        if (open.isEmpty()) return "no open orders";
        if (open.stream().allMatch(o -> o.paused) || settings(owner).pauseAll) return "the orders are paused";
        for (Order o : open) if (o.note.startsWith("Waiting for")) return reason(o.note);
        for (Order o : open) if (o.state == Order.State.MAKING) return "the other open jobs are taken";
        return "nothing to carry or make yet";
    }

    private static String reason(String note) {
        String s = note.replaceAll(" for order #\\d+", "").replaceAll("[Oo]rder #\\d+:? *", "");
        int end = s.indexOf(". ");
        if (end > 0) s = s.substring(0, end);
        return s.startsWith("Waiting") || s.startsWith("Need") || s.startsWith("No ") ? Character.toLowerCase(s.charAt(0)) + s.substring(1) : s;
    }

    /** A robot's claim on an errand, shared with the hired haulers. */
    public boolean robotReserve(String key, AutomatonEntity robot) { return reserve(key, robot.getUUID()); }
    /** For sharing machines out. */
    public boolean usable(UUID owner, ShopRegistry.Rec r) { return mayUse(owner, r); }

    /** Orders that start by themselves, and orders whose contract is over. */
    private void contracts() {
        OrderData d = data();
        ContractBoard b = ContractBoard.get(server);
        Set<Integer> have = new HashSet<>();
        for (Order o : new ArrayList<>(d.orders.values())) {
            if (o.contractId < 0) continue;
            have.add(o.contractId);
            ContractBoard.Contract c = b.find(o.contractId);
            if (c == null) { if (!o.state.over()) keep(o); release(o.id); d.orders.remove(o.id); d.setDirty(); continue; }
            if (o.state.over()) continue;
            boolean ours = o.owner.equals(c.winner) || Business.canUse(o.owner, c.winner);
            if (ours && (c.state == ContractBoard.S_DONE || c.state == ContractBoard.S_LOADED)) finish(o, "Order #" + o.id + " is done: " + what(o));
            else if (!(o.kind == Order.QUICK && c.state == ContractBoard.S_BIDDING || ours && c.state == ContractBoard.S_AWARDED)) {
                String parts = whereParts(o);
                end(o, Order.State.CANCELLED, "The contract is gone");
                Bank.tell(server, o.owner, "Order #" + o.id + " stopped: contract #" + o.contractId + " is lost or expired. The material stays yours."
                        + (parts.isEmpty() ? "" : " " + parts), false);
            }
        }
        for (ContractBoard.Contract c : b.contracts) {
            if (c.state != ContractBoard.S_AWARDED || c.winner == null || c.launchOnly || have.contains(c.id)) continue;
            if (c.kind != ContractBoard.BID && c.kind != ContractBoard.EXPORT) continue;
            Order o = create(c.winner, c.kind == ContractBoard.BID ? Order.BID : Order.EXPORT, c.id, c.item, c.qty);
            if (o != null) line(o, false, (Triggers.robotsOf(server, o.owner).isEmpty() ? "Your workers" : "Your robots") + " took order #" + o.id + ": " + what(o) + " (/robots status).");
        }
        List<Order> all = new ArrayList<>(d.orders.values());      // keep the last 10 finished manual orders each
        Map<UUID, Integer> done = new HashMap<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            Order o = all.get(i);
            if (o.contractId < 0 && o.state.over() && done.merge(o.owner, 1, Integer::sum) > 10) { d.orders.remove(o.id); d.setDirty(); }
        }
    }

    /** Chat lines of one round, so many orders at once make one line per player and not a wall. */
    private record Line(int order, boolean blocked, String item, String text, String parts) {
        String full() { return parts.isEmpty() ? text : text + " " + parts; }
    }
    private final Map<UUID, List<Line>> lines = new LinkedHashMap<>();
    private void line(Order o, boolean blocked, String text) {
        Line l = new Line(o.id, blocked, o.item, text, blocked && chat(o.owner) != CHAT_OFF ? whereParts(o) : "");
        if (net.indcomplex.core.Lanes.on("crewfix") && chat(o.owner) != CHAT_ALL) {
            var p = server.getPlayerList().getPlayer(o.owner);
            if (chat(o.owner) == CHAT_OFF || blocked) return;   // trouble is told by notices()
            if (p == null) { Bank.tell(server, o.owner, l.full(), false); return; }
            Notices n = heard.computeIfAbsent(o.owner, k -> new Notices());
            n.login = p.connection;
            n.added(text, System.currentTimeMillis());
            return;
        }
        if (!net.indcomplex.core.Lanes.on("robots")) Bank.tell(server, o.owner, l.full(), false);
        else lines.computeIfAbsent(o.owner, k -> new ArrayList<>()).add(l);
    }

    private static final int SUMMARY_TICKS = 6000;   // 5 minutes
    private static final int PARTS_LINES = 3;        // "where the parts are" lines beside one summary
    private final Map<UUID, long[]> summed = new HashMap<>();
    private final Map<Integer, Set<String>> saidProblems = new HashMap<>();

    /** The same problem in other words: which robot to click, and the numbers, do not make it a new one. */
    static String problem(String note) {
        return note.replaceAll("Press Auto-assign on the robot\\.|Click the robot with the Task Tablet, .*?then click the machine\\.", "").replaceAll("\\d+", "#").trim();
    }

    private void sayLines() {
        lines.forEach((owner, said) -> {
            long orders = said.stream().mapToInt(Line::order).distinct().count();
            if (orders < 2) { for (Line l : said) Bank.tell(server, owner, l.full(), false); return; }
            long added = said.stream().filter(l -> !l.blocked()).mapToInt(Line::order).distinct().count();
            long stuck = data().orders.values().stream().filter(o -> o.owner.equals(owner) && o.state == Order.State.BLOCKED).count();
            long now = server.getTickCount();
            long[] last = summed.get(owner);
            boolean need = stuck > 0 && said.stream().anyMatch(Line::blocked) && (last == null || now - last[0] >= SUMMARY_TICKS || stuck > last[1]);
            if (added == 0 && !need) return;
            int more = 0;
            if (need) {   // where the parts are: with the summary only, once per item, a few lines
                summed.put(owner, new long[]{now, stuck});
                Set<String> items = new HashSet<>();
                for (Line l : said) {
                    if (l.parts().isEmpty() || !items.add(l.item())) continue;
                    if (items.size() <= PARTS_LINES) Bank.tell(server, owner, "Order #" + l.order() + " is stuck. " + l.parts(), false);
                    else more++;
                }
            }
            Bank.tell(server, owner, "[Robots] " + (added > 0 ? added + (added == 1 ? " order added. " : " orders added. ") : "")
                    + (need ? stuck + (stuck == 1 ? " order needs" : " orders need") + " something: " : "See them with ") + "/robots check." + (more > 0 ? " More finished parts are listed there." : ""), false);
        });
        lines.clear();
    }

    static String what(Order o) { return o.qty + "x " + Prices.nice(o.item); }

    private void finish(Order o, String say) {
        end(o, Order.State.DONE, "Done");
        if (say != null && !say.isEmpty()) Bank.tell(server, o.owner, say, true);
    }

    private void set(Order o, Order.State state, String note) {
        String old = state == Order.State.BLOCKED ? oldText(o.owner) : "";
        if (!old.isEmpty()) {
            note += " " + old;
            var p = server.getPlayerList().getPlayer(o.owner);
            if (p != null && toldOld.put(o.owner, p.connection) != p.connection) Bank.tell(server, o.owner, old, false);
        }
        if (o.state == state && o.note.equals(note)) return;
        Set<String> said = saidProblems.computeIfAbsent(o.id, k -> new HashSet<>());
        if (o.state == Order.State.BLOCKED) said.add(problem(o.note));
        boolean tell = state == Order.State.BLOCKED && said.add(problem(note));
        o.state = state; o.note = note;
        data().setDirty();
        if (tell) line(o, true, "Order #" + o.id + " (" + what(o) + "): " + note);
    }

    /** Stock by item and grade (0 A, 1 B, 2 C, 3 ungraded). */
    private static final class Count {
        final Map<Item, int[]> byGrade = new LinkedHashMap<>();
        final Map<Item, Integer> checked = new LinkedHashMap<>();   // of those, inspected
        final Map<Item, Integer> imports = new LinkedHashMap<>();   // material only: no order takes them as they are, so they are not in byGrade
        void add(ItemStack s) {
            if (s.isEmpty() || Contracts.used(s)) return;
            if (net.indcomplex.managerbuy.Supplies.isImport(s)) { imports.merge(s.getItem(), s.getCount(), Integer::sum); return; }
            Integer g = s.get(Machines.GRADE.get());
            if (Boolean.TRUE.equals(s.get(Machines.INSPECTED.get()))) checked.merge(s.getItem(), s.getCount(), Integer::sum);
            byGrade.computeIfAbsent(s.getItem(), k -> new int[4])[g == null ? 3 : Math.max(0, Math.min(2, g))] += s.getCount();
        }
        /** Takes up to n that meet the grade (minGrade -1 = any), worst first. */
        int take(Item i, int n, int minGrade) {
            int[] a = byGrade.get(i);
            int got = 0;
            if (a != null) for (int g = minGrade < 0 ? 3 : Math.min(2, minGrade); g >= 0 && got < n; g--) { int t = Math.min(a[g], n - got); a[g] -= t; got += t; }
            return got;
        }
        int rejects(Item i, int minGrade) {
            int[] a = byGrade.get(i);
            int n = 0;
            if (a != null && minGrade >= 0) for (int g = minGrade + 1; g < 3; g++) n += a[g];
            return n;
        }
        int unmarked(Item i) { int[] a = byGrade.get(i); return a == null ? 0 : a[3]; }
        int total(Item i) { int[] a = byGrade.get(i); return a == null ? 0 : a[0] + a[1] + a[2] + a[3]; }
        @Override public String toString() {
            StringBuilder b = new StringBuilder();
            byGrade.forEach((k, v) -> b.append(Prices.idOf(k)).append(Arrays.toString(v)));
            if (!imports.isEmpty()) b.append(imports);
            return b.toString();
        }
    }

    private boolean mayUse(UUID owner, ShopRegistry.Rec r) {
        Claim c = ShopRegistry.claimAt(server, r);
        if (c != null && c.owner != null) {
            if (c.isMember(owner)) return true;
            if (!c.ownerShares(owner)) return false;
        }
        // a machine nobody is recorded for belongs to the lot it stands on; off a lot it belongs to nobody
        UUID placer = r.owner != null ? r.owner : c != null ? c.owner : null;
        return placer != null && Business.canUse(owner, placer);
    }

    private void look(UUID owner, List<Order> list) {
        List<AutomatonEntity> robots = Triggers.robotsOf(server, owner);
        List<IndustrialNpc> crew = Triggers.workersOf(server, owner);
        View v = views.computeIfAbsent(owner, k -> new View());
        if (v.print.isEmpty()) v.need.clear();
        if (robots.isEmpty() && crew.isEmpty() && (RobotList.anyWorks(server, owner) || hasUnloadedCrew(owner))) {
            v.unread = true; v.fabUnread = true; v.unreadYards.clear();
            v.tasks.clear(); v.print = ""; v.operated.clear();
            String farNote = RobotList.anyWorks(server, owner) ? "Your robots are far away" : "Your crew is far away";
            for (Order o : list) if (o.state == Order.State.PLANNING && (o.note.startsWith("No tending robot") || o.note.startsWith("Your robots are not on Auto"))) set(o, Order.State.PLANNING, farNote);
            return;
        }
        if (robots.isEmpty() && crew.isEmpty()) {
            v.need.clear();
            v.tasks.clear(); v.print = ""; v.operated.clear();
            String none = noneOnAuto(owner) ? "Your robots are not on Auto, so nothing is being made. Put them on Auto to start."
                    : "No tending robot or hired worker around that works on orders";
            for (Order o : list) if (o.state != Order.State.SHIPPING) set(o, Order.State.PLANNING, none);
            return;
        }
        ServerLevel lv = (ServerLevel) (robots.isEmpty() ? crew.get(0).level() : robots.get(0).level());
        v.level = lv;
        v.unread = false; v.fabUnread = false; v.unreadYards.clear();
        OrderData d = data();
        Settings mySettings = settings(owner);
        boolean solo = net.indcomplex.shop.Crew.on() && robots.stream().anyMatch(AutomatonEntity::isAuto);
        if (solo) list.sort(Comparator.comparing((Order o) -> o.bot == null || o.state == Order.State.BLOCKED));

        Set<BlockPos> linked = new HashSet<>(), hands = new LinkedHashSet<>(), chests = new LinkedHashSet<>();
        Count stock = new Count();
        for (AutomatonEntity r : robots) {
            if (r.level() != lv) continue;
            Set<BlockPos> m = controllers(lv, r.machines);
            linked.addAll(m);
            hands.add(r.blockPosition());
            if (r.posA != null) chests.add(r.posA);
            if (r.posB != null) chests.add(r.posB);
            carried.apply(r).forEach(stock::add);
        }
        v.operated.clear();
        Map<BlockPos, Set<String>> only = new HashMap<>();
        List<BlockPos> porters = new ArrayList<>();
        for (IndustrialNpc n : crew) {
            if (n.level() != lv) continue;
            if (n.machinePos() == null && net.indcomplex.chips.FabCrew.unread(n)) {
                v.unread = true;
                if (!n.fabSeen) v.fabUnread = true;
                else v.unreadYards.add(Share.yard(lv, owner, n.blockPosition()));
            }
            if (net.indcomplex.chips.FabCrew.station(n)) stock.add(n.getMainHandItem());   // 043 crew: they carry too
            if (n.machinePos() != null) v.operated.put(n.machinePos(), n.getUUID());
            else if (net.indcomplex.chips.FabCrew.station(n)) n.fab.forEach((at, w) -> {
                v.operated.put(at, net.indcomplex.chips.FabCrew.stationId(n.getUUID(), at));
                if (w.only() != null) only.put(at, w.only());
            });
            else { stock.add(n.getMainHandItem()); porters.add(n.blockPosition()); }
        }

        Set<BlockPos> paused = Triggers.pausedMachines(server, owner);   // what lies in them counts as made

        // machines
        ShopRegistry reg = ShopRegistry.get(server);
        String dim = lv.dimension().location().toString();
        List<ShopRegistry.Rec> recs = new ArrayList<>();
        List<BlockPos> spare = !net.indcomplex.core.Lanes.on("crewfix") ? List.of()
                : robots.stream().filter(r -> r.level() == lv && r.autoAt != null).map(r -> r.autoAt).toList();
        for (ShopRegistry.Rec r : reg.recs.values())
            if (r.dim.equals(dim) && (linked.contains(r.pos) || spare.stream().anyMatch(p -> p.closerThan(r.pos, RANGE)) || v.operated.containsKey(r.pos) || near(lv, hands, r.pos) || paused.contains(r.pos) || porters.stream().anyMatch(p -> p.closerThan(r.pos, RANGE))) && mayUse(owner, r)) recs.add(r);
        List<Planner.Spot> spots = new ArrayList<>();
        Planner.Ledger ledger = new Planner.Ledger();
        Map<BlockPos, OrderData.Held> claimed = new HashMap<>();
        for (OrderData.Held h : d.held.values()) claimed.put(h.task().machine(), h);
        StringBuilder print = new StringBuilder();
        List<ProductionMachineBlockEntity> machines = new ArrayList<>();
        List<Map.Entry<BlockPos, ItemStack>> mine = new ArrayList<>();   // 043 share: what lies in the machines
        v.outputs.clear();
        int rep = EconData.get(server).rep(owner);
        for (ShopRegistry.Rec r : recs) {
            ProductionMachineBlockEntity be = reg.loaded(server, r);
            if (be == null && !ChunkGate.has(lv, r.pos)) { v.unread = true; v.unreadYards.add(Share.yard(lv, owner, r.pos)); }
            if (be == null) continue;
            machines.add(be);
            OrderData.Held h = claimed.get(r.pos);
            Planner.Spot s = new Planner.Spot();
            s.soon = Share.soon(v.share, be, h != null, server.getTickCount());   // 043 share
            s.pos = r.pos; s.type = be.machineType();
            ItemStack ins = be.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT);
            s.insert = ins.getItem() instanceof MachineItems.InsertItem i ? i.level : 0;
            s.precision = be.has(MachineItems.Upgrade.PRECISION);
            s.baseGrade = s.type.tier >= 2 ? 1 : 2;
            s.luck = s.type.tier >= 3 || be.brand().better > 0;
            boolean attended = v.operated.containsKey(r.pos);
            s.crew = attended;
            s.busy = h != null || !r.queue.isEmpty() || (attended ? be.playersRun(true) || be.offForOrders() : r.paused || be.offForOrders() || be.running() || be.inProcess() || attended(lv, r.pos));
            s.reachable = attended || linked.contains(r.pos) || spare.stream().anyMatch(p -> p.closerThan(r.pos, RANGE)) || near(lv, hands, r.pos);
            boolean lot = AeroGate.blocked(be);
            String dirty = net.indcomplex.pharmalab.CleanZone.scanner(be);
            for (Job j : be.jobs()) {
                if (!Sizing.fits(s.type, j) || only.containsKey(r.pos) && !only.get(r.pos).contains(j.id())) continue;
                s.jobs.add(j.id());
                String why = lot ? AeroGate.needText(s.type)
                        : JobGate.repFor(j.output().get()) > rep ? "Too little reputation for " + Planner.name(j.output().get())
                        : dirty != null ? dirty : licenceProblem(lv, r.pos, j, owner);
                if (why != null) s.deny.put(j.id(), why);
            }
            if (net.indcomplex.war.ThreatHooks.damaged.at(lv, r.pos)) for (String j : s.jobs) s.deny.put(j, net.indcomplex.war.ThreatHooks.SKIP_DAMAGED);
            for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
                ItemStack st = be.inv.getStackInSlot(i);
                if (!st.isEmpty()) { mine.add(Map.entry(r.pos, st)); stock.add(st); v.outputs.add(r.pos); }
            }
            if (h == null && !be.inProcess() && (!be.running() || attended && !be.playersRun(true))) for (int i : ProductionMachineBlockEntity.STOCK) {
                ItemStack st = be.inv.getStackInSlot(i);
                if (!st.isEmpty()) { mine.add(Map.entry(r.pos, st)); s.stock.merge(st.getItem(), st.getCount(), Integer::sum); s.stockStacks.add(st.copy()); stock.add(st); }
            }
            if (h == null && be.inProcess() && !be.playersRun(attended)) {
                Job cur = be.job();
                if (cur != null && !cur.result().isEmpty() && be.batchNow() > 0) {
                    int cnt = be.batchNow() * cur.outCount();
                    ledger.coming.merge(cur.output().get(), cnt, Integer::sum);
                    print.append("ip:").append(r.pos.asLong()).append(':').append(cur.id()).append(':').append(cnt).append('|');
                }
            }
            spots.add(s);
            if (v.share.split) print.append(s.soon);   // 043 share
            boolean noPow = h != null && (be.status() == ProductionMachineBlockEntity.Status.NO_POWER
                    || net.indcomplex.chips.Chips.held(lv, r.pos, s.type) == ProductionMachineBlockEntity.Status.NO_POWER);
            print.append(r.pos.asLong()).append(s.busy).append(s.reachable).append(s.insert).append(s.precision).append(s.jobs.size()).append(s.deny).append(noPow).append('|');
        }

        // crate, dock and the containers next to the machines
        BlockPos crate = null, dock = null;
        for (ProductionMachineBlockEntity be : machines) {
            if (crate == null) crate = near(lv, be.getBlockPos(), ShipCrateBE.class, c -> mayUseCrate(lv, owner, c));
            if (dock == null) dock = near(lv, be.getBlockPos(), ExportDockBE.class, x -> mayUseDock(lv, owner, x));
            for (BlockPos n : Multiblock.neighbors(be.getBlockPos(), be.facing(), be.machineType())) {
                if (!ChunkGate.has(lv, n)) continue;
                BlockEntity x = lv.getBlockEntity(n);
                if (x == null || x instanceof MachinePartBlockEntity || x instanceof ProductionMachineBlockEntity || x instanceof ExportDockBE || x instanceof ShipCrateBE) continue;
                if (Sites.mayUse(lv, owner, n)) chests.add(n.immutable());
            }
        }
        Store store = store(lv, owner, v, machines);
        chests.addAll(store.boxes());
        if (crate == null) crate = store.crate();
        if (dock == null) dock = store.dock();
        if (lv == server.overworld())
            for (java.util.List<BlockPos> bays : net.indcomplex.cargo.CargoBlocks.orderBays(server, owner)) {
                // one bay per account counts, or its goods would be counted once per bay
                BlockPos one = bays.stream().filter(b -> chests.contains(b) && ChunkGate.has(lv, b)).findFirst().orElseGet(() -> bays.stream()
                        .filter(b -> ChunkGate.has(lv, b) && machines.stream().anyMatch(be -> be.getBlockPos().closerThan(b, RANGE) || Sites.same(lv, be.getBlockPos(), b))).findFirst().orElse(null));
                bays.forEach(chests::remove);
                if (one != null) chests.add(one);
            }
        BlockPos sc = mySettings.crate, sd = mySettings.dock;
        if (sc != null && ChunkGate.has(lv, sc) && lv.getBlockEntity(sc) instanceof ShipCrateBE c && mayUseCrate(lv, owner, c)) crate = sc;
        if (sd != null && ChunkGate.has(lv, sd) && lv.getBlockEntity(sd) instanceof ExportDockBE x && mayUseDock(lv, owner, x)) dock = sd;
        // If the primary shipping crate is full and holds no active order's items, switch to another crate with room
        boolean staffedNow = !robots.isEmpty() || !crew.isEmpty() || !porters.isEmpty() || hasStaff(owner);
        if (crate != null && ChunkGate.has(lv, crate) && !hasFreeSlot(lv, crate) && !crateHoldsActiveOrder(lv, crate, list)) {
            BlockPos alt = pickCrateWithRoom(lv, crate, store.crates(), null);
            if (alt != null) crate = alt;
        }
        v.crate = crate; v.dock = dock;

        v.containers.clear();
        Count inCrate = new Count();
        // a crate that is also a robot's own chest: only the ordered items in it count as delivered, the rest is material to fetch
        BlockPos own = crate;
        v.reserved = own != null && robots.stream().anyMatch(r -> own.equals(r.posA) || own.equals(r.posB))
                ? list.stream().map(o -> Prices.item(o.item)).collect(java.util.stream.Collectors.toSet()) : null;
        // 043 share: below
        Set<BlockPos> named = new HashSet<>();
        for (BlockPos p : chests) if (ChunkGate.has(lv, p)) named.add(unit(lv, p));
        Share.name(v.share, lv, owner, machines, named, store.at() * 1000 + named.size());
        for (var e : mine) Share.add(v.share, e.getKey(), e.getValue());
        boolean crateRead = false;   // a crate in an unloaded chunk is not an empty one
        if (crate != null) chests.add(crate);
        for (BlockPos p : chests) {
            if (!ChunkGate.has(lv, p)) { v.unread = true; v.unreadYards.add(Share.yard(lv, owner, p)); continue; }
            BlockPos one = unit(lv, p);
            if (!v.containers.add(one)) continue;
            Count into = one.equals(crate) ? inCrate : stock;
            IItemHandler h = into == stock ? supply(lv, one) : Links.handler(lv, one);
            if (h == null) continue;
            crateRead |= one.equals(crate);
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack st = h.getStackInSlot(i);
                if (into == inCrate && v.reserved != null && !v.reserved.contains(st.getItem())) {
                    ItemStack free = supply(lv, one).getStackInSlot(i);   // finished parts of ended orders stay where they are
                    if (!free.isEmpty()) { stock.add(free); Share.add(v.share, one, free); }
                } else { into.add(st); if (into == stock) Share.add(v.share, one, st); }
            }
        }
        // Count inserts only from available stock (chests via supply(), hands, idle machine stock, redirected crate items), never from inCrate
        stock.byGrade.keySet().forEach(it -> { if (it instanceof MachineItems.InsertItem ins) ledger.inserts[Math.max(0, Math.min(3, ins.level))] += stock.total(it); });
        stock.imports.forEach((it, n) -> { if (it instanceof MachineItems.InsertItem ins) ledger.inserts[Math.max(0, Math.min(3, ins.level))] += n; });

        // 040 leadfix: below - a facility's own crate takes its orders; counted apart, so nothing is seen twice
        Map<BlockPos, Count> ownCrates = new LinkedHashMap<>();
        v.own.clear();
        if (lv == server.overworld()) for (Order o : list) {
            BlockPos own1 = o.state.over() ? null : net.indcomplex.hq.my.PlantDesk.crateOf(server, o, crate);
            // what already lies in another crate for this order stays there, and the order with it
            if (own1 == null || v.containers.contains(own1) || o.skip >= 0 && o.skipAt != own1.asLong() && o.held > o.skip) continue;
            if (!ChunkGate.has(lv, own1)) { v.own.put(o.id, own1); continue; }   // not loaded is not empty
            IItemHandler h = Links.handler(lv, own1);
            if (h == null) continue;
            v.own.put(o.id, own1);
            if (ownCrates.containsKey(own1)) continue;
            Count in = new Count();
            for (int i = 0; i < h.getSlots(); i++) if (!h.getStackInSlot(i).isEmpty()) in.add(h.getStackInSlot(i));
            ownCrates.put(own1, in);
        }
        // Restore persistent overflow crate assignments unless the order ended or the crate became invalid/full without this order's item
        Set<Integer> openIds = new HashSet<>();
        for (Order o : list) openIds.add(o.id);
        v.overflow.keySet().retainAll(openIds);
        for (Order o : list) {
            BlockPos ov = v.overflow.get(o.id);
            if (ov == null) continue;
            if (ov.equals(crate) || ov.equals(v.own.get(o.id))) { v.overflow.remove(o.id); continue; }
            if (!ChunkGate.has(lv, ov)) { v.own.put(o.id, ov); continue; }
            if (!(lv.getBlockEntity(ov) instanceof ShipCrateBE)) { v.overflow.remove(o.id); continue; }
            IItemHandler h = Links.handler(lv, ov);
            Item item = Prices.item(o.item);
            if (h == null || (item != null && AutomatonEntity.fits(h, new ItemStack(item)) <= 0 && !holdsItem(h, item))) { v.overflow.remove(o.id); continue; }
            v.own.put(o.id, ov);
            if (!ownCrates.containsKey(ov)) {
                Count in = new Count();
                for (int i = 0; i < h.getSlots(); i++) if (!h.getStackInSlot(i).isEmpty()) in.add(h.getStackInSlot(i));
                ownCrates.put(ov, in);
            }
        }
        // Extra loaded usable sibling Shipping Crates on the owner's facilities (not already in inCrate/ownCrates/v.containers)
        Map<BlockPos, Count> extraCrates = new LinkedHashMap<>();
        for (BlockPos cp : store.crates()) {
            if (cp.equals(crate) || ownCrates.containsKey(cp) || v.containers.contains(cp) || !ChunkGate.has(lv, cp)) continue;
            if (!(lv.getBlockEntity(cp) instanceof ShipCrateBE sib) || !mayUseCrate(lv, owner, sib)) continue;
            IItemHandler h = Links.handler(lv, cp);
            if (h == null) continue;
            Count in = new Count();
            for (int i = 0; i < h.getSlots(); i++) if (!h.getStackInSlot(i).isEmpty()) in.add(h.getStackInSlot(i));
            extraCrates.put(cp, in);
        }
        reach(lv, list);

        Share.spots(v.share, spots);
        print.append(Share.coming(server, owner, ledger.coming));
        for (Share.Haul sh : Share.Hauls.get(server).list) {
            if (!owner.equals(sh.owner)) continue;
            for (ItemStack s : sh.goods) {
                if (!s.isEmpty() && s.getItem() instanceof MachineItems.InsertItem ins)
                    ledger.inserts[Math.max(0, Math.min(3, ins.level))] += s.getCount();
            }
        }
        if (v.share.split) print.append(v.share.yards.hashCode());
        // what claimed tasks are still going to make
        for (OrderData.Held h : d.held.values()) {
            Task t = h.task();
            Order o = d.orders.get(t.order());
            if (o == null || !o.owner.equals(owner) || t.output().isEmpty()) continue;
            int sets = t.sets();
            int unfetchedSum = 0;
            if (ChunkGate.has(lv, t.machine()) && lv.getBlockEntity(t.machine()) instanceof ProductionMachineBlockEntity be) {
                sets = Math.max(0, sets - Math.max(0, be.partsMade - h.base()) / t.output().getCount());
                Job hj = Jobs.get(t.jobId());
                int remSets = Math.max(0, sets - be.batchNow());
                if (hj != null && remSets > 0) for (Job.Input in : hj.inputs()) unfetchedSum += Math.max(0, remSets * in.count() - be.count(in));
            }
            ledger.coming.merge(t.output().getItem(), sets * t.output().getCount(), Integer::sum);
            print.append(t.key()).append(sets).append(':').append(unfetchedSum).append('|');
        }

        boolean canBookNow = server.getPlayerList().getPlayer(owner) != null || net.indcomplex.manage.Away.standInFor(server, owner) != null;
        Map<Item, Integer> coming = net.indcomplex.managerbuy.Supplies.comingForDisplay(server, owner);   // 042 parts: paid for, not here yet; each order takes its part
        long bankNow = Bank.now(server);
        print.append(stock).append(stock.checked).append('#').append(inCrate).append('#').append(Arrays.toString(ledger.inserts)).append(crate).append(dock).append(linked).append(v.operated.keySet()).append(mySettings.pauseAll).append(v.own).append(canBookNow).append(coming);
        ownCrates.values().forEach(x -> print.append('+').append(x));
        extraCrates.values().forEach(x -> print.append('*').append(x));
        ContractBoard board = ContractBoard.get(server);
        for (Order o : list) {
            ContractBoard.Contract c = o.contractId < 0 ? null : board.find(o.contractId);
            boolean transit = o.contractId >= 0 && Ship.inTransit(server, o.contractId);
            print.append(o.bot).append(';').append(o.id).append(o.paused).append(transit).append(o.noWay).append(o.shipProblem)
                    .append(bankNow >= o.shipWait).append(net.indcomplex.managerbuy.SupplyLink.plans(server, o))
                    .append(c == null ? 0 : c.delivered).append(o.state == Order.State.SHIPPING);
        }
        v.linked = linked;
        // robotsany: remembered, so the site can be loaded again from anywhere (deduplicated by chunk, machines & crates first)
        if (!v.unread && lv == server.overworld() && !machines.isEmpty()) {
            Set<Long> seenChunks = new HashSet<>();
            List<Long> anchors = new ArrayList<>();
            java.util.function.Consumer<BlockPos> addAnchor = p -> {
                if (p != null && anchors.size() < 96 && seenChunks.add(net.minecraft.world.level.ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4)))
                    anchors.add(p.asLong());
            };
            for (ProductionMachineBlockEntity m : machines) addAnchor.accept(m.getBlockPos());
            addAnchor.accept(v.crate);
            addAnchor.accept(v.dock);
            for (BlockPos cp : store.crates()) addAnchor.accept(cp);
            for (BlockPos cp : v.own.values()) addAnchor.accept(cp);
            for (BlockPos bp : v.containers) addAnchor.accept(bp);
            RobotList.get(server).site(owner, anchors.stream().mapToLong(Long::longValue).sorted().toArray());
        }
        if (v.lacking) print.append('~').append(server.getTickCount() / 600);
        String now = print.toString();
        if (now.equals(v.print)) return;          // nothing changed: the last plan stands
        v.print = now;
        long tickNow = server.getTickCount();
        if (staffedNow && (tickNow - v.tidyAt >= 200 || v.tidyAt > tickNow)) {
            v.tidyAt = tickNow;
            boolean tidied = false;
            for (BlockPos cp : store.crates())
                if (ChunkGate.has(lv, cp) && lv.getBlockEntity(cp) instanceof ShipCrateBE) tidied |= tidyCrateIfCrowded(lv, owner, cp, list, store.boxes());
            if (crate != null && !store.crates().contains(crate) && ChunkGate.has(lv, crate) && lv.getBlockEntity(crate) instanceof ShipCrateBE)
                tidied |= tidyCrateIfCrowded(lv, owner, crate, list, store.boxes());
            if (tidied) v.print = "";
        }
        v.tasks.clear();
        v.lacking = false;
        v.need.clear();
        // where the player is told to put material: the first robot's supply container
        BlockPos supply = robots.stream().filter(r -> r.level() == lv && r.posA != null).map(r -> r.posA).findFirst().orElse(null);
        BlockPos here = !robots.isEmpty() ? robots.get(0).blockPosition() : crew.get(0).blockPosition();
        List<ShopRegistry.Rec> idle = null;

        stock.byGrade.keySet().forEach(i -> ledger.stock.put(i, stock.total(i)));
        stock.imports.forEach((i, n) -> ledger.stock.merge(i, n, Integer::sum));
        stock.checked.forEach((i, n) -> ledger.checked.put(i, Math.min(n, stock.total(i))));
        // Deduct unfetched chest inputs of already-held tasks so they aren't double-counted alongside h's future outputs in coming
        deductUnfetched(lv, owner, ledger, null);
        v.base = ledger.copy();
        v.spots = spots;
        Yards.Look goods = goods(owner, v, spots, false);   // 043 crew
        Set<BlockPos> used = new HashSet<>();
        var pot = new net.indcomplex.managerbuy.Supplies.Pot();
        Map<Item, Boolean> seller = new HashMap<>();
        boolean button = net.indcomplex.managerbuy.PartsNow.on() && net.indcomplex.core.Lanes.on("crewfix");
        Predicate<Item> sold = i -> button && seller.computeIfAbsent(i, x -> net.indcomplex.managerbuy.Supplies.sold(server, owner, x));   // Buy missing parts brings it
        // 043 share: below
        String unseen = Share.unseen(lv, owner);
        ledger.share = Share.on() && list.stream().filter(o -> !o.paused).count() > 1
                && list.stream().filter(o -> !o.paused).findFirst().map(o -> net.indcomplex.managerbuy.SupplyLink.plans(server, o)).orElse(false);
        Map<BlockPos, Map<Item, Integer>> freedAt = new HashMap<>();   // left in the crate by manual orders finished in this pass
        for (Order o : list) {
            // 040 leadfix: the crate this order goes to
            boolean apart = v.own.containsKey(o.id);
            BlockPos oCrate = apart ? v.own.get(o.id) : crate;
            Count oIn = apart ? ownCrates.getOrDefault(oCrate, new Count()) : inCrate;
            boolean oRead = apart ? ownCrates.containsKey(oCrate) : crateRead;
            Map<Item, Integer> freed = freedAt.computeIfAbsent(oCrate == null ? BlockPos.ZERO : oCrate, k -> new HashMap<>());
            if (apart && oRead && o.skip >= 0 && o.skipAt != oCrate.asLong()) { o.skip = -1; o.held = 0; }   // it moves here with nothing delivered: counted from what lies here now
            Item item = Prices.item(o.item);
            if (item == null) { end(o, Order.State.CANCELLED, "That part is not there any more"); continue; }
            ContractBoard.Contract c = o.contractId < 0 ? null : board.find(o.contractId);
            whereParts(o);   // remembered for when the chunks are gone
            if (o.contractId >= 0 && Ship.inTransit(server, o.contractId)) { set(o, Order.State.SHIPPING, "Shipping"); continue; }
            if (o.state == Order.State.SHIPPING) o.state = Order.State.PLANNING;   // the shipment is gone, the contract is not
            // a paused order keeps its parts in the crate: the orders after it must not take them for their own
            if (o.paused || mySettings.pauseAll) { oIn.take(item, o.held, -1); set(o, o.state, "Paused"); continue; }
            if (!o.noWay.isEmpty()) { oIn.take(item, o.held, -1); o.trouble = "way"; set(o, Order.State.BLOCKED, o.noWay); continue; }
            // 040 leadfix: what lies in there is not known now: nothing is made a second time
            if (apart && !oRead) { o.trouble = "target"; set(o, Order.State.BLOCKED, "The shipping crate at " + Where.at(oCrate) + " is too far away from everybody. Go there and it goes on"); continue; }
            int want = o.qty - (o.kind == Order.EXPORT && c != null ? c.delivered : 0);
            int skipped = 0;
            if (o.kind == Order.MANUAL && oCrate != null && oRead) {
                int has = oIn.total(item);
                if (o.skip < 0) o.skip = has + freed.getOrDefault(item, 0);
                // taken out of the crate: that comes off what was not this order's first
                else if (o.skipAt == oCrate.asLong() && has < o.seen) o.skip = Math.max(0, o.skip - (o.seen - has));
                if (o.seen != has || o.skipAt != oCrate.asLong()) { o.seen = has; o.skipAt = oCrate.asLong(); data().setDirty(); }
                // what an order finished in this pass left is already off oIn: not a second time, or this one's own parts go with it
                skipped = oIn.take(item, Math.max(0, o.skip - freed.getOrDefault(item, 0)), -1);
            }
            int loaded = o.kind == Order.EXPORT ? 0 : oIn.take(item, want, o.minGrade);
            if (o.contractId >= 0 && o.kind != Order.EXPORT && oCrate != null && oRead && loaded < want) {
                Set<BlockPos> sibs = new LinkedHashSet<>();
                if (crate != null && crateRead) sibs.add(crate);
                sibs.addAll(ownCrates.keySet());
                sibs.addAll(extraCrates.keySet());
                for (BlockPos cp : sibs) {
                    if (loaded >= want) break;
                    if (cp.equals(oCrate)) continue;
                    if (!(cp.closerThan(oCrate, 96) || Sites.same(lv, oCrate, cp) || Share.walk(lv, owner, oCrate, cp))) continue;
                    Count sib = cp.equals(crate) ? inCrate : ownCrates.containsKey(cp) ? ownCrates.get(cp) : extraCrates.get(cp);
                    if (sib != null) loaded += sib.take(item, want - loaded, o.minGrade);
                }
            }
            if (oRead && o.held != skipped + loaded) { o.held = skipped + loaded; data().setDirty(); }
            goods.begin(o, item, oCrate, spots);   // 043 crew: finished parts at another place are not here
            int loose = stock.take(item, Math.min(want - loaded, goods.loose(item, o.minGrade)), o.minGrade);
            goods.take(item, loose, o.minGrade, false);
            Planner.Ledger.take(ledger.stock, item, loose);
            int made = Planner.Ledger.take(ledger.coming, item, Math.min(want - loaded - loose, goods.making(item)));
            goods.take(item, made, -1, true);
            int need = want - loaded - loose - made;
            v.need.put(o.id, new int[]{Math.max(0, need), loose, made});
            String noTarget = o.kind == Order.EXPORT ? (dock == null ? "No Export Dock you placed within " + RANGE + " blocks of the machines" : "")
                    : oCrate == null ? needsCrate(owner) : "";
            if (loaded >= want) {
                if (o.kind == Order.MANUAL) {
                    freed.merge(item, o.held, Integer::sum);
                    boolean internalChain = net.indcomplex.chain.ChainData.accountOf(server, o.id) != null;
                    finish(o, internalChain ? "" : "Order ready: " + what(o) + " in the shipping crate.");
                    continue;
                }
                if (!o.told) { o.told = true; data().setDirty(); Bank.tell(server, owner, "Order ready: " + what(o) + " is in the shipping crate.", true); }
                // Hired factory crews & auto-managers automatically book shipping from the crate when owner is online (or away-managed);
                // if a robot is nearby, give it a brief window to book first, then fall back to staff/manager booking if it stays stuck
                boolean robotNearCrate = oCrate != null && robots.stream().anyMatch(r -> r.level() == lv && r.blockPosition().closerThan(oCrate, RANGE) && !r.charging() && mayWork(r, o));
                boolean staffCanBook = !crew.isEmpty() || !porters.isEmpty() || hasStaff(owner);
                if (canBookNow && o.contractId >= 0 && o.kind != Order.EXPORT && oCrate != null
                        && ChunkGate.has(lv, oCrate) && lv.getBlockEntity(oCrate) instanceof ShipCrateBE box && staffCanBook) {
                    if (robotNearCrate && o.shipWait == 0) {
                        o.shipWait = bankNow + 400;
                        v.lacking = true;
                    } else if (bankNow >= o.shipWait) {
                        String why = AutoShip.book(server, o, box);
                        if (why == null) { booked(o); continue; }
                        shipProblem(o, why);
                        o.shipWait = Bank.now(server) + 200;
                        v.lacking = true;
                        continue;
                    }
                }
                v.lacking = true;
                if (o.shipProblem.isEmpty()) set(o, Order.State.LOADING, robots.isEmpty() && o.contractId >= 0 && o.kind != Order.EXPORT && oCrate != null
                        ? "Ready in the crate at " + Where.at(oCrate) + ", book shipping there" : "Ready in the crate");
                else { o.trouble = "ship"; set(o, Order.State.BLOCKED, o.shipProblem); }
                continue;
            }
            if (loaded + loose >= want) {
                if (noTarget.isEmpty() && robots.isEmpty() && porters.isEmpty() && crew.stream().noneMatch(net.indcomplex.chips.FabCrew::station) && net.indcomplex.core.Lanes.on("robots")) for (ProductionMachineBlockEntity pm : machines) {
                    boolean inside = false, room = false;
                    for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++)
                        inside |= pm.inv.getStackInSlot(i).is(item);
                    if (!inside || pm.held()) continue;
                    if (v.operated.containsKey(pm.getBlockPos())) for (BlockPos n : Multiblock.neighbors(pm.getBlockPos(), pm.facing(), pm.machineType())) {
                        var h = ChunkGate.has(v.level, n) && !(v.level.getBlockEntity(n) instanceof MachinePartBlockEntity) ? net.indcomplex.automation.Links.handler(v.level, n) : null;
                        room |= h != null && Sites.mayUse(v.level, owner, n) && AutomatonEntity.fits(h, new ItemStack(item)) > 0;
                    }
                    if (!room) noTarget = "Finished parts are in the " + pm.machineType().display + ", put a chest next to it or take them out";
                }
                BlockPos to = o.kind == Order.EXPORT ? dock : oCrate;
                if (noTarget.isEmpty() && to != null && v.level != null) {
                    var h = net.indcomplex.automation.Links.handler(v.level, to);
                    if (h != null && AutomatonEntity.fits(h, new ItemStack(item)) <= 0) {
                        boolean staffed = !robots.isEmpty() || !crew.isEmpty() || !porters.isEmpty() || hasStaff(owner);
                        if (o.kind != Order.EXPORT && staffed && clearCrateSpace(v.level, owner, to, item, list, v.store != null ? v.store.boxes() : Set.of())) {
                            v.print = "";   // recount next tick now that staff moved overflow to storage
                        }
                        if (AutomatonEntity.fits(h, new ItemStack(item)) <= 0 && o.kind != Order.EXPORT) {
                            BlockPos alt = pickCrateWithRoom(v.level, to, store.crates(), item);
                            if (alt != null && !alt.equals(to)) {
                                v.overflow.put(o.id, alt);
                                v.own.put(o.id, alt);
                                v.print = "";
                                to = alt;
                                h = net.indcomplex.automation.Links.handler(v.level, to);
                            }
                        }
                        if (h != null && AutomatonEntity.fits(h, new ItemStack(item)) <= 0)
                            noTarget = "The " + (o.kind == Order.EXPORT ? "dock" : "shipping crate") + " at " + Where.at(to) + " is full: make room";
                    }
                }
                if (noTarget.isEmpty() && !Share.drives(server, o)) noTarget = Yards.finished(this, lv, owner, item, to);   // 043 crew
                o.trouble = "target";
                set(o, noTarget.isEmpty() ? Order.State.LOADING : Order.State.BLOCKED, noTarget.isEmpty() ? "Loading" : noTarget);
                continue;
            }
            if (need <= 0) { set(o, Order.State.MAKING, "Making " + what(o) + noPower(lv, d, o.id)); continue; }
            if (o.minGrade >= 0 && stock.rejects(item, o.minGrade) >= 2 * o.qty) { o.trouble = "grade"; set(o, Order.State.BLOCKED, "Parts keep coming out below grade " + "ABC".charAt(Math.min(2, o.minGrade))); continue; }
            // medicine without the mark lying in the crate or the supply chest: say why it is left there
            String shop = o.minGrade >= 0 && net.indcomplex.economy.PharmaOrders.medicine(o.item) && oIn.unmarked(item) + stock.unmarked(item) > 0
                    ? "; clean room made only, the shop medicine here does not count" : "";
            Planner.Ledger before = ledger.copy();
            Set<BlockPos> mineUsed = solo ? new HashSet<>(used) : used;
            ledger.smt = c != null && net.indcomplex.clients.Customers.is(c.issuer);
            Planner.Result p = goods.plan(o, item, need, ledger, spots, mineUsed);   // 043 crew
            List<Task> tasks = solo ? oneRobot(o, v, p.tasks, robots) : p.tasks;
            if (solo) tasks.forEach(t -> used.add(t.machine()));
            // an order no machine here can go on with holds no material back from the orders after it
            if (p.tasks.isEmpty() && !p.problems.isEmpty()) ledger.become(before);
            v.tasks.addAll(tasks);
            // 042 parts: what is on the way is not missing
            before.smt = ledger.smt;
            Yards.Local local = goods.local(before, spots);
            Whole w = p.noMachine.isEmpty() ? new Whole(Map.of(), before, p) : whole(o.id, item, need, o.minGrade, local.start(), local.near(), used, i -> coming.getOrDefault(i, 0) > 0 || sold.test(i));
            Map<Item, Integer> miss = w.missing(), lacks = new LinkedHashMap<>(miss);
            Set<String> faults = new java.util.LinkedHashSet<>(w.p.problems);
            boolean blockedOrder = !w.p.noMachine.isEmpty() || !noTarget.isEmpty();
            String way = p.clean() ? "" : net.indcomplex.managerbuy.Supplies.onTheWay(server, owner, lacks, faults,
                    blockedOrder ? new HashMap<>(coming) : coming, ledger.stock, blockedOrder ? null : pot);
            boolean allComes = !way.isEmpty() && lacks.isEmpty() && faults.isEmpty();
            String words = p.clean() ? p.note() : allComes ? way : words(owner, v, lv, o, p, w, robots, supply, here, miss, lacks, faults, way, sold);
            words = Yards.words(o, words);   // 043 crew
            if (p.clean()) words = busy(v, goods, o, words);
            v.lacking |= !p.clean() || !words.isEmpty();
            o.trouble = ((miss.isEmpty() ? "" : "material ") + (w.p.noMachine.isEmpty() ? "" : "machine ")
                    + (w.p.problems.size() > w.p.noMachine.size() ? "problem " : "") + (noTarget.isEmpty() ? "" : "target")).strip();
            boolean working = !p.tasks.isEmpty() || d.held.values().stream().anyMatch(h -> h.task().order() == o.id);
            if (working) set(o, Order.State.MAKING, "Making " + what(o) + noPower(lv, d, o.id) + (p.clean() ? "" : (allComes ? ". " : Order.THEN) + words) + shop);
            else if (!p.clean()) {
                // robotsany: only the manager's purchase is missing: that is a delivery on its way, not trouble
                String due = noTarget.isEmpty() && w.p.noMachine.isEmpty() ? net.indcomplex.managerbuy.Supplies.deliveryLine(server, o, miss, w.p.problems) : "";
                if (due.isEmpty() && allComes && noTarget.isEmpty()) due = Order.WAITING + ". " + way;
                if (!due.isEmpty()) set(o, Order.State.PLANNING, due + shop);
                else set(o, Order.State.BLOCKED, words + (noTarget.isEmpty() ? "" : " " + noTarget) + shop);
            }
            else set(o, Order.State.PLANNING, words);
            // 043 share: where every part comes from
            String from = Share.lines(v.share, server, o, p, spots);
            if (!unseen.isEmpty() && !p.clean()) from = from.isEmpty() ? unseen : from + " " + unseen;
            if (!from.isEmpty()) note(o, o.note.isEmpty() ? from : (o.note.endsWith(".") ? o.note : o.note + ".") + " " + from);
        }
    }

    // ------------------------------------------------------------------ 043 crew: places, machines in use, orders nobody can make
    private Yards.Look goods(UUID owner, View v, List<Planner.Spot> spots, boolean dry) {
        Yards.Look g = new Yards.Look(this, v.level, owner, spots, v.crate, v.reserved, dry);
        Set<BlockPos> heldMachines = new HashSet<>();
        for (OrderData.Held h : data().held.values()) {
            Task t = h.task();
            heldMachines.add(t.machine());
            Order o = data().orders.get(t.order());
            if (o == null || !o.owner.equals(owner) || t.output().isEmpty()) continue;
            g.coming(t.machine(), t.output().getItem(), setsLeft(v.level, h) * t.output().getCount());
        }
        for (Share.Haul sh : Share.Hauls.get(server).list) {
            if (!owner.equals(sh.owner)) continue;
            for (ItemStack s : sh.goods) if (!s.isEmpty()) g.coming(sh.to, s.getItem(), s.getCount());
        }
        for (Planner.Spot s : spots) {
            if (heldMachines.contains(s.pos) || !ChunkGate.has(v.level, s.pos)) continue;
            if (v.level.getBlockEntity(s.pos) instanceof ProductionMachineBlockEntity be && be.inProcess() && !be.playersRun(v.operated.containsKey(s.pos))) {
                Job cur = be.job();
                if (cur != null && !cur.result().isEmpty() && be.batchNow() > 0)
                    g.coming(s.pos, cur.output().get(), be.batchNow() * cur.outCount());
            }
        }
        deductUnfetched(v.level, owner, null, g);
        return g;
    }

    /** Deducts unfetched chest inputs for active OrderData.Held tasks from ledger.stock (or reserves them in Yards.Look) so they aren't double-counted alongside h's future outputs. */
    private void deductUnfetched(ServerLevel lv, UUID owner, Planner.Ledger ledger, Yards.Look goods) {
        if (lv == null) return;
        for (OrderData.Held h : data().held.values()) {
            Task t = h.task();
            Order o = data().orders.get(t.order());
            if (o == null || !o.owner.equals(owner) || t.output().isEmpty()) continue;
            Job job = Jobs.get(t.jobId());
            if (job == null || !ChunkGate.has(lv, t.machine()) || !(lv.getBlockEntity(t.machine()) instanceof ProductionMachineBlockEntity be)) continue;
            int sets = setsLeft(lv, h);
            int remSets = Math.max(0, sets - be.batchNow());
            if (remSets <= 0) continue;
            for (Job.Input in : job.inputs()) {
                int unfetched = Math.max(0, remSets * in.count() - be.count(in));
                if (unfetched <= 0) continue;
                for (ItemStack tis : t.inputs()) {
                    if (unfetched <= 0) break;
                    if (in.ingredient().test(tis)) {
                        unfetched -= ledger != null ? Planner.Ledger.take(ledger.stock, tis.getItem(), unfetched)
                                : goods.reserve(t.machine(), tis.getItem(), unfetched);
                    }
                }
                if (unfetched > 0) {
                    for (ItemStack opt : in.ingredient().getItems()) {
                        if (unfetched <= 0) break;
                        unfetched -= ledger != null ? Planner.Ledger.take(ledger.stock, opt.getItem(), unfetched)
                                : goods.reserve(t.machine(), opt.getItem(), unfetched);
                    }
                }
            }
        }
        if (ledger != null) ledger.checked.replaceAll((it, cnt) -> Math.min(cnt, ledger.stock.getOrDefault(it, 0)));
    }
    private static int setsLeft(ServerLevel lv, OrderData.Held h) {
        Task t = h.task();
        return ChunkGate.has(lv, t.machine()) && lv.getBlockEntity(t.machine()) instanceof ProductionMachineBlockEntity be && !t.output().isEmpty()
                ? Math.max(0, t.sets() - Math.max(0, be.partsMade - h.base()) / t.output().getCount()) : t.sets();
    }

    /** This robot stands at another place of the owner than the order. */
    private boolean stray(AutomatonEntity a, Order o) {
        View v = views.get(o.owner);
        if (v == null || v.level == null || a.level() != v.level) return false;
        BlockPos botAt = a.autoAt != null ? a.autoAt : a.blockPosition();
        BlockPos tgt = target(o);
        if (tgt != null && !Sites.same(v.level, tgt, botAt)) return true;
        return !v.unread && Yards.away(v.level, o, tgt, botAt);
    }

    /** After the look: work held at a place the order is not made at goes back, and runs that stand still give their machine to an order. */
    private void places(UUID owner, List<Order> list) {
        View v = views.get(owner);
        if (!Yards.on() || v == null || v.level == null || v.unread) return;
        for (var e : new ArrayList<>(data().held.entrySet())) {
            Order o = data().orders.get(e.getValue().task().order());
            if (o == null || !o.owner.equals(owner) || o.state.over() || !Yards.strange(v.level, o, target(o), e.getValue().task().machine())) continue;
            for (AutomatonEntity a : Triggers.every(server)) if (a.getUUID().equals(e.getKey()) || a.holdsAside(e.getKey())) a.dropOrder(o.id);
            release(e.getKey());
            v.print = "";
        }
        for (Planner.Spot s : v.spots) {
            if (!ChunkGate.has(v.level, s.pos) || !(v.level.getBlockEntity(s.pos) instanceof ProductionMachineBlockEntity pm)) continue;
            boolean worker = v.operated.containsKey(s.pos), claimed = data().held.values().stream().anyMatch(h -> h.task().machine().equals(s.pos));
            boolean lost = !worker && !claimed && pm.running() && !pm.held() && !v.linked.contains(s.pos) && !attended(v.level, s.pos);
            if (HandRuns.look(this, owner, v.level, pm, !claimed && (pm.playersRun(worker) || lost), worker)) v.print = "";
        }
    }

    /** The open order that has a step for this machine right now, if the machine were free, and no other machine for that step. null = none. Changes nothing. */
    Order needs(UUID owner, ProductionMachineBlockEntity pm) {
        View v = views.get(owner);
        if (v == null || v.level == null || v.base == null || pm.offForOrders() || settings(owner).pauseAll) return null;
        Planner.Spot s = null;
        List<Planner.Spot> spots = new ArrayList<>();
        for (Planner.Spot x : v.spots) if (x.pos.equals(pm.getBlockPos())) s = x; else spots.add(x);
        if (s == null) return null;
        Planner.Spot free = new Planner.Spot();
        free.pos = s.pos; free.type = s.type; free.insert = s.insert; free.precision = s.precision; free.luck = s.luck; free.baseGrade = s.baseGrade; free.reachable = s.reachable;
        free.crew = s.crew; free.soon = s.soon; free.around = s.around;
        free.jobs.addAll(s.jobs); free.deny.putAll(s.deny); free.stock.putAll(s.stock); free.stockStacks.addAll(s.stockStacks);
        Planner.Ledger run = v.base.copy();
        if (free.stock.isEmpty()) for (int i : ProductionMachineBlockEntity.STOCK) {   // what waits in it comes free with it
            ItemStack st = pm.inv.getStackInSlot(i);
            if (!st.isEmpty()) { free.stock.merge(st.getItem(), st.getCount(), Integer::sum); free.stockStacks.add(st.copy()); run.stock.merge(st.getItem(), st.getCount(), Integer::sum); }
        }
        spots.add(free);
        Yards.Look g = goods(owner, v, spots, true);
        Set<BlockPos> used = new HashSet<>();
        for (var e : v.need.entrySet()) {
            Order o = order(e.getKey());
            Item item = o == null || o.state.over() || o.paused ? null : Prices.item(o.item);
            if (item == null) continue;
            int[] q = e.getValue();
            g.begin(o, item, target(o), spots);
            Planner.Ledger.take(run.stock, item, q[1]); g.take(item, q[1], o.minGrade, false);
            Planner.Ledger.take(run.coming, item, q[2]); g.take(item, q[2], -1, true);
            if (q[0] <= 0) continue;
            Planner.Ledger before = run.copy();
            Planner.Result p = g.plan(o, item, q[0], run, spots, used);
            for (Task t : p.tasks) if (t.machine().equals(s.pos) && java.util.stream.Stream.concat(v.tasks.stream(), data().held.values().stream().map(OrderData.Held::task))
                    .noneMatch(x -> x.order() == o.id && x.jobId().equals(t.jobId()))) return o;
            if (p.tasks.isEmpty() && !p.problems.isEmpty()) run.become(before);
        }
        return null;
    }

    /** "Waiting for a free Lathe" with who has it and for how long, or what it stands still on. */
    private String busy(View v, Yards.Look goods, Order o, String waiting) {
        String head = "Waiting for a free ";
        if (!Yards.on() || !waiting.startsWith(head)) return waiting;
        String best = "";
        long bestAt = Long.MAX_VALUE;
        for (Planner.Spot s : v.spots) {
            if (!waiting.startsWith(head + s.type.display) || !goods.here(s.pos) || !ChunkGate.has(v.level, s.pos) || !(v.level.getBlockEntity(s.pos) instanceof ProductionMachineBlockEntity pm)) continue;
            OrderData.Held h = data().held.values().stream().filter(x -> x.task().machine().equals(s.pos)).findFirst().orElse(null);
            Task next = v.tasks.stream().filter(t -> t.machine().equals(s.pos)).findFirst().orElse(null);
            Job j = h == null ? null : Jobs.get(h.task().jobId());
            String own = "your own run of " + HandRuns.run(pm), text;
            long at = Long.MAX_VALUE - 1;
            if (h != null) {
                text = (h.task().order() == o.id ? "another step of this order" : "order #" + h.task().order()) + " uses it";
                if (HandRuns.longStill(pm)) text += " and it stands still: " + HandRuns.why(pm);
                else if (j != null) { at = Math.max(1, (long) Math.ceil(setsLeft(v.level, h) * (double) (pm.totalTicks() > 0 ? pm.totalTicks() : j.ticks()) / 1200)); text += ", about " + at + " min more"; }
            } else if (pm.playersRun(v.operated.containsKey(s.pos))) text = own + (HandRuns.still(pm) ? " is on it and stands still: " + HandRuns.why(pm) + ". Fix that or stop the run" : " uses it. Stop it there if this order goes first");
            else if (pm.offForOrders()) text = "you stopped it. Press Resume on it";
            else if (next != null) { text = (next.order() == o.id ? "another step of this order" : "order #" + next.order()) + " gets it first"; at = Long.MAX_VALUE - 2; }
            else if (pm.running() || pm.inProcess()) text = "it finishes " + HandRuns.run(pm) + " first" + (HandRuns.still(pm) ? ", but stands still: " + HandRuns.why(pm) : "");
            else text = "it is paused or its worker is";
            if (at < bestAt) { bestAt = at; best = waiting + " (at " + s.pos.getX() + " " + s.pos.getZ() + "): " + text; }
        }
        return best.isEmpty() ? waiting : best;
    }

    /** The same for a contract: with its finished parts lying ready it needs no machine, it is only shipped. */
    public String cannotMake(UUID owner, ContractBoard.Contract c) {
        String why = c == null ? "" : cannotMake(owner, c.item);
        return why.isEmpty() || lying(owner, c) >= c.qty - c.delivered ? "" : why;
    }
    private int lying(UUID owner, ContractBoard.Contract c) {
        View v = views.get(owner);
        ServerLevel lv = v != null && v.level != null ? v.level : server.overworld();
        Set<BlockPos> at = new LinkedHashSet<>(containers(owner));
        at.addAll(outputs(owner));
        if (settings(owner).crate != null) at.add(settings(owner).crate);
        if (at.size() < 2) {   // no order looked around yet
            List<BlockPos> hands = new ArrayList<>();
            for (AutomatonEntity r : Triggers.robotsOf(server, owner)) if (r.level() == lv) { hands.add(r.blockPosition()); if (r.posA != null) at.add(r.posA); }
            for (IndustrialNpc n : Triggers.workersOf(server, owner)) if (n.level() == lv) hands.add(n.blockPosition());
            List<ProductionMachineBlockEntity> near = new ArrayList<>();
            String dim = lv.dimension().location().toString();
            ShopRegistry reg = ShopRegistry.get(server);
            for (ShopRegistry.Rec r : List.copyOf(reg.recs.values())) {
                ProductionMachineBlockEntity be = r.dim.equals(dim) && mayUse(owner, r) && hands.stream().anyMatch(h -> h.closerThan(r.pos, RANGE)) ? reg.loaded(server, r) : null;
                if (be != null) near.add(be);
            }
            Store s = store(lv, owner, new View(), near);
            at.addAll(s.boxes());
            if (s.crate() != null) at.add(s.crate());
        }
        int n = 0;
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos p : at) {
            IItemHandler h = ChunkGate.has(lv, p) && seen.add(unit(lv, p)) ? Links.handler(lv, p) : null;
            if (h != null) for (int i = 0; i < h.getSlots(); i++) if (Contracts.matches(h.getStackInSlot(i), c.item, c.minGrade)) n += h.getStackInSlot(i).getCount();
        }
        for (Order o : orders(owner)) if (!o.state.over() && o.contractId != c.id && o.item.equals(c.item)) n -= o.qty;
        return n;
    }

    public String cannotMake(UUID owner, String id) {
        Item item = Prices.item(id);
        if (item == null || !Planner.makeable(item)) return "";
        Set<net.indcomplex.machine.MachineType> can = new LinkedHashSet<>();
        for (net.indcomplex.machine.MachineType t : net.indcomplex.machine.MachineType.values()) if (Planner.jobsFor(item).stream().anyMatch(j -> Jobs.forMachine(t).contains(j) && Sizing.fits(t, j))) can.add(t);
        if (can.isEmpty()) return "";
        for (ShopRegistry.Rec r : ShopRegistry.get(server).recs.values()) {
            String type = r.snap.getString("typeId");
            if ((type.isEmpty() || can.stream().anyMatch(t -> t.id.equals(type))) && mayUse(owner, r)) return "";   // never looked at since an old version: it may be one
        }
        net.indcomplex.machine.MachineType t = java.util.Collections.min(can, Comparator.comparingLong(m -> m.price));
        Item block = Prices.item("indcomplex:" + t.id);
        Where.Offer offer = block == null ? null : Where.offer(server, owner, block);
        return "You have no machine that makes " + Prices.nice(id) + ". Buy the " + t.display + (offer == null ? "" : " (" + offer.seller() + ", " + net.indcomplex.economy.Money.fmt(offer.price()) + ")") + " or drop the order";
    }

    private static final Map<Item, Set<String>> STEPS = new HashMap<>();
    /** Every job that can be a step on the way to this part. */
    static synchronized Set<String> steps(Item item) {
        Set<String> had = STEPS.get(item);
        if (had != null) return had;
        Set<String> out = new HashSet<>();
        Set<Item> seen = new HashSet<>(Set.of(item));
        java.util.ArrayDeque<Item> todo = new java.util.ArrayDeque<>(seen);
        while (!todo.isEmpty()) for (Job j : Planner.jobsFor(todo.poll())) {
            if (!out.add(j.id())) continue;
            out.add(Jobs.INSPECT + Prices.idOf(j.output().get()));
            for (Job.Input in : j.inputs()) for (ItemStack s : in.ingredient().getItems()) if (seen.add(s.getItem())) todo.add(s.getItem());
        }
        STEPS.put(item, out);
        return out;
    }
    /** Has this order, at this place, any step for this machine? */
    boolean concerns(Order o, ProductionMachineBlockEntity pm, Set<String> only) {
        Item item = Prices.item(o.item);
        if (item == null || !(pm.getLevel() instanceof ServerLevel sl) || Yards.strange(sl, o, target(o), pm.getBlockPos())) return false;
        Set<String> steps = steps(item);
        return pm.isLab() || pm.jobs().stream().anyMatch(j -> steps.contains(j.id()) && (only == null || only.contains(j.id())));
    }

    /** A tending robot stands close enough on the same site, so it can work this machine, assigned or not. */
    private static boolean near(ServerLevel lv, Set<BlockPos> robots, BlockPos p) {
        return robots.stream().anyMatch(r -> r.closerThan(p, RANGE) && Sites.same(lv, r, p));
    }

    private static String sentence(String s) { return s.endsWith(".") ? s : s + "."; }

    private String needsCrate(UUID owner) {
        Item crate = Prices.item("indcomplex:ship_crate");
        String buy = crate == null ? "" : Where.buy(server, owner, crate);
        return "Needs a Shipping Crate: " + (buy.isEmpty() ? "" : "buy it " + buy + " or ")
                + "craft it (4 oak planks + 4 iron ingots make 2). Place it within " + RANGE + " blocks of the machines.";
    }

    /** What the player has to do, short lines. Changes nothing about what a robot does. */
    private String words(UUID owner, View v, ServerLevel lv, Order o, Planner.Result plan, Whole w, List<AutomatonEntity> robots, BlockPos supply, BlockPos here,
                         Map<Item, Integer> miss, Map<Item, Integer> lacks, Set<String> faults, String way, Predicate<Item> sold) {
        Planner.Result p = w.p;   // what is left when the parts no machine here makes come whole
        List<String> machines = new ArrayList<>();   // every machine that is missing, with who sells it
        List<String> assign = new ArrayList<>(), bring = new ArrayList<>(), buy = new ArrayList<>(), other = new ArrayList<>();
        Set<Item> skip = new HashSet<>();
        Set<String> skipLines = new HashSet<>(), done = new HashSet<>();
        long tick = server.getTickCount();
        if (tick - v.othersAt >= 600 || v.othersAt > tick) {
            long t0 = System.nanoTime();
            v.others = Where.others(lv, owner, supply != null ? supply : here, v.containers, RANGE);
            v.othersAt = tick;
            IndComplex.LOG.info("order look around: {} containers in {} us", v.others.size(), (System.nanoTime() - t0) / 1000);
        }
        for (Item i : w.parts.keySet()) {
            Planner.NoMachine m = lacks.containsKey(i) ? plan.noMachine.get(i) : null;
            BlockPos own = m == null || robots.isEmpty() ? null : unlinked(lv, owner, m.job(), v.linked, robots);
            if (own != null) assign.add(assignLine(lv, own, robots));
        }
        // the dearest parts first: what hangs under a bought one is not worth saying
        List<Map.Entry<Item, Planner.NoMachine>> none = new ArrayList<>(p.noMachine.entrySet());
        java.util.Collections.reverse(none);
        for (var e : none) {
            Item item = e.getKey();
            Planner.NoMachine m = e.getValue();
            done.add(m.line());
            if (skip.contains(item)) continue;
            BlockPos own = robots.isEmpty() ? null : unlinked(lv, owner, m.job(), v.linked, robots);
            if (own != null) { assign.add(assignLine(lv, own, robots)); continue; }
            String shop = item == Prices.item(o.item) ? "" : Where.buy(server, owner, item);
            if (shop.isEmpty()) { machines.add(machineLine(owner, o, m.job(), m.line())); continue; }
            buy.add(sentence("Buy " + m.n() + " " + Planner.name(item) + " " + shop));
            if (supply != null) buy.add("Put it in the " + Where.block(lv, supply) + " at " + Where.at(supply) + ".");
            for (Item u : m.under()) v.others.stream().filter(b -> b.held().getOrDefault(u, 0) > 0)
                    .max(Comparator.comparingInt(b -> b.held().get(u))).ifPresent(b -> {
                        other.add(b.held().get(u) + " " + Planner.name(u) + " are in the " + b.name() + " at " + Where.at(b.pos()) + ". The robot doesn't use that one.");
                        other.add("Making " + Planner.name(item) + " yourself needs a " + Planner.types(m.job()) + ".");
                    });
            skip.addAll(m.under());
            skipLines.addAll(m.underLines());
        }
        String manager = lacks.isEmpty() ? "" : net.indcomplex.managerbuy.Supplies.stopLine(server, o);
        boolean press = net.indcomplex.managerbuy.PartsNow.on() && !manager.startsWith("Your manager orders") && net.indcomplex.core.Lanes.on("crewfix");   // 042 parts: one button brings it all
        // the button buys nothing while something else stops the order, and only what somebody sells
        boolean buys = press && p.problems.stream().allMatch(s -> insertLevel(s) > 0)
                && (faults.stream().anyMatch(s -> insertLevel(s) > 0) || lacks.keySet().stream().anyMatch(i -> i != Prices.item(o.item) && sold.test(i)));
        for (var e : lacks.entrySet()) {
            Item item = e.getKey();
            int n = e.getValue();
            if (skip.contains(item)) continue;
            if (!press) bring.add("Need " + n + " more " + Planner.name(item) + ".");
            if (!press) bring.add(supply == null ? "Put it in a chest or shelf on your land."
                    : "Put " + n + " " + Planner.name(item) + " in the " + Where.block(lv, supply) + " at " + Where.at(supply) + ".");
            Where.Box box = v.others.stream().filter(b -> b.held().getOrDefault(item, 0) > 0)
                    .max(Comparator.comparingInt(b -> b.held().get(item))).orElse(null);
            if (box != null) bring.add(box.held().get(item) + " are in the " + box.name() + " at " + Where.at(box.pos()) + (robots.isEmpty() ? ". Your workers don't use that one." : ". The robot doesn't use that one."));
            if (!press && (box == null || box.held().get(item) < n)) {
                String shop = Where.buy(server, owner, item);
                if (!shop.isEmpty()) bring.add(sentence("You can buy it " + shop));
            }
        }
        if (press && !lacks.isEmpty()) bring.add(supply == null ? (v.containers.stream().anyMatch(c -> !c.equals(v.crate) && !c.equals(v.dock)) ? (buys ? "Or put" : "Put") + " them in a chest beside the machines." : "You need a chest or shelf on your land for them.") : (buys ? "Or put them in the " : "Put them in the ") + Where.block(lv, supply) + " at " + Where.at(supply) + (buys ? " yourself." : "."));
        for (String s : faults) {
            if (done.contains(s) || skipLines.contains(s)) continue;
            if (!s.equals(Planner.NO_LAB)) { other.add(s + "."); continue; }
            Where.Offer offer = Where.offer(server, owner, Prices.item("indcomplex:" + net.indcomplex.machine.MachineType.QUALITY_LAB.id));
            machines.add(0, offer == null ? s + "." : "You need a " + net.indcomplex.machine.MachineType.QUALITY_LAB.display + " for order #" + o.id + ": " + offer.seller() + " sells it for " + net.indcomplex.economy.Money.fmt(offer.price()) + ".");
        }
        // robotsany: with a manager who buys, "put it in the chest" is noise; without one, say so
        if (manager.startsWith("Your manager orders")) {
            bring.clear(); buy.clear();
            String due = net.indcomplex.managerbuy.Supplies.deliveryLine(server, o, miss, java.util.List.of());
            if (!due.isEmpty()) manager = due;
        }
        List<String> out = new ArrayList<>();
        boolean crewfix = net.indcomplex.core.Lanes.on("crewfix");
        if (!way.isEmpty() && !manager.startsWith("Waiting")) out.add(way);
        if (crewfix && (lacks.size() > 1 || press && lacks.keySet().stream().anyMatch(i -> !skip.contains(i)))) out.add("Missing: " + lacks.entrySet().stream().filter(e -> !skip.contains(e.getKey()))
                .map(e -> e.getValue() + " " + Planner.name(e.getKey())).collect(java.util.stream.Collectors.joining(", ")) + ".");
        if (buys) out.add("Press Buy missing parts at this order to buy them.");
        String cheaper = buys ? cheaper(owner, lv, v, lacks) : "";
        if (!cheaper.isEmpty()) out.add(cheaper);
        if (!manager.isEmpty() && !(press && manager.startsWith("No manager"))) out.add(manager);
        for (List<String> l : List.of(machines, assign, buy, bring, other)) for (String s : l) if (!out.contains(s)) out.add(s);
        if (out.isEmpty()) return p.note();
        int keep = Math.max(8, machines.size() + 6) + (crewfix ? 1 : 0);   // the machine list is never cut
        return String.join(" ", out.subList(0, Math.min(keep, out.size()))) + (out.size() > keep ? " And more after that." : "");
    }

    /** 0421: the dearest part that has to be imported although one machine (or one worker at it) would make it for less, "" = none. */
    private String cheaper(UUID owner, ServerLevel lv, View v, Map<Item, Integer> lacks) {
        String best = "";
        long most = 0;
        for (var e : lacks.entrySet()) {
            long cost = net.indcomplex.managerbuy.Supplies.importCost(server, owner, e.getKey(), e.getValue());
            if (cost <= most) continue;
            String who = null;
            long price = Long.MAX_VALUE;
            for (Job j : Planner.jobsFor(e.getKey())) {
                if (Jobs.SITE.contains(j.id()) && !net.indcomplex.chips.FabSite.on() || v.spots.stream().anyMatch(s -> s.deny.containsKey(j.id()))
                        || !net.indcomplex.managerbuy.Supplies.cheaper(server, owner, j, e.getValue(), cost)) continue;
                for (net.indcomplex.machine.MachineType t : net.indcomplex.machine.MachineType.values()) {
                    if (!Jobs.forMachine(t).contains(j)) continue;
                    if (stands(lv, owner, t)) { who = "Somebody working at the " + t.display; price = 0; continue; }
                    Where.Offer f = Where.offer(server, owner, Prices.item("indcomplex:" + t.id));
                    if (f != null && f.price() < price) { price = f.price(); who = ("AEIOU".indexOf(t.display.charAt(0)) >= 0 ? "An " : "A ") + t.display; }
                }
            }
            if (who != null) { most = cost; best = who + " would make the " + Planner.name(e.getKey()) + " cheaper than the import."; }
        }
        return best;
    }

    private boolean stands(ServerLevel lv, UUID owner, net.indcomplex.machine.MachineType t) {
        String dim = lv.dimension().location().toString();
        ShopRegistry reg = ShopRegistry.get(server);
        return reg.recs.values().stream().anyMatch(r -> r.dim.equals(dim) && mayUse(owner, r) && reg.loaded(server, r) instanceof ProductionMachineBlockEntity be && be.machineType() == t);
    }

    private String machineLine(UUID owner, Order o, Job job, String plain) {
        String best = null;
        long price = Long.MAX_VALUE;
        for (net.indcomplex.machine.MachineType t : net.indcomplex.machine.MachineType.values()) {
            if (!Jobs.forMachine(t).contains(job)) continue;
            Item item = Prices.item("indcomplex:" + t.id);
            if (item == null) continue;
            Where.Offer offer = Where.offer(server, owner, item);
            if (offer != null && offer.price() < price) { price = offer.price(); best = "You need a " + t.display + " for order #" + o.id + ": " + offer.seller() + " sells it for " + net.indcomplex.economy.Money.fmt(price) + "."; }
        }
        return best != null ? best : plain + ".";
    }

    private BlockPos unlinked(ServerLevel lv, UUID owner, Job job, Set<BlockPos> linked, List<AutomatonEntity> robots) {
        ShopRegistry reg = ShopRegistry.get(server);
        String dim = lv.dimension().location().toString();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (ShopRegistry.Rec r : reg.recs.values()) {
            if (!r.dim.equals(dim) || linked.contains(r.pos) || !mayUse(owner, r)) continue;
            double d = robots.stream().mapToDouble(x -> x.blockPosition().distSqr(r.pos)).min().orElse(Double.MAX_VALUE);
            if (d > (double) RANGE * RANGE || d >= bd) continue;
            ProductionMachineBlockEntity be = reg.loaded(server, r);
            if (be == null || !Sizing.fits(be.machineType(), job) || !(be.jobs().contains(job) || be.isLab() && job.id().startsWith(net.indcomplex.machine.Jobs.INSPECT))) continue;
            best = r.pos; bd = d;
        }
        return best;
    }

    String assignLine(ServerLevel lv, BlockPos m, List<AutomatonEntity> robots) {
        String is = "Your " + ((ProductionMachineBlockEntity) lv.getBlockEntity(m)).machineType().display + " at " + Where.at(m) + " isn't assigned to your robot. ";
        AutomatonEntity r = robots.stream().min(Comparator.comparingDouble(x -> x.blockPosition().distSqr(m))).orElse(robots.get(0));
        BlockPos at = r.blockPosition();
        if (net.indcomplex.shop.Crew.on()) {
            if (robots.stream().anyMatch(x -> x.isAuto() && x.covers(m))) return is + "It is in reach: the robot cannot use it right now.";
            if (robots.stream().anyMatch(x -> x.blockPosition().closerThan(m, RANGE))) return is + "Switch a robot to Auto, or add it with +/- machine (Shop floor > Crew).";
            return is + "It is more than " + RANGE + " blocks from every robot: move a robot next to it and switch it to Auto there.";
        }
        if (Math.abs(m.getX() - at.getX()) <= 14 && Math.abs(m.getZ() - at.getZ()) <= 14 && Math.abs(m.getY() - at.getY()) <= 5)
            return is + "Press Auto-assign on the robot.";
        boolean full = r.maxMachines() > 1 && r.machines.size() >= r.maxMachines();
        return is + "Click the robot with the Task Tablet, " + (full ? "press Clear, set its chests again, " : "") + "then click the machine.";
    }

    /** What open orders have to have made, the ordered part first, then what goes into it. */
    public List<Item> wanted(UUID owner) {
        List<Item> out = new ArrayList<>();
        for (Order o : data().orders.values()) {
            Item i = Prices.item(o.item);
            if (o.owner.equals(owner) && !o.state.over() && o.state != Order.State.SHIPPING && !o.paused && i != null && !out.contains(i)) out.add(i);
        }
        for (int k = 0; k < out.size() && out.size() < 64; k++) {
            Item made = out.get(k);
            for (Job j : Planner.jobsFor(made)) for (var in : j.inputs()) for (ItemStack s : in.ingredient().getItems())
                if (Planner.makeable(s.getItem()) && !out.contains(s.getItem())) out.add(s.getItem());
        }
        return out;
    }

    /** An order nothing can ship is marked before anything is planned or carried for it; the others go on. */
    /** What one open order still lacks over all its steps. insert = level of a cutting insert to bring (0 = none; one brought serves every order that names it); blockers = why it cannot be made; idle = the machine nobody works at. */
    public record Lack(int order, Map<Item, Integer> missing, int insert, List<String> blockers, BlockPos chest, String idle) {}
    /** chest = the supply container material belongs in (null = none). */
    /** left = the material no open order takes, also what is on the way. */
    public record Shortage(List<Lack> orders, ServerLevel level, BlockPos chest, Map<Item, Integer> left) {}

    public boolean crewStarting(UUID owner) { return Triggers.workersOf(server, owner).stream().anyMatch(n -> net.indcomplex.chips.FabCrew.station(n) && n.machinePos() == null && !n.fabSeen); }

    /** The level of cutting insert this problem asks for, 0 = it is another problem. */
    public static int insertLevel(String s) {
        return s.startsWith("Needs a ") && s.endsWith("insert in a supply chest") ? s.contains("carbide") ? 1 : s.contains("ceramic") ? 2 : 3 : 0;
    }

    /** A plan in which the parts no machine here makes come whole, as far as somebody sells them. */
    record Whole(Map<Item, Integer> parts, Planner.Ledger trial, Planner.Result p) {
        /** All that has to be brought. */
        Map<Item, Integer> missing() {
            Map<Item, Integer> all = new LinkedHashMap<>(p.missing);
            parts.forEach((i, n) -> all.merge(i, n, Integer::sum));
            return all;
        }
    }

    static Whole whole(int order, Item item, int n, int minGrade, Planner.Ledger run, List<Planner.Spot> spots, Set<BlockPos> used, Predicate<Item> sold) {
        Map<Item, Integer> parts = new LinkedHashMap<>();
        Planner.Ledger trial = null;
        Planner.Result p = null;
        for (int pass = 0; pass < 16; pass++) {
            trial = run.copy();
            for (var x : parts.entrySet()) trial.stock.merge(x.getKey(), x.getValue(), Integer::sum);
            p = Planner.plan(order, item, n, minGrade, trial, spots, new HashSet<>(used));
            Item one = null;
            for (var x : p.noMachine.entrySet()) if (x.getKey() != item && sold.test(x.getKey())) one = x.getKey();   // the last one: the parts inside it are not needed then
            if (one == null) break;
            parts.merge(one, p.noMachine.get(one).n(), Integer::sum);
        }
        for (var x : parts.entrySet()) {   // bought before the part it goes into was
            int over = Math.min(x.getValue(), trial.stock.getOrDefault(x.getKey(), 0));
            if (over > 0) { x.setValue(x.getValue() - over); Planner.Ledger.take(trial.stock, x.getKey(), over); }
        }
        parts.values().removeIf(k -> k <= 0);
        return new Whole(parts, trial, p);
    }

    /**
     * Read only, for the manager's buying: a fresh look, then the robots' own planner over every open order in the robots' turn,
     * counting what is on the way. sold = a shop sells it: a part with no machine for it is then brought whole. null = the robots,
     * machines or chests cannot be seen now, so nothing may be bought on a guess.
     */
    public Shortage shortage(UUID owner, Map<Item, Integer> onTheWay, Predicate<Item> sold) {
        return shortage(owner, onTheWay, sold, o -> true);
    }

    public Shortage shortage(UUID owner, Map<Item, Integer> onTheWay, Predicate<Item> sold, Predicate<Order> buyable) {
        List<Order> list = new ArrayList<>();
        for (Order o : data().orders.values()) if (o.owner.equals(owner) && !o.state.over()) list.add(o);
        if (list.isEmpty()) return null;
        list.sort(Comparator.comparingLong((Order o) -> o.deadline <= 0 ? Long.MAX_VALUE : o.deadline).thenComparingInt(o -> o.id));
        View old = views.get(owner);
        if (old != null) old.print = "";
        look(owner, list);
        View v = views.get(owner);
        if (v == null || v.level == null || v.base == null || v.need.isEmpty() || v.fabUnread || v.unread && v.unreadYards.isEmpty()) return null;
        Set<Integer> unreadYards = new HashSet<>(v.unreadYards);
        boolean anyUnread = v.unread;
        List<BlockPos> chests = new ArrayList<>();   // where supplies may be put down, the first is the usual one
        for (AutomatonEntity r : Triggers.robotsOf(server, owner)) {
            if (r.level() != v.level) continue;
            if (r.posA != null && !ChunkGate.has(v.level, r.posA)) { anyUnread = true; unreadYards.add(Share.yard(v.level, owner, r.posA)); continue; }
            if (r.posA != null && Links.handler(v.level, r.posA) != null && Sites.mayUse(v.level, owner, r.posA) && !unit(v.level, r.posA).equals(v.crate)) chests.add(unit(v.level, r.posA));   // robotsany: supplies keep out of the crate
        }
        if (v.crate != null && !ChunkGate.has(v.level, v.crate)) { anyUnread = true; unreadYards.add(Share.yard(v.level, owner, v.crate)); }
        for (BlockPos p : v.containers) if (!p.equals(v.crate) && !p.equals(v.dock) && ChunkGate.has(v.level, p) && Sites.mayUse(v.level, owner, p)) chests.add(p);
        // crateroom: goods go out through a crate or a dock and robots take no material from them: nothing is bought into one
        if (net.indcomplex.core.Lanes.on("crateroom")) chests.removeIf(c -> v.level.getBlockEntity(c) instanceof ShipCrateBE || v.level.getBlockEntity(c) instanceof ExportDockBE);
        // crateroom: with the crate gone from the list, never fall to a furnace, a drone pad or a mine desk while there is a chest
        if (net.indcomplex.core.Lanes.on("crateroom")) chests.sort(Comparator.comparing(c -> !keepsSupplies(v.level.getBlockEntity(c))));
        BlockPos chest = chests.isEmpty() ? null : chests.get(0);

        Planner.Ledger run = v.base.copy();
        Map<Item, Integer> wayStock = new HashMap<>();
        int[] wayInserts = new int[4];
        onTheWay.forEach((i, n) -> {
            if (n <= 0) return;
            if (i instanceof MachineItems.InsertItem ins) wayInserts[Math.max(0, Math.min(3, ins.level))] += n;
            else wayStock.merge(i, n, Integer::sum);
        });
        Set<BlockPos> used = new HashSet<>();
        Yards.Look goods = goods(owner, v, v.spots, true);   // 043 crew: each order with what lies at its own place
        List<Lack> out = new ArrayList<>();
        boolean crateRoom = net.indcomplex.core.Lanes.on("crateroom");
        for (var e : v.need.entrySet()) {
            Order o = order(e.getKey());
            Item item = o == null || o.state.over() ? null : Prices.item(o.item);
            if (item == null) continue;
            int[] q = e.getValue();
            BlockPos oTarget = target(o);
            goods.begin(o, item, oTarget, v.spots);
            if (anyUnread) {
                BlockPos ref = goods.homePos() != null ? goods.homePos() : oTarget;
                int oy = ref != null ? Share.yard(v.level, owner, ref) : -1;
                if (unreadYards.contains(oy) || oy < 0 && !unreadYards.isEmpty()) continue;
            }
            Planner.Ledger.take(run.stock, item, q[1]); goods.take(item, q[1], o.minGrade, false);
            Planner.Ledger.take(run.coming, item, q[2]); goods.take(item, q[2], -1, true);
            if (q[0] <= 0) continue;
            if (o.contractId >= 0 && !cannotMake(owner, o.item).isEmpty()) continue;   // 043 crew: parts do not help it, and it is no trouble of the plant that buys
            Yards.Local own = goods.local(run, v.spots);
            if (anyUnread && own.near().stream().anyMatch(s -> s.onHome && unreadYards.contains(Share.yard(v.level, owner, s.pos)))) continue;
            boolean eligible = buyable == null || buyable.test(o);
            Planner.Ledger planIn = own.start().copy();
            if (eligible) {
                wayStock.forEach((i, n) -> { if (n > 0) planIn.stock.merge(i, n, Integer::sum); });
                for (int l = 0; l < 4; l++) planIn.inserts[l] += wayInserts[l];
            }
            Whole w = whole(o.id, item, q[0], o.minGrade, planIn, own.near(), used, sold);
            Planner.Ledger trial = w.trial;
            Planner.Result p = w.p;
            int insert = 0;
            List<String> blockers = new ArrayList<>();
            for (String s : p.problems) {
                if (insertLevel(s) > 0) insert = Math.max(insert, insertLevel(s));
                else blockers.add(s);
            }
            if (o.note.startsWith("Parts keep coming out")) blockers.add(o.note);
            Map<Item, Integer> missing = w.missing();
            if (blockers.isEmpty()) {   // an order nothing can go on with holds no stock back from the ones after it
                if (eligible) {
                    for (var we : wayStock.entrySet()) {
                        int wAmt = we.getValue();
                        if (wAmt <= 0) continue;
                        int aAmt = trial.stock.getOrDefault(we.getKey(), 0);
                        int wLeft = Math.min(wAmt, aAmt);
                        int rLeft = Math.max(0, aAmt - wAmt);
                        we.setValue(wLeft);
                        if (rLeft > 0) trial.stock.put(we.getKey(), rLeft);
                        else trial.stock.remove(we.getKey());
                    }
                }
                goods.settle(own, trial, run);   // a plan uses up no inserts, so theirs stay as they are
            }
            // Pick a supply chest in the yard of the machine that actually makes/consumes the missing input (deepest step first, not strictly o.item's yard)
            List<Planner.Spot> can = List.of();
            if (!missing.isEmpty()) {
                Set<Item> missItems = missing.keySet();
                for (Item made : p.makes.keySet()) {
                    Set<String> stepJobs = new HashSet<>();
                    for (Job j : Planner.jobsFor(made)) {
                        for (Job.Input in : j.inputs()) {
                            for (ItemStack st : in.ingredient().getItems()) {
                                if (missItems.contains(st.getItem())) { stepJobs.add(j.id()); break; }
                            }
                        }
                    }
                    if (!stepJobs.isEmpty()) {
                        List<Planner.Spot> hit = own.near().stream().filter(s -> stepJobs.stream().anyMatch(s.jobs::contains)).toList();
                        if (!hit.isEmpty()) { can = hit; break; }
                    }
                }
            } else if (insert > 0) {
                for (Item made : p.makes.keySet()) {
                    Set<String> stepJobs = new HashSet<>();
                    for (Job j : Planner.jobsFor(made)) if (j.insertLevel() >= insert) stepJobs.add(j.id());
                    if (!stepJobs.isEmpty()) {
                        List<Planner.Spot> hit = own.near().stream().filter(s -> stepJobs.stream().anyMatch(s.jobs::contains)).toList();
                        if (!hit.isEmpty()) { can = hit; break; }
                    }
                }
            }
            if (can.isEmpty()) can = own.near().stream().filter(s -> Planner.jobsFor(item).stream().anyMatch(j -> s.jobs.contains(j.id()))).toList();
            List<Planner.Spot> targetSpots = can;
            Comparator<BlockPos> bestChest = (crateRoom ? Comparator.comparing((BlockPos c) -> !keepsSupplies(v.level.getBlockEntity(c))) : Comparator.<BlockPos>comparingInt(c -> 0))
                    .thenComparingDouble(c -> targetSpots.stream().mapToDouble(s -> s.pos.distSqr(c)).min().orElse(Double.MAX_VALUE));
            BlockPos near = targetSpots.isEmpty() ? chest : chests.stream().filter(c -> targetSpots.stream().anyMatch(s -> Sites.same(v.level, s.pos, c))).min(bestChest)
                    .orElseGet(() -> chests.stream().filter(c -> targetSpots.stream().anyMatch(s -> Share.walk(v.level, owner, s.pos, c))).min(bestChest)
                            .orElseGet(() -> chests.stream().filter(c -> targetSpots.stream().anyMatch(s -> net.indcomplex.chips.FabCrew.together(server, owner, s.pos, c))).min(bestChest).orElse(null)));   // a factory over two plots of land: its crew carries over both
            String far = "No free robot near the ";
            out.add(new Lack(o.id, missing, insert, blockers, near, p.waiting.startsWith(far) ? p.waiting.substring(far.length()) : ""));
        }
        if (anyUnread && out.isEmpty()) return null;
        wayStock.forEach((i, n) -> { if (n > 0) run.stock.merge(i, n, Integer::sum); });
        return new Shortage(out, v.level, chest, run.stock);
    }

    private static String noPower(ServerLevel lv, OrderData d, int orderId) {
        for (OrderData.Held h : d.held.values()) {
            if (h.task().order() != orderId) continue;
            BlockPos mp = h.task().machine();
            if (ChunkGate.has(lv, mp) && lv.getBlockEntity(mp) instanceof ProductionMachineBlockEntity be
                    && (be.status() == ProductionMachineBlockEntity.Status.NO_POWER
                    || net.indcomplex.chips.Chips.held(lv, mp, be.machineType()) == ProductionMachineBlockEntity.Status.NO_POWER))
                return " (No power at the " + be.machineType().display + ")";
        }
        return "";
    }

    private void reach(ServerLevel lv, List<Order> list) {
        long tick = server.getTickCount();
        for (Order o : list) {
            if (o.kind != Order.BID && o.kind != Order.QUICK || o.paused || tick < o.reachAt) continue;
            BlockPos to = target(o);
            if (to == null || !ChunkGate.has(lv, to) || !(lv.getBlockEntity(to) instanceof ShipCrateBE crate)) continue;
            String why = AutoShip.noWay(server, o, crate);
            if (why == null) continue;   // the owner is away
            o.reachAt = tick + 100;
            if (why.equals(o.noWay)) continue;
            if (why.isEmpty()) { o.shipProblem = ""; o.shipWait = 0; }
            o.noWay = why;
            if (!why.isEmpty()) release(o.id);
        }
    }

    /** A hired operator stands at this machine but does not work on orders (paused): leave it alone. */
    private static boolean attended(ServerLevel lv, BlockPos p) { return Triggers.attended(lv, p); }

    /**
     * Every container on the same owned claim as an order machine, whatever the distance, and containers on the owner's other
     * claims within RANGE. Never another player's claim. Loaded chunks only.
     */
    private Store store(ServerLevel lv, UUID owner, View v, List<ProductionMachineBlockEntity> machines) {
        Set<BlockPos> at = new HashSet<>();
        for (ProductionMachineBlockEntity be : machines) at.add(be.getBlockPos());
        long now = server.getTickCount();
        Store s = v.store;
        if (s != null && now - s.at() < 200 && now >= s.at() && s.machines().equals(at)) return s;
        Set<BlockPos> boxes = new LinkedHashSet<>();
        List<BlockPos> crates = new ArrayList<>();
        BlockPos crate = null, dock = null;
        List<BlockPos> old = new ArrayList<>();
        if (lv.dimension() == net.minecraft.world.level.Level.OVERWORLD && net.indcomplex.core.Lanes.on("robots")) {
            PropertyData land = PropertyData.get(lv);
            Set<Claim> same = new LinkedHashSet<>();
            Set<Long> chunks = new LinkedHashSet<>();
            // Pass 1: machine-local RANGE chunks FIRST so machine-local boxes always take priority
            for (BlockPos m : at) {
                Claim c = land.claimAt(m.getX(), m.getZ());
                if (c != null && c.owner != null && c.isMember(owner)) same.add(c);
                for (int cx = (m.getX() - RANGE) >> 4; cx <= (m.getX() + RANGE) >> 4; cx++)
                    for (int cz = (m.getZ() - RANGE) >> 4; cz <= (m.getZ() + RANGE) >> 4; cz++) chunks.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
            }
            // Pass 2: remaining chunks of the same claims, then Share.more claims
            for (Claim c : same)
                for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) chunks.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
            Map<Claim, Boolean> more = Share.more(lv, owner, same);
            for (Claim c : more.keySet()) for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) chunks.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
            for (long ch : chunks) {
                int cx = net.minecraft.world.level.ChunkPos.getX(ch), cz = net.minecraft.world.level.ChunkPos.getZ(ch);
                if (!ChunkGate.hasChunk(lv, cx, cz)) continue;
                for (BlockEntity be : List.copyOf(lv.getChunk(cx, cz).getBlockEntities().values())) {
                    boolean box = storage(be);
                    if (!box && !(be instanceof ExportDockBE)) continue;
                    BlockPos p = be.getBlockPos().immutable();
                    Claim c = land.claimAt(p.getX(), p.getZ());
                    boolean near = at.stream().anyMatch(m -> m.closerThan(p, RANGE));
                    if (c == null || c.owner == null) { if (!near) continue; }   // free land: within reach of a machine
                    else if (!c.isMember(owner) || !same.contains(c) && !near && (!more.containsKey(c) || more.get(c) && !(be instanceof net.indcomplex.storage.StorageBE || be instanceof net.indcomplex.automation.PartBinBE))) continue;
                    if (box && !(be instanceof ShipCrateBE) && !Sites.mayUse(lv, owner, p)) {
                        if (Sites.old(lv, owner, p)) {
                            if (builtBy(lv, owner, p)) Sites.put(lv, p, owner);
                            else { old.add(p); continue; }
                        } else continue;
                    }
                    if (be instanceof ShipCrateBE sc) { if (mayUseCrate(lv, owner, sc)) { crates.add(p); if (crate == null) crate = p; } }
                    else if (be instanceof ExportDockBE x) { if (dock == null && mayUseDock(lv, owner, x)) dock = p; }
                    else if (boxes.size() < 2000 && net.indcomplex.storage.StorageBlock.floorCell(lv, p).equals(p)) boxes.add(p);
                }
            }
        }
        v.store = new Store(now, at, boxes, crate, crates, dock, old);
        return v.store;
    }

    public void forgetStores() { views.values().forEach(v -> v.store = null); stale(); }
    public int unusedContainersNear(ServerLevel lv, UUID owner, BlockPos from) {
        return Where.others(lv, owner, from, new HashSet<>(containers(owner)), RANGE).size();
    }

    private final Map<UUID, Object> toldOld = new HashMap<>();   // one chat line per login

    /** "" or the sentence about containers nobody is on record for. */
    public String oldText(UUID owner) {
        View v = views.get(owner);
        return v == null || v.store == null || v.store.old().isEmpty() ? "" : ignoring(v.store.old().get(0));
    }

    static String ignoring(BlockPos p) {
        return "Ignoring the chest at " + p.getX() + " " + p.getY() + " " + p.getZ()
                + ": it's from before the update. If it's yours, look at it and type /robots mine (or /robots mine all for every old chest here).";
    }

    /** True when this container sits inside a building that the Construction Crew built for this owner (or their co-op company). */
    private static boolean builtBy(ServerLevel lv, UUID owner, BlockPos p) {
        for (var s : net.indcomplex.construct.ConstructData.get(lv).sites.values())
            if ((owner.equals(s.owner) || Business.canUse(owner, s.owner)) && !s.wall && p.getX() >= s.x0b && p.getX() <= s.x1b && p.getZ() >= s.z0b && p.getZ() <= s.z1b) return true;
        return false;
    }

    /** True when the owner has a hired manager or any hired worker who can clear a full shipping crate. */
    private boolean hasStaff(UUID owner) {
        var md = net.indcomplex.manage.ManageData.get(server);
        var pa = md.accounts.get("p:" + owner);
        if (pa != null && !pa.staff.isEmpty()) return true;
        for (var b : net.indcomplex.business.BizData.get(server).biz.values()) {
            if (b.role(owner) < 0) continue;
            var ba = md.accounts.get("b:" + b.id);
            if (ba != null && !ba.staff.isEmpty()) return true;
        }
        for (IndustrialNpc n : Triggers.hired(server)) if (n.owner() != null && Business.canUse(owner, n.owner())) return true;
        return false;
    }

    /** True when this container has at least one empty slot. */
    private static boolean hasFreeSlot(ServerLevel lv, BlockPos pos) {
        IItemHandler h = Links.handler(lv, pos);
        if (h == null) return false;
        for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).isEmpty()) return true;
        return false;
    }

    /** Picks the nearest usable shipping crate that has room (preferring same site/claim and crates with room for `item`). */
    private static BlockPos pickCrateWithRoom(ServerLevel lv, BlockPos ref, List<BlockPos> crates, Item item) {
        if (crates == null || crates.isEmpty()) return null;
        Claim refClaim = ref == null ? null : PropertyData.get(lv).claimAt(ref.getX(), ref.getZ());
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos c : crates) {
            if (c.equals(ref) || !ChunkGate.has(lv, c) || !(lv.getBlockEntity(c) instanceof ShipCrateBE)) continue;
            IItemHandler h = Links.handler(lv, c);
            if (h == null) continue;
            boolean ok = item != null ? AutomatonEntity.fits(h, new ItemStack(item)) > 0 : hasFreeSlot(lv, c);
            if (!ok) continue;
            double dist = ref == null ? 0 : c.distSqr(ref);
            Claim cc = PropertyData.get(lv).claimAt(c.getX(), c.getZ());
            boolean sameSite = refClaim != null && refClaim == cc;
            double score = (sameSite ? 0 : 1e9) + dist;
            if (score < bestScore) { bestScore = score; best = c; }
        }
        return best;
    }

    /** True when this container currently holds any stack of item. */
    private static boolean holdsItem(IItemHandler h, Item item) {
        for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).is(item)) return true;
        return false;
    }

    /** True when crate already holds items for any active (non-paused, non-over) order. */
    private static boolean crateHoldsActiveOrder(ServerLevel lv, BlockPos pos, List<Order> orders) {
        IItemHandler h = Links.handler(lv, pos);
        if (h == null) return false;
        for (Order o : orders) {
            if (o.paused || o.state.over()) continue;
            Item it = Prices.item(o.item);
            if (it != null && holdsItem(h, it)) return true;
        }
        return false;
    }

    /** Proactively clears unneeded/leftover stacks out of a shipping crate once it reaches 22/27 slots so backups never start. */
    private static boolean tidyCrateIfCrowded(ServerLevel lv, UUID owner, BlockPos cratePos, List<Order> orders, Set<BlockPos> knownBoxes) {
        IItemHandler ch = Links.handler(lv, cratePos);
        if (ch == null) return false;
        int used = 0;
        for (int i = 0; i < ch.getSlots(); i++) if (!ch.getStackInSlot(i).isEmpty()) used++;
        return used >= Math.max(1, ch.getSlots() - 5) && clearCrateSpace(lv, owner, cratePos, null, orders, knownBoxes);
    }

    /**
     * When a shipping crate is full and facility staff/manager/robots exist, move unneeded, leftover, or lower-priority
     * stacks out of the shipping crate into nearby storage chests/racks so orders never deadlock on a full crate.
     */
    public static boolean clearCrateSpace(ServerLevel lv, UUID owner, BlockPos cratePos, Item wantItem, List<Order> orders, Set<BlockPos> knownBoxes) {
        BlockEntity cbe = ChunkGate.has(lv, cratePos) ? lv.getBlockEntity(cratePos) : null;
        if (!(cbe instanceof ShipCrateBE)) return false;
        IItemHandler ch = Links.handler(lv, cratePos);
        if (ch == null) return false;
        // Collect all usable nearby storage chests/racks (knownBoxes + any owner storage within 48 blocks or same claim)
        Set<BlockPos> destPos = new LinkedHashSet<>();
        for (BlockPos b : knownBoxes) if (!b.equals(cratePos) && ChunkGate.has(lv, b) && keepsSupplies(lv.getBlockEntity(b)) && Sites.mayUse(lv, owner, b)) destPos.add(b);
        Claim crateClaim = PropertyData.get(lv).claimAt(cratePos.getX(), cratePos.getZ());
        int cx0 = (cratePos.getX() - 48) >> 4, cx1 = (cratePos.getX() + 48) >> 4, cz0 = (cratePos.getZ() - 48) >> 4, cz1 = (cratePos.getZ() + 48) >> 4;
        if (crateClaim != null && crateClaim.isMember(owner)) {
            cx0 = Math.min(cx0, crateClaim.x0 >> 4); cx1 = Math.max(cx1, crateClaim.x1 >> 4);
            cz0 = Math.min(cz0, crateClaim.z0 >> 4); cz1 = Math.max(cz1, crateClaim.z1 >> 4);
        }
        for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
            if (!ChunkGate.hasChunk(lv, cx, cz)) continue;
            for (BlockEntity be : lv.getChunk(cx, cz).getBlockEntities().values()) {
                BlockPos bp = be.getBlockPos();
                if (bp.equals(cratePos) || !keepsSupplies(be) || !Sites.mayUse(lv, owner, bp)) continue;
                if (crateClaim != null && crateClaim.contains(bp.getX(), bp.getZ()) || bp.closerThan(cratePos, 48))
                    destPos.add(net.indcomplex.storage.StorageBlock.floorCell(lv, bp).immutable());
            }
        }
        if (destPos.isEmpty()) return false;
        List<IItemHandler> dests = destPos.stream()
                .sorted(Comparator.comparingDouble(b -> b.distSqr(cratePos)))
                .map(b -> Links.handler(lv, b))
                .filter(Objects::nonNull)
                .toList();
        if (dests.isEmpty()) return false;
        // Reserve all items belonging to active (non-paused) orders so finished goods stay in the shipping crate
        Set<Item> reserved = new HashSet<>();
        if (wantItem != null) reserved.add(wantItem);
        for (Order ao : orders) {
            if (ao.paused || ao.state.over()) continue;
            Item it = Prices.item(ao.item);
            if (it != null) reserved.add(it);
        }
        boolean movedAny = false;
        // Move only bought/supply materials NOT belonging to active orders and NOT custom-named player treasures
        for (int i = 0; i < ch.getSlots(); i++) {
            ItemStack st = ch.getStackInSlot(i);
            if (st.isEmpty() || st.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) continue;
            if (reserved.contains(st.getItem())) continue;
            if (!net.indcomplex.managerbuy.Supplies.allowed(st.getItem()) || !net.indcomplex.managerbuy.Supplies.input(st.getItem())) continue;
            ItemStack sim = ch.extractItem(i, st.getCount(), true);
            if (sim.isEmpty()) continue;
            ItemStack rem = sim.copy();
            for (IItemHandler d : dests) {
                rem = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(d, rem, false);
                if (rem.isEmpty()) break;
            }
            int moved = sim.getCount() - rem.getCount();
            if (moved > 0) {
                ch.extractItem(i, moved, false);
                movedAny = true;
            }
        }
        // Pass 2: if wantItem still has no room, move non-active finished goods (not reserved, not promised, not custom-named, not kept) to storage
        if (wantItem != null && AutomatonEntity.fits(ch, new ItemStack(wantItem)) <= 0) {
            Set<String> promised = net.indcomplex.managerbuy.Supplies.promised(lv.getServer());
            OrderData od = OrderData.get(lv.getServer());
            for (int i = 0; i < ch.getSlots(); i++) {
                if (AutomatonEntity.fits(ch, new ItemStack(wantItem)) > 0) break;
                ItemStack st = ch.getStackInSlot(i);
                if (st.isEmpty() || st.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) continue;
                if (reserved.contains(st.getItem())) continue;
                String itemId = Prices.idOf(st.getItem());
                if (promised.contains(itemId)) continue;
                if (od.kept.getOrDefault(keptKey(lv, cratePos, st.getItem()), 0) > 0) continue;
                boolean eligible = Jobs.producing(st.getItem()).isPresent()
                        || (itemId.startsWith("indcomplex:") && !st.is(net.minecraft.world.item.Items.DIRT));
                if (!eligible) continue;
                ItemStack sim = ch.extractItem(i, st.getCount(), true);
                if (sim.isEmpty()) continue;
                ItemStack rem = sim.copy();
                for (IItemHandler d : dests) {
                    rem = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(d, rem, false);
                    if (rem.isEmpty()) break;
                }
                int moved = sim.getCount() - rem.getCount();
                if (moved > 0) {
                    ch.extractItem(i, moved, false);
                    movedAny = true;
                }
            }
        }
        if (movedAny) cbe.setChanged();
        return movedAny;
    }

    /** True when owner may use this Shipping Crate (owned/shared directly, or unowned on a claim owner belongs to). */
    private static boolean mayUseCrate(ServerLevel lv, UUID owner, ShipCrateBE sc) {
        if (sc == null) return false;
        if (sc.owner != null) return Business.canUse(owner, sc.owner);
        Claim c = PropertyData.get(lv).claimAt(sc.getBlockPos().getX(), sc.getBlockPos().getZ());
        return c != null && c.owner != null && (c.isMember(owner) || Business.canUse(owner, c.owner));
    }

    /** True when owner may use this Export Dock (placed by owner/co-op partner, or on a claim owner belongs to). */
    private static boolean mayUseDock(ServerLevel lv, UUID owner, ExportDockBE x) {
        if (x == null) return false;
        if (x.placer() != null) return Business.canUse(owner, x.placer());
        Claim c = PropertyData.get(lv).claimAt(x.getBlockPos().getX(), x.getBlockPos().getZ());
        return c != null && c.owner != null && (c.isMember(owner) || Business.canUse(owner, c.owner));
    }

    /** Chests, barrels, shelving, crates: not furnaces, hoppers, droppers or anything that works by itself. */
    static boolean storage(BlockEntity be) {
        if (be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity rc && rc.getLootTable() != null) return false;
        return be instanceof BaseContainerBlockEntity && !(be instanceof AbstractFurnaceBlockEntity || be instanceof HopperBlockEntity
                || be instanceof BrewingStandBlockEntity || be instanceof DispenserBlockEntity);
    }

    /** crateroom: storage that only stores. A drone pad and a mine desk are storage too, but filling them stops their own work. */
    public static boolean keepsSupplies(BlockEntity be) {
        return storage(be) && !(be instanceof ShipCrateBE || be instanceof net.indcomplex.automation.DronePadBE || be instanceof net.indcomplex.mining.MineDeskBE);
    }

    /** Nearest matching block entity within range, loaded chunks only. */
    private static <T extends BlockEntity> BlockPos near(ServerLevel lv, BlockPos from, Class<T> type, Predicate<T> ok) {
        BlockPos best = null;
        double bd = (double) RANGE * RANGE;
        for (int cx = (from.getX() - RANGE) >> 4; cx <= (from.getX() + RANGE) >> 4; cx++)
            for (int cz = (from.getZ() - RANGE) >> 4; cz <= (from.getZ() + RANGE) >> 4; cz++) {
                if (!ChunkGate.hasChunk(lv, cx, cz)) continue;
                for (BlockEntity be : lv.getChunk(cx, cz).getBlockEntities().values()) {
                    if (!type.isInstance(be) || !ok.test(type.cast(be))) continue;
                    double dd = be.getBlockPos().distSqr(from);
                    if (dd <= bd) { bd = dd; best = be.getBlockPos().immutable(); }
                }
            }
        return best;
    }

    /** 043 crew: the one position a container is known by: the first cell of a rack or shelf, one half of a double chest. */
    static BlockPos unit(ServerLevel lv, BlockPos p) {
        var rack = net.indcomplex.storage.StorageBlock.unitAt(lv, p, lv.getBlockState(p));
        return rack != null ? rack.getBlockPos().immutable() : canonical(lv, p).immutable();
    }

    /** Both halves of a double chest are one container. */
    private static BlockPos canonical(ServerLevel lv, BlockPos p) {
        BlockState s = lv.getBlockState(p);
        if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = p.relative(ChestBlock.getConnectedDirection(s));
            return p.asLong() < other.asLong() ? p : other;
        }
        return p;
    }
}
