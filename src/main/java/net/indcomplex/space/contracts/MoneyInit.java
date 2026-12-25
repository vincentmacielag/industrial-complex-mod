/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.contracts;

import net.indcomplex.space.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** MONEY start: offers, ledger, payouts, satellites; sets SpaceApi.money and the console's "contracts" tab. */
public final class MoneyInit {
    private MoneyInit() {}
    public static void init(IEventBus modBus) {
        Desk desk = new Desk();
        SpaceApi.money = desk;
        ConsoleTabs.register("contracts", desk);
        Space.LISTENERS.add(Payouts::event);
        OwnerKey.RENAMES.add((from, to) -> {
            var s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (s != null) Payouts.rename(SpaceData.get(s), from, to);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % 100 == 13) Payouts.tick(e.getServer());
        });
    }
}
