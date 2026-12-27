/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.estate.BuildPlan;
import net.indcomplex.estate.Estate;
import net.indcomplex.estate.EstateData;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.HqConfig;
import net.indcomplex.land.PlotRoads;
import net.indcomplex.landsale.Area;
import net.indcomplex.property.Claim;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

public final class Works {
    private Works() {}

    public static final String OFF = "Site works are switched off on this server.";
    static final double LEVEL = 0.90, SOFTEN = 0.45, FILL = 0.30, YARD = 2, FENCE = 5;
    static final long LAMP = 120;
    private static final int LAMP_STEP = 16, MOST_LAMPS = 40, YARD_W = 20, YARD_D = 12;

    public static boolean on() { return Lanes.on("siteworks"); }

    /** One line of the Site works page. why = "" or the reason it cannot be ticked. */
    public record Item(String key, String label, long price, List<Area> rects, boolean done, String why) {}

    private static List<ConstructData.Site> buildingsOn(ServerLevel ow, EstateData.Site site, Claim c) {
        List<ConstructData.Site> out = new ArrayList<>(Estate.buildings(ow, site));
        out.removeIf(b -> !c.contains((b.x0b + b.x1b) / 2, (b.z0b + b.z1b) / 2));
        return out;
    }

    private static Area foot(ConstructData.Site b) {
        return new Area(Math.min(b.x0b, b.x1b), Math.min(b.z0b, b.z1b), Math.max(b.x0b, b.x1b), Math.max(b.z0b, b.z1b));
    }

    private static Area clip(Area a, Claim c) {
        return new Area(Math.max(a.x0(), c.x0), Math.max(a.z0(), c.z0), Math.min(a.x1(), c.x1), Math.min(a.z1(), c.z1));
    }

    /** Square blocks of a that no building stands on: only those are paid for. */
    static long open(Area a, List<Area> feet) {
        long n = (long) Math.max(0, a.x1() - a.x0() + 1) * Math.max(0, a.z1() - a.z0() + 1);
        for (Area f : feet) n -= (long) Math.max(0, Math.min(a.x1(), f.x1()) - Math.max(a.x0(), f.x0()) + 1)
                * Math.max(0, Math.min(a.z1(), f.z1()) - Math.max(a.z0(), f.z0()) + 1);
        return Math.max(0, n);
    }

    private static long price(double blocks, double rate) { return blocks <= 0 ? 0 : Math.max(10, Math.round(blocks * rate / 10) * 10); }

    private static Slot slot(String kind, String key, Area a, long price) {
        Slot s = Campus.ground(kind, a.x0(), a.z0(), a.x1(), a.z1());
        s.piece = key;
        s.price = price;
        return s;
    }

    /** The slots of one item on this claim; empty = nothing to do (all bought, or nothing there). */
    private static List<Slot> slots(ServerLevel ow, EstateData.Site site, Claim c, String item) {
        List<ConstructData.Site> built = buildingsOn(ow, site, c);
        List<Area> feet = built.stream().map(Works::foot).toList();
        Area all = Area.of(c);
        List<Slot> out = new ArrayList<>();
        String key = item + ":" + c.id;
        if (!item.equals("around") && site.bought.contains(key)) return out;
        switch (item) {
            case "level" -> {
                Slot s = slot("level", key, all, price(open(all, feet), LEVEL));
                // beside buildings the plot is brought to their floor
                if (!built.isEmpty()) { int[] y = built.stream().mapToInt(b -> b.floorY).sorted().toArray(); s.floorY = y[y.length / 2]; s.siteId = -1; }
                out.add(s);
            }
            case "around" -> {
                if (site.bought.contains("level:" + c.id)) return out;
                for (ConstructData.Site b : built) {
                    if (!b.done || site.bought.contains("around:" + b.id)) continue;
                    Area l = Estate.lot(b);
                    Area a = clip(new Area(l.x0() - 8, l.z0() - 8, l.x1() + 8, l.z1() + 8), c);
                    Slot s = slot("level", "around:" + b.id, a, price(open(a, feet), LEVEL));
                    s.floorY = b.floorY; s.siteId = b.id;
                    out.add(s);
                }
            }
            case "fill" -> out.add(slot("fill", key, all, price(open(all, feet), FILL)));
            case "smooth" -> out.add(slot("smooth", key, all, price(open(all, feet), SOFTEN)));
            case "yard" -> {
                Spot y = yard(ow, site, c, built);
                if (y != null) {
                    Slot s = slot("parking", key, y.at, price((double) YARD_W * YARD_D, YARD));
                    s.floorY = y.floorY; s.siteId = -1;
                    out.add(s);
                }
            }
            case "fence" -> {
                Area a = new Area(c.x0 + 2, c.z0 + 2, c.x1 - 2, c.z1 - 2);
                Slot s = slot("fence", key, a, price(2.0 * (a.width() + a.depth() - 2), FENCE));
                s.rot = PlotRoads.gateSide(ow, c);
                out.add(s);
            }
            case "lamps" -> {
                for (int[] at : lamps(ow, c, built)) out.add(slot("lamps", key, new Area(at[0], at[1], at[0], at[1]), LAMP));
            }
            default -> {}
        }
        return out;
    }

    record Spot(Area at, int floorY) {}

    /** A free 20 by 12 that lies against a building's front road or a drive, at that road's height, so a car drives straight in. */
    static Spot yard(ServerLevel ow, EstateData.Site site, Claim c, List<ConstructData.Site> built) {
        if (built.isEmpty()) return null;
        List<Area> taken = new ArrayList<>(PlotRoads.driveAreas(ow.getServer(), site.claims));
        for (ConstructData.Site b : built) {
            Area f = foot(b);
            taken.add(new Area(f.x0() - 3, f.z0() - 3, f.x1() + 3, f.z1() + 3));
            taken.add(BuildPlan.strip(Estate.lot(b), b.rot));
            taken.add(BuildPlan.apron(f, b.rot));
        }
        for (int[] a : net.indcomplex.ship.heli.PadBuy.areas(ow.getServer())) taken.add(new Area(a[0], a[1], a[2], a[3]));
        Area door = BuildPlan.strip(Estate.lot(built.get(0)), built.get(0).rot);
        List<Spot> near = new ArrayList<>();
        for (ConstructData.Site b : built) {
            if (!b.done) continue;
            Area s = BuildPlan.strip(Estate.lot(b), b.rot);
            // only a strip that is really paved leads anywhere
            if (!PlotRoads.paved(ow, (s.x0() + s.x1()) / 2, (s.z0() + s.z1()) / 2)) continue;
            for (int x = s.x0() - YARD_W + 4; x <= s.x1() - 3; x += 2) {
                near.add(spot(x, s.z0() - YARD_D, b.floorY));
                near.add(spot(x, s.z1() + 1, b.floorY));
            }
            for (int z = s.z0() - YARD_D + 4; z <= s.z1() - 3; z += 2) {
                near.add(spot(s.x0() - YARD_W, z, b.floorY));
                near.add(spot(s.x1() + 1, z, b.floorY));
            }
        }
        Spot found = closest(near, c, taken, door);
        if (found != null) return found;
        for (ConstructData.Site b : built) {
            List<int[]> route = PlotRoads.route(ow.getServer(), "drive:" + b.id);
            for (int i = 0; i + 1 < route.size(); i++) {
                int[] a = route.get(i), z = route.get(i + 1);
                if (a[2] != z[2]) continue;   // a level stretch of the drive
                int x = a[0], at = a[1], y = a[2] / 2 - 1;
                if (a[0] == z[0]) { near.add(spot(x + 4, at - YARD_D / 2, y)); near.add(spot(x - 3 - YARD_W, at - YARD_D / 2, y)); }
                if (a[1] == z[1]) { near.add(spot(x - YARD_W / 2, at + 4, y)); near.add(spot(x - YARD_W / 2, at - 3 - YARD_D, y)); }
            }
        }
        Spot by = closest(near, c, taken, door);
        return by != null ? by : lawn(ow, c, built, taken);
    }

    /** No paved strip or straight drive to lie against (or no room there): open, even ground against the drive, else beside a building and off the way in. */
    private static Spot lawn(ServerLevel ow, Claim c, List<ConstructData.Site> built, List<Area> taken) {
        List<Area> no = new ArrayList<>(taken);
        List<Area> drives = PlotRoads.driveAreas(ow.getServer(), List.of(c.id));
        if (drives.isEmpty()) for (ConstructData.Site b : built) no.addAll(net.indcomplex.ship.heli.PadBuy.way(ow, c, b));
        List<Spot> all = new ArrayList<>();
        for (ConstructData.Site b : built) {
            if (!b.done) continue;
            for (int x = c.x0 + 3; x <= c.x1 - 2 - YARD_W; x += 2)
                for (int z = c.z0 + 3; z <= c.z1 - 2 - YARD_D; z += 2) all.add(spot(x, z, b.floorY));
        }
        // against the drive when there is one, else against a building; of those, the nearest to the door side
        List<Area> beside = drives.isEmpty() ? built.stream().map(Works::foot).toList() : drives;
        Area front = BuildPlan.apron(foot(built.get(0)), built.get(0).rot);
        all.sort(Comparator.<Spot>comparingDouble(s -> beside.stream().mapToDouble(o -> gap(s.at, o)).min().orElse(0))
                .thenComparingDouble(s -> Math.hypot(s.at.cx() - front.cx(), s.at.cz() - front.cz())));
        for (Spot s : all) if (no.stream().noneMatch(s.at::intersects) && even(ow, s)) return s;
        return null;
    }

    private static double gap(Area a, Area b) {
        return Math.hypot(Math.max(0, Math.max(b.x0() - a.x1(), a.x0() - b.x1())), Math.max(0, Math.max(b.z0() - a.z1(), a.z0() - b.z1())));
    }

    /** Natural, dry ground within 3 blocks of the floor, looked at every 4 blocks. */
    private static boolean even(ServerLevel ow, Spot s) {
        Area a = s.at;
        for (int x = a.x0(); x < a.x1() + 4; x += 4)
            for (int z = a.z0(); z < a.z1() + 4; z += 4) {
                int px = Math.min(x, a.x1()), pz = Math.min(z, a.z1());
                if (!ChunkGate.hasChunk(ow, px >> 4, pz >> 4)) return false;
                int y = ow.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px, pz) - 1;
                BlockState g = ow.getBlockState(new BlockPos(px, y, pz));
                if (Math.abs(y - s.floorY) > 3 || !g.getFluidState().isEmpty() || !net.indcomplex.factions.PlayerThings.natural(g)) return false;
            }
        return true;
    }

    private static Spot spot(int x, int z, int y) { return new Spot(new Area(x, z, x + YARD_W - 1, z + YARD_D - 1), y); }

    private static Spot closest(List<Spot> spots, Claim c, List<Area> taken, Area door) {
        Spot best = null;
        double near = Double.MAX_VALUE;
        for (Spot s : spots) {
            Area a = s.at;
            if (a.x0() < c.x0 + 3 || a.z0() < c.z0 + 3 || a.x1() > c.x1 - 3 || a.z1() > c.z1 - 3) continue;
            double d = Math.hypot(a.cx() - door.cx(), a.cz() - door.cz());
            if (d < near && taken.stream().noneMatch(a::intersects)) { near = d; best = s; }
        }
        return best;
    }

    private static final Set<Block> GROWN = Set.of(Blocks.SUGAR_CANE, Blocks.BAMBOO, Blocks.BAMBOO_SAPLING, Blocks.PUMPKIN, Blocks.MELON, Blocks.CACTUS, Blocks.SWEET_BERRY_BUSH);

    /** A plant somebody may have set: any sapling, cane and the like, or a flower with farmland beside it. */
    public static boolean planted(ServerLevel lv, BlockPos at, BlockState s) {
        if (s.is(BlockTags.SAPLINGS) || GROWN.contains(s.getBlock())) return true;
        if (!s.is(BlockTags.FLOWERS) || s.is(BlockTags.LEAVES)) return false;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, -2, -3), at.offset(3, -1, 3))) if (lv.getBlockState(p).is(Blocks.FARMLAND)) return true;
        return false;
    }

    /** The highest ground in this column that nature (gen) or work done for the owner put there. */
    public static int made(ServerLevel lv, int[] claims, int x, int z, int gen) {
        int top = gen;
        // 042 ground: the levelled strip round a building, also where it reaches onto the plot next door
        for (ConstructData.Site b : ConstructData.get(lv).sites.values()) if (b.tidied) top = Math.max(top, net.indcomplex.construct.GroundWork.filled(b, x, z));
        for (Order o : CampusData.get(lv.getServer()).orders.values()) {
            if (java.util.Arrays.stream(claims).noneMatch(id -> o.on(Claim.Kind.DEED, id))) continue;
            for (Slot s : o.slots) {
                // only ground that was really worked on: not a survey, a waiting order or one cancelled untouched
                if (s.state != Slot.State.DONE && s.cursor == 0 || x < s.x0 || x > s.x1 || z < s.z0 || z > s.z1) continue;
                if (s.kind.equals("smooth")) { if (Work.inBox(o, x, z) && o.gen.length > 0) top = Math.max(top, Work.eased(o, x, z, ChunkGate.sea(lv))); }
                else if (!s.kind.equals("fence") && !s.kind.equals("lamps") && !s.kind.equals("fill")) top = Math.max(top, s.floorY);
            }
        }
        for (ConstructData.Site b : ConstructData.get(lv).sites.values()) {
            if (!b.done || b.wall) continue;
            Area l = Estate.lot(b);
            if (x >= l.x0() - 1 && x <= l.x1() + 1 && z >= l.z0() - 1 && z <= l.z1() + 1) top = Math.max(top, b.floorY);
        }
        return top;
    }

    public static boolean his(ServerLevel lv, int x, int z, int made) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = Ground.top(lv, x, z); y >= made - 8 && y > lv.getMinBuildHeight(); y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (s.isAir()) continue;
            if (s.hasBlockEntity() || planted(lv, q.immutable(), s)) return true;
            if (Ground.soft(s) || s.is(BlockTags.ICE)) continue;
            if (s.is(BlockTags.LOGS)) {
                if (!s.is(BlockTags.OVERWORLD_NATURAL_LOGS) || Ground.tree(lv, q.immutable()).isEmpty()) return true;
                continue;
            }
            if (s.is(BlockTags.LEAVES) || y > made) return true;
        }
        return false;
    }

    /** Every 16 blocks beside the drives and along the road in front of each building. */
    private static List<int[]> lamps(ServerLevel ow, Claim c, List<ConstructData.Site> built) {
        List<Area> no = new ArrayList<>();
        for (ConstructData.Site b : built) {
            Area f = foot(b);
            no.add(f);
            no.add(BuildPlan.apron(f, b.rot));
        }
        List<int[]> out = new ArrayList<>();
        for (ConstructData.Site b : built) {
            List<int[]> route = PlotRoads.route(ow.getServer(), "drive:" + b.id);
            double walked = LAMP_STEP / 2.0;
            for (int i = 0; i + 1 < route.size() && out.size() < MOST_LAMPS; i++) {
                int[] a = route.get(i), z = route.get(i + 1);
                double len = Math.hypot(z[0] - a[0], z[1] - a[1]);
                for (; walked < len; walked += LAMP_STEP) {
                    double ux = (z[0] - a[0]) / len, uz = (z[1] - a[1]) / len;
                    add(out, c, no, (int) Math.round(a[0] + ux * walked - uz * 4), (int) Math.round(a[1] + uz * walked + ux * 4));
                }
                walked -= len;
            }
            Area s = BuildPlan.strip(Estate.lot(b), b.rot);
            boolean alongX = s.width() >= s.depth();
            for (int k = 4; k < (alongX ? s.width() : s.depth()) && out.size() < MOST_LAMPS; k += LAMP_STEP)
                add(out, c, no, alongX ? s.x0() + k : (b.rot & 3) == 1 ? s.x0() - 1 : s.x1() + 1,
                        alongX ? (b.rot & 3) == 2 ? s.z0() - 1 : s.z1() + 1 : s.z0() + k);
        }
        out.removeIf(at -> net.indcomplex.ship.heli.PadBuy.keep(ow.getServer(), at[0], at[1]));
        return out;
    }

    private static void add(List<int[]> out, Claim c, List<Area> no, int x, int z) {
        if (x <= c.x0 || x >= c.x1 || z <= c.z0 || z >= c.z1) return;
        for (Area a : no) if (x >= a.x0() && x <= a.x1() && z >= a.z0() && z <= a.z1()) return;
        for (int[] o : out) if (Math.abs(o[0] - x) < 8 && Math.abs(o[1] - z) < 8) return;
        out.add(new int[]{x, z});
    }

    private static final String[][] ITEMS = {{"fill", "Fill lava and holes"}, {"level", "Level the whole plot"}, {"around", "Level round the buildings"},
            {"smooth", "Soften steep edges"}, {"yard", "Parking yard 20 x 12"}, {"fence", "Fence with gates"}, {"lamps", "Street lamps"}};

    /** The page: every item with the price the order would charge. */
    public static List<Item> quote(ServerLevel ow, EstateData.Site site, Claim c) {
        List<Item> out = new ArrayList<>();
        boolean none = buildingsOn(ow, site, c).stream().noneMatch(b -> b.done);
        for (String[] i : ITEMS) {
            List<Slot> s = slots(ow, site, c, i[0]);
            long total = s.stream().mapToLong(x -> x.price).sum();
            boolean done = site.bought.contains(i[0] + ":" + c.id);
            if (i[0].equals("around")) done = site.bought.contains("level:" + c.id) || !none && s.isEmpty();
            String why = !s.isEmpty() || done ? "" : i[0].equals("yard") ? (none ? "Build something first." : "No free 20 by 12 spot on this piece.")
                    : "Build something first.";
            String label = i[1];
            if (i[0].equals("level") && !s.isEmpty()) label = "Level whole plot, " + depth(ow, c, s.get(0)) + " deep";
            if (i[0].equals("lamps") && !s.isEmpty()) label = s.size() + " street lamps";
            out.add(new Item(i[0], label, total, s.stream().map(x -> new Area(x.x0, x.z0, x.x1, x.z1)).toList(), done, why));
        }
        return out;
    }

    /** The deepest cut or fill of levelling the plot, from a sample of the generator's ground. */
    private static int depth(ServerLevel ow, Claim c, Slot s) {
        List<Integer> y = new ArrayList<>();
        // at most 100 points, however big the plot: the page asks this on every press
        int dx = Math.max(12, (c.x1 - c.x0) / 10 + 1), dz = Math.max(12, (c.z1 - c.z0) / 10 + 1);
        for (int x = c.x0 + 4; x <= c.x1; x += dx) for (int z = c.z0 + 4; z <= c.z1; z += dz) y.add(Ground.gen(ow, x, z));
        if (y.isEmpty()) return 0;
        Collections.sort(y);
        int floor = s.siteId != 0 ? s.floorY : Math.max(y.get(y.size() / 2), net.indcomplex.core.ChunkGate.sea(ow));
        return Math.max(floor - y.get(0), y.get(y.size() - 1) - floor);
    }

    /** A new order in SURVEY state for the ticked items. No money and no block changes until it is confirmed in Sites. */
    public static Outcome survey(ServerPlayer p, int claimId, Collection<String> keys, boolean water) {
        if (!on()) return Outcome.no(OFF);
        if (!Campus.on()) return Outcome.no(HqConfig.OFF);
        Claim c = Campus.claim(p.server, Claim.Kind.DEED, claimId);
        String no = Campus.mayBuild(p, c);
        if (no != null) return Outcome.no(no);
        if (!p.getUUID().equals(c.owner)) return Outcome.no("Only the land owner may order site works.");
        ServerLevel lv = p.server.overworld();
        EstateData.Site site = Estate.siteOf(lv, c);
        if (site == null) return Outcome.no("Site works are done on parcels.");
        if (Campus.fortPending(lv, c.x0, c.z0, c.x1, c.z1)) return Outcome.no("The defense builders have not finished on this ground.");
        List<Catalogue.Firm> firms = Campus.firms();
        if (firms.isEmpty()) return Outcome.no("There is no builder firm on this server.");
        Order o = Campus.open(p, c, firms.get(0), 0);
        o.preset = water ? "works+water" : "works";
        o.x0 = c.x0; o.z0 = c.z0; o.x1 = c.x1; o.z1 = c.z1;
        for (String[] i : ITEMS) {
            if (!keys.contains(i[0]) || i[0].equals("around") && keys.contains("level")) continue;
            o.slots.addAll(slots(lv, site, c, i[0]));
        }
        if (o.slots.isEmpty()) return Outcome.no("Tick something that is not done yet.");
        // only the ground the ticked work touches is surveyed (and a little round it, for easing slopes)
        o.x0 = Math.max(c.x0, o.slots.stream().mapToInt(s -> s.x0).min().getAsInt() - 4);
        o.z0 = Math.max(c.z0, o.slots.stream().mapToInt(s -> s.z0).min().getAsInt() - 4);
        o.x1 = Math.min(c.x1, o.slots.stream().mapToInt(s -> s.x1).max().getAsInt() + 4);
        o.z1 = Math.min(c.z1, o.slots.stream().mapToInt(s -> s.z1).max().getAsInt() + 4);
        o.total = o.slots.stream().mapToLong(s -> s.price).sum();
        o.note = "Ground blocks you placed yourself (dirt, stone) at their natural height look like nature and may be moved. Saplings, cane, pumpkins and the like are left standing.";
        return Campus.store(p, o);
    }

    // ------------------------------------------------------------------ what the builders ask while they work
    /** The survey fixes each slot's height: the buildings' floor, a yard's own middle, else the plot's. */
    static void floor(Order o, Slot s) {
        if (s.siteId != 0) return;
        if (!s.kind.equals("parking")) { s.floorY = o.floorY; return; }
        List<Integer> y = new ArrayList<>();
        for (int x = s.x0; x <= s.x1; x++) for (int z = s.z0; z <= s.z1; z++) y.add(Work.gen(o, x, z));
        Collections.sort(y);
        s.floorY = y.get(y.size() / 2);
    }

    /** The lowest height a level or yard slot cuts this column to; MAX_VALUE = none does. */
    static int cutTo(Order o, int x, int z) {
        int t = Integer.MAX_VALUE;
        for (Slot s : o.slots)
            if ((s.kind.equals("level") || s.kind.equals("parking")) && x >= s.x0 && x <= s.x1 && z >= s.z0 && z <= s.z1) t = Math.min(t, Work.target(o, s, x, z));
        return t;
    }

    /** A lamp that cannot stand is marked, so its price comes back. */
    static int lampColumn(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z) {
        if (PlotRoads.onRoad(lv, x, z) || Work.lamp(lv, o, logs, x, z) == 0) { o.hard.set(Work.index(o, x, z)); return 0; }
        return 7;
    }

    /** What comes back for columns the crew had to leave: the same share of the slot's price. */
    static long share(long price, int skipped, int all) { return all <= 0 ? price : price * Math.min(skipped, all) / all; }

    private static final Set<Block> COVER = Set.of(Blocks.GRASS_BLOCK, Blocks.PODZOL, Blocks.COARSE_DIRT, Blocks.MYCELIUM, Blocks.SAND, Blocks.RED_SAND,
            Blocks.STONE, Blocks.TERRACOTTA, Blocks.SNOW_BLOCK);

    /** What the ground just outside this box is mostly covered with; grass where that cannot be told. */
    public static BlockState cover(ServerLevel lv, int x0, int z0, int x1, int z1) {
        Map<Block, Integer> seen = new HashMap<>();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 32; i++) {
            int along = (i % 8) * 2 + 1, x = x0 + (x1 - x0) * along / 16, z = z0 + (z1 - z0) * along / 16;
            if (i / 8 == 0) z = z0 - 6; else if (i / 8 == 1) z = z1 + 6; else if (i / 8 == 2) x = x0 - 6; else x = x1 + 6;
            if (!net.indcomplex.core.ChunkGate.hasChunk(lv, x >> 4, z >> 4)) continue;
            int y = Ground.top(lv, x, z);
            while (y > lv.getMinBuildHeight() && Ground.soft(lv.getBlockState(q.set(x, y, z)))) y--;
            Block b = lv.getBlockState(q.set(x, y, z)).getBlock();
            if (COVER.contains(b)) seen.merge(b, 1, Integer::sum);
        }
        return seen.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Blocks.GRASS_BLOCK).defaultBlockState();
    }

    /** A wild animal in this box is moved aside; returns whatever still stands there. */
    public static net.minecraft.world.entity.Entity shoo(ServerLevel lv, net.minecraft.world.phys.AABB box) {
        return Ground.clearWay(lv, box, false, box);
    }

    /** A lamp, fence or yard from Site works whose ground a new outline takes. */
    public record Thing(Order o, Slot s) {
        /** Is this block a part of it, as the crew placed it? */
        public boolean is(ServerLevel lv, BlockPos q, BlockState now) {
            if (now.isAir() || now.hasBlockEntity() || q.getX() < s.x0 || q.getX() > s.x1 || q.getZ() < s.z0 || q.getZ() > s.z1) return false;
            if (s.kind.equals("lamps")) {
                int y = Work.base(lv, q.getX(), q.getZ());
                boolean[] hit = {false};
                net.indcomplex.world.Lamps.street((p, b) -> hit[0] |= p.equals(q) && b.getBlock() == now.getBlock(), new BlockPos(s.x0, y + 1, s.z0), net.minecraft.core.Direction.NORTH);
                return hit[0];
            }
            boolean fence = s.kind.equals("fence");
            if (fence && q.getX() != s.x0 && q.getX() != s.x1 && q.getZ() != s.z0 && q.getZ() != s.z1) return false;
            int y = fence ? Work.base(lv, q.getX(), q.getZ()) : s.floorY;
            for (var e : Work.pieces(o, s, q.getX(), q.getZ())) if (y + e.getKey() == q.getY() && e.getValue().getBlock() == now.getBlock()) return true;
            return false;
        }
    }

    public static List<Thing> things(ServerLevel lv, java.util.UUID who, List<Area> boxes) {
        List<Thing> out = new ArrayList<>();
        for (Order o : CampusData.get(lv.getServer()).orders.values()) {
            if (!o.works() || boxes.stream().noneMatch(b -> b.intersects(new Area(o.x0, o.z0, o.x1, o.z1)))) continue;
            Claim c = Campus.claim(lv.getServer(), o.claimKind, o.claimId);
            if (c == null || !c.isMember(who)) continue;
            for (Slot s : o.slots) if (s.state == Slot.State.DONE && (s.kind.equals("lamps") || s.kind.equals("fence") || s.kind.equals("parking"))
                    && boxes.stream().anyMatch(b -> b.intersects(new Area(s.x0, s.z0, s.x1, s.z1)))) out.add(new Thing(o, s));
        }
        return out;
    }

    /** Takes them out of the outlines and pays back what they cost: a lamp whole, of a yard or fence the share that goes. */
    public static long giveWay(ServerLevel lv, List<Thing> things, List<Area> boxes) {
        long sum = 0;
        for (Thing t : things) {
            Slot s = t.s;
            List<int[]> cols = Work.columns(s);
            int gone = 0;
            for (int[] c : cols) {
                if (boxes.stream().noneMatch(b -> b.intersects(new Area(c[0], c[1], c[0], c[1])))) continue;
                boolean any = false;
                List<BlockPos> take = new ArrayList<>();
                int from = s.kind.equals("parking") ? s.floorY : Work.base(lv, c[0], c[1]) + 1;
                for (int y = from; y < from + (s.kind.equals("parking") ? 1 : 8); y++) { BlockPos q = new BlockPos(c[0], y, c[1]); if (t.is(lv, q, lv.getBlockState(q))) take.add(q); }
                for (BlockPos q : take) { lv.setBlock(q, (s.kind.equals("parking") ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), 2 | 16); any = true; }
                if (any) gone++;
            }
            if (gone == 0) continue;
            long back = share(s.price, gone, cols.size());
            Campus.back(lv.getServer(), t.o, back, "Builders: site works taken out for a new building");
            sum += back;
            s.price -= back;
            if (gone < cols.size() && !s.kind.equals("parking")) continue;
            EstateData data = EstateData.get(lv.getServer());
            EstateData.Site site = data.holding(t.o.claimId);
            if (gone >= cols.size()) s.state = Slot.State.SKIPPED;
            if (s.kind.equals("parking") && site != null && site.bought.remove(s.piece)) data.setDirty();
        }
        if (sum > 0) CampusData.get(lv.getServer()).setDirty();
        return sum;
    }

    /** A works slot is over: the skipped share goes back to who paid, and what was done is not sold twice. */
    static void finished(Stepper.Run run, Order o, Slot s, List<int[]> cols) {
        List<Area> feet = new ArrayList<>();
        for (ConstructData.Site b : ConstructData.get(run.lv).sites.values()) if (!b.wall) feet.add(foot(b));
        int all = 0, skipped = 0;
        // the edges of a new yard, and of drives beside ground that has just changed height, are made clean
        if (s.kind.equals("parking")) PlotRoads.yardEdge(run.lv, o.claimId, new Area(s.x0, s.z0, s.x1, s.z1), s.floorY);
        if (s.kind.equals("level") || s.kind.equals("parking") || s.kind.equals("smooth")) PlotRoads.tidy(run.lv, o.claimId);
        for (int[] c : cols) {
            if (feet.stream().anyMatch(f -> c[0] >= f.x0() && c[0] <= f.x1() && c[1] >= f.z0() && c[1] <= f.z1())) continue;
            all++;
            if (Work.kept(o, Work.index(o, c[0], c[1])) || net.indcomplex.ship.heli.PadBuy.keep(run.lv.getServer(), c[0], c[1]) || s.kind.equals("fence") && PlotRoads.onRoad(run.lv, c[0], c[1])) skipped++;
        }
        Campus.back(run.lv.getServer(), o, share(s.price, skipped, all), "Builders: ground left alone, order " + o.id);
        if (skipped >= all) return;
        if (s.kind.equals("parking")) PlotRoads.yardBuilt(run.lv.getServer(), o.claimId, new Area(s.x0, s.z0, s.x1, s.z1));
        EstateData data = EstateData.get(run.lv.getServer());
        EstateData.Site site = data.holding(o.claimId);
        if (site != null && site.bought.add(s.piece)) data.setDirty();
    }
}
