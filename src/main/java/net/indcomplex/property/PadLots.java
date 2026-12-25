/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.doors.GarageDoors;
import net.indcomplex.storage.Storage;
import net.indcomplex.storage.StorageBlock;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.Sites;
import net.indcomplex.world.Skin;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PadLots {
    private PadLots() {}

    public static final int HEIGHT = 13, WIDTH = 12;

    public interface Out { void set(int x, int y, int z, BlockState s); }

    // ------------------------------------------------------------------ the nations
    private enum Roof { GABLE_SIDE, GABLE_FRONT, HIP, SHED, FLAT, SAWTOOTH }

    private record Nat(String wall, String base, String post, String stair, String slab, Roof shop, Roof house, String pane, String floor,
                       String door, String sign, String awning, String yard, String hedge, String shopName, String depotName) {}

    private static final String LEAF = "minecraft:oak_leaves[persistent=true]";

    private static Nat nat(String n) {
        return switch (n) {
            case "ostrand" -> new Nat("indcomplex:brick_red", "indcomplex:fort_stone_bricks", "indcomplex:wood_dark_carved", "indcomplex:roof_slate_stairs", "indcomplex:roof_slate_slab",
                    Roof.GABLE_SIDE, Roof.GABLE_FRONT, "minecraft:glass_pane", "minecraft:spruce_planks", "minecraft:spruce_door", "red", "indcomplex:awning_red",
                    "minecraft:grass_block", "minecraft:spruce_leaves[persistent=true]", "HANDELSHAUS", "LAGERHAUS");
            case "valemont" -> new Nat("indcomplex:wall_cream", "indcomplex:wall_cream_base", "indcomplex:wall_white", "indcomplex:roof_tile_orange_stairs", "indcomplex:roof_tile_orange_slab",
                    Roof.HIP, Roof.HIP, "minecraft:glass_pane", "indcomplex:marble_light", "minecraft:birch_door", "blue", "indcomplex:awning_striped_blue",
                    "minecraft:grass_block", "minecraft:flowering_azalea_leaves[persistent=true]", "BOUTIQUE", "ENTREPOT");
            case "red_mesa" -> new Nat("indcomplex:mud_plaster", "indcomplex:adobe_brick", "minecraft:stripped_acacia_log", "indcomplex:adobe_brick_stairs", "indcomplex:adobe_brick_slab",
                    Roof.FLAT, Roof.FLAT, "minecraft:glass_pane", "indcomplex:brick_buff", "minecraft:acacia_door", "yellow", "indcomplex:awning_striped_red",
                    "minecraft:red_sand", "minecraft:acacia_leaves[persistent=true]", "TRADING POST", "DEPOT");
            case "verdant" -> new Nat("indcomplex:brick_brown", "minecraft:mossy_stone_bricks", "minecraft:stripped_jungle_log", "indcomplex:roof_corrugated_red_stairs", "indcomplex:roof_corrugated_red_slab",
                    Roof.SHED, Roof.GABLE_SIDE, "minecraft:glass_pane", "minecraft:jungle_planks", "minecraft:jungle_door", "green", "indcomplex:awning_green",
                    "minecraft:grass_block", "minecraft:jungle_leaves[persistent=true]", "GREEN MARKET", "STOREHOUSE");
            case "ironhaven" -> new Nat("indcomplex:industrial_brick", "indcomplex:concrete_panel", "indcomplex:steel_beam", "indcomplex:corrugated_metal_galvanized_stairs", "indcomplex:corrugated_metal_galvanized_slab",
                    Roof.FLAT, Roof.SAWTOOTH, "minecraft:gray_stained_glass_pane", "indcomplex:epoxy_floor", "minecraft:iron_door", "black", "indcomplex:awning_red",
                    "minecraft:gravel", "minecraft:iron_bars", "IRON SUPPLY", "WORKS DEPOT");
            case "brinehold" -> new Nat("indcomplex:wood_white", "indcomplex:fort_cobblestone", "indcomplex:wood_blue", "indcomplex:roof_shingle_wood_stairs", "indcomplex:roof_shingle_wood_slab",
                    Roof.GABLE_FRONT, Roof.GABLE_FRONT, "minecraft:glass_pane", "minecraft:spruce_planks", "minecraft:spruce_door", "blue", "indcomplex:awning_striped_blue",
                    "minecraft:grass_block", LEAF, "CHANDLERY", "BOATYARD STORE");
            case "saltmarsh" -> new Nat("indcomplex:wood_green", "indcomplex:mud_brick", "minecraft:stripped_mangrove_log", "indcomplex:roof_thatch_stairs", "indcomplex:roof_thatch_slab",
                    Roof.HIP, Roof.GABLE_SIDE, "minecraft:glass_pane", "minecraft:mangrove_planks", "minecraft:mangrove_door", "green", "indcomplex:awning_striped_green",
                    "minecraft:grass_block", "minecraft:mangrove_leaves[persistent=true]", "MARSH GOODS", "REED SHED");
            case "tarnfell" -> new Nat("indcomplex:half_timber_plain", "indcomplex:fort_stone_bricks", "minecraft:stripped_dark_oak_log", "indcomplex:roof_tile_slate_stairs", "indcomplex:roof_tile_slate_slab",
                    Roof.GABLE_FRONT, Roof.GABLE_SIDE, "minecraft:glass_pane", "minecraft:dark_oak_planks", "minecraft:dark_oak_door", "black", "indcomplex:awning_green",
                    "minecraft:grass_block", "minecraft:spruce_leaves[persistent=true]", "THE OLD SHOP", "TITHE BARN");
            case "kaldera" -> new Nat("indcomplex:wall_white", "minecraft:polished_deepslate", "minecraft:stripped_dark_oak_log", "indcomplex:roof_tile_kawara_stairs", "indcomplex:roof_tile_kawara_slab",
                    Roof.HIP, Roof.GABLE_SIDE, "minecraft:white_stained_glass_pane", "indcomplex:parquet", "minecraft:bamboo_door", "red", "indcomplex:awning_red",
                    "minecraft:grass_block", "minecraft:azalea_leaves[persistent=true]", "MACHIYA STORE", "KURA");
            case "sunreach" -> new Nat("indcomplex:yellow_brick", "minecraft:smooth_sandstone", "minecraft:cut_sandstone", "indcomplex:roof_tile_terracotta_stairs", "indcomplex:roof_tile_terracotta_slab",
                    Roof.GABLE_SIDE, Roof.HIP, "minecraft:glass_pane", "indcomplex:floor_tile", "minecraft:acacia_door", "red", "indcomplex:awning_striped_red",
                    "minecraft:sand", "minecraft:azalea_leaves[persistent=true]", "BAZAAR", "CARAVAN STORE");
            default -> new Nat("indcomplex:wall_grey", "indcomplex:fort_stone_bricks", "minecraft:stripped_oak_log", "indcomplex:roof_slate_stairs", "indcomplex:roof_slate_slab",
                    Roof.GABLE_SIDE, Roof.GABLE_FRONT, "minecraft:glass_pane", "minecraft:oak_planks", "minecraft:oak_door", "black", "indcomplex:awning_red",
                    "minecraft:grass_block", LEAF, "SHOP", "WAREHOUSE");
        };
    }

    private static BlockState st(String s) {
        try { return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState(); }
        catch (Exception e) { throw new IllegalStateException("pad lot: bad state " + s, e); }
    }
    private static BlockState st(String id, String props) { return st(id + "[" + props + "]"); }

    // ------------------------------------------------------------------ frame
    private record Frame(int x, int z, int w, int d, Direction front) {
        Rotation rot() {
            return switch (front) { case WEST -> Rotation.CLOCKWISE_90; case NORTH -> Rotation.CLOCKWISE_180; case EAST -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE; };
        }
        BlockPos cell(int u, int y, int v) {
            return switch (front) {
                case NORTH -> new BlockPos(x + w - 1 - u, y, z + v);
                case WEST -> new BlockPos(x + v, y, z + u);
                case EAST -> new BlockPos(x + d - 1 - v, y, z + w - 1 - u);
                default -> new BlockPos(x + u, y, z + d - 1 - v);
            };
        }
        /** A point of the south-facing design footprint (px = u, pz = d - v). */
        double[] point(double px, double pz) {
            return switch (front) {
                case NORTH -> new double[]{x + w - px, z + d - pz};
                case WEST -> new double[]{x + d - pz, z + px};
                case EAST -> new double[]{x + pz, z + w - px};
                default -> new double[]{x + px, z + pz};
            };
        }
    }

    private static final class Pen {
        final Out out; final Frame f;
        Pen(Out out, Frame f) { this.out = out; this.f = f; }
        void set(int u, int y, int v, BlockState s) {
            if (u < 0 || u >= f.w || v < 0 || v >= f.d || y < 0 || y > HEIGHT) return;
            BlockPos p = f.cell(u, y, v);
            out.set(p.getX(), p.getY(), p.getZ(), s.rotate(f.rot()));
        }
        void set(int u, int y, int v, String s) { set(u, y, v, st(s)); }
        void fill(int u1, int y1, int v1, int u2, int y2, int v2, String s) {
            BlockState b = st(s);
            for (int y = y1; y <= y2; y++) for (int v = v1; v <= v2; v++) for (int u = u1; u <= u2; u++) set(u, y, v, b);
        }
        /** A unit of the storage racks: its first cell at (u, y 1, v), the player standing on the {@code facing} side. */
        void rack(StorageBlock b, int u, int v, Direction facing) {
            for (int k = 0; k < b.cells(); k++) {
                BlockPos c = b.cell(new BlockPos(u, 1, f.d - 1 - v), facing, k);
                set(c.getX(), c.getY(), f.d - 1 - c.getZ(), b.cellState(facing, k));
            }
        }
        void tall(int u, int v, String id, String facing, String extra) {
            set(u, 1, v, st(id, "facing=" + facing + ",half=lower" + extra));
            set(u, 2, v, st(id, "facing=" + facing + ",half=upper" + extra));
        }
    }

    // ------------------------------------------------------------------ draw
    /** Where the for-sale board goes (y 1). */
    public static BlockPos board(int x, int z, int w, int d, Direction front) { return new Frame(x, z, w, d, front).cell(w - 2, 1, 0); }

    /**
     * Paint the lot: y 0..{@link #HEIGHT}. (x, z) = the lot's min corner, w = frontage, d = depth (10..13), front = the side the street is on;
     * for EAST/WEST the lot is d wide in x and w in z. kind "shop" or "warehouse". Returns the facade lettering in the same coordinates.
     */
    public static List<Canvas.Label> draw(Out out, String nation, String kind, int x, int z, int w, int d, Direction front, int variant) {
        Nat n = nat(nation);
        Frame f = new Frame(x, z, w, d, front);
        Pen p = new Pen(out, f);
        boolean shop = !"warehouse".equals(kind);
        int vf = d >= 12 ? 3 : 2, vb = d - 2, wt = shop ? 5 : 6;

        p.fill(0, 1, 0, w - 1, HEIGHT, d - 1, "minecraft:air");
        // ---- ground, to the edge
        p.fill(0, 0, 0, w - 1, 0, d - 1, n.yard);
        p.fill(1, 0, d - 1, w - 2, 0, d - 1, "minecraft:gravel");
        if (shop) p.fill(5, 0, 0, 6, 0, vf - 1, "minecraft:polished_andesite");
        else {
            p.fill(3, 0, 0, 6, 0, vf - 1, "minecraft:gray_concrete");
            p.fill(8, 0, 0, 8, 0, vf - 1, "minecraft:polished_andesite");
        }
        p.fill(1, 0, vf, 10, 0, vb, n.base);
        p.fill(2, 0, vf + 1, 9, 0, vb - 1, shop ? n.floor : "indcomplex:epoxy_floor");
        if (!shop) { p.fill(3, 0, vf + 1, 6, 0, vf + 1, "indcomplex:epoxy_line"); p.fill(8, 0, vf, 8, 0, vf + 1, n.floor); }

        // ---- borders, planting, lamp
        for (int v = 1; v < d; v++) { p.set(0, 1, v, n.hedge); p.set(w - 1, 1, v, n.hedge); }
        p.set(1, 1, 0, "minecraft:spruce_fence"); p.set(1, 2, 0, "minecraft:spruce_fence"); p.set(1, 3, 0, "minecraft:lantern");
        if (vf == 3) for (int u : new int[]{2, 9}) p.set(u, 1, 0, u == 2 ? "minecraft:potted_oxeye_daisy" : "minecraft:potted_cornflower");

        // ---- walls, base course, posts
        for (int y = 1; y <= wt; y++) {
            String wall = y == 1 ? n.base : n.wall;
            for (int u = 1; u <= 10; u++) { p.set(u, y, vf, wall); p.set(u, y, vb, wall); }
            for (int v = vf; v <= vb; v++) { p.set(1, y, v, wall); p.set(10, y, v, wall); }
            for (int u : new int[]{1, 10}) for (int v : new int[]{vf, vb}) p.set(u, y, v, n.post);
        }

        // ---- front
        if (shop) {
            for (int y = 1; y <= 4; y++) for (int u : new int[]{4, 7}) p.set(u, y, vf, n.post);
            for (int y = 2; y <= 3; y++) for (int u : new int[]{2, 3, 8, 9}) p.set(u, y, vf, "indcomplex:shop_window");
            p.fill(5, 3, vf, 6, 3, vf, "indcomplex:shop_window");
            for (int u = 5; u <= 6; u++) {
                String hinge = u == 5 ? "left" : "right";
                p.set(u, 1, vf, st(n.door, "facing=north,half=lower,hinge=" + hinge));
                p.set(u, 2, vf, st(n.door, "facing=north,half=upper,hinge=" + hinge));
            }
            for (int u = 2; u <= 9; u++) p.set(u, 4, vf - 1, st(n.awning, "facing=south"));
            for (int u : new int[]{2, 3, 8, 9}) p.set(u, 1, vf - 1, "indcomplex:window_box[facing=south]");
            for (int u : new int[]{4, 7}) p.set(u, 3, vf - 1, "indcomplex:wall_lamp[facing=south]");
        } else {
            p.set(7, 3, vf - 1, "indcomplex:wall_lamp[facing=south]"); p.set(2, 3, vf - 1, "indcomplex:wall_lamp[facing=south]");
            p.fill(3, 4, vf, 6, 4, vf, n.post);
            p.set(8, 1, vf, st(n.door, "facing=north,half=lower,hinge=right"));
            p.set(8, 2, vf, st(n.door, "facing=north,half=upper,hinge=right"));
            p.set(9, 3, vf, n.pane); p.set(9, 4, vf, n.pane);
            GarageDoors.place((gx, gy, gz, s) -> p.set(gx, gy, d - 1 - gz, s), 3, 1, d - 1 - vf, 4, 3, Direction.SOUTH, "ironhaven".equals(nation) ? "steel" : "kaldera".equals(nation) ? "white" : "wood");
        }

        // ---- sides and back: windows, pipes, meter, bins
        int wy = shop ? 2 : 3, mid = (vf + vb) / 2;
        for (int u : new int[]{1, 10}) for (int v : new int[]{mid - 1, mid, mid + 2}) if (v > vf && v < vb) p.fill(u, wy, v, u, wy + 1, v, n.pane);
        for (int u : new int[]{3, 4, 7, 8}) p.fill(u, wy + (shop ? 1 : 0), vb, u, wy + 1, vb, n.pane);
        p.set(5, 2, vb + 1, "minecraft:iron_trapdoor[facing=north,open=true]");
        p.set(6, 2, vb + 1, "minecraft:iron_trapdoor[facing=north,open=true]");
        for (int y = 1; y <= wt; y++) p.set(9, y, vb + 1, "minecraft:iron_bars");
        p.set(2, 1, vb + 1, "minecraft:composter[level=0]");
        p.set(3, 1, vb + 1, "minecraft:barrel[facing=up]");

        roof(p, n, shop ? n.shop : n.house, vf, vb, wt, d);

        // ---- sign board and lettering
        for (int u = 3; u <= 8; u++) p.set(u, 5, vf - 1, "indcomplex:sign_board[facing=south,color=" + n.sign + ",part=" + (u == 3 ? "left" : u == 8 ? "right" : "middle") + "]");
        double[] at = f.point(6.0, d - vf + 0.135);
        List<Canvas.Label> labels = new ArrayList<>();
        labels.add(new Canvas.Label(at[0], 5.28, at[1], f.rot().rotate(Direction.SOUTH), 2.0f, shop ? n.shopName : n.depotName, "yellow".equals(n.sign) ? 0xFF2A2014 : 0xFFFFFFFF));

        // ---- inside: beams and lamps
        for (int v = vf + 2; v <= vb - 2; v += 3) {
            for (int u = 2; u <= 9; u++) p.set(u, wt, v, "ironhaven".equals(nation) ? "indcomplex:steel_beam[axis=x]" : "minecraft:stripped_spruce_log[axis=x]");
            p.set(4, wt - 1, v, "indcomplex:shop_pendant"); p.set(7, wt - 1, v, "indcomplex:shop_pendant");
        }
        if (shop) shopInside(p, vf, vb); else warehouseInside(p, vf, vb);
        return labels;
    }

    private static void shopInside(Pen p, int vf, int vb) {
        for (int u = 2; u <= 4; u++) p.tall(u, vb - 1, "indcomplex:wall_display", "south", ",goods=empty");
        for (int v = vf + 2; v <= Math.min(vf + 3, vb - 2); v++) p.tall(2, v, "indcomplex:store_shelf", "east", ",goods=empty");
        // counter with the till; the clerk stands against the wall
        p.set(8, 1, vf + 1, "indcomplex:checkout_counter[facing=west]");
        p.set(8, 1, vf + 2, "indcomplex:checkout_counter[facing=west]");
        p.set(8, 2, vf + 2, "indcomplex:cash_register[facing=west]");
        p.set(8, 1, vf + 3, "indcomplex:checkout_counter_corner[facing=west]");
        p.set(9, 1, vf + 3, "indcomplex:checkout_counter[facing=north]");
        p.set(3, 1, vf + 1, "indcomplex:goods_table[facing=south,goods=empty]");
        p.set(4, 1, vf + 1, "indcomplex:shopping_baskets[facing=south]");
        // office corner
        p.rack(Storage.TOOL_CABINET.get(), 7, vb - 1, Direction.SOUTH);
        p.set(8, 1, vb - 1, "minecraft:spruce_stairs[facing=west]");
        p.set(9, 1, vb - 1, "indcomplex:goods_table[facing=south,goods=empty]");
    }

    private static void warehouseInside(Pen p, int vf, int vb) {
        p.rack(Storage.PALLET_RACK.get(), 2, vb - 1, Direction.SOUTH);
        p.rack(Storage.STEEL_SHELVING.get(), 5, vb - 1, Direction.SOUTH);
        p.rack(Storage.BAR_STOCK_RACK.get(), 2, vf + 2, Direction.EAST);
        p.rack(Storage.WORKBENCH.get(), 9, vf + 3, Direction.WEST);
        p.rack(Storage.TOOL_CABINET.get(), 7, vb - 1, Direction.SOUTH);
        p.set(8, 1, vb - 1, "minecraft:spruce_stairs[facing=west]");
        p.set(9, 1, vb - 1, "indcomplex:goods_table[facing=south,goods=empty]");
    }

    // ------------------------------------------------------------------ roofs (they start one above the wall)
    private static void roof(Pen p, Nat n, Roof type, int vf, int vb, int wt, int d) {
        int y0 = wt + 1, lo = vf - 1, hi = Math.min(vb + 1, d - 1);
        switch (type) {
            case GABLE_SIDE -> {
                for (int i = 0; lo + i <= hi - i; i++) {
                    int a = lo + i, b = hi - i, y = y0 + i;
                    for (int u = 0; u <= 11; u++) {
                        if (a == b) p.set(u, y, a, st(n.slab, "type=bottom"));
                        else { p.set(u, y, a, st(n.stair, "facing=north")); p.set(u, y, b, st(n.stair, "facing=south")); }
                    }
                    for (int u : new int[]{1, 10}) for (int v = a + 1; v < b; v++) p.set(u, y, v, i == 1 && v == (a + b) / 2 ? n.pane : n.wall);
                }
            }
            case GABLE_FRONT -> {
                for (int i = 0; i < 6; i++) {
                    int y = y0 + i;
                    for (int v = lo; v <= hi; v++) { p.set(i, y, v, st(n.stair, "facing=east")); p.set(11 - i, y, v, st(n.stair, "facing=west")); }
                    for (int v : new int[]{vf, vb}) for (int u = i + 1; u <= 10 - i; u++) p.set(u, y, v, (i == 1 || i == 2) && (u == 5 || u == 6) ? n.pane : n.wall);
                }
            }
            case HIP -> {
                for (int i = 0; lo + i <= hi - i && i < 6; i++) {
                    int a = lo + i, b = hi - i, l = i, r = 11 - i, y = y0 + i;
                    boolean cap = b - a <= 1;
                    for (int u = l; u <= r; u++) {
                        if (cap) { for (int v = a; v <= b; v++) p.set(u, y, v, st(n.slab, "type=bottom")); continue; }
                        p.set(u, y, a, st(n.stair, "facing=north")); p.set(u, y, b, st(n.stair, "facing=south"));
                    }
                    if (!cap) for (int v = a + 1; v < b; v++) { p.set(l, y, v, st(n.stair, "facing=east")); p.set(r, y, v, st(n.stair, "facing=west")); }
                }
            }
            case SHED -> {
                for (int v = hi; v >= lo; v--) {
                    int step = hi - v, y = y0 + step / 2;
                    for (int u = 0; u <= 11; u++) p.set(u, y, v, st(n.slab, "type=" + (step % 2 == 0 ? "bottom" : "top")));
                    if (v >= vf && v <= vb) for (int yy = y0; yy < y; yy++) {
                        p.set(1, yy, v, n.wall); p.set(10, yy, v, n.wall);
                        if (v == vf) for (int u = 2; u <= 9; u++) p.set(u, yy, v, yy == y0 && (u == 3 || u == 4 || u == 7 || u == 8) ? n.pane : n.wall);
                    }
                }
            }
            case FLAT -> {
                p.fill(1, y0, vf, 10, y0, vb, n.base);
                for (int u = 1; u <= 10; u++) { p.set(u, y0 + 1, vf, n.wall); p.set(u, y0 + 1, vb, st(n.slab, "type=bottom")); }
                for (int v = vf + 1; v < vb; v++) { p.set(1, y0 + 1, v, st(n.slab, "type=bottom")); p.set(10, y0 + 1, v, st(n.slab, "type=bottom")); }
                for (int u = 3; u <= 8; u++) p.set(u, y0 + 2, vf, st(n.slab, "type=bottom"));
                for (int u : new int[]{1, 10}) for (int v : new int[]{vf, vb}) { p.set(u, y0 + 1, v, n.post); p.set(u, y0 + 2, v, st(n.slab, "type=bottom")); }
                for (int v = vf + 1; v < vb; v += 2) { p.set(0, y0 - 1, v, "minecraft:stripped_spruce_log[axis=x]"); p.set(11, y0 - 1, v, "minecraft:stripped_spruce_log[axis=x]"); }
                p.set(8, y0 + 1, vb - 1, "indcomplex:corrugated_metal_galvanized_slab[type=bottom]");
                p.set(3, y0 + 1, vb - 2, "minecraft:iron_block"); p.set(3, y0 + 2, vb - 2, "minecraft:iron_trapdoor[half=bottom]");
            }
            case SAWTOOTH -> {
                p.fill(1, y0, vf, 10, y0, vf, n.base);
                for (int s = vf + 1; s <= vb; s += 3) {
                    for (int u = 1; u <= 10; u++) {
                        p.set(u, y0, s, st(n.stair, "facing=north"));
                        if (s + 1 <= vb) { p.set(u, y0 + 1, s + 1, st(n.stair, "facing=north")); if (u == 1 || u == 10) p.set(u, y0, s + 1, n.wall); }
                        if (s + 2 <= vb) {
                            p.set(u, y0, s + 2, u == 1 || u == 10 ? n.wall : n.base);
                            p.set(u, y0 + 1, s + 2, u == 1 || u == 10 ? n.wall : n.pane);
                            p.set(u, y0 + 2, s + 2, st(n.slab, "type=bottom"));
                        }
                    }
                }
                for (int u = 1; u <= 10; u++) p.set(u, y0 + 1, vf, st(n.slab, "type=bottom"));
            }
        }
    }

    public interface Price { long of(String nation, String kind, int area); }

    private static final int VERSION = 1;

    /**
     * Server start: every UNSOLD town plot (12 wide, 10, 12 or 13 deep, fenced dirt) is queued for SafeSwap. Player blocks stay, owned lots are
     * never touched. The estate quarters are not handled here (their own swap draws them through {@link #draw}).
     */
    public static void swapOld(MinecraftServer server, Price price) {
        try {
            ServerLevel lv = server.overworld();
            PropertyData data = PropertyData.get(lv);
            Map<String, Claim> by = new HashMap<>();
            for (Claim c : data.exts) by.put(c.key, c);
            int found = 0;
            for (Claim c : new ArrayList<>(data.exts)) {
                if (c.owner != null || c.region.isEmpty() || !(c.lotKind.equals("shop") || c.lotKind.equals("warehouse"))) continue;
                int wx = c.x1 - c.x0 + 1, wz = c.z1 - c.z0 + 1;
                boolean alongX = wx == WIDTH && (wz == 10 || wz == 12 || wz == 13), alongZ = wz == WIDTH && (wx == 10 || wx == 12 || wx == 13);
                if (!alongX && !alongZ || c.y1 - c.y0 != 10) continue;
                Claim first = by.get(c.key.substring(0, c.key.lastIndexOf('_')) + "_0");
                if (first != null && first.lotKind.equals("factory")) continue;   // an estate quarter
                if (SafeSwap.version(lv, "pad030:" + c.key) >= VERSION) {
                    Direction was = started(lv, c);   // the stop came between the last block and the claim update
                    if (was != null) finish(lv, c, was, price);
                    continue;
                }
                found++;
                SafeSwap.expect(lv, "pad030:" + c.key, VERSION, new BoundingBox(c.x0 - 1, c.y0, c.z0 - 1, c.x1 + 1, c.y0 + HEIGHT, c.z1 + 1));
                // the plot says which side its gate is on only once its chunks are there (nothing is loaded for this)
                int[] tick = {0};
                net.indcomplex.world.SpawnRoads.poll(() -> {
                    if (!server.isRunning() || c.owner != null) return true;
                    if (++tick[0] % 20 != 0) return false;
                    for (int cx = (c.x0 - 1) >> 4; cx <= (c.x1 + 1) >> 4; cx++) for (int cz = (c.z0 - 1) >> 4; cz <= (c.z1 + 1) >> 4; cz++)
                        if (lv.getChunkSource().getChunkNow(cx, cz) == null) return false;
                    queue(lv, c, alongX, alongZ, price);
                    return true;
                });
            }
            IndComplex.LOG.info("pad lot swap: {} unsold town plots waiting", found);
        } catch (Exception e) { IndComplex.LOG.warn("pad lot swap failed", e); }
    }

    private static void queue(ServerLevel lv, Claim c, boolean alongX, boolean alongZ, Price price) {   // both: a 12 x 12 plot
        String key = "pad030:" + c.key;
        Direction front = started(lv, c);   // a build a server stop cut off: its fence and gate are gone already
        if (front == null) for (Direction dir : new Direction[]{Direction.SOUTH, Direction.NORTH, Direction.WEST, Direction.EAST}) {
            if (!(dir.getAxis() == Direction.Axis.Z ? alongX : alongZ)) continue;
            // the gate: a gap in the middle of the fence on the street side
            for (int i = 5; i <= 6 && front == null; i++) {
                BlockPos gap = dir == Direction.SOUTH ? new BlockPos(c.x0 + i, c.y0 + 1, c.z1) : dir == Direction.NORTH ? new BlockPos(c.x0 + i, c.y0 + 1, c.z0)
                        : dir == Direction.WEST ? new BlockPos(c.x0, c.y0 + 1, c.z0 + i) : new BlockPos(c.x1, c.y0 + 1, c.z0 + i);
                if (lv.getBlockState(gap).isAir()) front = dir;
            }
        }
        if (front == null) { IndComplex.LOG.info("pad lot swap: {} has no gate any more, left alone", c.key); SafeSwap.done(lv, key, VERSION); return; }
        Direction f = front;
        remember(lv, c, f);
        int w = WIDTH, d = f.getAxis() == Direction.Axis.Z ? c.z1 - c.z0 + 1 : c.x1 - c.x0 + 1;
        BoundingBox b = switch (f) {   // one more row in front: the old sign on its post
            case SOUTH -> new BoundingBox(c.x0, c.y0, c.z0, c.x1, c.y0 + HEIGHT, c.z1 + 1);
            case NORTH -> new BoundingBox(c.x0, c.y0, c.z0 - 1, c.x1, c.y0 + HEIGHT, c.z1);
            case WEST -> new BoundingBox(c.x0 - 1, c.y0, c.z0, c.x1, c.y0 + HEIGHT, c.z1);
            default -> new BoundingBox(c.x0, c.y0, c.z0, c.x1 + 1, c.y0 + HEIGHT, c.z1);
        };
        int ox = c.x0 - b.minX(), oz = c.z0 - b.minZ();
        String nation = c.region, kind = c.lotKind;
        // the board the property system stood on the old plot goes with it
        BlockPos sign = c.signPlaced ? BlockPos.of(c.signPos) : null;
        BlockState signState = sign != null && b.isInside(sign) && lv.getBlockState(sign).getBlock() instanceof ForSaleSignBlock ? lv.getBlockState(sign) : null;
        SafeSwap.Plan old = draw -> {
            draw.skin = nation;
            oldPlot(new Frame(ox, oz, w, d, f), (x, y, z, s) -> draw.set(x, y, z, s));
            if (signState != null) draw.set(sign.getX() - b.minX(), sign.getY() - b.minY(), sign.getZ() - b.minZ(), signState);
        };
        SafeSwap.add(lv, key, VERSION, b, SafeSwap.plan(null, out -> {
            out.skin = nation;
            for (Canvas.Label l : draw((x, y, z, s) -> out.set(x, y, z, s), nation, kind, ox, oz, w, d, f, c.key.hashCode()))
                out.label(l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
        }, old));
        finish(lv, c, f, price);
    }

    /** Once the building stands the lot is a finished one. */
    private static void finish(ServerLevel lv, Claim c, Direction f, Price price) {
        String key = "pad030:" + c.key, nation = c.region, kind = c.lotKind;
        int w = WIDTH, d = f.getAxis() == Direction.Axis.Z ? c.z1 - c.z0 + 1 : c.x1 - c.x0 + 1;
        net.indcomplex.world.SpawnRoads.poll(() -> {
            if (!lv.getServer().isRunning()) return true;
            if (SafeSwap.version(lv, key) < VERSION) return false;
            if (c.owner != null || c.y1 - c.y0 != 10) return true;
            for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++)
                if (lv.getChunkSource().getChunkNow(cx, cz) == null) return false;
            BlockPos at = board(c.x0, c.z0, w, d, f).above(c.y0);
            Frame here = new Frame(c.x0, c.z0, w, d, f);
            if (lv.getBlockState(here.cell(1, c.y0 + 1, d >= 12 ? 3 : 2)).isAir()) return true;   // no wall: the swap found something else and left it
            c.y1 = c.y0 + HEIGHT;
            c.price = price.of(nation, kind, w * d);
            c.land = false;
            c.signPos = at.asLong(); c.presetSign = true; c.signPlaced = false;
            PropertyData.get(lv).setDirty();
            return true;
        });
    }

    // ------------------------------------------------------------------ a server stop in the middle of a build
    /** The street side of a build that was started, kept beside the swap versions; null = never started. */
    private static Direction started(ServerLevel lv, Claim c) {
        int v = SafeSwap.version(lv, "pad030front:" + c.key);
        return v <= 0 ? null : Direction.from2DDataValue(v - 1);
    }

    private static MinecraftServer saveDue;

    /** Written to disk before the first new block, so that a killed server knows it on the next start too. */
    private static void remember(ServerLevel lv, Claim c, Direction f) {
        SafeSwap.done(lv, "pad030front:" + c.key, f.get2DDataValue() + 1);
        MinecraftServer s = lv.getServer();
        if (saveDue == s) return;
        saveDue = s;   // once for all lots queued in this tick
        net.indcomplex.world.SpawnRoads.poll(() -> { saveDue = null; s.overworld().getDataStorage().save(); return true; });
    }

    /** At once on server start (the swap itself is queued ten seconds later): a half-built lot is not for sale in between. */
    private static void hold(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        for (Claim c : PropertyData.get(lv).exts)
            if (c.owner == null && started(lv, c) != null && SafeSwap.version(lv, "pad030:" + c.key) < VERSION)
                SafeSwap.expect(lv, "pad030:" + c.key, VERSION, new BoundingBox(c.x0 - 1, c.y0, c.z0 - 1, c.x1 + 1, c.y0 + HEIGHT, c.z1 + 1));
    }

    /** What the town drawing of 0.2.x put on a plot (factions.Towns.plot), y 0..2, the sale sign one row in front of the lot. */
    private static void oldPlot(Frame f, Out out) {
        Pen p = new Pen(out, f);
        p.fill(0, 0, 0, f.w - 1, 0, f.d - 1, "minecraft:coarse_dirt");
        for (int u = 0; u < f.w; u++) { p.set(u, 1, 0, "minecraft:oak_fence"); p.set(u, 1, f.d - 1, "minecraft:oak_fence"); }
        for (int v = 0; v < f.d; v++) { p.set(0, 1, v, "minecraft:oak_fence"); p.set(f.w - 1, 1, v, "minecraft:oak_fence"); }
        p.set(f.w / 2, 1, 0, Blocks.AIR.defaultBlockState());   // the gate
        p.fill(0, 1, 0, 0, 2, 0, "minecraft:dark_oak_log");
        BlockPos post = f.cell(f.w / 2 - 2, 1, -1);
        out.set(post.getX(), post.getY(), post.getZ(), Blocks.OAK_FENCE.defaultBlockState());
        out.set(post.getX(), post.getY() + 1, post.getZ(), Blocks.OAK_SIGN.defaultBlockState());
    }

    // ------------------------------------------------------------------ operator test command: /padlot <nation> <shop|warehouse> <depth>
    public static void init() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> hold(e.getServer()));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("padlot").requires(s -> s.hasPermission(2))
                .then(Commands.argument("nation", StringArgumentType.word()).then(Commands.argument("kind", StringArgumentType.word())
                        .then(Commands.argument("depth", IntegerArgumentType.integer(10, 13)).executes(ctx -> {
                            ServerLevel lv = ctx.getSource().getLevel();
                            BlockPos me = BlockPos.containing(ctx.getSource().getPosition());
                            String nation = StringArgumentType.getString(ctx, "nation");
                            int d = IntegerArgumentType.getInteger(ctx, "depth");
                            // the lot lies north of the player, its front toward them
                            place(lv, new BlockPos(me.getX() - WIDTH / 2, me.getY() - 1, me.getZ() - d - 3), nation, StringArgumentType.getString(ctx, "kind"), d, Direction.SOUTH);
                            return 1;
                        }))))));
    }

    /** Build one lot straight into a world (y of {@code at} = the floor layer). */
    public static void place(ServerLevel lv, BlockPos at, String nation, String kind, int d, Direction front) {
        List<BlockPos> set = new ArrayList<>();
        List<Canvas.Label> labels = draw((x, y, z, s) -> {
            BlockPos q = at.offset(x, y, z);
            lv.setBlock(q, Skin.of(s, nation, "", y), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            set.add(q);
        }, nation, kind, 0, 0, WIDTH, d, front, 0);
        for (BlockPos q : set) {   // panes, fences and stair corners
            BlockState now = lv.getBlockState(q), fixed = Block.updateFromNeighbourShapes(now, lv, q);
            if (fixed != now && !fixed.isAir()) lv.setBlock(q, fixed, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        for (Canvas.Label l : labels) Sites.label(lv, at.getX() + l.x(), at.getY() + l.y(), at.getZ() + l.z(), l.facing(), l.scale(), l.text(), l.color());
    }
}
