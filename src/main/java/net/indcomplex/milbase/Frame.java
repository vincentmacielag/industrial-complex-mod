/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;

import java.util.Map;

/** Where a building's own frame (front = south) lies in the world. */
public record Frame(BlockPos origin, Rotation turn) {
    public BlockPos at(BlockPos local) { return local.rotate(turn).offset(origin); }
    public Direction face(Direction local) { return turn.rotate(local); }

    public static Frame solve(Map<String, BlockPos> local, Map<String, BlockPos> world) {
        Frame found = null;
        for (Rotation r : Rotation.values()) {
            BlockPos origin = null;
            int n = 0;
            boolean fits = true;
            for (var e : local.entrySet()) {
                BlockPos w = world.get(e.getKey());
                if (w == null) continue;
                BlockPos o = w.subtract(e.getValue().rotate(r));
                if (origin != null && !origin.equals(o)) { fits = false; break; }
                origin = o;
                n++;
            }
            if (!fits || n < 2) continue;
            if (found != null) return null;
            found = new Frame(origin, r);
        }
        return found;
    }
}
