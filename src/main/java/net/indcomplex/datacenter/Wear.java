/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.datacenter;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Wear of a racked server, kept on the server item itself so it goes wherever the server goes. A server is never destroyed: a broken
 * one only stops earning until a drive or a power supply is put in. A server with no wear data is new (100) and stacks as before.
 */
public final class Wear {
    private Wear() {}
    public static final int NEW = 100, PER_DAY = 2, FAILS_BELOW = 60, KIT = 40, DAY = 24_000;

    private static CompoundTag tag(ItemStack s) { return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag(); }

    public static int condition(ItemStack s) { CompoundTag t = tag(s); return t.contains("dcCond") ? t.getInt("dcCond") : NEW; }
    public static boolean broken(ItemStack s) { return tag(s).getBoolean("dcBroken"); }

    public static void set(ItemStack s, int condition, boolean broken) {
        CompoundTag t = tag(s);
        t.remove("dcCond");
        t.remove("dcBroken");
        if (condition < NEW) t.putInt("dcCond", Math.max(0, condition));
        if (broken) t.putBoolean("dcBroken", true);
        if (t.isEmpty()) s.remove(DataComponents.CUSTOM_DATA);
        else s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    /** So many game days of work: wears the server down; below FAILS_BELOW it may break, each day, more likely the more worn. */
    public static void work(ItemStack s, int days, RandomSource rnd) {
        int c = condition(s);
        boolean b = broken(s);
        for (int i = 0; i < days && !b; i++) {
            c = Math.max(0, c - PER_DAY);
            if (c < FAILS_BELOW && rnd.nextInt(100) < FAILS_BELOW - c) b = true;
        }
        set(s, c, b);
    }
}
