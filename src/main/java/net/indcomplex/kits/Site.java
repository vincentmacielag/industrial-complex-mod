/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.kits;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A kit footprint: local (u = right, v = forward / away from the player, h = up from the floor) mapped into the world, plus the build steps and the site checks. */
final class Site {
    final BlockPos origin;      // world position of local (0,0,0): the floor level of the yard
    final Direction f, r;
    final int w, d, maxH;
    final int[][] top;          // terrain top y per column (filled by check)
    final List<Consumer<ServerLevel>> steps = new ArrayList<>();

    Site(BlockPos click, Direction f, int w, int d, int maxH) {
        this.f = f; this.r = f.getClockWise(); this.w = w; this.d = d; this.maxH = maxH;
        this.origin = click.relative(f, 1).relative(r, -(w / 2));
        this.top = new int[w][d];
    }

    BlockPos pos(int u, int v, int h) { return origin.relative(r, u).relative(f, v).above(h); }
    int floorY() { return origin.getY(); }

    // ---- step recording
    void set(int u, int v, int h, BlockState s) { BlockPos p = pos(u, v, h); steps.add(lv -> lv.setBlock(p, s, 3)); }
    void fill(int u1, int v1, int h1, int u2, int v2, int h2, BlockState s) {
        for (int h = h1; h <= h2; h++) for (int v = v1; v <= v2; v++) for (int u = u1; u <= u2; u++) set(u, v, h, s);
    }
    void walls(int u1, int v1, int h1, int u2, int v2, int h2, BlockState s) {
        for (int h = h1; h <= h2; h++) for (int v = v1; v <= v2; v++) for (int u = u1; u <= u2; u++)
            if (u == u1 || u == u2 || v == v1 || v == v2) set(u, v, h, s);
    }
    void door(int u, int v, int h, BlockState door, Direction facing) {
        set(u, v, h, door.setValue(net.minecraft.world.level.block.DoorBlock.FACING, facing).setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER));
        set(u, v, h + 1, door.setValue(net.minecraft.world.level.block.DoorBlock.FACING, facing).setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
    }
    void then(Consumer<ServerLevel> c) { steps.add(c); }

    /** Level the ground: dirt fill below the floor, gravel floor, clear everything above (trees, bushes, rocks). One step per column, first in the queue. */
    void terrain(net.minecraft.world.level.block.state.BlockState floorA, BlockState floorB) {
        int fy = floorY();
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) {
            BlockPos base = pos(u, v, 0); int tp = top[u][v];
            boolean alt = ((base.getX() * 31 + base.getZ() * 17) & 7) < 2;
            steps.add(lv -> {
                for (int y = tp + 1; y < fy; y++) lv.setBlock(new BlockPos(base.getX(), y, base.getZ()), Blocks.DIRT.defaultBlockState(), 2);
                lv.setBlock(new BlockPos(base.getX(), fy - 1, base.getZ()), Blocks.DIRT.defaultBlockState(), 2);
                lv.setBlock(base, alt ? floorB : floorA, 2);
                for (int y = fy + 1; y <= fy + maxH; y++) {
                    BlockPos p = new BlockPos(base.getX(), y, base.getZ());
                    if (!lv.getBlockState(p).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                }
            });
        }
    }

    // ---- checks
    static boolean natural(BlockState s) {
        return s.isAir() || s.canBeReplaced() || s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(BlockTags.TERRACOTTA)
                || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(BlockTags.SNOW) || s.is(BlockTags.ICE) || s.is(BlockTags.STONE_ORE_REPLACEABLES)
                || s.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES) || s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COPPER_ORES)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.MUD) || s.is(Blocks.COARSE_DIRT)
                || s.is(BlockTags.FLOWERS) || s.is(Blocks.CACTUS) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BEDROCK);
    }

    /** Fills top[][] and returns null if the ground is fine, or the reason it is not (water / buildings / steep / unloaded). */
    String scan(ServerLevel lv) {
        int fy = floorY(), water = 0, built = 0, steep = 0, minT = Integer.MAX_VALUE, maxT = Integer.MIN_VALUE;
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) {
            BlockPos c = pos(u, v, 0);
            if (!lv.hasChunkAt(c)) return "part of the site isn't loaded yet: stand closer and try again";
            int t = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()) - 1;
            top[u][v] = t; minT = Math.min(minT, t); maxT = Math.max(maxT, t);
            BlockPos tp = new BlockPos(c.getX(), t, c.getZ());
            BlockState s = lv.getBlockState(tp);
            if (!s.getFluidState().isEmpty() || !lv.getFluidState(tp.above()).isEmpty()) water++;
            else if (!natural(s) || !natural(lv.getBlockState(tp.below())) || lv.getBlockEntity(tp) != null) built++;
            if (Math.abs(t - fy) > 3) steep++;
        }
        if (water > 0) return "there is water on the site (" + water + " wet columns): pick dry land";
        if (built > 0) return "the site is blocked by buildings or roads (" + built + " columns): pick open ground " + w + " x " + d + " blocks";
        if (steep > 0) return "the ground is too steep or uneven (varies " + (maxT - minT) + " blocks, max 3 from where you clicked): pick flatter ground";
        return null;
    }

    /** Null if every sampled spot is buildable by this player, else the refusal. */
    String ownership(ServerPlayer p) {
        for (int u = 0; u < w; u += 2) for (int v = 0; v < d; v += 2) {
            if (!net.indcomplex.core.Hooks.canBuild.can(p, pos(u, v, 1))) return "this isn't your land: part of the site is on someone else's property or protected ground";
        }
        for (int u : new int[]{0, w - 1}) for (int v : new int[]{0, d - 1})
            if (!net.indcomplex.core.Hooks.canBuild.can(p, pos(u, v, 1))) return "this isn't your land: part of the site is on someone else's property or protected ground";
        return null;
    }

    /** Dev: heights only, no refusal. */
    void scanLoose(ServerLevel lv) {
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) {
            BlockPos c = pos(u, v, 0);
            int t = lv.hasChunkAt(c) ? lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()) - 1 : floorY() - 1;
            top[u][v] = Math.max(floorY() - 6, Math.min(floorY() + 6, t));
        }
    }
}
