/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.civil;

import net.indcomplex.economy.Prices;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.console.WallBlock;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.space.site.PieceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.function.Function;

/** Cancelling a half-built site: pieces the owner already broke off and kept are not refunded a second time. */
public final class SiteRefund {
    private SiteRefund() {}

    private static boolean sold(Block b) { return b instanceof PieceBlock || b instanceof WallBlock; }

    /** List price of every piece among the first "placed" blocks of the job that is not standing there any more. */
    public static long gone(Function<BlockPos, BlockState> world, List<BlockPos> pos, List<BlockState> state, int placed) {
        long sum = 0;
        for (int i = 0; i < Math.min(placed, pos.size()); i++) {
            Block b = state.get(i).getBlock();
            if (sold(b) && world.apply(pos.get(i)).getBlock() != b) sum += Prices.base(BuiltInRegistries.BLOCK.getKey(b).toString());
        }
        return sum;
    }
    public static long gone(ServerLevel lv, List<BlockPos> pos, List<BlockState> state, int placed) { return gone(lv::getBlockState, pos, state, placed); }

    /** A sentence when a mount of this job already holds a rocket (cancelling would remove it from under the rocket), else null. */
    public static String holds(ServerLevel lv, List<BlockPos> pos, List<BlockState> state, int placed) {
        for (int i = 0; i < Math.min(placed, pos.size()); i++)
            if (state.get(i).getBlock() instanceof PieceBlock b && b.piece.equals("launch_mount")
                    && Assembly.holds(SpaceData.get(lv.getServer()), pos.get(i), OwnerKey.of(lv, pos.get(i))))
                return "The launch mount of this site holds a rocket: open the mount and take the rocket apart first.";
        return null;
    }
}
