/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import java.util.HashMap;
import java.util.Map;

/** Pay multiplier on the base price for pharma equipment (contracts + issuer bids). Read by economy/Contracts next to AeroPay. */
public final class PharmaPay {
    private PharmaPay() {}
    static final Map<String, Double> K = new HashMap<>();
    public static double k(String item) {
        if (item == null) return 1;
        int c = item.indexOf(':');
        return K.getOrDefault(c >= 0 ? item.substring(c + 1) : item, 1.0);
    }
}
