/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.arms.ArmsData;
import net.indcomplex.arms.DefCo;
import net.indcomplex.arms.Trade;
import net.indcomplex.core.Checks;
import net.indcomplex.factions.Embassy;

final class SupplyCapCheck {
    private SupplyCapCheck() {}

    static void run(Checks.Report r) {
        var server = r.server;
        long day = Bank.day(server);

        // supply agreements and arms orders against the shop price
        for (String p : new String[]{"pistol_ammo", "rifle_ammo", "shotgun_shells", "steel_ingot", "service_pistol"}) {
            String id = Prices.ind(p);
            long shop = PriceRules.cheapest(id, day);
            if (shop <= 0) continue;
            int flat = (int) Math.max(14, shop * 3);
            double pay = Embassy.payEach(flat, shop, true), bonus = Embassy.bonusEach(flat, shop, true);
            r.check("supply agreement " + p + ": pay and bonus stay under the shop price " + shop, pay > 0 && pay + bonus <= shop * 0.85 + 1e-6
                    && Embassy.payEach(flat, shop, false) == 0.9 * flat, pay + " + " + bonus);
        }
        int orders = 0;
        java.util.List<String> over = new java.util.ArrayList<>();
        ArmsData none = new ArmsData();
        for (DefCo.Co co : DefCo.ALL.values()) for (long d = day; d < day + 10; d++) for (Trade.Order o : Trade.orders(server, none, co, d, 80, 0, 5, 1.12)) {
            long shop = PriceRules.cheapest(o.item(), d);
            if (shop <= 0) continue;
            orders++;
            if (o.unit() > Math.max(1, (long) Math.floor(shop * 0.85 + 1e-6))) over.add(co.id() + " " + o.item() + " " + o.unit() + " > 85% of " + shop);
        }
        r.check("arms company orders never pay more than 85% of a shop price (" + orders + " orders on shop goods)", orders > 0 && over.isEmpty(),
                over.size() > 8 ? over.subList(0, 8) + " of " + over.size() : over);
    }
}
