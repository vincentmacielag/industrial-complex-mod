/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.estate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.indcomplex.landsale.Area;

public final class BuildPlan {
    private BuildPlan() {}
    /** road width, apron depth between a building and its road */
    public static final int ROAD = 6, APRON = Fit.FRONT - ROAD;

    public record Spot(Area lot, Area building, int rot) {}

    /** The building of size w x d (front south) inside a lot from Fit.spot: rot 0 = front south, rot 3 = front east. */
    public static Spot spot(Area lot, int w, int d) {
        boolean turned = lot.width() != w + 2 * Fit.SIDE || lot.depth() != d + Fit.FRONT + Fit.BACK;
        int x = lot.x0() + (turned ? Fit.BACK : Fit.SIDE), z = lot.z0() + (turned ? Fit.SIDE : Fit.BACK);
        return new Spot(lot, new Area(x, z, x + (turned ? d : w) - 1, z + (turned ? w : d) - 1), turned ? 3 : 0);
    }

    /** The road along the front edge of a lot (rot: 0 south, 1 west, 2 north, 3 east). */
    public static Area strip(Area lot, int rot) {
        return switch (rot & 3) {
            case 1 -> new Area(lot.x0(), lot.z0(), lot.x0() + ROAD - 1, lot.z1());
            case 2 -> new Area(lot.x0(), lot.z0(), lot.x1(), lot.z0() + ROAD - 1);
            case 3 -> new Area(lot.x1() - ROAD + 1, lot.z0(), lot.x1(), lot.z1());
            default -> new Area(lot.x0(), lot.z1() - ROAD + 1, lot.x1(), lot.z1());
        };
    }

    /** The paving between the building front and the road, as wide as the building, so trucks reach every door. */
    public static Area apron(Area b, int rot) {
        return switch (rot & 3) {
            case 1 -> new Area(b.x0() - APRON, b.z0(), b.x0() - 1, b.z1());
            case 2 -> new Area(b.x0(), b.z0() - APRON, b.x1(), b.z0() - 1);
            case 3 -> new Area(b.x1() + 1, b.z0(), b.x1() + APRON, b.z1());
            default -> new Area(b.x0(), b.z1() + 1, b.x1(), b.z1() + APRON);
        };
    }

    public static boolean inside(List<Area> land, Area a) {
        long have = 0;
        for (Area l : land) {
            long w = Math.min(l.x1(), a.x1()) - Math.max(l.x0(), a.x0()) + 1, d = Math.min(l.z1(), a.z1()) - Math.max(l.z0(), a.z0()) + 1;
            if (w > 0 && d > 0) have += w * d;
        }
        return have == (long) a.width() * a.depth();
    }

    private static boolean hits(List<Area> list, Area a) {
        for (Area o : list) if (o.intersects(a)) return true;
        return false;
    }

    private static Area square(int x, int z) { return new Area(x - ROAD / 2, z - ROAD / 2, x + ROAD / 2 - 1, z + ROAD / 2 - 1); }

    /**
     * The shortest road (as rectangles) from strip `from` to any of `roads`, on the land and round every building in `solid`.
     * Empty list = they already touch. null = no way through.
     */
    public static List<Area> join(List<Area> land, List<Area> solid, Area from, List<Area> roads) {
        for (Area r : roads) if (r.grow(1).intersects(from)) return List.of();
        final int step = 2;
        Map<Long, Long> came = new HashMap<>();
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        boolean alongX = from.width() >= from.depth();
        for (int k = ROAD / 2; k <= (alongX ? from.width() : from.depth()) - ROAD / 2; k += step) {
            int x = alongX ? from.x0() + k : from.x0() + ROAD / 2, z = alongX ? from.z0() + ROAD / 2 : from.z0() + k;
            came.put(key(x, z), key(x, z));
            todo.add(new int[]{x, z});
        }
        while (!todo.isEmpty()) {
            int[] c = todo.poll();
            if (hits(roads, square(c[0], c[1]))) return path(came, c);
            for (int[] d : new int[][]{{step, 0}, {-step, 0}, {0, step}, {0, -step}}) {
                int x = c[0] + d[0], z = c[1] + d[1];
                Area sq = square(x, z);
                if (came.containsKey(key(x, z)) || !inside(land, sq) || hits(solid, sq)) continue;
                came.put(key(x, z), key(c[0], c[1]));
                todo.add(new int[]{x, z});
            }
        }
        return null;
    }

    private static long key(int x, int z) { return (long) x << 32 | (z & 0xffffffffL); }

    private static List<Area> path(Map<Long, Long> came, int[] end) {
        List<int[]> pts = new ArrayList<>();
        long k = key(end[0], end[1]);
        while (true) {
            pts.add(new int[]{(int) (k >> 32), (int) k});
            long p = came.get(k);
            if (p == k) break;
            k = p;
        }
        List<Area> out = new ArrayList<>();
        int i = 0;
        while (i < pts.size() - 1) {
            int[] a = pts.get(i);
            boolean alongX = pts.get(i + 1)[1] == a[1];
            int j = i + 1;
            while (j + 1 < pts.size() && (alongX ? pts.get(j + 1)[1] == a[1] : pts.get(j + 1)[0] == a[0])) j++;
            Area p = square(a[0], a[1]), q = square(pts.get(j)[0], pts.get(j)[1]);
            out.add(new Area(Math.min(p.x0(), q.x0()), Math.min(p.z0(), q.z0()), Math.max(p.x1(), q.x1()), Math.max(p.z1(), q.z1())));
            i = j;
        }
        if (out.isEmpty()) out.add(square(end[0], end[1]));
        return out;
    }

    /** The smallest rectangle round all of them. */
    public static Area bounds(Area first, List<Area> more) {
        int x0 = first.x0(), z0 = first.z0(), x1 = first.x1(), z1 = first.z1();
        for (Area a : more) { x0 = Math.min(x0, a.x0()); z0 = Math.min(z0, a.z0()); x1 = Math.max(x1, a.x1()); z1 = Math.max(z1, a.z1()); }
        return new Area(x0, z0, x1, z1);
    }
}
