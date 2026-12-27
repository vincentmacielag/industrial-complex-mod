/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.world;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Defense contractor HQ, military base, launch facility, scrapyard. */
final class Defense {
    private Defense() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    // ------------------------------------------------------------- shared props
    /** Display rocket standing at (x,z) from y0. */
    static void rocket(Canvas c, int x, int z, int y0, int h, double r, BlockState body, BlockState accent) {
        int nose = (int) (r * 3.2);
        c.tubeFn(x, z, r, y0 + 2, y0 + h, (xx, y, zz) -> (y - y0) % 7 == 0 ? B.CBK : (y > y0 + h - 4 ? accent : body));
        for (int i = 0; i < nose; i++) {
            double rr = r * (1 - (double) i / nose);
            c.cyl(x, z, Math.max(0.4, rr), y0 + h + 1 + i, y0 + h + 1 + i, accent);
        }
        c.set(x, y0 + h + nose + 1, z, B.LIGHTNING_ROD);
        c.cyl(x, z, r * 0.8, y0 + 1, y0 + 1, B.CBK);
        c.cyl(x, z, r * 0.5, y0, y0, B.CBK);
        int ri = (int) Math.ceil(r);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            for (int k = 0; k < 5; k++) {
                int o = ri + 1 + (4 - k) / 2;
                c.set(x + d[0] * o, y0 + 2 + k, z + d[1] * o, accent);
            }
        c.fill(x - 1, y0 + h - 8, z + ri, x + 1, y0 + h - 7, z + ri, B.LB_GLASS);
    }

    /** The jet of concrete older bases have (ParkedJets swaps it): nose toward -z. */
    static void plane(Canvas c, int x, int y, int z, BlockState body, BlockState glass) {
        c.fill(x, y + 1, z, x, y + 2, z + 11, body);
        c.fill(x - 1, y, z + 2, x + 1, y, z + 10, body);
        c.set(x, y + 1, z - 1, body);
        c.set(x, y + 3, z + 3, glass); c.set(x, y + 3, z + 4, glass); c.set(x, y + 3, z + 2, body);
        c.fill(x - 7, y + 1, z + 5, x + 7, y + 1, z + 7, body);
        c.fill(x - 4, y + 1, z + 4, x + 4, y + 1, z + 4, body);
        c.fill(x - 3, y + 1, z + 10, x + 3, y + 1, z + 11, body);
        c.fill(x, y + 3, z + 9, x, y + 5, z + 11, body);
        c.set(x - 1, y + 1, z + 12, B.CBK); c.set(x + 1, y + 1, z + 12, B.CBK);
        c.set(x - 7, y + 1, z + 5, B.CR); c.set(x + 7, y + 1, z + 5, B.CR);
        c.set(x, y - 1, z + 3, B.CBK); c.set(x - 2, y - 1, z + 7, B.CBK); c.set(x + 2, y - 1, z + 7, B.CBK);
        c.set(x, y, z + 1, B.CBK);
    }

    static void truck(Canvas c, int x, int z, BlockState body, BlockState glass, boolean big) {
        int len = big ? 8 : 5;
        c.fill(x, 2, z, x + 2, 3, z + 2, body);
        c.fill(x, 2, z + 3, x + 2, big ? 4 : 2, z + len - 1, body);
        c.fill(x, 1, z, x + 2, 1, z + len - 1, B.CBK);
        c.set(x + 1, 3, z, glass); c.set(x, 3, z, glass); c.set(x + 2, 3, z, glass);
        for (int dz : new int[]{0, len - 2}) {
            c.set(x - 1, 1, z + dz, B.CBK); c.set(x + 3, 1, z + dz, B.CBK);
            c.set(x - 1, 1, z + dz + 1, B.CBK); c.set(x + 3, 1, z + dz + 1, B.CBK);
        }
        if (big) c.fill(x, 5, z + 3, x + 2, 5, z + len - 1, B.GREEN_WOOL);
    }

    static void parked(Canvas c, int x, int z, int i) {
        if (c.rot != net.minecraft.world.level.block.Rotation.NONE || !(c.lv instanceof net.minecraft.server.level.ServerLevel sl)) return;
        net.minecraft.core.BlockPos p = c.pos(x, 1, z);
        if (!c.clip.isInside(p.getX(), p.getY(), p.getZ())) return;
        net.indcomplex.vehicles.ParkedCars.spot(sl, p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 90f, i % 5 == 0 ? "pickup" : "sedan");
    }
    static void car(Canvas c, int x, int y, int z, BlockState color, boolean alongZ) {
        int lx = alongZ ? 2 : 4, lz = alongZ ? 4 : 2;
        c.fill(x, y + 1, z, x + lx, y + 1, z + lz, color);
        if (alongZ) { c.fill(x, y + 2, z + 1, x + lx, y + 2, z + 3, B.GRAY_PANE); c.fill(x, y + 3, z + 1, x + lx, y + 3, z + 3, color); }
        else { c.fill(x + 1, y + 2, z, x + 3, y + 2, z + lz, B.GRAY_PANE); c.fill(x + 1, y + 3, z, x + 3, y + 3, z + lz, color); }
        c.set(x, y, z, B.CBK); c.set(x + lx, y, z, B.CBK); c.set(x, y, z + lz, B.CBK); c.set(x + lx, y, z + lz, B.CBK);
    }

    static void container(Canvas c, int x, int y, int z, BlockState color, boolean alongX) {
        int lx = alongX ? 6 : 2, lz = alongX ? 2 : 6;
        c.fill(x, y, z, x + lx, y + 2, z + lz, color);
        for (int i = 1; i < (alongX ? lx : lz); i += 2) {
            if (alongX) { c.set(x + i, y + 1, z, B.IRON_TRAP); c.set(x + i, y + 1, z + lz, B.IRON_TRAP); }
            else { c.set(x, y + 1, z + i, B.IRON_TRAP); c.set(x + lx, y + 1, z + i, B.IRON_TRAP); }
        }
    }

    /** The Spawn Town flag (invented): teal field, white gear, thin gold line below. Same design as SpawnRoads.spawnFlag. */
    static void flag(Canvas c, int x, int z, int h) {
        c.fill(x, 1, z, x, h, z, B.IRON); c.set(x, h + 1, z, B.GOLD);
        for (int i = 0; i < 7; i++) for (int j = 0; j < 6; j++) c.set(x + 1 + i, h - j, z, SpawnRoads.flagCell(i, j) == 0 ? B.CYAN_WOOL : SpawnRoads.flagCell(i, j) == 1 ? B.WHITE_WOOL : B.YELLOW_WOOL);
    }

    static void curtainTower(Canvas c, int x1, int z1, int x2, int z2, int y0, int y1, int floorH, BlockState glass) {
        for (int y = y0; y <= y1; y++) {
            final int yy = y;
            c.shape(x1, y, z1, x2, y, z2, (x, yv, z) -> {
                boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                if (!edge) return (yy - y0) % floorH == 0 ? B.CLG : B.AIR;
                if ((x == x1 || x == x2) && (z == z1 || z == z2)) return B.CG;
                if ((yy - y0) % floorH == 0) return B.CG;
                int mull = (x == x1 || x == x2) ? z - z1 : x - x1;
                return mull % 3 == 0 ? B.CLG : glass;
            });
        }
        c.fill(x1, y1 + 1, z1, x2, y1 + 1, z2, B.CG);
        c.walls(x1, y1 + 2, z1, x2, y1 + 2, z2, B.CLG);
    }

    static void helipad(Canvas c, int cx, int cz, int y) {
        c.cyl(cx, cz, 6, y, y, B.CG); c.tube(cx, cz, 5.5, y, y, B.CY);
        c.fill(cx - 2, y, cz - 2, cx - 2, y, cz + 2, B.CW); c.fill(cx + 2, y, cz - 2, cx + 2, y, cz + 2, B.CW); c.fill(cx - 2, y, cz, cx + 2, y, cz, B.CW);
    }

    static void gate(Canvas c, int xa, int xb, int z, int h, BlockState m) {
        c.fill(xa, 1, z, xa, h, z, m); c.fill(xb, 1, z, xb, h, z, m); c.fill(xa, h, z, xb, h, z, m);
    }

    // ================================================================= DEFENSE HQ 88 x 80
    static void hq(Canvas c) {
        final int WD = 88, D = 80;
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.CLG, B.CLG, B.DIO_P, B.AND_P);
        Kit.flowers(c, 2, 2, WD - 3, 16); Kit.flowers(c, 2, 64, 28, D - 3); Kit.flowers(c, 60, 64, WD - 3, D - 3);
        for (int x = 6; x < WD - 4; x += 9) Kit.tree(c, x, 6, 5 + c.hash(x, 1, 1) % 3);
        for (int x = 6; x < 26; x += 6) Kit.tree(c, x, 68, 5);
        for (int x = 64; x < 84; x += 6) Kit.tree(c, x, 68, 5);
        Kit.road(c, 41, 40, 47, D - 1, false);
        Kit.fence(c, 1, 1, WD - 2, D - 2, 3, 40, 48, true);
        gate(c, 39, 49, D - 2, 5, B.CG);
        c.sign(44, 4, D - 3, N, Blocks.OAK_WALL_SIGN, "ATLAS AEROSPACE", "NORTHGATE ARMS", "Authorized only", "");
        c.fill(34, 1, D - 8, 37, 3, D - 4, B.CG); c.fill(35, 2, D - 8, 36, 2, D - 8, B.GRAY_PANE); c.fill(34, 4, D - 8, 37, 4, D - 4, B.CLG);
        c.npc(38, 1, D - 6, "atlas_aerospace", "guard", "soldier");
        c.npc(50, 1, D - 6, "northgate_arms", "guard", "soldier");
        // plaza, fountain, rocket
        c.fill(26, 0, 46, 62, 0, 70, B.QUARTZ_BR);
        c.shape(26, 0, 46, 62, 0, 70, (x, y, z) -> (x + z) % 2 == 0 ? B.SMOOTH_QUARTZ : B.AND_P);
        c.cyl(44, 58, 7, 0, 1, B.STONE_BR); c.cyl(44, 58, 6, 1, 1, B.WATER);
        c.cyl(44, 58, 3, 0, 1, B.CLG);
        rocket(c, 44, 58, 2, 16, 1.6, B.CW, B.CR);
        // podium (2 floors) + tower
        c.fill(24, 0, 20, 64, 0, 44, B.QUARTZ);
        curtainTower(c, 24, 20, 64, 44, 1, 9, 5, B.LB_GLASS);
        curtainTower(c, 34, 26, 54, 40, 11, 50, 4, B.GRAY_PANE);
        c.fill(40, 11, 32, 48, 51, 34, B.CG);
        c.fill(40, 52, 30, 48, 55, 36, B.CG);
        c.fill(41, 53, 31, 47, 54, 35, B.LB_GLASS);
        c.fill(43, 56, 32, 45, 56, 34, B.CLG);
        Kit.lattice(c, 43, 32, 3, 16, B.IRON, B.IRON_BARS);
        c.set(44, 73, 33, B.REDSTONE_LAMP);
        // lobby front
        for (int x = 34; x <= 54; x += 4) c.fill(x, 1, 45, x, 7, 45, B.QUARTZ_PIL);
        c.fill(34, 8, 45, 54, 8, 45, B.CG);
        c.fill(36, 1, 44, 52, 6, 44, B.LB_GLASS);
        c.clear(43, 1, 44, 45, 3, 44);
        c.fill(38, 0, 45, 50, 0, 46, B.QUARTZ);
        c.sign(41, 6, 46, S, Blocks.BIRCH_WALL_SIGN, "ATLAS", "AEROSPACE", "", "");
        c.sign(47, 6, 46, S, Blocks.DARK_OAK_WALL_SIGN, "NORTHGATE", "ARMS", "", "");
        c.fill(30, 1, 36, 58, 1, 40, B.QUARTZ);
        c.fill(40, 2, 36, 48, 2, 36, B.AND_P);
        c.npc(41, 2, 38, "atlas_aerospace", "clerk"); c.npc(47, 2, 38, "northgate_arms", "clerk");
        for (int x = 28; x < 58; x += 5) c.set(x, 8, 30, B.SEA_LANTERN);
        helipad(c, 30, 38, 10);
        // R&D hangar with test engine
        Kit.hall(c, 4, 24, 20, 56, 9, B.CG, B.CBK, B.CLG, B.GRAY_PANE, 6, 7);
        c.fill(4, 10, 24, 20, 10, 56, B.CLG);
        for (int z = 26; z < 56; z += 6) c.set(12, 9, z, B.SEA_LANTERN);
        Kit.bigDoorX(c, 36, 44, 20, 7);
        c.tube(11, 40, 2.4, 2, 5, B.inconel()); c.fill(10, 6, 39, 12, 6, 41, B.inconel()); c.fill(5, 1, 37, 19, 1, 43, B.CBK);
        c.fill(11, 2, 33, 11, 5, 33, B.IRON);
        c.sign(12, 6, 23, N, Blocks.OAK_WALL_SIGN, "PROPULSION", "TEST STAND", "", "");
        c.npc(14, 1, 36, "atlas_aerospace", "worker", "machinist");
        // parking lot
        c.fill(66, 0, 22, 84, 0, 56, B.CG);
        for (int z = 24; z <= 54; z += 3) { c.fill(67, 0, z, 70, 0, z, B.CW); c.fill(80, 0, z, 83, 0, z, B.CW); }
        for (int i = 0; i < 10; i++) if (c.hash(i, 3, 3) % 3 != 0) parked(c, 68, 24 + i * 3, i);
        for (int i = 0; i < 8; i++) if (c.hash(i, 9, 3) % 2 == 0) parked(c, 81, 24 + i * 3, i);
        for (int z = 22; z <= 56; z += 8) Kit.lamp(c, 74, z, 7);
        for (int i = 0; i < 3; i++) flag(c, 30 + i * 3, 48, 12);
        for (int z = 48; z < D - 6; z += 8) { Kit.lamp(c, 40, z, 7); Kit.lamp(c, 48, z, 7); }
        c.npc(36, 1, 66, "northgate_arms", "worker", "gov_officer");
        c.npc(52, 1, 66, "atlas_aerospace", "worker", "exec");
    }

    // ================================================================= MILITARY BASE 108 x 96
    static void militaryBase(Canvas c) {
        final int WD = 108, D = 96;
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.COARSE, B.GRAVEL, B.ANDESITE, B.COARSE, B.CG);
        Kit.fence(c, 1, 1, WD - 2, D - 2, 3, 50, 58, true);
        Kit.fence(c, 3, 3, WD - 4, D - 4, 2, 52, 56, true);
        for (int[] t : new int[][]{{3, 3}, {WD - 8, 3}, {3, D - 8}, {WD - 8, D - 8}, {WD / 2 - 2, 3}}) {
            int tx = t[0], tz = t[1];
            for (int dx : new int[]{0, 4}) for (int dz : new int[]{0, 4}) c.fill(tx + dx, 1, tz + dz, tx + dx, 9, tz + dz, B.DARK_LOG);
            c.fill(tx - 1, 9, tz - 1, tx + 5, 9, tz + 5, B.DARK_PLANKS);
            c.walls(tx - 1, 10, tz - 1, tx + 5, 10, tz + 5, B.GREEN_TERRA);
            c.fill(tx, 11, tz - 1, tx + 4, 11, tz - 1, B.GRAY_PANE); c.fill(tx, 11, tz + 5, tx + 4, 11, tz + 5, B.GRAY_PANE);
            c.fill(tx - 1, 12, tz - 1, tx + 5, 12, tz + 5, B.DARK_PLANKS);
            c.set(tx + 2, 11, tz + 2, B.SEA_LANTERN);
            c.ladder(tx + 2, 1, 9, tz + 5, S);
            c.npc(tx + 2, 10, tz + 2, "fdpa", "soldier");
        }
        Kit.road(c, 51, 4, 57, D - 1, false);
        c.fill(46, 1, D - 12, 49, 3, D - 8, B.GREEN_TERRA); c.fill(47, 2, D - 12, 48, 2, D - 12, B.GRAY_PANE); c.fill(46, 4, D - 12, 49, 4, D - 8, B.CG);
        c.fill(59, 1, D - 12, 62, 3, D - 8, B.GREEN_TERRA); c.fill(60, 2, D - 12, 61, 2, D - 12, B.GRAY_PANE); c.fill(59, 4, D - 12, 62, 4, D - 8, B.CG);
        for (int x = 51; x <= 57; x++) c.set(x, 1, D - 16, (x & 1) == 0 ? B.CR : B.CW);
        c.sign(54, 5, D - 3, N, Blocks.OAK_WALL_SIGN, "FEDERAL DEFENSE", "PROCUREMENT AGENCY", "RESTRICTED AREA", "");
        gate(c, 49, 59, D - 2, 6, B.CG);
        c.npc(50, 1, D - 14, "fdpa", "soldier"); c.npc(58, 1, D - 14, "fdpa", "soldier");
        for (int x : new int[]{40, 44, 64, 68}) { c.line(x, 1, D - 18, x + 2, 3, D - 18, B.IRON); c.line(x + 2, 1, D - 18, x, 3, D - 18, B.IRON); c.set(x + 1, 2, D - 18, B.IRON); }
        // HQ building
        c.fill(40, 0, 36, 68, 0, 52, B.AND_P);
        c.walls(40, 1, 36, 68, 9, 52, B.STONE_BR);
        c.walls(40, 1, 36, 68, 2, 52, B.CG);
        for (int x = 42; x < 68; x += 4) {
            c.fill(x, 3, 52, x + 1, 5, 52, B.GLASS_PANE); c.fill(x, 7, 52, x + 1, 8, 52, B.GLASS_PANE); c.fill(x, 3, 36, x + 1, 5, 36, B.GLASS_PANE);
        }
        c.fill(40, 6, 36, 68, 6, 52, B.CG); c.fill(40, 10, 36, 68, 10, 52, B.CG); c.walls(40, 11, 36, 68, 11, 52, B.CLG);
        c.door(54, 1, 52, Blocks.IRON_DOOR, S);
        for (int x = 50; x <= 58; x += 4) c.fill(x, 1, 53, x, 5, 53, B.QUARTZ_PIL);
        c.fill(49, 6, 53, 59, 6, 53, B.CG); c.fill(49, 0, 53, 59, 0, 55, B.CLG);
        c.sign(54, 4, 54, S, Blocks.DARK_OAK_WALL_SIGN, "FDPA", "COMMAND", "", "");
        c.set(54, 1, 45, B.LECTERN);
        c.npc(54, 1, 47, "fdpa", "clerk"); c.npc(48, 1, 47, "fdpa", "soldier");
        flag(c, 74, 60, 18);
        // parade ground
        c.fill(34, 0, 58, 74, 0, 76, B.CLG);
        c.walls(34, 0, 58, 74, 0, 76, B.CW);
        c.fill(54, 0, 58, 54, 0, 76, B.CW);
        // barracks
        for (int i = 0; i < 3; i++) {
            int bz = 12 + i * 20;
            c.fill(8, 0, bz, 32, 0, bz + 9, B.AND_P);
            c.walls(8, 1, bz, 32, 4, bz + 9, B.GREEN_TERRA);
            c.walls(8, 1, bz, 32, 1, bz + 9, B.CG);
            for (int x = 10; x < 32; x += 4) { c.fill(x, 3, bz, x + 1, 3, bz, B.GLASS_PANE); c.fill(x, 3, bz + 9, x + 1, 3, bz + 9, B.GLASS_PANE); }
            Kit.gableX(c, 8, bz, 32, bz + 9, 5, Blocks.DEEPSLATE_TILE_STAIRS, B.DEEP_T, B.GREEN_TERRA, null);
            c.door(14, 1, bz + 9, Blocks.SPRUCE_DOOR, S); c.door(26, 1, bz + 9, Blocks.SPRUCE_DOOR, S);
            c.sign(20, 3, bz + 10, S, Blocks.SPRUCE_WALL_SIGN, "BARRACKS " + (i + 1), "", "", "");
            for (int x = 10; x < 31; x += 3) { c.set(x, 1, bz + 2, Blocks.RED_BED.defaultBlockState()); c.set(x, 1, bz + 7, B.OAK_PLANKS); }
            c.npc(18, 1, bz + 13, "fdpa", "soldier");
        }
        // arched hangar with jets
        int hx1 = 76, hx2 = 100, hz1 = 12, hz2 = 34, r = 11;
        final int zc = (hz1 + hz2) / 2;
        c.fill(hx1 - 2, 0, hz1 - 4, hx2 + 2, 0, hz2 + 28, B.CG);
        c.shape(hx1, 1, hz1 - 1, hx2, r + 1, hz2 + 1, (x, y, z) -> {
            double d = Canvas.dist(z - zc, y);
            if (d > r + 0.4 || d < r - 1.0) return x == hx2 && d <= r + 0.4 ? B.CLG : null;
            return (x - hx1) % 5 == 0 ? B.CG : B.CLG;
        });
        for (int x = hx1 + 3; x < hx2; x += 5) c.set(x, r - 1, zc, B.SEA_LANTERN);
        ParkedJets.stand(c, 0);   // 043 jets: real ones
        c.sign(hx1, 8, zc, W, Blocks.OAK_WALL_SIGN, "HANGAR 1", "", "", "");
        ParkedJets.stand(c, 1); ParkedJets.stand(c, 2);
        helipad(c, 86, 76, 0);
        c.npc(84, 1, 40, "fdpa", "soldier");
        // bunkers
        for (int i = 0; i < 3; i++) {
            final int bx = 40 + i * 14, bz = 12;
            c.shape(bx - 6, 1, bz - 4, bx + 6, 7, bz + 4, (x, y, z) -> {
                double d = Math.sqrt(((x - bx) * (x - bx)) / 36.0 + ((z - bz) * (z - bz)) / 16.0 + (y * y) / 20.0);
                if (d > 1.0) return null;
                return d > 0.8 ? (y > 2 ? B.GRASS : B.CG) : B.AIR;
            });
            c.fill(bx - 1, 1, bz + 3, bx + 1, 3, bz + 4, B.CBK); c.fill(bx, 1, bz + 3, bx, 2, bz + 4, B.AIR);
            c.fill(bx - 3, 1, bz + 5, bx + 3, 2, bz + 5, B.SAND);
        }
        // motor pool
        for (int i = 0; i < 5; i++) truck(c, 8 + i * 6, 70, B.GREEN_TERRA, B.GRAY_PANE, i % 2 == 0);
        for (int i = 0; i < 4; i++) truck(c, 10 + i * 6, 82, B.GREEN_TERRA, B.GRAY_PANE, i % 2 == 1);
        c.fill(6, 0, 66, 36, 0, 66, B.CY);
        // radar and fuel
        Kit.lattice(c, 90, 70, 3, 14, B.IRON, B.IRON_BARS);
        c.sphere(91, 18, 71, 4.5, B.CW, true);
        for (int i = 0; i < 3; i++) Kit.tank(c, 78 + i * 7, 84, 3, 1, 5, B.CLG, B.CG);
        Kit.fenceBox(c, 74, 78, 100, 90, 2);
        for (int x = 6; x < WD - 6; x += 12) { Kit.lamp(c, x, 62, 7); Kit.lamp(c, x, 8, 7); }
        for (int z = 10; z < D - 20; z += 10) { Kit.lamp(c, 50, z, 7); Kit.lamp(c, 58, z, 7); }
        c.npc(54, 1, 30, "fdpa", "soldier"); c.npc(36, 1, 60, "fdpa", "soldier"); c.npc(70, 1, 60, "fdpa", "soldier");
    }

    // ================================================================= LAUNCH FACILITY 108 x 96
    static void launchFacility(Canvas c) {
        final int WD = 108, D = 96;
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.CLG, B.CG, B.CLG, B.CLG, B.CG);
        // main pad centred at (54,40); the centre stays flat and clear
        c.fill(30, 0, 18, 78, 0, 62, B.CG);
        c.shape(30, 0, 18, 78, 0, 62, (x, y, z) -> c.hash(x, 0, z) % 11 == 0 ? B.CLG : null);
        c.fill(48, 0, 34, 60, 0, 46, B.CLG);
        c.walls(48, 0, 34, 60, 0, 46, B.CY);
        c.walls(49, 0, 35, 59, 0, 45, B.CBK);
        // flame trench beside the pad (north)
        c.fill(40, -4, 20, 68, -1, 30, B.AIR);
        c.fill(40, -5, 20, 68, -5, 30, B.CBK);
        c.walls(39, -4, 19, 69, -1, 31, B.CG);
        for (int x = 42; x < 68; x += 2) c.set(x, 0, 25, B.IRON_BARS);
        c.fill(36, 0, 18, 37, 0, 62, B.CY);
        // service gantry (west)
        Kit.lattice(c, 34, 37, 5, 52, B.CR, B.CW);
        for (int y = 10; y <= 50; y += 10) {
            c.fill(34, y, 36, 40, y, 44, B.IRON);
            c.fill(41, y, 39, 46, y, 40, B.CW); c.fill(41, y + 1, 39, 46, y + 1, 39, B.IRON_BARS);
        }
        c.fill(36, 53, 39, 38, 55, 41, B.CR); c.fill(37, 56, 40, 37, 59, 40, B.IRON); c.set(37, 60, 40, B.REDSTONE_LAMP);
        c.fill(34, 53, 37, 39, 53, 42, B.CG);
        // lightning towers
        for (int[] t : new int[][]{{70, 20}, {70, 58}, {38, 60}}) {
            Kit.lattice(c, t[0], t[1], 2, 60, B.IRON, B.IRON_BARS);
            c.set(t[0] + 1, 61, t[1] + 1, B.LIGHTNING_ROD);
        }
        for (int[] t : new int[][]{{30, 18}, {78, 18}, {30, 62}, {78, 62}, {54, 64}, {54, 16}}) {
            c.fill(t[0], 1, t[1], t[0], 12, t[1], B.IRON);
            c.fill(t[0] - 1, 13, t[1], t[0] + 1, 13, t[1], B.SEA_LANTERN);
        }
        // vehicle assembly building
        int vx1 = 6, vx2 = 30, vz1 = 8, vz2 = 36;
        c.fill(vx1, 0, vz1, vx2, 0, vz2, B.CLG);
        c.walls(vx1, 1, vz1, vx2, 40, vz2, B.CW);
        c.fill(vx1, 41, vz1, vx2, 41, vz2, B.CG);
        for (int y = 8; y <= 40; y += 8) c.walls(vx1, y, vz1, vx2, y, vz2, B.CLG);
        for (int x = vx1 + 4; x < vx2; x += 6) c.fill(x, 1, vz2, x, 40, vz2, B.CLG);
        Kit.bigDoorX(c, 18, 26, vx2, 30);
        for (int y = 32; y <= 38; y += 3) c.fill(vx2 + 1, y, 18, vx2 + 1, y, 26, B.CBK);
        c.fill(vx1, 36, vz1 + 8, vx1, 40, vz1 + 18, B.CBL);
        c.sign(vx2 + 1, 28, 17, E, Blocks.OAK_WALL_SIGN, "ORBITAL", "LAUNCH", "SERVICES", "");
        c.fill(vx1 + 4, 1, 14, vx1 + 5, 30, 15, B.CLG);
        for (int y = 6; y <= 38; y += 8) c.set(vx2 - 4, y, 20, B.SEA_LANTERN);
        c.npc(vx2 + 3, 1, 20, "orbital_launch_services", "worker", "foundry_worker");
        c.fill(31, 0, 36, 47, 0, 44, B.GRAVEL); c.fill(31, 0, 37, 47, 0, 37, B.CLG); c.fill(31, 0, 43, 47, 0, 43, B.CLG);
        // control bunker
        int bx1 = 84, bx2 = 102, bz1 = 28, bz2 = 52;
        c.fill(bx1, 0, bz1, bx2, 0, bz2, B.CG);
        c.walls(bx1, 1, bz1, bx2, 6, bz2, B.CG);
        c.fill(bx1, 7, bz1, bx2, 7, bz2, B.CLG);
        for (int k = 0; k < 6; k++) c.fill(bx1 - k, k + 1, bz1 + 4, bx1 - k, k + 1, bz2 - 4, B.CG);
        c.fill(bx1, 3, bz1 + 6, bx1, 4, bz2 - 6, B.LB_GLASS);
        for (int z = bz1 + 6; z <= bz2 - 6; z += 4) { c.fill(bx1 + 2, 1, z, bx1 + 3, 1, z, B.CBK); c.set(bx1 + 2, 2, z, B.NOTE); c.set(bx1 + 3, 2, z, B.CRAFTING); }
        c.door(bx1 + 6, 1, bz2, Blocks.IRON_DOOR, S);
        for (int z = bz1 + 4; z < bz2; z += 6) c.set(bx1 + 5, 6, z, B.SEA_LANTERN);
        c.sign(bx1 + 6, 4, bz2 + 1, S, Blocks.OAK_WALL_SIGN, "LAUNCH", "CONTROL", "", "");
        c.cyl(94, 38, 3, 8, 8, B.CLG); c.tube(94, 38, 3.2, 9, 9, B.CW); c.fill(94, 9, 38, 94, 12, 38, B.IRON); c.set(94, 13, 38, B.LANTERN);
        Kit.lattice(c, 98, 44, 2, 16, B.IRON, B.IRON_BARS); c.set(99, 17, 45, B.REDSTONE_LAMP);
        c.npc(bx1 + 8, 1, bz2 - 3, "orbital_launch_services", "clerk");
        c.npc(bx1 + 8, 1, bz2 + 3, "orbital_launch_services", "guard");
        // fuel farm
        Kit.sphereTank(c, 88, 72, 6, 5, B.CW, B.CLB);
        Kit.sphereTank(c, 102, 78, 4, 4, B.CW, B.CR);
        for (int i = 0; i < 3; i++) {
            final int tz = 66 + i * 6;
            c.shape(64, 1, tz - 2, 78, 6, tz + 2, (x, y, z) -> {
                double d = Canvas.dist(z - tz, y - 3);
                boolean end = x == 64 || x == 78;
                return d <= 2.5 && (d > 1.5 || end) ? ((x - 64) % 5 == 0 ? B.IRON : B.CLG) : null;
            });
            c.fill(66, 1, tz, 66, 2, tz, B.IRON); c.fill(76, 1, tz, 76, 2, tz, B.IRON);
        }
        Kit.pipe(c, 60, 1, 64, 79, 1, 64, B.CLG, B.IRON);
        Kit.pipe(c, 54, 1, 50, 54, 1, 63, B.WEA_COPPER, B.IRON);
        // gate, display rocket
        Kit.road(c, 51, 62, 57, D - 1, false);
        Kit.fence(c, 1, 1, WD - 2, D - 2, 3, 50, 58, true);
        gate(c, 48, 60, D - 2, 6, B.CW);
        c.sign(54, 5, D - 3, N, Blocks.OAK_WALL_SIGN, "ORBITAL LAUNCH", "SERVICES", "Launch Complex", "");
        c.npc(46, 1, D - 6, "orbital_launch_services", "guard", "soldier");
        c.fill(10, 0, 56, 22, 0, 70, B.QUARTZ_BR);
        c.cyl(16, 63, 4, 0, 1, B.CLG);
        rocket(c, 16, 63, 2, 18, 2, B.CW, B.CR);
        c.sign(16, 1, 58, S, Blocks.OAK_WALL_SIGN, "Launch vehicle", "on display", "", "");
        for (int z = 62; z < D - 3; z += 7) { Kit.lamp(c, 50, z, 8); Kit.lamp(c, 58, z, 8); }
        for (int x = 6; x < WD - 6; x += 12) Kit.lamp(c, x, 66, 8);
    }

    // ================================================================= SCRAPYARD 84 x 70
    static void scrapyard(Canvas c) {
        final int WD = 84, D = 70;
        Kit.pad(c, 0, 0, WD - 1, D - 1, B.COARSE, B.GRAVEL, B.PACKED_MUD, B.COARSE, B.ANDESITE, B.DIRT);
        BlockState[] junk = {B.RED_TERRA, B.WEA_COPPER, B.ORANGE_TERRA, B.CG, B.EXP_COPPER, B.BROWN_TERRA};
        for (int x = 1; x < WD - 1; x++) for (int z : new int[]{1, D - 2}) {
            if (z == D - 2 && x >= 36 && x <= 48) continue;
            c.fill(x, 1, z, x, 4, z, c.pick(x, 1, z, junk)); c.set(x, 5, z, B.IRON_BARS);
        }
        for (int z = 1; z < D - 1; z++) for (int x : new int[]{1, WD - 2}) { c.fill(x, 1, z, x, 4, z, c.pick(x, 1, z, junk)); c.set(x, 5, z, B.IRON_BARS); }
        c.fill(37, 1, D - 2, 37, 7, D - 2, B.DARK_LOG); c.fill(47, 1, D - 2, 47, 7, D - 2, B.DARK_LOG); c.fill(37, 8, D - 2, 47, 8, D - 2, B.DARK_PLANKS);
        c.fill(38, 6, D - 2, 46, 7, D - 2, B.DARK_PLANKS);
        c.sign(42, 7, D - 3, N, Blocks.DARK_OAK_WALL_SIGN, "RUSTY'S", "SALVAGE", "We buy anything", "");
        c.fill(40, 0, D - 12, 44, 0, D - 2, B.GRAVEL);
        // office shack
        c.fill(30, 0, 48, 52, 0, 60, B.PACKED_MUD);
        c.walls(30, 1, 48, 52, 4, 60, B.WEA_CUT);
        c.walls(30, 1, 48, 52, 1, 60, B.EXP_CUT);
        for (int x = 31; x < 52; x++) if ((x & 3) != 0) c.set(x, 3, 60, B.GLASS_PANE);
        c.fill(30, 5, 47, 52, 5, 61, B.OXI_CUT);
        c.door(41, 1, 60, Blocks.SPRUCE_DOOR, S);
        c.fill(36, 0, 62, 47, 0, 63, B.OAK_PLANKS); c.fill(36, 1, 62, 36, 3, 62, B.OAK_LOG); c.fill(47, 1, 62, 47, 3, 62, B.OAK_LOG); c.fill(36, 4, 62, 47, 4, 63, B.DARK_PLANKS);
        for (int x = 32; x <= 40; x++) c.set(x, 1, 54, B.BARREL);
        for (int x = 44; x <= 50; x += 3) { c.set(x, 1, 51, B.CRAFTING); c.set(x + 1, 1, 51, B.ANVIL); }
        c.npc(41, 1, 57, "rustys_salvage", "clerk");
        c.sign(41, 3, 61, S, Blocks.SPRUCE_WALL_SIGN, "OFFICE", "Ask for Rusty", "", "");
        // junk piles
        int[][] piles = {{12, 14, 11, 9}, {30, 12, 9, 7}, {62, 14, 12, 10}, {10, 38, 8, 6}, {70, 40, 9, 8}, {18, 58, 7, 5}, {66, 60, 8, 6}};
        for (int i = 0; i < piles.length; i++) {
            int[] p = piles[i];
            Kit.pile(c, p[0], p[1], p[2], p[3], 10 + i, B.RAW_IRON, B.RAW_COPPER, B.WEA_COPPER, B.OXI_COPPER, B.BS, B.GRAVEL, B.COAL, B.EXP_COPPER, B.IRON_BARS, B.RAW_IRON, B.CG, B.RED_TERRA);
        }
        // car stacks
        BlockState[] cols = {B.CR, B.CBL, B.CY, B.CG, B.CW, B.CGN, B.CO, B.CBR};
        for (int row = 0; row < 3; row++) for (int i = 0; i < 6; i++) {
            int x = 8 + i * 6, z = 26 + row * 6;
            if (x > 40 && row == 0) continue;
            int stack = 1 + c.hash(i, row, 4) % 3;
            for (int s = 0; s < stack; s++) car(c, x + (c.hash(i, s, row) % 2), s * 3 + 1, z, cols[c.hash(i, row, s) % cols.length], true);
        }
        for (int i = 0; i < 12; i++) { int x = 48 + (i % 4) * 5, z = 24 + (i / 4) * 5; c.fill(x, 1, z, x + 3, 1 + (i % 3), z + 2, c.pick(x, 1, z, B.RAW_IRON, B.CG, B.RAW_COPPER, B.EXP_COPPER)); }
        container(c, 56, 1, 54, B.CR, true); container(c, 56, 4, 54, B.CBL, true); container(c, 66, 1, 54, B.CGN, true); container(c, 64, 1, 46, B.CO, false);
        container(c, 4, 1, 4, B.CBR, true); container(c, 4, 4, 4, B.CG, true); container(c, 12, 1, 4, B.CY, true);
        // magnet gantry crane
        for (int z : new int[]{20, 34}) for (int x : new int[]{40, 74}) c.fill(x, 1, z, x, 17, z, B.CY);
        c.fill(40, 18, 20, 74, 18, 20, B.CY); c.fill(40, 18, 34, 74, 18, 34, B.CY);
        for (int x : new int[]{40, 74}) c.fill(x, 18, 20, x, 18, 34, B.CY);
        c.fill(56, 19, 20, 60, 19, 34, B.CY); c.fill(57, 20, 26, 59, 21, 28, B.CBK);
        c.fill(58, 14, 27, 58, 18, 27, B.CHAIN); c.fill(57, 13, 26, 59, 13, 28, B.IRON); c.set(58, 12, 27, B.LODESTONE);
        // baler / shredder
        c.fill(60, 1, 6, 72, 5, 14, B.CG); c.fill(60, 6, 6, 72, 6, 14, B.CBK);
        for (int x = 62; x <= 70; x += 2) { c.set(x, 7, 8, B.HOPPER); c.set(x, 7, 12, B.HOPPER); }
        c.fill(61, 3, 14, 71, 4, 14, B.CY);
        c.fill(73, 1, 8, 79, 2, 11, B.CBK);
        for (int i = 0; i < 5; i++) c.fill(74 + i, 3, 9 + (i % 2), 75 + i, 4, 10 + (i % 2), c.pick(i, 1, 1, B.RAW_IRON, B.EXP_COPPER, B.CG));
        for (int[] t : new int[][]{{34, 44}, {52, 44}, {24, 20}, {70, 50}}) { c.set(t[0], 1, t[1], B.BARREL); c.set(t[0], 2, t[1], B.CAMPFIRE); }
        for (int[] t : new int[][]{{6, 20}, {78, 20}, {6, 62}, {78, 62}, {42, 44}, {20, 44}, {62, 44}, {42, 20}}) Kit.lamp(c, t[0], t[1], 7);
        c.npc(60, 1, 38, "rustys_salvage", "worker");
        c.npc(24, 1, 44, "rustys_salvage", "worker");
    }
}
