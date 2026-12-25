/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.orders;

import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Snapshot in, task list out: from the finished part back to raw material. Touches nothing in the world. */
final class Planner {
    private Planner() {}

    /** No robot makes these, not even as a step on the way. */
    static final Set<String> FORBIDDEN = Set.of("indcomplex:manpads_missile", "indcomplex:manpads", "indcomplex:sam_launcher", "indcomplex:radar_dish");
    static boolean forbidden(Item i) { return FORBIDDEN.contains(Prices.idOf(i)); }

    private static Map<Item, List<Job>> makers;
    static List<Job> jobsFor(Item item) {
        if (makers == null) {
            Map<Item, List<Job>> m = new HashMap<>();
            for (Job j : Jobs.all()) if (!Jobs.SIDE.contains(j.id()) && (j.kind() != MachineType.Kind.ROLL || net.indcomplex.core.Lanes.on("platemill"))) m.computeIfAbsent(j.output().get(), k -> new ArrayList<>()).add(j);
            for (List<Job> l : m.values()) l.sort(Comparator.comparingInt(Job::minTier).thenComparingDouble(j -> (double) j.ticks() / j.outCount()));
            makers = m;
        }
        return makers.getOrDefault(item, List.of());
    }
    static boolean makeable(Item item) { return !forbidden(item) && !jobsFor(item).isEmpty(); }

    /** One usable machine. */
    static final class Spot {
        BlockPos pos;
        MachineType type;
        int insert;                 // level of the insert in its slot, 0 = none
        boolean precision, luck;    // grade: kit fitted / can roll one better
        int baseGrade;
        boolean busy, reachable;
        final Set<String> jobs = new HashSet<>();                 // jobs it has on its list and that fit
        final Map<String, String> deny = new HashMap<>();         // job -> why this owner may not run it here
        final Map<Item, Integer> stock = new HashMap<>();
        int bestGrade() { return Math.max(0, baseGrade - (precision ? 1 : 0) - (luck ? 1 : 0)); }
    }

    /** Material: what is really there, and what claimed tasks are about to make. */
    static final class Ledger {
        final Map<Item, Integer> stock = new HashMap<>(), coming = new HashMap<>();
        final Map<Item, Integer> checked = new HashMap<>();   // how many of the stock are inspected wafers
        final int[] inserts = new int[4];        // spare inserts in chests by level 1..3
        boolean smt;
        Ledger copy() {
            Ledger l = new Ledger();
            l.stock.putAll(stock); l.coming.putAll(coming); l.checked.putAll(checked); System.arraycopy(inserts, 0, l.inserts, 0, 4);
            l.smt = smt;
            return l;
        }
        void become(Ledger o) { stock.clear(); stock.putAll(o.stock); coming.clear(); coming.putAll(o.coming); checked.clear(); checked.putAll(o.checked); }
        static int take(Map<Item, Integer> m, Item i, int n) {
            int have = m.getOrDefault(i, 0), t = Math.max(0, Math.min(have, n));
            if (t > 0) m.put(i, have - t);
            return t;
        }
        boolean insert(int level) { for (int l = level; l <= 3; l++) if (inserts[l] > 0) return true; return false; }
    }

    static final class Result {
        final List<Task> tasks = new ArrayList<>();
        final Map<Item, Integer> missing = new LinkedHashMap<>();   // raw material to bring
        final Set<String> problems = new LinkedHashSet<>();
        final Map<Item, NoMachine> noMachine = new LinkedHashMap<>();   // for the words only
        String waiting = "";
        private final Set<BlockPos> taken = new HashSet<>();
        boolean clean() { return missing.isEmpty() && problems.isEmpty(); }
        private void add(Result o) {
            tasks.addAll(o.tasks);
            o.missing.forEach((k, v) -> missing.merge(k, v, Integer::sum));
            problems.addAll(o.problems);
            noMachine.putAll(o.noMachine);
            taken.addAll(o.taken);
            if (waiting.isEmpty()) waiting = o.waiting;
        }
        String note() {
            List<String> out = new ArrayList<>(problems);
            missing.forEach((item, n) -> out.add("Need " + n + " more " + name(item) + (jobsFor(item).isEmpty() ? " (no machine makes it)" : "")));
            if (out.isEmpty()) return waiting;
            return String.join("; ", out.subList(0, Math.min(3, out.size()))) + (out.size() > 3 ? "; and " + (out.size() - 3) + " more" : "");
        }
    }

    /** A step no machine here can do: the job, how many, the line it put in problems, and what hangs under it. */
    record NoMachine(Job job, int n, String line, Set<Item> under, Set<String> underLines) {}

    static String name(Item i) { return Prices.nice(Prices.idOf(i)); }

    /** Make {@code n} of the item. Machines it hands a task are added to {@code used}. */
    static Result plan(int order, Item item, int n, int minGrade, Ledger ledger, List<Spot> spots, Set<BlockPos> used) {
        Result r = new Result();
        r.taken.addAll(used);
        make(order, item, n, minGrade, ledger, spots, new HashSet<>(), r);
        used.addAll(r.taken);
        return r;
    }

    private static void make(int order, Item item, int n, int minGrade, Ledger ledger, List<Spot> spots, Set<Item> path, Result r) {
        if (forbidden(item)) { r.problems.add("Robots never make " + name(item)); return; }
        if (net.indcomplex.chips.ChipJobs.byHandOnly(item) && !net.indcomplex.core.Lanes.on("robots")) { r.problems.add("Chip orders need the wafer inspection done by hand"); return; }
        List<Job> jobs = path.size() > 8 ? List.of() : jobsFor(item).stream().filter(j -> allowedInputs(j, path, item)).toList();
        if (!path.isEmpty()) jobs = jobs.stream().filter(j -> j.kind() != MachineType.Kind.ROLL || spots.stream().anyMatch(s -> s.jobs.contains(j.id()) && !s.deny.containsKey(j.id()))).toList();
        if (jobs.isEmpty()) { r.missing.merge(item, n, Integer::sum); return; }
        List<Job> own = jobs.stream().filter(j -> net.indcomplex.chips.FabLane.planned(j.id(), net.indcomplex.chips.FabLane.on(),
                id -> spots.stream().anyMatch(s -> s.jobs.contains(id) && !s.deny.containsKey(id)), id -> held(ledger, id))).toList();
        if (!own.isEmpty()) jobs = own;
        if (ledger.smt && held(ledger, "logic_chip") > 0) jobs = jobs.stream().sorted(java.util.Comparator.comparing((Job j) -> !j.id().equals("circuit_board_smt"))).toList();
        Result best = null;
        Ledger bestLedger = null;
        for (Job j : jobs) {
            Ledger trial = ledger.copy();
            Result t = new Result();
            t.taken.addAll(r.taken);
            run(order, item, j, n, minGrade, trial, spots, path, t);
            if (best == null || score(t) < score(best)) { best = t; bestLedger = trial; }
            if (t.clean()) break;
        }
        ledger.become(bestLedger);
        r.add(best);
    }

    private static int held(Ledger l, String path) {
        int n = 0;
        for (var m : List.of(l.stock, l.coming)) for (var e : m.entrySet()) if (Prices.idOf(e.getKey()).equals("indcomplex:" + path)) n += e.getValue();
        return n;
    }

    private static int score(Result r) { return r.problems.size() * 1000 + r.missing.size(); }

    /** A job that needs itself (or a forbidden part) is no way to make anything. */
    private static boolean allowedInputs(Job j, Set<Item> path, Item out) {
        for (Job.Input in : j.inputs()) if (accepted(in, path, out).isEmpty()) return false;
        return true;
    }

    private static List<Item> accepted(Job.Input in, Set<Item> path, Item out) {
        List<Item> l = new ArrayList<>();
        for (ItemStack s : in.ingredient().getItems()) if (s.getItem() != out && !path.contains(s.getItem()) && !forbidden(s.getItem())) l.add(s.getItem());
        return l;
    }

    private static void add(List<ItemStack> l, Item item, int count) {
        for (int max = new ItemStack(item).getMaxStackSize(); count > 0; count -= max) l.add(new ItemStack(item, Math.min(count, max)));
    }

    private static void run(int order, Item item, Job job, int n, int minGrade, Ledger ledger, List<Spot> spots, Set<Item> path, Result r) {
        int sets = (n + job.outCount() - 1) / job.outCount();
        List<Spot> able = new ArrayList<>(), free = new ArrayList<>();
        String deny = null;
        boolean wrongGrade = false, busy = false, far = false;
        for (Spot s : spots) {
            if (!s.jobs.contains(job.id())) continue;
            String why = s.deny.get(job.id());
            if (why != null) { deny = why; continue; }
            // every clean room marks its medicine, whatever its quality kit (PharmaOrders)
            if (minGrade >= 0 && !net.indcomplex.economy.PharmaOrders.medicine(job.id()) && !net.indcomplex.economy.FabMade.job(job) && (!job.graded() || s.bestGrade() > minGrade)) { wrongGrade = true; continue; }
            able.add(s);
            if (s.busy || r.taken.contains(s.pos)) busy = true;
            else if (!s.reachable) far = true;
            else free.add(s);
        }
        if (able.isEmpty()) {
            if (deny != null) r.problems.add(deny);
            else if (wrongGrade) r.problems.add(name(item) + " needs grade " + "ABC".charAt(Math.min(2, minGrade)) + ": no precision kit or good enough machine");
            else r.problems.add("No machine of yours makes " + name(item) + ": needs a " + types(job));
        }
        int level = job.insertLevel();
        if (level > 0 && !able.isEmpty() && !ledger.insert(level)) {
            free.removeIf(s -> s.insert < level);
            if (able.stream().noneMatch(s -> s.insert >= level))
                r.problems.add("Needs a " + (level == 1 ? "carbide" : level == 2 ? "ceramic" : "CBN") + " insert in a supply chest");
        }
        // prefer the better-graded machine, then one that already holds some stock
        free.sort(Comparator.comparingInt((Spot s) -> minGrade >= 0 ? s.bestGrade() : 0).thenComparingInt(s -> s.stock.isEmpty() ? 1 : 0));

        int ready = sets;                        // sets whose material is really there
        List<Item> picks = new ArrayList<>();
        path.add(item);
        Set<Item> had = new HashSet<>(r.missing.keySet());
        Set<String> said = new HashSet<>(r.problems);
        for (Job.Input in : job.inputs()) {
            int want = in.count() * sets, got = 0, later = 0;
            List<Item> ok = accepted(in, path, item);
            if (ok.isEmpty()) { r.problems.add("No way to make " + name(item)); path.remove(item); return; }
            if (wantsInspected(in)) {   // a die tray takes only wafers that passed the CMM Quality Lab
                Item w = ok.get(0);
                got = Ledger.take(ledger.checked, w, want);
                Ledger.take(ledger.stock, w, got);
                ready = Math.min(ready, got / in.count());
                later = Ledger.take(ledger.coming, w, want - got);
                int raw = Ledger.take(ledger.stock, w, want - got - later);
                if (want > got) inspect(order, w, raw, spots, r);
                if (want - got - later - raw > 0) make(order, w, want - got - later - raw, -1, ledger, spots, path, r);
                picks.add(w);
                continue;
            }
            Item pick = null;
            for (Item a : ok) {
                int t = Ledger.take(ledger.stock, a, want - got);
                if (t > 0 && pick == null) pick = a;
                got += t;
            }
            ready = Math.min(ready, got / in.count());
            for (Item a : ok) later += Ledger.take(ledger.coming, a, want - got - later);
            if (pick == null) pick = ok.stream().filter(Planner::makeable).findFirst().orElse(ok.get(0));
            picks.add(pick);
            if (want - got - later > 0) make(order, pick, want - got - later, -1, ledger, spots, path, r);
        }
        path.remove(item);
        if (able.isEmpty() && deny == null && !wrongGrade) {
            Set<Item> under = new HashSet<>(r.missing.keySet());
            Set<String> lines = new HashSet<>(r.problems);
            under.removeAll(had);
            lines.removeAll(said);
            r.noMachine.put(item, new NoMachine(job, n, "No machine of yours makes " + name(item) + ": needs a " + types(job), under, lines));
        }

        free.removeIf(s -> r.taken.contains(s.pos));   // the steps before this one may have taken a machine
        if (free.isEmpty()) {
            if (!able.isEmpty() && r.waiting.isEmpty()) r.waiting = busy ? "Waiting for a free " + able.get(0).type.display
                    : far ? "No free robot near the " + able.get(0).type.display : "";
            return;
        }
        int most = 1;
        for (Job.Input in : job.inputs()) most = Math.max(most, in.count());
        int cap = Math.max(1, 64 / most), split = Math.min(free.size(), Math.max(0, ready));
        for (int i = 0, left = ready; i < split && left > 0; i++) {
            Spot s = free.get(i);
            int take = Math.min(cap, (left + split - i - 1) / (split - i));
            left -= take;
            List<ItemStack> in = new ArrayList<>();
            for (int k = 0; k < job.inputs().size(); k++) add(in, picks.get(k), job.inputs().get(k).count() * take);
            r.tasks.add(new Task(order + ":" + job.id() + ":" + s.pos.asLong(), order, job.id(), s.pos, take, in, level, job.result()));
            r.taken.add(s.pos);
        }
    }

    private static boolean wantsInspected(Job.Input in) {
        ItemStack[] s = in.ingredient().getItems();
        return s.length > 0 && Boolean.TRUE.equals(s[0].get(net.indcomplex.machine.Machines.INSPECTED.get()));
    }

    static final String NO_LAB = "No CMM Quality Lab of yours to inspect the wafers: put one on your lot";

    /** Hands {@code n} wafers to a free lab (n = 0: only says it when there is no lab at all). */
    private static void inspect(int order, Item item, int n, List<Spot> spots, Result r) {
        List<Spot> labs = spots.stream().filter(s -> s.type == MachineType.QUALITY_LAB).toList();
        if (labs.isEmpty()) { r.problems.add(NO_LAB); return; }
        if (labs.stream().noneMatch(x -> x.reachable)) { r.problems.add("Your CMM Quality Lab isn't assigned to your robot: click the robot with the Task Tablet, then the lab"); return; }
        if (n <= 0) return;
        Spot s = labs.stream().filter(x -> !x.busy && x.reachable && !r.taken.contains(x.pos)).findFirst().orElse(null);
        if (s == null) { if (r.waiting.isEmpty()) r.waiting = "Waiting for a free CMM Quality Lab"; return; }
        Job job = net.indcomplex.machine.Jobs.get(net.indcomplex.machine.Jobs.INSPECT + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item));
        int take = Math.min(64, n);
        List<ItemStack> in = new ArrayList<>();
        add(in, item, take);
        r.tasks.add(new Task(order + ":" + job.id() + ":" + s.pos.asLong(), order, job.id(), s.pos, take, in, 0, job.result()));
        r.taken.add(s.pos);
    }

    static String types(Job j) {
        List<String> out = new ArrayList<>();
        for (MachineType t : MachineType.values()) if (Jobs.forMachine(t).contains(j)) out.add(t.display);
        return out.isEmpty() ? "machine that is not there any more" : String.join(" or ", out.subList(0, Math.min(2, out.size())));
    }
}
