/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharmalab;

import java.util.Map;

/**
 * Money numbers of the lab (additions_design/economy.md, section 3): the order factor of the five medicines, and which lab items no
 * buyer takes. Intermediates and unreleased packs have large computed list prices, so selling them would pay more than the supplies.
 */
public final class PharmaLabPay {
    private PharmaLabPay() {}

    private static final Map<String, Double> K = Map.of("indcomplex:rehydration_salts", 8.8, "indcomplex:saline_vials", 7.9,
            "indcomplex:allergy_tablets", 6.4, "indcomplex:injector_pens", 8.6, "indcomplex:vaccine_vials", 6.6);

    /** Order budgets count the goods at this many times their list price (1 for everything that is not a lab medicine). */
    public static double k(String itemId) { return K.getOrDefault(itemId, 1.0); }

    /** True for what only the next lab machine takes: every job output except the five released medicines. */
    public static boolean noBuyer(String itemId) {
        if (!itemId.startsWith("indcomplex:")) return false;
        String path = itemId.substring(11);
        return PharmaLabJobs.OUTPUTS.contains(path) && !PharmaLab.PRODUCTS.contains(path);
    }
}
