/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.chain;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** 043 chain: one page per contract that makes or buys everything its product needs. */
public final class ChainModule {
    private ChainModule() {}
    public static void init(IEventBus modBus) {
        modBus.addListener(ChainNet::register);
        NeoForge.EVENT_BUS.addListener(ChainNet::commands);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { ChainRun.tick(e.getServer()); });
        NeoForge.EVENT_BUS.addListener(ChainCheck::demo);
        net.indcomplex.core.Checks.add("chain", ChainCheck::run);
    }
}
