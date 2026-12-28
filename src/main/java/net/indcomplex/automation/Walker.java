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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class Walker {
    /** No gain for this long, or no path at all, is one failed try. */
    static final int PATIENCE = 200, TRIES = 4;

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

    private static boolean badFloor(Block b) {
        return b instanceof WallBlock || b instanceof FenceBlock || b instanceof IronBarsBlock
                || b instanceof DoorBlock || b instanceof FenceGateBlock;
    }

    private static boolean standable(Level l, BlockPos n) {
        if (!ChunkGate.has(l, n)) return false;
        var ns = l.getBlockState(n);
        if (!ns.getFluidState().isEmpty()) return false;
        var shape = ns.getCollisionShape(l, n);
        if (!shape.isEmpty() && shape.max(Direction.Axis.Y) > 0.5) return false;
        var above = l.getBlockState(n.above());
        if (!above.getFluidState().isEmpty() || !above.getCollisionShape(l, n.above()).isEmpty()) return false;
        var belowState = l.getBlockState(n.below());
        if (badFloor(belowState.getBlock())) return false;
        var floor = belowState.getCollisionShape(l, n.below());
        return !floor.isEmpty() && floor.max(Direction.Axis.Y) <= 1.0;
    }

    /** Every free cell with a floor beside the footprint, at its floor level or below: one step for a machine, two for a box on a shelf or on another box. */
    public static List<BlockPos> stands(Level level, BlockPos target) {
        List<BlockPos> cells = footprint(level, target), out = new ArrayList<>();
        int low = level.getBlockEntity(target) instanceof ProductionMachineBlockEntity ? -1 : -2;
        Direction pref = null;
        if (ChunkGate.has(level, target)) {
            if (level.getBlockEntity(target) instanceof ProductionMachineBlockEntity pm) pref = pm.facing();
            else if (level.getBlockState(target).getBlock() instanceof net.indcomplex.storage.StorageBlock)
                pref = level.getBlockState(target).getValue(net.indcomplex.storage.StorageBlock.FACING);
        }
        if (pref != null) {
            for (BlockPos c : cells) {
                if (c.getY() != target.getY()) continue;
                for (int dy = 0; dy >= low; dy--) {
                    BlockPos n = c.relative(pref).above(dy);
                    if (cells.contains(n) || out.contains(n)) continue;
                    if (standable(level, n)) { out.add(n); break; }
                }
            }
        }
        for (BlockPos c : cells) {
            if (c.getY() != target.getY()) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (d == pref) continue;
                for (int dy = 0; dy >= low; dy--) {
                    BlockPos n = c.relative(d).above(dy);
                    if (cells.contains(n) || out.contains(n)) continue;
                    if (standable(level, n)) { out.add(n); break; }
                }
            }
        }
        return out;
    }

    /** True when a solid opaque wall block lies strictly between mob m and target cell c. */
    private static boolean wallBetween(Mob m, BlockPos c, List<BlockPos> cells) {
        Level l = m.level();
        BlockPos mp = m.blockPosition();
        double sx = m.getX(), sy = m.getY() + 0.8, sz = m.getZ();
        double tx = c.getX() + 0.5, ty = c.getY() + 0.5, tz = c.getZ() + 0.5;
        for (double t : new double[]{0.25, 0.5, 0.75}) {
            BlockPos bp = BlockPos.containing(sx + (tx - sx) * t, sy + (ty - sy) * t, sz + (tz - sz) * t);
            if (bp.getX() == mp.getX() && bp.getZ() == mp.getZ()) continue;
            boolean inTarget = false;
            for (BlockPos cell : cells) if (cell.getX() == bp.getX() && cell.getZ() == bp.getZ()) { inTarget = true; break; }
            if (inTarget) continue;
            if (ChunkGate.has(l, bp)) {
                var st = l.getBlockState(bp);
                Block blk = st.getBlock();
                if (!st.getCollisionShape(l, bp).isEmpty()
                        && !(blk instanceof DoorBlock)
                        && !(blk instanceof FenceGateBlock)
                        && !(blk instanceof net.indcomplex.doors.DoorPanelBlock)) return true;
            }
        }
        return false;
    }

    /** Close enough to work: beside any part of a machine, or within reach of a single block. */
    public static boolean arrived(Mob m, BlockPos target) {
        List<BlockPos> cells = footprint(m.level(), target);
        double reach = cells.size() > 1 && m.level().getBlockEntity(target) instanceof ProductionMachineBlockEntity ? 1.9 : 2.7;
        for (BlockPos c : cells) {
            if (c.getY() != target.getY()) continue;
            if (Math.hypot(m.getX() - (c.getX() + .5), m.getZ() - (c.getZ() + .5)) <= reach && Math.abs(m.getY() - c.getY()) <= 2.6
                    && !wallBetween(m, c, cells)) return true;
        }
        return false;
    }

    /** Call every tick while the mob should be at the target. */
    public Result walk(Mob m, BlockPos target, double speed) {
        if (arrived(m, target)) { m.getNavigation().stop(); reset(); return Result.ARRIVED; }
        if (!target.equals(goal)) { reset(); goal = target.immutable(); }
        if (stand != null) {
            double d = m.position().distanceTo(Vec3.atBottomCenterOf(stand));
            if (d < best - 0.5) { best = d; since = m.tickCount; }
            else if (m.tickCount - since > PATIENCE) { stand = null; tries++; repathCd = 0; }
            if (stand != null && m.getNavigation().isDone() && d < 2.2)
                m.getMoveControl().setWantedPosition(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, speed);
        }
        if (tries >= TRIES) { m.getNavigation().stop(); reset(); return Result.GAVE_UP; }
        if (--repathCd > 0 && !m.getNavigation().isDone()) return Result.WALKING;
        if (repathCd > 0) return Result.WALKING;
        repathCd = 30;
        List<BlockPos> sides = new ArrayList<>(stands(m.level(), target));
        BlockPos here = m.blockPosition();
        sides.sort(Comparator.comparingDouble(p -> p.distSqr(here)));
        // each failed try starts at another side; test up to 8 stands per try so big multiblocks don't miss the open aisle
        int from = sides.isEmpty() ? 0 : (tries * sides.size() / TRIES) % sides.size();
        for (int k = 0; k < Math.min(8, sides.size()); k++) {
            BlockPos s = sides.get((from + k) % sides.size());
            Path path = m.getNavigation().createPath(s, 0);
            if (path == null || !path.canReach()) continue;
            if (!s.equals(stand)) { stand = s; best = m.position().distanceTo(Vec3.atBottomCenterOf(s)); since = m.tickCount; }
            m.getNavigation().moveTo(path, speed);
            if (m.getNavigation().isDone()) m.getMoveControl().setWantedPosition(s.getX() + .5, s.getY(), s.getZ() + .5, speed);
            return Result.WALKING;
        }
        stand = null; tries++;
        repathCd = 40;
        return Result.WALKING;
    }
}
