/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.dev;

import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.*;

/** /indc moneyloop : buy (or craft by hand / smelt from bought things) and sell the same day at a profit? Machine jobs are the game's income and are left out. */
public final class MoneyLoop {
    private MoneyLoop() {}
    static final int DAYS = 40;
    /** In person is 5% off (EconNet.factor). */
    static final double BEST_DISCOUNT = 0.95;

    static int run(CommandSourceStack src) {
        var server = src.getServer();
        long today = net.indcomplex.core.Days.of(server.overworld());
        List<String> sups = Catalog.suppliers();
        Set<String> ids = new LinkedHashSet<>(Prices.allIds());
        for (var it : BuiltInRegistries.ITEM) ids.add(Prices.idOf(it));
        StringBuilder sb = new StringBuilder("day\titem\tget_for\thow\tsell_for\tbuyer\tprofit\n");
        Map<String, String> worst = new LinkedHashMap<>();
        StringBuilder cheap = new StringBuilder("item\tcat\tbase\tcraft_cost\tratio\n"); int unsellable = 0; StringBuilder un = new StringBuilder();
        for (long day = today; day < today + DAYS; day += 3) {
            Map<String, Double> get = new HashMap<>(); Map<String, String> how = new HashMap<>();
            for (String id : ids) for (String s : sups) {
                long u = Catalog.unit(s, id, day, 64); if (u <= 0) continue;
                double c = u * BEST_DISCOUNT;
                if (c < get.getOrDefault(id, Double.MAX_VALUE)) { get.put(id, c); how.put(id, s); }
            }
            for (int pass = 0; pass < 6; pass++) {
                boolean ch = false;
                for (RecipeHolder<?> h : server.getRecipeManager().getRecipes()) {
                    Recipe<?> r = h.value(); if (r.isSpecial()) continue;
                    ItemStack out; try { out = r.getResultItem(server.registryAccess()); } catch (Exception e) { continue; }
                    if (out == null || out.isEmpty() || r.getIngredients().isEmpty()) continue;
                    double cost = 0; boolean ok = true;
                    for (Ingredient in : r.getIngredients()) {
                        if (in.isEmpty()) continue;
                        double best = Double.MAX_VALUE;
                        for (ItemStack st : in.getItems()) best = Math.min(best, get.getOrDefault(Prices.idOf(st.getItem()), Double.MAX_VALUE));
                        if (best == Double.MAX_VALUE) { ok = false; break; }
                        cost += best;
                    }
                    if (!ok) continue;
                    double each = cost / out.getCount(); String id = Prices.idOf(out.getItem());
                    if (each < get.getOrDefault(id, Double.MAX_VALUE) - 1e-6) { get.put(id, each); how.put(id, (r instanceof net.minecraft.world.item.crafting.AbstractCookingRecipe ? "smelt " : "recipe ") + h.id()); ch = true; }
                }
                if (!ch) break;
            }
            if (day == today) for (String id : ids) {   // things that are far cheaper to craft than to buy
                double b = Prices.base(id);
                if (b >= 60 && id.startsWith("indcomplex:") && how.getOrDefault(id, "").startsWith("recipe") && get.get(id) < 0.45 * b)
                    cheap.append(id).append('\t').append(Prices.cat(id)).append('\t').append(Math.round(b)).append('\t').append(Math.round(get.get(id))).append('\t').append(String.format("%.3f", get.get(id) / b)).append('\n');
            }
            for (String id : ids) {
                var bids = Prices.bids(id, day, ItemStack.EMPTY, "");
                if (day == today && bids.isEmpty() && id.startsWith("indcomplex:")) { unsellable++; un.append(id).append(Prices.priced(id) ? " (priced)" : "").append('\n'); }
                if (bids.isEmpty() || !get.containsKey(id)) continue;
                double gain = bids.get(0).exact() - get.get(id);
                if (gain <= 0.01) continue;
                String line = day + "\t" + id + "\t" + String.format("%.2f", get.get(id)) + "\t" + how.get(id) + "\t" + String.format("%.2f", bids.get(0).exact()) + "\t" + bids.get(0).company() + "\t" + String.format("%.2f", gain);
                sb.append(line).append('\n'); worst.putIfAbsent(id, line);
            }
        }
        try {
            var dir = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get();
            java.nio.file.Files.writeString(dir.resolve("money_loops.txt"), sb.toString());
            java.nio.file.Files.writeString(dir.resolve("craft_cheap.txt"), cheap.toString());
            java.nio.file.Files.writeString(dir.resolve("unsellable.txt"), un.toString());
        } catch (java.io.IOException e) { src.sendFailure(Component.literal("moneyloop: " + e.getMessage())); return 0; }
        final int n = worst.size(), u = unsellable;
        src.sendSuccess(() -> Component.literal("moneyloop: " + n + " items can be bought or crafted and sold at a profit (money_loops.txt); " + u + " mod items nobody buys (unsellable.txt); "
                + net.indcomplex.core.Shops.CLASHES.size() + " given two prices " + new TreeSet<>(net.indcomplex.core.Shops.CLASHES)), false);
        return 1;
    }
}
