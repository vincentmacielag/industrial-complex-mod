/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

public final class CampusModule {
    private CampusModule() {}
    public static void init(IEventBus modBus) {
        modBus.addListener(CampusNet::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> Stepper.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> Stepper.forget());
        Crew.init();
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new Presets()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> SiteSale.forget());   // 042 milsite
        MilSiteCheck.register();
        net.indcomplex.core.Checks.add("flat", FlatCheck::run);
        net.indcomplex.landsale.Busy.add(c -> Campus.busy(c.kind, c.id) ? "Builders are working on this land. Cancel the build order first." : null);
    }
}
