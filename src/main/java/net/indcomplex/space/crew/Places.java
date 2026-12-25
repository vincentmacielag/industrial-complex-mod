/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.crew;

import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The two places the game builds: the cabin in orbit and the lander on the Moon. */
public final class Places {
    private Places() {}

    private static final int R = 4, H = 5;

    /** A 9 x 9 cabin with windows all round and a window in the floor over the planet. Safe to call every time. */
    static void cabin(ServerLevel orbit) {
        BlockPos c = Trip.CABIN;
        if (orbit.getBlockState(c.offset(-R, 0, -R)).is(CrewInit.HULL.get()) && orbit.getBlockState(c.offset(R - 1, 1, 0)).is(CrewInit.PANEL.get())) return;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) for (int y = 0; y <= H; y++) {
            boolean wall = Math.abs(x) == R || Math.abs(z) == R, corner = Math.abs(x) == R && Math.abs(z) == R;
            BlockState s = Blocks.AIR.defaultBlockState();
            if (y == 0) s = Math.abs(x) <= 1 && Math.abs(z) <= 1 ? Blocks.GLASS.defaultBlockState() : CrewInit.HULL.get().defaultBlockState();
            else if (y == H) s = Math.abs(x) == 2 && Math.abs(z) == 2 ? Blocks.SEA_LANTERN.defaultBlockState() : CrewInit.HULL.get().defaultBlockState();
            else if (wall) s = !corner && y >= 2 && y <= 3 && Math.min(Math.abs(x), Math.abs(z)) <= 2
                    ? Blocks.GLASS.defaultBlockState() : CrewInit.HULL.get().defaultBlockState();
            orbit.setBlock(c.offset(x, y, z), s, Block.UPDATE_ALL);
        }
        orbit.setBlock(c.offset(R - 1, 1, 0), CrewInit.PANEL.get().defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Stands the lander up if there is room (never over somebody's block) and returns a free spot to stand on. */
    static BlockPos landingSite(ServerLevel moon) {
        BlockPos l = MoonTravel.LANDER;
        boolean there = false;
        for (int y = 0; y < 24 && !there; y++) there = moon.getBlockState(l.above(y)).is(CrewInit.DESCENT.get());
        if (!there) {
            for (int y = 0; y < 24; y++) {
                if (!moon.getBlockState(l.above(y)).isAir()) continue;
                moon.setBlock(l.above(y), CrewInit.DESCENT.get().defaultBlockState(), Block.UPDATE_ALL);
                break;
            }
        }
        return clearSpot(moon, MoonTravel.SITE);
    }

    static BlockPos ground(ServerLevel lv, BlockPos p) {
        BlockPos d = clearSpot(lv, p);
        while (d.getY() > lv.getMinBuildHeight() && lv.getFluidState(d.below()).isEmpty() && lv.getBlockState(d.below()).getCollisionShape(lv, d.below()).isEmpty())
            d = d.below();
        if (safe(lv, d)) return d;
        BlockPos near = near(lv, p);
        if (near != null) return near;
        BlockPos spawn = clearSpot(lv, lv.getSharedSpawnPos());
        near = near(lv, spawn);
        return near != null ? near : spawn;
    }

    /** A safe spot within 3 blocks of p, its own level first, or null. */
    public static BlockPos near(BlockGetter lv, BlockPos p) {
        for (int dy : new int[] {0, 1, -1, 2, -2, 3, -3})
            for (int r = 0; r <= 3; r++)
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++)
                    if (Math.max(Math.abs(x), Math.abs(z)) == r && safe(lv, p.offset(x, dy, z))) return p.offset(x, dy, z);
        return null;
    }

    static boolean safe(BlockGetter lv, BlockPos at) {
        BlockPos under = at.below();
        BlockState floor = lv.getBlockState(under);
        if (!free(lv, at) || !free(lv, at.above()) || !lv.getFluidState(at).isEmpty() || lv.getFluidState(under).is(FluidTags.LAVA)) return false;
        if (floor.is(Blocks.MAGMA_BLOCK) || floor.is(BlockTags.CAMPFIRES) || floor.is(Blocks.CACTUS)) return false;
        return !lv.getFluidState(under).isEmpty() || !floor.getCollisionShape(lv, under).isEmpty();
    }

    private static boolean free(BlockGetter lv, BlockPos at) {
        BlockState s = lv.getBlockState(at);
        return s.getCollisionShape(lv, at).isEmpty() && !lv.getFluidState(at).is(FluidTags.LAVA) && !s.is(BlockTags.FIRE);
    }

    /** The first place at or above p with two free blocks over something to stand on. */
    static BlockPos clearSpot(ServerLevel lv, BlockPos p) {
        lv.getChunk(p);
        for (BlockPos at = p; at.getY() < lv.getMaxBuildHeight() - 2; at = at.above())
            if (lv.getBlockState(at).getCollisionShape(lv, at).isEmpty() && lv.getBlockState(at.above()).getCollisionShape(lv, at.above()).isEmpty()
                    && lv.getFluidState(at).isEmpty())
                return at;
        return p;
    }
}
