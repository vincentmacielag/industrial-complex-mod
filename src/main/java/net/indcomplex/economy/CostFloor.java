/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.IndComplex;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.*;

/**
 * What an item costs today at the cheapest: bought in any shop, or crafted by hand from bought things. Buyers never pay more than that, so nothing can be
 * bought or crafted and sold again for free money. Machined parts, smelted things and metal stock are work and are left out. Worked out once per game day.
 */
public final class CostFloor {
    private CostFloor() {}
    /** Cheapest a shop gets: in person, big order. */
    static final double SHOP_BEST = 0.95;
    private static volatile long day = Long.MIN_VALUE;
    private static volatile Object owner;
    private static volatile Map<String, Double> cost = Map.of();
    private static volatile Set<String> machined = Set.of();

    /** Cheapest cost of one, or 0 if it can neither be bought nor crafted from bought things (or is a machined part). */
    public static double of(String id, long today) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return 0;
        if (day != today || owner != server) {
            if (!server.isSameThread()) return 0;
            build(server, today);
        }
        return machined.contains(id) || Prices.METAL.equals(Prices.cat(id)) ? 0 : cost.getOrDefault(id, 0.0);
    }

    private static boolean ins0(Recipe<?> r) { return !(r instanceof net.minecraft.world.item.crafting.CraftingRecipe); }

    private static void build(net.minecraft.server.MinecraftServer server, long today) {
        long t0 = System.nanoTime();
        Set<String> parts = new HashSet<>(), crafted = new HashSet<>();
        for (var j : net.indcomplex.machine.Jobs.forPricing()) parts.add(Prices.idOf(j.output().get()));
        Map<String, Double> get = new HashMap<>();
        List<String> sups = Catalog.suppliers();
        for (String id : Prices.allIds()) for (String s : sups) {
            long u = Catalog.unit(s, id, today, 64);
            if (u > 0) get.merge(id, u * SHOP_BEST, Math::min);
        }
        List<Object[]> rs = new ArrayList<>();   // {result id, count, list of ingredient id arrays}
        for (RecipeHolder<?> h : server.getRecipeManager().getRecipes()) {
            Recipe<?> r = h.value();
            if (r.isSpecial()) continue;
            ItemStack out;
            try { out = r.getResultItem(server.registryAccess()); } catch (Exception e) { continue; }
            if (out == null || out.isEmpty()) continue;
            if (r instanceof AbstractCookingRecipe) parts.add(Prices.idOf(out.getItem()));   // smelting for money is fair work; things crafted from it still count
            else if (!ins0(r)) crafted.add(Prices.idOf(out.getItem()));   // can also be made at a crafting table: no machine work
            List<String[]> ins = new ArrayList<>();
            for (Ingredient in : r.getIngredients()) if (!in.isEmpty()) ins.add(Arrays.stream(in.getItems()).map(x -> Prices.idOf(x.getItem())).toArray(String[]::new));
            if (!ins.isEmpty()) rs.add(new Object[]{Prices.idOf(out.getItem()), out.getCount(), ins});
        }
        for (int pass = 0; pass < 8; pass++) {
            boolean changed = false;
            for (Object[] r : rs) {
                double sum = 0;
                @SuppressWarnings("unchecked") List<String[]> ins = (List<String[]>) r[2];
                for (String[] alt : ins) {
                    double best = Double.MAX_VALUE;
                    for (String a : alt) best = Math.min(best, get.getOrDefault(a, Double.MAX_VALUE));
                    if (best == Double.MAX_VALUE) { sum = -1; break; }
                    sum += best;
                }
                if (sum < 0) continue;
                double each = sum / (int) r[1];
                if (each < get.getOrDefault((String) r[0], Double.MAX_VALUE) - 1e-6) { get.put((String) r[0], each); changed = true; }
            }
            if (!changed) break;
        }
        parts.removeAll(crafted);
        machined = parts; cost = get; owner = server; day = today;
        IndComplex.LOG.info("prices: cheapest costs for day {} worked out, {} items in {} ms", today, get.size(), (System.nanoTime() - t0) / 1_000_000);
    }
}
