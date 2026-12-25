/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.composites;

import net.indcomplex.world.B;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** The Aerolite Composites plant: fenced yard, layup hall, autoclave shed, sales office, radar test dome. Local origin = north-west corner. */
final class CompPlant {
    private CompPlant() {}
    static final int W = 72, D = 60;
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, WE = Direction.WEST;
    static final String CO = "aerolite_composites";
    static final Sites.Site SITE = new Sites.Site("aerolite_plant", "Aerolite Composites plant", W, D, 20, CompPlant::build);

    static void build(Canvas c) {
        c.foundation(0, 0, W - 1, D - 1, B.DIRT, 26);
        c.fill(0, 0, 0, W - 1, 0, D - 1, B.GRASS);
        c.fillPick(1, 0, 1, W - 2, 0, D - 2, B.CLG, B.AND_P, B.CLG, B.SMOOTH, B.CLG);
        c.fill(30, 0, 34, 37, 0, D - 1, B.CBK);
        c.fill(3, 0, 29, 68, 0, 33, B.CBK);
        for (int z = 35; z < D; z += 4) c.fill(33, 0, z, 34, 0, z + 1, B.CY);
        for (int x = 4; x < 68; x += 5) c.fill(x, 0, 31, x + 2, 0, 31, B.CY);
        c.fill(30, 0, 34, 30, 0, D - 1, B.CLG); c.fill(37, 0, 34, 37, 0, D - 1, B.CLG);
        fence(c);
        hall(c);
        shed(c);
        office(c);
        yard(c);
    }

    // ------------------------------------------------------------------ fence + gate
    static void fence(Canvas c) {
        int x1 = 1, z1 = 1, x2 = W - 2, z2 = D - 2;
        for (int x = x1; x <= x2; x++) for (int z : new int[]{z1, z2}) {
            if (z == z2 && x >= 30 && x <= 37) continue;
            c.set(x, 1, z, (x - x1) % 6 == 0 ? B.DEEP_WALL : B.IRON_BARS); c.set(x, 2, z, (x - x1) % 6 == 0 ? B.DEEP_WALL : B.IRON_BARS);
            c.set(x, 3, z, B.IRON_BARS);
        }
        for (int z = z1; z <= z2; z++) for (int x : new int[]{x1, x2}) {
            c.fill(x, 1, z, x, 3, z, (z - z1) % 6 == 0 ? B.DEEP_WALL : B.IRON_BARS);
        }
        for (int[] p : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) { c.fill(p[0], 1, p[1], p[0], 4, p[1], B.DEEP_WALL); c.set(p[0], 5, p[1], B.LANTERN); }
        // gate posts + overhead arch + sign
        for (int x : new int[]{29, 38}) { c.fill(x, 1, z2, x, 6, z2, B.QUARTZ_PIL); c.set(x, 7, z2, B.SEA_LANTERN); }
        c.fill(29, 7, z2, 38, 7, z2, B.CBK);
        c.fill(30, 8, z2, 37, 8, z2, B.CLB);
        c.sign(33, 8, z2 + 1, S, Blocks.OAK_WALL_SIGN, "AEROLITE", "COMPOSITES", "", "");
        // sliding gate leaf, open
        c.fill(26, 1, z2, 28, 3, z2, B.IRON_BARS);
        c.fill(26, 4, z2, 28, 4, z2, B.DEEP_WALL);
        for (int x = 8; x < 68; x += 10) { c.fill(x, 1, 34, x, 5, 34, B.DEEP_WALL); c.set(x, 6, 34, B.LANTERN); }
    }

    // ------------------------------------------------------------------ layup hall
    static void shell(Canvas c, int x1, int z1, int x2, int z2, int h, BlockState wall, BlockState base, BlockState band) {
        c.walls(x1, 1, z1, x2, h, z2, wall);
        c.walls(x1, 1, z1, x2, 2, z2, base);
        c.walls(x1, h - 1, z1, x2, h - 1, z2, band);
        for (int x = x1; x <= x2; x += 6) for (int z : new int[]{z1, z2}) c.fill(x, 1, z, x, h, z, B.QUARTZ_PIL);
        for (int z = z1; z <= z2; z += 6) for (int x : new int[]{x1, x2}) c.fill(x, 1, z, x, h, z, B.QUARTZ_PIL);
        for (int[] p : new int[][]{{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}}) c.fill(p[0], 1, p[1], p[0], h, p[1], B.QUARTZ_PIL);
    }
    static void roof(Canvas c, int x1, int z1, int x2, int z2, int y, int skylightEvery) {
        c.fill(x1, y, z1, x2, y, z2, B.SMOOTH);
        c.walls(x1, y + 1, z1, x2, y + 1, z2, B.CLG);
        for (int x = x1 + 3; x < x2 - 2; x += skylightEvery) c.fill(x, y, z1 + 3, x + 2, y, z2 - 3, B.TINTED);
        for (int x = x1 + 2; x <= x2 - 2; x += 6) for (int z = z1 + 3; z <= z2 - 3; z += 6) c.set(x, y - 1, z, B.SEA_LANTERN);
    }
    static void hall(Canvas c) {
        int x1 = 4, z1 = 4, x2 = 38, z2 = 28, h = 9;
        c.fill(x1, 0, z1, x2, 0, z2, B.SMOOTH);
        for (int x = x1 + 1; x < x2; x += 8) c.fill(x, 0, z1 + 1, x, 0, z2 - 1, B.CY);
        shell(c, x1, z1, x2, z2, h, B.CW, B.CLG, B.CLB);
        // window ribbon
        for (int x = x1 + 1; x < x2; x++) for (int z : new int[]{z1, z2}) if ((x - x1) % 6 != 0) c.fill(x, 4, z, x, 6, z, B.LB_PANE);
        for (int z = z1 + 1; z < z2; z++) for (int x : new int[]{x1, x2}) if ((z - z1) % 6 != 0) c.fill(x, 4, z, x, 6, z, B.LB_PANE);
        // roll-up door (south) with yellow trim
        c.clear(18, 1, z2, 26, 6, z2);
        c.fill(17, 1, z2, 17, 7, z2, B.CY); c.fill(27, 1, z2, 27, 7, z2, B.CY); c.fill(17, 7, z2, 27, 7, z2, B.CY);
        c.fill(18, 7, z2, 26, 7, z2, B.CY);
        roof(c, x1, z1, x2, z2, h + 1, 8);
        c.sign(22, 8, z2 + 1, S, Blocks.OAK_WALL_SIGN, "LAYUP HALL", "Plies - Prepreg", "", "");
        // layup cells (3w x 2d x 2h; front south)
        c.machine(8, 1, 23, S, "layup_cell"); c.machine(14, 1, 23, S, "layup_cell");
        // ply cutting tables + prepreg freezer + material racks
        for (int x = 24; x <= 34; x += 5) {
            c.fill(x, 1, 8, x + 3, 1, 15, B.IRON); c.fill(x, 2, 8, x + 3, 2, 15, B.CBK);
            c.fill(x + 1, 3, 9, x + 2, 3, 14, B.COAL);
        }
        for (int x = 6; x <= 20; x += 2) { c.fill(x, 1, 6, x, 4, 6, B.IRON_BARS); c.set(x, 2, 7, B.BLACK_WOOL); c.set(x, 4, 7, B.BLACK_WOOL); c.set(x, 3, 7, B.GRAY_WOOL); }
        c.fill(6, 1, 5, 20, 1, 5, B.SPRUCE_PLANKS); c.fill(6, 3, 5, 20, 3, 5, B.SPRUCE_PLANKS);
        // freezer unit (prepreg is stored cold)
        c.fill(30, 1, 19, 36, 4, 26, B.CW); c.fill(31, 1, 19, 35, 3, 19, B.LB_PANE); c.fill(31, 1, 19, 31, 3, 19, B.IRON);
        c.set(33, 4, 20, Blocks.SNOW_BLOCK.defaultBlockState());
        c.sign(33, 3, 18, N, Blocks.OAK_WALL_SIGN, "PREPREG", "FREEZER -18C", "", "");
        c.npc(11, 1, 26, CO, "worker", "machinist");
    }

    // ------------------------------------------------------------------ autoclave shed
    static void shed(Canvas c) {
        int x1 = 42, z1 = 4, x2 = 67, z2 = 28, h = 10;
        c.fill(x1, 0, z1, x2, 0, z2, B.AND_P);
        shell(c, x1, z1, x2, z2, h, B.CLG, B.CG, B.CY);
        c.clear(51, 1, z2, 58, 7, z2);
        c.fill(50, 1, z2, 50, 8, z2, B.CY); c.fill(59, 1, z2, 59, 8, z2, B.CY); c.fill(50, 8, z2, 59, 8, z2, B.CY);
        for (int z = z1 + 1; z < z2; z++) for (int x : new int[]{x1, x2}) if ((z - z1) % 6 != 0) c.fill(x, 5, z, x, 6, z, B.GRAY_PANE);
        roof(c, x1, z1, x2, z2, h + 1, 99);
        // rail from the door to the autoclave
        for (int z = 12; z <= z2 + 3; z++) { c.set(54, 0, z, B.DEEP_BR); c.set(54, 1, z, B.RAIL); }
        c.machine(53, 1, 22, S, "autoclave");
        // warning-striped keep-out
        c.shape(51, 0, 23, 57, 0, 27, (x, y, z) -> ((x + z) & 1) == 0 ? B.CY : B.CBK);
        // pipe rack along the east wall, pressure vessels outside the shed
        for (int z = 6; z < z2 - 1; z++) { c.set(66, 6, z, B.IRON_BARS); }
        for (int z = 6; z < z2 - 1; z += 6) c.fill(66, 1, z, 66, 5, z, B.DEEP_WALL);
        c.fill(66, 7, 6, 66, 7, z2 - 2, B.COPPER);
        // vent stack on the roof (steam)
        for (int[] s : new int[][]{{46, 8}, {49, 8}, {46, 14}}) { c.fill(s[0], h + 1, s[1], s[0], h + 5, s[1], B.IRON_BARS); c.set(s[0], h + 6, s[1], B.CAMPFIRE); }
        // control room (glass)
        c.fill(61, 1, 5, 65, 4, 11, B.CW); c.fill(61, 2, 11, 65, 3, 11, B.LB_PANE); c.fill(61, 4, 5, 65, 4, 11, B.CBK);
        c.set(63, 1, 11, B.AIR); c.set(63, 2, 11, B.AIR);
        c.set(63, 2, 7, B.REDSTONE_LAMP); c.fill(62, 2, 6, 64, 2, 6, B.CBK);
        c.sign(54, 7, z2 + 1, S, Blocks.OAK_WALL_SIGN, "AUTOCLAVE", "BAY 1", "", "");
        c.npc(56, 1, 25, CO, "worker", "machinist");
    }

    // ------------------------------------------------------------------ office / sales
    static void office(Canvas c) {
        int x1 = 4, z1 = 36, x2 = 24, z2 = 53, h = 5;
        c.fill(x1, 0, z1, x2, 0, z2, B.CLB);
        c.fill(x1 + 1, 0, z1 + 1, x2 - 1, 0, z2 - 1, B.CBL);
        shell(c, x1, z1, x2, z2, h, B.CW, B.CLG, B.CBK);
        c.fill(x1, 6, z1, x2, 6, z2, B.SMOOTH); c.walls(x1, 7, z1, x2, 7, z2, B.CLG);
        for (int x = x1 + 2; x < x2 - 1; x++) if ((x - x1) % 6 != 0) { c.fill(x, 3, z2, x, 4, z2, B.LB_PANE); c.fill(x, 3, z1, x, 4, z1, B.LB_PANE); }
        c.clear(14, 1, z2, 14, 2, z2);   // entrance
        c.door(14, 1, z2, Blocks.IRON_DOOR, S);
        // reception counter, back office desks
        c.fill(7, 1, 47, 19, 1, 47, B.DARK_PLANKS); c.fill(7, 2, 47, 19, 2, 47, B.SMOOTH); c.set(10, 3, 47, B.LECTERN); c.set(16, 3, 47, B.CAKE);
        c.fill(5, 1, 38, 11, 1, 38, B.DARK_PLANKS); c.set(5, 2, 38, B.CRAFTING); c.set(9, 2, 38, B.LECTERN);
        c.fill(17, 1, 38, 23, 1, 38, B.DARK_PLANKS); c.set(21, 2, 38, B.LECTERN);
        for (int x = 6; x <= 22; x += 4) for (int z : new int[]{40, 44}) c.set(x, 5, z, B.SEA_LANTERN);
        // display stands: sample parts behind glass
        for (int x : new int[]{6, 22}) { c.fill(x, 1, 50, x, 1, 51, B.CBK); c.fill(x, 2, 50, x, 2, 51, B.TINTED); c.set(x, 3, 50, B.COAL); }
        c.sign(14, 5, z2 + 1, S, Blocks.OAK_WALL_SIGN, "AEROLITE COMPOSITES", "SALES OFFICE", "carbon - resin - RAM", "in person only");
        c.sign(9, 5, z2 + 1, S, Blocks.BIRCH_WALL_SIGN, "Daily stock", "is limited.", "", "");
        c.npc(12, 1, 45, CO, "clerk");
        c.npc(24, 1, 57, CO, "guard", "soldier");
    }

    // ------------------------------------------------------------------ yard
    static void yard(Canvas c) {
        // pallets of cured parts + spool racks
        for (int x = 41; x <= 53; x += 4) for (int z = 38; z <= 42; z += 4) {
            c.fill(x, 1, z, x + 2, 1, z + 2, B.OAK_PLANKS);
            c.fill(x, 2, z, x + 2, 3, z + 2, B.BLACK_WOOL);
            c.fill(x, 4, z, x + 2, 4, z + 2, B.SPRUCE_PLANKS);
        }
        for (int x = 41; x <= 53; x += 3) { Rack(c, x, 47); }
        // resin tanks (horizontal cylinders lying on cradles) and a drum bund
        for (int z : new int[]{37, 44}) {
            c.fill(60, 1, z - 1, 60, 1, z + 4, B.CBK);
            for (int dz = 0; dz < 4; dz++) { c.fill(61, 1, z + dz, 66, 1, z + dz, B.CBK); c.fill(61, 2, z + dz, 66, 3, z + dz, B.CW); }
            c.fill(62, 4, z + 1, 65, 4, z + 2, B.CW); c.fill(61, 3, z + 1, 66, 3, z + 2, B.CW);
            c.set(63, 5, z + 1, B.IRON_BARS);
        }
        c.walls(56, 1, 51, 66, 1, 56, B.CLG);
        for (int x = 57; x <= 65; x += 2) for (int z = 52; z <= 55; z += 2) c.set(x, 1, z, Blocks.BARREL.defaultBlockState());
        c.sign(61, 2, 36, N, Blocks.OAK_WALL_SIGN, "EPOXY RESIN", "FLAMMABLE", "", "");
        // RAM test range: radar dome
        c.fill(46, 0, 51, 54, 0, 56, B.CGN);
        c.dome(50, 1, 53, 4.4, B.CW);
        c.fill(49, 1, 51, 51, 3, 51, B.AIR);
        c.sign(50, 2, 50, N, Blocks.OAK_WALL_SIGN, "RAM TEST", "RANGE", "", "");
        // loading dock crates
        for (int i = 0; i < 6; i++) c.set(8 + i * 2, 1, 31, B.SPRUCE_PLANKS);
        c.npc(34, 1, 40, CO, "guard", "soldier");
    }
    static void Rack(Canvas c, int x, int z) {
        c.fill(x, 1, z, x, 4, z, B.IRON_BARS); c.fill(x + 2, 1, z, x + 2, 4, z, B.IRON_BARS);
        for (int y : new int[]{2, 4}) { c.fill(x, y, z, x + 2, y, z, B.OAK_PLANKS); c.set(x + 1, y + 1, z, B.CBK); }
    }
}
