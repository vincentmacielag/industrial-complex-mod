/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech;

import net.indcomplex.core.Checks;
import net.indcomplex.tech.factory.TechFactory;
import net.indcomplex.tech.office.TechOffice;
import net.indcomplex.tech.products.TechProducts;
import net.neoforged.bus.api.IEventBus;

public final class Tech {
    private Tech() {}
    public static final String LANE = "tech";

    public static boolean on() { return net.indcomplex.core.Lanes.on(LANE); }

    public static void init(IEventBus modBus) {
        TechProducts.init(modBus);
        TechFactory.init(modBus);
        TechOffice.init(modBus);
        Checks.add(LANE, TechCheck::run);
    }
}
