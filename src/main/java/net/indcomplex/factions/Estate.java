/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.IndComplex;
import net.indcomplex.property.Claim;
import net.indcomplex.property.LotPrice;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Lamps;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.Sites;
import net.indcomplex.world.SpawnRoads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

public final class Estate {
    private Estate() {}
    static final int VERSION = 1, PAD = Towns.SIZE, IN = Towns.INSET;
    private static final BlockState MARK = Blocks.GRASS_BLOCK.defaultBlockState();

    static String templateNation(String n) { return net.indcomplex.world.NationArt.landmarks(n); }
    /** The finished workshop lot and where its design stands, in the core's cells (constants: the build's lot check reads them). */
    public static final int LOT_X0 = 38, LOT_Z0 = 3, LOT_X1 = 68, LOT_Z1 = 30, LOT_H = 20, AT_X = 38, AT_Z = 4;
    static boolean has(String nation) { return Arch.landmarkSize("workshops", templateNation(nation)) != null; }

    /** Positions of the FOR SALE boards, core coordinates, in lot order (factory, workshop, plots). */
    private static final int[][] BOARDS = {{19, 30}, {42, 31}};

    /** The dark name panel on each workshop front: its first and last cell, measured from the template label's x. */
    private static final Map<String, int[]> PANEL = Map.of("brinehold", new int[]{-4, 5}, "ironhaven", new int[]{-5, 5}, "kaldera", new int[]{-3, 4},
            "ostmark", new int[]{-4, 5}, "red_mesa", new int[]{-4, 5}, "saltmarsh", new int[]{-3, 4}, "sunreach", new int[]{-5, 6},
            "tarnfell", new int[]{-5, 6}, "valemont", new int[]{-6, 6}, "verdant", new int[]{-5, 5});
    public static int[] panel(String nation) { return PANEL.get(templateNation(nation)); }
    private static final Map<String, net.indcomplex.world.Canvas.Label> UNSOLD = new HashMap<>();
    /** The workshop's own label (unsold word, colour, place in the core); null without a template. */
    public static net.indcomplex.world.Canvas.Label unsold(String nation) {
        return UNSOLD.computeIfAbsent(templateNation(nation), t -> {
            Arch.Placed r = has(t) ? Arch.landmark((x, y, z, s) -> { }, "workshops", t, 38, 0, 4, Direction.SOUTH) : null;
            return r == null || r.labels().isEmpty() ? null : r.labels().get(0);
        });
    }
    /** The workshop lot remembers the two end cells of its front panel (claim signs); PropertyExt writes the name over them. */
    private static void nameBoard(PropertyData d, String key, Canvas c0, String nation) {
        var l = unsold(nation);
        int[] p = PANEL.get(templateNation(nation));
        if (l == null || p == null) return;
        for (Claim q : d.exts) if (q.key.equals(key)) {
            q.signs.clear();
            for (int dx : p) q.signs.add(c0.pos(IN + (int) Math.floor(l.x() + dx), (int) Math.floor(l.y()), IN + (int) Math.floor(l.z())).asLong());
            d.setDirty();
        }
    }

    // ------------------------------------------------------------------ new worlds
    static void build(Canvas c0, String nation) {
        List<net.indcomplex.world.Canvas.Label> labels = draw(c0, nation, MARK);
        int cx = c0.wx + PAD / 2, cz = c0.wz + PAD / 2, y = c0.wy;
        List<BlockPos> boards = boards(c0);
        c0.after.add(() -> {
            if (!(c0.lv instanceof ServerLevel lv)) return;
            matchGround(lv, c0.wx, y, c0.wz);
            for (var l : labels) Sites.label(lv, l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
            SafeSwap.done(lv, "estate_" + nation + "_" + cx + "_" + cz, VERSION);
            roads(lv, c0, nation, cx, cz, false);
            // the lots are registered just after this job: move their boards once they exist
            lv.getServer().tell(new TickTask(lv.getServer().getTickCount() + 40, () -> {
                PropertyData d = PropertyData.get(lv);
                for (int i = 0; i < boards.size(); i++) board(d, nation + "_" + cx + "_" + cz + "_" + i, boards.get(i));
                nameBoard(d, nation + "_" + cx + "_" + cz + "_1", c0, nation);
            }));
        });
    }

    private static List<BlockPos> boards(Canvas c0) {
        List<BlockPos> o = new ArrayList<>();
        for (int[] b : BOARDS) o.add(c0.pos(IN + b[0], 1, IN + b[1]));
        for (int i = 0; i < 5; i++) {   // the pad lots say where their own board stands
            BlockPos b = net.indcomplex.property.PadLots.board(3 + 14 * i, 44, 12, 12, Direction.NORTH);
            o.add(c0.pos(IN + b.getX(), b.getY(), IN + b.getZ()));
        }
        return o;
    }
    private static void board(PropertyData d, String key, BlockPos at) {
        for (Claim q : d.exts) if (q.key.equals(key) && q.owner == null) { q.signPos = at.asLong(); q.presetSign = true; q.signPlaced = false; d.setDirty(); }
    }
    private static void roads(ServerLevel lv, Canvas c0, String nation, int cx, int cz, boolean lived) {
        int i = 0;
        for (int x : new int[]{-1, PAD}) {
            BlockPos p = c0.pos(x, 0, IN + 35);
            var road = new net.indcomplex.world.Blend.Road("estate_" + nation + "_" + cx + "_" + cz + "_" + (i++), p.getX(), p.getY(), p.getZ(), 80).width(7);
            net.indcomplex.world.Blend.queueRoad(lv, lived ? road.careful(cx, cz, PAD / 2)
                    : road.avoid((ax, az) -> Math.abs(ax - cx) <= PAD / 2 && Math.abs(az - cz) <= PAD / 2));
        }
    }

    // ------------------------------------------------------------------ the drawing
    private record Look(BlockState wall, BlockState cap, BlockState pave, BlockState path) {}
    private static Look look(String n) {
        BlockState gravel = Blocks.GRAVEL.defaultBlockState();
        return switch (n) {
            case "valemont" -> new Look(Blocks.SANDSTONE_WALL.defaultBlockState(), Blocks.SMOOTH_QUARTZ.defaultBlockState(), Blocks.SMOOTH_SANDSTONE.defaultBlockState(), gravel);
            case "red_mesa" -> new Look(Blocks.MUD_BRICK_WALL.defaultBlockState(), Blocks.MUD_BRICKS.defaultBlockState(), Blocks.PACKED_MUD.defaultBlockState(), Blocks.PACKED_MUD.defaultBlockState());
            case "ironhaven" -> new Look(Blocks.COBBLESTONE_WALL.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(), gravel);
            case "tarnfell" -> new Look(Blocks.STONE_BRICK_WALL.defaultBlockState(), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(), gravel);
            case "kaldera" -> new Look(Blocks.DEEPSLATE_TILE_WALL.defaultBlockState(), Blocks.DARK_OAK_LOG.defaultBlockState(), Blocks.POLISHED_ANDESITE.defaultBlockState(), gravel);
            case "verdant" -> new Look(Blocks.BRICK_WALL.defaultBlockState(), Blocks.BRICKS.defaultBlockState(), Blocks.BRICKS.defaultBlockState(), Blocks.COARSE_DIRT.defaultBlockState());
            case "brinehold" -> new Look(Blocks.SPRUCE_FENCE.defaultBlockState(), Blocks.STRIPPED_OAK_LOG.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(), gravel);
            case "saltmarsh" -> new Look(Blocks.MANGROVE_FENCE.defaultBlockState(), Blocks.STRIPPED_MANGROVE_LOG.defaultBlockState(), Blocks.MUD_BRICKS.defaultBlockState(), Blocks.PACKED_MUD.defaultBlockState());
            default -> new Look(Blocks.STONE_BRICK_WALL.defaultBlockState(), Blocks.POLISHED_ANDESITE.defaultBlockState(), Blocks.POLISHED_ANDESITE.defaultBlockState(), gravel);
        };
    }

    /** Draws the whole quarter on the 104 pad canvas and adds the lots and guards to it. Returns the facade lettering in world coordinates. */
    static List<net.indcomplex.world.Canvas.Label> draw(Canvas c0, String nation, BlockState ground) {
        K.curNation = nation;
        K.ground(c0, 0, 0, PAD - 1, PAD - 1, ground);
        c0.fill(0, 1, 0, PAD - 1, 1, PAD - 1, B.AIR);
        Canvas c = c0.sub(IN, IN, Towns.CORE, Towns.CORE);
        Look lk = look(nation);
        List<net.indcomplex.world.Canvas.Label> labels = new ArrayList<>();
        // the street, right across the pad, with sidewalks, centre dashes and lamps
        c0.fill(0, 0, IN + 34, PAD - 1, 0, IN + 37, net.indcomplex.world.Blend.ASPHALT);
        for (int x = 1; x < PAD - 3; x += 6) c0.fill(x, 0, IN + 36, x + 2, 0, IN + 36, net.indcomplex.world.Blend.LINE);
        c0.fill(0, 0, IN + 33, PAD - 1, 0, IN + 33, net.indcomplex.world.Blend.WALK);
        c0.fill(0, 0, IN + 38, PAD - 1, 0, IN + 38, net.indcomplex.world.Blend.WALK);
        for (int x : new int[]{6, 22, 38, 76, 92}) lamp(c0, x, IN + 32, Direction.SOUTH);
        for (int x : new int[]{14, 30, 46, 70, 86}) lamp(c0, x, IN + 39, Direction.NORTH);

        // ---- lot 0: the factory plot (bare land, walled, gate to the street)
        c.fill(2, 0, 4, 33, 0, 29, lk.path);
        c.fill(3, 0, 5, 32, 0, 28, ground);   // bare land in the land's own ground, a 1-wide border inside the wall
        c.fill(16, 0, 24, 19, 0, 28, lk.path);   // track in from the gate
        for (int x = 2; x <= 33; x++) { c.set(x, 1, 4, lk.wall); if (x < 14 || x > 21) c.set(x, 1, 29, lk.wall); }
        for (int z = 4; z <= 29; z++) { c.set(2, 1, z, lk.wall); c.set(33, 1, z, lk.wall); }
        for (int[] p : new int[][]{{2, 4}, {17, 4}, {33, 4}, {2, 17}, {33, 17}, {2, 29}, {13, 29}, {22, 29}, {33, 29}}) { c.fill(p[0], 1, p[1], p[0], 2, p[1], lk.cap); c.set(p[0], 3, p[1], Lamps.flood(Direction.UP)); }
        c.fill(14, 0, 30, 21, 0, 32, lk.pave);
        for (int[] s : new int[][]{{5, 25}, {6, 25}, {5, 26}, {28, 8}}) c.set(s[0], 1, s[1], Blocks.BARREL.defaultBlockState());
        c.fill(27, 1, 25, 30, 1, 26, Blocks.SPRUCE_SLAB.defaultBlockState()); c.fill(27, 1, 9, 29, 2, 10, Blocks.BRICKS.defaultBlockState());
        lot(c, "factory", 2, 4, 33, 29, 10, LotPrice.of(nation, "factory", 32 * 26, LotPrice.LAND));

        // ---- lot 1: the finished workshop, front to the street
        c.fill(36, 0, 3, 69, 0, 32, lk.pave);
        if (has(nation)) {
            Arch.Placed r = Arch.landmark((x, y, z, s) -> c.set(x, y, z, s), "workshops", templateNation(nation), AT_X, 0, AT_Z, Direction.SOUTH);
            if (r == null) IndComplex.LOG.warn("estate: no workshop template for {}", nation);   // its one label is the name board (nameBoard)
        } else Towns.shell(c, nation, Towns.style(nation), 45, 16, 14, 9, "workshop", false);
        int dx = "ironhaven".equals(nation) ? 42 : 45;   // ironhaven's garage door sits left of the others
        c.fill(dx, 0, 30, dx + 7, 0, 33, net.indcomplex.world.Blend.ASPHALT);      // drive from the garage door to the street
        // the finished lot: boundary wall on three sides, planting along the street, a footpath and two lamps
        for (int z = 3; z <= 30; z++) { c.set(36, 1, z, lk.wall); c.set(69, 1, z, lk.wall); }
        for (int x = 36; x <= 69; x++) c.set(x, 1, 3, lk.wall);
        BlockState[] bloom = {Blocks.RED_TULIP.defaultBlockState(), Blocks.OXEYE_DAISY.defaultBlockState(), Blocks.ALLIUM.defaultBlockState(), Blocks.CORNFLOWER.defaultBlockState()};
        BlockState bush = Blocks.AZALEA_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        for (int x = 37; x <= 68; x++) {
            if ((x >= dx - 1 && x <= dx + 8) || (x >= 60 && x <= 63) || (x >= 40 && x <= 44)) continue;   // drive, footpath, sale board
            c.fill(x, 0, 31, x, 0, 32, Blocks.GRASS_BLOCK.defaultBlockState());
            if (x % 2 == 0) c.set(x, 1, 31, bush);
            c.set(x, 1, 32, bloom[x % 4]);
        }
        c.fill(61, 0, 30, 62, 0, 32, lk.cap);
        lamp(c, 38, 30, Direction.SOUTH);
        lamp(c, 67, 30, Direction.SOUTH);
        int[] shop = workshopSize(nation);   // priced by the building, not by the walled lot
        lot(c, "workshop", LOT_X0, LOT_Z0, LOT_X1, LOT_Z1, LOT_H, LotPrice.of(nation, "workshop", shop[0] * shop[1], LotPrice.BUILT), shop[0], shop[1]);
        K.flagpole(c, 35, 29, 9);
        K.flag(c, 35, 9, 28, 3, 3, Cities.b(Blocks.RED_WOOL), B.CW, false, 2);
        c.set(35, 1, 32, lk.wall);
        c.standingSign(35, 2, 32, 0, Blocks.SPRUCE_SIGN, "", "Real Estate", Nation.get(nation).adjective() + " lots", "");

        // the two big lots face the street to the south: their boards too
        for (int[] b : BOARDS) Towns.saleBoard(c, b[0], 1, b[1], Direction.SOUTH);

        // ---- lots 2..6: smaller plots south of the street
        for (int i = 0; i < 5; i++) {
            int x = 3 + 14 * i, z = 44;
            c.fill(x + 4, 0, 39, x + 7, 0, 43, lk.pave);
            String kind = i % 2 == 0 ? "shop" : "warehouse";
            for (var l : net.indcomplex.property.PadLots.draw(c::set, nation, kind, x, z, 12, 12, Direction.NORTH, i)) labels.add(world(c, l));
            BlockPos b = net.indcomplex.property.PadLots.board(x, z, 12, 12, Direction.NORTH);
            Towns.saleBoard(c, b.getX(), b.getY(), b.getZ(), Direction.NORTH);
            lot(c, kind, x, z, x + 11, z + 11, net.indcomplex.property.PadLots.HEIGHT, LotPrice.of(nation, kind, 144, LotPrice.BUILT));
        }

        // ---- the square at the south end: fountain, benches, trees
        for (int x : new int[]{29, 43}) c.fill(x, 0, 39, x, 0, 61, lk.pave);
        c.fill(22, 0, 59, 50, 0, 70, lk.pave);
        c.fill(33, 0, 62, 39, 0, 68, lk.cap);
        c.walls(33, 1, 62, 39, 1, 68, lk.cap);
        c.fill(34, 1, 63, 38, 1, 67, B.WATER);
        c.fill(36, 1, 65, 36, 3, 65, lk.cap); c.set(36, 4, 65, Lamps.flood(Direction.UP));
        for (int x : new int[]{27, 28, 44, 45}) for (int z : new int[]{63, 67})
            c.set(x, 1, z, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, x < 36 ? Direction.WEST : Direction.EAST));
        for (int[] t : new int[][]{{24, 60}, {48, 60}, {24, 69}, {48, 69}, {8, 62}, {15, 66}, {57, 66}, {64, 62}}) Sites6.tree(c, nation, t[0], t[1]);
        lamp(c, 31, 60, Direction.SOUTH); lamp(c, 41, 60, Direction.SOUTH);
        for (int x : new int[]{15, 57}) Sites6.tree(c, nation, x, 42);

        c.npc(33, 1, 38, nation, "guard"); c.npc(40, 1, 38, nation, "guard");
        c.finish(); c.merge();
        // the ring round the core: trees along the edges so the quarter fades into the land
        for (int[] t : new int[][]{{5, 6}, {11, 20}, {4, 36}, {10, 60}, {6, 80}, {14, 96}, {30, 7}, {48, 4}, {68, 8}, {86, 5}, {98, 18}, {93, 36}, {99, 58}, {92, 74}, {97, 94}, {78, 98}, {56, 95}, {36, 99}, {8, 45}, {95, 45}})
            Sites6.tree(c0, nation, t[0], t[1]);
        return labels;
    }

    private static void lamp(Canvas c, int x, int z, Direction arm) {
        Lamps.street((p, s) -> c.set(p.getX(), p.getY(), p.getZ(), s), new BlockPos(x, 1, z), arm);
    }
    /** The finished workshop's floor: this nation's design, or the empty hall drawn without one. */
    public static int[] workshopSize(String nation) { return has(nation) ? Arch.landmarkSize("workshops", templateNation(nation)) : new int[]{16, 14}; }
    private static void lot(Canvas c, String kind, int x1, int z1, int x2, int z2, int h, long price) { lot(c, kind, x1, z1, x2, z2, h, price, 0, 0); }
    /** bw x bd = the finished building the price is for, where it does not fill the lot. */
    private static void lot(Canvas c, String kind, int x1, int z1, int x2, int z2, int h, long price, int bw, int bd) {
        c.lots.add(new Canvas.LotSpec(x1, z1, x2, z2, h, kind, price, bw, bd));
    }
    /** A template label given in canvas cells -> world coordinates. */
    static net.indcomplex.world.Canvas.Label world(Canvas c, net.indcomplex.world.Canvas.Label l) { return world(c.rot, c.wx, c.wy, c.wz, c.sx, c.sz, l); }
    /** The same for a site at (wx, wy, wz) of sx by sz cells, turned by rot. */
    public static net.indcomplex.world.Canvas.Label world(net.minecraft.world.level.block.Rotation rot, int wx, int wy, int wz, int sx, int sz, net.indcomplex.world.Canvas.Label l) {
        double x = l.x(), z = l.z();
        double[] w = switch (rot) {
            case NONE -> new double[]{x, z};
            case CLOCKWISE_90 -> new double[]{sz - z, x};
            case CLOCKWISE_180 -> new double[]{sx - x, sz - z};
            case COUNTERCLOCKWISE_90 -> new double[]{z, sx - x};
        };
        return new net.indcomplex.world.Canvas.Label(wx + w[0], wy + l.y(), wz + w[1], rot.rotate(l.facing()), l.scale(), l.text(), l.color());
    }

    // ------------------------------------------------------------------ ground like the land around
    /** The commonest natural surface 30..46 blocks outside the pad (loaded chunks only); grass when the land says nothing. */
    static BlockState landAround(ServerLevel lv, int x0, int z0) {
        Map<Block, Integer> n = new HashMap<>();
        for (int d = 30; d <= 46; d += 8) for (int k = -d; k <= PAD + d; k += 8)
            for (int[] p : new int[][]{{x0 + k, z0 - d}, {x0 + k, z0 + PAD + d}, {x0 - d, z0 + k}, {x0 + PAD + d, z0 + k}}) {
                if (lv.getChunkSource().getChunkNow(p[0] >> 4, p[1] >> 4) == null) continue;
                int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p[0], p[1]) - 1;
                BlockState s = lv.getBlockState(new BlockPos(p[0], y, p[1]));
                if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.PODZOL) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.MUD)
                        || s.is(Blocks.SNOW_BLOCK) || s.is(net.minecraft.tags.BlockTags.TERRACOTTA)) n.merge(s.getBlock(), 1, Integer::sum);
            }
        return n.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey().defaultBlockState()).orElse(MARK);
    }
    static void matchGround(ServerLevel lv, int x0, int y, int z0) {
        BlockState g = landAround(lv, x0, z0);
        if (g.is(Blocks.GRASS_BLOCK)) return;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = x0; x < x0 + PAD; x++) for (int z = z0; z < z0 + PAD; z++)
            if (lv.getChunkSource().getChunkNow(x >> 4, z >> 4) != null && lv.getBlockState(m.set(x, y, z)).is(Blocks.GRASS_BLOCK)) lv.setBlock(m, g, 2);
    }

    /** Server start: every estate still in the old layout (two bare boxes on a sand pad) is queued for SafeSwap. */
    public static void swapOld(MinecraftServer server) {
        try {
            ServerLevel lv = server.overworld();
            PropertyData d = PropertyData.get(lv);
            Map<String, Claim> by = new HashMap<>();
            for (Claim c : d.exts) by.put(c.key, c);
            int found = 0;
            for (Claim f : new ArrayList<>(d.exts)) {
                if (!f.key.endsWith("_0") || !f.lotKind.equals("factory")) continue;
                String base = f.key.substring(0, f.key.length() - 2);
                Claim w = by.get(base + "_1");
                if (w == null || !w.lotKind.equals("workshop") || f.region.isEmpty() || !has(f.region)) continue;
                for (Rotation rot : Rotation.values()) {
                    int[] a = old(rot, 20, 36, 41, 45), b = old(rot, 56, 36, 69, 44);
                    int x0 = f.x0 - a[0], z0 = f.z0 - a[1];
                    if (f.x1 != x0 + a[2] || f.z1 != z0 + a[3] || w.x0 != x0 + b[0] || w.x1 != x0 + b[2] || w.z0 != z0 + b[1] || w.z1 != z0 + b[3]) continue;
                    queue(lv, base, f.region, x0, f.y0, z0, rot); found++;
                    break;
                }
            }
            IndComplex.LOG.info("estate swap: {} old estate quarters found", found);
        } catch (Exception e) { IndComplex.LOG.warn("estate swap failed to start", e); }
    }
    private static int[] old(Rotation rot, int x1, int z1, int x2, int z2) {
        BlockPos a = turn(rot, x1, z1), b = turn(rot, x2, z2);
        return new int[]{Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ())};
    }
    private static BlockPos turn(Rotation rot, int x, int z) {
        return new BlockPos(switch (rot) { case NONE -> x; case CLOCKWISE_90 -> PAD - 1 - z; case CLOCKWISE_180 -> PAD - 1 - x; case COUNTERCLOCKWISE_90 -> z; }, 0,
                switch (rot) { case NONE -> z; case CLOCKWISE_90 -> x; case CLOCKWISE_180 -> PAD - 1 - z; case COUNTERCLOCKWISE_90 -> PAD - 1 - x; });
    }

    static Canvas record(ServerLevel lv, String nation, int x0, int y, int z0, Rotation rot) {
        BoundingBox clip = new BoundingBox(x0, y - 8, z0, x0 + PAD - 1, y + 40, z0 + PAD - 1);
        Canvas c = new Canvas(lv, clip, x0, y, z0, PAD, PAD, rot, (long) x0 * 341873128712L + z0).defer();
        c.skin = nation;
        return c;
    }
    static Map<BlockPos, BlockState> cells(Canvas c, int y) {
        c.finish();
        Map<BlockPos, BlockState> o = new LinkedHashMap<>();
        for (var e : c.recorded().map.long2ObjectEntrySet()) { BlockPos p = BlockPos.of(e.getLongKey()); if (p.getY() >= y) o.put(p, e.getValue()); }
        return o;
    }

    private static void queue(ServerLevel lv, String base, String nation, int x0, int y, int z0, Rotation rot) {
        int cx = x0 + PAD / 2, cz = z0 + PAD / 2;
        String key = "estate_" + base;
        if (SafeSwap.version(lv, key) >= VERSION) return;
        BoundingBox box = new BoundingBox(x0, y, z0, x0 + PAD - 1, y + 30, z0 + PAD - 1);
        Map<BlockPos, Block> was = new HashMap<>();
        Canvas[] drawn = new Canvas[1];
        SafeSwap.add(lv, key, VERSION, box, new SafeSwap.Plan() {
            @Override public void draw(net.indcomplex.world.Canvas out) {
                // what the old estate put there (in memory only), so those cells count as ours
                Canvas o = record(lv, nation, x0, y, z0, rot);
                Towns.oldEstate(o, nation);
                was.clear();
                cells(o, y).forEach((p, s) -> { if (!s.isAir()) was.put(p, net.indcomplex.routines.Switcher.plain(s.getBlock())); });
                for (Claim c : PropertyData.get(lv).exts) if (c.key.startsWith(base + "_") && c.signPlaced) was.put(BlockPos.of(c.signPos), lv.getBlockState(BlockPos.of(c.signPos)).getBlock());
                Canvas n = record(lv, nation, x0, y, z0, rot);
                List<net.indcomplex.world.Canvas.Label> labels = Estate.draw(n, nation, landAround(lv, x0, z0));
                drawn[0] = n;
                for (int yy = 1; yy <= 30; yy++) for (int x = 0; x < PAD; x++) for (int z = 0; z < PAD; z++) out.set(x, yy, z, Blocks.AIR.defaultBlockState());
                cells(n, y).forEach((p, s) -> { out.set(p.getX() - x0, p.getY() - y, p.getZ() - z0, s); });
                for (var l : labels) out.label(l.x() - x0, l.y() - y, l.z() - z0, l.facing(), l.scale(), l.text(), l.color());
                for (var p : n.npcs) out.npc(p.pos().getX() - x0, p.pos().getY() - y, p.pos().getZ() - z0, p.company(), p.role());
            }
            @Override public boolean ours(BlockPos p, Block plain) { return was.get(p) == plain; }
            // only when the quarter really was rebuilt (not owned, not left alone): move the lots and their boards onto it
            @Override public void after(ServerLevel level) {
                moveLots(level, base, drawn[0], nation);
                roads(level, drawn[0], nation, cx, cz, true);
            }
            @Override public String would() { return "rebuild the estate quarter (finished workshop, walled plots, street, square, ground like the land around)"; }
        });
    }

    private static void moveLots(ServerLevel lv, String base, Canvas n, String nation) {
        PropertyData d = PropertyData.get(lv);
        List<BlockPos> boards = boards(n);
        for (int i = 0; i < n.lots.size(); i++) {
            Canvas.LotSpec l = n.lots.get(i);
            String key = base + "_" + i;
            for (Claim q : d.exts) if (q.key.equals(key) && q.owner == null) {
                BlockPos a = n.pos(l.x1(), 0, l.z1()), b = n.pos(l.x2(), l.height(), l.z2());
                q.x0 = Math.min(a.getX(), b.getX()); q.x1 = Math.max(a.getX(), b.getX()); q.z0 = Math.min(a.getZ(), b.getZ()); q.z1 = Math.max(a.getZ(), b.getZ());
                q.y0 = Math.min(a.getY(), b.getY()); q.y1 = Math.max(a.getY(), b.getY());
                q.price = l.price(); q.lotKind = l.kind();
                boolean turned = q.x1 - q.x0 != l.x2() - l.x1();
                q.bw = turned ? l.bd() : l.bw(); q.bd = turned ? l.bw() : l.bd();
                q.land = q.bw == 0 && LotPrice.landOnly(q.region, q.lotKind, (q.x1 - q.x0 + 1) * (q.z1 - q.z0 + 1), q.price);
                d.setDirty();
            }
            board(d, key, boards.get(i));
        }
        nameBoard(d, base + "_1", n, nation);
        IndComplex.LOG.info("estate swap: {}: {} lots moved onto the new quarter", base, n.lots.size());
    }
}
