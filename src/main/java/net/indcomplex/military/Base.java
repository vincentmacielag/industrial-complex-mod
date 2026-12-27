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

/** The nation air base: 180 x 120 local blocks, gate on the +z edge, runway along x. y=0 is the surface layer. */
final class Base {
    private Base() {}
    static final int W = 300, D = 200;

    static void build(Ctx x) {
        Canvas c = x.c; Sty s = x.s; String n = x.nation;
        String[] frames = net.indcomplex.factions.FactionDoctrine.airframes(n);
        boolean stealth = frames.length > 0 && net.indcomplex.factions.FactionDoctrine.isStealthAirframe(frames[0]);
        // ---- ground prep in strips (spreads the work over ticks)
        for (int x0 = 0; x0 < W; x0 += 25) { int xa = x0, xb = Math.min(W - 1, x0 + 24); x.step(() -> { c.foundation(xa, 0, xb, D - 1, s.stilts ? B.MUD_BR : B.DIRT, 40); c.fillPick(xa, 0, 0, xb, 0, D - 1, s.ground); }); }
        x.step(() -> skirt(x));
        // ---- runway 30 x 230 with shoulders, markings, lights
        x.step(() -> {
            c.fillPick(28, 0, 18, 261, 0, 51, B.CLG, B.CLG, B.CLG, B.CG);
            c.fillPick(30, 0, 20, 259, 0, 49, B.CBK, B.CBK, B.CBK, B.CBK, B.CBK, B.CBK, B.CBK, B.CG);
            c.fill(32, 0, 20, 257, 0, 20, B.CW); c.fill(32, 0, 49, 257, 0, 49, B.CW);
            for (int xx = 50; xx <= 238; xx += 16) c.fill(xx, 0, 34, xx + 7, 0, 35, B.CW);
            for (int z = 22; z <= 47; z += 2) { c.fill(31, 0, z, 38, 0, z, B.CW); c.fill(251, 0, z, 258, 0, z, B.CW); }
            digits(c, 44, 28, "09", false, B.CW); digits(c, 245, 41, "27", true, B.CW);
            for (int xx = 30; xx <= 259; xx += 5) { c.set(xx, 0, 19, xx < 45 || xx > 245 ? B.OCHRE : B.SEA_LANTERN); c.set(xx, 0, 50, xx < 45 || xx > 245 ? B.OCHRE : B.SEA_LANTERN); }
            for (int z = 20; z <= 49; z += 3) { c.set(29, 0, z, B.REDSTONE_LAMP); c.set(260, 0, z, B.SHROOM); }
            // taxiway (16 wide) + 16-wide connectors + yellow centre line
            c.fillPick(14, 0, 58, 290, 0, 73, B.CG, B.CG, B.CG, B.CLG);
            c.fill(14, 0, 65, 290, 0, 65, B.CY);
            for (int cx : new int[]{60, 150, 235}) { c.fillPick(cx, 0, 52, cx + 15, 0, 57, B.CG, B.CG, B.CLG); c.fill(cx + 7, 0, 52, cx + 7, 0, 57, B.CY); }
            // apron (hangars + helipads) and the main road south
            c.fillPick(14, 0, 74, 290, 0, 111, s.apron, s.apron, s.apron, B.CLG);
            c.fillPick(14, 0, 112, 290, 0, 142, s.apron, s.apron, B.CLG);
            c.fillPick(140, 0, 143, 150, 0, 196, B.CG, B.CG, B.AND_P);
            for (int z = 144; z < 196; z += 6) c.fill(145, 0, z, 145, 0, z + 2, B.CW);
            for (int xx = 20; xx < 130; xx += 6) c.set(xx, 0, 112, B.CY);
            for (int[] spot : new int[][]{{40, 92}, {77, 92}}) c.tube(spot[0], spot[1], 11.5, 0, 0, B.CY);
        });
        // ---- hangars (30 x 30, door 24 x 10)
        x.step(() -> { hangar(x, 26, 112, 30, 30, 16); sign(c, 41, 13, 111, Direction.NORTH, "HANGAR 1"); });
        x.step(() -> { hangar(x, 62, 112, 30, 30, 16); sign(c, 77, 13, 111, Direction.NORTH, "HANGAR 2"); });
        x.step(() -> { hangar(x, 98, 112, 30, 30, 16); sign(c, 113, 13, 111, Direction.NORTH, stealth ? "HANGAR 3 - RESTRICTED" : "HANGAR 3"); });
        // ---- east airfield: tower, pads, radar, fuel, defence
        x.step(() -> tower(x, 156, 78));
        x.step(() -> { helipad(x, 182, 95, 24, 24); helipad(x, 206, 95, 24, 24); helipad(x, 250, 95, 34, 24); });
        x.step(() -> radar(x, 12, 6));
        x.step(() -> {
            var pump = net.indcomplex.vehicles2.Vehicles2.FUEL_PUMP.get().defaultBlockState().setValue(net.indcomplex.vehicles2.FuelPumpBlock.AVIATION, true).setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH);
            var crate = net.indcomplex.vehicles2.Vehicles2.AMMO_CRATE.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH);
            for (int px : new int[]{58, 188, 240}) { c.set(px, 1, 80, pump); c.set(px - 4, 1, 80, crate); c.set(px + 4, 1, 80, crate); }
            c.set(150, 1, 90, crate); c.set(152, 1, 90, crate);
        });
        x.step(() -> fuelFarm(x, 170, 3, 52, 12));
        x.step(() -> { gunPit(x, 100, 10, false); gunPit(x, 228, 10, false); gunPit(x, 278, 40, true); gunPit(x, 14, 40, true); });
        // 043: bloc-appropriate modern air defense pads (Western Patriot+CRAM+Valemont Laser; Eastern Stolb+AA/Bofors ZERO lasers; Middle regional mix)
        x.step(() -> {
            // Paved SAM & radar pads north of runway (x = 50..88, z = 4..16)
            c.fillPick(48, 0, 4, 88, 0, 16, B.CG, B.CG, B.CLG);
            c.walls(48, 0, 4, 88, 0, 16, B.CY);
            c.finish();
            boolean west = net.indcomplex.factions.FactionDoctrine.isWestern(n);
            boolean east = net.indcomplex.factions.FactionDoctrine.isEastern(n);
            boolean laser = net.indcomplex.factions.FactionDoctrine.usesLaserSentry(n);
            Direction face = c.rot.rotate(Direction.NORTH);
            net.minecraft.core.BlockPos radarOrigin = padOrigin(x, 54, 5, 56, 14, 1);
            net.minecraft.core.BlockPos samOrigin = padOrigin(x, 68, 5, 70, 15, 1);
            if (west) {
                net.indcomplex.airdef.AirDefServer.placeNationUnit(x.lv, radarOrigin, face, net.indcomplex.airdef.AirDefBlocks.ARRAY.get(), n);
                net.indcomplex.airdef.AirDefServer.placeNationUnit(x.lv, samOrigin, face, net.indcomplex.airdef.AirDefBlocks.BATTERY.get(), n);
                placeBaseSentry(x, 100, 1, 10, net.indcomplex.sentry.Sentry.CRAM.get(), face, n, false);
                placeBaseSentry(x, 228, 1, 10, net.indcomplex.sentry.Sentry.CRAM.get(), face, n, false);
                if (laser) {
                    placeBaseSentry(x, 145, 1, 55, net.indcomplex.sentry.Sentry.CRAM.get(), face, n, true);
                    placeBaseSentry(x, 272, 1, 80, net.indcomplex.sentry.Sentry.CRAM.get(), face, n, true);
                }
            } else if (east) {
                // Strictly ZERO lasers on Eastern bases: Stolb SAM + Stolb Radar + Bofors AA
                net.indcomplex.airdef.AirDefServer.placeNationUnit(x.lv, radarOrigin, face, net.indcomplex.airdef.AirDefBlocks.STOLB_RADAR.get(), n);
                net.indcomplex.airdef.AirDefServer.placeNationUnit(x.lv, samOrigin, face, net.indcomplex.airdef.AirDefBlocks.STOLB.get(), n);
                placeBaseSentry(x, 100, 1, 10, net.indcomplex.sentry.Sentry.BOFORS.get(), face, n, false);
                placeBaseSentry(x, 228, 1, 10, net.indcomplex.sentry.Sentry.BOFORS.get(), face, n, false);
            } else {
                // Middle / regional mix: Bofors AA + conventional SAM/AA pits, ZERO lasers
                placeBaseSentry(x, 100, 1, 10, net.indcomplex.sentry.Sentry.BOFORS.get(), face, n, false);
                placeBaseSentry(x, 228, 1, 10, net.indcomplex.sentry.Sentry.BOFORS.get(), face, n, false);
            }
        });
        x.step(() -> { for (int xx : new int[]{40, 90, 135, 185, 235, 280}) floodPole(x, xx, 75, 10); for (int xx : new int[]{40, 120, 200, 270}) floodPole(x, xx, 14, 9);
            for (int xx = 40; xx < 280; xx += 30) lamp(c, s, xx, 56, 3); });
        // ---- compound (south): sub-canvas so the 180-wide layout keeps its own coordinates
        x.step(() -> { Ctx k = x.sub(27, 76, 180, 124); compound(k, stealth); k.c.finish(); });
        x.step(() -> {
            fence(x, 2, 2, 297, 197, 140, 150);
            for (int[] t : new int[][]{{0, 0}, {294, 0}, {0, 194}, {294, 194}, {150, 0}, {0, 100}, {294, 100}, {70, 194}, {220, 194}, {294, 150}, {0, 150}}) guardTower(x, t[0], t[1], 9);
            gate(x, 140, 150, 197, false);
            x.soldiers(1, "private", 137, 190, 153, 190, 145, 190);
            x.soldier(145, 1, 186, "sergeant");
            for (int[] t : new int[][]{{0, 0}, {294, 0}, {0, 194}, {294, 194}, {150, 0}, {0, 100}, {294, 100}}) x.soldier(t[0] + 1, 10, t[1] + 1, "private");
        });
        x.step(() -> {
            String primaryFighter = frames.length > 2 ? frames[frames.length - 2] : frames[0];
            String lightFighter = frames[frames.length - 1];
            x.vehicle(40, 1, 92, aircraftSlot(primaryFighter), false, 180);
            x.vehicle(77, 1, 92, aircraftSlot(lightFighter), false, 180);
            x.vehicle(182, 1, 95, "attack_helicopter", false, 90); x.vehicle(206, 1, 95, "transport_helicopter", false, 90);
            x.vehicle(250, 1, 95, "heavy_lift_helicopter", false, 90);
            if (stealth) {
                x.vehicle(113, 1, 128, aircraftSlot(frames[0]), false, 180);
                if (frames.length >= 4) x.vehicle(40, 1, 128, aircraftSlot(frames[1]), false, 180);   // Valemont: F-22 + F-35 + F-15 + F-16
            }
            x.soldier(48, 1, 90, "pilot"); x.soldier(84, 1, 90, "pilot"); x.soldier(195, 1, 108, "pilot");
            x.site.groundSpawn = x.at(145, 1, 170); x.site.airSpawn = x.at(225, 1, 123);
        });
    }

    private static String aircraftSlot(String airframeId) {
        String baseType = net.indcomplex.factions.FactionDoctrine.isStealthAirframe(airframeId) ? "stealth_jet" : "fighter_jet";
        return baseType + ":" + airframeId;
    }

    private static net.minecraft.core.BlockPos padOrigin(Ctx x, int lx0, int lz0, int lx1, int lz1, int ly) {
        net.minecraft.core.BlockPos a = x.at(lx0, ly, lz0), b = x.at(lx1, ly, lz1);
        return new net.minecraft.core.BlockPos(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()));
    }

    private static void placeBaseSentry(Ctx x, int lx, int ly, int lz, net.minecraft.world.level.block.Block blk, Direction facing, String nation, boolean laser) {
        net.minecraft.core.BlockPos p = x.at(lx, ly, lz);
        if (net.indcomplex.command.Site.claimAt(x.lv, p.getX(), p.getZ()) != null) return;
        x.lv.setBlock(p, blk.defaultBlockState(), 3);
        if (x.lv.getBlockEntity(p) instanceof net.indcomplex.sentry.SentryBE be) {
            be.installNation(nation, facing, laser);
        }
    }

    static void compound(Ctx x, boolean stealth) {
        Canvas c = x.c; Sty s = x.s;
        // roads + paving
        c.fillPick(113, 0, 36, 123, 0, 116, B.CG, B.CG, B.AND_P);
        for (int z = 38; z < 116; z += 6) c.fill(118, 0, z, 118, 0, z + 2, B.CW);
        c.fillPick(6, 0, 74, 114, 0, 113, B.COARSE, B.GRAVEL, B.GRAVEL, B.CG);
        c.fill(60, 0, 72, 120, 0, 73, B.CG); c.fill(6, 0, 72, 60, 0, 73, B.CG);
        c.fillPick(121, 0, 74, 176, 0, 113, B.CG, B.CG, B.CLG, B.COARSE);
        // motor pool: two rows of open bays
        for (int i = 0; i < 5; i++) { vehicleBay(x, 6 + i * 10, 76, 9, 12); vehicleBay(x, 6 + i * 10, 92, 9, 12); }
        c.fill(6, 0, 89, 56, 0, 91, B.CG);
        String[] r1 = {"tank", "tank", "apc", "apc", "apc"}, r2 = {"apc", "apc", "pickup_truck", "apc", "tank"};
        for (int i = 0; i < 5; i++) { x.vehicle(10 + i * 10, 1, 81, r1[i], false, 180); x.vehicle(10 + i * 10, 1, 97, r2[i], false, 180); }
        x.vehicle(30, 1, 109, "apc", true, 270); x.vehicle(45, 1, 109, "tank", true, 270);
        c.sign(30, 3, 76, N, Blocks.OAK_WALL_SIGN, "MOTOR POOL"); 
        // barracks
        for (int i = 0; i < 3; i++) hall(x, 62, 76 + i * 10, 25, 7, 5);
        x.soldiers(1, "private", 66, 84, 80, 94, 66, 104);
        c.sign(64, 3, 75, N, Blocks.OAK_WALL_SIGN, "BARRACKS");
        // utilities: water tower, generator shed, ammo bunkers
        int wx = 96, wz = 80;
        for (int cx : new int[]{wx - 2, wx + 2}) for (int cz : new int[]{wz - 2, wz + 2}) c.fill(cx, 1, cz, cx, 9, cz, B.IRON);
        for (int y = 3; y <= 8; y += 5) { c.fill(wx - 2, y, wz - 2, wx + 2, y, wz - 2, B.IRON_BARS); c.fill(wx - 2, y, wz + 2, wx + 2, y, wz + 2, B.IRON_BARS); }
        c.cyl(wx, wz, 3.4, 10, 10, B.CG); c.tubeFn(wx, wz, 3.4, 11, 14, (xx, y, zz) -> y == 12 ? s.trim : B.CLG); c.dome(wx, 15, wz, 2.8, B.CLG); c.set(wx, 18, wz, B.LIGHTNING_ROD);
        c.cyl(wx, wz, 3.4, 0, 0, B.CG);
        c.room(104, 0, 76, 111, 4, 82, s.wall2); c.fill(104, 0, 76, 111, 0, 82, B.DEEP_P); c.fill(103, 5, 75, 112, 5, 83, s.roof);
        c.clear(107, 1, 82, 107, 2, 82); c.door(107, 1, 82, s.door, S);
        c.set(105, 1, 78, B.BLAST_FURNACE); c.set(105, 1, 80, B.BLAST_FURNACE); c.set(110, 1, 78, B.COMPARATOR);
        c.fill(106, 6, 79, 106, 9, 79, B.IRON_BARS);
        for (int bx : new int[]{90, 102}) {
            c.fill(bx - 1, 0, 100, bx + 9, 0, 112, B.CG);
            c.room(bx, 0, 101, bx + 8, 4, 111, s.wall2);
            for (int xx = bx; xx <= bx + 8; xx++) for (int z = 101; z <= 111; z++) { c.set(xx, 5, z, B.COARSE); }
            c.fill(bx + 1, 5, 102, bx + 7, 5, 110, s.ground[0]); c.fillPick(bx + 1, 5, 102, bx + 7, 5, 110, s.ground);
            c.clear(bx + 3, 1, 101, bx + 5, 3, 101); c.fill(bx + 2, 1, 101, bx + 2, 4, 101, s.trim); c.fill(bx + 6, 1, 101, bx + 6, 4, 101, s.trim);
            c.fill(bx + 3, 1, 101, bx + 5, 3, 101, B.IRON_BARS);
            c.fill(bx + 1, 0, 102, bx + 7, 0, 110, B.DEEP_P);
            for (int i = 0; i < 6; i++) c.set(bx + 1 + i, 1, 108, i % 2 == 0 ? s.crate : B.BARREL); c.set(bx + 4, 3, 107, B.LANTERN);
            c.sign(bx + 4, 4, 100, N, Blocks.OAK_WALL_SIGN, "AMMUNITION");
        }
        // HQ + parade + flag
        hq(x, 124, 76, 26, 16);
        c.fillPick(124, 0, 98, 150, 0, 112, B.CLG, B.CLG, B.CG);
        for (int z = 100; z <= 110; z += 5) c.fill(126, 0, z, 148, 0, z, B.CW);
        flagpole(c, 137, 105, 16); flag(c, 138, 16, 105, 9, 5, s.flagA, s.flagB, true, 3);
        x.alarmLamp(136, 17, 105);
        for (int i = 0; i < 2; i++) for (int j = 0; j < 4; j++) x.soldier(129 + j * 3, 1, 101 + i * 3, "private");
        x.soldier(137, 1, 96, "officer");
        // armory + mess
        c.fill(153, 0, 76, 171, 0, 88, B.CG);
        c.room(154, 0, 77, 170, 5, 87, B.CG); c.fill(155, 0, 78, 169, 0, 86, B.DEEP_P);
        for (int i = 155; i < 170; i += 3) { c.fill(i, 3, 87, i, 4, 87, B.IRON_BARS); }
        c.clear(162, 1, 87, 162, 3, 87); c.fill(161, 1, 87, 161, 4, 87, s.trim); c.fill(163, 1, 87, 163, 4, 87, s.trim); c.door(162, 1, 87, Blocks.IRON_DOOR, S);
        c.fill(153, 6, 76, 171, 6, 88, B.CG); c.walls(153, 7, 76, 171, 7, 88, s.trim);
        for (int i = 156; i < 169; i += 2) { c.set(i, 1, 79, B.CHEST.setValue(ChestBlock.FACING, S)); c.set(i, 1, 85, B.DISPENSER.setValue(DispenserBlock.FACING, N)); c.set(i, 2, 85, B.TARGET); }
        c.set(158, 4, 82, B.LANTERN.setValue(LanternBlock.HANGING, true)); c.set(166, 4, 82, B.LANTERN.setValue(LanternBlock.HANGING, true));
        sandRow(c, 158, 89, 166, 89, 2, s.hesco1, s.hesco2);
        c.sign(162, 5, 88, S, Blocks.OAK_WALL_SIGN, "ARMORY", "ARMED GUARD");
        x.soldiers(1, "private", 160, 90, 165, 90);
        mess(x, 152, 92, 24, 17);
        // lights along the road and apron
        for (int z = 40; z < 114; z += 12) { lamp(c, s, 111, z, 4); lamp(c, s, 125, z, 4); }
        for (int xx : new int[]{70, 110, 140, 170}) floodPole(x, xx, 74, 9);
        // foot patrols (restocked slots)
        x.soldier(118, 1, 70, "sergeant"); x.soldier(119, 1, 60, "private"); x.soldier(60, 1, 71, "private"); x.soldier(100, 1, 72, "private");
        x.soldier(40, 1, 71, "private"); x.soldier(140, 1, 72, "private");
    }

    static void mess(Ctx x, int x0, int z0, int w, int d) {
        Canvas c = x.c; Sty s = x.s;
        c.fill(x0 - 1, 0, z0 - 1, x0 + w, 0, z0 + d, B.CG);
        c.room(x0, 0, z0, x0 + w - 1, 5, z0 + d - 1, s.wall);
        c.fill(x0 + 1, 0, z0 + 1, x0 + w - 2, 0, z0 + d - 2, B.DEEP_P);
        c.walls(x0, 1, z0, x0 + w - 1, 1, z0 + d - 1, s.wall2);
        for (int i = x0; i < x0 + w; i += 4) { c.fill(i, 1, z0, i, 5, z0, s.trim); c.fill(i, 1, z0 + d - 1, i, 5, z0 + d - 1, s.trim); }
        for (int i = x0 + 1; i < x0 + w - 1; i++) if ((i - x0) % 4 != 0) { c.fill(i, 2, z0 + d - 1, i, 3, z0 + d - 1, s.pane); c.fill(i, 2, z0, i, 3, z0, s.pane); }
        int mx = x0 + w / 2; c.clear(mx, 1, z0 + d - 1, mx, 2, z0 + d - 1); c.door(mx, 1, z0 + d - 1, s.door, S);
        for (int zz = z0 + 4; zz < z0 + d - 4; zz += 4) for (int xx = x0 + 3; xx < x0 + w - 3; xx += 5) { table(c, xx, zz); table(c, xx + 1, zz); chair(c, xx, zz - 1, S); chair(c, xx + 1, zz + 1, N); c.set(xx, 3, zz, B.LANTERN.setValue(LanternBlock.HANGING, true)); }
        for (int i = 0; i < 5; i++) { c.set(x0 + 1 + i * 2, 1, z0 + 1, B.FURNACE.setValue(FurnaceBlock.FACING, S)); c.set(x0 + 2 + i * 2, 1, z0 + 1, B.BARREL.setValue(BarrelBlock.FACING, Direction.UP)); }
        c.fill(x0 + w - 5, 1, z0 + 2, x0 + w - 2, 1, z0 + 2, B.CAULDRON == null ? B.AIR : B.CAULDRON);
        gable(c, x0, z0, x0 + w - 1, z0 + d - 1, 6, s.roofStair, s.roof, s.wall, true);
        c.fill(x0 + 3, 7, z0 + 3, x0 + 3, 11, z0 + 3, s.wall2); c.set(x0 + 3, 12, z0 + 3, B.CAMPFIRE);
        c.sign(mx, 4, z0 + d, S, Blocks.OAK_WALL_SIGN, "MESS HALL");
        x.soldier(mx, 1, z0 + d + 2, "private");
    }

    static void skirt(Ctx x) { x.c.skirt(); }
}
