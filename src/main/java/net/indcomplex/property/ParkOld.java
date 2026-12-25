/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;

import static net.minecraft.world.level.block.Blocks.*;

final class ParkOld {
    private ParkOld() {}
    private static final Direction N = Direction.NORTH, S = Direction.SOUTH, W = Direction.WEST;
    private static final net.minecraft.world.level.block.state.BlockState AIR_ = AIR.defaultBlockState();

    // ---------- park furniture ----------
    /** Realty office by the gate. Front faces SOUTH onto the road. */
    static Blueprint office(BlockPos originMin, Block deskBlock) {
        int w = ParkLayout.OFF_W, d = ParkLayout.OFF_D, wh = 5;
        Blueprint bp = new Blueprint(w, d, wh + 4, Tier.MARGIN, originMin, Direction.SOUTH);
        for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) bp.set(x, 0, z, ((x + z) & 1) == 0 ? SMOOTH_QUARTZ : POLISHED_ANDESITE);
        bp.fill(4, 0, -3, 13, 0, -1, POLISHED_ANDESITE);
        bp.ring(0, 0, w - 1, d - 1, 1, wh, WHITE_CONCRETE);
        bp.ring(0, 0, w - 1, d - 1, 1, 1, STONE_BRICKS);
        for (int x : new int[]{0, 5, 12, w - 1}) { bp.fill(x, 1, 0, x, wh, 0, BRICKS); bp.fill(x, 1, d - 1, x, wh, d - 1, BRICKS); }
        for (int z : new int[]{0, d - 1}) { bp.fill(0, 1, z, 0, wh, z, BRICKS); bp.fill(w - 1, 1, z, w - 1, wh, z, BRICKS); }
        bp.fill(0, wh + 1, 0, w - 1, wh + 1, d - 1, GRAY_CONCRETE);
        bp.ring(-1, -1, w, d, wh + 1, wh + 1, STONE_BRICKS);
        bp.ring(0, 0, w - 1, d - 1, wh + 2, wh + 2, Buildings.slab(STONE_BRICK_SLAB, false));
        for (int x = 1; x <= w - 2; x++) { bp.set(x, 1, 0, DARK_OAK_PLANKS); for (int y = 2; y <= 4; y++) bp.set(x, y, 0, GLASS); bp.set(x, 5, 0, DARK_OAK_PLANKS); }
        for (int x : new int[]{5, 12}) bp.fill(x, 1, 0, x, 5, 0, BRICKS);
        bp.fill(8, 1, 0, 9, 4, 0, AIR_);
        Buildings.door(bp, 8, 1, 0, DARK_OAK_DOOR, S, false); Buildings.door(bp, 9, 1, 0, DARK_OAK_DOOR, S, true);
        for (int y = 3; y <= 4; y++) { bp.set(8, y, 0, GLASS_PANE); bp.set(9, y, 0, GLASS_PANE); }
        for (int x = 2; x <= w - 3; x++) for (int z = -2; z <= -1; z++) bp.set(x, 5, z, (x & 1) == 0 ? BLUE_WOOL : WHITE_WOOL);
        for (int z : new int[]{3, 4, 7, 8}) for (int y = 3; y <= 4; y++) { bp.set(0, y, z, GLASS_PANE); bp.set(w - 1, y, z, GLASS_PANE); }
        for (int x : new int[]{3, 4, 5, 12, 13, 14}) for (int y = 3; y <= 4; y++) bp.set(x, y, d - 1, GLASS_PANE);
        // reception desk flanked by counter, chairs, map table, shelves
        bp.set(8, 1, 5, Buildings.face(deskBlock, N));
        for (int x : new int[]{7, 9}) { bp.set(x, 1, 5, SPRUCE_PLANKS); bp.set(x, 2, 5, Buildings.slab(SMOOTH_QUARTZ_SLAB, false)); }
        bp.set(8, 1, 7, Buildings.stairs(OAK_STAIRS, S, false));
        for (int x = 2; x <= 5; x++) bp.set(x, 1, 3, Buildings.stairs(DARK_OAK_STAIRS, S, false));
        bp.set(w - 3, 1, 4, CARTOGRAPHY_TABLE); bp.set(w - 5, 1, 4, LECTERN);
        for (int x = 2; x <= w - 3; x++) { bp.set(x, 1, d - 2, BOOKSHELF); if ((x & 1) == 0) bp.set(x, 2, d - 2, BOOKSHELF); }
        bp.set(w - 2, 1, 8, CHEST);
        Buildings.ceilingLights(bp, 3, 2, w - 3, d - 3, wh + 1, 4);
        return bp;
    }

    /** Park entrance gate spanning the entry road: local x = 3 deep, local z = 13 across the road. */
    static Blueprint gate(BlockPos originMin) {
        Blueprint bp = new Blueprint(3, 13, 12, 2, originMin, Direction.NORTH);
        for (int z : new int[]{0, 1, 11, 12}) bp.fill(0, 0, z, 2, 9, z, BRICKS);
        for (int z : new int[]{0, 12}) bp.fill(0, 0, z, 2, 9, z, STONE_BRICKS);
        for (int z = 2; z <= 10; z++) { bp.fill(0, 9, z, 2, 9, z, GRAY_CONCRETE); bp.fill(0, 8, z, 2, 8, z, BLACK_CONCRETE); bp.fill(0, 7, z, 2, 7, z, GRAY_CONCRETE); }
        for (int z : new int[]{0, 1, 11, 12}) { bp.fill(0, 10, z, 2, 10, z, STONE_BRICK_SLAB); bp.set(1, 10, z, SEA_LANTERN); }
        for (int z = 2; z <= 10; z++) bp.set(1, 10, z, Buildings.slab(STONE_BRICK_SLAB, false));
        return bp;
    }
}
