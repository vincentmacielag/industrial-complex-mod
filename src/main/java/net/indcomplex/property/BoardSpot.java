/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where an unsold property's board goes when its planned spot is taken: the nearest free spot by the entrance, on firm ground,
 * facing the street. Nothing is removed to make room except natural leaves and wild plants.
 */
final class BoardSpot {
    private BoardSpot() {}
    /** How far the search goes: towards the street, back, to either side, down and up from the planned spot. */
    private static final int OUT = 3, BACK = 2, SIDE = 5, DOWN = 4, UP = 6;
    /** How far a road is looked for beside a board; higher than ROOF above the lot's floor, inside the lot, a board is on the roof. */
    private static final int ROAD = 5, ROOF = 3;

    /** The side of the lot the planned spot is on (outside the lot), else the nearest edge of the lot: the street side. */
    static Direction street(Claim c, BlockPos p) {
        int n = c.z0 - p.getZ(), s = p.getZ() - c.z1, w = c.x0 - p.getX(), e = p.getX() - c.x1;
        int max = Math.max(Math.max(n, s), Math.max(w, e));   // outside: how far out; inside: minus the way to the nearest edge
        return n == max ? Direction.NORTH : s == max ? Direction.SOUTH : w == max ? Direction.WEST : Direction.EAST;
    }

    /** Two sides of the lot are equally near p (a board at a corner or in the middle). */
    private static boolean tie(Claim c, BlockPos p) {
        int[] v = {c.z0 - p.getZ(), p.getZ() - c.z1, c.x0 - p.getX(), p.getX() - c.x1};
        java.util.Arrays.sort(v);
        return v[3] == v[2];
    }

    /** The one facing rule for our boards: the side of the lot it stands on; with a road on two or more sides, or two sides equally near, the side of the entrance door. */
    static Direction facing(ServerLevel lv, Claim c, BlockPos p) {
        java.util.List<Direction> roads = new java.util.ArrayList<>();
        for (Direction d : Direction.Plane.HORIZONTAL) if (roadTowards(lv, p, d)) roads.add(d);
        OwnerSign.Front f = roads.size() >= 2 || tie(c, p) ? OwnerSign.front(lv, c, false) : null;
        return f != null ? f.out() : street(c, p);
    }
    private static boolean roadTowards(ServerLevel lv, BlockPos p, Direction d) {
        for (int i = 1; i <= ROAD; i++) for (int dy = -3; dy <= 0; dy++) if (road(lv.getBlockState(p.relative(d, i).above(dy)))) return true;
        return false;
    }

    /** Boards stood before the facing rule all face north. Turn an unsold one to the rule, once per world: same block, same place, only the facing.
     * Any other facing was chosen by a drawing or by find(), and a board on a roof stays as it is. */
    static void turn(ServerLevel lv, PropertyData d, Claim c) {
        if (c.turned || c.owner != null || !c.signPlaced) return;
        BlockPos p = BlockPos.of(c.signPos);
        for (BlockPos q : new BlockPos[]{p.offset(-ROAD, 0, -ROAD), p.offset(ROAD, 0, ROAD), p.offset(-ROAD, 0, ROAD), p.offset(ROAD, 0, -ROAD)})
            if (!ChunkGate.has(lv, q)) return;
        if (!OwnerSign.loaded(lv, c)) return;
        BlockState s = lv.getBlockState(p);
        if (!s.is(Property.FOR_SALE_SIGN.get())) return;
        c.turned = true; d.setDirty();
        if (s.getValue(HorizontalDirectionalBlock.FACING) != Direction.NORTH) return;
        if (c.contains(p.getX(), p.getZ()) && p.getY() > c.y0 + ROOF) {
            IndComplex.LOG.info("board turn: {} is on a roof, left at {}", c.key, p.toShortString());
            return;
        }
        Direction face = facing(lv, c, p);
        if (face == Direction.NORTH) return;
        lv.setBlock(p, s.setValue(HorizontalDirectionalBlock.FACING, face), 3);
        IndComplex.LOG.info("board turn: {} at {} now faces {}", c.key, p.toShortString(), face.getName());
    }

    /** null = nowhere near; {@code loaded[0]} false = part of the area is not loaded yet, try again later. */
    static BlockPos find(ServerLevel lv, PropertyData d, Claim c, BlockPos p, Direction street, boolean[] loaded) { return find(lv, d, c, p, street, loaded, false); }
    /** bare: only air or wild grass may make way (a sold lot: flowers and leaves there may be the owner's). */
    static BlockPos find(ServerLevel lv, PropertyData d, Claim c, BlockPos p, Direction street, boolean[] loaded, boolean bare) {
        int r = Math.max(SIDE, Math.max(OUT, BACK)) + 6;
        for (int dx = -r; dx <= r; dx += r) for (int dz = -r; dz <= r; dz += r)
            if (!ChunkGate.has(lv, p.offset(dx, 0, dz))) { loaded[0] = false; return null; }
        loaded[0] = true;
        return scan(lv, d, c, p, street, -BACK, OUT, SIDE, DOWN, UP, bare, true);
    }
    /** The cheapest free spot in the box around p: k towards the street, l to either side. look: the upper half must be seen from 3 out. */
    private static BlockPos scan(ServerLevel lv, PropertyData d, Claim c, BlockPos p, Direction street, int back, int out, int wide, int down, int up, boolean bare, boolean look) {
        Direction side = street.getClockWise();
        BlockPos best = null; double cost = Double.MAX_VALUE;
        for (int k = back; k <= out; k++) for (int l = -wide; l <= wide; l++) for (int dy = -down; dy <= up; dy++) {
            BlockPos q = p.relative(street, k).relative(side, l).above(dy);
            double t = Math.abs(k) + Math.abs(l) * 1.1 + Math.abs(dy) * 1.5 + (k < 0 ? 1.0 : 0);
            if (t >= cost || !clear(lv, q) || !clear(lv, q.above()) || !ground(lv, q.below())) continue;
            if (bare && !(bare(lv, q) && bare(lv, q.above()))) continue;
            if (removes(lv, q) || removes(lv, q.above())) t += 1.5;
            if (t >= cost || !bare && onRoof(lv, c, q) || otherProperty(d, c, q) || inTheWay(lv, q, street)) continue;
            if (look ? !readable(lv, q, street) : !open(lv, q.relative(street))) continue;
            best = q; cost = t;
        }
        return best;
    }

    /** Above the entrance level with room under it: a roof or an upper floor, not rising ground. */
    static boolean onRoof(ServerLevel lv, Claim c, BlockPos q) {
        if (q.getY() <= c.y0 + ROOF) return false;
        for (int y = c.y0 + 2; y <= q.getY() - 2; y++) {
            BlockPos b = new BlockPos(q.getX(), y, q.getZ());
            if (lv.getBlockState(b).getCollisionShape(lv, b).isEmpty()) return true;
        }
        return false;
    }

    private static final boolean SWAP = false;

    /** face: where the board looks. */
    record Spot(BlockPos at, Direction face) {}
    static Spot anywhere(ServerLevel lv, PropertyData d, Claim c, BlockPos planned, Direction street, boolean[] loaded) { return search(lv, d, c, planned, street, loaded, false); }
    /** For a sold lot: only air or wild grass makes way, and nothing is replaced. */
    static Spot anywhereBare(ServerLevel lv, PropertyData d, Claim c, BlockPos planned, Direction street, boolean[] loaded) { return search(lv, d, c, planned, street, loaded, true); }
    private static Spot search(ServerLevel lv, PropertyData d, Claim c, BlockPos planned, Direction street, boolean[] loaded, boolean bare) {
        loaded[0] = false;
        int x0 = Math.min(c.x0, planned.getX()) - 16, x1 = Math.max(c.x1, planned.getX()) + 16;
        int z0 = Math.min(c.z0, planned.getZ()) - 16, z1 = Math.max(c.z1, planned.getZ()) + 16;
        for (int x = x0; x < x1 + 16; x += 16) for (int z = z0; z < z1 + 16; z += 16)
            if (!ChunkGate.has(lv, new BlockPos(Math.min(x, x1), planned.getY(), Math.min(z, z1)))) return null;
        loaded[0] = true;
        BlockPos q = scan(lv, d, c, planned, street, -BACK, OUT, SIDE, DOWN, UP, bare, true);
        if (q != null) return new Spot(q, street);
        OwnerSign.Front f = OwnerSign.front(lv, c, false);
        int y = f != null ? f.at().getY() : c.y0 + 1;
        if (f != null) {
            q = scan(lv, d, c, outside(c, f.at(), f.out()), f.out(), -BACK, OUT, SIDE, DOWN, UP, bare, true);
            if (q != null) return new Spot(q, f.out());
        }
        java.util.LinkedHashSet<Direction> sides = new java.util.LinkedHashSet<>();
        sides.add(street);
        if (f != null) sides.add(f.out());
        sides.add(street.getClockWise()); sides.add(street.getCounterClockWise()); sides.add(street.getOpposite());
        for (boolean look : new boolean[]{true, false}) {
            for (Direction side : sides) {
                BlockPos mid = outside(c, new BlockPos((c.x0 + c.x1) / 2, y, (c.z0 + c.z1) / 2), side);
                int half = (side.getAxis() == Direction.Axis.Z ? c.x1 - c.x0 : c.z1 - c.z0) / 2 + 4;
                q = scan(lv, d, c, mid, side, -4, 5, half, 6, 8, bare, look);
                if (q != null) return new Spot(q, side);
            }
            if (look && !bare && SWAP) {
                Spot s = instead(lv, d, c, f != null ? f.at() : planned, sides);
                if (s != null) return s;
            }
        }
        return null;
    }
    /** The cell just outside the lot on that side, level with p. */
    static BlockPos outside(Claim c, BlockPos p, Direction side) {
        return switch (side) {
            case NORTH -> new BlockPos(p.getX(), p.getY(), c.z0 - 1);
            case SOUTH -> new BlockPos(p.getX(), p.getY(), c.z1 + 1);
            case WEST -> new BlockPos(c.x0 - 1, p.getY(), p.getZ());
            default -> new BlockPos(c.x1 + 1, p.getY(), p.getZ());
        };
    }
    /** A fence, wall or hedge inside the unsold lot that can give up its place, nearest to `near`. */
    private static Spot instead(ServerLevel lv, PropertyData d, Claim c, BlockPos near, java.util.Set<Direction> sides) {
        Spot best = null; double cost = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(c.x0, c.y0, c.z0, c.x1, c.y0 + 4, c.z1)) {
            double t = q.distSqr(near);
            if (t >= cost || !hedge(lv.getBlockState(q)) || !(clear(lv, q.above()) || hedge(lv.getBlockState(q.above())))) continue;
            if (!ground(lv, q.below()) || otherProperty(d, c, q)) continue;
            for (Direction s : sides) if (open(lv, q.relative(s)) && open(lv, q.above().relative(s)) && !inTheWay(lv, q, s)) {
                best = new Spot(q.immutable(), s); cost = t; break;
            }
        }
        return best;
    }
    static boolean hedge(BlockState s) {
        return !s.hasBlockEntity() && (s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS) || s.getBlock() instanceof LeavesBlock && s.getValue(LeavesBlock.PERSISTENT));
    }

    /** Natural leaves and wild plants are the only things that may make way (the caller has checked the lot is unsold). */
    static boolean wild(BlockState s) {
        if (!s.getFluidState().isEmpty() || s.hasBlockEntity()) return false;
        if (s.getBlock() instanceof LeavesBlock) return !s.getValue(LeavesBlock.PERSISTENT);
        if (s.getBlock() instanceof CropBlock || s.getBlock() instanceof StemBlock) return false;
        return s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.getBlock() instanceof BushBlock && s.canBeReplaced();
    }
    private static boolean removes(ServerLevel lv, BlockPos p) { BlockState s = lv.getBlockState(p); return !s.isAir() && !s.canBeReplaced() && wild(s); }
    private static boolean clear(ServerLevel lv, BlockPos p) { BlockState s = lv.getBlockState(p); return s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty() && !s.hasBlockEntity() || wild(s); }

    private static boolean bare(ServerLevel lv, BlockPos p) {
        BlockState s = lv.getBlockState(p);
        return s.isAir() || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN);
    }

    private static boolean ground(ServerLevel lv, BlockPos p) {
        BlockState s = lv.getBlockState(p);
        if (!s.getFluidState().isEmpty() || s.getBlock() instanceof LeavesBlock || !s.isFaceSturdy(lv, p, Direction.UP)) return false;
        if (road(s) || s.is(BlockTags.RAILS)) return false;
        if (s.is(Blocks.WHITE_CONCRETE) || s.is(Blocks.YELLOW_CONCRETE))   // a painted line: road on two opposite sides
            return !(road(lv.getBlockState(p.north())) && road(lv.getBlockState(p.south())) || road(lv.getBlockState(p.east())) && road(lv.getBlockState(p.west())));
        return true;
    }
    private static boolean road(BlockState s) { return net.indcomplex.world.Blend.isRoad(s) || s.is(Blocks.DIRT_PATH); }

    private static boolean otherProperty(PropertyData d, Claim self, BlockPos p) {
        for (java.util.Collection<Claim> all : java.util.List.of(d.lots.values(), d.deeds, d.exts))
            for (Claim q : all) if (q != self && q.contains(p.getX(), p.getZ())) return true;
        return false;
    }

    private static boolean open(ServerLevel lv, BlockPos p) {
        BlockState s = lv.getBlockState(p);
        return s.getCollisionShape(lv, p).isEmpty() && s.getFluidState().isEmpty() || wild(s);
    }
    /** Nothing right in front of the board, and its upper half can be seen from a few blocks out. */
    private static boolean readable(ServerLevel lv, BlockPos q, Direction street) {
        return open(lv, q.relative(street)) && open(lv, q.above().relative(street)) && open(lv, q.above().relative(street, 2)) && open(lv, q.above().relative(street, 3));
    }

    private static boolean door(BlockState s) {
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return id.contains("door") && !id.contains("trapdoor") && !id.contains("button") || id.endsWith("fence_gate");
    }
    /** In a doorway or on the walk to it: going back from the board meets a door, or a gap in a wall with a lintel over it. */
    private static boolean inTheWay(ServerLevel lv, BlockPos q, Direction street) {
        Direction side = street.getClockWise();
        for (int i = 0; i <= 6; i++) {
            BlockPos b = q.relative(street, -i);
            for (int y = -1; y <= 1; y++) if (door(lv.getBlockState(b.above(y)))) return true;
            if (i == 0) continue;
            if (!open(lv, b) || !open(lv, b.above())) return false;   // a wall: the board stands in front of it
            boolean lintel = !open(lv, b.above(2)) || !open(lv, b.above(3));
            boolean left = !open(lv, b.relative(side, 1).above()) || !open(lv, b.relative(side, 2).above());
            boolean right = !open(lv, b.relative(side, -1).above()) || !open(lv, b.relative(side, -2).above());
            if (lintel && left && right) return true;
        }
        return false;
    }
}
