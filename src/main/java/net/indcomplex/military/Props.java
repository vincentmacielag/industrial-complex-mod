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

/** Reusable military props: hangars, towers, fences, pads, tanks, tents, sandbags... All in local canvas coordinates. */
final class Props {
    private Props() {}
    static BlockState b(Block k) { return k.defaultBlockState(); }

    // ------------------------------------------------------------------ lights + posts
    static void lamp(Canvas c, Sty s, int x, int z, int h) {
        c.fill(x, 1, z, x, h, z, s.post == null ? B.IRON_BARS : B.IRON_BARS);
        c.set(x, h + 1, z, B.LANTERN);
        c.set(x, h, z, b(Blocks.CHAIN));
    }
    static void floodPole(Ctx x, int px, int pz, int h) {
        Canvas c = x.c;
        c.fill(px, 1, pz, px, h, pz, B.IRON_BARS);
        c.fill(px - 1, h, pz, px + 1, h, pz, B.CG);
        c.fill(px, h + 1, pz, px, h + 1, pz, B.CG);
        x.floodLamp(px - 1, h + 1, pz); x.floodLamp(px + 1, h + 1, pz);
        c.set(px, h + 2, pz, B.LIGHTNING_ROD);
    }
    static void wallAt(Canvas c, int x1, int z1, int x2, int z2, int h, BlockState m) { c.fill(x1, 1, z1, x2, h, z2, m); }

    // ------------------------------------------------------------------ painted surfaces
    static final String[] FONT_0 = {"111", "101", "101", "101", "111"}, FONT_9 = {"111", "101", "111", "001", "111"},
            FONT_2 = {"111", "001", "111", "100", "111"}, FONT_7 = {"111", "001", "001", "001", "001"};
    static String[] glyph(char ch) { return switch (ch) { case '0' -> FONT_0; case '9' -> FONT_9; case '2' -> FONT_2; default -> FONT_7; }; }
    /** Runway digits at 2x scale: glyph rows run along x (top toward -x when flip=false). */
    static void digits(Canvas c, int xTop, int zStart, String txt, boolean flip, BlockState m) {
        for (int k = 0; k < txt.length(); k++) {
            String[] g = glyph(txt.charAt(k));
            for (int r = 0; r < 5; r++) for (int col = 0; col < 3; col++) if (g[r].charAt(col) == '1')
                for (int a = 0; a < 2; a++) for (int bb = 0; bb < 2; bb++) {
                    int gx = flip ? xTop + r * 2 + a : xTop - r * 2 - a;
                    int gz = flip ? zStart - (k * 8 + col * 2 + bb) : zStart + k * 8 + col * 2 + bb;
                    c.set(gx, 0, gz, m);
                }
        }
    }
    static void sign(Canvas c, int x, int y, int z, Direction f, String... lines) { c.sign(x, y, z, f, Blocks.OAK_WALL_SIGN, lines); }
    /** Rectangular pad with a big H, edge stripes and corner lights. */
    static void helipad(Ctx x, int cx, int cz, int w, int d) {
        Canvas c = x.c; int x0 = cx - w / 2, z0 = cz - d / 2, x1 = x0 + w - 1, z1 = z0 + d - 1;
        c.fillPick(x0, 0, z0, x1, 0, z1, B.CG, B.CG, B.CLG);
        c.walls(x0, 0, z0, x1, 0, z1, B.CY);
        c.walls(x0 + 1, 0, z0 + 1, x1 - 1, 0, z1 - 1, B.CW);
        int hx = 5;
        for (int zz = cz - 5; zz <= cz + 5; zz++) { c.set(cx - hx, 0, zz, B.CW); c.set(cx - hx + 1, 0, zz, B.CW); c.set(cx + hx, 0, zz, B.CW); c.set(cx + hx - 1, 0, zz, B.CW); }
        for (int xx = cx - hx; xx <= cx + hx; xx++) { c.set(xx, 0, cz, B.CW); c.set(xx, 0, cz + 1, B.CW); }
        for (int xx = x0; xx <= x1; xx += 4) { c.set(xx, 0, z0 - 1, B.SEA_LANTERN); c.set(xx, 0, z1 + 1, B.SEA_LANTERN); }
        for (int zz = z0; zz <= z1; zz += 4) { c.set(x0 - 1, 0, zz, B.SEA_LANTERN); c.set(x1 + 1, 0, zz, B.SEA_LANTERN); }
        int wx = x1 + 4, wz = z0;
        c.fill(wx, 1, wz, wx, 9, wz, B.IRON_BARS);
        for (int i = 1; i <= 5; i++) c.set(wx + i, 9, wz, i % 2 == 0 ? B.WHITE_WOOL : B.ORANGE_WOOL);
    }
    static void truck(Canvas c, int x0, int z0, BlockState main, BlockState stripe, boolean tanker) {
        c.fill(x0, 1, z0, x0 + 2, 1, z0 + 10, B.CBK);
        c.fill(x0, 2, z0, x0 + 2, 3, z0 + 2, main); c.fill(x0, 3, z0, x0 + 2, 3, z0, B.TINTED);
        c.fill(x0, 2, z0 + 3, x0 + 2, 4, z0 + 10, tanker ? B.CW : B.CLG);
        c.fill(x0, 3, z0 + 3, x0 + 2, 3, z0 + 10, stripe);
        c.set(x0 - 1, 1, z0 + 1, B.CBK); c.set(x0 + 3, 1, z0 + 1, B.CBK); c.set(x0 - 1, 1, z0 + 8, B.CBK); c.set(x0 + 3, 1, z0 + 8, B.CBK);
    }
    static void hMark(Canvas c, int cx, int cz, int r, BlockState m) {
        for (int i = -r; i <= r; i++) { c.set(cx - r + 1, 0, cz + i, m); c.set(cx + r - 1, 0, cz + i, m); }
        for (int i = -r + 1; i <= r - 1; i++) c.set(cx + i, 0, cz, m);
    }

    // ------------------------------------------------------------------ hangar
    static void hangar(Ctx x, int x0, int z0, int w, int d, int crown) {
        Canvas c = x.c; Sty s = x.s;
        double R = w / 2.0, cm = x0 + (w - 1) / 2.0; int hs = 5;
        int[] top = new int[w];
        for (int i = 0; i < w; i++) { double dx = Math.abs(x0 + i - cm) / R; top[i] = hs + (int) Math.round(Math.sqrt(Math.max(0, 1 - dx * dx)) * (crown - hs)); }
        c.fillPick(x0, 0, z0, x0 + w - 1, 0, z0 + d - 1, B.CG, B.CG, B.CLG);
        c.clear(x0 + 1, 1, z0 + 1, x0 + w - 2, crown + 1, z0 + d - 2);
        for (int i = 0; i < w; i++) {
            int xi = x0 + i, lo = Math.min(top[i], Math.min(top[Math.max(0, i - 1)], top[Math.min(w - 1, i + 1)]));
            for (int z = z0; z < z0 + d; z++) {
                boolean rib = (z - z0) % 4 == 0 || z == z0 + d - 1;
                boolean sky = i >= w / 2 - 1 && i <= w / 2 && (z - z0) % 8 >= 2 && (z - z0) % 8 <= 5 && z > z0 + 1 && z < z0 + d - 2;
                for (int y = lo; y <= top[i]; y++) c.set(xi, y, z, sky ? B.GRAY_GLASS : rib ? s.frame : (((z - z0) / 4) & 1) == 0 ? s.hangA : s.hangB);
            }
            if (i == 0 || i == w - 1) for (int z = z0; z < z0 + d; z++) for (int y = 1; y < lo; y++) {
                boolean win = y >= 4 && y <= 5 && (z - z0) % 4 == 2 && z > z0 + 4 && z < z0 + d - 3;
                c.set(xi, y, z, win ? s.pane : (z - z0) % 4 == 0 ? s.frame : y < 3 ? s.hangB : s.hangA);
            }
            for (int y = 1; y <= top[i]; y++) c.set(xi, y, z0 + d - 1, y < 3 ? s.frame : s.hangB);
            for (int y = 1; y <= top[i]; y++) c.set(xi, y, z0, y < 2 ? s.frame : s.hangA);
        }
        // door opening + header + sliding panels
        int dx0 = x0 + 3, dx1 = x0 + w - 4;
        c.clear(dx0, 1, z0, dx1, 10, z0); c.clear(dx0, 1, z0 + 1, dx1, 10, z0 + 1);
        c.fill(dx0 - 1, 1, z0, dx0 - 1, 11, z0, s.frame); c.fill(dx1 + 1, 1, z0, dx1 + 1, 11, z0, s.frame);
        c.fill(dx0 - 1, 11, z0 - 1, dx1 + 1, 11, z0, s.frame);
        c.fill(dx0, 11, z0 - 1, dx1, 11, z0 - 1, B.CY);
        for (int i = 1; i < 3; i++) { c.fill(x0 + i, 1, z0 - 1, x0 + i, 10, z0 - 1, (i & 1) == 0 ? B.IRON : s.hangB); c.fill(x0 + w - 1 - i, 1, z0 - 1, x0 + w - 1 - i, 10, z0 - 1, (i & 1) == 0 ? B.IRON : s.hangB); }
        c.fill(x0 + 1, 10, z0 - 1, x0 + 2, 10, z0 - 1, B.CBK); c.fill(x0 + w - 3, 10, z0 - 1, x0 + w - 2, 10, z0 - 1, B.CBK);
        for (int zz = z0 + 1; zz < z0 + d - 1; zz += 1) { c.set(dx0, 0, zz, B.CY); c.set(dx1, 0, zz, B.CY); if (zz > z0 + 3) break; }
        // hanging work lights + interior kit
        for (int zz = z0 + 4; zz < z0 + d - 2; zz += 6) for (int i : new int[]{w / 4, w / 2, w - 1 - w / 4}) c.set(x0 + i, top[i] - 1, zz, B.LANTERN.setValue(LanternBlock.HANGING, true));
        for (int zz = z0 + 4; zz < z0 + d - 3; zz += 5) {
            c.set(x0 + 1, 1, zz, B.CRAFTING); c.set(x0 + 1, 1, zz + 1, B.GRINDSTONE); c.set(x0 + 1, 2, zz, B.LANTERN);
            c.set(x0 + w - 2, 1, zz, B.BARREL.setValue(BarrelBlock.FACING, Direction.UP)); c.set(x0 + w - 2, 2, zz, B.BARREL.setValue(BarrelBlock.FACING, Direction.UP));
            c.set(x0 + w - 2, 1, zz + 1, B.CHEST.setValue(ChestBlock.FACING, W));
        }
        c.set(x0 + 1, 1, z0 + d - 2, B.ANVIL); c.set(x0 + w - 2, 1, z0 + d - 2, B.BLAST_FURNACE);
        c.fill(x0 + 2, 1, z0 + d - 2, x0 + 4, 1, z0 + d - 2, B.CY); // parts racks
        c.fill(x0 + w - 5, 1, z0 + d - 2, x0 + w - 3, 1, z0 + d - 2, B.CR);
        x.alarmLamp(x0 + w / 2, top[w / 2] - 2, z0 + d - 2);
        if (s.camo) for (int i = 0; i < w; i += 2) for (int z = z0 - 1; z < z0 + d + 1; z += 3)
            if (c.hash(i, 3, z) % 3 == 0) c.set(x0 + i, top[Math.min(i, w - 1)] + 1, z, b(Blocks.OAK_LEAVES).setValue(LeavesBlock.PERSISTENT, true));
    }

    // ------------------------------------------------------------------ control tower (terminal + shaft + glass cab)
    static void tower(Ctx x, int x0, int z0) {
        Canvas c = x.c; Sty s = x.s;
        // terminal, 11 x 9, 2 floors with glass front
        c.fill(x0 - 1, 0, z0 - 1, x0 + 11, 0, z0 + 9, s.apron);
        c.room(x0, 0, z0, x0 + 10, 7, z0 + 8, s.wall);
        c.fill(x0 + 1, 0, z0 + 1, x0 + 9, 0, z0 + 7, B.DEEP_P);
        for (int i = 0; i <= 10; i += 5) { c.fill(x0 + i, 1, z0, x0 + i, 7, z0, s.trim); c.fill(x0 + i, 1, z0 + 8, x0 + i, 7, z0 + 8, s.trim); }
        for (int i = 1; i < 10; i++) if (i % 5 != 0) { c.fill(x0 + i, 2, z0 + 8, x0 + i, 3, z0 + 8, B.LB_PANE); c.fill(x0 + i, 5, z0 + 8, x0 + i, 6, z0 + 8, B.LB_PANE); c.fill(x0 + i, 2, z0, x0 + i, 3, z0, s.pane); }
        c.clear(x0 + 5, 1, z0 + 8, x0 + 5, 3, z0 + 8); c.door(x0 + 5, 1, z0 + 8, s.door, S);
        c.fill(x0 + 1, 4, z0 + 1, x0 + 9, 4, z0 + 7, s.wall2);
        c.fill(x0 - 1, 8, z0 - 1, x0 + 11, 8, z0 + 9, s.trim);
        c.walls(x0 - 1, 9, z0 - 1, x0 + 11, 9, z0 + 9, s.wall2);
        for (int i = 2; i < 10; i += 3) { c.set(x0 + i, 1, z0 + 2, B.CRAFTING); c.set(x0 + i, 2, z0 + 2, B.LANTERN); c.set(x0 + i, 5, z0 + 2, B.LECTERN); }
        c.fill(x0 + 1, 5, z0 + 7, x0 + 9, 5, z0 + 7, B.BOOKSHELF);
        // shaft + cab
        int sx = x0 + 4, sz = z0 + 2;
        c.room(sx, 8, sz, sx + 2, 20, sz + 2, s.wall);
        c.fill(sx + 1, 8, sz + 1, sx + 1, 20, sz + 1, B.AIR);
        for (int y = 8; y <= 19; y++) c.set(sx + 1, y, sz + 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
        for (int y = 10; y <= 18; y += 4) { c.set(sx + 1, y, sz, s.pane); c.set(sx + 1, y, sz + 2, s.pane); }
        for (int cx : new int[]{sx, sx + 2}) for (int cz : new int[]{sz, sz + 2}) c.fill(cx, 8, cz, cx, 20, cz, s.trim);
        c.fill(sx - 2, 21, sz - 2, sx + 4, 21, sz + 4, s.trim);
        for (int y = 22; y <= 24; y++) {
            c.walls(sx - 2, y, sz - 2, sx + 4, y, sz + 4, y == 23 ? B.TINTED : B.LB_GLASS);
            for (int[] k : new int[][]{{sx - 2, sz - 2}, {sx + 4, sz - 2}, {sx - 2, sz + 4}, {sx + 4, sz + 4}}) c.set(k[0], y, k[1], s.trim);
        }
        c.fill(sx - 1, 22, sz - 1, sx + 3, 24, sz + 3, B.AIR);
        c.fill(sx, 22, sz, sx + 2, 22, sz + 2, B.AIR); c.set(sx + 1, 21, sz + 1, B.AIR); c.set(sx + 1, 22, sz + 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
        c.fill(sx - 1, 22, sz + 3, sx + 3, 22, sz + 3, B.CRAFTING); c.fill(sx - 1, 23, sz + 3, sx + 3, 23, sz + 3, B.AIR);
        for (int i = -1; i <= 3; i += 2) c.set(sx + i, 23, sz + 3, B.LECTERN);
        c.set(sx + 1, 23, sz + 3, B.COMPARATOR);
        // 043: illuminated ATC radar cabinets, controller chair, cab lighting & ATC Controller NPC slot
        c.set(sx - 1, 22, sz - 1, net.indcomplex.airdef.AirDefBlocks.CABINET.get().defaultBlockState().setValue(net.indcomplex.airdef.AirBigBlock.FACING, Direction.SOUTH));
        c.set(sx + 3, 22, sz - 1, net.indcomplex.airdef.AirDefBlocks.CABINET.get().defaultBlockState().setValue(net.indcomplex.airdef.AirBigBlock.FACING, Direction.SOUTH));
        c.set(sx + 1, 22, sz + 2, net.indcomplex.airdef.AirDefBlocks.CHAIR.get().defaultBlockState().setValue(net.indcomplex.airdef.AirBigBlock.FACING, Direction.SOUTH));
        c.set(sx - 1, 21, sz - 1, B.SEA_LANTERN); c.set(sx + 3, 21, sz - 1, B.SEA_LANTERN);
        c.set(sx - 1, 21, sz + 3, B.SEA_LANTERN); c.set(sx + 3, 21, sz + 3, B.SEA_LANTERN);
        c.sign(sx + 1, 23, sz - 1, Direction.SOUTH, Blocks.OAK_WALL_SIGN, "ATC RADAR OPS", "TWR 118.1 MHz", "GND 121.9 MHz", "MIL AIRSPACE");
        x.atcController(sx + 2, 22, sz + 1, 0);
        c.fill(sx - 3, 25, sz - 3, sx + 5, 25, sz + 5, s.trim);
        c.fill(sx - 2, 26, sz - 2, sx + 4, 26, sz + 4, s.roof);
        c.set(sx + 1, 27, sz + 1, Mil.RADAR.get().defaultBlockState());
        for (int[] ant : new int[][]{{sx - 2, sz - 2}, {sx + 4, sz - 2}, {sx - 2, sz + 4}, {sx + 4, sz + 4}}) {
            c.fill(ant[0], 27, ant[1], ant[0], 29, ant[1], B.IRON_BARS);
            c.set(ant[0], 30, ant[1], B.LIGHTNING_ROD);
        }
        x.alarmLamp(sx + 1, 26, sz + 3);
        c.set(sx - 3, 26, sz - 3, B.SEA_LANTERN); c.set(sx + 5, 26, sz - 3, B.SEA_LANTERN); c.set(sx - 3, 26, sz + 5, B.SEA_LANTERN); c.set(sx + 5, 26, sz + 5, B.SEA_LANTERN);
        c.sign(sx + 1, 5, z0 + 9, S, Blocks.OAK_WALL_SIGN, "AIR OPERATIONS", "ATC TOWER");
        flagpole(c, x0 + 11, z0 + 8, 14); flag(c, x0 + 12, 14, z0 + 8, 5, 3, x.s.flagA, x.s.flagB, true, 3);
    }

    // ------------------------------------------------------------------ radar mast (the dish is a rotating block entity)
    static void radar(Ctx x, int x0, int z0) {
        Canvas c = x.c; Sty s = x.s;
        c.fill(x0 - 4, 0, z0 - 4, x0 + 5, 0, z0 + 5, B.CG);
        c.room(x0 - 3, 0, z0 + 2, x0 + 4, 4, z0 + 5, s.wall); c.fill(x0 - 2, 0, z0 + 3, x0 + 3, 0, z0 + 4, B.DEEP_P);
        c.fill(x0 - 3, 5, z0 + 2, x0 + 4, 5, z0 + 5, s.trim);
        c.clear(x0, 1, z0 + 5, x0, 2, z0 + 5); c.door(x0, 1, z0 + 5, s.door, S);
        for (int i = -2; i <= 3; i += 2) { c.fill(x0 + i, 2, z0 + 5, x0 + i, 3, z0 + 5, B.IRON_BARS); }
        c.set(x0 + 2, 1, z0 + 3, B.BLAST_FURNACE); c.set(x0 + 3, 1, z0 + 3, B.COMPARATOR); c.set(x0 - 2, 1, z0 + 3, B.BARREL);
        int mx = x0, mz = z0 - 1;
        for (int cx : new int[]{mx - 1, mx + 1}) for (int cz : new int[]{mz - 1, mz + 1}) c.fill(cx, 1, cz, cx, 14, cz, s.frame == B.RAW_IRON ? B.IRON : B.IRON);
        for (int y = 3; y <= 14; y += 3) { c.fill(mx - 1, y, mz - 1, mx + 1, y, mz - 1, B.IRON_BARS); c.fill(mx - 1, y, mz + 1, mx + 1, y, mz + 1, B.IRON_BARS); c.fill(mx - 1, y, mz - 1, mx - 1, y, mz + 1, B.IRON_BARS); c.fill(mx + 1, y, mz - 1, mx + 1, y, mz + 1, B.IRON_BARS); }
        c.fill(mx - 2, 15, mz - 2, mx + 2, 15, mz + 2, B.CG);
        c.fill(mx, 1, mz, mx, 14, mz, B.IRON_BARS);
        c.set(mx, 16, mz, Mil.RADAR.get().defaultBlockState());
        x.alarmLamp(mx - 2, 16, mz - 2); x.alarmLamp(mx + 2, 16, mz + 2);
        c.ladder(mx - 2, 1, 15, mz, W);
        c.sign(x0, 3, z0 + 6, S, Blocks.OAK_WALL_SIGN, "RADAR SITE", "NO ENTRY");
    }

    // ------------------------------------------------------------------ fuel farm
    static void fuelFarm(Ctx x, int x0, int z0, int w, int d) {
        Canvas c = x.c; Sty s = x.s;
        c.fill(x0, 0, z0, x0 + w - 1, 0, z0 + d - 1, B.CG);
        c.walls(x0, 1, z0, x0 + w - 1, 1, z0 + d - 1, s.trim); // containment berm
        int n = Math.max(2, w / 13);
        for (int i = 0; i < n; i++) {
            int cx = x0 + 7 + i * 12, cz = z0 + d / 2 - 1;
            double r = 4.4; int hh = 8;
            c.cyl(cx, cz, r + 0.6, 0, 0, B.CBK);
            c.tubeFn(cx, cz, r, 1, hh, (xx, y, zz) -> y == 3 || y == 4 ? B.CR : (y == hh ? B.CLG : B.CW));
            c.cyl(cx, cz, r, hh + 1, hh + 1, B.CLG);
            c.dome(cx, hh + 1, cz, r - 0.5, B.CW);
            c.set(cx, hh + 4, cz, B.LIGHTNING_ROD);
            c.ladder(cx + (int) r, 1, hh, cz, W);
            c.set(cx - (int) r - 1, 2, cz, b(Blocks.POLISHED_BLACKSTONE_BRICK_WALL)); c.set(cx - (int) r - 1, 3, cz, b(Blocks.POLISHED_BLACKSTONE_BRICK_WALL));
            for (int zz = z0 + 1; zz < cz - (int) r; zz++) c.set(cx - (int) r - 1, 1, zz, b(Blocks.POLISHED_BLACKSTONE_BRICK_WALL));
            c.set(cx, hh + 3, cz + 1, B.AIR);
            x.alarmLamp(cx, hh + 1, cz - (int) r + 1);
        }
        c.fill(x0 + 1, 1, z0 + 1, x0 + w - 2, 1, z0 + 1, b(Blocks.POLISHED_BLACKSTONE_BRICK_WALL));
        // pump house + tanker trucks
        c.room(x0 + w - 8, 0, z0 + d - 7, x0 + w - 3, 4, z0 + d - 2, s.wall2);
        c.fill(x0 + w - 7, 0, z0 + d - 6, x0 + w - 4, 0, z0 + d - 3, B.DEEP_P);
        c.clear(x0 + w - 6, 1, z0 + d - 2, x0 + w - 6, 2, z0 + d - 2); c.door(x0 + w - 6, 1, z0 + d - 2, s.door, S);
        c.fill(x0 + w - 8, 5, z0 + d - 7, x0 + w - 3, 5, z0 + d - 2, s.roof);
        c.set(x0 + w - 5, 1, z0 + d - 4, B.HOPPER); c.set(x0 + w - 7, 1, z0 + d - 4, B.BARREL);
        truck(c, x0 + 2, z0 + d + 1, B.CW, B.CR, true); truck(c, x0 + 8, z0 + d + 1, B.CW, B.CR, true);
        c.sign(x0 + w / 2, 2, z0 + d - 1, S, Blocks.OAK_WALL_SIGN, "FUEL FARM", "NO SMOKING");
    }

    // ------------------------------------------------------------------ helipad
    static void helipadRound(Ctx x, int cx, int cz, int r) {
        Canvas c = x.c;
        c.cyl(cx, cz, r + 0.5, 0, 0, B.CG);
        c.tube(cx, cz, r - 0.5, 0, 0, B.CY);
        c.tube(cx, cz, r + 0.4, 0, 0, B.CBK);
        hMark(c, cx, cz, r / 2 + 1, B.CW);
        for (int k = 0; k < 8; k++) { double a = k * Math.PI / 4; c.set(cx + (int) Math.round(Math.cos(a) * (r + 1.6)), 0, cz + (int) Math.round(Math.sin(a) * (r + 1.6)), B.SEA_LANTERN); }
        // windsock
        int wx = cx + r + 3, wz = cz - r;
        c.fill(wx, 1, wz, wx, 7, wz, B.IRON_BARS);
        for (int i = 1; i <= 4; i++) c.set(wx + i, 7, wz, i % 2 == 0 ? B.WHITE_WOOL : B.ORANGE_WOOL);
        c.set(wx + 1, 6, wz, B.AIR);
    }

    // ------------------------------------------------------------------ guard tower
    static void guardTower(Ctx x, int x0, int z0, int h) {
        Canvas c = x.c; Sty s = x.s;
        for (int cx : new int[]{x0, x0 + 3}) for (int cz : new int[]{z0, z0 + 3}) c.fill(cx, 1, cz, cx, h, cz, s.post);
        for (int y = 3; y < h; y += 3) { c.fill(x0 + 1, y, z0, x0 + 2, y, z0, B.IRON_BARS); c.fill(x0 + 1, y, z0 + 3, x0 + 2, y, z0 + 3, B.IRON_BARS); c.fill(x0, y, z0 + 1, x0, y, z0 + 2, B.IRON_BARS); c.fill(x0 + 3, y, z0 + 1, x0 + 3, y, z0 + 2, B.IRON_BARS); }
        c.fill(x0 - 1, h, z0 - 1, x0 + 4, h, z0 + 4, s.trim);
        c.walls(x0 - 1, h + 1, z0 - 1, x0 + 4, h + 1, z0 + 4, B.IRON_BARS);
        c.walls(x0, h + 1, z0, x0 + 3, h + 3, z0 + 3, s.wall);
        for (int i = 1; i <= 2; i++) { c.set(x0 + i, h + 2, z0, s.pane); c.set(x0 + i, h + 2, z0 + 3, s.pane); c.set(x0, h + 2, z0 + i, s.pane); c.set(x0 + 3, h + 2, z0 + i, s.pane); }
        c.fill(x0 - 1, h + 4, z0 - 1, x0 + 4, h + 4, z0 + 4, s.roof);
        c.set(x0 + 1, h + 3, z0 + 1, B.LANTERN.setValue(LanternBlock.HANGING, true));
        c.set(x0 + 2, h + 5, z0 + 2, B.LANTERN); c.set(x0 + 2, h + 5, z0 + 1, B.END_ROD);
        c.clear(x0 + 1, h + 1, z0 + 3, x0 + 1, h + 2, z0 + 3); // doorway to the walkway
        c.fill(x0 + 1, h + 1, z0 + 3, x0 + 1, h + 1, z0 + 3, B.AIR);
        c.ladder(x0 + 1, 1, h, z0 + 4, N);
        c.fill(x0 - 1, 1, z0 + 4, x0 + 4, 1, z0 + 5, s.crate);
        x.floodLamp(x0 - 1, h + 4, z0 - 1); x.floodLamp(x0 + 4, h + 4, z0 + 4);
        c.set(x0 + 4, h + 3, z0 - 1, B.AIR);
    }

    // ------------------------------------------------------------------ fence
    static void fence(Ctx x, int x1, int z1, int x2, int z2, int gapX1, int gapX2) {
        Canvas c = x.c; Sty s = x.s;
        for (int xx = x1; xx <= x2; xx++) for (int zz : new int[]{z1, z2}) {
            if (zz == z2 && xx >= gapX1 && xx <= gapX2) continue;
            boolean post = (xx - x1) % 5 == 0;
            c.fill(xx, 1, zz, xx, post ? 4 : 3, zz, post ? s.post : B.IRON_BARS);
            if (!post) c.set(xx, 4, zz, B.IRON_BARS);
            c.set(xx, 0, zz, B.CG);
        }
        for (int zz = z1; zz <= z2; zz++) for (int xx : new int[]{x1, x2}) {
            boolean post = (zz - z1) % 5 == 0;
            c.fill(xx, 1, zz, xx, post ? 4 : 3, zz, post ? s.post : B.IRON_BARS);
            if (!post) c.set(xx, 4, zz, B.IRON_BARS);
            c.set(xx, 0, zz, B.CG);
        }
    }

    // ------------------------------------------------------------------ gate checkpoint
    static void gate(Ctx x, int gx1, int gx2, int z, boolean close) {
        Canvas c = x.c; Sty s = x.s;
        int mid = (gx1 + gx2) / 2;
        for (int side : new int[]{-1, 1}) {
            int bx = side < 0 ? gx1 - 4 : gx2 + 2;
            c.fill(bx - 1, 0, z - 4, bx + 3, 0, z + 1, s.apron);
            c.room(bx, 0, z - 3, bx + 2, 4, z, s.wall);
            c.fill(bx, 0, z - 3, bx + 2, 0, z, B.DEEP_P);
            c.fill(bx - 1, 5, z - 4, bx + 3, 5, z + 1, s.roof);
            for (int i = 0; i < 3; i++) c.set(bx + (side < 0 ? 2 : 0), 2 + (i == 2 ? 0 : 0), z - 2 + i, B.LB_PANE);
            c.fill(bx + (side < 0 ? 2 : 0), 3, z - 3, bx + (side < 0 ? 2 : 0), 3, z, B.LB_PANE);
            c.clear(bx + (side < 0 ? 0 : 2), 1, z - 2, bx + (side < 0 ? 0 : 2), 2, z - 2);
            c.set(bx + 1, 1, z - 2, B.CRAFTING); c.set(bx + 1, 2, z - 2, B.LANTERN.setValue(LanternBlock.HANGING, false));
            x.alarmLamp(bx + 1, 6, z - 2);
            c.fill(bx - 1, 1, z - 5, bx + 3, 1, z - 5, B.CY); // curb stripe
        }
        for (int xx = gx1; xx <= gx2; xx++) { c.set(xx, 0, z - 2, B.CW); c.set(xx, 0, z - 6, B.CY); }
        // barrier arm: post at the west side, arm closes across the road
        c.fill(gx1 - 1, 1, z - 5, gx1 - 1, 2, z - 5, B.CBK);
        x.gateArm(gx1, z - 5, gx2 - gx1 + 1, 3);
        c.fill(gx1 - 1, 1, z - 5, gx1 - 1, 1, z - 5, B.CBK);
        // jersey barriers + sign
        for (int i = 0; i < 3; i++) { c.fill(gx1 + 1 + i * 2, 1, z - 9, gx1 + 1 + i * 2, 1, z - 9, B.CLG); c.fill(gx1 + 2 + i * 2, 1, z - 12, gx1 + 2 + i * 2, 1, z - 12, B.CLG); }
        c.fill(gx1 - 2, 1, z - 14, gx1 - 2, 3, z - 14, B.IRON_BARS); c.fill(gx2 + 2, 1, z - 14, gx2 + 2, 3, z - 14, B.IRON_BARS);
        c.sign(gx1 - 2, 3, z - 13, S, Blocks.OAK_WALL_SIGN, "MILITARY AIRBASE", "HALT - AUTHORISED", "PERSONNEL ONLY");
        c.fill(gx1 - 2, 4, z - 14, gx1 - 2, 4, z - 14, B.IRON_BARS);
    }

    // ------------------------------------------------------------------ barracks hall
    static void hall(Ctx x, int x0, int z0, int w, int d, int h) {
        Canvas c = x.c; Sty s = x.s;
        c.fill(x0 - 1, 0, z0 - 1, x0 + w, 0, z0 + d, B.CG);
        c.room(x0, 0, z0, x0 + w - 1, h, z0 + d - 1, s.wall);
        c.fill(x0 + 1, 0, z0 + 1, x0 + w - 2, 0, z0 + d - 2, B.DEEP_P);
        c.walls(x0, 1, z0, x0 + w - 1, 1, z0 + d - 1, s.wall2);
        for (int i = x0; i < x0 + w; i += 4) { c.fill(i, 1, z0, i, h, z0, s.trim); c.fill(i, 1, z0 + d - 1, i, h, z0 + d - 1, s.trim); }
        c.fill(x0 + w - 1, 1, z0, x0 + w - 1, h, z0, s.trim); c.fill(x0 + w - 1, 1, z0 + d - 1, x0 + w - 1, h, z0 + d - 1, s.trim);
        for (int i = x0 + 1; i < x0 + w - 1; i++) if ((i - x0) % 4 != 0) { c.fill(i, 3, z0, i, 4, z0, s.pane); c.fill(i, 3, z0 + d - 1, i, 4, z0 + d - 1, s.pane); }
        int mz = z0 + d / 2;
        c.clear(x0, 1, mz, x0, 2, mz); c.door(x0, 1, mz, s.door, W);
        for (int i = x0 + 3; i < x0 + w - 3; i += 4) {
            bed(c, i, 1, z0 + 1, S, Blocks.GRAY_BED); bed(c, i, 1, z0 + d - 2, N, Blocks.GRAY_BED);
            c.set(i + 1, 1, z0 + 1, B.BARREL.setValue(BarrelBlock.FACING, Direction.UP)); c.set(i + 1, 1, z0 + d - 2, B.BARREL.setValue(BarrelBlock.FACING, Direction.UP));
            c.set(i, 4, z0 + 1, B.LANTERN.setValue(LanternBlock.HANGING, true)); c.set(i, 4, z0 + d - 2, B.LANTERN.setValue(LanternBlock.HANGING, true));
        }
        gable(c, x0, z0, x0 + w - 1, z0 + d - 1, h + 1, s.roofStair, s.roof, s.wall, true);
        c.set(x0 - 1, 2, mz + 1, B.LANTERN);
    }

    // ------------------------------------------------------------------ vehicle bay (open shed)
    static void vehicleBay(Ctx x, int x0, int z0, int w, int d) {
        Canvas c = x.c; Sty s = x.s;
        c.fill(x0, 0, z0, x0 + w - 1, 0, z0 + d - 1, B.CG);
        c.fillPick(x0 + 1, 0, z0 + 1, x0 + w - 2, 0, z0 + d - 2, B.CG, B.AND_P);
        for (int cx : new int[]{x0, x0 + w - 1}) for (int cz : new int[]{z0, z0 + d - 1}) c.fill(cx, 1, cz, cx, 5, cz, s.post);
        c.fill(x0, 6, z0, x0 + w - 1, 6, z0 + d - 1, s.roof);
        c.walls(x0, 7, z0, x0 + w - 1, 7, z0 + d - 1, s.trim);
        c.fill(x0, 1, z0 + d - 1, x0 + w - 1, 4, z0 + d - 1, s.wall2);
        c.set(x0 + w / 2, 5, z0 + 1, B.LANTERN.setValue(LanternBlock.HANGING, true));
        c.fill(x0 + 1, 0, z0, x0 + w - 2, 0, z0, B.CY);
        if (s.camo) for (int i = 0; i < w; i++) for (int z = 0; z < d; z++) if (c.hash(x0 + i, 5, z0 + z) % 2 == 0) c.set(x0 + i, 8, z0 + z, b(Blocks.OAK_LEAVES).setValue(LeavesBlock.PERSISTENT, true));
    }

    // ------------------------------------------------------------------ HQ with flag
    static void hq(Ctx x, int x0, int z0, int w, int d) {
        Canvas c = x.c; Sty s = x.s;
        c.fill(x0 - 2, 0, z0 - 2, x0 + w + 1, 0, z0 + d + 3, s.apron);
        c.room(x0, 0, z0, x0 + w - 1, 11, z0 + d - 1, s.wall);
        c.fill(x0 + 1, 0, z0 + 1, x0 + w - 2, 0, z0 + d - 2, B.DEEP_P); c.fill(x0 + 1, 5, z0 + 1, x0 + w - 2, 5, z0 + d - 2, s.wall2);
        c.walls(x0, 1, z0, x0 + w - 1, 1, z0 + d - 1, s.wall2);
        for (int i = x0; i < x0 + w; i += 5) { c.fill(i, 1, z0, i, 11, z0, s.trim); c.fill(i, 1, z0 + d - 1, i, 11, z0 + d - 1, s.trim); }
        for (int i = x0 + 1; i < x0 + w - 1; i++) if ((i - x0) % 5 != 0) for (int y : new int[]{3, 8}) { c.fill(i, y, z0 + d - 1, i, y + 1, z0 + d - 1, s.pane); c.fill(i, y, z0, i, y + 1, z0, s.pane); }
        int mx = x0 + w / 2;
        c.clear(mx, 1, z0 + d - 1, mx + 1, 3, z0 + d - 1); c.door(mx, 1, z0 + d - 1, s.door, S); c.door(mx + 1, 1, z0 + d - 1, s.door, S);
        c.fill(x0 - 1, 12, z0 - 1, x0 + w, 12, z0 + d, s.trim); c.walls(x0 - 1, 13, z0 - 1, x0 + w, 13, z0 + d, s.wall2);
        // portico
        for (int i : new int[]{mx - 3, mx + 4}) c.fill(i, 1, z0 + d + 1, i, 5, z0 + d + 1, s.trim);
        c.fill(mx - 4, 6, z0 + d - 1, mx + 5, 6, z0 + d + 2, s.trim);
        for (int i = x0 + 3; i < x0 + w - 3; i += 4) { c.set(i, 1, z0 + 2, B.LECTERN); c.set(i, 2, z0 + 2, B.LANTERN); c.set(i, 6, z0 + 2, B.CRAFTING); c.set(i, 7, z0 + 2, B.LANTERN); }
        c.fill(mx - 1, 1, z0 + 4, mx + 2, 1, z0 + 4, B.CRAFTING);
        c.fill(mx, 1, z0 + 5, mx + 1, 1, z0 + d - 3, b(Blocks.RED_CARPET));
        c.ladder(x0 + 1, 1, 5, z0 + 1, E);
        // roof flagpole with flag + map room banner
        flagpole(c, x0 + 3, z0 + 3, 12); c.fill(x0 + 3, 13, z0 + 3, x0 + 3, 20, z0 + 3, B.IRON_BARS);
        flag(c, x0 + 4, 20, z0 + 3, 8, 5, s.flagA, s.flagB, true, 3);
        c.sign(mx, 5, z0 + d + 2, S, Blocks.OAK_WALL_SIGN, "AIR BASE", "COMMAND");
    }
    // ------------------------------------------------------------------ tents
    static void tent(Ctx x, int x0, int z0, int w, int d, BlockState a, BlockState bb) {
        Canvas c = x.c;
        c.fill(x0, 0, z0, x0 + w - 1, 0, z0 + d - 1, B.COARSE);
        int half = (w + 1) / 2;
        for (int k = 0; k < half; k++) for (int z = z0; z < z0 + d; z++) {
            BlockState m = ((z - z0) / 2 & 1) == 0 ? a : bb;
            c.set(x0 + k, 1 + k, z, m); c.set(x0 + w - 1 - k, 1 + k, z, m);
            if (k > 0 && k < half - 1 && false) c.set(x0 + k, k, z, B.AIR);
        }
        c.fill(x0 + 1, 1, z0, x0 + w - 2, half - 1, z0, B.AIR); c.fill(x0 + 1, 1, z0 + d - 1, x0 + w - 2, half - 1, z0 + d - 1, B.AIR);
        for (int k = 1; k < half - 1; k++) { c.fill(x0 + k + 1, 1, z0 + 1, x0 + w - 2 - k, k, z0 + d - 2, B.AIR); }
        c.fill(x0 + 1, 1, z0 + 1, x0 + w - 2, 1, z0 + d - 2, B.AIR);
        bed(c, x0 + 1, 1, z0 + 1, S, Blocks.GRAY_BED); if (w > 4) bed(c, x0 + w - 2, 1, z0 + 1, S, Blocks.GRAY_BED);
        c.set(x0 + w / 2, 1, z0 + d - 2, B.LANTERN); c.set(x0 + w / 2, 1, z0 + 2, B.BARREL);
    }
    static void sandRing(Canvas c, int cx, int cz, int r, int h, BlockState a, BlockState bb) {
        c.shape(cx - r - 1, 1, cz - r - 1, cx + r + 1, h, cz + r + 1, (xx, y, zz) -> { double d = Canvas.dist(xx - cx, zz - cz); return d <= r + 0.5 && d > r - 1.0 ? (((xx + zz + y) & 1) == 0 ? a : bb) : null; });
    }
    static void sandRow(Canvas c, int x1, int z1, int x2, int z2, int h, BlockState a, BlockState bb) { c.shape(x1, 1, z1, x2, h, z2, (xx, y, zz) -> ((xx + zz + y) & 1) == 0 ? a : bb); }
    /** Concrete + sandbag gun pit; the block entity gun sits in the middle. */
    static void gunPit(Ctx x, int cx, int cz, boolean sam) {
        Canvas c = x.c; Sty s = x.s;
        int r = sam ? 9 : 4;
        c.cyl(cx, cz, r + 0.5, 0, 0, B.CG); c.cyl(cx, cz, r - 1, 0, 0, B.CLG);
        sandRing(c, cx, cz, r, 2, s.hesco1, s.hesco2);
        c.cyl(cx, cz, r - 1.5, 1, 4, B.AIR);
        c.set(cx, 1, cz, (sam ? Mil.SAM : Mil.AA).get().defaultBlockState());
        // ammo crates + gunner
        c.set(cx - r + 2, 1, cz + 1, s.crate); c.set(cx - r + 2, 1, cz + 2, B.BARREL.setValue(BarrelBlock.FACING, Direction.UP)); c.set(cx + r - 2, 1, cz - 1, B.CHEST.setValue(ChestBlock.FACING, W));
        x.floodLamp(cx + r, 3, cz + r); c.fill(cx + r, 1, cz + r, cx + r, 2, cz + r, B.IRON_BARS);
        c.set(cx, 0, cz - r - 2, B.CY);
        x.soldier(cx + 2, 1, cz + 1, "private");
    }
    static void antennaMast(Ctx x, int mx, int mz, int h) {
        Canvas c = x.c;
        for (int y = 1; y <= h; y++) { c.set(mx, y, mz, B.IRON_BARS); if (y % 4 == 0) { c.set(mx - 1, y, mz, B.CHAIN.setValue(ChainBlock.AXIS, Direction.Axis.X)); c.set(mx + 1, y, mz, B.CHAIN.setValue(ChainBlock.AXIS, Direction.Axis.X)); } }
        c.fill(mx - 1, 1, mz - 1, mx + 1, 1, mz + 1, B.CG);
        for (int y = 8; y <= h; y += 8) { c.fill(mx - 2, y, mz, mx + 2, y, mz, B.IRON_BARS); c.fill(mx, y, mz - 2, mx, y, mz + 2, B.IRON_BARS); }
        c.set(mx, h + 1, mz, B.LIGHTNING_ROD); x.alarmLamp(mx, h + 2, mz);
    }
}
