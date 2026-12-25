/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import java.util.function.Consumer;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

import java.util.ArrayList;
import java.util.List;

final class NorthDistrict {
    private NorthDistrict() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    static final int WD = 207, D = 159;
    /** Box relative to the town centre. */
    static final int REL_X0 = -150, REL_Z0 = -210;
    static final int[] ST = {17, 58, 99};            // north edge (z) of the three cross streets, each 7 wide
    static final int BX = 99, AX = 197;               // west avenue and east avenue, each 7 wide
    static final int[] WX = {4, 24, 44, 64, 82}, EX = {108, 128, 148, 168};
    static final int GOLD = 0xFFD75E;
    /** Shop lots handed to the registry after the canvas is done: {kind, name, BlockPos}. */
    static final List<Object[]> pending = new ArrayList<>();

    static void build(Canvas c) {
        pending.clear();
        c.pendants = true;
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.GRASS);
        // ------------------------------------------------ streets: pavement strips first, roads over them, dashes last
        for (int s : ST) c.fill(0, 0, s - 1, WD - 1, 0, s + 7, B.AND_P);
        for (int x : new int[]{BX, AX}) c.fill(x - 1, 0, 0, x + 7, 0, D - 1, B.AND_P);
        for (int s : ST) c.fill(0, 0, s, AX + 6, 0, s + 6, B.CG);
        for (int x : new int[]{BX, AX}) c.fill(x, 0, 0, x + 6, 0, D - 1, B.CG);
        for (int s : ST) for (int x = 1; x < AX; x += 4) if (!(x >= BX - 1 && x <= BX + 7)) c.fill(x, 0, s + 3, x + 1, 0, s + 3, B.CY);
        for (int x : new int[]{BX, AX}) for (int z = 1; z < D; z += 4) { boolean cross = false; for (int s : ST) if (z >= s - 1 && z <= s + 7) cross = true; if (!cross) c.fill(x + 3, 0, z, x + 3, 0, z + 1, B.CY); }
        for (int s : ST) for (int x : new int[]{BX, AX}) for (int k = 0; k < 7; k += 2) { c.fill(x - 2, 0, s + k, x - 2, 0, s + k, B.CW); }   // crossing stripes
        // lamps on the pavements
        for (int s : ST) for (int x = 12, k = 0; x < AX - 8; x += 7, k++) { if (x > BX - 6 && x < BX + 12) continue; Kit.lamp(c, x, (k & 1) == 0 ? s - 1 : s + 7, 5); }
        for (int z = 10; z < D - 6; z += 16) { boolean cross = false; for (int s : ST) if (z >= s - 3 && z <= s + 9) cross = true; if (cross) continue;
            for (int x : new int[]{BX - 1, BX + 7, AX - 1, AX + 7}) Kit.lamp(c, x, z, 5); }
        // ------------------------------------------------ lots (17 x 17, building 15 wide, front yard on the south edge)
        for (int s2 : new int[]{0, 24, 41, 65, 82, 106}) {                 // paved gaps between the lots, with a bin and a tree at the back
            for (int x : concat(WX, EX)) { gap(c, x + 17, s2, x); }
        }
        c.fill(0, 0, 40, BX - 2, 0, 42, B.AND_P); c.fill(BX + 8, 0, 40, AX - 2, 0, 42, B.AND_P);       // alley between the rows
        c.fill(0, 0, 81, BX - 2, 0, 83, B.AND_P); c.fill(BX + 8, 0, 81, AX - 2, 0, 83, B.AND_P);
        // row 0 (north of street 1)
        for (int i = 0; i < 4; i++) apartments(c, WX[i], 0, APT[i], i);
        apartments(c, WX[4], 0, "WILLOW COURT", 4); apartments(c, EX[0], 0, "NORTH COURT", 5); apartments(c, EX[1], 0, "MILL HOUSE", 6); apartments(c, EX[3], 0, "KEYSTONE FLATS", 7);
        garden(c, EX[2], 0, 2);
        // row 24 (south of street 1, fronts on the alley)
        apartments(c, WX[0], 24, "ELM COURT", 8); store(c, WX[1], 24, 0, "Pocket Cafe", 1, true); apartments(c, WX[2], 24, "BRIDGE HOUSE", 9);
        store(c, WX[3], 24, 3, "Radio & Repair", 0, true); apartments(c, WX[4], 24, "STATION FLATS", 10);
        apartments(c, EX[0], 24, "LINDEN COURT", 11); store(c, EX[1], 24, 2, "Barber & Tailor", 2, true); apartments(c, EX[2], 24, "GATE HOUSE", 12); apartments(c, EX[3], 24, "HARBOUR FLATS", 13);
        // row 41 (north of street 2)
        clinic(c, WX[0], 41); workshop(c, WX[1], 41, "NORTHSIDE GARAGE", 0); office(c, WX[2], 41, "MERIDIAN OFFICES"); workshop(c, WX[3], 41, "FORGE & TOOL", 1);
        apartments(c, WX[4], 41, "CEDAR HOUSE", 14);
        apartments(c, EX[0], 41, "BAYVIEW FLATS", 15); office(c, EX[1], 41, "CIVIC OFFICES"); busStop(c, EX[2] + 2, 41 + 13); garden(c, EX[2], 41, 3); apartments(c, EX[3], 41, "ORCHARD FLATS", 16);
        // row 65 (courtyards between the streets)
        playground(c, WX[0], 65); carPark(c, WX[1], 65, 0); carPark(c, WX[2], 65, 1); garden(c, WX[3], 65, 4); court(c, WX[4], 65);
        garden(c, EX[0], 65, 5); parkingDeck(c, EX[1], 65); garden(c, EX[2], 65, 6); playground(c, EX[3], 65);
        // row 82 (north of street 3): the shops
        diner(c, WX[0], 82); square(c, WX[1], 82); store(c, WX[2], 82, 0, "Corner Market", 0, false); store(c, WX[3], 82, 0, "Golden Crust Bakery", 1, false);
        store(c, WX[4], 82, 0, "Northgate Pharmacy", 2, false);
        store(c, EX[0], 82, 0, "Hartwell Arms", 3, false); store(c, EX[1], 82, 0, "Brightstone Jewelers", 4, false);
        apartments(c, EX[2], 82, "ANCHOR HOUSE", 17); apartments(c, EX[3], 82, "HARBOUR VIEW", 18);
        shopKinds();
        // row 106 (faces the park and the market)
        store(c, WX[0], 106, 1, "Public Library", 2, false); apartments(c, WX[1], 106, "HOTEL NORTHGATE", 19);
        store(c, WX[2], 106, 3, "Ironworks Gym", 3, false); apartments(c, WX[3], 106, "TOWER COURT", 20);
        store(c, WX[4], 106, 3, "Suds Laundromat", 1, false);
        store(c, EX[0], 106, 2, "Post Office", 0, false); store(c, EX[1], 106, 2, "Town Hall Annex", 3, false);
        store(c, EX[2], 106, 0, "Hardware & Tools", 0, false); apartments(c, EX[3], 106, "PARK TOWER", 21);
        // south band: park (west), market square (east)
        park(c, 4, 126, 94, 155);
        market(c, 108, 126, 194, 155);
        // outer edge and the strips beside the avenues
        for (int z = 6; z < 120; z += 7) { Kit.tree(c, 1, z, 5 + z % 3); Kit.tree(c, WD - 2, z, 5 + z % 3); }
        for (int z = 4; z < 124; z += 5) { hedge(c, 187, z, 187, z + 3); hedge(c, 0, z, 0, z + 3); }
        c.fill(185, 0, 0, 195, 0, 125, B.GRASS);
        for (int z = 5; z < 120; z += 12) { c.fill(190, 0, z, 190, 0, z + 5, B.PATH); parkBench(c, 189, z + 2); }
        // parked cars along the kerbs
        for (int x = 14; x < 92; x += 22) { car(c, x, ST[0] + 5, true, x / 11); car(c, x + 11, ST[1] + 1, true, x / 11 + 3); }
        for (int x = 112; x < 190; x += 26) { car(c, x, ST[0] + 1, true, x / 13 + 1); car(c, x + 13, ST[1] + 5, true, x / 13); }
        // wayfinding at the avenue
        sign(c, BX + 8, ST[2] - 1, "\u2191 NORTH DISTRICT", "SHOPS   DINER", "CLINIC   OFFICES");
    }

    static int[] concat(int[] a, int[] b) { int[] r = new int[a.length + b.length]; System.arraycopy(a, 0, r, 0, a.length); System.arraycopy(b, 0, r, a.length, b.length); return r; }
    static final String[] APT = {"RIVERSIDE FLATS", "OAK COURT", "MAPLE HOUSE", "ASH COURT"};
    /** Marker so that the registry shop kinds can still be placed on their lots when the kind exists. */
    static void shopKinds() { }

    static void gap(Canvas c, int x, int lz, int lotX) {
        c.fill(x, 0, lz, x + 2, 0, lz + 16, B.AND_P);
        c.set(x + 2, 1, lz + 3, Blocks.CAULDRON.defaultBlockState());
        if (((x / 7 + lz) & 1) == 0) Kit.tree(c, x + 1, lz + 11, 4);
    }
    static void hedge(Canvas c, int x1, int z1, int x2, int z2) {
        c.fill(x1, 1, z1, x2, 1, z2, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
    }
    /** Real parked car (vehicles.ParkedCars) instead of blocks; x,z = min corner of a 2x4 footprint (alongX: 4x2). */
    static void car(Canvas c, int x, int z, boolean alongX, int color) { car(c, x, 0, z, alongX, color); }
    static void car(Canvas c, int x, int y, int z, boolean alongX, int color) {
        if (c.rot != net.minecraft.world.level.block.Rotation.NONE || !(c.lv instanceof net.minecraft.server.level.ServerLevel sl)) return;
        int dx = alongX ? 3 : 1, dz = alongX ? 1 : 3;
        BlockPos a = c.pos(x, y + 1, z), b = c.pos(x + dx, y + 1, z + dz);
        if (!c.clip.isInside(a.getX(), a.getY(), a.getZ())) return;
        String[] kinds = {"sedan", "hatchback", "pickup", "van", "sedan", "sports"};
        float yaw = alongX ? (color % 2 == 0 ? 90f : -90f) : (color % 2 == 0 ? 0f : 180f);
        net.indcomplex.vehicles.ParkedCars.spot(sl, (a.getX() + b.getX()) / 2.0 + 0.5, a.getY(), (a.getZ() + b.getZ()) / 2.0 + 0.5, yaw, kinds[Math.floorMod(color, kinds.length)]);
    }
    static void garden(Canvas c, int lx, int lz, int salt) {
        c.fill(lx, 0, lz, lx + 16, 0, lz + 16, B.GRASS);
        Kit.flowers(c, lx + 1, lz + 1, lx + 15, lz + 15);
        c.fill(lx + 8, 0, lz, lx + 8, 0, lz + 16, B.PATH); c.fill(lx, 0, lz + 8, lx + 16, 0, lz + 8, B.PATH);
        c.cyl(lx + 8, lz + 8, 2.5, 0, 0, B.STONE_BR); c.cyl(lx + 8, lz + 8, 1.5, 0, 0, B.WATER);
        Kit.tree(c, lx + 3, lz + 3, 5); Kit.tree(c, lx + 13, lz + 13, 6); if (salt % 2 == 0) Kit.tree(c, lx + 13, lz + 3, 5);
        parkBench(c, lx + 5, lz + 10); parkBench(c, lx + 11, lz + 6);
        hedge(c, lx, lz, lx + 16, lz); hedge(c, lx, lz + 16, lx + 6, lz + 16); hedge(c, lx + 10, lz + 16, lx + 16, lz + 16);
        c.fill(lx + 7, 1, lz + 16, lx + 9, 1, lz + 16, B.AIR);
        Kit.lamp(c, lx + 7, lz + 4, 5); Kit.lamp(c, lx + 9, lz + 12, 5);
    }
    static void playground(Canvas c, int lx, int lz) {
        c.fill(lx, 0, lz, lx + 16, 0, lz + 16, B.GRASS); c.fill(lx, 0, lz + 14, lx + 16, 0, lz + 16, B.AND_P);
        c.fill(lx + 2, 0, lz + 2, lx + 14, 0, lz + 11, Blocks.SAND.defaultBlockState());
        c.walls(lx + 1, 1, lz + 1, lx + 15, 1, lz + 12, Blocks.SPRUCE_SLAB.defaultBlockState());
        for (int x : new int[]{lx + 4, lx + 8}) { c.fill(x, 1, lz + 4, x, 4, lz + 4, B.DARK_FENCE); c.fill(x + 2, 1, lz + 4, x + 2, 4, lz + 4, B.DARK_FENCE); c.fill(x, 4, lz + 4, x + 2, 4, lz + 4, Blocks.SPRUCE_SLAB.defaultBlockState()); c.set(x + 1, 3, lz + 4, B.DARK_FENCE); }
        c.fill(lx + 12, 1, lz + 3, lx + 12, 3, lz + 3, B.CY); c.stair(lx + 12, 3, lz + 4, Blocks.SPRUCE_STAIRS, S, false); c.stair(lx + 12, 2, lz + 5, Blocks.SPRUCE_STAIRS, S, false); c.stair(lx + 12, 1, lz + 6, Blocks.SPRUCE_STAIRS, S, false);
        c.slab(lx + 5, 1, lz + 9, Blocks.SPRUCE_SLAB, false); c.slab(lx + 6, 1, lz + 9, Blocks.SPRUCE_SLAB, false); c.set(lx + 5, 2, lz + 9, B.DARK_FENCE);
        Kit.tree(c, lx + 2, lz + 14, 5); Kit.tree(c, lx + 14, lz + 14, 5);
        parkBench(c, lx + 8, lz + 13); Kit.lamp(c, lx + 1, lz + 14, 5); Kit.lamp(c, lx + 15, lz + 14, 5);
        c.standingSign(lx + 8, 1, lz + 15, 0, Blocks.OAK_SIGN, "PLAYGROUND", "Children only,", "adults welcome", "");
    }
    static void court(Canvas c, int lx, int lz) {
        c.fill(lx, 0, lz, lx + 16, 0, lz + 16, B.AND_P);
        c.fill(lx + 2, 0, lz + 2, lx + 14, 0, lz + 13, B.CGN);
        c.fill(lx + 2, 0, lz + 2, lx + 14, 0, lz + 2, B.CW); c.fill(lx + 2, 0, lz + 13, lx + 14, 0, lz + 13, B.CW);
        c.fill(lx + 2, 0, lz + 2, lx + 2, 0, lz + 13, B.CW); c.fill(lx + 14, 0, lz + 2, lx + 14, 0, lz + 13, B.CW); c.fill(lx + 8, 0, lz + 2, lx + 8, 0, lz + 13, B.CW);
        for (int z : new int[]{lz + 3, lz + 12}) { c.fill(lx + 8, 1, z, lx + 8, 3, z, B.DARK_FENCE); c.fill(lx + 7, 4, z, lx + 9, 4, z, B.CW); }
        c.walls(lx + 1, 1, lz + 1, lx + 15, 2, lz + 14, B.IRON_BARS); c.clear(lx + 7, 1, lz + 14, lx + 9, 2, lz + 14);
        c.set(lx + 1, 3, lz + 1, B.AIR); Kit.lamp(c, lx + 1, lz + 15, 6); Kit.lamp(c, lx + 15, lz + 15, 6);
        c.standingSign(lx + 10, 1, lz + 15, 0, Blocks.OAK_SIGN, "BASKETBALL", "Free to use", "", "");
    }
    static void carPark(Canvas c, int lx, int lz, int salt) {
        c.fill(lx, 0, lz, lx + 16, 0, lz + 16, B.CG);
        for (int x = lx + 1; x <= lx + 15; x += 3) { c.fill(x, 0, lz + 1, x, 0, lz + 5, B.CW); c.fill(x, 0, lz + 10, x, 0, lz + 14, B.CW); }
        for (int x = lx + 2; x <= lx + 14; x += 3) { if (c.hash(x, lz, salt) % 3 != 0) car(c, x - 1, lz + 2, false, x + salt); if (c.hash(x, lz, salt + 5) % 3 != 0) car(c, x - 1, lz + 10, false, x + 2 + salt); }
        c.fill(lx, 0, lz + 16, lx + 16, 0, lz + 16, B.AND_P);
        Kit.lamp(c, lx + 1, lz + 8, 6); Kit.lamp(c, lx + 15, lz + 8, 6); Kit.lamp(c, lx + 8, lz + 8, 6);
        c.standingSign(lx + 14, 1, lz + 15, 0, Blocks.OAK_SIGN, "PUBLIC PARKING", "Free, 24 hours", "", "");
    }
    static void parkingDeck(Canvas c, int lx, int lz) {
        int x1 = lx + 1, x2 = lx + 15, z1 = lz + 2, z2 = lz + 15;
        c.fill(lx, 0, lz, lx + 16, 0, lz + 16, B.CG);
        for (int level = 0; level < 3; level++) {
            int y = level * 4;
            if (level > 0) c.fill(x1, y, z1, x2, y, z2, B.CLG);
            if (level < 2) { for (int x = x1; x <= x2; x += 7) for (int z = z1; z <= z2; z += 6) c.fill(x, y + 1, z, x, y + 3, z, B.CG); }
            for (int x = x1 + 2; x <= x2 - 2; x += 3) { c.fill(x, y, z1 + 1, x, y, z1 + 4, B.CW); if (c.hash(x, y, lz) % 4 != 0) car(c, x - 1, y, z1 + 1, false, x + level); }
            c.walls(x1, y + 1, z1, x2, y + 1, z2, Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
        }
        c.fill(x1, 8, z1, x2, 8, z2, B.CLG); c.walls(x1, 9, z1, x2, 9, z2, B.CG);
        for (int step = 0; step < 4; step++) { c.stair(x2 - 1, 1 + step, z2 - 2 - step, Blocks.STONE_BRICK_STAIRS, N, false); c.stair(x2 - 2, 5 + step, z2 - 2 - step, Blocks.STONE_BRICK_STAIRS, N, false); }
        c.clear(x2 - 2, 4, z2 - 5, x2 - 1, 4, z2 - 2); c.clear(x2 - 3, 8, z2 - 5, x2 - 2, 8, z2 - 2);
        c.fill(x1, 1, z2, x2, 3, z2, B.CG); c.fill(x1 + 4, 1, z2, x1 + 10, 3, z2, B.AIR);
        c.label(x1 + 7.5, 3.6, z2 + 1.06, S, 2.6f, "PARKING DECK", GOLD);
        c.fill(x1, 4, z2, x2, 7, z2, B.CG); c.fill(x1 + 3, 5, z2, x1 + 11, 6, z2, B.GLASS_PANE);
        Kit.lamp(c, lx + 1, lz + 16, 5); Kit.lamp(c, lx + 15, lz + 16, 5);
    }
    static void square(Canvas c, int lx, int lz) {
        c.fill(lx, 0, lz, lx + 16, 0, lz + 16, B.AND_P);
        c.cyl(lx + 8, lz + 8, 3.5, 0, 1, B.STONE_BR); c.cyl(lx + 8, lz + 8, 2.5, 1, 1, B.WATER); c.fill(lx + 8, 1, lz + 8, lx + 8, 3, lz + 8, B.QUARTZ_PIL);
        for (int x : new int[]{lx + 2, lx + 14}) for (int z : new int[]{lz + 2, lz + 14}) Kit.tree(c, x, z, 4);
        parkBench(c, lx + 4, lz + 8); parkBench(c, lx + 12, lz + 8); parkBench(c, lx + 8, lz + 14);
        c.standingSign(lx + 8, 1, lz + 15, 0, Blocks.OAK_SIGN, "OLD SQUARE", "Shops to the east", "and west", "");
    }

    // ------------------------------------------------------------------ helpers
    static void sign(Canvas c, int x, int z, String a, String b, String d) {
        c.fill(x, 1, z, x, 3, z, B.DARK_FENCE); c.fill(x + 1, 1, z, x + 1, 3, z, B.DARK_FENCE);
        c.fill(x - 1, 4, z, x + 2, 6, z, B.DARK_PLANKS);
        c.label(x + 1.0, 5.0, z - 0.06, N, 1.5f, a + "\n" + b + "\n" + d, GOLD);
    }
    static void parkBench(Canvas c, int x, int z) {
        c.stair(x - 1, 1, z, Blocks.SPRUCE_STAIRS, E, false); c.stair(x + 1, 1, z, Blocks.SPRUCE_STAIRS, W, false); c.set(x, 1, z, B.DARK_FENCE);
    }
    static void busStop(Canvas c, int x, int z) {
        for (int dx : new int[]{0, 5}) c.fill(x + dx, 1, z, x + dx, 3, z, B.DARK_FENCE);
        c.fill(x, 4, z - 1, x + 5, 4, z + 1, Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
        c.set(x + 2, 1, z, Blocks.SPRUCE_SLAB.defaultBlockState()); c.set(x + 3, 1, z, Blocks.SPRUCE_SLAB.defaultBlockState());
        c.set(x + 2, 3, z, Lamps.flood(Direction.DOWN));
        c.label(x + 2.5, 3.0, z + 1.0, S, 1.4f, "BUS STOP", GOLD);
    }
    /** Walls, base, pilasters, roof of an ordinary building; front wall at z2 faces south. Returns nothing: callers add the inside. */
    static void shell(Canvas c, int x1, int z1, int x2, int z2, int h, BlockState wall, BlockState base, BlockState pil, BlockState floor, BlockState roofSlab, BlockState parapet) {
        Kit.hall(c, x1, z1, x2, z2, h, wall, base, pil, B.GLASS_PANE, 2, 4);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, floor);
        Kit.flatRoof(c, x1, z1, x2, z2, h + 1, roofSlab, parapet);
        roofDetails(c, x1, z1, x2, z2, h + 1, x1 * 7 + z1 * 3 + h);
    }
    /** Things on a flat roof: water tank, air units, skylight, chimney. y = the roof slab level. */
    static void roofDetails(Canvas c, int x1, int z1, int x2, int z2, int y, int salt) {
        int mx = (x1 + x2) / 2, mz = (z1 + z2) / 2;
        switch (Math.floorMod(salt, 4)) {
            case 0 -> { for (int dx : new int[]{0, 2}) for (int dz : new int[]{0, 2}) c.fill(x1 + 2 + dx, y + 1, z1 + 2 + dz, x1 + 2 + dx, y + 2, z1 + 2 + dz, B.DARK_FENCE);
                c.fill(x1 + 2, y + 3, z1 + 2, x1 + 4, y + 4, z1 + 4, B.OAK_PLANKS); c.fill(x1 + 2, y + 5, z1 + 2, x1 + 4, y + 5, z1 + 4, Blocks.SPRUCE_SLAB.defaultBlockState()); }
            case 1 -> { for (int i = 0; i < 3; i++) { c.fill(x1 + 2 + i * 4, y + 1, z1 + 2, x1 + 3 + i * 4, y + 1, z1 + 3, B.CLG); c.fill(x1 + 2 + i * 4, y + 2, z1 + 2, x1 + 3 + i * 4, y + 2, z1 + 2, B.IRON_TRAP); } }
            case 2 -> { c.fill(mx - 1, y, mz - 1, mx + 1, y, mz + 1, B.LB_GLASS); c.walls(mx - 2, y + 1, mz - 2, mx + 2, y + 1, mz + 2, B.CG); c.fill(mx - 1, y + 1, mz - 1, mx + 1, y + 1, mz + 1, B.LB_GLASS); }
            default -> { c.fill(x2 - 3, y + 1, z1 + 2, x2 - 3, y + 4, z1 + 2, B.BRICKS); c.fill(x1 + 3, y + 1, z1 + 3, x1 + 4, y + 1, z1 + 4, B.CLG); }
        }
    }

    private static boolean noName;   // block swaps leave the names alone: north031name:* owns them, in any order
    private static void nameLabel(Canvas c, int x1, int x2, int z2, String name, double y, double out) {
        c.label((x1 + x2) / 2 + 0.5, y, z2 + out, S, Math.min(3.2f, 0.28f * (x2 - x1)), name.toUpperCase(), GOLD);
    }

    /** Shop front on the south wall: glass window bays, a double door in the middle, a lit fascia with the name over it, an awning. */
    static void front(Canvas c, int x1, int x2, int z2, int h, String name, Block awning, BlockState fascia, Block door) {
        for (int x = x1 + 1; x < x2; x++) { if ((x - x1) % 6 == 0) continue; c.fill(x, 1, z2, x, 1, z2, B.STONE_BR); c.fill(x, 2, z2, x, 4, z2, B.GLASS_PANE); }
        int mid = (x1 + x2) / 2;
        Town.front(c, true, z2, mid - 2, "PGDDGP".substring(0, 6), S, door, B.DARK_LOG, B.DARK_PLANKS, B.GLASS_PANE, 3);
        c.fill(x1 + 1, h - 1, z2, x2 - 1, h, z2, fascia);
        if (!noName) nameLabel(c, x1, x2, z2, name, awning != null ? 5.55 : h - 0.2, awning != null ? 3.06 : 1.06);   // on the awning edge: the awning hid it from the street
        if (awning != null) Town.awning(c, true, z2, x1 + 2, x2 - x1 - 3, S, 5, 2, awning);
        c.set(mid - 4, 1, z2 + 1, Blocks.FLOWER_POT.defaultBlockState()); c.set(mid + 4, 1, z2 + 1, Blocks.FLOWER_POT.defaultBlockState());
    }

    // ------------------------------------------------------------------ apartment block: four facade styles, balconies, lit windows, a small public lobby behind the door
    static void apartments(Canvas c, int lx, int lz, String name, int salt) {
        int x1 = lx + 1, x2 = lx + 15, z1 = lz + 2, z2 = lz + 15, h = 12 + (salt % 4) * 3;
        int style = salt % 4;
        BlockState wall = switch (style) { case 0 -> B.BRICKS; case 1 -> B.CLG; case 2 -> B.CBR; default -> B.STONE_BR; };
        BlockState trim = switch (style) { case 0 -> B.STONE_BR; case 1 -> B.CW; case 2 -> B.DARK_PLANKS; default -> B.CG; };
        c.fill(x1, 1, z1, x2, h, z2, wall);
        for (int y = 3; y <= h - 2; y += 3) {
            c.fill(x1, y - 1, z1, x2, y - 1, z2, trim);
            for (int x = x1 + 2; x <= x2 - 2; x += 3) {
                BlockState lit = (c.hash(x, y, salt) % 3 == 0) ? B.SHROOM : B.LB_GLASS;
                c.fill(x, y, z2, x + 1, y + 1, z2, lit); c.fill(x, y, z1, x + 1, y + 1, z1, lit);
                if (y > 3 && style != 1 && (x + y) % 2 == 0) { c.slab(x, y - 1, z2 + 1, Blocks.SMOOTH_STONE_SLAB, false); c.slab(x + 1, y - 1, z2 + 1, Blocks.SMOOTH_STONE_SLAB, false); c.fill(x, y, z2 + 1, x + 1, y, z2 + 1, B.IRON_BARS); }
            }
            for (int z = z1 + 3; z <= z2 - 3; z += 4) { BlockState l2 = (c.hash(z, y, salt + 1) % 3 == 0) ? B.SHROOM : B.LB_GLASS; c.fill(x1, y, z, x1, y + 1, z + 1, l2); c.fill(x2, y, z, x2, y + 1, z + 1, l2); }
        }
        c.fill(x1, 1, z1, x2, 2, z1, trim);
        int mid = (x1 + x2) / 2;
        for (int x = x1; x <= x2; x += 7) c.fill(x, 1, z2, x, 2, z2, trim);
        for (int x = x1 + 1; x <= x2 - 1; x++) if ((x - x1) % 7 != 0 && Math.abs(x - mid) > 2) { c.fill(x, 1, z2, x, 1, z2, B.STONE_BR); c.fill(x, 2, z2, x, 2, z2, B.LB_GLASS); }
        c.clear(mid - 1, 1, z2 - 4, mid + 1, 3, z2 - 1);
        Town.front(c, true, z2, mid - 2, "PGDGP", S, Blocks.DARK_OAK_DOOR, trim, trim, B.GLASS_PANE, 3);
        c.fill(mid - 1, 0, z2 - 4, mid + 1, 0, z2 - 1, B.OAK_PLANKS);
        c.fill(mid, 1, z2 - 3, mid, 1, z2 - 1, Blocks.RED_CARPET.defaultBlockState());
        c.set(mid - 1, 1, z2 - 4, B.BARREL); c.set(mid, 1, z2 - 4, B.BARREL); c.set(mid + 1, 1, z2 - 4, B.BARREL);
        c.sign(mid, 3, z2 - 4 - 1 + 1, S, Blocks.OAK_WALL_SIGN, name, "Mailboxes", "Residents only upstairs", "");
        c.set(mid - 1, 3, z2 - 2, Lamps.flood(Direction.DOWN));
        c.set(mid + 1, 1, z2 - 1, Blocks.FLOWER_POT.defaultBlockState());
        c.npcFacing(mid, 1, z2 - 3, "north_resident", "clerk", "banker", S);
        c.fill(x1, 0, z2 + 1, x2, 0, z2 + 1, B.AND_P);
        c.fill(mid - 2, 4, z2 + 1, mid + 2, 4, z2 + 1, Blocks.STONE_BRICK_SLAB.defaultBlockState());
        c.fill(mid - 2, 1, z2 + 1, mid - 2, 3, z2 + 1, B.DARK_FENCE); c.fill(mid + 2, 1, z2 + 1, mid + 2, 3, z2 + 1, B.DARK_FENCE);
        c.set(mid - 1, 3, z2 + 1, Lamps.flood(Direction.DOWN)); c.set(mid + 1, 3, z2 + 1, Lamps.flood(Direction.DOWN));
        // the name gets its own board (one row, dark planks) so it never sits across the windows
        c.fill(mid - 3, 5, z2 + 1, mid + 3, 5, z2 + 1, B.DARK_PLANKS);
        c.fill(mid - 3, 5, z2 + 2, mid + 3, 5, z2 + 2, B.DARK_PLANKS);
        c.label(mid + 0.5, 5.45, z2 + 3.06, S, Math.min(2.4f, 0.17f * name.length()), name, GOLD);
        if (salt % 3 == 0 && h <= 18) Kit.gableX(c, x1, z1, x2, z2, h + 1, Blocks.STONE_BRICK_STAIRS, B.STONE_BR, wall, B.CG);
        else { Kit.flatRoof(c, x1, z1, x2, z2, h + 1, B.DEEP_T, B.DEEP_BR); roofDetails(c, x1, z1, x2, z2, h + 1, salt + 1); }
        c.fill(lx, 0, lz + 16, lx + 16, 0, lz + 16, B.AND_P);
        hedge(c, x1, z2 + 1, mid - 3, z2 + 1); hedge(c, mid + 3, z2 + 1, x2, z2 + 1);
        c.set(x1, 1, lz + 16, Blocks.CAULDRON.defaultBlockState());
        c.fill(lx, 0, lz, lx + 16, 0, lz + 1, B.GRASS); hedge(c, x1, lz, x2, lz);
    }

    // ------------------------------------------------------------------ enterable shops of several types and facade styles
    static final String[][] KINDS = {{"Corner Market", "shop_grocery"}, {"Golden Crust Bakery", "shop_bakery"}, {"Hartwell Arms", "shop_guns"}, {"Brightstone Jewelers", "shop_jewelry"}};
    static final Block[][] GOODS = {
        {Blocks.HAY_BLOCK, Blocks.MELON, Blocks.PUMPKIN, Blocks.BARREL, Blocks.BOOKSHELF},
        {Blocks.BOOKSHELF, Blocks.BARREL, Blocks.COMPOSTER, Blocks.BOOKSHELF},
        {Blocks.BARREL, Blocks.CRAFTING_TABLE, Blocks.CHEST, Blocks.BARREL},
        {Blocks.GOLD_BLOCK, Blocks.BOOKSHELF, Blocks.QUARTZ_BLOCK, Blocks.BARREL},
        {Blocks.IRON_BLOCK, Blocks.BARREL, Blocks.SMITHING_TABLE, Blocks.GRINDSTONE}};
    /** type 0 = retail, 1 = library, 2 = counters (post office, hall), 3 = machines (laundromat, gym, workshop); style 0..4 = facade; alley = front faces a narrow alley (no awning). */
    static void store(Canvas c, int lx, int lz, int type, String name, int style, boolean alley) {
        c.fill(lx, 0, lz, lx + 16, 0, lz + 16, B.AND_P);
        for (String[] k : KINDS) if (k[0].equals(name) && Hooks.siteBuilders.containsKey(k[1])) { pending.add(new Object[]{k[1], name, c.pos(lx + 8, 0, lz + 8)}); return; }
        int x1 = lx + 1, x2 = lx + 15, z1 = lz + 2, z2 = lz + 15, h = 6 + (style % 2), mid = (x1 + x2) / 2;
        BlockState[] wall = {B.BRICKS, B.CW, B.SPRUCE_PLANKS, B.CG, B.CLB}, base = {B.STONE_BR, B.CG, B.STONE_BR, B.CBK, B.CG}, pil = {B.DARK_LOG, B.CG, B.DARK_LOG, B.CBK, B.CW};
        Block[] awn = {Blocks.DARK_OAK_SLAB, Blocks.QUARTZ_SLAB, Blocks.SPRUCE_SLAB, Blocks.DEEPSLATE_TILE_SLAB, Blocks.DARK_OAK_SLAB};
        BlockState[] fascia = {B.DARK_PLANKS, B.CG, B.DARK_PLANKS, B.CBK, B.CG};
        Kit.hall(c, x1, z1, x2, z2, h, wall[style], base[style], pil[style], style == 4 ? B.LB_GLASS : B.GLASS_PANE, 2, 4);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, style == 3 ? B.SMOOTH : B.OAK_PLANKS);
        if (style == 0 || style == 2) Kit.gableX(c, x1, z1, x2, z2, h + 1, style == 0 ? Blocks.BRICK_STAIRS : Blocks.SPRUCE_STAIRS, style == 0 ? B.BRICKS : B.SPRUCE_PLANKS, wall[style], B.DARK_PLANKS);
        else { Kit.flatRoof(c, x1, z1, x2, z2, h + 1, B.DEEP_T, B.DEEP_BR); roofDetails(c, x1, z1, x2, z2, h + 1, style + lx / 20); }
        front(c, x1, x2, z2, h, name, alley ? null : awn[style], fascia[style], style % 2 == 0 ? Blocks.OAK_DOOR : Blocks.DARK_OAK_DOOR);
        if (!shop031(c, type, name, x1, z1, x2, z2, mid, style)) interior(c, type, x1, z1, x2, z2, mid, style);
        c.fill(lx, 0, lz, lx + 16, 0, lz + 1, B.GRASS); hedge(c, x1, lz, x2, lz);
    }
    static void interior(Canvas c, int type, int x1, int z1, int x2, int z2, int mid, int style) {
        Block[] g = GOODS[style % GOODS.length];
        c.fill(mid - 1, 1, z2 - 4, mid + 1, 1, z2 - 1, Blocks.RED_CARPET.defaultBlockState());
        switch (type) {
            case 1 -> {
                for (int x = x1 + 1; x <= x2 - 1; x++) c.fill(x, 1, z1 + 1, x, 3, z1 + 1, B.BOOKSHELF);
                for (int z : new int[]{z1 + 4, z1 + 7}) for (int x = x1 + 2; x <= x1 + 10; x++) c.fill(x, 1, z, x, 2, z, B.BOOKSHELF);
                for (int x = x1 + 2; x <= x1 + 5; x++) { c.set(x, 1, z2 - 4, B.SPRUCE_PLANKS); c.slab(x, 2, z2 - 4, Blocks.SPRUCE_SLAB, false); }
                for (int x : new int[]{x1 + 2, x1 + 5}) c.stair(x, 1, z2 - 6, Blocks.SPRUCE_STAIRS, S, false);
                counter(c, mid + 3, x2 - 2, z2 - 4, B.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB);
                c.npcFacing(mid + 5, 1, z2 - 6, "north_library", "clerk", "banker", S);
            }
            case 2 -> {
                for (int x = x1 + 1; x <= x2 - 1; x++) { if (Math.abs(x - mid) <= 1) continue; c.set(x, 1, z2 - 6, B.SPRUCE_PLANKS); c.slab(x, 2, z2 - 6, Blocks.SPRUCE_SLAB, false); c.set(x, 3, z2 - 6, B.GLASS_PANE); }
                for (int x = x1 + 1; x <= x2 - 1; x++) { c.set(x, 1, z1 + 1, B.BARREL); c.set(x, 2, z1 + 1, B.BARREL); c.set(x, 3, z1 + 1, B.BOOKSHELF); }
                for (int x : new int[]{x1 + 3, x1 + 4, x2 - 4, x2 - 3}) c.stair(x, 1, z2 - 2, Blocks.SPRUCE_STAIRS, N, false);
                c.npcFacing(mid - 5, 1, z2 - 8, "north_counter", "clerk", "banker", S); c.npcFacing(mid + 5, 1, z2 - 8, "north_counter", "clerk", "banker", S);
            }
            case 3 -> {
                for (int x = x1 + 2; x <= x2 - 2; x += 2) { c.set(x, 1, z1 + 1, style == 3 ? B.ANVIL : (style == 1 ? Blocks.BLAST_FURNACE : Blocks.SMOKER).defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, S)); c.set(x, 2, z1 + 1, B.BARREL); }
                for (int x = x1 + 2; x <= x2 - 2; x += 2) c.stair(x, 1, z1 + 4, Blocks.SPRUCE_STAIRS, N, false);
                counter(c, mid + 3, x2 - 2, z2 - 4, B.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB);
                c.npcFacing(mid + 5, 1, z2 - 6, "north_shop", "merchant", "salesperson", S);
                for (int x = x1 + 2; x <= x1 + 6; x++) c.set(x, 1, z2 - 3, B.BARREL);
            }
            default -> {
                for (int x = x1 + 1; x <= x2 - 1; x++) { c.set(x, 1, z1 + 1, g[(x + 1) % g.length].defaultBlockState()); c.set(x, 2, z1 + 1, g[x % g.length].defaultBlockState()); c.set(x, 3, z1 + 1, B.BARREL); }
                for (int z : new int[]{z1 + 5, z1 + 8}) for (int x = x1 + 2; x <= x1 + 6; x++) { c.set(x, 1, z, g[(x + z) % g.length].defaultBlockState()); c.slab(x, 2, z, Blocks.SPRUCE_SLAB, false); }
                for (int z : new int[]{z1 + 5, z1 + 8}) for (int x = x2 - 6; x <= x2 - 2; x++) { c.set(x, 1, z, g[(x + z + 1) % g.length].defaultBlockState()); c.slab(x, 2, z, Blocks.SPRUCE_SLAB, false); }
                counter(c, mid + 3, x2 - 2, z2 - 4, B.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB);
                c.npcFacing(mid + 5, 1, z2 - 6, "north_shop", "merchant", "salesperson", S);
            }
        }
    }
    static void counter(Canvas c, int xa, int xb, int z, BlockState body, Block slab) {
        for (int x = xa; x <= xb; x++) { c.set(x, 1, z, body); c.slab(x, 2, z, slab, false); }
        for (int zz = z - 1; zz >= z - 3; zz--) { c.set(xb, 1, zz, body); c.slab(xb, 2, zz, slab, false); }
    }

    static void diner(Canvas c, int lx, int lz) {
        int x1 = lx + 1, x2 = lx + 15, z1 = lz + 2, z2 = lz + 15, h = 6;
        shell(c, x1, z1, x2, z2, h, B.CR, B.CW, B.CW, B.CG, Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState(), B.DEEP_BR);
        front(c, x1, x2, z2, h, "Anchor Diner", Blocks.DARK_OAK_SLAB, B.CBK, Blocks.SPRUCE_DOOR);
        c.shape(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, (x, y, z) -> ((x + z) & 1) == 0 ? B.CW : B.CBK);
        for (int x = x1 + 3; x <= x2 - 3; x++) { c.set(x, 1, z1 + 5, B.CW); c.slab(x, 2, z1 + 5, Blocks.QUARTZ_SLAB, false); }
        for (int x = x1 + 3; x <= x2 - 3; x += 2) c.stair(x, 1, z1 + 7, Blocks.SPRUCE_STAIRS, N, false);
        for (int x = x1 + 3; x <= x2 - 3; x++) { c.set(x, 1, z1 + 1, B.BARREL); }
        c.set(x1 + 3, 2, z1 + 1, Blocks.SMOKER.defaultBlockState().setValue(net.minecraft.world.level.block.SmokerBlock.FACING, S)); c.set(x1 + 5, 2, z1 + 1, Blocks.SMOKER.defaultBlockState().setValue(net.minecraft.world.level.block.SmokerBlock.FACING, S));
        for (int z : new int[]{z1 + 9, z1 + 12}) for (int x : new int[]{x1 + 3, x1 + 9}) {
            c.set(x + 1, 1, z, B.DARK_FENCE); c.slab(x + 1, 2, z, Blocks.SPRUCE_SLAB, false); c.set(x + 2, 1, z, B.DARK_FENCE); c.slab(x + 2, 2, z, Blocks.SPRUCE_SLAB, false);
            c.stair(x, 1, z, Blocks.SPRUCE_STAIRS, E, false); c.stair(x + 3, 1, z, Blocks.SPRUCE_STAIRS, W, false);
        }
        c.npcFacing(x1 + 8, 1, z1 + 3, "north_diner", "merchant", "salesperson", S);
        if (!oldDraw) diner031(c, x1, z1, x2);
        c.sign(x1 + 8, 3, z1 + 5, S, Blocks.OAK_WALL_SIGN, "Hot meals", "all day", "", "");
    }

    static void clinic(Canvas c, int lx, int lz) {
        int x1 = lx + 1, x2 = lx + 15, z1 = lz + 2, z2 = lz + 15, h = 6;
        shell(c, x1, z1, x2, z2, h, B.CW, B.CLG, B.CLG, B.CW, Blocks.QUARTZ_SLAB.defaultBlockState(), B.CW);
        front(c, x1, x2, z2, h, "Northside Clinic", Blocks.QUARTZ_SLAB, B.CW, Blocks.OAK_DOOR);
        c.fill(x1 + 1, h - 1, z2, x1 + 2, h, z2, B.CR); c.fill(x1 + 1, h - 1, z2, x1 + 2, h - 1, z2, B.CR);
        for (int x = x1 + 8; x <= x2 - 2; x++) { c.set(x, 1, z2 - 6, B.QUARTZ); c.slab(x, 2, z2 - 6, Blocks.QUARTZ_SLAB, false); }
        if (oldDraw) c.npcFacing(x1 + 11, 1, z2 - 8, "north_clinic", "clerk", "banker", S);
        else c.npcFacing(x1 + 11, 1, z2 - 8, "citycare_pharmacy", "merchant", "salesperson", S);
        for (int i = 0; i < 3; i++) {
            int bx = x1 + 2 + i * 4, bz = z1 + 3;
            c.set(bx, 1, bz + 1, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, N).setValue(BedBlock.PART, BedPart.FOOT));
            c.set(bx, 1, bz, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, N).setValue(BedBlock.PART, BedPart.HEAD));
            c.set(bx + 1, 1, bz, B.CHEST); c.fill(bx + 2, 1, z1 + 1, bx + 2, 3, z1 + 1, B.CLG);
        }
        c.fill(x1 + 1, 1, z1 + 6, x2 - 1, 1, z1 + 6, Blocks.WHITE_CARPET.defaultBlockState());
        c.sign(x1 + 8, 3, z2 - 6, S, Blocks.OAK_WALL_SIGN, "CLINIC", oldDraw ? "Heal up here" : "Medicine", oldDraw ? "" : "at the desk", "");
        c.sign(x1 + 6, 3, z2 - 1, S, Blocks.OAK_WALL_SIGN, "Waiting room", "", "", "");
    }

    static void office(Canvas c, int lx, int lz, String name) {
        int x1 = lx + 1, x2 = lx + 15, z1 = lz + 2, z2 = lz + 15, h = 8;
        shell(c, x1, z1, x2, z2, h, B.CG, B.CBK, B.CBK, B.CLG, Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState(), B.DEEP_BR);
        front(c, x1, x2, z2, h, name, Blocks.DARK_OAK_SLAB, B.CBK, Blocks.DARK_OAK_DOOR);
        for (int x = x1 + 8; x <= x2 - 2; x++) { c.set(x, 1, z2 - 6, B.DARK_PLANKS); c.slab(x, 2, z2 - 6, Blocks.SPRUCE_SLAB, false); }
        c.npcFacing(x1 + 11, 1, z2 - 8, "north_office", "clerk", "banker", S);
        for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 2; dz++) {
            int x = x1 + 2 + dx * 4, z = z1 + 2 + dz * 4;
            c.set(x, 1, z, B.DARK_FENCE); c.slab(x, 2, z, Blocks.SPRUCE_SLAB, false); c.set(x + 1, 1, z, B.DARK_FENCE); c.slab(x + 1, 2, z, Blocks.SPRUCE_SLAB, false);
            c.stair(x, 1, z + 1, Blocks.SPRUCE_STAIRS, N, false);
        }
        c.fill(x1 + 1, 1, z2 - 2, x1 + 1, 2, z2 - 2, B.AIR);
        c.sign(x1 + 8, 3, z2 - 6, S, Blocks.OAK_WALL_SIGN, "RECEPTION", "Offices upstairs:", "closed to the public", "");
        c.set(x1 + 1, 1, z1 + 1, Blocks.POTTED_FERN.defaultBlockState()); c.set(x2 - 1, 1, z1 + 1, Blocks.POTTED_FERN.defaultBlockState());
    }

    static void workshop(Canvas c, int lx, int lz, String name, int salt) {
        int x1 = lx + 1, x2 = lx + 15, z1 = lz + 2, z2 = lz + 15, h = 7;
        shell(c, x1, z1, x2, z2, h, salt == 0 ? B.CLG : B.BRICKS, B.STONE_BR, B.CG, B.SMOOTH, Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState(), B.DEEP_BR);
        front(c, x1, x2, z2, h, name, Blocks.DARK_OAK_SLAB, B.CBK, Blocks.SPRUCE_DOOR);
        for (int x = x1 + 2; x <= x2 - 2; x += 4) { c.set(x, 1, z1 + 1, B.CRAFTING); c.set(x + 1, 1, z1 + 1, B.ANVIL); c.set(x + 2, 1, z1 + 1, B.GRINDSTONE); }
        if (oldDraw) for (int x = x1 + 2; x <= x2 - 2; x++) { c.set(x, 1, z1 + 5, B.DARK_PLANKS); c.slab(x, 2, z1 + 5, Blocks.DARK_OAK_SLAB, false); }
        for (int x = x1 + 2; x <= x1 + 6; x++) c.set(x, 1, z2 - 2, B.BARREL);
        c.set(x2 - 2, 1, z2 - 2, B.CHEST); c.set(x2 - 2, 1, z2 - 3, B.CHEST);
        c.npcFacing(x1 + 7, 1, z1 + 3, "north_works", "machinist", "machinist", S);
        if (oldDraw) c.sign(x1 + 8, 3, z1 + 5, S, Blocks.OAK_WALL_SIGN, name, "Repairs and", "small jobs", "");
        else c.sign(x1 + 8, 3, z1 + 1, S, Blocks.OAK_WALL_SIGN, "Private", "workshop", "Not a shop", "");
    }

    // ------------------------------------------------------------------ park and market
    static void park(Canvas c, int x1, int z1, int x2, int z2) {
        int cx = (x1 + x2) / 2, cz = (z1 + z2) / 2;
        c.fill(cx - 1, 0, z1, cx + 1, 0, z2, B.PATH); c.fill(x1, 0, cz - 1, x2, 0, cz + 1, B.PATH);
        c.cyl(cx, cz, 9.5, 0, 0, B.STONE_BR); c.cyl(cx, cz, 8, 0, 0, B.WATER);
        c.cyl(cx, cz, 2, 0, 1, B.STONE_BR); c.cyl(cx, cz, 1, 1, 2, B.WATER); c.fill(cx, 1, cz, cx, 3, cz, B.QUARTZ_PIL); c.set(cx, 4, cz, Lamps.flood(Direction.DOWN));
        for (int x = x1 + 6; x < x2 - 4; x += 11) for (int z : new int[]{z1 + 4, z2 - 4}) { Kit.tree(c, x, z, 5 + c.hash(x, z, 3) % 3); }
        for (int z = z1 + 14; z < z2 - 10; z += 12) { Kit.tree(c, x1 + 3, z, 5); Kit.tree(c, x2 - 3, z, 6); }
        for (int x = cx - 24; x <= cx + 24; x += 12) if (Math.abs(x - cx) > 3) { parkBench(c, x, cz - 3); parkBench(c, x, cz + 3); }
        for (int z = z1 + 1; z < z2; z += 9) { Kit.lamp(c, cx - 2, z, 5); Kit.lamp(c, cx + 2, z, 5); }
        for (int x = x1 + 2; x < x2; x += 14) { Kit.lamp(c, x, cz - 2, 5); Kit.lamp(c, x, cz + 2, 5); }
        c.standingSign(cx + 3, 1, z2 - 1, 0, Blocks.OAK_SIGN, "NORTH PARK", "Benches, pond,", "peace and quiet", "");
    }

    static void market(Canvas c, int x1, int z1, int x2, int z2) {
        c.shape(x1, 0, z1, x2, 0, z2, (x, y, z) -> ((x / 3 + z / 3) & 1) == 0 ? B.AND_P : B.DIO_P);
        c.fill(x1, 0, z1, x2, 0, z1, B.STONE_BR); c.fill(x1, 0, z2, x2, 0, z2, B.STONE_BR);
        int cx = (x1 + x2) / 2, cz = (z1 + z2) / 2;
        c.cyl(cx, cz, 6.5, 0, 1, B.STONE_BR); c.cyl(cx, cz, 5.5, 1, 1, B.WATER); c.cyl(cx, cz, 2, 1, 2, B.STONE_BR); c.cyl(cx, cz, 1, 2, 2, B.WATER);
        c.fill(cx, 2, cz, cx, 5, cz, B.QUARTZ_PIL); c.set(cx, 6, cz, Lamps.flood(Direction.DOWN));
        stalls(c, x1, z1, x2, z2, !oldDraw);
        for (int x = x1 + 10; x < x2 - 6; x += 16) { Kit.lamp(c, x, cz - 8, 5); Kit.lamp(c, x, cz + 8, 5); }
        c.standingSign(cx + 8, 1, cz + 8, 8, Blocks.OAK_SIGN, "MARKET SQUARE", "Fresh food and", "everyday goods", "");
    }

    static void stalls(Canvas c, int x1, int z1, int x2, int z2, boolean fresh) {
        if (!fresh) {
            BlockState[] wool = {B.RED_WOOL, B.WHITE_WOOL, B.BLUE_WOOL, B.GREEN_WOOL, B.YELLOW_WOOL, B.ORANGE_WOOL};
            String[] wares = {"Fruit & veg", "Fish", "Bread", "Flowers", "Tools", "Cloth"};
            int i = 0;
            for (int k = 0; k < 6; k++) {
                int sx = x1 + 6 + (k % 3) * 28, sz = k < 3 ? z1 + 3 : z2 - 6;
                Direction f = k < 3 ? S : N;
                for (int dx = 0; dx < 6; dx++) { c.set(sx + dx, 1, sz + (k < 3 ? 2 : 0), B.BARREL); c.slab(sx + dx, 2, sz + (k < 3 ? 2 : 0), Blocks.SPRUCE_SLAB, false); }
                for (int dx : new int[]{0, 5}) for (int dz = 0; dz < 3; dz++) c.set(sx + dx, 3, sz + dz, B.DARK_FENCE);
                for (int dx : new int[]{0, 5}) c.fill(sx + dx, 1, sz + (k < 3 ? 0 : 2), sx + dx, 2, sz + (k < 3 ? 0 : 2), B.DARK_FENCE);
                for (int dx = -1; dx <= 6; dx++) for (int dz = 0; dz < 3; dz++) c.set(sx + dx, 4, sz + dz, wool[k % 6]);
                c.set(sx + 1, 3, sz + 1, Lamps.flood(Direction.DOWN)); c.set(sx + 4, 3, sz + 1, Lamps.flood(Direction.DOWN));
                c.npcFacing(sx + 2, 1, sz + (k < 3 ? 1 : 1), "north_market", "merchant", "salesperson", f);
                c.sign(sx + 3, 1, sz + (k < 3 ? 3 : -1), f, Blocks.OAK_WALL_SIGN, wares[k], "", "", "");
            }
            return;
        }
        String[][] ware = {{"Fruit & veg", "stores_grocery", "food", "red"}, {"Fish", "stores_grocery", "food", "light_blue"}, {"Bread", "stores_bakery", "food", "orange"},
                {"Flowers", "greenfield_farms", "outdoor", "green"}, {"Tools", "bedrock_builders", "tools", "yellow"}, {"Cloth", "trailhead_outfitters", "clothing", "blue"}};
        for (int k = 0; k < 6; k++) {
            int sx = x1 + 6 + (k % 3) * 28, sz = k < 3 ? z1 + 3 : z2 - 6, cz = k < 3 ? sz + 3 : sz - 1;
            Direction into = k < 3 ? N : S;
            NationStall.draw(c::set, new String[]{ware[k][3], "white", "spruce"}, ware[k][2], "boxes", sx + 2, 1, cz, into);
            c.npcFacing(sx + 2, 1, cz + 2 * into.getStepZ(), ware[k][1], "merchant", "salesperson", into.getOpposite());
            c.sign(sx + 3, 1, cz, into.getOpposite(), Blocks.OAK_WALL_SIGN, ware[k][0], "", "", "");
        }
    }

    /** true while an earlier layout is drawn into memory for SafeSwap. */
    private static boolean oldDraw;

    /** name -> {seller company, goods}; a place that is no shop has company "". */
    private static String[] shopFor(String name) {
        return switch (name) {
            case "Pocket Cafe" -> new String[]{"stores_bakery", "food"};
            case "Radio & Repair" -> new String[]{"volt_wire", "electronics"};
            case "Barber & Tailor" -> new String[]{"trailhead_outfitters", "clothing"};
            case "Northgate Pharmacy" -> new String[]{"citycare_pharmacy", "medicine"};
            case "Hardware & Tools" -> new String[]{"bedrock_builders", "tools"};
            case "Ironworks Gym", "Suds Laundromat" -> new String[]{"", ""};
            default -> null;
        };
    }

    static boolean shop031(Canvas c, int type, String name, int x1, int z1, int x2, int z2, int mid, int style) {
        String[] s = oldDraw ? null : shopFor(name);
        if (s == null) return false;
        if (s[0].isEmpty()) {
            int n = c.npcs.size();
            interior(c, type, x1, z1, x2, z2, mid, style);
            while (c.npcs.size() > n) c.npcs.remove(c.npcs.size() - 1);
            for (int y = 1; y <= 2; y++) { c.fill(mid + 3, y, z2 - 4, x2 - 2, y, z2 - 4, B.AIR); c.fill(x2 - 2, y, z2 - 7, x2 - 2, y, z2 - 5, B.AIR); }
            c.sign(mid, 3, z1 + 1, S, Blocks.OAK_WALL_SIGN, name.startsWith("Ironworks") ? "Members' gym" : "Self service", "Not a shop:", "nothing sold", "here");
            return true;
        }
        String g = s[1];
        c.fill(mid - 1, 1, z2 - 4, mid + 1, 1, z2 - 1, Blocks.RED_CARPET.defaultBlockState());
        for (int x = x1 + 1; x <= x2 - 1; x++) two(c, x, z1 + 1, "store_shelf", S, g);
        for (int z : new int[]{z1 + 5, z1 + 8}) {
            for (int x = x1 + 3; x <= x1 + 6; x++) c.set(x, 1, z, NationStall.fx(z == z1 + 5 ? "goods_table" : "goods_bin", S, g));
            for (int x = x2 - 6; x <= x2 - 3; x++) c.set(x, 1, z, NationStall.fx(z == z1 + 5 ? "goods_bin" : "goods_table", S, g));
        }
        for (int z = z1 + 3; z <= z1 + 6; z++) c.set(x1 + 1, 1, z, NationStall.fx("goods_stack", E, g));
        for (int z = z1 + 3; z <= z1 + 6; z++) two(c, x2 - 1, z, g.equals("food") || g.equals("medicine") ? "fridge_case" : "wall_display", W, g);
        for (int x = mid + 3; x <= x2 - 2; x++) c.set(x, 1, z2 - 4, NationStall.fx(x == mid + 3 ? "display_case" : "checkout_counter", S, g));
        c.set(mid + 5, 2, z2 - 4, NationStall.fx("cash_register", S, null));
        c.npcFacing(mid + 5, 1, z2 - 6, s[0], "merchant", "salesperson", S);
        return true;
    }

    private static void diner031(Canvas c, int x1, int z1, int x2) {
        c.npcs.remove(c.npcs.size() - 1);
        for (int x = x1 + 1; x <= x2 - 1; x++) two(c, x, z1 + 1, "fridge_case", S, x % 3 == 0 ? "drinks" : "food");
        for (int x = x1 + 3; x <= x2 - 3; x++) {
            c.set(x, 1, z1 + 5, NationStall.fx((x & 1) == 0 ? "display_case" : "checkout_counter", S, "food"));
            c.set(x, 2, z1 + 5, x == x1 + 9 ? NationStall.fx("cash_register", S, null) : Blocks.AIR.defaultBlockState());
        }
        c.npcFacing(x1 + 8, 1, z1 + 3, "stores_bakery", "merchant", "salesperson", S);
    }

    private static void two(Canvas c, int x, int z, String id, Direction face, String goods) {
        BlockState st = NationStall.fx(id, face, goods);
        c.set(x, 1, z, NationStall.with(st, "half", "lower")); c.set(x, 2, z, NationStall.with(st, "half", "upper"));
    }

    /** Districts built before get the new interiors and stalls (SafeSwap: player things stay). New worlds are built that way. */
    static void swap(ServerLevel ow) {
        if (Hooks.townCenter == null) return;
        BlockPos t = Hooks.townCenter.get(ow); if (t == null) return;
        int x0 = t.getX() + REL_X0, y = t.getY(), z0 = t.getZ() + REL_Z0;
        boolean built = WorldData.get(ow).northBuilt;
        SafeSwap.Frame frame = new SafeSwap.Frame(x0, y, z0, WD, D, net.minecraft.world.level.block.Rotation.NONE);
        Object[][] shops = {{"Pocket Cafe", WX[1], 24, 0, 1}, {"Radio & Repair", WX[3], 24, 3, 0}, {"Barber & Tailor", EX[1], 24, 2, 2},
                {"Northgate Pharmacy", WX[4], 82, 0, 2}, {"Ironworks Gym", WX[2], 106, 3, 3}, {"Suds Laundromat", WX[4], 106, 3, 1},
                {"Hardware & Tools", EX[2], 106, 0, 0}, {"Anchor Diner", WX[0], 82, -1, 0},
                {"Northside Clinic", WX[0], 41, -2, 0}, {"NORTHSIDE GARAGE", WX[1], 41, -3, 0}, {"FORGE & TOOL", WX[3], 41, -3, 1}};
        for (Object[] a : shops) {
            String name = (String) a[0]; int lx = (int) a[1], lz = (int) a[2], type = (int) a[3], style = (int) a[4];
            int x1 = lx + 1, x2 = lx + 15, z1 = lz + 2, z2 = lz + 15, mid = (x1 + x2) / 2;
            String key = "north031:" + name;
            if (!built) { SafeSwap.done(ow, key, 1); continue; }
            Consumer<Canvas> draw = k -> {
                noName = true;
                if (type == -1) diner(k, lx, lz); else if (type == -2) clinic(k, lx, lz); else if (type == -3) workshop(k, lx, lz, name, style);
                else if (oldDraw) interior(k, type, x1, z1, x2, z2, mid, style); else shop031(k, type, name, x1, z1, x2, z2, mid, style);
                noName = false;
            };
            SafeSwap.Plan now = draw::accept;
            SafeSwap.Plan was = k -> { oldDraw = true; try { draw.accept(k); } finally { oldDraw = false; } };
            BoundingBox box = new BoundingBox(x0 + x1 + 1, y, z0 + z1 + 1, x0 + x2 - 1, y + 4, z0 + z2 - 1);
            SafeSwap.add(ow, key, 1, box, SafeSwap.plan(frame, now, was));
        }
        Object[][] fronts = {{"Northgate Pharmacy", WX[4], 82, 6}, {"Public Library", WX[0], 106, 6}, {"Ironworks Gym", WX[2], 106, 7}, {"Suds Laundromat", WX[4], 106, 7},
                {"Post Office", EX[0], 106, 6}, {"Town Hall Annex", EX[1], 106, 7}, {"Hardware & Tools", EX[2], 106, 6}, {"Anchor Diner", WX[0], 82, 6},
                {"Northside Clinic", WX[0], 41, 6}, {"CIVIC OFFICES", EX[1], 41, 8}, {"NORTHSIDE GARAGE", WX[1], 41, 7}, {"FORGE & TOOL", WX[3], 41, 7}};
        for (Object[] a : fronts) {
            String name = (String) a[0]; int lx = (int) a[1], lz = (int) a[2], h = (int) a[3], x1 = lx + 1, x2 = lx + 15, z2 = lz + 15;
            String key = "north031name:" + name;
            if (!built) { SafeSwap.done(ow, key, 1); continue; }
            BoundingBox box = new BoundingBox(x0 + x1 + 4, y + 5, z0 + z2 + 1, x0 + x2 - 4, y + h, z0 + z2 + 3);
            SafeSwap.add(ow, key, 1, box, SafeSwap.plan(frame, q -> nameLabel(q, x1, x2, z2, name, 5.55, 3.06), q -> nameLabel(q, x1, x2, z2, name, h - 0.2, 1.06)));
        }
        int mx1 = 108, mz1 = 126, mx2 = 194, mz2 = 155;
        for (int k = 0; k < 6; k++) {
            int sx = mx1 + 6 + (k % 3) * 28, sz = k < 3 ? mz1 + 3 : mz2 - 6, kk = k;
            String key = "north031:stall" + k;
            if (!built) { SafeSwap.done(ow, key, 1); continue; }
            BoundingBox box = new BoundingBox(x0 + sx - 1, y, z0 + sz - 1, x0 + sx + 6, y + 5, z0 + sz + 3);
            SafeSwap.add(ow, key, 1, box, SafeSwap.plan(frame, q -> stalls(q, mx1, mz1, mx2, mz2, true), q -> stalls(q, mx1, mz1, mx2, mz2, false)));
        }
    }

    // ------------------------------------------------------------------ placing it
    /** Builds the district once. cx, cz = centre of its box; ty = ground level of the town. */
    private static boolean running;
    static void place(ServerLevel ow, BlockPos t) {
        if (running) return; running = true;
        int x0 = t.getX() + REL_X0, z0 = t.getZ() + REL_Z0;
        Sites.Site s = Sites.get("north_district");
        Sites.placeSliced(ow, s, x0 + WD / 2, z0 + D / 2, net.minecraft.world.level.block.Rotation.NONE, ow.getSeed() ^ 0x4e0d, t.getY(), c -> {
            running = false;
            if (c == null) return;
            WorldData wd = WorldData.get(ow); wd.northBuilt = true; wd.setDirty(); IndComplex.LOG.info("north district built");
            // shop lots from the registry
            for (Object[] p : new ArrayList<>(pending)) {
                try {
                    Hooks.SiteBuilder b = Hooks.siteBuilders.get((String) p[0]);
                    BlockPos at = (BlockPos) p[2];
                    if (b != null) b.build(ow, at, net.minecraft.world.level.block.Rotation.NONE, "", (String) p[1]);
                } catch (Exception e) { IndComplex.LOG.error("north district lot failed {}", p[0], e); }
            }
            pending.clear();
        });
    }
}