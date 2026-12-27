/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Part of "/indc check fabsource": what a chip order asks for from empty chests. Batches are rounded up once for the whole order, not once a step. */
public final class SpareCheck {
    private SpareCheck() {}

    /** {@code fab}: the machines of the standard chip fab, each worked by somebody. */
    public static void run(Checks.Report r, Set<MachineType> fab) {
        lack(r, fab, 16, Map.of("minecraft:slime_ball", 22, "minecraft:redstone", 28, "minecraft:coal", 80, "minecraft:ice", 8));
        lack(r, fab, 64, Map.of("minecraft:slime_ball", 46, "minecraft:redstone", 28));
        for (String chip : List.of("logic_chip", "power_chip", "memory_chip")) idle(r, fab, chip);
        noCluster(r, fab);
        // two orders in one round: the second does not count on what the first leaves over
        Planner.Ledger both = new Planner.Ledger();
        List<Planner.Spot> spots = spots(fab);
        Item chip = Prices.item("indcomplex:logic_chip");
        Map<Item, Integer> one = Planner.plan(1, chip, 16, -1, both, spots, new HashSet<>()).missing, two = Planner.plan(2, chip, 16, -1, both, spots, new HashSet<>()).missing;
        r.check("a second order asks for its own material in full", one.equals(two), one + " / " + two);
    }

    private static void idle(Checks.Report r, Set<MachineType> fab, String chip) {
        Map<String, Integer> some = Map.of("minecraft:copper_ingot", 4, "indcomplex:aluminum_ingot", 4, "minecraft:quartz", 8);   // just enough for the workshop's own ways
        for (Map<String, Integer> lies : List.of(Map.<String, Integer>of(), some)) {
            Planner.Result[] p = new Planner.Result[2];
            for (int k = 0; k < 2; k++) {
                List<Planner.Spot> spots = spots(fab);
                if (k == 1) for (Planner.Spot s : spots(Set.of(MachineType.CNC_LATHE, MachineType.PRESS_BRAKE, MachineType.HEAT_OVEN))) { s.pos = s.pos.south(500); s.reachable = false; spots.add(s); }
                Planner.Ledger l = new Planner.Ledger();
                l.inserts[1] = 1;
                lies.forEach((i, n) -> l.stock.put(Prices.item(i), n));
                p[k] = Planner.plan(1, Prices.item("indcomplex:" + chip), 16, -1, l, spots, new HashSet<>());
            }
            r.check("16 " + chip + ", " + (lies.isEmpty() ? "empty chests" : "a little metal and quartz there") + ": workshop machines nobody works at change nothing", p[0].missing.equals(p[1].missing) && p[1].problems.isEmpty() && !p[1].waiting.startsWith("No free robot"), p[0].missing + " / " + p[1].missing + " " + p[1].waiting);
        }
        // worked, the lathe stays the usual way
        List<Planner.Spot> spots = spots(fab);
        for (Planner.Spot s : spots(Set.of(MachineType.CNC_LATHE))) { s.pos = s.pos.south(500); spots.add(s); }
        Planner.Ledger l = new Planner.Ledger();
        l.inserts[1] = 1;
        l.stock.put(Prices.item("minecraft:copper_ingot"), 64); l.stock.put(Prices.item("indcomplex:aluminum_ingot"), 64);
        r.check(chip + ": a lathe somebody works at makes the target as before", Planner.plan(1, Prices.item("indcomplex:" + chip), 8, -1, l, spots, new HashSet<>()).tasks.stream().anyMatch(t -> t.jobId().equals("sputter_target")));
    }

    /** 0421: no machine for the finished wafer: it is not bought (it could not be used), the order names the machine. */
    private static void noCluster(Checks.Report r, Set<MachineType> fab) {
        Set<MachineType> less = new java.util.LinkedHashSet<>(fab);
        less.remove(MachineType.PROCESS_CLUSTER);
        java.util.UUID who = java.util.UUID.nameUUIDFromBytes("nocluster".getBytes());
        OrderManager.Whole w = OrderManager.whole(1, Prices.item("indcomplex:logic_chip"), 16, -1, new Planner.Ledger(), spots(less), new HashSet<>(), i -> net.indcomplex.managerbuy.Supplies.sold(r.server, who, i));
        r.check("without a " + MachineType.PROCESS_CLUSTER.display + " no finished wafer is bought, the order names the machine", w.missing().keySet().stream().noneMatch(Jobs::needsLab)
                && w.p().problems.stream().anyMatch(x -> x.contains("Logic Wafer") && x.contains(MachineType.PROCESS_CLUSTER.display)), w.missing() + " " + w.p().problems);
    }

    private static void lack(Checks.Report r, Set<MachineType> fab, int n, Map<String, Integer> want) {
        Planner.Result p = Planner.plan(1, Prices.item("indcomplex:logic_chip"), n, -1, new Planner.Ledger(), spots(fab), new HashSet<>());
        Map<String, Integer> got = new HashMap<>();
        p.missing.forEach((i, k) -> got.put(Prices.idOf(i), k));
        net.indcomplex.IndComplex.LOG.info("fabsource {} logic chips from empty chests: {}", n, got);
        r.check(n + " logic chips in a standard fab: nothing stands in the way", p.problems.isEmpty(), p.problems);
        want.forEach((i, k) -> r.check(n + " logic chips ask for " + k + " " + i + ", no batch twice", got.getOrDefault(i, 0).equals(k), got.get(i)));
    }

    private static List<Planner.Spot> spots(Set<MachineType> fab) {
        List<Planner.Spot> out = new ArrayList<>();
        for (MachineType t : fab) {
            Planner.Spot s = new Planner.Spot();
            s.pos = new BlockPos(out.size() * 10, 0, 0);
            s.type = t;
            s.reachable = true;
            for (Job j : Jobs.forMachine(t)) s.jobs.add(j.id());
            out.add(s);
        }
        return out;
    }
}
