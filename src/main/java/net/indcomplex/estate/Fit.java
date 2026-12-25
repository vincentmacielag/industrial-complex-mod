/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.estate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.indcomplex.landsale.Area;

public final class Fit {
    private Fit() {}
    /** Edge slope and fence; gap at the sides; truck apron, parking and road in front; gap behind; search grid. */
    public static final int EDGE = 8, SIDE = 3, FRONT = 18, BACK = 3, STEP = 4;

    public record Count(int big, int medium, int small) {
        public int total() { return big + medium + small; }
        public String say() {
            if (total() == 0) return "Fits no more facilities.";
            StringBuilder b = new StringBuilder();
            if (big > 0) b.append(big).append(" big, ");
            if (medium > 0) b.append(medium).append(" medium, ");
            if (small > 0) b.append(small).append(" small, ");
            return "Fits about " + total() + (total() == 1 ? " facility: " : " facilities: ") + b.substring(0, b.length() - 2) + (big > 0 && total() > big ? " (order big ones first)." : ".");
        }
    }

    /** The lot (building plus its roads) for a w x d building, first free spot, turned if need be. null = no room. */
    public static Area spot(List<Area> land, List<Area> taken, int w, int d) {
        if (land.isEmpty()) return null;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Area a : land) { x0 = Math.min(x0, a.x0()); z0 = Math.min(z0, a.z0()); x1 = Math.max(x1, a.x1()); z1 = Math.max(z1, a.z1()); }
        int lw = w + 2 * SIDE, ld = d + FRONT + BACK;
        for (int turn = 0; turn < 2; turn++) {
            int a = turn == 0 ? lw : ld, b = turn == 0 ? ld : lw;
            for (int z = z0; z + b - 1 <= z1; z += STEP)
                for (int x = x0; x + a - 1 <= x1; x += STEP) {
                    Area lot = new Area(x, z, x + a - 1, z + b - 1);
                    if (free(taken, lot) && inside(land, lot.grow(EDGE))) return lot;
                }
        }
        return null;
    }

    private static boolean free(List<Area> taken, Area lot) {
        for (Area t : taken) if (t.intersects(lot)) return false;
        return true;
    }

    private static boolean inside(List<Area> land, Area a) {
        long have = 0, need = (long) (a.x1() - a.x0() + 1) * (a.z1() - a.z0() + 1);
        for (Area l : land) {
            long w = Math.min(l.x1(), a.x1()) - Math.max(l.x0(), a.x0()) + 1, d = Math.min(l.z1(), a.z1()) - Math.max(l.z0(), a.z0()) + 1;
            if (w > 0 && d > 0) have += w * d;
        }
        return have == need;
    }

    private static final Map<List<Area>, Count> EMPTY = new HashMap<>();

    /** How many more fit beside taken (the lots of what stands), mixing 1 big, 2 medium, 1 small in turn. */
    public static Count count(List<Area> land, List<Area> taken) {
        if (taken.isEmpty()) {
            Count c = EMPTY.get(land);
            if (c != null) return c;
        }
        Facility.Size[] mix = {Facility.Size.BIG, Facility.Size.MEDIUM, Facility.Size.MEDIUM, Facility.Size.SMALL};
        List<Area> used = new ArrayList<>(taken);
        int[] n = new int[3];
        boolean[] full = new boolean[3];
        for (int i = 0; !(full[0] && full[1] && full[2]); i++) {
            Facility.Size s = mix[i % 4];
            if (full[s.ordinal()]) continue;
            Area lot = spot(land, used, s.w, s.d);
            if (lot == null) full[s.ordinal()] = true;
            else { used.add(lot); n[s.ordinal()]++; }
        }
        Count c = new Count(n[2], n[1], n[0]);
        if (taken.isEmpty()) {
            if (EMPTY.size() > 64) EMPTY.clear();
            EMPTY.put(List.copyOf(land), c);
        }
        return c;
    }

    /** May this one facility still go here? */
    public static boolean fits(List<Area> land, List<Area> taken, Facility f) {
        int[] p = f.footprint();
        return spot(land, taken, p[0], p[1]) != null;
    }
}
