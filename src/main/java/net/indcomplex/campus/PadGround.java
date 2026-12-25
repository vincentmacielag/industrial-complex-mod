/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.Set;

public final class PadGround {
    private PadGround() {}

    public static boolean wildLeaves(BlockState s) { return Ground.wildLeaves(s); }
    /** the blocks of the wild tree this log belongs to; empty = the log is somebody's */
    public static Set<BlockPos> tree(ServerLevel lv, BlockPos log) { return Ground.tree(lv, log); }
    public static int gen(ServerLevel lv, int x, int z) { return Ground.gen(lv, x, z); }
    /** what still stands in the box after wild animals were moved aside (people too) */
    public static Entity clearWay(ServerLevel lv, AABB box, AABB keepOut) { return Ground.clearWay(lv, box, true, keepOut); }
}
