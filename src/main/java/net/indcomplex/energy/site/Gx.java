/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.site;

import java.util.ArrayList;
import java.util.List;
import net.indcomplex.energy.PlantType;
import net.indcomplex.townlife.Plot;
import net.indcomplex.world.Lamps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Drawing kit for the plants: a Plot (local x east, y up from the ground block, z south; front/street at the high-z edge) plus shapes. */
final class Gx {
    static final Direction N = Direction.NORTH, S_ = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    /** Look of one nation's plants. */
    record Pal(Block wall, Block wall2, Block base, Block trim, Block roof, Block roofStair, Block roofSlab, Block yard, Block accent, Block ground, Block wood, Block woodStair) {}

    static Pal pal(String n) {
        return switch (n == null ? "" : n) {
            case "ostrand" -> new Pal(Blocks.LIGHT_GRAY_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.POLISHED_ANDESITE, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.SMOOTH_STONE, Blocks.BRICKS, Blocks.GRAVEL, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS);
            case "tarnfell" -> new Pal(Blocks.WHITE_CONCRETE, Blocks.DARK_OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.SPRUCE_LOG, Blocks.SNOW_BLOCK, Blocks.QUARTZ_STAIRS, Blocks.QUARTZ_SLAB, Blocks.STONE_BRICKS, Blocks.RED_CONCRETE, Blocks.SNOW_BLOCK, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS);
            case "kaldera" -> new Pal(Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.BLACKSTONE, Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.POLISHED_BLACKSTONE, Blocks.RED_CONCRETE, Blocks.BLACKSTONE, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS);
            case "red_mesa" -> new Pal(Blocks.PACKED_MUD, Blocks.MUD_BRICKS, Blocks.TERRACOTTA, Blocks.SMOOTH_SANDSTONE, Blocks.MUD_BRICKS, Blocks.MUD_BRICK_STAIRS, Blocks.MUD_BRICK_SLAB, Blocks.CUT_SANDSTONE, Blocks.WHITE_TERRACOTTA, Blocks.RED_SAND, Blocks.ACACIA_PLANKS, Blocks.ACACIA_STAIRS);
            case "sunreach" -> new Pal(Blocks.BRICKS, Blocks.WHITE_CONCRETE, Blocks.STONE_BRICKS, Blocks.LIGHT_GRAY_CONCRETE, Blocks.POLISHED_ANDESITE, Blocks.POLISHED_ANDESITE_STAIRS, Blocks.POLISHED_ANDESITE_SLAB, Blocks.LIGHT_GRAY_CONCRETE, Blocks.RED_CONCRETE, Blocks.GRASS_BLOCK, Blocks.OAK_PLANKS, Blocks.OAK_STAIRS);
            case "valemont" -> new Pal(Blocks.WHITE_CONCRETE, Blocks.SMOOTH_SANDSTONE, Blocks.STONE_BRICKS, Blocks.QUARTZ_BLOCK, Blocks.BRICKS, Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB, Blocks.SMOOTH_SANDSTONE, Blocks.LIGHT_BLUE_CONCRETE, Blocks.GRASS_BLOCK, Blocks.BIRCH_PLANKS, Blocks.BIRCH_STAIRS);
            case "ironhaven" -> new Pal(Blocks.STONE_BRICKS, Blocks.ANDESITE, Blocks.COBBLESTONE, Blocks.DARK_OAK_LOG, Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_SLAB, Blocks.POLISHED_ANDESITE, Blocks.RED_TERRACOTTA, Blocks.GRASS_BLOCK, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS);
            case "verdant" -> new Pal(Blocks.WHITE_TERRACOTTA, Blocks.LIGHT_BLUE_TERRACOTTA, Blocks.COBBLESTONE, Blocks.STRIPPED_JUNGLE_LOG, Blocks.BRICKS, Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.RED_TERRACOTTA, Blocks.GRASS_BLOCK, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_STAIRS);
            case "brinehold" -> new Pal(Blocks.LIGHT_BLUE_TERRACOTTA, Blocks.WHITE_TERRACOTTA, Blocks.COBBLESTONE, Blocks.DARK_OAK_LOG, Blocks.LIGHT_GRAY_CONCRETE, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.SMOOTH_SANDSTONE, Blocks.PINK_TERRACOTTA, Blocks.SAND, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS);
            case "saltmarsh" -> new Pal(Blocks.SPRUCE_PLANKS, Blocks.MANGROVE_PLANKS, Blocks.MUD_BRICKS, Blocks.MANGROVE_LOG, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.PACKED_MUD, Blocks.RED_TERRACOTTA, Blocks.MUD, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_STAIRS);
            default -> new Pal(Blocks.LIGHT_GRAY_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.STONE_BRICKS, Blocks.GRAY_CONCRETE, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.LIGHT_GRAY_CONCRETE, Blocks.RED_CONCRETE, Blocks.GRASS_BLOCK, Blocks.OAK_PLANKS, Blocks.OAK_STAIRS);
        };
    }

    final Plot p; final String nation; final PlantType type; final int S; final Pal pal; final boolean snowy, dark;
    final List<int[]> steam = new ArrayList<>();      // {x,y,z,kind} kind 0 = steam, 1 = dark smoke, 2 = tall white plume
    final List<int[]> rotors = new ArrayList<>();     // {hubX,hubY,hubZ, axis 0=x 1=z, bladeLen}
    final List<int[]> slots = new ArrayList<>();      // {x,y,z, kindCode, axisX 1/0}
    final List<int[]> people = new ArrayList<>();     // {x,y,z, kind} 1 operator/worker
    final List<int[]> spots = new ArrayList<>();      // parked car spots {x,y,z}
    int[] desk = {0, 1, 0};
    int lampBudget;
    static final String[] SLOT_KINDS = {"rotor", "stator", "transformer", "blades", "casing", "crate"};

    Gx(Plot p, String nation, PlantType type, int S) {
        this.p = p; this.nation = nation; this.type = type; this.S = S; this.pal = pal(nation);
        this.snowy = "tarnfell".equals(nation) || "ironhaven".equals(nation) && false;
        this.dark = "kaldera".equals(nation);
    }
    int c() { return S / 2; }
    int G() { return S - 10; }           // fence line at the front

    // ---------------------------------------------------------------- basic shapes
    void set(int x, int y, int z, Block b) { p.set(x, y, z, b); }
    void set(int x, int y, int z, BlockState s) { p.set(x, y, z, s); }
    void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block b) { p.fill(x1, y1, z1, x2, y2, z2, b); }
    void air(int x1, int y1, int z1, int x2, int y2, int z2) { p.fill(x1, y1, z1, x2, y2, z2, Blocks.AIR); }
    void walls(int x1, int y1, int z1, int x2, int y2, int z2, Block b) { p.walls(x1, y1, z1, x2, y2, z2, b); }
    void stair(int x, int y, int z, Block b, Direction f, boolean top) { p.stair(x, y, z, b, f, top); }
    void slab(int x, int y, int z, Block b, boolean top) { p.slab(x, y, z, b, top); }
    void water(int x1, int y1, int z1, int x2, int y2, int z2) { p.fill(x1, y1, z1, x2, y2, z2, Blocks.WATER); }
    void light(int x, int y, int z, BlockState s) { set(x, y, z, s); }
    BlockPos world(int x, int y, int z) { return p.wp(x, y, z); }

    /** Solid vertical disk. */
    void cyl(double cx, double cz, double r, int y1, int y2, Block b) {
        int x0 = (int) Math.floor(cx - r - 1), x1 = (int) Math.ceil(cx + r + 1), z0 = (int) Math.floor(cz - r - 1), z1 = (int) Math.ceil(cz + r + 1);
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) { double d = Math.hypot(x - cx, z - cz); if (d <= r + 0.35) for (int y = y1; y <= y2; y++) set(x, y, z, b); }
    }
    /** One-thick ring (wall of a round building). */
    void ring(double cx, double cz, double r, int y1, int y2, Block b) {
        int x0 = (int) Math.floor(cx - r - 1), x1 = (int) Math.ceil(cx + r + 1), z0 = (int) Math.floor(cz - r - 1), z1 = (int) Math.ceil(cz + r + 1);
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) { double d = Math.hypot(x - cx, z - cz); if (d <= r + 0.5 && d > r - 0.7) for (int y = y1; y <= y2; y++) set(x, y, z, b); }
    }
    /** Ring with a thickness. */
    void ringT(double cx, double cz, double r, double t, int y1, int y2, Block b) {
        int x0 = (int) Math.floor(cx - r - 1), x1 = (int) Math.ceil(cx + r + 1), z0 = (int) Math.floor(cz - r - 1), z1 = (int) Math.ceil(cz + r + 1);
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) { double d = Math.hypot(x - cx, z - cz); if (d <= r + 0.5 && d > r - t) for (int y = y1; y <= y2; y++) set(x, y, z, b); }
    }
    /** Horizontal cylinder along local x, centre height cy, centre z cz. */
    void hcylX(int x1, int x2, double cy, double cz, double r, Block b) {
        for (int y = (int) Math.floor(cy - r - 1); y <= Math.ceil(cy + r + 1); y++) for (int z = (int) Math.floor(cz - r - 1); z <= Math.ceil(cz + r + 1); z++)
            if (Math.hypot(y - cy, z - cz) <= r + 0.35) for (int x = x1; x <= x2; x++) set(x, y, z, b);
    }
    void hcylZ(int z1, int z2, double cy, double cx, double r, Block b) {
        for (int y = (int) Math.floor(cy - r - 1); y <= Math.ceil(cy + r + 1); y++) for (int x = (int) Math.floor(cx - r - 1); x <= Math.ceil(cx + r + 1); x++)
            if (Math.hypot(y - cy, x - cx) <= r + 0.35) for (int z = z1; z <= z2; z++) set(x, y, z, b);
    }
    /** Dome (upper half of a sphere shell) centred at cx,cz on layer y0, radius r. */
    void dome(double cx, double cz, int y0, double r, Block shell, Block rib) {
        for (int y = 0; y <= r; y++) {
            double rr = Math.sqrt(Math.max(0, r * r - (y + 0.5) * (y + 0.5)));
            double prev = Math.sqrt(Math.max(0, r * r - (y + 1.5) * (y + 1.5)));
            int x0 = (int) Math.floor(cx - rr - 1), x1 = (int) Math.ceil(cx + rr + 1), z0 = (int) Math.floor(cz - rr - 1), z1 = (int) Math.ceil(cz + rr + 1);
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
                double d = Math.hypot(x - cx, z - cz);
                if (d <= rr + 0.5 && d > Math.max(prev - 0.6, 0) - 0.01 && (d > rr - 1.2 || y == (int) r - 0 )) {
                    boolean isRib = rib != null && (Math.abs(x - cx) < 0.6 || Math.abs(z - cz) < 0.6);
                    set(x, y0 + y, z, isRib ? rib : shell);
                }
            }
        }
    }
    /** Hyperboloid cooling tower. Base radius r0 at y1, waist rw at 62% of height, top rt, hollow, open top, air intake at the bottom, water basin inside. */
    void coolingTower(double cx, double cz, int y1, int h, double r0, double rw, double rt, Block shell, Block band) {
        int yw = (int) (h * 0.62);
        for (int k = 0; k <= h; k++) {
            double r = k <= yw ? Math.sqrt(rw * rw + (r0 * r0 - rw * rw) * Math.pow((double) (yw - k) / yw, 2))
                    : Math.sqrt(rw * rw + (rt * rt - rw * rw) * Math.pow((double) (k - yw) / (h - yw), 2));
            Block b = (k >= h - 1 || (k > 8 && k % 14 == 0)) ? band : shell;
            if (k < 5) { // legs: columns every ~10 degrees with gaps
                int x0 = (int) Math.floor(cx - r - 1), x1 = (int) Math.ceil(cx + r + 1), z0 = (int) Math.floor(cz - r - 1), z1 = (int) Math.ceil(cz + r + 1);
                for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
                    double d = Math.hypot(x - cx, z - cz);
                    if (d <= r + 0.5 && d > r - 1.0) { double a = Math.atan2(z - cz, x - cx); int sec = (int) Math.floor((a + Math.PI) / (2 * Math.PI) * 24); if (k == 4 || sec % 2 == 0) set(x, y1 + k, z, b); }
                }
            } else ringT(cx, cz, r, 1.3, y1 + k, y1 + k, b);
        }
        cyl(cx, cz, r0 - 1, y1, y1, Blocks.STONE_BRICKS);
        cyl(cx, cz, r0 - 2, y1, y1, Blocks.STONE_BRICKS);
        for (int z = (int) (cz - r0); z <= cz + r0; z++) for (int x = (int) (cx - r0); x <= cx + r0; x++) if (Math.hypot(x - cx, z - cz) < r0 - 2.5) set(x, y1 + 1, z, Blocks.WATER);
        // fill grid under the water: slab sill
        steam.add(new int[]{(int) cx, y1 + h + 1, (int) cz, 2});
    }
    /** Chimney: tapered round stack with colour bands, rim. */
    void chimney(double cx, double cz, int y1, int h, double rb, double rt, Block a, Block b) {
        for (int k = 0; k < h; k++) {
            double r = rb + (rt - rb) * k / (double) h;
            boolean band = (k / 6) % 3 == 2 && k > h / 3;
            ringT(cx, cz, r, 1.2, y1 + k, y1 + k, band ? b : a);
        }
        ringT(cx, cz, rt + 0.4, 1.6, y1 + h, y1 + h, Blocks.POLISHED_ANDESITE);
        steam.add(new int[]{(int) cx, y1 + h + 1, (int) cz, 1});
    }
    /** Lattice pylon / mast, 1 wide, with cross arms. */
    void mast(int x, int z, int y1, int h) {
        for (int y = 0; y < h; y++) set(x, y1 + y, z, y % 4 == 0 ? Blocks.IRON_BARS : Blocks.IRON_BARS);
        for (int dx = -1; dx <= 1; dx += 2) { set(x + dx, y1 + h - 3, z, Blocks.IRON_BARS); set(x + dx * 2, y1 + h - 3, z, Blocks.IRON_BARS); set(x + dx * 2, y1 + h - 4, z, Blocks.LIGHTNING_ROD); }
        set(x, y1 + h, z, Blocks.LIGHTNING_ROD);
    }

    // ---------------------------------------------------------------- rooms and windows
    /** Closed room: floor at y1, walls y1+1..y1+h, roof at y1+h+1, cleared inside. */
    void room(int x1, int z1, int x2, int z2, int y1, int h, Block wall, Block roof, Block floor) {
        fill(x1, y1, z1, x2, y1, z2, floor);
        air(x1 + 1, y1 + 1, z1 + 1, x2 - 1, y1 + h, z2 - 1);
        walls(x1, y1 + 1, z1, x2, y1 + h, z2, wall);
        fill(x1, y1 + h + 1, z1, x2, y1 + h + 1, z2, roof);
    }
    /** Glass band in the walls of a room between y and y+1, every other 3 cells, on the four sides (not at the corners). */
    void windows(int x1, int z1, int x2, int z2, int y, int hgt, int step) {
        for (int x = x1 + 2; x <= x2 - 2; x++) if ((x - x1) % step != 0) for (int dy = 0; dy < hgt; dy++) { set(x, y + dy, z1, Blocks.GLASS_PANE); set(x, y + dy, z2, Blocks.GLASS_PANE); }
        for (int z = z1 + 2; z <= z2 - 2; z++) if ((z - z1) % step != 0) for (int dy = 0; dy < hgt; dy++) { set(x1, y + dy, z, Blocks.GLASS_PANE); set(x2, y + dy, z, Blocks.GLASS_PANE); }
    }
    void windowsSide(int x1, int x2, int z, int y, int hgt, int step, int from) {
        for (int x = x1; x <= x2; x++) if ((x - from) % step != 0) for (int dy = 0; dy < hgt; dy++) set(x, y + dy, z, Blocks.GLASS_PANE);
    }
    /** Ceiling lamp grid: Lamps.ceiling() in the top air cell yTop, every `step` cells, inside [x1..x2]x[z1..z2]. */
    void lampGrid(int x1, int z1, int x2, int z2, int yTop, int step, boolean highbay) {
        for (int z = z1 + step / 2; z <= z2; z += step) for (int x = x1 + step / 2; x <= x2; x += step) set(x, yTop, z, highbay ? Lamps.highbay() : Lamps.ceiling());
    }
    /** Street light (7 high) at ground cell. */
    void streetLight(int x, int z, Direction facing) {
        Lamps.street((pos, st) -> p.ops.add(new Plot.Op(pos, st, null)), p.wp(x, 1, z), p.wd(facing));
    }
    void flood(int x, int y, int z, Direction away) { set(x, y, z, Lamps.flood(away)); }
    void door(int x, int y, int z, Direction facing, Block door) { p.door(x, y, z, door, facing, false); }
    void sign(int x, int y, int z, Direction facing, String... lines) { p.wallSign(x, y, z, facing, Blocks.OAK_WALL_SIGN, lines); }
    void label(double x, double y, double z, Direction out, float scale, String text, int color) {
        BlockPos w = p.wp((int) x, (int) y, (int) z); Direction d = p.wd(out);
        double fx = x - Math.floor(x), fz = z - Math.floor(z);
        p.then(() -> net.indcomplex.world.Sites.label(p.lv, w.getX() + 0.5 + d.getStepX() * 0.56, w.getY() + (y - Math.floor(y)) + 0.5, w.getZ() + 0.5 + d.getStepZ() * 0.56, d, scale, text, color));
    }
    /** Big name board: dark board (w x h) at wall plane z (facing out) and the label in front. */
    void board(int x1, int x2, int y1, int y2, int zWall, Direction out, String text, float scale, int color) {
        fill(x1, y1, zWall, x2, y2, zWall, Blocks.BLACK_CONCRETE);
        for (int x = x1; x <= x2; x++) { set(x, y1 - 1, zWall, pal.trim); set(x, y2 + 1, zWall, pal.trim); }
        label((x1 + x2) / 2.0, (y1 + y2) / 2.0, zWall, out, scale, text, color);
    }
    /** Fence run with iron bars on a low wall, posts every 6. */
    void fenceX(int x1, int x2, int z, int y) {
        for (int x = x1; x <= x2; x++) { set(x, y, z, pal.base); set(x, y + 1, z, Blocks.IRON_BARS); set(x, y + 2, z, Blocks.IRON_BARS); if ((x - x1) % 6 == 0) { set(x, y + 1, z, pal.base); set(x, y + 2, z, pal.base); set(x, y + 3, z, Blocks.LIGHTNING_ROD); } }
    }
    void fenceZ(int x, int z1, int z2, int y) {
        for (int z = z1; z <= z2; z++) { set(x, y, z, pal.base); set(x, y + 1, z, Blocks.IRON_BARS); set(x, y + 2, z, Blocks.IRON_BARS); if ((z - z1) % 6 == 0) { set(x, y + 1, z, pal.base); set(x, y + 2, z, pal.base); set(x, y + 3, z, Blocks.LIGHTNING_ROD); } }
    }
    /** Perimeter fence of the campus: x from fx1..fx2, z from fz1..G (gap for the gate at x c-3..c+3). */
    void perimeter(int fx1, int fz1, int fx2, int fz2, int gateX, int gateHalf) {
        fenceX(fx1, gateX - gateHalf - 1, fz2, 1); fenceX(gateX + gateHalf + 1, fx2, fz2, 1);
        fenceX(fx1, fx2, fz1, 1); fenceZ(fx1, fz1, fz2, 1); fenceZ(fx2, fz1, fz2, 1);
    }
    /** Road piece: asphalt with white edge lines. alongZ: runs north-south. */
    void road(int x1, int z1, int x2, int z2, boolean alongZ) {
        fill(x1, 0, z1, x2, 0, z2, Blocks.BLACK_CONCRETE);
        if (alongZ) { for (int z = z1; z <= z2; z++) { set(x1, 0, z, Blocks.LIGHT_GRAY_CONCRETE); set(x2, 0, z, Blocks.LIGHT_GRAY_CONCRETE); if (z % 4 < 2) set((x1 + x2) / 2, 0, z, Blocks.WHITE_CONCRETE); } }
        else { for (int x = x1; x <= x2; x++) { set(x, 0, z1, Blocks.LIGHT_GRAY_CONCRETE); set(x, 0, z2, Blocks.LIGHT_GRAY_CONCRETE); if (x % 4 < 2) set(x, 0, (z1 + z2) / 2, Blocks.WHITE_CONCRETE); } }
    }

    // ---------------------------------------------------------------- slots and people
    void slot(int x, int y, int z, String kind, boolean axisX) { int k = java.util.Arrays.asList(SLOT_KINDS).indexOf(kind); slots.add(new int[]{x, y, z, Math.max(k, 5), axisX ? 1 : 0}); }
    /** Little cradle marking a slot on the floor. */
    void slotMarker(int x, int z, int lenX, int lenZ, String text, Direction label) {
        fill(x, 0, z, x + lenX - 1, 0, z + lenZ - 1, Blocks.POLISHED_ANDESITE);
        walls(x, 0, z, x + lenX - 1, 0, z + lenZ - 1, Blocks.WHITE_CONCRETE);
    }
    static Block pick(boolean a, Block x, Block y) { return a ? x : y; }
    /** Small table: fence post with a pressure plate on top. */
    void table(int x, int y, int z, net.minecraft.world.level.block.Block post, net.minecraft.world.level.block.Block top) { set(x, y, z, post); set(x, y + 1, z, top); }
    /** Places the hand-designed template "name" (use landmark, nation of this plant) on the lot lx..lx+w-1, lz..lz+d-1 (front = local south). False when there is none of that exact size: the caller then draws its own shell. */
    boolean tpl(String name, int lx, int lz, int w, int d) {
        int[] sz = net.indcomplex.world.Arch.landmarkSize(nation, name);
        if (sz == null || sz[0] != w || sz[1] != d) return false;
        BlockPos a = p.wp(lx, 0, lz), b = p.wp(lx + w - 1, 0, lz + d - 1);
        Direction f = p.wd(Direction.SOUTH);
        net.indcomplex.world.Arch.landmark((x, y, z, s) -> p.ops.add(new Plot.Op(new BlockPos(x, y, z), s, null)), nation, name, Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()), f);
        return true;
    }
}
