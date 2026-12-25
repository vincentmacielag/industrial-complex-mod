/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.land;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.property.Claim;
import net.indcomplex.traffic.RoadNet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.UUID;

/** The drive half of /indc check siteworks: a made-up site, a plot road at its south edge, a chest and a stone wall in the way. */
public final class DriveCheck {
    private DriveCheck() {}

    /** x0, z0: a free, loaded square of 96 blocks, put back by the caller. */
    public static void run(Checks.Report r, ServerLevel ow, int x0, int z0) {
        int h = ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x0 + 48, z0 + 90);
        Claim c = new Claim(Claim.Kind.DEED, -36_039);
        c.x0 = x0; c.z0 = z0; c.x1 = x0 + 95; c.z1 = z0 + 95; c.owner = UUID.randomUUID();
        ConstructData.Site b = new ConstructData.Site();
        b.id = -36_039; b.x0b = x0 + 38; b.x1b = x0 + 57; b.z0b = z0 + 14; b.z1b = z0 + 29; b.rot = 0; b.done = true;
        PlotRoads.Data d = PlotRoads.Data.get(ow.getServer());
        PlotRoads.Road plot = new PlotRoads.Road();
        plot.state = PlotRoads.DONE;
        plot.pts.add(new int[]{x0 + 48, z0 + 92, 2 * h});
        plot.pts.add(new int[]{x0 + 48, z0 + 95, 2 * h});
        d.roads.put("claim:" + c.id, plot);
        var deeds = net.indcomplex.property.PropertyData.get(ow).deeds;
        deeds.add(c);
        try {
            BlockPos chest = new BlockPos(x0 + 48, h, z0 + 66);
            ow.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
            for (int x = x0 + 40; x <= x0 + 56; x++) for (int y = h; y < h + 2; y++) ow.setBlock(new BlockPos(x, y, z0 + 76), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            BlockPos sap = new BlockPos(x0 + 49, ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x0 + 49, z0 + 58), z0 + 58),
                    stone = new BlockPos(x0 + 46, ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x0 + 46, z0 + 52), z0 + 52);
            ow.setBlock(sap, Blocks.OAK_SAPLING.defaultBlockState(), 2);
            ow.setBlock(stone, Blocks.STONE.defaultBlockState(), 2);
            var strip = net.indcomplex.estate.BuildPlan.strip(net.indcomplex.estate.Estate.lot(b), b.rot);
            for (int x = strip.x0(); x <= strip.x1(); x++) for (int z = strip.z0(); z <= strip.z1(); z++) {
                int low = z == strip.z1() ? 3 : 1;
                for (int y = h - 1; y > h - low; y--) ow.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                ow.setBlock(new BlockPos(x, h - low, z), Blocks.GRAY_CONCRETE.defaultBlockState(), 2);
            }
            var sites = net.indcomplex.construct.ConstructData.get(ow).sites;
            sites.put(b.id, b);
            PlotRoads.Plan p = PlotRoads.drivePlan(ow, List.of(c), List.of(b), b);
            for (int i = 0; i < 5000 && !p.step(ow, System.nanoTime() + 3_000_000L); i++) { }
            if (!r.check("a drive is found from the building to the plot road", !p.failed && p.route.size() > 2, p.why)) return;
            var yard = new net.indcomplex.landsale.Area(x0 + 8, z0 + 50, x0 + 27, z0 + 61);
            PlotRoads.Plan yp = PlotRoads.yardPlan(ow, List.of(c), List.of(b), yard, "drive:yard-check");
            for (int i = 0; i < 5000 && !yp.step(ow, System.nanoTime() + 3_000_000L); i++) { }
            r.check("a parking yard gets a drive from its edge", !yp.failed && yp.route.size() > 2
                    && yard.grow(1).intersects(new net.indcomplex.landsale.Area(yp.route.get(0)[0], yp.route.get(0)[1], yp.route.get(0)[0], yp.route.get(0)[1])), yp.why);
            var pads = net.indcomplex.ship.ShipData.get(ow.getServer()).pads;
            for (int[] at : new int[][]{{x0 + 48, z0 + 66}, {x0 + 48, z0 + 40}}) {
                var pad = new net.indcomplex.ship.ShipData.Pad(new BlockPos(at[0], h, at[1]).asLong(), c.owner, "check");
                pads.add(pad);
                try {
                    PlotRoads.Plan q = PlotRoads.drivePlan(ow, List.of(c), List.of(b), b);
                    for (int i = 0; i < 5000 && !q.step(ow, System.nanoTime() + 3_000_000L); i++) { }
                    PlotRoads.verify(ow, q);
                    boolean clear = !q.failed;
                    for (int i = 0; clear && i + 1 < q.route.size(); i++) {
                        int[] m = q.route.get(i), n = q.route.get(i + 1);
                        for (int k = 0; k <= 64; k++) clear &= Math.max(Math.abs(m[0] + (n[0] - m[0]) * k / 64 - at[0]), Math.abs(m[1] + (n[1] - m[1]) * k / 64 - at[1])) > 8 + 3;
                    }
                    r.check(at[1] == z0 + 66 ? "a drive goes round a helipad, or says why not" : "a helipad at the door refuses the drive with the reason",
                            at[1] == z0 + 66 ? clear || q.failed && q.why.contains("helipad") : q.failed && q.why.contains("helipad"), q.failed ? q.why : q.route.size());
                } finally {
                    pads.remove(pad);
                }
            }
            for (int px : new int[]{12, 36}) {
                var pad = new net.indcomplex.ship.ShipData.Pad(new BlockPos(x0 + px, h, z0 + 20).asLong(), c.owner, "check");
                pads.add(pad);
                try {
                    PlotRoads.Plan q = new PlotRoads.Plan();
                    for (int at : new int[]{20, 23, 40}) q.route.add(new int[]{x0 + at, z0 + 20, 2 * h});
                    PlotRoads.verify(ow, q);
                    r.check(px == 12 ? "a pad against the edge does not refuse the plot road" : "a pad on the plot road's way refuses it",
                            q.failed == (px == 36), q.why);
                } finally {
                    pads.remove(pad);
                }
            }
            // a second drive that joins a road with a wall beside it is not refused for that wall
            BlockPos edge = new BlockPos(x0 + 23, ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x0 + 23, z0 + 20), z0 + 20);
            ow.setBlock(edge, Blocks.STONE_BRICK_WALL.defaultBlockState(), 2);
            PlotRoads.Road other = new PlotRoads.Road();
            other.state = PlotRoads.DONE;
            other.pts.add(new int[]{x0 + 23, z0 + 14, 2 * h});
            other.pts.add(new int[]{x0 + 23, z0 + 26, 2 * h});
            for (boolean joined : new boolean[]{false, true}) {
                if (joined) d.roads.put("was:check", other);
                PlotRoads.Plan q = new PlotRoads.Plan();
                q.drive = true;
                q.claim = c;
                q.siteClaims = new int[]{c.id};
                for (int at : new int[]{20, 26}) q.route.add(new int[]{x0 + at, z0 + 20, 2 * h});
                PlotRoads.verify(ow, q);
                r.check(joined ? "the wall of the road a drive joins does not refuse it" : "a wall of his in the way refuses the drive", q.failed != joined, q.why);
            }
            d.roads.remove("was:check");
            ow.setBlock(edge, Blocks.AIR.defaultBlockState(), 2);
            PlotRoads.Road road = PlotRoads.trialDrive(ow, p);
            int[] end = road.pts.get(road.pts.size() - 1);
            r.check("the drive is paved", !ow.getBlockState(new BlockPos(road.pts.get(2)[0], road.pts.get(2)[2] / 2 - 1, road.pts.get(2)[1])).is(Blocks.GRASS_BLOCK));
            r.check("the chest in the way is left alone", ow.getBlockState(chest).is(Blocks.CHEST));
            boolean wall = true;
            for (int x = x0 + 40; x <= x0 + 56; x++) wall &= ow.getBlockState(new BlockPos(x, h, z0 + 76)).is(Blocks.STONE_BRICKS);
            r.check("the wall in the way is left alone", wall);
            r.check("a sapling and a stone block he placed are left alone", ow.getBlockState(sap).is(Blocks.OAK_SAPLING) && ow.getBlockState(stone).is(Blocks.STONE));
            int[] first = road.pts.get(0);
            r.check("the door end is at the ground in front of the building", first[2] == 2 * ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, first[0], first[1])
                    || first[2] == 2 * h, first[2]);
            // a car takes 1.05 blocks in one step: walk the whole drive, and look just past both edges for ledges
            double last = Double.NaN, worst = 0;
            int ledges = 0;
            BlockPos.MutableBlockPos q0 = new BlockPos.MutableBlockPos();
            for (int i = 0; i + 1 < road.pts.size(); i++) {
                int[] a = road.pts.get(i), z = road.pts.get(i + 1);
                double len = Math.max(1, Math.hypot(z[0] - a[0], z[1] - a[1]));
                for (double s = 0; s <= len; s += 0.5) {
                    int x = (int) Math.floor(a[0] + 0.5 + (z[0] - a[0]) * s / len), zz = (int) Math.floor(a[1] + 0.5 + (z[1] - a[1]) * s / len);
                    int y = (a[2] + z[2]) / 4 + 4;
                    while (y > ow.getMinBuildHeight() && ow.getBlockState(q0.set(x, y, zz)).getCollisionShape(ow, q0).isEmpty()) y--;
                    double top = y + ow.getBlockState(q0).getCollisionShape(ow, q0).max(net.minecraft.core.Direction.Axis.Y);
                    if (!Double.isNaN(last)) worst = Math.max(worst, Math.abs(top - last));
                    last = top;
                    if (s != 0 || i == 0) continue;
                    for (int side : new int[]{-1, 1}) {
                        int sx = (int) Math.round(a[0] - side * 4 * (z[1] - a[1]) / len), sz = (int) Math.round(a[1] + side * 4 * (z[0] - a[0]) / len);
                        int g = ow.getHeight(Heightmap.Types.OCEAN_FLOOR, sx, sz) - 1;
                        if (ow.getBlockState(q0.set(sx, g, sz)).is(Blocks.GRASS_BLOCK) && Math.abs(g + 1 - top) > 1.5) ledges++;
                    }
                }
            }
            r.check("no step on the drive is too high for a car", worst <= 1.05, worst);
            r.check("no high ledge beside the drive", ledges == 0, ledges);
            // a yard edge is raised beside the yard, but never round an animal that stands there
            var cow = net.minecraft.world.entity.EntityType.COW.create(ow);
            int cg = ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x0 + 13, z0 + 42);
            cow.moveTo(x0 + 13.5, cg, z0 + 42.5, 0, 0);
            ow.addFreshEntity(cow);
            try {
                PlotRoads.yardEdge(ow, c.id, new net.indcomplex.landsale.Area(x0 + 8, z0 + 40, x0 + 12, z0 + 44), cg + 1);
                r.check("a yard edge never buries an animal", ow.getBlockState(new BlockPos(x0 + 13, cg, z0 + 42)).isAir()
                        && !ow.getBlockState(new BlockPos(x0 + 13, cg, z0 + 43)).isAir(), cg);
            } finally {
                cow.discard();
            }
            RoadNet net = new RoadNet();
            RoadNet.Road joined = PlotRoads.join(net, "drive:" + b.id, road);
            net.put(RoadNet.STREET, "plot road drive:" + b.id, 7, List.of(new double[]{x0 + 2, h, z0 + 2, 0}, new double[]{x0 + 20, h, z0 + 2, 0}));
            r.check("a planned-again drive replaces its road for trucks", net.roads.size() == 1 && net.nearest(x0 + 10, z0 + 2, 2) != null);
            net.forget("plot road drive:" + b.id);
            r.check("a sold drive leads trucks nowhere", net.nearest(x0 + 10, z0 + 2, 6) == null);
            joined = PlotRoads.join(net, "drive:" + b.id, road);
            r.check("trucks get the drive", joined != null && net.nearest(end[0], end[1], 6) != null
                    && net.nearest(road.pts.get(0)[0], road.pts.get(0)[1], 6) != null);
            road.state = PlotRoads.BUILDING;
            PlotRoads.Data save = new PlotRoads.Data();
            save.roads.put("drive:7", road);
            save.old.add(5); save.seeded = true;
            PlotRoads.Data back = PlotRoads.Data.load(save.save(new net.minecraft.nbt.CompoundTag(), ow.registryAccess()), ow.registryAccess());
            PlotRoads.Road none = new PlotRoads.Road();
            none.state = PlotRoads.NONE; none.why = "no built road within 1200 blocks.";
            d.roads.put("claim:" + c.id, none);
            String say = PlotRoads.status(ow.getServer(), c, List.of());
            if (Lanes.on("landall")) r.check("a lot with no road says why and what to do", say.contains(none.why) && say.contains("Try the road again"), say);
            PlotRoads.Road q = back.roads.get("drive:7");
            r.check("drives are saved", q != null && q.half == 3 && q.claims.length == 1 && back.old.contains(5) && back.seeded && back.roads.size() == 1);
        } finally {
            net.indcomplex.construct.ConstructData.get(ow).sites.remove(b.id);
            d.roads.remove("claim:" + c.id);
            deeds.remove(c);
        }
    }
}
