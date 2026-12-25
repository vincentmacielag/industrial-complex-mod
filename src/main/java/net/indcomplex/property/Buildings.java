/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import static net.minecraft.world.level.block.Blocks.*;

/** Procedural building shells for every tier. Local coords: x across the front, z depth (front wall z=0), y=0 floor row. */
public final class Buildings {
    private Buildings() {}
    private static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    private static final BlockState AIR_ = AIR.defaultBlockState();

    // ---------- state helpers ----------
    static <T extends Comparable<T>> BlockState with(BlockState s, net.minecraft.world.level.block.state.properties.Property<T> p, T v) { return s.hasProperty(p) ? s.setValue(p, v) : s; }
    static BlockState st(Block b) { return b.defaultBlockState(); }
    static BlockState stairs(Block b, Direction f, boolean top) {
        return with(with(b.defaultBlockState(), BlockStateProperties.HORIZONTAL_FACING, f), BlockStateProperties.HALF, top ? Half.TOP : Half.BOTTOM);
    }
    static BlockState slab(Block b, boolean top) { return with(b.defaultBlockState(), BlockStateProperties.SLAB_TYPE, top ? SlabType.TOP : SlabType.BOTTOM); }
    static BlockState lantern(boolean hanging) { return with(LANTERN.defaultBlockState(), BlockStateProperties.HANGING, hanging); }
    static BlockState face(Block b, Direction f) { return with(b.defaultBlockState(), BlockStateProperties.HORIZONTAL_FACING, f); }
    static BlockState trap(Block b, Direction f, boolean open, boolean top) {
        BlockState s = with(b.defaultBlockState(), BlockStateProperties.HORIZONTAL_FACING, f);
        s = with(s, BlockStateProperties.OPEN, open);
        return with(s, BlockStateProperties.HALF, top ? Half.TOP : Half.BOTTOM);
    }
    static void door(Blueprint bp, int x, int y, int z, Block b, Direction f, boolean hingeRight) {
        if (b == IRON_DOOR) b = DARK_OAK_DOOR;
        BlockState lo = with(with(b.defaultBlockState(), BlockStateProperties.HORIZONTAL_FACING, f), BlockStateProperties.DOOR_HINGE, hingeRight ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT);
        bp.set(x, y, z, with(lo, BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
        bp.set(x, y + 1, z, with(lo, BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
    }
    static BlockState chain() { return CHAIN.defaultBlockState(); }
    static BlockState ladder(Direction f) { return face(LADDER, f); }

    static void sign(Blueprint bp, int x, int y, int z, Direction out, int kind) {
        bp.set(x, y, z, with(DARK_OAK_WALL_SIGN.defaultBlockState(), BlockStateProperties.HORIZONTAL_FACING, out));
        bp.sign(x, y, z, out, kind);
    }

    /** The name board of a park building: front cells (x0,y0) to (x1,y1) at z, nothing placed; the text is a {@link NameBoard}. */
    static void board(Blueprint bp, int x0, int y0, int x1, int y1, int z, Direction out) {
        bp.sign(x0, y0, z, out, 0);
        bp.sign(x1, y1, z, out, 0);
    }

    /** Sea lanterns flush in the ceiling layer (only where a roof block exists). */
    static void ceilingLights(Blueprint bp, int x0, int z0, int x1, int z1, int y, int step) {
        for (int z = z0; z <= z1; z += step)
            for (int x = x0; x <= x1; x += step) {
                BlockState s = bp.get(x, y, z);
                if (s != null && !s.isAir()) bp.set(x, y, z, SEA_LANTERN);
            }
    }

    // ---------- shared pieces ----------
    /** Rectangular hall: floor, walls with pilasters and a window band, flat roof with parapet. */
    static void hall(Blueprint bp, int x0, int z0, int x1, int z1, int wh, Block floor, Block base, Block wall, Block pil, Block roof, Block parapet,
                     int pilEvery, int winY0, int winY1, Block glass) {
        bp.fill(x0, 0, z0, x1, 0, z1, floor);
        bp.ring(x0, z0, x1, z1, 1, wh, wall);
        bp.ring(x0, z0, x1, z1, 1, 1, base);
        for (int x = x0; x <= x1; x++) for (int z : new int[]{z0, z1}) if (isPil(x, x0, x1, pilEvery)) bp.fill(x, 1, z, x, wh, z, pil);
        for (int z = z0; z <= z1; z++) for (int x : new int[]{x0, x1}) if (isPil(z, z0, z1, pilEvery)) bp.fill(x, 1, z, x, wh, z, pil);
        for (int x = x0 + 1; x < x1; x++) for (int z : new int[]{z0, z1}) if (!isPil(x, x0, x1, pilEvery)) for (int y = winY0; y <= winY1; y++) bp.set(x, y, z, glass);
        for (int z = z0 + 1; z < z1; z++) for (int x : new int[]{x0, x1}) if (!isPil(z, z0, z1, pilEvery)) for (int y = winY0; y <= winY1; y++) bp.set(x, y, z, glass);
        bp.fill(x0, wh + 1, z0, x1, wh + 1, z1, roof);
        bp.ring(x0 - 1, z0 - 1, x1 + 1, z1 + 1, wh + 1, wh + 1, parapet);
        bp.ring(x0, z0, x1, z1, wh + 2, wh + 2, slab(STONE_BRICK_SLAB, false));
    }
    private static boolean isPil(int c, int lo, int hi, int every) { return c == lo || c == hi || (c - lo) % every == 0; }

    static void box(Blueprint bp, int x0, int z0, int x1, int z1, Block b) { bp.ring(x0, z0, x1, z1, 0, 0, b); }

    /** Overhead crane: two runway beams along z, a yellow bridge across x, trolley, chains and a hook. */
    static void crane(Blueprint bp, int xa, int xb, int za, int zb, int y, int bridgeZ) {
        for (int z = za; z <= zb; z++) { bp.set(xa, y, z, IRON_BLOCK); bp.set(xb, y, z, IRON_BLOCK); }
        for (int x = xa + 1; x < xb; x++) { bp.set(x, y, bridgeZ, YELLOW_CONCRETE); bp.set(x, y, bridgeZ - 1, YELLOW_CONCRETE); bp.set(x, y - 1, bridgeZ, slab(SMOOTH_STONE_SLAB, true)); }
        bp.fill(xa, y - 1, bridgeZ - 1, xa, y - 1, bridgeZ, GRAY_CONCRETE);
        bp.fill(xb, y - 1, bridgeZ - 1, xb, y - 1, bridgeZ, GRAY_CONCRETE);
        int tx = (xa + xb) / 2 + 2;
        bp.fill(tx - 1, y - 1, bridgeZ - 1, tx + 1, y - 1, bridgeZ, GRAY_CONCRETE);
        bp.set(tx, y - 2, bridgeZ, IRON_BLOCK);
        for (int i = 3; i <= 5; i++) bp.set(tx, y - i, bridgeZ, chain());
        bp.set(tx, y - 6, bridgeZ, HOPPER);
    }

    /** Mezzanine office on a raised deck with glass walls and a stair climbing north (towards -z) onto the deck's front edge z1. */
    static void mezzanine(Blueprint bp, int x0, int z0, int x1, int z1, int stairX) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) bp.set(x, 5, z, SMOOTH_STONE);
        for (int[] c : new int[][]{{x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}, {(x0 + x1) / 2, z1}}) bp.fill(c[0], 1, c[1], c[0], 4, c[1], STONE_BRICK_WALL);
        bp.ring(x0, z0, x1, z1, 6, 6, OAK_PLANKS);
        bp.ring(x0, z0, x1, z1, 7, 8, GLASS_PANE);
        bp.fill(x0 + 1, 6, z0 + 1, x1 - 1, 8, z1 - 1, AIR_);
        bp.fill(x0, 9, z0, x1, 9, z1, OAK_PLANKS);
        bp.fill(x0 + 1, 5, z0 + 1, x1 - 1, 5, z1 - 1, SPRUCE_PLANKS);
        for (int y = 6; y <= 8; y++) bp.set(stairX, y, z1, AIR_);
        for (int i = 0; i < 5; i++) bp.set(stairX, 1 + i, z1 + 5 - i, stairs(STONE_BRICK_STAIRS, N, false));
        int cx = (x0 + x1) / 2;
        for (int x = cx - 1; x <= cx + 1; x++) bp.set(x, 6, z0 + 2, slab(SPRUCE_SLAB, false));
        bp.set(cx, 6, z0 + 3, stairs(OAK_STAIRS, N, false));
        for (int x = x0 + 1; x <= x1 - 1; x += 2) bp.set(x, 6, z0 + 1, BOOKSHELF);
        bp.set(cx, 8, (z0 + z1) / 2, lantern(true));
        bp.set(cx, 9, (z0 + z1) / 2, SEA_LANTERN);
    }

    static void acUnit(Blueprint bp, int x, int y, int z) {
        bp.fill(x, y, z, x + 2, y + 1, z + 2, LIGHT_GRAY_CONCRETE);
        bp.fill(x, y + 2, z, x + 2, y + 2, z + 2, IRON_BLOCK);
        bp.set(x + 1, y + 2, z + 1, trap(IRON_TRAPDOOR, N, false, false));
        bp.set(x + 1, y + 1, z, IRON_BARS);
    }

    static void lightPost(Blueprint bp, int x, int y, int z) { bp.set(x, y, z, chain()); bp.set(x, y - 1, z, lantern(true)); }

    // ---------- tier builders ----------
    public static Blueprint build(Tier t, BlockPos origin, Direction front) {
        Blueprint bp = new Blueprint(t.w, t.d, t.wh + 13, Tier.MARGIN, origin, front);
        switch (t) {
            case GARAGE -> ParkBuildings.garage(bp);
            case SHOP -> ParkBuildings.shop(bp);
            case WORKSHOP -> workshop(bp);
            case FACTORY -> ParkBuildings.factory(bp);
            case COMPLEX -> ParkBuildings.complex(bp);
        }
        bp.fixDoors();
        return bp;
    }

    /** One storage unit on the floor: part 0 at x,z, the other columns run to the right of someone facing it. */
    static void store(Blueprint bp, net.indcomplex.storage.StorageBlock b, int x, int z, Direction facing) {
        Direction across = facing.getCounterClockWise();
        for (int part = 0; part < b.cells(); part++) {
            int col = part % b.width();
            bp.set(x + across.getStepX() * col, 1 + part / b.width(), z + across.getStepZ() * col, b.cellState(facing, part));
        }
    }

    /** 28x24 workshop: concrete high bay, open sectional bay door, overhead crane, safety lines. */
    private static boolean open(Blueprint bp, int x, int y, int z) { BlockState s = bp.get(x, y, z); return s == null || s.isAir() || s.is(LIGHT); }
    static void workshop(Blueprint bp) {
        int w = 28, d = 24, wh = 9;
        hall(bp, 0, 0, w - 1, d - 1, wh, SMOOTH_STONE, GRAY_CONCRETE, BRICKS, GRAY_CONCRETE, SMOOTH_STONE, STONE_BRICKS, 7, wh - 1, wh, GLASS_PANE);
        bp.ring(0, 0, w - 1, d - 1, wh + 2, wh + 2, STONE_BRICKS);   // low parapet all round, so the gable does not stand alone
        bp.fill(9, 0, -3, 18, 0, -1, GRAY_CONCRETE);
        bp.ring(2, 2, w - 3, d - 3, 0, 0, YELLOW_CONCRETE);
        box(bp, 4, 5, 9, 10, WHITE_CONCRETE); box(bp, 18, 5, 23, 10, WHITE_CONCRETE); box(bp, 4, 13, 9, 18, WHITE_CONCRETE); box(bp, 18, 13, 23, 18, WHITE_CONCRETE);
        // bay door: framed 8x5 sectional garage door with a button on both sides, window strip above
        bp.fill(10, 1, 0, 17, 8, 0, AIR_);
        bp.fill(9, 1, 0, 9, 8, 0, GRAY_CONCRETE); bp.fill(18, 1, 0, 18, 8, 0, GRAY_CONCRETE);
        net.indcomplex.doors.GarageDoors.place(bp::set, 10, 1, 0, 8, 5, Direction.NORTH, "steel");
        for (int x = 10; x <= 17; x++) {
            bp.set(x, 6, 0, GRAY_CONCRETE); bp.set(x, 7, 0, (x & 1) == 0 ? LIGHT_BLUE_STAINED_GLASS : LIGHT_GRAY_STAINED_GLASS); bp.set(x, 8, 0, DARK_OAK_PLANKS);
        }
        // front: brick base, two storeys of framed windows in both side panels (sill and hood stand out), lamps by the bay door
        for (int x = 1; x < w - 1; x++) if (x < 9 || x > 18) bp.set(x, 1, 0, BRICKS);
        for (int x : new int[]{1, 5, 19, 22, 25}) {
            for (int y : new int[]{2, 5}) bp.fill(x, y, 0, x + 1, y + 1, 0, GLASS_PANE);
            for (int k = x; k <= x + 1; k++) { bp.set(k, 1, -1, slab(SMOOTH_STONE_SLAB, true)); bp.set(k, 4, -1, slab(STONE_BRICK_SLAB, false)); bp.set(k, 7, -1, slab(STONE_BRICK_SLAB, false)); }
        }
        door(bp, 3, 1, 0, DARK_OAK_DOOR, S, false);
        bp.set(3, 1, -1, AIR_); bp.set(9, 4, -1, net.indcomplex.world.Lamps.wall(N)); bp.set(18, 4, -1, net.indcomplex.world.Lamps.wall(N));
        // the big name board over the bay door
        bp.fill(10, 6, 0, 17, 8, 0, DARK_OAK_PLANKS);
        board(bp, 10, 7, 17, 8, -1, N);
        // stepped brick gable over the door part, raised corner piers, two roof units behind the parapet
        bp.fill(8, wh + 2, 0, 19, wh + 2, 0, BRICKS); bp.fill(10, wh + 3, 0, 17, wh + 3, 0, BRICKS); bp.fill(12, wh + 4, 0, 15, wh + 4, 0, BRICKS);
        for (int[] g : new int[][]{{8, 9, 3}, {18, 19, 3}, {10, 11, 4}, {16, 17, 4}, {12, 15, 5}}) bp.fill(g[0], wh + g[2], 0, g[1], wh + g[2], 0, slab(STONE_BRICK_SLAB, false));
        for (int x : new int[]{0, w - 1}) { bp.fill(x, wh + 2, 0, x, wh + 3, 0, GRAY_CONCRETE); bp.set(x, wh + 4, 0, slab(STONE_BRICK_SLAB, false)); }
        for (int z : new int[]{3, 8, 16, 20}) for (int x : new int[]{0, w - 1}) bp.fill(x, 2, z, x, 4, z + 1, GLASS_PANE);
        for (int x = 3; x < w - 3; x += 5) bp.fill(x, 2, d - 1, x + 1, 4, d - 1, GLASS_PANE);
        crane(bp, 2, w - 3, 3, d - 4, wh - 1, 11);
        // glazed office in the front corner beside the bay door: desk, files, a lamp
        bp.fill(21, 0, 1, w - 2, 0, 4, SPRUCE_PLANKS);
        for (int z = 1; z <= 4; z++) { bp.set(21, 1, z, GRAY_CONCRETE); bp.set(21, 2, z, GLASS_PANE); bp.set(21, 3, z, GLASS_PANE); }
        for (int x = 21; x <= w - 2; x++) { bp.set(x, 1, 4, GRAY_CONCRETE); bp.set(x, 2, 4, GLASS_PANE); bp.set(x, 3, 4, GLASS_PANE); bp.set(x, 4, 4, slab(SMOOTH_STONE_SLAB, false)); }
        for (int z = 1; z < 4; z++) bp.set(21, 4, z, slab(SMOOTH_STONE_SLAB, false));
        door(bp, 22, 1, 4, DARK_OAK_DOOR, S, false);
        for (int x = 24; x <= 25; x++) bp.set(x, 1, 2, slab(SPRUCE_SLAB, true));
        bp.set(24, 1, 1, face(SPRUCE_STAIRS, N));
        bp.set(25, 2, 2, lantern(false));
        bp.fill(w - 2, 1, 2, w - 2, 2, 3, BOOKSHELF);
        bp.set(23, 3, 1, lantern(false)); bp.set(23, 2, 1, DARK_OAK_FENCE); bp.set(23, 1, 1, DARK_OAK_FENCE);

        // benches + stock: the mod's storage blocks, empty, for the buyer to fill
        for (int x = 2; x <= 6; x += 2) store(bp, net.indcomplex.storage.Storage.WORKBENCH.get(), x, d - 2, Direction.NORTH);
        store(bp, net.indcomplex.storage.Storage.PALLET_RACK.get(), 20, d - 2, Direction.NORTH);
        for (int x = 12; x <= 15; x++) { bp.set(x, 1, d - 2, GRAY_CONCRETE); bp.set(x, 2, d - 2, IRON_BARS); }
        for (int z : new int[]{6, 15}) store(bp, net.indcomplex.storage.Storage.STEEL_SHELVING.get(), w - 2, z, Direction.WEST);
        for (int z = 18; z <= 19; z++) store(bp, net.indcomplex.storage.Storage.TOOL_CABINET.get(), w - 2, z, Direction.WEST);
        // high bays under the roof and lamps along both side walls: bright at noon too
        for (int x = 4; x < w - 2; x += 5) for (int z = 4; z < d - 2; z += 5) bp.set(x, wh, z, net.indcomplex.world.Lamps.highbay());
        for (int z : new int[]{6, 12, 18}) { bp.set(1, 6, z, net.indcomplex.world.Lamps.wall(E)); bp.set(w - 2, 6, z, net.indcomplex.world.Lamps.wall(W)); }
        // under the roof: pale girders and rows of lit ceiling panels (as in the complex), above the crane and the door
        for (int z : new int[]{7, 12, 17}) for (int x = 1; x <= w - 2; x++) if (open(bp, x, wh, z)) bp.set(x, wh, z, Kit.mod("steel_beam", IRON_BLOCK, "axis=x"));
        for (int z : new int[]{2, 5, 10, 15, 20}) for (int x : new int[]{6, 7, 11, 12, 16, 17, 21, 22}) if (open(bp, x, wh, z)) bp.set(x, wh, z, net.indcomplex.world.Lamps.ceiling());
        // one marked work bay in the middle, far enough back that the drive-in stays clear
        bp.ring(11, 13, 16, 19, 0, 0, YELLOW_CONCRETE);
        for (int x = 12; x <= 13; x++) store(bp, net.indcomplex.storage.Storage.WORKBENCH.get(), x, 18, Direction.NORTH);
        store(bp, net.indcomplex.storage.Storage.TOOL_CABINET.get(), 15, 18, Direction.NORTH);
        ceilingLights(bp, 3, 3, w - 3, d - 3, wh + 1, 6);
        acUnit(bp, 4, wh + 2, 2); acUnit(bp, 21, wh + 2, 2);
        door(bp, w - 1, 1, 12, DARK_OAK_DOOR, W, false);
    }

    // ---------- park furniture ----------
    public static Blueprint office(BlockPos originMin, Block deskBlock) { return ParkBuildings.office(originMin, deskBlock); }
    public static Blueprint gate(BlockPos originMin) { return ParkBuildings.gate(originMin); }
}
