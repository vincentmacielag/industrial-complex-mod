/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.landsale.Area;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SiteLand {
    private SiteLand() {}
    public static final String LANE = "milsite";
    public static boolean on() { return Lanes.on(LANE); }

    /** c and every plot that touches it, through each other; the oldest first. c alone when it is no deeded land. */
    public static List<Claim> group(ServerLevel lv, Claim c) {
        if (c.kind != Claim.Kind.DEED || c.owner == null) return List.of(c);
        List<Claim> pool = new ArrayList<>(PropertyData.get(lv).deeds);
        pool.removeIf(o -> !net.indcomplex.estate.Estate.sameHolder(c, o));
        for (List<Claim> g : net.indcomplex.war.Facilities.merge(pool)) if (g.contains(c)) return g;
        return List.of(c);
    }

    /** {x0, z0, x1, z1} of every claim, for the plain rules below (the screen uses them too). */
    public static int[][] boxes(List<Claim> land) { return land.stream().map(c -> new int[]{c.x0, c.z0, c.x1, c.z1}).toArray(int[][]::new); }

    /** True when every column of the rectangle is on one of the pieces. */
    public static boolean covers(int[][] land, int x0, int z0, int x1, int z1) {
        long sum = 0, want = (long) (x1 - x0 + 1) * (z1 - z0 + 1);
        for (int[] c : land) sum += shared(c, x0, z0, x1, z1);
        if (sum <= want) return sum == want;
        // pieces that lie over each other: look at each column
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean in = false;
            for (int[] c : land) if (x >= c[0] && x <= c[2] && z >= c[1] && z <= c[3]) { in = true; break; }
            if (!in) return false;
        }
        return true;
    }
    private static long shared(int[] c, int x0, int z0, int x1, int z1) {
        long w = Math.min(c[2], x1) - Math.max(c[0], x0) + 1L, d = Math.min(c[3], z1) - Math.max(c[1], z0) + 1L;
        return w <= 0 || d <= 0 ? 0 : w * d;
    }

    /** Where a layout of w x d goes: the middle of the chosen plot when it is big enough, else across it and the plots touching it. null = no room. */
    public static int[] place(int[] own, int[][] land, int w, int d) {
        int cw = own[2] - own[0] + 1, cd = own[3] - own[1] + 1;
        if (cw >= w && cd >= d) return new int[]{own[0] + (cw - w) / 2, own[1] + (cd - d) / 2};
        if (!on() || land.length < 2) return null;
        List<Integer> xs = new ArrayList<>(), zs = new ArrayList<>();
        xs.add(own[0] + (cw - w) / 2); zs.add(own[1] + (cd - d) / 2);
        for (int[] c : land) { xs.add(c[0]); xs.add(c[2] + 1 - w); zs.add(c[1]); zs.add(c[3] + 1 - d); }
        int[] best = null;
        long most = 0, near = Long.MAX_VALUE;
        for (int x : xs) for (int z : zs) {
            long on = shared(own, x, z, x + w - 1, z + d - 1);
            long far = Math.abs(2L * x + w - own[0] - own[2] - 1) + Math.abs(2L * z + d - own[1] - own[3] - 1);
            if (on < most || on == 0 || on == most && far >= near || !covers(land, x, z, x + w - 1, z + d - 1)) continue;
            best = new int[]{x, z}; most = on; near = far;
        }
        return best;
    }

    /** The other pieces of the group a rectangle stands on, as saved in the order. */
    static int[] others(List<Claim> land, Claim own, int x0, int z0, int x1, int z1) {
        return land.stream().filter(c -> c != own && c.x0 <= x1 && c.x1 >= x0 && c.z0 <= z1 && c.z1 >= z0).mapToInt(c -> c.id).toArray();
    }

    public static String joins(ServerLevel lv, UUID who, String biz, Area a) {
        if (!on()) return "";
        List<Claim> same = new ArrayList<>();
        Claim other = null, corner = null;
        for (Claim c : PropertyData.get(lv).deeds) {
            boolean sameSide = !biz.isEmpty() ? c.company() && biz.equals(c.biz) : who.equals(c.owner) && !c.company();
            if (!(sameSide || who.equals(c.owner) || c.isMember(who)) || !touches(Area.of(c), a)) continue;
            if (!net.indcomplex.estate.Estate.attached(Area.of(c), a)) { if (sameSide) corner = c; continue; }
            if (sameSide) same.add(c); else other = c;
        }
        if (same.isEmpty() && corner != null) return "Touches your land at " + (corner.x0 + corner.x1) / 2 + ", " + (corner.z0 + corner.z1) / 2
                + " only at a corner: guards see both plots, but no building or wall can cross. Pick a square along a side to join them.";
        if (!same.isEmpty()) {
            List<Claim> all = new ArrayList<>();
            for (Claim c : same) for (Claim g : group(lv, c)) if (!all.contains(g)) all.add(g);
            Claim c = same.get(0);
            return "Touches your land at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2 + ": together one site of " + (all.size() + 1) + " plots. Buildings, walls and posts may cross the border.";
        }
        return other == null ? "" : "Touches your land at " + (other.x0 + other.x1) / 2 + ", " + (other.z0 + other.z1) / 2 + ", but that one belongs to "
                + (other.biz.isEmpty() ? "you alone" : other.ownerLabel()) + ". Pay the same way to make them one site.";
    }
    static boolean touches(Area a, Area b) { return a.x0() <= b.x1() + 1 && b.x0() <= a.x1() + 1 && a.z0() <= b.z1() + 1 && b.z0() <= a.z1() + 1; }

    /** A building that stands on two of the group's plots; walls do not count, they are cut without harm. */
    record Tie(ConstructData.Site site, List<Claim> land) {}
    static List<Tie> ties(ServerLevel lv, List<Claim> group) {
        List<Tie> out = new ArrayList<>();
        if (group.size() < 2) return out;
        for (ConstructData.Site s : ConstructData.get(lv).sites.values()) {
            if (s.wall) continue;
            List<Claim> on = group.stream().filter(c -> s.x0b <= c.x1 && s.x1b >= c.x0 && s.z0b <= c.z1 && s.z1b >= c.z0).toList();
            if (on.size() > 1 && stands(lv, s)) out.add(new Tie(s, on));
        }
        return out;
    }
    private static boolean stands(ServerLevel lv, ConstructData.Site s) {
        if (s.pos.isEmpty()) return true;
        for (int cx = s.x0b >> 4; cx <= s.x1b >> 4; cx++) for (int cz = s.z0b >> 4; cz <= s.z1b >> 4; cz++) if (!ChunkGate.hasChunk(lv, cx, cz)) return true;
        int left = 0;
        for (int i = 0; i < s.pos.size(); i++) { BlockPos q = s.pos.get(i); if (lv.getBlockState(q).getBlock() == s.state.get(i).getBlock()) left++; }
        return left * 4 >= s.pos.size();
    }
}
