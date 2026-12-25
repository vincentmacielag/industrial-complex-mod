/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles2;

import net.minecraft.world.level.Level;

public final class FuelPrice {
    private FuelPrice() {}
    public static volatile java.util.function.ToDoubleFunction<Level> perLitre = l -> 1.0;
    public static volatile java.util.function.ToDoubleFunction<Level> perLitreAviation = l -> 1.8;
    public static double price(Level l, boolean aviation) { return Math.max(0.1, (aviation ? perLitreAviation : perLitre).applyAsDouble(l)); }
}
