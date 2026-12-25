/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import java.util.HashMap;
import java.util.Map;

public final class Saturation {
    public static final double FLOOR = 0.50;
    private static long day = Long.MIN_VALUE;
    private static final Map<String, Integer> SOLD = new HashMap<>();

    private Saturation() {}

    /** Fractional bid drop per unit sold today. $27 plate: ~0.1%; $1,000: ~1.2%; $200,000: 25% (cap). */
    public static double drop(long basePrice) {
        return Math.min(0.25, 0.001 * Math.pow(Math.max(1, basePrice) / 30.0, 0.7));
    }

    private static synchronized int sold(String id, long today) {
        if (today != day) { day = today; SOLD.clear(); }
        return SOLD.getOrDefault(id, 0);
    }

    private static double at(int units, double d) { return Math.max(FLOOR, 1.0 - units * d); }

    /** Live multiplier on the bid for the next single unit. */
    public static double mult(String id, long today, long basePrice) {
        return at(sold(id, today), drop(basePrice));
    }

    /** Average multiplier (relative to an unsaturated bid) over the next n units: used to pay a batch sale. */
    public static double batchMult(String id, long today, long basePrice, int n) {
        int u = sold(id, today);
        double d = drop(basePrice), s = 0;
        for (int i = 0; i < n; i++) s += at(u + i, d);
        return s / Math.max(1, n);
    }

    public static synchronized void record(String id, long today, int n) {
        sold(id, today);
        SOLD.merge(id, n, Integer::sum);
    }
}
