/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.kits;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Shared pieces of the two kit yards: fence with a gate, floodpoles, sheds. */
final class Common {
    private Common() {}
    static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState(), COARSE = Blocks.COARSE_DIRT.defaultBlockState(), PAD = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(),
            POST = Blocks.POLISHED_ANDESITE.defaultBlockState(), BARS = Blocks.IRON_BARS.defaultBlockState(), BRICK = Blocks.STONE_BRICKS.defaultBlockState(),
            GRAY = Blocks.GRAY_CONCRETE.defaultBlockState(), WHITE = Blocks.WHITE_CONCRETE.defaultBlockState(), PANE = Blocks.GLASS_PANE.defaultBlockState(),
            LANTERN = Blocks.LANTERN.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState(), ROOF = Blocks.SMOOTH_STONE.defaultBlockState();

    /** Perimeter fence (posts every 4, bars between) with a 5-wide gate gap at v = 0 centred on gu, a lintel and gate posts. */
    static void fence(Site s, int gu) {
        for (int u = 0; u < s.w; u++) for (int v = 0; v < s.d; v++) {
            boolean edge = u == 0 || v == 0 || u == s.w - 1 || v == s.d - 1;
            if (!edge) continue;
            if (v == 0 && u >= gu - 2 && u <= gu + 2) continue;
            boolean post = (u % 4 == 0 && (v == 0 || v == s.d - 1)) || (v % 4 == 0 && (u == 0 || u == s.w - 1)) || (u == 0 || u == s.w - 1) && (v == 0 || v == s.d - 1);
            if (post) s.fill(u, v, 1, u, v, 3, POST); else s.fill(u, v, 1, u, v, 2, BARS);
        }
        s.fill(gu - 3, 0, 1, gu - 3, 0, 4, POST); s.fill(gu + 3, 0, 1, gu + 3, 0, 4, POST);
        s.fill(gu - 2, 0, 4, gu + 2, 0, 4, Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
        s.set(gu - 3, 0, 5, LANTERN); s.set(gu + 3, 0, 5, LANTERN);
    }

    /** A lantern pole. */
    static void pole(Site s, int u, int v, int h) {
        s.fill(u, v, 1, u, v, h, Blocks.DARK_OAK_FENCE.defaultBlockState());
        s.set(u, v, h + 1, LANTERN);
    }

    /** Small shed: brick walls 3 high, flat roof, front (v = v1) door at du with two window slots; door faces the gate. */
    static void shed(Site s, int u1, int v1, int u2, int v2, int du, BlockState wall) {
        s.fill(u1, v1, 0, u2, v2, 0, PAD);
        s.walls(u1, v1, 1, u2, v2, 3, wall);
        s.fill(u1, v1, 4, u2, v2, 4, ROOF);
        for (int u = u1 + 2; u <= u2 - 2; u += 3) if (u != du && Math.abs(u - du) > 1) { s.set(u, v1, 2, PANE); s.set(u, v2, 2, PANE); }
        s.set(du, v1, 1, Blocks.AIR.defaultBlockState()); s.set(du, v1, 2, Blocks.AIR.defaultBlockState());
        s.door(du, v1, 1, Blocks.DARK_OAK_DOOR.defaultBlockState(), s.f.getOpposite());
        s.set((u1 + u2) / 2, (v1 + v2) / 2, 3, Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
    }
    static Direction unused() { return null; }
}
