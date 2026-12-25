/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.OilField;
import net.indcomplex.oil.PumpjackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class PumpLayout {
    private PumpLayout() {}

    public static final int COLS = 8, ROWS = 6;
    /** from the field's edge to the middle of an outer place */
    private static final int INSET = 20;
    private static final int[][] SHIFT = {{0, 0}, {3, 0}, {-3, 0}, {0, 3}, {0, -3}, {6, 0}, {-6, 0}, {0, 6}, {0, -6}};

    /** The middle (x, z) of every place, in the order they are filled: every second place first, each as far from the others as it goes. */
    public static List<int[]> places(OilPlots.Rect f) {
        List<int[]> left = new ArrayList<>(), out = new ArrayList<>();
        int w = f.x1() - f.x0() - 2 * INSET, d = f.z1() - f.z0() - 2 * INSET;
        for (int i = 0; i < COLS; i++)
            for (int j = 0; j < ROWS; j++)
                left.add(new int[]{f.x0() + INSET + i * w / (COLS - 1), f.z0() + INSET + j * d / (ROWS - 1), (i + j) & 1});
        while (!left.isEmpty()) {
            int[] best = null;
            long far = -1;
            for (int[] c : left) {
                if (out.size() < COLS * ROWS / 2 && c[2] != 0) continue;
                long near;
                if (out.isEmpty()) near = -(sq(c[0] - (f.x0() + f.x1()) / 2) + sq(c[1] - (f.z0() + f.z1()) / 2)) + (1L << 40);
                else {
                    near = Long.MAX_VALUE;
                    for (int[] o : out) near = Math.min(near, sq(c[0] - o[0]) + sq(c[1] - o[1]));
                }
                if (near > far) { far = near; best = c; }
            }
            left.remove(best);
            out.add(best);
        }
        return out;
    }

    private static long sq(long v) { return v * v; }

    /** On the grid the old installer used (corner first, every 14 blocks). Nothing of the new layout ever stands on it. */
    static boolean oldGrid(OilPlots.Rect f, int x, int z) {
        return f.has(x, z) && Math.floorMod(x - f.x0() - 6, 14) == 0 && Math.floorMod(z - f.z0() - 6, 14) == 0;
    }

    static List<BlockPos> cells(BlockPos origin) { return Multiblock.cells(origin, Direction.SOUTH, Oil.PUMPJACK.get().type); }

    /** A pumpjack of these already stands at this place. */
    static boolean taken(int[] place, Iterable<Long> pumps) {
        for (long k : pumps) {
            BlockPos p = BlockPos.of(k);
            if (Math.abs(p.getX() - place[0]) <= 10 && Math.abs(p.getZ() - place[1]) <= 14) return true;
        }
        return false;
    }

    static boolean ready(ServerLevel lv, int x, int z) { return ChunkGate.ready(lv, x - 24, z - 32, x + 32, z + 32); }

    private static boolean loaded(ServerLevel lv, int x, int z) {
        for (int cx = (x - 32) >> 4; cx <= (x + 32) >> 4; cx++)
            for (int cz = (z - 32) >> 4; cz <= (z + 32) >> 4; cz++) if (!ChunkGate.hasChunk(lv, cx, cz)) return false;
        return true;
    }

    /**
     * The controller position for a pumpjack at this (loaded) place, null when nothing there is clear. own = cells of the pumpjack
     * that is being moved. ticks = it must pump at least this fast there.
     */
    static BlockPos spot(ServerLevel lv, OilPlots.Plot plot, int[] place, Set<BlockPos> own, int ticks) {
        OilPlots.Rect f = plot.field();
        int minX = 99, maxX = -99, minZ = 99, maxZ = -99;
        for (BlockPos q : cells(BlockPos.ZERO)) {
            minX = Math.min(minX, q.getX()); maxX = Math.max(maxX, q.getX()); minZ = Math.min(minZ, q.getZ()); maxZ = Math.max(maxZ, q.getZ());
        }
        // while the ground crew works, the ground as it is now
        Integer level = OilFlat.busy(lv.getServer(), plot.id()) ? null : OilFlat.level(lv.getServer(), plot.id());
        for (int[] s : SHIFT) {
            int x = place[0] + s[0] - (minX + maxX) / 2, z = place[1] + s[1] - (minZ + maxZ) / 2;
            if (oldGrid(f, x, z)) x++;
            if (!ChunkGate.hasBlock(lv, x, z)) continue;
            int y = level != null ? level + 1 : lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (PumpjackBlockEntity.ticksPerBarrel(OilField.richnessAt(lv, x, z)) > ticks) continue;
            BlockPos origin = new BlockPos(x, y, z);
            if (clear(lv, f, origin, own)) return origin;
        }
        return null;
    }

    /** On natural ground, nothing but air and loose plants in the way. */
    static boolean clear(ServerLevel lv, OilPlots.Rect field, BlockPos origin, Set<BlockPos> own) {
        AABB box = null;
        for (BlockPos q : cells(origin)) {
            if (!field.has(q.getX(), q.getZ()) || !ChunkGate.around(lv, q)) return false;
            BlockState now = lv.getBlockState(q);
            if (!own.contains(q) && !now.isAir() && !(now.canBeReplaced() && now.getFluidState().isEmpty())) return false;
            if (q.getY() == origin.getY()) {
                BlockState under = lv.getBlockState(q.below());
                if (!under.isFaceSturdy(lv, q.below(), Direction.UP) || !PlayerThings.natural(under)) return false;
            }
            box = box == null ? new AABB(q) : box.minmax(new AABB(q));
        }
        return lv.getEntitiesOfClass(LivingEntity.class, box).isEmpty();
    }

    /** How many of up to n more pumpjacks have a place. A place that is not loaded counts: it is loaded and looked at when set up. */
    static int room(ServerLevel lv, OilPlots.Plot plot, RefinerySite s, int n) {
        int room = 0, ticks = PumpjackBlockEntity.ticksPerBarrel(OilLand.RICHNESS);
        for (int[] place : places(plot.field())) {
            if (room >= n) break;
            if (taken(place, s.pumpjacks)) continue;
            if (!loaded(lv, place[0], place[1]) || spot(lv, plot, place, new HashSet<>(), ticks) != null) room++;
        }
        return room;
    }
}
