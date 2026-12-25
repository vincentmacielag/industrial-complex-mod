/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.site;

import net.indcomplex.world.Lamps;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;

/** Nuclear, coal, gas. */
final class Plants1 {
    private Plants1() {}

    /** Big pipe along z at x, height cy, from z1 to z2, on support pillars. */
    static void pipeZ(Gx g, int x, int z1, int z2, double cy, double r, Block b) {
        g.hcylZ(z1, z2, cy, x, r, b);
        for (int z = z1 + 2; z <= z2; z += 6) { g.hcylZ(z, z, cy, x, r + 0.9, Blocks.GRAY_CONCRETE); g.fill(x - 1, 1, z, x + 1, (int) (cy - r), z, g.pal.base()); }
    }
    static void pipeX(Gx g, int x1, int x2, int z, double cy, double r, Block b) {
        g.hcylX(x1, x2, cy, z, r, b);
        for (int x = x1 + 2; x <= x2; x += 6) { g.hcylX(x, x, cy, z, r + 0.9, Blocks.GRAY_CONCRETE); g.fill(x, 1, z - 1, x, (int) (cy - r), z + 1, g.pal.base()); }
    }

    /** Containment building: round wall, dome, door at the south, reactor vessel inside. */
    static void containment(Gx g, int cx, int cz, double r, int wallH) {
        Gx.Pal p = g.pal;
        g.cyl(cx, cz, r + 3, 0, 0, p.base());
        g.cyl(cx, cz, r - 1, 0, 0, Blocks.SMOOTH_STONE);
        g.ringT(cx, cz, r, 2.0, 1, wallH, p.wall());
        g.ringT(cx, cz, r + 1.2, 1.2, 1, 3, p.base());
        for (int y = 8; y <= wallH; y += 8) g.ringT(cx, cz, r + 0.4, 1.2, y, y, p.wall2());
        for (int k = 0; k < 12; k++) { double a = k * Math.PI / 6; int x = (int) Math.round(cx + Math.cos(a) * (r + 0.6)), z = (int) Math.round(cz + Math.sin(a) * (r + 0.6)); g.fill(x, 4, z, x, wallH, z, p.wall2()); }
        g.dome(cx, cz, wallH + 1, r, p.wall(), p.wall2());
        // personnel door on the south side
        int dz = (int) Math.round(cz + r);
        for (int dzz = dz - 2; dzz <= dz + 1; dzz++) g.air((int) cx - 1, 1, dzz, (int) cx, 3, dzz);
        g.door((int) cx - 1, 1, dz, Direction.SOUTH, Blocks.SPRUCE_DOOR); g.door((int) cx, 1, dz, Direction.SOUTH, Blocks.SPRUCE_DOOR);
        g.fill((int) cx - 2, 4, dz, (int) cx + 1, 4, dz, p.trim());
        g.fill((int) cx - 2, 0, dz + 1, (int) cx + 1, 0, dz + 3, p.base());
        // inside: reactor vessel with a pool, steam generators, lamps
        g.cyl(cx, cz, 7, 1, 1, Blocks.POLISHED_ANDESITE);
        g.ringT(cx, cz, 6.5, 1.2, 1, 3, p.base());
        g.cyl(cx, cz, 5.5, 1, 2, Blocks.WATER);
        g.cyl(cx, cz, 3.2, 1, 12, Blocks.IRON_BLOCK);
        g.cyl(cx, cz, 3.7, 13, 13, Blocks.GRAY_CONCRETE);
        g.cyl(cx, cz, 2.2, 14, 15, Blocks.IRON_BLOCK);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) g.set((int) cx + i * 2, 16, (int) cz + j * 2, Blocks.LIGHTNING_ROD);
        for (int k = 0; k < 4; k++) { double a = Math.PI / 4 + k * Math.PI / 2; int sx = (int) Math.round(cx + Math.cos(a) * 8.0), sz = (int) Math.round(cz + Math.sin(a) * 8.0); g.cyl(sx, sz, 1.6, 1, 14, Blocks.LIGHT_GRAY_CONCRETE); g.cyl(sx, sz, 1.6, 15, 15, Blocks.IRON_BLOCK); }
        for (int k = 0; k < 8; k++) { double a = k * Math.PI / 4; int x = (int) Math.round(cx + Math.cos(a) * (r - 1.6)), z = (int) Math.round(cz + Math.sin(a) * (r - 1.6)); Direction f = Math.abs(Math.cos(a)) > Math.abs(Math.sin(a)) ? (Math.cos(a) > 0 ? Direction.WEST : Direction.EAST) : (Math.sin(a) > 0 ? Direction.NORTH : Direction.SOUTH); g.set(x, 4, z, Lamps.wall(f)); g.set(x, 10, z, Lamps.wall(f)); g.set(x, 17, z, Lamps.wall(f)); }
        g.set((int) cx, 3, (int) cz + (int) r - 2, Lamps.wall(Direction.NORTH));
        g.steam.add(new int[]{(int) cx, wallH + (int) r + 2, (int) cz, 3});
    }

    // ================================================================ NUCLEAR (144)
    static void nuclear(Gx g, String name) {
        int c = g.c(), S = g.S; Gx.Pal pal = g.pal;
        Common.campus(g, 4, 112);
        // cooling towers
        g.coolingTower(c - 40, 36, 1, 56, 16, 10.5, 11.5, pal.wall(), pal.wall2());
        g.coolingTower(c + 40, 36, 1, 56, 16, 10.5, 11.5, pal.wall(), pal.wall2());
        // cooling water mains, tower south side -> hall
        for (int s = -1; s <= 1; s += 2) { pipeZ(g, c + s * 40 - 1, 54, 89, 4.5, 1.6, Blocks.LIGHT_GRAY_CONCRETE); pipeZ(g, c + s * 40 + 2, 54, 89, 4.5, 1.6, Blocks.LIGHT_GRAY_CONCRETE); }
        // two reactor units and the auxiliary building between them
        containment(g, c - 22, 72, 11.5, 24);
        containment(g, c + 22, 72, 11.5, 24);
        g.room(c - 9, 62, c + 9, 84, 0, 14, pal.wall2(), pal.roof(), Blocks.SMOOTH_STONE);
        g.walls(c - 9, 1, 62, c + 9, 2, 84, pal.base());
        for (int x = c - 8; x <= c + 8; x += 4) for (int z : new int[]{62, 84}) g.fill(x, 3, z, x, 14, z, pal.wall());
        g.windowsSide(c - 8, c + 8, 84, 9, 3, 4, c - 9);
        g.air(c - 1, 1, 84, c, 3, 84); g.door(c - 1, 1, 84, Direction.SOUTH, Blocks.SPRUCE_DOOR); g.door(c, 1, 84, Direction.SOUTH, Blocks.SPRUCE_DOOR);
        g.lampGrid(c - 8, 63, c + 8, 83, 14, 6, true);
        for (int x = c - 6; x <= c + 6; x += 6) { g.set(x, 4, 83, Lamps.wall(Direction.NORTH)); g.set(x, 4, 63, Lamps.wall(Direction.SOUTH)); }
        g.fill(c - 9, 15, 62, c + 9, 15, 84, pal.roof());
        for (int x = c - 9; x <= c + 9; x++) { g.set(x, 16, 62, pal.roofSlab()); g.set(x, 16, 84, pal.roofSlab()); }
        for (int z = 62; z <= 84; z++) { g.set(c - 9, 16, z, pal.roofSlab()); g.set(c + 9, 16, z, pal.roofSlab()); }
        g.chimney(c, 58, 1, 52, 3.0, 2.2, Blocks.WHITE_CONCRETE, Blocks.RED_CONCRETE);
        // turbine hall + train + bay, control block on the east end
        int zc = 99;
        Common.hall(g, c - 48, 90, c + 48, 108, 12, c - 1, "TURBINE HALL");
        Common.train(g, c - 42, zc, new Object[][]{{8, 2.5, Blocks.LIGHT_GRAY_CONCRETE}, {12, 3.5, Blocks.IRON_BLOCK}, {12, 3.5, Blocks.IRON_BLOCK}, {16, 3.5, Blocks.CYAN_TERRACOTTA}, {5, 2.0, Blocks.GRAY_CONCRETE}});
        Common.bay(g, c + 24, c + 48, zc);
        control(g, c + 49, 90, c + 65, 108);
        // casks (scenery), west yard
        casks(g, 6, 56, 28, 86);
        // substation east
        Common.substation(g, c + 44, 56, S - 6, 86);
        // reception, parking, forecourt
        Common.reception(g, c + 9, 119, "TRADE & VISITOR CENTRE");
        parking(g, c - 36, 119, 6);
        g.streetLight(c - 6, 118, Direction.SOUTH);
        gateSigns(g, name);
        g.streetLight(c + 5, 118, Direction.SOUTH);
    }
    static void gateSigns(Gx g, String name) { Common.gate(g, name); }

    /** Control building: operators' room with consoles and a wall of screens, linked to the hall by a door in the hall's east wall. */
    static void control(Gx g, int x1, int z1, int x2, int z2) {
        Gx.Pal pal = g.pal; int h = 6;
        g.room(x1, z1, x2, z2, 0, h, pal.wall(), Blocks.WHITE_CONCRETE, Blocks.POLISHED_ANDESITE);
        g.walls(x1, 1, z1, x2, 2, z2, pal.base());
        g.fill(x1 - 1, h + 2, z1 - 1, x2 + 1, h + 2, z2 + 1, pal.roof());
        for (int x = x1 - 1; x <= x2 + 1; x++) { g.set(x, h + 3, z1 - 1, pal.roofSlab()); g.set(x, h + 3, z2 + 1, pal.roofSlab()); }
        for (int z = z1; z <= z2; z++) { g.set(x1 - 1, h + 3, z, pal.roofSlab()); g.set(x2 + 1, h + 3, z, pal.roofSlab()); }
        for (int x = x1; x <= x2; x++) { g.set(x, h + 1, z1 - 1 + 1, pal.trim()); }
        // windows on the south and east walls
        for (int x = x1 + 2; x <= x2 - 2; x++) if ((x - x1) % 4 != 0) for (int y = 3; y <= 5; y++) g.set(x, y, z2, Blocks.GLASS_PANE);
        for (int z = z1 + 2; z <= z2 - 2; z++) if ((z - z1) % 4 != 0) for (int y = 3; y <= 5; y++) g.set(x2, y, z, Blocks.GLASS_PANE);
        // doors: south (outside) and west (into the hall)
        int dx = (x1 + x2) / 2;
        g.air(dx, 1, z2, dx + 1, 3, z2); g.door(dx, 1, z2, Direction.SOUTH, Blocks.SPRUCE_DOOR); g.door(dx + 1, 1, z2, Direction.SOUTH, Blocks.SPRUCE_DOOR);
        g.fill(dx - 1, 0, z2 + 1, dx + 2, 0, z2 + 3, pal.base());
        g.fill(dx - 1, 4, z2 + 1, dx + 2, 4, z2 + 1, pal.trim());
        g.set(dx - 1, 3, z2 + 1, Lamps.flood(Direction.SOUTH)); g.set(dx + 2, 3, z2 + 1, Lamps.flood(Direction.SOUTH));
        g.board(dx - 4, dx + 5, 8, 9, z2 + 1, Direction.SOUTH, "CONTROL", 3.0f, 0xFFFFFF);
        int dz = (z1 + z2) / 2;
        g.air(x1 - 1, 1, dz, x1, 3, dz);                                 // hall east wall (x1-1) and this wall (x1)
        g.door(x1 - 1, 1, dz, Direction.EAST, Blocks.SPRUCE_DOOR); g.door(x1, 1, dz, Direction.EAST, Blocks.SPRUCE_DOOR);
        // screen wall on the north wall
        for (int x = x1 + 2; x <= x2 - 2; x++) { g.fill(x, 2, z1 + 1, x, 5, z1 + 1, Blocks.BLACK_CONCRETE); }
        Block[] col = {Blocks.LIME_CONCRETE, Blocks.CYAN_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE};
        for (int x = x1 + 3; x <= x2 - 3; x += 3) { g.fill(x, 3, z1 + 1, x + 1, 4, z1 + 1, col[((x - x1) / 3) % 4]); }
        // consoles: two rows facing the screens (dark base, slanted top as stairs)
        for (int row = 0; row < 2; row++) { int z = z1 + 5 + row * 4;
            for (int x = x1 + 3; x <= x2 - 3; x++) { if (x == dx || x == dx + 1) continue; g.set(x, 1, z, Blocks.GRAY_CONCRETE); g.stair(x, 2, z, Blocks.POLISHED_BLACKSTONE_STAIRS, Direction.NORTH, false); }
            for (int x = x1 + 4; x <= x2 - 4; x += 4) g.set(x, 1, z + 1, Blocks.SMOOTH_STONE_SLAB.equals(null) ? Blocks.AIR : Blocks.AIR);
        }
        g.lampGrid(x1 + 1, z1 + 1, x2 - 1, z2 - 1, h, 5, false);
        // operators
        g.people.add(new int[]{x1 + 5, 1, z1 + 6, 1}); g.people.add(new int[]{x1 + 9, 1, z1 + 10, 1});
    }

    static void casks(Gx g, int x1, int z1, int x2, int z2) {
        Gx.Pal pal = g.pal;
        g.fill(x1, 0, z1, x2, 0, z2, Blocks.GRAVEL); g.walls(x1, 0, z1, x2, 0, z2, pal.base());
        g.fenceX(x1, x2, z1, 1); g.fenceX(x1, x2, z2, 1); g.fenceZ(x1, z1, z2, 1); g.fenceZ(x2, z1, z2, 1);
        int gx = (x1 + x2) / 2; g.air(gx - 1, 1, z2, gx + 1, 4, z2); g.fill(gx - 1, 0, z2, gx + 1, 0, z2, pal.base());
        g.fill(x1 + 2, 0, z1 + 2, x2 - 2, 0, z2 - 2, Blocks.SMOOTH_STONE);
        for (int i = 0; i < 3; i++) for (int j = 0; j < 4; j++) { int cx = x1 + 5 + i * 6, cz = z1 + 5 + j * 6; g.cyl(cx, cz, 1.6, 1, 5, Blocks.LIGHT_GRAY_CONCRETE); g.cyl(cx, cz, 1.6, 6, 6, Blocks.IRON_BLOCK); g.set(cx, 7, cz, Blocks.LIGHTNING_ROD); g.cyl(cx, cz, 1.9, 1, 1, Blocks.GRAY_CONCRETE); g.set(cx, 3, cz - 2, Blocks.AIR); }
        g.sign(gx - 3, 2, z2, Direction.SOUTH, "DRY CASK STORE", "sealed fuel casks", "no entry"); g.flood(x1 + 1, 4, z1 + 1, Direction.SOUTH); g.flood(x2 - 1, 4, z1 + 1, Direction.SOUTH); g.flood(x1 + 1, 4, z2 - 1, Direction.SOUTH); g.flood(x2 - 1, 4, z2 - 1, Direction.SOUTH);
        g.streetLight(gx + 3, z1 + 12, Direction.SOUTH);
    }

    /** Parking bays 3 wide, 6 long, with real parked cars (ParkedCars), n bays. */
    static void parking(Gx g, int x0, int z0, int n) {
        Gx.Pal pal = g.pal;
        g.fill(x0 - 1, 0, z0, x0 + n * 3, 0, z0 + 8, Blocks.BLACK_CONCRETE);
        for (int i = 0; i <= n; i++) g.fill(x0 + i * 3, 0, z0, x0 + i * 3, 0, z0 + 5, Blocks.WHITE_CONCRETE);
        g.fill(x0 - 1, 0, z0, x0 + n * 3, 0, z0, Blocks.WHITE_CONCRETE);
        for (int i = 0; i < n; i += 2) { int bx = x0 + i * 3 + 1, bz = z0 + 3; g.spots.add(new int[]{bx, 0, bz}); }
        g.set(x0 - 2, 1, z0 + 4, Blocks.AIR);
    }

    static void coal(Gx g, String name) {
        int c = g.c(); Gx.Pal pal = g.pal;
        int[] hz = Kit.thermalFront(g, name, 14, 100, new Object[][]{{8, 2.5, Blocks.LIGHT_GRAY_CONCRETE}, {10, 3.2, Blocks.IRON_BLOCK}, {10, 3.2, Blocks.IRON_BLOCK}, {12, 3.2, Blocks.CYAN_TERRACOTTA}, {4, 2.0, Blocks.GRAY_CONCRETE}}, true);
        // boiler house behind the hall
        boolean tpB = g.tpl("plant_coal_boiler", 23, 39, 55, 31);
        if (!tpB) {
        g.room(24, 40, 76, 68, 0, 30, pal.wall2(), pal.roof(), Blocks.SMOOTH_STONE);
        g.walls(24, 1, 40, 76, 2, 68, pal.base());
        for (int x = 24; x <= 76; x += 6) for (int z : new int[]{40, 68}) g.fill(x, 3, z, x, 30, z, pal.wall());
        for (int z = 40; z <= 68; z += 7) for (int x : new int[]{24, 76}) g.fill(x, 3, z, x, 30, z, pal.wall());
        for (int x = 26; x < 76; x++) if ((x - 24) % 6 != 0) for (int y : new int[]{8, 9, 10, 18, 19, 20, 26, 27}) g.set(x, y, 68, Blocks.GLASS_PANE);
        for (int x = 24; x <= 76; x++) { g.set(x, 31, 40, pal.roofSlab()); g.set(x, 31, 68, pal.roofSlab()); }
        }
        if (tpB) g.fill(24, 0, 40, 76, 0, 68, Blocks.SMOOTH_STONE);
        g.air(30, 1, 68, 31, 3, 68); g.door(30, 1, 68, Direction.SOUTH, Blocks.SPRUCE_DOOR); g.door(31, 1, 68, Direction.SOUTH, Blocks.SPRUCE_DOOR);
        g.lampGrid(25, 41, 75, 67, 30, 6, true);
        for (int x = 30; x <= 72; x += 6) { g.set(x, 5, 67, Lamps.wall(Direction.NORTH)); g.set(x, 5, 41, Lamps.wall(Direction.SOUTH)); g.set(x, 14, 67, Lamps.wall(Direction.NORTH)); g.set(x, 22, 67, Lamps.wall(Direction.NORTH)); }
        // boiler bodies seen through the north half: three tall red-grey drums, steam pipes to the hall
        for (int x : new int[]{34, 50, 66}) { g.cyl(x, 50, 4.2, 1, 24, Blocks.GRAY_CONCRETE); g.ring(x, 50, 4.2, 12, 12, Blocks.IRON_BLOCK); g.ring(x, 50, 4.2, 24, 24, Blocks.IRON_BLOCK); Plants1.pipeZ(g, x, 55, 74, 5.0, 1.4, Blocks.LIGHT_GRAY_CONCRETE); }
        // two stacks east of the boiler house
        g.chimney(86, 52, 1, 80, 4.6, 3.0, Blocks.LIGHT_GRAY_CONCRETE, Blocks.RED_CONCRETE);
        g.chimney(98, 52, 1, 80, 4.6, 3.0, Blocks.LIGHT_GRAY_CONCRETE, Blocks.RED_CONCRETE);
        g.steam.add(new int[]{86, 81, 52, 1}); g.steam.add(new int[]{98, 81, 52, 1});
        // coal yard with piles, conveyor, crane
        g.fill(8, 0, 8, 62, 0, 36, Blocks.GRAVEL); g.walls(8, 0, 8, 62, 0, 36, pal.base());
        g.fenceX(8, 62, 8, 1); g.fenceX(8, 62, 36, 1); g.fenceZ(8, 8, 36, 1); g.fenceZ(62, 8, 36, 1);
        Kit.pile(g, 24, 22, 14, 9, 9, Blocks.COAL_BLOCK, Blocks.BLACK_CONCRETE);
        Kit.pile(g, 46, 24, 11, 8, 7, Blocks.COAL_BLOCK, Blocks.BLACK_CONCRETE);
        Kit.incline(g, 36, 30, 1, 40, 14);
        g.fill(35, 0, 30, 37, 0, 36, Blocks.POLISHED_ANDESITE);
        g.mast(54, 30, 1, 16); g.fill(40, 17, 30, 56, 17, 30, Blocks.IRON_BLOCK);
        g.flood(10, 5, 10, Direction.SOUTH); g.flood(60, 5, 10, Direction.SOUTH); g.flood(10, 5, 34, Direction.SOUTH); g.flood(60, 5, 34, Direction.SOUTH);
        // cooling tower + water pipe, ash silos
        g.coolingTower(c + 52, 20, 1, 46, 11, 7.5, 8.5, pal.wall(), pal.wall2());
        g.steam.add(new int[]{c + 52, 47, 20, 0});
        Plants1.pipeZ(g, c + 52, 31, 72, 3.5, 1.4, Blocks.LIGHT_GRAY_CONCRETE);
        g.cyl(78, 22, 4, 1, 22, Blocks.LIGHT_GRAY_CONCRETE); g.cyl(78, 22, 4, 23, 23, Blocks.IRON_BLOCK);
        g.cyl(90, 22, 4, 1, 22, Blocks.LIGHT_GRAY_CONCRETE); g.cyl(90, 22, 4, 23, 23, Blocks.IRON_BLOCK);
        Common.substation(g, 104, 40, 120, 68);
    }
    static void gas(Gx g, String name) {
        int c = g.c(); Gx.Pal pal = g.pal;
        int[] hz = Kit.thermalFront(g, name, 6, 74, new Object[][]{{10, 3.2, Blocks.IRON_BLOCK}, {8, 3.0, Blocks.LIGHT_GRAY_CONCRETE}, {10, 3.2, Blocks.CYAN_TERRACOTTA}, {3, 2.0, Blocks.GRAY_CONCRETE}}, true);
        // heat recovery boiler with two stacks behind the hall
        g.room(12, 24, 38, 38, 0, 18, pal.wall2(), pal.roof(), Blocks.SMOOTH_STONE);
        g.walls(12, 1, 24, 38, 2, 38, pal.base());
        for (int x = 12; x <= 38; x += 6) for (int z : new int[]{24, 38}) g.fill(x, 3, z, x, 18, z, pal.wall());
        for (int x = 14; x < 38; x++) if ((x - 12) % 6 != 0) for (int y : new int[]{8, 9, 13, 14}) g.set(x, y, 38, Blocks.GLASS_PANE);
        g.air(18, 1, 38, 19, 3, 38); g.door(18, 1, 38, Direction.SOUTH, Blocks.SPRUCE_DOOR); g.door(19, 1, 38, Direction.SOUTH, Blocks.SPRUCE_DOOR);
        g.lampGrid(13, 25, 37, 37, 18, 6, true);
        for (int x = 16; x <= 34; x += 6) { g.set(x, 5, 37, Lamps.wall(Direction.NORTH)); g.set(x, 5, 25, Lamps.wall(Direction.SOUTH)); }
        for (int x : new int[]{20, 31}) { g.chimney(x, 31, 19, 26, 2.8, 2.2, Blocks.LIGHT_GRAY_CONCRETE, Blocks.RED_CONCRETE); g.steam.add(new int[]{x, 46, 31, 0}); }
        // air intake house with louvres
        g.room(44, 22, 64, 38, 0, 14, pal.wall2(), pal.roof(), Blocks.SMOOTH_STONE);
        g.walls(44, 1, 22, 64, 2, 38, pal.base());
        for (int x = 46; x <= 62; x += 2) for (int y = 5; y <= 10; y += 2) g.set(x, y, 38, Blocks.IRON_BARS);
        g.lampGrid(45, 23, 63, 37, 14, 6, true); g.air(50, 1, 38, 51, 3, 38); g.door(50, 1, 38, Direction.SOUTH, Blocks.SPRUCE_DOOR); g.door(51, 1, 38, Direction.SOUTH, Blocks.SPRUCE_DOOR);
        for (int x = 48; x <= 60; x += 6) g.set(x, 5, 37, Lamps.wall(Direction.NORTH));
        Plants1.pipeZ(g, 54, 39, 52, 5.0, 1.8, Blocks.LIGHT_GRAY_CONCRETE);
        // pipeline station with two spheres
        g.fill(68, 0, 12, 90, 0, 40, Blocks.GRAVEL); g.walls(68, 0, 12, 90, 0, 40, pal.base());
        Kit.sphere(g, 76, 22, 6.5, Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE);
        Kit.sphere(g, 84, 33, 5.5, Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE);
        for (int z = 14; z <= 38; z += 6) { g.set(70, 1, z, Blocks.IRON_BLOCK); g.set(70, 2, z, Blocks.IRON_BLOCK); g.set(70, 3, z, Blocks.LIGHT_GRAY_CONCRETE); }
        Plants1.pipeZ(g, 70, 12, 40, 2.5, 0.9, Blocks.ORANGE_CONCRETE);
        g.sign(72, 2, 40, Direction.SOUTH, "GAS STATION", "high pressure", "no entry");
        g.flood(70, 6, 14, Direction.SOUTH); g.flood(88, 6, 14, Direction.SOUTH); g.flood(70, 6, 38, Direction.SOUTH); g.flood(88, 6, 38, Direction.SOUTH);
        Common.substation(g, 10, 6, 34, 18);
    }
}
