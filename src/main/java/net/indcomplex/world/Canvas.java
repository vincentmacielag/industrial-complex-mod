/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.world;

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
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/**
 * Block painter in local site coordinates (x east, y up from the floor layer y=0, z south), with rotation of the whole site,
 * clipping to a chunk box (so worldgen can replay the same build for every chunk), and deterministic hash noise.
 */
public final class Canvas {
    public record NpcSpawn(BlockPos pos, String company, String role, String skin, Direction face) { public NpcSpawn(BlockPos pos, String company, String role, String skin) { this(pos, company, role, skin, null); } }

    public final WorldGenLevel lv;
    public final BoundingBox clip;
    public final int wx, wy, wz, sx, sz;
    public final Rotation rot;
    public final long seed;
    public record MachineSpawn(BlockPos pos, net.minecraft.core.Direction facing, String type) {}
    public final List<MachineSpawn> machines = new ArrayList<>();
    public final List<NpcSpawn> npcs = new ArrayList<>();
    public final List<ParkedJets.Parked> parked = new ArrayList<>();   // 043 jets
    private final List<BlockPos> fixups = new ArrayList<>();
    private int lx0, lx1, lz0, lz1;
    private boolean empty;
    private final boolean live;
    public final net.indcomplex.core.Ground.Blend blend;
    private boolean padded;
    public String skin = null;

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
        if (skin != null) s = Skin.of(s, skin, "", y);
        if (rot != Rotation.NONE) s = s.rotate(rot);
        BlockPos p = new BlockPos(px, py, pz);
        if ((++ops & 511) == 0 && buf != null) net.indcomplex.factions.BuildSlices.checkpoint();
        put(p, s, 2);
        Block b = s.getBlock();
        if (b instanceof CrossCollisionBlock || b instanceof WallBlock || b instanceof StairBlock) fixups.add(p);
    }
    public BlockState get(int x, int y, int z) { return peek(pos(x, y, z)); }
    private net.indcomplex.factions.BuildSlices.Buf buf;
    private int ops; private boolean needSkirt; public int maxY = Integer.MIN_VALUE;
    /** Record into memory instead of the level; call right after construction, then commit(done) instead of relying on finish(). */
    public Canvas defer() { buf = new net.indcomplex.factions.BuildSlices.Buf(); blend.sink = (p, st) -> buf.put(p, st); return this; }
    public boolean deferred() { return buf != null; }
    /** Deferred only: what was recorded at p, or null (npclaunch compares a standing site with it). */
    public BlockState recordedState(BlockPos p) { return buf == null ? null : buf.get(p); }
    /** Deferred only: leave the level alone wherever keep says false (see MarketSwap). */
    public void filter(java.util.function.BiPredicate<BlockPos, BlockState> keep) { if (buf != null) net.indcomplex.factions.BufAccess.filter(buf, keep); }
    /** True when this build recorded a block at p (so a sweep must not remove it). */
    public boolean recorded(BlockPos p) { return buf != null && buf.get(p) != null; }
    BlockState peek(BlockPos p) { if (buf != null) { BlockState b = buf.get(p); if (b != null) return b; return net.indcomplex.factions.BuildSlices.state(lv, p); } return lv.getBlockState(p); }
    void put(BlockPos p, BlockState s, int f) {
        if (buf != null) { if (s.isAir() && buf.get(p) == null && net.indcomplex.factions.BuildSlices.state(lv, p).isAir()) return; buf.put(p, s); if (p.getY() > maxY) maxY = p.getY(); }
        else lv.setBlock(p, s, f);
    }
    /** Queue the recorded blocks for placement in time slices, then run done. Call after finish(). Without defer() it just runs done. */
    public void commit(Runnable done) {
        if (buf == null || !(lv instanceof ServerLevel sl)) { if (done != null) done.run(); return; }
        if (needSkirt) { needSkirt = false; if (blendLand) skirt(); }   // terrain blend reads the level: main thread
        net.indcomplex.factions.BuildSlices.enqueue(sl, buf, clip, () -> { dropOrphanBlockEntities(); if (done != null) done.run(); });   // the sweep also removes the 'DUMMY block entity' records the terrain blend can leave
    }
    private void later(BlockPos p, java.util.function.Consumer<SignBlockEntity> job) {
        if (buf == null) { if (lv.getBlockEntity(p) instanceof SignBlockEntity sbe) job.accept(sbe); }
        else net.indcomplex.factions.BufAccess.later(buf, () -> { if (lv.getBlockEntity(p) instanceof SignBlockEntity sbe) job.accept(sbe); });
    }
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
        shape(ax, ay, az, bx, by, bz, (x, y, z) -> (x == ax || x == bx || z == az || z == bz || y == ay || y == by) ? s : B.AIR);
    }
    public void clear(int x1, int y1, int z1, int x2, int y2, int z2) { fill(x1, y1, z1, x2, y2, z2, B.AIR); }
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
        BlockState s = peek(p);
        return !s.isAir() && !(s.getBlock() instanceof DoorBlock) && !s.getCollisionShape(lv, p).isEmpty();
    }
    /** Re-checks every door this canvas placed: both halves present, door faces across its wall, 1x2 clear cells in front and behind. */
    private void fixDoors() {
        for (int[] d : doorSpots) {
            if (!inClip(d[0], d[1], d[2]) || !inClip(d[0], d[1] + 1, d[2])) continue;
            BlockPos lp = pos(d[0], d[1], d[2]);
            BlockState lo = peek(lp);
            if (!(lo.getBlock() instanceof DoorBlock) || lo.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            Direction wf = lo.getValue(DoorBlock.FACING);
            boolean ok = true;
            for (Direction s : new Direction[]{wf, wf.getOpposite(), wf.getClockWise(), wf.getCounterClockWise()}) { BlockPos q = lp.relative(s); if (!clip.isInside(q) || !clip.isInside(q.above())) ok = false; }
            if (!ok) continue;
            BlockPos up = lp.above();
            if (!(peek(up).getBlock() instanceof DoorBlock)) put(up, lo.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
            int perp = 0, along = 0;
            for (Direction s : new Direction[]{wf.getClockWise(), wf.getCounterClockWise()}) if (solidCell(lp.relative(s)) || solidCell(lp.relative(s).above())) perp++;
            for (Direction s : new Direction[]{wf, wf.getOpposite()}) if (solidCell(lp.relative(s)) && solidCell(lp.relative(s).above())) along++;
            if (perp == 0 && along >= 1) { // door faces along its wall: turn it
                Direction nf = wf.getClockWise();
                put(lp, lo.setValue(DoorBlock.FACING, nf), 2);
                put(up, peek(up).setValue(DoorBlock.FACING, nf), 2);
                wf = nf;
            }
            BlockPos nb = lp.relative(wf.getClockWise());
            BlockState nbs = peek(nb);
            if (nbs.getBlock() instanceof DoorBlock && nbs.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && nbs.getValue(DoorBlock.FACING) == wf && clip.isInside(nb) && clip.isInside(nb.above())) {
                put(lp, peek(lp).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT), 2);
                put(lp.above(), peek(lp.above()).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT), 2);
                put(nb, nbs.setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT), 2);
                put(nb.above(), peek(nb.above()).setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT), 2);
            }
            for (Direction s : new Direction[]{wf, wf.getOpposite()}) for (int dy = 0; dy <= 1; dy++) {
                BlockPos q = lp.relative(s).above(dy);
                if (solidCell(q)) put(q, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        for (int[] d : doorSpots) closeGaps(pos(d[0], d[1], d[2]));
        doorSpots.clear();
    }
    /**
     * A door has to fill its opening. Many designs cut a 3 or 4 wide, 3 or 4 high hole and stood a door in the middle of it,
     * so you could walk past the door. Whatever is still open above the door (up to the lintel) or beside it (up to the next wall,
     * at most 4 cells away) is closed with the wall's own block. Wider openings and gaps between two doors are left alone.
     */
    private void closeGaps(BlockPos lp) {
        if (!clip.isInside(lp) || !clip.isInside(lp.above())) return;
        BlockState lo = peek(lp);
        if (!(lo.getBlock() instanceof DoorBlock) || lo.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) return;
        Direction wf = lo.getValue(DoorBlock.FACING);
        int free = 0;
        while (free < 5 && openCell(lp.above(2 + free))) free++;
        BlockPos lp2 = lp.above(2 + free);
        boolean lintel = free < 5 && clip.isInside(lp2) && solidCell(lp2);
        int hgt = lintel ? 2 + free : 2;
        BlockState over = lintel ? wallMaterial(lp2) : null;
        for (Direction s : new Direction[]{wf.getClockWise(), wf.getCounterClockWise()}) {
            int k = 1;
            while (k <= 4 && openCell(lp.relative(s, k)) && openCell(lp.relative(s, k).above())) k++;
            BlockPos end = lp.relative(s, k);
            if (k == 1 || k > 4 || !clip.isInside(end) || peek(end).getBlock() instanceof DoorBlock) continue;
            for (int i = 1; i < k; i++) for (int dy = 0; dy < hgt; dy++) {
                BlockPos q = lp.relative(s, i).above(dy);
                if (!openCell(q)) continue;
                BlockState m = wallMaterial(end.above(dy));
                if (m == null) m = over != null ? over : wallMaterial(end);
                put(q, m != null ? m : Blocks.GLASS_PANE.defaultBlockState());
            }
        }
        if (lintel) for (int dy = 0; dy < free; dy++) put(lp.above(2 + dy), over != null ? over : Blocks.GLASS_PANE.defaultBlockState());
    }
    private boolean openCell(BlockPos p) { return clip.isInside(p) && peek(p).isAir(); }
    /** The block to continue a wall with, or null when the cell holds nothing a wall is made of. */
    private BlockState wallMaterial(BlockPos p) {
        if (!clip.isInside(p)) return null;
        BlockState s = peek(p);
        if (s.isAir() || s.hasBlockEntity() || s.getLightEmission() > 0) return null;
        if (s.getBlock() instanceof IronBarsBlock || s.isCollisionShapeFullBlock(lv, p)) return s;
        return null;
    }
    private void put(BlockPos p, BlockState s) {
        put(p, s, 2);
        if (s.getBlock() instanceof CrossCollisionBlock) fixups.add(p.immutable());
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
        later(p, sbe -> {
            SignText t = new SignText();
            for (int i = 0; i < Math.min(4, lines.length); i++) t = t.setMessage(i, Component.literal(lines[i]));
            t = t.setColor(DyeColor.BLACK);
            putSign(sbe, t);
        });
    }
    public void standingSign(int x, int y, int z, int rotation16, Block signBlock, String... lines) {
        BlockPos p = pos(x, y, z);
        if (empty || !clip.isInside(p)) return;
        set(x, y, z, signBlock.defaultBlockState().setValue(StandingSignBlock.ROTATION, ((rotation16 + (rot.ordinal() * 4)) & 15)));
        later(p, sbe -> {
            SignText t = new SignText();
            for (int i = 0; i < Math.min(4, lines.length); i++) t = t.setMessage(i, Component.literal(lines[i]));
            putSign(sbe, t.setColor(DyeColor.BLACK));
        });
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
    /** An NPC that looks the given way (local direction, turned with the canvas): clerks face the customers. */
    public void npcFacing(int x, int y, int z, String company, String role, Direction face) { npcFacing(x, y, z, company, role, null, face); }
    public void npcFacing(int x, int y, int z, String company, String role, String skin, Direction face) {
        BlockPos p = pos(x, y, z);
        if (!empty && clip.isInside(p)) npcs.add(new NpcSpawn(p, company, role, skin, dir(face)));
    }
    public void npc(int x, int y, int z, String company, String role, String skin) {
        BlockPos p = pos(x, y, z);
        if (!empty && clip.isInside(p)) npcs.add(new NpcSpawn(p, company, role, skin));
    }

    // ---------------------------------------------------------------- terrain
    /** Ground height (first non-air above terrain) of the column under local (x,z). */
    public int groundY(int x, int z) {
        int px = wX(x, z), pz = wZ(x, z);
        if (buf != null) return net.indcomplex.factions.BuildSlices.height(lv, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px, pz);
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
                BlockState cur = peek(p);
                if (!cur.isAir()) put(p, B.AIR, 2);
            }
            // fill below
            for (int y = -1; y >= -40; y--) {
                BlockPos p = pos(x, y, z);
                if (!clip.isInside(p)) break;
                BlockState cur = peek(p);
                if (cur.isSolidRender(lv, p) && !cur.is(net.minecraft.tags.BlockTags.LEAVES) && !cur.is(net.minecraft.tags.BlockTags.LOGS)) break;
                put(p, y == -1 ? under : B.STONE, 2);
            }
        }
    }

    /** Re-apply neighbour-dependent shapes (panes, bars, fences, walls, stairs) once everything is placed. */
    /** Blend the land around the whole footprint (outside it only). Safe to call for a canvas whose footprint misses the clip. */
    public void skirt() { blend.ring(wx, wz, wx + ww() - 1, wz + wd() - 1); }
    public void finish() {
        if (padded) { padded = false; if (buf != null) needSkirt = true; else skirt(); }
        fixDoors();
        if (buf != null) { for (BlockPos p : fixups) net.indcomplex.factions.BufAccess.fixup(buf, p.asLong()); fixups.clear(); }
        for (BlockPos p : fixups) {
            BlockState cur = peek(p);
            BlockState n = Block.updateFromNeighbourShapes(cur, lv, p);
            if (n != cur) put(p, n, 2);
        }
        fixups.clear();
        clearLabelFronts();
        if (buf == null) dropOrphanBlockEntities();
        if (!empty && autoLight) {
            int ax = Math.max(clip.minX(), wx), bx = Math.min(clip.maxX(), wx + ww() - 1), az = Math.max(clip.minZ(), wz), bz = Math.min(clip.maxZ(), wz + wd() - 1);
            if (ax <= bx && az <= bz) { if (buf != null) AutoLight.run(lv, this::peek, (p, st) -> put(p, st, 2), Math.max(maxY, wy), ax, az, bx, bz, wy, pendants); else AutoLight.run(lv, ax, az, bx, bz, wy, pendants); }
        }
    }
    /** A sign or chest written first and painted over later leaves a block-entity record with no block ("DUMMY block entity" warning on load): drop those. */
    private void dropOrphanBlockEntities() {
        if (empty) return;
        try {
            int ax = Math.max(clip.minX(), wx), bx = Math.min(clip.maxX(), wx + ww() - 1), az = Math.max(clip.minZ(), wz), bz = Math.min(clip.maxZ(), wz + wd() - 1);
            for (int cx = ax >> 4; cx <= bx >> 4; cx++) for (int cz = az >> 4; cz <= bz >> 4; cz++) {
                if (!(lv.getChunk(cx, cz) instanceof net.minecraft.world.level.chunk.ChunkAccess ch)) continue;
                for (BlockPos p : new ArrayList<>(ch.getBlockEntitiesPos())) if (!ch.getBlockState(p).hasBlockEntity()) ch.removeBlockEntity(p);
            }
        } catch (Exception ignored) { }
    }
    /** Nothing may hang in front of lettering: lamps, chains, fences, pots and bars in the two cells in front of every label are removed. */
    private void clearLabelFronts() {
        for (Label l : labels) {
            Direction f = l.facing(); if (f.getAxis().isVertical() || l.color() >>> 24 == 1) continue;   // 1 = a grown front name, placed on free wall
            Direction side = f.getClockWise();
            int half = (int) Math.ceil(l.scale() * 0.5 + 0.5), y = (int) Math.floor(l.y());
            for (int w = -half; w <= half; w++) for (int d = 0; d <= 2; d++) for (int dy = -1; dy <= 1; dy++) {
                BlockPos p = new BlockPos((int) Math.floor(l.x()), y + dy, (int) Math.floor(l.z())).relative(side, w).relative(f, d);
                if (!clip.isInside(p)) continue;
                Block b = peek(p).getBlock();
                if (b instanceof LanternBlock || b instanceof ChainBlock || b instanceof FenceBlock || b instanceof WallBlock || b instanceof FlowerPotBlock || b instanceof IronBarsBlock && !(b instanceof StainedGlassPaneBlock) && b == Blocks.IRON_BARS)
                    put(p, Blocks.AIR.defaultBlockState(), 2);
            }
        }
    }
    /** Every room gets enough light when the canvas is finished (see AutoLight). pendants: lamps on long chains even in very high halls. */
    public boolean autoLight = true, pendants = false;
    /** false = leave the land around the site alone (SafeSwap). */
    public boolean blendLand = true;

    /** Large lettering on a facade (live builds only): centre of the text at the given height, standing just in front of the wall. */
    public record Label(double x, double y, double z, Direction facing, float scale, String text, int color) {}
    public final List<Label> labels = new ArrayList<>();
    public void label(double x, double y, double z, Direction facing, float scale, String text, int color) {
        if (empty || !live || rot != Rotation.NONE) return;
        labels.add(new Label(wx + x, wy + y, wz + z, facing, scale, text, color));
    }

    private void putSign(SignBlockEntity sbe, SignText t) {
        if (sbe.getLevel() != null) { sbe.setText(t, true); sbe.setChanged(); return; }
        var ops = lv.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        SignText.DIRECT_CODEC.encodeStart(ops, t).result().ifPresent(n -> tag.put("front_text", n));
        sbe.loadCustomOnly(tag, lv.registryAccess());
    }
}
