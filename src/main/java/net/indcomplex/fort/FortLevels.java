/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fort;

import net.minecraft.server.level.ServerPlayer;

import java.util.*;

public final class FortLevels {
    private FortLevels() {}

    private static final String[] WALL = {"fence", "twall", "hesco"};

    /** level 0 basic, 1 strong, 2 fortress. */
    public static List<FortOrders.Pick> picks(ServerPlayer p, int claim, int depth, int level) {
        int lv = Math.max(0, Math.min(2, level));
        String wall = WALL[lv];
        FortOrders.View v = FortOrders.view(p, claim, depth, wall, lv);
        if (v.error() != null) return List.of();
        List<FortOrders.Pick> out = new ArrayList<>();
        Map<Integer, FortGrid.Choice> on = new LinkedHashMap<>();
        Set<Long> used = new HashSet<>();
        // gates: at the player's side of the land first, a back gate far from it for the fortress
        List<FortOrders.SpotView> gates = green(v.spots(), lv == 0 ? FortGrid.Choice.VEHICLE_GATE : FortGrid.Choice.CHECKPOINT);
        gates.sort(Comparator.comparingDouble(s -> far(s, p.getX(), p.getZ())));
        FortGrid.Choice gate = lv == 0 ? FortGrid.Choice.VEHICLE_GATE : FortGrid.Choice.CHECKPOINT;
        if (gates.isEmpty()) { gate = FortGrid.Choice.VEHICLE_GATE; gates = green(v.spots(), gate); gates.sort(Comparator.comparingDouble(s -> far(s, p.getX(), p.getZ()))); }
        if (!gates.isEmpty()) on.put(gates.get(0).number(), gate);
        if (lv == 2) {
            List<FortOrders.SpotView> back = green(v.spots(), FortGrid.Choice.VEHICLE_GATE);
            back.removeIf(s -> on.containsKey(s.number()));
            back.sort(Comparator.comparingDouble(s -> -far(s, p.getX(), p.getZ())));
            if (!back.isEmpty()) on.put(back.get(0).number(), FortGrid.Choice.VEHICLE_GATE);
        }
        if (lv > 0) {
            int towers = 0;
            for (FortOrders.SpotView s : green(v.spots(), FortGrid.Choice.CORNER_TOWER))
                if (towers < 4 && !on.containsKey(s.number()) && used.add(behind(v, s))) { on.put(s.number(), FortGrid.Choice.CORNER_TOWER); towers++; }
            spread(v, on, used, FortGrid.Choice.GUN, lv == 1 ? 4 : 8);
        }
        if (lv == 2) { spread(v, on, used, FortGrid.Choice.FLOODLIGHT, 4); spread(v, on, used, FortGrid.Choice.CAMERA, 4); }
        for (FortOrders.SpotView s : v.spots()) {
            FortGrid.Choice c = on.getOrDefault(s.number(), FortGrid.Choice.WALL);
            if (s.built() == FortGrid.Choice.NONE && why(s, c) == null) out.add(new FortOrders.Pick(c, s.cellX(), s.cellZ(), wall, lv));
        }
        if (lv > 0) {
            inside(v, out, used, FortGrid.Choice.COMMAND_POST, 1, wall, lv, p);
            inside(v, out, used, FortGrid.Choice.AMMO_DUMP, lv, wall, lv, p);
        }
        return out;
    }

    private static String why(FortOrders.SpotView s, FortGrid.Choice c) {
        for (FortOrders.Option o : s.options()) if (o.choice() == c) return o.why();
        return "no";
    }

    private static List<FortOrders.SpotView> green(List<FortOrders.SpotView> in, FortGrid.Choice c) {
        List<FortOrders.SpotView> out = new ArrayList<>();
        for (FortOrders.SpotView s : in) if (s.built() == FortGrid.Choice.NONE && why(s, c) == null) out.add(s);
        return out;
    }

    private static double far(FortOrders.SpotView s, double x, double z) {
        double dx = s.cellX() * 8 + 4 - x, dz = s.cellZ() * 8 + 4 - z;
        return dx * dx + dz * dz;
    }

    private static long key(int x, int z) { return (long) x << 32 ^ z & 0xffffffffL; }

    /** A key for the inside cell behind a ring spot: the nearest cell that is not on a ring. */
    private static long behind(FortOrders.View v, FortOrders.SpotView s) {
        long best = key(s.cellX(), s.cellZ());
        double d = Double.MAX_VALUE;
        for (FortOrders.SpotView in : v.inside()) {
            double e = far(in, s.cellX() * 8 + 4, s.cellZ() * 8 + 4);
            if (e < d) { d = e; best = key(in.cellX(), in.cellZ()); }
        }
        return best;
    }

    private static void spread(FortOrders.View v, Map<Integer, FortGrid.Choice> on, Set<Long> used, FortGrid.Choice c, int want) {
        List<FortOrders.SpotView> free = green(v.spots(), c);
        free.removeIf(s -> on.containsKey(s.number()) || s.shape() != FortGrid.Shape.STRAIGHT);
        int n = 0;
        for (int i = 0; i < want && !free.isEmpty(); i++) {
            FortOrders.SpotView s = free.get((int) ((i + 0.5) * free.size() / want) % free.size());
            if (on.containsKey(s.number())) continue;
            if (c == FortGrid.Choice.GUN && !used.add(behind(v, s))) continue;
            on.put(s.number(), c);
            n++;
        }
    }

    private static void inside(FortOrders.View v, List<FortOrders.Pick> out, Set<Long> used, FortGrid.Choice c, int want, String wall, int tier, ServerPlayer p) {
        List<FortOrders.SpotView> free = green(v.inside(), c);
        double cx = v.spots().stream().mapToDouble(s -> s.cellX() * 8 + 4).average().orElse(0);
        double cz = v.spots().stream().mapToDouble(s -> s.cellZ() * 8 + 4).average().orElse(0);
        free.sort(Comparator.comparingDouble(s -> far(s, cx - 8, cz - 8)));
        int[] size = FortGrid.size(c);
        for (FortOrders.SpotView s : free) {
            if (want <= 0) return;
            boolean clear = true;
            for (int z = 0; z < size[1]; z++) for (int x = 0; x < size[0]; x++) clear &= !used.contains(key(s.cellX() + x, s.cellZ() + z));
            if (!clear) continue;
            for (int z = 0; z < size[1]; z++) for (int x = 0; x < size[0]; x++) used.add(key(s.cellX() + x, s.cellZ() + z));
            out.add(new FortOrders.Pick(c, s.cellX(), s.cellZ(), wall, tier));
            want--;
        }
    }
}
