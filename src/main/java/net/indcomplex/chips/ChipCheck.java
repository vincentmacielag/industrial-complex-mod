/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chips;

import net.indcomplex.core.Checks;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/**
 * "/indc check chips": every job's inputs exist and have a price, every fab machine needs power and runs every one of its jobs,
 * a die tray refuses a wafer nobody inspected, and the CMM Quality Lab inspects one. Uses empty air high up and clears it again.
 */
final class ChipCheck {
    private ChipCheck() {}

    static final List<MachineType> FAB = List.of(MachineType.CRYSTAL_PULLER, MachineType.WAFER_LINE, MachineType.LITHOGRAPHY_CELL,
            MachineType.PROCESS_CLUSTER, MachineType.ASSEMBLY_TEST_LINE);

    static void register() { Checks.add("chips", ChipCheck::run); }

    private static String key(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()).toString(); }

    private static void prices(Checks.Report r) {
        List<String> ids = new ArrayList<>();
        for (MachineType t : FAB) for (Job j : Jobs.forMachine(t)) ids.add(j.id());
        ids.addAll(List.of("quartz_crucible", "sputter_target", "lead_frame", "package_substrate", "circuit_board_smt"));
        for (String id : ids) {
            Job j = Jobs.get(id);
            if (!r.check("job exists: " + id, j != null)) continue;
            for (Job.Input in : j.inputs()) {
                ItemStack[] alt = in.ingredient().getItems();
                boolean ok = alt.length > 0 && alt[0].getItem() != Items.AIR && !alt[0].is(Items.BARRIER);
                r.check("input exists and is priced for " + id, ok && Prices.priced(key(alt[0])), ok ? alt[0] : "nothing");
            }
            String out = BuiltInRegistries.ITEM.getKey(j.output().get()).toString();
            r.check("output is priced: " + id, Prices.priced(out), out);
        }
        for (var f : ChipJobs.FAMILIES) {
            String chip = "indcomplex:" + ChipJobs.chipId(f.id());
            if (Prices.priced(chip)) net.indcomplex.IndComplex.LOG.info("CHECK chips price {} {}", chip, Prices.base(chip));
        }
    }

    /** A robot's plan for a chip order: the reason, no work and nothing fetched. The planner is package private, so by reflection. */
    private static void robots(Checks.Report r) {
        try {
            Class<?> planner = Class.forName("net.indcomplex.orders.Planner"), ledger = Class.forName("net.indcomplex.orders.Planner$Ledger");
            var made = ledger.getDeclaredConstructor();
            made.setAccessible(true);
            var plan = Arrays.stream(planner.getDeclaredMethods()).filter(m -> m.getName().equals("plan")).findFirst().orElseThrow();
            plan.setAccessible(true);
            for (String id : new String[]{"logic_die_tray", "logic_chip", "ai_chip"}) {
                Object res = plan.invoke(null, 1, ChipJobs.lookup(id), 4, -1, made.newInstance(), new ArrayList<>(), new HashSet<BlockPos>());
                var problems = res.getClass().getDeclaredField("problems");
                var tasks = res.getClass().getDeclaredField("tasks");
                problems.setAccessible(true);
                tasks.setAccessible(true);
                String said = String.valueOf(problems.get(res));
                String want = net.indcomplex.core.Lanes.on("robots") ? "No machine of yours makes" : "Chip orders need the wafer inspection done by hand";
                r.check("robots without machines plan nothing for " + id + " and say why", said.contains(want)
                        && ((Collection<?>) tasks.get(res)).isEmpty(), said);
            }
        } catch (ReflectiveOperationException e) {
            r.check("the robots' planner can be asked", false, e);
        }
    }

    private static void run(Checks.Report r) {
        if (!net.indcomplex.core.Lanes.on("chips")) { r.check("chips are switched off on this server: nothing to check", true); r.done(); return; }
        prices(r);
        robots(r);
        ServerLevel l = r.server.overworld();
        List<BlockPos> at = new ArrayList<>();
        BlockPos base = new BlockPos(2000, 250, 2000);
        for (int i = 0; i <= FAB.size(); i++) {
            BlockPos o = base.offset(i * 32, 0, 0);
            at.add(o);
            force(l, o, true);
        }
        r.after(20, () -> {
            for (int i = 0; i < FAB.size(); i++) r.check("placed " + FAB.get(i).id, DevCommands.place(l, at.get(i), Direction.SOUTH, FAB.get(i)));
            r.check("placed quality lab", DevCommands.place(l, at.get(FAB.size()), Direction.SOUTH, MachineType.QUALITY_LAB));
            ProductionMachineBlockEntity crystal = machine(l, at.get(0));
            if (crystal != null) DevCommands.load(crystal, "polysilicon_rod");
        });
        r.after(25, () -> {   // loss and doubling first: what is in a fab machine is still there, once, after save and load
            ProductionMachineBlockEntity be = machine(l, at.get(1));
            if (!r.check("a wafer line to save and load", be != null)) return;
            DevCommands.load(be, "silicon_wafer");
            String before = contents(be);
            var tag = be.saveWithoutMetadata(l.registryAccess());
            clear(be);
            be.loadWithComponents(tag, l.registryAccess());
            r.check("a fab machine keeps its items over save and load", !before.isEmpty() && before.equals(contents(be)), before + "/ " + contents(be));
            be.remoteStop();
            clear(be);
        });
        r.after(30, () -> {
            ProductionMachineBlockEntity crystal = machine(l, at.get(0));
            r.check("a fab machine without power says so", crystal != null && crystal.status() == ProductionMachineBlockEntity.Status.NO_POWER,
                    crystal == null ? "no machine" : crystal.status());
            Chips.powerFree = true;
        });
        int longest = 40;
        for (int i = 0; i < FAB.size(); i++) {
            BlockPos o = at.get(i);
            MachineType type = FAB.get(i);
            int step = 40;
            for (Job j : Jobs.forMachine(FAB.get(i))) {
                if (FabLane.held(j.id())) continue;
                r.after(step, () -> {
                    DevCommands.place(l, o, Direction.SOUTH, type);   // a fresh machine: nothing left in work from the job before
                    ProductionMachineBlockEntity be = machine(l, o);
                    if (be != null) DevCommands.load(be, j.id());
                });
                r.after(step + 4, () -> { ProductionMachineBlockEntity be = machine(l, o); if (be != null) be.devFinish(); });
                r.after(step + 8, () -> {
                    ProductionMachineBlockEntity be = machine(l, o);
                    boolean made = false;
                    StringBuilder got = new StringBuilder();
                    if (be != null) {
                        for (int s = ProductionMachineBlockEntity.OUT0; s < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; s++) {
                            ItemStack st = be.inv.getStackInSlot(s);
                            if (st.isEmpty()) continue;
                            got.append(st.getCount()).append(' ').append(key(st)).append(' ');
                            made |= st.getItem() == j.output().get() && st.getCount() >= j.outCount();
                        }
                        got.append(be.status());
                        be.remoteStop();
                    }
                    r.check("machine makes " + j.id(), made, got);
                    if (be != null && net.indcomplex.economy.FabMade.job(j))
                        r.check("marked as made in a fab: " + j.id(), net.indcomplex.economy.FabMade.made(be.inv.getStackInSlot(ProductionMachineBlockEntity.OUT0)),
                                be.inv.getStackInSlot(ProductionMachineBlockEntity.OUT0));
                });
                step += 12;
            }
            longest = Math.max(longest, step);
        }
        int lab = longest + 10;
        r.after(lab, () -> {
            ProductionMachineBlockEntity pack = machine(l, at.get(FAB.size() - 1)), cmm = machine(l, at.get(FAB.size()));
            if (pack == null || cmm == null) return;
            ItemStack wafers = new ItemStack(ChipJobs.lookup("logic_wafer"), 4);
            wafers.set(Machines.GRADE.get(), 1);
            DevCommands.place(l, at.get(FAB.size() - 1), Direction.SOUTH, MachineType.ASSEMBLY_TEST_LINE);
            pack = machine(l, at.get(FAB.size() - 1));
            if (pack == null) return;
            DevCommands.load(pack, "logic_die_tray");
            pack.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[0], wafers.copy());
            clear(cmm);
            cmm.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[0], wafers.copy());
            cmm.toggleRunning();
        });
        int chain = lab + 110, end = ungraded(r, l, at, onSite(r, l, at, chain(r, l, at, chain)));
        r.after(lab + 100, () -> {
            ProductionMachineBlockEntity pack = machine(l, at.get(FAB.size() - 1)), cmm = machine(l, at.get(FAB.size()));
            if (pack != null && cmm != null) {
                r.check("dicing refuses a wafer that was not inspected", pack.status() == ProductionMachineBlockEntity.Status.NO_INPUT, pack.status());
                ItemStack out = cmm.inv.getStackInSlot(ProductionMachineBlockEntity.OUT0);
                r.check("the Quality Lab inspects finished wafers", out.getCount() == 4 && Boolean.TRUE.equals(out.get(Machines.INSPECTED.get())), out);
            }
        });
        r.after(end, () -> {
            Chips.powerFree = false;
            Chips.offForCheck = false;
            for (int i = 0; i < at.size(); i++) {
                BlockPos o = at.get(i);
                ProductionMachineBlockEntity be = machine(l, o);
                if (be != null) { be.remoteStop(); clear(be); }
                MachineType t = i < FAB.size() ? FAB.get(i) : MachineType.QUALITY_LAB;
                for (BlockPos p : Multiblock.cells(o, Direction.SOUTH, t)) l.removeBlock(p, false);
                force(l, o, false);
            }
            r.done();
        });
    }

    /**
     * Loss and doubling over a whole chain, 8 sawn wafers to logic chips. Each step gets exactly one cycle's inputs, the
     * machine is then broken and the next step is fed from what fell out. Last, the switch goes off in the middle of a cycle.
     */
    private static int chain(Checks.Report r, ServerLevel l, List<BlockPos> at, int step) {
        Map<String, ItemStack> held = new LinkedHashMap<>();   // wafers and chips the "player" has between steps
        String[] jobs = {"silicon_wafer", "logic_mask_set", "logic_patterned_wafer", "logic_device_wafer", "logic_wafer", null, "logic_die_tray", "logic_chip"};
        r.after(step, () -> {
            ItemStack s = new ItemStack(ChipJobs.lookup("sawn_wafer"), 8);
            held.put(key(s), s);
        });
        step += 2;
        for (String id : jobs) {
            if (id == null) {   // the inspection in the middle of the chain
                BlockPos o = at.get(FAB.size());
                r.after(step, () -> {
                    ProductionMachineBlockEntity cmm = machine(l, o);
                    ItemStack w = held.remove("indcomplex:logic_wafer");
                    if (cmm == null || w == null) return;
                    cmm.remoteStop();
                    clear(cmm);
                    cmm.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[0], w);
                    cmm.toggleRunning();
                });
                r.after(step + 90, () -> {
                    ProductionMachineBlockEntity cmm = machine(l, o);
                    if (cmm == null) return;
                    String in = contents(cmm);
                    ItemStack out = cmm.inv.getStackInSlot(ProductionMachineBlockEntity.OUT0).copy();
                    r.check("chain: 4 wafers into the lab, the same 4 out, inspected", out.getCount() == 4
                            && Boolean.TRUE.equals(out.get(Machines.INSPECTED.get())) && in.equals(ProductionMachineBlockEntity.OUT0 + ":4 indcomplex:logic_wafer "), in);
                    held.put(key(out), out);
                    cmm.remoteStop();
                    clear(cmm);
                });
                step += 92;
                continue;
            }
            Job j = Jobs.get(id);
            MachineType type = FAB.stream().filter(t -> Jobs.forMachine(t).contains(j)).findFirst().orElse(null);
            if (j == null || type == null) continue;
            BlockPos o = at.get(FAB.indexOf(type));
            r.after(step, () -> start(r, l, o, type, j, held, 1));
            r.after(step + 4, () -> { ProductionMachineBlockEntity be = machine(l, o); if (be != null) be.devFinish(); });
            r.after(step + 8, () -> {
                ProductionMachineBlockEntity be = machine(l, o);
                if (be == null) return;
                be.remoteStop();
                Map<String, Integer> in = new TreeMap<>();
                for (int i = 0; i < be.inv.getSlots(); i++) {
                    ItemStack s = be.inv.getStackInSlot(i);
                    if (!s.isEmpty()) in.merge(key(s), s.getCount(), Integer::sum);
                }
                var box = new net.minecraft.world.phys.AABB(o).inflate(8);
                for (var e : l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)) e.discard();
                l.removeBlock(o, false);   // the machine is broken between two steps
                Map<String, Integer> out = new TreeMap<>();
                for (var e : l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)) {
                    ItemStack s = e.getItem().copy();
                    out.merge(key(s), s.getCount(), Integer::sum);
                    ItemStack had = held.get(key(s));
                    if (had == null) held.put(key(s), s); else had.grow(s.getCount());
                    e.discard();
                }
                String made = BuiltInRegistries.ITEM.getKey(j.output().get()).toString();
                r.check("chain: " + j.id() + " made once, and breaking the machine drops it once",
                        in.equals(Map.of(made, j.outCount())) && out.equals(in), in + " / " + out);
            });
            step += 12;
        }
        r.after(step, () -> {
            Map<String, Integer> now = new TreeMap<>();
            held.forEach((k, s) -> now.put(k, s.getCount()));
            int chips = ChipJobs.FAMILIES.get(0).chips();
            r.check("chain: 8 sawn wafers in; 4 spare wafers, 3 spare die trays and " + chips + " chips out, nothing else",
                    now.equals(Map.of("indcomplex:silicon_wafer", 4, "indcomplex:logic_die_tray", 3, "indcomplex:logic_chip", chips)), now);
        });
        BlockPos o = at.get(1);
        r.after(step + 2, () -> {
            ItemStack s = new ItemStack(ChipJobs.lookup("sawn_wafer"), 16);
            held.clear();
            held.put(key(s), s);
            start(r, l, o, FAB.get(1), Jobs.get("silicon_wafer"), held, 2);
        });
        r.after(step + 6, () -> {
            Chips.offForCheck = true;   // switched off with a cycle in the machine
            ProductionMachineBlockEntity be = machine(l, o);
            if (r.check("switch off: a cycle was in the machine", be != null && be.inProcess())) be.devFinish();
        });
        r.after(step + 12, () -> {
            ProductionMachineBlockEntity be = machine(l, o);
            if (be != null) {
                int sawn = 0, made = 0;
                for (int i = 0; i < be.inv.getSlots(); i++) {
                    ItemStack s = be.inv.getStackInSlot(i);
                    if (s.is(ChipJobs.lookup("sawn_wafer"))) sawn += s.getCount();
                    if (s.is(ChipJobs.lookup("silicon_wafer"))) made += s.getCount();
                }
                r.check("switch off: the cycle in work finishes once, the next one does not start and keeps its wafers",
                        made == 8 && sawn == 8 && !be.inProcess() && be.status() == ProductionMachineBlockEntity.Status.SWITCHED_OFF,
                        made + " made, " + sawn + " left, " + be.status());
                be.remoteStop();
                clear(be);
            }
            Chips.offForCheck = false;
        });
        return step + 16;
    }

    /** 0421: finished wafers without a grade, bought as imports before they were taken off sale: the lab passes them and a die tray is made of them, none lost. */
    private static int ungraded(Checks.Report r, ServerLevel l, List<BlockPos> at, int step) {
        BlockPos o = at.get(FAB.size());
        ItemStack[] passed = {ItemStack.EMPTY};
        r.after(step, () -> {
            DevCommands.place(l, o, Direction.SOUTH, MachineType.QUALITY_LAB);
            ProductionMachineBlockEntity be = machine(l, o);
            if (be == null) return;
            clear(be);
            ItemStack four = net.indcomplex.managerbuy.Supplies.importsForCheck(ChipJobs.lookup("logic_wafer"), 4);
            r.check("bought wafers: a robot or worker brings them to the Quality Lab", be.wantsStock(four));
            be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[0], four);
            be.toggleRunning();
        });
        r.after(step + 4, () -> { ProductionMachineBlockEntity be = machine(l, o); if (be != null && be.inProcess()) be.devFinish(); });
        r.after(step + 8, () -> {
            ProductionMachineBlockEntity be = machine(l, o);
            if (be != null) for (int i = 0; i < be.inv.getSlots(); i++) if (be.inv.getStackInSlot(i).is(ChipJobs.lookup("logic_wafer"))) passed[0] = be.inv.getStackInSlot(i).copy();
            r.check("bought wafers: the Quality Lab passes all four", passed[0].getCount() == 4 && Boolean.TRUE.equals(passed[0].get(Machines.INSPECTED.get())), be == null ? "no lab" : contents(be));
            r.check("bought wafers: a die tray takes them then", Jobs.get("logic_die_tray").inputs().get(0).ingredient().test(passed[0]), passed[0]);
            r.check("bought wafers: they can also be sold", !net.indcomplex.economy.Prices.bids("indcomplex:logic_wafer", net.indcomplex.economy.Bank.day(r.server),
                    net.indcomplex.managerbuy.Supplies.importsForCheck(ChipJobs.lookup("logic_wafer"), 4), "").isEmpty());
            if (be != null) { be.remoteStop(); clear(be); }
        });
        return step + 12;
    }

    /** 0421: each on-site job once, from one imported piece of every part beside unmarked ones; what comes out carries no mark. */
    private static int onSite(Checks.Report r, ServerLevel l, List<BlockPos> at, int step) {
        for (String id : Jobs.SITE) {
            Job j = Jobs.get(id);
            BlockPos o = at.get(FAB.indexOf(FAB.stream().filter(t -> Jobs.forMachine(t).contains(j)).findFirst().orElseThrow()));
            int[] marked = {0};
            r.after(step, () -> {
                DevCommands.place(l, o, Direction.SOUTH, FAB.stream().filter(t -> Jobs.forMachine(t).contains(j)).findFirst().orElseThrow());
                ProductionMachineBlockEntity be = machine(l, o);
                if (be == null) return;
                clear(be);
                int slot = 0;
                for (Job.Input in : j.inputs()) {
                    var item = in.ingredient().getItems()[0].getItem();
                    ItemStack one = net.indcomplex.managerbuy.Supplies.importsForCheck(item, 1);
                    if (net.indcomplex.managerbuy.Supplies.isImport(one)) marked[0]++;
                    be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[slot++], one);
                    for (int n = in.count() - 1; n > 0; n -= 64) be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[slot++], new ItemStack(item, Math.min(64, n)));
                }
                be.selectJob(be.jobs().indexOf(j));
                be.toggleRunning();
            });
            r.after(step + 4, () -> { ProductionMachineBlockEntity be = machine(l, o); if (be != null && be.inProcess()) be.devFinish(); });
            r.after(step + 8, () -> {
                ProductionMachineBlockEntity be = machine(l, o);
                String all = be == null ? "no machine" : contents(be);
                int made = 0;
                boolean clean = be != null;
                if (be != null) for (int i = 0; i < be.inv.getSlots(); i++) {
                    ItemStack s = be.inv.getStackInSlot(i);
                    if (s.isEmpty()) continue;
                    clean &= s.is(j.output().get()) && !net.indcomplex.managerbuy.Supplies.isImport(s) && s.getComponentsPatch().isEmpty();
                    made += s.getCount();
                }
                r.check("on site: " + id + " takes imported parts (" + marked[0] + " marked) and what it makes has no mark", clean && made == j.outCount(), all);
                if (be != null) { be.remoteStop(); clear(be); }
            });
            step += 12;
        }
        return step;
    }

    /** A fresh machine with exactly the inputs of so many cycles: wafers from what is held, the rest new. */
    private static void start(Checks.Report r, ServerLevel l, BlockPos o, MachineType type, Job j, Map<String, ItemStack> held, int cycles) {
        ProductionMachineBlockEntity old = machine(l, o);
        if (old != null) { old.remoteStop(); clear(old); }
        DevCommands.place(l, o, Direction.SOUTH, type);
        ProductionMachineBlockEntity be = machine(l, o);
        if (be == null) return;
        clear(be);
        int slot = 0;
        for (Job.Input in : j.inputs()) {
            ItemStack want = in.ingredient().getItems()[0];
            int n = in.count() * cycles;
            ItemStack have = held.get(key(want)), give;
            if (have != null) {
                if (!r.check("chain: enough " + key(want) + " for " + j.id(), have.getCount() >= n, have.getCount())) return;
                give = have.split(n);
                if (have.isEmpty()) held.remove(key(want));
            } else give = want.copyWithCount(n);
            while (!give.isEmpty()) be.inv.setStackInSlot(ProductionMachineBlockEntity.STOCK[slot++], give.split(give.getMaxStackSize()));
        }
        be.selectJob(be.jobs().indexOf(j));
        be.toggleRunning();
    }

    private static void force(ServerLevel l, BlockPos o, boolean on) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) l.setChunkForced((o.getX() >> 4) + dx, (o.getZ() >> 4) + dz, on);
    }

    private static ProductionMachineBlockEntity machine(ServerLevel l, BlockPos p) {
        return l.getBlockEntity(p) instanceof ProductionMachineBlockEntity be ? be : null;
    }

    private static String contents(ProductionMachineBlockEntity be) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < be.inv.getSlots(); i++) {
            ItemStack s = be.inv.getStackInSlot(i);
            if (!s.isEmpty()) b.append(i).append(':').append(s.getCount()).append(' ').append(key(s)).append(' ');
        }
        return b.toString();
    }

    private static void clear(ProductionMachineBlockEntity be) {
        for (int i = 0; i < be.inv.getSlots(); i++) be.inv.setStackInSlot(i, ItemStack.EMPTY);
    }
}
