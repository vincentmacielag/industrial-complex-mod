/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.show;

import net.indcomplex.traffic.RoadNet;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class TruckPath {
    private TruckPath() {}
    /** How far along the road a truck appears and disappears, and how far from a stop a road may be. */
    public static final double RUN = 32, NEAR = 96;
    private static final double MIN = 8, STEP = 6;

    /**
     * in ends where the truck stands, out starts there. rev = from this point of "in" on it drives backwards (-1 = never);
     * outBack = it leaves the way it came, backwards.
     */
    public record Path(List<BlockPos> in, List<BlockPos> out, int rev, boolean outBack) {}

    /** null = no road near enough. bay = the Loading Bay block to back up to, null elsewhere (the truck stops on the road). */
    public static Path build(RoadNet net, double x, double z, BlockPos bay, double length) {
        RoadNet.Hit hit = net.nearest(x, z, NEAR);
        if (hit == null) return null;
        RoadNet.Road road = net.roads.get(hit.road());
        double d = hit.d();
        // it comes from the side of the road that is long enough, or the longer one
        int s = d >= RUN || d >= road.len - d ? 1 : -1;
        double behind = s > 0 ? d : road.len - d, ahead = road.len - behind;
        double back = Math.min(RUN, behind), on = Math.min(RUN, ahead);
        if (back < MIN) return null;
        BlockPos corner = point(road, d);
        double[] stop = null;
        if (bay != null) {
            double dx = corner.getX() - bay.getX(), dz = corner.getZ() - bay.getZ(), far = Math.hypot(dx, dz), gap = 3 + length / 2;
            if (far >= gap + length / 2 + 3) stop = new double[]{bay.getX() + dx / far * gap, bay.getZ() + dz / far * gap};
        }
        boolean through = on >= MIN;
        List<BlockPos> in = run(road, d - s * back, d), out;
        if (stop == null) {
            out = through ? run(road, d, d + s * on) : reversed(in);
            return new Path(in, out, -1, !through);
        }
        BlockPos end = BlockPos.containing(stop[0], bay.getY(), stop[1]);
        double ex = end.getX() - corner.getX(), ez = end.getZ() - corner.getZ(), el = Math.max(0.001, Math.hypot(ex, ez)), k = Math.min(1, 6 / el);
        BlockPos entry = BlockPos.containing(corner.getX() + 0.5 + ex * k, corner.getY() + (end.getY() - corner.getY()) * k, corner.getZ() + 0.5 + ez * k);
        if (!through) {   // the road ends here: it drives in forwards and backs out the same way
            add(in, entry);
            add(in, end);
            return new Path(in, reversed(in), -1, true);
        }
        // it drives a little past the turn, backs up to the bay, and later drives out forwards
        double turn = Math.min(10, on);
        in = run(road, d - s * back, d + s * turn);
        int rev = in.size() - 1;
        BlockPos past = in.get(rev);
        for (BlockPos p : curve(past, corner, entry)) add(in, p);
        add(in, end);
        out = new ArrayList<>();
        out.add(end);
        add(out, entry);
        for (BlockPos p : curve(entry, corner, past)) add(out, p);
        if (on > turn) for (BlockPos p : run(road, d + s * turn, d + s * on)) add(out, p);
        return new Path(in, out, rev, false);
    }

    private static BlockPos point(RoadNet.Road road, double d) {
        double[] p = new double[3];
        road.at(d, p);
        return BlockPos.containing(p[0], Math.round(p[1]), p[2]);
    }

    private static void add(List<BlockPos> l, BlockPos p) {
        if (l.isEmpty() || !l.get(l.size() - 1).equals(p)) l.add(p);
    }

    private static List<BlockPos> run(RoadNet.Road road, double from, double to) {
        List<BlockPos> l = new ArrayList<>();
        int n = Math.max(1, (int) Math.ceil(Math.abs(to - from) / STEP));
        for (int i = 0; i <= n; i++) add(l, point(road, from + (to - from) * i / n));
        return l;
    }

    /** A rounded corner from a over (near) c to b. */
    private static List<BlockPos> curve(BlockPos a, BlockPos c, BlockPos b) {
        List<BlockPos> l = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            double t = i / 4.0, u = 1 - t;
            l.add(BlockPos.containing(0.5 + u * u * a.getX() + 2 * u * t * c.getX() + t * t * b.getX(),
                    Math.round(u * u * a.getY() + 2 * u * t * c.getY() + t * t * b.getY()),
                    0.5 + u * u * a.getZ() + 2 * u * t * c.getZ() + t * t * b.getZ()));
        }
        return l;
    }

    private static List<BlockPos> reversed(List<BlockPos> l) {
        List<BlockPos> r = new ArrayList<>(l);
        Collections.reverse(r);
        return r;
    }
}
