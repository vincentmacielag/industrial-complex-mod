/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.indcomplex.material.Metal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.List;
import java.util.function.Supplier;

public record Job(String id, Supplier<? extends Item> output, int outCount, MachineType.Kind kind, int minTier,
                  List<Input> inputs, int ticks, Metal metal, boolean graded) {

    /** An input resolved lazily (items aren't registered when jobs are declared). */
    public static final class Input {
        private final Supplier<Ingredient> supplier;
        private Ingredient cached;
        private final int count;
        public Input(Supplier<Ingredient> supplier, int count) { this.supplier = supplier; this.count = count; }
        public Ingredient ingredient() { if (cached == null) cached = supplier.get(); return cached; }
        public int count() { return count; }
    }
    public static Input in(Supplier<? extends net.minecraft.world.level.ItemLike> item, int count) {
        return new Input(() -> Ingredient.of(item.get()), count);
    }

    public ItemStack result() { return new ItemStack(output.get(), outCount); }

    /** Cutting-insert level needed: 0 none (laser/assembly), 1 carbide, 2 ceramic, 3 CBN. */
    public int insertLevel() {
        if (kind == MachineType.Kind.LASER || kind == MachineType.Kind.ASSEMBLY || kind == MachineType.Kind.PRINT
                || kind == MachineType.Kind.LAYUP || kind == MachineType.Kind.CURING
                || (kind.production() && !kind.cutsWithInsert())) return 0;
        if (metal == null) return 1;
        return switch (metal) { case TITANIUM -> 2; case INCONEL -> 3; default -> 1; };
    }
}
