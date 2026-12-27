/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.neoforged.bus.api.IEventBus;

public final class LaunchModule {
    private LaunchModule() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(LaunchNet::register);
        LaunchCheck.init();
        LaunchBuyCheck.init();
        net.indcomplex.turnkey.Turnkey.afterInstall = (p, c) -> {
            if (!c.what.startsWith("launch_")) return "";
            var land = net.indcomplex.property.PropertyData.get(p.server.overworld()).claimAt(c.cx, c.cz);
            String missing = land == null || !land.isMember(p.getUUID()) ? "" : LaunchReady.missing(p, land);
            return land == null || !land.isMember(p.getUUID()) ? "" : missing.isEmpty() ? "Everything is there: ready to launch." : "Still missing to launch: " + missing + ". See Launch Site on the tablet.";
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { LaunchLand.forget(); LaunchLook.forget(); });
    }
}
