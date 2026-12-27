/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.milbase;

import net.neoforged.bus.api.IEventBus;

/** 043 milbases: registers the selectable-layout Military Base Builder network channel. */
public final class MilBaseBuildModule {
    private MilBaseBuildModule() {}
    public static void init(IEventBus modBus) {
        modBus.addListener(MilBaseNet::register);
    }
}
