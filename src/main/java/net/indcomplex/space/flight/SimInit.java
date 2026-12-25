/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight;

import net.indcomplex.space.Profiles;
import net.indcomplex.space.SpaceApi;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** SIM's start: the three flight plans, the launch buttons and the flight tick. */
public final class SimInit {
    private SimInit() {}
    public static void init() {
        Profiles.register(Profiles.HOP, new HopperProfile());
        Profiles.register(Profiles.ORBIT, new HeronProfile());
        Profiles.register(Profiles.STATIC_FIRE, new StaticFireProfile());
        SpaceApi.launch = new LaunchControl();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> FlightTick.tick(e.getServer()));
    }
}
