/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.indcomplex.world.B;
import net.indcomplex.world.Canvas;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** An NPC oil field: fenced gravel yard, 3 nodding pumpjacks on a header pipe, two tank-farm tanks, a control shed and a flare. 48 x 36, +z = gate side. */
public final class Fields {
    private Fields() {}
    public static final int SX = 48, SZ = 36;
    public static final Plan FIELD = new Plan("oil_field", "Pioneer Oil Field", SX, SZ, "oil_field", Fields::paint);
    static final BlockState PIPE = B.CBK, PIPE2 = Blocks.POLISHED_BASALT.defaultBlockState();

    static void paint(Canvas c, Plan.Rec rec) {
        c.foundation(0, 0, SX - 1, SZ - 1, B.GRAVEL, 6);
        c.shape(0, 0, 0, SX - 1, 0, SZ - 1, (x, y, z) -> {
            int h = c.hash(x, 0, z) % 9;
            return h < 5 ? B.GRAVEL : h < 7 ? B.COARSE : h < 8 ? B.ANDESITE : B.DIRT;
        });
        // fence: posts every 4, iron bars between, gate gap at the front (z = SZ-1, x 20..25) with a sign
        for (int x = 1; x <= SX - 2; x++) { fence(c, x, 1, x % 4 == 0 ? 1 : 0); if (!(x >= 20 && x <= 27)) fence(c, x, SZ - 2, x % 4 == 0 ? 1 : 0); }
        for (int z = 1; z <= SZ - 2; z++) { fence(c, 1, z, z % 4 == 0 ? 1 : 0); fence(c, SX - 2, z, z % 4 == 0 ? 1 : 0); }
        c.fill(19, 1, SZ - 2, 19, 3, SZ - 2, B.CG); c.fill(28, 1, SZ - 2, 28, 3, SZ - 2, B.CG);
        c.fill(19, 4, SZ - 2, 28, 4, SZ - 2, B.CY);
        c.sign(23, 4, SZ - 1, Direction.SOUTH, Blocks.DARK_OAK_WALL_SIGN, "PIONEER", "PETROLEUM", "Authorized", "personnel only");
        c.fill(21, 0, SZ - 2, 26, 0, SZ - 2, B.CLG);
        // wellheads: three pumpjacks (placed after the slices), each with its wellhead pad and a flow line to the header
        int[] px = {6, 18, 30};
        for (int i = 0; i < px.length; i++) {
            int x = px[i];
            rec.late("pumpjack", x, 1, 15, Direction.SOUTH);        // controller front-left; occupies x..x+2, z 7..15
            c.fill(x - 1, 0, 5, x + 3, 0, 16, B.CLG);
            c.fill(x + 1, 0, 16, x + 1, 0, 20, PIPE);                // flow line south to the header
            c.set(x + 1, 1, 17, B.IRON_BARS);
        }
        c.fill(7, 0, 20, 43, 0, 20, PIPE);                           // header pipe (west to east, then into the tanks)
        for (int x = 8; x <= 40; x += 8) c.set(x, 1, 20, B.COAL);    // pipe saddles
        // tank farm: two white tanks r=4.5, 7 tall, ladders, railing, roof
        tank(c, 12, 28, 4.5, 7);
        tank(c, 26, 28, 4.5, 7);
        c.fill(12, 0, 21, 12, 0, 23, PIPE); c.fill(26, 0, 21, 26, 0, 23, PIPE);
        c.fill(12, 0, 24, 12, 0, 24, PIPE); c.fill(26, 0, 24, 26, 0, 24, PIPE);
        // control shed (roof, door, window, lamp) at the east side
        c.walls(34, 1, 24, 42, 3, 32, B.CW);
        c.fill(34, 4, 24, 42, 4, 32, B.CG); c.walls(34, 5, 24, 42, 5, 32, B.CW);
        c.shape(35, 0, 25, 41, 0, 31, (x, y, z) -> B.DIO_P);
        c.fill(36, 2, 32, 40, 3, 32, B.GLASS_PANE);
        c.clear(38, 1, 32, 38, 2, 32);
        c.door(38, 1, 32, Blocks.DARK_OAK_DOOR, Direction.SOUTH);
        c.set(36, 3, 28, B.LANTERN.setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
        c.set(40, 3, 28, B.LANTERN.setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
        c.fill(40, 1, 26, 40, 1, 27, B.DARK_PLANKS); c.set(40, 2, 26, B.CRAFTING);
        c.fill(36, 1, 30, 40, 1, 30, B.BOOKSHELF);
        c.npc(37, 1, 28, "pioneer_petroleum", "worker", "trader_oilman");
        c.npc(24, 1, SZ - 4, "pioneer_petroleum", "worker", "trader_oilman");
        // flare stack at the north-east corner, burning on netherrack
        c.fill(44, 1, 4, 44, 14, 4, B.CG);
        c.fill(43, 1, 3, 45, 1, 5, B.CG);
        c.set(44, 15, 4, Blocks.NETHERRACK.defaultBlockState());
        c.set(44, 16, 4, Blocks.FIRE.defaultBlockState());
        // floodlights at the corners and along the gate
        for (int[] p : new int[][]{{3, 3}, {SX - 4, 3}, {3, SZ - 4}, {SX - 4, SZ - 4}, {SX / 2, SZ / 2 - 2}, {17, SZ - 4}, {31, SZ - 4}}) {
            c.fill(p[0], 1, p[1], p[0], 5, p[1], B.DARK_FENCE);
            c.set(p[0], 6, p[1], B.LANTERN);
            c.set(p[0], 5, p[1] + 1, B.SEA_LANTERN);
        }
        // oil drums stacked near the shed
        for (int i = 0; i < 4; i++) { c.regBlock(31 + (i % 2), 1, 33 - i / 2, "indcomplex:crude_oil_barrel", null); }
    }

    static void fence(Canvas c, int x, int z, int post) {
        if (post == 1) { c.fill(x, 1, z, x, 3, z, B.CG); } else { c.fill(x, 1, z, x, 3, z, B.IRON_BARS); }
    }

    static void tank(Canvas c, int cx, int cz, double r, int h) {
        for (int y = 1; y <= h; y++) c.tube(cx, cz, r, y, y, y % 2 == 0 ? B.CW : B.CLG);
        c.cyl(cx, cz, r, h + 1, h + 1, B.CG);
        c.cyl(cx, cz, r - 1.5, h + 2, h + 2, B.CLG);
        c.tube(cx, cz, r, h + 2, h + 2, B.IRON_BARS);
        c.tube(cx, cz, r, 1, 1, B.CR);
        c.ladder(cx + 5, 1, h + 1, cz, Direction.EAST);
        c.set(cx, h + 3, cz, B.LIGHTNING_ROD);
    }
}
