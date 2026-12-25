/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.indcomplex.core.Reg;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** Loot tables for the few things that can be robbed. Looked up by id so missing modules just drop out. */
public final class Loot {
    private Loot() {}

    private static ItemStack of(String id, int n) {
        Item it = BuiltInRegistries.ITEM.get(Reg.id(id));
        return it == Items.AIR ? ItemStack.EMPTY : new ItemStack(it, n);
    }
    private static int rng(RandomSource r, int lo, int hi) { return lo + r.nextInt(hi - lo + 1); }

    private static final String[][] CARGO = {
            {"steel_ingot", "6", "16"}, {"aluminum_ingot", "6", "14"}, {"titanium_ingot", "3", "8"}, {"nickel_ingot", "4", "10"},
            {"inconel_ingot", "2", "6"}, {"steel_plate", "4", "10"}, {"aluminum_plate", "4", "10"}, {"titanium_plate", "2", "6"},
            {"circuit_board", "1", "3"}, {"wiring_harness", "1", "3"}, {"battery_pack", "1", "2"}, {"carbide_insert", "2", "6"},
            {"precision_kit", "1", "1"}, {"spring_kit", "1", "3"}, {"bracket", "2", "6"}, {"gear", "2", "5"}};

    /** Cargo crate (port warehouse / ship hold): metals and parts, sometimes a little cash. */
    public static List<ItemStack> cargo(RandomSource r) {
        List<ItemStack> out = new ArrayList<>();
        int n = rng(r, 4, 6);
        for (int i = 0; i < n; i++) {
            String[] e = CARGO[r.nextInt(CARGO.length)];
            ItemStack s = of(e[0], rng(r, Integer.parseInt(e[1]), Integer.parseInt(e[2])));
            if (!s.isEmpty()) out.add(s);
        }
        if (r.nextFloat() < 0.4f) out.add(SecItems.cash(rng(r, 400, 1200)));
        return out;
    }

    public static List<ItemStack> cash(RandomSource r) {
        List<ItemStack> out = new ArrayList<>();
        int n = rng(r, 4, 7);
        for (int i = 0; i < n; i++) out.add(SecItems.cash(rng(r, 4000, 9000)));
        if (r.nextFloat() < 0.40f) out.add(new ItemStack(SecItems.GOLD_BAR.get(), 1));
        if (r.nextFloat() < 0.30f) addJewels(out, r, 1, 3);
        return out;
    }

    public static void addJewels(List<ItemStack> out, RandomSource r, int lo, int hi) {
        if (net.indcomplex.crime.Jewelry.GEM == null) return;
        int n = rng(r, lo, hi);
        int[] cnt = new int[4];
        for (int i = 0; i < n; i++) { float f = r.nextFloat(); cnt[f < 0.30f ? 0 : f < 0.55f ? 1 : f < 0.80f ? 2 : 3]++; }   // ring, watch, necklace, diamond
        net.minecraft.world.item.Item[] its = {net.indcomplex.crime.Jewelry.RING.get(), net.indcomplex.crime.Jewelry.WATCH.get(), net.indcomplex.crime.Jewelry.NECKLACE.get(), net.indcomplex.crime.Jewelry.GEM.get()};
        for (int i = 0; i < 4; i++) if (cnt[i] > 0) out.add(net.indcomplex.crime.Jewelry.stolen(its[i], cnt[i]));
    }

    public static List<ItemStack> shelf(ShelfKind kind, RandomSource r) {
        List<ItemStack> out = new ArrayList<>();
        switch (kind) {
            case CASH -> { int n = rng(r, 6, 8); for (int i = 0; i < n; i++) out.add(SecItems.cash(rng(r, 8000, 16000))); addJewels(out, r, 1, 3); }
            case GOLD -> { out.add(new ItemStack(SecItems.GOLD_BAR.get(), rng(r, 4, 8))); addJewels(out, r, 1, 3); }
            case BONDS -> out.add(new ItemStack(SecItems.BEARER_BOND.get(), rng(r, 3, 5)));
            case JEWELS -> addJewels(out, r, 6, 10);
        }
        return out;
    }

    public enum ShelfKind implements net.minecraft.util.StringRepresentable {
        CASH, GOLD, BONDS, JEWELS;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public enum CrateKind implements net.minecraft.util.StringRepresentable {
        CARGO, CASH;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
}
