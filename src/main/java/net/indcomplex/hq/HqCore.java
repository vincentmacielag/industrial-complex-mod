/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class HqCore {
    private HqCore() {}

    public static void init(IEventBus modBus) {
        HqBlocks.register();
        HqTabs.register();
        modBus.addListener(HqNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 20 == 11) HqQueue.tick(e.getServer());
            if (e.getServer().getTickCount() % 100 == 37 && Hq.on()) HqNames.tick(e.getServer());
        });
    }
}
