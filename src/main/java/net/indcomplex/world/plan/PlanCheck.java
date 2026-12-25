/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.plan;

import net.indcomplex.world.Arch;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.*;

/** /indcplan check: walks from the first gate of the last built plan and reports which doors can be reached, which functions lack marks, and Arch.misses(). */
final class PlanCheck {
    private PlanCheck() {}

    static boolean clear(ServerLevel lv, int x, int y, int z) { BlockPos p = new BlockPos(x, y, z); return lv.getBlockState(p).getCollisionShape(lv, p).isEmpty(); }
    static boolean stand(ServerLevel lv, int x, int y, int z) { return clear(lv, x, y, z) && clear(lv, x, y + 1, z) && !clear(lv, x, y - 1, z); }

    static void run(CommandSourceStack src) {
        ServerLevel lv = src.getLevel();
        List<PlanBuilder.Door> doors; List<BlockPos> gates;
        synchronized (PlanBuilder.DOORS) { doors = new ArrayList<>(PlanBuilder.DOORS); }
        synchronized (PlanBuilder.GATES) { gates = new ArrayList<>(PlanBuilder.GATES); }
        if (doors.isEmpty() || gates.isEmpty()) { src.sendFailure(Component.literal("nothing to check: build a plan first (/indcplan build ...)")); return; }
        // flood from every gate; start cell = walkable standing cell within +-6 of the gate height
        Map<Long, Set<Integer>> seen = new HashMap<>(); Deque<int[]> q = new ArrayDeque<>();
        int gatesOk = 0;
        for (BlockPos g : gates) {
            boolean ok = false;
            for (int dy = 6; dy >= -6 && !ok; dy--) if (stand(lv, g.getX(), g.getY() + dy, g.getZ())) { q.add(new int[]{g.getX(), g.getY() + dy, g.getZ()}); mark(seen, g.getX(), g.getY() + dy, g.getZ()); ok = true; gatesOk++; }
            if (ok) break;
        }
        if (gatesOk == 0) { BlockPos g = gates.get(0); StringBuilder sb = new StringBuilder("gate0 " + g.toShortString() + ":"); for (int dy = -2; dy <= 3; dy++) sb.append(' ').append(dy).append('=').append(lv.getBlockState(g.above(dy)).getBlock().builtInRegistryHolder().key().location().getPath()); net.indcomplex.IndComplex.LOG.warn(sb.toString()); }
        int bx0 = Integer.MAX_VALUE, bx1 = Integer.MIN_VALUE, bz0 = Integer.MAX_VALUE, bz1 = Integer.MIN_VALUE;
        List<BlockPos> all = new ArrayList<>(gates); for (var d : doors) all.add(d.door());
        for (BlockPos a : all) { bx0 = Math.min(bx0, a.getX()); bx1 = Math.max(bx1, a.getX()); bz0 = Math.min(bz0, a.getZ()); bz1 = Math.max(bz1, a.getZ()); }
        bx0 -= 8; bx1 += 8; bz0 -= 8; bz1 += 8;   // the walk never leaves the pad (plus its edge)
        int n = 0;
        int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty() && n++ < 600000) {
            int[] c = q.poll();
            for (int[] d : nb) {
                int x = c[0] + d[0], z = c[2] + d[1];
                if (x < bx0 || x > bx1 || z < bz0 || z > bz1) continue;
                for (int dy = 1; dy >= -1; dy--) {
                    int y = c[1] + dy;
                    if (!stand(lv, x, y, z)) continue;
                    if (dy == 1 && !clear(lv, c[0], c[1] + 2, c[2])) continue;
                    if (mark(seen, x, y, z)) q.add(new int[]{x, y, z});
                    break;
                }
            }
        }
        int gok = 0;
        for (BlockPos g : gates) { Set<Integer> ys = seen.get(key(g.getX(), g.getZ())); if (ys != null) for (int y : ys) if (Math.abs(y - g.getY()) <= 6) { gok++; break; } }
        gatesOk = gok;
        int ok = 0; List<String> bad = new ArrayList<>();
        for (PlanBuilder.Door d : doors) {
            BlockPos out = d.door().relative(d.front());
            boolean r = false;
            Set<Integer> ys = seen.get(key(out.getX(), out.getZ()));
            if (ys != null) for (int y : ys) if (Math.abs(y - out.getY()) <= 1) r = true;
            if (r) ok++; else { StringBuilder sb = new StringBuilder(); for (int dy = -2; dy <= 1; dy++) { BlockPos q2 = out.above(dy); sb.append(' ').append(dy).append('=').append(lv.getBlockState(q2).getBlock().builtInRegistryHolder().key().location().getPath()); } net.indcomplex.IndComplex.LOG.warn("plan check: door-front cells {}:{}", out.toShortString(), sb); }
            if (!r) bad.add(d.name() + (d.func().isEmpty() ? "" : "(" + d.func() + ")") + " @" + out.toShortString());
        }
        String msg = "plan check: gates reachable " + gatesOk + "/" + gates.size() + (gatesOk == 0 ? " (NO START CELL)" : "") + "; doors reachable " + ok + "/" + doors.size() + "; flood cells " + n;
        src.sendSuccess(() -> Component.literal(msg), false);
        net.indcomplex.IndComplex.LOG.info("{}", msg);
        for (String b : bad) net.indcomplex.IndComplex.LOG.warn("plan check: UNREACHABLE door {}", b);
        synchronized (PlanBuilder.FUNCS) { for (String f : PlanBuilder.FUNCS) net.indcomplex.IndComplex.LOG.warn("plan check: function note: {}", f); }
        net.indcomplex.IndComplex.LOG.info("plan check: unreachable={} function notes={} Arch.misses={}", bad.size(), PlanBuilder.FUNCS.size(), Arch.misses());
    }

    static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
    static boolean mark(Map<Long, Set<Integer>> m, int x, int y, int z) { return m.computeIfAbsent(key(x, z), k -> new HashSet<>()).add(y); }
}
