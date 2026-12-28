/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.Carrier;
import net.indcomplex.cargo.Places;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.managerbuy.SupplyLink;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.automation.Links;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public final class Share {
    private Share() {}
    static final int ROAD = 8;           // plots this close count as touching: a road between them is no gap
    private static final int WALK = 96;
    static final int STILL = 1200;        // ticks a machine may stand still in an order's step and still count as free soon
    private static final int LOAD = 27;  // stacks on one truck

    public static boolean on() { return Lanes.on("share"); }
    static boolean drives(MinecraftServer s, Order o) { return on() && o != null && SupplyLink.plans(s, o); }

    // ------------------------------------------------------------------ yards
    /** touch = land that touches; yard = the same, and with it the places near by that have no carrier of their own. */
    private record Lands(long at, Map<Claim, Integer> touch, Map<Claim, Integer> yard) {}
    private static final Map<UUID, Lands> LANDS = new HashMap<>();
    static void forget() { LANDS.clear(); }

    private static Lands yards(ServerLevel lv, UUID owner) {
        long now = lv.getServer().getTickCount();
        Lands l = LANDS.get(owner);
        if (l != null && now >= l.at && now - l.at < 200) return l;
        PropertyData land = PropertyData.get(lv);
        List<Claim> mine = new ArrayList<>();
        for (Collection<Claim> all : List.of(land.lots.values(), land.deeds, land.exts)) for (Claim c : all) if (his(lv.getServer(), c, owner)) mine.add(c);
        Map<Claim, Integer> yard = new LinkedHashMap<>();
        int n = 0;
        for (Claim first : mine) {
            if (yard.containsKey(first)) continue;
            List<Claim> todo = new ArrayList<>(List.of(first));
            yard.put(first, n);
            while (!todo.isEmpty()) {
                Claim a = todo.remove(todo.size() - 1);
                for (Claim b : mine) if (!yard.containsKey(b) && a.x0 - ROAD <= b.x1 && b.x0 - ROAD <= a.x1 && a.z0 - ROAD <= b.z1 && b.z0 - ROAD <= a.z1) { yard.put(b, n); todo.add(b); }
            }
            n++;
        }
        Lands out = new Lands(now, yard, n < 2 ? yard : served(lv, owner, yard));
        LANDS.put(owner, out);
        return out;
    }

    /** A place with machines or an order's crate but without a carrier is served on foot by the carrier of the nearest yard, as it always was. */
    private static Map<Claim, Integer> served(ServerLevel lv, UUID owner, Map<Claim, Integer> touch) {
        PropertyData land = PropertyData.get(lv);
        java.util.function.Function<BlockPos, Integer> at = p -> { Claim c = p == null ? null : land.claimAt(p.getX(), p.getZ()); return c == null ? -1 : touch.getOrDefault(c, -1); };
        Set<Integer> has = new HashSet<>(), needs = new HashSet<>();
        for (var w : Triggers.workersOf(lv.getServer(), owner)) if (w.carriesForOrders() && w.level() == lv) has.add(at.apply(w.homePos()));
        has.remove(-1);
        if (has.isEmpty()) return touch;
        String dim = lv.dimension().location().toString();
        for (var r : net.indcomplex.shop.ShopRegistry.get(lv.getServer()).recs.values()) if (r.dim.equals(dim)) needs.add(at.apply(r.pos));
        OrderManager om = OrderManager.get(lv.getServer());
        for (Order o : om.orders(owner)) if (!o.state.over()) needs.add(at.apply(om.target(o)));
        needs.remove(-1);
        needs.removeAll(has);
        Map<Integer, Integer> to = new HashMap<>();
        for (int y : needs) {
            int best = WALK + 1;
            for (var x : touch.entrySet()) if (x.getValue() == y) for (var z : touch.entrySet()) if (has.contains(z.getValue())) {
                Claim p = x.getKey(), q = z.getKey();
                int gap = Math.max(Math.max(p.x0 - q.x1, q.x0 - p.x1), Math.max(p.z0 - q.z1, q.z0 - p.z1));
                if (gap < best) { best = gap; to.put(y, z.getValue()); }
            }
        }
        if (to.isEmpty()) return touch;
        Map<Claim, Integer> out = new LinkedHashMap<>();
        touch.forEach((c, y) -> out.put(c, to.getOrDefault(y, y)));
        return out;
    }

    private static boolean his(MinecraftServer s, Claim c, UUID owner) {
        if (c.owner == null) return false;
        if (owner.equals(c.owner)) return true;
        net.indcomplex.business.BizData.Biz b = c.company() ? net.indcomplex.business.BizData.get(s).biz.get(c.biz) : null;
        return b != null && b.role(owner) >= net.indcomplex.business.BizData.PARTNER;
    }

    public static int yard(ServerLevel lv, UUID owner, BlockPos p) {
        if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) return -1;
        Claim c = PropertyData.get(lv).claimAt(p.getX(), p.getZ());
        return c == null ? -1 : yards(lv, owner).yard.getOrDefault(c, -1);
    }

    public static boolean walk(ServerLevel lv, UUID owner, BlockPos a, BlockPos b) {
        if (!on() && !Yards.on() || a.closerThan(b, OrderManager.RANGE)) return true;
        int x = yard(lv, owner, a), y = yard(lv, owner, b);
        return x >= 0 && y >= 0 ? x == y : a.closerThan(b, WALK);
    }

    static Map<Claim, Boolean> more(ServerLevel lv, UUID owner, Set<Claim> work) {
        Map<Claim, Boolean> out = new LinkedHashMap<>();
        if (!on() && !Yards.on() || work.isEmpty()) return out;
        Map<Claim, Integer> yard = yards(lv, owner).touch;
        Set<Integer> near = new HashSet<>();
        for (Claim c : work) near.add(yard.getOrDefault(c, -1));
        for (boolean far : on() ? new boolean[]{false, true} : new boolean[]{false}) yard.forEach((c, n) -> { if (!work.contains(c) && near.contains(n) != far) out.put(c, far); });
        return out;
    }

    private static final Map<Set<FabRole.Plant>, Set<String>> WIDE = new HashMap<>();
    /** With the crews of two kinds of factory, a worker on a shared machine (press brake, lathe, laser) makes the parts of both. */
    static Set<String> widen(Set<String> only, net.indcomplex.world.IndustrialNpc n) {
        if (!on() || n.getServer() == null || n.owner() == null) return only;
        Set<FabRole.Plant> plants = java.util.EnumSet.noneOf(FabRole.Plant.class);
        for (var w : Triggers.workersOf(n.getServer(), n.owner())) {
            FabRole r = FabRole.of(w.role());
            if (r != null && r.plant != FabRole.Plant.INGOT) plants.add(r.plant);
        }
        for (CompoundTag t : net.indcomplex.shop.ShopRegistry.get(n.getServer()).crews.values()) {
            if (t.getBoolean("gone") || !t.hasUUID("own") || !n.owner().equals(t.getUUID("own"))) continue;
            FabRole r = FabRole.of(t.getString("role"));
            if (r != null && r.plant != FabRole.Plant.INGOT) plants.add(r.plant);
        }
        if (plants.size() < 2) return only;
        Set<String> wide = WIDE.computeIfAbsent(Set.copyOf(plants), k -> {
            Set<String> all = new HashSet<>();
            for (FabRole.Plant p : k) all.addAll(net.indcomplex.chips.FabCrew.chain(p));
            return Set.copyOf(all);
        });
        if (wide.containsAll(only)) return wide;
        Set<String> merged = new HashSet<>(wide);
        merged.addAll(only);
        return merged;
    }

    // ------------------------------------------------------------------ what one look at an owner's facilities knows
    record Place(String title, int yard, BlockPos at) {}

    static final class State {
        final Map<BlockPos, Place> places = new HashMap<>();             // machines and containers
        final Map<Item, Map<Place, Integer>> held = new HashMap<>();     // where the stock lies
        final Map<Integer, Map<Item, Integer>> yards = new HashMap<>();  // the stock by yard
        final Map<Item, List<Item>> chain = new HashMap<>();
        final Map<Integer, String> waits = new HashMap<>();              // order -> why goods of another yard are not on the way
        final Map<BlockPos, Integer> still = new HashMap<>();            // machine with an order's step that does not run -> since which tick
        boolean split;                                                   // more than one yard
        long named = -1;
        int size;
    }

    private static String title(MachineType t, boolean metal) {   // metal works stand in many factories: they only name a place without a factory
        for (FabRole.Plant p : FabRole.Plant.values()) if (p.metal() == metal && p.has(t)) return p.title;
        return "";
    }

    /** Names every machine and container after the facility it stands in. again = the containers were looked up anew. */
    static void name(State st, ServerLevel lv, UUID owner, List<ProductionMachineBlockEntity> machines, Collection<BlockPos> boxes, long again) {
        if (st.named != again || st.size != machines.size()) {
            st.named = again; st.size = machines.size();
            st.places.clear();
            for (boolean metal : new boolean[]{false, true}) for (ProductionMachineBlockEntity m : machines) {
                String t = title(m.machineType(), metal);
                int y = yard(lv, owner, m.getBlockPos());
                if (!t.isEmpty() && (!metal || st.places.values().stream().noneMatch(k -> k.yard == y && !k.title.equals(t) && k.at.closerThan(m.getBlockPos(), 96)))) st.places.putIfAbsent(m.getBlockPos(), new Place(t, y, m.getBlockPos()));
            }
            Map<BlockPos, Place> known = new LinkedHashMap<>(st.places);
            Set<BlockPos> rest = new HashSet<>(boxes);
            for (ProductionMachineBlockEntity m : machines) rest.add(m.getBlockPos());
            for (BlockPos p : rest) if (!known.containsKey(p)) {
                int y = yard(lv, owner, p);
                Place best = null;
                double bd = 96 * 96;
                for (Place k : known.values()) if (k.yard == y && k.at.distSqr(p) < bd) { bd = k.at.distSqr(p); best = k; }
                st.places.put(p, best != null ? new Place(best.title, y, p) : new Place(machines.stream().anyMatch(m -> m.getBlockPos().closerThan(p, OrderManager.RANGE)) ? "workshop" : "store", y, p));
            }
            Set<Integer> all = new HashSet<>();
            st.places.values().forEach(p -> { if (p.yard >= 0) all.add(p.yard); });
            st.split = on() && all.size() > 1;
            st.chain.clear();
        }
        st.held.clear();
        st.yards.clear();
    }

    /** One stack in a container or machine, counted once by the caller. */
    static void add(State st, BlockPos at, ItemStack s) {
        Place p = st.places.get(at);
        if (p == null || s.isEmpty()) return;
        st.held.computeIfAbsent(s.getItem(), k -> new LinkedHashMap<>()).merge(p, s.getCount(), Integer::sum);
        if (st.split && p.yard >= 0) st.yards.computeIfAbsent(p.yard, k -> new HashMap<>()).merge(s.getItem(), s.getCount(), Integer::sum);
    }

    /** Is this machine's step under way, so that it is free soon? One that stands still for a minute (no power, no material) is not waited for. */
    static boolean soon(State st, ProductionMachineBlockEntity be, boolean held, int now) {
        BlockPos p = be.getBlockPos();
        if (!held || be.status() == ProductionMachineBlockEntity.Status.WORKING) { st.still.remove(p); return held; }
        return now - st.still.computeIfAbsent(p.immutable(), k -> now) < STILL;
    }

    static void spots(State st, List<Planner.Spot> spots) {
        if (st.split) for (Planner.Spot s : spots) { Place p = st.places.get(s.pos); if (p != null && p.yard >= 0) s.around = st.yards.getOrDefault(p.yard, Map.of()); }
    }

    // ------------------------------------------------------------------ the words on the order card
    private static final String[] HEADS = {"Made ", "To be made ", "Taken from ", "On the road ", "Too far to carry: ", "Not seen: "};

    /** The sentences of a note that say where the parts come from. */
    public static List<String> told(String note) {
        List<String> out = new ArrayList<>();
        for (String s : note.split("(?<=\\.) ")) for (String h : HEADS) if (s.startsWith(h) || h.equals(HEADS[0]) && (s.contains(": too far to carry here.") || s.contains(": order it there and bring it here."))) { out.add(s); break; }
        return out;
    }

    private static String where(Place home, Place p) {
        if (home != null && home.yard == p.yard) return home.title.equals(p.title) ? "here in the " + p.title : "next door in the " + p.title;
        return "in the " + p.title + " at " + p.at.getX() + ", " + p.at.getZ();
    }

    private static String list(Map<Item, Integer> m, int most) {
        List<String> out = new ArrayList<>();
        m.forEach((i, n) -> { if (out.size() < most) out.add(n + " " + Planner.name(i)); });
        return String.join(", ", out) + (m.size() > most ? " and " + (m.size() - most) + " more" : "");
    }

    static String lines(State st, MinecraftServer server, Order o, Planner.Result p, List<Planner.Spot> spots) {
        Item goal = Prices.item(o.item);
        if (!on() || goal == null) return "";
        Place home = spots.stream().filter(s -> Planner.jobsFor(goal).stream().anyMatch(j -> s.jobs.contains(j.id()) && !s.deny.containsKey(j.id())))
                .sorted(java.util.Comparator.comparingInt((Planner.Spot s) -> s.onHome ? 0 : 1).thenComparingInt(s -> s.reachable ? 0 : 1))
                .map(s -> st.places.get(s.pos)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        List<Item> chain = st.chain.computeIfAbsent(goal, g -> List.copyOf(Planner.plan(0, g, 1, -1, new Planner.Ledger(), spots, new HashSet<>()).makes.keySet()));
        List<String> out = new ArrayList<>();
        // what runs now
        Map<BlockPos, Task> now = new LinkedHashMap<>();
        for (OrderData.Held h : OrderData.get(server).held.values()) if (h.task().order() == o.id) now.put(h.task().machine(), h.task());
        for (Task t : p.tasks) now.putIfAbsent(t.machine(), t);
        Map<String, Map<Item, Integer>> making = new LinkedHashMap<>();
        Set<Item> busy = new HashSet<>();
        for (Task t : now.values()) {
            Place at = st.places.get(t.machine());
            if (at == null || t.output().isEmpty() || t.output().is(goal)) continue;
            busy.add(t.output().getItem());
            making.computeIfAbsent(where(home, at), k -> new LinkedHashMap<>()).merge(t.output().getItem(), t.sets() * t.output().getCount(), Integer::sum);
        }
        making.forEach((at, items) -> {
            List<String> one = new ArrayList<>();
            items.forEach((i, n) -> { int step = chain.indexOf(i) + 1; if (one.size() < 3) one.add(n + " " + Planner.name(i) + (step > 0 ? " (step " + step + " of " + chain.size() + ")" : "")); });
            out.add("Made " + at + ": " + String.join(", ", one) + (items.size() > 3 ? " and " + (items.size() - 3) + " more" : "") + ".");
        });
        // what comes later from another building (prefer a machine on the order's own facility/yard first so we never report a distant workshop when home can make it)
        Map<String, Map<Item, Integer>> later = new LinkedHashMap<>();
        List<Map.Entry<Item, Integer>> makes = new ArrayList<>(p.makes.entrySet());
        java.util.Collections.reverse(makes);   // the parts nearest to the product first
        for (var e : makes) {
            if (e.getKey() == goal || busy.contains(e.getKey()) || p.noMachine.containsKey(e.getKey())) continue;
            Place at = null;
            int bestRank = 9;
            for (Planner.Spot s : spots) {
                if (!Planner.jobsFor(e.getKey()).stream().anyMatch(j -> s.jobs.contains(j.id()) && !s.deny.containsKey(j.id()))) continue;
                Place pl = st.places.get(s.pos);
                if (pl == null) continue;
                int rank = (home != null && pl.yard == home.yard && pl.title.equals(home.title) ? 0
                        : home != null && pl.yard == home.yard ? 1 : 2) + (s.reachable ? 0 : 4);
                if (rank < bestRank) { bestRank = rank; at = pl; }
            }
            if (at != null && (home == null || at.yard != home.yard || !at.title.equals(home.title))) later.computeIfAbsent(where(home, at), k -> new LinkedHashMap<>()).put(e.getKey(), e.getValue());
        }
        later.forEach((at, items) -> out.add("To be made " + at + ": " + list(items, 4) + "."));
        // what lies in another building
        Map<String, Map<Item, Integer>> taken = new LinkedHashMap<>();
        p.takes.forEach((i, n) -> {
            int left = n;
            for (var e : st.held.getOrDefault(i, Map.of()).entrySet()) if (home == null || e.getKey().yard == home.yard && e.getKey().title.equals(home.title)) left -= e.getValue();
            for (var e : st.held.getOrDefault(i, Map.of()).entrySet()) {
                if (left <= 0) break;
                if (home == null || e.getKey().yard == home.yard && e.getKey().title.equals(home.title)) continue;
                int k = Math.min(left, e.getValue());
                taken.computeIfAbsent("the " + e.getKey().title + (e.getKey().yard == home.yard ? "" : " at " + e.getKey().at.getX() + ", " + e.getKey().at.getZ()), x -> new LinkedHashMap<>()).merge(i, k, Integer::sum);
                left -= k;
            }
        });
        taken.forEach((at, items) -> { if (out.size() < 6) out.add("Taken from " + at + ": " + list(items, 4) + "."); });
        long clock = Bank.now(server);
        for (Haul h : Hauls.get(server).list) if (h.order == o.id) {
            Map<Item, Integer> m = new LinkedHashMap<>();
            for (ItemStack s : h.goods) m.merge(s.getItem(), s.getCount(), Integer::sum);
            String fromLabel = haulPlaceName(server, h.from);
            out.add("On the road from " + fromLabel + ": " + list(m, 4) + (h.arrive > clock ? ", here in about " + minutes(h.arrive - clock) + " min (the haulage firm, " + Money.fmt(h.fee) + ")." : ", arrived, waiting for room in a chest there."));
        }
        String wait = st.waits.get(o.id);
        if (wait != null) out.add(wait);
        return String.join(" ", out);
    }

    private static String haulPlaceName(MinecraftServer s, BlockPos at) {
        if (s == null || at == null) return "";
        String coords = at.getX() + ", " + at.getZ();
        var claim = net.indcomplex.property.PropertyData.get(s.overworld()).claimAt(at.getX(), at.getZ());
        if (claim != null) {
            if (claim.business != null && !claim.business.isEmpty()) return claim.business + " (" + coords + ")";
            if (claim.company()) {
                var biz = net.indcomplex.business.BizData.get(s).biz.get(claim.biz);
                if (biz != null && biz.name != null && !biz.name.isEmpty()) return biz.name + " (" + coords + ")";
            }
        }
        return coords;
    }

    private static long minutes(long ticks) { return Math.max(1, (ticks + 1199) / 1200); }

    /** A facility with a crew whose land is not loaded: its stock and machines cannot be counted now. */
    static String unseen(ServerLevel lv, UUID owner) {
        if (!on()) return "";
        for (BlockPos p : net.indcomplex.chips.FabCrew.anchors(lv.getServer(), owner)) if (!ChunkGate.has(lv, p))
            return "Not seen: your place at " + p.getX() + ", " + p.getZ() + " is too far away from everybody, so its machines and stock do not count now. Go there, or let a Manager keep it running.";
        return "";
    }

    // ------------------------------------------------------------------ the haulage firm between two yards
    static final class Haul {
        int id, order;
        UUID owner;
        BlockPos from = BlockPos.ZERO, to = BlockPos.ZERO;
        long arrive, fee;
        boolean told;
        final List<ItemStack> goods = new ArrayList<>();
    }

    static final class Hauls extends SavedData {
        final List<Haul> list = new ArrayList<>();
        private final ListTag unread = new ListTag();   // goods of an item that is not there any more: kept as they are
        int next = 1;
        static Hauls get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Hauls::new, Hauls::load, null), "indc_sharehaul"); }

        static Hauls load(CompoundTag t, HolderLookup.Provider reg) {
            Hauls d = new Hauls();
            d.next = Math.max(1, t.getInt("next"));
            d.unread.addAll(t.getList("unread", Tag.TAG_COMPOUND));
            for (Tag x : t.getList("hauls", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                Haul h = new Haul();
                h.id = c.getInt("id"); h.order = c.getInt("order"); h.owner = c.getUUID("owner");
                h.from = BlockPos.of(c.getLong("from")); h.to = BlockPos.of(c.getLong("to"));
                h.arrive = c.getLong("arrive"); h.fee = c.getLong("fee"); h.told = c.getBoolean("told");
                for (Tag g : c.getList("goods", Tag.TAG_COMPOUND)) {
                    ItemStack s = ItemStack.parseOptional(reg, (CompoundTag) g);
                    if (s.isEmpty()) d.unread.add(g); else h.goods.add(s);
                }
                d.list.add(h);
            }
            return d;
        }

        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            ListTag l = new ListTag();
            for (Haul h : list) {
                CompoundTag c = new CompoundTag();
                c.putInt("id", h.id); c.putInt("order", h.order); c.putUUID("owner", h.owner);
                c.putLong("from", h.from.asLong()); c.putLong("to", h.to.asLong());
                c.putLong("arrive", h.arrive); c.putLong("fee", h.fee); c.putBoolean("told", h.told);
                ListTag g = new ListTag();
                for (ItemStack s : h.goods) if (!s.isEmpty()) g.add(s.save(reg));
                c.put("goods", g);
                l.add(c);
            }
            t.put("hauls", l); t.put("unread", unread); t.putInt("next", next);
            return t;
        }
    }

    /** What is on the road to this owner's facilities: counted as coming, so it is neither made nor bought again. */
    static String coming(MinecraftServer s, UUID owner, Map<Item, Integer> into) {
        StringBuilder b = new StringBuilder();
        for (Haul h : Hauls.get(s).list) if (h.owner.equals(owner)) {
            b.append('h').append(h.id).append(h.goods.size());
            for (ItemStack g : h.goods) into.merge(g.getItem(), g.getCount(), Integer::sum);
        }
        return b.toString();
    }

    private record Lack(Order order, BlockPos to, Predicate<ItemStack> fits, int[] n) {}

    /** The inputs of a task that one set needs and that do not lie where its machine's crew can walk. */
    static boolean ready(OrderManager om, ServerLevel lv, UUID owner, Task t) {
        Job job = Jobs.get(t.jobId());
        if (job == null || !(ChunkGate.has(lv, t.machine()) && lv.getBlockEntity(t.machine()) instanceof ProductionMachineBlockEntity pm)) return true;
        for (Job.Input in : job.inputs()) {
            int have = pm.count(in);
            for (BlockPos p : all(om, owner)) if (have < in.count() && walk(lv, owner, t.machine(), p)) have += count(lv, p, in.ingredient());
            if (have < in.count()) return false;
        }
        return true;
    }

    private static Set<BlockPos> all(OrderManager om, UUID owner) {
        Set<BlockPos> out = new java.util.LinkedHashSet<>(om.containers(owner));
        out.addAll(om.outputs(owner));
        return out;
    }

    private static int count(ServerLevel lv, BlockPos p, Predicate<ItemStack> fits) {
        IItemHandler h = ChunkGate.has(lv, p) ? om(lv).supply(lv, p) : null;
        int n = 0;
        if (h != null) for (int i = 0; i < h.getSlots(); i++) if (fits.test(h.getStackInSlot(i))) n += h.getStackInSlot(i).getCount();
        return n;
    }
    private static OrderManager om(ServerLevel lv) { return OrderManager.get(lv.getServer()); }

    /** Every few seconds for an owner with more than one yard: one truck for each pair of yards where a step waits for goods of the other. */
    static void send(OrderManager om, ServerLevel lv, UUID owner, List<Order> list, State st, List<Task> open) {
        Map<Integer, String> before = new HashMap<>(st.waits);
        st.waits.clear();
        if (!st.split || lv != lv.getServer().overworld()) return;
        // the goods by yard, what the steps there need themselves taken off
        Map<Integer, List<BlockPos>> boxes = new LinkedHashMap<>();
        for (BlockPos p : all(om, owner)) {
            int y = yard(lv, owner, p);
            if (y >= 0 && ChunkGate.has(lv, p) && !(lv.getBlockEntity(p) instanceof net.indcomplex.ship.ShipCrateBE)) boxes.computeIfAbsent(y, k -> new ArrayList<>()).add(p);
        }
        Map<BlockPos, Map<Integer, Integer>> spoken = new HashMap<>();   // container -> slot -> how many are taken by a step there
        List<Lack> lacks = new ArrayList<>();
        List<Task> tasks = new ArrayList<>();
        Map<Task, Integer> done = new HashMap<>();
        for (OrderData.Held h : OrderData.get(lv.getServer()).held.values()) {
            Order o = om.order(h.task().order());
            if (o == null || !o.owner.equals(owner) || o.state.over() || !(ChunkGate.has(lv, h.task().machine()) && lv.getBlockEntity(h.task().machine()) instanceof ProductionMachineBlockEntity pm)) continue;
            tasks.add(h.task());
            done.put(h.task(), (pm.partsMade - h.base()) / Math.max(1, h.task().output().getCount()) + pm.batchNow());
        }
        tasks.addAll(open);
        for (Task t : tasks) {
            Order o = om.order(t.order());
            Job job = Jobs.get(t.jobId());
            int y = yard(lv, owner, t.machine());
            if (o == null || o.paused || job == null || y < 0 || !(ChunkGate.has(lv, t.machine()) && lv.getBlockEntity(t.machine()) instanceof ProductionMachineBlockEntity pm)) continue;
            int sets = Math.max(0, t.sets() - done.getOrDefault(t, 0));
            for (Job.Input in : job.inputs()) {
                int n = in.count() * sets - pm.count(in);
                n -= road(lv.getServer(), owner, y, lv, in.ingredient());
                if (n > 0) n -= speak(om, lv, boxes.getOrDefault(y, List.of()), in.ingredient(), n, spoken, null, t.machine(), Integer.MAX_VALUE);
                if (n > 0) lacks.add(new Lack(o, t.machine(), in.ingredient(), new int[]{n}));
            }
            Predicate<ItemStack> cuts = s -> s.getItem() instanceof MachineItems.InsertItem i && i.level >= t.insertLevel();
            if (sets > 0 && t.insertLevel() > 0 && !cuts.test(pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT)) && road(lv.getServer(), owner, y, lv, cuts) == 0
                    && speak(om, lv, boxes.getOrDefault(y, List.of()), cuts, 1, spoken, null, t.machine(), Integer.MAX_VALUE) == 0) lacks.add(new Lack(o, t.machine(), cuts, new int[]{1}));
        }
        for (Order o : list) {   // finished goods to the yard of their crate or dock
            BlockPos to = o.paused || o.state.over() ? null : om.target(o);
            int y = to == null ? -1 : yard(lv, owner, to), n = om.loose(o);
            if (y < 0 || n <= 0) continue;
            Predicate<ItemStack> fits = s -> Contracts.matches(s, o.item, o.minGrade);
            n -= road(lv.getServer(), owner, y, lv, fits);
            if (n > 0) n -= speak(om, lv, boxes.getOrDefault(y, List.of()), fits, n, spoken, null, null, Integer.MAX_VALUE);
            if (n > 0) lacks.add(new Lack(o, to, fits, new int[]{n}));
        }
        Map<String, Integer> pairCount = new HashMap<>();
        for (Haul h : Hauls.get(lv.getServer()).list) if (h.owner.equals(owner)) pairCount.merge(yard(lv, owner, h.from) + ">" + yard(lv, owner, h.to), 1, Integer::sum);
        Set<String> refused = new HashSet<>();            // way + account that does not pay for it now
        Map<Integer, String> payer = new HashMap<>();
        for (Lack l : lacks) payer.computeIfAbsent(l.order.id, k -> SupplyLink.account(lv.getServer(), l.order));
        for (Lack first : lacks) for (var src : boxes.entrySet()) {
            int y = yard(lv, owner, first.to);
            String pair = src.getKey() + ">" + y;
            if (src.getKey() == y || first.n[0] <= 0 || pairCount.getOrDefault(pair, 0) >= 3 || refused.contains(pair + payer.get(first.order.id))) continue;
            // one truck takes everything that goes this way now
            List<int[]> slots = new ArrayList<>();
            List<BlockPos> at = new ArrayList<>();
            Map<Item, Integer> what = new LinkedHashMap<>();
            Set<Integer> rides = new java.util.LinkedHashSet<>();
            int[] was = lacks.stream().mapToInt(l -> l.n[0]).toArray();
            Map<BlockPos, Map<Integer, Integer>> aside = new HashMap<>();
            for (BlockPos p : src.getValue()) if (spoken.containsKey(p)) aside.put(p, new HashMap<>(spoken.get(p)));
            // no truck: the goods and the shortages are as before, and an order with another account may send it
            Order[] billedRef = {first.order};
            java.util.function.Consumer<String> no = text -> {
                for (int i = 0; i < was.length; i++) lacks.get(i).n[0] = was[i];
                for (BlockPos p : src.getValue()) if (aside.containsKey(p)) spoken.put(p, aside.get(p)); else spoken.remove(p);
                String who = payer.get(billedRef[0].id);
                refused.add(pair + who);
                if (!text.isEmpty()) for (int id : rides) if (who.equals(payer.get(id))) st.waits.putIfAbsent(id, text);
            };
            for (Lack l : lacks) {
                if (slots.size() >= LOAD) break;
                if (l.n[0] <= 0 || yard(lv, owner, l.to) != y || refused.contains(pair + payer.get(l.order.id))) continue;
                List<Object[]> got = new ArrayList<>();
                speak(om, lv, src.getValue(), l.fits, l.n[0], spoken, got, null, LOAD - slots.size());
                for (Object[] g : got) {
                    if (slots.size() >= LOAD) break;
                    at.add((BlockPos) g[0]); slots.add((int[]) g[1]);
                    l.n[0] -= ((int[]) g[1])[1];
                    rides.add(l.order.id);
                    what.merge(om.supply(lv, (BlockPos) g[0]).getStackInSlot(((int[]) g[1])[0]).getItem(), ((int[]) g[1])[1], Integer::sum);
                }
            }
            if (slots.isEmpty()) continue;
            if (!rides.contains(first.order.id)) {
                Order ro = om.order(rides.iterator().next());
                if (ro != null) billedRef[0] = ro;
            }
            Order billed = billedRef[0];
            BlockPos from = at.get(0);
            String a = Places.bayId(from), b = Places.bayId(first.to), place = "in the " + st.places.getOrDefault(from, new Place("store", 0, from)).title + " at " + from.getX() + ", " + from.getZ();
            if (Places.get(a) == null || Places.get(b) == null || Places.get(a).landmass() != Places.get(b).landmass()) {
                no.accept("Too far to carry: " + list(what, 4) + " " + place + ". That is over water: bring it yourself.");
                continue;
            }
            long[] plan = Cargo.engine(lv.getServer()).carrierPlan(Carrier.HAULIER, a, b, slots.size());
            long takes = 2 * plan[1] + plan[2];
            String why = SupplyLink.fee(lv.getServer(), billed, plan[0], false);
            if (!why.isEmpty()) {
                no.accept("Too far to carry: " + list(what, 4) + " " + place + ". The haulage firm brings it for " + Money.fmt(plan[0]) + " in about " + minutes(takes) + " min, but " + why + ".");
                continue;
            }
            why = om.supply(lv, from).extractItem(slots.get(0)[0], slots.get(0)[1], true).isEmpty() ? "the goods are not free now" : SupplyLink.fee(lv.getServer(), billed, plan[0], true);
            if (!why.isEmpty()) {
                no.accept("Too far to carry: " + list(what, 4) + " " + place + ". The haulage firm brings it for " + Money.fmt(plan[0]) + " in about " + minutes(takes) + " min, but " + why + ".");
                continue;
            }   // paid first: nothing rides for free
            pairCount.merge(pair, 1, Integer::sum);
            for (int id : rides) if (lacks.stream().noneMatch(l -> l.order.id == id && l.n[0] > 0)) st.waits.remove(id);
            Haul h = new Haul();
            for (int i = 0; i < slots.size(); i++) {
                ItemStack s = om.supply(lv, at.get(i)).extractItem(slots.get(i)[0], slots.get(i)[1], false);
                if (!s.isEmpty()) h.goods.add(s);
            }
            if (h.goods.isEmpty()) continue;
            Hauls d = Hauls.get(lv.getServer());
            h.id = d.next++; h.order = billed.id; h.owner = owner; h.from = from; h.to = first.to; h.fee = plan[0]; h.arrive = Bank.now(lv.getServer()) + takes;
            d.list.add(h);
            d.setDirty();
            om.again(owner);
        }
        if (!before.equals(st.waits)) om.again(owner);
    }

    private static int road(MinecraftServer s, UUID owner, int yard, ServerLevel lv, Predicate<ItemStack> fits) {
        int n = 0;
        for (Haul h : Hauls.get(s).list) if (h.owner.equals(owner) && yard(lv, owner, h.to) == yard) for (ItemStack g : h.goods) if (fits.test(g)) n += g.getCount();
        return n;
    }

    /** Inter-yard haulage goods currently in transit for this owner (unified with SupplyData.parcels so Managers never double-buy or mark in-transit orders stuck). */
    public static Map<Item, Integer> haulsComing(MinecraftServer s, UUID owner) {
        Map<Item, Integer> out = new HashMap<>();
        if (s == null || owner == null) return out;
        for (Haul h : Hauls.get(s).list) {
            if (!owner.equals(h.owner)) continue;
            for (ItemStack g : h.goods) if (!g.isEmpty()) out.merge(g.getItem(), g.getCount(), Integer::sum);
        }
        return out;
    }

    /** Latest arrival tick among inter-yard haulage trucks carrying any item in kinds (0 if none). */
    public static long latestHaulArrival(MinecraftServer s, UUID owner, Set<Item> kinds) {
        if (s == null || owner == null || kinds == null || kinds.isEmpty()) return 0;
        long arrive = 0;
        for (Haul h : Hauls.get(s).list) {
            if (!owner.equals(h.owner)) continue;
            for (ItemStack g : h.goods) if (!g.isEmpty() && kinds.contains(g.getItem())) { arrive = Math.max(arrive, h.arrive); break; }
        }
        return arrive;
    }

    /** Sets up to n of the fitting goods aside; returns how many there were. got = {container, {slot, count}}. */
    private static int speak(OrderManager om, ServerLevel lv, List<BlockPos> boxes, Predicate<ItemStack> fits, int n, Map<BlockPos, Map<Integer, Integer>> spoken, List<Object[]> got, BlockPos skip, int maxSlots) {
        if (got != null && maxSlots <= 0) return 0;
        int have = 0;
        for (BlockPos p : boxes) {
            if (have >= n || got != null && got.size() >= maxSlots) break;
            if (p.equals(skip)) continue;
            if (lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity pm) {   // finished parts still in the machine: the crew puts them in a chest first
                if (got != null) continue;
                for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N && have < n; i++) {
                    ItemStack s = pm.inv.getStackInSlot(i);
                    if (s.isEmpty() || !fits.test(s) || Contracts.used(s)) continue;
                    int free = s.getCount() - spoken.getOrDefault(p, Map.of()).getOrDefault(i, 0), k = Math.min(Math.min(free, n - have), s.getMaxStackSize());
                    if (k <= 0) continue;
                    spoken.computeIfAbsent(p, x -> new HashMap<>()).merge(i, k, Integer::sum);
                    have += k;
                }
                continue;
            }
            IItemHandler h = om.supply(lv, p);
            if (h == null) continue;
            for (int i = 0; i < h.getSlots() && have < n && (got == null || got.size() < maxSlots); i++) {
                ItemStack s = h.getStackInSlot(i);
                if (s.isEmpty() || !fits.test(s) || Contracts.used(s)) continue;
                int free = s.getCount() - spoken.getOrDefault(p, Map.of()).getOrDefault(i, 0), k = Math.min(Math.min(free, n - have), s.getMaxStackSize());
                if (k <= 0) continue;
                spoken.computeIfAbsent(p, x -> new HashMap<>()).merge(i, k, Integer::sum);
                have += k;
                if (got != null) got.add(new Object[]{p, new int[]{i, k}});
            }
        }
        return have;
    }

    /** Trucks that have arrived: into the order's crate, else into a chest there. What has no room waits; nothing is dropped. */
    static void arrive(OrderManager om, ServerLevel lv) {
        Hauls d = Hauls.get(lv.getServer());
        if (d.list.isEmpty()) return;
        long now = Bank.now(lv.getServer());
        for (Haul h : List.copyOf(d.list)) {
            if (now < h.arrive) continue;
            if (!ChunkGate.has(lv, h.to)) {
                ChunkGate.loadBriefly(lv, h.to);
                if (!ChunkGate.has(lv, h.to)) continue;
            }
            Order o = om.order(h.order);
            BlockPos crate = o == null || o.state.over() ? null : om.target(o);
            List<BlockPos> boxes = new ArrayList<>(om.spare(h.owner, lv, h.to));
            boxes.removeIf(p -> !ChunkGate.has(lv, p) || lv.getBlockEntity(p) instanceof net.indcomplex.ship.ShipCrateBE || !(OrderManager.storage(lv.getBlockEntity(p))) || !Sites.mayUse(lv, h.owner, p));
            boxes.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(h.to)));
            boolean home = boxes.stream().noneMatch(p -> walk(lv, h.owner, h.to, p)) && now > h.arrive + 2400 && ChunkGate.has(lv, h.from);
            if (home) boxes = new ArrayList<>(om.spare(h.owner, lv, h.from));
            BlockPos end = home ? h.from : h.to;
            for (int i = h.goods.size() - 1; i >= 0; i--) {
                ItemStack s = h.goods.get(i);
                if (crate != null && crate.equals(h.to)) {
                    int n = Math.min(s.getCount(), om.wants(lv, o, s, null));
                    if (n > 0) { ItemStack rest = ItemHandlerHelper.insertItemStacked(Links.handler(lv, crate), s.copyWithCount(n), false); s = s.copyWithCount(s.getCount() - n + rest.getCount()); }
                }
                for (BlockPos p : boxes) {
                    if (s.isEmpty()) break;
                    IItemHandler to = walk(lv, h.owner, end, p) && ChunkGate.has(lv, p) ? Links.handler(lv, p) : null;
                    if (to != null) s = ItemHandlerHelper.insertItemStacked(to, s.copy(), false);
                }
                if (s.isEmpty()) h.goods.remove(i); else h.goods.set(i, s);
            }
            if (h.goods.isEmpty()) d.list.remove(h);
            else {
                // Sibling storage racks/bins may sit across an adjacent unloaded chunk border: load 3x3 chunks around end once and retry
                for (int dx = -16; dx <= 16; dx += 16) for (int dz = -16; dz <= 16; dz += 16) {
                    BlockPos nb = end.offset(dx, 0, dz);
                    if (!ChunkGate.has(lv, nb)) ChunkGate.loadBriefly(lv, nb);
                }
                List<BlockPos> moreBoxes = new ArrayList<>(om.spare(h.owner, lv, end));
                moreBoxes.removeIf(p -> !ChunkGate.has(lv, p) || lv.getBlockEntity(p) instanceof net.indcomplex.ship.ShipCrateBE || !(OrderManager.storage(lv.getBlockEntity(p))) || !Sites.mayUse(lv, h.owner, p));
                moreBoxes.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(end)));
                for (int i = h.goods.size() - 1; i >= 0; i--) {
                    ItemStack s = h.goods.get(i);
                    for (BlockPos p : moreBoxes) {
                        if (s.isEmpty()) break;
                        IItemHandler to = walk(lv, h.owner, end, p) && ChunkGate.has(lv, p) ? Links.handler(lv, p) : null;
                        if (to != null) s = ItemHandlerHelper.insertItemStacked(to, s.copy(), false);
                    }
                    if (s.isEmpty()) h.goods.remove(i); else h.goods.set(i, s);
                }
                if (h.goods.isEmpty()) d.list.remove(h);
                else if (!h.told) { h.told = true; Bank.tell(lv.getServer(), h.owner, "The haulage firm waits at " + h.to.getX() + ", " + h.to.getZ() + ": no room in a chest there.", false); }
            }
            d.setDirty();
            om.again(h.owner);
        }
    }
}
