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

import static net.indcomplex.factions.K.*;

/** Coastal capitals (local +z = seaward). Land z 0..96, quay at z 96, harbor basin z 97..143. */
final class Coastal {
    private Coastal() {}
    static BlockState b(Block x) { return x.defaultBlockState(); }

    record Pal(BlockState g1, BlockState g2, BlockState wall, BlockState wall2, BlockState trim, BlockState wood, BlockState wood2, BlockState quay,
               BlockState flagA, BlockState flagB, int emblem, Block roofStair, BlockState ridge, Block door, BlockState pane, BlockState floor) {}

    static Pal pal(String n) {
        return switch (n) {
            case "ironhaven" -> new Pal(b(Blocks.STONE), B.ANDESITE, B.STONE_BR, B.DEEP_BR, B.DEEP_T, B.DARK_PLANKS, B.DARK_LOG, B.AND_P, B.CCY, B.CW, 4,
                    Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, Blocks.IRON_DOOR, B.GRAY_PANE, B.DEEP_P);
            case "brinehold" -> new Pal(B.SAND, b(Blocks.GRASS_BLOCK), B.SPRUCE_PLANKS, b(Blocks.JUNGLE_PLANKS), B.DARK_LOG, b(Blocks.JUNGLE_PLANKS), b(Blocks.JUNGLE_LOG), B.OAK_PLANKS,
                    B.CBK, B.CR, 5, Blocks.SPRUCE_STAIRS, b(Blocks.SPRUCE_PLANKS), Blocks.JUNGLE_DOOR, B.GLASS_PANE, B.SPRUCE_PLANKS);
            default -> new Pal(b(Blocks.MUD), b(Blocks.MUDDY_MANGROVE_ROOTS), b(Blocks.MANGROVE_PLANKS), b(Blocks.MUD_BRICKS), b(Blocks.MANGROVE_LOG), b(Blocks.MANGROVE_PLANKS), b(Blocks.MANGROVE_LOG), b(Blocks.MANGROVE_PLANKS),
                    B.CLM, B.CY, 1, Blocks.MANGROVE_STAIRS, b(Blocks.MANGROVE_PLANKS), Blocks.MANGROVE_DOOR, B.GLASS_PANE, b(Blocks.MANGROVE_PLANKS));
        };
    }

    static void build(Canvas c, String n) {
        Pal p = pal(n);
        boolean iron = n.equals("ironhaven"), brine = n.equals("brinehold");
        K.ground(c, 0, 0, 143, 96, p.g1, p.g1, p.g2, p.g1);
        // sea basin
        c.clear(0, 0, 97, 143, 45, 143);
        c.fill(0, -7, 97, 143, -7, 143, B.SAND);
        c.fill(0, -6, 97, 143, -1, 143, B.WATER);
        c.fill(0, -7, 96, 143, 0, 96, p.quay);
        c.fill(0, 0, 94, 143, 0, 96, p.quay);
        for (int x = 0; x <= 143; x += 6) { c.fill(x, 1, 96, x, 2, 96, p.trim); c.set(x, 3, 96, B.LANTERN); }
        // streets
        K.road(c, 66, 6, 78, 96, p.quay, B.AND_P, p.quay);
        K.road(c, 6, 50, 137, 54, p.quay, B.AND_P);
        K.road(c, 6, 84, 137, 90, p.quay, B.AND_P);
        if (iron) wall(c, p);
        else { for (int x = 6; x < 138; x += 3) { c.fill(x, 1, 4, x, 4, 4, p.wood2); c.set(x + 1, 3, 4, B.DARK_FENCE); } c.clear(63, 1, 4, 81, 4, 4); }
        // gate / entrance flags
        sign(c, 72, 4, 8, S, nm(n), "HARBOR CITY");
        for (int x : new int[]{62, 82}) { K.flagpole(c, x, 8, 20); K.flag(c, x + 1, 20, 8, 7, 5, p.flagA, p.flagB, true, p.emblem); }
        // HQ (admiralty / governor hall)
        K.Style hq = new K.Style(p.wall, p.wall2, p.trim, p.trim, p.floor, p.pane, p.roofStair, p.ridge, p.wall, 0, p.trim, p.door, p.wall2);
        K.house(c, hq, 54, 18, 36, 24, 3, S, 1);
        c.clear(70, 1, 19, 74, 2, 19);
        for (int x : new int[]{56, 64, 80, 88}) c.fill(x, 13, 17, x, 13, 17, p.trim);
        for (int x = 56; x <= 88; x += 8) { c.fill(x, 1, 43, x, 8, 43, p.trim); }
        c.fill(54, 9, 43, 90, 9, 46, p.trim);
        K.flagpole(c, 72, 30, 22); K.flag(c, 73, 22, 30, 9, 6, p.flagA, p.flagB, true, p.emblem);
        c.npc(72, 1, 30, n, "officer");
        soldiers(c, n, "guard", 69, 47, 75, 47, 69, 12, 75, 12);
        // barracks + marines
        for (int i = 0; i < 2; i++) Cities.hall(c, 10, 14 + i * 12, 30, 9, 5, p.wall, p.wall2, p.trim, p.pane, p.floor, p.wall2, p.roofStair, p.ridge, !iron, p.door, true);
        for (int i = 0; i < 6; i++) c.npc(14 + i * 4, 1, 24, n, "marine");
        for (int i = 0; i < 4; i++) c.npc(100 + i * 4, 1, 60, n, "marine");
        // houses
        K.Style hs = new K.Style(p.wall, p.wood, p.wall2, p.wood2, p.floor, p.pane, p.roofStair, p.ridge, p.wall, 1 - (brine ? 0 : 0), p.trim, p.door, p.wood);
        if (iron) hs = new K.Style(p.wall, p.wall2, p.wall2, p.trim, p.floor, p.pane, p.roofStair, p.ridge, p.wall, 0, p.trim, p.door, p.wall2);
        else hs = new K.Style(p.wood, p.wood2, p.wall2, p.wood2, p.floor, p.pane, p.roofStair, p.ridge, p.wood, 0, p.trim, p.door, p.wood);
        int[][] lots = {{100, 12, 10, 9}, {114, 12, 10, 9}, {100, 26, 11, 9}, {114, 26, 10, 10}, {12, 60, 10, 9}, {26, 60, 11, 9}, {40, 60, 10, 9}, {100, 60, 10, 9}, {114, 60, 10, 9}, {12, 74, 10, 8}, {26, 74, 10, 8}, {40, 74, 11, 8}};
        for (int i = 0; i < lots.length; i++) {
            int[] l = lots[i];
            K.house(c, hs, l[0], l[1], l[2], l[3], 1 + (i % 3 == 0 ? 1 : 0), K.doorToward(l[0], l[1], l[2], l[3], 72, 52), i);
        }
        // market along cross street
        int si = 0;
        for (int x = 14; x <= 126; x += 9) { if (Math.abs(x - 72) < 8) continue; K.stall(c, x, 46, 6, 4, p.flagA, p.flagB, p.wall2, si++, S); c.npc(x + 2, 1, 48, n, "merchant"); }
        K.fountain(c, 72, 70, 5, p.wall2, B.WATER, p.trim);
        // harbor: piers, ships, cranes
        for (int px : new int[]{16, 40, 100, 124}) {
            c.fill(px, 0, 97, px + 4, 0, 128, p.wood);
            for (int z = 98; z <= 126; z += 7) for (int dx : new int[]{0, 4}) { c.fill(px + dx, -6, z, px + dx, -1, z, p.wood2); c.fill(px + dx, 1, z, px + dx, 2, z, B.DARK_FENCE); c.set(px + dx, 3, z, B.LANTERN); }
            K.barrel(c, px + 2, 1, 110); K.crates(c, px + 1, 118, 4);
        }
        Cities.ship(c, 20, 100, 24); Cities.ship(c, 44, 104, 26); Cities.ship(c, 82, 100, 20); Cities.ship(c, 106, 108, 22);
        Cities.crane(c, 66, 94); Cities.crane(c, 8, 94);
        // lighthouse on the east mole
        lighthouse(c, 136, 94, p, iron ? 46 : 34);
        // forts with shore batteries
        fort(c, 4, 94, p, n); fort(c, 138, 120, p, n);
        if (!brine) fort(c, 70, 138, p, n);
        if (iron) { dryDock(c, p); c.npc(112, 1, 82, n, "guard"); }
        else if (brine) seaFort(c, p, n);
        stilts(c, p, n, iron);
        for (int[] t : new int[][]{{8, 40}, {30, 90}, {60, 92}, {90, 92}, {130, 50}}) {
            if (n.equals("saltmarsh")) { K.tree(c, t[0], t[1], 8, Blocks.MANGROVE_LOG, Blocks.MANGROVE_LEAVES); }
            else if (brine) K.palm(c, t[0], t[1], 7);
            else Cities.spruce(c, t[0], t[1], 9);
        }
        soldiers(c, n, "patrol", 72, 56);
    }

    static String nm(String n) { Nation x = Nation.get(n); return x == null ? n : x.name().toUpperCase(); }
    static void soldiers(Canvas c, String n, String role, int... xz) { for (int i = 0; i + 1 < xz.length; i += 2) c.npc(xz[i], 1, xz[i + 1], n, role); }
    static void sign(Canvas c, int x, int y, int z, Direction f, String... t) { c.sign(x, y, z, f, Blocks.OAK_WALL_SIGN, t); }

    static void wall(Canvas c, Pal p) {
        K.rampart(c, 6, 6, 137, 8, 9, p.wall, p.trim, p.trim);
        K.rampart(c, 6, 9, 8, 93, 9, p.wall, p.trim, p.trim); K.rampart(c, 135, 9, 137, 93, 9, p.wall, p.trim, p.trim);
        c.clear(64, 1, 6, 80, 9, 8);
        c.fill(62, 1, 5, 63, 14, 9, p.trim); c.fill(81, 1, 5, 82, 14, 9, p.trim); c.fill(62, 12, 5, 82, 14, 9, p.trim);
        for (int x = 66; x <= 78; x += 2) c.fill(x, 8, 7, x, 11, 7, B.IRON_BARS);
        for (int[] t : new int[][]{{8, 8}, {135, 8}, {8, 90}, {135, 90}, {72, 6}}) K.roundTower(c, t[0], t[1], 4.5, 16, p.wall, p.trim, B.DEEP_T, 6, true);
    }

    static void lighthouse(Canvas c, int cx, int cz, Pal p, int h) {
        c.cyl(cx, cz, 5, -7, 2, p.wall2);
        c.tubeFn(cx, cz, 3.6, 3, h, (x, y, z) -> ((y / 7) % 2 == 0) ? p.wall : B.CW);
        c.tube(cx, cz, 4.8, h, h, p.trim); c.hollowCyl(cx, cz, 2.8, h + 1, h + 4, B.GLASS, B.AIR);
        c.set(cx, h + 2, cz, B.SEA_LANTERN); c.cyl(cx, cz, 3.8, h + 5, h + 5, p.trim); K.cone(c, cx, cz, 3.8, h + 6, 4, p.trim);
        c.set(cx, h + 11, cz, B.LIGHTNING_ROD);
    }

    static void battery(Canvas c, int x, int y, int z, Direction f) {
        c.set(x, y, z, Factions.BATTERY.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f));
    }
    static void fort(Canvas c, int cx, int cz, Pal p, String n) {
        c.cyl(cx, cz, 9, -7, 1, p.wall2);
        c.hollowCyl(cx, cz, 8, 2, 8, p.wall, B.AIR); c.cyl(cx, cz, 8, 0, 0, p.floor); c.cyl(cx, cz, 8, 9, 9, p.trim);
        for (int a = 0; a < 360; a += 24) { int x = cx + (int) Math.round(Math.cos(Math.toRadians(a)) * 8), z = cz + (int) Math.round(Math.sin(Math.toRadians(a)) * 8); c.set(x, 10, z, p.trim); }
        battery(c, cx, 10, cz, S);
        battery(c, cx + (cx < 72 ? 4 : -4), 10, cz, S); battery(c, cx, 10, cz - 5, S);
        c.fill(cx + 5, 1, cz, cx + 5, 4, cz, p.trim);
        K.flagpole(c, cx - 3, cz - 3, 16); K.flag(c, cx - 2, 16, cz - 3, 5, 4, p.flagA, p.flagB, true, p.emblem);
        c.npc(cx + 3, 10, cz + 3, n, "marine"); c.npc(cx - 3, 10, cz + 3, n, "marine");
        c.ladder(cx + 6, 1, 9, cz - 2, W);
        c.clear(cx - 1, 1, cz - 8, cx + 1, 3, cz - 8); c.door(cx, 1, cz - 8, p.door, N);
    }

    static void dryDock(Canvas c, Pal p) {
        // slip cut into the land with a ship-shaped hull under construction
        c.fill(96, -7, 66, 134, 0, 94, p.quay);
        c.clear(98, -6, 68, 132, 10, 92);
        c.fill(98, -6, 68, 132, -1, 92, B.WATER);
        c.fill(98, -7, 68, 132, -7, 92, B.AND_P);
        c.fill(97, 0, 68, 97, 6, 92, p.trim); c.fill(133, 0, 68, 133, 6, 92, p.trim);
        for (int z = 68; z <= 92; z += 6) { c.fill(97, 7, z, 133, 7, z, B.IRON); c.fill(98, 8, z, 98, 14, z, B.IRON); c.fill(132, 8, z, 132, 14, z, B.IRON); }
        c.fill(98, 15, 68, 132, 15, 68, B.IRON); c.fill(98, 15, 92, 132, 15, 92, B.IRON);
        Cities.ship(c, 102, 74, 28);
        c.fill(99, 1, 80, 131, 1, 80, B.IRON_BARS);
        c.clear(98, -6, 93, 132, 3, 95);
        c.fill(98, -6, 93, 132, -1, 95, B.WATER);
        c.fill(98, -6, 93, 132, -1, 94, B.WATER);
    }

    static void seaFort(Canvas c, Pal p, String n) {
        c.cyl(112, 124, 14, -7, 0, b(Blocks.COBBLESTONE)); c.cyl(112, 124, 12, 1, 2, b(Blocks.MOSSY_COBBLESTONE)); c.cyl(112, 124, 9, 3, 4, b(Blocks.STONE_BRICKS));
        c.hollowCyl(112, 124, 8, 5, 12, b(Blocks.STONE_BRICKS), B.AIR); c.cyl(112, 124, 8, 5, 5, B.DARK_PLANKS); c.cyl(112, 124, 8, 13, 13, b(Blocks.STONE_BRICK_SLAB));
        for (int a = 0; a < 360; a += 30) { int x = 112 + (int) Math.round(Math.cos(Math.toRadians(a)) * 8), z = 124 + (int) Math.round(Math.sin(Math.toRadians(a)) * 8); c.set(x, 14, z, b(Blocks.STONE_BRICKS)); }
        battery(c, 112, 14, 124, S); battery(c, 116, 14, 128, E); battery(c, 108, 14, 128, S);
        K.flagpole(c, 112, 119, 20); K.flag(c, 113, 20, 119, 6, 4, p.flagA, p.flagB, true, p.emblem);
        c.npc(112, 6, 124, n, "marine"); c.npc(110, 14, 122, n, "marine");
        // pier link
        c.fill(100, 0, 97, 102, 0, 122, p.wood);
    }

    static void stilts(Canvas c, Pal p, String n, boolean iron) {
        if (iron) return;
        K.Style ss = new K.Style(p.wood, p.wood2, p.wall2, p.wood2, p.floor, p.pane, p.roofStair, p.ridge, p.wood, 0, p.trim, p.door, p.wood);
        int[][] st = {{60, 100, 10, 8}, {74, 100, 10, 8}, {60, 116, 10, 8}, {74, 116, 12, 8}, {10, 112, 10, 8}, {10, 126, 10, 8}, {120, 100, 10, 8}, {120, 116, 10, 8}};
        for (int[] s : st) {
            c.fill(s[0] - 1, 0, s[1] - 1, s[0] + s[2], 0, s[1] + s[3], p.wood);
            for (int dx : new int[]{-1, s[2]}) for (int dz : new int[]{-1, s[3]}) c.fill(s[0] + dx, -7, s[1] + dz, s[0] + dx, -1, s[1] + dz, p.wood2);
            for (int dx : new int[]{s[2] / 2}) for (int dz : new int[]{s[3] / 2}) c.fill(s[0] + dx, -7, s[1] + dz, s[0] + dx, -1, s[1] + dz, p.wood2);
            K.house(c, ss, s[0], s[1], s[2], s[3], 1, K.N, s[0]);
        }
        // boardwalk
        c.fill(66, 0, 97, 70, 0, 124, p.wood); c.fill(84, 0, 104, 120, 0, 106, p.wood); c.fill(12, 0, 100, 60, 0, 103, p.wood);
        for (int z = 98; z <= 124; z += 6) { c.fill(66, 1, z, 66, 1, z, B.DARK_FENCE); c.set(66, 2, z, B.LANTERN); }
        Cities.ship(c, 90, 118, 16); Cities.ship(c, 26, 120, 14);
    }
}
