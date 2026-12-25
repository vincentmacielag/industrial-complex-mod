/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.world.Sites;
import net.indcomplex.property.LotPrice;
import net.indcomplex.property.PadLots;
import net.indcomplex.property.Property;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** Nation towns (72x72): market / mining / port / industrial / farming / blackmarket variants, with shops, guards, lots for sale. */
final class Towns {
    private Towns() {}
    static final int SIZE = 104, CORE = 72, INSET = 16;
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    /** variant -> shop keys */
    static final Map<String, String[]> SHOPS = new LinkedHashMap<>();
    static final Map<String, String> SHOP_NAMES = new LinkedHashMap<>();
    static {
        SHOPS.put("market", new String[]{"general", "food", "builders"});
        SHOPS.put("mining", new String[]{"ore", "tools"});
        SHOPS.put("port", new String[]{"fish", "shipping", "chandler"});
        SHOPS.put("industrial", new String[]{"machines", "scrap", "metals"});
        SHOPS.put("farming", new String[]{"seeds", "farmstand"});
        SHOPS.put("blackmarket", new String[]{"arms", "fence", "den"});
        String[][] nm = {{"general", "General Store"}, {"food", "Food Market"}, {"builders", "Builders Supply"}, {"ore", "Ore Buyer"}, {"tools", "Tool Shop"},
                {"fish", "Fish Market"}, {"shipping", "Shipping Office"}, {"chandler", "Ship Chandler"}, {"machines", "Machine Dealer"}, {"scrap", "Scrap Yard"},
                {"metals", "Metal Supplier"}, {"seeds", "Seed Store"}, {"farmstand", "Farm Stand"}, {"arms", "Back-Alley Arms"}, {"fence", "The Fence"}, {"den", "Smuggler's Den"}};
        for (String[] n : nm) SHOP_NAMES.put(n[0], n[1]);
    }
    static boolean isVariant(String k) { return SHOPS.containsKey(k); }
    static String settlementKind(String variant) { return variant.equals("port") ? "port" : variant.equals("farming") ? "village" : "town"; }

    static K.Style style(String n) {
        BlockState air = Cities.b(Blocks.AIR);
        return switch (n) {
            case "valemont" -> new K.Style(B.QUARTZ, B.SMOOTH_QUARTZ, B.QUARTZ_BR, B.QUARTZ_PIL, B.DIO_P, B.GLASS_PANE, Blocks.PRISMARINE_BRICK_STAIRS, Cities.b(Blocks.PRISMARINE_BRICKS), B.QUARTZ, 1, B.QUARTZ, Blocks.SPRUCE_DOOR, B.QUARTZ);
            case "red_mesa" -> new K.Style(Cities.b(Blocks.WHITE_TERRACOTTA), B.ORANGE_TERRA, B.BROWN_TERRA, B.BROWN_TERRA, B.CUT_SAND, B.GLASS_PANE, Blocks.MUD_BRICK_STAIRS, B.BROWN_TERRA, B.ORANGE_TERRA, 1, B.ORANGE_TERRA, Blocks.ACACIA_DOOR, B.CUT_SAND);
            case "verdant" -> new K.Style(Cities.b(Blocks.JUNGLE_PLANKS), Cities.b(Blocks.STRIPPED_JUNGLE_LOG), Cities.b(Blocks.MOSSY_COBBLESTONE), Cities.b(Blocks.JUNGLE_LOG), B.OAK_PLANKS, B.GLASS_PANE, Blocks.JUNGLE_STAIRS, Cities.b(Blocks.JUNGLE_PLANKS), Cities.b(Blocks.JUNGLE_PLANKS), 0, B.OAK_PLANKS, Blocks.JUNGLE_DOOR, Cities.b(Blocks.JUNGLE_SLAB));
            case "ironhaven" -> new K.Style(B.BRICKS, B.CG, B.CG, B.CG, B.DEEP_P, B.GRAY_PANE, Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, B.BRICKS, 0, B.CG, Blocks.IRON_DOOR, B.CG);
            case "brinehold" -> new K.Style(B.SPRUCE_PLANKS, B.DARK_LOG, B.DARK_PLANKS, B.DARK_LOG, B.OAK_PLANKS, B.GLASS_PANE, Blocks.SPRUCE_STAIRS, B.SPRUCE_PLANKS, B.SPRUCE_PLANKS, 0, B.OAK_PLANKS, Blocks.JUNGLE_DOOR, B.OAK_PLANKS);
            case "tarnfell", "kaldera", "sunreach" -> NewStyle.townStyle(n);
            case "saltmarsh" -> new K.Style(Cities.b(Blocks.MANGROVE_PLANKS), Cities.b(Blocks.MANGROVE_LOG), Cities.b(Blocks.MUD_BRICKS), Cities.b(Blocks.MANGROVE_LOG), Cities.b(Blocks.MANGROVE_PLANKS), B.GLASS_PANE, Blocks.MANGROVE_STAIRS, Cities.b(Blocks.MANGROVE_PLANKS), Cities.b(Blocks.MANGROVE_PLANKS), 0, Cities.b(Blocks.MANGROVE_PLANKS), Blocks.MANGROVE_DOOR, Cities.b(Blocks.MANGROVE_SLAB));
            default -> new K.Style(B.BRICKS, B.CG, B.CG, B.CG, B.AND_P, B.GRAY_PANE, Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, B.BRICKS, 0, B.CG, Blocks.SPRUCE_DOOR, B.CG);
        };
    }
    static BlockState[] ground(String n) {
        return n.equals("valemont") || n.equals("brinehold") ? new BlockState[]{B.GRASS} : oldGround(n);
    }
    static BlockState[] oldGround(String n) {
        return switch (n) {
            case "valemont", "brinehold" -> new BlockState[]{B.SAND, B.SAND, B.GRASS, B.PATH};
            case "red_mesa" -> new BlockState[]{B.RED_SAND, B.RED_SAND, B.COARSE, B.ORANGE_TERRA};
            case "tarnfell", "kaldera", "sunreach" -> new BlockState[]{NewStyle.groundBlock(n)};
            case "saltmarsh" -> new BlockState[]{Cities.b(Blocks.MUD), B.GRASS, Cities.b(Blocks.MUD), B.COARSE};
            case "ironhaven" -> new BlockState[]{B.STONE, B.COBBLE, B.GRASS, B.STONE};
            case "ostrand" -> new BlockState[]{B.GRASS, B.COARSE, B.GRASS, B.PODZOL};
            default -> new BlockState[]{B.GRASS, B.GRASS, B.PODZOL, B.COARSE};
        };
    }

    // ------------------------------------------------------------------ build
    static void build(Canvas c0, String nation, String variant, int salt) {
        K.curNation = nation;
        K.ground(c0, 0, 0, SIZE - 1, SIZE - 1, ground(nation));
        Canvas c = c0.sub(INSET, INSET, CORE, CORE);
        build0(c, nation, variant, salt);
        c.finish(); c.merge();
        Ring6.town(c0, nation, variant, salt);
        c0.after.add(() -> { if (c0.lv instanceof net.minecraft.server.level.ServerLevel lv && ground(nation)[0].is(Blocks.GRASS_BLOCK)) Estate.matchGround(lv, c0.wx, c0.wy, c0.wz); });
    }
    static void build0(Canvas c, String nation, String variant, int salt) {
        K.Style st = style(nation);
        boolean shady = variant.equals("blackmarket");
        K.ground(c, 0, 0, 71, 71, ground(nation));
        BlockState road1 = shady ? B.COARSE : B.PATH, road2 = shady ? B.GRAVEL : B.GRAVEL;
        K.road(c, 0, 34, 71, 37, road1, road1, road2);
        K.road(c, 34, 0, 37, 71, road1, road1, road2);
        K.well(c, 35, 35, B.COBBLE);
        Sites6.lamp(c, 5, 33); Sites6.lamp(c, 28, 38); Sites6.lamp(c, 43, 33); Sites6.lamp(c, 66, 38);
        // shops north of the street, doors facing the street (south)
        String[] keys = SHOPS.get(variant);
        int[] xs = keys.length == 3 ? new int[]{6, 41, 55} : new int[]{8, 48};
        int w = keys.length == 3 ? 12 : 14;
        if (keys.length == 3) xs = new int[]{2, 18, 48};
        for (int i = 0; i < keys.length; i++) {
            int x = xs[i];
            int xw = Math.min(w, 70 - x);
            K.house(c, st, x, 22, xw, 9, 1, S, salt + i);
            int dx = x + xw / 2;
            c.sign(dx, 3, 31, S, Blocks.OAK_WALL_SIGN, "", SHOP_NAMES.get(keys[i]), Nation.get(nation).adjective(), "");
            c.npc(x + 3, 1, 26, nation + "_" + keys[i], "merchant");
            c.fill(x + 1, 1, 27, x + xw - 2, 1, 27, shady ? B.DARK_PLANKS : B.OAK_PLANKS);
        }
        // guards
        int guards = variant.equals("farming") ? 2 : variant.equals("port") ? 6 : 5;
        int[][] gp = {{3, 38}, {68, 38}, {38, 3}, {38, 68}, {32, 33}, {40, 38}};
        for (int i = 0; i < guards; i++) c.npc(gp[i][0], 1, gp[i][1], nation, "guard");
        K.flagpole(c, 38, 31, 9);
        K.flag(c, 39, 9, 31, 4, 3, Cities.b(Blocks.RED_WOOL), B.CW, true, salt % 5);
        // variant dressing
        switch (variant) {
            case "mining" -> {
                for (int i = 0; i < 6; i++) { c.fill(52 + (i % 3) * 3, 1, 44 + (i / 3) * 3, 53 + (i % 3) * 3, 1 + (i % 2), 45 + (i / 3) * 3, i % 2 == 0 ? B.COAL : B.RAW_IRON); }
                c.fill(60, 1, 10, 70, 1, 10, B.RAIL); c.fill(60, 1, 11, 70, 1, 11, B.DARK_PLANKS);
                c.fill(0, 1, 8, 0, 5, 8, B.DARK_LOG); c.fill(0, 1, 14, 0, 5, 14, B.DARK_LOG); c.fill(0, 5, 8, 0, 5, 14, B.DARK_LOG);
                c.fill(1, 1, 9, 12, 5, 13, B.STONE); c.clear(1, 1, 10, 12, 3, 12); c.set(2, 3, 11, B.LANTERN);
            }
            case "industrial" -> {
                for (int cx : new int[]{60, 66}) { c.cyl(cx, 8, 2.5, 1, 22, B.BRICKS); c.cyl(cx, 8, 1.5, 3, 22, B.AIR); c.cyl(cx, 8, 2.5, 22, 22, B.CBK); }
                Cities.crane(c, 12, 12); K.crates(c, 24, 12, 5);
            }
            case "farming" -> {
                for (int fx = 4; fx < 60; fx += 16) {
                    c.fill(fx, 0, 2, fx + 12, 0, 16, Cities.b(Blocks.FARMLAND)); c.fill(fx + 6, 0, 2, fx + 6, 0, 16, B.WATER);
                    c.fill(fx, 1, 2, fx + 12, 1, 16, Cities.b(Blocks.WHEAT)); c.fill(fx + 6, 1, 2, fx + 6, 1, 16, B.AIR);
                    c.walls(fx - 1, 1, 1, fx + 13, 1, 17, B.OAK_FENCE);
                }
                K.house(c, st, 58, 40, 12, 10, 2, N, salt + 7); // barn-ish
            }
            case "port" -> {
                c.fill(0, -5, 55, 71, -5, 71, B.SAND); c.fill(0, -4, 56, 71, 0, 71, B.WATER);
                c.fill(0, 0, 55, 71, 0, 55, B.COBBLE);
                c.fill(30, 1, 56, 33, 1, 66, B.OAK_PLANKS); c.fill(30, 0, 56, 33, 0, 66, B.OAK_PLANKS);
                for (int zz = 57; zz <= 66; zz += 3) { c.fill(30, -4, zz, 30, 0, zz, B.DARK_LOG); c.fill(33, -4, zz, 33, 0, zz, B.DARK_LOG); }
                Cities.ship(c, 36, 60, 22); K.crates(c, 31, 58, 3);
                c.set(1, 1, 54, Factions.BATTERY.get().defaultBlockState().setValue(ShoreBattery.FACING, S));
                c.set(70, 1, 54, Factions.BATTERY.get().defaultBlockState().setValue(ShoreBattery.FACING, S));
            }
            case "blackmarket" -> {
                for (int x = 6; x < 66; x += 12) K.stall(c, x, 40, 7, 4, B.CBK, B.CG, B.DARK_PLANKS, salt + x, S);
                for (int x = 4; x < 70; x += 9) c.set(x, 4, 38, B.LANTERN.setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
            }
            default -> {
                for (int x = 6; x < 30; x += 9) K.stall(c, x, 40, 6, 4, B.CR, B.CW, B.OAK_PLANKS, salt + x, S);
            }
        }
        for (int[] t : new int[][]{{3, 3}, {68, 66}, {20, 66}}) if (!variant.equals("port") || t[1] < 50) {
            if (nation.equals("valemont") || nation.equals("brinehold")) K.palm(c, t[0], t[1], 6); else K.tree(c, t[0], t[1], 6, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
        }
        // lots for sale
        int plotN = variant.equals("farming") ? 2 : variant.equals("port") ? 4 : 4 + (salt & 1);
        int pz = variant.equals("port") ? 42 : 56, pd = variant.equals("port") ? 10 : 13;
        Direction front = variant.equals("port") ? Direction.NORTH : Direction.SOUTH;
        if (front == Direction.SOUTH) c.fill(3, 0, pz + pd, 70, 0, pz + pd + 1, B.PATH);
        for (int i = 0; i < plotN; i++) {
            if (front == Direction.NORTH) c.fill(8 + 14 * i, 0, 38, 9 + 14 * i, 0, pz - 1, B.PATH);
            padPlot(c, nation, 3 + 14 * i, pz, 12, pd, front, (i & 1) == 0 ? "shop" : "warehouse", i);
        }
        if (variant.equals("industrial")) landPlot(c, nation, st, 4, 40, 22, 12, "factory");
        else if (!variant.equals("farming") && !variant.equals("port")) landPlot(c, nation, st, 36, 40, 14, 10, "workshop");
    }

    /** A finished pad shop or warehouse (property/PadLots) for sale, with its board standing in front of it. */
    static void padPlot(Canvas c, String nation, int x, int z, int w, int d, Direction front, String kind, int i) {
        for (net.indcomplex.world.Canvas.Label l : PadLots.draw(c::set, nation, kind, x, z, w, d, front, i)) {
            net.indcomplex.world.Canvas.Label q = Estate.world(c, l);
            c.after.add(() -> { if (c.lv instanceof net.minecraft.server.level.ServerLevel lv) Sites.label(lv, q.x(), q.y(), q.z(), q.facing(), q.scale(), q.text(), q.color()); });
        }
        BlockPos b = PadLots.board(x, z, w, d, front);
        saleBoard(c, b.getX(), b.getY(), b.getZ(), front);
        c.lots.add(new Canvas.LotSpec(x, z, x + w - 1, z + d - 1, PadLots.HEIGHT, kind, LotPrice.of(nation, kind, w * d, LotPrice.BUILT)));
    }

    /** Bare land for sale: the ground of the town, a post at every corner, a path from the street (north) and the board. */
    static void landPlot(Canvas c, String nation, K.Style st, int x, int z, int w, int d, String kind) {
        c.fill(x, 0, z, x + w - 1, 0, z + d - 1, ground(nation)[0]);
        for (int cx : new int[]{x, x + w - 1}) for (int cz : new int[]{z, z + d - 1}) {
            c.fill(cx, 1, cz, cx, 2, cz, st.post());
            if (cz == z) c.set(cx, 3, cz, net.indcomplex.world.Lamps.flood(Direction.UP));
        }
        c.fill(x + w / 2 - 1, 0, 38, x + w / 2, 0, z - 1, B.PATH);
        saleBoard(c, x + w / 2 + 2, 1, z, Direction.NORTH);
        c.lots.add(new Canvas.LotSpec(x, z, x + w - 1, z + d - 1, 10, kind, LotPrice.of(nation, kind, w * d, LotPrice.LAND)));
    }

    /** The property board, placed on the ground by the drawing; PropertyExt takes it over and writes it. */
    static void saleBoard(Canvas c, int x, int y, int z, Direction front) {
        c.set(x, y, z, Property.FOR_SALE_SIGN.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, front));
    }

    static void plot(Canvas c, String nation, int x, int z, int w, int d, String kind, int i) {
        c.fill(x, 0, z, x + w - 1, 0, z + d - 1, B.COARSE);
        c.walls(x, 1, z, x + w - 1, 1, z + d - 1, B.OAK_FENCE);
        c.clear(x + w / 2, 1, z + d - 1, x + w / 2, 1, z + d - 1); // gate gap
        c.fill(x, 1, z + d - 1, x, 2, z + d - 1, B.DARK_LOG);
        long p = LotPrice.of(nation, kind, w * d, LotPrice.LAND);
        c.set(x + w / 2 - 2, 1, z + d, B.OAK_FENCE);
        c.standingSign(x + w / 2 - 2, 2, z + d, 0, Blocks.OAK_SIGN, "LAND FOR SALE", cap(kind) + " plot", "build it yourself", "$" + p);
        c.lots.add(new Canvas.LotSpec(x, z, x + w - 1, z + d - 1, 10, kind, p));
    }

    /** Empty shell: walls + roof + big door, nothing inside. Door faces north (the street). */
    static void shell(Canvas c, String nation, K.Style st, int x, int z, int w, int d, String kind, boolean sell) {
        int h = 6;
        c.fill(x, 0, z, x + w - 1, 0, z + d - 1, B.CLG);
        c.clear(x + 1, 1, z + 1, x + w - 2, h + 1, z + d - 2);
        c.walls(x, 1, z, x + w - 1, h, z + d - 1, st.wall());
        for (int cx : new int[]{x, x + w - 1}) for (int cz : new int[]{z, z + d - 1}) c.fill(cx, 1, cz, cx, h, cz, st.post());
        int dx = x + w / 2;
        c.clear(dx - 2, 1, z, dx + 2, 4, z);
        c.fill(dx - 3, 1, z, dx - 3, 5, z, st.post()); c.fill(dx + 3, 1, z, dx + 3, 5, z, st.post()); c.fill(dx - 3, 5, z, dx + 3, 5, z, st.post());
        for (int i = x + 3; i < x + w - 3; i += 4) { c.fill(i, 4, z + d - 1, i, 5, z + d - 1, st.pane()); c.fill(x, 4, z + 3, x, 5, z + 3, st.pane()); c.fill(x + w - 1, 4, z + 3, x + w - 1, 5, z + 3, st.pane()); }
        K.flatRoof(c, x, z, x + w - 1, z + d - 1, h + 1, B.CG, B.CLG);
        if (!sell) return;
        long p = LotPrice.of(nation, kind, w * d, LotPrice.BUILT);
        c.set(dx + 4, 1, z - 1, B.OAK_FENCE);
        c.standingSign(dx + 4, 2, z - 1, 8, Blocks.OAK_SIGN, "FOR SALE", cap(kind), "$" + p, "empty shell");
        c.lots.add(new Canvas.LotSpec(x, z, x + w - 1, z + d - 1, h + 2, kind, p));
    }

    /** Capital real-estate district (see Estate). */
    static void estate(Canvas c0, String nation) { K.curNation = nation; Estate.build(c0, nation); }

    /** The estate as it was built up to 0.2.x, unchanged: EstateSwap records it (never places it) to know which blocks of an old world are ours. */
    static void oldEstate(Canvas c0, String nation) {
        K.curNation = nation;
        K.ground(c0, 0, 0, SIZE - 1, SIZE - 1, oldGround(nation));
        Canvas c = c0.sub(INSET, INSET, CORE, CORE);
        estate0(c, nation);
        c.finish(); c.merge();
        Ring6.estateRing(c0, nation);
    }
    static void estate0(Canvas c, String nation) {
        K.Style st = style(nation);
        K.ground(c, 0, 0, 71, 71, oldGround(nation));
        K.road(c, 0, 33, 71, 37, B.PATH, B.GRAVEL);
        K.flagpole(c, 36, 31, 9);
        K.flag(c, 37, 9, 31, 4, 3, Cities.b(Blocks.RED_WOOL), B.CW, true, 2);
        c.sign(34, 2, 31, S, Blocks.OAK_WALL_SIGN, "", "Real Estate", Nation.get(nation).adjective() + " lots", "");
        shell(c, nation, st, 4, 20, 22, 10, "factory", true);
        shell(c, nation, st, 40, 20, 14, 9, "workshop", true);
        for (int i = 0; i < 5; i++) plot(c, nation, 3 + 14 * i, 42, 12, 12, i % 2 == 0 ? "shop" : "warehouse", i);
        c.npc(33, 1, 38, nation, "guard"); c.npc(40, 1, 38, nation, "guard");
    }
    static String cap(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
