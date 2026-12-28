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
    static final Set<String> FORBIDDEN = Set.of("indcomplex:manpads_missile", "indcomplex:manpads");
    static boolean forbidden(Item i) { return FORBIDDEN.contains(Prices.idOf(i)); }

    private static Map<Item, List<Job>> makers;
    static List<Job> jobsFor(Item item) {
        if (makers == null) {
            Map<Item, List<Job>> m = new HashMap<>();
            for (Job j : Jobs.all()) if (!Jobs.SIDE.contains(j.id()) && !Jobs.LEGACY.contains(j.id()) && (j.kind() != MachineType.Kind.ROLL || net.indcomplex.core.Lanes.on("platemill"))) m.computeIfAbsent(j.output().get(), k -> new ArrayList<>()).add(j);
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
        boolean busy, reachable, soon;   // soon = it really runs an order's step now and is free after it (Share.soon)
        boolean crew;               // 0421: a hired worker runs it and a colleague carries: several sets can go in at once
        boolean onHome;             // true when this machine is in the current order's own facility/yard
        final Set<String> jobs = new HashSet<>();                 // jobs it has on its list and that fit
        final Map<String, String> deny = new HashMap<>();         // job -> why this owner may not run it here
        final Map<Item, Integer> stock = new HashMap<>();
        final List<ItemStack> stockStacks = new ArrayList<>();
        Map<Item, Integer> around;   // 043 share: what lies where this machine's crew can walk to; null = everything does
        int bestGrade() { return Math.max(0, baseGrade - (precision ? 1 : 0) - (luck ? 1 : 0)); }
    }

    /** Material: what is really there, and what claimed tasks are about to make. */
    static final class Ledger {
        final Map<Item, Integer> stock = new HashMap<>(), coming = new HashMap<>();
        final Map<Item, Integer> checked = new HashMap<>();   // how many of the stock are inspected wafers
        /** 043: pieces a step of this same plan makes more than it needs (a run gives a whole batch): the later steps use them first. */
        final Map<Item, Integer> spare = new HashMap<>();
        final int[] inserts = new int[4];        // spare inserts in chests by level 1..3
        boolean smt;
        Ledger copy() {
            Ledger l = new Ledger();
            l.stock.putAll(stock); l.coming.putAll(coming); l.checked.putAll(checked); l.spare.putAll(spare); System.arraycopy(inserts, 0, l.inserts, 0, 4);
            l.smt = smt; l.share = share;
            return l;
        }
        // 043 share: a try is taken back by its own changes, not by a copy of the whole stock: a deep product has hundreds of tries
        boolean share;   // several orders wait and a manager plans: one order leaves half of the free machines to the others
        private record Was(Map<Item, Integer> map, Item item, Integer n) {}
        private final List<Was> log = new ArrayList<>();
        private void put(Map<Item, Integer> m, Item i, Integer n) { log.add(new Was(m, i, m.get(i))); if (n == null) m.remove(i); else m.put(i, n); }
        private int pull(Map<Item, Integer> m, Item i, int n) {
            int have = m.getOrDefault(i, 0), t = Math.max(0, Math.min(have, n));
            if (t > 0) put(m, i, have - t);
            return t;
        }
        /** Back to where the log had this length; returns what has to be set to have the try again. */
        private List<Was> back(int mark) {
            List<Was> again = new ArrayList<>();
            for (int i = mark; i < log.size(); i++) again.add(new Was(log.get(i).map, log.get(i).item, log.get(i).map.get(log.get(i).item)));
            for (int i = log.size() - 1; i >= mark; i--) { Was w = log.remove(i); if (w.n == null) w.map.remove(w.item); else w.map.put(w.item, w.n); }
            return again;
        }
        void become(Ledger o) { stock.clear(); stock.putAll(o.stock); coming.clear(); coming.putAll(o.coming); checked.clear(); checked.putAll(o.checked); spare.clear(); spare.putAll(o.spare); }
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
        final Map<Item, Integer> makes = new LinkedHashMap<>(), takes = new LinkedHashMap<>();   // 043 share: parts to be made, the deepest first, and what comes out of the stock
        String waiting = "";
        private final Set<BlockPos> taken = new HashSet<>();
        boolean clean() { return missing.isEmpty() && problems.isEmpty(); }
        private void add(Result o) {
            tasks.addAll(o.tasks);
            o.missing.forEach((k, v) -> missing.merge(k, v, Integer::sum));
            problems.addAll(o.problems);
            noMachine.putAll(o.noMachine);
            o.makes.forEach((k, v) -> makes.merge(k, v, Integer::sum));
            o.takes.forEach((k, v) -> takes.merge(k, v, Integer::sum));
            taken.addAll(o.taken);
            if (waiting.isEmpty()) waiting = o.waiting;
        }
        String note() {
            List<String> out = new ArrayList<>(problems);
            missing.forEach((item, n) -> out.add("Need " + n + " more " + name(item)));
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
        ledger.spare.clear();   // one order never leans on what another order would have left over
        tries = 0;
        ledger.log.clear();
        make(order, item, n, minGrade, ledger, spots, new HashSet<>(), r);
        ledger.log.clear();
        used.addAll(r.taken);
        return r;
    }

    // 043 share: below
    static int DEEPEST = Integer.MAX_VALUE;   // only the self-check sets it: 8 was the old stop that called Silicon Ingot a raw material
    static final int MOST_TRIES = 6000;       // after so many jobs looked at, the first way that fits is taken
    static int tries;

    private static List<Spot> knownFor;
    private static Set<String> run = Set.of();     // jobs one of these machines may do
    private static Set<Item> whole = Set.of();     // items these machines make all the way from raw material, and raw material itself
    private static void know(List<Spot> spots) {
        if (knownFor == spots && !spots.isEmpty()) return;
        Set<String> can = new HashSet<>();
        for (Spot s : spots) for (String j : s.jobs) if (!s.deny.containsKey(j) && (!Jobs.SITE.contains(j) || s.reachable && net.indcomplex.chips.FabSite.on())) can.add(j);   // on-site supplies: only where somebody works, as in make()
        Set<Item> ok = new HashSet<>();
        for (boolean more = true; more; ) {
            more = false;
            for (Job j : Jobs.all()) {
                Item out = j.output().get();
                if (!can.contains(j.id()) || ok.contains(out) || !jobsFor(out).contains(j)) continue;
                boolean all = true;
                for (Job.Input in : j.inputs()) {
                    boolean one = false;
                    for (ItemStack s : in.ingredient().getItems()) one |= raw(s.getItem(), can) || ok.contains(s.getItem());
                    all &= one;
                }
                if (all) more |= ok.add(out);
            }
        }
        run = can; whole = ok; knownFor = spots;
    }

    /** No job makes it, or only an on-site job nobody here works at: it is bought. */
    private static boolean raw(Item i, Set<String> can) { return jobsFor(i).stream().allMatch(j -> Jobs.SITE.contains(j.id()) && !can.contains(j.id())); }

    private static List<Job> useful(List<Job> jobs, List<Spot> spots) {
        if (jobs.size() < 2) return jobs;
        know(spots);
        List<Job> mine = jobs.stream().filter(j -> run.contains(j.id())).toList();
        return mine.stream().anyMatch(j -> j.inputs().stream().allMatch(in -> java.util.Arrays.stream(in.ingredient().getItems())
                .anyMatch(s -> raw(s.getItem(), run) || whole.contains(s.getItem())))) ? mine : jobs;
    }

    private static void make(int order, Item item, int n, int minGrade, Ledger ledger, List<Spot> spots, Set<Item> path, Result r) {
        if (forbidden(item)) { r.problems.add("Robots never make " + name(item)); return; }
        if (net.indcomplex.chips.ChipJobs.byHandOnly(item) && !net.indcomplex.core.Lanes.on("robots")) { r.problems.add("Chip orders need the wafer inspection done by hand"); return; }
        List<Job> jobs = path.size() > DEEPEST ? List.of() : jobsFor(item).stream().filter(j -> allowedInputs(j, path, item)).toList();
        if (!path.isEmpty()) jobs = jobs.stream().filter(j -> j.kind() != MachineType.Kind.ROLL || spots.stream().anyMatch(s -> s.jobs.contains(j.id()) && !s.deny.containsKey(j.id()))).toList();
        // 043: a fab supply is made on site where somebody works the machine for it; else it is bought as before
        if (!path.isEmpty()) jobs = jobs.stream().filter(j -> !Jobs.SITE.contains(j.id()) || net.indcomplex.chips.FabSite.on()
                && worked(j, spots)).toList();
        // 0421: worked on site, it is not left to a lathe, press brake or oven nobody works at: that plan would only wait
        if (minGrade < 0) {
            List<Job> now = jobs.stream().filter(j -> worked(j, spots)).toList();
            if (now.stream().anyMatch(j -> Jobs.SITE.contains(j.id()))) jobs = now;
        }
        if (jobs.isEmpty()) { r.missing.merge(item, n, Integer::sum); return; }
        List<Job> own = jobs.stream().filter(j -> net.indcomplex.chips.FabLane.planned(j.id(), net.indcomplex.chips.FabLane.on(),
                id -> spots.stream().anyMatch(s -> s.reachable && s.jobs.contains(id) && !s.deny.containsKey(id)), id -> held(ledger, id))).toList();
        if (!own.isEmpty()) jobs = own;
        if (ledger.smt && held(ledger, "logic_chip") > 0) jobs = jobs.stream().sorted(java.util.Comparator.comparing((Job j) -> !j.id().equals("circuit_board_smt"))).toList();
        jobs = useful(jobs, spots);
        Result best = null;
        List<Ledger.Was> again = null;   // the changes of the best try; null = they stand
        int mark = ledger.log.size();
        for (Job j : jobs) {
            if (best != null) {
                if (tries > MOST_TRIES) break;
                List<Ledger.Was> undone = ledger.back(mark);
                if (again == null) again = undone;
            }
            Result t = new Result();
            t.taken.addAll(r.taken);
            tries++;
            run(order, item, j, n, minGrade, ledger, spots, path, t);
            if (best == null || score(t) < score(best)) { best = t; again = null; }
            if (t.clean()) break;
        }
        if (again != null) { ledger.back(mark); for (Ledger.Was w : again) ledger.put(w.map(), w.item(), w.n()); }
        r.add(best);
    }

    /** Somebody works at a machine for this job, or a robot reaches one. */
    private static boolean worked(Job j, List<Spot> spots) {
        return spots.stream().anyMatch(s -> s.reachable && s.jobs.contains(j.id()) && !s.deny.containsKey(j.id()));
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
        // 043 share: prefer reachable machines in this order's own facility/yard (even if awaiting a local insert) before sending work by truck to another yard
        boolean hasHome = able.stream().anyMatch(s -> s.onHome && s.reachable && (s.soon || r.taken.contains(s.pos) || !s.busy));
        if (hasHome) free.removeIf(s -> !s.onHome);
        List<Spot> pool = hasHome ? able.stream().filter(s -> s.onHome).toList() : able;
        int level = job.insertLevel();
        if (level > 0 && !pool.isEmpty() && !ledger.insert(level)) {
            free.removeIf(s -> s.insert < level);
            if (pool.stream().noneMatch(s -> s.insert >= level))
                r.problems.add("Needs a " + (level == 1 ? "carbide" : level == 2 ? "ceramic" : "CBN") + " insert in a supply chest");
        }
        // 043 share: a machine without an insert, and with no spare one in its yard, keeps no step from a machine that has one
        List<Spot> cuts = level == 0 ? pool : pool.stream().filter(s -> s.insert >= level || ledger.insert(level) && spare(s, level)).toList();
        if (cuts.isEmpty()) cuts = pool;   // the only spare insert lies in another yard: it is driven like the material
        else if (cuts.size() < pool.size()) free.retainAll(cuts);
        // 043 share: no truck for goods that a machine beside them takes as soon as it is free
        int close = cuts.stream().filter(s -> s.around != null && s.reachable && (s.soon || r.taken.contains(s.pos) || !s.busy)).mapToInt(s -> far(s, job)).min().orElse(99);
        free.removeIf(s -> s.around != null && far(s, job) > close);
        // prefer the better-graded machine, then same-facility machine, then local stock, then one that already holds some stock
        free.sort(Comparator.comparingInt((Spot s) -> minGrade >= 0 ? s.bestGrade() : 0)
                .thenComparingInt(s -> s.onHome ? 0 : 1)
                .thenComparingInt(s -> far(s, job))
                .thenComparingInt(s -> s.stock.isEmpty() ? 1 : 0));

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
                got = ledger.pull(ledger.checked, w, want);
                ledger.pull(ledger.stock, w, got);
                if (got > 0) r.takes.merge(w, got, Integer::sum);
                ready = Math.min(ready, got / in.count());
                later = ledger.pull(ledger.coming, w, want - got);
                int raw = ledger.pull(ledger.stock, w, want - got - later);
                if (want > got) inspect(order, w, raw, spots, r);
                if (want - got - later - raw > 0) make(order, w, want - got - later - raw, -1, ledger, spots, path, r);
                picks.add(w);
                continue;
            }
            Item pick = null;
            for (Item a : ok) {
                int t = ledger.pull(ledger.stock, a, want - got);
                if (t > 0 && pick == null) pick = a;
                got += t;
                if (t > 0) r.takes.merge(a, t, Integer::sum);
            }
            ready = Math.min(ready, got / in.count());
            for (Item a : ok) later += ledger.pull(ledger.coming, a, want - got - later);
            for (Item a : ok) later += ledger.pull(ledger.spare, a, want - got - later);
            if (pick == null) pick = ok.stream().filter(Planner::makeable).findFirst().orElse(ok.get(0));
            picks.add(pick);
            if (want - got - later > 0) make(order, pick, want - got - later, -1, ledger, spots, path, r);
        }
        path.remove(item);
        if (sets * job.outCount() > n) ledger.put(ledger.spare, item, ledger.spare.getOrDefault(item, 0) + sets * job.outCount() - n);
        r.makes.merge(item, n, Integer::sum);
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
        int cap = Math.max(1, 64 / most), split = Math.min(ledger.share ? (free.size() + 1) / 2 : free.size(), Math.max(0, ready));
        for (int i = 0, left = ready; i < split && left > 0; i++) {
            Spot s = free.get(i);
            int take = Math.min(s.crew && Jobs.SITE.contains(job.id()) ? Math.max(cap, crewSets(job)) : cap, (left + split - i - 1) / (split - i));
            left -= take;
            List<ItemStack> in = new ArrayList<>();
            for (int k = 0; k < job.inputs().size(); k++) add(in, picks.get(k), job.inputs().get(k).count() * take);
            r.tasks.add(new Task(order + ":" + job.id() + ":" + s.pos.asLong(), order, job.id(), s.pos, take, in, level, job.result()));
            r.taken.add(s.pos);
        }
    }

    /** 0421: how many sets of an on-site job a crew's machine holds at once, a slot of each part left free (imported and own pieces do not stack). Epoxy (42 coal) went in one by one before, each with its own walks. */
    private static int crewSets(Job job) {
        int room = net.indcomplex.machine.ProductionMachineBlockEntity.STOCK.length - job.inputs().size();
        for (int n = 8; n > 1; n--) {
            int slots = 0;
            for (Job.Input in : job.inputs()) slots += (in.count() * n + 63) / 64;
            if (slots <= room) return n;
        }
        return 1;
    }

    /** 043 share: a good enough spare insert lies where this machine's crew can walk to. */
    private static boolean spare(Spot s, int level) {
        return s.around == null || s.around.entrySet().stream().anyMatch(e -> e.getValue() > 0 && e.getKey() instanceof net.indcomplex.machine.MachineItems.InsertItem i && i.level >= level);
    }

    /** 043 share: how many of the job's inputs would have to be driven to this machine. */
    private static int far(Spot s, Job job) {
        if (s.around == null) return 0;
        int n = 0;
        for (Job.Input in : job.inputs()) {
            int have = 0;
            for (ItemStack x : in.ingredient().getItems()) have += s.around.getOrDefault(x.getItem(), 0);
            if (have < in.count()) n++;
        }
        return n;
    }

    static boolean wantsInspected(Job.Input in) {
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
