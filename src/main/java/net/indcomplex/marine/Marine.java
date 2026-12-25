/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.marine;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;

public final class Marine {
    private Marine() {}

    public static void init(IEventBus modBus) {
        MarineParts.init();
        if (FMLEnvironment.dist.isClient()) modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(MarineShopModel::register));
        MarineCheck.register();
    }
}
