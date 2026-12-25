/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.arch;

import net.indcomplex.world.Arch;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Local block buffer in a canonical frame: front faces SOUTH, u = +x (EAST), v = depth going inward (NORTH), y = up (offset YO so y may go to -YO). Flushed rotated into the world. */
public final class Buf {
    static final int YO = 4;
    public final int W, D, H; final BlockState[] a;
    public static final BlockState AIR = Blocks.AIR.defaultBlockState();
    public Buf(int w, int d, int h) { W = w; D = d; H = h + YO; a = new BlockState[W * D * H]; }
    public void set(int u, int v, int y, BlockState s) { y += YO; if (u < 0 || v < 0 || y < 0 || u >= W || v >= D || y >= H || s == null) return; a[(y * D + v) * W + u] = s; }
    public BlockState get(int u, int v, int y) { y += YO; if (u < 0 || v < 0 || y < 0 || u >= W || v >= D || y >= H) return null; return a[(y * D + v) * W + u]; }
    public boolean solid(int u, int v, int y) { BlockState s = get(u, v, y); return s != null && !s.isAir() && s.canOcclude(); }
    public boolean empty(int u, int v, int y) { BlockState s = get(u, v, y); return s == null || s.isAir(); }
    public void fill(int u0, int v0, int y0, int u1, int v1, int y1, BlockState s) { for (int y = y0; y <= y1; y++) for (int v = v0; v <= v1; v++) for (int u = u0; u <= u1; u++) set(u, v, y, s); }

    /** pane / fence / bars connections in canonical directions. */
    public void connect() {
        for (int y = 0; y < H; y++) for (int v = 0; v < D; v++) for (int u = 0; u < W; u++) {
            BlockState s = a[(y * D + v) * W + u]; if (s == null) continue;
            Block b = s.getBlock();
            if (!(b instanceof IronBarsBlock) && !(b instanceof FenceBlock)) continue;
            int yy = y - YO;
            a[(y * D + v) * W + u] = s.setValue(CrossCollisionBlock.NORTH, conn(b, u, v + 1, yy)).setValue(CrossCollisionBlock.SOUTH, conn(b, u, v - 1, yy))
                    .setValue(CrossCollisionBlock.EAST, conn(b, u + 1, v, yy)).setValue(CrossCollisionBlock.WEST, conn(b, u - 1, v, yy));
        }
    }
    private boolean conn(Block self, int u, int v, int y) {
        BlockState n = get(u, v, y); if (n == null || n.isAir()) return false;
        Block nb = n.getBlock();
        if (nb instanceof IronBarsBlock) return true;
        if (nb instanceof FenceBlock || nb instanceof FenceGateBlock) return self instanceof FenceBlock;
        if (nb instanceof StairBlock || nb instanceof SlabBlock || nb instanceof DoorBlock || nb instanceof TrapDoorBlock) return false;
        return n.canOcclude();
    }

    public void flush(Arch.Put p, Direction front, int x, int y, int z) {
        int n = switch (front) { case SOUTH -> 0; case WEST -> 1; case NORTH -> 2; default -> 3; };
        Rotation rot = switch (n) { case 0 -> Rotation.NONE; case 1 -> Rotation.CLOCKWISE_90; case 2 -> Rotation.CLOCKWISE_180; default -> Rotation.COUNTERCLOCKWISE_90; };
        Direction U = Direction.EAST; for (int i = 0; i < n; i++) U = U.getClockWise();
        boolean ns = n % 2 == 0; int ex = ns ? W : D, ez = ns ? D : W;
        int ox = (front.getStepX() > 0 || U.getStepX() < 0) ? x + ex - 1 : x;
        int oz = (front.getStepZ() > 0 || U.getStepZ() < 0) ? z + ez - 1 : z;
        for (int yy = 0; yy < H; yy++) for (int v = 0; v < D; v++) for (int u = 0; u < W; u++) {
            BlockState s = a[(yy * D + v) * W + u]; if (s == null) continue;
            p.set(ox + u * U.getStepX() - v * front.getStepX(), y + yy - YO, oz + u * U.getStepZ() - v * front.getStepZ(), n == 0 ? s : s.rotate(rot));
        }
    }

    // ---------- block lookup by name (one place, falls back to stone bricks) ----------
    public static Block blk(String name) {
        Block b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.withDefaultNamespace(name)).orElse(null);
        if (b == null || b == Blocks.AIR) { System.err.println("[arch] unknown block " + name); return Blocks.STONE_BRICKS; }
        return b;
    }
    public static BlockState bs(String name) { return blk(name).defaultBlockState(); }

    // ---------- state helpers (a material without that property, like terracotta as a stair, stays a plain block instead of failing the house) ----------
    public static BlockState stair(Block b, Direction f, boolean top) { return b.defaultBlockState().trySetValue(StairBlock.FACING, f).trySetValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM); }
    public static BlockState slab(Block b, boolean top) { return b.defaultBlockState().trySetValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM); }
    public static BlockState trap(Block b, Direction f, boolean open, boolean top) { return b.defaultBlockState().trySetValue(TrapDoorBlock.FACING, f).trySetValue(TrapDoorBlock.OPEN, open).trySetValue(TrapDoorBlock.HALF, top ? Half.TOP : Half.BOTTOM); }
    public static BlockState log(Block b, Direction.Axis ax) { return b.defaultBlockState().trySetValue(RotatedPillarBlock.AXIS, ax); }
    public static BlockState leaves(Block b) { return b.defaultBlockState().trySetValue(LeavesBlock.PERSISTENT, true); }
    public static BlockState face(Block b, Direction f) { return b.defaultBlockState().trySetValue(HorizontalDirectionalBlock.FACING, f); }
}
