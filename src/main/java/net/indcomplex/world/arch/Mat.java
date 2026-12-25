/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.arch;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** A building material: full block + stairs + slab. */
public final class Mat {
    public final Block full, stairB, slabB;
    public Mat(Block f, Block st, Block sl) { full = f; stairB = st; slabB = sl; }
    /** m("stone_bricks") derives stone_brick_stairs/slab; m("oak_planks") derives oak_stairs/slab; or m(full, stair, slab). */
    public static Mat m(String full) {
        String base = full.endsWith("_planks") ? full.substring(0, full.length() - 7) : full.endsWith("_bricks") ? full.substring(0, full.length() - 1) : full.startsWith("smooth_") || full.equals("snow_block") ? full : full;
        if (full.equals("bricks")) base = "brick"; if (full.equals("nether_bricks")) base = "nether_brick"; if (full.equals("snow_block")) return new Mat(Buf.blk("snow_block"), Buf.blk("smooth_quartz_stairs"), Buf.blk("smooth_quartz_slab"));
        return new Mat(Buf.blk(full), Buf.blk(base + "_stairs"), Buf.blk(base + "_slab"));
    }
    public static Mat m(String full, String stair, String slab) { return new Mat(Buf.blk(full), Buf.blk(stair), Buf.blk(slab)); }
    public BlockState f() { return full.defaultBlockState(); }
    public BlockState stair(Direction facing, boolean top) { return Buf.stair(stairB, facing, top); }
    public BlockState slab(boolean top) { return Buf.slab(slabB, top); }
}
