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

final class Colony6 {
    private Colony6() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    static void build(ServerLevel lv, BlockPos p, Rotation rot, String nation, String name) {
        String nat = nation == null || nation.isEmpty() || Nation.get(nation) == null ? "ostrand" : nation;
        Sites6.buildSite(lv, p, rot, nat, name, 128, "town", 72, c -> body(c, nat, name));
    }

    static void body(Canvas c, String nation, String name) {
        Policy pol = Policy.of(nation);
        K.Style st = Sites6.style(nation);
        int plan = (int) Math.floorMod(c.seed ^ (c.seed >>> 17), 3L);   // 0 barracks west / works east, 1 swapped with a long market, 2 garden square instead of stalls
        BlockState pa = B.PATH, gr = B.GRAVEL;
        K.ground(c, 0, 0, 127, 127, Towns.ground(nation));
        // wall, gate, towers
        BlockState wall = st.wall(), top = st.base(), trim = st.wall2();
        K.rampart(c, 4, 4, 123, 6, 6, wall, top, top);
        K.rampart(c, 4, 121, 123, 123, 6, wall, top, top);
        K.rampart(c, 4, 7, 6, 120, 6, wall, top, top);
        K.rampart(c, 121, 7, 123, 120, 6, wall, top, top);
        c.clear(60, 1, 121, 67, 5, 123);
        c.fill(60, 6, 121, 67, 6, 123, B.DARK_PLANKS);
        // approach road from the gate outwards, so the country road always meets an open gate (all four turns of the site)
        c.fill(62, 0, 124, 65, 0, 141, B.CG); c.fill(60, 0, 124, 61, 0, 141, B.CLG); c.fill(66, 0, 124, 67, 0, 141, B.CLG); c.fill(62, 0, 121, 65, 0, 123, B.CG);
        for (int[] t : new int[][]{{1, 1}, {120, 1}, {1, 118}, {120, 118}, {52, 117}, {69, 117}}) K.squareTower(c, t[0], t[1], 7, 11, wall, top, true);
        // wall dressing (pass 2): buttresses, arrow slits with bars, banners, lamps outside, so the wall is never one blank face
        for (int x = 14; x <= 112; x += 12) {
            if (x > 52 && x < 74) continue;
            for (int[] b : new int[][]{{x, 2}, {x, 124}}) { c.fill(b[0], 1, b[1], b[0] + 1, 7, b[1] + 1, wall); c.fill(b[0], 7, b[1], b[0] + 1, 7, b[1] + 1, top); c.set(b[0], 8, b[1], B.LANTERN); }
            for (int z = 14; z <= 112; z += 12) { if (z > 52 && z < 74) continue; c.fill(2, 1, z, 3, 7, z + 1, wall); c.fill(2, 7, z, 3, 7, z + 1, top); c.fill(124, 1, z, 125, 7, z + 1, wall); c.fill(124, 7, z, 125, 7, z + 1, top); }
            for (int xx : new int[]{x + 6}) { if (xx > 56 && xx < 71) continue;
                c.fill(xx, 3, 4, xx, 4, 6, B.AIR); c.fill(xx, 3, 4, xx, 4, 4, B.IRON_BARS); c.fill(xx, 3, 123, xx, 4, 123, B.IRON_BARS); c.fill(xx, 3, 121, xx, 4, 122, B.AIR);
                K.flag(c, xx - 1, 6, 3, 3, 4, wall, top, true, 1); K.flag(c, xx - 1, 6, 124, 3, 4, wall, top, true, 1);
                Sites6.lamp(c, xx + 2, 1); Sites6.lamp(c, xx + 2, 126); }
        }
        Sites6.labelAt(c, 63.5, 123.0, 6.0, S, name.toUpperCase(), Sites6.GOLD, 4.4f);
        Sites6.labelAt(c, 63.5, 121.0, 6.0, N, name.toUpperCase(), Sites6.GOLD, 4.4f);
        // streets: avenue (north-south), cross street, upper street, lower street, plaza
        K.road(c, 60, 7, 67, 120, pa, pa, gr);
        K.road(c, 7, 60, 120, 67, pa, pa, gr);
        K.road(c, 7, 34, 120, 37, pa, pa, gr);
        K.road(c, 7, 98, 120, 101, pa, pa, gr);
        c.cyl(63, 63, 15, 0, 0, B.STONE_BR);
        c.cyl(63, 63, 13, 0, 0, B.AND_P);
        K.fountain(c, 63, 63, 5, B.STONE_BR, B.WATER, B.QUARTZ_PIL);
        for (int[] f : new int[][]{{50, 52}, {76, 52}, {50, 74}, {76, 74}}) { K.flagpole(c, f[0], f[1], 8); K.flag(c, f[0] + 1, 8, f[1], 4, 3, Cities.b(Blocks.RED_WOOL), B.CW, true, 1); }
        // north: barracks, hall, machine works
        int bx = plan == 1 ? 90 : 12, wx = plan == 1 ? 12 : 88;
        K.house(c, st, bx, 18, 26, 12, 1, S, 1);
        c.fill(bx + 2, 1, 21, bx + 23, 1, 21, B.DARK_PLANKS);
        Sites6.labelAt(c, bx + 13.0, 29.0, 4.6, S, "BARRACKS", Sites6.GOLD, 2.0f);
        for (int i = 0; i < 4; i++) c.npc(bx + 4 + i * 5, 1, 26, nation, "trooper");
        K.house(c, st, 50, 12, 28, 17, 2, S, 2);
        Sites6.labelAt(c, 64.0, 29.0, 7.6, S, "TOWN HALL", Sites6.GOLD, 2.4f);
        c.npc(64, 1, 24, nation, "officer", "yaw:" + Sites6.yawOf(c, S));
        Sites6.works(c, nation, wx, 16, 28, 16);
        // market around the avenue
        String[] keys = {"general", "food", "builders", "tools"};
        int[][] stalls = {{42, 44}, {42, 51}, {73, 44}, {73, 51}};
        if (plan == 2) { for (int[] t : new int[][]{{40, 56}, {84, 56}, {40, 46}, {84, 46}}) { Sites6.tree(c, nation, t[0], t[1]); Sites6.bench(c, t[0] + 2, t[1], Direction.NORTH); } }
        for (int i = 0; i < 4; i++) {
            int x = stalls[i][0], z = stalls[i][1];
            K.stall(c, x, z, 8, 4, i % 2 == 0 ? B.RED_WOOL : B.WHITE_WOOL, B.WHITE_WOOL, B.DARK_PLANKS, i * 3, x < 63 ? E : W);
            c.npc(x < 63 ? x + 5 : x + 2, 1, z + 1, nation + "_" + keys[i], "merchant", "yaw:" + (x < 63 ? Sites6.yawOf(c, W) : Sites6.yawOf(c, E)));
        }
        // west / east houses
        for (int x : new int[]{10, 21, 32}) { Sites6.house(c, nation, x, 42, 9, 9, 1, x); Sites6.houseN(c, nation, x, 72, 9, 10, 1, x + 3); Sites6.houseN(c, nation, x, 106, 9, 10, 1, x + 5); }
        for (int x : new int[]{88, 99, 110}) { if (x == 110) Sites6.lot(c, nation, "substation", 108, 41, 11, 5); else Sites6.house(c, nation, x, 42, 9, 9, 1, x); Sites6.houseN(c, nation, x, 72, 9, 10, 1, x + 3); Sites6.houseN(c, nation, x, 106, 9, 10, 1, x + 5); }
        // parade ground south of the plaza
        c.fill(44, 0, 80, 83, 0, 94, B.GRAVEL);
        Sites6.bays(c, 45, 81, 4); Sites6.bays(c, 71, 81, 4);
        K.well(c, 50, 90, B.COBBLE); K.well(c, 77, 90, B.COBBLE);
        for (int[] t : new int[][]{{44, 89}, {83, 89}, {46, 92}, {80, 92}, {10, 90}, {116, 90}, {10, 118}, {116, 112}}) Sites6.tree(c, nation, t[0], t[1]);
        Sites6.verge(c, 8, 8, 119, 11); Sites6.verge(c, 8, 38, 59, 41); Sites6.verge(c, 68, 38, 119, 41); Sites6.verge(c, 44, 80, 83, 80); Sites6.verge(c, 44, 94, 83, 94); Sites6.verge(c, 8, 52, 59, 58); Sites6.verge(c, 68, 52, 119, 58); Sites6.verge(c, 8, 82, 59, 96); Sites6.verge(c, 68, 82, 119, 96); Sites6.verge(c, 8, 102, 59, 105); Sites6.verge(c, 68, 102, 119, 105);
        // lamps
        for (int z = 10, k = 0; z < 120; z += 11, k++) Sites6.lamp(c, (k & 1) == 0 ? 59 : 68, z);
        for (int x = 10, k = 0; x < 120; x += 11, k++) { boolean a = (k & 1) == 0; if (x < 56 || x > 71) { Sites6.lamp(c, x, a ? 59 : 68); Sites6.lamp(c, x, a ? 33 : 38); Sites6.lamp(c, x, a ? 97 : 102); } }
        for (int x : new int[]{56, 71}) Sites6.lamp(c, x, 119);
        Sites6.bench(c, 52, 64, N); Sites6.bench(c, 73, 64, N); Sites6.bench(c, 56, 60, S);
        // people
        for (int[] g : new int[][]{{58, 118}, {69, 118}, {9, 9}, {118, 9}, {9, 112}, {118, 112}}) c.npc(g[0], 1, g[1], nation, "guard");
        c.npc(63, 1, 40, nation, "patrol"); c.npc(63, 1, 80, nation, "patrol"); c.npc(30, 1, 64, nation, "patrol");
        if (pol.police() >= 70) { K.sandbags(c, 54, 112, 57, 113); K.sandbags(c, 70, 112, 73, 113); c.npc(56, 1, 114, nation, "guard"); c.npc(71, 1, 114, nation, "guard"); }
        if (pol.aggression() >= 60) { c.npc(30, 1, 80, nation, "trooper"); c.npc(96, 1, 80, nation, "trooper"); }
    }
}
