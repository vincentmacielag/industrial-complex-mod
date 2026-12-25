/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.turnkey.install;

import net.indcomplex.turnkey.Turnkey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class InstallModule {
    private InstallModule() {}

    public static void init(IEventBus modBus) {
        Turnkey.installer = new Install.Seam();
        modBus.addListener(InstallNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            int t = e.getServer().getTickCount();
            if (t % 20 == 7) Install.sweep(e.getServer());
            if (t % 4 == 1) Install.placeOne(e.getServer());
            if (t % 40 == 13) InstallNet.marks(e.getServer());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> InstallNet.forget());
        InstallCheck.init();
        TurnkeyCheck.init();
    }
}
