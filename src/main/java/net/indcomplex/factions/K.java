/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Building kit for the nation cities: houses, roofs, towers, stalls, flags. All local Canvas coordinates; y=0 is the floor layer. */
final class K {
    private K() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    static BlockState st(Block b) { return b.defaultBlockState(); }

    /** @param roofKind 0 gable, 1 flat parapet */
    record Style(BlockState wall, BlockState wall2, BlockState base, BlockState post, BlockState floor, BlockState pane,
                 Block roofStair, BlockState ridge, BlockState gableWall, int roofKind, BlockState parapet, Block door, BlockState roofSlab) {}

    // ------------------------------------------------------------------ ground + roads
    static void ground(Canvas c, int x1, int z1, int x2, int z2, BlockState... mix) {
        c.foundation(x1, z1, x2, z2, B.DIRT, 60);
        c.fill(x1, 0, z1, x2, 0, z2, mix[0]);
    }
    static void road(Canvas c, int x1, int z1, int x2, int z2, BlockState... mix) { c.fill(x1, 0, z1, x2, 0, z2, mix[0]); }
    static void lampPost(Canvas c, int x, int z, int h, BlockState pole, BlockState head) {
        c.fill(x, 1, z, x, h, z, pole);
        c.set(x, h + 1, z, head);
        c.set(x + 1, h, z, B.LANTERN.setValue(LanternBlock.HANGING, true)); c.set(x - 1, h, z, B.LANTERN.setValue(LanternBlock.HANGING, true));
        c.set(x + 1, h + 1, z, B.IRON_BARS); c.set(x - 1, h + 1, z, B.IRON_BARS);
    }
    static void lampSimple(Canvas c, int x, int z, int h, BlockState pole) {
        c.fill(x, 1, z, x, h, z, pole);
        c.set(x, h + 1, z, B.LANTERN);
    }
    static void cone(Canvas c, int cx, int cz, double r, int y1, int h, BlockState s) {
        for (int k = 0; k <= h; k++) {
            double rr = r * (1.0 - (double) k / (h + 1));
            if (rr < 0.4) { c.set(cx, y1 + k, cz, s); continue; }
            c.cyl(cx, cz, rr, y1 + k, y1 + k, s);
        }
    }
    /** Rampart: solid thick wall x1..x2, z1..z2 (one dimension is the thickness), walkway at h, merlons on top. */
    static void rampart(Canvas c, int x1, int z1, int x2, int z2, int h, BlockState wall, BlockState top, BlockState merlon) {
        c.fill(x1, 1, z1, x2, h, z2, wall);
        c.fill(x1, h, z1, x2, h, z2, top);
        boolean alongX = (x2 - x1) > (z2 - z1);
        if (alongX) {
            for (int x = x1; x <= x2; x += 2) { c.set(x, h + 1, z1, merlon); c.set(x, h + 1, z2, merlon); }
        } else {
            for (int z = z1; z <= z2; z += 2) { c.set(x1, h + 1, z, merlon); c.set(x2, h + 1, z, merlon); }
        }
    }
    static void flagpole(Canvas c, int x, int z, int h) {
        c.fill(x, 1, z, x, h, z, B.IRON_BARS);
        c.set(x, h + 1, z, B.GOLD);
    }
    /** Cloth flag hanging off a pole in the x-y plane (alongX) or z-y plane; accent = emblem. */
    static String curNation;
    static void flag(Canvas c, int x, int y, int z, int w, int h, BlockState main, BlockState accent, boolean alongX, int emblem) {
        if (curNation != null) { Flags6.draw(c, x, y, z, w, h, alongX, curNation); return; }
        for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) {
            BlockState s = main;
            if (emblem == 1 && (j == h / 2)) s = accent;
            else if (emblem == 2 && (i == w / 2 || j == h / 2)) s = accent;
            else if (emblem == 3 && (j == 0 || j == h - 1)) s = accent;
            else if (emblem == 4 && Math.abs(i - w / 2) <= (h - 1 - j) / 2 && j > 0) s = accent;
            else if (emblem == 5 && i >= w / 2 - 1 && i <= w / 2 && j >= h / 2 - 1 && j <= h / 2) s = accent;
            if (alongX) c.set(x + i, y - j, z, s); else c.set(x, y - j, z + i, s);
        }
    }

    // ------------------------------------------------------------------ roofs
    static void gable(Canvas c, int x1, int z1, int x2, int z2, int y, Block stair, BlockState ridge, BlockState gableWall, boolean alongX) {
        if (alongX) {
            for (int k = 0; ; k++) {
                int zn = z1 - 1 + k, zs = z2 + 1 - k;
                if (zn > zs) break;
                if (zn == zs) { c.fill(x1 - 1, y + k, zn, x2 + 1, y + k, zn, ridge); break; }
                for (int x = x1 - 1; x <= x2 + 1; x++) { c.stair(x, y + k, zn, stair, S, false); c.stair(x, y + k, zs, stair, N, false); }
                if (zn + 1 <= zs - 1) { c.fill(x1, y + k, zn + 1, x1, y + k, zs - 1, gableWall); c.fill(x2, y + k, zn + 1, x2, y + k, zs - 1, gableWall); }
            }
        } else {
            for (int k = 0; ; k++) {
                int xw = x1 - 1 + k, xe = x2 + 1 - k;
                if (xw > xe) break;
                if (xw == xe) { c.fill(xw, y + k, z1 - 1, xw, y + k, z2 + 1, ridge); break; }
                for (int z = z1 - 1; z <= z2 + 1; z++) { c.stair(xw, y + k, z, stair, E, false); c.stair(xe, y + k, z, stair, W, false); }
                if (xw + 1 <= xe - 1) { c.fill(xw + 1, y + k, z1, xe - 1, y + k, z1, gableWall); c.fill(xw + 1, y + k, z2, xe - 1, y + k, z2, gableWall); }
            }
        }
    }
    static void flatRoof(Canvas c, int x1, int z1, int x2, int z2, int y, BlockState slab, BlockState parapet) {
        c.fill(x1, y, z1, x2, y, z2, slab);
        c.walls(x1, y + 1, z1, x2, y + 1, z2, parapet);
    }

    // ------------------------------------------------------------------ furniture
    static void bed(Canvas c, int x, int y, int z, Direction head, Block bed) {
        BlockState b = st(bed).setValue(BedBlock.FACING, head);
        c.set(x, y, z, b.setValue(BedBlock.PART, BedPart.HEAD));
        c.set(x - head.getStepX(), y, z - head.getStepZ(), b.setValue(BedBlock.PART, BedPart.FOOT));
    }
    static void table(Canvas c, int x, int z) { c.set(x, 1, z, B.OAK_FENCE); c.set(x, 2, z, st(Blocks.SPRUCE_PRESSURE_PLATE)); }
    static void chair(Canvas c, int x, int z, Direction face) { c.stair(x, 1, z, Blocks.SPRUCE_STAIRS, face.getOpposite(), false); }
    static void chest(Canvas c, int x, int y, int z, Direction face) { c.set(x, y, z, st(Blocks.CHEST).setValue(ChestBlock.FACING, face)); }
    static void barrel(Canvas c, int x, int y, int z) { c.set(x, y, z, B.BARREL.setValue(BarrelBlock.FACING, Direction.UP)); }
    static void crates(Canvas c, int x, int z, int n) {
        for (int i = 0; i < n; i++) c.set(x + (i % 2), 1 + (i / 4), z + ((i / 2) % 2), (i % 3 == 0) ? B.SPRUCE_PLANKS : B.DARK_PLANKS);
    }

    // ------------------------------------------------------------------ house
    static Style roofVariant(Style s, int salt) {
        if (s.roofKind != 0) return s;
        Block[][] pal = {{Blocks.BRICK_STAIRS, null}, {Blocks.SPRUCE_STAIRS, null}, {Blocks.STONE_BRICK_STAIRS, null}, {Blocks.OXIDIZED_CUT_COPPER_STAIRS, null}, {null, null}};
        int k = Math.floorMod(salt * 7 + (curNation == null ? 0 : curNation.hashCode()), 5);
        Block st = pal[k][0];
        if (st == null) return s;
        BlockState ridge = k == 0 ? B.BRICKS : k == 1 ? B.SPRUCE_PLANKS : k == 2 ? Cities.b(Blocks.STONE_BRICKS) : Cities.b(Blocks.OXIDIZED_CUT_COPPER);
        return new Style(s.wall, s.wall2, s.base, s.post, s.floor, s.pane, st, ridge, s.gableWall, s.roofKind, s.parapet, s.door, s.roofSlab);
    }
    static void house(Canvas c, Style s, int x, int z, int w, int d, int floors, Direction door, int salt) {
        s = roofVariant(s, salt);
        int H = 4 * floors;
        c.fill(x, 0, z, x + w - 1, 0, z + d - 1, s.floor);
        c.clear(x + 1, 1, z + 1, x + w - 2, H + 1, z + d - 2);
        c.walls(x, 1, z, x + w - 1, H, z + d - 1, s.wall);
        c.walls(x, 1, z, x + w - 1, 1, z + d - 1, s.base);
        for (int f = 1; f < floors; f++) {
            c.walls(x, 4 * f, z, x + w - 1, 4 * f, z + d - 1, s.wall2);
            c.fill(x + 1, 4 * f, z + 1, x + w - 2, 4 * f, z + d - 2, s.floor);
        }
        for (int cx : new int[]{x, x + w - 1}) for (int cz : new int[]{z, z + d - 1}) c.fill(cx, 1, cz, cx, H, cz, s.post);
        int dx = door == E ? x + w - 1 : door == W ? x : x + w / 2, dz = door == S ? z + d - 1 : door == N ? z : z + d / 2;
        for (int f = 0; f < floors; f++) {
            int y0 = 2 + f * 4;
            for (int i = x + 2; i <= x + w - 3; i += 3) {
                if (!(door == S && Math.abs(i - dx) <= 1 && f == 0)) c.fill(i, y0, z + d - 1, i, y0 + 1, z + d - 1, s.pane);
                if (!(door == N && Math.abs(i - dx) <= 1 && f == 0)) c.fill(i, y0, z, i, y0 + 1, z, s.pane);
            }
            for (int i = z + 2; i <= z + d - 3; i += 3) {
                if (!(door == E && Math.abs(i - dz) <= 1 && f == 0)) c.fill(x + w - 1, y0, i, x + w - 1, y0 + 1, i, s.pane);
                if (!(door == W && Math.abs(i - dz) <= 1 && f == 0)) c.fill(x, y0, i, x, y0 + 1, i, s.pane);
            }
        }
        c.clear(dx, 1, dz, dx, 2, dz);
        c.door(dx, 1, dz, s.door, door);
        c.set(dx + door.getStepX(), 0, dz + door.getStepZ(), s.floor);
        int lx = dx + door.getStepX() + (door.getAxis() == Direction.Axis.Z ? 1 : 0), lz = dz + door.getStepZ() + (door.getAxis() == Direction.Axis.X ? 1 : 0);
        c.set(lx, 1, lz, B.OAK_FENCE); c.set(lx, 2, lz, B.LANTERN);
        bed(c, x + 1, 1, z + 1, S, (salt & 1) == 0 ? Blocks.RED_BED : Blocks.BLUE_BED);
        if (w > 6) { table(c, x + w - 3, z + 2); chair(c, x + w - 4, z + 2, W); chair(c, x + w - 2, z + 2, E); }
        chest(c, x + w - 2, 1, z + d - 2, N);
        c.set(x + w / 2, 1, z + 1, B.CRAFTING);
        c.set(x + 1, 2, z + d - 2, B.LANTERN);
        if (floors > 1) { c.ladder(x + 1, 1, 4 * (floors - 1), z + d - 2, E); c.set(x + 1, 4, z + d - 2, st(Blocks.LADDER).setValue(LadderBlock.FACING, E)); }
        for (int f = 1; f < floors; f++) { bed(c, x + w - 2, 4 * f + 1, z + 1, S, Blocks.WHITE_BED); c.set(x + 2, 4 * f + 1, z + 2, B.LANTERN); }
        c.fill(x + 1, H, z + 1, x + w - 2, H, z + d - 2, B.OAK_PLANKS);   // light ceiling
        if (s.roofKind == 0 && w >= 7 && (salt % 3) != 1) { int cx2 = x + w - 3; c.fill(cx2, H + 1, z + 1, cx2, H + 4 + (d / 2), z + 1, B.BRICKS); c.set(cx2, H + 5 + (d / 2), z + 1, Cities.b(Blocks.CAMPFIRE).setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false)); }   // chimney
        int ry = H + 1;
        if (s.roofKind == 0) gable(c, x, z, x + w - 1, z + d - 1, ry, s.roofStair, s.ridge, s.gableWall, w >= d);
        else flatRoof(c, x, z, x + w - 1, z + d - 1, H + 1, s.roofSlab, s.parapet);
    }
    static Direction doorToward(int x, int z, int w, int d, int cx, int cz) {
        int mx = x + w / 2, mz = z + d / 2;
        if (Math.abs(mx - cx) > Math.abs(mz - cz)) return mx < cx ? E : W;
        return mz < cz ? S : N;
    }

    // ------------------------------------------------------------------ towers
    static void roundTower(Canvas c, int cx, int cz, double r, int h, BlockState wall, BlockState trim, BlockState roof, int roofH, boolean lamp) {
        c.cyl(cx, cz, r + 0.6, 0, 0, trim);
        c.hollowCyl(cx, cz, r, 1, h, wall, B.AIR);
        c.tube(cx, cz, r + 0.6, h - 1, h - 1, trim);
        c.tube(cx, cz, r + 0.6, 2, 2, trim);
        int rr = (int) Math.round(r);
        for (int y = 5; y < h - 2; y += 5) { c.set(cx + rr, y, cz, B.IRON_BARS); c.set(cx - rr, y, cz, B.IRON_BARS); c.set(cx, y, cz + rr, B.IRON_BARS); c.set(cx, y, cz - rr, B.IRON_BARS); }
        if (roofH > 0) { cone(c, cx, cz, r + 1.6, h, roofH, roof); c.tube(cx, cz, r + 1.2, h, h, trim); }
        if (lamp) c.set(cx, h + roofH + 1, cz, B.LANTERN);
        c.clear(cx, 1, cz + rr, cx, 2, cz + rr + 1);
        c.door(cx, 1, cz + rr, Blocks.DARK_OAK_DOOR, S);
    }
    static void squareTower(Canvas c, int x, int z, int w, int h, BlockState wall, BlockState trim, boolean battle) {
        c.fill(x - 1, 0, z - 1, x + w, 0, z + w, trim);
        c.room(x, 1, z, x + w - 1, h, z + w - 1, wall);
        c.fill(x - 1, h, z - 1, x + w, h, z + w, trim);
        for (int cx : new int[]{x, x + w - 1}) for (int cz : new int[]{z, z + w - 1}) c.fill(cx, 1, cz, cx, h, cz, trim);
        if (battle) {
            for (int i = x - 1; i <= x + w; i += 2) { c.set(i, h + 1, z - 1, trim); c.set(i, h + 1, z + w, trim); }
            for (int i = z - 1; i <= z + w; i += 2) { c.set(x - 1, h + 1, i, trim); c.set(x + w, h + 1, i, trim); }
        }
        for (int y = 4; y < h - 1; y += 5) { c.set(x + w / 2, y, z, B.IRON_BARS); c.set(x + w / 2, y, z + w - 1, B.IRON_BARS); c.set(x, y, z + w / 2, B.IRON_BARS); c.set(x + w - 1, y, z + w / 2, B.IRON_BARS); }
        c.ladder(x + 1, 1, h, z + 1, E);
        c.fill(x + 1, 1, z + 1, x + w - 2, 1, z + w - 2, B.AIR);   // ground floor level with the trim outside, ladder stays
        c.ladder(x + 1, 1, h, z + 1, E);
        c.clear(x + w / 2, 1, z + w - 1, x + w / 2, 2, z + w);
        c.door(x + w / 2, 1, z + w - 1, Blocks.DARK_OAK_DOOR, S);
    }

    // ------------------------------------------------------------------ stalls and props
    static void stall(Canvas c, int x, int z, int w, int d, BlockState awnA, BlockState awnB, BlockState counter, int goods, Direction front) {
        for (int cx : new int[]{x, x + w - 1}) for (int cz : new int[]{z, z + d - 1}) c.fill(cx, 1, cz, cx, 3, cz, B.DARK_FENCE);
        for (int i = 0; i < w; i++) for (int j = 0; j < d; j++) c.set(x + i, 4, z + j, ((i + j) & 1) == 0 ? awnA : awnB);
        if (front.getAxis() == Direction.Axis.Z) {
            int zc = front == S ? z + d - 1 : z;
            for (int i = 0; i < w; i++) { c.set(x + i, 1, zc, counter); c.set(x + i, 2, zc, goodsBlock(goods + i)); }
        } else {
            int xc = front == E ? x + w - 1 : x;
            for (int j = 0; j < d; j++) { c.set(xc, 1, z + j, counter); c.set(xc, 2, z + j, goodsBlock(goods + j)); }
        }
        c.set(x + w / 2, 3, z + d / 2, B.LANTERN.setValue(LanternBlock.HANGING, true));
    }
    static BlockState goodsBlock(int k) {
        return switch (Math.floorMod(k, 6)) {
            case 0 -> st(Blocks.MELON); case 1 -> st(Blocks.HAY_BLOCK); case 2 -> B.BARREL; case 3 -> st(Blocks.PUMPKIN);
            case 4 -> st(Blocks.CAKE); default -> B.DARK_PLANKS;
        };
    }
    static void well(Canvas c, int x, int z, BlockState wall) {
        c.fill(x - 1, 1, z - 1, x + 1, 1, z + 1, wall);
        c.set(x, 1, z, B.WATER);
        for (int dx : new int[]{-1, 1}) { c.fill(x + dx, 2, z - 1, x + dx, 3, z - 1, B.OAK_FENCE); c.fill(x + dx, 2, z + 1, x + dx, 3, z + 1, B.OAK_FENCE); }
        c.fill(x - 1, 4, z - 1, x + 1, 4, z + 1, B.OAK_PLANKS);
    }
    static void fountain(Canvas c, int cx, int cz, double r, BlockState rim, BlockState water, BlockState pillar) {
        c.cyl(cx, cz, r, 1, 1, rim);
        c.cyl(cx, cz, r - 1, 1, 1, water);
        c.fill(cx, 1, cz, cx, 3, cz, pillar);
        c.cyl(cx, cz, r / 2.2, 2, 2, rim);
        c.cyl(cx, cz, r / 2.2 - 1, 2, 2, water);
        c.fill(cx, 2, cz, cx, 4, cz, pillar);
        c.set(cx, 5, cz, water);
    }
    static void tree(Canvas c, int x, int z, int h, Block log, Block leaves) {
        BlockState lg = st(log), lf = st(leaves).setValue(LeavesBlock.PERSISTENT, true);
        c.fill(x, 1, z, x, h, z, lg);
        c.sphere(x, h, z, 2.8, lf, false);
        c.set(x, h, z, lg);
    }
    static void palm(Canvas c, int x, int z, int h) {
        BlockState lg = st(Blocks.JUNGLE_LOG), lf = st(Blocks.JUNGLE_LEAVES).setValue(LeavesBlock.PERSISTENT, true);
        int lean = (c.hash(x, 3, z) & 1) == 0 ? 1 : -1;
        for (int y = 1; y <= h; y++) c.set(x + (y > h / 2 ? lean : 0), y, z, lg);
        int tx = x + lean;
        for (Direction d : new Direction[]{N, S, E, W}) {
            c.set(tx + d.getStepX(), h + 1, z + d.getStepZ(), lf); c.set(tx + 2 * d.getStepX(), h + 1, z + 2 * d.getStepZ(), lf); c.set(tx + 3 * d.getStepX(), h, z + 3 * d.getStepZ(), lf);
        }
        c.set(tx, h + 1, z, lf); c.set(tx, h + 2, z, lf);
    }
    static void sandbags(Canvas c, int x1, int z1, int x2, int z2) {
        BlockState sb = st(Blocks.SMOOTH_SANDSTONE), sb2 = st(Blocks.SANDSTONE);
        c.shape(x1, 1, z1, x2, 2, z2, (x, y, z) -> ((x + z + y) & 1) == 0 ? sb : sb2);
    }
}
