/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharmalab;

import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.Sizing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Reads indcomplex_pharmalab_jobs.txt. The lab machines have a kind of their own, so no older machine can run these jobs and the
 * lab machines can run nothing else; Sizing.only keeps each job on its one machine.
 */
final class PharmaLabJobs {
    private PharmaLabJobs() {}

    /** job id -> the machine that runs it, in file order. */
    static final Map<String, String> MACHINE_OF = new LinkedHashMap<>();

    /** Item paths the lab jobs make. */
    static final java.util.Set<String> OUTPUTS = new java.util.HashSet<>();

    private static Supplier<Item> item(String id) {
        return () -> BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id));
    }

    static void load() {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                PharmaLabJobs.class.getResourceAsStream("/indcomplex_pharmalab_jobs.txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                row(line.trim().split("\\|"));
            }
        } catch (Exception e) { throw new IllegalStateException("indcomplex_pharmalab_jobs.txt", e); }
    }

    private static void row(String[] f) {
        List<Job.Input> ins = new ArrayList<>();
        for (String t : f[6].split(",")) {
            String[] a = t.split(":");
            Supplier<Item> in = item(a[0]);
            ins.add(new Job.Input(() -> Ingredient.of(in.get()), Integer.parseInt(a[1])));
        }
        MachineType machine = null;
        for (MachineType t : MachineType.values()) if (t.id.equals(f[1])) machine = t;
        if (machine == null) throw new IllegalStateException("no machine " + f[1]);
        Sizing.only(f[0], machine);
        Jobs.register(new Job(f[0], item(f[2]), Integer.parseInt(f[3]), MachineType.Kind.PHARMALAB, 3, ins,
                Math.round(Float.parseFloat(f[4]) * 20), null, f[5].equals("yes")));
        MACHINE_OF.put(f[0], f[1]);
        OUTPUTS.add(f[2]);
    }
}
