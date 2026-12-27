/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.yard;

import net.indcomplex.core.Checks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Turnkey Coastal Shipyard & Naval Port Builder module. */
public final class CoastalYardModule {
    private CoastalYardModule() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(CoastalYardNet::register);
        Checks.add("coastal_yard", CoastalYardCheck::run);
        // Restore saved player-built coastal yards AFTER DockDef.settle (which runs at HIGHEST)
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (ServerStartedEvent e) -> CoastalYardData.restoreAll(e.getServer().overworld()));
    }
}
