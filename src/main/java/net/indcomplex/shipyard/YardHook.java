/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

public final class YardHook {
    private YardHook() {}

    public interface Fleet {
        /** Does the warship class with this id (ffg_w, ddg_w ...) exist, and can a player own one? */
        boolean exists(String id);
        /** Put one into the water for this player. False = nothing was spawned (then nobody pays). */
        boolean deliver(ServerLevel lv, BlockPos at, float yaw, String id, UUID owner);
    }

    public static volatile Fleet fleet;

    public static boolean can(String id) { Fleet f = fleet; return f != null && Warships.is(id) && f.exists(id); }
}
