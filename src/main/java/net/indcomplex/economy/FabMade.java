/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.machine.Job;
import net.indcomplex.machine.Machines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

public final class FabMade {
    private FabMade() {}
    public static final int MADE = PharmaOrders.MADE, MIN_GRADE = PharmaOrders.MIN_GRADE;
    public static final Set<String> CHIPS = new java.util.LinkedHashSet<>(java.util.List.of("logic_chip", "memory_chip", "power_chip", "processor_chip", "ai_chip"));
    static { CHIPS.addAll(net.indcomplex.clients.avionics.Avionics.CHIPS); }
    public static final String ONLY_NEW = "Fab made only: chips from your own chip fab count. Bought chips have no mark.";

    /** An item id, with or without namespace. */
    public static boolean item(String id) {
        return CHIPS.contains(id.substring(id.indexOf(':') + 1)) && (id.indexOf(':') < 0 || id.startsWith("indcomplex:"));
    }

    public static boolean job(Job j) { return item(BuiltInRegistries.ITEM.getKey(j.output().get()).toString()); }

    public static boolean made(ItemStack s) { return item(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()) && s.get(Machines.GRADE.get()) != null; }

    public static void mark(Job j, ItemStack out) { if (job(j)) out.set(Machines.GRADE.get(), MADE); }
}
