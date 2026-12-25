/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

final class Hamlet6 {
    private static final Direction S = Direction.SOUTH, N = Direction.NORTH;
    private Hamlet6() {}

    static void build(ServerLevel lv, BlockPos p, Rotation rot, String nation, String name) {
        String nat = nation == null || nation.isEmpty() || Nation.get(nation) == null ? "ostrand" : nation;
        Sites6.buildSite(lv, p, rot, nat, name, 56, "village", 36, c -> body(c, nat, name));
    }

    /** Three really different plans (chosen by the site id): 0 = one long main street, 1 = crossroads with a well, 2 = village green with a pond. The gate always faces the site's south. */
    static void body(Canvas c, String nation, String name) {
        Sites6.lanterns = true; Canvas.electric = false;
        try { body0(c, nation, name); } finally { Sites6.lanterns = false; Canvas.electric = true; }
    }
    private static void body0(Canvas c, String nation, String name) {
        int plan = (int) Math.floorMod(c.seed ^ (c.seed >>> 17), 3L);
        if (plan == 0) { Canvas s = c.sub(0, 0, 56, 56, Rotation.COUNTERCLOCKWISE_90); street(s, nation, name); s.finish(); s.merge(); }
        else if (plan == 1) cross(c, nation, name);
        else green(c, nation, name);
    }
    private static void arch(Canvas c, int cx, String name) {
        for (int x : new int[]{cx - 3, cx + 2}) c.fill(x, 1, 54, x, 6, 54, B.DARK_LOG);
        c.fill(cx - 3, 6, 54, cx + 2, 7, 54, B.DARK_PLANKS);
        Sites6.labelAt(c, cx - 0.5, 55.5, 6.2, S, name.toUpperCase(), Sites6.GOLD, Math.min(2.2f, 40f / Math.max(8, name.length())));
        Sites6.labelAt(c, cx - 0.5, 53.5, 6.2, N, name.toUpperCase(), Sites6.GOLD, Math.min(2.2f, 40f / Math.max(8, name.length())));
        c.set(cx - 2, 5, 54, B.LANTERN.setValue(LanternBlock.HANGING, true)); c.set(cx + 1, 5, 54, B.LANTERN.setValue(LanternBlock.HANGING, true));
        c.npc(cx - 4, 1, 52, nation0(c), "guard");
    }
    private static String nation0(Canvas c) { return K.curNation == null ? "ostrand" : K.curNation; }
    private static void cross(Canvas c, String nation, String name) {
        K.ground(c, 0, 0, 55, 55, Towns.ground(nation));
        BlockState pa = B.PATH;
        K.road(c, 26, 0, 29, 55, pa); K.road(c, 0, 26, 55, 29, pa);
        c.cyl(27, 27, 4, 0, 0, B.COBBLE); K.well(c, 27, 27, B.COBBLE);
        Sites6.house(c, nation, 3, 12, 9, 9, 1, 21); Sites6.house(c, nation, 14, 8, 9, 10, 2, 22);
        Sites6.store(c, nation, 32, 12, 14, 10, shop(nation), "general", 23);
        Sites6.houseN(c, nation, 3, 33, 9, 9, 1, 24); Sites6.houseN(c, nation, 14, 33, 9, 10, 1, 25);
        Sites6.houseN(c, nation, 33, 33, 10, 9, 2, 26); Sites6.houseN(c, nation, 45, 34, 9, 9, 1, 27);
        Sites6.verge(c, 1, 22, 24, 24); Sites6.verge(c, 31, 23, 54, 24); Sites6.verge(c, 1, 31, 24, 32); Sites6.verge(c, 31, 31, 54, 32);
        for (int[] l : new int[][]{{25, 10}, {30, 10}, {25, 40}, {30, 40}, {25, 50}, {30, 50}, {8, 25}, {46, 25}, {8, 30}, {46, 30}}) Sites6.lamp(c, l[0], l[1]);
        for (int[] t : new int[][]{{6, 3}, {48, 4}, {50, 46}, {6, 46}, {20, 48}, {36, 48}}) Sites6.tree(c, nation, t[0], t[1]);
        arch(c, 28, name);
        c.npc(24, 1, 27, nation, "guard");
    }
    private static void green(Canvas c, String nation, String name) {
        K.ground(c, 0, 0, 55, 55, Towns.ground(nation));
        BlockState pa = B.PATH, grass = Cities.b(Blocks.GRASS_BLOCK);
        K.road(c, 26, 38, 29, 55, pa);
        c.cyl(28, 22, 15, 0, 0, pa); c.cyl(28, 22, 12, 0, 0, grass); c.cyl(28, 22, 4.5, 0, 0, B.WATER);
        for (double a = 0; a < 6.28; a += 0.9) { int x = (int) Math.round(28 + 9 * Math.cos(a)), z = (int) Math.round(22 + 9 * Math.sin(a)); if (a > 0.1 && a < 6.2) Sites6.bench(c, x, z, Direction.NORTH); }
        Sites6.tree(c, nation, 20, 14); Sites6.tree(c, nation, 36, 14); Sites6.tree(c, nation, 22, 30); Sites6.tree(c, nation, 34, 30);
        Sites6.house(c, nation, 3, 3, 9, 9, 1, 31); Sites6.house(c, nation, 14, 1, 9, 9, 2, 32);
        Sites6.store(c, nation, 25, 1, 14, 9, shop(nation), "general", 33);
        Sites6.house(c, nation, 41, 2, 11, 9, 1, 34);
        Sites6.houseN(c, nation, 4, 42, 9, 9, 1, 35); Sites6.houseN(c, nation, 15, 42, 9, 9, 2, 36);
        Sites6.houseN(c, nation, 33, 42, 9, 9, 1, 37); Sites6.houseN(c, nation, 44, 42, 9, 9, 1, 38);
        c.fill(3, 0, 20, 8, 0, 36, pa); c.fill(47, 0, 20, 52, 0, 36, pa);
        for (int[] l : new int[][]{{24, 40}, {31, 40}, {25, 50}, {30, 50}, {12, 24}, {44, 24}}) Sites6.lamp(c, l[0], l[1]);
        arch(c, 28, name);
        c.npc(24, 1, 52, nation, "guard");
    }

    private static void street(Canvas c, String nation, String name) {
        Policy pol = Policy.of(nation);
        K.ground(c, 0, 0, 55, 55, Towns.ground(nation));
        BlockState pa = B.PATH, gr = B.GRAVEL;
        K.road(c, 0, 26, 55, 29, pa, pa, gr);
        K.road(c, 38, 30, 41, 46, pa, pa, gr);
        c.fill(0, 0, 25, 55, 0, 25, B.AND_P); c.fill(0, 0, 30, 37, 0, 30, B.AND_P);
        // north row, doors to the street
        Sites6.house(c, nation, 2, 14, 9, 9, 1, 1);
        Sites6.store(c, nation, 13, 13, 13, 10, shop(nation), "general", 2);
        Sites6.house(c, nation, 29, 14, 9, 9, 2, 3);
        Sites6.house(c, nation, 41, 14, 11, 9, 1, 4);
        // south row, doors to the street (north side)
        Sites6.houseN(c, nation, 3, 34, 9, 9, 1, 5);
        Sites6.houseN(c, nation, 15, 34, 10, 9, 1, 6);
        Sites6.houseN(c, nation, 44, 34, 9, 9, 2, 7);
        K.well(c, 31, 32, B.COBBLE);
        // fields
        BlockState farm = Cities.b(Blocks.FARMLAND).setValue(FarmBlock.MOISTURE, 7), wheat = Cities.b(Blocks.WHEAT).setValue(CropBlock.AGE, 7);
        for (int z : new int[]{46, 47, 48, 50, 51, 52}) { c.fill(3, 0, z, 51, 0, z, farm); c.fill(3, 1, z, 51, 1, z, wheat); }
        c.fill(3, 0, 49, 51, 0, 49, B.WATER);
        c.fill(2, 1, 45, 52, 1, 45, B.OAK_FENCE); c.fill(2, 1, 53, 52, 1, 53, B.OAK_FENCE);
        c.fill(2, 1, 46, 2, 1, 52, B.OAK_FENCE); c.fill(52, 1, 46, 52, 1, 52, B.OAK_FENCE);
        c.clear(26, 1, 45, 29, 1, 45);
        c.fill(27, 1, 49, 27, 2, 49, B.OAK_FENCE); c.set(27, 3, 49, B.HAY); c.set(27, 4, 49, Cities.b(Blocks.CARVED_PUMPKIN));
        Sites6.verge(c, 1, 31, 37, 33); Sites6.verge(c, 1, 5, 54, 12); Sites6.verge(c, 1, 23, 54, 24); Sites6.verge(c, 30, 36, 43, 44); Sites6.verge(c, 1, 36, 2, 44);
        // lamps, benches, planters, trees
        for (int x : new int[]{6, 20, 34, 48}) Sites6.lamp(c, x, 24);
        for (int x : new int[]{12, 26, 46}) Sites6.lamp(c, x, 31);
        Sites6.bench(c, 18, 30, Direction.NORTH); Sites6.bench(c, 36, 24, Direction.SOUTH);
        for (int[] t : new int[][]{{6, 6}, {20, 6}, {46, 6}, {52, 38}, {1, 38}, {30, 40}}) Sites6.tree(c, nation, t[0], t[1]);
        // entrance arch on the west end with the lit name
        for (int z : new int[]{25, 30}) { c.fill(1, 1, z, 1, 6, z, B.DARK_LOG); }
        c.fill(1, 6, 25, 1, 7, 30, B.DARK_PLANKS);
        Sites6.labelAt(c, 0.5, 28.0, 6.2, Direction.WEST, name.toUpperCase(), Sites6.GOLD, 2.2f);
        Sites6.labelAt(c, 1.5, 28.0, 6.2, Direction.EAST, name.toUpperCase(), Sites6.GOLD, 2.2f);
        c.set(1, 5, 26, B.LANTERN.setValue(LanternBlock.HANGING, true)); c.set(1, 5, 29, B.LANTERN.setValue(LanternBlock.HANGING, true));
        // people
        c.npc(8, 1, 27, nation, "guard"); c.npc(48, 1, 27, nation, "guard");
        if (pol.police() >= 70) { K.sandbags(c, 4, 24, 5, 24); K.sandbags(c, 4, 31, 5, 31); c.npc(5, 1, 27, nation, "guard"); }
    }
    static String shop(String nation) { return switch (nation) { case "red_mesa" -> "Trading Post"; case "verdant" -> "Village Store"; default -> "General Store"; }; }
}
