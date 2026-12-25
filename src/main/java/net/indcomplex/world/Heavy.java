/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Steel mill, aluminum smelter, titanium works, superalloy foundry. */
final class Heavy {
    private Heavy() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    // ================================================================= STEEL MILL 104 x 84
    static void steelMill(Canvas c) {
        final int WD = 104, D = 84;
        BlockState steel = B.steel();
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.CG, B.CG, B.CLG, B.ANDESITE, B.AND_P, B.CG, B.CG);
        Kit.road(c, 0, 62, WD - 1, 66, true);
        Kit.road(c, 50, 67, 54, D - 1, false);
        Kit.railLineX(c, 2, WD - 3, 1 - 1, 33);   // rail spur along the pipe rack front
        Kit.railLineX(c, 2, WD - 3, 0, 33);
        Kit.railLineX(c, 2, WD - 3, 0, 35);
        // perimeter fence with gate gap south
        Kit.fence(c, 1, 1, WD - 2, D - 2, 3, 49, 55, true);
        c.fill(48, 1, D - 2, 48, 6, D - 2, B.CY); c.fill(56, 1, D - 2, 56, 6, D - 2, B.CY); c.fill(48, 6, D - 2, 56, 6, D - 2, B.IRON);
        c.sign(52, 5, D - 3, N, Blocks.DARK_OAK_WALL_SIGN, "KEYSTONE", "STEEL WORKS", "", "");
        c.fill(44, 1, D - 6, 47, 4, D - 3, B.CLG); c.fill(45, 2, D - 6, 46, 3, D - 6, B.GLASS_PANE); c.fill(44, 5, D - 6, 47, 5, D - 3, B.CG);
        c.npc(46, 1, D - 8, "keystone_steel", "guard");

        // ---------------- blast furnaces + stoves
        int[] fx = {36, 68}; final int fz = 19;
        for (int cx : fx) {
            for (int y = 1; y <= 40; y++) {
                double r = y <= 8 ? 6.8 : y <= 14 ? 6.8 - (y - 8) * 0.2 : y <= 28 ? 5.4 - (y - 14) * 0.06 : y <= 34 ? 4.4 : 4.4 - (y - 34) * 0.7;
                final int yy = y;
                c.tubeFn(cx, fz, r, y, y, (x, yv, z) -> yy % 6 == 0 ? B.IRON : yy <= 8 ? B.BS_BR : (c.hash(x, yy, z) % 7 == 0 ? B.DEEP_BR : steel));
            }
            c.cyl(cx, fz, 6.8, 1, 3, B.LAVA); c.cyl(cx, fz, 6.8, 4, 4, B.IRON);
            c.tube(cx, fz, 6.8, 1, 3, B.BS_BR);
            c.cyl(cx, fz, 1.6, 41, 41, B.IRON);
            // glowing tap window + runner of molten metal toward the ladle car
            c.fill(cx - 1, 1, fz + 6, cx + 1, 2, fz + 7, B.ORANGE_GLASS);
            c.fill(cx - 1, 0, fz + 7, cx + 1, 0, fz + 8, B.MAGMA);
            c.fill(cx, 0, fz + 9, cx, 0, fz + 11, B.MAGMA);
            Kit.ladleLava(c, cx - 2, fz + 12, 5, 3);
            c.fill(cx - 3, 1, fz + 12, cx - 3, 1, fz + 14, B.IRON); c.fill(cx + 3, 1, fz + 12, cx + 3, 1, fz + 14, B.IRON);
            // flare stack with burning gas
            c.fill(cx, 42, fz, cx, 50, fz, B.IRON_BARS); c.set(cx, 51, fz, B.CAMPFIRE); c.set(cx, 50, fz, B.IRON);
            // work platforms
            for (int y : new int[]{10, 18, 26}) Kit.ringWalk(c, cx, fz, (y == 10 ? 7.6 : y == 18 ? 5.9 : 5.3), y);
            Kit.lattice(c, cx + 8, fz - 3, 3, 30, B.IRON, B.IRON_BARS);
            for (int y : new int[]{10, 18, 26}) c.fill(cx + 7, y, fz - 2, cx + 8, y, fz - 1, B.SMOOTH);
            // skip hoist rails climbing to the furnace top
            for (int dx : new int[]{-1, 1}) c.line(cx + dx, 1, fz + 17, cx + dx, 40, fz + 3, B.IRON_BARS);
            for (int y = 6; y < 40; y += 8) { int z = fz + 17 - (int) Math.round((y - 1) * 14.0 / 39.0); c.fill(cx - 2, 1, z, cx - 2, y, z, B.IRON); c.fill(cx + 2, 1, z, cx + 2, y, z, B.IRON); c.fill(cx - 1, y, z, cx + 1, y, z, B.IRON); }
            c.set(cx, 14, fz + 17 - 5, B.HOPPER);
            // hot-blast stoves
            for (int sx : new int[]{-8, 8}) {
                int sxp = cx + sx, szp = 7;
                c.tubeFn(sxp, szp, 3, 1, 34, (x, y, z) -> y % 8 == 0 ? B.IRON : (c.hash(x, y, z) % 5 == 0 ? B.CG : B.CLG));
                c.dome(sxp, 34, szp, 3, steel);
                c.cyl(sxp, szp, 3.4, 1, 1, B.CBK);
                c.set(sxp, 38, szp, B.LIGHTNING_ROD);
                Kit.pipe(c, sxp, 24, szp + 3, cx + (sx < 0 ? -4 : 4), 24, fz - 5, B.CLG, B.IRON);
            }
            Kit.pipe(c, cx - 5, 24, fz - 5, cx + 5, 24, fz - 5, B.CLG, B.IRON);
            Kit.pipe(c, cx, 38, fz, cx, 38, 8, B.WEA_COPPER, B.IRON);
        }
        // dust catcher + gas main between furnaces
        c.tubeFn(52, 12, 4, 1, 26, (x, y, z) -> y % 7 == 0 ? B.IRON : B.CLG);
        c.dome(52, 26, 12, 4, B.CG);
        Kit.pipe(c, 40, 38, 19, 50, 36, 12, B.WEA_COPPER, B.IRON);
        Kit.pipe(c, 64, 38, 19, 54, 36, 12, B.WEA_COPPER, B.IRON);
        Kit.pipe(c, 52, 12, 12, 52, 12, 31, B.CLG, B.IRON);
        c.tubeFn(52, 28, 1, 1, 8, (x, y, z) -> B.CLG);
        Kit.pipeRackX(c, 8, WD - 9, 29, 7, 8);
        c.npc(36, 1, fz + 17, "keystone_steel", "worker");
        c.npc(68, 1, fz + 17, "keystone_steel", "worker");

        // ---------------- tall chimneys
        Kit.chimney(c, 12, 15, 3.6, 62, B.CR, B.CW, 5, true);
        Kit.chimney(c, 94, 22, 2.8, 46, B.CLG, B.CG, 4, true);
        Kit.pipe(c, 12, 5, 24, 36, 5, 24, B.CLG, B.IRON);

        // ---------------- rolling mill hall (x 10..76, z 38..56), gabled steel roof
        int hx1 = 10, hx2 = 76, hz1 = 38, hz2 = 56, hh = 11;
        Kit.hall(c, hx1, hz1, hx2, hz2, hh, B.CLG, B.CG, B.IRON, B.GRAY_PANE, 8, 10);
        Kit.gableX(c, hx1, hz1, hx2, hz2, hh + 1, Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, B.CLG, null);
        c.fill(hx1, hh + 1, hz1 + 1, hx2, hh + 1, hz2 - 1, B.AIR);
        for (int x = hx1 + 4; x < hx2; x += 8) { c.fill(x, hh, hz1 + 1, x, hh, hz2 - 1, B.IRON); c.fill(x, hh + 1, hz1 + 4, x, hh + 1, hz2 - 4, B.IRON); c.set(x, hh - 1, 47, B.SHROOM); c.set(x, hh - 2, 47, B.CHAIN); }
        Kit.bigDoorZ(c, 20, 25, hz2, 8); Kit.bigDoorZ(c, 40, 45, hz2, 8); Kit.bigDoorZ(c, 60, 65, hz2, 8);
        Kit.bigDoorX(c, 45, 50, hx1, 8); Kit.bigDoorX(c, 45, 50, hx2, 8);
        Kit.bridgeCrane(c, hx1 + 1, hx2 - 1, hz1 + 1, hz2 - 1, 9, 30);
        Kit.bridgeCrane(c, hx1 + 1, hx2 - 1, hz1 + 1, hz2 - 1, 9, 58);
        c.fill(hx1 + 1, 8, hz1 + 1, hx2 - 1, 8, hz1 + 1, B.CG); c.fill(hx1 + 1, 8, hz2 - 1, hx2 - 1, 8, hz2 - 1, B.CG);
        // process line: hot slab bed, roll stands, cooling table
        for (int x = hx1 + 3; x < hx2 - 2; x++) {
            c.set(x, 1, 47, (x & 1) == 0 ? B.IRON : B.GRINDSTONE.setValue(GrindstoneBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
            c.set(x, 1, 48, B.AIR);
        }
        for (int x = hx1 + 6; x < hx1 + 24; x++) c.set(x, 2, 47, B.MAGMA);  // glowing slabs
        for (int x = 20; x <= 60; x += 10) {  // roll stands
            c.fill(x, 1, 43, x, 6, 43, B.IRON); c.fill(x, 1, 52, x, 6, 52, B.IRON); c.fill(x, 6, 43, x, 6, 52, B.CY);
            c.fill(x, 4, 44, x, 4, 51, B.IRON_BARS); c.set(x, 3, 47, B.PISTON.setValue(DirectionalBlock.FACING, Direction.DOWN));
        }
        for (int x = hx1 + 20; x < hx2 - 3; x += 3) c.fill(x, 1, 41, x + 1, 1, 41, steel);
        Kit.ladleLava(c, hx1 + 3, 40, 4, 3);
        c.npc(22, 1, 50, "keystone_steel", "worker");
        c.npc(52, 1, 46, "keystone_steel", "worker");
        // outside: cooling bed of steel bars and a gantry
        for (int z = 40; z <= 54; z += 2) c.fill(hx2 + 2, 1, z, hx2 + 12, 1, z, steel);
        Kit.lattice(c, hx2 + 1, 38, 2, 8, B.CY, B.CY);

        // ---------------- steel-plate warehouse (x 80..100, z 38..58)
        Kit.hall(c, 80, 38, 100, 58, 9, B.CW, B.CG, B.CG, B.LB_PANE, 6, 7);
        Kit.gableX(c, 80, 38, 100, 58, 10, Blocks.STONE_BRICK_STAIRS, B.STONE_BR, B.CW, null);
        c.fill(81, 10, 39, 99, 10, 57, B.AIR);
        c.fill(81, 0, 39, 99, 0, 57, B.CLG);
        Kit.bigDoorZ(c, 84, 89, 58, 6); Kit.bigDoorZ(c, 92, 97, 58, 6);
        for (int x = 82; x <= 98; x += 5) for (int z = 41; z <= 54; z += 5) {
            int hgt = 1 + c.hash(x, 3, z) % 3;
            c.fill(x, 1, z, x + 2, hgt, z + 3, steel);
            c.fill(x, 0, z, x + 2, 0, z + 3, B.CY);
            c.fill(x, hgt + 1, z, x + 2, hgt + 1, z + 3, Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, net.minecraft.world.level.block.state.properties.Half.BOTTOM));
        }
        for (int z = 40; z <= 56; z += 4) { c.set(81, 8, z, B.LANTERN.setValue(LanternBlock.HANGING, true)); c.set(99, 8, z, B.LANTERN.setValue(LanternBlock.HANGING, true)); }
        c.sign(90, 6, 59, S, Blocks.DARK_OAK_WALL_SIGN, "STEEL PLATE", "WAREHOUSE", "", "");
        c.npc(90, 1, 60, "keystone_steel", "clerk");
        Kit.railLineZ(c, 59, 62, 0, 90);

        // ---------------- raw materials yard (x 2..34, z 38..60)
        Kit.pile(c, 10, 62 - 12, 10, 9, 1, B.RAW_IRON, B.RAW_IRON, B.COBBLE, B.ANDESITE);
        Kit.pile(c, 24, 62 - 8, 8, 8, 2, B.COAL, B.COAL, B.BS);
        Kit.pile(c, 7, 62 - 26, 7, 6, 3, B.GRAVEL, B.ANDESITE, B.AND_P, B.CG);
        Kit.pile(c, 26, 62 - 24, 6, 5, 4, B.DIO_P, B.SMOOTH, B.QUARTZ);   // limestone flux
        // conveyor from the piles to the furnace skips
        for (int z = 56; z >= 28; z--) c.set(31, 8, z, B.IRON_TRAP);
        for (int z = 56; z >= 28; z -= 5) c.fill(31, 1, z, 31, 7, z, B.IRON);
        for (int x = 31; x <= 70; x++) c.set(x, 8, 28 + 0, B.IRON_TRAP);
        c.fill(31, 9, 28, 70, 9, 28, B.IRON_BARS);
        for (int x = 36; x <= 70; x += 7) c.fill(x, 1, 28, x, 7, 28, B.IRON);
        Kit.lamp(c, 3, 60, 8);
        c.npc(14, 1, 60, "keystone_steel", "worker");

        // ---------------- office block (x 70..92, z 69..80), two floors, glass front
        c.fill(70, 0, 69, 92, 0, 80, B.AND_P);
        c.walls(70, 1, 69, 92, 8, 80, B.CW);
        c.walls(70, 1, 69, 92, 2, 80, B.CG);
        for (int x = 71; x < 92; x++) if ((x - 70) % 4 != 0) { c.fill(x, 4, 69, x, 6, 69, B.LB_PANE); c.fill(x, 3, 80, x, 6, 80, B.LB_PANE); }
        for (int x = 70; x <= 92; x += 4) { c.fill(x, 1, 69, x, 8, 69, B.CG); c.fill(x, 1, 80, x, 8, 80, B.CG); }
        c.fill(70, 4, 69, 92, 4, 69, B.CG);
        c.fill(70, 5, 70, 92, 5, 79, B.OAK_PLANKS);
        flatRoofBox(c, 70, 69, 92, 80, 9);
        c.door(80, 1, 69, Blocks.IRON_DOOR, N);
        c.fill(78, 1, 68, 82, 1, 68, B.CLG); c.fill(77, 6, 68, 83, 6, 68, B.CG);
        c.sign(80, 4, 68, N, Blocks.DARK_OAK_WALL_SIGN, "KEYSTONE", "STEEL WORKS", "Sales Office", "");
        for (int x = 72; x <= 90; x += 6) { c.set(x, 1, 72, B.CRAFTING); c.set(x, 1, 73, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, N)); }
        c.set(80, 1, 71, B.LECTERN);
        c.npc(80, 1, 72, "keystone_steel", "clerk");
        c.npc(84, 1, 66, "keystone_steel", "guard");
        for (int x = 72; x <= 90; x += 6) Kit.lamp(c, x, 67, 6);
        // parking bays
        for (int x = 70; x < 92; x += 3) c.fill(x, 0, 83 - 8 + 2, x, 0, 82, B.CW);

        // ---------------- substation + transformers (x 3..24, z 70..80)
        Kit.fenceBox(c, 3, 70, 24, 80, 2);
        for (int x = 6; x <= 20; x += 5) {
            c.fill(x, 1, 74, x + 2, 3, 76, B.IRON); c.fill(x, 4, 74, x + 2, 4, 76, B.CBK);
            c.set(x + 1, 5, 75, B.LIGHTNING_ROD); c.set(x, 5, 74, B.COPPER); c.set(x + 2, 5, 76, B.COPPER);
            c.fill(x + 1, 1, 77, x + 1, 1, 79, B.CBK);
        }
        Kit.lattice(c, 4, 71, 3, 22, B.IRON, B.IRON_BARS); Kit.lattice(c, 21, 71, 3, 22, B.IRON, B.IRON_BARS);
        c.fill(5, 22, 72, 22, 22, 72, B.IRON_BARS);

        // ---------------- oxygen spheres + lamps
        Kit.sphereTank(c, 34, 76, 5, 4, B.CW, B.CR);
        Kit.sphereTank(c, 43, 76, 5, 4, B.CW, B.CR);
        for (int x = 8; x < WD - 6; x += 14) Kit.lamp(c, x, 61, 8);
        for (int z = 70; z < D - 4; z += 8) { Kit.lamp(c, 49, z, 8); Kit.lamp(c, 55, z, 8); }
        // hazard curbs around stacks
        Kit.hazardEdge(c, 28, 26, 44, 26, 0); Kit.hazardEdge(c, 60, 26, 76, 26, 0);
        c.npc(52, 1, 58, "keystone_steel", "worker");
    }

    static void flatRoofBox(Canvas c, int x1, int z1, int x2, int z2, int y) {
        c.fill(x1, y, z1, x2, y, z2, B.CG);
        c.walls(x1, y + 1, z1, x2, y + 1, z2, B.CLG);
        for (int x = x1 + 3; x < x2 - 2; x += 8) { c.fill(x, y + 1, z1 + 3, x + 2, y + 2, z1 + 5, B.CLG); c.set(x + 1, y + 3, z1 + 4, B.IRON_TRAP); }
    }

    // ================================================================= ALUMINUM SMELTER 100 x 76
    static void aluminumSmelter(Canvas c) {
        final int WD = 100, D = 76;
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.CLG, B.CLG, B.CG, B.AND_P, B.CLG);
        Kit.road(c, 0, 58, WD - 1, 62, true);
        Kit.road(c, 46, 63, 50, D - 1, false);
        Kit.fence(c, 1, 1, WD - 2, D - 2, 3, 45, 51, true);
        c.fill(44, 1, D - 2, 44, 6, D - 2, B.CLB); c.fill(52, 1, D - 2, 52, 6, D - 2, B.CLB); c.fill(44, 6, D - 2, 52, 6, D - 2, B.CLB);
        c.sign(48, 5, D - 3, N, Blocks.OAK_WALL_SIGN, "BAUXITE BAY", "ALUMINUM", "SMELTER", "");
        c.npc(42, 1, D - 6, "bauxite_bay", "guard", "smelter_worker");

        // ---------------- pot-line hall (x 8..92, z 26..48): long, blue-gray, glowing pots
        int x1 = 8, x2 = 92, z1 = 26, z2 = 48, hh = 13;
        Kit.hall(c, x1, z1, x2, z2, hh, B.CCY, B.CG, B.CLG, B.LB_PANE, 9, 11);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.CBK);
        // roof: flat deck with raised monitor (louvres) on top
        c.fill(x1, hh + 1, z1, x2, hh + 1, z2, B.CG);
        c.fill(x1 + 6, hh + 2, z1 + 6, x2 - 6, hh + 3, z2 - 6, B.CLG);
        c.fill(x1 + 6, hh + 4, z1 + 6, x2 - 6, hh + 4, z2 - 6, B.CG);
        for (int x = x1 + 7; x < x2 - 6; x++) { c.fill(x, hh + 3, z1 + 6, x, hh + 3, z1 + 6, B.IRON_BARS); c.fill(x, hh + 3, z2 - 6, x, hh + 3, z2 - 6, B.IRON_BARS); }
        for (int x = x1 + 2; x < x2 - 2; x += 5) for (int z = z1 + 2; z < z2 - 2; z += 3) { if (z == 36 || z == 37) continue; c.set(x, hh + 1, z, B.SEA_LANTERN); }
        // potlines: two rows of cells with glowing metal and copper busbars
        for (int row = 0; row < 2; row++) {
            int zr = row == 0 ? 30 : 41;
            for (int x = x1 + 4; x <= x2 - 7; x += 4) {
                c.fill(x, 1, zr, x + 2, 3, zr + 3, B.CBK);
                c.fill(x + 1, 3, zr + 1, x + 1, 3, zr + 2, B.ORANGE_GLASS);
                c.fill(x + 1, 2, zr + 1, x + 1, 2, zr + 2, B.LAVA);
                c.fill(x - 1, 4, zr + 1, x + 3, 4, zr + 2, B.COPPER);
                c.set(x, 5, zr + 1, B.IRON_BARS); c.set(x + 2, 5, zr + 2, B.IRON_BARS);
                c.set(x, 3, zr - 1, B.EXP_COPPER); c.set(x + 2, 3, zr + 4, B.EXP_COPPER);
            }
            c.fill(x1 + 2, 6, zr + 1, x2 - 2, 6, zr + 1, B.EXP_CUT);
        }
        c.fill(x1 + 1, 10, 37, x2 - 1, 10, 37, B.IRON);
        Kit.bridgeCrane(c, x1 + 1, x2 - 1, z1 + 1, z2 - 1, 10, 24);
        Kit.bridgeCrane(c, x1 + 1, x2 - 1, z1 + 1, z2 - 1, 10, 62);
        Kit.bigDoorX(c, 35, 40, x1, 8); Kit.bigDoorX(c, 35, 40, x2, 8);
        Kit.bigDoorZ(c, 30, 35, z2, 8); Kit.bigDoorZ(c, 60, 65, z2, 8);
        c.npc(30, 1, 36, "bauxite_bay", "worker"); c.npc(60, 1, 37, "bauxite_bay", "worker");

        // ---------------- alumina silos (white cylinders with cone roofs) at back
        for (int i = 0; i < 4; i++) {
            int cx = 14 + i * 11, cz = 12;
            Kit.tank(c, cx, cz, 4.5, 1, 22, B.CW, B.CLG);
            c.cyl(cx, cz, 2, 24, 24, B.CLG); c.fill(cx, 25, cz, cx, 27, cz, B.IRON_BARS);
            for (int y = 4; y < 22; y += 6) c.tube(cx, cz, 4.5, y, y, B.CLB);
            Kit.hazardEdge(c, cx - 1, cz + 6, cx + 1, cz + 6, 0);
        }
        // conveyor gallery (enclosed, glass) from silos to hall
        c.fill(11, 14, 14, 55, 14, 16, B.CG); c.walls(11, 15, 14, 55, 16, 16, B.GRAY_PANE); c.fill(11, 17, 14, 55, 17, 16, B.CLG);
        for (int x = 14; x <= 54; x += 8) c.fill(x, 1, 15, x, 13, 15, B.IRON);
        c.fill(56, 14, 14, 58, 14, 24, B.CG);
        for (int z = 16; z <= 25; z += 3) c.fill(57, 1, z, 57, 13, z, B.IRON);
        // rectifier yard
        Kit.fenceBox(c, 62, 4, 94, 20, 2);
        for (int x = 65; x <= 90; x += 6) for (int z : new int[]{7, 14}) {
            c.fill(x, 1, z, x + 3, 5, z + 3, B.IRON); c.fill(x, 6, z, x + 3, 6, z + 3, B.CG);
            c.set(x + 1, 7, z + 1, B.LIGHTNING_ROD); c.set(x + 2, 7, z + 2, B.LIGHTNING_ROD);
            c.fill(x + 1, 1, z + 4, x + 2, 1, z + 5, B.CLG);
            c.fill(x, 5, z - 1, x + 3, 5, z - 1, B.EXP_COPPER);
        }
        Kit.lattice(c, 64, 21, 3, 18, B.IRON, B.IRON_BARS); Kit.lattice(c, 92, 21, 3, 18, B.IRON, B.IRON_BARS);
        c.fill(65, 18, 22, 93, 18, 22, B.IRON_BARS);
        // ---------------- red mud pond (x 66..96, z 50..72) with berm
        c.fill(67, 0, 50, 97, 0, 72, B.PACKED_MUD);
        c.walls(66, 1, 49, 98, 2, 73, B.CG);
        c.shape(67, 0, 50, 97, 0, 72, (x, y, z) -> c.pick(x, y, z, B.RED_TERRA, B.RED_TERRA, B.RED_TERRA, B.ORANGE_TERRA, B.BROWN_TERRA, B.TERRACOTTA));
        for (int x = 70; x <= 94; x += 6) c.set(x, 1, 52, Blocks.REDSTONE_LAMP.defaultBlockState());
        c.sign(82, 3, 48, N, Blocks.OAK_WALL_SIGN, "RED MUD", "DISPOSAL", "KEEP OUT", "");
        // ---------------- smoke stack, cooling cells
        Kit.chimney(c, 14, 40 + 0, 3.2, 44, B.CW, B.CLB, 6, true);
        // cast house with ingots (x 8..30, z 52..70)
        Kit.hall(c, 8, 52, 30, 68, 9, B.CLG, B.CG, B.CG, B.LB_PANE, 6, 7);
        Kit.gableX(c, 8, 52, 30, 68, 10, Blocks.STONE_BRICK_STAIRS, B.STONE_BR, B.CLG, null);
        c.fill(9, 10, 53, 29, 10, 67, B.AIR);
        for (int x = 11; x <= 27; x += 4) for (int z = 55; z <= 64; z += 3) { c.fill(x, 1, z, x + 2, 1 + c.hash(x, 5, z) % 3, z + 1, B.alu()); }
        Kit.bigDoorZ(c, 16, 21, 68, 6);
        c.npc(19, 1, 70, "bauxite_bay", "clerk");
        // office
        c.fill(32, 0, 64, 44, 0, 74, B.AND_P);
        c.walls(32, 1, 64, 44, 6, 74, B.CW); c.fill(33, 3, 64, 43, 4, 64, B.LB_PANE); c.fill(32, 7, 64, 44, 7, 74, B.CG);
        c.door(38, 1, 64, Blocks.IRON_DOOR, N);
        c.sign(38, 5, 63, N, Blocks.OAK_WALL_SIGN, "BAUXITE BAY", "SALES", "", "");
        for (int x = 8; x < WD - 6; x += 14) Kit.lamp(c, x, 57, 8);
        for (int z = 64; z < D - 3; z += 7) { Kit.lamp(c, 45, z, 8); Kit.lamp(c, 51, z, 8); }
        Kit.sphereTank(c, 56, 68, 4, 3, B.CW, B.CLB);
    }

    // ================================================================= TITANIUM WORKS 92 x 78
    static void titaniumWorks(Canvas c) {
        final int WD = 92, D = 78;
        BlockState ti = B.ti();
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.DIO_P, B.QUARTZ, B.AND_P, B.CLG, B.SMOOTH_QUARTZ);
        Kit.road(c, 0, 56, WD - 1, 60, true);
        Kit.road(c, 43, 61, 47, D - 1, false);
        Kit.fence(c, 1, 1, WD - 2, D - 2, 3, 42, 48, true);
        c.fill(41, 1, D - 2, 41, 6, D - 2, B.CW); c.fill(49, 1, D - 2, 49, 6, D - 2, B.CW); c.fill(41, 6, D - 2, 49, 6, D - 2, B.CW);
        c.sign(45, 5, D - 3, N, Blocks.BIRCH_WALL_SIGN, "NORTHFIELD", "TITANIUM", "WORKS", "");
        c.npc(40, 1, D - 6, "northfield_titanium", "guard", "titanium_tech");

        // ---------------- cooling tower + vacuum arc furnaces (tall white domed vessels)
        Kit.coolingTower(c, 14, 16, 9, 6.5, 30, B.CLG);
        c.cyl(14, 16, 8, 1, 1, B.CG);
        for (int i = 0; i < 4; i++) {
            int cx = 40 + i * 11, cz = 14;
            c.tubeFn(cx, cz, 4, 1, 22, (x, y, z) -> y % 6 == 0 ? B.IRON : (y > 17 ? B.CW : B.QUARTZ));
            c.dome(cx, 22, cz, 4, B.CW);
            c.fill(cx - 1, 7, cz + 5, cx + 1, 10, cz + 5, B.LB_GLASS);   // viewing port
            c.cyl(cx, cz, 4.5, 1, 1, B.CY);
            c.fill(cx, 27, cz, cx, 31, cz, B.IRON);   // electrode ram
            c.fill(cx - 1, 27, cz - 1, cx + 1, 27, cz + 1, B.CG);
            Kit.ringWalk(c, cx, cz, 5, 12);
            c.ladder(cx + 6, 1, 12, cz, E);
            Kit.pipe(c, cx, 30, cz, cx, 30, cz + 10, B.CLG, B.IRON);
        }
        Kit.pipe(c, 38, 16, 22, 78, 16, 22, B.CLG, B.IRON);
        // ---------------- kroll reactor hall with glass roof lanterns (x 30..80, z 28..48)
        Kit.hall(c, 30, 28, 80, 48, 10, B.CW, B.CLG, B.QUARTZ_PIL, B.LB_GLASS, 5, 8);
        c.fill(31, 0, 29, 79, 0, 47, B.SMOOTH_QUARTZ);
        c.fill(30, 11, 28, 80, 11, 48, B.CLG);
        c.fill(34, 12, 32, 76, 12, 44, B.LB_GLASS);
        c.walls(34, 11, 32, 76, 12, 44, B.CW);
        c.fill(34, 11, 32, 76, 11, 44, B.AIR);
        for (int x = 34; x <= 76; x += 6) c.fill(x, 11, 32, x, 12, 44, B.CW);
        for (int x = 36; x <= 74; x += 6) c.set(x, 10, 38, B.SEA_LANTERN);
        for (int x = 36; x <= 72; x += 9) {
            c.tubeFn(x, 35, 2, 1, 6, (xx, y, z) -> y == 3 ? B.CY : B.CG); c.cyl(x, 35, 2, 7, 7, B.IRON);
            c.tubeFn(x, 42, 2, 1, 6, (xx, y, z) -> y == 3 ? B.CY : B.CG); c.cyl(x, 42, 2, 7, 7, B.IRON);
            c.fill(x, 8, 35, x, 9, 42, B.IRON_BARS);
        }
        // titanium sponge crates + ingot racks
        for (int x = 34; x <= 76; x += 6) { c.fill(x, 1, 30, x + 1, 2, 30, ti); }
        c.fill(33, 1, 46, 77, 1, 46, B.CG);
        for (int x = 34; x <= 74; x += 5) c.fill(x, 2, 46, x + 2, 3, 46, ti);
        Kit.bigDoorZ(c, 40, 45, 48, 8); Kit.bigDoorZ(c, 62, 67, 48, 8);
        Kit.bridgeCrane(c, 31, 79, 29, 47, 9, 50);
        c.npc(45, 1, 40, "northfield_titanium", "worker");
        c.npc(64, 1, 38, "northfield_titanium", "worker");
        // ---------------- argon spheres (right) and gas bottles
        Kit.sphereTank(c, 74, 12, 6, 4, B.CW, B.CLB);
        Kit.sphereTank(c, 85, 20, 5, 3, B.CW, B.CLB);
        Kit.fenceBox(c, 66, 3, 90, 28, 2);
        for (int x = 69; x < 85; x += 2) { c.fill(x, 1, 25, x, 3, 25, B.CLG); c.set(x, 4, 25, B.CLB); }
        Kit.pipe(c, 74, 5, 18, 74, 5, 28, B.CLG, B.IRON);
        // ---------------- laboratory (west), glass-fronted
        c.fill(4, 0, 34, 24, 0, 52, B.QUARTZ);
        c.walls(4, 1, 34, 24, 8, 52, B.CW);
        c.fill(5, 2, 52, 23, 6, 52, B.LB_GLASS); c.fill(5, 2, 34, 23, 6, 34, B.LB_GLASS);
        c.fill(4, 9, 34, 24, 9, 52, B.CG); c.walls(4, 10, 34, 24, 10, 52, B.CLG);
        for (int x = 4; x <= 24; x += 5) { c.fill(x, 1, 52, x, 8, 52, B.QUARTZ_PIL); c.fill(x, 1, 34, x, 8, 34, B.QUARTZ_PIL); }
        c.door(14, 1, 52, Blocks.IRON_DOOR, S);
        for (int x = 7; x <= 21; x += 4) { c.fill(x, 1, 40, x + 2, 1, 40, B.CRAFTING); c.set(x + 1, 2, 40, B.END_ROD); }
        c.sign(14, 6, 53, S, Blocks.BIRCH_WALL_SIGN, "MATERIALS", "LAB", "", "");
        c.npc(14, 1, 44, "northfield_titanium", "clerk");
        // roof solar panels
        for (int x = 6; x <= 22; x += 4) c.fill(x, 11, 36, x + 2, 11, 40, B.LAPIS);
        // loading dock
        c.fill(60, 0, 50, 80, 0, 54, B.CG); Kit.hazardEdge(c, 60, 55, 80, 55, 0);
        for (int x = 8; x < WD - 6; x += 12) Kit.lamp(c, x, 55, 8);
        for (int z = 62; z < D - 4; z += 7) { Kit.lamp(c, 42, z, 8); Kit.lamp(c, 48, z, 8); }
        // pallet yard of titanium blocks near gate
        for (int x = 56; x <= 84; x += 7) for (int z = 62; z <= 72; z += 5) { c.fill(x, 1, z, x + 3, 1 + c.hash(x, 8, z) % 2, z + 2, ti); c.fill(x, 0, z, x + 3, 0, z + 2, B.OAK_PLANKS); }
    }

    // ================================================================= SUPERALLOY FOUNDRY 90 x 72
    static void foundry(Canvas c) {
        final int WD = 90, D = 72;
        BlockState inc = B.inconel(), nick = B.nickel();
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.BS, B.BS_P, B.DEEP_P, B.CBK, B.BS);
        Kit.road(c, 0, 54, WD - 1, 58, true);
        Kit.road(c, 41, 59, 45, D - 1, false);
        Kit.fence(c, 1, 1, WD - 2, D - 2, 3, 40, 46, true);
        c.fill(39, 1, D - 2, 39, 6, D - 2, B.BS_BR); c.fill(47, 1, D - 2, 47, 6, D - 2, B.BS_BR); c.fill(39, 6, D - 2, 47, 6, D - 2, B.BS_BR);
        c.sign(43, 5, D - 3, N, Blocks.CRIMSON_WALL_SIGN, "APEX", "SUPERALLOYS", "FOUNDRY", "");
        c.npc(38, 1, D - 6, "apex_superalloys", "guard", "foundry_worker");
        // ---------------- main foundry hall (x 16..74, z 22..44) dark, glowing
        int x1 = 16, x2 = 74, z1 = 22, z2 = 44, hh = 12;
        Kit.hall(c, x1, z1, x2, z2, hh, B.DEEP_BR, B.BS_BR, B.BS_P, B.ORANGE_PANE, 8, 9);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.BS);
        Kit.gableX(c, x1, z1, x2, z2, hh + 1, Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, B.DEEP_BR, null);
        c.fill(x1 + 1, hh + 1, z1 + 1, x2 - 1, hh + 1, z2 - 1, B.AIR);
        for (int x = x1 + 4; x < x2; x += 8) { c.fill(x, hh, z1 + 1, x, hh, z2 - 1, B.IRON); c.set(x, hh - 1, 33, B.SHROOM); }
        // roof vents with glow
        for (int x = x1 + 6; x < x2; x += 14) { c.fill(x, hh + 7, 32, x + 1, hh + 7, 33, B.CBK); c.set(x, hh + 7, 32, B.MAGMA); }
        // induction furnaces: large iron-clad crucibles with lava
        for (int i = 0; i < 4; i++) {
            int cx = 26 + i * 13, cz = 28;
            c.hollowCyl(cx, cz, 3.5, 1, 5, B.IRON, B.AIR);
            c.cyl(cx, cz, 2.6, 1, 4, B.LAVA); c.cyl(cx, cz, 3.5, 1, 1, B.IRON);
            c.tube(cx, cz, 4.5, 2, 4, B.COPPER);  // induction coil
            c.tube(cx, cz, 4.5, 3, 3, B.WEA_COPPER);
            c.fill(cx - 5, 1, cz + 5, cx + 5, 1, cz + 5, B.CY);
            c.fill(cx + 5, 1, cz - 1, cx + 5, 7, cz - 1, B.IRON);
            Kit.pipe(c, cx, 6, cz - 4, cx, 6, z1 + 1, B.CBK, B.IRON);
            c.set(cx, 4, cz + 4, B.LAVA_CAULDRON);
        }
        // pouring line: ladle on crane, mould row with ingots
        Kit.bridgeCrane(c, x1 + 1, x2 - 1, z1 + 1, z2 - 1, 10, 40);
        Kit.bridgeCrane(c, x1 + 1, x2 - 1, z1 + 1, z2 - 1, 10, 56);
        for (int x = 22; x <= 66; x += 4) { c.fill(x, 1, 38, x + 2, 1, 39, B.CBK); c.fill(x + 1, 1, 38, x + 1, 1, 39, B.MAGMA); }
        for (int x = 24; x <= 66; x += 8) c.fill(x, 1, 41, x + 1, 2 + c.hash(x, 4, 1) % 2, 42, c.hash(x, 9, 9) % 2 == 0 ? inc : nick);
        Kit.bigDoorZ(c, 30, 35, z2, 9); Kit.bigDoorZ(c, 54, 59, z2, 9);
        Kit.bigDoorX(c, 30, 36, x1, 8); Kit.bigDoorX(c, 30, 36, x2, 8);
        c.npc(30, 1, 41, "apex_superalloys", "worker"); c.npc(52, 1, 41, "apex_superalloys", "worker");
        // ---------------- chimneys (dark, red bands) + dust collector
        Kit.chimney(c, 10, 14, 3.2, 50, B.CBK, B.CR, 6, true);
        Kit.chimney(c, 80, 14, 3.2, 44, B.CBK, B.CR, 6, true);
        Kit.pipe(c, 10, 6, 22, 25, 6, 22, B.CBK, B.IRON);
        Kit.pipeRackX(c, 14, 76, 14, 7, 8);
        for (int cx : new int[]{30, 45, 60}) { c.tubeFn(cx, 8, 2.5, 1, 16, (x, y, z) -> y % 5 == 0 ? B.IRON : B.CG); c.dome(cx, 16, 8, 2.5, B.CBK); }
        // ---------------- vacuum induction melting shed + jet engine test cell (east)
        Kit.hall(c, 60, 4, 86, 12, 8, B.CG, B.CBK, B.IRON, null, 0, 0);
        // heat-treat furnaces row (south-west), glass-fronted with magma glow
        for (int i = 0; i < 4; i++) {
            int x = 6 + i * 8; c.fill(x, 1, 36, x + 5, 5, 44, B.BS_BR); c.fill(x + 1, 2, 44, x + 4, 3, 44, B.ORANGE_GLASS);
            c.fill(x + 1, 1, 45, x + 4, 1, 45, B.MAGMA);
            c.set(x + 2, 6, 40, B.CAMPFIRE);
        }
        // engine test cell: nozzle cone made of inconel
        int ex = 74, ez = 70;
        Kit.hall(c, 44 + 0, 46, 62, 52, 6, B.CG, B.CBK, B.IRON, null, 0, 0);
        c.fill(45, 1, 47, 61, 5, 51, B.AIR);
        c.tube(52, 49, 2, 2, 4, inc); c.tube(52, 49, 3, 5, 5, inc);
        c.fill(46, 2, 49, 62, 3, 49, B.CBK);
        c.fill(63, 2, 49, 63, 4, 49, B.ORANGE_GLASS);
        c.fill(44, 7, 46, 62, 7, 52, B.CG);
        c.sign(53, 4, 53, S, Blocks.CRIMSON_WALL_SIGN, "ENGINE", "TEST CELL", "", "");
        // office
        c.fill(60, 0, 60, 76, 0, 70, B.BS_P);
        c.walls(60, 1, 60, 76, 6, 70, B.BS_BR);
        c.fill(61, 3, 60, 75, 4, 60, B.ORANGE_PANE);
        c.fill(60, 7, 60, 76, 7, 70, B.DEEP_T);
        c.door(68, 1, 60, Blocks.IRON_DOOR, N);
        c.sign(68, 5, 59, N, Blocks.CRIMSON_WALL_SIGN, "APEX", "SUPERALLOYS", "Sales", "");
        c.set(68, 1, 63, B.LECTERN);
        c.npc(68, 1, 64, "apex_superalloys", "clerk");
        // scrap/ingot yard
        for (int x = 6; x < 30; x += 6) for (int z = 62; z < 70; z += 4) { c.fill(x, 1, z, x + 3, 1 + c.hash(x, 2, z) % 2, z + 2, c.hash(x, 5, z) % 2 == 0 ? inc : nick); }
        Kit.sphereTank(c, 84, 40, 4, 3, B.CG, B.CR);
        for (int x = 6; x < WD - 6; x += 12) Kit.lamp(c, x, 53, 8);
        for (int z = 60; z < D - 3; z += 7) { Kit.lamp(c, 40, z, 8); Kit.lamp(c, 46, z, 8); }
    }
}
