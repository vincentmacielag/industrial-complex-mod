/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The block model of a ship growing in the basin. Cells are {du, dv, dy, palette} in ship space: du 0 = stern .. len-1 = bow (du -1 = propeller),
 * dv = sideways from the centre line, dy 0 = keel row (keel blocks sit one lower, on the dock floor). One list per stage; the first N cells
 * of a stage are placed when N/total of that stage's work is done.
 */
public final class ShipModel {
    private ShipModel() {}
    public static final int AIR = 0, PRIMER = 1, FRAME = 2, KEELB = 3, KEELBLOCK = 4, ENGINE = 5, ENGINE2 = 6, SHAFT = 7, PROP = 8, HUB = 9, DECK = 10, HOUSE = 11, WINDOW = 12,
            FUNNEL = 13, BAND = 14, BOTTOM = 15, TOP = 16, WHITE = 17, RAIL = 18, LIGHT = 19, MAST = 20, GUN = 21, BARREL = 22, HATCH = 23,
            BELT = 24, ORANGE = 25, CRANE = 26, WOOD = 27, REDDECK = 28, PIPE = 29, PORT = 30, STBD = 31,
            HOOK = 32, DOOR_PL = 33, DOOR_PH = 34, DOOR_SL = 35, DOOR_SH = 36, PIPE_RUN = 37, PIPE_CROSS = 38, PIPE_LEG = 39;
    /** hull shape of a new project (DockData.State.shape). 0 = the first civil hulls, kept for projects started with them. */
    public static final int SHAPE = 1;

    public static BlockState state(int pal, DockDef d, ShipTypes.Type t) {
        Direction.Axis ax = d.dir.getAxis();
        return switch (pal) {
            case PRIMER -> Blocks.RED_TERRACOTTA.defaultBlockState();
            case FRAME -> Blocks.IRON_BLOCK.defaultBlockState();
            case KEELB -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case KEELBLOCK -> Blocks.SPRUCE_PLANKS.defaultBlockState();
            case ENGINE -> Blocks.BLAST_FURNACE.defaultBlockState();
            case ENGINE2 -> Blocks.IRON_BLOCK.defaultBlockState();
            case SHAFT -> Blocks.CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, ax);
            case PROP -> Blocks.CUT_COPPER.defaultBlockState();
            case HUB -> Blocks.COPPER_BLOCK.defaultBlockState();
            case DECK -> Blocks.GRAY_CONCRETE.defaultBlockState();
            case HOUSE -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case WINDOW -> Blocks.BLACK_STAINED_GLASS.defaultBlockState();
            case FUNNEL -> Blocks.BLACK_CONCRETE.defaultBlockState();
            case BAND -> Blocks.RED_CONCRETE.defaultBlockState();
            case BOTTOM -> Blocks.RED_CONCRETE.defaultBlockState();
            case TOP -> t == null ? Blocks.GRAY_CONCRETE.defaultBlockState() : switch (t.topside()) {
                case "blue" -> Blocks.BLUE_CONCRETE.defaultBlockState();
                case "navy" -> Blocks.GRAY_CONCRETE.defaultBlockState();
                case "black" -> Blocks.BLACK_CONCRETE.defaultBlockState();
                case "white" -> Blocks.WHITE_CONCRETE.defaultBlockState();
                default -> Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(); };
            case WHITE -> Blocks.WHITE_CONCRETE.defaultBlockState();
            case RAIL -> Blocks.ANDESITE_WALL.defaultBlockState();
            case LIGHT -> Blocks.SEA_LANTERN.defaultBlockState();
            case MAST -> Blocks.LIGHTNING_ROD.defaultBlockState();
            case GUN -> Blocks.POLISHED_BLACKSTONE.defaultBlockState();
            case BARREL -> Blocks.CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, ax);
            case HATCH -> Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            case BELT -> Blocks.BLACK_WOOL.defaultBlockState();
            case ORANGE -> Blocks.ORANGE_CONCRETE.defaultBlockState();
            case CRANE -> Blocks.YELLOW_CONCRETE.defaultBlockState();
            case WOOD -> Blocks.SPRUCE_PLANKS.defaultBlockState();
            case REDDECK -> Blocks.RED_TERRACOTTA.defaultBlockState();
            case PIPE -> Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState();
            case PORT -> d.mirror ? Blocks.VERDANT_FROGLIGHT.defaultBlockState() : Blocks.RED_STAINED_GLASS.defaultBlockState();   // +v is starboard unless the dock is mirrored
            case STBD -> d.mirror ? Blocks.RED_STAINED_GLASS.defaultBlockState() : Blocks.VERDANT_FROGLIGHT.defaultBlockState();
            case HOOK -> Blocks.CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
            case DOOR_PL -> door(d.vdir, DoubleBlockHalf.LOWER);                    // a door stands on the far side of the way it faces
            case DOOR_PH -> door(d.vdir, DoubleBlockHalf.UPPER);
            case DOOR_SL -> door(d.vdir.getOpposite(), DoubleBlockHalf.LOWER);
            case DOOR_SH -> door(d.vdir.getOpposite(), DoubleBlockHalf.UPPER);
            case PIPE_RUN -> pipe(d.dir.getAxis());
            case PIPE_CROSS -> pipe(d.vdir.getAxis());
            case PIPE_LEG -> Blocks.DIORITE_WALL.defaultBlockState();
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    private static BlockState door(Direction facing, DoubleBlockHalf half) {
        return Blocks.IRON_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing).setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, half);
    }
    private static BlockState pipe(Direction.Axis a) {
        WallSide x = a == Direction.Axis.X ? WallSide.LOW : WallSide.NONE, z = a == Direction.Axis.Z ? WallSide.LOW : WallSide.NONE;
        return Blocks.DIORITE_WALL.defaultBlockState().setValue(BlockStateProperties.UP, false).setValue(BlockStateProperties.EAST_WALL, x)
                .setValue(BlockStateProperties.WEST_WALL, x).setValue(BlockStateProperties.NORTH_WALL, z).setValue(BlockStateProperties.SOUTH_WALL, z);
    }

    // ------------------------------------------------------------------ hull shape
    private static double prof(double t) {
        if (t < 0.12) return 0.7 + 0.3 * (t / 0.12);
        if (t <= 0.72) return 1.0;
        double s = (t - 0.72) / 0.28;
        return Math.sqrt(Math.max(0, 1 - Math.pow(s, 1.7)));
    }
    /** half width (blocks) of the hull at stem-to-stern index u and layer j. */
    public static double half(ShipTypes.Type T, int u, int j) {
        double t = (u + 0.5) / T.len();
        double hh = T.beam() / 2.0 * prof(t);
        double jr = (double) j / Math.max(1, T.hgt() - 1);
        double r = hh * (0.45 + 0.55 * Math.pow(jr, 0.55));
        if (t > 0.8) r *= 0.6 + 0.4 * jr;
        return r;
    }
    static boolean occ(ShipTypes.Type T, int u, int dv, int j) {
        if (u < 0 || u >= T.len() || j < 0 || j >= T.hgt()) return false;
        return Math.abs(dv) <= half(T, u, j) + 0.35;
    }
    static boolean shell(ShipTypes.Type T, int u, int dv, int j) {
        if (!occ(T, u, dv, j)) return false;
        return j == 0 || !occ(T, u - 1, dv, j) || !occ(T, u + 1, dv, j) || !occ(T, u, dv - 1, j) || !occ(T, u, dv + 1, j) || !occ(T, u, dv, j - 1);
    }

    private static final Map<String, List<int[]>> CACHE = new HashMap<>();
    public static List<int[]> cells(ShipTypes.Type T, int stage) { return cells(T, stage, SHAPE); }
    /** the blocks of a stage, in the order they are laid. A running project counts into this list: a shape never changes once it is out. */
    public static synchronized List<int[]> cells(ShipTypes.Type T, int stage, int shape) {
        String key = T.id() + "#" + stage + "#" + shape;
        List<int[]> l = CACHE.get(key);
        if (l == null) CACHE.put(key, l = build(T, stage, shape));
        return l;
    }
    public static int total(ShipTypes.Type T, int stage) { return cells(T, stage).size(); }
    public static int total(ShipTypes.Type T, int stage, int shape) { return cells(T, stage, shape).size(); }

    private static void add(List<int[]> l, int u, int v, int y, int p) { l.add(new int[]{u, v, y, p}); }

    private static int houseU(ShipTypes.Type T) {
        return switch (T.id()) { case "cargo_freighter" -> 5; case "corvette" -> (int) Math.round(T.len() * 0.38); case "gunboat" -> (int) Math.round(T.len() * 0.30); default -> (int) Math.round(T.len() * 0.42); };
    }

    // ------------------------------------------------------------------ the civil ships (tug, ferry, supply vessel, tanker)
    private static boolean civil(String id) { return id.equals("harbor_tug") || id.equals("car_ferry") || id.equals("supply_vessel") || id.equals("coastal_tanker"); }

    private static void box(List<int[]> l, int u0, int u1, int v0, int v1, int y0, int y1, int p) {
        for (int y = y0; y <= y1; y++) for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) add(l, u, v, y, p);
    }
    // 043 yard: what stands on a warship's deck. Bow = high u.
    /** hollow block of plating with a dark roof */
    private static void plated(List<int[]> l, int u0, int u1, int w, int y0, int y1) {
        for (int y = y0; y <= y1; y++) for (int u = u0; u <= u1; u++) for (int v = -w; v <= w; v++)
            if (y == y1 || u == u0 || u == u1 || Math.abs(v) == w) add(l, u, v, y, y == y1 && u > u0 && u < u1 && Math.abs(v) < w ? DECK : TOP);
    }
    private static void cells8(List<int[]> l, int u0, int u1, int w, int y) {
        for (int u = u0; u <= u1; u++) for (int v = -w; v <= w; v++) add(l, u, v, y, ((u - u0) & 1) == 1 && ((v + w) & 1) == 1 ? FUNNEL : DECK);
    }
    private static void warHouse(List<int[]> l, ShipTypes.Type T, int h) {
        int n = T.len(), w = T.beam() / 2 - 2; boolean big = n > 120;
        int a = (int) (n * 0.40), b = (int) (n * 0.70), c = (int) (n * 0.57);
        plated(l, a, b, w, h, h + 2);                                            // long deckhouse
        plated(l, c, b - 1, w - 1, h + 3, h + 9);                                // bridge block
        for (int v = -(w - 2); v <= w - 2; v++) put(l, b - 1, v, h + 7, WINDOW);
        for (int u = b - 5; u < b - 1; u++) for (int s = -1; s <= 1; s += 2) put(l, u, s * (w - 1), h + 7, WINDOW);
        for (int y = h + 3; y <= h + 5; y++) for (int k = -1; k <= 1; k++) {     // the flat radar faces
            put(l, b - 1, k, y, DECK);
            for (int s = -1; s <= 1; s += 2) put(l, c + 3 + k, s * (w - 1), y, DECK);
        }
        int m = c + 3;                                                          // mast
        box(l, m - 1, m + 1, -1, 1, h + 10, h + 13, TOP);
        box(l, m, m, -3, 3, h + 14, h + 14, TOP); box(l, m, m, 0, 0, h + 15, h + 17, TOP); add(l, m, 0, h + 18, MAST);
        for (int s = -1; s <= 1; s += 2) add(l, m, s * 3, h + 15, MAST);
        for (int k = 0; k < (big ? 2 : 1); k++) {                               // funnels
            int f = a + 4 + k * 8;
            box(l, f, f + 4, -2, 2, h + 3, h + 6, TOP); box(l, f, f + 3, -1, 1, h + 7, h + 7, FUNNEL);
        }
        int g0 = (int) (n * 0.21), g1 = (int) (n * 0.33);                       // hangar, its door looks aft
        plated(l, g0, g1, w - 1, h, h + 4);
        for (int y = h; y <= h + 2; y++) for (int v = -2; v <= 2; v++) put(l, g0, v, y, DECK);
        int[] ci = big ? new int[]{g0 + 3, b - 3} : new int[]{g0 + 3};           // close defense guns
        for (int i = 0; i < ci.length; i++) {
            int y = i == 0 ? h + 5 : h + 10, d = i == 0 ? -1 : 1;
            add(l, ci[i], 0, y, GUN); add(l, ci[i], 0, y + 1, WHITE); add(l, ci[i] + d, 0, y + 1, BARREL);
        }
        cells8(l, b + 2, b + (big ? 10 : 8), 2, h);                             // launch cells
        if (big) cells8(l, g1 + 2, g1 + 8, 2, h);
        int q = (int) (n * 0.84);                                               // deck gun
        box(l, q - 1, q + 1, -1, 1, h, h + 1, GUN);
        for (int u = q + 2; u <= q + 5; u++) add(l, u, 0, h + 1, BARREL);
    }
    /** white lines of the landing deck */
    private static void warDeck(List<int[]> l, ShipTypes.Type T, int h) {
        int m = (int) (T.len() * 0.12), r = 5;
        for (int u = -r; u <= r; u++) for (int v = -r; v <= r; v++) { double d = Math.sqrt(u * u + v * v); if (d > r - 0.6 && d < r + 0.4 || Math.abs(v) == 2 && Math.abs(u) <= 2 || u == 0 && Math.abs(v) < 2) put(l, m + u, v, h - 1, WHITE); }
    }
    /** changes the block already listed at this spot, or adds one */
    private static void put(List<int[]> l, int u, int v, int y, int p) {
        for (int[] c : l) if (c[0] == u && c[1] == v && c[2] == y) { c[3] = p; return; }
        add(l, u, v, y, p);
    }
    /** a door in both side walls of a deckhouse */
    private static void doors(List<int[]> l, int u, int hb, int y) {
        put(l, u, -hb, y, DOOR_PL); put(l, u, -hb, y + 1, DOOR_PH);
        put(l, u, hb, y, DOOR_SL); put(l, u, hb, y + 1, DOOR_SH);
    }
    /** A block of floors: walls with a window band, a deck over each. Returns the height of the top deck plus one. */
    private static int house(List<int[]> l, int u0, int u1, int hb, int y, int floors) {
        for (int f = 0; f < floors; f++, y += 4) {
            for (int r = 0; r < 3; r++) for (int u = u0; u <= u1; u++) for (int v = -hb; v <= hb; v++) {
                boolean eu = u == u0 || u == u1, ev = Math.abs(v) == hb;
                if (eu || ev) add(l, u, v, y + r, r == 1 && !(eu && ev) && ((u + v) & 3) != 0 ? WINDOW : HOUSE);
            }
            box(l, u0, u1, -hb, hb, y + 3, y + 3, DECK);
        }
        return y;
    }
    /** A crane: post, boom toward the stern (dir -1) or bow (dir 1), hook line. */
    private static void crane(List<int[]> l, int u, int v, int y, int high, int reach, int dir, boolean neu) {
        box(l, u - 1, u + 1, v - 1, v + 1, y, y, BELT);
        box(l, u, u, v, v, y + 1, y + high, CRANE);
        for (int k = 1; k <= reach; k++) add(l, u + dir * k, v, y + high + (k > reach / 2 ? 1 : 0), CRANE);
        if (neu) add(l, u + dir * (reach / 2 + 1), v, y + high, CRANE);      // the step in the boom joins face to face
        box(l, u + dir * reach, u + dir * reach, v, v, y + high - 3, y + high, neu ? HOOK : BARREL);
        add(l, u + dir * reach, v, y + high - 4, MAST);
    }
    private static void boat(List<int[]> l, int u, int v, int y) {
        box(l, u, u + 5, v, v, y + 1, y + 1, ORANGE);
        box(l, u + 1, u + 4, v, v, y + 2, y + 2, WHITE);
        box(l, u, u, v, v, y + 2, y + 2, MAST); box(l, u + 5, u + 5, v, v, y + 2, y + 2, MAST);
    }

    private static void carDeck(List<int[]> l, ShipTypes.Type T) {
        int len = T.len(), h = T.hgt();
        for (int u = 0; u <= 52; u++) for (int y = h; y <= h + 2; y++) {
            if (y == h + 1 && u >= 3 && u <= 50 && (u % 4 == 1 || u % 4 == 2)) continue;   // side openings
            for (int v : new int[]{-6, 6}) add(l, u, v, y, u == 0 ? CRANE : WHITE);
        }
        for (int u = 0; u <= 52; u++) for (int v = -7; v <= 7; v++) add(l, u, v, h + 3, u > 0 ? DECK : (v & 1) == 0 ? CRANE : BELT);
        for (int u = 1; u <= 51; u += 2) for (int v : new int[]{-7, 7}) add(l, u, v, h + 4, RAIL);
        for (int u = 1; u <= 52; u++) {
            put(l, u, -5, h - 1, WHITE); put(l, u, 5, h - 1, WHITE);
            if (u % 4 < 2) put(l, u, 0, h - 1, CRANE);
        }
        for (int v = -6; v <= 6; v++) add(l, -1, v, h - 1, Math.abs(v) == 6 ? CRANE : FRAME);       // stern ramp
        for (int u = 53; u < len; u++) {                                                             // bow visor
            int high = u <= 57 ? 4 : u <= 60 ? 3 : 2, w = Math.min(6, (int) half(T, u, h - 1));
            for (int v = -w; v <= w; v++) for (int y = h; y < h + high; y++) add(l, u, v, y, u == 55 && (Math.abs(v) == w || y == h + high - 1) ? BELT : WHITE);
        }
    }

    private static void civilHouse(List<int[]> l, ShipTypes.Type T, boolean neu) {
        int len = T.len(), h = T.hgt();
        switch (T.id()) {
            case "harbor_tug" -> {
                int top = house(l, 16, 23, 3, h, 1);
                top = house(l, 18, 22, 2, top, 1);                       // tall wheelhouse, forward
                if (neu) { doors(l, 19, 3, h); doors(l, 20, 2, h + 4); }
                box(l, 20, 20, 0, 0, top, top + 3, MAST);
                for (int v : new int[]{-2, 2}) { box(l, 13, 14, v, v, h, h + 4, FUNNEL); box(l, 13, 14, v, v, h + 5, h + 5, BAND); box(l, 13, 14, v, v, h + 6, h + 6, FUNNEL); }
                for (int v : new int[]{-2, 2}) box(l, 5, 5, v, v, h, h + 1, GUN);            // tow bitts
                box(l, 5, 5, -1, 1, h + 1, h + 1, GUN);
            }
            case "car_ferry" -> {
                if (neu) carDeck(l, T);
                int base = neu ? h + 4 : h;                              // the passenger decks sit over the car deck
                int top = house(l, 6, 52, 6, base, 2);                   // two passenger decks
                int br = house(l, 44, 51, 4, top, 1);                    // bridge
                if (neu) { doors(l, 48, 6, base); doors(l, 47, 4, top); }
                box(l, 47, 47, 0, 0, br, br + 3, MAST);
                for (int v : new int[]{-3, 3}) { box(l, 12, 15, v, v, top, top + 1, FUNNEL); box(l, 12, 15, v, v, top + 2, top + 2, BAND); box(l, 12, 15, v, v, top + 3, top + 3, FUNNEL); }
                for (int u : new int[]{10, 22, 34}) for (int v : new int[]{-7, 7}) boat(l, u, v, top - 4);
                if (!neu) for (int k = 0; k < 5; k++) box(l, len - 5 + k, len - 5 + k, -3 + k / 2, 3 - k / 2, h + k, h + k, BELT);   // raised bow ramp
            }
            case "supply_vessel" -> {
                int top = house(l, 44, 57, 6, h, 2);                     // accommodation forward
                int br = house(l, 47, 55, 5, top, 1);                    // bridge
                if (neu) { doors(l, 54, 6, h); doors(l, 52, 5, top); }
                box(l, 50, 50, 0, 0, br, br + 4, MAST);
                for (int v : new int[]{-4, 4}) { box(l, 44, 46, v, v, top, top + 2, FUNNEL); box(l, 44, 46, v, v, top + 3, top + 3, BAND); box(l, 44, 46, v, v, top + 4, top + 4, FUNNEL); }
                boat(l, 45, -7, h + 3); boat(l, 45, 7, h + 3);
                for (int u = 3; u <= 42; u++) { int hb = Math.max(1, (int) half(T, u, h - 1) - 2); box(l, u, u, -hb, hb, h, h, WOOD); }   // open work deck
                crane(l, 38, 4, h + 1, 9, 14, -1, neu);
            }
            case "coastal_tanker" -> {
                int top = house(l, 7, 18, 6, h, 2);                      // house aft
                int br = house(l, 10, 18, 5, top, 1);
                if (neu) { doors(l, 16, 6, h); doors(l, 16, 5, top); }
                box(l, 15, 15, 0, 0, br, br + 4, MAST);
                box(l, 7, 9, -2, 2, top, top + 3, FUNNEL); box(l, 7, 9, -2, 2, top + 4, top + 5, BAND); box(l, 7, 9, -2, 2, top + 6, top + 6, FUNNEL);
                if (neu) for (int v : new int[]{-8, 8}) { box(l, 10, 10, v, v, h, h + 1, GUN); box(l, 13, 13, v, v, h, h + 1, GUN); boat(l, 9, v, h + 1); }   // davits
                else { boat(l, 9, -8, h); boat(l, 9, 8, h); }
                for (int u = 26; u <= 94; u += 11) for (int v : new int[]{-5, 5}) box(l, u, u + 3, v - 1, v + 1, h, h, HATCH);
                for (int v : new int[]{-2, 0, 2}) box(l, 22, 96, v, v, h, h, neu ? PIPE_RUN : PIPE);      // pipe runs
                for (int u = 30; u <= 90; u += 15) {
                    box(l, u, u, -3, 3, h + 1, h + 1, neu ? PIPE_CROSS : PIPE);
                    if (neu) { add(l, u, -3, h, PIPE_LEG); add(l, u, 3, h, PIPE_LEG); }
                }
                crane(l, 60, -7, h, 9, 10, 1, neu);
                box(l, 99, 99, 0, 0, h, h + 4, MAST);
            }
            default -> {}
        }
    }

    /** Last stage: fender belt, deck colour and the red (port) and green (starboard) side lights. */
    private static void civilPaint(List<int[]> l, ShipTypes.Type T, boolean neu) {
        int len = T.len(), h = T.hgt(), bh = T.beam() / 2 + 2;
        if (T.id().equals("harbor_tug")) {
            for (int u = 0; u < len; u++) for (int v = -bh; v <= bh; v++) if (shell(T, u, v, h - 2)) add(l, u, v, h - 2, BELT);
        }
        if (T.id().equals("coastal_tanker")) {
            for (int u = 21; u < len - 6; u++) for (int v = -bh; v <= bh; v++)
                if (occ(T, u, v, h - 1) && !shell(T, u, v, h - 1)) add(l, u, v, h - 1, REDDECK);
        }
        int lu = switch (T.id()) { case "harbor_tug" -> 22; case "car_ferry" -> 50; case "supply_vessel" -> 54; default -> 17; };
        int hb = switch (T.id()) { case "harbor_tug" -> 3; default -> 6; };
        int y = T.id().equals("harbor_tug") ? h + 2 : neu && T.id().equals("car_ferry") ? h + 10 : h + 6;
        add(l, lu, -(hb + 1), y, PORT); add(l, lu, hb + 1, y, STBD);
    }

    private static List<int[]> build(ShipTypes.Type T, int stage, int shape) {
        boolean neu = shape >= 1 && civil(T.id());
        List<int[]> l = new ArrayList<>();
        int len = T.len(), hgt = T.hgt(), bh = T.beam() / 2 + 2;
        switch (stage) {
            case 0 -> {
                for (int u = 2; u < len - 2; u += 4) for (int dv = -1; dv <= 1; dv++) { add(l, u, dv, -1, KEELBLOCK); add(l, u + 1, dv, -1, KEELBLOCK); }
                for (int u = 0; u < len; u++) if (occ(T, u, 0, 0)) add(l, u, 0, 0, KEELB);
                for (int j = 1; j < hgt; j++) {
                    int first = -1, last = -1;
                    for (int u = 0; u < len; u++) if (occ(T, u, 0, j)) { if (first < 0) first = u; last = u; }
                    if (first >= 0) { add(l, first, 0, j, FRAME); if (last != first) add(l, last, 0, j, FRAME); }
                }
                for (int u = 3; u < len - 1; u += 6) for (int j = 0; j < hgt; j++) for (int dv = -bh; dv <= bh; dv++) if (shell(T, u, dv, j) && !(j == 0 && dv == 0)) add(l, u, dv, j, FRAME);
            }
            case 1 -> {
                for (int u = 0; u < len; u++) for (int j = 0; j < hgt; j++) for (int dv = -bh; dv <= bh; dv++) if (shell(T, u, dv, j) && !(j == 0 && dv == 0)) add(l, u, dv, j, PRIMER);
            }
            case 2 -> {
                int n = T.engines();
                int u0 = Math.max(4, (int) Math.round(len * 0.2));
                int r1 = (int) Math.floor(half(T, u0, 2)) - 1;
                int[] es = n == 1 ? new int[]{0} : n == 2 ? new int[]{-Math.max(1, r1 * 6 / 10), Math.max(1, r1 * 6 / 10)} : new int[]{-Math.max(1, r1 * 7 / 10), 0, Math.max(1, r1 * 7 / 10)};
                for (int e : es) {
                    int w = (n == 1) ? 1 : 0;
                    for (int du = 0; du < 4; du++) for (int dv = -w; dv <= w; dv++) { add(l, u0 + du, e + dv, 1, ENGINE); add(l, u0 + du, e + dv, 2, ENGINE); add(l, u0 + du, e + dv, 3, ENGINE2); }
                    for (int u = 0; u < u0; u++) add(l, u, e, 1, SHAFT);
                    add(l, -1, e, 1, HUB); add(l, -1, e, 2, PROP); add(l, -1, e, 0, PROP); add(l, -1, e + 1, 1, PROP); add(l, -1, e - 1, 1, PROP);
                }
            }
            case 3 -> {
                for (int u = 0; u < len; u++) for (int dv = -bh; dv <= bh; dv++) if (occ(T, u, dv, hgt - 1) && !shell(T, u, dv, hgt - 1)) add(l, u, dv, hgt - 1, DECK);
                if (T.id().equals("cargo_freighter")) {
                    int hw = T.beam() / 2 - 4;
                    for (int k = 0; k < 4; k++) { int a = (int) (len * 0.30) + k * 11; for (int u = a; u < a + 9; u++) for (int dv = -hw; dv <= hw; dv++) add(l, u, dv, hgt, HATCH); }
                }
                if (civil(T.id())) { civilHouse(l, T, neu); break; }
                if (Warships.is(T.id())) { warHouse(l, T, hgt); break; }   // 043 yard
                int hu = houseU(T), hl = T.houseLen(), hb = Math.max(1, T.beam() / 2 - 3), F = T.houseFloors();
                for (int f = 0; f < F; f++) {
                    int base = hgt + 3 * f;
                    for (int r = 0; r < 3; r++) for (int u = hu; u < hu + hl; u++) for (int dv = -hb; dv <= hb; dv++) {
                        boolean edge = u == hu || u == hu + hl - 1 || Math.abs(dv) == hb;
                        if (!edge) continue;
                        boolean corner = (u == hu || u == hu + hl - 1) && Math.abs(dv) == hb;
                        add(l, u, dv, base + r, (r == 1 && !corner && ((u + dv) & 3) != 0) ? WINDOW : HOUSE);
                    }
                    for (int u = hu; u < hu + hl; u++) for (int dv = -hb; dv <= hb; dv++) add(l, u, dv, base + 3, DECK);
                }
                int top = hgt + 3 * F;
                int wu = hu + hl - 4;
                for (int r = 0; r < 3; r++) for (int u = wu; u < hu + hl; u++) for (int dv = -(hb - 1); dv <= hb - 1; dv++) {
                    boolean edge = u == wu || u == hu + hl - 1 || Math.abs(dv) == hb - 1;
                    if (edge) add(l, u, dv, top + 1 + r, r == 2 && !(u == wu && Math.abs(dv) == hb - 1) ? WINDOW : (r == 1 ? WINDOW : HOUSE));
                }
                for (int u = wu; u < hu + hl; u++) for (int dv = -(hb - 1); dv <= hb - 1; dv++) add(l, u, dv, top + 4, DECK);
                if (T.funnel()) {
                    for (int r = 0; r < 6; r++) for (int u = hu + 1; u <= hu + 3 && u < wu; u++) for (int dv = -1; dv <= 1; dv++) add(l, u, dv, top + 1 + r, r >= 4 ? BAND : FUNNEL);
                    for (int u = hu + 1; u <= hu + 3 && u < wu; u++) for (int dv = -1; dv <= 1; dv++) add(l, u, dv, top + 7, FUNNEL);
                }
                for (int r = 0; r < 4; r++) add(l, wu + 1, 0, top + 5 + r, MAST);
                for (int g = 0; g < T.guns(); g++) {
                    int gu = g == 0 ? (int) (len * 0.80) : g == 1 ? (int) (len * 0.66) : (int) (len * 0.14);
                    for (int du = -1; du <= 1; du++) for (int dv = -1; dv <= 1; dv++) { add(l, gu + du, dv, hgt, GUN); }
                    add(l, gu, 0, hgt + 1, GUN); add(l, gu + 1, 0, hgt + 1, BARREL); add(l, gu + 2, 0, hgt + 1, BARREL); add(l, gu + 3, 0, hgt + 1, BARREL);
                }
            }
            default -> {
                for (int u = 0; u < len; u++) for (int j = 0; j < hgt; j++) for (int dv = -bh; dv <= bh; dv++)
                    if (shell(T, u, dv, j) && !(j == 0 && dv == 0)) add(l, u, dv, j, j < 2 ? BOTTOM : TOP);
                java.util.Set<String> used = new java.util.HashSet<>();               // what the deck fittings already take
                if (neu) for (int[] c : cells(T, 3, shape)) used.add(c[0] + " " + c[1] + " " + c[2]);
                for (int u = 1; u < len - 1; u += 2) for (int dv = -bh; dv <= bh; dv++) if (shell(T, u, dv, hgt - 1) && Math.abs(dv) >= Math.max(0, (int) half(T, u, hgt - 1) - 0) && !used.contains(u + " " + dv + " " + hgt)) add(l, u, dv, hgt, RAIL);
                for (int u = 4; u < len - 2; u += 9) for (int s = -1; s <= 1; s += 2) {
                    int at = u, dv = s * Math.max(1, (int) half(T, u, hgt - 1));
                    if (used.contains(u + " " + dv + " " + hgt) || used.contains(u + " " + dv + " " + (hgt + 1))) continue;
                    if (neu && l.stream().noneMatch(c -> c[0] == at && c[1] == dv && c[2] == hgt && c[3] == RAIL)) add(l, u, dv, hgt, RAIL);   // a post under the lantern
                    add(l, u, dv, hgt + 1, LIGHT);
                }
                for (int u = 1; u < len - 1; u += 6) for (int s = -1; s <= 1; s += 2) { int dv = s * (int) Math.round(half(T, u, hgt - 2)); if (occ(T, u, dv, hgt - 2)) add(l, u, dv, hgt - 2, WHITE); }
                if (civil(T.id())) civilPaint(l, T, neu);
                if (Warships.is(T.id())) warDeck(l, T, hgt);
            }
        }
        return l;
    }
}
