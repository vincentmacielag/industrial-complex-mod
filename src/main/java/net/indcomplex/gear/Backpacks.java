/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gear;

import net.indcomplex.core.Reg;
import net.neoforged.neoforge.registries.DeferredItem;

public final class Backpacks {
    private Backpacks() {}
    public static final DeferredItem<BackpackItem> BACKPACK = Reg.item("backpack", p -> new BackpackItem(p.stacksTo(1), 3), Reg.Tab.GEAR);
    public static final DeferredItem<BackpackItem> LARGE_BACKPACK = Reg.item("large_backpack", p -> new BackpackItem(p.stacksTo(1), 6), Reg.Tab.GEAR);

    public static void init() {
        net.indcomplex.core.Shops.price(Reg.MODID + ":backpack", 350, net.indcomplex.core.Shops.GEAR);
        net.indcomplex.core.Shops.price(Reg.MODID + ":large_backpack", 1200, net.indcomplex.core.Shops.GEAR);
        // sold online by an outfitter everyone knows (Tablet > Market)
        net.indcomplex.core.Companies.register("trailhead_outfitters", "Trailhead Outfitters", net.indcomplex.core.Companies.Kind.SUPPLIER, "salesperson",
                "backpacks and travel gear, delivered");
        net.indcomplex.core.Shops.SELLERS.put("trailhead_outfitters", (id, day) -> id.equals(Reg.MODID + ":backpack") || id.equals(Reg.MODID + ":large_backpack") ? 1.0 : 0);
    }
}
