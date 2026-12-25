/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * A block buffer built in LOCAL coordinates: x across the front (0..w-1), z depth from the front wall (0..d-1,
 * negative = yard in front), y 0 = floor row. Local "outward" is NORTH; a SOUTH-facing lot is rotated 180 degrees.
 * Applied to the world a few thousand blocks per tick by the BuildQueue.
 */
public final class Blueprint {
    public final int w, d, h, m;               // building size, height, margin around it
    public final int ox, oy, oz;                // world pos of local (0,0,0) after rotation handled in index()
    private final boolean rot;
    private final BlockState[] data;
    private final int sx, sz;
    public final List<long[]> signs = new ArrayList<>();   // {x,y,z,dirOrdinal(world), lineKind}

    /** originMin = world min corner of the building footprint (x,z) with floor row at y. */
    public Blueprint(int w, int d, int h, int margin, BlockPos originMin, Direction front) {
        this.w = w; this.d = d; this.h = h; this.m = margin;
        this.rot = front == Direction.SOUTH;
        this.ox = originMin.getX(); this.oy = originMin.getY(); this.oz = originMin.getZ();
        this.sx = w + 2 * m; this.sz = d + 2 * m;
        this.data = new BlockState[sx * (h + 1) * sz];
    }

    private int idx(int lx, int ly, int lz) {
        int ax = lx + m, az = lz + m;
        if (rot) { ax = sx - 1 - ax; az = sz - 1 - az; }
        return (ly * sz + az) * sx + ax;
    }
    public boolean in(int lx, int ly, int lz) { return lx >= -m && lx < w + m && lz >= -m && lz < d + m && ly >= 0 && ly <= h; }
    public BlockState rotated(BlockState s) {
        if (!rot) return s;
        BlockState t = s.rotate(Rotation.CLOCKWISE_180);
        var f = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        // a mod block that does not override rotate would face into its own wall on a south lot
        return t == s && s.hasProperty(f) ? s.setValue(f, s.getValue(f).getOpposite()) : t;
    }
    public Direction dir(Direction local) { return rot ? local.getOpposite() : local; }

    public Blueprint set(int lx, int ly, int lz, BlockState s) {
        if (!in(lx, ly, lz)) return this;
        data[idx(lx, ly, lz)] = s == null ? null : rotated(s);
        return this;
    }
    public Blueprint set(int lx, int ly, int lz, Block b) { return set(lx, ly, lz, b.defaultBlockState()); }
    public BlockState get(int lx, int ly, int lz) { return in(lx, ly, lz) ? data[idx(lx, ly, lz)] : null; }

    public Blueprint fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
            for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
                for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, s);
        return this;
    }
    public Blueprint fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) { return fill(x0, y0, z0, x1, y1, z1, b.defaultBlockState()); }

    /** Hollow walls (no floor/roof): perimeter of the rectangle for y0..y1. */
    public Blueprint ring(int x0, int z0, int x1, int z1, int y0, int y1, BlockState s) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) { set(x, y, z0, s); set(x, y, z1, s); }
            for (int z = z0; z <= z1; z++) { set(x0, y, z, s); set(x1, y, z, s); }
        }
        return this;
    }
    public Blueprint ring(int x0, int z0, int x1, int z1, int y0, int y1, Block b) { return ring(x0, z0, x1, z1, y0, y1, b.defaultBlockState()); }

    /** World position of a local coordinate. */
    public BlockPos world(int lx, int ly, int lz) {
        int ax = lx + m, az = lz + m;
        if (rot) { ax = sx - 1 - ax; az = sz - 1 - az; }
        return new BlockPos(ox - m + ax, oy + ly, oz - m + az);
    }
    /** Add a sign marker at a local position, facing a local direction. */
    public void sign(int lx, int ly, int lz, Direction localFacing, int kind) {
        BlockPos p = world(lx, ly, lz);
        signs.add(new long[]{p.getX(), p.getY(), p.getZ(), dir(localFacing).ordinal(), kind});
    }

    // ---- application ----
    public int total() { return data.length; }
    public BlockState stateAt(int index) { return data[index]; }
    public BlockPos posOfIndex(int index) {
        int ax = index % sx; int rest = index / sx; int az = rest % sz; int ly = rest / sz;
        return new BlockPos(ox - m + ax, oy + ly, oz - m + az);
    }
    public static BlockState air() { return Blocks.AIR.defaultBlockState(); }

    private boolean solidArr(int ax, int ly, int az) {
        if (ax < 0 || az < 0 || ax >= sx || az >= sz || ly < 0 || ly > h) return false;
        BlockState s = data[(ly * sz + az) * sx + ax];
        return s != null && !s.isAir() && !(s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock)
                && !s.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }
    private void setArr(int ax, int ly, int az, BlockState s) { if (ax >= 0 && az >= 0 && ax < sx && az < sz && ly >= 0 && ly <= h) data[(ly * sz + az) * sx + ax] = s; }
    private BlockState getArr(int ax, int ly, int az) { return (ax < 0 || az < 0 || ax >= sx || az >= sz || ly < 0 || ly > h) ? null : data[(ly * sz + az) * sx + ax]; }
    public void fixDoors() {
        var DB = net.minecraft.world.level.block.DoorBlock.class;
        for (int ly = 0; ly <= h; ly++) for (int az = 0; az < sz; az++) for (int ax = 0; ax < sx; ax++) {
            BlockState lo = data[(ly * sz + az) * sx + ax];
            if (lo == null || !DB.isInstance(lo.getBlock()) || lo.getValue(net.minecraft.world.level.block.DoorBlock.HALF) != net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) continue;
            Direction f = lo.getValue(net.minecraft.world.level.block.DoorBlock.FACING);
            BlockState up = getArr(ax, ly + 1, az);
            if (up == null || !DB.isInstance(up.getBlock())) { up = lo.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER); setArr(ax, ly + 1, az, up); }
            int perp = 0, along = 0;
            for (Direction d : new Direction[]{f.getClockWise(), f.getCounterClockWise()})
                if (solidArr(ax + d.getStepX(), ly, az + d.getStepZ()) || solidArr(ax + d.getStepX(), ly + 1, az + d.getStepZ())) perp++;
            for (Direction d : new Direction[]{f, f.getOpposite()})
                if (solidArr(ax + d.getStepX(), ly, az + d.getStepZ()) && solidArr(ax + d.getStepX(), ly + 1, az + d.getStepZ())) along++;
            if (perp == 0 && along >= 1) {
                f = f.getClockWise();
                lo = lo.setValue(net.minecraft.world.level.block.DoorBlock.FACING, f); up = up.setValue(net.minecraft.world.level.block.DoorBlock.FACING, f);
                setArr(ax, ly, az, lo); setArr(ax, ly + 1, az, up);
            }
            for (Direction d : new Direction[]{f, f.getOpposite()}) for (int dy = 0; dy <= 1; dy++)
                if (solidArr(ax + d.getStepX(), ly + dy, az + d.getStepZ())) setArr(ax + d.getStepX(), ly + dy, az + d.getStepZ(), air());
            Direction cw = f.getClockWise();
            int nx = ax + cw.getStepX(), nz = az + cw.getStepZ();
            BlockState nb = getArr(nx, ly, nz);
            if (nb != null && DB.isInstance(nb.getBlock()) && nb.getValue(net.minecraft.world.level.block.DoorBlock.FACING) == f
                    && nb.getValue(net.minecraft.world.level.block.DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) {
                var H = net.minecraft.world.level.block.DoorBlock.HINGE;
                setArr(ax, ly, az, lo.setValue(H, net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT));
                setArr(ax, ly + 1, az, up.setValue(H, net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT));
                setArr(nx, ly, nz, nb.setValue(H, net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT));
                BlockState nu = getArr(nx, ly + 1, nz);
                if (nu != null && DB.isInstance(nu.getBlock())) setArr(nx, ly + 1, nz, nu.setValue(H, net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT));
            }
        }
    }
}
