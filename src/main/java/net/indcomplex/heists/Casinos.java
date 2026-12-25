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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Casino designs for Valemont (grand palace) and Red Mesa (desert neon). Each has a cashier cage, a count-room vault and 6 guards (post "casino"). */
public final class Casinos {
    private Casinos() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    /** Inner workings: floor games, cashier cage, count-room vault, guards. Hall rect x1..x2 / z1..z2 (interior), centre cx. */
    static void inside(Canvas c, Design.Rec r, int x1, int z1, int x2, int z2, int h, int cx, BlockState fa, BlockState fb, BlockState rug) {
        Parts.checker(c, x1, z1, x2, z2, 0, fa, fb);
        // ---- count room (vault) at the back: 15 x 10 inside
        int zf = z1 + 12;
        c.room(cx - 8, 0, z1 + 1, cx + 8, 5, zf, B.IRON);
        c.fill(cx - 7, 0, z1 + 2, cx + 7, 0, zf - 1, B.DEEP_P);
        for (int x = cx - 7; x <= cx + 7; x += 2) c.set(x, 0, z1 + 7, B.GOLD);
        c.fill(cx - 1, 1, zf, cx + 1, 3, zf, B.AIR);
        r.late("indcomplex:vault_door", cx, 1, zf, S, true);
        for (int x = cx - 6; x <= cx + 6; x += 3) for (int z = z1 + 3; z < zf; z += 3) c.set(x, 5, z, B.SEA_LANTERN);
        // plaque racks: back wall x3, west wall x3, east wall x2
        for (int dx : new int[]{-5, 0, 5}) put(c, cx + dx, 1, z1 + 2, "indcomplex:plaque_rack", S, null, null);
        for (int z : new int[]{z1 + 3, z1 + 7, z1 + 10}) put(c, cx - 7, 1, z, "indcomplex:plaque_rack", E, null, null);
        for (int z : new int[]{z1 + 3, z1 + 7}) put(c, cx + 7, 1, z, "indcomplex:plaque_rack", W, null, null);
        // bank shelves between them: cash x2, gold x1
        put(c, cx - 7, 1, z1 + 5, "indcomplex:vault_shelf", E, "kind", "cash");
        put(c, cx - 7, 1, z1 + 9, "indcomplex:vault_shelf", E, "kind", "gold");
        put(c, cx + 7, 1, z1 + 5, "indcomplex:vault_shelf", W, "kind", "cash");
        put(c, cx + 7, 1, z1 + 9, "indcomplex:vault_shelf", W, "kind", "bonds");
        // cash carts and counting tables
        for (int[] k : new int[][]{{-3, 4}, {3, 4}, {-3, 9}, {3, 9}}) put(c, cx + k[0], 1, z1 + k[1], "indcomplex:secured_crate", S, "kind", "cash");
        for (int x = cx - 1; x <= cx + 1; x++) { c.set(x, 1, z1 + 6, B.DARK_PLANKS); c.slab(x, 2, z1 + 6, Blocks.DARK_OAK_SLAB, false); c.set(x, 1, z1 + 8, B.DARK_PLANKS); c.slab(x, 2, z1 + 8, Blocks.DARK_OAK_SLAB, false); }
        c.set(cx, 3, z1 + 6, B.GOLD); c.set(cx, 3, z1 + 8, B.GOLD);
        c.regBlock(cx, 4, z1 + 2, "indcomplex:security_camera", S);
        c.regBlock(cx - 7, 4, zf - 1, "indcomplex:security_camera", E);
        c.regBlock(cx + 7, 4, zf - 1, "indcomplex:security_camera", W);
        c.regBlock(cx - 4, 4, z1 + 2, "indcomplex:alarm_siren", S);
        c.regBlock(cx + 4, 4, z1 + 2, "indcomplex:alarm_siren", S);
        // ---- cashier cage in front of the vault door: x cx-9..cx+9, z zf+1..zf+7, counter at zc
        int zc = zf + 8;
        c.fill(cx - 10, 1, zf + 1, cx - 10, 6, zc, B.IRON); c.fill(cx + 10, 1, zf + 1, cx + 10, 6, zc, B.IRON);
        c.fill(cx - 9, 0, zf + 1, cx + 9, 0, zc - 1, B.GOLD);
        c.fill(cx - 9, 6, zf, cx + 9, 6, zc, B.DEEP_P);
        for (int x = cx - 9; x <= cx + 9; x++) {
            c.set(x, 1, zc, B.BS_P); c.slab(x, 2, zc, Blocks.POLISHED_BLACKSTONE_SLAB, false);
            c.fill(x, 3, zc, x, 5, zc, B.IRON_BARS);
            c.fill(x, 6, zc, x, 6, zc, B.GOLD);
        }
        for (int dx : new int[]{-6, 0, 6}) { c.fill(cx + dx, 1, zc, cx + dx, 5, zc, B.AIR); r.late("indcomplex:cashier_window", cx + dx, 1, zc, S, false); }
        c.fill(cx - 9, 7, zf, cx + 9, 7, zc, B.AIR);
        for (int x = cx - 8; x <= cx + 8; x += 4) c.set(x, 5, zc - 3, B.SEA_LANTERN);
        // STAFF ONLY door in the east cage wall
        c.clear(cx + 10, 1, zf + 4, cx + 10, 2, zf + 4);
        c.door(cx + 10, 1, zf + 4, Blocks.DARK_OAK_DOOR, E);
        c.sign(cx + 11, 2, zf + 5, E, Blocks.DARK_OAK_WALL_SIGN, "STAFF", "ONLY", "", "");
        c.sign(cx + 11, 2, zf + 3, E, Blocks.DARK_OAK_WALL_SIGN, "Cashier", "& Cage", "", "");
        // ---- gaming floor
        for (int z = zc + 4; z < z2 - 8; z += 2) { put(c, x1 + 1, 1, z, "indcomplex:slot_machine", E, null, null); put(c, x2 - 1, 1, z, "indcomplex:slot_machine", W, null, null); }
        int zt = zc + 6;
        late(c, r, "indcomplex:roulette_table", cx - 20, zt, S); late(c, r, "indcomplex:roulette_table", cx + 15, zt, S);
        late(c, r, "indcomplex:blackjack_table", cx - 12, zt + 7, S); late(c, r, "indcomplex:blackjack_table", cx + 9, zt + 7, S);
        late(c, r, "indcomplex:craps_table", cx - 2, zt + 3, S);
        late(c, r, "indcomplex:blackjack_table", cx - 20, zt + 12, S); late(c, r, "indcomplex:backroom_card_table", cx + 16, zt + 12, S);
        for (int x = x1 + 6; x < x2 - 5; x += 8) for (int z = zc + 3; z < z2 - 5; z += 8) { c.fill(x, 0, z, x + 1, 0, z + 1, rug); }
        for (int x = x1 + 6; x < x2 - 5; x += 8) c.set(x, h, zc + 8, B.SEA_LANTERN);
        c.guard(cx - 5, 1, zf + 4, "casino"); c.guard(cx + 5, 1, zf + 4, "casino");        // in the cage
        c.guard(cx, 1, zf - 2, "casino");                                                // at the vault door, inside the count room
        c.guard(x1 + 6, 1, z2 - 4, "casino"); c.guard(x2 - 6, 1, z2 - 4, "casino");        // front door
        c.guard(cx, 1, zc + 14, "casino");                                               // on the floor
        c.npc(cx - 3, 1, zf + 3, "golden_spindle", "banker"); c.npc(cx + 3, 1, zf + 3, "golden_spindle", "banker");
    }
    static void late(Canvas c, Design.Rec r, String id, int x, int z, Direction f) { r.late(id, x, 1, z, f, false); }
    static void put(Canvas c, int x, int y, int z, String id, Direction f, String p, String v) { Parts.put(c, x, y, z, id, f, p, v); }

    // =========================================================================================== VALEMONT: grand palace
    public static Design valemont() {
        return new Design("casino_valemont", "Valemont Royale Casino", 66, 62, "casino", (c, r) -> {
            final int x1 = 4, x2 = 61, z1 = 2, z2 = 47, h = 13, cx = 32;
            Parts.ground(c, B.QUARTZ_BR);
            c.fill(x1, 1, z1, x2, h, z2, B.AIR);
            c.walls(x1, 1, z1, x2, h - 1, z2, B.SMOOTH_QUARTZ);
            c.walls(x1, 1, z1, x2, 2, z2, B.STONE_BR);
            for (int x = x1 + 4; x < x2; x += 6) for (int zz : new int[]{z1, z2}) c.fill(x, 1, zz, x, h - 1, zz, B.QUARTZ_PIL);
            for (int z = z1 + 6; z < z2 - 3; z += 6) for (int xx : new int[]{x1, x2}) c.fill(xx, 1, z, xx, h - 1, z, B.QUARTZ_PIL);
            for (int x = x1 + 6; x < x2 - 3; x += 6) { c.fill(x - 1, 4, z1, x + 1, 10, z1, B.GLASS_PANE); }
            for (int z = z1 + 9; z < z2 - 6; z += 6) for (int xx : new int[]{x1, x2}) c.fill(xx, 4, z - 1, xx, 10, z + 1, B.GLASS_PANE);
            c.fill(x1 - 1, h, z1 - 1, x2 + 1, h, z2 + 1, B.QUARTZ);
            c.walls(x1 - 1, h + 1, z1 - 1, x2 + 1, h + 1, z2 + 1, B.QUARTZ_BR);
            c.walls(x1 - 1, h + 2, z1 - 1, x2 + 1, h + 2, z2 + 1, B.GOLD);
            c.fill(x1, h, z1, x2, h, z2, B.SMOOTH_QUARTZ);
            // portico: 10 gilded columns
            int pz = z2 + 5;
            c.fill(x1 - 1, 0, z2 + 1, x2 + 1, 0, pz + 2, B.QUARTZ);
            for (int i = 0; i < 10; i++) { int x = x1 + 2 + i * ((x2 - x1 - 4) / 9); c.fill(x, 1, pz, x, h - 1, pz, B.QUARTZ_PIL); c.set(x, 1, pz, B.GOLD); c.set(x, h - 1, pz, B.GOLD); }
            c.fill(x1 - 1, h, z2 + 1, x2 + 1, h, pz + 1, B.QUARTZ);
            c.fill(x1 - 1, h + 1, z2 + 1, x2 + 1, h + 1, pz + 1, B.QUARTZ_BR);
            for (int k = 0; k < 8; k++) { int hw = 18 - 2 * k; c.fill(cx - hw, h + 2 + k, pz - 1, cx + hw, h + 2 + k, pz + 1, k % 2 == 0 ? B.QUARTZ : B.SMOOTH_QUARTZ); }
            c.fill(cx - 4, h + 3, pz - 1, cx + 4, h + 5, pz - 1, B.GOLD);
            c.fill(cx - 2, h + 6, pz - 1, cx + 2, h + 6, pz - 1, B.GOLD);
            for (int i = 0; i < 4; i++) c.fill(cx - 6 - i, 0, pz + 2 + i, cx + 7 + i, 0, pz + 2 + i, B.QUARTZ);
            // grand entrance: three double doors
            for (int dx : new int[]{-6, 0, 6}) { Banks.entrance(c, cx + dx - 0, z2, Blocks.DARK_OAK_DOOR); }
            c.fill(cx - 8, 4, z2, cx + 9, 6, z2, B.GOLD);
            for (int x = cx - 8; x <= cx + 9; x += 2) c.set(x, 5, z2, B.SEA_LANTERN);
            // corner towers with golden domes
            for (int tx : new int[]{x1 - 4, x2 - 4}) {
                int tz = z2 - 8;
                c.fill(tx, 0, tz, tx + 8, 0, tz + 8, B.QUARTZ);
                c.fill(tx, 1, tz, tx + 8, 22, tz + 8, B.SMOOTH_QUARTZ);
                c.fill(tx + 1, 1, tz + 1, tx + 7, 22, tz + 7, B.AIR);
                for (int[] k : new int[][]{{tx, tz}, {tx + 8, tz}, {tx, tz + 8}, {tx + 8, tz + 8}}) c.fill(k[0], 1, k[1], k[0], 22, k[1], B.QUARTZ_PIL);
                for (int y : new int[]{8, 14, 20}) { c.fill(tx + 3, y, tz + 8, tx + 5, y + 2, tz + 8, B.GLASS_PANE); c.fill(tx + 3, y, tz, tx + 5, y + 2, tz, B.GLASS_PANE); }
                c.fill(tx - 1, 23, tz - 1, tx + 9, 23, tz + 9, B.QUARTZ);
                c.dome(tx + 4, 24, tz + 4, 5, B.GOLD);
                c.fill(tx + 4, 29, tz + 4, tx + 4, 32, tz + 4, B.GOLD); c.set(tx + 4, 33, tz + 4, B.LIGHTNING_ROD);
            }
            // central green dome above the gaming floor
            int dz = z1 + 30;
            c.cyl(cx, dz, 8, h, h, B.AIR);
            c.tube(cx, dz, 9, h + 1, h + 3, B.SMOOTH_QUARTZ);
            for (int a = 0; a < 12; a++) { int wx = cx + (int) Math.round(Math.cos(a * Math.PI / 6) * 9), wz = dz + (int) Math.round(Math.sin(a * Math.PI / 6) * 9); c.fill(wx, h + 1, wz, wx, h + 3, wz, B.GLASS); }
            c.dome(cx, h + 4, dz, 9, B.OXI_CUT);
            c.fill(cx, h + 12, dz, cx, h + 16, dz, B.GOLD); c.set(cx, h + 17, dz, B.LIGHTNING_ROD);
            c.fill(cx, h + 8, dz, cx, h + 12, dz, B.CHAIN); c.fill(cx - 1, h + 7, dz, cx + 1, h + 7, dz, B.SEA_LANTERN); c.fill(cx, h + 7, dz - 1, cx, h + 7, dz + 1, B.SEA_LANTERN);
            // sign
            c.sign(cx, h + 1, pz + 2, S, Blocks.DARK_OAK_WALL_SIGN, "VALEMONT", "ROYALE", "CASINO", "");
            c.sign(cx - 10, h + 1, pz + 2, S, Blocks.DARK_OAK_WALL_SIGN, "Slots", "Tables", "", "");
            c.sign(cx + 10, h + 1, pz + 2, S, Blocks.DARK_OAK_WALL_SIGN, "Chips", "& Cage", "", "");
            for (int x : new int[]{x1 + 8, cx - 12, cx + 12, x2 - 8}) Parts.lamp(c, x, z2 + 10, 4);
            Parts.planterRow(c, x1 + 2, x1 + 14, z2 + 12); Parts.planterRow(c, x2 - 14, x2 - 2, z2 + 12);
            c.fill(cx - 4, 0, z2 + 9, cx + 5, 0, z2 + 12, B.WATER); c.walls(cx - 4, 0, z2 + 9, cx + 5, 0, z2 + 12, B.QUARTZ);
            c.fill(cx, 1, z2 + 10, cx, 3, z2 + 10, B.QUARTZ); c.set(cx, 4, z2 + 10, B.GOLD);
            inside(c, r, x1 + 1, z1 + 1, x2 - 1, z2 - 1, h, cx, B.DIO_P, B.DEEP_P, B.RED_WOOL);
        });
    }

    // =========================================================================================== RED MESA: desert neon
    public static Design redMesa() {
        BlockState mg = Blocks.MAGENTA_STAINED_GLASS.defaultBlockState(), cy = Blocks.CYAN_STAINED_GLASS.defaultBlockState();
        return new Design("casino_red_mesa", "Red Mesa Neon Casino", 60, 58, "casino", (c, r) -> {
            final int x1 = 3, x2 = 56, z1 = 2, z2 = 43, h = 10, cx = 29;
            Parts.ground(c, B.CUT_SAND);
            c.fill(x1, 1, z1, x2, h, z2, B.AIR);
            // terraced adobe mass: lower body + two setbacks
            c.walls(x1, 1, z1, x2, h - 1, z2, B.SANDSTONE);
            c.walls(x1, 1, z1, x2, 3, z2, B.RED_TERRA);
            c.fill(x1, h, z1, x2, h, z2, B.CUT_SAND);
            c.walls(x1 - 1, h, z1 - 1, x2 + 1, h + 1, z2 + 1, B.ORANGE_TERRA);
            c.walls(x1 + 6, h + 1, z1 + 6, x2 - 6, h + 5, z2 - 6, B.SANDSTONE);
            c.fill(x1 + 6, h + 5, z1 + 6, x2 - 6, h + 5, z2 - 6, B.CUT_SAND);
            c.walls(x1 + 6, h + 5, z1 + 6, x2 - 6, h + 6, z2 - 6, B.ORANGE_TERRA);
            c.fill(x1 + 7, h + 1, z1 + 7, x2 - 7, h + 4, z2 - 7, B.AIR);
            // neon bands: glass strips lit from behind
            for (int x = x1 + 1; x < x2; x++) { c.set(x, h - 2, z2, x % 4 < 2 ? mg : cy); }
            for (int x = x1 + 1; x < x2; x += 3) c.fill(x, 4, z2, x + 1, 7, z2, B.ORANGE_GLASS);
            for (int z = z1 + 2; z < z2; z += 4) for (int xx : new int[]{x1, x2}) { c.fill(xx, 4, z, xx, 7, z + 1, B.ORANGE_GLASS); c.set(xx, h - 2, z, mg); c.set(xx, h - 2, z + 1, cy); }
            for (int x = x1 + 1; x < x2; x += 6) for (int zz : new int[]{z1, z2}) c.fill(x, 1, zz, x, h - 1, zz, B.CUT_SAND);
            for (int x = x1; x <= x2; x += 2) { c.set(x, h + 1, z2 + 1, B.ORANGE_TERRA); c.set(x, h + 2, z2 + 1, B.SEA_LANTERN); }
            // entrance: neon arch
            c.clear(cx - 3, 1, z2, cx + 4, 6, z2);
            for (int dx : new int[]{-1, 1}) Banks.entrance(c, cx + dx - (dx < 0 ? 0 : 0), z2, Blocks.JUNGLE_DOOR);
            int az = z2 + 2;
            for (int i = -6; i <= 7; i++) { double yy = 11 - 0.12 * (i - 0.5) * (i - 0.5); int y = (int) Math.round(yy); c.set(cx + i, y, az, mg); c.set(cx + i, y + 1, az, B.SEA_LANTERN); }
            for (int y = 1; y <= 9; y++) { c.set(cx - 6, y, az, cy); c.set(cx + 7, y, az, cy); c.set(cx - 5, y, az, B.SEA_LANTERN); c.set(cx + 6, y, az, B.SEA_LANTERN); }
            c.fill(cx - 7, 0, z2 + 1, cx + 8, 0, az + 6, B.RED_TERRA);
            // pylon sign: tall neon tower on the right
            int px = x2 + 3, pzz = z2 + 8;
            c.fill(px, 1, pzz, px + 1, 22, pzz + 1, B.ORANGE_TERRA);
            c.fill(px - 3, 12, pzz - 1, px + 4, 21, pzz - 1, B.CBK);
            c.fill(px - 3, 12, pzz - 2, px + 4, 12, pzz - 2, mg); c.fill(px - 3, 21, pzz - 2, px + 4, 21, pzz - 2, mg);
            c.fill(px - 3, 12, pzz - 2, px - 3, 21, pzz - 2, cy); c.fill(px + 4, 12, pzz - 2, px + 4, 21, pzz - 2, cy);
            c.sign(px, 19, pzz - 2, S, Blocks.DARK_OAK_WALL_SIGN, "RED MESA", "", "", "");
            c.sign(px + 1, 17, pzz - 2, S, Blocks.DARK_OAK_WALL_SIGN, "NEON", "CASINO", "", "");
            c.sign(px, 14, pzz - 2, S, Blocks.DARK_OAK_WALL_SIGN, "OPEN", "24 HRS", "", "");
            c.set(px, 22, pzz, B.LIGHTNING_ROD);
            // palms (cactus) and lamps
            for (int x : new int[]{x1 + 3, x1 + 10, x2 - 12}) { c.set(x, 0, z2 + 6, B.SAND); c.fill(x, 1, z2 + 6, x, 3 + (x % 3), z2 + 6, Blocks.CACTUS.defaultBlockState()); }
            for (int x : new int[]{cx - 12, cx + 12}) Parts.lamp(c, x, z2 + 8, 4);
            c.sign(cx, 5, z2 + 1, S, Blocks.DARK_OAK_WALL_SIGN, "RED MESA", "NEON CASINO", "", "");
            // cap: hanging lights + neon ring inside the upper tier
            for (int x = x1 + 10; x < x2 - 8; x += 8) for (int z = z1 + 10; z < z2 - 8; z += 8) c.set(x, h, z, B.SEA_LANTERN);
            inside(c, r, x1 + 1, z1 + 1, x2 - 1, z2 - 1, h, cx, B.CUT_SAND, B.RED_TERRA, B.ORANGE_TERRA);
        });
    }
}
