/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.automation;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class Walker {
    /** No gain for this long, or no path at all, is one failed try. */
    static final int PATIENCE = 200, TRIES = 3;

    private BlockPos goal, stand;
    private double best;
    private int since, repathCd, tries;

    public enum Result { WALKING, ARRIVED, GAVE_UP }

    public void reset() { goal = stand = null; tries = 0; repathCd = 0; }

    /** The cells a machine stands in, or just the target block. */
    public static List<BlockPos> footprint(Level level, BlockPos target) {
        if (ChunkGate.has(level, target) && level.getBlockEntity(target) instanceof ProductionMachineBlockEntity pm)
            return Multiblock.cells(target, pm.facing(), pm.machineType());
        // 043 crew: a rack or shelf is as wide as it is, not just its first cell
        if (ChunkGate.has(level, target) && level.getBlockState(target).getBlock() instanceof net.indcomplex.storage.StorageBlock b && b.cells() > 1) {
            var unit = net.indcomplex.storage.StorageBlock.unitAt(level, target, level.getBlockState(target));
            if (unit != null) {
                List<BlockPos> out = new ArrayList<>();
                for (int k = 0; k < b.cells(); k++) out.add(b.cell(unit.getBlockPos(), level.getBlockState(target).getValue(net.indcomplex.storage.StorageBlock.FACING), k));
                return out;
            }
        }
        return List.of(target);
    }

    private static boolean free(Level l, BlockPos p) { return ChunkGate.has(l, p) && l.getBlockState(p).getCollisionShape(l, p).isEmpty(); }

    /** Every free cell with a floor beside the footprint, at its floor level or below: one step for a machine, two for a box on a shelf or on another box. */
    public static List<BlockPos> stands(Level level, BlockPos target) {
        List<BlockPos> cells = footprint(level, target), out = new ArrayList<>();
        int low = level.getBlockEntity(target) instanceof ProductionMachineBlockEntity ? -1 : -2;
        for (BlockPos c : cells) {
            if (c.getY() != target.getY()) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) for (int dy = 0; dy >= low; dy--) {
                BlockPos n = c.relative(d).above(dy);
                if (cells.contains(n) || out.contains(n)) continue;
                if (free(level, n) && free(level, n.above()) && !free(level, n.below())) { out.add(n); break; }
            }
        }
        return out;
    }

    /** Close enough to work: beside any part of a machine, or within reach of a single block. */
    public static boolean arrived(Mob m, BlockPos target) {
        List<BlockPos> cells = footprint(m.level(), target);
        double reach = cells.size() > 1 && m.level().getBlockEntity(target) instanceof ProductionMachineBlockEntity ? 1.9 : 2.7;
        for (BlockPos c : cells) {
            if (c.getY() != target.getY()) continue;
            if (Math.hypot(m.getX() - (c.getX() + .5), m.getZ() - (c.getZ() + .5)) <= reach && Math.abs(m.getY() - c.getY()) <= 2.6) return true;
        }
        return false;
    }

    /** Call every tick while the mob should be at the target. */
    public Result walk(Mob m, BlockPos target, double speed) {
        if (arrived(m, target)) { m.getNavigation().stop(); reset(); return Result.ARRIVED; }
        if (!target.equals(goal)) { reset(); goal = target.immutable(); }
        if (stand != null) {
            double d = m.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(stand));
            if (d < best - 0.5) { best = d; since = m.tickCount; }
            else if (m.tickCount - since > PATIENCE) { stand = null; tries++; repathCd = 0; }
        }
        if (tries >= TRIES) { m.getNavigation().stop(); reset(); return Result.GAVE_UP; }
        if (--repathCd > 0 && !m.getNavigation().isDone()) return Result.WALKING;
        if (repathCd > 0) return Result.WALKING;
        repathCd = 30;
        List<BlockPos> sides = new ArrayList<>(stands(m.level(), target));
        BlockPos here = m.blockPosition();
        sides.sort(Comparator.comparingDouble(p -> p.distSqr(here)));
        // each failed try starts at another side; at most four path calculations a time
        int from = sides.isEmpty() ? 0 : (tries * sides.size() / TRIES) % sides.size();
        for (int k = 0; k < Math.min(4, sides.size()); k++) {
            BlockPos s = sides.get((from + k) % sides.size());
            Path path = m.getNavigation().createPath(s, 0);
            if (path == null || !path.canReach()) continue;
            if (!s.equals(stand)) { stand = s; best = m.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(s)); since = m.tickCount; }
            m.getNavigation().moveTo(path, speed);
            if (m.getNavigation().isDone()) m.getMoveControl().setWantedPosition(s.getX() + .5, s.getY(), s.getZ() + .5, speed);
            return Result.WALKING;
        }
        stand = null; tries++;
        repathCd = 20;
        return Result.WALKING;
    }
}
