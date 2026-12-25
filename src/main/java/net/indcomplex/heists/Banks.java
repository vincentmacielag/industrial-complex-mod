/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.world.B;
import net.indcomplex.world.Canvas;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Bank designs. All: local +z = front; every one has a vault with a real vault door, shelves, crates, cameras, sirens and 3-4 guards (post "bank"). */
public final class Banks {
    private Banks() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    /** Back half of every full bank: vault + tellers + lobby furniture + guards. */
    static void hall(Canvas c, Design.Rec r, int x1, int z1, int x2, int z2, int h, int hw, int vd, BlockState floorA, BlockState floorB, String company) {
        int cx = (x1 + x2) / 2;
        checker(c, x1 + 1, z1 + 1, x2 - 1, z2 - 1, floorA, floorB);
        int zf = Parts.vault(c, r, cx, z1, hw, vd);
        int zc = zf + 4;
        Parts.tellers(c, x1 + 1, x2 - 1, zc, x2 - 5, h, company);
        c.npc(x2 - 5, 1, zc - 2, company, "clerk");
        // lobby: benches, writing lecterns, ceiling lights, a plant at each side
        for (int x = x1 + 4; x <= x2 - 4; x += 5) { c.stair(x, 1, zc + 4, Blocks.DARK_OAK_STAIRS, S, false); c.stair(x + 1, 1, zc + 4, Blocks.DARK_OAK_STAIRS, S, false); }
        for (int x = x1 + 3; x <= x2 - 3; x += 6) c.set(x, 1, z2 - 2, B.LECTERN);
        for (int z = z1 + 5; z < z2; z += 5) for (int x = x1 + 4; x < x2; x += 6) c.set(x, h, z, B.SEA_LANTERN);
        Parts.bush(c, x1 + 2, z2 - 2); Parts.bush(c, x2 - 2, z2 - 2);
        c.regBlock(cx, h - 1, z2 - 1, "indcomplex:security_camera", N);
        c.regBlock(x1 + 1, h - 1, zc + 3, "indcomplex:security_camera", E);
        c.regBlock(x2 - 1, h - 1, zc + 3, "indcomplex:alarm_siren", W);
        c.regBlock(x1 + 1, h - 1, zc + 7, "indcomplex:alarm_siren", E);
        Parts.bankGuards(c, x1, x2, z1, z2, zf, cx);
    }
    static void checker(Canvas c, int x1, int z1, int x2, int z2, BlockState a, BlockState b) { Parts.checker(c, x1, z1, x2, z2, 0, a, b); }

    static void entrance(Canvas c, int cx, int z, Block door) {
        c.clear(cx - 1, 1, z, cx + 2, 3, z);
        c.door(cx, 1, z, door, S); c.door(cx + 1, 1, z, door, S);
        c.fill(cx - 1, 1, z, cx - 1, 3, z, B.GLASS_PANE); c.fill(cx + 2, 1, z, cx + 2, 3, z, B.GLASS_PANE);
    }

    // =========================================================================================== NATIONAL (marble, columns, dome)
    public static Design national(String id, String l1, String l2, boolean dark) {
        BlockState wall = dark ? B.DEEP_BR : B.SMOOTH_QUARTZ, trim = dark ? B.DEEP_P : B.QUARTZ, col = dark ? B.DEEP_C : B.QUARTZ_PIL, base = dark ? B.DEEP_T : B.STONE_BR;
        BlockState fa = dark ? B.DEEP_P : B.DIO_P, fb = dark ? B.BS_P : B.AND_P, dome = dark ? B.OXI_CUT : B.OXI_CUT;
        return new Design(id, l1 + " " + l2, 40, 38, "bank", (c, r) -> {
            final int x1 = 3, x2 = 36, z1 = 2, z2 = 29, h = 10, cx = 19;
            Parts.ground(c, base);
            c.fill(x1, 1, z1, x2, h - 1, z2, B.AIR);
            c.fill(x1, 0, z1, x2, 0, z2, fa);
            // outer walls, plinth course, pilasters and tall windows
            c.walls(x1, 1, z1, x2, h - 1, z2, wall);
            c.walls(x1, 1, z1, x2, 1, z2, base);
            for (int x = x1 + 3; x < x2; x += 4) { c.fill(x, 1, z1, x, h - 1, z1, col); c.fill(x, 1, z2, x, h - 1, z2, col); }
            for (int z = z1 + 4; z < z2 - 2; z += 4) { c.fill(x1, 1, z, x1, h - 1, z, col); c.fill(x2, 1, z, x2, h - 1, z, col); }
            for (int z = z1 + 5; z < z2 - 3; z += 4) for (int xx : new int[]{x1, x2}) { c.fill(xx, 3, z, xx, 7, z + 1, B.GLASS_PANE); }
            for (int x = x1 + 5; x < x2 - 3; x += 4) { c.fill(x, 3, z1, x + 1, 7, z1, B.GLASS_PANE); }
            // cornice + roof slab + parapet
            c.fill(x1 - 1, h, z1 - 1, x2 + 1, h, z2 + 1, trim);
            c.walls(x1 - 1, h + 1, z1 - 1, x2 + 1, h + 1, z2 + 1, trim);
            c.fill(x1, h, z1, x2, h, z2, B.SMOOTH_QUARTZ);
            // portico: 8 columns, entablature, pediment
            int pz = z2 + 4;
            c.fill(x1 - 1, 0, z2 + 1, x2 + 1, 0, pz + 1, trim);
            c.fill(x1 - 1, 1, z2 + 1, x2 + 1, 1, z2 + 1, B.AIR);
            for (int i = 0; i < 8; i++) { int x = x1 + 1 + i * ((x2 - x1 - 2) / 7); c.fill(x, 1, pz, x, h - 1, pz, col); c.set(x, 1, pz, B.QUARTZ); c.set(x, h - 1, pz, trim); }
            c.fill(x1 - 1, h, z2 + 1, x2 + 1, h, pz + 1, trim);
            c.fill(x1 - 1, h + 1, z2 + 1, x2 + 1, h + 1, pz + 1, B.QUARTZ_BR);
            for (int k = 0; k < 7; k++) { int hw = 15 - 2 * k; c.fill(cx - hw, h + 2 + k, pz - 1, cx + hw, h + 2 + k, pz + 1, k == 0 ? trim : wall); }
            c.fill(cx - 3, h + 3, pz - 1, cx + 3, h + 4, pz - 1, B.GOLD);   // gilt crest on the tympanum
            // steps
            for (int i = 0; i < 3; i++) c.fill(cx - 4 - i, 0, pz + 2 + i, cx + 5 + i, 0, pz + 2 + i, B.QUARTZ);
            entrance(c, cx, z2, Blocks.DARK_OAK_DOOR);
            c.fill(cx - 2, h - 3, z2, cx + 3, h - 3, z2, B.GOLD);
            // central dome over the lobby (open ceiling), drum + lantern
            int dz = z2 - 12;
            c.fill(cx - 5, h, dz - 5, cx + 5, h, dz + 5, B.AIR);
            c.cyl(cx, dz, 5.5, h, h, B.AIR);
            c.tube(cx, dz, 6, h + 1, h + 2, wall);
            for (int a = 0; a < 8; a++) { int wx = cx + (int) Math.round(Math.cos(a * Math.PI / 4) * 6), wz = dz + (int) Math.round(Math.sin(a * Math.PI / 4) * 6); c.set(wx, h + 1, wz, B.GLASS); c.set(wx, h + 2, wz, B.GLASS); }
            c.dome(cx, h + 3, dz, 6, dome);
            c.set(cx, h + 10, dz, B.LIGHTNING_ROD);
            c.fill(cx, h + 6, dz, cx, h + 8, dz, B.CHAIN); c.set(cx, h + 5, dz, B.LANTERN);
            // sign + banners + lamps + planters
            Parts.nameSign(c, cx, h + 1, pz + 2, l1, l2, "", "");
            for (int x : new int[]{x1 + 1, x2 - 1}) for (int y = 3; y <= 4; y++) c.fill(x, y, pz + 1, x, y, pz + 1, B.AIR);
            c.banner(x1 + 5, h - 2, pz + 1, S, Blocks.BLUE_WALL_BANNER); c.banner(x2 - 5, h - 2, pz + 1, S, Blocks.BLUE_WALL_BANNER);
            for (int x : new int[]{x1 - 1, x2 + 1}) { Parts.lamp(c, x, z2 + 7, 3); Parts.lamp(c, x, 8, 3); }
            Parts.planterRow(c, x1, x1 + 4, pz + 6); Parts.planterRow(c, x2 - 4, x2, pz + 6);
            hall(c, r, x1 + 1, z1 + 1, x2 - 1, z2 - 1, h, 6, 8, fa, fb, "industrial_bank");
        });
    }

    // =========================================================================================== SAVINGS & LOAN (brick, gable, clock tower)
    public static Design savings(String id, String l1, String l2, BlockState wall, BlockState roof, Block roofStair, BlockState trim) {
        return new Design(id, l1 + " " + l2, 32, 36, "bank", (c, r) -> {
            final int x1 = 3, x2 = 28, z1 = 2, z2 = 27, h = 8, cx = 15;
            Parts.ground(c, B.STONE_BR);
            c.fill(x1, 1, z1, x2, h - 1, z2, B.AIR);
            c.fill(x1, 0, z1, x2, 0, z2, B.DARK_PLANKS);
            c.walls(x1, 1, z1, x2, h - 1, z2, wall);
            c.walls(x1, 1, z1, x2, 1, z2, B.STONE_BR);
            for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.fill(k[0], 1, k[1], k[0], h - 1, k[1], trim);
            for (int x = x1 + 4; x < x2 - 2; x += 4) for (int zz : new int[]{z1, z2}) { c.fill(x, 3, zz, x + 1, 5, zz, B.GLASS_PANE); c.fill(x, 6, zz, x + 1, 6, zz, B.STONE_BR); c.slab(x, 2, zz, Blocks.STONE_BRICK_SLAB, true); }
            for (int z = z1 + 4; z < z2 - 2; z += 4) for (int xx : new int[]{x1, x2}) { c.fill(xx, 3, z, xx, 5, z + 1, B.GLASS_PANE); c.fill(xx, 6, z, xx, 6, z + 1, B.STONE_BR); }
            c.fill(x1, h, z1, x2, h, z2, B.DARK_PLANKS);
            // cornice, parapet and a stepped brick pediment over the entrance bay
            c.fill(x1 - 1, h, z1 - 1, x2 + 1, h, z2 + 1, B.STONE_BR);
            c.walls(x1 - 1, h + 1, z1 - 1, x2 + 1, h + 1, z2 + 1, wall);
            c.walls(x1 - 1, h + 2, z1 - 1, x2 + 1, h + 2, z2 + 1, B.STONE_BR);
            for (int k = 0; k < 4; k++) c.fill(cx - 5 + k * 2, h + 3 + k, z2, cx + 6 - k * 2, h + 3 + k, z2, k % 2 == 0 ? trim : wall);
            c.fill(cx - 5, h + 1, z2, cx + 6, h + 2, z2, wall);
            for (int x = x1 + 2; x <= x2 - 2; x += 2) c.set(x, h + 2, z2 + 1 - 1, B.STONE_BR);
            // front porch + awning
            int pz = z2 + 3;
            c.fill(cx - 5, 0, z2 + 1, cx + 6, 0, pz, B.STONE_BR);
            for (int x : new int[]{cx - 4, cx + 5}) { c.fill(x, 1, pz, x, 5, pz, B.DARK_LOG); }
            c.fill(cx - 5, 6, z2 + 1, cx + 6, 6, pz, B.DARK_PLANKS);
            for (int x = cx - 5; x <= cx + 6; x++) c.stair(x, 7, pz, Blocks.DARK_OAK_STAIRS, S, false);
            Banks.entrance(c, cx, z2, Blocks.OAK_DOOR);
            Parts.nameSign(c, cx, 5, z2 + 1, l1, l2, "", "");
            // clock tower: front-left corner, 7x7, pyramid roof, four clock faces
            int tx1 = x1 - 3, tz2 = z2 + 2, tx2 = tx1 + 6, tz1 = tz2 - 6;
            c.fill(tx1, 0, tz1, tx2, 0, tz2, B.STONE_BR);
            c.fill(tx1, 1, tz1, tx2, 17, tz2, wall);
            c.fill(tx1 + 1, 1, tz1 + 1, tx2 - 1, 17, tz2 - 1, B.AIR);
            for (int[] k : new int[][]{{tx1, tz1}, {tx2, tz1}, {tx1, tz2}, {tx2, tz2}}) c.fill(k[0], 1, k[1], k[0], 17, k[1], trim);
            c.fill(tx1, 11, tz1, tx2, 11, tz2, B.STONE_BR); c.fill(tx1, 18, tz1, tx2, 18, tz2, B.STONE_BR);
            int tcx = (tx1 + tx2) / 2, tcz = (tz1 + tz2) / 2;
            c.fill(tcx - 1, 13, tz2, tcx + 1, 15, tz2, B.CW); c.fill(tcx, 13, tz2, tcx, 15, tz2, B.CBK); c.fill(tcx - 1, 14, tz2, tcx, 14, tz2, B.CBK);
            c.fill(tcx - 1, 13, tz1, tcx + 1, 15, tz1, B.CW); c.fill(tcx, 13, tz1, tcx, 15, tz1, B.CBK); c.fill(tcx, 14, tz1, tcx + 1, 14, tz1, B.CBK);
            c.fill(tx1, 13, tcz - 1, tx1, 15, tcz + 1, B.CW); c.fill(tx1, 13, tcz, tx1, 15, tcz, B.CBK); c.fill(tx1, 14, tcz, tx1, 14, tcz + 1, B.CBK);
            c.fill(tx2, 13, tcz - 1, tx2, 15, tcz + 1, B.CW); c.fill(tx2, 13, tcz, tx2, 15, tcz, B.CBK); c.fill(tx2, 14, tcz - 1, tx2, 14, tcz, B.CBK);
            for (int k = 0; k < 4; k++) c.fill(tx1 + k, 19 + k, tz1 + k, tx2 - k, 19 + k, tz2 - k, k % 2 == 0 ? roof : B.DEEP_T);
            c.set(tcx, 23, tcz, B.LIGHTNING_ROD);
            for (int x : new int[]{x1 + 5, x2 - 5}) { Parts.lamp(c, x, z2 + 6, 3); }
            Parts.planterRow(c, x1 + 3, cx - 7, z2 + 5); Parts.planterRow(c, cx + 8, x2 - 2, z2 + 5);
            hall(c, r, x1 + 1, z1 + 1, x2 - 1, z2 - 1, h, 5, 7, B.DARK_PLANKS, B.SPRUCE_PLANKS, "industrial_bank");
        });
    }

    // =========================================================================================== TRUST (modern concrete + glass)
    public static Design trust(String id, String l1, String l2, BlockState concrete, BlockState accent) {
        return new Design(id, l1 + " " + l2, 38, 36, "bank", (c, r) -> {
            final int x1 = 3, x2 = 34, z1 = 2, z2 = 26, h = 8, cx = 18;
            Parts.ground(c, B.CLG);
            c.fill(x1, 1, z1, x2, h - 1, z2, B.AIR);
            c.fill(x1, 0, z1, x2, 0, z2, B.AND_P);
            c.walls(x1, 1, z1, x2, h - 1, z2, concrete);
            // glass curtain wall across the front with fins
            c.fill(x1 + 1, 1, z2, x2 - 1, h - 1, z2, B.GRAY_GLASS);
            for (int x = x1 + 1; x < x2; x += 3) c.fill(x, 1, z2, x, h, z2, B.CBK);
            for (int z = z1 + 3; z < z2 - 2; z += 5) for (int xx : new int[]{x1, x2}) c.fill(xx, 2, z, xx, h - 2, z + 1, B.GRAY_GLASS);
            c.fill(x1 + 3, 2, z1, x2 - 3, 3, z1, B.GRAY_GLASS);
            // floating slab roof with overhang on thin columns
            c.fill(x1 - 1, h, z1 - 1, x2 + 1, h, z2 + 6, B.CLG);
            c.walls(x1 - 1, h + 1, z1 - 1, x2 + 1, h + 1, z2 + 6, B.CG);
            for (int x = x1 + 2; x <= x2 - 2; x += 6) { c.fill(x, 1, z2 + 6, x, h - 1, z2 + 6, B.CBK); c.set(x, h - 1, z2 + 5, B.SEA_LANTERN); }
            c.fill(x1, h - 1, z2 + 1, x2, h - 1, z2 + 5, B.AIR);
            for (int x = x1 + 2; x <= x2 - 2; x += 4) for (int z = z2 + 2; z <= z2 + 5; z += 3) c.set(x, h, z, accent);
            c.fill(x1 + 8, h + 1, z2 + 2, x2 - 8, h + 3, z2 + 2, accent);   // combbuild: the board sits on the roof
            // entrance: revolving-door style double glass door
            Banks.entrance(c, cx, z2, Blocks.DARK_OAK_DOOR);
            c.fill(cx - 3, 0, z2 + 1, cx + 4, 0, z2 + 5, B.QUARTZ);
            // sculpture: a gold sphere on a plinth + reflecting pool
            c.fill(x2 + 0, 0, z2 + 7, x2 - 6, 0, z2 + 7, B.AIR);
            c.fill(x1 + 3, 0, z2 + 8, x1 + 9, 0, z2 + 11, B.WATER); c.walls(x1 + 3, 0, z2 + 8, x1 + 9, 0, z2 + 11, B.QUARTZ);
            c.fill(x1 + 3, 0, z2 + 8, x1 + 9, 0, z2 + 11, B.WATER);
            c.fill(x1 + 6, 1, z2 + 9, x1 + 6, 2, z2 + 9, B.QUARTZ); c.sphere(x1 + 6, 4, z2 + 9, 1.6, B.GOLD, false);
            Parts.nameSign(c, cx, h, z2 + 7, l1, l2, "", "");
            c.sign(cx + 5, 3, z2 + 1, S, Blocks.DARK_OAK_WALL_SIGN, "");
            for (int x : new int[]{x1, x2}) { Parts.lamp(c, x, z2 + 8, 3); }
            Parts.planterRow(c, x2 - 8, x2, z2 + 10);
            hall(c, r, x1 + 1, z1 + 1, x2 - 1, z2 - 1, h, 6, 7, B.AND_P, B.DIO_P, "industrial_bank");
        });
    }

    // =========================================================================================== OLD WEST (false front, porch)
    public static Design west(String id, String l1, String l2) {
        return new Design(id, l1 + " " + l2, 28, 28, "bank", (c, r) -> {
            final int x1 = 3, x2 = 24, z1 = 2, z2 = 19, h = 6, cx = 13;
            Parts.ground(c, B.COARSE);
            c.fill(x1, 1, z1, x2, h - 1, z2, B.AIR);
            c.fill(x1, 0, z1, x2, 0, z2, B.SPRUCE_PLANKS);
            c.walls(x1, 1, z1, x2, h - 1, z2, B.OAK_PLANKS);
            for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.fill(k[0], 1, k[1], k[0], h + 3, k[1], B.DARK_LOG);
            // false front rises above the roofline
            c.fill(x1, h, z2, x2, h + 3, z2, B.OAK_PLANKS);
            for (int x = x1 + 1; x < x2; x += 3) c.fill(x, h + 1, z2, x + 1, h + 2, z2, B.DARK_PLANKS);
            c.fill(x1 + 4, h + 3, z2, x2 - 4, h + 4, z2, B.DARK_PLANKS);
            c.fill(x1, h, z1, x2, h, z2 - 1, B.DARK_PLANKS);
            for (int x = x1 + 3; x < x2 - 2; x += 5) { c.fill(x, 2, z2, x + 1, 3, z2, B.GLASS_PANE); c.fill(x, 4, z2, x + 1, 4, z2, B.IRON_BARS); c.fill(x, 1, z2, x + 1, 1, z2, B.IRON_BARS); }
            for (int z = z1 + 4; z < z2 - 3; z += 5) for (int xx : new int[]{x1, x2}) c.fill(xx, 2, z, xx, 3, z + 1, B.IRON_BARS);
            Banks.entrance(c, cx, z2, Blocks.SPRUCE_DOOR);
            // porch roof on posts, hitching rail, barrels
            for (int x = x1; x <= x2; x += 7) c.fill(x, 1, z2 + 4, x, 4, z2 + 4, B.DARK_FENCE);
            c.fill(x1, 5, z2 + 1, x2, 5, z2 + 4, B.SPRUCE_PLANKS);
            for (int x = x1; x <= x2; x++) c.stair(x, 6, z2 + 4, Blocks.SPRUCE_STAIRS, S, false);
            c.fill(x1, 0, z2 + 1, x2, 0, z2 + 4, B.DARK_PLANKS);
            for (int x = x1 + 2; x <= x2 - 2; x += 6) { c.set(x, 1, z2 + 8, B.DARK_FENCE); c.set(x + 1, 1, z2 + 8, B.DARK_FENCE); c.set(x, 2, z2 + 8, B.DARK_FENCE); c.set(x + 1, 2, z2 + 8, B.DARK_FENCE); }
            c.set(x1 + 1, 1, z2 + 2, B.BARREL); c.set(x2 - 1, 1, z2 + 2, B.BARREL); c.set(x2 - 1, 2, z2 + 2, B.BARREL);
            Parts.nameSign(c, cx, h + 2, z2 + 1, l1, l2, "", "");
            Parts.lamp(c, x1 - 1, z2 + 5, 3); Parts.lamp(c, x2 + 1, z2 + 5, 3);
            hall(c, r, x1 + 1, z1 + 1, x2 - 1, z2 - 1, h, 4, 5, B.SPRUCE_PLANKS, B.OAK_PLANKS, "industrial_bank");
        });
    }

    // =========================================================================================== BRANCH (town / port): small, wall safe
    public static Design branch(String id, String l1, String l2, BlockState wall, BlockState roof, Block stair) {
        return new Design(id, l1 + " " + l2, 20, 22, "branch", (c, r) -> {
            final int x1 = 2, x2 = 17, z1 = 2, z2 = 14, h = 5, cx = 9;
            Parts.ground(c, B.STONE_BR);
            c.fill(x1, 1, z1, x2, h - 1, z2, B.AIR);
            c.fill(x1, 0, z1, x2, 0, z2, B.DARK_PLANKS);
            c.walls(x1, 1, z1, x2, h - 1, z2, wall);
            c.walls(x1, 1, z1, x2, 1, z2, B.STONE_BR);
            for (int[] k : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.fill(k[0], 1, k[1], k[0], h - 1, k[1], B.STONE_BR);
            for (int x = x1 + 3; x < x2 - 2; x += 5) { c.fill(x, 2, z2, x + 1, 3, z2, B.GLASS_PANE); c.fill(x, 2, z1, x + 1, 3, z1, B.GLASS_PANE); }
            c.fill(x1, h, z1, x2, h, z2, B.DARK_PLANKS);
            c.fill(x1 - 1, h, z1 - 1, x2 + 1, h, z2 + 1, roof);
            c.walls(x1 - 1, h + 1, z1 - 1, x2 + 1, h + 1, z2 + 1, wall);
            for (int x = x1 - 1; x <= x2 + 1; x += 2) { c.set(x, h + 2, z1 - 1, B.STONE_BR); c.set(x, h + 2, z2 + 1, B.STONE_BR); }
            for (int x = x1 + 2; x <= x2 - 2; x++) c.stair(x, 5, z2 + 1, stair, S, true);
            for (int k = 0; k < 3; k++) c.fill(cx - 3 + k, h + 2 + k, z2 + 1, cx + 4 - k, h + 2 + k, z2 + 1, wall);
            Banks.entrance(c, cx, z2, Blocks.OAK_DOOR);
            Parts.nameSign(c, cx, 4, z2 + 1, l1, l2, "", "");
            // counter + wall safe on the back wall behind bars
            for (int x = x1 + 2; x <= x2 - 2; x++) { if (x == x2 - 3) continue; c.set(x, 1, 7, B.DARK_PLANKS); c.slab(x, 2, 7, Blocks.DARK_OAK_SLAB, false); c.set(x, 3, 7, B.IRON_BARS); }
            c.fill(cx - 2, 1, z1, cx + 2, 3, z1, B.IRON); c.fill(cx - 1, 1, z1 + 1, cx + 1, 3, z1 + 1, B.IRON_BARS);
            c.fill(cx - 1, 1, z1 + 1, cx + 1, 3, z1 + 1, B.AIR);
            c.fill(cx - 2, 1, z1 + 1, cx - 2, 3, z1 + 3, B.IRON_BARS); c.fill(cx + 2, 1, z1 + 1, cx + 2, 3, z1 + 3, B.IRON_BARS);
            c.fill(cx - 1, 1, z1 + 3, cx + 1, 3, z1 + 3, B.IRON_BARS);
            c.fill(cx - 1, 1, z1 + 2, cx + 1, 3, z1 + 2, B.AIR);
            Parts.put(c, cx, 1, z1 + 1, "indcomplex:secured_crate", S, "kind", "cash");
            Parts.put(c, cx - 1, 1, z1 + 1, "indcomplex:secured_crate", S, "kind", "cash");
            c.regBlock(cx + 1, 4, z1 + 4, "indcomplex:security_camera", S);
            c.regBlock(x2 - 1, 4, z1 + 4, "indcomplex:alarm_siren", W);
            c.set(cx - 1, 1, z1 + 5, B.AIR);
            c.npc(x2 - 3, 1, 5, "industrial_bank", "banker");
            c.guard(cx - 3, 1, 10, "bank"); c.guard(cx + 3, 1, 10, "bank");
            for (int x = x1 + 3; x <= x2 - 3; x += 4) c.set(x, h - 1, 10, B.LANTERN);
            Parts.lamp(c, x1, z2 + 3, 3); Parts.lamp(c, x2, z2 + 3, 3);
            Parts.bush(c, x1 + 1, z2 + 2); Parts.bush(c, x2 - 1, z2 + 2);
        });
    }
}
