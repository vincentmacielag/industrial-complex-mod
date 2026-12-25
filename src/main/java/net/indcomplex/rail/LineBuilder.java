/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashSet;
import java.util.Set;

/** Builds the permanent way along a Track in chunk-gated windows: ballast bed, embankment/cutting, viaduct, tunnel, level crossings. */
final class LineBuilder {
    static final int WIN = 8, CAP = 22;
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    final ServerLevel lv; final Track t; final RailNet.Line line; final int[] gt;
    final Set<Long> done = new HashSet<>();
    int next = 0;
    private final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
    int blocks;
    static final BlockState BRICK = Blocks.STONE_BRICKS.defaultBlockState();

    LineBuilder(ServerLevel lv, Track t, RailNet.Line line, int[] gt, int from) { this.lv = lv; this.t = t; this.line = line; this.gt = gt; this.next = from;
        for (RailNet.Station s : RailNet.get(lv.getServer().overworld()).stations.values()) if (s.hub || s.id == line.stA || s.id == line.stB) pads.add(new StationBuilder(lv, s, s.y).box);
    }
    /** station pads: finished before the line comes, the line builder only lays the track itself there */
    private final java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> pads = new java.util.ArrayList<>();
    private boolean onPad(int x, int z) { for (var b : pads) if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ()) return true; return false; }
    /** real ground: trees and plants do not count */
    private int soil(int X, int Z, int gy) {
        for (int k = 0; k < 40 && gy > lv.getMinBuildHeight(); k++, gy--) { BlockState s = get(X, gy, Z); if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.canBeReplaced()) break; }
        return gy;
    }

    boolean finished() { return next >= t.n; }

    /** Build the next window if its chunks are loaded; returns number of blocks set (0 = waiting). */
    int step() {
        if (finished()) return 0;
        int a = next, b = Math.min(t.n, a + WIN);
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = x0, z1 = x1;
        for (int i = a; i < b; i++) { x0 = Math.min(x0, (int) t.x[i]); x1 = Math.max(x1, (int) t.x[i]); z0 = Math.min(z0, (int) t.z[i]); z1 = Math.max(z1, (int) t.z[i]); }
        // prefetch the window after this one too
        int nb = Math.min(t.n - 1, b + WIN);
        int px0 = Math.min(x0, (int) t.x[nb]) - CAP - 2, px1 = Math.max(x1, (int) t.x[nb]) + CAP + 2, pz0 = Math.min(z0, (int) t.z[nb]) - CAP - 2, pz1 = Math.max(z1, (int) t.z[nb]) + CAP + 2;
        ChunkGate.ready(lv, px0, pz0, px1, pz1);
        if (!ChunkGate.ready(lv, x0 - CAP - 2, z0 - CAP - 2, x1 + CAP + 2, z1 + CAP + 2)) return 0;
        blocks = 0;
        for (int i = a; i < b; i++) sample(i);
        next = b;
        line.builtTo = next;
        return blocks;
    }

    private void set(int x, int y, int z, BlockState s) {
        if (y < lv.getMinBuildHeight() || y >= lv.getMaxBuildHeight()) return;
        mp.set(x, y, z);
        if (lv.getBlockState(mp) == s) return;
        lv.setBlock(mp, s, FLAGS); blocks++;
    }
    private BlockState get(int x, int y, int z) { return lv.getBlockState(mp.set(x, y, z)); }
    private void air(int x, int y, int z) { if (!get(x, y, z).isAir()) set(x, y, z, Blocks.AIR.defaultBlockState()); }

    private static boolean road(BlockState s) {
        return s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.COBBLESTONE_SLAB) || s.is(Blocks.STONE_BRICK_SLAB);
    }

    private void sample(int i) {
        double x = t.x[i], z = t.z[i];
        int ia = Math.max(0, i - 1), ib = Math.min(t.n - 1, i + 1);
        double dx = t.x[ib] - t.x[ia], dz = t.z[ib] - t.z[ia], l = Math.hypot(dx, dz);
        if (l < 1e-6) return;
        double nx = -dz / l, nz = dx / l;
        double p = t.y[i];
        int ty = t.type[i];
        boolean tunnel = ty == 2, viaduct = ty == 1;
        // portal rings: wider shell on the first/last tunnel sample
        boolean portal = tunnel && (i == 0 || t.type[Math.max(0, i - 1)] != 2 || i + 1 >= t.n || t.type[Math.min(t.n - 1, i + 1)] != 2);
        double cap = tunnel ? (portal ? 7 : 5.2) : CAP;
        int ytopCenter = ballastTop(p - 0.2)[0];
        // level-crossing detection on the existing surface at the centre
        boolean crossing = false;
        if (!tunnel && !viaduct) {
            int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
            int g = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, cx, cz) - 1;
            if (road(get(cx, g, cz)) && Math.abs(g + 1 - (p - 0.2)) <= 1.3) {
                crossing = true;
                if (line.crossings.isEmpty() || i - line.crossings.get(line.crossings.size() - 1)[0] > 6) {
                    line.crossings.add(new int[]{i, cx, (int) Math.floor(p), cz});
                    placeSignals(x, p, z, nx, nz);
                }
            }
        }
        boolean[] stop = {false, false};
        for (double o = 0; o <= cap; o += 0.5) {
            for (int side = 0; side < 2; side++) {
                if (o == 0 && side == 1) continue;
                if (stop[side] && o > 3.6) continue;
                double lat = side == 0 ? o : -o;
                int X = (int) Math.floor(x + nx * lat), Z = (int) Math.floor(z + nz * lat);
                long key = ((long) X << 32) ^ (Z & 0xffffffffL);
                if (!done.add(key)) continue;
                boolean touched = column(X, Z, o, p, tunnel, viaduct, crossing, portal, i);
                if (!touched && o > 3.6) stop[side] = true;
            }
        }
        if (viaduct && i % 18 == 9) pier(x, z, nx, nz, p);
    }

    /** {y of the top block, layers 1..8} for a bed surface height */
    static int[] ballastTop(double surface) {
        int eighths = (int) Math.round(surface * 8);
        int ytop = Math.floorDiv(eighths - 1, 8);
        return new int[]{ytop, eighths - ytop * 8};
    }

    private BlockState ballast(int layers) { return RailBlocks.BALLAST.get().defaultBlockState().setValue(RailBlocks.BallastBlock.LAYERS, Math.max(1, Math.min(8, layers))); }

    /** returns true if the column was modified */
    private boolean column(int X, int Z, double o, double p, boolean tunnel, boolean viaduct, boolean crossing, boolean portal, int idx) {
        int gy = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, X, Z) - 1;   // top solid block (seabed under water)
        double surf = o <= 2.1 ? p - 0.2 : o <= 3.1 ? p - 0.45 : p - 0.45 - (o - 3.1) / 1.5;
        if (tunnel) return tunnelColumn(X, Z, o, p, gy, portal, idx);
        if (o > 3.1) {
            // embankment: slopes down from the track to lower ground; cutting: slopes UP from the track to higher ground; in between the land stays as it is
            if (viaduct || onPad(X, Z)) return false;
            int tree = gy; gy = soil(X, Z, gy);
            int fill = (int) Math.floor(surf), cut = (int) Math.floor(p - 0.45 + (o - 3.1) / 1.5);
            if (fill > gy) {
                if (fill > gy + 40) return false;
                for (int y = gy + 1; y < fill; y++) set(X, y, Z, Blocks.DIRT.defaultBlockState());
                set(X, fill, Z, gy + 1 < lv.getSeaLevel() && fill < ChunkGate.sea(lv) ? Blocks.DIRT.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());
                clearAbove(X, Z, fill + 1, Math.max(5, Math.min(30, tree - fill)));
                return true;
            } else if (gy > cut) {
                if (gy - cut > 28) return false;
                for (int y = Math.max(gy, tree); y > cut; y--) air(X, y, Z);
                set(X, cut, Z, Blocks.GRASS_BLOCK.defaultBlockState());
                clearAbove(X, Z, gy + 1, 7);
                return true;
            }
            if (o < 6) { if (tree > gy) for (int y = tree; y > gy; y--) air(X, y, Z); return true; }
            return false;
        }
        int[] bt = ballastTop(surf);
        int ytop = bt[0], layers = bt[1];
        if (viaduct) {
            set(X, ytop - 1, Z, BRICK);
            set(X, ytop, Z, ballast(layers));
            if (o > 2.4) set(X, ytop + 1, Z, Blocks.STONE_BRICK_WALL.defaultBlockState());
            else if (o <= 2.4) air(X, ytop + 1, Z);
            for (int y = ytop + 2; y <= ytop + 8; y++) air(X, y, Z);
            if (o > 2.4 && o <= 3.1) { set(X, ytop + 1, Z, Blocks.STONE_BRICK_WALL.defaultBlockState()); }
            return true;
        }
        // ground bed
        if (gy >= ytop) { for (int y = gy; y > ytop; y--) air(X, y, Z); }
        else {
            for (int y = gy + 1; y < ytop; y++) set(X, y, Z, Blocks.COARSE_DIRT.defaultBlockState());
            if (ytop > gy + 1) set(X, ytop - 1, Z, ballast(8));
        }
        if (o <= 3.1 && (crossing || road(get(X, gy, Z)) && Math.abs(gy + 1 - (p - 0.2)) <= 1.3)) {       // n_visual: a deck flush with the road over the whole bed (it used to be covered by ballast: a step in the road)
            set(X, ytop, Z, layers > 4 ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : Blocks.DARK_OAK_SLAB.defaultBlockState());
            set(X, ytop - 1, Z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
        }
        else set(X, ytop, Z, ballast(layers));
        clearAbove(X, Z, ytop + 1, o <= 3.1 ? 8 : 5);
        return true;
    }

    private void clearAbove(int X, int Z, int y0, int h) {
        for (int y = y0; y < y0 + h; y++) air(X, y, Z);
    }

    private boolean tunnelColumn(int X, int Z, double o, double p, int gy, boolean portal, int idx) {
        int[] bt = ballastTop(p - 0.2);
        int ytop = bt[0];
        double ra = portal ? 5.6 : 4.6;
        // floor / bed
        if (o <= 3.0) { set(X, ytop, Z, ballast(bt[1])); set(X, ytop - 1, Z, BRICK); }
        else if (o <= ra) { set(X, ytop, Z, BRICK); set(X, ytop - 1, Z, BRICK); }
        double cy = ytop + 3.5;
        boolean touched = false;
        int yMax = ytop + (portal ? 11 : 9);
        for (int y = ytop + 1; y <= yMax; y++) {
            double dy = y + 0.5 - cy;
            boolean interior;
            if (o <= 3.0) interior = dy <= 0 || Math.hypot(o, dy) <= 3.5;
            else interior = false;
            boolean shell;
            if (interior) shell = false;
            else if (dy <= 0) shell = o <= ra;
            else shell = Math.hypot(o, dy) <= ra;
            if (interior) { air(X, y, Z); touched = true; }
            else if (shell) { set(X, y, Z, BRICK); touched = true; }
        }
        if (o < 0.6 && idx % 8 == 0) set(X, ytop + 7, Z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        return touched || o <= ra;
    }

    private void pier(double x, double z, double nx, double nz, double p) {
        int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
        int ytop = ballastTop(p - 0.2)[0];
        // pier: 3 across the track x 2 along it, to the ground; capital + footing
        double fx = -nz, fz = nx;   // along-track
        int g0 = Integer.MAX_VALUE;
        for (int a = -1; a <= 1; a++) for (int b = 0; b <= 1; b++) {
            int X = (int) Math.floor(x + nx * a * 1.0 + fx * b), Z = (int) Math.floor(z + nz * a * 1.0 + fz * b);
            int gy = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, X, Z) - 1;
            g0 = Math.min(g0, gy);
            for (int y = gy + 1; y < ytop - 1; y++) set(X, y, Z, y >= ytop - 3 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState());
            set(X, ytop - 2, Z, Blocks.STONE_BRICK_STAIRS.defaultBlockState());
        }
    }

    private void placeSignals(double x, double p, double z, double nx, double nz) {
        for (int side = -1; side <= 1; side += 2) {
            int X = (int) Math.floor(x + nx * 3.9 * side), Z = (int) Math.floor(z + nz * 3.9 * side);
            int g = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, X, Z);
            Direction face = Math.abs(nx) > Math.abs(nz) ? (nx * side > 0 ? Direction.WEST : Direction.EAST) : (nz * side > 0 ? Direction.NORTH : Direction.SOUTH);
            set(X, g, Z, RailBlocks.SIGNAL.get().defaultBlockState().setValue(RailBlocks.SignalBlock.FACING, face));
        }
    }
}
