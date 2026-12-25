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
import net.minecraft.world.level.block.state.BlockState;

/** Pieces every plant shares: access road, gate, guard booth, entrance sign, reception with the buyer, turbine hall with gallery and laydown bay, substation. */
final class Common {
    private Common() {}

    // ---------------------------------------------------------------- gate, road, guard booth, entrance sign
    static void gate(Gx g, String name) {
        int c = g.c(), G = g.G(), S = g.S; Gx.Pal pal = g.pal;
        g.fill(c - 14, 0, G + 1, c + 14, 0, S - 2, pal.yard());                    // forecourt
        g.walls(c - 14, 0, G + 1, c + 14, 0, S - 2, pal.base());
        g.road(c - 3, G - 22, c + 3, S - 1, true);
        for (int z = G + 1; z <= S - 2; z++) { g.set(c - 4, 0, z, Blocks.STONE_BRICKS); g.set(c + 4, 0, z, Blocks.STONE_BRICKS); }
        // gate posts and a raised barrier
        for (int s = -1; s <= 1; s += 2) { int x = c + s * 5; g.fill(x, 1, G, x, 4, G, pal.trim()); g.set(x, 5, G, Blocks.LIGHTNING_ROD); }
        for (int y = 1; y <= 5; y++) g.set(c + 4, y, G + 2, y % 2 == 0 ? Blocks.WHITE_CONCRETE : Blocks.RED_CONCRETE);
        g.fill(c - 5, 5, G, c + 5, 5, G, Blocks.IRON_BARS.equals(null) ? pal.trim() : pal.trim());   // lintel over the gate would block trucks: only the posts, no lintel
        g.air(c - 4, 5, G, c + 4, 5, G);
        // guard booth east of the gate, straddling the fence line
        int bx = c + 7, bz = G - 3;
        g.room(bx, bz, bx + 4, bz + 4, 0, 3, pal.wall(), Blocks.WHITE_CONCRETE, Blocks.SMOOTH_STONE);
        g.fill(bx - 1, 4, bz - 1, bx + 5, 4, bz + 5, pal.roof());
        for (int x = bx - 1; x <= bx + 5; x++) { g.set(x, 5, bz - 1, pal.roofSlab()); g.set(x, 5, bz + 5, pal.roofSlab()); }
        for (int z = bz; z <= bz + 4; z++) { g.set(bx - 1, 5, z, pal.roofSlab()); g.set(bx + 5, 5, z, pal.roofSlab()); }
        g.set(bx + 2, 4, bz + 2, Blocks.WHITE_CONCRETE);
        g.set(bx + 2, 3, bz + 2, Lamps.ceiling());
        for (int x = bx + 1; x <= bx + 3; x++) { g.set(x, 2, bz + 4, Blocks.GLASS); g.set(x, 2, bz, Blocks.GLASS); }
        g.set(bx + 4, 2, bz + 1, Blocks.GLASS); g.set(bx + 4, 2, bz + 3, Blocks.GLASS);
        g.door(bx, 1, bz + 2, Direction.WEST, Blocks.SPRUCE_DOOR);
        g.set(bx + 3, 1, bz + 2, pal.wood());                                       // guard's desk
        g.set(bx + 2, 1, bz + 4 - 3, Blocks.AIR);
        g.flood(bx - 1, 4, bz + 2, Direction.WEST);
        // entrance sign wall west of the road at the front
        g.fill(c - 14, 1, S - 5, c - 6, 1, S - 5, pal.base());
        g.fill(c - 14, 2, S - 5, c - 6, 5, S - 5, pal.wall2());
        g.fill(c - 15, 1, S - 5, c - 15, 6, S - 5, pal.trim()); g.fill(c - 5, 1, S - 5, c - 5, 6, S - 5, pal.trim());
        for (int x = c - 15; x <= c - 5; x++) g.set(x, 6, S - 5, pal.trim());
        g.fill(c - 13, 2, S - 6, c - 7, 4, S - 6, Blocks.BLACK_CONCRETE);
        String[] parts = split(name);
        g.label(c - 10, 3.6, S - 6, Direction.SOUTH, 2.6f, parts[0], 0xFFFFFF);
        g.label(c - 10, 2.5, S - 6, Direction.SOUTH, 1.5f, parts[1], 0xBFE6FF);
        g.fill(c - 14, 2, S - 7, c - 6, 2, S - 7, Blocks.GRASS_BLOCK.equals(null) ? pal.base() : pal.base());
        g.air(c - 14, 2, S - 7, c - 6, 2, S - 7);
        // flower/planter beds on the forecourt corners (accent colour) so the apron is not bare
        for (int s = -1; s <= 1; s += 2) { int x = c + s * 11; g.fill(x - 1, 1, G + 3, x + 1, 1, G + 5, pal.base()); g.fill(x, 1, G + 4, x, 1, G + 4, Blocks.DIRT); g.set(x, 2, G + 4, Blocks.POTTED_RED_TULIP); g.set(x - 1, 2, G + 3, Blocks.POTTED_FERN); g.set(x + 1, 2, G + 5, Blocks.POTTED_FERN); }
        g.streetLight(c - 5, S - 8, Direction.SOUTH); g.streetLight(c + 5, S - 14, Direction.SOUTH);
        g.streetLight(c + 5, G - 8, Direction.SOUTH); g.streetLight(c - 5, G - 18, Direction.SOUTH);
    }
    static String[] split(String name) {
        String n = name.toUpperCase();
        int i = n.indexOf(' ');
        return i < 0 ? new String[]{n, ""} : new String[]{n.substring(0, i), n.substring(i + 1)};
    }

    // ---------------------------------------------------------------- inner yard
    /** Paved yard over the whole campus inside the fence, one material with a border, plus the perimeter fence, flood lamps, and main road north from the gate. */
    static void campus(Gx g, int margin, int crossZ) {
        int S = g.S, G = g.G(), c = g.c();
        g.fill(margin, 0, margin, S - 1 - margin, 0, G - 1, g.pal.yard());
        g.walls(margin, 0, margin, S - 1 - margin, 0, G, g.pal.base());
        g.perimeter(margin, margin, S - 1 - margin, G, c, 3);
        g.road(c - 3, crossZ, c + 3, G - 1, true);
        g.road(margin + 3, crossZ - 1, S - 1 - margin - 3, crossZ + 3, false);
        g.fill(c - 3, 0, crossZ - 1, c + 3, 0, crossZ + 3, Blocks.BLACK_CONCRETE);
        for (int x = margin + 8; x < S - margin - 8; x += 12) if (Math.abs(x - c) > 6) g.streetLight(x, (x / 12) % 2 == 0 ? crossZ - 2 : crossZ + 4, Direction.SOUTH);
        // flood lamps on the fence posts
        for (int x = margin; x <= S - 1 - margin; x += 12) { g.set(x, 4, margin, Lamps.flood(g.p.wd(Direction.SOUTH))); }
    }

    // ---------------------------------------------------------------- reception with the buyer
    /** Reception on the east side of the main road. Door on its west wall. Sets g.desk. */
    static void reception(Gx g, int x0, int z0, String title) {
        Gx.Pal pal = g.pal; int w = 15, d = 11, h = 4;
        g.room(x0, z0, x0 + w - 1, z0 + d - 1, 0, h, pal.wall(), Blocks.WHITE_CONCRETE, Blocks.POLISHED_ANDESITE);
        for (int x = x0; x < x0 + w; x++) for (int z = z0; z < z0 + d; z++) if (x == x0 || x == x0 + w - 1 || z == z0 || z == z0 + d - 1) { g.set(x, 1, z, pal.base()); }
        // roof edge and detail
        g.fill(x0 - 1, h + 2, z0 - 1, x0 + w, h + 2, z0 + d, pal.roof());
        for (int x = x0 - 1; x <= x0 + w; x++) { g.set(x, h + 3, z0 - 1, pal.roofSlab()); g.set(x, h + 3, z0 + d, pal.roofSlab()); }
        for (int z = z0; z < z0 + d; z++) { g.set(x0 - 1, h + 3, z, pal.roofSlab()); g.set(x0 + w, h + 3, z, pal.roofSlab()); }
        for (int x = x0; x < x0 + w; x++) { g.set(x, h + 1, z0 - 1, pal.trim()); g.set(x, h + 1, z0 + d, pal.trim()); }
        for (int z = z0 - 1; z <= z0 + d; z++) { g.set(x0 - 1, h + 1, z, pal.trim()); g.set(x0 + w, h + 1, z, pal.trim()); }
        g.set(x0 + 11, h + 3, z0 + 2, Blocks.IRON_BARS); g.fill(x0 + 10, h + 3, z0 + 6, x0 + 12, h + 3, z0 + 8, Blocks.LIGHT_GRAY_CONCRETE); // roof unit
        int zm = z0 + d / 2;
        // windows: both long walls and beside the door
        for (int x = x0 + 2; x <= x0 + w - 3; x += 3) for (int y = 2; y <= 3; y++) { g.set(x, y, z0, Blocks.GLASS_PANE); g.set(x + 1, y, z0, Blocks.GLASS_PANE); g.set(x, y, z0 + d - 1, Blocks.GLASS_PANE); g.set(x + 1, y, z0 + d - 1, Blocks.GLASS_PANE); }
        for (int y = 2; y <= 3; y++) for (int z : new int[]{z0 + 2, z0 + 3, z0 + d - 4, z0 + d - 3}) g.set(x0, y, z, Blocks.GLASS_PANE);
        // door (west wall), 2 wide opening: two doors
        g.air(x0, 1, zm - 1, x0, 3, zm); g.door(x0, 1, zm - 1, Direction.WEST, Blocks.SPRUCE_DOOR); g.door(x0, 1, zm, Direction.WEST, Blocks.SPRUCE_DOOR);
        g.fill(x0, 4, zm - 2, x0, 4, zm + 1, pal.trim());
        g.fill(x0 - 1, 0, zm - 2, x0 - 3, 0, zm + 1, pal.base());                       // front step
        // big name over the door
        g.fill(x0 - 1, 5, zm - 4, x0 - 1, 7, zm + 3, Blocks.BLACK_CONCRETE);
        g.label(x0 - 1, 6.0, zm - 0.5, Direction.WEST, 1.5f, title, 0xFFFFFF);
        g.set(x0 - 1, 4, zm + 3, Lamps.flood(Direction.WEST)); g.set(x0 - 1, 4, zm - 4, Lamps.flood(Direction.WEST));
        // interior: counter faces the door; free path 3 wide along zm-1..zm
        int cx = x0 + 9;
        for (int z = z0 + 2; z <= z0 + d - 3; z++) { g.set(cx, 1, z, pal.wood()); g.slab(cx, 2, z, Blocks.SMOOTH_STONE_SLAB, false); }
        g.air(cx, 1, zm, cx, 2, zm);                                               // opening in the counter for staff? (kept shut: buyer stays behind)
        g.set(cx, 1, zm, pal.wood()); g.slab(cx, 2, zm, Blocks.SMOOTH_STONE_SLAB, false);
        // behind the counter: office zone
        g.fill(cx + 1, 0, z0 + 1, x0 + w - 2, 0, z0 + d - 2, Blocks.SPRUCE_PLANKS);
        for (int z = z0 + 1; z <= z0 + d - 2; z += 2) { g.set(x0 + w - 2, 1, z, Blocks.BARREL); g.set(x0 + w - 2, 2, z, Blocks.BOOKSHELF.equals(null) ? Blocks.BARREL : Blocks.BOOKSHELF); }
        g.set(cx + 2, 1, z0 + 2, Blocks.CRAFTING_TABLE); g.set(cx + 2, 1, z0 + d - 3, Blocks.LECTERN.defaultBlockState());
        // customer zone: bench on the north wall, table with a small model of the plant, notice boards
        for (int x = x0 + 2; x <= x0 + 6; x++) g.stair(x, 1, z0 + 1, pal.woodStair(), Direction.SOUTH, false);
        g.table(x0 + 3, 1, z0 + d - 3, Blocks.OAK_FENCE, Blocks.OAK_PRESSURE_PLATE);
        g.table(x0 + 4, 1, z0 + d - 3, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_PRESSURE_PLATE);
        g.set(x0 + 3, 3, z0 + d - 3, Blocks.POTTED_FERN);
        g.sign(cx - 1, 2, z0 + 2, Direction.WEST, "TRADE DESK", "sell turbine", "parts here");
        g.fill(cx + 1, 3, z0 + 1, cx + 1, 4 - 0, z0 + 1, pal.wall2());
        // ceiling lamps, regular
        g.lampGrid(x0 + 1, z0 + 1, x0 + w - 2, z0 + d - 2, h, 5, false);
        g.desk = new int[]{cx + 1, 1, zm};
        // lit planters at the door
        g.set(x0 - 2, 1, zm - 3, Blocks.POTTED_FERN); g.set(x0 - 2, 1, zm + 2, Blocks.POTTED_FERN);
    }

    // ---------------------------------------------------------------- turbine hall
    /** Hall with a gallery (north side), windows, clerestory, overhead crane; footprint x1..x2, z1..z2. h = wall height (12). Door in the south wall at doorX. */
    static void hall(Gx g, int x1, int z1, int x2, int z2, int h, int doorX, String label) {
        Gx.Pal pal = g.pal;
        g.fill(x1, 0, z1, x2, 0, z2, Blocks.SMOOTH_STONE);
        g.air(x1 + 1, 1, z1 + 1, x2 - 1, h, z2 - 1);
        boolean tp = g.tpl("plant_" + g.type.id + "_hall", x1 - 1, z1 - 1, x2 - x1 + 3, z2 - z1 + 3);
        int zm = (z1 + z2) / 2;
        if (!tp) {
        g.walls(x1, 1, z1, x2, 2, z2, pal.base());
        g.walls(x1, 3, z1, x2, h, z2, pal.wall());
        for (int x = x1; x <= x2; x += 6) for (int z : new int[]{z1, z2}) g.fill(x, 3, z, x, h, z, pal.wall2());          // pilasters on long sides
        for (int z = z1; z <= z2; z += 6) for (int x : new int[]{x1, x2}) g.fill(x, 3, z, x, h, z, pal.wall2());
        for (int x = x1 + 1; x < x2; x++) if ((x - x1) % 6 != 0) for (int y = h - 4; y <= h - 2; y++) { g.set(x, y, z1, Blocks.GLASS_PANE); g.set(x, y, z2, Blocks.GLASS_PANE); }
        for (int z = z1 + 1; z < z2; z++) if ((z - z1) % 6 != 0) for (int y = h - 4; y <= h - 2; y++) { g.set(x1, y, z, Blocks.GLASS_PANE); g.set(x2, y, z, Blocks.GLASS_PANE); }
        for (int x = x1; x <= x2; x++) { g.set(x, h - 5 + 0, z1, pal.trim()); g.set(x, h - 5, z2, pal.trim()); }   // beam between base zone and windows
        // roof with parapet
        g.fill(x1, h + 1, z1, x2, h + 1, z2, pal.roof());
        for (int x = x1; x <= x2; x++) { g.set(x, h + 2, z1, pal.roofSlab()); g.set(x, h + 2, z2, pal.roofSlab()); }
        for (int z = z1; z <= z2; z++) { g.set(x1, h + 2, z, pal.roofSlab()); g.set(x2, h + 2, z, pal.roofSlab()); }
        // clerestory (raised glazed strip)
        g.fill(x1 + 3, h + 1, zm - 3, x2 - 3, h + 1, zm + 3, Blocks.AIR);
        for (int x = x1 + 3; x <= x2 - 3; x++) { for (int dy = 2; dy <= 3; dy++) { g.set(x, h + dy - 1, zm - 3, (x - x1) % 4 == 0 ? pal.wall2() : Blocks.GLASS_PANE); g.set(x, h + dy - 1, zm + 3, (x - x1) % 4 == 0 ? pal.wall2() : Blocks.GLASS_PANE); } g.fill(x, h + 3, zm - 3, x, h + 3, zm + 3, pal.roof()); }
        for (int z = zm - 3; z <= zm + 3; z++) { g.fill(x1 + 3, h + 1, z, x1 + 3, h + 3, z, pal.wall2()); g.fill(x2 - 3, h + 1, z, x2 - 3, h + 3, z, pal.wall2()); }
        g.air(x1 + 4, h + 1, zm - 2, x2 - 4, h + 2, zm + 2);
        for (int x = x1 + 3; x <= x2 - 3; x++) { g.set(x, h + 4, zm - 3, pal.roofSlab()); g.set(x, h + 4, zm + 3, pal.roofSlab()); }
        g.fill(x1 + 3, h + 3, zm - 3, x2 - 3, h + 3, zm + 3, pal.roof());
        }
        // overhead crane: rails on the long walls at h-2? (below windows) and a bridge
        for (int x = x1 + 1; x <= x2 - 1; x++) { g.set(x, h - 6, z1 + 1, Blocks.IRON_BLOCK); g.set(x, h - 6, z2 - 1, Blocks.IRON_BLOCK); }
        int bx = (x1 + x2) / 2;
        for (int z = z1 + 1; z <= z2 - 1; z++) g.set(bx, h - 6, z, Blocks.IRON_BARS.equals(null) ? Blocks.IRON_BLOCK : Blocks.IRON_BLOCK);
        g.fill(bx - 1, h - 7, zm, bx + 1, h - 7, zm, Blocks.GRAY_CONCRETE); g.set(bx, h - 8, zm, Blocks.CHAIN); g.set(bx, h - 9, zm, Blocks.CHAIN); g.set(bx, h - 10, zm, Blocks.IRON_BLOCK);
        // gallery on the north side, stairs at the west end
        int gz1 = z1 + 1, gz2 = z1 + 3, gy = 5;
        g.fill(x1 + 6, gy, gz1, x2 - 2, gy, gz2, pal.base());
        for (int x = x1 + 6; x <= x2 - 2; x++) { g.set(x, gy + 1, gz2, Blocks.IRON_BARS); }
        for (int z = gz1; z <= gz2; z++) g.set(x2 - 2, gy + 1, z, Blocks.IRON_BARS);
        for (int k = 0; k < 5; k++) { g.stair(x1 + 1 + k, 1 + k, z1 + 2, pal.woodStair().equals(null) ? Blocks.STONE_BRICK_STAIRS : Blocks.STONE_BRICK_STAIRS, Direction.WEST, false); if (k < 4) g.fill(x1 + 1 + k, 0, z1 + 2, x1 + 1 + k, k, z1 + 2, pal.base()); }
        for (int k = 0; k < 5; k++) { g.set(x1 + 1 + k, 2 + k, z1 + 3, Blocks.IRON_BARS); g.set(x1 + 1 + k, 2 + k, z1 + 1, pal.base()); }
        g.fill(x1 + 5, gy, gz1, x1 + 5, gy, gz2, pal.base());
        // supports
        for (int x = x1 + 8; x <= x2 - 2; x += 8) g.fill(x, 1, gz2, x, gy - 1, gz2, pal.wall2());
        // public door in the south wall: 2 wide, opening and double door
        g.air(doorX, 1, z2, doorX + 1, 4, z2);
        g.door(doorX, 1, z2, Direction.SOUTH, Blocks.SPRUCE_DOOR); g.door(doorX + 1, 1, z2, Direction.SOUTH, Blocks.SPRUCE_DOOR);
        g.fill(doorX - 1, 5, z2 + 1, doorX + 2, 5, z2 + 1, pal.trim());
        g.fill(doorX - 1, 0, z2 + 1, doorX + 2, 0, z2 + 3, pal.base());
        g.board(doorX - 6, doorX + 7, 7, 9, z2 + 1 + 0, Direction.SOUTH, label, 2.1f, 0xFFFFFF);
        // wall lamps on pilasters (inside), every 6: floor level and gallery level
        for (int x = x1 + 6; x <= x2 - 6; x += 6) {
            g.set(x, 4, z2 - 1, Lamps.wall(Direction.NORTH)); g.set(x, 4, z1 + 1, Lamps.wall(Direction.SOUTH));
            g.set(x, gy + 3, z1 + 1, Lamps.wall(Direction.SOUTH));
        }
        g.lampGrid(x1 + 1, z1 + 1, x2 - 1, z2 - 1, h, 8, true);
        g.flood(doorX - 3, 4, z2 + 1, Direction.SOUTH); g.flood(doorX + 4, 4, z2 + 1, Direction.SOUTH);
    }

    /** Turbine-generator train along x inside a hall: segments {length, radius, block}. Foundation plinth under it. */
    static void train(Gx g, int x, int zc, Object[][] seg) {
        int total = 0; for (Object[] s : seg) total += (Integer) s[0] + 2;
        g.fill(x - 1, 1, zc - 4, x + total, 2, zc + 4, g.pal.base());
        g.fill(x - 1, 2, zc - 4, x + total, 2, zc + 4, Blocks.POLISHED_ANDESITE);
        int cx = x;
        for (Object[] s : seg) {
            int len = (Integer) s[0]; double r = (Double) s[1]; Block b = (Block) s[2];
            double cy = 3 + r;
            g.hcylX(cx, cx + len - 1, cy, zc, r, b);
            for (int k = 0; k < len; k += 4) g.hcylX(cx + k, cx + k, cy, zc, r + 0.8, g.pal.trim().equals(null) ? Blocks.IRON_BLOCK : Blocks.GRAY_CONCRETE);   // flanges
            g.hcylX(cx + len, cx + len + 1, cy, zc, 1.0, Blocks.IRON_BLOCK);                                                      // shaft coupling
            g.fill(cx, 3, zc - 1, cx + len - 1, 3, zc + 1, Blocks.GRAY_CONCRETE);                                                    // cradle
            cx += len + 2;
        }
        g.fill(x, 3, zc - 4, cx - 2, 3, zc - 4, Blocks.IRON_BARS);
        g.fill(x, 3, zc + 4, cx - 2, 3, zc + 4, Blocks.IRON_BARS);
        for (int xx = x + 3; xx < cx - 3; xx += 6) { g.set(xx, 3, zc - 5, Lamps.wall(Direction.NORTH)); g.set(xx, 3, zc + 5, Lamps.wall(Direction.SOUTH)); }
    }

    /** Laydown bay: marked floor spots (slots) at the east end of a hall. Anchors listed in g.slots. */
    static void bay(Gx g, int x1, int x2, int zc) {
        Block line = Blocks.WHITE_CONCRETE;
        String[][] kinds = {{"rotor", "stator", "blades"}, {"casing", "transformer", "crate"}};
        int[] rowZ = {zc - 6, zc, zc + 6};
        for (int col = 0; col < 2; col++) for (int row = 0; row < 3; row++) {
            int ax = x1 + col * 12, az = rowZ[row];
            g.fill(ax - 1, 0, az - 3, ax + 10, 0, az + 3, Blocks.POLISHED_ANDESITE);
            g.walls(ax - 1, 0, az - 3, ax + 10, 0, az + 3, line);
            g.slot(ax, 1, az, kinds[col][row], true);
        }
    }

    // ---------------------------------------------------------------- substation yard with transformers
    static void substation(Gx g, int x1, int z1, int x2, int z2) {
        Gx.Pal pal = g.pal;
        g.fill(x1, 0, z1, x2, 0, z2, Blocks.GRAVEL);
        g.walls(x1, 0, z1, x2, 0, z2, pal.base());
        g.fenceX(x1, x2, z1, 1); g.fenceX(x1, x2, z2, 1); g.fenceZ(x1, z1, z2, 1); g.fenceZ(x2, z1, z2, 1);
        g.air(x1 + (x2 - x1) / 2 - 1, 1, z2, x1 + (x2 - x1) / 2 + 1, 4, z2);
        g.fill(x1 + (x2 - x1) / 2 - 1, 0, z2, x1 + (x2 - x1) / 2 + 1, 0, z2, pal.base());
        // busbar gantry
        for (int x = x1 + 3; x <= x2 - 3; x += 4) { g.fill(x, 1, z1 + 3, x, 7, z1 + 3, Blocks.IRON_BARS); g.set(x, 8, z1 + 3, Blocks.LIGHTNING_ROD); }
        for (int x = x1 + 3; x <= x2 - 3; x++) { g.set(x, 7, z1 + 3, Blocks.IRON_BARS); g.set(x, 6, z1 + 3, (x - x1) % 4 == 3 ? Blocks.COPPER_BLOCK.equals(null) ? Blocks.AIR : Blocks.AIR : Blocks.AIR); }
        // transformers
        int n = Math.max(1, (x2 - x1 - 2) / 8); int sx = x1 + 3; int zt = z1 + 8;
        for (int i = 0; i < n; i++) {
            int tx = sx + i * 8; boolean big = i == 0;
            if (zt + 5 > z2 - 1) break;
            g.slot(tx + 1, 1, zt + 2, "transformer", true);
            transformerBlocks(g, tx + 1, 1, zt + 2, 1, false);
        }
        g.set(x1 + 1, 5, z1 + 1, Lamps.flood(Direction.SOUTH)); g.set(x2 - 1, 5, z1 + 1, Lamps.flood(Direction.SOUTH));
        g.fill(x1 + 1, 1, z1 + 1, x1 + 1, 4, z1 + 1, pal.wall2()); g.fill(x2 - 1, 1, z1 + 1, x2 - 1, 4, z1 + 1, pal.wall2());
        g.set(x1 + 1, 5, z1 + 1, Lamps.flood(Direction.SOUTH)); g.set(x2 - 1, 5, z1 + 1, Lamps.flood(Direction.SOUTH));
    }

    /** Transformer model at anchor (x,y,z): size 0..2. Writes through the plot (for the initial build; the live version is in Models). */
    static void transformerBlocks(Gx g, int x, int y, int z, int size, boolean unused) {
        int w = 3 + size, hgt = 3 + size;
        g.fill(x, y, z - 2, x + w, y, z + 2, Blocks.POLISHED_ANDESITE);
        g.fill(x, y + 1, z - 1, x + w - 1, y + hgt - 1, z + 1, Blocks.GRAY_CONCRETE);
        for (int i = 0; i < w; i++) { g.set(x + i, y + 1, z - 2, Blocks.IRON_BARS); g.set(x + i, y + 2, z - 2, Blocks.IRON_BARS); g.set(x + i, y + 1, z + 2, Blocks.IRON_BARS); g.set(x + i, y + 2, z + 2, Blocks.IRON_BARS); }
        for (int i = 0; i < 3; i++) { g.set(x + 1 + i % w, y + hgt, z - 1 + i, Blocks.POLISHED_ANDESITE); g.set(x + 1 + i % w, y + hgt + 1, z - 1 + i, Blocks.LIGHTNING_ROD); }
    }
}
