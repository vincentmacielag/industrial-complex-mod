/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.military;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import static net.indcomplex.military.K.*;
import static net.indcomplex.military.Props.*;

/** Outpost tiers 1-4. Gate/road side is local +z (south) for tiers 2-4; tier 1 straddles a road running along x. */
final class Outposts {
    private Outposts() {}
    static int size(int tier) { return switch (tier) { case 1 -> 32; case 2 -> 30; case 3 -> 48; default -> 72; }; }
    static int depth(int tier) { return tier == 1 ? 22 : size(tier); }

    static void build(Ctx x, int tier) {
        int w = size(tier), d = depth(tier);
        Canvas c = x.c; Sty s = x.s;
        x.step(() -> { c.foundation(0, 0, w - 1, d - 1, s.stilts ? B.MUD_BR : B.DIRT, 40); c.fillPick(0, 0, 0, w - 1, 0, d - 1, s.ground); });
        x.step(() -> Base.skirt(x));
        switch (tier) { case 1 -> t1(x, w, d); case 2 -> t2(x, w, d); case 3 -> t3(x, w, d); default -> t4(x, w, d); }
    }

    static void hesco(Ctx x, int x1, int z1, int x2, int z2, int h) {
        Canvas c = x.c; Sty s = x.s;
        c.shape(x1, 1, z1, x2, h, z2, (xx, y, zz) -> ((xx + zz + y) & 1) == 0 ? s.hesco1 : s.hesco2);
        c.shape(x1, h + 1, z1, x2, h + 1, z2, (xx, y, zz) -> ((xx + zz) & 1) == 0 ? B.IRON_BARS : null);
    }
    static void wallRect(Ctx x, int x0, int z0, int x1, int z1, int h, int gapX0, int gapX1) {
        hesco(x, x0, z0, x1, z0 + 1, h); hesco(x, x0, z0, x0 + 1, z1, h); hesco(x, x1 - 1, z0, x1, z1, h);
        hesco(x, x0, z1 - 1, gapX0 - 1, z1, h); hesco(x, gapX1 + 1, z1 - 1, x1, z1, h);
        x.c.clear(gapX0, 1, z1 - 1, gapX1, h + 2, z1);
    }
    static void road(Canvas c, int x1, int z1, int x2, int z2) {
        c.fillPick(x1, 0, z1, x2, 0, z2, B.PATH, B.GRAVEL, B.COARSE, B.GRAVEL);
    }

    // ---------------------------------------------------------------- tier 1: checkpoint on a road along x
    static void t1(Ctx x, int w, int d) {
        Canvas c = x.c; Sty s = x.s;
        x.step(() -> {
            c.fillPick(0, 0, 7, w - 1, 0, 14, B.CG, B.CG, B.AND_P);
            c.fill(0, 0, 10, w - 1, 0, 11, B.CY);
            c.fill(14, 0, 7, 16, 0, 14, B.CW); // stop line zone
            // booth
            c.fill(11, 0, 2, 17, 0, 6, B.CG);
            c.room(12, 0, 3, 16, 4, 6, s.wall); c.fill(13, 0, 4, 15, 0, 5, B.DEEP_P);
            c.fill(12, 1, 3, 16, 1, 3, s.wall2);
            c.fill(12, 2, 6, 16, 3, 6, B.LB_PANE); c.fill(12, 2, 3, 12, 3, 3, B.AIR);
            c.clear(14, 1, 3, 14, 2, 3); c.door(14, 1, 3, s.door, N);
            c.fill(11, 5, 2, 17, 5, 7, s.roof); c.walls(11, 6, 2, 17, 6, 7, s.trim);
            c.set(14, 1, 5, B.CRAFTING); c.set(13, 1, 5, B.LECTERN); c.set(15, 2, 5, B.LANTERN);
            x.alarmLamp(14, 7, 5);
            // barrier: pole by the road edge, arm across it
            c.fill(14, 1, 6, 14, 2, 6, B.CBK);
            x.gateArm(14, 7, 8, 3, true);
            // chicane and sandbags
            for (int i = 0; i < 3; i++) { c.set(8 + i, 1, 8 + (i % 2) * 5, B.CLG); c.set(21 + i, 1, 13 - (i % 2) * 5, B.CLG); }
            sandRow(c, 18, 4, 22, 5, 2, s.hesco1, s.hesco2); sandRow(c, 6, 16, 10, 17, 2, s.hesco1, s.hesco2); sandRow(c, 18, 16, 22, 17, 2, s.hesco1, s.hesco2);
            // spike strip signs + flag
            c.fill(24, 1, 5, 24, 8, 5, B.IRON_BARS); c.sign(24, 7, 6, S, Blocks.OAK_WALL_SIGN, s.id.toUpperCase().replace('_', ' '), "CHECKPOINT", "HALT");
            flagpole(c, 20, 3, 10); flag(c, 21, 10, 3, 5, 3, s.flagA, s.flagB, true, 3);
            lamp(c, s, 10, 5, 4); lamp(c, s, 24, 16, 4); x.floodLamp(10, 5, 4);
            c.set(2, 1, 19, s.crate); c.set(3, 1, 19, s.crate); c.set(2, 2, 19, B.BARREL);
        });
        x.step(() -> { x.soldier(11, 1, 8, "private"); x.soldier(17, 1, 13, "private"); x.site.groundSpawn = x.at(28, 1, 10); });
    }

    // ---------------------------------------------------------------- tier 2: watch post with a searchlight tower
    static void t2(Ctx x, int w, int d) {
        Canvas c = x.c; Sty s = x.s;
        x.step(() -> {
            road(c, 11, 22, 18, 29); c.fill(15, 0, 24, 15, 0, 29, B.CW);
            c.fill(10, 0, 8, 19, 0, 17, B.CG);
            for (int cx : new int[]{11, 18}) for (int cz : new int[]{9, 16}) c.fill(cx, 1, cz, cx, 13, cz, s.post);
            for (int y = 4; y < 13; y += 4) { c.fill(12, y, 9, 17, y, 9, B.IRON_BARS); c.fill(12, y, 16, 17, y, 16, B.IRON_BARS); c.fill(11, y, 10, 11, y, 15, B.IRON_BARS); c.fill(18, y, 10, 18, y, 15, B.IRON_BARS); }
            c.fill(10, 14, 8, 19, 14, 17, s.trim);
            c.walls(11, 15, 9, 18, 17, 16, s.wall); for (int i = 12; i <= 17; i++) { c.fill(i, 16, 9, i, 16, 9, B.LB_PANE); c.fill(i, 16, 16, i, 16, 16, B.LB_PANE); }
            for (int i = 10; i <= 15; i++) { c.set(11, 16, i, B.LB_PANE); c.set(18, 16, i, B.LB_PANE); }
            c.fill(10, 18, 8, 19, 18, 17, s.roof); c.walls(10, 19, 8, 19, 19, 17, s.trim);
            c.set(14, 19, 12, B.LIGHTNING_ROD);
            // searchlight: lamp bank + end rods on the walkway rail
            c.fill(10, 15, 8, 19, 15, 8, B.IRON_BARS); c.fill(10, 15, 17, 19, 15, 17, B.IRON_BARS);
            x.floodLamp(13, 20, 13); x.floodLamp(16, 20, 13); c.set(14, 20, 13, B.END_ROD); c.set(15, 20, 13, B.END_ROD); c.set(14, 21, 13, B.LANTERN);
            c.set(14, 15, 12, B.LANTERN.setValue(LanternBlock.HANGING, false)); c.set(13, 15, 10, B.BARREL);
            c.ladder(14, 1, 14, 17, N); c.set(14, 15, 17, B.AIR);
            sandRing(c, 14, 12, 6, 2, s.hesco1, s.hesco2); c.clear(11, 1, 18, 18, 2, 19);
            x.alarmLamp(11, 19, 8); x.alarmLamp(18, 19, 17);
            // tent + fire + crates
            tent(x, 3, 12, 5, 7, s.flagA, s.flagB);
            c.set(22, 0, 14, B.COARSE); c.set(22, 1, 14, B.CAMPFIRE); c.set(21, 1, 15, B.OAK_LOG); c.set(23, 1, 13, B.OAK_LOG);
            c.set(23, 1, 17, s.crate); c.set(24, 1, 17, s.crate); c.set(23, 2, 17, s.crate); c.set(24, 1, 18, B.BARREL);
            // wire fence with gap
            for (int xx = 1; xx < w - 1; xx++) for (int zz : new int[]{2, 27}) if (!(zz == 27 && xx >= 11 && xx <= 18)) { c.fill(xx, 1, zz, xx, (xx % 5 == 0) ? 3 : 2, zz, (xx % 5 == 0) ? s.post : B.IRON_BARS); }
            for (int zz = 2; zz <= 27; zz++) for (int xx : new int[]{1, w - 2}) c.fill(xx, 1, zz, xx, (zz % 5 == 0) ? 3 : 2, zz, (zz % 5 == 0) ? s.post : B.IRON_BARS);
            c.fill(10, 1, 26, 10, 3, 26, B.CBK); x.gateArm(11, 26, 8, 3);
            flagpole(c, 24, 8, 9); flag(c, 25, 9, 8, 4, 3, s.flagA, s.flagB, true, 3);
            c.sign(10, 2, 27, S, Blocks.OAK_WALL_SIGN, "WATCH POST", s.id.toUpperCase().replace('_', ' '));
        });
        x.step(() -> { x.soldier(14, 15, 12, "private"); x.soldier(16, 15, 12, "private"); x.soldier(13, 1, 20, "private"); x.soldier(17, 1, 20, "sergeant"); x.site.groundSpawn = x.at(14, 1, 28); });
    }

    // ---------------------------------------------------------------- tier 3: fortified outpost
    static void t3(Ctx x, int w, int d) {
        Canvas c = x.c; Sty s = x.s;
        x.step(() -> {
            road(c, 20, 40, 27, 47); c.fill(23, 0, 40, 23, 0, 47, B.CW);
            wallRect(x, 4, 4, 43, 43, 3, 20, 27);
            for (int[] q : new int[][]{{2, 2}, {40, 2}, {2, 40}, {40, 40}}) { hesco(x, q[0], q[1], q[0] + 5, q[1] + 5, 5); c.clear(q[0] + 1, 6, q[1] + 1, q[0] + 4, 7, q[1] + 4); sandRing(c, q[0] + 3, q[1] + 3, 2, 1, s.hesco1, s.hesco2); c.fill(q[0] + 2, 6, q[1] + 2, q[0] + 3, 6, q[1] + 3, s.crate); }
            c.fill(8, 0, 8, 39, 0, 39, B.CG); c.fillPick(8, 0, 8, 39, 0, 39, B.CG, B.CG, B.COARSE, B.GRAVEL);
            road(c, 20, 8, 27, 39); c.fill(23, 0, 8, 23, 0, 39, B.CW);
            // concrete command bunker (west) with sod roof + firing slits
            c.fill(8, 0, 12, 20, 0, 22, B.CG);
            c.room(9, 0, 13, 19, 4, 21, B.CG); c.fill(10, 0, 14, 18, 0, 20, B.DEEP_P); c.walls(9, 1, 13, 19, 1, 21, s.wall2);
            for (int i = 11; i <= 17; i += 3) { c.fill(i, 3, 21, i, 3, 21, B.AIR); c.set(i, 3, 21, B.IRON_BARS); c.set(i, 3, 13, B.IRON_BARS); }
            c.fill(9, 5, 13, 19, 5, 21, B.COARSE); c.fillPick(9, 5, 13, 19, 6, 21, s.ground);
            c.clear(14, 1, 21, 14, 2, 21); c.door(14, 1, 21, Blocks.IRON_DOOR, S); c.fill(13, 1, 21, 13, 3, 21, s.trim); c.fill(15, 1, 21, 15, 3, 21, s.trim);
            c.set(11, 1, 15, B.CRAFTING); c.set(12, 1, 15, B.LECTERN); c.set(17, 1, 15, B.BARREL); c.set(17, 1, 16, B.CHEST.setValue(ChestBlock.FACING, W)); c.set(14, 4, 17, B.LANTERN.setValue(LanternBlock.HANGING, true));
            // MG nest: sandbag crescent, dispenser + end-rod barrel
            sandRow(c, 28, 30, 36, 30, 2, s.hesco1, s.hesco2); sandRow(c, 28, 30, 28, 34, 2, s.hesco1, s.hesco2); sandRow(c, 36, 30, 36, 34, 2, s.hesco1, s.hesco2);
            c.set(32, 1, 31, B.DISPENSER.setValue(DispenserBlock.FACING, S)); c.set(32, 2, 31, B.END_ROD.setValue(EndRodBlock.FACING, S)); c.set(32, 1, 32, B.CRAFTING);
            c.clear(29, 1, 32, 35, 2, 33);
            c.set(32, 1, 31, B.DISPENSER.setValue(DispenserBlock.FACING, S)); c.set(32, 2, 31, B.END_ROD.setValue(EndRodBlock.FACING, S));
            // vehicle yard (east) with a bay
            c.fill(28, 0, 10, 38, 0, 24, B.CG); vehicleBay(x, 28, 10, 10, 13);
            // tents, barrels, crates, tower
            tent(x, 8, 26, 6, 8, s.flagA, B.GRAY_WOOL); tent(x, 8, 36, 6, 4, B.GRAY_WOOL, s.flagB);
            c.fill(31, 0, 36, 31, 0, 36, B.COARSE); c.set(33, 1, 37, B.CAMPFIRE); c.set(32, 1, 38, B.OAK_LOG); c.set(34, 1, 38, B.OAK_LOG);
            for (int i = 0; i < 4; i++) c.set(37 + (i % 2), 1 + i / 2, 38, i % 2 == 0 ? s.crate : B.BARREL);
            guardTower(x, 22, 28, 8);
            c.sign(15, 4, 44, S, Blocks.OAK_WALL_SIGN, "FORTIFIED POST", s.id.toUpperCase().replace('_', ' '));
            c.fill(19, 1, 43, 19, 2, 43, B.CBK); x.gateArm(20, 43, 8, 3);
            flagpole(c, 30, 40, 10); flag(c, 31, 10, 40, 6, 4, s.flagA, s.flagB, true, 3);
            lamp(c, s, 20, 36, 4); lamp(c, s, 27, 36, 4); floodPole(x, 21, 9, 9);
            x.alarmLamp(41, 6, 41); x.alarmLamp(5, 6, 5);
        });
        x.step(() -> {
            x.soldiers(7, "private", 5, 5, 42, 5, 5, 42, 42, 42);
            x.soldier(23, 1, 41, "private"); x.soldier(25, 1, 41, "private"); x.soldier(32, 1, 30, "private"); x.soldier(24, 9, 30, "sergeant");
            x.vehicle(33, 1, 16, "apc", false, 180);
            x.site.groundSpawn = x.at(24, 1, 38);
        });
    }

    // ---------------------------------------------------------------- tier 4: forward operating base
    static void t4(Ctx x, int w, int d) {
        Canvas c = x.c; Sty s = x.s;
        boolean tank = c.hash(w, 7, d) % 2 == 0;
        x.step(() -> {
            wallRect(x, 4, 4, 67, 67, 3, 31, 38);
            road(c, 31, 60, 38, 67); road(c, 35, 8, 36, 60); c.fill(35, 0, 8, 35, 0, 66, B.CW);
            c.fillPick(8, 0, 8, 63, 0, 63, B.CG, B.CG, B.COARSE, B.GRAVEL);
            for (int[] q : new int[][]{{2, 2}, {62, 2}, {2, 62}, {62, 62}}) { guardTower(x, q[0] + 1, q[1] + 1, 9); hesco(x, q[0], q[1], q[0] + 5, q[1] + 5, 1); }
            c.fill(30, 1, 66, 30, 2, 66, B.CBK); x.gateArm(31, 66, 8, 3);
            c.sign(30, 4, 68, S, Blocks.OAK_WALL_SIGN, "FORWARD OPERATING BASE", s.id.toUpperCase().replace('_', ' '), "AUTHORISED ONLY");
        });
        x.step(() -> {
            // helipad + windsock + helicopter
            helipad(x, 52, 20, 24, 24);
            // command bunker
            c.fill(10, 0, 10, 28, 0, 24, B.CG);
            c.room(11, 0, 11, 27, 5, 23, B.CG); c.fill(12, 0, 12, 26, 0, 22, B.DEEP_P); c.walls(11, 1, 11, 27, 1, 23, s.wall2);
            for (int i = 13; i <= 25; i += 3) { c.set(i, 3, 23, B.IRON_BARS); c.set(i, 3, 11, B.IRON_BARS); }
            c.fill(11, 6, 11, 27, 6, 23, B.COARSE); c.fillPick(11, 6, 11, 27, 6, 23, s.ground);
            c.clear(19, 1, 23, 19, 2, 23); c.door(19, 1, 23, Blocks.IRON_DOOR, S); c.fill(18, 1, 23, 18, 4, 23, s.trim); c.fill(20, 1, 23, 20, 4, 23, s.trim);
            for (int i = 13; i <= 25; i += 3) { c.set(i, 1, 13, B.CRAFTING); c.set(i, 2, 13, B.LANTERN); c.set(i, 1, 21, B.LECTERN); }
            c.fill(14, 1, 17, 24, 1, 17, B.BOOKSHELF); c.set(19, 4, 18, B.LANTERN.setValue(LanternBlock.HANGING, true));
            c.ladder(12, 1, 6, 12, E);
            // comms mast
            antennaMast(x, 22, 30, 24); c.cyl(22, 30, 2.5, 0, 0, B.CG); sandRing(c, 22, 30, 3, 1, s.hesco1, s.hesco2);
            c.room(26, 0, 28, 31, 3, 33, s.wall2); c.fill(27, 0, 29, 30, 0, 32, B.DEEP_P); c.clear(28, 1, 33, 28, 2, 33); c.door(28, 1, 33, s.door, S);
            c.fill(26, 4, 28, 31, 4, 33, s.roof); c.set(28, 1, 30, B.BLAST_FURNACE); c.set(29, 1, 30, B.COMPARATOR);
            // motor pool: two bays + wash pad
            vehicleBay(x, 9, 34, 11, 13); vehicleBay(x, 9, 50, 11, 13);
            // tents row + mess fire
            tent(x, 44, 36, 7, 9, s.flagA, B.GRAY_WOOL); tent(x, 53, 36, 7, 9, B.GRAY_WOOL, s.flagB); tent(x, 44, 48, 7, 9, B.GRAY_WOOL, s.flagA); tent(x, 53, 48, 7, 9, s.flagB, B.GRAY_WOOL);
            c.set(50, 0, 60, B.COARSE); c.set(50, 1, 60, B.CAMPFIRE); for (int i = 0; i < 4; i++) { c.set(47 + i * 2, 1, 62, B.OAK_LOG); }
            // generator + fuel drums
            c.fill(24, 0, 44, 32, 0, 52, B.CG); c.fill(25, 1, 45, 28, 2, 47, B.IRON); c.set(26, 3, 46, B.REDSTONE_LAMP); c.set(27, 3, 46, B.LANTERN);
            for (int i = 0; i < 6; i++) c.set(30 + (i % 3), 1, 50 + i / 3, i % 2 == 0 ? B.BARREL : b(Blocks.RED_CONCRETE));
            for (int i = 0; i < 6; i++) c.set(44 + i, 1, 34, s.crate);
            // sandbag MG nests inside the corners
            for (int[] q : new int[][]{{14, 28}, {56, 58}}) { sandRow(c, q[0], q[1], q[0] + 5, q[1], 2, s.hesco1, s.hesco2); sandRow(c, q[0], q[1], q[0], q[1] + 3, 2, s.hesco1, s.hesco2); c.set(q[0] + 2, 1, q[1] + 1, B.DISPENSER.setValue(DispenserBlock.FACING, S)); c.set(q[0] + 2, 2, q[1] + 1, B.END_ROD.setValue(EndRodBlock.FACING, S)); }
            flagpole(c, 40, 12, 14); flag(c, 41, 14, 12, 8, 5, s.flagA, s.flagB, true, 3);
            for (int z = 14; z < 62; z += 12) { lamp(c, s, 34, z, 4); lamp(c, s, 37, z, 4); }
            floodPole(x, 8, 33, 9); floodPole(x, 62, 33, 9); floodPole(x, 30, 62, 9);
            x.alarmLamp(22, 25, 30);
        });
        x.step(() -> {
            x.soldiers(10, "private", 4, 4, 65, 4, 4, 65, 65, 65);
            x.soldiers(1, "private", 34, 64, 37, 64, 20, 28, 40, 40, 48, 30);
            x.soldier(19, 1, 26, "officer"); x.soldier(36, 1, 58, "sergeant"); x.soldier(46, 1, 30, "pilot"); x.soldier(30, 1, 56, "private");
            x.vehicle(52, 1, 20, "attack_helicopter", false, 180);
            if (tank) x.vehicle(14, 1, 40, "tank", false, 180);
            else { x.vehicle(14, 1, 40, "apc", false, 180); x.vehicle(14, 1, 56, "apc", false, 180); }
            x.site.groundSpawn = x.at(36, 1, 56); x.site.airSpawn = x.at(52, 8, 20);
        });
    }
}
