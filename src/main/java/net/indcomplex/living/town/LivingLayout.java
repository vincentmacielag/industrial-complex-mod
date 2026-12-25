/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.living.town;

import java.util.ArrayList;
import java.util.List;

public final class LivingLayout {
    private LivingLayout() {}

    /** w = along the street, d = away from it, back = back yard. The order matches nothing saved but the names. */
    public enum T {
        COTTAGE(7, 8, 3), HOUSE(9, 10, 4), ROW(15, 10, 3), APART(13, 12, 0), STORE(9, 9, 0), CAFE(11, 9, 0), LAUNDRY(7, 9, 4), PARK(17, 17, 0);
        public final int w, d, back;
        T(int w, int d, int back) { this.w = w; this.d = d; this.back = back; }
    }

    /** x0..z1 the building body, f0..f3 the whole plot with yards (x0, z0, x1, z1, inclusive); rot and origin as Plot reads them. */
    public record Item(T type, int x0, int z0, int x1, int z1, int[] full, int rot, int ox, int oz, boolean cross) {}

    /** Half the length of the streets, and half of the town square the plan stays inside. */
    public static final int STREET = 48, HALF = 52;
    /** Carriageway |v| <= 2, pavement |v| = 3, house fronts at |v| = 7. */
    public static final int ROAD = 2, WALK = 3, FRONT = 7;

    public static List<Item> town(int cx, int cz, boolean market) {
        List<Item> out = new ArrayList<>();
        // quarters: {side of the x street (-1 north, 1 south), side of the z street (1 east, -1 west)}
        T[][] main = market ? new T[][]{{T.LAUNDRY, T.STORE, T.CAFE}, {T.ROW, T.HOUSE}, {T.APART, T.HOUSE, T.COTTAGE}}
                : new T[][]{{T.STORE, T.CAFE, T.COTTAGE}, {T.HOUSE, T.ROW}, {T.APART, T.COTTAGE, T.HOUSE}};
        int turn = Math.floorMod((cx * 73428767 ^ cz * 9122713) >> 7, 8), k = turn & 3;
        T[][] q = {main[0], main[1], main[2], {T.PARK, market ? T.HOUSE : T.COTTAGE}};
        T[] sides = {T.HOUSE, T.COTTAGE, T.HOUSE, T.COTTAGE};
        int[][] at = {{-1, 1}, {-1, -1}, {1, -1}, {1, 1}};
        for (int i = 0; i < 4; i++) {
            int[] a = at[(turn < 4 ? i : 4 - i) + k & 3];
            row(out, cx, cz, a[0], a[1], q[i]);
        }
        for (int i = 0; i < 4; i++) cross(out, cx, cz, at[i][0], at[i][1], sides[i + k & 3]);
        return out;
    }

    /** Buildings facing the east-west street, from the crossing outwards. */
    private static void row(List<Item> out, int cx, int cz, int sz, int sx, T[] types) {
        int u = 8;
        for (T t : types) {
            int near = t == T.PARK ? FRONT - 2 : FRONT, far = near + t.d - 1;
            int x0 = sx > 0 ? cx + u : cx - u - t.w + 1, x1 = x0 + t.w - 1;
            int z0 = sz > 0 ? cz + near : cz - far, z1 = sz > 0 ? cz + far : cz - near;
            int front = t == T.PARK ? 0 : 3, back = t.back + 1;
            int[] full = {x0 - 1, sz > 0 ? z0 - front : z0 - back, x1 + 1, sz > 0 ? z1 + back : z1 + front};
            out.add(new Item(t, x0, z0, x1, z1, full, sz > 0 ? 0 : 2, sz > 0 ? x0 : x1, sz > 0 ? z0 : z1, false));
            u += t.w + 4;
        }
    }

    /** One building further out, facing the north-south street. */
    private static void cross(List<Item> out, int cx, int cz, int sz, int sx, T t) {
        int u = 31, far = FRONT + t.d - 1;
        int z0 = sz > 0 ? cz + u : cz - u - t.w + 1, z1 = z0 + t.w - 1;
        int x0 = sx > 0 ? cx + FRONT : cx - far, x1 = sx > 0 ? cx + far : cx - FRONT;
        int back = t.back + 1;
        int[] full = {sx > 0 ? x0 - 3 : x0 - back, z0 - 1, sx > 0 ? x1 + back : x1 + 3, z1 + 1};
        out.add(new Item(t, x0, z0, x1, z1, full, sx > 0 ? 3 : 1, sx > 0 ? x0 : x1, sx > 0 ? z1 : z0, true));
    }

    public static boolean overlap(int[] a, int[] b) { return a[0] <= b[2] && a[2] >= b[0] && a[1] <= b[3] && a[3] >= b[1]; }

    /** A street's heights from the ground under its middle line: never more than one block up or down in two columns. */
    public static int[] profile(int[] ground, int middle, int h0) {
        int n = ground.length;
        int[] h = new int[n];
        for (int i = -WALK; i <= WALK; i++) h[middle + i] = h0;
        for (int dir : new int[]{-1, 1})
            for (int i = middle + dir * (WALK + 1); i >= 0 && i < n; i += dir) {
                int prev = h[i - dir], g = ground[i] == Integer.MIN_VALUE ? prev : ground[i];
                h[i] = (Math.abs(i - middle) & 1) == 0 ? Math.max(prev - 1, Math.min(prev + 1, g)) : prev;
            }
        return h;
    }
}
