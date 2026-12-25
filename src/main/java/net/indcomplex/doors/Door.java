/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** One whole door: every panel of the same block and facing connected in its plane. origin = bottom cell at the viewer's left. */
public record Door(BlockPos origin, Direction facing, int width, int height, List<BlockPos> cells) {
    /** Viewer's right when standing outside looking at the door. */
    public static Direction right(Direction facing) { return facing.getCounterClockWise(); }

    static boolean same(BlockState a, BlockState b) {
        return a.getBlock() == b.getBlock() && a.getValue(DoorPanelBlock.FACING) == b.getValue(DoorPanelBlock.FACING);
    }

    public static Door find(BlockGetter level, BlockPos pos) {
        BlockState first = level.getBlockState(pos);
        if (!GarageDoors.isPanel(first.getBlock())) return null;
        Direction f = first.getValue(DoorPanelBlock.FACING), r = right(f);
        Direction[] ways = {Direction.UP, Direction.DOWN, r, r.getOpposite()};
        Set<BlockPos> seen = new LinkedHashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        seen.add(pos.immutable()); todo.add(pos.immutable());
        while (!todo.isEmpty() && seen.size() < 128) {
            BlockPos p = todo.poll();
            for (Direction d : ways) {
                BlockPos n = p.relative(d);
                if (!seen.contains(n) && same(first, level.getBlockState(n))) { seen.add(n); todo.add(n); }
            }
        }
        int minC = Integer.MAX_VALUE, maxC = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (BlockPos p : seen) {
            int c = col(pos, p, r);
            minC = Math.min(minC, c); maxC = Math.max(maxC, c); minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
        }
        // origin: the lowest, then leftmost, cell that really is a panel
        BlockPos origin = null;
        for (BlockPos p : seen) if (origin == null || p.getY() < origin.getY() || p.getY() == origin.getY() && col(pos, p, r) < col(pos, origin, r)) origin = p;
        return new Door(origin, f, maxC - minC + 1, maxY - minY + 1, List.copyOf(seen));
    }

    private static int col(BlockPos from, BlockPos p, Direction right) {
        return (p.getX() - from.getX()) * right.getStepX() + (p.getZ() - from.getZ()) * right.getStepZ();
    }

    /** Where one cell sits: {column from the viewer's left, width, row from the bottom, height}. Straight lines only, cheap. */
    public static int[] place(BlockGetter level, BlockPos pos, BlockState s) {
        Direction r = right(s.getValue(DoorPanelBlock.FACING));
        int left = run(level, pos, s, r.getOpposite()), rt = run(level, pos, s, r), down = run(level, pos, s, Direction.DOWN), up = run(level, pos, s, Direction.UP);
        return new int[]{left, left + rt + 1, down, down + up + 1};
    }

    private static int run(BlockGetter level, BlockPos pos, BlockState s, Direction d) {
        BlockPos.MutableBlockPos m = pos.mutable();
        int n = 0;
        while (n < 15) {
            m.move(d);
            BlockState o = level.getBlockState(m);
            if (!same(s, o)) break;
            n++;
        }
        return n;
    }

    public int lift(BlockGetter level) {
        BlockState s = level.getBlockState(origin);
        return GarageDoors.isPanel(s.getBlock()) ? s.getValue(DoorPanelBlock.LIFT) : 0;
    }

    /** Box of the whole door in the world (full cells). */
    public AABB bounds() {
        AABB b = null;
        for (BlockPos p : cells) b = b == null ? new AABB(p) : b.minmax(new AABB(p));
        return b;
    }

    /** The space the curtain moves through, plus a margin outside and inside. */
    public AABB swept(double out, double in) {
        AABB b = bounds();
        double fx = facing.getStepX(), fz = facing.getStepZ();
        if (fz != 0) {
            double plane = fz > 0 ? b.maxZ : b.minZ;
            return new AABB(b.minX + 0.05, b.minY, Math.min(plane + fz * out, plane - fz * in), b.maxX - 0.05, b.maxY, Math.max(plane + fz * out, plane - fz * in));
        }
        double plane = fx > 0 ? b.maxX : b.minX;
        return new AABB(Math.min(plane + fx * out, plane - fx * in), b.minY, b.minZ + 0.05, Math.max(plane + fx * out, plane - fx * in), b.maxY, b.maxZ - 0.05);
    }

    /** Positive = outside of the door plane, negative = inside. */
    public double side(double x, double z) {
        AABB b = bounds();
        double fx = facing.getStepX(), fz = facing.getStepZ();
        double plane = fz != 0 ? (fz > 0 ? b.maxZ : b.minZ) : (fx > 0 ? b.maxX : b.minX);
        return fz != 0 ? (z - plane) * fz : (x - plane) * fx;
    }
}
