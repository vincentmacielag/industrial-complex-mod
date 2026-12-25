/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.material.Metal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.List;

final class PieceJobs {
    private PieceJobs() {}

    /** name, count, name, count (also read by the self-check) */
    static final Object[] TOWER_IN = {"steel_plate", 30, "welded_frame", 5};
    static final Object[] ARM_IN = {"welded_hull_section", 6, "servo_pack", 4, "hydraulic_ram_rod", 14, "welded_frame", 4};

    static void init() {
        job("tower_section", 45, TOWER_IN);
        job("catch_arm", 60, ARM_IN);
        java.util.Set<String> ours = java.util.Set.of("indcomplex:tower_section", "indcomplex:catch_arm");
        Shops.BUYERS.merge("atlas_aerospace", (id, d) -> ours.contains(id) ? 0.8 : 0,
                (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    private static void job(String id, int secs, Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            ResourceLocation from = ResourceLocation.fromNamespaceAndPath("indcomplex", (String) in[k]);
            ins.add(new Job.Input(() -> Ingredient.of(BuiltInRegistries.ITEM.get(from)), (Integer) in[k + 1]));
        }
        ResourceLocation out = ResourceLocation.fromNamespaceAndPath("indcomplex", id);
        Jobs.register(new Job(id, () -> BuiltInRegistries.ITEM.get(out), 1, MachineType.Kind.AEROFAB, 1, List.copyOf(ins), secs * 20, (Metal) null, false));
    }
}
