/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.kits;

import net.indcomplex.machine.MachineType;
import net.indcomplex.oil.Barrels;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.OilBuild;
import net.indcomplex.oil.OilField;
import net.indcomplex.oil.PumpjackBlockEntity;
import net.indcomplex.oil.StorageTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** Player oil field: 29 x 24 fenced gravel yard, 3 pumpjack wellheads (each with its own storage tank), a shed. */
final class OilKit {
    private OilKit() {}
    static final int W = 29, D = 24, MAXH = 10;
    static final int[] WELLS = {3, 13, 23};   // pumpjack u0 (3 wide), v0 = 6 (9 deep)
    static final int WV = 6;

    /** Which wells sit on oil (richness >= 0.2) for this site. */
    static boolean[] rich(net.minecraft.server.level.ServerLevel lv, Site s) {
        boolean[] ok = new boolean[3];
        for (int i = 0; i < 3; i++) { BlockPos p = s.pos(WELLS[i], WV, 1); ok[i] = OilField.richnessAt(lv, p.getX(), p.getZ()) >= 0.2; }
        return ok;
    }

    static void plan(Site s, boolean[] ok) {
        s.terrain(Common.GRAVEL, Common.COARSE);
        Common.fence(s, W / 2);
        for (int i = 0; i < 3; i++) {
            int u0 = WELLS[i];
            s.fill(u0 - 1, 4, 0, u0 + 3, 16, 0, Common.PAD);
            if (ok[i]) {
                BlockPos ctl = s.pos(u0, WV, 1);
                s.then(lv -> OilBuild.placeMachine(lv, Oil.PUMPJACK.get(), ctl, s.f.getOpposite(), MachineType.PUMPJACK, false));
                BlockPos tank = s.pos(u0 + 1, WV - 1, 1);
                s.then(lv -> { lv.setBlock(tank, Oil.TANK.get().defaultBlockState(), 3); });
                s.then(lv -> { if (lv.getBlockEntity(ctl) instanceof PumpjackBlockEntity be) { be.refreshRich(); be.sync(); } });
            } else {   // dry hole: capped wellhead
                s.fill(u0, WV + 3, 1, u0 + 2, WV + 5, 1, Blocks.COBBLESTONE.defaultBlockState());
                s.fill(u0 + 1, WV + 4, 2, u0 + 1, WV + 4, 3, Blocks.IRON_BARS.defaultBlockState());
            }
            s.fill(u0 + 1, 17, 0, u0 + 1, 20, 0, Common.POST);    // flow line toward the shed
        }
        s.fill(2, 20, 0, 26, 20, 0, Common.POST);                 // header pipe
        Common.shed(s, 10, 17, 18, 22, 14, Common.BRICK);
        s.fill(11, 21, 1, 17, 21, 1, Blocks.BOOKSHELF.defaultBlockState());
        s.set(12, 18, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
        s.set(16, 18, 1, Blocks.BARREL.defaultBlockState());
        for (int i = 0; i < 4; i++) s.set(21 + (i % 2), 18 + i / 2, 1, Oil.CRUDE_BLOCK.get().defaultBlockState());
        for (int[] p : new int[][]{{2, 2}, {W - 3, 2}, {2, D - 3}, {W - 3, D - 3}, {W / 2, 14}, {7, 2}, {W - 8, 2}}) Common.pole(s, p[0], p[1], 5);
    }
    static String tipDone(boolean[] ok) { int n = 0; for (boolean b : ok) if (b) n++; return n + " of 3 wells on oil"; }
    @SuppressWarnings("unused") static void unused(StorageTankBlockEntity t) { t.insert(Barrels.Kind.CRUDE, 0); }
}
