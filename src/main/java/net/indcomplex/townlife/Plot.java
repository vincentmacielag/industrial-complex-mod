/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Block painter in building-local coordinates: x runs along the front, z goes from the front (z=0, facing the street) back,
 * y=0 is the floor layer. Directions given to helpers are LOCAL (NORTH = toward the street). Everything is collected as ops and
 * replayed by {@link Builder} over several ticks.
 */
public final class Plot {
    public record Op(BlockPos pos, BlockState st, Consumer<ServerLevel> post) {}
    public record NpcSpec(BlockPos pos, String role, String skin, String name, String group) {}

    public static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    public final ServerLevel lv;
    public final int ox, oy, oz, rot;
    public final Rotation R;
    public final List<Op> pre = new ArrayList<>();
    public final List<Op> ops = new ArrayList<>();
    public final List<NpcSpec> npcs = new ArrayList<>();
    public final List<Runnable> done = new ArrayList<>();
    public final long seed;
    /** local x offset (for repeating units like townhouses) */
    public int dx = 0;

    public Plot(ServerLevel lv, int ox, int oy, int oz, int rot, long seed) {
        this.lv = lv; this.ox = ox; this.oy = oy; this.oz = oz; this.rot = rot & 3; this.seed = seed;
        this.R = switch (this.rot) { case 1 -> Rotation.CLOCKWISE_90; case 2 -> Rotation.CLOCKWISE_180; case 3 -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE; };
    }

    public int wx(int x0, int z) { int x = x0 + dx; return switch (rot) { case 1 -> ox - z; case 2 -> ox - x; case 3 -> ox + z; default -> ox + x; }; }
    public int wz(int x0, int z) { int x = x0 + dx; return switch (rot) { case 1 -> oz + x; case 2 -> oz - z; case 3 -> oz - x; default -> oz + z; }; }
    public BlockPos wp(int x, int y, int z) { return new BlockPos(wx(x, z), oy + y, wz(x, z)); }
    public Direction wd(Direction local) { return R.rotate(local); }
    public int h(int a, int b) { long k = seed * 0x9E3779B97F4A7C15L + a * 7919L + b * 104729L; k ^= k >>> 29; k *= 0xBF58476D1CE4E5B9L; k ^= k >>> 32; return (int) (k & 0x7fffffff); }

    // ------------------------------------------------------------------ primitives
    public void set(int x, int y, int z, BlockState s) { set(x, y, z, s, null); }
    public void set(int x, int y, int z, BlockState s, Consumer<ServerLevel> post) {
        if (s == null) return;
        if (R != Rotation.NONE) s = s.rotate(R);
        ops.add(new Op(wp(x, y, z), s, post));
    }
    public void set(int x, int y, int z, Block b) { set(x, y, z, b.defaultBlockState()); }
    public void air(int x, int y, int z) { set(x, y, z, Blocks.AIR.defaultBlockState()); }
    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block b) { fill(x1, y1, z1, x2, y2, z2, b.defaultBlockState()); }
    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) {
        for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) set(x, y, z, s);
    }
    public void clear(int x1, int y1, int z1, int x2, int y2, int z2) { fill(x1, y1, z1, x2, y2, z2, Blocks.AIR); }
    /** Four walls only. */
    public void walls(int x1, int y1, int z1, int x2, int y2, int z2, Block b) {
        for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++)
            if (x == x1 || x == x2 || z == z1 || z == z2) set(x, y, z, b);
    }
    public void checker(int x1, int z1, int x2, int z2, int y, Block a, Block b) {
        for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) set(x, y, z, ((x + z) & 1) == 0 ? a : b);
    }
    public void scatter(int x1, int z1, int x2, int z2, int y, Block a, Block b, int pctB) {
        for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) set(x, y, z, h(x, z) % 100 < pctB ? b : a);
    }

    // ------------------------------------------------------------------ shaped blocks
    public BlockState stairState(Block b, Direction facing, boolean top) {
        return b.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM);
    }
    public void stair(int x, int y, int z, Block b, Direction facing, boolean top) { set(x, y, z, stairState(b, facing, top)); }
    public void slab(int x, int y, int z, Block b, boolean top) { set(x, y, z, b.defaultBlockState().setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM)); }
    /** Place a pillar-type block along an axis; any other block is placed as is. Axis X/Z are LOCAL (rotated with the plot). */
    public void log(int x, int y, int z, Block b, Direction.Axis axis) {
        BlockState s = b.defaultBlockState();
        if (s.hasProperty(RotatedPillarBlock.AXIS)) {
            Direction.Axis a = axis;
            if ((rot & 1) == 1 && axis != Direction.Axis.Y) a = axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
            s = s.setValue(RotatedPillarBlock.AXIS, a);
        }
        ops.add(new Op(wp(x, y, z), s, null));
    }
    public void pillar(int x, int y1, int y2, int z, Block b) { for (int y = y1; y <= y2; y++) set(x, y, z, b); }
    private final List<BlockPos> doorSpots = new ArrayList<>();
    private boolean solidAt(java.util.Map<BlockPos, BlockState> fin, BlockPos q) {
        BlockState s = fin.get(q);
        if (s == null) s = lv.getBlockState(q);
        return !s.isAir() && !(s.getBlock() instanceof DoorBlock) && !s.getCollisionShape(lv, q).isEmpty();
    }
    public void fixDoors() {
        if (doorSpots.isEmpty()) return;
        java.util.Map<BlockPos, BlockState> fin = new java.util.HashMap<>();
        for (Op o : pre) fin.put(o.pos(), o.st());
        for (Op o : ops) fin.put(o.pos(), o.st());
        for (BlockPos lp : doorSpots) {
            BlockState lo = fin.get(lp);
            if (lo == null || !(lo.getBlock() instanceof DoorBlock) || lo.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            Direction wf = lo.getValue(DoorBlock.FACING);
            int perp = 0, along = 0;
            for (Direction d : new Direction[]{wf.getClockWise(), wf.getCounterClockWise()}) if (solidAt(fin, lp.relative(d)) || solidAt(fin, lp.relative(d).above())) perp++;
            for (Direction d : new Direction[]{wf, wf.getOpposite()}) if (solidAt(fin, lp.relative(d)) && solidAt(fin, lp.relative(d).above())) along++;
            if (perp == 0 && along >= 1) {
                wf = wf.getClockWise();
                ops.add(new Op(lp, lo.setValue(DoorBlock.FACING, wf), null));
                BlockState up = fin.get(lp.above());
                if (up != null && up.getBlock() instanceof DoorBlock) ops.add(new Op(lp.above(), up.setValue(DoorBlock.FACING, wf), null));
            }
            for (Direction d : new Direction[]{wf, wf.getOpposite()}) for (int dy = 0; dy <= 1; dy++) {
                BlockPos q = lp.relative(d).above(dy);
                if (solidAt(fin, q)) { ops.add(new Op(q, Blocks.AIR.defaultBlockState(), null)); fin.put(q, Blocks.AIR.defaultBlockState()); }
            }
            BlockPos nb = lp.relative(wf.getClockWise());
            BlockState nbs = fin.get(nb);
            if (nbs != null && nbs.getBlock() instanceof DoorBlock && nbs.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && nbs.getValue(DoorBlock.FACING) == wf) {
                for (int dy = 0; dy <= 1; dy++) {
                    BlockState a = fin.get(lp.above(dy)), c = fin.get(nb.above(dy));
                    if (a != null) ops.add(new Op(lp.above(dy), a.setValue(DoorBlock.HINGE, DoorHingeSide.LEFT), null));
                    if (c != null) ops.add(new Op(nb.above(dy), c.setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT), null));
                }
            }
        }
        doorSpots.clear();
    }
    public void door(int x, int y, int z, Block b, Direction facing, boolean open) {
        doorSpots.add(wp(x, y, z));
        if (b == net.minecraft.world.level.block.Blocks.IRON_DOOR) b = net.minecraft.world.level.block.Blocks.DARK_OAK_DOOR;
        BlockState lo = b.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER).setValue(DoorBlock.OPEN, open);
        set(x, y, z, lo);
        set(x, y + 1, z, lo.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }
    public void trap(int x, int y, int z, Block b, Direction facing, boolean open, boolean top) {
        set(x, y, z, b.defaultBlockState().setValue(TrapDoorBlock.FACING, facing).setValue(TrapDoorBlock.OPEN, open).setValue(TrapDoorBlock.HALF, top ? Half.TOP : Half.BOTTOM));
    }
    public void bed(int x, int y, int z, Direction toHead, DyeColor c) {
        Block b = switch (c) { case RED -> Blocks.RED_BED; case BLUE -> Blocks.BLUE_BED; case GREEN -> Blocks.GREEN_BED; case YELLOW -> Blocks.YELLOW_BED; case BLACK -> Blocks.BLACK_BED;
            case GRAY -> Blocks.GRAY_BED; case WHITE -> Blocks.WHITE_BED; case ORANGE -> Blocks.ORANGE_BED; case CYAN -> Blocks.CYAN_BED; case PURPLE -> Blocks.PURPLE_BED; case BROWN -> Blocks.BROWN_BED; default -> Blocks.LIGHT_BLUE_BED; };
        BlockState foot = b.defaultBlockState().setValue(BedBlock.FACING, toHead).setValue(BedBlock.PART, BedPart.FOOT);
        set(x, y, z, foot);
        set(x + toHead.getStepX(), y, z + toHead.getStepZ(), foot.setValue(BedBlock.PART, BedPart.HEAD));
    }
    /** Chair: a stair whose back is behind the sitter. sitterFaces = local direction the sitter looks. */
    public void chair(int x, int y, int z, Block stairs, Direction sitterFaces) { stair(x, y, z, stairs, sitterFaces.getOpposite(), false); }
    public void table(int x, int y, int z, Block fence, Block top) { set(x, y, z, fence); set(x, y + 1, z, top); }
    public void lantern(int x, int y, int z, boolean hanging) { set(x, y, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, hanging)); }
    public void soulLantern(int x, int y, int z, boolean hanging) { set(x, y, z, Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, hanging)); }
    public void facing(int x, int y, int z, Block b, Direction f) { set(x, y, z, b.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f)); }
    /** Blocks with FACING that are not HorizontalDirectionalBlock (furnace, barrel, lectern, etc. all use FACING property). */
    public void face(int x, int y, int z, Block b, Direction f) { set(x, y, z, b.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, f)); }
    public void barrel(int x, int y, int z, Direction f) { set(x, y, z, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, f)); }
    public void chest(int x, int y, int z, Direction f) { set(x, y, z, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, f)); }
    public void pot(int x, int y, int z, Block potted) { set(x, y, z, potted); }
    public void carpet(int x1, int z1, int x2, int z2, int y, Block c) { fill(x1, y, z1, x2, y, z2, c); }
    public void wallSign(int x, int y, int z, Direction facing, Block signBlock, String... lines) {
        BlockState s = signBlock.defaultBlockState().setValue(WallSignBlock.FACING, facing);
        BlockPos wpos = wp(x, y, z);
        final String[] ln = lines;
        set(x, y, z, s, lvl -> {
            if (lvl.getBlockEntity(wpos) instanceof SignBlockEntity be) {
                SignText t = be.getFrontText();
                for (int i = 0; i < 4 && i < ln.length; i++) t = t.setMessage(i, Component.literal(ln[i]));
                be.setText(t, true);
                be.setChanged();
                lvl.sendBlockUpdated(wpos, be.getBlockState(), be.getBlockState(), 3);
            }
        });
    }
    public void post(int x, int y, int z, Direction facing, Block signBlock, String... lines) {
        wallSign(x, y, z, facing, signBlock, lines);
    }
    public void npc(int x, int y, int z, String role, String skin, String name) { npcs.add(new NpcSpec(wp(x, y, z), role, skin, name, "")); }
    public void npc(int x, int y, int z, String role) { npcs.add(new NpcSpec(wp(x, y, z), role, null, null, "")); }
    public void npcG(int x, int y, int z, String role, String group) { npcs.add(new NpcSpec(wp(x, y, z), role, null, null, group)); }
    public void then(Runnable r) { done.add(r); }
    public static Block wallSignFor(Block planks) {
        return planks == Blocks.SPRUCE_PLANKS ? Blocks.SPRUCE_WALL_SIGN : planks == Blocks.DARK_OAK_PLANKS ? Blocks.DARK_OAK_WALL_SIGN : planks == Blocks.BIRCH_PLANKS ? Blocks.BIRCH_WALL_SIGN
                : planks == Blocks.JUNGLE_PLANKS ? Blocks.JUNGLE_WALL_SIGN : planks == Blocks.ACACIA_PLANKS ? Blocks.ACACIA_WALL_SIGN : planks == Blocks.MANGROVE_PLANKS ? Blocks.MANGROVE_WALL_SIGN
                : planks == Blocks.BAMBOO_PLANKS ? Blocks.BAMBOO_WALL_SIGN : Blocks.OAK_WALL_SIGN;
    }

    // ------------------------------------------------------------------ roofs
    /**
     * Gable roof over [x1..x2] x [z1..z2] starting at layer y0, one block overhang on every side.
     * ridgeAlongX: ridge runs along local x (slopes face front/back). Returns the top layer used.
     */
    public int gable(int x1, int z1, int x2, int z2, int y0, boolean ridgeAlongX, Style.Variant v, int overhang) {
        int a1 = ridgeAlongX ? z1 : x1, a2 = ridgeAlongX ? z2 : x2, b1 = ridgeAlongX ? x1 : z1, b2 = ridgeAlongX ? x2 : z2;
        int lo = a1 - overhang, hi = a2 + overhang;
        int k = 0;
        while (lo + k < hi - k) {
            int y = y0 + k, ap = lo + k, aq = hi - k;
            for (int b = b1 - overhang; b <= b2 + overhang; b++) {
                put(ridgeAlongX, b, ap, y, v.roofStair(), ridgeAlongX ? S : E, false);
                put(ridgeAlongX, b, aq, y, v.roofStair(), ridgeAlongX ? N : W, false);
            }
            k++;
        }
        for (int b = b1; b <= b2; b++) { put(ridgeAlongX, b, a1, y0, v.roofFull(), null, false); put(ridgeAlongX, b, a2, y0, v.roofFull(), null, false); }
        int y = y0 + k;
        if (lo + k == hi - k) {
            for (int b = b1 - overhang; b <= b2 + overhang; b++) put(ridgeAlongX, b, lo + k, y, v.roofFull(), null, false);
        } else {
            for (int b = b1 - overhang; b <= b2 + overhang; b++) { putSlab(ridgeAlongX, b, lo + k - 1, y, v.roofSlab()); putSlab(ridgeAlongX, b, hi - k + 1, y, v.roofSlab()); }
        }
        return y;
    }
    private void put(boolean alongX, int b, int a, int y, Block blk, Direction f, boolean topHalf) {
        int x = alongX ? b : a, z = alongX ? a : b;
        if (f == null) set(x, y, z, blk); else stair(x, y, z, blk, f, topHalf);
    }
    private void putSlab(boolean alongX, int b, int a, int y, Block blk) { int x = alongX ? b : a, z = alongX ? a : b; slab(x, y, z, blk, false); }

    /** Fill the triangular gable-end walls under a gable roof (ridge along x: ends at x1 and x2). */
    public void gableEnds(int x1, int z1, int x2, int z2, int y0, boolean ridgeAlongX, Block wall, Block frame, boolean window, Block pane) {
        int a1 = ridgeAlongX ? z1 : x1, a2 = ridgeAlongX ? z2 : x2, b1 = ridgeAlongX ? x1 : z1, b2 = ridgeAlongX ? x2 : z2;
        int k = 0;
        while (a1 + k <= a2 - k) {
            int y = y0 + k;
            for (int a = a1 + k; a <= a2 - k; a++) for (int b : new int[]{b1, b2}) {
                Block use = (a == a1 + k || a == a2 - k) ? frame : wall;
                if (window && a == (a1 + a2) / 2 && k >= 1 && k <= 2 && (a2 - a1) >= 6) use = pane;
                int x = ridgeAlongX ? b : a, z = ridgeAlongX ? a : b;
                set(x, y, z, use);
            }
            k++;
        }
    }

    /** Hip roof (pyramid) over the rectangle with 1 overhang. */
    public int hip(int x1, int z1, int x2, int z2, int y0, Block stair, Block slab, Block full) {
        int xa = x1 - 1, xb = x2 + 1, za = z1 - 1, zb = z2 + 1, k = 0, y = y0;
        while (xa + k <= xb - k && za + k <= zb - k) {
            int ax = xa + k, bx = xb - k, az = za + k, bz = zb - k;
            for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
                boolean edge = x == ax || x == bx || z == az || z == bz;
                if (!edge) { set(x, y, z, full); continue; }
                if (ax == bx || az == bz) { set(x, y, z, full); continue; }
                Direction f = z == az ? S : z == bz ? N : x == ax ? E : W;
                stair(x, y, z, stair, f, false);
            }
            k++; y++;
        }
        return y - 1;
    }
}
