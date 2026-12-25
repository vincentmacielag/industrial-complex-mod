/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.minecraft.server.MinecraftServer;

/** Told about flight events (server). Events: the names in MissionProfile.Event, plus "abort". The flight record is already updated. */
public interface FlightListener {
    void on(MinecraftServer s, Flight f, String event);
}
