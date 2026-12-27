/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.machine;

import java.util.*;

/** Registry of all machine jobs, in a stable order (registration order) so client and server agree on indexes. */
public final class Jobs {
    private Jobs() {}
    private static final Map<String, Job> BY_ID = new LinkedHashMap<>();

    public static Job register(Job job) {
        Job live = SpecialJobs.place(job);
        if (BY_ID.put(job.id(), live) != null) throw new IllegalStateException("Duplicate job " + job.id());
        PRICING.add(job);
        CACHE.clear();
        maker = null;
        return live;
    }
    /** 043 defense_industry: replaces an existing live job's recipe while keeping pricing order untouched. */
    public static Job replace(Job job) {
        Job live = SpecialJobs.place(job);
        BY_ID.put(job.id(), live);
        CACHE.clear();
        maker = null;
        return live;
    }
    /** 043 defense_industry: pre-update compatibility jobs (tank_old, missile_battery_old, etc.): hidden from pickers, planner and pricing. */
    public static final java.util.Set<String> LEGACY = new java.util.LinkedHashSet<>();
    public static Job legacy(Job job) {
        if (BY_ID.put(job.id(), job) != null) throw new IllegalStateException("Duplicate legacy job " + job.id());
        LEGACY.add(job.id());
        CACHE.clear();
        maker = null;
        return job;
    }
    public static final java.util.Set<String> SIDE = java.util.Set.of("circuit_board_smt");

    /** 043: what a chip fab makes for itself on its own machines (chips.FabSite). Orders use them where such a machine is worked; prices, order pay and {@link #producing} leave them out. */
    public static final java.util.Set<String> SITE = new java.util.LinkedHashSet<>();
    public static Job site(Job job) {
        if (BY_ID.put(job.id(), job) != null) throw new IllegalStateException("Duplicate job " + job.id());
        SITE.add(job.id());
        CACHE.clear();
        maker = null;
        return job;
    }

    public static Job get(String id) { Job j = BY_ID.get(id); return j == null && id.startsWith(INSPECT) ? inspection(id) : j; }

    public static final String INSPECT = "inspect:";
    private static final Map<String, Job> INSPECTIONS = new java.util.HashMap<>();
    private static synchronized Job inspection(String id) {
        return INSPECTIONS.computeIfAbsent(id, k -> {
            net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(k.substring(INSPECT.length())));
            return new Job(k, () -> item, 1, MachineType.Kind.SPECIAL, 1,
                    List.of(new Job.Input(() -> net.neoforged.neoforge.common.crafting.DifferenceIngredient.of(net.minecraft.world.item.crafting.Ingredient.of(item),
                            net.neoforged.neoforge.common.crafting.DataComponentIngredient.of(false, Machines.INSPECTED.get(), true, item)), 1)), 20, null, false);
        });
    }
    public static Collection<Job> all() { return BY_ID.values(); }

    private static volatile java.util.Set<net.minecraft.world.item.Item> passed;
    /** 0421: finished wafers: some job takes them only after a CMM Quality Lab passed them. */
    public static boolean needsLab(net.minecraft.world.item.Item item) {
        var m = passed;
        if (m == null) {
            m = new java.util.HashSet<>();
            for (Job j : BY_ID.values()) for (Job.Input in : j.inputs()) for (var s : in.ingredient().getItems())
                if (Boolean.TRUE.equals(s.get(Machines.INSPECTED.get()))) m.add(s.getItem());
            passed = m;
        }
        return m.contains(item);
    }

    private static final Map<String, Job> RETIRED = new LinkedHashMap<>();
    private static final List<Job> PRICING = new ArrayList<>();
    public static Job retire(Job job) {
        if (BY_ID.containsKey(job.id()) || RETIRED.put(job.id(), job) != null) throw new IllegalStateException("Duplicate job " + job.id());
        PRICING.add(job);
        return job;
    }
    public static Job retired(String id) { return RETIRED.get(id); }
    /** Live and retired jobs in registration order: the price table only. */
    public static List<Job> forPricing() { return Collections.unmodifiableList(PRICING); }

    private static final Map<MachineType, List<Job>> CACHE = new EnumMap<>(MachineType.class);
    /** Jobs this machine can run, in stable order. */
    public static List<Job> forMachine(MachineType type) {
        return CACHE.computeIfAbsent(type, t -> {
            List<Job> out = new ArrayList<>();
            for (Job j : BY_ID.values()) if (!LEGACY.contains(j.id()) && t.canRun(j)) out.add(j);
            return Collections.unmodifiableList(out);
        });
    }
    /** Any job (on any machine) that makes this item. */
    public static Optional<Job> producing(net.minecraft.world.item.Item item) {
        var m = maker;
        if (m == null) {   // built once: a scan per call froze the server for half a minute
            m = new java.util.HashMap<>();
            for (Job j : BY_ID.values()) if (!SITE.contains(j.id()) && !LEGACY.contains(j.id())) m.putIfAbsent(j.output().get(), j);   // the first registered job wins, as the scan did
            maker = m;
        }
        return Optional.ofNullable(m.get(item));
    }

    private static volatile Map<net.minecraft.world.item.Item, Job> maker;
}
