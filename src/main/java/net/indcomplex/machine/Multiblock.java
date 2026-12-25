/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/** Footprint math. Controller = local (0,0,0) = front-left-bottom. right = facing.ccw, back = facing.opposite. */
public final class Multiblock {
    private Multiblock() {}

    public static BlockPos cell(BlockPos origin, Direction facing, int i, int j, int k) {
        Direction right = facing.getCounterClockWise(), back = facing.getOpposite();
        return origin.relative(right, i).above(j).relative(back, k);
    }

    public static List<BlockPos> cells(BlockPos origin, Direction facing, MachineType t) {
        List<BlockPos> out = new ArrayList<>(t.w * t.d * t.h);
        for (int j = 0; j < t.h; j++) for (int k = 0; k < t.d; k++) for (int i = 0; i < t.w; i++)
            out.add(cell(origin, facing, i, j, k));
        return out;
    }

    /** Blocks touching the machine from outside (for automation I/O). */
    public static List<BlockPos> neighbors(BlockPos origin, Direction facing, MachineType t) {
        List<BlockPos> inside = cells(origin, facing, t);
        java.util.Set<BlockPos> set = new java.util.LinkedHashSet<>();
        for (BlockPos p : inside) for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            if (!inside.contains(n)) set.add(n.immutable());
        }
        return new ArrayList<>(set);
    }
}
