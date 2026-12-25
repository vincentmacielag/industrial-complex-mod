/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.haul;

import net.indcomplex.IndComplex;
import net.indcomplex.map.NationMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.function.Consumer;

/** "/haul yards test" (operators): walks over every yard, one per tick, and logs the ground height around it. */
final class HaulYards {
    private HaulYards() {}

    static void test(CommandSourceStack src) {
        ServerLevel lv = src.getServer().overworld();
        NationMap m = NationMap.of(lv);
        if (m == null) { src.sendFailure(Component.literal("This world has no nations map.")); return; }
        List<Firms.Yard> yards = Firms.yards(m);
        src.sendSuccess(() -> Component.literal("Looking at " + yards.size() + " yards, the results go to the log."), false);
        int[] i = {0}, bad = {0};
        Consumer<ServerTickEvent.Post>[] step = new Consumer[1];
        step[0] = e -> {
            if (e.getServer() != src.getServer() || i[0] >= yards.size()) {
                NeoForge.EVENT_BUS.unregister(step[0]);
                IndComplex.LOG.info("haul yards: {} checked, {} to look at", i[0], bad[0]);
                src.sendSuccess(() -> Component.literal(i[0] + " yards checked, " + bad[0] + " to look at (see the log)."), false);
                return;
            }
            Firms.Yard y = yards.get(i[0]++);
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int dx = -6; dx <= 6; dx += 6) for (int dz = -6; dz <= 6; dz += 6) {
                lv.getChunk((y.x() + dx) >> 4, (y.z() + dz) >> 4);
                int h = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, y.x() + dx, y.z() + dz);
                lo = Math.min(lo, h); hi = Math.max(hi, h);
            }
            boolean ok = hi - lo <= 3 && lo > lv.getSeaLevel() - 1 && m.roadGroup(m.byId.get(y.site()).landmass()) == y.land();
            if (!ok) bad[0]++;
            IndComplex.LOG.info("haul yard {} {} {} ({}): ground {}..{}", ok ? "ok" : "LOOK", y.x(), y.z(), y.name(), lo, hi);
        };
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, step[0]);
    }
}
