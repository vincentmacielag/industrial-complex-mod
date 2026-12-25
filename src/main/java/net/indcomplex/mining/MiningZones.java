/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** True inside a mine or quarry zone (the box of a site): dynamite, blasting charges and drill rigs may work there even where the land is protected. */
public final class MiningZones {
    private MiningZones() {}
    public static boolean in(Level level, BlockPos pos) {
        if (level == null || level.dimension() != Level.OVERWORLD) return false;
        return MineSites.at(pos.getX(), pos.getZ()) != null;
    }
    public static boolean allowsBlast(Level level, BlockPos pos) { return in(level, pos); }
    public static boolean allowsMining(Level level, BlockPos pos) { return in(level, pos); }
}
