/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.land;

import net.indcomplex.core.Checks;
import net.indcomplex.living.road.LivingRoads;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.UUID;

/** /indc check landall. On the real map it also clears and roads three generated plots (an oil plot, a big plot, a mine claim). */
public final class LandallCheck {
    private LandallCheck() {}

    public static void init() {
        Checks.add("landall", r -> {
            ServerLevel ow = r.server.overworld();
            r.check("the three claims are never touched", PlotLand.never(100, -20) && PlotLand.never(356, -475) && PlotLand.never(444, -203) && !PlotLand.never(0, 0));
            PlotRoads.Data.load(new net.minecraft.nbt.CompoundTag(), ow.registryAccess());
            PlotRoads.Data saved = new PlotRoads.Data();
            PlotRoads.Road road = new PlotRoads.Road();
            road.state = PlotRoads.BUILDING; road.pts.add(new int[]{1, 2, 140}); road.done.add(7L);
            saved.roads.put("claim:5", road);
            PlotRoads.Road back = PlotRoads.Data.load(saved.save(new net.minecraft.nbt.CompoundTag(), ow.registryAccess()), ow.registryAccess()).roads.get("claim:5");
            r.check("plot roads are saved", back != null && back.state == PlotRoads.BUILDING && back.pts.get(0)[2] == 140 && back.done.contains(7L));
            net.indcomplex.underworld.KeepOut.check(r);
            if (NationMap.active(ow)) {
                var oil = net.indcomplex.oil.site.OilPlots.plot("oil_verdant");
                trial(r, ow, "oil plot", oil.box().x0(), oil.box().z0(), oil.box().x1(), oil.box().z1());
                var big = net.indcomplex.area.BigLand.all().get(0).blocks().get(0);
                trial(r, ow, "big plot", big[0], big[1], big[2], big[3]);
                var mine = net.indcomplex.mining.MineSites.all().get(0).pads().get(0);
                trial(r, ow, "mine claim", mine.x0(), mine.z0(), mine.x1(), mine.z1());
            }
            r.done();
        });
    }

    private static void load(ServerLevel ow, int x0, int z0, int x1, int z1) {
        for (int cx = (x0 >> 4) - 2; cx <= (x1 >> 4) + 2; cx++) for (int cz = (z0 >> 4) - 2; cz <= (z1 >> 4) + 2; cz++) ow.getChunk(cx, cz);
    }

    private static void trial(Checks.Report r, ServerLevel ow, String name, int x0, int z0, int x1, int z1) {
        long t0 = System.nanoTime();
        // clearing is tried on one corner of the plot: generating a whole plot at once takes too long
        int cx1 = Math.min(x1, x0 + 63), cz1 = Math.min(z1, z0 + 63);
        load(ow, x0, z0, cx1, cz1);
        String cleared = net.indcomplex.oil.site.OilClear.trial(ow, x0, z0, cx1, cz1);
        r.check(name + ": cleared (" + cleared + ")", cleared.startsWith("done"));
        Claim c = new Claim(Claim.Kind.DEED, -36_036);
        c.x0 = x0; c.z0 = z0; c.x1 = x1; c.z1 = z1; c.owner = UUID.randomUUID();
        PlotRoads.Plan plan = PlotRoads.plan(ow, c);
        for (int i = 0; i < 20_000 && !plan.step(ow, System.nanoTime() + 3_000_000L); i++) { }
        int ms = (int) ((System.nanoTime() - t0) / 1_000_000);
        if (plan.failed) { r.check(name + " at " + x0 + " " + z0 + ": no route said plainly: " + plan.why + " (" + ms + " ms)", !plan.why.isEmpty() && plan.route.isEmpty()); return; }
        int[] a = plan.route.get(0), b = plan.route.get(plan.route.size() - 1);
        for (int[] p : plan.route) load(ow, p[0] - 4, p[1] - 4, p[0] + 4, p[1] + 4);
        int[] laid = PlotRoads.trialBuild(ow, plan);
        r.check(name + " at " + x0 + " " + z0 + ": road from " + a[0] + " " + a[1] + " to " + b[0] + " " + b[1] + ", " + plan.route.size() + " points, "
                + laid[0] + " columns paved, " + laid[1] + " left (" + ms + " ms with land generation)", laid[0] > 0 && laid[1] <= laid[0] / 10);
    }
}
