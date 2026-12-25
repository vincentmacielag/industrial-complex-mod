/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aero;

import java.util.HashMap;
import java.util.Map;

/** How much more an aerospace product pays than its job-table price (contracts and issuer bids): engines x12-18, aircraft x6 of an already big base. */
public final class AeroPay {
    private AeroPay() {}
    static final Map<String, Double> K = new HashMap<>();
    /** Pay multiplier on the base price for this item (id with or without namespace); 1 for everything else. */
    public static double k(String item) {
        if (item == null) return 1;
        int c = item.indexOf(':');
        return K.getOrDefault(c >= 0 ? item.substring(c + 1) : item, 1.0);
    }
}
