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
import net.indcomplex.doors.Door;
import net.indcomplex.doors.DoorControl;
import net.indcomplex.doors.DoorPanelBlock;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public final class RobotPathing {
    private final Mob mob;
    private final Supplier<UUID> owner;
    private final List<BlockPos> opened = new ArrayList<>();   // doors and gates this mob opened and still has to close (not saved)

    public RobotPathing(Mob mob, Supplier<UUID> owner) { this.mob = mob; this.owner = owner; }

    public static PathNavigation navigation(Mob mob, Level level, Supplier<UUID> owner) {
        return new GroundPathNavigation(mob, level) {
            @Override protected PathFinder createPathFinder(int maxNodes) {
                nodeEvaluator = new WalkNodeEvaluator() {
                    @Override public PathType getPathType(PathfindingContext context, int x, int y, int z) {
                        BlockPos p = new BlockPos(x, y, z);
                        BlockState s = context.getBlockState(p);
                        if (on() && s.getBlock() instanceof DoorBlock && !fits(mob, s)) return PathType.BLOCKED;
                        if (on() && level instanceof ServerLevel lv && shut(s) && fits(mob, s) && passable(lv, p, s, owner.get()))
                            return PathType.WALKABLE_DOOR;
                        return super.getPathType(context, x, y, z);
                    }
                    // another player's door stays a wall, whatever a job sets
                    @Override public void setCanOpenDoors(boolean open) { super.setCanOpenDoors(open && !on()); }
                };
                nodeEvaluator.setCanPassDoors(true);
                return new PathFinder(nodeEvaluator, maxNodes);
            }
        };
    }

    private static boolean on() { return net.indcomplex.core.Lanes.on("robots"); }

    /** A closed wooden door, fence gate or garage door. */
    private static boolean shut(BlockState s) {
        if (s.getBlock() instanceof DoorBlock) return DoorBlock.isWoodenDoor(s) && !s.getValue(DoorBlock.OPEN);
        if (s.getBlock() instanceof FenceGateBlock) return !s.getValue(FenceGateBlock.OPEN);
        return s.getBlock() instanceof DoorPanelBlock && s.getValue(DoorPanelBlock.LIFT) < 4;
    }

    /** An open door leaves 13/16 of a block: the cart is wider than that and goes round, or says it cannot get there. */
    private static boolean fits(Mob mob, BlockState s) { return wide || !(s.getBlock() instanceof DoorBlock) || mob.getBbWidth() <= 0.62f; }
    private static boolean wide;   // server thread; only while looking for the door that is in the way

    /** The wooden door on the only way there of a robot that is too wide for one, or null. */
    public BlockPos tooNarrowDoor(List<BlockPos> stands) {
        if (mob.getBbWidth() <= 0.62f || !on() || !(mob.level() instanceof ServerLevel lv)) return null;
        wide = true;
        try {
            for (BlockPos s : stands.subList(0, Math.min(4, stands.size()))) {
                mob.getNavigation().stop();
                Path path = mob.getNavigation().createPath(s, 0);
                if (path == null || !path.canReach()) continue;
                for (int i = 0; i < path.getNodeCount(); i++) {
                    BlockPos n = path.getNodePos(i);
                    if (lv.getBlockState(n).getBlock() instanceof DoorBlock) return n;
                }
                return null;   // a way without a door: the door is not what stops it
            }
            return null;
        } finally { wide = false; mob.getNavigation().stop(); }
    }

    public static boolean opens(ServerLevel lv, BlockPos p, BlockState s, UUID who) {
        if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.OPEN) || s.getBlock() instanceof FenceGateBlock && s.getValue(FenceGateBlock.OPEN)) return true;
        return on() && shut(s) && passable(lv, p, s, who);
    }

    /** Never through another player's door. */
    private static boolean passable(ServerLevel lv, BlockPos p, BlockState s, UUID who) {
        if (who == null) return false;
        if (s.getBlock() instanceof DoorPanelBlock) {
            Door d = Door.find(lv, p);
            return d != null && DoorControl.mayUse(lv, d, who, false);
        }
        if (lv.dimension() != Level.OVERWORLD) return true;
        var claim = PropertyData.get(lv).claimAt(p.getX(), p.getZ());
        return claim == null || claim.owner == null || claim.isMember(who);
    }

    /** Every tick: open what is just ahead on the path, close what is behind. */
    public void tick() {
        if (mob.tickCount % 4 != 0 || (opened.isEmpty() && !on()) || !(mob.level() instanceof ServerLevel lv) || owner.get() == null) return;
        Path path = mob.getNavigation().getPath();
        if (on() && path != null && !path.isDone()) {
            int next = path.getNextNodeIndex();
            for (int i = Math.max(0, next - 1); i < Math.min(path.getNodeCount(), next + 3); i++) {
                BlockPos node = path.getNodePos(i);
                if (mob.distanceToSqr(node.getX() + .5, node.getY(), node.getZ() + .5) > 6.5) continue;
                open(lv, node);
            }
            if (mob.horizontalCollision) {
                BlockPos here = mob.blockPosition();
                open(lv, here);
                for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) open(lv, here.relative(dir));
            }
        }
        opened.removeIf(p -> {
            if (!ChunkGate.has(lv, p)) return true;
            if (mob.distanceToSqr(p.getX() + .5, p.getY(), p.getZ() + .5) < 3.2) return false;
            if (!lv.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(p).inflate(0.6, 0.5, 0.6)).isEmpty()) return false;
            BlockState s = lv.getBlockState(p);
            if (s.getBlock() instanceof DoorBlock d && s.getValue(DoorBlock.OPEN)) d.setOpen(mob, lv, s, p, false);
            else if (s.getBlock() instanceof FenceGateBlock && s.getValue(FenceGateBlock.OPEN)) gate(lv, p, s, false);
            return true;
        });
    }

    private void open(ServerLevel lv, BlockPos p) {
        if (!ChunkGate.has(lv, p)) return;
        BlockState s = lv.getBlockState(p);
        if (s.getBlock() instanceof DoorPanelBlock && s.getValue(DoorPanelBlock.LIFT) == 4 && passable(lv, p, s, owner.get())) {
            Door d = Door.find(lv, p);
            if (d != null) DoorControl.passage(lv, d);
            return;
        }
        if (!shut(s) || !fits(mob, s) || !passable(lv, p, s, owner.get())) return;
        if (s.getBlock() instanceof DoorBlock d) {
            BlockPos low = s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? p.below() : p;
            d.setOpen(mob, lv, lv.getBlockState(low), low, true);
            opened.add(low.immutable());
            // Open paired double-door leaf too so workers never jam or stack in a half-open double doorway
            for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos pair = low.relative(dir);
                BlockState ps = lv.getBlockState(pair);
                if (ps.getBlock() instanceof DoorBlock pd && shut(ps) && passable(lv, pair, ps, owner.get())) {
                    BlockPos plow = ps.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pair.below() : pair;
                    pd.setOpen(mob, lv, lv.getBlockState(plow), plow, true);
                    opened.add(plow.immutable());
                }
            }
        } else if (s.getBlock() instanceof FenceGateBlock) {
            gate(lv, p, s, true);
            opened.add(p.immutable());
        } else {   // a garage door shuts itself after 8 s
            Door d = Door.find(lv, p);
            if (d != null) DoorControl.passage(lv, d);
        }
    }

    private static void gate(ServerLevel lv, BlockPos p, BlockState s, boolean open) {
        lv.setBlock(p, s.setValue(FenceGateBlock.OPEN, open), 10);
        lv.playSound(null, p, open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 1f, 1f);
    }
}
