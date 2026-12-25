/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.arch;

import java.util.Random;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Lamps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Square furniture. Canonical frame (front = v 0 side), y = 0 is the ground block, blocks stand from y = 1. */
public final class Props {
    static final Direction OUT = Direction.SOUTH, IN = Direction.NORTH, E = Direction.EAST, W = Direction.WEST;
    private Props() {}

    public static int[] size(String kind) {
        return switch (kind) {
            case "fountain" -> new int[]{13, 13}; case "fountain_small", "statue", "blossom_tree" -> new int[]{7, 7}; case "stall" -> new int[]{5, 3}; case "cafe" -> new int[]{7, 5};
            case "planter_tree", "well" -> new int[]{3, 3}; case "bench" -> new int[]{3, 1}; case "bunting" -> new int[]{15, 1}; case "boat" -> new int[]{5, 11}; case "pier" -> new int[]{5, 17};
            case "bridge" -> new int[]{5, 9}; case "steps", "water_tank", "palm", "snowy_spruce" -> new int[]{5, 5}; case "billboard" -> new int[]{9, 2}; case "fire_escape" -> new int[]{4, 2};
            case "firewood", "clay_pots" -> new int[]{3, 1}; case "hammock" -> new int[]{5, 1}; case "drying_rack" -> new int[]{5, 2};
            default -> new int[]{1, 1}; // signpost, stone_lantern, mailbox, vending ...
        };
    }

    public static void build(Arch.Put put, String nation, String kind, int x, int y, int z, Direction front, long seed) {
        int[] s = size(kind); Buf b = new Buf(s[0], s[1], 24);
        St st = St.of(nation); Random r = new Random(seed * 0x9E3779B97F4A7C15L + kind.hashCode());
        switch (kind) {
            case "fountain" -> fountain(b, st, 13, r); case "fountain_small" -> fountainSmall(b, st, r);
            case "stall" -> stall(b, st, r); case "cafe" -> cafe(b, st, r); case "planter_tree" -> planterTree(b, st, r);
            case "statue" -> statue(b, st, r); case "bench" -> bench(b, st); case "bunting" -> bunting(b, st, r); case "well" -> well(b, st);
            case "boat" -> boat(b, st, r); case "pier" -> pier(b, st, r); case "bridge" -> bridge(b, st, nation, r); case "steps" -> steps(b, st);
            case "signpost" -> signpost(b, st); case "water_tank" -> waterTank(b, 0, 0, 1, seed); case "billboard" -> billboard(b, r);
            case "fire_escape" -> fireEscape(b); case "palm" -> palm(b, r); case "blossom_tree" -> blossom(b, r);
            case "snowy_spruce" -> snowySpruce(b, r); case "firewood" -> firewood(b); case "stone_lantern" -> stoneLantern(b);
            case "clay_pots" -> clayPots(b); case "hammock" -> hammock(b, r); case "drying_rack" -> dryingRack(b, st); case "mailbox" -> mailbox(b); case "vending" -> vending(b, r);
            default -> b.set(0, 0, 1, Blocks.BARREL.defaultBlockState());
        }
        b.connect(); b.flush(put, front, x, y, z);
    }

    static BlockState B(String n) { return Buf.bs(n); }
    static Block K(String n) { return Buf.blk(n); }
    static void light(Buf b, int u, int v, int y, Direction f) { Lamps.street((pos, s) -> b.set(pos.getX(), pos.getZ(), pos.getY(), s), new BlockPos(u, y, v), f); }

    // ---------------------------------------------------------------- fountains
    static void fountain(Buf b, St st, int n, Random r) {
        int c = n / 2; BlockState sb = B("stone_bricks"), pol = B("polished_andesite"), wat = Blocks.WATER.defaultBlockState();
        for (int u = 0; u < n; u++) for (int v = 0; v < n; v++) {
            int dx = Math.abs(u - c), dz = Math.abs(v - c), rr = Math.max(dx, dz);
            boolean corner = dx == 5 && dz == 5 || dx + dz >= 10 && rr == 5;
            b.set(u, v, 0, rr == 6 ? pol : (rr == 5 ? sb : ((dx + dz) % 2 == 0 ? B("smooth_stone") : sb)));
            if (rr == 6) { if (dx + dz < 11) b.set(u, v, 1, Buf.stair(K("stone_brick_stairs"), dx > dz ? (u < c ? E : W) : (v < c ? IN : OUT), false)); }
            else if (rr == 5 && !(dx == 5 && dz == 5)) { b.set(u, v, 1, sb); b.set(u, v, 2, rr == 5 ? K("stone_brick_slab").defaultBlockState() : sb); }
            else if (rr <= 4 && rr >= 3) b.set(u, v, 1, wat);
            else if (rr <= 2) { b.set(u, v, 1, sb); b.set(u, v, 2, sb); if (rr == 2) b.set(u, v, 3, B("chiseled_stone_bricks")); else b.set(u, v, 3, wat); }
        }
        // upper basin water, column, glass jets
        BlockState glass = B("light_blue_stained_glass");
        b.set(c, c, 3, B("chiseled_stone_bricks")); b.set(c, c, 4, B("stone_brick_wall")); b.set(c, c, 5, B("chiseled_stone_bricks"));
        for (int y = 6; y <= 8; y++) b.set(c, c, y, glass);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { b.set(c + d[0], c + d[1], 4, glass); b.set(c + d[0], c + d[1], 5, glass); b.set(c + d[0] * 2, c + d[1] * 2, 4, glass);
            b.set(c + d[0] * 3, c + d[1] * 3, 1, glass); b.set(c + d[0] * 3, c + d[1] * 3, 2, glass); b.set(c + d[0] * 2, c + d[1] * 2, 3, glass); }
        // lamp posts and stone bollards at the corners
        for (int[] d : new int[][]{{0, 0}, {n - 1, 0}, {0, n - 1}, {n - 1, n - 1}}) { b.set(d[0], d[1], 0, pol); b.set(d[0], d[1], 1, B("stone_brick_wall")); light(b, d[0], d[1], 2, OUT); }
        if (st.snow) for (int u = 0; u < n; u++) for (int v = 0; v < n; v++) { int rr = Math.max(Math.abs(u - c), Math.abs(v - c)); if (rr <= 4 && rr >= 3 && b.get(u, v, 1) == Blocks.WATER.defaultBlockState()) { /* keep water; frozen by lamp light is not needed */ } }
    }
    static void fountainSmall(Buf b, St st, Random r) {
        for (int u = 0; u < 7; u++) for (int v = 0; v < 7; v++) { int dx = Math.abs(u - 3), dz = Math.abs(v - 3), rr = Math.max(dx, dz);
            b.set(u, v, 0, rr == 3 ? B("polished_andesite") : B("stone_bricks"));
            if (rr == 3) { if (dx + dz < 6) b.set(u, v, 1, Buf.stair(K("stone_brick_stairs"), dx > dz ? (u < 3 ? E : W) : (v < 3 ? IN : OUT), false)); }
            else if (rr == 2) { b.set(u, v, 1, B("stone_bricks")); b.set(u, v, 2, K("stone_brick_slab").defaultBlockState()); }
            else if (rr == 1) b.set(u, v, 1, Blocks.WATER.defaultBlockState()); }
        b.set(3, 3, 1, B("chiseled_stone_bricks")); b.set(3, 3, 2, B("stone_brick_wall")); b.set(3, 3, 3, B("light_blue_stained_glass")); b.set(3, 3, 4, B("light_blue_stained_glass"));
        light(b, 3, 6, 1, OUT);
    }

    // ---------------------------------------------------------------- market
    static void stall(Buf b, St st, Random r) {
        Block c1 = st.cloth[r.nextInt(st.cloth.length)], c2 = st.cloth[r.nextInt(st.cloth.length)]; if (c2 == c1) c2 = K("white_wool");
        String wood = st.id.equals("tarnfell") || st.id.equals("ironhaven") ? "spruce" : st.id.equals("red_mesa") ? "acacia" : st.id.equals("verdant") || st.id.equals("brinehold") ? "jungle" : "oak";
        BlockState post = B(wood + "_fence");
        for (int[] p : new int[][]{{0, 0}, {4, 0}, {0, 2}, {4, 2}}) for (int y = 1; y <= 3; y++) b.set(p[0], p[1], y, post);
        for (int u = 0; u < 5; u++) for (int v = 0; v < 3; v++) b.set(u, v, 4, (u % 2 == 0 ? c1 : c2).defaultBlockState());
        for (int u = 0; u < 5; u++) b.set(u, 0, 3, (u % 2 == 0 ? c1 : c2).defaultBlockState()); // front valance, one lower
        String[] goods = {"melon", "pumpkin", "hay_block", "barrel", "red_mushroom_block", "moss_block", "orange_concrete", "white_wool", "bookshelf"};
        for (int u = 1; u <= 3; u++) { b.set(u, 0, 1, B(wood + "_planks")); }
        String[] top = {"cake", "potted_red_tulip", "potted_cornflower", "potted_azalea_bush", "white_candle", "potted_poppy"};
        for (int u = 1; u <= 3; u++) b.set(u, 0, 2, B(top[r.nextInt(top.length)]));
        b.set(1, 1, 1, B(goods[r.nextInt(goods.length)])); b.set(3, 1, 1, B(goods[r.nextInt(goods.length)])); b.set(1, 1, 2, B(goods[r.nextInt(goods.length)]));
        for (int u = 1; u <= 3; u++) b.set(u, 2, 1, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, OUT)); b.set(2, 1, 1, Blocks.AIR.defaultBlockState());
        for (int u = 0; u < 5; u++) for (int v = 0; v < 3; v++) b.set(u, v, 0, B("coarse_dirt").getBlock() == null ? B("dirt") : B(wood + "_planks"));
    }

    static void cafe(Buf b, St st, Random r) {
        String wood = st.id.equals("tarnfell") ? "spruce" : st.id.equals("red_mesa") ? "acacia" : "oak";
        Block c1 = st.cloth[r.nextInt(st.cloth.length)];
        for (int u = 0; u < 7; u++) for (int v = 0; v < 5; v++) b.set(u, v, 0, B(wood + "_planks"));
        int[][] tabs = {{1, 2}, {5, 2}};
        for (int[] t : tabs) { int u = t[0], v = t[1];
            b.set(u, v, 1, B(wood + "_fence")); b.set(u, v, 2, B(wood + "_fence")); b.set(u, v, 3, B(wood + "_fence")); b.set(u, v, 4, (r.nextBoolean() ? c1 : K("white_wool")).defaultBlockState());
            for (int du = -1; du <= 1; du++) for (int dv = -1; dv <= 1; dv++) if (du != 0 || dv != 0) b.set(u + du, v + dv, 4, ((du + dv) % 2 == 0 ? c1 : K("white_wool")).defaultBlockState());
            b.set(u, v, 2, B(wood + "_pressure_plate")); b.set(u, v, 3, Blocks.AIR.defaultBlockState()); b.set(u, v, 1, B(wood + "_fence")); b.set(u, v, 3, B(wood + "_fence"));
            b.set(u + 1, v, 1, Buf.stair(K(wood + "_stairs"), E, false)); b.set(u - 1, v, 1, Buf.stair(K(wood + "_stairs"), W, false)); b.set(u, v + 1, 1, Buf.stair(K(wood + "_stairs"), IN, false)); b.set(u, v - 1, 1, Buf.stair(K(wood + "_stairs"), OUT, false)); }
        for (int u = 0; u < 7; u++) if (u != 3) { b.set(u, 0, 1, B("dark_oak_planks")); b.set(u, 0, 2, B(new String[]{"potted_red_tulip", "potted_cornflower", "potted_pink_tulip", "potted_poppy"}[r.nextInt(4)])); }
        for (int u = 0; u < 7; u++) b.set(u, 4, 1, u % 2 == 0 ? B("barrel") : B(wood + "_planks"));
        b.set(3, 4, 2, B("potted_fern"));
    }

    static void planterTree(Buf b, St st, Random r) {
        for (int u = 0; u < 3; u++) for (int v = 0; v < 3; v++) { b.set(u, v, 0, B("stone_bricks")); if (u != 1 || v != 1) b.set(u, v, 1, B("stone_brick_slab").getBlock() == null ? B("stone_bricks") : K("stone_bricks").defaultBlockState()); }
        boolean birch = r.nextBoolean(); boolean spruce = st.id.equals("tarnfell") || st.id.equals("ironhaven");
        String log = spruce ? "spruce_log" : birch ? "birch_log" : "oak_log", lf = spruce ? "spruce_leaves" : birch ? "birch_leaves" : "oak_leaves";
        b.set(1, 1, 1, B("dirt")); for (int y = 2; y <= 5; y++) b.set(1, 1, y, B(log));
        for (int y = 4; y <= 7; y++) { int rad = y == 7 ? 0 : y == 6 ? 1 : 1 + (y == 4 ? 0 : 0); for (int du = -rad - 1; du <= rad + 1; du++) for (int dv = -rad - 1; dv <= rad + 1; dv++) { if (Math.abs(du) + Math.abs(dv) > rad + 1 + (y == 5 ? 1 : 0)) continue; int u = 1 + du, v = 1 + dv; if (u < 0 || v < 0 || u > 2 || v > 2) { if (y == 5 || y == 4) {} else continue; }
            if ((du != 0 || dv != 0) || y > 5) b.set(u, v, y, Buf.leaves(K(lf))); } }
        b.set(1, 1, 6, Buf.leaves(K(lf))); b.set(1, 1, 7, Buf.leaves(K(lf)));
    }

    static void statue(Buf b, St st, Random r) {
        BlockState sb = B("stone_bricks"), pol = B("polished_andesite"), cu = B("waxed_oxidized_cut_copper");
        for (int u = 0; u < 7; u++) for (int v = 0; v < 7; v++) { int rr = Math.max(Math.abs(u - 3), Math.abs(v - 3)); b.set(u, v, 0, rr == 3 ? pol : sb); if (rr == 3 && !(u % 6 == 0 && v % 6 == 0)) b.set(u, v, 1, K("stone_brick_slab").defaultBlockState()); if (rr == 2) b.set(u, v, 1, sb); if (rr <= 1) { b.set(u, v, 1, pol); b.set(u, v, 2, pol); } }
        b.set(3, 3, 3, pol); b.set(3, 3, 4, B("chiseled_stone_bricks"));
        b.set(3, 3, 5, cu); b.set(3, 3, 6, cu); b.set(3, 3, 7, cu); b.set(3, 3, 8, cu); b.set(2, 3, 8, cu); b.set(4, 3, 8, cu); b.set(4, 3, 9, cu); b.set(4, 3, 10, B("waxed_oxidized_cut_copper_slab"));
        b.set(3, 3, 9, B("waxed_weathered_cut_copper")); b.set(3, 4, 8, B("waxed_oxidized_copper")); // cloak back
        b.set(3, 4, 7, B("waxed_oxidized_copper")); b.set(3, 4, 6, B("waxed_oxidized_copper")); b.set(2, 3, 5, cu); b.set(4, 3, 5, cu);
        for (int[] c : new int[][]{{0, 0}, {6, 0}, {0, 6}, {6, 6}}) light(b, c[0], c[1], 1, OUT);
    }
    static void bench(Buf b, St st) { String wood = st.id.equals("tarnfell") ? "spruce" : "oak"; b.set(0, 0, 1, Buf.stair(K(wood + "_stairs"), E, false)); b.set(1, 0, 1, Buf.slab(K(wood + "_slab"), false)); b.set(2, 0, 1, Buf.stair(K(wood + "_stairs"), W, false)); }
    static void bunting(Buf b, St st, Random r) {
        for (int y = 1; y <= 7; y++) { b.set(0, 0, y, B("stripped_spruce_log")); b.set(14, 0, y, B("stripped_spruce_log")); }
        for (int u = 1; u <= 13; u++) { int y = (u <= 3 || u >= 11) ? 7 : 6; if (u == 4 || u == 10) { b.set(u, 0, 7, Buf.log(K("chain"), Direction.Axis.X)); }
            b.set(u, 0, y, Buf.log(K("chain"), Direction.Axis.X));
            if (u % 2 == 1) b.set(u, 0, y - 1, st.cloth[(u / 2) % st.cloth.length].defaultBlockState()); }
        for (int u = 2; u <= 12; u += 2) if (u > 3 && u < 11) b.set(u, 0, 5, Buf.AIR);
    }
    static void well(Buf b, St st) {
        for (int u = 0; u < 3; u++) for (int v = 0; v < 3; v++) { b.set(u, v, 0, B("cobblestone")); if (u != 1 || v != 1) b.set(u, v, 1, B("stone_bricks")); else b.set(u, v, 0, Blocks.WATER.defaultBlockState()); }
        for (int[] p : new int[][]{{0, 0}, {2, 0}, {0, 2}, {2, 2}}) for (int y = 2; y <= 3; y++) b.set(p[0], p[1], y, B("spruce_fence"));
        b.set(0, 0, 4, Buf.stair(K("spruce_stairs"), IN, false)); b.set(1, 0, 4, Buf.stair(K("spruce_stairs"), IN, false)); b.set(2, 0, 4, Buf.stair(K("spruce_stairs"), IN, false));
        b.set(0, 1, 4, B("spruce_planks")); b.set(1, 1, 5, B("spruce_slab")); b.set(2, 1, 4, B("spruce_planks")); b.set(1, 1, 4, B("spruce_planks"));
        b.set(0, 2, 4, Buf.stair(K("spruce_stairs"), OUT, false)); b.set(1, 2, 4, Buf.stair(K("spruce_stairs"), OUT, false)); b.set(2, 2, 4, Buf.stair(K("spruce_stairs"), OUT, false));
        b.set(1, 1, 3, Buf.log(K("chain"), Direction.Axis.Y)); b.set(1, 1, 2, Buf.log(K("chain"), Direction.Axis.Y));
    }

    // ---------------------------------------------------------------- sea
    static void boat(Buf b, St st, Random r) {
        int[] width = {1, 3, 5, 5, 5, 5, 5, 5, 5, 5, 3}; BlockState hull = B("dark_oak_planks"), deck = B("spruce_planks");
        Block sailc = r.nextBoolean() ? K("white_wool") : K("red_wool");
        for (int v = 0; v < 11; v++) { int wd = width[v], half = wd / 2; for (int u = 2 - half; u <= 2 + half; u++) { boolean edge = u == 2 - half || u == 2 + half;
            if (v >= 1 && wd >= 3) b.set(u, v, 0, edge ? hull : B("dark_oak_planks")); b.set(u, v, 1, edge ? hull : deck); if (edge) b.set(u, v, 2, v % 2 == 0 ? B("dark_oak_fence") : K("dark_oak_slab").defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM)); } }
        b.set(2, 0, 1, hull); b.set(2, 0, 2, B("dark_oak_fence")); b.set(2, 0, 3, B("dark_oak_fence"));
        for (int mv : new int[]{3, 7}) { for (int y = 2; y <= (mv == 7 ? 12 : 10); y++) b.set(2, mv, y, B("stripped_spruce_log"));
            int top = mv == 7 ? 12 : 10; for (int y = 4; y <= top - 2; y++) for (int u = (mv == 7 ? 0 : 1); u <= (mv == 7 ? 4 : 3); u++) if (u != 2) b.set(u, mv, y, y == (mv == 7 ? 7 : 6) ? K("red_wool").defaultBlockState() : sailc.defaultBlockState());
            b.set(2, mv, top + 1, B("red_wool")); b.set(3, mv, top + 1, B("red_wool")); }
        for (int u = 1; u <= 3; u++) { b.set(u, 9, 2, B("spruce_slab")); b.set(u, 10, 2, B("spruce_slab")); }
        b.set(2, 10, 3, B("dark_oak_fence")); b.set(2, 8, 2, B("barrel"));
    }
    static void pier(Buf b, St st, Random r) {
        for (int v = 0; v < 17; v++) for (int u = 0; u < 5; u++) b.set(u, v, 0, (v + u) % 3 == 0 ? B("spruce_planks") : B("oak_planks"));
        for (int v = 0; v < 17; v++) for (int u : new int[]{0, 4}) { if (v >= 7 && v <= 9) continue; if (v % 4 == 0) { for (int y = 1; y <= 2; y++) b.set(u, v, y, B("stripped_spruce_log")); } else b.set(u, v, 1, B("spruce_fence")); }
        for (int v = 1; v < 17; v += 4) for (int u : new int[]{0, 2, 4}) for (int y = -1; y >= -4; y--) b.set(u, v, y, B("spruce_log"));
        b.set(1, 15, 1, B("barrel")); b.set(3, 14, 1, B("barrel")); b.set(3, 15, 1, B("hay_block")); b.set(1, 12, 1, B("chain").getBlock() == null ? B("barrel") : B("barrel"));
        light(b, 0, 12, 3, OUT);
    }
    static void bridge(Buf b, St st, String nation, Random r) {
        boolean covered = nation.equals("tarnfell");
        String wood = covered ? "spruce" : "oak";
        for (int v = 0; v < 9; v++) for (int u = 0; u < 5; u++) b.set(u, v, 0, covered ? B(wood + "_planks") : (u == 2 ? B("stone_bricks") : B("smooth_stone")));
        for (int v = 0; v < 9; v++) for (int u : new int[]{0, 4}) { for (int y = -1; y >= -2; y--) b.set(u, v, y, B("stone_bricks")); }
        for (int v = 2; v <= 6; v++) for (int u = 1; u <= 3; u++) b.set(u, v, -1, v == 2 || v == 6 ? Buf.stair(K("stone_brick_stairs"), v == 2 ? IN : OUT, true) : B("stone_bricks"));
        if (covered) { for (int v = 0; v < 9; v += 2) for (int u : new int[]{0, 4}) for (int y = 1; y <= 3; y++) b.set(u, v, y, B("stripped_spruce_log"));
            for (int v = 0; v < 9; v++) for (int u : new int[]{0, 4}) { if (v % 2 == 1) b.set(u, v, 1, B("spruce_planks")); }
            for (int v = 0; v < 9; v++) { b.set(0, v, 4, Buf.stair(K("spruce_stairs"), E, false)); b.set(1, v, 5, Buf.stair(K("spruce_stairs"), E, false)); b.set(2, v, 5, Buf.slab(K("smooth_quartz_slab"), false)); b.set(3, v, 5, Buf.stair(K("spruce_stairs"), W, false)); b.set(4, v, 4, Buf.stair(K("spruce_stairs"), W, false));
                b.set(1, v, 4, Buf.stair(K("smooth_quartz_stairs"), E, false)); b.set(3, v, 4, Buf.stair(K("smooth_quartz_stairs"), W, false)); b.set(2, v, 4, B("smooth_quartz")); b.set(0, v, 4, Buf.stair(K("dark_oak_stairs"), E, false)); b.set(4, v, 4, Buf.stair(K("dark_oak_stairs"), W, false)); }
            for (int v = 0; v < 9; v++) { b.set(1, v, 4, Buf.stair(K("smooth_quartz_stairs"), E, false)); b.set(3, v, 4, Buf.stair(K("smooth_quartz_stairs"), W, false)); b.set(2, v, 5, Buf.slab(K("smooth_quartz_slab"), false)); b.set(2, v, 4, B("smooth_quartz")); }
            for (int v : new int[]{3, 5}) { b.set(0, v, 1, Buf.AIR); b.set(4, v, 1, Buf.AIR); b.set(0, v, 2, B("glass_pane")); b.set(4, v, 2, B("glass_pane")); }
            b.set(2, 4, 3, Lamps.ceiling());
        } else { for (int v = 0; v < 9; v++) for (int u : new int[]{0, 4}) b.set(u, v, 1, v % 4 == 0 ? B("stone_bricks") : K("stone_brick_slab").defaultBlockState()); for (int v : new int[]{0, 8}) for (int u : new int[]{0, 4}) { b.set(u, v, 2, B("stone_brick_wall")); light(b, u, v, 3, OUT); } }
    }
    static void steps(Buf b, St st) {
        for (int v = 0; v < 5; v++) for (int u = 0; u < 5; u++) { int top = v + 1; for (int y = 0; y < top; y++) b.set(u, v, y, B("stone_bricks"));
            if (u >= 1 && u <= 3) b.set(u, v, top, Buf.stair(K("stone_brick_stairs"), IN, false)); else b.set(u, v, top, B("stone_bricks")); }
        for (int v = 0; v < 5; v++) { b.set(0, v, v + 2, K("stone_brick_slab").defaultBlockState()); b.set(4, v, v + 2, K("stone_brick_slab").defaultBlockState()); }
    }
    static void signpost(Buf b, St st) { for (int y = 1; y <= 4; y++) b.set(0, 0, y, B("spruce_fence")); b.set(0, 0, 3, B("spruce_planks")); b.set(0, 0, 4, B("spruce_planks")); b.set(0, 0, 5, K("spruce_slab").defaultBlockState()); b.set(0, 0, 2, Buf.trap(K("spruce_trapdoor"), E, true, false)); }

    // ---------------------------------------------------------------- roofs and signs
    public static void waterTank(Buf b, int u0, int v0, int y0, long seed) {
        for (int[] p : new int[][]{{0, 0}, {4, 0}, {0, 4}, {4, 4}}) for (int y = 0; y < 3; y++) b.set(u0 + p[0], v0 + p[1], y0 + y, B("spruce_log"));
        for (int u = 0; u < 5; u++) for (int v = 0; v < 5; v++) { boolean corner = (u == 0 || u == 4) && (v == 0 || v == 4); if (!corner) b.set(u0 + u, v0 + v, y0 + 3, B("spruce_planks")); }
        for (int y = 4; y <= 6; y++) for (int u = 0; u < 5; u++) for (int v = 0; v < 5; v++) { boolean corner = (u == 0 || u == 4) && (v == 0 || v == 4); boolean ring = u == 0 || u == 4 || v == 0 || v == 4; if (ring && !corner) b.set(u0 + u, v0 + v, y0 + y, (y == 5 && (u + v) % 2 == 0) ? B("stripped_spruce_log") : B("dark_oak_planks")); else if (!corner) b.set(u0 + u, v0 + v, y0 + y, Blocks.AIR.defaultBlockState()); }
        for (int u = 1; u <= 3; u++) for (int v = 1; v <= 3; v++) b.set(u0 + u, v0 + v, y0 + 7, (u == 2 && v == 2) ? B("spruce_planks") : Buf.stair(K("spruce_stairs"), u == 1 ? E : u == 3 ? W : v == 1 ? IN : OUT, false));
        b.set(u0 + 2, v0 + 2, y0 + 8, B("spruce_fence")); for (int y = 0; y < 4; y++) b.set(u0 + 2, v0 - 1 < 0 ? v0 : v0, y0 + y, b.get(u0 + 2, v0, y0 + y));
        for (int y = 0; y <= 6; y++) b.set(u0 + 2, v0 + 0, y0 + y, y < 3 ? B("spruce_fence") : b.get(u0 + 2, v0, y0 + y));
    }
    static final String[][] ART = {
        {"rrrrrrrrr", "rwwwrwwwr", "rwrwrwrwr", "rrrrrrrrr"},      // two bars
        {"bbbbbbbbb", "bwwwbwwwb", "bwbwwwbwb", "bbbbbbbbb"},
        {"ooooooooo", "okkokkokk", "ookookook", "ooooooooo"},
        {"ggwwwwwgg", "gwwggggww", "gwwggggww", "ggwwwwwgg"},
        {"kkkkkkkkk", "kcckkkcck", "kkcckcckk", "kkkcccckk"},
        {"pppppppp.", "pwwwppwww", "pwpwppwpw", "pppppppp."}};
    static BlockState artBlock(char c) { return switch (c) { case 'r' -> B("red_concrete"); case 'w' -> B("white_concrete"); case 'b' -> B("blue_concrete"); case 'o' -> B("orange_concrete"); case 'k' -> B("black_concrete"); case 'g' -> B("green_concrete"); case 'c' -> B("cyan_concrete"); case 'p' -> B("pink_concrete"); default -> B("gray_concrete"); }; }
    static void billboard(Buf b, Random r) {
        String[] art = ART[r.nextInt(ART.length)];
        for (int y = 1; y <= 4; y++) { b.set(1, 1, y, B("stripped_dark_oak_log")); b.set(7, 1, y, B("stripped_dark_oak_log")); }
        for (int u = 0; u < 9; u++) { for (int row = 0; row < 4; row++) b.set(u, 0, 5 + (3 - row), artBlock(art[row].charAt(u))); b.set(u, 0, 9, B("polished_blackstone")); b.set(u, 0, 4, B("polished_blackstone")); b.set(u, 1, 4, B("dark_oak_slab")); }
        for (int u : new int[]{2, 4, 6}) b.set(u, 0, 10, Lamps.flood(Direction.DOWN));
    }
    static void fireEscape(Buf b) {
        BlockState dk = B("polished_blackstone");
        for (int lvl = 1; lvl <= 3; lvl++) { int y = lvl * 4; for (int u = 0; u < 4; u++) for (int v = 0; v < 2; v++) b.set(u, v, y, K("polished_blackstone_slab").defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
            int hole = lvl % 2 == 1 ? 0 : 3; b.set(hole, 1, y, Blocks.AIR.defaultBlockState());
            for (int u = 0; u < 4; u++) b.set(u, 0, y + 1, B("iron_bars")); b.set(0, 1, y + 1, B("iron_bars")); b.set(3, 1, y + 1, B("iron_bars"));
            int lu = lvl % 2 == 1 ? 0 : 3; b.set(lu, 0, y + 1, Blocks.AIR.defaultBlockState());
            for (int yy = y - 3; yy <= y; yy++) b.set(hole, 1, yy, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, OUT));
            b.set(hole, 1, y, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, OUT)); }
    }

    // ---------------------------------------------------------------- plants
    static void palm(Buf b, Random r) {
        int lean = r.nextBoolean() ? 1 : -1; int u = 2;
        for (int y = 1; y <= 4; y++) b.set(u, 2, y, B("jungle_log")); for (int y = 5; y <= 7; y++) b.set(u + (y > 5 ? lean : 0), 2, y, B("jungle_log"));
        int cu = u + lean, cy = 8; BlockState lf = Buf.leaves(K("jungle_leaves"));
        b.set(cu, 2, cy, lf); b.set(cu, 2, cy + 1, lf);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { b.set(cu + d[0], 2 + d[1], cy, lf); b.set(cu + d[0] * 2, 2 + d[1] * 2, cy - 1, lf); b.set(cu + d[0] * 2, 2 + d[1] * 2, cy, lf); }
        for (int[] d : new int[][]{{1, 1}, {-1, 1}, {1, -1}, {-1, -1}}) { b.set(cu + d[0], 2 + d[1], cy - 1, lf); }
    }
    static void blossom(Buf b, Random r) {
        for (int y = 1; y <= 4; y++) b.set(3, 3, y, B("cherry_log")); b.set(2, 3, 4, B("cherry_log")); b.set(4, 3, 5, B("cherry_log")); b.set(3, 3, 5, B("cherry_log")); b.set(3, 2, 5, B("cherry_log"));
        BlockState lf = Buf.leaves(K("cherry_leaves"));
        for (int y = 4; y <= 8; y++) { int rad = y == 4 ? 2 : y == 8 ? 1 : 3; if (y == 8) rad = 1; for (int u = 0; u < 7; u++) for (int v = 0; v < 7; v++) { int dx = u - 3, dz = v - 3; if (dx * dx + dz * dz > rad * rad + 1) continue; if (dx == 0 && dz == 0 && y <= 5) continue; if (r.nextInt(9) == 0) continue; b.set(u, v, y, lf); } }
        for (int i = 0; i < 6; i++) { int u = r.nextInt(7), v = r.nextInt(7); if (b.empty(u, v, 1)) b.set(u, v, 1, B("pink_petals")); }
    }
    static void snowySpruce(Buf b, Random r) {
        for (int y = 1; y <= 9; y++) b.set(2, 2, y, B("spruce_log"));
        BlockState lf = Buf.leaves(K("spruce_leaves")), sn = B("snow_block");
        int[] rad = {0, 0, 2, 2, 1, 2, 1, 1, 0, 0}; // radius per y
        for (int y = 2; y <= 9; y++) { int rr = rad[y]; if (y == 9) rr = 0; for (int u = 0; u < 5; u++) for (int v = 0; v < 5; v++) { int dx = Math.abs(u - 2), dz = Math.abs(v - 2); if (dx + dz > rr + (rr == 2 ? 1 : 0)) continue; if (dx == 0 && dz == 0 && y < 9) continue; b.set(u, v, y, (r.nextInt(100) < (y % 2 == 0 ? 30 : 8)) ? sn : lf); } }
        b.set(2, 2, 10, lf); b.set(2, 2, 11, sn);
    }
    static void firewood(Buf b) { for (int u = 0; u < 3; u++) b.set(u, 0, 1, Buf.log(K(u % 2 == 0 ? "spruce_log" : "stripped_spruce_log"), Direction.Axis.Z)); for (int u = 0; u < 2; u++) b.set(u, 0, 2, Buf.log(K(u % 2 == 0 ? "stripped_spruce_log" : "spruce_log"), Direction.Axis.Z)); b.set(1, 0, 3, Buf.log(K("spruce_log"), Direction.Axis.Z)); b.set(1, 0, 4, Buf.slab(K("spruce_slab"), false)); }
    static void stoneLantern(Buf b) { b.set(0, 0, 1, B("stone_brick_wall")); b.set(0, 0, 2, B("stone_brick_wall")); b.set(0, 0, 3, Lamps.flood(Direction.UP)); b.set(0, 0, 4, B("stone_brick_slab")); b.set(0, 0, 5, B("stone_brick_wall")); }
    static void clayPots(Buf b) { b.set(0, 0, 1, B("decorated_pot")); b.set(1, 0, 1, B("brown_glazed_terracotta")); b.set(2, 0, 1, B("decorated_pot")); b.set(1, 0, 2, B("decorated_pot")); b.set(0, 0, 2, B("potted_cactus")); }
    static void hammock(Buf b, Random r) { for (int y = 1; y <= 3; y++) { b.set(0, 0, y, B("jungle_log")); b.set(4, 0, y, B("jungle_log")); } String c = new String[]{"red", "cyan", "white", "orange"}[r.nextInt(4)];
        b.set(1, 0, 3, B("chain").getBlock() == null ? B("jungle_fence") : Buf.log(K("chain"), Direction.Axis.X)); b.set(3, 0, 3, Buf.log(K("chain"), Direction.Axis.X)); b.set(1, 0, 2, B(c + "_carpet")); b.set(2, 0, 2, B(c + "_carpet")); b.set(3, 0, 2, B(c + "_carpet")); }
    static void dryingRack(Buf b, St st) { for (int u : new int[]{0, 4}) for (int v = 0; v < 2; v++) for (int y = 1; y <= 4; y++) b.set(u, v, y, B("spruce_fence")); for (int v = 0; v < 2; v++) for (int u = 1; u <= 3; u++) { b.set(u, v, 4, Buf.log(K("stripped_spruce_log"), Direction.Axis.X)); b.set(u, v, 3, B("dried_kelp_block")); b.set(u, v, 2, u % 2 == 0 ? B("dried_kelp_block") : Buf.AIR); } }
    static void mailbox(Buf b) { b.set(0, 0, 1, B("oak_fence")); b.set(0, 0, 2, B("blue_terracotta")); b.set(0, 0, 3, B("red_carpet")); }
    static void vending(Buf b, Random r) { String c = new String[]{"red", "blue", "green", "orange"}[r.nextInt(4)]; b.set(0, 0, 1, B(c + "_concrete")); b.set(0, 0, 2, B("light_blue_stained_glass")); b.set(0, 0, 3, B(c + "_concrete")); b.set(0, 0, 4, K("smooth_stone_slab").defaultBlockState()); }
}
