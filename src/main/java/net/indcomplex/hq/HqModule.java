/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.indcomplex.core.Checks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;

public final class HqModule {
    private HqModule() {}

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, HqConfig.SPEC, "indcomplex-hq.toml");
        net.indcomplex.landsale.LandModule.init(modBus);
        net.indcomplex.campus.CampusModule.init(modBus);
        HqCore.init(modBus);
        // Each part checks at once and cleans up. No r.after(): done() follows right here.
        Checks.add("hq", r -> {
            net.indcomplex.landsale.LandCheck.run(r);
            net.indcomplex.campus.CampusCheck.run(r);
            HqCheck.run(r);
            r.done();
        });
    }
}
