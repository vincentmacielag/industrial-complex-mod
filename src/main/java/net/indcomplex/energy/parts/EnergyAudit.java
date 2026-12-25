/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import net.indcomplex.economy.Prices;
import net.indcomplex.energy.PlantType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.Set;

/** /indcenergy audit: for every part, cheapest and dearest price any plant pays against the raw cost of its inputs (job audit for the plant market). */
final class EnergyAudit {
    private EnergyAudit() {}

    static void run(CommandSourceStack src) {
        int bad = 0, n = 0; double lo = 99, hi = 0; String loId = "", hiId = "";
        for (PartData.Size s : PartData.SIZE.values()) {
            long base = PlantMarket.baseOf(s.id());
            if (base <= 0) { src.sendSystemMessage(Component.literal("NO PRICE " + s.id())); bad++; continue; }
            double cost = 0;
            for (var j : net.indcomplex.machine.Jobs.producing(EnergyParts.OWN.get(s.id()).get()).map(x -> x.inputs()).orElse(java.util.List.of())) {
                var items = j.ingredient().getItems();
                if (items.length > 0) cost += Prices.base(Prices.idOf(items[0].getItem())) * j.count();
            }
            double minPay = 1e18, maxPay = 0;
            for (PlantType t : PlantType.values()) {
                Set<String> fam = PlantMarket.families(t.id);
                if (!fam.contains(s.family())) continue;
                double tf = PartData.kPay + PartData.paySlope * (t.priceFactor - 1.0);
                for (int sc = 1; sc <= 2; sc++) {
                    minPay = Math.min(minPay, base * tf * PartData.fit[Math.min(2, Math.abs(s.size() - sc))] * (t.certifiedOnly ? 1.0 : 0.75) * PartData.floor);
                    maxPay = Math.max(maxPay, base * tf * PartData.fit[Math.min(2, Math.abs(s.size() - sc))] * 1.3 * PlantMarket.URGENT * PlantMarket.PREMIUM[2]);
                }
            }
            if (maxPay == 0) continue;
            n++;
            double r = maxPay / Math.max(1, cost), r0 = minPay / Math.max(1, cost);
            if (r > hi) { hi = r; hiId = s.id(); } if (r0 < lo) { lo = r0; loId = s.id(); }
        }
        final String m = "plant parts audited " + n + ", unpriced " + bad + ". Worst case floor price / input cost: " + String.format("%.2f", lo) + " (" + loId + "). Best case ceiling / input cost: " + String.format("%.2f", hi) + " (" + hiId + ")";
        src.sendSuccess(() -> Component.literal(m), false);
        System.out.println("[energy audit] " + m);
    }
}
