/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import net.indcomplex.core.Checks;
import net.neoforged.bus.api.IEventBus;

/**
 * 043 defense_industry: module entry point.
 * Must be initialized in Modules.init AFTER Tank, Vehicles, Defense, Sentry, Fortify, Aero, AirDef,
 * ProductLine, and Avionics so all existing items and jobs exist before DefenseJobs updates recipes.
 */
public final class DefenseIndustry {
    private DefenseIndustry() {}

    public static void init(IEventBus modBus) {
        DefenseOrigin.init();
        DefenseItems.init();
        DefenseJobs.init();
        Checks.add("defense_industry", DefenseIndustryCheck::run);
    }
}
