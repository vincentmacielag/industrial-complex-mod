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
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The Ridgeway Fuel gas station: store with a clerk, canopy with lights and 4 pumps, price pylon, street lamps. 26 wide x 24 deep, +z = street side. */
public final class Stations {
    private Stations() {}
    public static final int SX = 26, SZ = 24;
    static final BlockState HANG = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);

    public static final Plan STATION = new Plan("gas_station", "Ridgeway Fuel", SX, SZ, "gas_station", Stations::paint);

    static void paint(Canvas c, Plan.Rec rec) {
        // ground: level pad, concrete forecourt, sidewalk in front of the store
        c.foundation(0, 0, SX - 1, SZ - 1, B.CG, 6);
        c.shape(0, 0, 0, SX - 1, 0, SZ - 1, (x, y, z) -> z <= 10 ? B.CLG : ((x * 7 + z * 3) % 11 == 0 ? B.CLG : B.CG));
        for (int z = 12; z <= 19; z += 2) for (int x : new int[]{5, 12, 13, 20}) c.set(x, 0, z, B.CW);
        c.fill(2, 0, 22, 23, 0, 22, B.CY);
        // ---------------- store
        c.walls(3, 1, 1, 22, 3, 9, B.CW);
        c.walls(3, 4, 1, 22, 4, 9, B.CR);
        c.fill(3, 5, 1, 22, 5, 9, B.CG);
        c.walls(3, 6, 1, 22, 6, 9, B.CW);
        c.shape(4, 0, 2, 21, 0, 8, (x, y, z) -> (x + z) % 2 == 0 ? B.DIO_P : B.AND_P);
        // front windows + entrance (double door) + side / back windows
        for (int x = 5; x <= 20; x++) if (x < 11 || x > 14) { c.set(x, 2, 9, B.GLASS_PANE); c.set(x, 3, 9, B.GLASS_PANE); }
        for (int z = 4; z <= 6; z++) { c.set(3, 2, z, B.GLASS_PANE); c.set(3, 3, z, B.GLASS_PANE); c.set(22, 2, z, B.GLASS_PANE); c.set(22, 3, z, B.GLASS_PANE); }
        for (int x : new int[]{8, 9, 10, 15, 16, 17}) c.set(x, 3, 1, B.GLASS_PANE);
        c.clear(12, 1, 9, 13, 3, 9);
        c.door(12, 1, 9, Blocks.DARK_OAK_DOOR, Direction.SOUTH);
        c.door(13, 1, 9, Blocks.DARK_OAK_DOOR, Direction.SOUTH);
        c.set(12, 3, 9, B.GLASS_PANE); c.set(13, 3, 9, B.GLASS_PANE);
        c.fill(12, 4, 9, 13, 4, 9, B.CR);
        c.sign(12, 4, 10, Direction.SOUTH, Blocks.DARK_OAK_WALL_SIGN, "RIDGEWAY", "FUEL & GO");
        c.sign(13, 4, 10, Direction.SOUTH, Blocks.DARK_OAK_WALL_SIGN, "SHOP", "OPEN 24H");
        // interior: ceiling lanterns, shelves, drinks cooler, counter + register, clerk
        for (int x : new int[]{6, 10, 14, 18}) for (int z : new int[]{3, 7}) c.set(x, 4, z, HANG);
        c.fill(5, 1, 3, 11, 2, 3, B.BOOKSHELF);
        c.fill(5, 1, 6, 11, 2, 6, B.BOOKSHELF);
        c.fill(21, 1, 2, 21, 3, 8, B.LB_GLASS);
        c.fill(21, 1, 2, 21, 1, 8, B.SEA_LANTERN);
        c.fill(14, 1, 5, 19, 1, 5, B.DARK_PLANKS);
        c.fill(14, 1, 4, 14, 1, 4, B.DARK_PLANKS);
        c.fill(15, 2, 5, 19, 2, 5, Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState());
        c.set(16, 2, 4, B.LECTERN);
        c.set(18, 2, 4, B.CAKE);
        c.fill(14, 1, 2, 20, 2, 2, B.BOOKSHELF);
        c.set(17, 1, 2, B.BARREL); c.set(17, 2, 2, B.BARREL);
        c.npc(16, 1, 3, "ridgeway_fuel", "clerk", "salesperson");
        // ---------------- canopy: red fascia, white roof pan, lights underneath, 6 pillars
        c.fill(1, 6, 11, 24, 6, 20, B.CW);
        c.walls(1, 6, 11, 24, 7, 20, B.CR);
        for (int x : new int[]{3, 12, 22}) for (int z : new int[]{12, 19}) {
            c.fill(x, 1, z, x, 5, z, B.QUARTZ_PIL);
            c.set(x, 1, z, B.CY); c.set(x, 2, z, B.CY);
        }
        for (int x : new int[]{5, 9, 13, 17, 21}) for (int z : new int[]{14, 17}) c.set(x, 5, z, HANG);
        for (int x = 2; x <= 23; x += 3) { c.set(x, 5, 11, B.SEA_LANTERN); c.set(x, 5, 20, B.SEA_LANTERN); }
        // pump islands: raised curb, 2 pumps each (one per side), yellow bollards
        for (int ix : new int[]{8, 16}) {
            for (int z = 13; z <= 18; z++) for (int x = ix; x <= ix + 1; x++) c.slab(x, 1, z, Blocks.SMOOTH_STONE_SLAB, false);
            for (int x = ix; x <= ix + 1; x++) for (int z : new int[]{13, 18}) { c.set(x, 1, z, B.CY); c.set(x, 2, z, B.CY); }
            pump(c, ix, 15, Direction.WEST);
            pump(c, ix + 1, 15, Direction.EAST);
        }
        c.trapdoor(12, 0, 16, Blocks.IRON_TRAPDOOR, Direction.SOUTH, false, false);
        c.trapdoor(13, 0, 16, Blocks.IRON_TRAPDOOR, Direction.SOUTH, false, false);
        // ---------------- price pylon (3 x 2 sign board on two steel posts, red cap) + street lamps
        c.fill(23, 1, 21, 23, 7, 21, B.CG); c.fill(25, 1, 21, 25, 7, 21, B.CG);
        c.fill(22, 8, 21, 26, 9, 21, B.CBK);
        c.fill(22, 10, 21, 26, 10, 21, B.CR);
        c.set(22, 7, 21, B.CY); c.set(26, 7, 21, B.CY);
        c.set(23, 11, 21, B.SEA_LANTERN); c.set(25, 11, 21, B.SEA_LANTERN);
        for (int i = 0; i < 3; i++) {
            int x = 23 + i;
            if (i == 1) glowSign(c, x, 9, 22, Direction.SOUTH, "RIDGEWAY", "FUEL CO.", "OPEN", "24 HOURS");
            else glowSign(c, x, 9, 22, Direction.SOUTH, i == 0 ? "UNLEADED" : "SELF", i == 0 ? "REGULAR" : "SERVICE", "", "");
            glowSign(c, x, 8, 22, Direction.SOUTH, i == 1 ? new String[]{"", "...", "cr / L", ""} : new String[]{"", i == 0 ? "ALL" : "NO", i == 0 ? "PUMPS" : "WAIT", ""});
        }
        rec.sign(24, 8, 22, Direction.SOUTH);
        lamp(c, 1, 22); lamp(c, 12, 22); lamp(c, 1, 11);
    }

    static void pump(Canvas c, int x, int z, Direction face) {
        if (!c.regBlock(x, 1, z, "indcomplex:fuel_pump", face)) {     // stand-in only while the vehicles module's pump is absent
            c.set(x, 1, z, B.CR); c.set(x, 2, z, B.CBK);
        }
    }

    static void lamp(Canvas c, int x, int z) {
        if (!c.regBlock(x, 1, z, "indcomplex:street_lamp", Direction.SOUTH)) {
            c.fill(x, 1, z, x, 4, z, B.DARK_FENCE);
            c.set(x, 5, z, B.LANTERN);
        }
    }

    /** Wall sign with glowing yellow text (night readable). Text of the price sign is rewritten live by OilBuild.refreshSigns. */
    static void glowSign(Canvas c, int x, int y, int z, Direction f, String... lines) {
        c.sign(x, y, z, f, Blocks.DARK_OAK_WALL_SIGN, lines);
        OilBuild.glow(c, x, y, z);
    }
}
