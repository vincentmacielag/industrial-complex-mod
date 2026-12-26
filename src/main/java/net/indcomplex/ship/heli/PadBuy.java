/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship.heli;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.KeepOut;
import net.indcomplex.landsale.Area;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.ShipData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

public final class PadBuy {
    private PadBuy() {}

    /** pad 13 x 13 plus 2 around; 3 in from the plot's edge */
    public static final int HALF = 8, EDGE = 3, NEED = 2 * (HALF + EDGE) + 1;
    /** the most the ground under one pad may differ in height, and what one block of cut or fill costs */
    static final int MAX_SLOPE = 8, PER_BLOCK = 2;
    /** the self-check builds its hills above the world generator's ground */
    public static boolean testAnyHeight;   // 042: also set by the air defense check

    /** base = centre block of the deck (null = none), work = the price of levelling on top of the pad, why = the reason there is none */
    public record Quote(BlockPos base, long work, String why) {}

    // ------------------------------------------------------------------ what a pad keeps for itself (site works, drives, builders)
    /** {x0, z0, x1, z1} of every pad, pad under construction, roof pad and flight terminal */
    public static List<int[]> areas(MinecraftServer sv) {
        List<int[]> out = new ArrayList<>();
        ShipData d = ShipData.get(sv);
        for (ShipData.Pad p : d.pads) add(out, BlockPos.of(p.pos()), HALF);
        for (long p : d.lotPads.values()) add(out, BlockPos.of(p), 11);
        FlightData f = FlightData.get(sv);
        for (FlightData.Build b : f.builds.values()) add(out, BlockPos.of(b.base()), HALF);
        for (FlightData.Site s : f.sites.values()) if (s.terminal()) add(out, BlockPos.of(s.pos()), 1);
        out.addAll(net.indcomplex.airdef.AirSpots.areas(sv));   // 042 airdef: radars and launchers that stand
        return out;
    }
    private static void add(List<int[]> out, BlockPos p, int r) { out.add(new int[]{p.getX() - r, p.getZ() - r, p.getX() + r, p.getZ() + r}); }
    /** areas() without the roof pads of park lots: what a drive or plot road has to go round. */
    public static List<int[]> groundAreas(MinecraftServer sv) {
        List<int[]> out = areas(sv), roof = new ArrayList<>();
        for (long p : ShipData.get(sv).lotPads.values()) add(roof, BlockPos.of(p), 11);
        out.removeIf(a -> roof.stream().anyMatch(b -> java.util.Arrays.equals(a, b)));
        return out;
    }

    // ------------------------------------------------------------------ the way in to a building
    private static final int WAY = 26;

    /** The ground in front of a building's door and the line from there to the plot road: nothing is offered there. */
    public static List<Area> way(ServerLevel lv, Claim c, ConstructData.Site b) {
        Area f = net.indcomplex.estate.Estate.footprint(b);
        int cx = (f.x0() + f.x1()) / 2, cz = (f.z0() + f.z1()) / 2, dx, dz;
        List<Area> out = new ArrayList<>();
        switch (b.rot & 3) {
            case 1 -> { out.add(new Area(f.x0() - WAY, f.z0() - 4, f.x0() - 1, f.z1() + 4)); dx = f.x0() - 4; dz = cz; }
            case 2 -> { out.add(new Area(f.x0() - 4, f.z0() - WAY, f.x1() + 4, f.z0() - 1)); dx = cx; dz = f.z0() - 4; }
            case 3 -> { out.add(new Area(f.x1() + 1, f.z0() - 4, f.x1() + WAY, f.z1() + 4)); dx = f.x1() + 4; dz = cz; }
            default -> { out.add(new Area(f.x0() - 4, f.z1() + 1, f.x1() + 4, f.z1() + WAY)); dx = cx; dz = f.z1() + 4; }
        }
        List<int[]> road = net.indcomplex.land.PlotRoads.points("claim:" + c.id);
        int[] to = road.isEmpty() ? net.indcomplex.land.PlotRoads.gate(lv, c) : road.get(0);
        int n = Math.max(1, (int) (Math.hypot(to[0] - dx, to[1] - dz) / 4));
        for (int i = 0; i <= n; i++) {
            int x = dx + (to[0] - dx) * i / n, z = dz + (to[1] - dz) * i / n;
            out.add(new Area(x - 5, z - 5, x + 5, z + 5));
        }
        return out;
    }

    /** 0 = behind or beside the buildings, 1 = in front of one or hard against a wall, 2 = on the way in. */
    private static int tier(int x, int z, List<ConstructData.Site> built, List<Area> ways) {
        Area pad = new Area(x - HALF - 1, z - HALF - 1, x + HALF + 1, z + HALF + 1);
        if (ways.stream().anyMatch(pad::intersects)) return 2;
        for (ConstructData.Site b : built) {
            Area f = net.indcomplex.estate.Estate.footprint(b);
            if (new Area(f.x0() - 4, f.z0() - 4, f.x1() + 4, f.z1() + 4).intersects(pad)) return 1;
            boolean front = switch (b.rot & 3) { case 1 -> x < f.x0(); case 2 -> z < f.z0(); case 3 -> x > f.x1(); default -> z > f.z1(); };
            if (front) return 1;
        }
        return 0;
    }

    public static boolean overlaps(MinecraftServer sv, int x0, int z0, int x1, int z1) {
        for (int[] a : areas(sv)) if (a[0] <= x1 && a[2] >= x0 && a[1] <= z1 && a[3] >= z0) return true;
        return false;
    }
    public static boolean keep(MinecraftServer sv, int x, int z) { return overlaps(sv, x, z, x, z); }

    // ------------------------------------------------------------------ the holding
    /** This claim and every piece of the same owner (and company) that touches it, through each other. Park lots stand alone. */
    public static List<Claim> holding(PropertyData pd, Claim c) {
        List<Claim> out = new ArrayList<>();
        out.add(c);
        if (c.kind == Claim.Kind.LOT || c.owner == null) return out;
        List<Claim> pool = new ArrayList<>(pd.deeds);
        pool.addAll(pd.exts);
        pool.removeIf(o -> o == c || !c.owner.equals(o.owner) || !c.biz.equals(o.biz));
        for (int i = 0; i < out.size(); i++) {
            Claim a = out.get(i);
            for (Iterator<Claim> it = pool.iterator(); it.hasNext(); ) {
                Claim o = it.next();
                int gx = Math.max(o.x0 - a.x1, a.x0 - o.x1), gz = Math.max(o.z0 - a.z1, a.z0 - o.z1);
                if (gx <= 1 && gz <= 1 && (gx <= 0 || gz <= 0)) { out.add(o); it.remove(); }
            }
        }
        return out;
    }
    public static boolean covered(List<Claim> hold, int x0, int z0, int x1, int z1) {
        for (Claim c : hold) if (c.x0 <= x0 && c.x1 >= x1 && c.z0 <= z0 && c.z1 >= z1) return true;
        if (hold.size() == 1) return false;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean in = false;
            for (Claim c : hold) if (c.contains(x, z)) { in = true; break; }
            if (!in) return false;
        }
        return true;
    }

    /** The skip-th spot (spots do not overlap): flat ones first, nearest the plot road, else nearest the player. */
    public static Quote quote(ServerLevel lv, Claim c, BlockPos near, int skip) {
        if (c.kind == Claim.Kind.LOT) return no("Park lots have no open ground for one: the building fills the lot. Factory and complex lots come with a roof pad; to build your own, buy a parcel of land of at least " + NEED + " x " + NEED + " (Sites).");
        Found f = search(lv, c, near, skip, null);
        return f.spots.isEmpty() ? no(f.why) : f.spots.get(skip % f.spots.size());
    }

    /** 042 airdef: spots in the order they are offered, at least skip + 1 when there are that many; empty = why says why */
    public record Found(List<Quote> spots, String why) {}

    /** The search behind quote(). avoid = centres of places already given out: nothing is found that touches one (null = the helipad search as it always was). */
    public static Found search(ServerLevel lv, Claim c, BlockPos near, int skip, List<BlockPos> avoid) {
        List<Claim> hold = holding(PropertyData.get(lv), c);
        int gap = avoid == null ? 2 * HALF : 2 * HALF + 1;   // pads may share an edge, numbered places may not
        int hx0 = c.x0, hz0 = c.z0, hx1 = c.x1, hz1 = c.z1;
        for (Claim o : hold) { hx0 = Math.min(hx0, o.x0); hz0 = Math.min(hz0, o.z0); hx1 = Math.max(hx1, o.x1); hz1 = Math.max(hz1, o.z1); }
        if (hx1 - hx0 + 1 < NEED || hz1 - hz0 + 1 < NEED) return new Found(List.of(), "This plot is too small for a helipad (it needs " + NEED + " x " + NEED + " blocks of your land in one piece). Buy the land next to it (touching pieces count together) or a bigger parcel (Sites).");
        List<int[]> road = net.indcomplex.land.PlotRoads.points("claim:" + c.id);
        int ax = road.isEmpty() ? near.getX() : road.get(0)[0], az = road.isEmpty() ? near.getZ() : road.get(0)[1];
        List<int[]> at = new ArrayList<>();
        for (int x = hx0 + HALF + EDGE; x <= hx1 - HALF - EDGE; x += 4)
            for (int z = hz0 + HALF + EDGE; z <= hz1 - HALF - EDGE; z += 4) at.add(new int[]{x, z});
        // away from doors first, then in front, the way in last; beside a building, the nearer to it the better
        List<ConstructData.Site> built = new ArrayList<>(ConstructData.get(lv).sites.values());
        built.removeIf(b -> b.wall || hold.stream().noneMatch(h -> h.contains((b.x0b + b.x1b) / 2, (b.z0b + b.z1b) / 2)));
        List<Area> ways = new ArrayList<>();
        for (ConstructData.Site b : built) ways.addAll(way(lv, c, b));
        at.sort(Comparator.<int[]>comparingInt(a -> tier(a[0], a[1], built, ways)).thenComparingLong(a -> built.isEmpty()
                ? (long) (a[0] - ax) * (a[0] - ax) + (long) (a[1] - az) * (a[1] - az)
                : built.stream().mapToLong(b -> { long x = a[0] - (b.x0b + b.x1b) / 2, z = a[1] - (b.z0b + b.z1b) / 2; return x * x + z * z; }).min().getAsLong()));
        Around around = around(lv, hold, hx0, hz0, hx1, hz1);
        List<Quote> flat = new ArrayList<>(), hilly = new ArrayList<>(), ranked = new ArrayList<>();
        int rank = -1;
        Map<Long, Integer> made = new HashMap<>();
        Map<String, Integer> why = new HashMap<>();
        int tried = 0;
        for (int[] a : at) {
            int t = tier(a[0], a[1], built, ways);
            if (t != rank) {
                ranked.addAll(flat); ranked.addAll(hilly); flat.clear(); hilly.clear();
                if (ranked.size() > skip) return new Found(ranked, "");
                rank = t;
            }
            if (java.util.stream.Stream.of(ranked, flat, hilly).flatMap(List::stream).anyMatch(q -> Math.abs(q.base.getX() - a[0]) < gap && Math.abs(q.base.getZ() - a[1]) < gap)) continue;
            if (avoid != null && avoid.stream().anyMatch(q -> Math.abs(q.getX() - a[0]) < gap && Math.abs(q.getZ() - a[1]) < gap)) continue;   // 042 airdef
            if (++tried > 2500) break;
            Quote q = check(lv, c, hold, a[0], a[1], around, made, ranked.size() + hilly.size() <= skip);
            if (q.base == null) { why.merge(q.why, 1, Integer::sum); continue; }
            (q.work == 0 ? flat : hilly).add(q);
            if (q.work == 0 && ranked.size() + flat.size() > skip) { ranked.addAll(flat); return new Found(ranked, ""); }
        }
        ranked.addAll(flat);
        ranked.addAll(hilly);
        if (!ranked.isEmpty()) return new Found(ranked, "");
        String most = why.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("No open ground was found.");
        return new Found(List.of(), "No free spot: " + most);
    }

    /** what is looked up once for a whole plot: road pieces near it, open building orders, wall columns not yet laid */
    private record Around(List<int[][]> roads, List<int[]> orders, Set<Long> walls, List<Area> drives, Map<Long, Integer> ground, List<int[]> units) {}

    private static Around around(ServerLevel lv, List<Claim> hold, int x0, int z0, int x1, int z1) {
        List<int[][]> roads = new ArrayList<>();
        for (List<int[]> road : net.indcomplex.land.PlotRoads.all().values())
            for (int i = 1; i < road.size(); i++) {
                int[] a = road.get(i - 1), b = road.get(i);
                if (Math.max(a[0], b[0]) >= x0 - 4 && Math.min(a[0], b[0]) <= x1 + 4 && Math.max(a[1], b[1]) >= z0 - 4 && Math.min(a[1], b[1]) <= z1 + 4) roads.add(new int[][]{a, b});
            }
        // a building is only listed as standing once it is finished: paid orders still going up count too
        List<int[]> orders = new ArrayList<>();
        for (var o : net.indcomplex.campus.CampusData.get(lv.getServer()).orders.values()) {
            if (!o.open()) continue;
            orders.add(new int[]{o.x0, o.z0, o.x1, o.z1});
            for (var s : o.slots) orders.add(new int[]{s.x0, s.z0, s.x1, s.z1});
        }
        Set<Long> walls = new HashSet<>();
        for (BlockPos p : net.indcomplex.fort.FortOrders.pending(lv, x0, z0, x1, z1)) walls.add(BlockPos.asLong(p.getX(), 0, p.getZ()));
        return new Around(roads, orders, walls, new ArrayList<>(net.indcomplex.land.PlotRoads.driveAreas(lv.getServer(), hold.stream().map(h -> h.id).toList())), new HashMap<>(), net.indcomplex.airdef.AirSpots.areas(lv.getServer()));
    }

    /** Everything that has to be true for the 17 x 17 centred on x, z. */
    public static Quote check(ServerLevel lv, Claim c, int x, int z) {
        return check(lv, c, holding(PropertyData.get(lv), c), x, z, around(lv, holding(PropertyData.get(lv), c), x - HALF, z - HALF, x + HALF, z + HALF), new HashMap<>(), true);
    }

    /** 042 airdef: the same for several centres of one holding; what lies around them is looked up once. */
    public static List<Quote> checkAll(ServerLevel lv, Claim c, List<BlockPos> at) {
        List<Claim> hold = holding(PropertyData.get(lv), c);
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : at) { x0 = Math.min(x0, p.getX() - HALF); z0 = Math.min(z0, p.getZ() - HALF); x1 = Math.max(x1, p.getX() + HALF); z1 = Math.max(z1, p.getZ() + HALF); }
        List<Quote> out = new ArrayList<>();
        if (at.isEmpty()) return out;
        Around around = around(lv, hold, x0, z0, x1, z1);
        Map<Long, Integer> made = new HashMap<>();
        for (BlockPos p : at) out.add(check(lv, c, hold, p.getX(), p.getZ(), around, made, true));
        return out;
    }

    private static Quote check(ServerLevel lv, Claim c, List<Claim> hold, int x, int z, Around around, Map<Long, Integer> made, boolean level) {
        int x0 = x - HALF, x1 = x + HALF, z0 = z - HALF, z1 = z + HALF;
        if (!covered(hold, x0 - EDGE, z0 - EDGE, x1 + EDGE, z1 + EDGE)) return no("it has to be 3 blocks inside your land.");
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++)
            if (!ChunkGate.hasChunk(lv, cx, cz)) return no("stand on the plot so the ground can be looked at.");
        PropertyData pd = PropertyData.get(lv);
        List<Claim> others = new ArrayList<>(pd.deeds);
        others.addAll(pd.exts);
        if (pd.parkState != PropertyData.STATE_NONE) others.addAll(pd.lots.values());
        for (Claim o : others) if (!hold.contains(o) && o.x0 <= x1 && o.x1 >= x0 && o.z0 <= z1 && o.z1 >= z0) return no("another claim is in the way.");
        for (ConstructData.Site s : ConstructData.get(lv).sites.values())
            if (s.x0b <= x1 && s.x1b >= x0 && s.z0b <= z1 && s.z1b >= z0) return no("a building is in the way.");
        if (KeepOut.onRoad(x0, z0, x1, z1)) return no("a road or rail line runs there.");
        for (int[][] r : around.roads) if (near(r[0], r[1], x0 - 4, z0 - 4, x1 + 4, z1 + 4)) return no("the plot road runs there.");
        for (Area a : around.drives)
            if (a.x0() <= x1 && a.x1() >= x0 && a.z0() <= z1 && a.z1() >= z0) return no("a drive runs there.");
        for (int[] o : around.orders) if (o[0] <= x1 && o[2] >= x0 && o[1] <= z1 && o[3] >= z0) return no("a building order is still open there.");
        if (!around.walls.isEmpty()) for (int bx = x0; bx <= x1; bx++) for (int bz = z0; bz <= z1; bz++)
            if (around.walls.contains(BlockPos.asLong(bx, 0, bz))) return no("a wall is still being built there.");
        if (Hooks.planned(new BoundingBox(x0, -64, z0, x1, 320, z1))) return no("that ground is planned for something else.");
        for (ShipData.Pad p : ShipData.get(lv.getServer()).pads) {
            BlockPos b = BlockPos.of(p.pos());
            if (Math.abs(b.getX() - x) < 2 * HALF && Math.abs(b.getZ() - z) < 2 * HALF) return no("another helipad is there.");
        }
        for (FlightData.Build b : FlightData.get(lv.getServer()).builds.values()) {
            BlockPos at = BlockPos.of(b.base());
            if (Math.abs(at.getX() - x) < 2 * HALF && Math.abs(at.getZ() - z) < 2 * HALF) return no((net.indcomplex.airdef.AirSpots.ours(b.kind()) ? "an air defense unit" : "a helipad") + " is being built there.");
        }
        for (int[] a : around.units)
            if (a[0] <= x1 && a[2] >= x0 && a[1] <= z1 && a[3] >= z0) return no(a.length > 4 ? "a guard has his place at a door there." : "an air defense unit stands there.");
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, top = Integer.MIN_VALUE, w = 2 * HALF + 1;
        int[] ground = new int[w * w];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int bx = x0; bx <= x1; bx++) for (int bz = z0; bz <= z1; bz++) {
            int gx = bx, gz = bz;   // spots overlap: each column is looked up once per search
            int y = around.ground.computeIfAbsent(BlockPos.asLong(bx, 0, bz), key -> ground(lv, gx, gz));
            BlockState g = lv.getBlockState(m.set(bx, y, bz));
            if (!natural(g) && !net.indcomplex.airdef.AirSpots.oldStand(g, bx - x, bz - z)) return no("something stands or was built there (" + g.getBlock().getName().getString() + ").");
            ground[(bx - x0) * w + bz - z0] = y;
            lo = Math.min(lo, y); hi = Math.max(hi, y);
            if (Math.abs(bx - x) <= 6 && Math.abs(bz - z) <= 6) top = Math.max(top, y);
        }
        boolean flat = hi - lo <= 2;
        int deck = top;
        long work = 0;
        if (!flat) {
            if (!level) return no("the ground is not flat enough.");
            if (hi - lo > MAX_SLOPE) return no("the ground is too steep to level (more than " + MAX_SLOPE + " blocks up and down).");
            if (net.indcomplex.land.PlotLand.never(new BoundingBox(x0 - 4, -64, z0 - 4, x1 + 4, 320, z1 + 4))) return no("the ground is not flat, and no crew digs on this plot.");
            int[] sorted = ground.clone();
            Arrays.sort(sorted);
            deck = sorted[sorted.length / 2];
            int[] ids = hold.stream().mapToInt(h -> h.id).toArray();
            for (int bx = x0; bx <= x1; bx++) for (int bz = z0; bz <= z1; bz++) {
                int y = ground[(bx - x0) * w + bz - z0];
                work += Math.abs(y - deck);
                if (y <= deck) continue;
                for (int k = deck + 1; k <= y; k++) {
                    BlockState s = lv.getBlockState(m.set(bx, k, bz));
                    if (!soft(s) && !natural(s)) return no("something stands or was built there (" + s.getBlock().getName().getString() + ").");
                }
                int fx = bx, fz = bz;
                if (!testAnyHeight && y > made.computeIfAbsent(BlockPos.asLong(bx, 0, bz), key -> net.indcomplex.campus.Works.made(lv, ids, fx, fz, net.indcomplex.campus.PadGround.gen(lv, fx, fz))) + 1)
                    return no("earth is piled above the natural height there; it may be yours, so it is not dug away.");
            }
            work = Math.max(10, (work * PER_BLOCK + 9) / 10 * 10);
        }
        // the pad fills hollows below it with stone: nothing may be hidden there
        for (int bx = x - 6; bx <= x + 6; bx++) for (int bz = z - 6; bz <= z + 6; bz++)
            for (int y = Math.min(deck - 1, ground[(bx - x0) * w + bz - z0]); y >= deck - 12; y--) {
                BlockState s = lv.getBlockState(m.set(bx, y, bz));
                if (s.isSolid() && !s.is(Blocks.SNOW)) break;
                if (!s.isAir() && !soft(s)) return no("something is under the ground there.");
            }
        return new Quote(new BlockPos(x, deck, z), work, "");
    }

    /** the ground of this column: under wild plants, snow and wild trees */
    static int ground(ServerLevel lv, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        for (; y > lv.getMinBuildHeight(); y--) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (soft(s) || net.indcomplex.campus.PadGround.wildLeaves(s)) continue;
            if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS) && !net.indcomplex.campus.PadGround.tree(lv, m.immutable()).isEmpty()) continue;
            break;
        }
        return y;
    }

    private static Quote no(String why) { return new Quote(null, 0, why); }

    /** wild plants and snow: may be cleared */
    static boolean soft(BlockState s) {
        return s.isAir() || s.getFluidState().isEmpty() && (s.canBeReplaced() || s.is(BlockTags.SMALL_FLOWERS) || s.is(BlockTags.TALL_FLOWERS));
    }
    static boolean natural(BlockState s) {
        return s.getFluidState().isEmpty() && (s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK));
    }
    private static boolean near(int[] a, int[] b, int x0, int z0, int x1, int z1) {
        int n = Math.max(1, Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])) / 2);
        for (int i = 0; i <= n; i++) {
            int x = a[0] + (b[0] - a[0]) * i / n, z = a[1] + (b[1] - a[1]) * i / n;
            if (x >= x0 && x <= x1 && z >= z0 && z <= z1) return true;
        }
        return false;
    }

    /** Where the terminal goes beside a pad: free spot just off the deck, else a corner of the deck; inside the claim. null = none. */
    public static BlockPos terminalSpot(ServerLevel lv, Claim c, BlockPos landing) {
        int[][] at = {{7, 0}, {-7, 0}, {0, 7}, {0, -7}, {7, 4}, {-7, 4}, {6, 6}, {-6, 6}, {6, -6}, {-6, -6}};
        for (int[] a : at) for (int dy : new int[]{0, -1, 1}) {
            BlockPos p = landing.offset(a[0], dy, a[1]);
            if (c.contains(p.getX(), p.getZ()) && lv.getBlockState(p).isAir() && lv.getBlockState(p.above()).isAir()
                    && lv.getBlockState(p.below()).isFaceSturdy(lv, p.below(), net.minecraft.core.Direction.UP)) return p;
        }
        return null;
    }
}
