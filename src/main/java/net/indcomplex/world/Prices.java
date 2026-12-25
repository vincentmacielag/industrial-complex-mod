/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;


/** Market price of one item, for hired salespeople. Uses the economy module when present, else a rough estimate. */
final class Prices {
    private Prices() {}
    static double of(ItemStack st) {
        String id = net.indcomplex.economy.Prices.idOf(st.getItem());
        if (net.indcomplex.economy.Prices.priced(id)) return net.indcomplex.economy.Prices.base(id);
        var extra = net.indcomplex.core.Shops.EXTRA.get(id);
        return extra != null ? extra.price() : estimate(st);
    }

    /** What a hired salesperson gets for one: never list price for a thing a dealer asks less for. */
    static double sells(ItemStack st) {
        String id = net.indcomplex.economy.Prices.idOf(st.getItem());
        return net.indcomplex.economy.Prices.priced(id) ? net.indcomplex.economy.PriceRules.value(st) : of(st);
    }

    static double estimate(ItemStack st) {
        var opt = Jobs.producing(st.getItem());
        if (opt.isPresent()) {
            Job j = opt.get();
            double in = 0;
            for (Job.Input i : j.inputs()) in += i.count() * 9.0;
            return Math.max(8, (in * 1.6 + 6) / Math.max(1, j.outCount()));
        }
        String id = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
        if (id.contains("ingot")) return 14; if (id.contains("plate")) return 22; if (id.contains("nugget")) return 2;
        if (id.contains("raw")) return 7; if (id.contains("block")) return 90;
        return 3;
    }
}
