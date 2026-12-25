/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static net.indcomplex.desert.Pen.*;

/** Houses and shops of the desert places: flat roofs, thick walls, damage, furnished lit interiors. Floors are 4 high: floor f has air at y=4f+1..4f+3. */
final class Bld {
    private Bld() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    /** Wall material options (weighted by repeats), trim, floor, roof, parapet, door. */
    record Style(BlockState[] wall, BlockState trim, BlockState floor, BlockState roof, BlockState parapet, Block door) {}
    static final Style[] STYLES = {
        new Style(new BlockState[]{st(Blocks.WHITE_CONCRETE), st(Blocks.WHITE_CONCRETE), st(Blocks.WHITE_CONCRETE), st(Blocks.CALCITE), st(Blocks.WHITE_TERRACOTTA)}, st(Blocks.LIGHT_BLUE_TERRACOTTA), SMOOTH_SS, st(Blocks.SMOOTH_QUARTZ), SANDSTONE_WALL, Blocks.WARPED_DOOR),
        new Style(new BlockState[]{SMOOTH_SS, SMOOTH_SS, SMOOTH_SS, SANDSTONE, CUT_SS}, CUT_SS, SMOOTH_SS, SMOOTH_SS, SANDSTONE_WALL, Blocks.WARPED_DOOR),
        new Style(new BlockState[]{MUD_BR, MUD_BR, MUD_BR, PMUD, PMUD}, BROWN_T, PMUD, PMUD, MUD_WALL, Blocks.JUNGLE_DOOR),
        new Style(new BlockState[]{YELLOW_T, YELLOW_T, st(Blocks.CUT_SANDSTONE), st(Blocks.SANDSTONE), st(Blocks.ORANGE_TERRACOTTA), st(Blocks.PINK_TERRACOTTA)}, ORANGE_T, SMOOTH_SS, st(Blocks.SMOOTH_SANDSTONE), SANDSTONE_WALL, Blocks.MANGROVE_DOOR),
    };

    /**
     * One building. x,z = north-west corner, w x d footprint, floors 1..4, door on face 'door' (N or S for streets, any for houses).
     * kind: 0 home, 1 kitchen home, 2 shop-front, 3 workshop, 4 storeroom, 5 barracks. damage: shell hole in a top corner.
     */
    static final boolean USE_ARCH = true;
    static void house(Pen p, Style s, int x, int z, int w, int d, int floors, Direction door, int kind, boolean damage, int salt) {
        if (USE_ARCH && kind <= 1 && w >= 5 && d >= 5) {
            net.indcomplex.world.Arch.house((xx, yy, zz, st) -> p.set(xx, yy, zz, st), "dust_reckoning", "home", x, 0, z, w, d, floors, door, p.hash(x, 5, z) + salt);
            for (int f = 0; f < floors; f++) for (int lx = x + 2; lx < x + w - 1; lx += 5) for (int lz = z + 2; lz < z + d - 1; lz += 5) p.set(lx, 4 * f + 3, lz, p.ceilLamp());
            return;
        }
        int H = 4 * floors;
        p.fill(x, 0, z, x + w - 1, 0, z + d - 1, s.floor);
        p.clear(x + 1, 1, z + 1, x + w - 2, H, z + d - 2);
        // walls, weathered: mostly the style's own blocks, a few bullet holes in upper floors only
        final BlockState[] wall = s.wall;
        p.shape(x, 1, z, x + w - 1, H, z + d - 1, (xx, y, zz) -> {
            if (xx != x && xx != x + w - 1 && zz != z && zz != z + d - 1) return null;
            int h = p.hash(xx, y, zz);
            if (y > 5 && h % 97 == 0) return AIR;
            return wall[h % wall.length];
        });
        p.walls(x, 1, z, x + w - 1, 1, z + d - 1, s.trim);                      // base course
        for (int f = 1; f < floors; f++) p.walls(x, 4 * f, z, x + w - 1, 4 * f, z + d - 1, s.trim);
        for (int cx : new int[]{x, x + w - 1}) for (int cz : new int[]{z, z + d - 1}) p.fill(cx, 1, cz, cx, H, cz, s.trim);   // corner posts
        // floor slabs between storeys and the roof slab
        for (int f = 1; f <= floors; f++) p.fill(x + 1, 4 * f, z + 1, x + w - 2, 4 * f, z + d - 2, f == floors ? s.roof : s.floor);
        p.fill(x, H, z, x + w - 1, H, z + d - 1, s.roof);
        // roof edge: parapet, with gaps
        p.shape(x, H + 1, z, x + w - 1, H + 1, z + d - 1, (xx, y, zz) -> {
            if (xx != x && xx != x + w - 1 && zz != z && zz != z + d - 1) return null;
            return p.hash(xx, 4, zz) % 7 == 0 ? null : s.parapet;
        });
        // windows (every third cell on every floor, not beside the door)
        int dx = door == E ? x + w - 1 : door == W ? x : x + w / 2, dz = door == S ? z + d - 1 : door == N ? z : z + d / 2;
        final int ly0 = z + 2 >= z + d - 2 ? z + 1 : z + 2;
        for (int f = 0; f < floors; f++) {
            int y0 = 4 * f + 2;
            for (int i = x + 2; i <= x + w - 3; i += 3) {
                if (!(door == S && Math.abs(i - dx) <= 1 && f == 0)) window(p, i, y0, z + d - 1, salt);
                if (!(door == N && Math.abs(i - dx) <= 1 && f == 0)) window(p, i, y0, z, salt + 1);
            }
            for (int i = z + 2; i <= z + d - 3; i += 3) {
                if (!(door == E && Math.abs(i - dz) <= 1 && f == 0)) window(p, x + w - 1, y0, i, salt + 2);
                if (!(door == W && Math.abs(i - dz) <= 1 && f == 0) && i != ly0) window(p, x, y0, i, salt + 3);
            }
        }
        // door + step + lamp
        p.clear(dx, 1, dz, dx, 2, dz);
        p.door(dx, 1, dz, s.door, door);
        int ox = dx + door.getStepX(), oz = dz + door.getStepZ();
        p.set(ox, 0, oz, s.floor);
        int lx = ox + (door.getAxis() == Direction.Axis.Z ? 1 : 0), lz = oz + (door.getAxis() == Direction.Axis.X ? 1 : 0);
        p.set(lx, 1, lz, DARK_FENCE); p.set(lx, 2, lz, p.electric ? net.indcomplex.world.Lamps.flood(Direction.UP) : LANTERN);
        // ladder up (west wall, always inside), through every slab and onto the roof
        int ly = z + 2 >= z + d - 2 ? z + 1 : z + 2;
        for (int f = 0; f < floors; f++) p.ladder(x + 1, 4 * f + 1, 4 * f + 4, ly, E);
        p.clear(x + 1, H, ly, x + 1, H, ly);
        p.ladder(x + 1, H, H + 1, ly, E);
        p.set(x, H + 1, ly, s.parapet);
        p.set(x + 1, H, ly, st(Blocks.LADDER).setValue(net.minecraft.world.level.block.LadderBlock.FACING, E));
        // inside
        for (int f = 0; f < floors; f++) furnish(p, x, z, w, d, f, door, f == 0 ? kind : 0, ly, salt);
        // roof things
        roofProps(p, x, z, w, d, H + 1, floors, salt);
        if (damage && floors >= 2) damage(p, s, x, z, w, d, H, door, salt);
    }
    private static BlockState f(Style s, int floors) { return s.roof; }

    static void window(Pen p, int x, int y, int z, int salt) {
        int h = p.hash(x, y + salt, z) % 5;
        BlockState g = h <= 1 ? IRON_BARS : h == 2 ? PANE : h == 3 ? GRAY_PANE : AIR;
        p.set(x, y, z, g); p.set(x, y + 1, z, g == AIR && h == 4 ? IRON_BARS : g);
    }

    static void furnish(Pen p, int x, int z, int w, int d, int f, Direction door, int kind, int ladderZ, int salt) {
        int y = 4 * f + 1;
        int ix1 = x + 1, ix2 = x + w - 2, iz1 = z + 1, iz2 = z + d - 2;
        // ceiling lanterns on a 4-cell grid keep every floor cell at light 9+
        for (int lx = ix1 + 1; lx <= ix2; lx += 4) for (int lz = iz1 + 1; lz <= iz2; lz += 4) { if (lx == x + 1 && lz == ladderZ) continue; p.set(lx, y + 2, lz, p.ceilLamp()); }
        if (ix2 - ix1 >= 4 && (ix2 - ix1 - 1) % 4 != 0) for (int lz = iz1 + 1; lz <= iz2; lz += 4) p.set(ix2 - 1, y + 2, lz, p.ceilLamp());
        if (iz2 - iz1 >= 4 && (iz2 - iz1 - 1) % 4 != 0) for (int lx = ix1 + 1; lx <= ix2; lx += 4) p.set(lx, y + 2, iz2 - 1, p.ceilLamp());
        if (f > 0) kind = (salt + f) % 2 == 0 ? 0 : 4;
        boolean doorN = door == N, doorS = door == S;
        int backZ = doorN ? iz2 : doorS ? iz1 : iz1;               // the wall away from a street door
        int stepZ = backZ == iz1 ? 1 : -1;
        switch (kind) {
            case 0, 1 -> {
                p.bed(ix2 - 1, y, backZ, backZ == iz1 ? N : S, BEDS[Math.floorMod(salt + f, BEDS.length)]);
                if (backZ == iz1) { /* bed foot is towards the room */ }
                p.chest(ix2, y, backZ + stepZ * 2 >= iz1 && backZ + stepZ * 2 <= iz2 ? backZ + stepZ * 2 : backZ, W);
                if (w >= 8) { p.set(ix1 + 3, y, backZ, OAK_FENCE); p.set(ix1 + 3, y + 1, backZ, st(Blocks.SPRUCE_PRESSURE_PLATE)); p.chair(ix1 + 4, y, backZ, W); }
                if (kind == 1) { p.set(ix1 + 5 <= ix2 - 3 ? ix1 + 5 : ix1 + 3, y, backZ + stepZ, FURNACE.setValue(net.minecraft.world.level.block.FurnaceBlock.FACING, backZ == iz1 ? S : N)); p.set(ix1 + 2, y, backZ, BARREL); }
                else p.set(ix1 + 1, y, backZ, BOOKSHELF);
                p.set(ix2, y, backZ, CRAFT);
            }
            case 2 -> { // shop-front: counter across the room, goods behind
                int cz = doorN ? iz1 + 2 : doorS ? iz2 - 2 : iz1 + 2;
                int cx1 = ix1 + 3, cx2 = ix2 - 1;
                if (cx2 > cx1) for (int xx = cx1; xx <= cx2; xx++) { p.set(xx, y, cz, SPRUCE_PL); p.set(xx, y + 1, cz, xx % 2 == 0 ? BARREL : st(Blocks.CHEST)); }
                int shelfZ = doorN ? iz2 : doorS ? iz1 : iz2;
                for (int xx = ix1 + 3; xx <= ix2; xx++) { p.set(xx, y, shelfZ, BOOKSHELF); p.set(xx, y + 1, shelfZ, xx % 2 == 0 ? BARREL : AIR); }
            }
            case 3 -> { // workshop
                p.set(ix2, y, backZ, ANVIL); p.set(ix2 - 1, y, backZ, GRIND); p.set(ix2 - 2, y, backZ, SMITH); p.set(ix1 + 3, y, backZ, BLAST.setValue(net.minecraft.world.level.block.BlastFurnaceBlock.FACING, backZ == iz1 ? S : N));
                p.set(ix1 + 5 <= ix2 - 3 ? ix1 + 5 : ix1 + 4, y, backZ, CRAFT); p.set(ix2, y, backZ + stepZ, BARREL);
            }
            case 5 -> { // barracks: bunks and an ammo box
                for (int xx = ix1 + 3; xx <= ix2 - 1; xx += 3) { p.bed(xx, y, backZ, backZ == iz1 ? N : S, Blocks.GREEN_BED); }
                p.reg(ix2, y, backZ + stepZ * 2 >= iz1 && backZ + stepZ * 2 <= iz2 ? backZ + stepZ * 2 : backZ, "indcomplex:ammo_crate", W);
                p.set(ix1 + 2, y, backZ, TARGET);
            }
            default -> { // storeroom
                for (int xx = ix1 + 3; xx <= ix2; xx++) { p.set(xx, y, backZ, (xx + salt) % 3 == 0 ? HAY : BARREL); if (xx % 2 == 0) p.set(xx, y + 1, backZ, SPRUCE_PL); }
                p.crates(ix2 - 1, backZ + (backZ == iz1 ? 0 : -1), 3);
            }
        }
        if (f == 0) p.set(ix1 + 1, y, iz2, CAULDRON);   // quiet corner dressing (away from the ladder)
    }

    static void roofProps(Pen p, int x, int z, int w, int d, int y, int floors, int salt) {
        int h = p.hash(x, salt, z) % 10;
        int rx = x + w - 4, rz = z + d - 4;
        switch (h) {
            case 0, 1 -> { if (w >= 7 && d >= 7) p.tank(rx, y, rz); }
            case 2 -> { if (w >= 8) p.washingLine(x + 3, y, z + d / 2, Math.min(w - 5, 7), true); }
            case 3 -> { p.fill(x + w / 2, y, z + d / 2, x + w / 2, y + 5, z + d / 2, st(Blocks.LIGHTNING_ROD)); }
            case 4 -> { p.crates(x + w - 3, z + 2, 5); p.set(x + 3, y, z + 2, BARREL); }
            case 5 -> { p.set(x + w - 3, y, z + d - 3, BARREL); p.set(x + w - 3, y + 1, z + d - 3, BARREL); p.washingLine(x + 3, y, z + 3, 5, false); }
            default -> { p.set(x + w / 2, y, z + d / 2, st(Blocks.CAULDRON)); p.set(x + w / 2 + 1, y, z + d / 2, BARREL); }
        }
        if (w * d >= 90) {                                   // big roofs get a second corner of clutter
            switch (p.hash(x + 9, salt, z + 5) % 4) {
                case 0 -> { if (h != 2 && w >= 8) p.washingLine(x + 3, y, z + d - 4, Math.min(w - 5, 8), true); }
                case 1 -> p.crates(x + 2, z + d - 3, 4);
                case 2 -> { p.fill(x + 3, y, z + 3, x + 3, y + 4, z + 3, st(Blocks.IRON_BARS)); p.set(x + 3, y + 5, z + 3, p.topLamp()); }
                default -> { p.set(x + 2, y, z + 2, BARREL); p.set(x + 3, y, z + 2, BARREL); p.set(x + 2, y, z + 3, st(Blocks.CAULDRON)); }
            }
        }
    }

    /** Shell hole through a top corner, with rubble in front of the wall and soot. */
    static void damage(Pen p, Style s, int x, int z, int w, int d, int H, Direction door, int salt) {
        int h = p.hash(x, 77, z);
        boolean east = (h & 1) == 0, south = (h & 2) == 0;
        int cx = east ? x + w - 1 : x, cz = south ? z + d - 1 : z;
        double r = 2.6 + (h % 3) * 0.5;
        int cy = H - 1;
        // do not blow the ladder column or the ground floor
        p.shape(Math.min(x, cx - 4), cy - 3, Math.min(z, cz - 4), Math.max(x + w - 1, cx + 4), cy + 3, Math.max(z + d - 1, cz + 4), (xx, y, zz) -> {
            double dd = Math.sqrt((xx - cx) * (xx - cx) + (y - cy) * (y - cy) + (zz - cz) * (zz - cz));
            if (dd > r) return null;
            if (xx < x || xx > x + w - 1 || zz < z || zz > z + d - 1) return null;
            if (xx == x + 1 && zz == (z + 2 >= z + d - 2 ? z + 1 : z + 2)) return null;
            return AIR;
        });
        // soot ring and rubble pile below
        p.shape(cx - 5, cy - 2, cz - 5, cx + 5, cy + 2, cz + 5, (xx, y, zz) -> {
            double dd = Math.sqrt((xx - cx) * (xx - cx) + (y - cy) * (y - cy) + (zz - cz) * (zz - cz));
            if (dd > r + 0.5 && dd <= r + 1.6 && p.hash(xx, y, zz) % 3 == 0 && (xx == x || xx == x + w - 1 || zz == z || zz == z + d - 1 || y == H) && xx >= x && xx <= x + w - 1 && zz >= z && zz <= z + d - 1) return p.hash(xx, y, zz) % 2 == 0 ? BLACKSTONE : COAL;
            return null;
        });
        for (int i = 0; i < 14; i++) {
            int rx = cx + (p.hash(i, x, z) % 7) - 3 + (east ? 1 : -1), rz = cz + (p.hash(i, z, x) % 7) - 3 + (south ? 1 : -1);
            if (rx >= x && rx <= x + w - 1 && rz >= z && rz <= z + d - 1) continue;   // outside the walls only
            if (door.getAxis() == Direction.Axis.Z && rx >= x + w / 2 - 1 && rx <= x + w / 2 + 1) continue;   // keep the doorway clear
            p.set(rx, 1, rz, p.pickAt(rx, 5, rz, COBBLE, ANDESITE, GRAVEL, MUD_BR, TUFF, s.wall[0]));
            if (i % 3 == 0) p.set(rx, 2, rz, p.pickAt(rx, 6, rz, COBBLE, ANDESITE, CRACKED));
        }
    }
}
