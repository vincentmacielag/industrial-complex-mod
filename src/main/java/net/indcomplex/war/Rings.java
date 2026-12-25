/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

final class Rings implements Facilities.Defences {
    private static final int MARGIN = 8;

    private record Wall(int kind, int tier, boolean gate, Set<Long> columns) {}

    private static int kind(String wall) { return wall.equals("hesco") ? 3 : wall.equals("twall") ? 2 : 1; }

    /** Not on the damage list and, where loaded, still there (an open gate counts as there). */
    private static boolean stands(ServerLevel lv, Set<Long> broken, ConstructData.Site gate, BlockPos q, BlockState want) {
        if (broken.contains(q.asLong())) return false;
        return gate != null && gate.gateOpen.contains(q) || !ChunkGate.has(lv, q) || lv.getBlockState(q).getBlock() == want.getBlock();
    }

    private static Set<Long> solidColumns(Map<Long, Integer> high) {
        Set<Long> columns = new HashSet<>();
        high.forEach((k, v) -> { if (v >= 2) columns.add(k); });
        return columns;
    }

    static long column(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    @Override public Facilities.Defence of(MinecraftServer s, Facilities.Facility f) {
        if (f.land().isEmpty()) return Facilities.Defence.NONE;
        ServerLevel lv = s.overworld();
        Collection<ConstructData.Site> all = ConstructData.get(lv).sites.values();
        int towers = 0;
        List<ConstructData.Site> near = new ArrayList<>();
        for (ConstructData.Site t : all) {
            if (!t.done) continue;
            if (!t.wall) { if (t.what.contains("tower") && f.contains(t.cx, t.cz)) towers++; continue; }
            if (t.x1b >= f.x0() - MARGIN && t.x0b <= f.x1() + MARGIN && t.z1b >= f.z0() - MARGIN && t.z0b <= f.z1() + MARGIN) near.add(t);
        }
        List<net.indcomplex.fort.FortOrders.Finished> fort = net.indcomplex.fort.FortOrders.finished(lv, f.x0() - MARGIN, f.z0() - MARGIN, f.x1() + MARGIN, f.z1() + MARGIN);
        if (near.isEmpty() && fort.isEmpty()) return new Facilities.Defence(0, 0, 0, 0, 0, towers);
        Set<Long> broken = new HashSet<>();
        for (DamageData.Owner o : DamageData.get(s).owners.values()) for (DamageData.Item i : o.items) broken.add(i.pos);
        for (var t : fort) {
            if (t.choice() != net.indcomplex.fort.FortGrid.Choice.WATCHTOWER || !f.contains(t.x(), t.z())) continue;
            long up = t.solid().entrySet().stream().filter(e -> stands(lv, broken, t.gateSite(), e.getKey(), e.getValue())).count();
            if (up * 2 >= t.solid().size() && up > 0) towers++;
        }
        Facilities.Defence none = new Facilities.Defence(0, 0, 0, 0, 0, towers);
        List<Wall> walls = new ArrayList<>();
        for (ConstructData.Site t : near) {
            Map<Long, Integer> high = new HashMap<>();
            for (int n = 0; n < t.pos.size() && n < t.state.size(); n++) {
                BlockPos q = t.pos.get(n);
                BlockState want = t.state.get(n);
                if (want.isAir() || want.is(Blocks.DIRT) || want.is(Blocks.GRASS_BLOCK) || !stands(lv, broken, t, q, want)) continue;
                high.merge(column(q.getX(), q.getZ()), 1, Integer::sum);
            }
            walls.add(new Wall(kind(t.what), Math.max(1, Math.min(3, t.tier + 1)), !t.gate.isEmpty(), solidColumns(high)));
        }
        for (var t : fort) {
            if (!t.ring()) continue;
            Map<Long, Integer> high = new HashMap<>();
            t.solid().forEach((q, want) -> { if (stands(lv, broken, t.gateSite(), q, want)) high.merge(column(q.getX(), q.getZ()), 1, Integer::sum); });
            walls.add(new Wall(kind(t.wall()), Math.max(1, Math.min(3, t.tier() + 1)), t.gate(), solidColumns(high)));
        }
        List<long[]> inside = targets(s, f);
        // strongest first: the ring is as good as the weakest wall it needs to be closed
        int[] ranks = walls.stream().mapToInt(w -> rank(w.kind(), w.tier())).distinct().sorted().toArray();
        for (int k = ranks.length - 1; k >= 0; k--) {
            int least = ranks[k];
            Set<Long> solid = new HashSet<>();
            for (Wall w : walls) if (rank(w.kind(), w.tier()) >= least) solid.addAll(w.columns());
            if (!closed(solid, f.x0() - MARGIN, f.z0() - MARGIN, f.x1() + MARGIN, f.z1() + MARGIN, inside)) continue;
            int gates = 0, kind = 3, tier = 3;
            for (Wall w : walls) {
                if (rank(w.kind(), w.tier()) < least) continue;
                if (w.gate()) gates++;
                if (rank(w.kind(), w.tier()) == least) { kind = w.kind(); tier = w.tier(); }
            }
            return new Facilities.Defence(0, 0, kind, tier, gates, towers);
        }
        return none;
    }

    /** The order of the bonus table in Facilities: kind counts before tier. */
    private static int rank(int kind, int tier) { return kind * 10 + tier; }

    /** What has to be inside: the machines, or the middle of each claim when there are none. */
    private static List<long[]> targets(MinecraftServer s, Facilities.Facility f) {
        List<long[]> out = new ArrayList<>();
        String dim = s.overworld().dimension().location().toString();
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values())
            if (r.dim.equals(dim) && f.contains(r.pos.getX(), r.pos.getZ())) out.add(new long[]{r.pos.getX(), r.pos.getZ()});
        if (out.isEmpty()) for (Claim c : f.land()) out.add(new long[]{(c.x0 + c.x1) / 2, (c.z0 + c.z1) / 2});
        return out;
    }

    /** True when nothing can walk from the edge of the box to any target without crossing a wall column. */
    static boolean closed(Set<Long> wall, int x0, int z0, int x1, int z1, List<long[]> targets) {
        int w = x1 - x0 + 1, h = z1 - z0 + 1;
        if (wall.isEmpty() || targets.isEmpty() || (long) w * h > 1_500_000) return false;
        BitSet seen = new BitSet(w * h);
        ArrayDeque<int[]> open = new ArrayDeque<>();
        for (int x = 0; x < w; x++) for (int z = 0; z < h; z++)
            if ((x == 0 || z == 0 || x == w - 1 || z == h - 1) && !wall.contains(column(x0 + x, z0 + z))) { seen.set(x + z * w); open.add(new int[]{x, z}); }
        int[][] step = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!open.isEmpty()) {
            int[] at = open.poll();
            for (int[] d : step) {
                int x = at[0] + d[0], z = at[1] + d[1];
                if (x < 0 || z < 0 || x >= w || z >= h || seen.get(x + z * w) || wall.contains(column(x0 + x, z0 + z))) continue;
                seen.set(x + z * w);
                open.add(new int[]{x, z});
            }
        }
        for (long[] t : targets) {
            int x = (int) t[0] - x0, z = (int) t[1] - z0;
            if (x >= 0 && z >= 0 && x < w && z < h && seen.get(x + z * w)) return false;
        }
        return true;
    }
}
