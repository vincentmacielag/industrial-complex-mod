/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/**
 * Block painter in local site coordinates (x east, y up from the floor layer y=0, z south), with rotation of the whole site,
 * clipping to a chunk box (so worldgen can replay the same build for every chunk), and deterministic hash noise.
 */
public final class Canvas {
    public record NpcSpawn(BlockPos pos, String company, String role, String skin) {}

    public final WorldGenLevel lv;
    public final BoundingBox clip;
    public final int wx, wy, wz, sx, sz;
    public final Rotation rot;
    public final long seed;
    public record MachineSpawn(BlockPos pos, net.minecraft.core.Direction facing, String type) {}
    public final List<MachineSpawn> machines = new ArrayList<>();
    public final List<NpcSpawn> npcs = new ArrayList<>();
    private final List<BlockPos> fixups = new ArrayList<>();
    private int lx0, lx1, lz0, lz1;
    private boolean empty;
    private final boolean live;
    public final net.indcomplex.core.Ground.Blend blend;
    private boolean padded;

    /** (wx,wz) = min corner of the rotated footprint, wy = world y of local y=0. */
    public Canvas(WorldGenLevel lv, BoundingBox clip, int wx, int wy, int wz, int sx, int sz, Rotation rot, long seed) {
        this.lv = lv; this.clip = clip; this.wx = wx; this.wy = wy; this.wz = wz; this.sx = sx; this.sz = sz; this.rot = rot; this.seed = seed;
        this.live = lv instanceof ServerLevel;
        this.blend = new net.indcomplex.core.Ground.Blend(lv, clip, wy);
        int ww = ww(), wd = wd();
        int ax = Math.max(clip.minX(), wx) - wx, bx = Math.min(clip.maxX(), wx + ww - 1) - wx;
        int az = Math.max(clip.minZ(), wz) - wz, bz = Math.min(clip.maxZ(), wz + wd - 1) - wz;
        if (ax > bx || az > bz) { empty = true; return; }
        lx0 = Integer.MAX_VALUE; lz0 = Integer.MAX_VALUE; lx1 = Integer.MIN_VALUE; lz1 = Integer.MIN_VALUE;
        for (int[] c : new int[][]{{ax, az}, {ax, bz}, {bx, az}, {bx, bz}}) {
            int[] l = inv(c[0], c[1]);
            lx0 = Math.min(lx0, l[0]); lx1 = Math.max(lx1, l[0]); lz0 = Math.min(lz0, l[1]); lz1 = Math.max(lz1, l[1]);
        }
    }
    public int ww() { return rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? sz : sx; }
    public int wd() { return rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? sx : sz; }
    public boolean isEmpty() { return empty; }

    private int[] inv(int dx, int dz) {
        return switch (rot) {
            case NONE -> new int[]{dx, dz};
            case CLOCKWISE_90 -> new int[]{dz, sz - 1 - dx};
            case CLOCKWISE_180 -> new int[]{sx - 1 - dx, sz - 1 - dz};
            case COUNTERCLOCKWISE_90 -> new int[]{sx - 1 - dz, dx};
        };
    }
    public int wX(int x, int z) {
        return wx + switch (rot) { case NONE -> x; case CLOCKWISE_90 -> sz - 1 - z; case CLOCKWISE_180 -> sx - 1 - x; case COUNTERCLOCKWISE_90 -> z; };
    }
    public int wZ(int x, int z) {
        return wz + switch (rot) { case NONE -> z; case CLOCKWISE_90 -> x; case CLOCKWISE_180 -> sz - 1 - z; case COUNTERCLOCKWISE_90 -> sx - 1 - x; };
    }
    public BlockPos pos(int x, int y, int z) { return new BlockPos(wX(x, z), wy + y, wZ(x, z)); }
    public Direction dir(Direction d) { return rot.rotate(d); }

    // ---------------------------------------------------------------- primitives
    public void set(int x, int y, int z, BlockState s) {
        if (empty || s == null) return;
        int px = wX(x, z), py = wy + y, pz = wZ(x, z);
        if (!clip.isInside(px, py, pz)) return;
        if (rot != Rotation.NONE) s = s.rotate(rot);
        BlockPos p = new BlockPos(px, py, pz);
        lv.setBlock(p, s, 2);
        Block b = s.getBlock();
        if (b instanceof CrossCollisionBlock || b instanceof WallBlock || b instanceof StairBlock) fixups.add(p);
    }
    public BlockState get(int x, int y, int z) { return lv.getBlockState(pos(x, y, z)); }
    public boolean inClip(int x, int y, int z) { return !empty && clip.isInside(wX(x, z), wy + y, wZ(x, z)); }

    public interface Fn { BlockState at(int x, int y, int z); }

    /** Iterate the local box clamped to the clip, painting what fn returns (null = leave). */
    public void shape(int x1, int y1, int z1, int x2, int y2, int z2, Fn fn) {
        if (empty) return;
        int ax = Math.max(Math.min(x1, x2), lx0), bx = Math.min(Math.max(x1, x2), lx1);
        int az = Math.max(Math.min(z1, z2), lz0), bz = Math.min(Math.max(z1, z2), lz1);
        int ay = Math.max(Math.min(y1, y2), clip.minY() - wy), by = Math.min(Math.max(y1, y2), clip.maxY() - wy);
        for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
            BlockState s = fn.at(x, y, z);
            if (s != null) set(x, y, z, s);
        }
    }
    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) { shape(x1, y1, z1, x2, y2, z2, (x, y, z) -> s); }
    public void fillPick(int x1, int y1, int z1, int x2, int y2, int z2, BlockState... opts) {
        shape(x1, y1, z1, x2, y2, z2, (x, y, z) -> pick(x, y, z, opts));
    }
    /** Four walls only (no floor or roof). */
    public void walls(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) {
        int ax = Math.min(x1, x2), bx = Math.max(x1, x2), az = Math.min(z1, z2), bz = Math.max(z1, z2);
        shape(ax, y1, az, bx, y2, bz, (x, y, z) -> (x == ax || x == bx || z == az || z == bz) ? s : null);
    }
    /** Solid shell with cleared interior. */
    public void room(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) {
        int ax = Math.min(x1, x2), bx = Math.max(x1, x2), az = Math.min(z1, z2), bz = Math.max(z1, z2), ay = Math.min(y1, y2), by = Math.max(y1, y2);
        shape(ax, ay, az, bx, by, bz, (x, y, z) -> (x == ax || x == bx || z == az || z == bz || y == ay || y == by) ? s : AIR);
    }
    public void clear(int x1, int y1, int z1, int x2, int y2, int z2) { fill(x1, y1, z1, x2, y2, z2, AIR); }
    public static final BlockState AIR = Blocks.AIR.defaultBlockState();
    public static double dist(double dx, double dz) { return Math.sqrt(dx * dx + dz * dz); }
    public void cyl(int cx, int cz, double r, int y1, int y2, BlockState s) {
        int ri = (int) Math.ceil(r) + 1;
        shape(cx - ri, y1, cz - ri, cx + ri, y2, cz + ri, (x, y, z) -> dist(x - cx, z - cz) <= r + 0.4 ? s : null);
    }
    public void tube(int cx, int cz, double r, int y1, int y2, BlockState s) {
        int ri = (int) Math.ceil(r) + 1;
        shape(cx - ri, y1, cz - ri, cx + ri, y2, cz + ri, (x, y, z) -> { double d = dist(x - cx, z - cz); return d <= r + 0.4 && d > r - 0.6 ? s : null; });
    }
    /** Tube with a different state for the interior (e.g. air). */
    public void hollowCyl(int cx, int cz, double r, int y1, int y2, BlockState wall, BlockState inner) {
        int ri = (int) Math.ceil(r) + 1;
        shape(cx - ri, y1, cz - ri, cx + ri, y2, cz + ri, (x, y, z) -> { double d = dist(x - cx, z - cz); return d > r + 0.4 ? null : d > r - 0.6 ? wall : inner; });
    }
    /** Tube whose wall is chosen per cell. */
    public void tubeFn(int cx, int cz, double r, int y1, int y2, Fn f) {
        int ri = (int) Math.ceil(r) + 1;
        shape(cx - ri, y1, cz - ri, cx + ri, y2, cz + ri, (x, y, z) -> { double d = dist(x - cx, z - cz); return d <= r + 0.4 && d > r - 0.6 ? f.at(x, y, z) : null; });
    }
    public void sphere(int cx, int cy, int cz, double r, BlockState s, boolean hollow) {
        int ri = (int) Math.ceil(r) + 1;
        shape(cx - ri, cy - ri, cz - ri, cx + ri, cy + ri, cz + ri, (x, y, z) -> {
            double d = Math.sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz));
            return d <= r + 0.4 && (!hollow || d > r - 0.9) ? s : null; });
    }
    /** Upper hemisphere shell. */
    public void dome(int cx, int cy, int cz, double r, BlockState s) {
        int ri = (int) Math.ceil(r) + 1;
        shape(cx - ri, cy, cz - ri, cx + ri, cy + ri, cz + ri, (x, y, z) -> {
            double d = Math.sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz));
            return d <= r + 0.4 && d > r - 0.9 ? s : null; });
    }
    public void line(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) {
        int n = Math.max(Math.abs(x2 - x1), Math.max(Math.abs(y2 - y1), Math.abs(z2 - z1)));
        for (int i = 0; i <= n; i++) {
            double t = n == 0 ? 0 : (double) i / n;
            set((int) Math.round(x1 + (x2 - x1) * t), (int) Math.round(y1 + (y2 - y1) * t), (int) Math.round(z1 + (z2 - z1) * t), s);
        }
    }

    // ---------------------------------------------------------------- noise
    public int hash(int x, int y, int z) {
        long h = seed * 0x9E3779B97F4A7C15L + x * 0x632BE59BD9B4E019L + y * 0x85157AF5L + z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (int) (h & 0x7fffffff);
    }
    public double rnd(int x, int y, int z) { return (hash(x, y, z) % 100000) / 100000.0; }
    public BlockState pick(int x, int y, int z, BlockState... opts) { return opts[hash(x, y, z) % opts.length]; }
    /** Smooth-ish value noise 0..1 on a coarse grid. */
    public double noise(double x, double z, double scale, int salt) {
        double fx = x / scale, fz = z / scale;
        int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
        double tx = fx - ix, tz = fz - iz; tx = tx * tx * (3 - 2 * tx); tz = tz * tz * (3 - 2 * tz);
        double a = rnd(ix, salt, iz), b = rnd(ix + 1, salt, iz), c = rnd(ix, salt, iz + 1), d = rnd(ix + 1, salt, iz + 1);
        return (a + (b - a) * tx) * (1 - tz) + (c + (d - c) * tx) * tz;
    }

    // ---------------------------------------------------------------- helpers for directional blocks
    public void stair(int x, int y, int z, Block b, Direction facing, boolean top) {
        set(x, y, z, b.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM));
    }
    public void slab(int x, int y, int z, Block b, boolean top) {
        set(x, y, z, b.defaultBlockState().setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM));
    }
    public void slabFill(int x1, int y, int z1, int x2, int z2, Block b, boolean top) {
        fill(x1, y, z1, x2, y, z2, b.defaultBlockState().setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM));
    }
    private final List<int[]> doorSpots = new ArrayList<>();
    private boolean solidCell(BlockPos p) {
        BlockState s = lv.getBlockState(p);
        return !s.isAir() && !(s.getBlock() instanceof DoorBlock) && !s.getCollisionShape(lv, p).isEmpty();
    }
    /** Re-checks every door this canvas placed: both halves present, door faces across its wall, 1x2 clear cells in front and behind. */
    private void fixDoors() {
        for (int[] d : doorSpots) {
            if (!inClip(d[0], d[1], d[2]) || !inClip(d[0], d[1] + 1, d[2])) continue;
            BlockPos lp = pos(d[0], d[1], d[2]);
            BlockState lo = lv.getBlockState(lp);
            if (!(lo.getBlock() instanceof DoorBlock) || lo.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            Direction wf = lo.getValue(DoorBlock.FACING);
            boolean ok = true;
            for (Direction s : new Direction[]{wf, wf.getOpposite(), wf.getClockWise(), wf.getCounterClockWise()}) { BlockPos q = lp.relative(s); if (!clip.isInside(q) || !clip.isInside(q.above())) ok = false; }
            if (!ok) continue;
            BlockPos up = lp.above();
            if (!(lv.getBlockState(up).getBlock() instanceof DoorBlock)) lv.setBlock(up, lo.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
            int perp = 0, along = 0;
            for (Direction s : new Direction[]{wf.getClockWise(), wf.getCounterClockWise()}) if (solidCell(lp.relative(s)) || solidCell(lp.relative(s).above())) perp++;
            for (Direction s : new Direction[]{wf, wf.getOpposite()}) if (solidCell(lp.relative(s)) && solidCell(lp.relative(s).above())) along++;
            if (perp == 0 && along >= 1) { // door faces along its wall: turn it
                Direction nf = wf.getClockWise();
                lv.setBlock(lp, lo.setValue(DoorBlock.FACING, nf), 2);
                lv.setBlock(up, lv.getBlockState(up).setValue(DoorBlock.FACING, nf), 2);
                wf = nf;
            }
            BlockPos nb = lp.relative(wf.getClockWise());
            BlockState nbs = lv.getBlockState(nb);
            if (nbs.getBlock() instanceof DoorBlock && nbs.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && nbs.getValue(DoorBlock.FACING) == wf && clip.isInside(nb) && clip.isInside(nb.above())) {
                lv.setBlock(lp, lv.getBlockState(lp).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT), 2);
                lv.setBlock(lp.above(), lv.getBlockState(lp.above()).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT), 2);
                lv.setBlock(nb, nbs.setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT), 2);
                lv.setBlock(nb.above(), lv.getBlockState(nb.above()).setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT), 2);
            }
            for (Direction s : new Direction[]{wf, wf.getOpposite()}) for (int dy = 0; dy <= 1; dy++) {
                BlockPos q = lp.relative(s).above(dy);
                if (solidCell(q)) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        doorSpots.clear();
    }

    public void door(int x, int y, int z, Block b, Direction facing) {
        doorSpots.add(new int[]{x, y, z});
        if (b == Blocks.IRON_DOOR) b = Blocks.DARK_OAK_DOOR;
        BlockState d = b.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
        set(x, y, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(x, y + 1, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }
    public void trapdoor(int x, int y, int z, Block b, Direction facing, boolean top, boolean open) {
        set(x, y, z, b.defaultBlockState().setValue(TrapDoorBlock.FACING, facing).setValue(TrapDoorBlock.HALF, top ? Half.TOP : Half.BOTTOM).setValue(TrapDoorBlock.OPEN, open));
    }
    public void wallLamp(int x, int y, int z, Direction facing) { // lantern hung nowhere: use wall torch-like via lantern on a chain? keep simple: lantern block
        set(x, y, z, Blocks.LANTERN.defaultBlockState());
    }
    public void ladder(int x, int y1, int y2, int z, Direction facing) {
        for (int y = y1; y <= y2; y++) set(x, y, z, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing));
    }
    public void banner(int x, int y, int z, Direction facing, Block banner) {
        set(x, y, z, banner.defaultBlockState().setValue(WallBannerBlock.FACING, facing));
    }
    /** Wall sign with up to four lines. facing = direction the sign faces (away from the wall). */
    public void sign(int x, int y, int z, Direction facing, Block signBlock, String... lines) {
        BlockPos p = pos(x, y, z);
        if (empty || !clip.isInside(p)) return;
        set(x, y, z, signBlock.defaultBlockState().setValue(WallSignBlock.FACING, facing));
        if (lv.getBlockEntity(p) instanceof SignBlockEntity sbe) {
            SignText t = new SignText();
            for (int i = 0; i < Math.min(4, lines.length); i++) t = t.setMessage(i, Component.literal(lines[i]));
            t = t.setColor(DyeColor.BLACK);
            putSign(sbe, t);
        }
    }
    public void standingSign(int x, int y, int z, int rotation16, Block signBlock, String... lines) {
        BlockPos p = pos(x, y, z);
        if (empty || !clip.isInside(p)) return;
        set(x, y, z, signBlock.defaultBlockState().setValue(StandingSignBlock.ROTATION, ((rotation16 + (rot.ordinal() * 4)) & 15)));
        if (lv.getBlockEntity(p) instanceof SignBlockEntity sbe) {
            SignText t = new SignText();
            for (int i = 0; i < Math.min(4, lines.length); i++) t = t.setMessage(i, Component.literal(lines[i]));
            putSign(sbe, t.setColor(DyeColor.BLACK));
        }
    }
    /** Queue a production machine (live builds only); origin = controller, facing is in local terms. */
    public void machine(int x, int y, int z, Direction facing, String type) {
        BlockPos p = pos(x, y, z);
        if (!empty && live && clip.isInside(p)) machines.add(new MachineSpawn(p, dir(facing), type));
    }
    public record GuardSpawn(BlockPos pos, String post) {}
    public final List<GuardSpawn> guards = new ArrayList<>();
    /** Queue an armed guard from the security module (live builds only). */
    public void guard(int x, int y, int z, String post) {
        BlockPos p = pos(x, y, z);
        if (!empty && live && clip.isInside(p)) guards.add(new GuardSpawn(p, post));
    }
    /** Place a block from another module by registry id; silently skipped if it does not exist. Sets FACING when present. Returns whether placed. */
    public boolean regBlock(int x, int y, int z, String id, Direction facing) {
        var opt = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse(id));
        if (opt.isEmpty() || opt.get() == Blocks.AIR) return false;
        BlockState st = opt.get().defaultBlockState();
        if (facing != null) {
            Direction d = dir(facing);
            for (var prop : st.getProperties())
                if (prop instanceof net.minecraft.world.level.block.state.properties.DirectionProperty dp && prop.getName().equals("facing") && dp.getPossibleValues().contains(d)) st = st.setValue(dp, d);
        }
        set(x, y, z, st);
        return true;
    }
    public void npc(int x, int y, int z, String company, String role) { npc(x, y, z, company, role, null); }
    public void npc(int x, int y, int z, String company, String role, String skin) {
        BlockPos p = pos(x, y, z);
        if (!empty && clip.isInside(p)) npcs.add(new NpcSpawn(p, company, role, skin));
    }


    // ---------------------------------------------------------------- Block-based overloads
    public void set(int x, int y, int z, Block b) { set(x, y, z, b.defaultBlockState()); }
    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block b) { fill(x1, y1, z1, x2, y2, z2, b.defaultBlockState()); }
    public void walls(int x1, int y1, int z1, int x2, int y2, int z2, Block b) { walls(x1, y1, z1, x2, y2, z2, b.defaultBlockState()); }
    public void room(int x1, int y1, int z1, int x2, int y2, int z2, Block b) { room(x1, y1, z1, x2, y2, z2, b.defaultBlockState()); }
    public void cyl(int cx, int cz, double r, int y1, int y2, Block b) { cyl(cx, cz, r, y1, y2, b.defaultBlockState()); }
    public void tube(int cx, int cz, double r, int y1, int y2, Block b) { tube(cx, cz, r, y1, y2, b.defaultBlockState()); }
    public void dome(int cx, int cy, int cz, double r, Block b) { dome(cx, cy, cz, r, b.defaultBlockState()); }
    public void sphere(int cx, int cy, int cz, double r, Block b, boolean hollow) { sphere(cx, cy, cz, r, b.defaultBlockState(), hollow); }
    public void line(int x1, int y1, int z1, int x2, int y2, int z2, Block b) { line(x1, y1, z1, x2, y2, z2, b.defaultBlockState()); }
    public void fillPick(int x1, int y1, int z1, int x2, int y2, int z2, Block... opts) {
        BlockState[] st = new BlockState[opts.length]; for (int i = 0; i < opts.length; i++) st[i] = opts[i].defaultBlockState();
        fillPick(x1, y1, z1, x2, y2, z2, st);
    }
    public BlockState pickB(int x, int y, int z, Block... opts) { return opts[hash(x, y, z) % opts.length].defaultBlockState(); }
    /** True if this local cell currently holds air (clip permitting). */
    public boolean isAirAt(int x, int y, int z) { return inClip(x, y, z) && lv.getBlockState(pos(x, y, z)).isAir(); }
    /** Axis-aligned log. axis 'x','y','z' in LOCAL terms. */
    public void log(int x, int y, int z, Block b, char axis) {
        Direction.Axis a = axis == 'x' ? Direction.Axis.X : axis == 'z' ? Direction.Axis.Z : Direction.Axis.Y;
        var st = b.defaultBlockState();
        set(x, y, z, st.hasProperty(RotatedPillarBlock.AXIS) ? st.setValue(RotatedPillarBlock.AXIS, a) : st);
    }
    public void logLine(int x1, int y1, int z1, int x2, int y2, int z2, Block b, char axis) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) log(x, y, z, b, axis);
    }
    public void carpet(int x, int y, int z, Block b) { set(x, y, z, b); }
    /** Trapdoor-like or fence-gate etc: set a block with FACING (local dir) when it has one. */
    public void facing(int x, int y, int z, Block b, Direction local) {
        BlockState st = b.defaultBlockState();
        for (var prop : st.getProperties())
            if (prop instanceof DirectionProperty dp && prop.getName().equals("facing") && dp.getPossibleValues().contains(local)) st = st.setValue(dp, local);
        set(x, y, z, st);
    }
    public void waterlogged(int x, int y, int z, Block b) {
        BlockState st = b.defaultBlockState();
        if (st.hasProperty(BlockStateProperties.WATERLOGGED)) st = st.setValue(BlockStateProperties.WATERLOGGED, true);
        set(x, y, z, st);
    }
    /** Flatten a footprint to local y=0 (top block) over sub-fill; clears everything above up to clearTo; fills holes below down to solid. */
    public void flatten(int x1, int z1, int x2, int z2, BlockState top, BlockState sub, int clearTo) {
        if (empty) return;
        padded = true;
        int ax = Math.max(Math.min(x1, x2), lx0), bx = Math.min(Math.max(x1, x2), lx1);
        int az = Math.max(Math.min(z1, z2), lz0), bz = Math.min(Math.max(z1, z2), lz1);
        for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
            int g = groundY(x, z) - wy;
            int upTo = Math.max(g + 10, clearTo);
            for (int y = Math.max(1, clip.minY() - wy); y <= upTo; y++) {
                BlockPos p = pos(x, y, z);
                if (!clip.isInside(p)) continue;
                if (!lv.getBlockState(p).isAir()) lv.setBlock(p, AIR, 2);
            }
            BlockPos p0 = pos(x, 0, z);
            if (clip.isInside(p0)) lv.setBlock(p0, top, 2);
            for (int y = -1; y >= -45; y--) {
                BlockPos p = pos(x, y, z);
                if (!clip.isInside(p)) break;
                BlockState cur = lv.getBlockState(p);
                if (cur.isSolidRender(lv, p) && !cur.is(net.minecraft.tags.BlockTags.LEAVES) && !cur.is(net.minecraft.tags.BlockTags.LOGS)) break;
                lv.setBlock(p, sub, 2);
            }
        }
    }
    /** Surface height (OCEAN_FLOOR) of the column: local y of the top solid block. Worldgen heightmaps. */
    public int floorY(int x, int z) {
        int px = wX(x, z), pz = wZ(x, z);
        return lv.getHeight(live ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.OCEAN_FLOOR_WG, px, pz) - 1 - wy;
    }

    // ---------------------------------------------------------------- terrain
    /** Ground height (first non-air above terrain) of the column under local (x,z). */
    public int groundY(int x, int z) {
        int px = wX(x, z), pz = wZ(x, z);
        return live ? lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px, pz) : lv.getHeight(Heightmap.Types.WORLD_SURFACE_WG, px, pz);
    }
    /** Fill under the footprint down to solid ground and clear everything above the floor layer inside [x1..x2]x[z1..z2]. */
    public void foundation(int x1, int z1, int x2, int z2, BlockState under, int clearUpTo) {
        if (empty) return;
        padded = true;
        int ax = Math.max(Math.min(x1, x2), lx0), bx = Math.min(Math.max(x1, x2), lx1);
        int az = Math.max(Math.min(z1, z2), lz0), bz = Math.min(Math.max(z1, z2), lz1);
        for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
            int g = groundY(x, z) - wy; // local y of first air above terrain
            // clear above
            int top = net.indcomplex.core.Ground.OFF ? Math.min(g + 14, clearUpTo) : Math.max(g + 14, 0);
            for (int y = 0; y <= top; y++) {
                BlockPos p = pos(x, y, z);
                if (!clip.isInside(p)) continue;
                BlockState cur = lv.getBlockState(p);
                if (!cur.isAir()) lv.setBlock(p, AIR, 2);
            }
            // fill below
            for (int y = -1; y >= -40; y--) {
                BlockPos p = pos(x, y, z);
                if (!clip.isInside(p)) break;
                BlockState cur = lv.getBlockState(p);
                if (cur.isSolidRender(lv, p) && !cur.is(net.minecraft.tags.BlockTags.LEAVES) && !cur.is(net.minecraft.tags.BlockTags.LOGS)) break;
                lv.setBlock(p, y == -1 ? under : Blocks.STONE.defaultBlockState(), 2);
            }
        }
    }

    /** Re-apply neighbour-dependent shapes (panes, bars, fences, walls, stairs) once everything is placed. */
    /** Blend the land around the whole footprint (outside it only). Safe to call for a canvas whose footprint misses the clip. */
    public void skirt() { blend.ring(wx, wz, wx + ww() - 1, wz + wd() - 1); }
    public void finish() {
        if (padded) { padded = false; skirt(); }
        fixDoors();
        for (BlockPos p : fixups) {
            BlockState cur = lv.getBlockState(p);
            BlockState n = Block.updateFromNeighbourShapes(cur, lv, p);
            if (n != cur) lv.setBlock(p, n, 2);
        }
        fixups.clear();
    }

    private void putSign(SignBlockEntity sbe, SignText t) {
        if (sbe.getLevel() != null) { sbe.setText(t, true); sbe.setChanged(); return; }
        var ops = lv.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        SignText.DIRECT_CODEC.encodeStart(ops, t).result().ifPresent(n -> tag.put("front_text", n));
        sbe.loadCustomOnly(tag, lv.registryAccess());
    }
}
