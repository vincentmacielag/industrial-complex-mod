/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.neoforged.neoforge.common.NeoForge;

public final class Orders {
    private Orders() {}
    public static void init() {
        NeoForge.EVENT_BUS.addListener(Triggers::commands);
        NeoForge.EVENT_BUS.addListener(Triggers::join);
        NeoForge.EVENT_BUS.addListener(Triggers::leave);
        NeoForge.EVENT_BUS.addListener(Triggers::tick);
        NeoForge.EVENT_BUS.addListener(Triggers::stopped);
        FetchCheck.init();   // 043 crew: /indc check crewfetch
        CrewCheck.init();
    }
}
