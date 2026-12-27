/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

public final class WarTargets {
    private WarTargets() {}
    public static BlockPos raid(MinecraftServer s, UUID owner) { return Director.objective(s, owner); }
}
