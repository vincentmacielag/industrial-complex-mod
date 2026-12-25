/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.Checks;

import java.util.UUID;

final class StaffCheck {
    private StaffCheck() {}

    static void run(Checks.Report r) {
        for (Role role : Role.values()) {
            int day = 0;
            for (int i = 0; i < 20; i++) day += OilStaff.charge(role, i);
            r.check("20 wage periods of " + role.title + " make one day's wage", day == role.wage, day);
        }
        r.check("jet pays most, then diesel, gasoline, refined, crude",
                OilStaff.unitPrice(Product.JET, 1) > OilStaff.unitPrice(Product.DIESEL, 1) && OilStaff.unitPrice(Product.DIESEL, 1) > OilStaff.unitPrice(Product.GASOLINE, 1)
                        && OilStaff.unitPrice(Product.GASOLINE, 1) > OilStaff.unitPrice(Product.REFINED, 1) && OilStaff.unitPrice(Product.REFINED, 1) > OilStaff.unitPrice(Product.CRUDE, 1));
        StaffData.Crew c = new StaffData.Crew();
        c.hired = 0b10101; c.waiting = 0b100; c.left[2] = 77; c.periods[4] = 9;
        StaffData.Crew back = StaffData.read(StaffData.write(c));
        r.check("the pay roll saves and loads", back.hired == c.hired && back.waiting == c.waiting && back.left[2] == 77 && back.periods[4] == 9);

        RefinerySite s = new RefinerySite("check", new UUID(0, 2), "");
        s.add(Product.REFINED, 100 * RefinerySite.MB);
        s.fill(Product.REFINED, 40);
        r.check("the loader takes every filled barrel", OilStaff.load(s) == 40 && s.depot[Product.REFINED.ordinal()] == 40);
        OilSites limit = new OilSites();
        limit.sold(s.owner, Product.JET, 5, Product.JET.perDay - 3);
        r.check("the daily sales limit holds", limit.left(s.owner, Product.JET, 5) == 3 && limit.left(s.owner, Product.JET, 6) == Product.JET.perDay);

        for (OilPlots.Plot plot : OilPlots.all()) {
            boolean in = true;
            for (Role role : Role.values()) for (int[] cell : StaffCrew.round(s, role)) {
                var at = plot.at(cell[0], cell[1], 0);
                in &= plot.pad().has(at.getX(), at.getZ());
            }
            r.check("the staff posts of " + plot.id() + " are on the pad", in);
        }
    }
}
