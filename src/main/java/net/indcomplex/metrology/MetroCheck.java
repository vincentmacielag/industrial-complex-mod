/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.metrology;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Jobs;

/** Part of /indc check tools. */
public final class MetroCheck {
    private MetroCheck() {}

    private static final String[] ITEMS = {"caliper_beam", "digital_caliper", "dial_indicator", "magnetic_base", "micrometer_frame", "micrometer"};

    public static void run(Checks.Report r) {
        for (String id : ITEMS) {
            var job = Jobs.get(id);
            r.check("measuring: " + id + " has a job", job != null);
        }
        for (String id : new String[]{"digital_caliper", "dial_indicator", "magnetic_base", "micrometer"}) {
            long v = Prices.base(Prices.ind(id));
            r.check("measuring: " + id + " has a price", v > 0, v);
        }
        var shaft = Jobs.get("shaft");
        if (!r.check("measuring: the shaft job is there to measure", shaft != null)) return;
        Drawing.Spec ground = new Drawing.Spec(10, 12000, ""), turned = Drawing.of(shaft, "indcomplex:shaft");
        boolean a = true, c = true, same = true;
        for (long seed = 0; seed < 200; seed++) {
            int good = Drawing.trueSize(turned, 0, seed), bad = Drawing.trueSize(turned, 2, seed);
            int ga = Drawing.reading(good, Metrology.CAL_U, Metrology.CAL_STEP, seed), gc = Drawing.reading(bad, Metrology.CAL_U, Metrology.CAL_STEP, seed);
            a &= Drawing.verdict(turned, ga, Metrology.CAL_U) == Drawing.PASS;
            c &= Drawing.verdict(turned, gc, Metrology.CAL_U) == Drawing.FAIL;
            same &= good == Drawing.trueSize(turned, 0, seed);
        }
        r.check("measuring: every A shaft reads PASS with calipers", a, turned);
        r.check("measuring: every C shaft is rejected", c);
        r.check("measuring: the same part measures the same twice", same);
        r.check("measuring: calipers can't judge 0.010, a micrometer can", Drawing.verdict(ground, 12000, Metrology.CAL_U) == Drawing.CANNOT && Drawing.verdict(ground, 12001, Metrology.MIC_U) == Drawing.PASS);
        Setup lathe = new Setup(net.minecraft.core.BlockPos.ZERO, "shaft", true, 42);
        boolean started = !lathe.within();
        for (int i = 0; i < 200 && !lathe.within(); i++) {
            if (lathe.x != 0) lathe.adjust(lathe.x > 0 ? 1 : 3, 1);
            if (lathe.y != 0) lathe.adjust(lathe.y > 0 ? 2 : 4, 1);
        }
        r.check("measuring: a 4-jaw starts out and can be brought in", started && lathe.within());
    }
}
