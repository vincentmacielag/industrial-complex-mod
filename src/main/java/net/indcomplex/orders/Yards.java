/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.automation.Links;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.ShipCrateBE;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class Yards {
    private Yards() {}
    static boolean on() { return net.indcomplex.core.Lanes.on("crewfetch"); }
    /** What an order plans with: the stock and machines of its own place, and what lies elsewhere. */
    record Local(Planner.Ledger start, List<Planner.Spot> near, Map<Item, Integer> away, Map<Item, Integer> checked, Map<Item, Integer> later, Map<Item, BlockPos> where) {}
    /** What lies in one place, equal stacks together. */
    record Lot(BlockPos at, ItemStack stack, boolean crate) {}
    private record Snap(long at, List<Lot> lots) {}
    private static final Map<UUID, Snap> SNAPS = new HashMap<>();
    private static final Map<Integer, String> AWAY = new HashMap<>();   // order -> what lies at another place
    static void forget() { SNAPS.clear(); AWAY.clear(); DRIVES.clear(); HOME.clear(); BORN.clear(); }

    static boolean walk(ServerLevel lv, UUID owner, BlockPos a, BlockPos b) { return !on() || Share.walk(lv, owner, a, b); }

    // ------------------------------------------------------------------ what lies where
    private static void add(List<Lot> out, BlockPos p, ItemStack s, boolean crate) {
        for (Lot l : out) if (l.at.equals(p) && ItemStack.isSameItemSameComponents(l.stack, s)) { l.stack.grow(s.getCount()); return; }
        out.add(new Lot(p, s.copy(), crate));
    }

    static List<Lot> lots(OrderManager om, ServerLevel lv, UUID owner) {
        long now = lv.getServer().getTickCount();
        Snap old = SNAPS.get(owner);
        if (old != null && now >= old.at && now - old.at < 20) return old.lots;
        List<Lot> out = new ArrayList<>();
        Set<BlockPos> all = new LinkedHashSet<>(om.containers(owner));
        all.addAll(om.outputs(owner));
        for (BlockPos p : all) {
            if (!ChunkGate.has(lv, p)) continue;
            IItemHandler h = om.supply(lv, p);
            if (h == null) continue;
            boolean crate = lv.getBlockEntity(p) instanceof ShipCrateBE;
            List<Lot> here = new ArrayList<>();
            int from = 0, to = h.getSlots();
            if (lv.getBlockEntity(p) instanceof ProductionMachineBlockEntity pm) {
                for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++)
                    if (!pm.inv.getStackInSlot(i).isEmpty()) add(here, p, pm.inv.getStackInSlot(i), false);
                to = 0;
            }
            for (int i = from; i < to; i++) if (!h.getStackInSlot(i).isEmpty()) add(here, p, h.getStackInSlot(i), crate);
            out.addAll(here);
        }
        SNAPS.put(owner, new Snap(now, out));
        return out;
    }

    static String elsewhere(OrderManager om, ServerLevel lv, UUID owner, BlockPos here, Job.Input in) {
        for (Lot l : lots(om, lv, owner)) if (!l.crate && in.ingredient().test(l.stack) && !walk(lv, owner, here, l.at)) return place(l.at);
        return "";
    }
    static String place(BlockPos p) { return "your place at " + p.getX() + " " + p.getZ(); }

    // ------------------------------------------------------------------ planning
    private static final Map<Integer, BlockPos> HOME = new HashMap<>();   // order -> the machine it is made around, kept from look to look
    private static final Map<Integer, Integer> BORN = new HashMap<>();   // order -> first seen, server tick
    private static final Map<Integer, long[]> DRIVES = new HashMap<>();   // order -> {looked at, 1 = a Manager sends trucks for it}, kept five seconds
    private static boolean drives(ServerLevel lv, Order o) {
        long now = lv.getServer().getTickCount();
        long[] had = DRIVES.get(o.id);
        if (had == null || now < had[0] || now - had[0] >= 100) DRIVES.put(o.id, had = new long[]{now, Share.drives(lv.getServer(), o) ? 1 : 0});
        return had[1] == 1;
    }
    static boolean strange(ServerLevel lv, Order o, BlockPos to, BlockPos p) { return away(lv, o, to, p) && !drives(lv, o); }
    /** The spot is neither at the place the order is made at nor at its crate. A robot that holds a whole order has to be at one of them, trucks or not. */
    static boolean away(ServerLevel lv, Order o, BlockPos to, BlockPos p) {
        BlockPos h = on() ? HOME.get(o.id) : null;
        return h != null && !walk(lv, o.owner, h, p) && (to == null || !walk(lv, o.owner, to, p));
    }

    static boolean notYet(ServerLevel lv, Order o, BlockPos to, BlockPos p) {
        return strange(lv, o, to, p) || on() && !drives(lv, o) && BORN.containsKey(o.id) && lv.getServer().getTickCount() - BORN.get(o.id) < 200 && (to == null || !walk(lv, o.owner, to, p));
    }

    static final class Look {
        private static final class Pile {
            final BlockPos at; final ItemStack stack; final boolean coming; int n;
            Pile(BlockPos at, ItemStack stack, int n, boolean coming) { this.at = at; this.stack = stack; this.n = n; this.coming = coming; }
            boolean checked() { return Boolean.TRUE.equals(stack.get(Machines.INSPECTED.get())); }
        }
        private final ServerLevel lv;
        private final UUID owner;
        private final boolean dry;   // only a question: nothing is remembered
        private final List<Pile> piles = new ArrayList<>();
        private final Map<BlockPos, Map<BlockPos, Boolean>> walks = new HashMap<>();
        private final Map<BlockPos, Integer> lands = new HashMap<>();
        private BlockPos home, to;
        private boolean driving;
        private int homeLand = -1;

        Look(OrderManager om, ServerLevel lv, UUID owner, List<Planner.Spot> spots, BlockPos crate, Set<Item> kept, boolean dry) {
            this.lv = lv; this.owner = owner; this.dry = dry;
            if (!on()) return;
            if (!dry) SNAPS.remove(owner);   // this look planned with fresh stock, so the places have to be as fresh
            for (Lot l : lots(om, lv, owner)) if (!l.at.equals(crate) || kept != null && !kept.contains(l.stack.getItem())) pile(l.at, l.stack, l.stack.getCount(), false);
            for (Planner.Spot s : spots) {
                if (!s.stockStacks.isEmpty()) for (ItemStack st : s.stockStacks) pile(s.pos, st, st.getCount(), false);
                else s.stock.forEach((i, n) -> pile(s.pos, new ItemStack(i), n, false));
            }
            for (var r : Triggers.robotsOf(lv.getServer(), owner)) if (r.level() == lv) for (ItemStack s : r.carriedAll()) pile(r.blockPosition(), s, s.getCount(), false);
            for (var n : Triggers.workersOf(lv.getServer(), owner))
                if (n.level() == lv && (n.machinePos() == null || net.indcomplex.chips.FabCrew.station(n))) pile(n.blockPosition(), n.getMainHandItem(), n.getMainHandItem().getCount(), false);
        }
        private void pile(BlockPos at, ItemStack s, int n, boolean coming) { if (n > 0 && !s.isEmpty() && !net.indcomplex.economy.Contracts.used(s)) piles.add(new Pile(at.immutable(), s.copyWithCount(1), n, coming)); }
        /** Parts a claimed task is still going to make. */
        void coming(BlockPos at, Item i, int n) { if (on()) pile(at, new ItemStack(i), n, true); }

        private int landmassOf(BlockPos p) {
            if (p == null || lv.dimension() != Level.OVERWORLD) return -1;
            return lands.computeIfAbsent(p, k -> {
                var pl = net.indcomplex.cargo.Places.get(net.indcomplex.cargo.Places.bayId(k));
                return pl == null ? -1 : pl.landmass();
            });
        }
        private boolean sameLand(BlockPos p) {
            if (homeLand < 0) return near(home, p);
            int l = landmassOf(p);
            return l < 0 ? near(home, p) : l == homeLand;
        }

        private boolean near(BlockPos from, BlockPos p) {
            return from != null && walks.computeIfAbsent(from, k -> new HashMap<>()).computeIfAbsent(p, k -> walk(lv, owner, from, p));
        }
        boolean here(BlockPos p) { return !on() || (driving ? sameLand(p) : home == null || near(home, p)); }
        private boolean ours(BlockPos p) { return driving ? sameLand(p) : home == null && to == null || near(home, p) || near(to, p); }

        /** The next order: around which machine is it made? One near its crate, else one that somebody works, and where it was made before. */
        void begin(Order o, Item item, BlockPos crate, List<Planner.Spot> spots) {
            to = crate; home = null; driving = false; homeLand = -1;
            if (!on()) return;
            if (!dry) BORN.putIfAbsent(o.id, lv.getServer().getTickCount());
            BlockPos had = HOME.get(o.id);
            int best = 9;
            for (Planner.Spot s : spots) for (String id : s.jobs) {
                Job j = Jobs.get(id);
                if (j == null || j.output().get().asItem() != item) continue;
                boolean works = s.reachable && !s.deny.containsKey(id);
                // a staffed machine comes first, then one near the crate, then where it was made before
                int rank = (works ? 0 : 4) + (near(to, s.pos) ? 0 : 2) + (s.pos.equals(had) ? 0 : 1);
                if (rank < best) { best = rank; home = s.pos; }
            }
            if (home != null) { if (!dry) HOME.put(o.id, home); }
            else home = to != null ? to : spots.isEmpty() ? null : spots.get(0).pos;
            if (drives(lv, o)) {
                BlockPos ref = home != null ? home : to;
                homeLand = landmassOf(ref);
                driving = homeLand >= 0;
            }
        }

        /** Finished pieces of this grade that lie where this order is made or delivered, after what the orders before it took. */
        int loose(Item item, int minGrade) {
            if (!on()) return Integer.MAX_VALUE;
            int n = 0;
            for (Pile p : piles) if (!p.coming && p.stack.is(item) && !bought(p.stack) && ours(p.at) && good(p.stack, minGrade)) n += p.n;
            return n;
        }
        int making(Item item) {
            if (!on()) return Integer.MAX_VALUE;
            int n = 0;
            for (Pile p : piles) if (p.coming && p.stack.is(item) && ours(p.at)) n += p.n;
            return n;
        }
        private static boolean bought(ItemStack s) { return net.indcomplex.managerbuy.Supplies.isImport(s); }   // an import is material, never the finished part of an order
        private static boolean good(ItemStack s, int minGrade) { Integer g = s.get(Machines.GRADE.get()); return minGrade < 0 || g != null && g <= minGrade; }

        /** This order takes them: they are not there for the next one. */
        void take(Item item, int n, int minGrade, boolean coming) {
            for (int round = 0; round < 4 && n > 0; round++) for (Pile p : piles) {
                if (n <= 0 || p.coming != coming || !p.stack.is(item) || bought(p.stack) || round < 2 && !ours(p.at) || round % 2 == 0 && !good(p.stack, minGrade)) continue;
                int t = Math.min(n, p.n); p.n -= t; n -= t;
            }
        }
        private void spend(Item item, int n, int inspected, boolean coming) {
            for (int round = 0; round < 3 && n > 0; round++) for (Pile p : piles) {
                if (n <= 0 || p.coming != coming || !p.stack.is(item) || !here(p.at) || round == 0 && !p.checked() || round == 1 && p.checked()) continue;
                int t = Math.min(round == 0 ? Math.min(n, inspected) : n, p.n);
                p.n -= t; n -= t; if (round == 0) inspected -= t;
            }
        }

        /** Planner.plan with the machines and goods of the order's own place. Nothing of another place is planned with: the order says where it is. */
        Planner.Result plan(Order o, Item item, int need, Planner.Ledger ledger, List<Planner.Spot> spots, Set<BlockPos> used) {
            if (!dry) AWAY.remove(o.id);
            if (!on()) return Planner.plan(o.id, item, need, o.minGrade, ledger, spots, used);
            Local own = local(ledger, spots);
            Planner.Ledger here = own.start.copy();
            Set<BlockPos> before = new java.util.HashSet<>(used);
            for (Planner.Spot s : own.near) s.onHome = home != null && near(home, s.pos);
            Planner.Result p = Planner.plan(o.id, item, need, o.minGrade, here, own.near, used);
            if (!p.clean() && !dry && (home != null || driving && homeLand >= 0)) far(o, item, need, p, ledger, own.start, spots, own.near, before, own.away, own.where);
            if (!p.tasks.isEmpty() || p.problems.isEmpty()) spent(own, here);   // else the order takes nothing (the caller gives the ledger back)
            back(own, here, ledger);
            return p;
        }

        private final Map<String, List<Planner.Spot>> nears = new HashMap<>();
        private List<Planner.Spot> nearOf;
        BlockPos homePos() { return home; }

        /** Deducts unfetched inputs already committed to a held task at {@code at} so another yard does not double-subtract them in local(). */
        int reserve(BlockPos at, Item item, int n) {
            if (!on() || n <= 0) return 0;
            int got = 0;
            for (int round = 0; round < 2 && got < n; round++) for (Pile p : piles) {
                if (got >= n || p.coming || !p.stack.is(item) || round == 0 && !near(at, p.at)) continue;
                int t = Math.min(n - got, p.n);
                p.n -= t;
                got += t;
            }
            return got;
        }

        Local local(Planner.Ledger ledger, List<Planner.Spot> spots) {
            Map<Item, Integer> away = new HashMap<>(), checked = new HashMap<>(), later = new HashMap<>();
            Map<Item, BlockPos> where = new HashMap<>();
            Planner.Ledger start = ledger.copy();
            if (!on() || !driving && home == null || driving && homeLand < 0) {
                for (Planner.Spot s : spots) s.onHome = home != null && near(home, s.pos);
                return new Local(start, spots, away, checked, later, where);
            }
            for (Pile p : piles) {
                if (p.n <= 0 || here(p.at)) continue;
                Item i = p.stack.getItem();
                (p.coming ? later : away).merge(i, p.n, Integer::sum);
                if (p.coming) continue;
                where.putIfAbsent(i, p.at);
                if (p.checked()) checked.merge(i, p.n, Integer::sum);
                if (i instanceof net.indcomplex.machine.MachineItems.InsertItem ins) { int l = Math.max(0, Math.min(3, ins.level)); start.inserts[l] = Math.max(0, start.inserts[l] - p.n); }
            }
            less(start.stock, away); less(start.checked, checked); less(start.coming, later);
            if (nearOf != spots) { nears.clear(); nearOf = spots; }   // the same list for every order of a place: the planner remembers what these machines make
            String key = driving ? "L:" + homeLand : "H:" + home.asLong();
            List<Planner.Spot> near = nears.computeIfAbsent(key, h -> spots.stream().filter(s -> here(s.pos)).toList());
            for (Planner.Spot s : near) s.onHome = home != null && near(home, s.pos);
            return new Local(start, near, away, checked, later, where);
        }
        /** This order's plan stands: what it takes is gone for the next one, what lies elsewhere is not. */
        void settle(Local own, Planner.Ledger here, Planner.Ledger ledger) {
            if (on()) spent(own, here);
            back(own, here, ledger);
        }
        private void spent(Local own, Planner.Ledger here) {
            BlockPos at = home != null ? home : to != null ? to : BlockPos.ZERO;
            gone(own.start.stock, here.stock).forEach((i, n) -> { if (n > 0) spend(i, n, Math.max(0, own.start.checked.getOrDefault(i, 0) - here.checked.getOrDefault(i, 0)), false); else pile(at, new ItemStack(i), -n, false); });
            gone(own.start.coming, here.coming).forEach((i, n) -> { if (n > 0) spend(i, n, 0, true); else pile(at, new ItemStack(i), -n, true); });
        }
        private static void back(Local own, Planner.Ledger here, Planner.Ledger ledger) {
            back(here.stock, ledger.stock, own.start.stock); back(here.checked, ledger.checked, own.start.checked); back(here.coming, ledger.coming, own.start.coming);
            ledger.become(here);
        }
        private static void less(Map<Item, Integer> all, Map<Item, Integer> off) { off.forEach((i, n) -> all.computeIfPresent(i, (k, v) -> Math.max(0, v - n))); }
        /** What was left out of the plan is in the ledger again for the next order. */
        private static void back(Map<Item, Integer> now, Map<Item, Integer> before, Map<Item, Integer> start) { before.forEach((i, n) -> { int out = n - start.getOrDefault(i, 0); if (out > 0) now.merge(i, out, Integer::sum); }); }
        private static Map<Item, Integer> gone(Map<Item, Integer> a, Map<Item, Integer> b) {
            Map<Item, Integer> out = new HashMap<>();
            for (Map<Item, Integer> m : List.of(a, b)) for (Item i : m.keySet()) { int n = a.getOrDefault(i, 0) - b.getOrDefault(i, 0); if (n != 0) out.put(i, n); }
            return out;
        }

        /** Where the goods and machines are that this order has not got here. */
        private void far(Order o, Item item, int need, Planner.Result p, Planner.Ledger all, Planner.Ledger start, List<Planner.Spot> spots, List<Planner.Spot> near, Set<BlockPos> used, Map<Item, Integer> away, Map<Item, BlockPos> where) {
            Map<String, Set<String>> at = new LinkedHashMap<>();
            Set<Item> lack = new LinkedHashSet<>(p.missing.keySet());
            if (!away.isEmpty()) for (Task t : Planner.plan(o.id, item, need, o.minGrade, all.copy(), near, new java.util.HashSet<>(used)).tasks)
                for (ItemStack s : t.inputs()) if (start.stock.getOrDefault(s.getItem(), 0) < s.getCount()) lack.add(s.getItem());
            lack.add(item);
            for (Item i : lack) if (away.getOrDefault(i, 0) > 0) at.computeIfAbsent(place(where.get(i)), k -> new LinkedHashSet<>()).add(away.get(i) + " " + Planner.name(i));
            StringBuilder b = new StringBuilder();
            at.forEach((k, v) -> b.append(b.isEmpty() ? "" : " ").append(String.join(", ", v)).append(" at ").append(k).append(": too far to carry here."));
            for (var e : p.noMachine.entrySet()) for (Planner.Spot s : spots) {
                if (here(s.pos) || e.getValue().job() == null || !s.jobs.contains(e.getValue().job().id())) continue;
                b.append(b.isEmpty() ? "" : " ").append("The ").append(s.type.display).append(" at ").append(place(s.pos)).append(" makes ").append(Planner.name(e.getKey())).append(": order it there and bring it here.");
                break;
            }
            if (!b.isEmpty() && !driving && Share.on() && lv.dimension() == Level.OVERWORLD) b.append(" A hired Manager on automatic sends such goods by truck, for a fee.");
            if (!b.isEmpty()) AWAY.put(o.id, b.toString());
        }
    }

    static String words(Order o, String words) { String a = AWAY.get(o.id); return a == null ? words : words.isEmpty() ? a : words + " " + a; }

    /** All finished parts are at a place nobody walks to from the crate: say where. "" = fine. */
    static String finished(OrderManager om, ServerLevel lv, UUID owner, Item item, BlockPos to) {
        if (to == null || lv == null) return "";
        BlockPos far = null;
        for (IndustrialHands n : hands(lv, owner)) if (n.stack.is(item)) return "";
        for (var r : Triggers.robotsOf(lv.getServer(), owner)) if (r.level() == lv && r.carriedAll().stream().anyMatch(s -> s.is(item)) && walk(lv, owner, to, r.blockPosition())) return "";
        for (Lot l : lots(om, lv, owner)) if (!l.crate && l.stack.is(item) && !net.indcomplex.managerbuy.Supplies.isImport(l.stack)) { if (walk(lv, owner, to, l.at)) return ""; if (far == null) far = l.at; }
        return far == null ? "" : "The finished parts are at " + place(far) + " and the crate is at " + Where.at(to) + ", too far to carry. Put a shipping crate there or bring the parts";
    }
    record IndustrialHands(BlockPos at, ItemStack stack) {}
    static List<IndustrialHands> hands(ServerLevel lv, UUID owner) {
        List<IndustrialHands> out = new ArrayList<>();
        for (var n : Triggers.workersOf(lv.getServer(), owner)) if (n.level() == lv && !n.getMainHandItem().isEmpty()) out.add(new IndustrialHands(n.blockPosition(), n.getMainHandItem()));
        return out;
    }
}
