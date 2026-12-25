/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.core.Shops;
import net.indcomplex.economy.Prices;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.Smelters;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.*;
import java.util.function.Supplier;

/** Prices, buyers and furnace recipes of the cabinet, the benches and the alloys. */
final class Unlocks {
    private Unlocks() {}

    private static SmeltRecipe.In in(String id, int n) {
        Supplier<List<Item>> s = () -> List.of(id.equals("copper") ? Items.COPPER_INGOT : id.equals("redstone") ? Items.REDSTONE
                : BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:" + id)));
        return new SmeltRecipe.In(s, n);
    }

    /** Price is 1.35 times the inputs; buyers pay 0.9 of it, less than any shop asks for the inputs. */
    private static void alloy(String id, long price, String buyer, int out, int ticks, SmeltRecipe.In... ins) {
        Shops.price("indcomplex:" + id, price, Prices.PRODUCT);
        buyer(buyer, 0.9, id);
        Smelters.ALL.add(new SmeltRecipe(id, Smelters.Kind.VACUUM, List.of(ins),
                () -> BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:" + id)), out, ticks));
    }

    private static void buyer(String company, double f, String path) {
        String id = "indcomplex:" + path;
        Shops.BUYERS.merge(company, (i, day) -> i.equals(id) ? f : 0, (a, b) -> (i, day) -> Math.max(a.of(i, day), b.of(i, day)));
    }

    static void init() {
        String[] blocks = {"records_cabinet", "research_desk", "materials_tester", "cutting_rig", "propulsion_cell", "plasma_cell", "vacuum_chamber"};
        long[] price = {900, 15_000, 25_000, 30_000, 180_000, 350_000, 300_000};
        for (int i = 0; i < blocks.length; i++) {
            Shops.price("indcomplex:" + blocks[i], price[i], Prices.MACHINE);
            buyer("meridian_motors", 0.5, blocks[i]);
        }
        alloy("al_li_ingot", 49, "atlas_aerospace", 1, 500, in("aluminum_ingot", 3), in("redstone", 2));
        alloy("maraging_steel_ingot", 69, "meridian_motors", 1, 600, in("steel_ingot", 3), in("nickel_ingot", 1));
        alloy("liner_alloy_ingot", 68, "helix_propulsion", 1, 700, in("copper", 3), in("chromium_ingot", 1));
        alloy("blade_alloy_ingot", 243, "helix_propulsion", 1, 900, in("inconel_ingot", 2), in("titanium_ingot", 1));
        alloy("superconductor_wire", 43, "meridian_motors", 2, 800, in("titanium_ingot", 1), in("copper", 4));
        alloy("reusable_tile", 81, "atlas_aerospace", 4, 900, in("titanium_ingot", 1), in("epoxy_resin", 1));
    }
}
