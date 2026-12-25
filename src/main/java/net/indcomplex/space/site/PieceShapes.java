/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Collision of the pieces, matching the block models (tools/gen_space.py). The tall shapes are drawn only. */
final class PieceShapes {
    private PieceShapes() {}
    static VoxelShape of(String piece, Direction facing) {
        return switch (piece) {
            case "tower_section" -> Block.box(2, 0, 2, 14, 16, 14);
            case "catch_arm" -> Block.box(2, 4, 2, 14, 12, 14);
            case "launch_mount" -> Block.box(2, 0, 2, 14, 8, 14);
            case "landing_pad" -> Block.box(0, 0, 0, 16, 2, 16);
            case "flight_console" -> facing.getAxis() == Direction.Axis.Z ? Block.box(0, 0, 3, 16, 14, 13) : Block.box(3, 0, 0, 13, 14, 16);
            case "tracking_dish" -> Block.box(2, 0, 2, 14, 16, 14);
            case "propellant_tank" -> Block.box(1, 0, 1, 15, 16, 15);
            case "flame_deflector" -> Block.box(0, 0, 0, 16, 10, 16);
            default -> Shapes.block();
        };
    }
}
