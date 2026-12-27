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

    /** 042 ground: two plots of one owner side by side that were never joined, a building against the border between them, the plot road at the west edge of the first. */
    public static void twoPlots(Checks.Report r, ServerLevel ow, Claim a, Claim b, ConstructData.Site building, List<ConstructData.Site> all, int roadZ, int level,
                                net.minecraft.server.level.ServerPlayer p0, String firm, Runnable then) {
        boolean on = false;
        PlotRoads.Data d = PlotRoads.Data.get(ow.getServer());
        PlotRoads.Road plot = new PlotRoads.Road();
        plot.state = PlotRoads.DONE;
        plot.pts.add(new int[]{a.x0 + 3, roadZ, 2 * level});
        plot.pts.add(new int[]{a.x0, roadZ, 2 * level});
        d.roads.put("claim:" + a.id, plot);
        PlotRoads.Road none = new PlotRoads.Road();
        none.state = PlotRoads.NONE;
        d.roads.put("claim:" + b.id, none);
        try {
            PlotRoads.Plan one = plan(ow, List.of(a), building, all);
            r.check("counting only the plot it stands on there is no way, and the spot is named", one.failed && one.why.matches(".* at -?\\d+, -?\\d+\\."), one.failed + " " + one.why);
            List<Claim> land = PlotRoads.group(ow, a, List.of(a, b));
            r.check("the plot next door of the same owner counts", land.size() == 2, land.size());
            PlotRoads.Plan p = plan(ow, land, building, all);
            if (!r.check("a drive is found over both plots", !p.failed && p.route.size() > 2, p.why)) return;
            PlotRoads.verify(ow, p);
            r.check("nothing is in the way of it", !p.failed, p.why);
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int i = 0; i < building.pos.size(); i++) if (net.indcomplex.construct.GroundWork.truckDoor(building.state.get(i)) && building.pos.get(i).getY() == building.floorY + 1) {
                lo = Math.min(lo, building.pos.get(i).getX()); hi = Math.max(hi, building.pos.get(i).getX()); }
            r.check("it begins at the truck doors", p.route.get(0)[0] >= lo - 1 && p.route.get(0)[0] <= hi + 1, p.route.get(0)[0] + " doors " + lo + ".." + hi);
            PlotRoads.Road road = PlotRoads.trialDrive(ow, p);
            int bad = 0, paved = 0;
            double last = Double.NaN, worst = 0;
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            for (int i = 0; i + 1 < road.pts.size(); i++) {
                int[] m = road.pts.get(i), n = road.pts.get(i + 1);
                double len = Math.max(1, Math.hypot(n[0] - m[0], n[1] - m[1]));
                for (double s = 0; s <= len; s += 0.5) {
                    int x = (int) Math.floor(m[0] + 0.5 + (n[0] - m[0]) * s / len), z = (int) Math.floor(m[1] + 0.5 + (n[1] - m[1]) * s / len), y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                    var st = ow.getBlockState(q.set(x, y, z));
                    if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT)) bad++; else paved++;
                    double top = y + st.getCollisionShape(ow, q).max(net.minecraft.core.Direction.Axis.Y);
                    if (!Double.isNaN(last)) worst = Math.max(worst, Math.abs(top - last));
                    last = top;
                }
            }
            r.check("the drive is paved from the doors to the road", bad == 0 && paved > 50, bad + " bare, " + paved + " paved");
            r.check("a car can drive it", worst <= 1.05, worst);
            road.state = PlotRoads.DONE;
            d.roads.put("drive:" + building.id, road);
            on = across(r, ow, d, a, b, all, p0, firm, then);
        } finally {
            if (!on) { gone(d, a, b, all); then.run(); }
        }
    }

    private static void gone(PlotRoads.Data d, Claim a, Claim b, List<ConstructData.Site> all) {
        d.roads.remove("claim:" + a.id); d.roads.remove("claim:" + b.id);
        for (ConstructData.Site s : all) d.roads.remove("drive:" + s.id);
        d.roads.keySet().removeIf(k -> k.startsWith("lift:claim:" + a.id + ":") || k.startsWith("was:plot" + a.id + ":") || all.stream().anyMatch(s -> k.startsWith("lift:drive:" + s.id + ":")));
        d.setDirty();
    }

    private static boolean across(Checks.Report r, ServerLevel ow, PlotRoads.Data d, Claim a, Claim b, List<ConstructData.Site> all, net.minecraft.server.level.ServerPlayer p, String firm, Runnable then) {
        ConstructData.Site other = all.get(1);
        List<Claim> land = PlotRoads.group(ow, a, List.of(a, b));
        PlotRoads.Plan q = plan(ow, land, other, all);
        if (!r.check("the second building gets a drive too", !q.failed, q.why)) return false;
        PlotRoads.Road two = PlotRoads.trialDrive(ow, q);
        two.state = PlotRoads.DONE;
        d.roads.put("drive:" + other.id, two);
        // where the whole west side is taken nothing gets through
        DriveMove.Move shut = DriveMove.find(ow, p.getUUID(), List.of(new net.indcomplex.landsale.Area(a.x0 + 12, a.z0, a.x0 + 16, b.z1)));
        if (!r.check("a wall right across the land hits the drives", shut != null)) return false;
        shut.step(Long.MAX_VALUE);
        r.check("with no way left it says which buildings lose their drive", shut.lost().contains(net.indcomplex.estate.Estate.buildingName(all.get(0))) && !shut.lost().contains("your plot"), shut.lost());
        PlotRoads.Road plot = d.roads.get("claim:" + a.id), none = d.roads.get("claim:" + b.id), far = new PlotRoads.Road(), out = new PlotRoads.Road();
        int[] in = plot.pts.get(0);
        out.state = PlotRoads.DONE;
        out.pts.addAll(plot.pts);
        out.pts.add(new int[]{a.x0 - 40, in[1], in[2]});
        d.roads.put("claim:" + a.id, out);
        far.state = PlotRoads.DONE;
        far.pts.add(new int[]{b.x0 - 12, b.z0 + 8, in[2]});
        far.pts.add(new int[]{a.x0 - 12, in[1], in[2]});
        d.roads.put("claim:" + b.id, far);
        DriveMove.Move gate = DriveMove.find(ow, p.getUUID(), List.of(new net.indcomplex.landsale.Area(a.x0, in[1] - 3, a.x0 + 6, in[1] + 3)));
        if (gate != null) gate.step(Long.MAX_VALUE);
        r.check("his other plot's road that joins it is planned again or named", gate != null && (gate.lost().contains("your other plot at") || gate.now("claim:" + b.id)), gate == null ? "no move" : gate.no + gate.lost());
        d.roads.put("claim:" + b.id, none);
        d.roads.put("claim:" + a.id, plot);
        // two orders wait for their routes at once
        int[] ran = {0, 0};
        DriveMove.Move m1 = DriveMove.find(ow, p.getUUID(), List.of(new net.indcomplex.landsale.Area(a.x0 + 12, a.z0, a.x0 + 17, b.z1))), m2 = DriveMove.find(ow, p.getUUID(), List.of(new net.indcomplex.landsale.Area(a.x0 + 12, a.z0, a.x0 + 18, b.z1)));
        if (m1 != null) m1.then = () -> ran[0]++;
        if (m2 != null) m2.then = () -> ran[1]++;
        for (int i = 0; i < 4; i++) DriveMove.tick(Long.MAX_VALUE);
        r.check("two orders that wait for their routes both go on, once", ran[0] == 1 && ran[1] == 1, ran[0] + " " + ran[1]);
        // a spot on the drive where only the drive is in the way
        String said = "", what = "";
        int[] at = null;
        java.util.Map<String, Integer> why = new java.util.LinkedHashMap<>();
        search:
        for (String hall : new String[]{"hospital", "launch_power"}) for (int i = 0; i < 24; i++) for (PlotRoads.Road road : List.of(d.roads.get("drive:" + all.get(0).id), two)) for (int dx = -16; dx <= 16; dx += 8) for (int dz = -12; dz <= 12; dz += 6) {
            int[] c = road.pts.get(road.pts.size() * i / 24), m = {c[0] + dx, c[1] + dz};
            int w = hall.equals("hospital") ? 34 : 40, h = hall.equals("hospital") ? 27 : 18;
            var foot = new net.indcomplex.landsale.Area(m[0] - w / 2, m[1] - h / 2, m[0] - w / 2 + w - 1, m[1] - h / 2 + h - 1);
            if (foot.x0() < a.x0 || foot.z0() < a.z0 || foot.x1() > a.x1 || foot.z1() > b.z1 || all.stream().anyMatch(s -> foot.intersects(new net.indcomplex.landsale.Area(s.x0b, s.z0b, s.x1b, s.z1b)))) continue;
            DriveMove.off = true;
            var res = net.indcomplex.construct.Jobs.order(p, firm, hall, 0, 0, 0, m[0], m[1], true, false);
            DriveMove.off = false;
            if (res.error() == null) {   // the drive only grazes the outline here, nothing was in the way
                net.indcomplex.construct.Jobs.cancel(p, res.site().id);
                why.merge("free", 1, Integer::sum);
                continue;
            }
            if (!res.error().contains(" x ") || !res.error().replaceAll("\\d+ x (Andesite|Diorite|Smooth Stone|Stone Brick)s?( Slab)?", "").matches("In the way: [, ]*\\..*|[, ]* may be yours.*")) { why.merge(res.error().replaceAll("-?\\d+", "#"), 1, Integer::sum); continue; }
            DriveMove.Move v = DriveMove.find(ow, p.getUUID(), List.of(foot));
            if (v == null) { why.merge("no road found", 1, Integer::sum); continue; }
            v.step(Long.MAX_VALUE);
            said = res.error() + " / " + v.no + v.lost();
            if (v.no.isEmpty() && v.lost().isEmpty()) { at = m; what = hall; break search; }
            why.merge("no way: " + (v.no + v.lost()).replaceAll("-?\\d+", "#"), 1, Integer::sum);
        }
        if (!r.check("the fault is reproduced: only the mod's own drive stops the order", at != null, why)) return false;
        net.indcomplex.IndComplex.LOG.info("CHECK ground NOTE before: {}", said);
        PlotRoads.Road was = d.roads.get("drive:" + all.get(0).id);
        var res = net.indcomplex.construct.Jobs.order(p, firm, what, 0, 0, 0, at[0], at[1], true, false);
        if (!r.check("now the order is taken and the drive moves", res.error() == null, res.error())) return false;
        ConstructData.Site s = res.site();
        r.check("he is told", res.note().contains("drive is moved"), res.note());
        int left = 0;
        for (int x = s.x0b; x <= s.x1b; x++) for (int z = s.z0b; z <= s.z1b; z++) if (PlotRoads.covers(was, x, z, was.half) && PlotRoads.laidBlock(ow.getBlockState(new BlockPos(x, ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z)))) left++;
        r.check("nothing of it is left under the building", left == 0, left);
        // the server restarts in the middle
        PlotRoads.Data back = PlotRoads.Data.load(d.save(new net.minecraft.nbt.CompoundTag(), ow.registryAccess()), ow.registryAccess());
        r.check("the old and the new routes are saved", back.roads.keySet().equals(d.roads.keySet()) && back.roads.entrySet().stream().allMatch(e -> e.getValue().state == d.roads.get(e.getKey()).state), back.roads.keySet());
        d.roads.clear(); d.roads.putAll(back.roads);
        int[] n = {0};
        Runnable[] poll = new Runnable[1];
        poll[0] = () -> {
            // nobody is online here, so the road tick rests: the same step is called
            if (ow.players().isEmpty()) for (int i = 0; i < 10; i++) PlotRoads.build(ow, System.nanoTime() + 3_000_000L);
            boolean open = d.roads.keySet().stream().anyMatch(k -> k.startsWith("lift:"));
            for (ConstructData.Site o : all) { PlotRoads.Road t = d.roads.get("drive:" + o.id); open |= t == null || t.state != PlotRoads.DONE && !(n[0] > 30 && t.stopped && !t.cut); }   // a column of its verge may stay out, trucks still use it
            if (open && n[0]++ < 120) { r.after(20, poll[0]); return; }
            try {
                String state = "";
                for (ConstructData.Site o : all) { PlotRoads.Road t = d.roads.get("drive:" + o.id); state += t == null ? "none " : t.state + " " + t.why + (t.cut ? "cut " : t.stopped ? "short " : ""); }
                r.check("both drives are laid again after the restart", !open, state);
                int bare = 0, inside = 0, old = 0;
                double worst = 0;
                String spot = " new " + s.x0b + ".." + s.x1b + "," + s.z0b + ".." + s.z1b;
                for (ConstructData.Site o : all) {
                    PlotRoads.Road t = d.roads.get("drive:" + o.id);
                    if (t == null) continue;
                    double last = Double.NaN;
                    for (int i = 0; i + 1 < t.pts.size(); i++) {
                        int[] m = t.pts.get(i), e = t.pts.get(i + 1);
                        double len = Math.max(1, Math.hypot(e[0] - m[0], e[1] - m[1]));
                        for (double k = 0; k <= len; k += 0.5) {
                            int x = (int) Math.floor(m[0] + 0.5 + (e[0] - m[0]) * k / len), z = (int) Math.floor(m[1] + 0.5 + (e[1] - m[1]) * k / len), y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                            if (x >= s.x0b && x <= s.x1b && z >= s.z0b && z <= s.z1b) { inside++; spot += " " + o.id + ":" + i + "/" + t.pts.size() + " " + x + "," + z; }
                            var st = ow.getBlockState(new BlockPos(x, y, z));
                            if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT)) bare++;
                            double top = y + st.getCollisionShape(ow, new BlockPos(x, y, z)).max(net.minecraft.core.Direction.Axis.Y);
                            if (!Double.isNaN(last)) worst = Math.max(worst, Math.abs(top - last));
                            last = top;
                        }
                    }
                }
                for (int[] m : was.pts) if (all.stream().map(o -> d.roads.get("drive:" + o.id)).noneMatch(t -> t != null && PlotRoads.covers(t, m[0], m[1], t.half + 1)) && !PlotRoads.covers(d.roads.get("claim:" + a.id), m[0], m[1], 6)
                        && (m[0] < s.x0b - 3 || m[0] > s.x1b + 3 || m[1] < s.z0b - 3 || m[1] > s.z1b + 3) && all.stream().noneMatch(o -> m[0] >= o.x0b - 4 && m[0] <= o.x1b + 4 && m[1] >= o.z0b - 4 && m[1] <= o.z1b + 4) && PlotRoads.laidBlock(ow.getBlockState(new BlockPos(m[0], ow.getHeight(Heightmap.Types.WORLD_SURFACE, m[0], m[1]) - 1, m[1])))) old++;
                r.check("the new drives go round the building and are paved", bare == 0 && inside == 0, bare + " bare, " + inside + " inside" + spot);
                r.check("a car can drive the new way", worst <= 1.05, worst);
                r.check("the old way is taken up", old == 0, old);
            } finally { gone(d, a, b, all); then.run(); }
        };
        r.after(20, poll[0]);
        return true;
    }

    private static PlotRoads.Plan plan(ServerLevel ow, List<Claim> land, ConstructData.Site b, List<ConstructData.Site> all) {
        PlotRoads.Plan p = PlotRoads.drivePlan(ow, land, all, b);
        for (int i = 0; i < 5000 && !p.step(ow, System.nanoTime() + 3_000_000L); i++) { }
        return p;
    }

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
