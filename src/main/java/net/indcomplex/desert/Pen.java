/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import net.indcomplex.factions.Canvas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

import java.util.List;

/** A Canvas with a height offset (terraces) + the small block palette and prop kit the desert places share. Local coordinates like Canvas. */
final class Pen {
    final Canvas c; final int oy;
    final List<Spot> spots;
    Pen(Canvas c, int oy, List<Spot> spots) { this.c = c; this.oy = oy; this.spots = spots; }
    boolean electric;      // city: the town's electric lamps (world/Lamps) instead of lanterns
    Pen up(int dy) { Pen q = new Pen(c, oy + dy, spots); q.electric = electric; return q; }
    BlockState ceilLamp() { return electric ? net.indcomplex.world.Lamps.ceiling() : lanternHang(); }
    BlockState topLamp() { return electric ? net.indcomplex.world.Lamps.flood(Direction.DOWN) : LANTERN; }

    /** A place to put a living thing after the build: kind = trader / fighter / vehicle / animal / elder. */
    record Spot(String kind, String what, String name, BlockPos pos, float yaw) {}

    static BlockState st(Block b) { return b.defaultBlockState(); }
    static final BlockState AIR = st(Blocks.AIR), SAND = st(Blocks.SAND), RSAND = st(Blocks.RED_SAND), COARSE = st(Blocks.COARSE_DIRT), PATH = st(Blocks.DIRT_PATH),
            GRAVEL = st(Blocks.GRAVEL), SANDSTONE = st(Blocks.SANDSTONE), SMOOTH_SS = st(Blocks.SMOOTH_SANDSTONE), CUT_SS = st(Blocks.CUT_SANDSTONE), CHISEL_SS = st(Blocks.CHISELED_SANDSTONE),
            MUD_BR = st(Blocks.MUD_BRICKS), PMUD = st(Blocks.PACKED_MUD), TERRA = st(Blocks.TERRACOTTA), WHITE_T = st(Blocks.WHITE_TERRACOTTA), LGRAY_T = st(Blocks.LIGHT_GRAY_TERRACOTTA),
            ORANGE_T = st(Blocks.ORANGE_TERRACOTTA), BROWN_T = st(Blocks.BROWN_TERRACOTTA), YELLOW_T = st(Blocks.YELLOW_TERRACOTTA), RED_T = st(Blocks.RED_TERRACOTTA),
            LGRAY_C = st(Blocks.LIGHT_GRAY_CONCRETE), GRAY_C = st(Blocks.GRAY_CONCRETE), BLACK_C = st(Blocks.BLACK_CONCRETE), WHITE_C = st(Blocks.WHITE_CONCRETE), BROWN_C = st(Blocks.BROWN_CONCRETE),
            STONE = st(Blocks.STONE), ANDESITE = st(Blocks.ANDESITE), PANDESITE = st(Blocks.POLISHED_ANDESITE), COBBLE = st(Blocks.COBBLESTONE), STONE_BR = st(Blocks.STONE_BRICKS),
            CRACKED = st(Blocks.CRACKED_STONE_BRICKS), SMOOTH_STONE = st(Blocks.SMOOTH_STONE), TUFF = st(Blocks.TUFF), BLACKSTONE = st(Blocks.BLACKSTONE), COAL = st(Blocks.COAL_BLOCK),
            IRON_BARS = st(Blocks.IRON_BARS), PANE = st(Blocks.GLASS_PANE), GRAY_PANE = st(Blocks.GRAY_STAINED_GLASS_PANE), LANTERN = st(Blocks.LANTERN), SOUL_LANTERN = st(Blocks.SOUL_LANTERN),
            OAK_PL = st(Blocks.OAK_PLANKS), SPRUCE_PL = st(Blocks.SPRUCE_PLANKS), DARK_PL = st(Blocks.DARK_OAK_PLANKS), ACACIA_PL = st(Blocks.ACACIA_PLANKS), JUNGLE_PL = st(Blocks.JUNGLE_PLANKS),
            DARK_FENCE = st(Blocks.DARK_OAK_FENCE), OAK_FENCE = st(Blocks.OAK_FENCE), SPRUCE_FENCE = st(Blocks.SPRUCE_FENCE), ACACIA_FENCE = st(Blocks.ACACIA_FENCE),
            DARK_LOG = st(Blocks.DARK_OAK_LOG), SPRUCE_LOG = st(Blocks.SPRUCE_LOG), BARREL = st(Blocks.BARREL).setValue(BarrelBlock.FACING, Direction.UP), HAY = st(Blocks.HAY_BLOCK),
            CRAFT = st(Blocks.CRAFTING_TABLE), FURNACE = st(Blocks.FURNACE), BLAST = st(Blocks.BLAST_FURNACE), ANVIL = st(Blocks.ANVIL), GRIND = st(Blocks.GRINDSTONE), SMITH = st(Blocks.SMITHING_TABLE),
            BOOKSHELF = st(Blocks.BOOKSHELF), IRON = st(Blocks.IRON_BLOCK), CAULDRON = st(Blocks.CAULDRON), WATER = st(Blocks.WATER), TARGET = st(Blocks.TARGET), LECTERN = st(Blocks.LECTERN),
            SANDSTONE_WALL = st(Blocks.SANDSTONE_WALL), MUD_WALL = st(Blocks.MUD_BRICK_WALL), COBBLE_WALL = st(Blocks.COBBLESTONE_WALL), ANDESITE_WALL = st(Blocks.ANDESITE_WALL),
            RAIL = st(Blocks.RAIL), GLOW = st(Blocks.SHROOMLIGHT), CAMPFIRE = st(Blocks.CAMPFIRE).setValue(CampfireBlock.LIT, true), FARMLAND = st(Blocks.FARMLAND).setValue(FarmBlock.MOISTURE, 7),
            WHEAT = st(Blocks.WHEAT).setValue(CropBlock.AGE, 6), DEAD_BUSH = st(Blocks.DEAD_BUSH), CACTUS = st(Blocks.CACTUS), COBWEB = st(Blocks.COBWEB), SANDBAG_A = st(Blocks.SANDSTONE), SANDBAG_B = st(Blocks.SMOOTH_SANDSTONE),
            WOOL_WHITE = st(Blocks.WHITE_WOOL), WOOL_RED = st(Blocks.RED_WOOL), WOOL_BLUE = st(Blocks.BLUE_WOOL), WOOL_YELLOW = st(Blocks.YELLOW_WOOL), WOOL_ORANGE = st(Blocks.ORANGE_WOOL),
            WOOL_GREEN = st(Blocks.GREEN_WOOL), WOOL_BLACK = st(Blocks.BLACK_WOOL), WOOL_GRAY = st(Blocks.GRAY_WOOL), WOOL_BROWN = st(Blocks.BROWN_WOOL), WOOL_LGRAY = st(Blocks.LIGHT_GRAY_WOOL),
            QUARTZ_PIL = st(Blocks.QUARTZ_PILLAR), QUARTZ = st(Blocks.QUARTZ_BLOCK), SMOOTH_Q = st(Blocks.SMOOTH_QUARTZ), RED_SS = st(Blocks.RED_SANDSTONE), MAGMA = st(Blocks.MAGMA_BLOCK);
    static final BlockState[] WOOLS = {WOOL_RED, WOOL_WHITE, WOOL_ORANGE, WOOL_YELLOW, WOOL_BLUE, WOOL_GREEN, WOOL_BROWN, WOOL_LGRAY};
    static final Block[] DOORS = {Blocks.JUNGLE_DOOR, Blocks.ACACIA_DOOR, Blocks.DARK_OAK_DOOR, Blocks.SPRUCE_DOOR};
    static final Block[] BEDS = {Blocks.RED_BED, Blocks.BLUE_BED, Blocks.WHITE_BED, Blocks.GRAY_BED, Blocks.BROWN_BED, Blocks.GREEN_BED};
    static BlockState lanternHang() { return LANTERN.setValue(LanternBlock.HANGING, true); }
    static BlockState chain(Direction.Axis a) { return st(Blocks.CHAIN).setValue(ChainBlock.AXIS, a); }
    static BlockState stairs(Block b, Direction facing, boolean top) {
        return b.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF, top ? net.minecraft.world.level.block.state.properties.Half.TOP : net.minecraft.world.level.block.state.properties.Half.BOTTOM);
    }

    // ---- delegates (y is offset by oy)
    void set(int x, int y, int z, BlockState s) { c.set(x, y + oy, z, s); }
    void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) { c.fill(x1, y1 + oy, z1, x2, y2 + oy, z2, s); }
    void clear(int x1, int y1, int z1, int x2, int y2, int z2) { c.fill(x1, y1 + oy, z1, x2, y2 + oy, z2, AIR); }
    void walls(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) { c.walls(x1, y1 + oy, z1, x2, y2 + oy, z2, s); }
    void pick(int x1, int y1, int z1, int x2, int y2, int z2, BlockState... o) { c.fillPick(x1, y1 + oy, z1, x2, y2 + oy, z2, o); }
    void shape(int x1, int y1, int z1, int x2, int y2, int z2, Canvas.Fn f) { c.shape(x1, y1 + oy, z1, x2, y2 + oy, z2, (x, y, z) -> f.at(x, y - oy, z)); }
    void cyl(int cx, int cz, double r, int y1, int y2, BlockState s) { c.cyl(cx, cz, r, y1 + oy, y2 + oy, s); }
    void sphere(int cx, int cy, int cz, double r, BlockState s) { c.sphere(cx, cy + oy, cz, r, s, false); }
    void stair(int x, int y, int z, Block b, Direction f, boolean top) { c.stair(x, y + oy, z, b, f, top); }
    void door(int x, int y, int z, Block b, Direction f) { c.door(x, y + oy, z, b, f); }
    void ladder(int x, int y1, int y2, int z, Direction f) { c.ladder(x, y1 + oy, y2 + oy, z, f); }
    void sign(int x, int y, int z, Direction f, String... lines) { c.sign(x, y + oy, z, f, Blocks.OAK_WALL_SIGN, lines); }
    BlockState get(int x, int y, int z) { return c.get(x, y + oy, z); }
    int hash(int x, int y, int z) { return c.hash(x, y, z); }
    BlockState pickAt(int x, int y, int z, BlockState... o) { return c.pick(x, y, z, o); }
    boolean in(int x, int y, int z) { return c.inClip(x, y + oy, z); }

    /** Weighted sandbag pile. */
    void sandbags(int x1, int z1, int x2, int z2, int h) {
        shape(x1, 1, z1, x2, h, z2, (x, y, z) -> ((x + z + y) & 1) == 0 ? SANDBAG_A : SANDBAG_B);
    }
    void bed(int x, int y, int z, Direction head, Block bed) {
        BlockState b = st(bed).setValue(BedBlock.FACING, head);
        set(x, y, z, b.setValue(BedBlock.PART, BedPart.HEAD));
        set(x - head.getStepX(), y, z - head.getStepZ(), b.setValue(BedBlock.PART, BedPart.FOOT));
    }
    void table(int x, int z) { set(x, 1, z, OAK_FENCE); set(x, 2, z, st(Blocks.SPRUCE_PRESSURE_PLATE)); }
    void chair(int x, int y, int z, Direction face) { stair(x, y, z, Blocks.SPRUCE_STAIRS, face.getOpposite(), false); }
    void chest(int x, int y, int z, Direction face) { set(x, y, z, st(Blocks.CHEST).setValue(ChestBlock.FACING, face)); }
    void carpet(int x1, int y, int z1, int x2, int z2, Block carpet) { fill(x1, y, z1, x2, y, z2, st(carpet)); }
    void reg(int x, int y, int z, String id, Direction f) { c.regBlock(x, y + oy, z, id, f); }
    void spot(String kind, String what, String name, int x, int y, int z, float yaw) {
        BlockPos p = c.pos(x, y + oy, z);
        if (c.inClip(x, y + oy, z)) spots.add(new Spot(kind, what, name, p, yaw));
    }
    /** Big lettering on a board (spawned as a text display with the site). facing = the way the text looks. */
    void label(int x, int y, int z, Direction facing, float scale, String text) { spot("label", text, scale + "", x, y, z, facing.toYRot()); }
    static float yawOf(Direction facing) { return facing.toYRot(); }   // entity faces this way

    /** Hanging string lights between two posts (axis X or Z); anchors are 'h' high fence posts. */
    void strung(int x1, int z1, int x2, int z2, int h) {
        boolean alongX = z1 == z2;
        int n = alongX ? Math.abs(x2 - x1) : Math.abs(z2 - z1);
        int sx = Integer.signum(x2 - x1), sz = Integer.signum(z2 - z1);
        set(x1, 1, z1, DARK_FENCE); fill(x1, 1, z1, x1, h, z1, DARK_FENCE); fill(x2, 1, z2, x2, h, z2, DARK_FENCE);
        for (int i = 1; i < n; i++) {
            int x = x1 + sx * i, z = z1 + sz * i;
            set(x, h, z, chain(alongX ? Direction.Axis.X : Direction.Axis.Z));
            if (!electric && i % 3 == 0) set(x, h - 1, z, lanternHang());
            if (electric && i % 6 == 3) set(x, h - 1, z, net.indcomplex.world.Lamps.flood(Direction.DOWN));
        }
        set(x1, h + 1, z1, topLamp()); set(x2, h + 1, z2, topLamp());
    }
    void lamp(int x, int z, int h) {
        if (electric) {
            Direction f = z >= 86 ? Direction.NORTH : Direction.SOUTH;
            net.indcomplex.world.Lamps.street((bp, st) -> set(bp.getX() - c.wx, bp.getY() - c.wy - oy, bp.getZ() - c.wz, st), c.pos(x, 1 + oy, z), f);
            return;
        }
        fill(x, 1, z, x, h, z, DARK_FENCE);
        set(x, h + 1, z, LANTERN);
    }
    void palm(int x, int z, int h) {
        BlockState lg = st(Blocks.JUNGLE_LOG), lf = st(Blocks.JUNGLE_LEAVES).setValue(LeavesBlock.PERSISTENT, true);
        int lean = (c.hash(x, 3, z) & 1) == 0 ? 1 : -1;
        for (int y = 1; y <= h; y++) set(x + (y > h / 2 ? lean : 0), y, z, lg);
        int tx = x + lean;
        for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            set(tx + d.getStepX(), h + 1, z + d.getStepZ(), lf); set(tx + 2 * d.getStepX(), h + 1, z + 2 * d.getStepZ(), lf); set(tx + 3 * d.getStepX(), h, z + 3 * d.getStepZ(), lf);
        }
        set(tx, h + 1, z, lf); set(tx, h + 2, z, lf);
    }
    void deadTree(int x, int z, int h) {
        BlockState lg = st(Blocks.STRIPPED_ACACIA_LOG);
        fill(x, 1, z, x, h, z, lg);
        set(x + 1, h, z, lg); set(x - 1, h - 1, z, lg); set(x, h - 1, z + 1, lg); set(x + 1, h + 1, z, lg);
    }
    /** Burnt-out car, long side along X (alongX) or Z. */
    void burntCar(int x, int z, boolean alongX, int salt) {
        BlockState body = pickAt(x, salt, z, BLACK_C, GRAY_C, BROWN_T, GRAY_C, RED_T);
        int lx = alongX ? 4 : 2, lz = alongX ? 2 : 4;
        fill(x, 1, z, x + lx - 1, 1, z + lz - 1, body);
        // cab: middle two cells, a hollow shell with burnt-out windows
        int cx1 = alongX ? x + 1 : x, cx2 = alongX ? x + 2 : x + 1, cz1 = alongX ? z : z + 1, cz2 = alongX ? z + 1 : z + 2;
        fill(cx1, 2, cz1, cx2, 2, cz2, COAL);
        set(cx1, 2, cz1, AIR);
        // wheels
        for (int i = 0; i < 2; i++) {
            if (alongX) { set(x + (i == 0 ? 0 : 3), 0, z - 1, BLACK_C); set(x + (i == 0 ? 0 : 3), 0, z + 2, BLACK_C); }
            else { set(x - 1, 0, z + (i == 0 ? 0 : 3), BLACK_C); set(x + 2, 0, z + (i == 0 ? 0 : 3), BLACK_C); }
        }
        // soot on the road
        fill(x - 1, 0, z - 1, x + lx, 0, z + lz, BLACKSTONE);
        fill(x, 0, z, x + lx - 1, 0, z + lz - 1, COAL);
    }
    void generator(int x, int z, Direction face) {
        fill(x, 1, z, x + 2, 1, z + 1, IRON);
        set(x, 2, z, BLAST); set(x + 1, 2, z, st(Blocks.IRON_BLOCK)); set(x + 2, 2, z, st(Blocks.PISTON));
        set(x + 1, 3, z, st(Blocks.IRON_BARS)); set(x + 1, 4, z, st(Blocks.IRON_BARS));
        set(x, 2, z + 1, BARREL); set(x + 2, 2, z + 1, BARREL);
        set(x + 1, 2, z + 1, st(Blocks.REDSTONE_LAMP).setValue(RedstoneLampBlock.LIT, true));
    }
    void crates(int x, int z, int n) {
        for (int i = 0; i < n; i++) set(x + (i % 2), 1 + (i / 4), z + ((i / 2) % 2), (i % 3 == 0) ? SPRUCE_PL : DARK_PL);
    }
    /** Water tank on legs, 3x3, top at y+4. */
    void tank(int x, int y, int z) {
        for (int dx : new int[]{0, 2}) for (int dz : new int[]{0, 2}) fill(x + dx, y, z + dz, x + dx, y + 1, z + dz, DARK_FENCE);
        fill(x, y + 2, z, x + 2, y + 2, z + 2, DARK_PL);
        fill(x, y + 3, z, x + 2, y + 4, z + 2, LGRAY_C);
        fill(x + 1, y + 5, z + 1, x + 1, y + 5, z + 1, IRON_BARS);
        set(x, y + 3, z + 1, st(Blocks.OXIDIZED_COPPER)); set(x + 2, y + 4, z + 1, st(Blocks.WEATHERED_COPPER));
    }
    void washingLine(int x, int y, int z, int len, boolean alongX) {
        int dx = alongX ? 1 : 0, dz = alongX ? 0 : 1;
        fill(x, y, z, x, y + 2, z, DARK_FENCE); fill(x + dx * (len - 1), y, z + dz * (len - 1), x + dx * (len - 1), y + 2, z + dz * (len - 1), DARK_FENCE);
        for (int i = 1; i < len - 1; i++) {
            set(x + dx * i, y + 2, z + dz * i, chain(alongX ? Direction.Axis.X : Direction.Axis.Z));
            if (i % 2 == 1) for (int h = 0; h <= 1; h++) set(x + dx * i, y + h, z + dz * i, WOOLS[hash(x + dx * i, 9, z + dz * i) % WOOLS.length]);
        }
    }
}
