/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

/** Placing and lighting street lamps. */
public final class Lamps {
    private Lamps() {}
    /** Place a whole lamp post whose foot stands at base (the arm and lantern point toward facing). height = blocks from foot to head (5-6). */
    public static boolean place(LevelAccessor l, BlockPos base, Direction facing, int height) {
        BlockState foot = Routines.LAMP.get().defaultBlockState().setValue(LampBlock.FACING, facing);
        if (!l.getBlockState(base).canBeReplaced() && !l.isEmptyBlock(base)) return false;
        l.setBlock(base, foot, 18);
        grow(l, base, facing, height);
        return true;
    }
    static void grow(LevelAccessor l, BlockPos base, Direction facing, int height) {
        BlockState b = Routines.LAMP.get().defaultBlockState().setValue(LampBlock.FACING, facing);
        long tod = l instanceof Level lv ? Hours.tod(lv) : 6000;
        for (int i = 1; i < height; i++) {
            BlockPos p = base.above(i);
            BlockState cur = l.getBlockState(p);
            if (!cur.isAir() && !cur.canBeReplaced()) { if (i > 2) break; else { for (int j = i - 1; j >= 0; j--) l.setBlock(base.above(j), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18); return; } }
            boolean head = i == height - 1;
            BlockState st = b.setValue(LampBlock.PART, head ? LampBlock.Part.HEAD : LampBlock.Part.POLE);
            if (head) st = st.setValue(LampBlock.LIT, Glow.lampOn(tod, p));
            l.setBlock(p, st, 18);
        }
    }
    /** Switch one head to what the clock says. */
    static void sync(Level l, BlockPos p, BlockState s, long tod) {
        if (s.getValue(LampBlock.PART) != LampBlock.Part.HEAD) return;
        boolean want = Glow.lampOn(tod, p);
        if (want != s.getValue(LampBlock.LIT)) l.setBlock(p, s.setValue(LampBlock.LIT, want), 2);
    }
}
