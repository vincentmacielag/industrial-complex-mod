/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Reusable building pieces (arches, roofs, stalls, palms, props...) for the regional builders. Local coords, y=0 = floor block. */
public final class Kit {
    private Kit() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    // ------------------------------------------------------------ openings
    /** Arched opening cut through a wall. wallAlongX: wall runs along x (opening faces z). cx = centre column; width 3 or 5; opening height h (>=4). */
    public static void archway(Canvas c, boolean wallAlongX, int cx, int cz, int y0, int width, int h, Block wall, Block stair) {
        int hw = width / 2;
        for (int i = -hw; i <= hw; i++) {
            int x = wallAlongX ? cx + i : cx, z = wallAlongX ? cz : cz + i;
            for (int y = y0; y < y0 + h; y++) c.set(x, y, z, Blocks.AIR);
        }
        // shoulders: upside-down stairs at the two top corners of the opening, facing away from the opening
        int top = y0 + h - 1;
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            int x = wallAlongX ? cx + sgn * hw : cx, z = wallAlongX ? cz : cz + sgn * hw;
            Direction away = wallAlongX ? (sgn < 0 ? W : E) : (sgn < 0 ? N : S);
            c.stair(x, top, z, stair, away, true);
            if (width >= 5) { // second step in
                int x2 = wallAlongX ? cx + sgn * (hw - 1) : cx, z2 = wallAlongX ? cz : cz + sgn * (hw - 1);
                c.set(x2, top, z2, wall);
            }
        }
        if (width >= 5) {
            int x = wallAlongX ? cx : cx, z = cz;
            c.set(x, top, z, wall);
        }
    }

    // ------------------------------------------------------------ roofs
    /** Gabled roof with eaves at y, spanning [x1..x2]x[z1..z2]. ridgeAlongX: ridge runs along x (slopes face +-z). */
    public static void gable(Canvas c, int x1, int z1, int x2, int z2, int y, boolean ridgeAlongX, Block stair, Block slab, Block fill) {
        int a1 = ridgeAlongX ? z1 : x1, a2 = ridgeAlongX ? z2 : x2, b1 = ridgeAlongX ? x1 : z1, b2 = ridgeAlongX ? x2 : z2;
        int i = 0;
        while (a1 + i <= a2 - i) {
            int p = a1 + i, q = a2 - i;
            for (int b = b1; b <= b2; b++) {
                if (p == q) { // ridge line
                    put(c, ridgeAlongX, b, p, y + i, slab == null ? fill : null, slab, false);
                    continue;
                }
                put(c, ridgeAlongX, b, p, y + i, null, stair, true, ridgeAlongX ? S : E);
                put(c, ridgeAlongX, b, q, y + i, null, stair, true, ridgeAlongX ? N : W);
                for (int a = p + 1; a < q; a++) put(c, ridgeAlongX, b, a, y + i, fill, null, false);
            }
            i++;
        }
    }
    private static void put(Canvas c, boolean ridgeAlongX, int b, int a, int y, Block solid, Block slabOrStair, boolean stair, Direction... face) {
        int x = ridgeAlongX ? b : a, z = ridgeAlongX ? a : b;
        if (solid != null) { c.set(x, y, z, solid); return; }
        if (slabOrStair == null) return;
        if (stair) c.stair(x, y, z, slabOrStair, face[0], false);
        else c.slab(x, y, z, slabOrStair, false);
    }
    private static void put(Canvas c, boolean ridgeAlongX, int b, int a, int y, Block solid, Block slab, boolean stair) {
        put(c, ridgeAlongX, b, a, y, solid, slab, stair, new Direction[0]);
    }
    /** Pyramid (hip) roof. */
    public static void hip(Canvas c, int x1, int z1, int x2, int z2, int y, Block stair, Block fill, Block cap) {
        int i = 0;
        while (x1 + i <= x2 - i && z1 + i <= z2 - i) {
            int ax = x1 + i, bx = x2 - i, az = z1 + i, bz = z2 - i;
            for (int x = ax; x <= bx; x++) for (int z = az; z <= bz; z++) {
                boolean edge = x == ax || x == bx || z == az || z == bz;
                if (!edge) { c.set(x, y + i, z, fill); continue; }
                if (ax == bx || az == bz) { c.set(x, y + i, z, cap); continue; }
                Direction f = z == az ? S : z == bz ? N : x == ax ? E : W;
                c.stair(x, y + i, z, stair, f, false);
            }
            i++;
        }
    }
    /** Flat roof slab layer at y with a parapet (height 1) above; optional crenel notches. */
    public static void flatRoof(Canvas c, int x1, int z1, int x2, int z2, int y, Block roof, Block parapet, boolean crenel) {
        c.fill(x1, y, z1, x2, y, z2, roof);
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) {
            if (x != x1 && x != x2 && z != z1 && z != z2) continue;
            if (crenel && ((x + z) & 1) == 1) continue;
            c.set(x, y + 1, z, parapet);
        }
    }

    // ------------------------------------------------------------ domes and towers
    /** Rounded onion-ish dome: radius profile by height (from base). */
    public static void onion(Canvas c, int cx, int cz, int y0, double[] profile, Block shell, Block cap) {
        for (int i = 0; i < profile.length; i++) {
            double r = profile[i];
            if (r < 0.5) { c.set(cx, y0 + i, cz, cap); continue; }
            c.tube(cx, cz, r, y0 + i, y0 + i, shell);
            if (i + 1 < profile.length && profile[i + 1] < r - 0.9) c.cyl(cx, cz, r, y0 + i, y0 + i, shell); // close the top step
        }
    }
    public static final double[] ONION_5 = {3.5, 4.2, 4.4, 4.2, 3.6, 2.9, 2.1, 1.4, 0.8, 0.4};
    public static final double[] ONION_3 = {2.2, 2.7, 2.8, 2.5, 2.0, 1.4, 0.8, 0.4};
    public static final double[] ONION_8 = {6.5, 7.6, 8.1, 8.2, 7.9, 7.3, 6.5, 5.5, 4.4, 3.2, 2.0, 1.0, 0.4};

    /** Finial: pole with a ball and a lightning rod / end rod. */
    public static void finial(Canvas c, int x, int y, int z, Block ball, int pole) {
        c.set(x, y, z, ball);
        for (int i = 1; i <= pole; i++) c.set(x, y + i, z, i == pole ? Blocks.LIGHTNING_ROD.defaultBlockState() : Blocks.END_ROD.defaultBlockState());
    }

    // ------------------------------------------------------------ small props
    public static void hangingLantern(Canvas c, int x, int y, int z, int chain) {
        for (int i = 1; i <= chain; i++) c.set(x, y + i, z, Blocks.CHAIN);
        c.set(x, y, z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    }
    public static void lampPost(Canvas c, int x, int y, int z, int h, Block post) {
        for (int i = 0; i < h; i++) c.set(x, y + i, z, post);
        c.set(x, y + h, z, Blocks.LANTERN);
    }
    public static void bed(Canvas c, int x, int y, int z, Direction head, Block bed) {
        BlockState b = bed.defaultBlockState().setValue(BedBlock.FACING, head);
        c.set(x, y, z, b.setValue(BedBlock.PART, BedPart.FOOT));
        int hx = x + head.getStepX(), hz = z + head.getStepZ();
        c.set(hx, y, hz, b.setValue(BedBlock.PART, BedPart.HEAD));
    }
    public static void table(Canvas c, int x, int y, int z, Block fence, Block plate) {
        c.set(x, y, z, fence); c.set(x, y + 1, z, plate);
    }
    public static void chair(Canvas c, int x, int y, int z, Block stair, Direction facing) { c.stair(x, y, z, stair, facing, false); }
    public static void barrel(Canvas c, int x, int y, int z) { c.set(x, y, z, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP)); }
    public static void chest(Canvas c, int x, int y, int z, Direction f) { c.set(x, y, z, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, f)); }
    public static void cauldron(Canvas c, int x, int y, int z, boolean water) {
        c.set(x, y, z, water ? Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3) : Blocks.CAULDRON.defaultBlockState());
    }
    public static void pot(Canvas c, int x, int y, int z, Block potted) { c.set(x, y, z, potted); }
    public static void candles(Canvas c, int x, int y, int z, Block candle, int n, boolean lit) {
        c.set(x, y, z, candle.defaultBlockState().setValue(CandleBlock.CANDLES, n).setValue(CandleBlock.LIT, lit));
    }
    public static void trapdoor(Canvas c, int x, int y, int z, Block b, Direction f, boolean open, boolean top) { c.trapdoor(x, y, z, b, f, top, open); }
    public static void fenceGate(Canvas c, int x, int y, int z, Block b, Direction f, boolean open) {
        c.set(x, y, z, b.defaultBlockState().setValue(FenceGateBlock.FACING, f).setValue(FenceGateBlock.OPEN, open));
    }
    public static void button(Canvas c, int x, int y, int z, Block b, Direction f) {
        c.set(x, y, z, b.defaultBlockState().setValue(ButtonBlock.FACING, f).setValue(ButtonBlock.FACE, AttachFace.WALL));
    }
    public static void bell(Canvas c, int x, int y, int z) { c.set(x, y, z, Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING)); }
    public static void campfire(Canvas c, int x, int y, int z, boolean lit) { c.set(x, y, z, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, lit)); }
    public static void leavesP(Canvas c, int x, int y, int z, Block leaves) {
        c.set(x, y, z, leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
    }
    public static void vine(Canvas c, int x, int y, int z, Direction onFace) {
        c.set(x, y, z, Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(onFace), true));
    }
    public static void ladder(Canvas c, int x, int y1, int y2, int z, Direction facing) { c.ladder(x, y1, y2, z, facing); }
    public static void snowLayer(Canvas c, int x, int y, int z, int layers) {
        c.set(x, y, z, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers));
    }
    public static void banner(Canvas c, int x, int y, int z, Direction f, Block b) { c.banner(x, y, z, f, b); }
    public static void door(Canvas c, int x, int y, int z, Block door, Direction facing) { c.door(x, y, z, door, facing); }
    public static void sign(Canvas c, int x, int y, int z, Direction f, String... lines) { c.sign(x, y, z, f, Blocks.OAK_WALL_SIGN, lines); }
    public static void sign(Canvas c, int x, int y, int z, Direction f, Block sign, String... lines) { c.sign(x, y, z, f, sign, lines); }

    // ------------------------------------------------------------ cloth + stalls
    /** Striped cloth canopy (wool) over [x1..x2]x[z1..z2] at height y, stripes alternate along the long axis; every gapEvery-th stripe left open for light. */
    public static void canopy(Canvas c, int x1, int z1, int x2, int z2, int y, Block[] colors, boolean stripesAlongX, int gapEvery) {
        int k = 0;
        if (stripesAlongX) {
            for (int z = z1; z <= z2; z++, k++) for (int x = x1; x <= x2; x++) {
                if (gapEvery > 0 && ((x - x1) % gapEvery == gapEvery - 1) && ((z - z1) % 2 == 0)) continue;
                c.set(x, y, z, colors[(x - x1) / 2 % colors.length]);
            }
        } else {
            for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) {
                if (gapEvery > 0 && ((z - z1) % gapEvery == gapEvery - 1) && ((x - x1) % 2 == 0)) continue;
                c.set(x, y, z, colors[(z - z1) / 2 % colors.length]);
            }
        }
    }
    public static final Block[] CLOTH_WARM = {Blocks.RED_WOOL, Blocks.WHITE_WOOL, Blocks.ORANGE_WOOL, Blocks.WHITE_WOOL};
    public static final Block[] CLOTH_BLUE = {Blocks.BLUE_WOOL, Blocks.WHITE_WOOL, Blocks.LIGHT_BLUE_WOOL, Blocks.WHITE_WOOL};
    public static final Block[] CLOTH_GREEN = {Blocks.GREEN_WOOL, Blocks.WHITE_WOOL, Blocks.LIME_WOOL, Blocks.WHITE_WOOL};
    public static final Block[] CLOTH_GOLD = {Blocks.YELLOW_WOOL, Blocks.ORANGE_WOOL, Blocks.RED_WOOL, Blocks.ORANGE_WOOL};
    public static final Block[] CLOTH_PURPLE = {Blocks.PURPLE_WOOL, Blocks.MAGENTA_WOOL, Blocks.WHITE_WOOL, Blocks.MAGENTA_WOOL};

    /** Goods dressing for a counter top cell: kind picks from themed block lists, hash picks which. */
    public static void goods(Canvas c, int x, int y, int z, String kind, Direction facing) {
        int h = c.hash(x, y, z);
        Block[] list = switch (kind) {
            case "spice" -> new Block[]{Blocks.ORANGE_TERRACOTTA, Blocks.RED_TERRACOTTA, Blocks.YELLOW_TERRACOTTA, Blocks.BROWN_TERRACOTTA, Blocks.DRIED_KELP_BLOCK, Blocks.HAY_BLOCK, Blocks.POTTED_RED_TULIP, Blocks.POTTED_ORANGE_TULIP, Blocks.COCOA};
            case "glass" -> new Block[]{Blocks.GLASS, Blocks.LIGHT_BLUE_STAINED_GLASS, Blocks.ORANGE_STAINED_GLASS, Blocks.BREWING_STAND, Blocks.POTTED_BLUE_ORCHID, Blocks.CANDLE, Blocks.GLASS_PANE, Blocks.LIME_STAINED_GLASS};
            case "metal" -> new Block[]{Blocks.IRON_BLOCK, Blocks.RAW_IRON_BLOCK, Blocks.COPPER_BLOCK, Blocks.RAW_COPPER_BLOCK, Blocks.ANVIL, Blocks.GRINDSTONE, Blocks.IRON_BARS, Blocks.GOLD_BLOCK};
            case "food" -> new Block[]{Blocks.MELON, Blocks.PUMPKIN, Blocks.HAY_BLOCK, Blocks.CAKE, Blocks.POTTED_RED_MUSHROOM, Blocks.BEE_NEST, Blocks.BARREL, Blocks.GREEN_WOOL};
            case "arms" -> new Block[]{Blocks.TNT, Blocks.DISPENSER, Blocks.IRON_TRAPDOOR, Blocks.CHEST, Blocks.BLACKSTONE, Blocks.COAL_BLOCK, Blocks.BARREL, Blocks.TARGET};
            case "wood" -> new Block[]{Blocks.OAK_LOG, Blocks.SPRUCE_LOG, Blocks.BIRCH_LOG, Blocks.OAK_PLANKS, Blocks.BARREL, Blocks.STRIPPED_SPRUCE_LOG};
            case "fur" -> new Block[]{Blocks.WHITE_WOOL, Blocks.GRAY_WOOL, Blocks.BROWN_WOOL, Blocks.LIGHT_GRAY_WOOL, Blocks.WHITE_CARPET, Blocks.GRAY_CARPET};
            case "fish" -> new Block[]{Blocks.BARREL, Blocks.WET_SPONGE, Blocks.TUBE_CORAL_BLOCK, Blocks.PRISMARINE, Blocks.BLUE_ICE, Blocks.POTTED_BLUE_ORCHID, Blocks.DRIED_KELP_BLOCK};
            case "ore" -> new Block[]{Blocks.RAW_IRON_BLOCK, Blocks.RAW_COPPER_BLOCK, Blocks.RAW_GOLD_BLOCK, Blocks.COAL_BLOCK, Blocks.IRON_ORE, Blocks.COPPER_ORE, Blocks.GOLD_ORE, Blocks.REDSTONE_BLOCK};
            default -> new Block[]{Blocks.BARREL, Blocks.CHEST, Blocks.HAY_BLOCK};
        };
        Block b = list[h % list.length];
        BlockState st = b.defaultBlockState();
        if (b instanceof ChestBlock) st = st.setValue(ChestBlock.FACING, facing);
        if (b instanceof BarrelBlock) st = st.setValue(BarrelBlock.FACING, Direction.UP);
        if (b instanceof CandleBlock) st = st.setValue(CandleBlock.CANDLES, 1 + h % 4);
        if (b instanceof AnvilBlock) st = st.setValue(AnvilBlock.FACING, facing.getClockWise());
        if (b instanceof GrindstoneBlock) st = st.setValue(GrindstoneBlock.FACE, AttachFace.FLOOR).setValue(GrindstoneBlock.FACING, facing);
        if (b instanceof CocoaBlock) st = Blocks.HAY_BLOCK.defaultBlockState();
        if (b instanceof DispenserBlock) st = st.setValue(DispenserBlock.FACING, facing);
        c.set(x, y, z, st);
    }

    private static int[] st(Direction front, int x0, int z0, int a, int d) {
        return switch (front) {
            case SOUTH -> new int[]{x0 + a, z0 + 2 - d};
            case NORTH -> new int[]{x0 + a, z0 + d};
            case EAST -> new int[]{x0 + 2 - d, z0 + a};
            default -> new int[]{x0 + d, z0 + a};
        };
    }
    /**
     * Open-front market stall. (x0,z0) = min corner of the footprint; width w along the front, depth 3.
     * front = direction customers stand (the open side). Counter on the front row, shelves on the back row, striped canopy, lantern.
     */
    public static void stall(Canvas c, int x0, int z0, int w, Direction front, Block[] cloth, Block post, Block counter, String goods) {
        for (int a = 0; a < w; a++) for (int d = 0; d < 3; d++) {
            int[] p = st(front, x0, z0, a, d);
            c.fill(p[0], 1, p[1], p[0], 4, p[1], Blocks.AIR);
            if (d == 0) { c.set(p[0], 1, p[1], counter); goods(c, p[0], 2, p[1], goods, front); }
            else if (d == 2) {
                c.set(p[0], 1, p[1], Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
                if (a % 2 == 0) goods(c, p[0], 2, p[1], goods, front);
                else c.set(p[0], 2, p[1], Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, front));
            }
        }
        for (int a : new int[]{0, w - 1}) for (int d : new int[]{0, 2}) {
            int[] p = st(front, x0, z0, a, d);
            for (int y = 2; y <= 4; y++) c.set(p[0], y, p[1], post);
            if (d == 0) c.set(p[0], 1, p[1], post);
        }
        for (int a = -1; a <= w; a++) for (int d = -1; d <= 2; d++) {
            int[] p = st(front, x0, z0, a, d);
            c.set(p[0], 5, p[1], cloth[Math.floorMod(a + 1, cloth.length)]);
        }
        int[] l = st(front, x0, z0, w / 2, 1);
        hangingLantern(c, l[0], 4, l[1], 0);
    }
    /** Cell behind the counter where the merchant stands (local x, z). */
    public static int[] stallNpc(Direction front, int x0, int z0, int w) { return st(front, x0, z0, w / 2, 1); }

    // ------------------------------------------------------------ trees
    public static void palm(Canvas c, int x, int y, int z, int h, int lean) {
        // lean: 0..3 = direction of the bend (N,E,S,W) ; trunk bends one block half-way
        Direction d = Direction.from2DDataValue(lean & 3);
        int tx = x, tz = z;
        for (int i = 0; i < h; i++) {
            if (i == h / 2 || i == (h * 3) / 4) { tx += d.getStepX(); tz += d.getStepZ(); }
            c.set(tx, y + i, tz, Blocks.JUNGLE_LOG);
        }
        int top = y + h;
        c.set(tx, top, tz, Blocks.JUNGLE_LOG);
        Block lf = Blocks.JUNGLE_LEAVES;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int[] dd : dirs) {
            boolean diag = dd[0] != 0 && dd[1] != 0;
            int len = diag ? 2 : 3;
            for (int i = 1; i <= len; i++) {
                int dy = i >= len ? -1 : (i == 1 ? 1 : 0);
                if (!diag && i == len) dy = -2 + (i == 1 ? 1 : 0);
                leavesP(c, tx + dd[0] * i, top + dy + (i == 1 ? 0 : 0), tz + dd[1] * i, lf);
            }
        }
        leavesP(c, tx, top + 1, tz, lf);
        c.set(tx + 1, top - 1, tz, Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.AGE, 2).setValue(CocoaBlock.FACING, Direction.WEST));
    }
    /** Conifer: trunk + stacked leaf rings. */
    public static void spruce(Canvas c, int x, int y, int z, int h, boolean snowy) {
        for (int i = 0; i < h; i++) c.set(x, y + i, z, Blocks.SPRUCE_LOG);
        for (int i = 0; i < h - 1; i++) {
            int layer = h - 1 - i; // 0 at the top
            int r = layer == 0 ? 0 : (layer % 3 == 1 ? 1 : (layer % 3 == 2 ? 2 : 1)) + (layer > 5 ? 1 : 0);
            if (layer < 1) r = 0;
            if (i < 2) continue;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.abs(dx) + Math.abs(dz) > r + (r > 1 ? 1 : 0)) continue;
                if (dx == 0 && dz == 0) continue;
                leavesP(c, x + dx, y + i, z + dz, Blocks.SPRUCE_LEAVES);
            }
        }
        leavesP(c, x, y + h, z, Blocks.SPRUCE_LEAVES);
        if (snowy) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (c.isAirAt(x + dx, y + h + 0, z + dz) && (dx == 0 || dz == 0)) { /* leave */ }
    }
    public static void cactus(Canvas c, int x, int y, int z, int h) {
        for (int i = 0; i < h; i++) c.set(x, y + i, z, Blocks.CACTUS);
        c.set(x, y - 1, z, Blocks.SAND);
    }
    public static void deadBush(Canvas c, int x, int y, int z) { c.set(x, y, z, Blocks.DEAD_BUSH); }
    public static void jungleTree(Canvas c, int x, int y, int z, int h) {
        for (int i = 0; i < h; i++) c.set(x, y + i, z, Blocks.JUNGLE_LOG);
        for (int dy = 0; dy < 4; dy++) {
            int r = dy == 0 ? 2 : dy == 1 ? 3 : dy == 2 ? 2 : 1;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r + 1) continue;
                if (dx == 0 && dz == 0 && dy < 3) continue;
                leavesP(c, x + dx, y + h - 2 + dy, z + dz, Blocks.JUNGLE_LEAVES);
            }
        }
    }
    public static void oak(Canvas c, int x, int y, int z, int h) {
        for (int i = 0; i < h; i++) c.set(x, y + i, z, Blocks.OAK_LOG);
        for (int dy = 0; dy < 4; dy++) {
            int r = dy == 0 ? 2 : dy == 1 ? 3 : dy == 2 ? 2 : 1;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.abs(dx) == r && Math.abs(dz) == r && r > 1) continue;
                if (dx == 0 && dz == 0 && dy < 3) continue;
                leavesP(c, x + dx, y + h - 3 + dy, z + dz, Blocks.OAK_LEAVES);
            }
        }
    }

    // ------------------------------------------------------------ misc structures
    /** Octagonal-ish round basin with water, a pillar and a lantern. */
    public static void fountain(Canvas c, int cx, int cz, int r, Block rim, Block slab, Block pillar, Block water) {
        c.cyl(cx, cz, r, 0, 0, rim);
        c.cyl(cx, cz, r, 1, 1, rim);
        c.cyl(cx, cz, r - 1.2, 1, 1, Blocks.WATER);
        c.set(cx, 1, cz, pillar);
        for (int y = 2; y <= 4; y++) c.set(cx, y, cz, pillar);
        c.set(cx, 5, cz, Blocks.CHISELED_SANDSTONE);
        c.set(cx, 6, cz, Blocks.LANTERN);
        for (Direction d : new Direction[]{N, E, S, W}) c.slab(cx + d.getStepX() * 2, 2, cz + d.getStepZ() * 2, slab == null ? Blocks.SANDSTONE_SLAB : slab, false);
    }
    public static void well(Canvas c, int cx, int cz, Block rim, Block post, Block roofStair, int y) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) { c.set(cx, y, cz, Blocks.WATER); c.set(cx, y - 1, cz, Blocks.WATER); continue; }
            c.set(cx + dx, y, cz + dz, rim);
        }
        for (int dx : new int[]{-1, 1}) for (int i = 1; i <= 3; i++) c.set(cx + dx, y + i, cz, post);
        c.fill(cx - 1, y + 4, cz, cx + 1, y + 4, cz, post);
        c.stair(cx - 1, y + 4, cz, roofStair, Direction.WEST, false);
        c.stair(cx + 1, y + 4, cz, roofStair, Direction.EAST, false);
        c.set(cx, y + 4, cz, post);
        c.set(cx, y + 3, cz, Blocks.CHAIN);
        c.set(cx, y + 2, cz, Blocks.CHAIN);
        c.set(cx, y + 1, cz, Blocks.CAULDRON);
    }
    /** Bench (two stairs back to back). */
    public static void bench(Canvas c, int x, int y, int z, Block stair, Direction facing, int len) {
        boolean alongX = facing.getAxis() == Direction.Axis.Z;
        for (int i = 0; i < len; i++) c.stair(alongX ? x + i : x, y, alongX ? z : z + i, stair, facing, false);
    }
    public static void crateStack(Canvas c, int x, int y, int z, int h, Block crate) {
        for (int i = 0; i < h; i++) { if (i % 2 == 0) c.set(x, y + i, z, crate); else barrel(c, x, y + i, z); }
    }
    /** Dye-coloured wool bundle on a rack (hanging cloth) - vertical strip. */
    public static void hangCloth(Canvas c, int x, int y, int z, int len, Block wool) {
        for (int i = 0; i < len; i++) c.set(x, y - i, z, wool);
    }
    public static BlockState slabState(Block slab, boolean top) { return slab.defaultBlockState().setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM); }
    public static BlockState stairState(Block stair, Direction f, boolean top) { return stair.defaultBlockState().setValue(StairBlock.FACING, f).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM); }
}
