/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.freight;

import net.indcomplex.law.Law;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Where the show truck may drive and its driver may walk: loaded and ticking ground, open sky, nobody else's claim, steps of one block.
 * Only reads the world. Answers are cached for one search; the flood runs in slices until a deadline.
 */
final class Path {
    static final int RANGE = 48, CAP = 6000;

    /** a column nobody may enter: another player's claim, a parked vehicle, the truck's own body */
    interface Closed { boolean at(int x, int z); }

    static final class Node {
        final int x, y, z; final double cost; final Node from;
        Node(int x, int y, int z, double cost, Node from) { this.x = x; this.y = y; this.z = z; this.cost = cost; this.from = from; }
    }

    final ServerLevel lv;
    private final Closed closed;
    final Set<Long> parked = new HashSet<>();
    private final Map<Long, Boolean> cache = new HashMap<>();

    Path(ServerLevel lv, Closed closed) { this.lv = lv; this.closed = closed; }

    static long column(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }

    private boolean shut(int x, int z) { return parked.contains(column(x, z)) || closed.at(x, z); }

    private boolean loaded(BlockPos p) { return !lv.isOutsideBuildHeight(p) && lv.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null; }

    /** top of the collision box inside the block (0 = nothing to stand on or bump into) */
    private double top(BlockPos p) {
        VoxelShape s = lv.getBlockState(p).getCollisionShape(lv, p);
        return s.isEmpty() ? 0 : s.max(net.minecraft.core.Direction.Axis.Y);
    }

    private boolean dry(BlockPos p) { return lv.getFluidState(p).isEmpty(); }

    /** one column of the truck's footprint standing at height h; the middle one carries the truck, the ones beside it may be one step higher */
    private boolean column(int x, int h, int z, boolean middle) {
        BlockPos p = new BlockPos(x, h, z);
        if (!loaded(p) || shut(x, z)) return false;
        double at = top(p);
        if (!dry(p) || !dry(p.below())) return false;
        if (top(p.above()) > 0 || top(p.above(2)) > 0) return false;
        int sky = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (middle) {
            if (at > 0.2 || top(p.below()) <= 0) return false;
            return sky <= (at > 0 ? h + 1 : h);
        }
        if (at > 1.0 || (at > 0.2 && lv.getBlockEntity(p) != null)) return false;   // fences, walls, somebody's chest
        if (at <= 0 && top(p.below()) <= 0 && top(p.below(2)) <= 0) return false;    // a drop
        return sky <= h + 1;
    }

    /** can the truck stand with its middle over (x, z) at height h? */
    boolean ok(int x, int h, int z) {
        Long k = BlockPos.asLong(x, h, z);
        Boolean b = cache.get(k);
        if (b != null) return b;
        boolean r = loaded(new BlockPos(x, h, z)) && lv.isPositionEntityTicking(new BlockPos(x, h, z));
        for (int dx = -1; r && dx <= 1; dx++) for (int dz = -1; r && dz <= 1; dz++) r = column(x + dx, h, z + dz, dx == 0 && dz == 0);
        cache.put(k, r);
        return r;
    }

    /** the height the truck takes over (x, z) coming from height y: level, one up or one down; MIN_VALUE when it cannot */
    int stand(int x, int y, int z) {
        for (int dy : new int[]{0, 1, -1}) if (ok(x, y + dy, z)) return y + dy;
        return Integer.MIN_VALUE;
    }

    /** a parking place: flat and clear 5 by 5, so the truck fits whichever way it points */
    boolean parking(int x, int h, int z) {
        if (!ok(x, h, z)) return false;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (!column(x + dx, h, z + dz, true)) return false;
        return true;
    }

    /**
     * The truck is longer than the 3 by 3 that ok() looks at: are its nose and tail free with the middle at p, pointing along (hx, hz)?
     * The same side-column rule as beside the truck: no walls, nobody's claim, no parked vehicle, no drop.
     */
    boolean ends(Vec3 p, double hx, double hz) {
        int h = net.minecraft.util.Mth.floor(p.y + 0.75);
        for (double d : new double[]{-2.7, -2.0, 2.0, 2.7}) for (double w : new double[]{-0.8, 0, 0.8}) {
            int x = net.minecraft.util.Mth.floor(p.x + hx * d - hz * w), z = net.minecraft.util.Mth.floor(p.z + hz * d + hx * w);
            if (!column(x, h, z, false)) return false;
        }
        return true;
    }

    /** a place for the driver's feet: one block wide, two high, outdoors */
    boolean walkable(int x, int h, int z) {
        BlockPos p = new BlockPos(x, h, z);
        if (!loaded(p) || shut(x, z) || !dry(p)) return false;
        return top(p) <= 0.2 && top(p.above()) <= 0 && top(p.below()) > 0 && lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) <= h + 1;
    }

    /** where the feet (or wheels) are over a cell that passed */
    Vec3 floor(int x, int h, int z) {
        double at = top(new BlockPos(x, h, z));
        double y = at > 0 ? h + at : h - 1 + top(new BlockPos(x, h - 1, z));
        return new Vec3(x + 0.5, y, z + 0.5);
    }

    boolean road(int x, int h, int z) {
        BlockState s = lv.getBlockState(new BlockPos(x, h - 1, z));
        return Law.isRoad(s);
    }

    // ------------------------------------------------------------------ the flood from the parking place outward
    final class Flood {
        final Node root;
        final List<Node> nodes = new ArrayList<>();
        private final PriorityQueue<Node> open = new PriorityQueue<>(java.util.Comparator.comparingDouble(n -> n.cost));
        private final Map<Long, Double> best = new HashMap<>();
        private final Set<Long> closedCols = new HashSet<>();

        Flood(int x, int h, int z) { root = new Node(x, h, z, 0, null); open.add(root); best.put(column(x, z), 0.0); }

        /** @return true when finished */
        boolean step(long deadline) {
            int n = 0;
            while (!open.isEmpty() && nodes.size() < CAP) {
                if (n++ > 0 && System.nanoTime() > deadline) return false;
                Node at = open.poll();
                if (!closedCols.add(column(at.x, at.z))) continue;
                nodes.add(at);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int x = at.x + dx, z = at.z + dz;
                    if (Math.abs(x - root.x) > RANGE || Math.abs(z - root.z) > RANGE) continue;
                    long key = column(x, z);
                    double step = dx != 0 && dz != 0 ? 1.41 : 1;
                    if (closedCols.contains(key) || best.getOrDefault(key, Double.MAX_VALUE) <= at.cost + step) continue;
                    int y = stand(x, at.y, z);
                    if (y == Integer.MIN_VALUE) continue;
                    if (dx != 0 && dz != 0 && (stand(x, at.y, at.z) == Integer.MIN_VALUE || stand(at.x, at.y, z) == Integer.MIN_VALUE)) continue;   // no corner cutting
                    double cost = at.cost + step * (road(x, y, z) ? 1 : 3);
                    if (cost >= best.getOrDefault(key, Double.MAX_VALUE)) continue;
                    best.put(key, cost);
                    open.add(new Node(x, y, z, cost, at));
                }
            }
            return true;
        }

        /** the way from n to the parking place, n first */
        List<Vec3> way(Node n) {
            List<Vec3> out = new ArrayList<>();
            for (; n != null; n = n.from) out.add(floor(n.x, n.y, n.z));
            return out;
        }
    }

    // ------------------------------------------------------------------ the driver's short walk
    /** from the truck's tail to beside the crate; if the crate cannot be reached (indoors), to the nearest outdoor cell toward it */
    List<Vec3> walk(BlockPos from, BlockPos crate) {
        Map<Long, Node> seen = new HashMap<>();
        java.util.ArrayDeque<Node> q = new java.util.ArrayDeque<>();
        Node start = new Node(from.getX(), from.getY(), from.getZ(), 0, null), best = start;
        double bestLeft = Double.MAX_VALUE;
        q.add(start); seen.put(column(start.x, start.z), start);
        while (!q.isEmpty() && seen.size() < 800) {
            Node at = q.poll();
            double left = Math.hypot(at.x - crate.getX(), at.z - crate.getZ()) + Math.abs(at.y - crate.getY()) * 0.5;
            if (left < bestLeft && !(at.x == crate.getX() && at.z == crate.getZ())) { bestLeft = left; best = at; }
            if (left <= 1.5 && left >= 0.9) break;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = at.x + d[0], z = at.z + d[1];
                if (Math.abs(x - from.getX()) > 24 || Math.abs(z - from.getZ()) > 24 || seen.containsKey(column(x, z))) continue;
                for (int dy : new int[]{0, 1, -1}) if (walkable(x, at.y + dy, z)) {
                    Node n = new Node(x, at.y + dy, z, at.cost + 1, at);
                    seen.put(column(x, z), n); q.add(n); break;
                }
            }
        }
        List<Vec3> out = new ArrayList<>();
        for (Node n = best; n != null; n = n.from) out.add(floor(n.x, n.y, n.z));
        Collections.reverse(out);
        return out;
    }
}
