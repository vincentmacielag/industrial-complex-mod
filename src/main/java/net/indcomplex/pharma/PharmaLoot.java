/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.indcomplex.security.SecItems;
import net.indcomplex.underworld.Hot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.util.RandomSource;

/** What the locked storage holds. Face value of a full HQ is about $90k; fences pay roughly half to two thirds. */
public final class PharmaLoot {
    private PharmaLoot() {}
    static ItemStack med(String id, int n) { return new ItemStack(Meds.ITEMS.get(id).get(), n); }

    public static List<ItemStack> roll(CabinetBlock.Kind kind, boolean hq, RandomSource r) {
        List<ItemStack> out = new ArrayList<>();
        switch (kind) {
            case DRUG -> {
                String[] pool = {"painkillers", "antidote", "quick_heal", "quick_heal", "adrenaline_shot", "stim_shot", "night_eye_drops"};
                int n = 3 + r.nextInt(3);
                for (int i = 0; i < n; i++) out.add(med(pool[r.nextInt(pool.length)], 1 + r.nextInt(3)));
                if (r.nextInt(5) == 0) out.add(med("trauma_kit", 1));
                out.add(Hot.make("rx_stock", 1 + r.nextInt(2), ""));
            }
            case FRIDGE -> {
                out.add(Hot.make("pharma", 2 + r.nextInt(2), ""));
                out.add(med("trauma_kit", 1 + r.nextInt(2)));
                if (r.nextInt(10) < 3) out.add(Hot.make("prototype", 1, ""));
            }
            case SAFE -> {
                out.add(Hot.make("pharma_data", 1 + r.nextInt(2), ""));
                if (r.nextInt(10) < 6) out.add(Hot.make("prototype", 1, ""));
                out.add(SecItems.cash(2000 + r.nextInt(4000)));
            }
            case TILL -> out.add(SecItems.cash(hq ? 1500 : 400 + r.nextInt(1100)));
        }
        return out;
    }
    public static List<ItemStack> roll(CabinetBlock.Kind kind, boolean hq, java.util.Random r) { return roll(kind, hq, RandomSource.create(r.nextLong())); }
}
