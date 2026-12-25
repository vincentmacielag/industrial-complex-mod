/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;

import static net.indcomplex.factions.K.*;

/** The four capitals and their outposts. Canvas is 144x144 (capital) or 52x52 (outpost); local y=0 is the street level. */
final class Cities {
    private Cities() {}
    static final int SIZE = 208, CORE = 144, INSET = 32, OUT = 52;

    static void build(Canvas c, String nation, boolean capital) {
        K.curNation = nation;
        if (capital) {
            boolean coast = Nation.get(nation) != null && Nation.get(nation).coastal();
            K.ground(c, 0, 0, SIZE - 1, coast ? SIZE - 1 - INSET : SIZE - 1, Towns.ground(nation));
            Canvas core = c.sub(INSET, INSET, CORE, CORE);
            switch (nation) {
                case "ostrand" -> ostrand(core);
                case "valemont" -> valemont(core);
                case "red_mesa" -> mesa(core);
                case "ironhaven", "brinehold", "saltmarsh" -> Coastal.build(core, nation);
                case "tarnfell", "kaldera", "sunreach", "dust_reckoning" -> Square6.core(core, nation);   // pass 4: Arch kit square + houses (nations without an own core)
                default -> verdant(core);
            }
            if (!(nation.equals("ostrand") || nation.equals("valemont") || nation.equals("red_mesa") || nation.equals("ironhaven") || nation.equals("brinehold") || nation.equals("saltmarsh") || nation.equals("verdant"))) { core.finish(); core.merge(); Ring6.capital(c, nation); Square6.links(c); }
            else { core.finish(); core.merge();
            Ring6.capital(c, nation); }
        } else outpost(c, nation);
    }

    // ================================================================= shared helpers
    static BlockState b(Block b) { return b.defaultBlockState(); }
    static void soldiers(Canvas c, String n, String role, int... xz) { for (int i = 0; i + 1 < xz.length; i += 2) c.npc(xz[i], 1, xz[i + 1], n, role); }

    /** Long hall: room, windows band, doors at both short ends, bunks. roof: 0 flat slab+snow-capable parapet, 1 gable. */
    static void hall(Canvas c, int x, int z, int w, int d, int h, BlockState wall, BlockState base, BlockState post, BlockState pane, BlockState floor,
                     BlockState roofSlab, Block stair, BlockState ridge, boolean gable, Block door, boolean bunks) {
        c.room(x, 0, z, x + w - 1, h, z + d - 1, wall);
        c.fill(x + 1, 0, z + 1, x + w - 2, 0, z + d - 2, floor);
        c.fill(x, 0, z, x + w - 1, 0, z + d - 1, floor);
        c.walls(x, 1, z, x + w - 1, 1, z + d - 1, base);
        for (int i = x; i < x + w; i += 4) { c.fill(i, 1, z, i, h, z, post); c.fill(i, 1, z + d - 1, i, h, z + d - 1, post); }
        c.fill(x + w - 1, 1, z, x + w - 1, h, z, post); c.fill(x + w - 1, 1, z + d - 1, x + w - 1, h, z + d - 1, post);
        for (int i = x + 1; i < x + w - 1; i++) if ((i - x) % 4 != 0) { c.fill(i, 3, z, i, h - 1, z, pane); c.fill(i, 3, z + d - 1, i, h - 1, z + d - 1, pane); }
        int mz = z + d / 2;
        c.clear(x, 1, mz, x, 2, mz); c.door(x, 1, mz, door, W);
        c.clear(x + w - 1, 1, mz, x + w - 1, 2, mz); c.door(x + w - 1, 1, mz, door, E);
        if (bunks) for (int i = x + 3; i < x + w - 3; i += 4) {
            bed(c, i, 1, z + 1, S, Blocks.GRAY_BED); bed(c, i, 1, z + d - 2, N, Blocks.GRAY_BED);
            barrel(c, i + 1, 1, z + 1); barrel(c, i + 1, 1, z + d - 2);
            c.set(i, 4, z + 1, B.LANTERN.setValue(LanternBlock.HANGING, true)); c.set(i, 4, z + d - 2, B.LANTERN.setValue(LanternBlock.HANGING, true));
        }
        if (gable) K.gable(c, x, z, x + w - 1, z + d - 1, h + 1, stair, ridge, wall, true);
        else { c.fill(x - 1, h + 1, z - 1, x + w, h + 1, z + d, roofSlab); }
    }
    static void snowCap(Canvas c, int x1, int z1, int x2, int z2, int y) {
        c.shape(x1, y, z1, x2, y, z2, (x, yy, z) -> c.get(x, yy - 1, z).isAir() ? null : b(Blocks.SNOW));
    }
    static void spruce(Canvas c, int x, int z, int h) {
        BlockState lg = b(Blocks.SPRUCE_LOG), lf = b(Blocks.SPRUCE_LEAVES).setValue(LeavesBlock.PERSISTENT, true), sn = b(Blocks.SNOW);
        c.fill(x, 1, z, x, h, z, lg);
        for (int k = 0; k < h - 1; k++) {
            double r = 0.8 + (h - 2 - k) * 0.42 * (((k & 1) == 0) ? 1.0 : 0.55);
            c.cyl(x, z, Math.min(r, 3.4), 2 + k, 2 + k, lf);
        }
        c.set(x, h, z, lf); c.set(x, h + 1, z, lf);
    }
    static void railX(Canvas c, int x1, int x2, int z) {
        for (int x = x1; x <= x2; x++) { c.set(x, 0, z, (x & 1) == 0 ? B.DEEP_BR : B.GRAVEL); c.set(x, 1, z, b(Blocks.RAIL).setValue(RailBlock.SHAPE, RailShape.EAST_WEST)); }
    }
    static void truck(Canvas c, int x, int z, BlockState body, BlockState cab, boolean eastward) {
        // 9 long (x), 4 wide (z): cargo box + cab + wheels
        int s = eastward ? 1 : -1;
        int bx0 = eastward ? x : x + 3, bx1 = bx0 + 5;
        c.fill(bx0, 2, z, bx1, 4, z + 3, body);
        c.fill(bx0, 1, z, bx1, 1, z + 3, B.CBK);
        int cx0 = eastward ? x + 6 : x, cx1 = cx0 + 2;
        c.fill(cx0, 2, z, cx1, 3, z + 3, cab);
        c.fill(eastward ? cx1 : cx0, 3, z, eastward ? cx1 : cx0, 3, z + 3, B.GRAY_PANE);
        c.fill(cx0, 1, z, cx1, 1, z + 3, B.CBK);
        for (int wx : new int[]{bx0 + 1, bx1 - 1, eastward ? cx1 - 1 : cx0 + 1}) for (int wz : new int[]{z - 1, z + 4}) { c.set(wx, 1, wz, B.CBK); c.set(wx, 2, wz, B.CBK); c.set(wx + 1, 1, wz, B.CBK); }
        c.set(eastward ? cx1 + 1 : cx0 - 1, 2, z, B.LANTERN); c.set(eastward ? cx1 + 1 : cx0 - 1, 2, z + 3, B.LANTERN);
    }
    static void sign(Canvas c, int x, int y, int z, Direction f, String... t) { c.sign(x, y, z, f, Blocks.OAK_WALL_SIGN, t); }
    static void carpetRun(Canvas c, int x1, int z1, int x2, int z2, Block carpet) { c.fill(x1, 1, z1, x2, 1, z2, b(carpet)); }

    // ================================================================= OSTRAND UNION
    static void ostrand(Canvas c) {
        String N_ = "ostrand";
        BlockState snow = b(Blocks.GRASS_BLOCK);   // pass 3: was a white snow block ground
        K.ground(c, 0, 0, 143, 143, snow, snow, snow, snow, snow, B.COARSE, B.GRAVEL);
        // streets
        K.road(c, 66, 10, 78, 143, B.AND_P, B.AND_P, B.ANDESITE, B.CLG);
        K.road(c, 8, 84, 135, 92, B.AND_P, B.ANDESITE, B.CLG);
        K.road(c, 8, 56, 64, 58, B.ANDESITE); K.road(c, 80, 56, 135, 58, B.ANDESITE);
        for (int z = 12; z < 140; z += 5) { c.set(72, 0, z, B.CY); c.set(72, 0, z + 1, B.CY); }
        // ---- perimeter wall (light grey concrete) with pilasters, base course and red banners
        BlockState wl = B.CLG, wtop = B.CG;
        K.rampart(c, 6, 6, 137, 8, 8, wl, wtop, B.CG); K.rampart(c, 6, 135, 137, 137, 8, wl, wtop, B.CG);
        K.rampart(c, 6, 9, 8, 134, 8, wl, wtop, B.CG); K.rampart(c, 135, 9, 137, 134, 8, wl, wtop, B.CG);
        for (int i = 10; i < 135; i += 12) {
            c.fill(i, 1, 5, i, 9, 5, B.CG); c.fill(i, 1, 138, i, 9, 138, B.CG); c.fill(5, 1, i, 5, 9, i, B.CG); c.fill(138, 1, i, 138, 9, i, B.CG);
            c.fill(i, 3, 9, i, 5, 9, B.IRON_BARS);
        }
        c.walls(6, 1, 6, 137, 2, 137, B.CG);
        // corner + mid towers
        for (int[] t : new int[][]{{1, 1}, {133, 1}, {1, 133}, {133, 133}}) {
            K.squareTower(c, t[0], t[1], 10, 17, B.CLG, B.CG, true);
            c.fill(t[0] + 4, 18, t[1] + 4, t[0] + 5, 18, t[1] + 5, B.CBK);
            c.set(t[0] + 4, 19, t[1] + 4, B.LANTERN); c.set(t[0] + 5, 19, t[1] + 5, B.LANTERN);
            K.flagpole(c, t[0] + 5, t[1] + 5, 23);
            K.flag(c, t[0] + 6, 25, t[1] + 5, 4, 3, B.CR, B.CY, true, 5);
        }
        for (int[] t : new int[][]{{34, 2}, {101, 2}, {34, 134}, {101, 134}}) K.squareTower(c, t[0], t[1], 7, 12, B.CLG, B.CG, true);
        for (int z : new int[]{36, 104}) { K.squareTower(c, 2, z, 7, 12, B.CLG, B.CG, true); K.squareTower(c, 134, z, 7, 12, B.CLG, B.CG, true); }
        // ---- main gate (south): towers + arched header + portcullis
        c.clear(63, 1, 134, 81, 12, 138);
        K.squareTower(c, 54, 130, 9, 15, B.CG, B.CLG, true); K.squareTower(c, 82, 130, 9, 15, B.CG, B.CLG, true);
        c.fill(63, 12, 131, 81, 13, 139, B.CG); c.fill(63, 14, 131, 81, 14, 139, B.CLG);
        c.fill(64, 9, 136, 80, 11, 136, B.CG); c.fill(66, 9, 136, 78, 11, 136, B.IRON_BARS);
        for (int x = 63; x <= 81; x += 2) c.set(x, 15, 138, B.CG);
        K.flag(c, 62, 11, 140, 5, 8, B.CR, B.CY, true, 5); K.flag(c, 77, 11, 140, 5, 8, B.CR, B.CY, true, 5);
        sign(c, 72, 11, 140, S, "OSTRAND UNION", "STATE BORDER", "HALT AT GATE");
        c.fill(62, 1, 139, 67, 1, 139, B.CR); c.fill(77, 1, 139, 82, 1, 139, B.CR);
        c.fill(68, 1, 141, 76, 1, 141, B.CW); c.fill(68, 2, 141, 68, 2, 141, B.CR); c.fill(76, 2, 141, 76, 2, 141, B.CR);
        K.sandbags(c, 60, 127, 64, 128); K.sandbags(c, 80, 127, 84, 128);
        soldiers(c, N_, "guard", 65, 133, 79, 133, 70, 139, 74, 139, 61, 126, 83, 126);
        // ---- Directorate HQ (north)
        c.fill(40, 0, 10, 104, 0, 54, B.AND_P);
        for (int s = 0; s < 3; s++) c.fill(44 - s, 1 + 0, 50 + s, 100 + s, 0, 54, B.CLG);
        c.room(48, 0, 14, 96, 14, 46, B.CLG);
        c.fill(49, 0, 15, 95, 0, 45, B.DEEP_P);
        for (int x = 49; x <= 95; x += 4) { c.fill(x, 1, 14, x, 13, 14, B.CG); c.fill(x, 1, 46, x, 13, 46, B.CG); }
        for (int x = 50; x <= 94; x++) if ((x - 49) % 4 != 0) for (int y : new int[]{3, 8}) { c.fill(x, y, 46, x, y + 2, 46, B.GRAY_PANE); c.fill(x, y, 14, x, y + 2, 14, B.GRAY_PANE); }
        for (int z = 15; z < 46; z++) if ((z - 14) % 4 != 0) for (int y : new int[]{3, 8}) { c.fill(48, y, z, 48, y + 2, z, B.GRAY_PANE); c.fill(96, y, z, 96, y + 2, z, B.GRAY_PANE); }
        c.fill(47, 15, 13, 97, 15, 47, B.CG);
        for (int x = 47; x <= 97; x += 2) { c.set(x, 16, 13, B.CG); c.set(x, 16, 47, B.CG); }
        // portico: columns + entablature
        for (int x = 52; x <= 92; x += 5) { c.fill(x, 1, 49, x, 12, 49, B.CW); c.set(x, 1, 49, B.CG); c.set(x, 12, 49, B.CG); }
        c.fill(50, 13, 47, 94, 14, 50, B.CG); c.fill(50, 15, 47, 94, 15, 50, B.CLG);
        for (int x = 51; x <= 93; x += 3) c.set(x, 14, 50, B.CR);
        c.clear(68, 1, 46, 76, 7, 46); c.fill(67, 1, 46, 67, 8, 46, B.CG); c.fill(77, 1, 46, 77, 8, 46, B.CG); c.fill(67, 8, 46, 77, 8, 46, B.CG);
        c.fill(68, 1, 46, 76, 1, 46, B.DEEP_P);
        c.fill(70, 1, 46, 74, 5, 46, B.AIR);
        // central tower with red banners, stepped crown
        c.room(62, 15, 20, 82, 34, 40, B.CLG);
        c.fill(63, 15, 21, 81, 15, 39, B.DEEP_P);
        for (int y = 17; y < 34; y += 5) for (int x = 64; x <= 80; x += 4) { c.fill(x, y, 40, x, y + 2, 40, B.GRAY_PANE); c.fill(x, y, 20, x, y + 2, 20, B.GRAY_PANE); }
        for (int x : new int[]{62, 82}) for (int z : new int[]{20, 40}) c.fill(x, 15, z, x, 35, z, B.CG);
        for (int x : new int[]{66, 78}) K.flag(c, x, 33, 41, 3, 17, B.CR, B.CY, true, 5);
        for (int s = 0; s < 4; s++) c.fill(63 + s * 2, 35 + s, 21 + s * 2, 81 - s * 2, 35 + s, 39 - s * 2, s % 2 == 0 ? B.CG : B.CLG);
        K.flagpole(c, 72, 30, 49); c.fill(72, 36, 30, 72, 52, 30, B.IRON_BARS);
        K.flag(c, 73, 52, 30, 9, 6, B.CR, B.CY, true, 5);
        // lobby: carpet, reception desk, quartermaster
        carpetRun(c, 71, 16, 73, 46, Blocks.RED_CARPET);
        c.fill(66, 1, 38, 78, 1, 38, B.CG); c.fill(66, 2, 38, 78, 2, 38, b(Blocks.POLISHED_ANDESITE_SLAB));
        c.fill(64, 1, 24, 80, 1, 24, B.CG);
        for (int x = 52; x <= 92; x += 8) { c.set(x, 1, 20, B.LECTERN); c.set(x, 2, 20, B.LANTERN); c.set(x, 1, 42, B.BOOKSHELF); c.set(x, 2, 42, B.BOOKSHELF); }
        for (int x = 51; x <= 93; x += 6) c.set(x, 12, 30, B.LANTERN.setValue(LanternBlock.HANGING, true));
        for (int x = 52; x <= 64; x += 4) { c.set(x, 1, 30, B.CRAFTING); c.set(x + 28, 1, 30, B.SMITHING); }
        c.npc(72, 1, 36, N_, "officer");
        soldiers(c, N_, "guard", 69, 44, 75, 44, 66, 52, 78, 52, 60, 56, 84, 56);
        // wings: flat lower blocks with iron-bar windows
        for (int sx : new int[]{0, 1}) { int x0 = sx == 0 ? 24 : 100; /* decorative bunker annexes */ c.room(x0, 0, 18, x0 + 18, 8, 34, B.CLG); c.fill(x0, 8, 18, x0 + 18, 8, 34, B.CG);
            for (int x = x0 + 2; x < x0 + 18; x += 3) c.fill(x, 3, 34, x, 4, 34, B.IRON_BARS);
            c.clear(x0 + 9, 1, 34, x0 + 9, 2, 34); c.door(x0 + 9, 1, 34, Blocks.IRON_DOOR, S); c.fill(x0 + 1, 0, 19, x0 + 17, 0, 33, B.AND_P); bed(c, x0 + 2, 1, 20, S, Blocks.GRAY_BED); K.crates(c, x0 + 14, 20, 6); }
        // ---- barracks + parade ground (west)
        for (int i = 0; i < 3; i++) hall(c, 12, 60 + i * 8, 32, 7, 5, B.CLG, B.CG, B.CG, B.GRAY_PANE, B.AND_P, B.CG, Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, false, Blocks.IRON_DOOR, true);
        for (int i = 0; i < 3; i++) { snowCap(c, 12, 60 + i * 8, 43, 66 + i * 8, 6); K.lampSimple(c, 11, 59 + i * 8, 5, B.IRON_BARS); }
        c.fill(12, 0, 62 + 24, 60, 0, 80, B.CLG);
        c.fillPick(46, 0, 60, 62, 0, 82, B.CG, B.CG, B.CLG);
        for (int z = 62; z <= 80; z += 6) c.fill(48, 0, z, 60, 0, z, B.CW);
        K.flagpole(c, 54, 71, 16); K.flag(c, 55, 16, 71, 7, 4, B.CR, B.CY, true, 5);
        for (int r = 0; r < 2; r++) for (int i = 0; i < 4; i++) c.npc(49 + i * 3, 1, 66 + r * 5, N_, "guard");
        // ---- apartment blocks (red brick, east)
        K.Style apt = new K.Style(B.BRICKS, B.CG, B.CG, B.CG, B.DEEP_P, B.GRAY_PANE, Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, B.BRICKS, 1, B.CG, Blocks.IRON_DOOR, b(Blocks.POLISHED_ANDESITE_SLAB));
        int[][] aptLots = {{98, 14}, {114, 14}, {98, 34}, {114, 34}, {98, 62}, {114, 62}};
        for (int i = 0; i < aptLots.length; i++) {
            int ax = aptLots[i][0], az = aptLots[i][1];
            K.house(c, apt, ax, az, 14, 14, 3, W, i);
            snowCap(c, ax + 1, az + 1, ax + 12, az + 12, 14);
            c.fill(ax + 3, 14, az + 3, ax + 3, 17, az + 3, B.BRICKS); c.fill(ax + 3, 18, az + 3, ax + 3, 18, az + 3, B.CG); c.set(ax + 3, 19, az + 3, B.CAMPFIRE);
            c.set(ax + 10, 14, az + 9, B.BARREL); K.lampSimple(c, ax - 1, az + 15, 4, B.IRON_BARS);
        }
        // small brick houses (west-north)
        K.Style hs = new K.Style(B.BRICKS, B.CG, B.CG, B.CG, B.AND_P, B.GRAY_PANE, Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, B.BRICKS, 0, B.CG, Blocks.SPRUCE_DOOR, B.CG);
        int[][] hl = {{12, 16}, {28, 16}, {44, 16}, {12, 34}, {28, 34}, {44, 36}};
        for (int i = 0; i < hl.length; i++) { int w = 9 + (i % 2), d = 8 + (i % 3); K.house(c, hs, hl[i][0], hl[i][1], w, d, 2, K.S, i); c.fill(hl[i][0] + 2, 9, hl[i][1] + 2, hl[i][0] + 2, 12, hl[i][1] + 2, B.BRICKS); c.set(hl[i][0] + 2, 13, hl[i][1] + 2, B.CAMPFIRE); }
        // ---- factory district (SW): sawtooth halls + smokestacks
        for (int i = 0; i < 2; i++) {
            int z0 = 100 + i * 17, x0 = 10;
            c.room(x0, 0, z0, x0 + 38, 8, z0 + 13, B.BRICKS);
            c.fill(x0, 0, z0, x0 + 38, 0, z0 + 13, B.AND_P);
            for (int x = x0; x <= x0 + 38; x += 4) { c.fill(x, 1, z0, x, 8, z0, B.CG); c.fill(x, 1, z0 + 13, x, 8, z0 + 13, B.CG); }
            for (int x = x0 + 1; x < x0 + 38; x++) if ((x - x0) % 4 != 0) { c.fill(x, 3, z0 + 13, x, 6, z0 + 13, B.GRAY_PANE); c.fill(x, 3, z0, x, 6, z0, B.GRAY_PANE); }
            for (int x = x0; x < x0 + 39; x += 6) {
                for (int z = z0 - 1; z <= z0 + 14; z++) { c.stair(x, 9, z, Blocks.DEEPSLATE_TILE_STAIRS, E, false); c.fill(x + 1, 9, z, x + 5, 9, z, B.DEEP_T); c.fill(x + 1, 10, z, x + 5, 10, z, B.DEEP_T); c.fill(x + 5, 11, z, x + 5, 12, z, B.GRAY_GLASS); c.fill(x + 3, 10, z, x + 4, 10, z, B.DEEP_T); }
            }
            c.clear(x0 + 18, 1, z0 + 13, x0 + 21, 5, z0 + 13);
            c.fill(x0 + 17, 1, z0 + 13, x0 + 17, 6, z0 + 13, B.CY); c.fill(x0 + 22, 1, z0 + 13, x0 + 22, 6, z0 + 13, B.CY); c.fill(x0 + 17, 6, z0 + 13, x0 + 22, 6, z0 + 13, B.CY);
            // machines inside
            for (int x = x0 + 3; x < x0 + 36; x += 8) { c.fill(x, 1, z0 + 5, x + 3, 2, z0 + 8, B.IRON); c.fill(x, 3, z0 + 5, x + 3, 3, z0 + 8, B.CY); c.set(x + 1, 3, z0 + 6, B.REDSTONE_LAMP); c.set(x + 2, 4, z0 + 6, B.LANTERN); }
            for (int x = x0 + 1; x < x0 + 38; x += 6) c.set(x + 2, 7, z0 + 6, B.LANTERN.setValue(LanternBlock.HANGING, true));
        }
        for (int[] ch : new int[][]{{54, 108}, {62, 118}}) {
            c.cyl(ch[0], ch[1], 4.6, 0, 1, B.CG);
            c.tubeFn(ch[0], ch[1], 2.8, 2, 44, (x, y, z) -> y >= 42 ? B.CBK : ((y / 5) % 2 == 0) ? B.BRICKS : b(Blocks.WHITE_TERRACOTTA));
            c.tube(ch[0], ch[1], 3.8, 43, 43, B.CG); c.cyl(ch[0], ch[1], 1.6, 44, 44, B.CBK); c.set(ch[0], 45, ch[1], B.CAMPFIRE);
            c.ladder(ch[0], 1, 40, ch[1] + 4, S);
        }
        // ---- rail yard (SE)
        c.fillPick(88, 0, 98, 134, 0, 134, B.GRAVEL, B.GRAVEL, B.ANDESITE, B.COARSE);
        for (int z : new int[]{102, 108, 114}) railX(c, 88, 134, z);
        railX(c, 88, 100, 120);
        c.fill(88, 0, 124, 134, 1, 130, B.CLG); c.fill(88, 1, 124, 134, 1, 124, B.CY);
        for (int x = 92; x <= 130; x += 8) { c.fill(x, 2, 129, x, 6, 129, B.IRON); }
        c.fill(90, 7, 124, 132, 7, 130, B.CG); c.fill(90, 8, 124, 132, 8, 124, b(Blocks.POLISHED_ANDESITE_SLAB));
        sign(c, 111, 5, 128, N, "OSTRAND", "CENTRAL RAIL"); K.lampSimple(c, 94, 125, 4, B.IRON_BARS); K.lampSimple(c, 128, 125, 4, B.IRON_BARS);
        // locomotive (track z=108) heading east + two boxcars; cargo train on z=114
        c.fill(100, 1, 107, 112, 1, 109, B.CBK); c.fill(100, 2, 106, 112, 6, 110, B.CBK);
        c.fill(101, 2, 107, 111, 5, 109, B.CBK); c.fill(106, 7, 106, 112, 9, 110, B.CBK); c.fill(107, 8, 107, 111, 8, 109, B.AIR);
        c.fill(104, 7, 108, 104, 11, 108, B.IRON); c.fill(103, 12, 107, 105, 12, 109, B.CBK); c.set(104, 13, 108, B.CAMPFIRE);
        c.fill(113, 2, 106, 113, 4, 110, B.IRON_BARS); c.fill(100, 4, 106, 100, 5, 110, B.CR);
        c.fill(109, 6, 106, 112, 6, 110, B.CR); for (int z : new int[]{106, 110}) c.fill(107, 7, z, 111, 8, z, B.GRAY_PANE);
        for (int x = 101; x <= 111; x += 3) for (int z : new int[]{105, 111}) { c.set(x, 1, z, B.IRON); c.set(x + 1, 1, z, B.IRON); }
        for (int k = 0; k < 3; k++) {
            int bx = 90 + k * 16;
            c.fill(bx, 2, 113, bx + 13, 5, 115, k == 1 ? B.CR : b(Blocks.BROWN_CONCRETE)); c.fill(bx, 1, 113, bx + 13, 1, 115, B.CBK);
            c.fill(bx + 5, 3, 113, bx + 8, 4, 113, B.CBK); c.fill(bx + 5, 3, 115, bx + 8, 4, 115, B.CBK); c.fill(bx + 1, 6, 113, bx + 12, 6, 115, B.CG);
            for (int x : new int[]{bx + 2, bx + 11}) for (int z : new int[]{112, 116}) { c.set(x, 1, z, B.IRON); c.set(x + 1, 1, z, B.IRON); }
            c.fill(bx + 13, 2, 114, bx + 14, 2, 114, B.IRON);
        }
        // water tower
        for (int dx : new int[]{0, 5}) for (int dz : new int[]{0, 5}) c.fill(122 + dx, 1, 100 + dz, 122 + dx, 12, 100 + dz, B.IRON);
        c.cyl(124.5 > 0 ? 125 : 125, 103, 4, 13, 18, b(Blocks.DARK_OAK_PLANKS)); c.cyl(125, 103, 3, 14, 18, B.AIR); c.cyl(125, 103, 4, 19, 19, B.CBK); K.cone(c, 125, 103, 4.6, 20, 3, B.CBK);
        // ---- market street: stalls along the cross street with red/white awnings
        int si = 0;
        for (int x = 14; x <= 54; x += 8) { K.stall(c, x, 77, 6, 4, B.CR, B.CW, B.AND_P, si++, S); c.npc(x + 2, 1, 79, N_, "merchant"); }
        for (int x = 84; x <= 124; x += 8) { K.stall(c, x, 93, 6, 4, B.CR, B.CW, B.AND_P, si++, N); c.npc(x + 2, 1, 94, N_, "merchant"); }
        // monument at the crossing
        c.cyl(72, 88, 5, 1, 1, B.CG); c.cyl(72, 88, 3.5, 2, 2, B.CLG); c.fill(72, 3, 88, 72, 14, 88, B.CG); c.fill(71, 3, 87, 73, 6, 89, B.CG);
        c.fill(72, 15, 88, 72, 19, 88, B.CR);   // pass 3: a plain red obelisk tip (was a red cross)
        sign(c, 72, 4, 90, S, "ONE UNION", "ONE STEEL");
        // lamps + trees
        for (int z = 14; z <= 138; z += 22) { Sites6.lamp(c, 65, z); Sites6.lamp(c, 79, z + 11); }
        for (int[] t : new int[][]{{14, 52}, {60, 40}, {60, 14}, {92, 80}, {10, 94}, {52, 96}, {96, 96}, {126, 76}, {20, 132}, {62, 134}, {84, 134}, {128, 10}}) spruce(c, t[0], t[1], 8 + (t[0] % 3));
        soldiers(c, N_, "patrol", 72, 60);
    }

    // ================================================================= VALEMONT REPUBLIC
    static void valemont(Canvas c) {
        String N_ = "valemont";
        K.ground(c, 0, 0, 143, 143, B.SAND, B.SAND, B.SAND, B.SANDSTONE, b(Blocks.GRASS_BLOCK));
        // paved streets / plaza
        K.road(c, 65, 8, 79, 100, B.DIO_P, B.QUARTZ_BR, B.SMOOTH_QUARTZ, B.DIO_P);
        K.road(c, 46, 58, 98, 100, B.QUARTZ_BR, B.DIO_P, B.SMOOTH_QUARTZ, B.QUARTZ_BR);
        K.road(c, 10, 66, 135, 70, B.DIO_P, B.SMOOTH_QUARTZ);
        K.road(c, 8, 104, 135, 108, B.QUARTZ_BR, B.SMOOTH_QUARTZ);
        for (int x = 8; x < 136; x += 3) c.set(x, 0, 107, B.QUARTZ_PIL.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        // ---- harbor basin (south): carve water
        c.fill(12, 0, 112, 131, 0, 143, B.AIR);
        c.fill(12, -4, 112, 131, -4, 143, B.SAND);
        c.fill(12, -3, 112, 131, -1, 143, B.WATER);
        c.fill(12, -3, 112, 131, -1, 112, B.QUARTZ_BR); c.fill(11, -4, 112, 11, 0, 143, B.QUARTZ_BR); c.fill(132, -4, 112, 132, 0, 143, B.QUARTZ_BR);
        c.fill(12, 0, 111, 131, 0, 111, B.SMOOTH_QUARTZ);
        for (int x = 14; x <= 130; x += 6) { c.fill(x, 1, 111, x, 2, 111, B.QUARTZ_PIL); c.set(x, 3, 111, B.LANTERN); }
        // ---- walls: white quartz bricks, round corner towers with blue cone roofs, land gate north, sea gate south
        BlockState roof = B.CBL;
        BlockState wl = B.QUARTZ_BR, wt = B.SMOOTH_QUARTZ;
        K.rampart(c, 6, 6, 137, 8, 8, wl, wt, B.QUARTZ);
        K.rampart(c, 6, 135, 42, 137, 8, wl, wt, B.QUARTZ); K.rampart(c, 102, 135, 137, 137, 8, wl, wt, B.QUARTZ);
        K.rampart(c, 6, 9, 8, 134, 8, wl, wt, B.QUARTZ); K.rampart(c, 135, 9, 137, 134, 8, wl, wt, B.QUARTZ);
        c.walls(6, 1, 6, 137, 2, 137, B.QUARTZ);
        for (int i = 14; i < 135; i += 10) { c.fill(i, 3, 8, i, 5, 8, B.GLASS_PANE); c.fill(8, 3, i, 8, 5, i, B.GLASS_PANE); c.fill(135, 3, i, 135, 5, i, B.GLASS_PANE); }
        for (int[] t : new int[][]{{8, 8}, {135, 8}, {8, 135}, {135, 135}, {42, 136}, {102, 136}}) K.roundTower(c, t[0], t[1], 5, 18, B.QUARTZ, B.SMOOTH_QUARTZ, roof, 9, true);
        for (int[] t : new int[][]{{8, 72}, {135, 72}, {72, 6}}) K.roundTower(c, t[0], t[1], 4, 14, B.QUARTZ, B.SMOOTH_QUARTZ, roof, 7, true);
        // sea gate arch + iron grille
        c.fill(43, 9, 135, 101, 9, 137, B.QUARTZ); for (int x = 44; x <= 100; x += 4) c.fill(x, -3, 136, x, 8, 136, B.IRON_BARS);
        // land gate
        c.clear(64, 1, 6, 80, 9, 8);
        c.fill(63, 1, 5, 63, 12, 9, B.QUARTZ_PIL); c.fill(81, 1, 5, 81, 12, 9, B.QUARTZ_PIL); c.fill(63, 11, 5, 81, 12, 9, B.QUARTZ);
        for (int x = 64; x <= 80; x++) { c.set(x, 10, 5, B.QUARTZ_BR); } c.fill(66, 8, 6, 78, 9, 6, B.IRON_BARS);
        for (int x = 64; x <= 80; x += 2) c.set(x, 13, 6, B.QUARTZ);
        sign(c, 72, 9, 4, N, "VALEMONT", "REPUBLIC", "WELCOME");
        K.flagpole(c, 63, 8, 20); K.flag(c, 64, 20, 8, 7, 5, B.CBL, B.CW, true, 1);
        K.flagpole(c, 81, 8, 20); K.flag(c, 82, 20, 8, 7, 5, B.CBL, B.CW, true, 1);
        soldiers(c, N_, "guard", 68, 10, 76, 10, 70, 4, 74, 4);
        // ---- Governor's Palace (east)
        c.fill(92, 0, 18, 134, 0, 66, B.SMOOTH_QUARTZ);
        c.room(98, 0, 24, 128, 12, 54, B.QUARTZ); c.fill(99, 0, 25, 127, 0, 53, B.DIO_P);
        c.room(94, 0, 28, 98, 8, 50, B.QUARTZ); c.room(128, 0, 28, 132, 8, 50, B.QUARTZ);
        for (int y : new int[]{3, 7}) for (int z = 26; z <= 52; z += 3) { c.fill(98, y, z, 98, y + 1, z, B.LB_PANE); c.fill(128, y, z, 128, y + 1, z, B.LB_PANE); }
        for (int x = 100; x <= 126; x += 3) for (int y : new int[]{3, 7}) { c.fill(x, y, 54, x, y + 1, 54, B.LB_PANE); c.fill(x, y, 24, x, y + 1, 24, B.LB_PANE); }
        // arcade (south front facing the avenue): columns + lintel
        for (int x = 96; x <= 130; x += 4) { c.fill(x, 1, 58, x, 8, 58, B.QUARTZ_PIL); c.set(x, 9, 58, B.QUARTZ); }
        c.fill(96, 9, 54, 130, 9, 58, B.QUARTZ); c.fill(96, 10, 56, 130, 10, 58, B.SMOOTH_QUARTZ);
        for (int x = 98; x <= 128; x += 4) { c.stair(x, 8, 58, Blocks.QUARTZ_STAIRS, E, true); c.stair(x + 2, 8, 58, Blocks.QUARTZ_STAIRS, W, true); }
        c.clear(110, 1, 54, 116, 6, 54);
        // rotunda + dome
        c.hollowCyl(113, 40, 10, 1, 14, B.QUARTZ, B.AIR); c.cyl(113, 40, 10, 15, 15, B.SMOOTH_QUARTZ);
        for (int a = 0; a < 360; a += 30) { int wx = 113 + (int) Math.round(Math.cos(Math.toRadians(a)) * 10), wz = 40 + (int) Math.round(Math.sin(Math.toRadians(a)) * 10); c.fill(wx, 4, wz, wx, 9, wz, B.LB_PANE); }
        c.dome(113, 15, 40, 10.5, B.QUARTZ); c.dome(113, 22, 40, 6.5, B.CBL);
        c.fill(113, 22, 40, 113, 30, 40, B.GOLD); c.set(113, 31, 40, B.GOLD);
        K.flagpole(c, 113, 43, 36);
        K.flag(c, 114, 36, 43, 8, 5, B.CBL, B.CW, true, 2);
        for (int[] t : new int[][]{{98, 24}, {128, 24}, {98, 54}, {128, 54}}) K.roundTower(c, t[0], t[1], 2.6, 15, B.QUARTZ, B.SMOOTH_QUARTZ, roof, 6, false);
        c.fill(100, 0, 26, 126, 0, 52, B.DIO_P); carpetRun(c, 112, 27, 114, 53, Blocks.BLUE_CARPET);
        for (int z = 30; z <= 50; z += 5) { c.fill(104, 1, z, 104, 7, z, B.QUARTZ_PIL); c.fill(122, 1, z, 122, 7, z, B.QUARTZ_PIL); }
        c.fill(106, 1, 34, 120, 1, 34, B.QUARTZ); c.fill(106, 2, 34, 120, 2, 34, b(Blocks.QUARTZ_SLAB));
        c.npc(113, 1, 32, N_, "officer");
        c.set(100, 1, 40, B.BOOKSHELF); c.set(100, 2, 40, B.BOOKSHELF); c.set(126, 1, 40, B.BOOKSHELF); c.set(126, 2, 40, B.BOOKSHELF);
        for (int x = 104; x <= 124; x += 6) c.set(x, 11, 40, B.LANTERN.setValue(LanternBlock.HANGING, true));
        // palace garden: hedges, flowers
        K.fountain(c, 113, 62, 4, B.QUARTZ, B.WATER, B.QUARTZ_PIL);
        c.fill(94, 0, 62, 106, 0, 66, b(Blocks.GRASS_BLOCK)); c.fill(120, 0, 62, 132, 0, 66, b(Blocks.GRASS_BLOCK));
        for (int x = 94; x <= 132; x += 3) { if (Math.abs(x - 113) > 6) { c.set(x, 1, 64, b(Blocks.POPPY)); c.set(x + 1, 1, 65, b(Blocks.CORNFLOWER)); c.set(x, 1, 66, b(Blocks.AZURE_BLUET)); } }
        soldiers(c, N_, "guard", 108, 60, 118, 60, 110, 30, 116, 30);
        // ---- plaza fountain + colonnade
        K.fountain(c, 72, 79, 8, B.QUARTZ, B.WATER, B.QUARTZ_PIL);
        c.cyl(72, 79, 11, 0, 0, B.SMOOTH_QUARTZ); c.cyl(72, 79, 8.5, 0, 0, B.QUARTZ_BR);
        for (int z = 60; z <= 98; z += 6) for (int x : new int[]{47, 97}) { c.fill(x, 1, z, x, 5, z, B.QUARTZ_PIL); c.set(x, 6, z, B.QUARTZ); }
        c.fill(47, 6, 60, 47, 6, 98, B.SMOOTH_QUARTZ); c.fill(97, 6, 60, 97, 6, 98, B.SMOOTH_QUARTZ);
        for (int z = 61; z < 98; z += 6) { c.set(47, 7, z, B.QUARTZ); c.set(97, 7, z, B.QUARTZ); }
        // statues on the avenue: plinth + admiral
        for (int z : new int[]{30, 50}) for (int x : new int[]{67, 77}) { c.fill(x, 1, z, x, 2, z, B.QUARTZ); c.fill(x, 3, z, x, 6, z, B.SMOOTH_QUARTZ); c.set(x, 7, z, B.CBL); }
        // ---- merchant houses (west): white walls, blue roofs, flower boxes
        K.Style vs = new K.Style(B.QUARTZ, B.SMOOTH_QUARTZ, B.QUARTZ_BR, B.QUARTZ_PIL, B.DIO_P, B.GLASS_PANE, Blocks.PRISMARINE_BRICK_STAIRS, b(Blocks.PRISMARINE_BRICKS), B.QUARTZ, 0, B.QUARTZ, Blocks.SPRUCE_DOOR, B.QUARTZ);
        int[][] vl = {{12, 14}, {26, 14}, {40, 14}, {12, 30}, {26, 30}, {40, 30}, {12, 46}, {28, 46}};
        for (int i = 0; i < vl.length; i++) {
            int w = 10 + (i % 3), d = 9 + (i % 2);
            K.house(c, vs, vl[i][0], vl[i][1], w, d, 2 + (i % 2), K.S, i);
            c.fill(vl[i][0] + 2, 1, vl[i][1] + d, vl[i][0] + w - 3, 1, vl[i][1] + d, b(Blocks.SPRUCE_TRAPDOOR));
            for (int x = vl[i][0] + 2; x < vl[i][0] + w - 2; x += 2) { c.set(x, 2, vl[i][1] + d, b(Blocks.POPPY)); c.set(x, 1, vl[i][1] + d, b(Blocks.DARK_OAK_PLANKS)); }
        }
        // naval barracks (west-mid)
        for (int i = 0; i < 2; i++) hall(c, 10, 74 + i * 14, 30, 9, 5, B.QUARTZ, B.QUARTZ_BR, B.QUARTZ_PIL, B.LB_PANE, B.DIO_P, B.QUARTZ, Blocks.PRISMARINE_BRICK_STAIRS, b(Blocks.PRISMARINE_BRICKS), true, Blocks.SPRUCE_DOOR, true);
        soldiers(c, N_, "guard", 44, 78, 44, 92, 50, 70);
        // ---- harbor market: stalls with blue/white awnings along the quay promenade
        int si = 0;
        for (int x = 14; x <= 126; x += 9) if (Math.abs(x - 72) > 6) { K.stall(c, x, 98, 6, 4, B.CBL, B.CW, B.QUARTZ_BR, si++, S); c.npc(x + 2, 1, 100, N_, "merchant"); }
        // ---- harbor: ships + cranes + crates
        ship(c, 24, 118, 22); ship(c, 54, 124, 26); ship(c, 90, 118, 20); ship(c, 112, 127, 16);
        for (int x : new int[]{22, 74, 100}) crane(c, x, 109);
        K.crates(c, 40, 109, 8); K.crates(c, 62, 109, 8); K.crates(c, 88, 109, 6);
        for (int x : new int[]{36, 58, 84, 118}) { K.barrel(c, x, 1, 110); K.barrel(c, x + 1, 1, 110); }
        // lighthouse (east mole)
        c.fill(120, 0, 108, 130, 0, 112, B.QUARTZ_BR);
        c.cyl(126, 105, 6, 0, 2, B.QUARTZ);
        c.tubeFn(126, 105, 4.2, 3, 40, (x, y, z) -> ((y / 6) % 2 == 0) ? B.QUARTZ : B.CR);
        c.tube(126, 105, 5.4, 36, 36, B.SMOOTH_QUARTZ); c.tube(126, 105, 6.4, 36, 36, B.IRON_BARS);
        c.hollowCyl(126, 105, 3, 37, 41, B.LB_GLASS, B.AIR); c.set(126, 38, 105, B.SEA_LANTERN); c.set(126, 39, 105, B.SEA_LANTERN); c.cyl(126, 105, 3.8, 42, 42, B.SMOOTH_QUARTZ);
        K.cone(c, 126, 105, 4.6, 43, 5, B.CBL); c.set(126, 49, 105, B.LIGHTNING_ROD);
        c.ladder(126, 3, 35, 110, S);
        // harbor fort (west mole)
        c.cyl(22, 105, 11, 0, 1, B.QUARTZ_BR);
        c.hollowCyl(22, 105, 9.5, 2, 12, B.QUARTZ_BR, B.AIR); c.tube(22, 105, 10.4, 12, 12, B.SMOOTH_QUARTZ); c.cyl(22, 105, 9.5, 12, 12, B.SMOOTH_QUARTZ);
        c.fill(22, 0, 105, 22, 0, 105, B.DIO_P); c.cyl(22, 105, 8.5, 0, 0, B.DIO_P);
        for (int a = 0; a < 360; a += 20) { int wx = 22 + (int) Math.round(Math.cos(Math.toRadians(a)) * 10.3), wz = 105 + (int) Math.round(Math.sin(Math.toRadians(a)) * 10.3); c.set(wx, 13, wz, ((a / 20) % 2 == 0) ? B.QUARTZ : B.AIR);
            if ((a / 20) % 3 == 1) { c.set(wx, 13, wz, B.AIR); c.fill(wx, 13, wz, wx, 13, wz, B.BS_P); } }
        for (int a = 10; a < 360; a += 60) { int wx = 22 + (int) Math.round(Math.cos(Math.toRadians(a)) * 8), wz = 105 + (int) Math.round(Math.sin(Math.toRadians(a)) * 8); c.fill(wx, 13, wz, wx, 14, wz, B.BS_P); c.set(wx, 15, wz, B.DISPENSER); }
        K.flagpole(c, 22, 105, 22); K.flag(c, 23, 22, 105, 7, 5, B.CBL, B.CW, true, 1);
        c.clear(32, 2, 105, 32, 4, 105); c.set(31, 1, 105, B.AIR);
        soldiers(c, N_, "guard", 20, 103, 24, 107, 18, 108, 118, 112);
        // lamps, palms
        for (int z = 12; z <= 98; z += 8) { K.lampPost(c, 64, z, 5, B.QUARTZ_PIL, B.LANTERN); K.lampPost(c, 80, z, 5, B.QUARTZ_PIL, B.LANTERN); }
        for (int[] t : new int[][]{{62, 20}, {82, 22}, {62, 44}, {82, 46}, {52, 62}, {92, 62}, {10, 62}, {58, 100}, {86, 100}, {8, 12}, {132, 12}, {134, 90}, {10, 96}}) palm(c, t[0], t[1], 7 + (t[0] % 3));
        soldiers(c, N_, "patrol", 72, 50);
    }
    static void ship(Canvas c, int x, int z, int len) {
        BlockState hull = B.DARK_PLANKS, deck = B.OAK_PLANKS;
        int w = 7;
        for (int i = 0; i < len; i++) {
            int half = Math.min(w / 2, 1 + Math.min(i, len - 1 - i));
            if (i >= len - 3) half = Math.min(half, 1 + (len - 1 - i) );
            int cz = z + w / 2;
            c.fill(x + i, -2, cz - half + 1, x + i, -2, cz + half - 1, hull);
            c.fill(x + i, -1, cz - half, x + i, 0, cz + half, hull);
            c.fill(x + i, 1, cz - half, x + i, 1, cz + half, hull);
            if (half > 1) c.fill(x + i, 1, cz - half + 1, x + i, 1, cz + half - 1, deck);
            c.set(x + i, 2, cz - half, B.DARK_FENCE); c.set(x + i, 2, cz + half, B.DARK_FENCE);
        }
        int mx = x + len / 2 - 2, cz = z + w / 2;
        c.fill(mx, 2, cz, mx, 15, cz, b(Blocks.SPRUCE_LOG));
        for (int dz = -2; dz <= 2; dz++) for (int y = 5; y <= 12; y++) c.set(mx + 1, y, cz + dz, B.CW);
        c.fill(mx, 13, cz - 3, mx, 13, cz + 3, b(Blocks.SPRUCE_LOG));
        int fx = x + len / 3 + 6; c.fill(fx, 2, cz, fx, 10, cz, b(Blocks.SPRUCE_LOG));
        for (int dz = -2; dz <= 2; dz++) for (int y = 4; y <= 9; y++) c.set(fx + 1, y, cz + dz, B.CW);
        c.set(x + len - 1, 2, cz, B.LANTERN); c.set(x, 3, cz, B.LANTERN);
        c.fill(x + len - 4, 2, cz - 1, x + len - 2, 4, cz + 1, B.DARK_PLANKS); c.fill(x + len - 4, 5, cz - 1, x + len - 2, 5, cz + 1, B.OAK_PLANKS);
        K.crates(c, x + 2, cz, 4);
    }
    static void crane(Canvas c, int x, int z) {
        c.fill(x, 1, z, x, 12, z, B.IRON); c.fill(x + 1, 1, z, x + 1, 12, z, B.IRON);
        c.fill(x - 6, 12, z, x + 7, 12, z, B.IRON); c.fill(x, 13, z, x + 1, 13, z, B.CY);
        for (int y = 5; y < 12; y++) c.set(x - 6, y, z, B.CHAIN); c.set(x - 6, 4, z, B.BARREL);
        c.line(x + 1, 12, z, x + 7, 12, z, B.CY);
    }

    // ================================================================= RED MESA SYNDICATE
    static void mesa(Canvas c) {
        String N_ = "red_mesa";
        K.ground(c, 0, 0, 143, 143, B.RED_SAND, B.RED_SAND, B.RED_SAND, B.ORANGE_TERRA, b(Blocks.TERRACOTTA), B.COARSE);
        K.road(c, 8, 74, 135, 82, B.PACKED_MUD, B.COARSE, B.BROWN_TERRA, B.PACKED_MUD);
        K.road(c, 68, 40, 76, 74, B.PACKED_MUD, B.COARSE);
        K.road(c, 98, 82, 106, 135, B.PACKED_MUD, B.COARSE);
        K.road(c, 8, 82, 40, 90, B.PACKED_MUD);
        BlockState adobe = B.ORANGE_TERRA, adobe2 = b(Blocks.TERRACOTTA), trim = B.MUD_BR, white = b(Blocks.SMOOTH_SANDSTONE);
        // ---- walls: thick adobe with ragged battlements and sandbag repairs, gate east
        for (int[] r : new int[][]{{6, 6, 137, 9}, {6, 134, 137, 137}, {6, 10, 9, 133}, {134, 10, 137, 133}}) {
            c.fill(r[0], 1, r[1], r[2], 8, r[3], adobe); c.fill(r[0], 8, r[1], r[2], 8, r[3], adobe2);
            boolean alongX = (r[2] - r[0]) > (r[3] - r[1]);
            for (int i = alongX ? r[0] : r[1]; i <= (alongX ? r[2] : r[3]); i++) {
                int hh = 1 + (c.hash(i, 5, alongX ? r[1] : r[0]) % 3);
                if (hh > 1) { if (alongX) { c.fill(i, 9, r[1], i, 8 + hh, r[1], adobe); c.fill(i, 9, r[3], i, 8 + hh, r[3], adobe); } else { c.fill(r[0], 9, i, r[0], 8 + hh, i, adobe); c.fill(r[2], 9, i, r[2], 8 + hh, i, adobe); } }
            }
        }
        c.walls(6, 1, 6, 137, 2, 137, trim);
        for (int i = 14; i < 134; i += 9) { c.fill(i, 4, 6, i, 6, 6, B.GRAY_PANE); c.fill(i, 4, 137, i, 6, 137, B.GRAY_PANE); c.fill(6, 4, i, 6, 6, i, B.GRAY_PANE); }
        // ragged breach with sandbags
        c.clear(40, 3, 134, 46, 12, 137); K.sandbags(c, 38, 133, 48, 134); c.clear(40, 1, 135, 46, 2, 137);
        // watchtowers (wood + terracotta, searchlights)
        for (int[] t : new int[][]{{2, 2}, {134, 2}, {2, 134}, {134, 134}, {70, 2}, {2, 70}}) {
            K.squareTower(c, t[0], t[1], 8, 20, adobe, trim, false);
            c.fill(t[0] - 1, 21, t[1] - 1, t[0] + 8, 21, t[1] + 8, B.DARK_PLANKS);
            for (int dx : new int[]{-1, 8}) for (int dz : new int[]{-1, 8}) c.fill(t[0] + dx, 22, t[1] + dz, t[0] + dx, 25, t[1] + dz, B.DARK_FENCE);
            c.fill(t[0] - 1, 26, t[1] - 1, t[0] + 8, 26, t[1] + 8, B.DARK_PLANKS);
            c.set(t[0] + 3, 22, t[1] + 3, B.LANTERN); c.set(t[0] + 4, 22, t[1] + 4, B.IRON_BARS); c.set(t[0] + 4, 23, t[1] + 4, B.CBK);
            K.flagpole(c, t[0] + 4, t[1] + 4, 30); K.flag(c, t[0] + 5, 31, t[1] + 4, 4, 3, B.CR, B.CBK, true, 1);
            c.npc(t[0] + 2, 22, t[1] + 2, N_, "guard");
        }
        // east gate: heavy timber doors, towers, skull-sign
        c.clear(134, 1, 66, 137, 10, 78);
        c.fill(133, 11, 64, 138, 13, 80, adobe); c.fill(133, 14, 64, 138, 14, 80, trim);
        for (int z = 65; z <= 79; z += 2) { c.set(138, 15, z, adobe); }
        c.fill(137, 1, 66, 137, 8, 66, B.DARK_LOG); c.fill(137, 1, 78, 137, 8, 78, B.DARK_LOG);
        c.fill(136, 1, 67, 136, 4, 70, B.DARK_PLANKS); c.fill(136, 1, 74, 136, 4, 77, B.DARK_PLANKS); c.fill(136, 5, 67, 136, 5, 77, B.IRON_BARS);
        sign(c, 139, 10, 72, E, "RED MESA", "KEEP OUT", "OR PAY");
        K.flag(c, 139, 14, 64, 5, 5, B.CR, B.CBK, false, 1); K.flag(c, 139, 14, 76, 5, 5, B.CR, B.CBK, false, 1);
        K.sandbags(c, 128, 64, 130, 66); K.sandbags(c, 128, 80, 130, 82);
        soldiers(c, N_, "guard", 131, 70, 131, 76, 133, 65, 133, 79, 128, 72);
        // ---- Palacio (north centre)
        c.fill(38, 0, 12, 106, 0, 62, white);
        c.fillPick(38, 0, 36, 106, 0, 62, white, b(Blocks.CUT_SANDSTONE), white);
        c.room(46, 0, 14, 98, 14, 34, adobe); c.fill(47, 0, 15, 97, 0, 33, white);
        c.fill(46, 14, 14, 98, 14, 34, adobe2);
        for (int x = 46; x <= 98; x += 4) { c.fill(x, 1, 34, x, 13, 34, trim); c.fill(x, 1, 14, x, 13, 14, trim); }
        for (int x = 48; x <= 96; x++) if ((x - 46) % 4 != 0) for (int y : new int[]{3, 8}) { c.fill(x, y, 34, x, y + 2, 34, B.GRAY_PANE); }
        for (int x = 46; x <= 98; x += 2) { c.set(x, 15, 14, adobe); c.set(x, 15, 34, adobe); }
        c.clear(69, 1, 34, 75, 6, 34); c.fill(68, 1, 34, 68, 8, 34, trim); c.fill(76, 1, 34, 76, 8, 34, trim); c.fill(68, 7, 34, 76, 8, 34, trim);
        for (int x = 69; x <= 75; x++) c.stair(x, 6, 35, Blocks.MUD_BRICK_STAIRS, S, true);
        carpetRun(c, 71, 16, 73, 34, Blocks.RED_CARPET); carpetRun(c, 72, 35, 72, 62, Blocks.RED_CARPET);
        // dome and minarets
        c.hollowCyl(72, 24, 9, 15, 20, adobe, B.AIR);
        c.dome(72, 21, 24, 9.5, B.ORANGE_TERRA); c.dome(72, 21, 24, 8.5, white);
        c.fill(72, 30, 24, 72, 36, 24, B.GOLD);
        for (int x : new int[]{47, 97}) { c.hollowCyl(x, 24, 2.6, 15, 30, white, B.AIR); c.tube(x, 24, 3.4, 30, 30, trim); K.cone(c, x, 24, 3.6, 31, 5, B.CR); c.set(x, 37, 24, B.LANTERN); for (int y = 18; y < 30; y += 4) c.fill(x - 3, y, 24, x + 3, y, 24, B.AIR); }
        for (int x : new int[]{54, 90}) K.flag(c, x, 28, 35, 5, 12, B.CR, B.CBK, true, 3);
        // throne room: gold, banners, desk with the fixer
        c.fill(60, 1, 20, 84, 1, 20, B.GOLD.getBlock().defaultBlockState()); c.fill(60, 2, 20, 84, 2, 20, B.AIR);
        c.fill(64, 1, 24, 80, 1, 24, b(Blocks.RED_TERRACOTTA)); c.fill(64, 2, 24, 80, 2, 24, b(Blocks.POLISHED_BLACKSTONE_SLAB));
        for (int x = 52; x <= 92; x += 8) { c.set(x, 1, 18, B.BARREL); c.set(x, 2, 18, B.LANTERN); K.chest(c, x + 2, 1, 18, S); }
        for (int x = 54; x <= 90; x += 6) c.set(x, 12, 26, B.LANTERN.setValue(LanternBlock.HANGING, true));
        c.npc(72, 1, 22, N_, "officer");
        // courtyard: pool + palms + arcade walls
        c.fill(40, 1, 38, 40, 4, 62, trim); c.fill(104, 1, 38, 104, 4, 62, trim); c.fill(40, 1, 62, 104, 4, 62, trim);
        for (int z = 38; z <= 62; z += 4) { c.fill(40, 4, z, 40, 6, z, adobe); c.fill(104, 4, z, 104, 6, z, adobe); }
        c.clear(66, 1, 62, 78, 6, 62); c.fill(65, 1, 62, 65, 8, 62, trim); c.fill(79, 1, 62, 79, 8, 62, trim); c.fill(65, 8, 62, 79, 8, 62, trim);
        c.cyl(72, 48, 7, 0, 0, B.CYAN_TERRA); c.cyl(72, 48, 5.5, 0, 0, B.WATER); c.cyl(72, 48, 6.5, 1, 1, B.AIR);
        c.cyl(72, 48, 2, 0, 1, white); c.set(72, 2, 48, B.WATER);
        for (int[] t : new int[][]{{46, 42}, {98, 42}, {46, 58}, {98, 58}, {58, 40}, {86, 40}}) palm(c, t[0], t[1], 6);
        soldiers(c, N_, "guard", 66, 44, 78, 44, 66, 54, 78, 54, 70, 60, 74, 60);
        // ---- houses (NW + W): adobe boxes
        K.Style ms = new K.Style(adobe, adobe2, trim, trim, white, B.GLASS_PANE, Blocks.MUD_BRICK_STAIRS, trim, adobe, 1, adobe2, Blocks.JUNGLE_DOOR, white);
        K.Style ms2 = new K.Style(b(Blocks.WHITE_TERRACOTTA), adobe, trim, trim, white, B.GLASS_PANE, Blocks.MUD_BRICK_STAIRS, trim, adobe, 1, adobe, Blocks.ACACIA_DOOR, b(Blocks.CUT_SANDSTONE));
        int[][] hl = {{10, 12, 9, 8}, {22, 12, 11, 9}, {36, 13, 7, 8}, {10, 24, 10, 9}, {23, 26, 8, 8}, {10, 38, 8, 8}, {20, 40, 11, 9}, {34, 40, 8, 8},
                {10, 52, 12, 9}, {26, 54, 8, 8}, {10, 66, 9, 7}, {110, 12, 10, 9}, {124, 12, 9, 9}, {110, 26, 9, 8}, {123, 28, 10, 8}, {110, 40, 11, 9}, {124, 42, 8, 8}, {110, 54, 9, 8}, {123, 56, 10, 8}};
        for (int i = 0; i < hl.length; i++) {
            int[] h = hl[i];
            K.house(c, (i % 2 == 0) ? ms : ms2, h[0], h[1], h[2], h[3], 1 + (i % 3 == 0 ? 1 : 0), K.doorToward(h[0], h[1], h[2], h[3], 72, 78), i);
            int fl = 1 + (i % 3 == 0 ? 1 : 0), ry = 4 * fl + 2;
            if (i % 3 == 1) c.dome(h[0] + h[2] / 2, ry - 1, h[1] + h[3] / 2, 3.2, white);
            else { K.barrel(c, h[0] + 1, ry, h[1] + 1); c.set(h[0] + h[2] - 2, ry, h[1] + 1, B.CHAIN); }
            // awning over door
            c.fill(h[0] + h[2] / 2 - 1, 3, h[1] + h[3], h[0] + h[2] / 2 + 1, 3, h[1] + h[3] + 1, (i % 2 == 0) ? B.RED_WOOL : B.YELLOW_WOOL);
        }
        // ---- compounds (SW): garages, trucks, ammo piles
        for (int[] cp : new int[][]{{10, 96, 34, 30}, {50, 98, 36, 30}}) {
            int x0 = cp[0], z0 = cp[1], w = cp[2], d = cp[3];
            c.fill(x0, 0, z0, x0 + w, 0, z0 + d, B.COARSE);
            c.fill(x0, 1, z0, x0 + w, 4, z0, adobe); c.fill(x0, 1, z0 + d, x0 + w, 4, z0 + d, adobe); c.fill(x0, 1, z0, x0, 4, z0 + d, adobe); c.fill(x0 + w, 1, z0, x0 + w, 4, z0 + d, adobe);
            for (int i = 0; i <= w; i += 2) { c.set(x0 + i, 5, z0, adobe2); c.set(x0 + i, 5, z0 + d, adobe2); }
            for (int i = 0; i <= d; i += 2) { c.set(x0, 5, z0 + i, adobe2); c.set(x0 + w, 5, z0 + i, adobe2); }
            c.clear(x0 + w / 2 - 3, 1, z0 + d, x0 + w / 2 + 3, 4, z0 + d);
            c.fill(x0 + w / 2 - 4, 1, z0 + d, x0 + w / 2 - 4, 6, z0 + d, B.DARK_LOG); c.fill(x0 + w / 2 + 4, 1, z0 + d, x0 + w / 2 + 4, 6, z0 + d, B.DARK_LOG);
            truck(c, x0 + 3, z0 + 4, B.CBK, B.CR, true); truck(c, x0 + 3, z0 + 11, b(Blocks.BROWN_CONCRETE), B.CBK, true);
            truck(c, x0 + w - 12, z0 + 5, B.CO, B.CBK, false);
            K.crates(c, x0 + w - 6, z0 + d - 5, 8); K.crates(c, x0 + w - 3, z0 + d - 5, 8);
            for (int i = 0; i < 4; i++) K.barrel(c, x0 + 3 + i, 1, z0 + d - 2);
            K.sandbags(c, x0 + w / 2 - 6, z0 + d + 2, x0 + w / 2 - 3, z0 + d + 3); K.sandbags(c, x0 + w / 2 + 3, z0 + d + 2, x0 + w / 2 + 6, z0 + d + 3);
            c.npc(x0 + w / 2 - 2, 1, z0 + d + 3, N_, "guard"); c.npc(x0 + w / 2 + 2, 1, z0 + d + 3, N_, "guard"); c.npc(x0 + 10, 1, z0 + 8, N_, "trooper");
        }
        // ---- bazaar along the main street + black market alley
        int si = 0;
        BlockState[] cl = {B.RED_WOOL, B.YELLOW_WOOL, B.ORANGE_WOOL, B.WHITE_WOOL, B.BLACK_WOOL};
        for (int x = 14; x <= 126; x += 8) { if (x > 94 && x < 112) continue; K.stall(c, x, 70, 6, 4, cl[si % 5], cl[(si + 2) % 5], B.DARK_PLANKS, si, S); c.npc(x + 2, 1, 72, N_, "merchant"); si++; }
        for (int x = 14; x <= 126; x += 8) { if (x > 94 && x < 112) continue; K.stall(c, x, 83, 6, 4, cl[(si + 1) % 5], cl[(si + 3) % 5], B.DARK_PLANKS, si, N); si++; }
        for (int x = 14; x <= 126; x += 16) { c.fill(x, 0, 75, x + 5, 0, 81, (x % 32 == 14) ? B.RED_WOOL : B.BLUE_WOOL); }
        // black market alley: covered souk of planks with red lanterns, east-south
        c.fill(108, 0, 100, 132, 0, 132, b(Blocks.PACKED_MUD));
        for (int[] bld : new int[][]{{108, 100, 8, 12}, {108, 116, 8, 14}, {124, 100, 8, 14}, {124, 118, 8, 12}}) { K.house(c, ms2, bld[0], bld[1], bld[2], bld[3], 1, bld[0] < 118 ? K.E : K.W, bld[0] + bld[1]); }
        for (int z = 100; z <= 130; z += 3) { c.fill(117, 5, z, 123, 5, z, B.DARK_PLANKS); c.set(117, 4, z, B.DARK_FENCE); c.set(123, 4, z, B.DARK_FENCE); c.set(120, 4, z, B.LANTERN.setValue(LanternBlock.HANGING, true)); }
        c.fill(116, 5, 100, 124, 5, 130, B.BLACK_WOOL);
        for (int z = 100; z <= 130; z += 6) c.fill(117, 5, z, 123, 5, z, B.DARK_PLANKS);
        c.fill(118, 0, 100, 122, 0, 130, B.PACKED_MUD);
        c.fill(114, 1, 120, 114, 3, 126, B.DARK_PLANKS); c.fill(113, 1, 120, 113, 1, 126, B.DARK_PLANKS);
        for (int i = 0; i < 4; i++) { c.set(118, 1, 122 + i * 2, B.DARK_PLANKS); c.set(118, 2, 122 + i * 2, b(Blocks.TNT)); K.barrel(c, 122, 1, 122 + i * 2); }
        K.chest(c, 119, 1, 110, S); K.crates(c, 119, 104, 8); K.crates(c, 121, 126, 8);
        c.npc(120, 1, 114, N_, "merchant"); c.npc(120, 1, 124, N_, "merchant");
        sign(c, 114, 4, 114, E, "ARMAS", "NO QUESTIONS");
        // ---- misc: cacti, dead bushes, scrap barricades
        for (int[] t : new int[][]{{12, 8}, {138, 100}, {60, 70}, {84, 70}, {30, 92}, {100, 66}, {60, 134}, {128, 136}, {6, 100}}) { c.fill(t[0], 1, t[1], t[0], 3 + t[0] % 2, t[1], b(Blocks.CACTUS)); }
        for (int[] t : new int[][]{{92, 90}, {44, 70}, {120, 90}}) { c.set(t[0], 1, t[1], b(Blocks.DEAD_BUSH)); }
        for (int x = 98; x < 108; x++) { c.set(x, 1, 94, B.IRON_BARS); if (x % 3 == 0) c.set(x, 2, 94, B.BARREL); }
        soldiers(c, N_, "patrol", 100, 78);
    }

    // ================================================================= VERDANT FREE STATES
    static void verdant(Canvas c) {
        String N_ = "verdant";
        BlockState grass = b(Blocks.GRASS_BLOCK), moss = b(Blocks.MOSS_BLOCK), mud = b(Blocks.MUD), pod = B.PODZOL;
        K.ground(c, 0, 0, 143, 143, grass, grass, grass, pod, moss, pod);
        // streets (dirt paths)
        K.road(c, 68, 92, 76, 143, B.PATH, B.PATH, B.COARSE); K.road(c, 68, 44, 76, 84, B.PATH, B.PATH, B.COARSE);
        K.road(c, 14, 94, 130, 98, B.PATH, B.COARSE, B.PATH);
        K.road(c, 14, 62, 130, 66, B.PATH, B.COARSE, B.PATH);
        // ---- river W-E (z 76..84) with muddy banks
        c.fill(0, 0, 74, 143, 0, 86, mud);
        c.fill(0, 0, 76, 143, 0, 84, B.AIR); c.fill(0, -3, 76, 143, -1, 84, B.WATER); c.fill(0, -4, 76, 143, -4, 84, mud); c.fill(0, -3, 75, 143, -1, 75, B.STONE_BR_M); c.fill(0, -3, 85, 143, -1, 85, B.STONE_BR_M);
        c.fill(0, 0, 75, 143, 0, 75, B.STONE_BR_M); c.fill(0, 0, 85, 143, 0, 85, B.STONE_BR_M);
        // ---- palisade ring r=66 (dark logs + mossy base), gate south
        BlockState log = B.DARK_LOG, lgs = b(Blocks.SPRUCE_LOG);
        c.tubeFn(72, 72, 66, 1, 10, (x, y, z) -> y <= 2 ? B.STONE_BR_M : ((x + z) % 2 == 0 ? log : lgs));
        c.tubeFn(72, 72, 65, 1, 9, (x, y, z) -> y <= 2 ? B.COBBLE : null);
        for (int a = 0; a < 720; a++) { double t = Math.toRadians(a / 2.0); int x = 72 + (int) Math.round(Math.cos(t) * 66.2), z = 72 + (int) Math.round(Math.sin(t) * 66.2); if (a % 2 == 0 && (a / 2) % 2 == 0) c.set(x, 11, z, lgs); }
        c.tube(72, 72, 64, 7, 7, B.OAK_PLANKS); c.tube(72, 72, 63, 8, 8, B.DARK_FENCE);
        for (int a = 0; a < 360; a += 30) { double t = Math.toRadians(a); int x = 72 + (int) Math.round(Math.cos(t) * 66), z = 72 + (int) Math.round(Math.sin(t) * 66); K.roundTower(c, x, z, 3.5, 13, b(Blocks.SPRUCE_PLANKS), b(Blocks.STRIPPED_SPRUCE_LOG), B.CGN, 4, true); c.fill(x, 14, z, x, 14, z, B.AIR); }
        // river passes under the palisade through a grated water-gate
        c.clear(0, 1, 76, 143, 12, 84);
        for (int z = 76; z <= 84; z += 2) for (int x : new int[]{4, 139}) c.fill(x, -3, z, x, 8, z, B.IRON_BARS);
        // main gate (south): clear opening, timber arch + towers
        c.clear(66, 1, 134, 78, 14, 142);
        for (int x : new int[]{64, 80}) { c.fill(x, 1, 136, x + 1, 16, 137, B.DARK_LOG); c.fill(x, 1, 136, x + 1, 2, 137, B.STONE_BR_M); }
        c.fill(64, 14, 136, 81, 16, 137, B.DARK_LOG); c.fill(66, 13, 136, 79, 13, 137, B.SPRUCE_PLANKS);
        for (int x = 64; x <= 81; x += 2) c.set(x, 17, 136, lgs);
        sign(c, 72, 12, 135, N, "VERDANT", "FREE STATES"); sign(c, 72, 12, 138, S, "VERDANT", "FREE STATES");
        K.flagpole(c, 63, 134, 21); K.flag(c, 64, 21, 134, 6, 5, B.CGN, B.CY, true, 4);
        K.flagpole(c, 82, 134, 21); K.flag(c, 83, 21, 134, 6, 5, B.CGN, B.CY, true, 4);
        soldiers(c, N_, "guard", 70, 132, 74, 132, 70, 138, 74, 138);
        // ---- bridges
        for (int bx : new int[]{40, 72, 104}) {
            int w = bx == 72 ? 9 : 5, x0 = bx - w / 2;
            c.fill(x0, 0, 76, x0 + w - 1, 0, 84, B.OAK_PLANKS);
            for (int z : new int[]{75, 85}) { c.fill(x0 + 1, 1, z, x0 + 1, 1, z, B.DARK_FENCE); }
            c.fill(x0, 1, 76, x0, 1, 84, B.DARK_FENCE); c.fill(x0 + w - 1, 1, 76, x0 + w - 1, 1, 84, B.DARK_FENCE);
            for (int z : new int[]{77, 83}) { c.fill(x0, -3, z, x0, -1, z, B.DARK_LOG); c.fill(x0 + w - 1, -3, z, x0 + w - 1, -1, z, B.DARK_LOG); }
            c.set(x0, 2, 76, B.LANTERN); c.set(x0 + w - 1, 2, 84, B.LANTERN);
        }
        // ---- Council Longhouse (north centre)
        int hx = 44, hz = 26, hw = 56, hd = 16;
        c.fill(hx - 3, 0, hz - 3, hx + hw + 3, 0, hz + hd + 8, b(Blocks.PODZOL));
        c.room(hx, 0, hz, hx + hw - 1, 8, hz + hd - 1, B.COBBLE.getBlock().defaultBlockState());
        c.walls(hx, 1, hz, hx + hw - 1, 3, hz + hd - 1, B.STONE_BR_M);
        c.walls(hx, 4, hz, hx + hw - 1, 8, hz + hd - 1, b(Blocks.JUNGLE_PLANKS));
        c.fill(hx + 1, 0, hz + 1, hx + hw - 2, 0, hz + hd - 2, B.SPRUCE_PLANKS);
        for (int x = hx; x < hx + hw; x += 5) { c.fill(x, 1, hz, x, 9, hz, b(Blocks.JUNGLE_LOG)); c.fill(x, 1, hz + hd - 1, x, 9, hz + hd - 1, b(Blocks.JUNGLE_LOG)); }
        for (int x = hx + 1; x < hx + hw - 1; x++) if ((x - hx) % 5 != 0) for (int z : new int[]{hz, hz + hd - 1}) c.fill(x, 5, z, x, 6, z, B.GLASS_PANE);
        K.gable(c, hx - 1, hz, hx + hw, hz + hd - 1, 9, Blocks.BAMBOO_STAIRS, b(Blocks.BAMBOO_PLANKS), b(Blocks.JUNGLE_PLANKS), true);
        for (int s : new int[]{hx - 2, hx + hw + 1}) { c.line(s, 17, hz + hd / 2 - 2, s + (s < hx ? -2 : 2), 20, hz + hd / 2 - 2, b(Blocks.JUNGLE_LOG)); c.line(s, 17, hz + hd / 2 + 2, s + (s < hx ? -2 : 2), 20, hz + hd / 2 + 2, b(Blocks.JUNGLE_LOG)); }
        c.clear(hx + hw / 2 - 2, 1, hz + hd - 1, hx + hw / 2 + 2, 4, hz + hd - 1); c.fill(hx + hw / 2 - 3, 1, hz + hd - 1, hx + hw / 2 - 3, 6, hz + hd - 1, b(Blocks.JUNGLE_LOG)); c.fill(hx + hw / 2 + 3, 1, hz + hd - 1, hx + hw / 2 + 3, 6, hz + hd - 1, b(Blocks.JUNGLE_LOG)); c.fill(hx + hw / 2 - 3, 5, hz + hd - 1, hx + hw / 2 + 3, 6, hz + hd - 1, b(Blocks.JUNGLE_LOG));
        // veranda
        for (int x = hx + 2; x < hx + hw - 2; x += 3) { c.fill(x, 1, hz + hd + 2, x, 3, hz + hd + 2, B.DARK_FENCE); }
        c.fill(hx + 2, 4, hz + hd, hx + hw - 3, 4, hz + hd + 2, B.DARK_PLANKS);
        for (int x : new int[]{hx - 6, hx + hw + 5}) { // totems
            for (int y = 1; y <= 12; y++) c.fill(x, y, hz + hd + 5, x, y, hz + hd + 5, y % 3 == 0 ? B.CR : y % 3 == 1 ? B.CY : B.CGN);
            c.set(x, 13, hz + hd + 5, B.GOLD); c.fill(x - 1, 8, hz + hd + 5, x - 1, 8, hz + hd + 5, B.CY); c.fill(x + 1, 8, hz + hd + 5, x + 1, 8, hz + hd + 5, B.CY);
        }
        K.flagpole(c, hx + hw / 2 - 8, hz + hd + 4, 20); K.flag(c, hx + hw / 2 - 7, 20, hz + hd + 4, 7, 5, B.CGN, B.CY, true, 5);
        K.flagpole(c, hx + hw / 2 + 8, hz + hd + 4, 20); K.flag(c, hx + hw / 2 + 9, 20, hz + hd + 4, 7, 5, B.CGN, B.CY, true, 5);
        // interior: long table, fire pit, desk, racks
        int cz = hz + hd / 2;
        for (int x = hx + 8; x <= hx + hw - 9; x++) { if (Math.abs(x - (hx + hw / 2)) < 3) continue; c.set(x, 1, cz, B.DARK_FENCE); c.set(x, 2, cz, b(Blocks.SPRUCE_PRESSURE_PLATE)); if (x % 3 == 0) { c.stair(x, 1, cz - 2, Blocks.SPRUCE_STAIRS, S, false); c.stair(x, 1, cz + 2, Blocks.SPRUCE_STAIRS, N, false); } }
        c.set(hx + hw / 2, 0, cz, b(Blocks.NETHERRACK)); c.set(hx + hw / 2, 1, cz, B.CAMPFIRE); c.fill(hx + hw / 2 - 1, 0, cz - 1, hx + hw / 2 + 1, 0, cz + 1, B.COBBLE);
        c.fill(hx + hw / 2 - 5, 1, hz + 2, hx + hw / 2 + 5, 1, hz + 2, b(Blocks.JUNGLE_PLANKS)); c.fill(hx + hw / 2 - 5, 2, hz + 2, hx + hw / 2 + 5, 2, hz + 2, b(Blocks.JUNGLE_SLAB));
        c.npc(hx + hw / 2, 1, hz + 3, N_, "officer");
        for (int x = hx + 3; x < hx + hw - 3; x += 8) { c.set(x, 1, hz + 1, B.BOOKSHELF); K.chest(c, x + 1, 1, hz + 1, S); c.set(x, 7, cz, B.LANTERN.setValue(LanternBlock.HANGING, true)); c.set(x + 4, 1, hz + hd - 2, B.BARREL); }
        for (int x = hx + 2; x < hx + hw - 2; x += 5) c.set(x, 5, hz + 1, B.GREEN_WOOL);
        soldiers(c, N_, "guard", hx + hw / 2 - 5, hz + hd + 3, hx + hw / 2 + 5, hz + hd + 3, hx + 12, hz + hd + 3);
        // ---- stilt-houses on the river banks (over water) + houses inland
        K.Style vs = new K.Style(b(Blocks.JUNGLE_PLANKS), b(Blocks.STRIPPED_JUNGLE_LOG), B.STONE_BR_M, b(Blocks.JUNGLE_LOG), B.SPRUCE_PLANKS, B.GLASS_PANE, Blocks.BAMBOO_STAIRS, b(Blocks.BAMBOO_PLANKS), b(Blocks.JUNGLE_PLANKS), 0, B.DARK_FENCE, Blocks.JUNGLE_DOOR, B.OAK_PLANKS);
        int[][] st = {{14, 66, 10, 9}, {28, 66, 9, 8}, {50, 66, 10, 8}, {88, 66, 10, 8}, {106, 66, 9, 9}, {120, 66, 10, 8}};
        for (int i = 0; i < st.length; i++) K.house(c, vs, st[i][0], st[i][1], st[i][2], st[i][3], 1 + (i % 2), K.S, i);
        int[][] st2 = {{14, 88, 10, 7}, {30, 88, 9, 7}, {50, 87, 10, 7}, {90, 88, 10, 7}, {106, 88, 9, 7}, {120, 88, 10, 7}};
        for (int i = 0; i < st2.length; i++) { // on stilts: the house floor sits over the water-side bank, with log piles below
            int[] h = st2[i]; K.house(c, vs, h[0], h[1], h[2], h[3], 1, K.N, i + 3);
            c.fill(h[0], -2, h[1], h[0], -1, h[1], B.DARK_LOG);
        }
        // docks with canoes
        for (int x : new int[]{52, 92, 120}) { c.fill(x, 0, 86, x + 2, 0, 90, B.OAK_PLANKS); for (int z = 86; z <= 90; z += 2) { c.set(x, 1, z, B.DARK_FENCE); c.set(x + 2, 1, z, B.DARK_FENCE); } }
        for (int[] cn : new int[][]{{54, 78}, {94, 80}, {20, 79}, {116, 77}}) { for (int i = 0; i < 6; i++) { int hw2 = i == 0 || i == 5 ? 0 : 1; c.fill(cn[0] + i, -1, cn[1] - hw2, cn[0] + i, -1, cn[1] + hw2, B.OAK_PLANKS); c.set(cn[0] + i, 0, cn[1] - 1, i == 0 || i == 5 ? B.AIR : B.OAK_PLANKS); c.set(cn[0] + i, 0, cn[1] + 1, i == 0 || i == 5 ? B.AIR : B.OAK_PLANKS); } c.set(cn[0] + 3, 0, cn[1], B.BARREL); }
        // ---- barracks (west): thatch huts + camo net over the yard
        for (int i = 0; i < 3; i++) hall(c, 10, 28 + i * 11, 26, 8, 5, b(Blocks.JUNGLE_PLANKS), B.STONE_BR_M, b(Blocks.JUNGLE_LOG), B.GLASS_PANE, B.SPRUCE_PLANKS, B.OAK_PLANKS, Blocks.BAMBOO_STAIRS, b(Blocks.BAMBOO_PLANKS), true, Blocks.JUNGLE_DOOR, true);
        // training yard
        c.fill(40, 0, 28, 44, 0, 60, B.COARSE); for (int z = 30; z <= 58; z += 6) { c.set(42, 1, z, b(Blocks.TARGET)); c.set(42, 2, z, B.AIR); c.fill(36, 1, z, 36, 2, z, B.HAY); }
        // camo net over barracks yard
        for (int x = 8; x <= 38; x++) for (int z = 22; z <= 64; z++) if ((c.hash(x, 9, z) % 5) != 0) c.set(x, 10, z, b(Blocks.OAK_LEAVES).setValue(LeavesBlock.PERSISTENT, true));
        for (int x : new int[]{8, 22, 38}) for (int z : new int[]{22, 43, 64}) c.fill(x, 1, z, x, 10, z, B.DARK_LOG);
        // ---- armory + market (east)
        c.room(106, 0, 24, 128, 7, 42, B.STONE_BR_M); c.fill(107, 0, 25, 127, 0, 41, B.SPRUCE_PLANKS);
        for (int x = 108; x < 127; x += 3) { c.fill(x, 3, 24, x, 4, 24, B.IRON_BARS); c.fill(x, 3, 42, x, 4, 42, B.IRON_BARS); }
        c.clear(116, 1, 42, 118, 3, 42); c.fill(106, 7, 24, 128, 7, 42, b(Blocks.MOSSY_COBBLESTONE_SLAB)); c.walls(106, 8, 24, 128, 8, 42, b(Blocks.MOSSY_COBBLESTONE_WALL));
        for (int x = 109; x < 126; x += 3) { c.set(x, 1, 26, B.DISPENSER); K.chest(c, x + 1, 1, 26, S); c.set(x, 4, 40, B.LANTERN.setValue(LanternBlock.HANGING, true)); }
        c.npc(117, 1, 36, N_, "merchant");
        int si = 0; for (int x = 82; x <= 126; x += 9) { if (x > 100 && x < 126 && false) continue; K.stall(c, x, 100, 6, 4, B.CGN, B.CLM, B.DARK_PLANKS, si++, S); c.npc(x + 2, 1, 102, N_, "merchant"); }
        for (int x = 14; x <= 54; x += 9) K.stall(c, x, 100, 6, 4, B.CY, B.CGN, B.DARK_PLANKS, si++, S);
        // ---- watchtowers on log stilts + rope bridge
        for (int[] t : new int[][]{{30, 112}, {100, 112}, {20, 14}, {122, 14}}) {
            for (int dx : new int[]{0, 4}) for (int dz : new int[]{0, 4}) c.fill(t[0] + dx, 1, t[1] + dz, t[0] + dx, 18, t[1] + dz, B.DARK_LOG);
            for (int y : new int[]{6, 12}) { c.fill(t[0], y, t[1], t[0] + 4, y, t[1], b(Blocks.SPRUCE_LOG)); c.fill(t[0], y, t[1] + 4, t[0] + 4, y, t[1] + 4, b(Blocks.SPRUCE_LOG)); c.fill(t[0], y, t[1], t[0], y, t[1] + 4, b(Blocks.SPRUCE_LOG)); c.fill(t[0] + 4, y, t[1], t[0] + 4, y, t[1] + 4, b(Blocks.SPRUCE_LOG)); }
            c.fill(t[0] - 1, 18, t[1] - 1, t[0] + 5, 18, t[1] + 5, B.SPRUCE_PLANKS); c.walls(t[0] - 1, 19, t[1] - 1, t[0] + 5, 19, t[1] + 5, B.DARK_FENCE);
            for (int dx : new int[]{-1, 5}) for (int dz : new int[]{-1, 5}) c.fill(t[0] + dx, 19, t[1] + dz, t[0] + dx, 22, t[1] + dz, B.DARK_LOG);
            K.gable(c, t[0] - 1, t[1] - 1, t[0] + 5, t[1] + 5, 23, Blocks.BAMBOO_STAIRS, b(Blocks.BAMBOO_PLANKS), b(Blocks.JUNGLE_PLANKS), true);
            c.ladder(t[0] + 2, 1, 18, t[1] - 1, N); c.set(t[0] + 2, 20, t[1] + 2, B.LANTERN); c.npc(t[0] + 2, 19, t[1] + 2, N_, "guard");
        }
        for (int x = 34; x < 100; x++) { c.set(x, 18, 114, B.CHAIN.setValue(ChainBlock.AXIS, Direction.Axis.X)); if (x % 3 == 0) c.set(x, 19, 114, B.DARK_FENCE); }
        // ---- jungle trees and undergrowth
        for (int[] t : new int[][]{{12, 8}, {32, 6}, {56, 8}, {88, 8}, {118, 8}, {134, 40}, {136, 60}, {8, 104}, {6, 124}, {40, 130}, {104, 130}, {128, 126}, {126, 104}, {50, 120}, {96, 120}, {58, 56}, {86, 56}, {60, 22}, {88, 20}})
            K.tree(c, t[0], t[1], 11 + t[0] % 4, Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES);
        for (int i = 0; i < 90; i++) { int x = 8 + c.hash(i, 1, 3) % 128, z = 8 + c.hash(i, 2, 3) % 128; if (z > 72 && z < 88) continue; c.set(x, 1, z, (i & 1) == 0 ? b(Blocks.FERN) : b(Blocks.SHORT_GRASS)); }
        for (int z = 14; z <= 130; z += 9) { K.lampSimple(c, 66, z, 4, B.DARK_FENCE); K.lampSimple(c, 78, z + 4, 4, B.DARK_FENCE); }
        soldiers(c, N_, "patrol", 72, 100);
    }

    // ================================================================= OUTPOSTS (52x52)
    static void outpost(Canvas c, String n) {
        BlockState g1, g2; BlockState wall, wall2, top, pane, floor, roofSlab; Block stair; BlockState ridge; BlockState flagA, flagB; int emblem; Block door;
        switch (n) {
            case "ostrand" -> { g1 = b(Blocks.GRASS_BLOCK); g2 = B.COARSE; wall = B.CLG; wall2 = B.CG; top = B.CG; pane = B.GRAY_PANE; floor = B.AND_P; roofSlab = B.CG; stair = Blocks.DEEPSLATE_TILE_STAIRS; ridge = B.DEEP_T; flagA = B.CR; flagB = B.CY; emblem = 5; door = Blocks.IRON_DOOR; }
            case "valemont" -> { g1 = B.SAND; g2 = B.SANDSTONE; wall = B.QUARTZ_BR; wall2 = B.SMOOTH_QUARTZ; top = B.SMOOTH_QUARTZ; pane = B.GLASS_PANE; floor = B.DIO_P; roofSlab = B.QUARTZ; stair = Blocks.PRISMARINE_BRICK_STAIRS; ridge = b(Blocks.PRISMARINE_BRICKS); flagA = B.CBL; flagB = B.CW; emblem = 1; door = Blocks.SPRUCE_DOOR; }
            case "red_mesa" -> { g1 = B.RED_SAND; g2 = B.ORANGE_TERRA; wall = B.ORANGE_TERRA; wall2 = B.MUD_BR; top = b(Blocks.TERRACOTTA); pane = B.GRAY_PANE; floor = b(Blocks.SMOOTH_SANDSTONE); roofSlab = b(Blocks.CUT_SANDSTONE); stair = Blocks.MUD_BRICK_STAIRS; ridge = B.MUD_BR; flagA = B.CR; flagB = B.CBK; emblem = 1; door = Blocks.ACACIA_DOOR; }
            case "ironhaven" -> { g1 = b(Blocks.STONE); g2 = B.ANDESITE; wall = B.STONE_BR; wall2 = B.DEEP_BR; top = B.DEEP_T; pane = B.GRAY_PANE; floor = B.DEEP_P; roofSlab = B.DEEP_T; stair = Blocks.DEEPSLATE_TILE_STAIRS; ridge = B.DEEP_T; flagA = B.CCY; flagB = B.CW; emblem = 4; door = Blocks.IRON_DOOR; }
            case "brinehold" -> { g1 = B.SAND; g2 = B.SANDSTONE; wall = B.SPRUCE_PLANKS; wall2 = B.DARK_LOG; top = B.OAK_PLANKS; pane = B.GLASS_PANE; floor = B.OAK_PLANKS; roofSlab = B.OAK_PLANKS; stair = Blocks.SPRUCE_STAIRS; ridge = B.SPRUCE_PLANKS; flagA = B.CBK; flagB = B.CR; emblem = 5; door = Blocks.JUNGLE_DOOR; }
            case "saltmarsh" -> { g1 = b(Blocks.MUD); g2 = b(Blocks.MUDDY_MANGROVE_ROOTS); wall = b(Blocks.MANGROVE_PLANKS); wall2 = b(Blocks.MANGROVE_LOG); top = b(Blocks.MANGROVE_PLANKS); pane = B.GLASS_PANE; floor = b(Blocks.MANGROVE_PLANKS); roofSlab = b(Blocks.MANGROVE_PLANKS); stair = Blocks.MANGROVE_STAIRS; ridge = b(Blocks.MANGROVE_PLANKS); flagA = B.CLM; flagB = B.CY; emblem = 1; door = Blocks.MANGROVE_DOOR; }
            case "tarnfell" -> { g1 = b(Blocks.GRASS_BLOCK); g2 = b(Blocks.STONE_BRICKS); wall = b(Blocks.STONE_BRICKS); wall2 = b(Blocks.SPRUCE_PLANKS); top = b(Blocks.COBBLED_DEEPSLATE); pane = B.GLASS_PANE; floor = b(Blocks.SPRUCE_PLANKS); roofSlab = b(Blocks.COBBLED_DEEPSLATE); stair = Blocks.COBBLED_DEEPSLATE_STAIRS; ridge = b(Blocks.STONE_BRICKS); flagA = b(Blocks.CYAN_WOOL); flagB = b(Blocks.WHITE_WOOL); emblem = 4; door = Blocks.SPRUCE_DOOR; }
            case "kaldera" -> { g1 = b(Blocks.DEEPSLATE); g2 = b(Blocks.POLISHED_BASALT); wall = b(Blocks.SMOOTH_BASALT); wall2 = b(Blocks.POLISHED_BLACKSTONE_BRICKS); top = b(Blocks.POLISHED_BASALT); pane = b(Blocks.ORANGE_STAINED_GLASS_PANE); floor = b(Blocks.POLISHED_BASALT); roofSlab = b(Blocks.POLISHED_BASALT); stair = Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS; ridge = b(Blocks.GRAY_CONCRETE); flagA = b(Blocks.BLACK_WOOL); flagB = b(Blocks.ORANGE_WOOL); emblem = 1; door = Blocks.DARK_OAK_DOOR; }
            case "sunreach" -> { g1 = b(Blocks.SAND); g2 = b(Blocks.SMOOTH_SANDSTONE); wall = b(Blocks.WHITE_CONCRETE); wall2 = b(Blocks.CUT_SANDSTONE); top = b(Blocks.SMOOTH_SANDSTONE); pane = b(Blocks.LIGHT_BLUE_STAINED_GLASS_PANE); floor = b(Blocks.SMOOTH_SANDSTONE); roofSlab = b(Blocks.WHITE_CONCRETE); stair = Blocks.SMOOTH_SANDSTONE_STAIRS; ridge = b(Blocks.CUT_SANDSTONE); flagA = b(Blocks.YELLOW_WOOL); flagB = b(Blocks.CYAN_WOOL); emblem = 5; door = Blocks.ACACIA_DOOR; }
            default -> { g1 = b(Blocks.GRASS_BLOCK); g2 = B.PODZOL; wall = B.DARK_LOG; wall2 = B.STONE_BR_M; top = B.OAK_PLANKS; pane = B.GLASS_PANE; floor = B.SPRUCE_PLANKS; roofSlab = B.OAK_PLANKS; stair = Blocks.BAMBOO_STAIRS; ridge = b(Blocks.BAMBOO_PLANKS); flagA = B.CGN; flagB = B.CY; emblem = 4; door = Blocks.JUNGLE_DOOR; }
        }
        K.ground(c, 0, 0, 51, 51, g1, g1, g2);
        K.road(c, 22, 8, 29, 51, g2 == B.COARSE ? B.AND_P : g2, floor);
        // perimeter
        boolean log = n.equals("verdant");
        for (int[] r : new int[][]{{4, 4, 47, 5}, {4, 46, 47, 47}, {4, 6, 5, 45}, {46, 6, 47, 45}}) {
            c.fill(r[0], 1, r[1], r[2], 5, r[3], wall); c.fill(r[0], 6, r[1], r[2], 6, r[3], top);
            if (log) for (int i = (r[2] - r[0] > r[3] - r[1]) ? r[0] : r[1]; i <= ((r[2] - r[0] > r[3] - r[1]) ? r[2] : r[3]); i++) { if (r[2] - r[0] > r[3] - r[1]) c.set(i, 7, r[1], B.DARK_LOG); else c.set(r[0], 7, i, B.DARK_LOG); }
            else K.rampart(c, r[0], r[1], r[2], r[3], 6, wall, top, wall2);
        }
        c.clear(21, 1, 46, 30, 8, 47);
        for (int[] t : new int[][]{{2, 2}, {42, 2}, {2, 42}, {42, 42}}) { K.squareTower(c, t[0], t[1], 8, 11, wall, wall2, true); c.set(t[0] + 3, 12, t[1] + 3, B.LANTERN); K.flagpole(c, t[0] + 4, t[1] + 4, 15); K.flag(c, t[0] + 5, 16, t[1] + 4, 3, 2, flagA, flagB, true, emblem); }
        // gatehouse arch + barrier
        c.fill(19, 1, 45, 20, 9, 48, wall2); c.fill(31, 1, 45, 32, 9, 48, wall2); c.fill(19, 8, 45, 32, 9, 48, wall2);
        sign(c, 25, 7, 49, S, n.equals("red_mesa") ? "RED MESA" : n.equals("ostrand") ? "OSTRAND" : n.equals("valemont") ? "VALEMONT" : "VERDANT", "CHECKPOINT");
        c.fill(22, 1, 50, 22, 1, 50, flagA); c.fill(29, 1, 50, 29, 1, 50, flagA); c.fill(23, 2, 50, 28, 2, 50, flagA); c.fill(23, 3, 50, 28, 3, 50, flagB);
        K.sandbags(c, 16, 44, 19, 45); K.sandbags(c, 32, 44, 35, 45);
        // guard house (HQ) with quartermaster
        K.Style hs = new K.Style(wall, wall2, wall2, wall2, floor, pane, stair, ridge, wall, n.equals("ostrand") || n.equals("red_mesa") ? 1 : 0, wall2, door, roofSlab);
        K.house(c, hs, 18, 12, 16, 12, 1, K.S, 1);
        c.fill(22, 1, 20, 28, 1, 20, wall2); c.fill(22, 2, 20, 28, 2, 20, b(Blocks.SPRUCE_SLAB));
        c.npc(25, 1, 18, n, "officer");
        K.flagpole(c, 26, 26, 14); K.flag(c, 27, 14, 26, 5, 4, flagA, flagB, true, emblem);
        // barracks hut + supply
        K.house(c, hs, 8, 24, 10, 8, 1, K.E, 2); K.house(c, hs, 34, 24, 10, 8, 1, K.W, 3);
        K.crates(c, 8, 36, 8); K.crates(c, 10, 36, 6); K.barrel(c, 40, 1, 38); K.barrel(c, 41, 1, 38);
        c.set(24, 1, 34, B.CAMPFIRE); c.set(23, 1, 34, b(Blocks.OAK_LOG)); c.set(25, 1, 34, b(Blocks.OAK_LOG));
        // watchtower in the middle-back
        for (int dx : new int[]{0, 3}) for (int dz : new int[]{0, 3}) c.fill(38 + dx, 1, 8 + dz, 38 + dx, 14, 8 + dz, log || true ? B.DARK_LOG : wall2);
        c.fill(37, 14, 7, 42, 14, 12, B.DARK_PLANKS); c.walls(37, 15, 7, 42, 15, 12, B.DARK_FENCE); c.set(39, 15, 9, B.LANTERN);
        c.ladder(38, 1, 14, 7, N); c.npc(40, 15, 10, n, "guard");
        // trucks for mesa, trees else
        if (n.equals("red_mesa")) truck(c, 8, 14, B.CBK, B.CR, true);
        else for (int[] t : new int[][]{{10, 12}, {42, 18}, {12, 44}}) { if (n.equals("ostrand")) spruce(c, t[0], t[1], 8); else if (n.equals("valemont")) palm(c, t[0], t[1], 6); else K.tree(c, t[0], t[1], 10, Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES); }
        soldiers(c, n, "guard", 20, 44, 31, 44, 25, 28, 15, 30);
        c.npc(26, 1, 40, n, "patrol");
    }
}
